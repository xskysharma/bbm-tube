package com.streamtube.app.data

import com.streamtube.app.data.db.FeedVideo
import com.streamtube.app.data.db.Subscription
import com.streamtube.app.data.model.VideoItem
import kotlin.math.ln
import kotlin.random.Random

/** How much of Home comes from the channels the user follows: every [every]th video. */
enum class HomeShare(val key: String, val label: String, val detail: String, val every: Int) {
    Few("few", "A little", "About one video in five", 5),
    Some("some", "Balanced", "About one video in three", 3),
    Many("many", "A lot", "About every second video", 2);

    companion object { fun of(key: String) = entries.firstOrNull { it.key == key } ?: Many }
}

/** Puts the uploads of followed channels in the order Home brings them. */
object SubscriptionMix {
    private const val DAY = 86_400_000.0
    /** A channel followed this recently shows more of what it has, older videos too. */
    private const val JUST_FOLLOWED = 7 * DAY
    private const val TOO_OLD = 45 * DAY

    /**
     * New uploads first, more from channels that are watched often or were just followed, and never one
     * channel after itself while another has something. Nothing watched, nothing still to come.
     *
     * [watches] counts the watched videos of each channel, by its address.
     */
    fun line(
        feed: List<FeedVideo>, subs: List<Subscription>, skip: Set<String>, watches: Map<String, Int> = emptyMap(),
        now: Long = System.currentTimeMillis(), random: Random = Random.Default,
    ): List<VideoItem> {
        val byChannel = feed.filter { !it.isShort && it.videoId !in skip && it.uploadedAt <= now }.groupBy { it.channelUrl }
        val scored = subs.flatMap { sub ->
            val followedNow = now - sub.subscribedAt < JUST_FOLLOWED
            val weight = 1.0 + ln(1.0 + (watches[sub.channelUrl] ?: 0)).coerceAtMost(3.0) + if (followedNow) 2.0 else 0.0
            byChannel[sub.channelUrl].orEmpty().sortedByDescending { it.uploadedAt }.mapIndexedNotNull { n, v ->
                val age = (now - v.uploadedAt).toDouble()
                // The latest two always count: a channel that rarely uploads would never be seen otherwise.
                if (age > TOO_OLD && !followedNow && n > 1) return@mapIndexedNotNull null
                val turn = Math.pow(0.55, n.toDouble())
                v.toVideo(sub.avatar) to weight * turn / (1.0 + age / (4 * DAY)) * (0.85 + random.nextDouble() * 0.3)
            }
        }.sortedByDescending { it.second }.map { it.first }
        return spread(scored)
    }

    /** The same videos, with the ones of a channel kept apart by three others where there are enough. */
    fun spread(videos: List<VideoItem>, apart: Int = 3): List<VideoItem> {
        val left = ArrayList(videos)
        val out = ArrayList<VideoItem>(videos.size)
        while (left.isNotEmpty()) {
            val near = out.takeLast(apart).map { it.channelUrl }
            out += left.removeAt(left.indexOfFirst { it.channelUrl !in near }.coerceAtLeast(0))
        }
        return out
    }

    /** One of [mine] in every [every]; what is left of the longer list follows. */
    fun weave(others: List<VideoItem>, mine: List<VideoItem>, every: Int): List<VideoItem> {
        val out = LinkedHashMap<String, VideoItem>()
        val a = others.iterator(); val b = mine.iterator()
        while (a.hasNext() || b.hasNext()) {
            repeat(every - 1) { if (a.hasNext()) a.next().let { out.putIfAbsent(it.id, it) } }
            if (b.hasNext()) b.next().let { out.putIfAbsent(it.id, it) }
        }
        return out.values.toList()
    }
}
