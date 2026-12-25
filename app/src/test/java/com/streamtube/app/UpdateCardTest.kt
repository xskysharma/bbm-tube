package com.streamtube.app

import androidx.activity.ComponentActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import com.github.takahirom.roborazzi.captureRoboImage
import com.streamtube.app.data.prefs.AppSettings
import com.streamtube.app.data.update.AppRelease
import com.streamtube.app.data.update.AppUpdater
import com.streamtube.app.data.update.UpdateState
import com.streamtube.app.ui.LocalSettings
import com.streamtube.app.ui.LocalTelevision
import com.streamtube.app.ui.components.LocalGlass
import com.streamtube.app.ui.components.UpdateCard
import com.streamtube.app.ui.components.pageLight
import com.streamtube.app.ui.theme.StreamTubeTheme
import dev.chrisbanes.haze.rememberHazeState
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** The card that offers a new version. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class UpdateCardTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()
    @Before fun warmUp() = warmUpNativeGraphics()

    private val notes = "BBM-Tube 1.0.9 brings more.\nChoose your file\nWhat's new\n• Opens faster. The first page is there almost at once.\n• Smoother player. It follows your finger without a hitch.\n" +
        "• New small window. Three sizes, with Pause and Stop always in reach.\n• Sharper thumbnails on large screens.\n• Better subtitles in every language.\nGood to know\n• Install over the old version."
    private val release = AppRelease("1.0.9", notes, "BBM-Tube-1.0.9.apk", "https://example.com/a.apk", 117_000_000, "a".repeat(64))

    private fun card(name: String, state: UpdateState, television: Boolean = false, theme: String = "dark", press: String? = null): Int {
        var updates = 0
        compose.mainClock.autoAdvance = false
        compose.setContent {
            val s = AppSettings(theme = theme)
            CompositionLocalProvider(LocalSettings provides s, LocalTelevision provides television, LocalGlass provides rememberHazeState()) {
                StreamTubeTheme(s) {
                    Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background).pageLight().padding(20.dp), Alignment.Center) { UpdateCard(release, state, { updates++ }, {}) }
                }
            }
        }
        compose.mainClock.advanceTimeBy(1_500)
        press?.let { compose.onNodeWithText(it).assertIsDisplayed().performClick() }
        compose.onRoot().captureRoboImage("screenshots/update_$name.png")
        return updates
    }

    @Test @Config(qualifiers = "w411dp-h891dp-xhdpi") fun phone() = assertEquals(1, card("phone", UpdateState.Available(release), press = "Update now"))
    @Test @Config(qualifiers = "w411dp-h891dp-xhdpi") fun phoneLight() = assertEquals(0, card("light", UpdateState.Downloading(release, 0.42f), theme = "light"))
    @Test @Config(qualifiers = "w320dp-h480dp-xhdpi") fun small() = assertEquals(1, card("small", UpdateState.Error("The download is damaged: its checksum doesn't match", release), press = "Try again"))
    @Test @Config(qualifiers = "w820dp-h380dp-land-xhdpi") fun sideways() = assertEquals(1, card("sideways", UpdateState.Available(release), press = "Update now"))
    @Test @Config(qualifiers = "w960dp-h540dp-land-television-night-xhdpi") fun tv() = assertEquals(1, card("tv", UpdateState.Available(release), television = true, press = "Update now"))

    @Test fun onlyTheChangesAreListed() {
        assertEquals(5, AppUpdater.highlights(notes).size)
        assertEquals(listOf("One", "Two"), AppUpdater.highlights("Hello\n• One\n• Two"))
        assertEquals(listOf("Fixes"), AppUpdater.highlights("Fixes"))
    }
}
