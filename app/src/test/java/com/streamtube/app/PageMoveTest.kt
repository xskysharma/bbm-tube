package com.streamtube.app

import androidx.activity.BackEventCompat
import androidx.activity.ComponentActivity
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import com.github.takahirom.roborazzi.captureRoboImage
import com.streamtube.app.data.prefs.K
import com.streamtube.app.ui.ActivityHooks
import com.streamtube.app.ui.StreamTubeRoot
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeFalse
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Pages stay solid while they change, and quick taps don't confuse the way back. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], qualifiers = "w411dp-h891dp-420dpi")
class PageMoveTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()
    private val c get() = (compose.activity.application as StreamTubeApp).container
    private val hooks = object : ActivityHooks {
        override val isInPictureInPicture = false
        override fun setFullscreen(on: Boolean, portraitVideo: Boolean) {}
        override fun ensureMediaSession() {}
    }

    private fun settle(ms: Long) {
        val end = System.currentTimeMillis() + ms
        while (System.currentTimeMillis() < end) {
            compose.mainClock.advanceTimeBy(100)
            org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idleFor(java.time.Duration.ofMillis(100))
            Thread.sleep(30)
        }
    }

    @Before fun open() {
        assumeFalse(BuildConfig.TELEVISION)
        runBlocking { c.settings.set(K.theme, "dark"); c.settings.set(K.accent, 0xFFFF6D3A) }
        compose.mainClock.autoAdvance = false
        compose.setContent { StreamTubeRoot(c, hooks, emptyFlow(), emptyFlow(), emptyFlow()) }
        settle(1_500)
        compose.onAllNodes(hasContentDescription("Settings"))[0].performClick()
        settle(800)
    }

    private fun picture(name: String): android.graphics.Bitmap {
        compose.onAllNodes(isRoot())[0].captureRoboImage("screenshots/$name.png")
        return android.graphics.BitmapFactory.decodeFile("screenshots/$name.png")
    }

    /** The part of the screen the upper page covers looks the same as when that page lies still. */
    private fun sameWhereCovered(still: android.graphics.Bitmap, moving: android.graphics.Bitmap, by: Int) {
        var off = 0; var all = 0
        // The upper half, clear of the bars; the background's own light is as good as the same.
        for (y in 200 until still.height / 2 step 7) for (x in 8 until still.width - by - 8 step 7) {
            val a = still.getPixel(x, y); val b = moving.getPixel(x + by, y)
            val d = maxOf(kotlin.math.abs((a shr 16 and 255) - (b shr 16 and 255)), kotlin.math.abs((a shr 8 and 255) - (b shr 8 and 255)), kotlin.math.abs((a and 255) - (b and 255)))
            all++; if (d > 40) off++
        }
        assertTrue("$off of $all points show another page", off < all / 100)
    }

    @Test fun backSwipeMovesASolidPage() {
        compose.onAllNodesWithText("Sign in")[0].performClick()
        settle(1_000)
        val still = picture("move_still")
        val back = compose.activity.onBackPressedDispatcher
        compose.runOnUiThread { back.dispatchOnBackStarted(BackEventCompat(0f, 900f, 0f, BackEventCompat.EDGE_LEFT)) }
        settle(200)
        for (p in listOf(0.1f, 0.25f, 0.4f)) { compose.runOnUiThread { back.dispatchOnBackProgressed(BackEventCompat(p * 1000, 900f, p, BackEventCompat.EDGE_LEFT)) }; settle(150) }
        val moving = picture("move_swipe")
        sameWhereCovered(still, moving, (still.width * 0.4f).toInt())
        compose.runOnUiThread { back.onBackPressed() }
        settle(1_000)
        compose.onAllNodesWithText("Search settings")[0].assertExists()
        picture("move_after")
    }

    @Test fun quickTapsOpenOnceAndKeepTheFirstPage() {
        val row = compose.onAllNodesWithText("Sign in")[0]
        compose.runOnUiThread { }
        row.performClick(); row.performClick()
        settle(1_000)
        val back = compose.activity.onBackPressedDispatcher
        compose.runOnUiThread { back.onBackPressed() }
        settle(1_000)
        compose.onAllNodesWithText("Search settings")[0].assertExists()
        // The arrow, tapped more often than there are pages.
        repeat(3) { runCatching { compose.onAllNodes(hasContentDescription("Back"))[0].performClick() }; compose.mainClock.advanceTimeByFrame() }
        settle(1_000)
        assertTrue("Home is still there", compose.onAllNodes(hasContentDescription("Settings")).fetchSemanticsNodes().isNotEmpty())
    }

    /** The page under the player keeps its size while the player closes: only its place changes. */
    @Test fun closingThePlayerMeasuresThePageOnce() {
        val v = com.streamtube.app.data.model.VideoItem(id = "dQw4w9WgXcQ", title = "A video", channelName = "A channel", durationSec = 213)
        val f = c.player.javaClass.getDeclaredField("_state").apply { isAccessible = true }
        @Suppress("UNCHECKED_CAST")
        val state = f.get(c.player) as kotlinx.coroutines.flow.MutableStateFlow<com.streamtube.app.player.PlayerState>
        state.value = com.streamtube.app.player.PlayerState(v, audioOnly = true)
        settle(1_500)
        fun page() = compose.onAllNodesWithText("A video")[0].fetchSemanticsNode()
        val still = page().size
        val at = page().positionInRoot.y
        picture("close_0")
        compose.runOnUiThread { compose.activity.onBackPressedDispatcher.onBackPressed() }
        val seen = mutableListOf<Float>()
        repeat(9) { i ->
            compose.mainClock.advanceTimeByFrame()
            org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle()
            if (i == 6) picture("close_1")
            runCatching { page() }.getOrNull()?.let { assertEquals("its size stays", still, it.size); seen += it.positionInRoot.y }
        }
        assertTrue("the page goes down with the picture: $at, $seen", seen.any { it > at + 40 })
        settle(1_200)
        picture("close_2")
        state.value = com.streamtube.app.player.PlayerState()
    }
}
