package com.streamtube.app

import com.streamtube.app.player.SmoothPlayback
import org.junit.Assert.*
import org.junit.Test

class SmoothPlaybackTest {
    @Test fun stepsDownOnlyWhenPicturesKeepBeingLeftOut() {
        val s = SmoothPlayback()
        assertFalse("a hiccup", s.dropped(50, 2_000, 30f, 1_000))
        assertFalse("too long ago to belong together", s.dropped(50, 2_000, 30f, 60_000))
        assertTrue(s.dropped(50, 2_000, 30f, 70_000))
        assertFalse("starts over", s.dropped(50, 2_000, 30f, 71_000))
        s.reset()
        repeat(5) { assertFalse("a few in a minute are not seen", s.dropped(50, 60_000, 60f, it * 1_000L)) }
    }

    @Test fun threeWaitsInNinetySeconds() {
        val s = SmoothPlayback()
        assertFalse(s.stalled(0)); assertFalse(s.stalled(40_000)); assertFalse(s.stalled(100_000)); assertTrue(s.stalled(120_000))
    }

    @Test fun neverBelow480() {
        val all = listOf(144, 240, 360, 480, 720, 1080, 2160)
        assertEquals(1080, SmoothPlayback.lower(all, 2160)); assertEquals(480, SmoothPlayback.lower(all, 720)); assertNull(SmoothPlayback.lower(all, 480))
    }

    /** A film's lines are fewer than its name says: 3840 by 1920 is YouTube's 2160p. */
    @org.junit.Test fun qualityIsNamedAsYouTubeDoes() {
        val q = com.streamtube.app.player.DashManifest::quality
        org.junit.Assert.assertEquals(listOf(2160, 2160, 1080, 1080, 1080, 1080, 4320, 0), listOf(q(3840, 1920), q(3840, 1608), q(1920, 800), q(1920, 1080), q(1440, 1080), q(1080, 1920), q(7680, 3840), q(0, 0)))
    }
}
