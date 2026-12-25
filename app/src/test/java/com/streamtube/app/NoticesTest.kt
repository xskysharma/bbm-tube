package com.streamtube.app

import android.app.NotificationManager
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import androidx.test.core.app.ApplicationProvider
import com.streamtube.app.data.db.AppDatabase
import com.streamtube.app.data.db.Bell
import com.streamtube.app.data.db.DownloadEntity
import com.streamtube.app.data.model.VideoItem
import com.streamtube.app.data.notices.Notices
import com.streamtube.app.data.prefs.K
import com.streamtube.app.data.update.AppUpdater
import com.streamtube.app.ui.screens.notices.dayOf
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.async
import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.asResponseBody
import okio.Buffer
import okio.ForwardingSource
import okio.buffer
import org.json.JSONObject
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.io.File
import java.io.IOException
import java.security.MessageDigest

/** What the app tells the user, and how an update comes in the background. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class NoticesTest {
    private val app get() = ApplicationProvider.getApplicationContext<StreamTubeApp>()
    private val c get() = app.container
    private val shade get() = app.getSystemService(NotificationManager::class.java)
    private fun video(id: String, channel: String = "Channel", at: Long = 1_000) =
        VideoItem(id = id, title = "Video $id", channelName = channel, channelUrl = "https://www.youtube.com/channel/$channel", thumbnail = "", uploadedAt = at)

    @Before fun fresh() = alive {
        shadowOf(app).grantPermissions(android.Manifest.permission.POST_NOTIFICATIONS)
        c.db.notices().clear(); c.db.bells().clear()
        shade.cancelAll()
    }

    /** Runs [block] beside the main thread, which goes on with its own work meanwhile. */
    private fun alive(block: suspend () -> Unit) {
        val job = kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.Dispatchers.IO).async { block() }
        waitFor { job.isCompleted }
        runBlocking { job.await() }
    }

    private suspend fun until(ok: () -> Boolean) = kotlinx.coroutines.withTimeout(5_000) { while (!ok()) kotlinx.coroutines.delay(10) }

    private fun shown() = shade.activeNotifications.map { it.tag }.toSet()

    @Test fun eachVideoIsToldOnce() = alive {
        c.notices.videos(listOf(video("a") to "Channel"))
        assertEquals(setOf("v:a"), shown())
        val n = shade.activeNotifications.single().notification
        assertEquals(listOf("Watch later", "Download", "Mute channel"), n.actions.map { it.title.toString() })
        assertEquals("the channel is the sender", "Channel", n.extras.getCharSequence("android.title").toString())
        c.notices.read("v:a")
        assertTrue("reading it takes it out of the shade", shown().isEmpty())
        c.notices.videos(listOf(video("a") to "Channel", video("b") to "Other", video("c") to "Other"))
        assertEquals("the old one stays quiet, the new ones have a heading", setOf("v:b", "v:c", Notices.VIDEOS), shown())
        assertEquals(3, c.notices.all.first().size)
        assertEquals(2, c.notices.unread.first())
        c.notices.readAll()
        assertEquals(0, c.notices.unread.first()); assertTrue(shown().isEmpty())
    }

    @Test fun aKindThatIsOffIsOnlyListed() = alive {
        c.settings.set(K.noticeVideos, false); until { !c.settings.current.noticeVideos }
        c.notices.videos(listOf(video("q") to "Channel"))
        assertTrue(shown().isEmpty()); assertEquals(1, c.notices.all.first().size)
        c.settings.set(K.noticeVideos, true); until { c.settings.current.noticeVideos }
        val e = DownloadEntity(id = 7, videoId = "x", title = "A file", channelName = "", thumbnail = "", durationSec = 1, audioOnly = false, qualityLabel = "", status = DownloadEntity.FAILED)
        c.notices.download(e, false, "No room left")
        assertEquals(setOf("d:7"), shown())
        assertEquals("Try again", shade.activeNotifications.single().notification.actions.single().title.toString())
        c.notices.update("9.9.9", ready = false); c.notices.update("9.9.9", ready = false)
        assertEquals("Channel then file then version", listOf("update", "failed", "video"), c.notices.all.first().map { it.kind })
        c.notices.read("u:9.9.9"); c.notices.update("9.9.9", ready = false)
        assertTrue("the same news isn't new twice", c.db.notices().get("u:9.9.9")!!.seen)
        c.notices.update("9.9.9", ready = true)
        assertFalse(c.db.notices().get("u:9.9.9")!!.seen)
        c.notices.upToDate()
        assertEquals(2, c.notices.all.first().size)
    }

    private fun waitFor(ok: () -> Boolean) { val end = System.currentTimeMillis() + 30_000; while (!ok()) { check(System.currentTimeMillis() < end); shadowOf(android.os.Looper.getMainLooper()).idle(); Thread.sleep(10) } }

    @Test fun aBellThatIsOnKeepsItsPlace() = alive {
        val url = "https://www.youtube.com/channel/one"
        c.db.bells().upsert(Bell(url, "One", lastUploadAt = 42))
        c.library.subscribe(url, "One", null); c.library.subscribe("https://www.youtube.com/channel/two", "Two", null)
        assertEquals(2, c.bells.setAll(true))
        assertEquals("not told again from the start", 42L, c.db.bells().list().first { it.name == "One" }.lastUploadAt)
        assertEquals(2, c.db.bells().list().size)
        c.bells.setAll(false); assertTrue(c.db.bells().list().isEmpty())
    }

    @Test fun quietHoursAndDays() {
        assertTrue(Notices.quietAt(23, 22, 7)); assertTrue(Notices.quietAt(3, 22, 7)); assertFalse(Notices.quietAt(7, 22, 7)); assertFalse(Notices.quietAt(12, 22, 7))
        assertTrue(Notices.quietAt(13, 12, 14)); assertFalse(Notices.quietAt(14, 12, 14)); assertFalse(Notices.quietAt(5, 5, 5))
        val noon = java.util.Calendar.getInstance().apply { set(2026, 5, 15, 12, 0, 0) }.timeInMillis
        val h = 3_600_000L
        assertEquals(listOf("Today", "Yesterday", "Yesterday", "This week", "Earlier"), listOf(noon - 11 * h, noon - 13 * h, noon - 35 * h, noon - 60 * h, noon - 300 * h).map { dayOf(it, noon) })
    }

    /** Someone who comes from 2.0.0 keeps everything. */
    @Test fun theOldLibraryStays() = alive {
        val name = "from-2.0.0.db"
        val file = app.getDatabasePath(name).apply { parentFile!!.mkdirs(); delete() }
        val old = JSONObject(File("schemas/com.streamtube.app.data.db.AppDatabase/1.json").readText()).getJSONObject("database")
        SQLiteDatabase.openOrCreateDatabase(file, null).use { db ->
            val tables = old.getJSONArray("entities")
            for (i in 0 until tables.length()) tables.getJSONObject(i).let { t ->
                fun sql(o: JSONObject) = o.getString("createSql").replace("\${TABLE_NAME}", t.getString("tableName"))
                db.execSQL(sql(t))
                t.optJSONArray("indices")?.let { x -> for (k in 0 until x.length()) db.execSQL(sql(x.getJSONObject(k))) }
            }
            val setup = old.getJSONArray("setupQueries")
            for (i in 0 until setup.length()) db.execSQL(setup.getString(i))
            db.execSQL("INSERT INTO bells VALUES ('u', 'Kept', 5)")
            db.execSQL("INSERT INTO subscriptions (channelUrl, channelId, name, subscribedAt, lastRefreshed) VALUES ('u', 'id', 'Kept', 1, 1)")
            db.version = 1
        }
        val now = AppDatabase.build(app, name = name)
        try {
            assertEquals("Kept", now.bells().list().single().name)
            assertEquals("Kept", now.subscriptions().list().single().name)
            assertTrue(now.notices().all().first().isEmpty())
        } finally { now.close() }
    }

    // ---------------------------------------------------------------- the update's download

    private val file = ByteArray(900_000) { (it * 31 % 251).toByte() }
    private val sha = MessageDigest.getInstance("SHA-256").digest(file).joinToString("") { "%02x".format(it) }
    private val asked = mutableListOf<String?>()

    /** A server that breaks off after [cut] bytes of each answer. */
    private fun server(cut: Int = Int.MAX_VALUE, ranges: Boolean = true, code: Int = 0, bytes: ByteArray = file) = OkHttpClient.Builder().addInterceptor { chain ->
        val range = chain.request().header("Range"); asked += range
        val from = if (ranges) range?.removePrefix("bytes=")?.removeSuffix("-")?.toInt() ?: 0 else 0
        val part = Buffer().write(bytes, from, bytes.size - from)
        val body = object : ForwardingSource(part) {
            var left = cut.toLong()
            override fun read(sink: Buffer, byteCount: Long): Long { if (left <= 0) throw IOException("cut"); return super.read(sink, minOf(byteCount, left)).also { left -= it } }
        }
        Response.Builder().request(chain.request()).protocol(Protocol.HTTP_2).message("").code(if (code != 0) code else if (from > 0) 206 else 200)
            .apply { if (from > 0) header("Content-Range", "bytes $from-${bytes.size - 1}/${bytes.size}") }.body(body.buffer().asResponseBody(null, (bytes.size - from).toLong())).build()
    }.build()

    private fun pull(client: OkHttpClient, part: File, stopped: () -> Boolean = { false }) =
        runBlocking { AppUpdater.pull(client, "https://github.com/x/update.apk", file.size.toLong(), sha, part, stopped) { } }

    @Test fun aBrokenUpdateGoesOnWhereItStopped() {
        val part = File.createTempFile("update", ".part").apply { delete() }
        for (i in 1..2) try { pull(server(cut = 400_000), part); fail("cut $i") } catch (_: IOException) { }
        assertEquals(800_000L, part.length())
        pull(server(), part)
        assertArrayEquals(file, part.readBytes())
        assertEquals(listOf(null, "bytes=400000-", "bytes=800000-"), asked)
        asked.clear(); pull(server(), part)
        assertTrue("a whole file isn't asked for again", asked.isEmpty())
    }

    @Test fun aServerWithoutRangesStartsOverAndAWrongFileGoes() {
        val part = File.createTempFile("update", ".part").apply { writeBytes(file.copyOf(1000)) }
        pull(server(ranges = false), part); assertArrayEquals(file, part.readBytes())
        part.writeBytes(ByteArray(1000))
        try { pull(server(), part); fail() } catch (e: IllegalStateException) { assertTrue(e.message!!.contains("checksum")) }
        assertFalse(part.exists())
        try { pull(server(code = 404), part); fail() } catch (_: IllegalStateException) { }
        try { pull(server(code = 503), part); fail() } catch (_: IOException) { }
        try { pull(server(), part) { true }; fail() } catch (_: CancellationException) { }
        try { pull(server(bytes = file + file), part); fail() } catch (e: IllegalStateException) { assertNotNull(e.message) }
    }
}
