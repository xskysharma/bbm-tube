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

    private val notes = """
        ## What's new

        - **Move your channels with a QR code.** Scan it to bring your subscriptions from a TV to a phone, or back. No account needed.
        - **A sharper player.** Thinner controls that leave the video free.
        - **Smoother videos.** The picture steps down by itself before a video stutters.
        - **A new home on Android TV.** Everything is one press away, and Subscribe is in the player.
        - **A small window you can resize.** Drag its corner on Windows and Linux.
        - Many small fixes

        ## Downloads

        | File | For |
        | --- | --- |
        - Another point

        Independently developed and maintained by **Somebody**.
    """.trimIndent()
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
        val c = AppUpdater.changes(notes)
        assertEquals(6, c.size)
        assertEquals(com.streamtube.app.data.update.Change("Move your channels with a QR code", "Scan it to bring your subscriptions from a TV to a phone, or back. No account needed."), c[0])
        assertEquals("Many small fixes", c[5].title)
        fun titles(t: String) = AppUpdater.changes(t).map { it.title }
        assertEquals(listOf("One", "Two"), titles("Hello\n* One\n- Two"))
        assertEquals(listOf("Fixes"), titles("Fixes"))
        assertEquals(listOf("Works on Android 8.0 and later"), titles("- Works on Android 8.0 and later"))
        // The headings inside "What's New" are part of it; the page's other parts and who made it are not.
        assertEquals(listOf("Sorting", "Upload rings"), titles("# App 1.0.7\n## What\u2019s New\n### Subscriptions\n- **Sorting:** by name\n### Rings\n- Upload rings\n## Security\n- Signed\n\nIndependently developed and maintained by **Somebody**."))
        assertEquals(listOf("Fixes"), titles("Fixes\n\nIndependently developed and maintained by **Somebody**.\n\u00a9 2026 Somebody"))
    }
}
