package com.streamtube.app.player

/**
 * Notices when a device or a connection can't keep up with a video. The player then takes the next
 * lower quality for this video: an even 1080p is better to watch than a 4K that stutters.
 */
class SmoothPlayback {
    private var lastBad = NEVER
    private val stalls = ArrayDeque<Long>()

    fun reset() { lastBad = NEVER; stalls.clear() }

    /** [dropped] pictures were left out during [elapsedMs] of a video with [fps]. True: step down. */
    fun dropped(dropped: Int, elapsedMs: Long, fps: Float, now: Long): Boolean {
        if (elapsedMs < 500) return false
        val share = dropped * 1000f / elapsedMs / (if (fps > 1f) fps else 30f)
        if (share < 0.12f) return false
        // Once can be a seek or another app starting; twice within half a minute is the video itself.
        if (now - lastBad in 1..30_000) { reset(); return true }
        lastBad = now
        return false
    }

    /** The video had to wait for the connection, not after a seek. True: step down. */
    fun stalled(now: Long): Boolean {
        stalls += now
        while (stalls.isNotEmpty() && now - stalls.first() > 90_000) stalls.removeFirst()
        if (stalls.size < 3) return false
        reset()
        return true
    }

    companion object {
        private const val NEVER = Long.MIN_VALUE / 2

        /** The next lower quality worth taking, or null: below 480p a picture isn't worth the evenness. */
        fun lower(heights: List<Int>, now: Int): Int? = heights.filter { it in 480 until now }.maxOrNull()
    }
}
