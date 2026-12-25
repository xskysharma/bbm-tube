package com.streamtube.app

import androidx.activity.ComponentActivity
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.test.core.app.ApplicationProvider
import com.github.takahirom.roborazzi.captureRoboImage
import com.streamtube.app.data.db.DownloadEntity
import com.streamtube.app.data.model.Chapter
import com.streamtube.app.data.model.VideoDetails
import com.streamtube.app.data.model.VideoItem
import com.streamtube.app.download.Pace
import com.streamtube.app.player.PlayerState
import com.streamtube.app.ui.ActivityHooks
import com.streamtube.app.ui.StreamTubeRoot
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.runBlocking
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

private const val PHONE = "w411dp-h891dp-port-night-xxhdpi"
private const val SIDE = "w891dp-h411dp-land-night-xxhdpi"
private const val TABLET = "sw800dp-w1280dp-h800dp-land-night-xhdpi"

/** Every kind of panel on a phone and a tablet, light and dark; TvScreensTest has those of the TV. The pictures are for looking at. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class PanelsTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()
    private val c get() = ApplicationProvider.getApplicationContext<StreamTubeApp>().container
    @org.junit.Before fun warmUp() = warmUpNativeGraphics()

    private val hooks = object : ActivityHooks {
        override val isInPictureInPicture = false
        override fun setFullscreen(on: Boolean, portraitVideo: Boolean) {}
        override fun ensureMediaSession() {}
        override val enterPip: (() -> Unit) = {}
    }

    private val videos = listOf("dQw4w9WgXcQ" to "Never Gonna Give You Up, the official video with a rather long title", "9bZkp7q19f0" to "GANGNAM STYLE", "kJQP7kiw5Fk" to "Despacito ft. Daddy Yankee",
        "jNQXAC9IVRw" to "Me at the zoo", "JGwWNGJdvx8" to "Shape of You", "OPf0YbXqDm0" to "Uptown Funk")
        .map { (id, t) -> VideoItem(id, t, channelName = "Channel $id", channelUrl = "", durationSec = 213L + t.length * 7, viewCount = 1_400_000, uploadedText = "2 years ago") }

    private fun look(name: String, theme: String = "dark", glass: Boolean = false, page: String? = null, vararg taps: String, long: String? = null) {
        runBlocking {
            c.settings.set(com.streamtube.app.data.prefs.K.theme, theme); c.settings.set(com.streamtube.app.data.prefs.K.glassTheme, glass)
            videos.reversed().forEach { c.library.addToPlaylist(com.streamtube.app.data.db.AppDatabase.WATCH_LATER, it) }
        }
        compose.mainClock.autoAdvance = false
        compose.setContent { StreamTubeRoot(c, hooks, if (page != null) flowOf(page) else emptyFlow(), emptyFlow(), emptyFlow()) }
        settle(2_500)
        taps.forEach { val at = compose.onAllNodes(androidx.compose.ui.test.hasText(it).or(androidx.compose.ui.test.hasContentDescription(it))); at[0].performClick(); settle(1_500) }
        if (long != null && name.endsWith("tablet")) com.github.takahirom.roborazzi.captureScreenRoboImage("screenshots/panel_before.png")
        if (long != null) { compose.onAllNodes(androidx.compose.ui.test.hasText(long, substring = true))[0].performTouchInput { longClick() }; settle(1_500) }
        com.github.takahirom.roborazzi.captureScreenRoboImage("screenshots/panel_$name.png")
    }

    private fun settle(ms: Long) {
        val end = System.currentTimeMillis() + ms
        while (System.currentTimeMillis() < end) {
            compose.mainClock.advanceTimeBy(100)
            org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idleFor(java.time.Duration.ofMillis(100))
            Thread.sleep(50)
        }
    }

    @Test @Config(qualifiers = PHONE) fun sparePhone() { look("spare_phone", taps = arrayOf("Time to spare")); compose.onNode(androidx.compose.ui.test.hasText("Play 20 min")).assertExists() }
    @Test @Config(qualifiers = PHONE) fun spareLight() { look("spare_light", "light", taps = arrayOf("Time to spare")) }
    @Test @Config(qualifiers = TABLET) fun spareTablet() { look("spare_tablet", taps = arrayOf("Time to spare")) }
    @Test @Config(qualifiers = SIDE) fun spareSideways() { look("spare_side", taps = arrayOf("Time to spare")) }
    @Test @Config(qualifiers = PHONE) fun choicePhone() { look("choice_phone", taps = arrayOf("Settings", "General", "Theme")) }
    @Test @Config(qualifiers = PHONE) fun choiceGlass() { look("choice_glass", glass = true, taps = arrayOf("Settings", "General", "Theme")) }
    @Test @Config(qualifiers = PHONE) fun dialogPhone() { look("dialog_phone", taps = arrayOf("You", "New")) }
    @Test @Config(qualifiers = PHONE) fun dialogLight() { look("dialog_light", "light", taps = arrayOf("You", "New")) }
    @Test @Config(qualifiers = PHONE) fun menuPhone() { look("menu_phone", taps = arrayOf("You", "Watch later"), long = "GANGNAM") }
    @Test @Config(qualifiers = TABLET) fun menuTablet() { look("menu_tablet", taps = arrayOf("You", "Watch later"), long = "GANGNAM") }
}
