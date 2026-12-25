package com.streamtube.app

import androidx.test.core.app.ApplicationProvider
import com.streamtube.app.data.db.DownloadEntity
import com.streamtube.app.data.db.HistoryEntry
import com.streamtube.app.data.model.PagedResult
import com.streamtube.app.data.prefs.K
import com.streamtube.app.ui.Pager
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.schabi.newpipe.extractor.Page
import java.io.IOException

/** Faults of 2.0.0 that must not come back. */
@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ReturnTest {
    private val c get() = ApplicationProvider.getApplicationContext<StreamTubeApp>().container

    /** A refresh that failed while more was loading left the list waiting for ever. */
    @Test fun aFailedRefreshDoesNotStopTheList() = runTest {
        var offline = false
        var hold: CompletableDeferred<Unit>? = CompletableDeferred()
        val pager = Pager(this, first = { if (offline) throw IOException("off") else PagedResult(listOf(1, 2), Page("https://x/2")) }, more = { hold?.await(); PagedResult(listOf(3), null) })
        pager.load(); advanceUntilIdle()
        pager.loadMore(); testScheduler.runCurrent()
        assertTrue(pager.state.value.loadingMore)
        offline = true; pager.load(refresh = true); advanceUntilIdle()
        assertFalse(pager.state.value.loadingMore)
        assertEquals(listOf(1, 2), pager.state.value.items)
        hold = null; pager.loadMore(); advanceUntilIdle()
        assertEquals(listOf(1, 2, 3), pager.state.value.items)
    }

    @Test fun retryingManyKeepsTheLine() = runBlocking {
        val dao = c.db.downloads()
        repeat(6) { dao.insert(DownloadEntity(videoId = "v$it", title = "t$it", channelName = "", thumbnail = "", durationSec = 1, audioOnly = false, qualityLabel = "", status = DownloadEntity.FAILED)) }
        dao.all().first().forEach { c.downloads.retry(it) }
        val now = dao.all().first()
        assertTrue("too many at once: ${now.map { it.status }}", now.count { it.status == DownloadEntity.QUEUED || it.status == DownloadEntity.RUNNING } <= 2)
        assertTrue(now.none { it.status == DownloadEntity.FAILED })
        now.forEach { c.downloads.delete(it) }
    }

    @Test fun watchedVideosAndUnfinishedOnes() = runBlocking {
        fun h(id: String, at: Long, pos: Long) = HistoryEntry(videoId = id, title = id, channelName = "", channelUrl = "", thumbnail = "", durationSec = 100, watchedAt = at, positionMs = pos)
        c.db.history().clear()
        listOf(h("start", 1, 1_000), h("half", 2, 50_000), h("late", 3, 90_000), h("done", 4, 99_000)).forEach { c.db.history().upsert(it) }
        assertEquals(listOf("late", "half"), c.library.unfinished.first().map { it.id })
        val s = c.settings.current
        assertEquals(emptySet<String>(), c.library.hiddenWatched(kotlinx.coroutines.flow.flowOf(s.copy(hideWatched = false))).first())
        assertEquals(setOf("start", "half", "late", "done"), c.library.hiddenWatched(kotlinx.coroutines.flow.flowOf(s.copy(hideWatched = true))).first())
        c.db.history().clear()
    }
}
