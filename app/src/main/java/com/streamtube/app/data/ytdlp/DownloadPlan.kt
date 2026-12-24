package com.streamtube.app.data.ytdlp

import com.streamtube.app.data.prefs.AppSettings
import com.yausername.youtubedl_android.YoutubeDLRequest

/** The kinds of file a download can make. */
enum class DownloadFormat(val key: String, val label: String, val detail: String, val audio: Boolean, val ext: String, val mime: String) {
    Best("best", "Best quality", "AV1 or VP9 up to 8K with Opus sound (MKV)", false, "mkv", "video/x-matroska"),
    Mp4("mp4", "MP4", "H.264 up to 1080p, AV1 above. Plays everywhere", false, "mp4", "video/mp4"),
    M4a("m4a", "M4A audio", "The original AAC sound, no re-encoding", true, "m4a", "audio/mp4"),
    Opus("opus", "Opus audio", "The best sound YouTube has, no re-encoding", true, "opus", "audio/ogg"),
    Mp3("mp3", "MP3 audio", "For car stereos and older players", true, "mp3", "audio/mpeg");

    companion object {
        fun of(key: String?) = entries.firstOrNull { it.key == key } ?: Mp4
    }
}

/** Everything the user picked for one download. */
data class DownloadPlan(
    val format: DownloadFormat = DownloadFormat.Mp4,
    val height: Int = 1080,
    val subtitles: Boolean = false,
    val cutSponsors: Boolean = false,
    val embedArt: Boolean = true,
) {
    /** The yt-dlp options that make this file, as option to value (null for a switch). */
    fun options(outputTemplate: String, sbServer: String): List<Pair<String, String?>> = buildList {
        add("--no-playlist" to null)
        add("--no-mtime" to null)
        add("--newline" to null)
        add("--retries" to "10")
        add("--fragment-retries" to "10")
        add("--concurrent-fragments" to "4")
        add("-o" to outputTemplate)
        when (format) {
            // "res" is the shorter side, so vertical videos count like YouTube counts them.
            DownloadFormat.Best -> {
                add("-f" to "bv*+ba/b")
                add("-S" to "res:$height,fps")
                add("--merge-output-format" to "mkv")
                add("--remux-video" to "mkv")
            }
            DownloadFormat.Mp4 -> {
                add("-f" to "bv*+ba/b")
                // H.264 stops at 1080p on YouTube: above that, the AV1 version is the one MP4 can hold.
                add("-S" to if (height <= 1080) "res:$height,vcodec:h264,fps,acodec:aac" else "res:$height,ext:mp4:m4a,fps")
                add("--merge-output-format" to "mp4")
                add("--remux-video" to "mp4")
            }
            DownloadFormat.M4a, DownloadFormat.Opus, DownloadFormat.Mp3 -> {
                add("-f" to when (format) {
                    DownloadFormat.M4a -> "ba[ext=m4a]/ba/b"
                    DownloadFormat.Opus -> "ba[acodec=opus]/ba/b"
                    else -> "ba/b"
                })
                add("-x" to null)
                add("--audio-format" to format.key)
                if (format == DownloadFormat.Mp3) add("--audio-quality" to "0")
            }
        }
        add("--embed-metadata" to null)
        if (!format.audio) add("--embed-chapters" to null)
        if (embedArt) {
            add("--embed-thumbnail" to null)
            add("--convert-thumbnails" to "jpg")
        }
        if (subtitles && !format.audio) {
            add("--write-subs" to null)
            add("--write-auto-subs" to null)
            add("--sub-langs" to "en,en-US,en-GB,.*-orig,-live_chat")
            add("--embed-subs" to null)
        }
        if (cutSponsors) {
            add("--sponsorblock-remove" to "sponsor,selfpromo,interaction")
            add("--sponsorblock-api" to sbServer)
        }
    }

    fun encode() = listOf(format.key, height, subtitles, cutSponsors, embedArt).joinToString("|")

    /** Whether the built-in downloader can make this file: H.264 or AAC as YouTube has it, untouched. */
    val simple: Boolean get() = !cutSponsors && !(subtitles && !format.audio) &&
        (format == DownloadFormat.M4a || format == DownloadFormat.Mp4 && height <= 1080)

    companion object {
        /** What the settings ask for, for downloads that start without a question. */
        fun usual(s: AppSettings) = DownloadPlan(
            if (s.dlAudioOnly) DownloadFormat.M4a else DownloadFormat.of(s.dlFormat), s.dlQuality, s.dlSubtitles, s.dlCutSponsors,
        )

        fun decode(text: String): DownloadPlan? {
            val p = text.split('|')
            if (p.size != 5) return null
            return DownloadPlan(DownloadFormat.of(p[0]), p[1].toIntOrNull() ?: 1080, p[2] == "true", p[3] == "true", p[4] == "true")
        }

        fun apply(request: YoutubeDLRequest, options: List<Pair<String, String?>>) {
            for ((name, value) in options) if (value == null) request.addOption(name) else request.addOption(name, value)
        }
    }
}
