package com.streamtube.app.data.bells

import android.content.Context
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.streamtube.app.StreamTubeApp
import com.streamtube.app.data.YouTubeRepository
import com.streamtube.app.data.db.AppDatabase
import com.streamtube.app.data.db.Bell
import com.streamtube.app.data.model.VideoItem
import com.streamtube.app.data.notices.Notices
import com.streamtube.app.data.prefs.SettingsRepository
import com.streamtube.app.data.ytdlp.DownloadPlan
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import java.util.concurrent.TimeUnit

/** Channels whose new uploads bring a notification. Checked from this device, as often as Settings says. */
class Bells(private val context: Context, private val db: AppDatabase, private val yt: YouTubeRepository, private val settings: SettingsRepository, private val notices: Notices) {
    val all: Flow<List<Bell>> = db.bells().all()
    fun isOn(channelUrl: String): Flow<Boolean> = db.bells().isOn(channelUrl)

    suspend fun set(channelUrl: String, name: String, on: Boolean) {
        if (on) db.bells().addAll(listOf(Bell(channelUrl, name))) else db.bells().delete(channelUrl)
        schedule()
    }

    /** The bell of every channel in Subscriptions; how many there are. */
    suspend fun setAll(on: Boolean): Int {
        val subs = db.subscriptions().list()
        if (on) db.bells().addAll(subs.map { Bell(it.channelUrl, it.name) }) else db.bells().clear()
        schedule()
        return subs.size
    }

    /** Keeps the check only while there is something to look for. */
    suspend fun schedule() {
        val s = settings.current
        val wm = WorkManager.getInstance(context)
        val bells = db.bells().list().isNotEmpty()
        if (!bells && !(s.checkUpdates && s.noticeUpdates)) { wm.cancelUniqueWork(WORK); return }
        // Without a bell only new versions are looked for, and twice a day is plenty for that.
        val minutes = (if (bells) s.noticeEvery else 720).toLong()
        val request = PeriodicWorkRequestBuilder<BellWorker>(minutes, TimeUnit.MINUTES, (minutes / 3).coerceAtLeast(5), TimeUnit.MINUTES)
            .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
            .build()
        // UPDATE takes a new rhythm over without starting the wait again.
        wm.enqueueUniquePeriodicWork(WORK, ExistingPeriodicWorkPolicy.UPDATE, request)
    }

    private val looks = context.getSharedPreferences("bells", Context.MODE_PRIVATE)

    /** No channel answered at the last look, as without a connection. */
    @Volatile var allFailed = false
        private set

    /** When channels were last asked with success; 0 before the first time. */
    val lookedAt: Long get() = looks.getLong(LOOKED, 0)

    /** Asks every belled channel's feed for uploads newer than the last one notified. */
    suspend fun check(): List<VideoItem> = coroutineScope {
        val gate = Semaphore(4)
        val shorts = settings.current.noticeShorts
        val bells = db.bells().list()
        val failed = java.util.concurrent.atomic.AtomicInteger()
        val found = bells.map { bell ->
            async {
                gate.withPermit {
                    val feed = try { yt.channelFeed(bell.channelUrl) } catch (e: CancellationException) { throw e } catch (_: Exception) { failed.incrementAndGet(); return@withPermit emptyList() }
                    val fresh = newUploads(feed, bell.lastUploadAt)
                    if (fresh.isEmpty()) return@withPermit emptyList()
                    db.bells().setLast(bell.channelUrl, fresh.maxOf { it.uploadedAt ?: 0 })
                    fresh.filter { shorts || !it.isShort }.map { it.copy(channelUrl = bell.channelUrl) to bell.name }
                }
            }
        }.awaitAll().flatten().sortedBy { it.first.uploadedAt }
        allFailed = bells.isNotEmpty() && failed.get() == bells.size
        if (bells.isNotEmpty() && !allFailed) looks.edit().putLong(LOOKED, System.currentTimeMillis()).apply()
        notices.videos(found)
        found.map { it.first }
    }

    companion object {
        private const val WORK = "bells"
        private const val LOOKED = "looked"

        /** Uploads after [since], oldest first. A premiere counts once it has started. */
        internal fun newUploads(feed: List<VideoItem>, since: Long, now: Long = System.currentTimeMillis()): List<VideoItem> =
            feed.filter { val t = it.uploadedAt ?: 0; t > since && t <= now }.sortedBy { it.uploadedAt }.takeLast(5)
    }
}

class BellWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        val c = (applicationContext as StreamTubeApp).container
        val fresh = c.bells.check()
        val s = c.settings.current
        if (s.dlNewUploads) c.downloads.enqueueAll(fresh.filter { !it.isLive }, DownloadPlan.usual(s))
        runCatching { c.updater.lookQuietly() }.onFailure { if (it is CancellationException) throw it }
        return if (c.bells.allFailed && runAttemptCount < 3) Result.retry() else Result.success()
    }
}
