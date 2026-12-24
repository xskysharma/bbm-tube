package com.streamtube.app

import android.net.Uri
import android.os.Looper
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.datasource.ByteArrayDataSource
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.dash.DashMediaSource
import androidx.test.core.app.ApplicationProvider
import com.streamtube.app.data.ytdlp.YtDlpDetails
import com.streamtube.app.player.LiveManifestParser
import com.streamtube.app.player.Progress
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf

/** Going back in a live stream, on a playlist YouTube really sent (addresses removed). */
@RunWith(RobolectricTestRunner::class)
class LiveRewindTest {
    private val hour = 3_600_000L
    private fun playlist() = javaClass.getResource("/live.mpd")!!.readText()
    private fun parse(xml: String, now: Long) =
        LiveManifestParser { now }.parse(Uri.parse("https://m.example/x"), xml.byteInputStream())

    @Test fun startsJustBeforeTheLastSegment() {
        val m = parse(playlist(), now = 0)
        val edge = LiveManifestParser.edgeMs(m)!!
        assertEquals(4 * hour, m.timeShiftBufferDepthMs)
        // The server's time decides, however wrong the phone's clock is.
        val again = parse(playlist(), now = edge + 9 * hour)
        assertEquals(m.suggestedPresentationDelayMs, again.suggestedPresentationDelayMs)
        assertTrue(again.suggestedPresentationDelayMs in LiveManifestParser.MARGIN_MS..120_000L)
        // Without it, the phone's clock does.
        val plain = parse(playlist().replace(Regex("<UTCTiming[^>]*>"), ""), now = edge + 40_000)
        assertEquals(40_000 + LiveManifestParser.MARGIN_MS, plain.suggestedPresentationDelayMs)
        assertEquals(m.periodCount, again.periodCount)
    }

    @Test fun asksForTheSteadyPlaylist() {
        assertEquals("https://m/a/file/x/mpd_version/7", LiveManifestParser.url("https://m/a/file/x/"))
        assertEquals("https://m/a/mpd_version/7/x", LiveManifestParser.url("https://m/a/mpd_version/7/x"))
    }

    @Test fun picksTheHlsThatKeepsMost() {
        val short = "https://m/playlist_duration/30/index.m3u8"
        val long = "https://m/playlist_duration/3600/index.m3u8"
        assertEquals(long, YtDlpDetails.furthestBack(listOf(short, long, "https://m/index.m3u8")))
        assertEquals(null, YtDlpDetails.furthestBack(emptyList()))
    }

    @Test fun knowsHowLongCatchingUpTakes() {
        assertEquals(2 * hour - 60_000, Progress(3 * hour, 4 * hour, live = true).catchUpMs)
        assertEquals(0L, Progress(4 * hour, 4 * hour, live = true).catchUpMs)
    }

    @Test fun catchingUpEndsAtTheLiveEdge() {
        val c = ApplicationProvider.getApplicationContext<StreamTubeApp>().container
        val progress = c.player.javaClass.getDeclaredField("_progress").apply { isAccessible = true }.get(c.player) as kotlinx.coroutines.flow.MutableStateFlow<Progress>
        c.player.catchUp(true)
        assertFalse("not a live stream", c.player.state.value.catchingUp)
        progress.value = Progress(3 * hour, 4 * hour, live = true)
        c.player.catchUp(true)
        shadowOf(Looper.getMainLooper()).idle()
        assertTrue(c.player.state.value.catchingUp)
        assertEquals(1.5f, c.player.player.playbackParameters.speed)
        c.player.goLive()
        assertFalse(c.player.state.value.catchingUp)
        assertEquals(1f, c.player.player.playbackParameters.speed)
    }

    @Test fun knowsWhenItIsLive() {
        assertTrue(Progress(4 * hour - 15_000, 4 * hour, live = true).atLiveEdge)
        assertFalse(Progress(3 * hour, 4 * hour, live = true).atLiveEdge)
        assertEquals(hour, Progress(3 * hour, 4 * hour, live = true).behindMs)
        assertTrue(Progress(0, hour, live = true).canRewindLive)
        assertTrue("short playlists still allow seeking", Progress(0, 30_000, live = true).canRewindLive)
        assertFalse(Progress(0, hour).canRewindLive)
    }

    @Test fun shortWindowTracksThePlayableEdge() {
        val p = Progress(5_000, 30_000, live = true, liveTargetMs = 20_000)
        assertTrue(p.canRewindLive)
        assertEquals(15_000L, p.behindMs)
        assertFalse(p.atLiveEdge)
        assertTrue(p.copy(positionMs = 19_000).atLiveEdge)
        assertFalse(p.copy(seekable = false).canRewindLive)
        assertFalse(p.copy(durationMs = 0).canRewindLive)
        assertEquals(12_000L, p.copy(durationMs = 12_000).railEndMs)
    }

    @Test fun thePlayerGoesHoursBackAndReturnsToLive() {
        val xml = playlist().toByteArray()

        val player = ExoPlayer.Builder(ApplicationProvider.getApplicationContext()).build()
        val item = MediaItem.Builder().setUri("https://m.example/live.mpd").build()
        player.setMediaSource(DashMediaSource.Factory({ ByteArrayDataSource(xml) }).setManifestParser(LiveManifestParser()).createMediaSource(item))
        player.prepare()
        val end = System.currentTimeMillis() + 20_000
        while (player.duration == C.TIME_UNSET && System.currentTimeMillis() < end) { shadowOf(Looper.getMainLooper()).idle(); Thread.sleep(20) }

        assertTrue(player.isCurrentMediaItemLive && player.isCurrentMediaItemSeekable)
        assertTrue("window ${player.duration}", player.duration > 3.9 * hour)
        val behind = player.duration - player.currentPosition
        assertTrue("opens near the newest moment, $behind ms behind", behind in 5_000L..Progress.LIVE_EDGE_MS)
        player.seekTo(player.currentPosition - 3 * hour)
        assertTrue(player.duration - player.currentPosition > 3 * hour)
        player.seekToDefaultPosition()
        assertTrue(player.duration - player.currentPosition <= Progress.LIVE_EDGE_MS)
        assertTrue(Player.STATE_ENDED != player.playbackState)
        player.release()
    }

    /** The manager moves to HLS on a refusal, so one must not be retried in every quality first. */
    @Test fun aRefusedStreamSaysSoAtOnce() {
        val spec = androidx.media3.datasource.DataSpec(Uri.parse("https://m.example/sq/1"))
        fun failed(code: Int) = androidx.media3.exoplayer.upstream.LoadErrorHandlingPolicy.LoadErrorInfo(
            androidx.media3.exoplayer.source.LoadEventInfo(1, spec, 0),
            androidx.media3.exoplayer.source.MediaLoadData(C.DATA_TYPE_MEDIA),
            androidx.media3.datasource.HttpDataSource.InvalidResponseCodeException(code, "", null, emptyMap(), spec, ByteArray(0)),
            1,
        )
        val options = androidx.media3.exoplayer.upstream.LoadErrorHandlingPolicy.FallbackOptions(1, 0, 6, 0)
        val policy = com.streamtube.app.player.RefusalPolicy
        assertEquals(C.TIME_UNSET, policy.getRetryDelayMsFor(failed(403)))
        assertEquals(null, policy.getFallbackSelectionFor(options, failed(403)))
        assertTrue("a missing segment is another matter", policy.getFallbackSelectionFor(options, failed(404)) != null)
        assertTrue(policy.getRetryDelayMsFor(failed(500)) >= 0)
    }
}
