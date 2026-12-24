package com.streamtube.app

import android.content.Context
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.luminance
import androidx.test.core.app.ApplicationProvider
import com.streamtube.app.data.prefs.AppSettings
import com.streamtube.app.data.services.LrcEntry
import com.streamtube.app.data.services.Lyrics
import com.streamtube.app.data.ytdlp.DownloadFormat
import com.streamtube.app.data.ytdlp.DownloadPlan
import com.streamtube.app.download.Folders
import com.streamtube.app.download.RangeFetch
import com.streamtube.app.ui.components.GlassLook
import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.io.File
import java.io.IOException
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong

@RunWith(RobolectricTestRunner::class)
class DownloadsAndLyricsTest {
    private val context: Context get() = ApplicationProvider.getApplicationContext()
    private val data = ByteArray(1_000_003) { (it * 31 % 251).toByte() }

    /** A server that hands out parts of [data]; [broken] may answer a request its own way. */
    private fun server(broken: (Int, Int, Int) -> Pair<Int, ByteArray>? = { _, _, _ -> null }): Pair<OkHttpClient, AtomicInteger> {
        val asked = AtomicInteger()
        return OkHttpClient.Builder().addInterceptor { chain ->
            val n = asked.incrementAndGet()
            val (from, to) = Regex("bytes=(\\d+)-(\\d+)").find(chain.request().header("Range")!!)!!.destructured.let { (a, b) -> a.toInt() to b.toInt() }
            val (code, body) = broken(n, from, to) ?: (206 to data.copyOfRange(from, to + 1))
            Response.Builder().request(chain.request()).protocol(Protocol.HTTP_1_1).code(code).message("").body(body.toResponseBody()).build()
        }.build() to asked
    }

    private fun fetch(client: OkHttpClient): Pair<ByteArray, Long> = runBlocking {
        val out = File.createTempFile("part", null)
        val most = AtomicLong()
        RangeFetch.fetch(client, "https://example.com/v", data.size.toLong(), out, connections = 4, chunk = 100_000) { most.accumulateAndGet(it, ::maxOf) }
        out.readBytes().also { out.delete() } to most.get()
    }

    @Test fun partsMakeTheWholeFile() {
        val (client, asked) = server()
        val (got, progress) = fetch(client)
        assertArrayEquals(data, got)
        assertEquals(data.size.toLong(), progress)
        assertEquals(11, asked.get())
    }

    @Test fun aPartCutShortGoesOnWhereItStopped() {
        val (client, _) = server { n, from, to -> if (n % 3 == 0 && to - from > 10) 206 to data.copyOfRange(from, from + (to - from) / 2) else null }
        assertArrayEquals(data, fetch(client).first)
    }

    @Test fun aBusyServerIsAskedAgainButARefusalIsNot() {
        val (busy, _) = server { n, _, _ -> if (n == 2) 503 to ByteArray(0) else null }
        assertArrayEquals(data, fetch(busy).first)
        val (refuses, asked) = server { _, _, _ -> 403 to ByteArray(0) }
        assertThrows(IOException::class.java) { fetch(refuses) }
        assertTrue(asked.get() <= RangeFetch.CONNECTIONS)
    }

    @Test fun aServerWithoutPartsIsNoticed() {
        val (client, _) = server { _, _, _ -> 200 to data }
        assertThrows(IOException::class.java) { fetch(client) }
    }

    @Test fun foldersHaveReadableNames() {
        assertEquals("SD card › Videos › Trips", Folders.describe("SD card", "Videos/Trips"))
        assertEquals("Phone storage", Folders.describe("Phone storage", ""))
        val tree = "content://com.android.externalstorage.documents/tree/"
        assertEquals("Phone storage › Movies › BBM", Folders.name(context, tree + "primary%3AMovies%2FBBM"))
        assertEquals("SD card › Videos", Folders.name(context, tree + "1A2B-3C4D%3AVideos"))
        assertEquals("Chosen folder", Folders.name(context, "nonsense"))
        assertFalse(Folders.usable(context, tree + "primary%3AMovies"))
        assertFalse(Folders.usable(context, ""))
    }

    @Test fun oneTapUsesTheSettings() {
        assertEquals(DownloadPlan(DownloadFormat.Best, 2160, subtitles = true), DownloadPlan.usual(AppSettings(dlFormat = "best", dlQuality = 2160, dlSubtitles = true)))
        assertEquals(DownloadFormat.M4a, DownloadPlan.usual(AppSettings(dlFormat = "best", dlAudioOnly = true)).format)
    }

    @Test fun timedLyrics() {
        val cues = Lyrics.parse("[ar:Someone]\n[00:12.50]First\n[00:15.00]\n[00:20.1][01:00.123]Again\n", 90_000)
        assertEquals(listOf("First", "Again", "Again"), cues.map { it.text })
        assertEquals(listOf(12_500L, 20_100L, 60_123L), cues.map { it.startMs })
        assertEquals(15_000L, cues[0].endMs)
        assertEquals(90_000L, cues[2].endMs)
    }

    @Test fun songsOutOfTitles() {
        assertEquals("Queen" to "Bohemian Rhapsody", Lyrics.guess("Queen – Bohemian Rhapsody (Official Video Remastered)", "Queen Official"))
        assertEquals("Adele" to "Hello", Lyrics.guess("Hello", "AdeleVEVO"))
        assertEquals("Muse" to "Exogenesis - Part 1", Lyrics.guess("Exogenesis - Part 1", "Muse - Topic"))
        assertEquals("A" to "B", Lyrics.guess("A - B ft. C [4K] | Album", "X"))
    }

    @Test fun lyricsOfTheRightLength() {
        val other = LrcEntry("Song", "Band", 300.0, syncedLyrics = "[00:01.00]live", plainLyrics = "live")
        val right = LrcEntry("Song", "Band", 201.0, syncedLyrics = "[00:01.00]studio", plainLyrics = "studio")
        assertEquals("studio", Lyrics.best(listOf(other, right), 200)!!.cues.single().text)
        val untimed = Lyrics.best(listOf(other), 200)!!
        assertTrue(untimed.cues.isEmpty())
        assertEquals("live", untimed.plain)
        assertNull(Lyrics.best(listOf(LrcEntry(instrumental = true, plainLyrics = "x")), 200))
        assertNull(Lyrics.best(emptyList(), 200))
    }

    /** WCAG asks 4.5:1 for small text. The worst thing behind the glass is pure white (dark theme) or black (light). */
    @Test fun textOnGlassIsReadable() {
        fun contrast(a: Color, b: Color): Float { val (x, y) = listOf(a.luminance(), b.luminance()).sortedDescending(); return (x + 0.05f) / (y + 0.05f) }
        for (base in listOf(Color(0xFF121212), Color(0xFF212121))) {
            val glass = base.copy(alpha = GlassLook.TINT).compositeOver(Color.White)
            assertTrue("dark ${contrast(GlassLook.secondaryText(true), glass)}", contrast(GlassLook.secondaryText(true), glass) >= 4.5f)
        }
        val light = Color(0xFFF2F2F2).copy(alpha = GlassLook.TINT).compositeOver(Color.Black)
        assertTrue("light ${contrast(GlassLook.secondaryText(false), light)}", contrast(GlassLook.secondaryText(false), light) >= 4.5f)
    }
}
