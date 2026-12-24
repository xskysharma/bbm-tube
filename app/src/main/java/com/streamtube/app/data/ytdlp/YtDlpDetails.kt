package com.streamtube.app.data.ytdlp

import com.streamtube.app.data.innertube.J
import com.streamtube.app.data.innertube.J.get
import com.streamtube.app.data.model.CaptionTrack
import com.streamtube.app.data.model.Chapter
import com.streamtube.app.data.model.MediaStream
import com.streamtube.app.data.model.VideoDetails
import com.streamtube.app.data.model.VideoItem
import com.streamtube.app.data.net.Http
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import okhttp3.Request

/** Turns yt-dlp's JSON into the same [VideoDetails] the built-in extractor produces. */
object YtDlpDetails {

    suspend fun load(engine: YtDlp, id: String): VideoDetails {
        val d = parse(id, engine.info("https://www.youtube.com/watch?v=$id"))
        return d.copy(videoStreams = withIndexes(d.videoStreams), audioStreams = withIndexes(d.audioStreams))
    }

    internal fun parse(id: String, r: JsonElement): VideoDetails {
        val formats = J.arr(r["formats"])
        val direct = formats.filter { J.str(it["protocol"]) == "https" && J.str(it["url"]) != null && J.bool(it["has_drm"]) != true }
        fun vcodec(f: JsonElement) = J.str(f["vcodec"])?.takeIf { it != "none" }
        fun acodec(f: JsonElement) = J.str(f["acodec"])?.takeIf { it != "none" }
        val live = J.str(r["live_status"]) == "is_live"
        fun manifests(protocol: String) = formats.filter { J.str(it["protocol"])?.startsWith(protocol) == true }.mapNotNull { J.str(it["manifest_url"]) }.distinct()
        return VideoDetails(
            id = id,
            title = J.str(r["title"]).orEmpty(),
            description = J.str(r["description"]).orEmpty(),
            descriptionIsHtml = false,
            channelName = J.str(r["channel"]) ?: J.str(r["uploader"]).orEmpty(),
            channelUrl = J.str(r["channel_url"]).orEmpty(),
            channelAvatar = null,
            channelSubscribers = J.long(r["channel_follower_count"]) ?: -1,
            channelVerified = J.bool(r["channel_is_verified"]) == true,
            viewCount = J.long(r["view_count"]) ?: -1,
            likeCount = J.long(r["like_count"]) ?: -1,
            uploadedText = null,
            uploadedAt = J.long(r["timestamp"])?.times(1000),
            durationSec = J.double(r["duration"])?.toLong() ?: 0,
            thumbnail = J.str(r["thumbnail"]) ?: VideoItem.thumbnailFor(id),
            isLive = live,
            isShort = false,
            hlsUrl = furthestBack(manifests("m3u8")),
            dashUrl = manifests("http_dash_segments").firstOrNull().takeIf { live },
            // Only MP4: its index is easy to find, and it carries H.264 up to 1080p and AV1 above.
            videoStreams = direct.filter { vcodec(it) != null && acodec(it) == null && J.str(it["ext"]) == "mp4" }.mapNotNull(::stream),
            audioStreams = direct.filter { vcodec(it) == null && acodec(it) != null && J.str(it["ext"]) == "m4a" }.mapNotNull(::stream),
            muxedStreams = direct.filter { vcodec(it) != null && acodec(it) != null }.mapNotNull(::stream),
            chapters = J.arr(r["chapters"]).mapNotNull { c ->
                Chapter(J.str(c["title"]) ?: return@mapNotNull null, J.double(c["start_time"])?.toLong() ?: 0, null)
            },
            captions = captions(r["subtitles"], auto = false) + captions(r["automatic_captions"], auto = true),
            storyboards = emptyList(),
            related = emptyList(),
            tags = J.arr(r["tags"]).mapNotNull { J.str(it) },
            category = J.arr(r["categories"]).firstNotNullOfOrNull { J.str(it) },
            license = J.str(r["license"]),
            ageLimit = J.long(r["age_limit"])?.toInt() ?: 0,
        )
    }

    /** YouTube hands out HLS playlists that keep 30 seconds and ones that keep an hour. */
    internal fun furthestBack(urls: List<String>): String? =
        urls.maxByOrNull { Regex("/playlist_duration/(\\d+)").find(it)?.groupValues?.get(1)?.toLongOrNull() ?: 0 }

    private fun stream(f: JsonElement): MediaStream? {
        val url = J.str(f["url"]) ?: return null
        val video = J.str(f["vcodec"])?.takeIf { it != "none" }
        val audio = J.str(f["acodec"])?.takeIf { it != "none" }
        val preference = J.long(f["language_preference"]) ?: -1
        return MediaStream(
            url = url,
            itag = J.str(f["format_id"])?.takeWhile(Char::isDigit)?.toIntOrNull() ?: return null,
            mimeType = if (video != null) "video/mp4" else "audio/mp4",
            codec = video ?: audio ?: return null,
            bitrate = ((J.double(f["tbr"]) ?: 0.0) * 1000).toInt(),
            width = J.long(f["width"])?.toInt() ?: 0,
            height = J.long(f["height"])?.toInt() ?: 0,
            fps = J.double(f["fps"])?.toInt() ?: 0,
            qualityLabel = J.str(f["format_note"]).orEmpty(),
            contentLength = J.long(f["filesize"]) ?: -1,
            audioSampleRate = J.long(f["asr"])?.toInt() ?: 44100,
            audioChannels = J.long(f["audio_channels"])?.toInt() ?: 2,
            audioTrackId = J.str(f["language"]),
            // yt-dlp marks the original track 10 and an unknown one -1; dubs sit below.
            isOriginalAudio = preference >= 5 || preference == -1L,
            isDescriptiveAudio = preference == -10L,
            language = J.str(f["language"]),
        )
    }

    private fun captions(node: JsonElement?, auto: Boolean): List<CaptionTrack> =
        (node as? JsonObject)?.entries.orEmpty().mapNotNull { (lang, tracks) ->
            if (lang == "live_chat") return@mapNotNull null
            // YouTube offers every auto caption machine-translated into 100+ languages: keep the spoken one.
            if (auto && !lang.endsWith("-orig")) return@mapNotNull null
            val vtt = J.arr(tracks).firstOrNull { J.str(it["ext"]) == "vtt" } ?: return@mapNotNull null
            val code = lang.removeSuffix("-orig")
            CaptionTrack(J.str(vtt["url"]) ?: return@mapNotNull null, code, J.str(vtt["name"])?.substringBefore(" (Original)") ?: code, auto, "text/vtt")
        }

    /** Finds where each MP4's header and segment index are, which adaptive playback needs. */
    private suspend fun withIndexes(list: List<MediaStream>): List<MediaStream> = coroutineScope {
        list.map { s -> async { runCatching { indexed(s) }.getOrDefault(s) } }.awaitAll()
    }

    private suspend fun indexed(s: MediaStream): MediaStream = withContext(Dispatchers.IO) {
        val req = Request.Builder().url(s.url).header("Range", "bytes=0-8191").header("User-Agent", Http.BROWSER_UA).build()
        val head = Http.mediaClient.newCall(req).execute().use { r -> if (r.isSuccessful) r.peekBody(8192).bytes() else return@withContext s }
        val i = Mp4Index.find(head) ?: return@withContext s
        s.copy(initStart = 0, initEnd = i.initEnd, indexStart = i.indexStart, indexEnd = i.indexEnd)
    }
}

/** Byte ranges (inclusive) of a fragmented MP4's initialisation part and its `sidx` box. */
data class Mp4Index(val initEnd: Int, val indexStart: Int, val indexEnd: Int) {
    companion object {
        fun find(head: ByteArray): Mp4Index? {
            var pos = 0L
            var moovEnd = -1L
            while (pos + 8 <= head.size) {
                val p = pos.toInt()
                val size = u32(head, p)
                val type = String(head, p + 4, 4, Charsets.ISO_8859_1)
                if (size < 8) return null
                when (type) {
                    "moov" -> moovEnd = pos + size
                    "sidx" -> return if (moovEnd in 1..pos) Mp4Index((moovEnd - 1).toInt(), p, (pos + size - 1).toInt()) else null
                    "moof", "mdat" -> return null
                }
                pos += size
            }
            return null
        }

        private fun u32(b: ByteArray, at: Int): Long =
            ((b[at].toLong() and 0xFF) shl 24) or ((b[at + 1].toLong() and 0xFF) shl 16) or ((b[at + 2].toLong() and 0xFF) shl 8) or (b[at + 3].toLong() and 0xFF)
    }
}
