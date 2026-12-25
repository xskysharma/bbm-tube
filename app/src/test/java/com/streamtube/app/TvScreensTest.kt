package com.streamtube.app

import android.view.KeyEvent
import androidx.activity.ComponentActivity
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.input.key.NativeKeyEvent
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.isFocused
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performKeyPress
import androidx.compose.ui.unit.Density
import androidx.test.core.app.ApplicationProvider
import com.github.takahirom.roborazzi.captureRoboImage
import com.streamtube.app.data.db.HistoryEntry
import com.streamtube.app.data.model.Chapter
import com.streamtube.app.data.model.VideoDetails
import com.streamtube.app.data.model.VideoItem
import com.streamtube.app.player.PlayerState
import com.streamtube.app.player.Progress
import com.streamtube.app.ui.ActivityHooks
import com.streamtube.app.ui.LocalTelevision
import com.streamtube.app.ui.StreamTubeRoot
import com.streamtube.app.ui.screens.watch.nextSpeed
import com.streamtube.app.ui.screens.watch.upNextList
import com.streamtube.app.ui.tvScale
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

private const val TV = "w960dp-h540dp-land-television-night-xhdpi-nokeys-dpad"

/** The Android TV app with nothing but a remote. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = TV)
class TvScreensTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()
    private val c get() = ApplicationProvider.getApplicationContext<StreamTubeApp>().container
    @org.junit.Before fun warmUp() = warmUpNativeGraphics()

    private val hooks = object : ActivityHooks {
        override val isInPictureInPicture = false
        override fun setFullscreen(on: Boolean, portraitVideo: Boolean) {}
        override fun ensureMediaSession() {}
    }
    private val videos = listOf("dQw4w9WgXcQ" to "Never Gonna Give You Up, the official video with a rather long title", "9bZkp7q19f0" to "GANGNAM STYLE", "kJQP7kiw5Fk" to "Despacito ft. Daddy Yankee",
        "jNQXAC9IVRw" to "Me at the zoo", "JGwWNGJdvx8" to "Shape of You", "OPf0YbXqDm0" to "Uptown Funk")
        .map { (id, t) -> VideoItem(id, t, channelName = "Channel $id", durationSec = 213, viewCount = 1_400_000, uploadedText = "2 years ago") }

    private fun <T> flow(name: String): MutableStateFlow<T> {
        @Suppress("UNCHECKED_CAST")
        return c.player.javaClass.getDeclaredField(name).apply { isAccessible = true }.get(c.player) as MutableStateFlow<T>
    }

    private fun playing(live: Boolean = false) {
        val v = videos[0].copy(isLive = live)
        val details = VideoDetails(v.id, v.title, "", false, "Rick Astley", "", null, 4_300_000, true, v.viewCount, 18_000_000, null, null, 213, v.thumbnail,
            live, false, null, null, emptyList(), emptyList(), emptyList(), listOf(Chapter("The first verse", 0, null), Chapter("Chorus", 60, null)), emptyList(), emptyList(), videos.drop(1), emptyList(), "Music", null, 0)
        flow<PlayerState>("_state").value = PlayerState(v, details, playingQuality = 2160, audioOnly = true)
        flow<Progress>("_progress").value = if (live) Progress(9_000_000, 14_400_000, 9_100_000, live = true) else Progress(74_000, 213_000, 120_000)
    }

    private val remote = object : androidx.compose.ui.input.InputModeManager {
        override val inputMode = androidx.compose.ui.input.InputMode.Keyboard
        override fun requestInputMode(inputMode: androidx.compose.ui.input.InputMode) = true
    }

    private fun show(link: String? = null) {
        compose.mainClock.autoAdvance = false
        compose.setContent {
            val scale = tvScale(960, 540)
            CompositionLocalProvider(LocalTelevision provides true, androidx.compose.ui.platform.LocalInputModeManager provides remote, LocalDensity provides Density(LocalDensity.current.density * scale)) {
                StreamTubeRoot(c, hooks, link?.let { flowOf(it) } ?: emptyFlow(), emptyFlow(), emptyFlow())
            }
        }
        settle(2_500)
    }

    private fun settle(ms: Long) {
        val end = System.currentTimeMillis() + ms
        while (System.currentTimeMillis() < end) {
            compose.mainClock.advanceTimeBy(100)
            org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idleFor(java.time.Duration.ofMillis(100))
            Thread.sleep(40)
        }
    }

    private fun press(code: Int) {
        for (a in listOf(KeyEvent.ACTION_DOWN, KeyEvent.ACTION_UP)) compose.runOnUiThread { compose.activity.dispatchKeyEvent(NativeKeyEvent(a, code)) }
        settle(500)
    }

    private fun shot(name: String) = compose.onRoot().captureRoboImage("screenshots/tv_$name.png")
    private fun focused(label: String) = compose.onAllNodes(isFocused()).fetchSemanticsNodes().any { n -> n.config.any { it.key.name == "ContentDescription" && label in it.value.toString() } }

    @Test fun homeWithTheRemote() {
        runBlocking { videos.forEachIndexed { i, v -> c.db.history().upsert(HistoryEntry(v.id, v.title, v.channelName, "", v.thumbnail, 213, System.currentTimeMillis() - i * 1000, positionMs = 90_000)) } }
        show()
        settle(2_000)
        shot("home")
        press(KeyEvent.KEYCODE_DPAD_RIGHT); press(KeyEvent.KEYCODE_DPAD_RIGHT)
        shot("home_moved")
        repeat(4) { press(KeyEvent.KEYCODE_DPAD_LEFT) }
        shot("home_rail")
        assertTrue("the remote lands on Home in the side menu", focused("Home"))
        press(KeyEvent.KEYCODE_DPAD_UP)
        assertTrue(focused("Search"))
    }

    @Test fun playerWithTheRemote() {
        playing()
        show()
        shot("player")
        press(KeyEvent.KEYCODE_DPAD_DOWN)
        assertTrue("down from the timeline reaches the play button", focused("Play") || focused("Pause"))
        shot("player_buttons")
        press(KeyEvent.KEYCODE_DPAD_RIGHT)
        assertTrue("right moves along the buttons", focused("Back 10 seconds"))
        press(KeyEvent.KEYCODE_DPAD_DOWN)
        shot("player_next")
    }

    @Test fun livePlayerOffersCatchUp() {
        playing(live = true)
        show()
        shot("player_live")
        assertTrue(compose.onAllNodes(hasContentDescription("Catch up")).fetchSemanticsNodes().isNotEmpty())
        assertTrue(compose.onAllNodes(hasContentDescription("Go live")).fetchSemanticsNodes().isNotEmpty())
    }

    @Test fun settingsOnTheTv() { show("streamtube://open/downloads"); shot("downloads") }

    @Test fun speedsAndUpNext() {
        assertEquals(1.25f, nextSpeed(1f)); assertEquals(1f, nextSpeed(0.75f)); assertEquals(1f, nextSpeed(3f))
        val s = PlayerState(videos[1], queue = videos, queueIndex = 1)
        assertEquals(videos.drop(2).map { it.id }, upNextList(s).map { it.id })
    }
}
