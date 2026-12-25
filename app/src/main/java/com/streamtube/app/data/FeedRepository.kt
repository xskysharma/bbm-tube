package com.streamtube.app.data

import com.streamtube.app.data.db.AppDatabase
import com.streamtube.app.data.db.FeedVideo
import com.streamtube.app.data.model.ContentItem
import com.streamtube.app.data.model.VideoItem
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import java.util.concurrent.atomic.AtomicInteger

/**
 * Builds the subscription feed locally from each channel's RSS feed ([PersonalFeed] builds Home).
 */
class FeedRepository(
    private val db: AppDatabase,
    private val yt: YouTubeRepository,
    private val scope: kotlinx.coroutines.CoroutineScope,
) {
    val feed: Flow<List<VideoItem>> = combine(db.feed().feed(), db.subscriptions().all()) { feed, subs ->
        val avatars = subs.associate { it.channelUrl to it.avatar }
        feed.map { it.toVideo(avatars[it.channelUrl]) }
    }

    /** When the feed was last refreshed in this process, so tabs don't refetch on every visit. */
    @Volatile var lastRefresh = 0L

    private val collected: MutableSet<String> = java.util.concurrent.ConcurrentHashMap.newKeySet()
    @Volatile private var running: kotlinx.coroutines.Job? = null

    /** Collects a channel that was just followed, without holding anyone up. */
    fun collect(channelUrl: String) {
        collected += channelUrl
        val before = running
        running = scope.launch(kotlinx.coroutines.Dispatchers.IO) {
            db.subscriptions().get(channelUrl)?.let { sub -> runCatching { store(sub) } }
            before?.join()
        }
    }

    /**
     * Makes sure Home has the uploads of the followed channels: collects them when that is more than half
     * an hour ago, and waits for them no longer than [waitMs]; what comes later is there next time.
     */
    suspend fun ready(waitMs: Long) {
        if (running?.isActive != true && System.currentTimeMillis() - lastRefresh > 30 * 60_000L && db.subscriptions().list().isNotEmpty()) {
            running = scope.launch(kotlinx.coroutines.Dispatchers.IO) { runCatching { refresh() } }
        }
        if (running?.isActive != true) {
            // Channels that came with an import or an account sync since then.
            val new = db.subscriptions().list().filter { it.subscribedAt > lastRefresh && collected.add(it.channelUrl) }
            if (new.isNotEmpty()) running = scope.launch(kotlinx.coroutines.Dispatchers.IO) {
                val gate = Semaphore(8)
                new.map { sub -> async { gate.withPermit { runCatching { store(sub) } } } }.awaitAll()
            }
        }
        val job = running ?: return
        kotlinx.coroutines.withTimeoutOrNull(waitMs) { job.join() }
    }

    private suspend fun store(sub: com.streamtube.app.data.db.Subscription) {
        val items = yt.channelFeed(sub.channelUrl)
        db.feed().upsert(items.map {
            FeedVideo(it.id, sub.channelUrl, sub.name, it.title, it.thumbnail, it.durationSec,
                it.viewCount, it.uploadedAt ?: 0L, it.isShort)
        })
    }

    /** Refreshes every subscribed channel, [parallel] at a time. Returns the number that failed. */
    suspend fun refresh(onProgress: (done: Int, total: Int) -> Unit = { _, _ -> }): Int = coroutineScope {
        val subs = db.subscriptions().list()
        val gate = Semaphore(8)
        val done = AtomicInteger()
        val failed = AtomicInteger()
        onProgress(0, subs.size)
        subs.map { sub ->
            async {
                gate.withPermit {
                    runCatching { store(sub) }.onFailure { failed.incrementAndGet() }
                    onProgress(done.incrementAndGet(), subs.size)
                }
            }
        }.awaitAll()
        db.feed().pruneOlderThan(System.currentTimeMillis() - 120L * 86_400_000)
        // Without a connection nothing was collected: the next page asks again.
        if (failed.get() < subs.size || subs.isEmpty()) lastRefresh = System.currentTimeMillis()
        failed.get()
    }

    companion object {
        fun hasPersonalData(historyCount: Int, subsCount: Int) = historyCount > 0 || subsCount > 0
    }
}

