package com.streamtube.app.data

import com.streamtube.app.data.model.VideoItem
import kotlin.math.ceil
import kotlin.math.roundToLong

/** "Time to spare": videos that together fit the minutes someone has. */
object TimeToSpare {
    const val MIN = 5
    const val MAX = 180

    /** What was chosen, and how long it plays for at the speed asked about. */
    data class Lineup(val videos: List<VideoItem>, val seconds: Long)

    /** How long [v] still plays for: one stopped part of the way counts only for what is left. */
    fun remaining(v: VideoItem, progress: Float, speed: Float = 1f): Long {
        val left = if (progress in 0.04f..0.93f) v.durationSec * (1f - progress) else v.durationSec.toFloat()
        return (left / speed.coerceIn(0.25f, 4f)).roundToLong()
    }

    /**
     * Picks from [pool], the best first, so that the time is filled as nearly as possible and never
     * run over. Two choices that fill it equally well are settled by what stands higher in the pool.
     * Another [round] weighs the pool differently and so gives another line-up.
     */
    fun pick(pool: List<VideoItem>, minutes: Int, progress: Map<String, Float> = emptyMap(), speed: Float = 1f, round: Int = 0): Lineup {
        val goal = minutes.coerceIn(MIN, MAX) * 60
        val perChannel = HashMap<String, Int>()
        val usable = pool.asSequence()
            .filter { !it.isLive && !it.isUpcoming && !it.isShort && it.durationSec >= 30 && (progress[it.id] ?: 0f) <= 0.93f }
            .distinctBy { it.id }
            .filter { remaining(it, progress[it.id] ?: 0f, speed) in 20..goal.toLong() }
            // One channel shouldn't fill the evening by itself.
            .filter { v -> v.channelName.isBlank() || perChannel.merge(v.channelName, 1, Int::plus)!! <= 3 }
            .take(90).toList()
        if (usable.isEmpty()) return Lineup(emptyList(), 0)
        val step = if (goal > 3600) 20 else 10
        val room = goal / step
        val chance = kotlin.random.Random(round * 7919 + 17)
        val cost = usable.map { ceil(remaining(it, progress[it.id] ?: 0f, speed) / step.toDouble()).toInt().coerceAtLeast(1) }
        val worth = usable.indices.map { i ->
            val place = 1.0 - 0.12 * i / usable.size
            cost[i] * if (round == 0) place else place * (0.82 + 0.18 * chance.nextDouble())
        }
        val best = DoubleArray(room + 1)
        val taken = Array(usable.size) { BooleanArray(room + 1) }
        for (i in usable.indices) for (w in room downTo cost[i]) {
            val with = best[w - cost[i]] + worth[i]
            if (with > best[w]) { best[w] = with; taken[i][w] = true }
        }
        var w = room
        val picked = ArrayList<VideoItem>()
        for (i in usable.indices.reversed()) if (taken[i][w]) { picked += usable[i]; w -= cost[i] }
        picked.reverse()
        return Lineup(picked, picked.sumOf { remaining(it, progress[it.id] ?: 0f, speed) })
    }
}
