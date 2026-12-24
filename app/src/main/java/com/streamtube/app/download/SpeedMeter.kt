package com.streamtube.app.download

/** How fast a download goes, and how long it still needs (-1: not known yet). */
data class Pace(val bytesPerSec: Long, val secondsLeft: Long)

/** Evens out the speed of a download, so the number shown doesn't jump about. */
class SpeedMeter(private val smooth: Double = 0.3) {
    private var lastBytes = -1L
    private var lastAt = 0L
    private var speed = 0.0

    fun add(bytes: Long, total: Long, nowMs: Long): Pace {
        val passed = nowMs - lastAt
        if (lastBytes in 0..bytes && passed > 0) {
            val now = (bytes - lastBytes) * 1000.0 / passed
            speed = if (speed <= 0.0) now else speed + (now - speed) * smooth
        }
        lastBytes = bytes
        lastAt = nowMs
        val left = if (speed >= 1.0 && total > bytes) ((total - bytes) / speed).toLong() else -1L
        return Pace(speed.toLong(), left)
    }

    companion object {
        private val LINE = Regex("at\\s+([\\d.]+)([KMG]?)(i?)B/s")

        /** The speed in one of yt-dlp's progress lines, such as "42.0% of 10.00MiB at 3.20MiB/s ETA 00:05". */
        fun read(line: String): Long? {
            val (number, unit, binary) = LINE.find(line)?.destructured ?: return null
            val step = if (binary.isEmpty()) 1000.0 else 1024.0
            val times = when (unit) { "K" -> step; "M" -> step * step; "G" -> step * step * step; else -> 1.0 }
            return ((number.toDoubleOrNull() ?: return null) * times).toLong()
        }
    }
}
