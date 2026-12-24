package com.streamtube.app.data.services

import com.streamtube.app.data.captions.Cue
import com.streamtube.app.data.net.Http
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.Request
import kotlin.math.abs

/** The words of a song; [cues] is empty when nobody has timed them yet. */
data class SongLyrics(val track: String, val artist: String, val cues: List<Cue>, val plain: String)

@Serializable
internal data class LrcEntry(
    val trackName: String = "", val artistName: String = "", val duration: Double = 0.0,
    val instrumental: Boolean = false, val plainLyrics: String? = null, val syncedLyrics: String? = null,
)

/** Lyrics from LRCLIB, a free community library. It is only asked when the lyrics are opened. */
object Lyrics {
    suspend fun find(title: String, channel: String, durationSec: Long): SongLyrics? = withContext(Dispatchers.IO) {
        val (artist, song) = guess(title, channel)
        search("$artist $song".trim(), durationSec) ?: if (artist.isEmpty()) null else search(song, durationSec, artist)
    }

    private fun search(query: String, durationSec: Long, artist: String? = null): SongLyrics? {
        val url = "https://lrclib.net/api/search".toHttpUrl().newBuilder().addQueryParameter("q", query).build()
        val text = Http.client.newCall(Request.Builder().url(url).header("User-Agent", "BBM-Tube").build()).execute().use { r ->
            if (!r.isSuccessful) throw java.io.IOException("LRCLIB answered HTTP ${r.code}")
            r.body.string()
        }
        return best(json.decodeFromString<List<LrcEntry>>(text).filter { artist == null || it.artistName.contains(artist, true) }, durationSec)
    }

    /** Timed words of about the right length first: another version of the song would drift away from the sound. */
    internal fun best(found: List<LrcEntry>, durationSec: Long): SongLyrics? {
        fun off(e: LrcEntry) = abs(e.duration - durationSec)
        val words = found.filter { !it.instrumental }
        val timed = words.filter { !it.syncedLyrics.isNullOrBlank() && (durationSec <= 0 || off(it) <= 4) }.minByOrNull(::off)
        val e = timed ?: words.filter { !it.plainLyrics.isNullOrBlank() }.minByOrNull(::off) ?: return null
        val cues = if (timed != null) parse(e.syncedLyrics.orEmpty(), (e.duration * 1000).toLong()) else emptyList()
        return SongLyrics(e.trackName, e.artistName, cues, e.plainLyrics ?: cues.joinToString("\n") { it.text })
    }

    private val STAMP = Regex("""\[(\d{1,3}):(\d{1,2})(?:[.:](\d{1,3}))?]""")

    /** LRC text: "[01:02.50]words", sometimes with several times before the same line. */
    internal fun parse(lrc: String, durationMs: Long): List<Cue> {
        val lines = lrc.lines().flatMap { line ->
            val text = line.replace(STAMP, "").trim()
            STAMP.findAll(line).map { m ->
                val (min, sec, part) = m.destructured
                (min.toLong() * 60 + sec.toLong()) * 1000 + part.padEnd(3, '0').take(3).ifBlank { "0" }.toLong() to text
            }
        }.sortedBy { it.first }
        // An empty line marks a break in the singing: it ends the line before it.
        return lines.mapIndexedNotNull { i, (start, text) ->
            if (text.isEmpty()) null else Cue(start, lines.getOrNull(i + 1)?.first ?: maxOf(durationMs, start + 5000), text)
        }
    }

    private val NOISE = Regex("""\s*[(\[{][^)\]}]*(official|video|audio|lyric|visuali[sz]er|remaster|\bhd\b|\b4k\b|\bhq\b|\bm/?v\b)[^)\]}]*[)\]}]""", RegexOption.IGNORE_CASE)
    private val FEATURED = Regex("""\s*[(\[]?\b(feat|ft)\.?\s[^)\]]*[)\]]?""", RegexOption.IGNORE_CASE)

    /** Artist and song out of a video's title and channel. */
    internal fun guess(title: String, channel: String): Pair<String, String> {
        val clean = title.replace(NOISE, "").replace(FEATURED, "").substringBefore(" | ").trim()
        val parts = clean.split(Regex("\\s[-–—]\\s"), limit = 2)
        val by = channel.removeSuffix(" - Topic").replace(Regex("(?i)vevo$"), "").trim()
        // An auto-made "Topic" channel has just the song in the title, dashes and all.
        return if (parts.size == 2 && !channel.endsWith(" - Topic")) parts[0].trim() to parts[1].trim().trim('"', '“', '”') else by to clean
    }
}
