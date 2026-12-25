package com.streamtube.app

import com.streamtube.app.data.TimeToSpare
import com.streamtube.app.data.model.VideoItem
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class TimeToSpareTest {
    private fun v(id: Int, sec: Long, channel: String = "c$id", short: Boolean = false, live: Boolean = false) =
        VideoItem("v$id", "Video $id", channelName = channel, durationSec = sec, isShort = short, isLive = live)
    private val pool = listOf(613L, 245, 1890, 127, 904, 3605, 333, 71, 1440, 502, 208, 760, 95, 5400).mapIndexed { i, s -> v(i, s) }

    @Test fun neverRunsOverAndFillsNearlyAll() {
        for (minutes in listOf(5, 10, 15, 20, 30, 45, 60, 90, 180)) {
            val l = TimeToSpare.pick(pool, minutes)
            assertTrue("$minutes min ran over: ${l.seconds}", l.seconds <= minutes * 60)
            assertTrue("$minutes min is filled badly: ${l.seconds}", l.seconds >= minutes * 60 * 0.85)
            assertEquals(l.videos.distinctBy { it.id }, l.videos)
        }
    }

    @Test fun liveShortsAndSeenVideosStayOut() {
        val l = TimeToSpare.pick(listOf(v(1, 300, live = true), v(2, 50, short = true), v(3, 300), v(4, 0)), 10, progress = mapOf("v3" to 0.98f))
        assertTrue(l.videos.isEmpty())
    }

    @Test fun halfWatchedCountsForWhatIsLeft() {
        val l = TimeToSpare.pick(listOf(v(1, 1200)), 10, progress = mapOf("v1" to 0.5f))
        assertEquals(1, l.videos.size)
        assertEquals(600L, l.seconds)
    }

    @Test fun fasterPlaybackFitsMore() {
        assertTrue(TimeToSpare.pick(listOf(v(1, 1100)), 10).videos.isEmpty())
        assertEquals(1, TimeToSpare.pick(listOf(v(1, 1100)), 10, speed = 2f).videos.size)
    }

    @Test fun anotherRoundGivesAnotherLineup() {
        val many = (0 until 60).map { v(it, 120L + it * 13) }
        val first = TimeToSpare.pick(many, 30)
        val others = (1..5).map { TimeToSpare.pick(many, 30, round = it) }
        others.forEach { assertTrue(it.seconds in 1..1800) }
        assertNotEquals(setOf(first.videos), others.map { it.videos }.toSet())
    }

    @Test fun oneChannelDoesNotFillItAlone() {
        val l = TimeToSpare.pick((0 until 10).map { v(it, 300, channel = "same") }, 60)
        assertEquals(3, l.videos.size)
    }

    @Test fun theScreenFollowsTheVideo() {
        val tv = mapOf(1 to 60f, 2 to 50f, 3 to 24f, 4 to 59.94f, 5 to 23.976f)
        assertEquals(3, evenRate(tv, 24f))
        assertEquals(5, evenRate(tv, 23.976f))
        assertEquals(2, evenRate(tv, 25f))
        assertEquals(1, evenRate(tv, 30f))
        assertEquals(4, evenRate(tv, 29.97f))
        assertEquals(1, evenRate(mapOf(1 to 120f, 2 to 60f), 24f))
        assertEquals(null, evenRate(mapOf(1 to 60f), 24f))
    }
}
