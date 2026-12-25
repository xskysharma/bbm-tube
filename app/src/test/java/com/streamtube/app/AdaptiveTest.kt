package com.streamtube.app

import androidx.compose.ui.unit.dp
import com.streamtube.app.data.db.DownloadEntity
import com.streamtube.app.download.RangeFetch
import com.streamtube.app.download.SpeedMeter
import com.streamtube.app.ui.Adaptive
import com.streamtube.app.ui.components.Posters
import com.streamtube.app.ui.screens.downloads.DownloadFilter
import com.streamtube.app.ui.screens.downloads.DownloadSort
import com.streamtube.app.ui.screens.downloads.groupDownloads
import com.streamtube.app.ui.screens.downloads.timeLeft
import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.io.File
import java.io.IOException
import java.util.concurrent.atomic.AtomicInteger

@RunWith(RobolectricTestRunner::class)
class AdaptiveTest {
    @Test fun theWatchPageSplitsOnlyWhenWide() {
        assertFalse("phone", Adaptive.watchBeside(411.dp, 891.dp))
        assertFalse("flip cover", Adaptive.watchBeside(360.dp, 380.dp))
        assertFalse("open fold", Adaptive.watchBeside(748.dp, 832.dp))
        assertFalse("tablet upright", Adaptive.watchBeside(800.dp, 1280.dp))
        assertTrue("passport fold", Adaptive.watchBeside(900.dp, 680.dp))
        assertTrue("tablet", Adaptive.watchBeside(1280.dp, 800.dp))
        assertTrue(Adaptive.watchSplits(800.dp, 1280.dp) && Adaptive.watchSplits(748.dp, 832.dp))
        assertFalse(Adaptive.watchSplits(411.dp, 891.dp) || Adaptive.watchSplits(1280.dp, 800.dp))
        for (w in listOf(700, 748, 800, 1024)) assertTrue(w.dp - Adaptive.splitVideoWidth(w.dp) >= 269.dp)
        for ((w, h) in listOf(900 to 680, 1280 to 800, 960 to 540, 1920 to 1080, 900 to 400)) {
            val v = Adaptive.watchVideoWidth(w.dp, h.dp)
            assertTrue("$w x $h leaves room for related videos", w.dp - v >= 270.dp)
            assertTrue("$w x $h leaves room under the video", h.dp - v * 9f / 16f >= 130.dp)
        }
    }

    @Test fun theBarMakesRoomForTheMiniPlayer() {
        for (w in listOf(700, 800, 900, 1024, 1280, 1920)) for (side in listOf(-1, 1)) {
            if (!Adaptive.miniBesideBar(w.dp, 320.dp)) continue
            val bar = Adaptive.bar(w.dp, 320.dp, side)
            val left = (w.dp - bar.width) / 2 + bar.shift
            val right = left + bar.width
            assertTrue("$w $side on screen", left >= 13.dp && right <= w.dp - 13.dp)
            // The mini player sits 10 dp from its edge.
            if (side == 1) assertTrue("$w", right <= w.dp - 330.dp) else assertTrue("$w", left >= 330.dp)
        }
        assertFalse(Adaptive.miniBesideBar(411.dp, 205.dp))
        assertEquals(0.dp, Adaptive.bar(1280.dp, 320.dp, 0).shift)
        assertTrue("it shifts to the left", Adaptive.bar(1280.dp, 320.dp, 1).shift < (-100).dp)
    }

    @Test fun postersAskForTheLargestPicture() {
        val small = "https://i.ytimg.com/vi/dQw4w9WgXcQ/hq720.jpg?sqp=-oaymwEcCNAFEJQDSFXyq4qpAw4IARUAAIhCGAFwAcABBg==&rs=AOn4"
        assertEquals("https://i.ytimg.com/vi/dQw4w9WgXcQ/maxresdefault.jpg", Posters.candidates(small, 1400).first())
        assertEquals("a card on a phone gets the large one too", "https://i.ytimg.com/vi/dQw4w9WgXcQ/maxresdefault.jpg", Posters.candidates(small, 500).first())
        assertEquals("https://i.ytimg.com/vi/dQw4w9WgXcQ/hq720.jpg", Posters.candidates(small, 400).first())
        assertEquals(listOf(small), Posters.candidates(small, 200))
        assertEquals("the list's own picture is the last resort", small, Posters.candidates(small, 1400).last())
        assertEquals("https://i.ytimg.com/vi/dQw4w9WgXcQ/maxresdefault_live.jpg", Posters.candidates("https://i.ytimg.com/vi/dQw4w9WgXcQ/hqdefault_live.jpg", 1400).first())
        for (other in listOf("https://i.ytimg.com/vi/dQw4w9WgXcQ/oar2.jpg", "https://yt3.ggpht.com/abc=s88", "")) assertEquals(listOf(other), Posters.candidates(other, 1400))
        Posters.gone("https://i.ytimg.com/vi/jNQXAC9IVRw/maxresdefault.jpg")
        assertEquals("https://i.ytimg.com/vi/jNQXAC9IVRw/hq720.jpg", Posters.candidates("https://i.ytimg.com/vi/jNQXAC9IVRw/hqdefault.jpg", 1400).first())
    }

    private fun row(id: Long, status: String, title: String = "t$id", bytes: Long = 0, audio: Boolean = false) =
        DownloadEntity(id, "v$id", title, "channel", "", 10, audio, "720p", status, totalBytes = bytes, createdAt = id)

    @Test fun downloadsFallIntoGroups() {
        val all = listOf(row(1, "done", "Beta", 5), row(2, "failed"), row(3, "waiting"), row(4, "running"), row(5, "done", "alpha", 9, audio = true), row(6, "paused"))
        val g = groupDownloads(all, DownloadFilter.All, DownloadSort.Newest, "")
        assertEquals(listOf(4L, 3L, 6L), g.active.map { it.id })
        assertEquals(listOf(2L), g.failed.map { it.id })
        assertEquals(listOf(5L, 1L), g.done.map { it.id })
        assertEquals(listOf(5L, 1L), groupDownloads(all, DownloadFilter.All, DownloadSort.Title, "").done.map { it.id })
        assertEquals(listOf(1L), groupDownloads(all, DownloadFilter.Videos, DownloadSort.Largest, "").done.map { it.id })
        assertTrue(groupDownloads(all, DownloadFilter.All, DownloadSort.Newest, "nothing like it").isEmpty)
    }

    @Test fun speedAndTimeLeft() {
        val m = SpeedMeter()
        assertEquals(-1L, m.add(0, 10_000, 1_000).secondsLeft)
        val p = m.add(1_000, 10_000, 2_000)
        assertEquals(1_000L, p.bytesPerSec)
        assertEquals(9L, p.secondsLeft)
        assertEquals((3.2 * 1024 * 1024).toLong(), SpeedMeter.read("[download]  42.0% of 10.00MiB at 3.20MiB/s ETA 00:05"))
        assertNull(SpeedMeter.read("[Merger] Merging formats"))
        assertEquals("2 min left", timeLeft(100))
        assertEquals("1 h 5 min left", timeLeft(3_900))
    }

    @Test fun aPausedFileGoesOnWithWhatItLacks() {
        val data = ByteArray(1_000_003) { (it * 31 % 251).toByte() }
        val asked = AtomicInteger()
        fun client(stopAfter: Int) = OkHttpClient.Builder().addInterceptor { chain ->
            if (asked.incrementAndGet() > stopAfter) throw IOException("offline")
            val (a, b) = Regex("bytes=(\\d+)-(\\d+)").find(chain.request().header("Range")!!)!!.destructured
            Response.Builder().request(chain.request()).protocol(Protocol.HTTP_1_1).code(206).message("").body(data.copyOfRange(a.toInt(), b.toInt() + 1).toResponseBody()).build()
        }.build()
        val dir = File.createTempFile("download", null).apply { delete(); mkdirs() }
        val out = File(dir, "part0")
        suspend fun fetch(c: OkHttpClient, got: (Long) -> Unit = {}) = RangeFetch.fetch(c, "https://example.com/v", data.size.toLong(), out, connections = 2, chunk = 100_000) { got(it) }
        assertTrue(runCatching { runBlocking { fetch(client(6)) } }.isFailure)
        asked.set(0)
        var first = -1L
        runBlocking { fetch(client(100)) { if (first < 0) first = it } }
        assertArrayEquals(data, out.readBytes())
        assertEquals("the six parts it had aren't fetched again", 5, asked.get())
        assertEquals(600_000L, first)
        dir.deleteRecursively()
    }

    @Test fun webPagesCanOnlyOpenYouTubeLinks() {
        for (ok in listOf("https://www.youtube.com/watch?v=x", "https://youtu.be/x", "http://m.youtube.com/x")) assertTrue(ok, MainActivity.isYouTubeLink(ok))
        for (bad in listOf("https://192.168.1.1/admin", "https://evil.example/?youtube.com", "https://youtube.com.evil.example/", "https://notyoutube.com/", "file:///data", "javascript:alert(1)")) assertFalse(bad, MainActivity.isYouTubeLink(bad))
    }
}
