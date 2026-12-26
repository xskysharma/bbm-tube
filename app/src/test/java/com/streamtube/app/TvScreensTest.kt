package com.streamtube.app

import android.view.KeyEvent
import androidx.activity.ComponentActivity
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.input.key.NativeKeyEvent
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.isFocused
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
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
import com.streamtube.app.ui.screens.watch.captionToShow
import com.streamtube.app.ui.screens.watch.nextSpeed
import com.streamtube.app.ui.screens.watch.upNextList
import com.streamtube.app.ui.tvScale
import androidx.compose.ui.test.performSemanticsAction
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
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
            // As MainActivity does it.
            val scale = tvScale(960, 540) * c.settings.current.uiScale / 100f
            CompositionLocalProvider(LocalTelevision provides true, androidx.compose.ui.platform.LocalInputModeManager provides remote) {
                com.streamtube.app.ui.Scaled(scale) { StreamTubeRoot(c, hooks, link?.let { flowOf(it) } ?: emptyFlow(), emptyFlow(), emptyFlow()) }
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

    /** The dial opens, turns and closes with the remote alone, and the remote is back on Home afterwards. */
    @Test fun timeToSpare() {
        runBlocking { videos.forEach { c.library.addToPlaylist(com.streamtube.app.data.db.AppDatabase.WATCH_LATER, it) } }
        show(); settle(2_000)
        open("Time to spare"); settle(1_000)
        shotAll("spare")
        val texts = { compose.onAllNodes(androidx.compose.ui.test.hasText("Play ", substring = true)).fetchSemanticsNodes().map { it.config.toString() }.toString() }
        assertTrue(texts(), "Play 20 min" in texts())
        assertTrue("the remote is on the dial: ${remoteOn()}", focused("Minutes to spare"))
    }

    /** A setting's choices open at the side, with the remote on them. */
    @Test fun settingChoices() {
        show(); compose.runOnUiThread { }
        compose.onAllNodes(androidx.compose.ui.test.hasContentDescription("Settings"))[0].performClick(); settle(1_500)
        compose.onAllNodes(androidx.compose.ui.test.hasText("Video cards"))[0].performClick(); settle(1_500)
        shotAll("choices")
        assertTrue("nothing has the remote", compose.onAllNodes(isFocused()).fetchSemanticsNodes().isNotEmpty())
    }

    private fun shotAll(name: String) = com.github.takahirom.roborazzi.captureScreenRoboImage("screenshots/tv_$name.png")

    @Test fun homeWithTheRemote() {
        runBlocking { videos.forEachIndexed { i, v -> c.db.history().upsert(HistoryEntry(v.id, v.title, v.channelName, "", v.thumbnail, 213, System.currentTimeMillis() - i * 1000, positionMs = 90_000)) } }
        show()
        settle(2_000)
        shot("home")
        press(KeyEvent.KEYCODE_DPAD_RIGHT); press(KeyEvent.KEYCODE_DPAD_RIGHT)
        shot("home_moved")
        press(KeyEvent.KEYCODE_DPAD_UP)
        shot("home_bar")
        assertTrue("up leads to Home in the bar: ${remoteOn()}", focused("Home"))
        press(KeyEvent.KEYCODE_DPAD_RIGHT)
        assertTrue("Shorts is next to Home", focused("Shorts"))
        repeat(2) { press(KeyEvent.KEYCODE_DPAD_LEFT) }
        assertTrue("the icons are at the left: ${remoteOn()}", focused("Time to spare"))
        press(KeyEvent.KEYCODE_DPAD_DOWN)
        assertFalse("down leads back into the page: ${remoteOn()}", focused("Time to spare") || focused("Home"))
        press(KeyEvent.KEYCODE_DPAD_DOWN)
        compose.runOnUiThread { compose.activity.onBackPressedDispatcher.onBackPressed() }; settle(600)
        assertTrue("Back leads up to the menu first: ${remoteOn()}", focused("Home"))
        assertFalse(compose.activity.isFinishing)
    }

    @Test fun menuAtTheSide() {
        runBlocking { c.settings.set(com.streamtube.app.data.prefs.K.tvMenu, "side"); videos.forEachIndexed { i, v -> c.db.history().upsert(HistoryEntry(v.id, v.title, v.channelName, "", v.thumbnail, 213, System.currentTimeMillis() - i * 1000, positionMs = 90_000)) } }
        try {
            show()
            settle(2_000)
            repeat(4) { press(KeyEvent.KEYCODE_DPAD_LEFT) }
            shot("home_rail")
            assertTrue("the remote lands on Home in the side menu", focused("Home"))
            press(KeyEvent.KEYCODE_DPAD_UP)
            assertTrue("the voice button is next to Home", focused("Voice"))
            press(KeyEvent.KEYCODE_DPAD_RIGHT); settle(800)
            assertFalse("right leads into the page: ${remoteOn()}", focused("Voice") || focused("Home"))
            back(300); assertTrue("Back leads to the side menu: ${remoteOn()}", focused("Home")); assertFalse(compose.activity.isFinishing)
        } finally { runBlocking { c.settings.set(com.streamtube.app.data.prefs.K.tvMenu, "top") } }
    }

    /** Subscribe is in the player, and answers at once. */
    @Test fun subscribeFromThePlayer() {
        playing()
        flow<PlayerState>("_state").let { f -> f.value = f.value.copy(details = f.value.details!!.copy(channelUrl = "https://www.youtube.com/channel/UCuAXFkgsw1L7xaCfnd5JJOw")) }
        show()
        press(KeyEvent.KEYCODE_DPAD_DOWN)
        repeat(8) { if (!focused("Subscribe")) press(KeyEvent.KEYCODE_DPAD_RIGHT) }
        shot("player_subscribe")
        val bounds = compose.onNode(hasContentDescription("Stop")).fetchSemanticsNode().boundsInRoot
        assertTrue("the last button is on the screen: $bounds", bounds.width > 40f && bounds.right <= compose.activity.resources.displayMetrics.widthPixels)
        assertTrue("the channel says its name", compose.onAllNodes(hasContentDescription("Open the channel Rick Astley")).fetchSemanticsNodes().isNotEmpty())
        assertTrue("the remote reaches Subscribe: ${remoteOn()}", focused("Subscribe"))
        press(KeyEvent.KEYCODE_DPAD_CENTER); settle(800)
        assertEquals(1, runBlocking { c.db.subscriptions().list() }.size)
        assertTrue(focused("Subscribed"))
    }

    private fun remoteOn() = compose.onAllNodes(isFocused()).fetchSemanticsNodes().map { n -> n.config.filter { it.key.name in listOf("ContentDescription", "Text") }.joinToString { it.value.toString() } + n.boundsInRoot }

    /** On a video of Home, not on the menu, and moving. */
    private fun assertHomeAnswers(how: String) {
        val at = remoteOn()
        assertTrue("$how: the remote is nowhere", at.isNotEmpty())
        press(KeyEvent.KEYCODE_DPAD_RIGHT); val one = remoteOn()
        press(KeyEvent.KEYCODE_DPAD_RIGHT); val two = remoteOn()
        assertTrue("$how: stuck at $at, $one, $two", one.isNotEmpty() && two.isNotEmpty() && two != at)
        assertFalse("$how: still on the menu $two", listOf("Home", "Subscriptions").any { focused(it) })
        press(KeyEvent.KEYCODE_DPAD_DOWN); press(KeyEvent.KEYCODE_DPAD_UP)
        assertTrue("$how: lost after up and down", remoteOn().isNotEmpty())
    }

    @Test fun homeAnswersAfterSubscriptions() {
        runBlocking {
            for (v in videos) c.db.history().upsert(HistoryEntry(v.id, v.title, v.channelName, "", v.thumbnail, 213, System.currentTimeMillis(), positionMs = 90_000))
        }
        show()
        for (menu in listOf(true, false)) for (steps in listOf(0, 4)) {
            repeat(steps) { press(KeyEvent.KEYCODE_DPAD_RIGHT) }
            repeat(steps + 1) { press(KeyEvent.KEYCODE_DPAD_LEFT) }
            open("Subscriptions")
            if (menu) open("Home") else { compose.runOnUiThread { compose.activity.onBackPressedDispatcher.onBackPressed() }; settle(1_200) }
            assertHomeAnswers(if (menu) "menu after $steps" else "Back after $steps")
        }
    }

    @Test fun playerWithTheRemote() {
        playing()
        show()
        shot("player")
        press(KeyEvent.KEYCODE_DPAD_DOWN)
        assertTrue("down from the timeline reaches the play button", focused("Play") || focused("Pause"))
        shot("player_buttons")
        press(KeyEvent.KEYCODE_DPAD_RIGHT)
        assertTrue("right moves along the buttons", focused("Next video"))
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

    private fun open(name: String) {
        compose.onNode(hasContentDescription(name) and androidx.compose.ui.test.hasClickAction()).performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick)
        settle(1_500)
    }

    @Test fun everyPageOnTheTv() {
        runBlocking {
            videos.forEachIndexed { i, v -> c.db.history().upsert(HistoryEntry(v.id, v.title, v.channelName, "", v.thumbnail, 213, System.currentTimeMillis() - i * 40_000_000L, positionMs = 90_000)) }
            for (n in listOf("Rick Astley", "PSY", "Ed Sheeran")) c.library.importSubscriptions(listOf(com.streamtube.app.data.db.Subscription("https://www.youtube.com/channel/$n", n, n, null)))
        }
        show()
        for (name in listOf("Search", "Subscriptions", "Library", "History", "Settings")) { open(name); shot("page_" + name.lowercase()) }
        press(KeyEvent.KEYCODE_DPAD_DOWN); press(KeyEvent.KEYCODE_DPAD_DOWN); settle(600)
        shot("page_settings_moved")
    }

    @Test fun searchByRemote() {
        show("streamtube://open/search")
        assertTrue("the remote starts in the middle of the letters: ${remoteOn()}", focused("g"))
        shot("search_keyboard")
        press(KeyEvent.KEYCODE_DPAD_CENTER); press(KeyEvent.KEYCODE_DPAD_RIGHT); press(KeyEvent.KEYCODE_DPAD_CENTER)
        shot("search_typed")
        assertTrue(compose.onAllNodes(androidx.compose.ui.test.hasText("gh")).fetchSemanticsNodes().isNotEmpty())
        // Every row can be reached and left again.
        press(KeyEvent.KEYCODE_DPAD_UP); press(KeyEvent.KEYCODE_DPAD_UP); assertTrue("a number: ${remoteOn()}", (0..9).any { focused("$it") })
        repeat(4) { press(KeyEvent.KEYCODE_DPAD_DOWN) }; assertTrue("the space bar: ${remoteOn()}", focused("Space"))
        press(KeyEvent.KEYCODE_DPAD_RIGHT); assertTrue(focused("Search"))
        press(KeyEvent.KEYCODE_DPAD_UP); assertTrue("Delete: ${remoteOn()}", focused("Delete"))
        press(KeyEvent.KEYCODE_DPAD_CENTER)
        assertTrue(compose.onAllNodes(androidx.compose.ui.test.hasText("g")).fetchSemanticsNodes().size > 1)
        repeat(8) { press(KeyEvent.KEYCODE_DPAD_LEFT) }; assertTrue(focused("?123")); press(KeyEvent.KEYCODE_DPAD_CENTER)
        assertTrue("signs", compose.onAllNodes(hasContentDescription("€")).fetchSemanticsNodes().isNotEmpty())
        shot("search_signs")
    }

    /** The results take the whole page; the remote is never lost on the way there, nor back to the keyboard. */
    @Test fun resultsAndBackToTheKeyboard() {
        show("streamtube://open/search")
        for (key in listOf(KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_DPAD_RIGHT, KeyEvent.KEYCODE_DPAD_CENTER)) press(key)
        repeat(3) { press(KeyEvent.KEYCODE_DPAD_DOWN) }; press(KeyEvent.KEYCODE_DPAD_RIGHT)
        assertTrue("${remoteOn()}", focused("Search"))
        press(KeyEvent.KEYCODE_DPAD_CENTER); settle(5_000)
        shot("results_page")
        assertTrue("the keyboard is gone", compose.onAllNodes(hasContentDescription("Space")).fetchSemanticsNodes().isEmpty())
        assertTrue("the remote is somewhere", remoteOn().isNotEmpty())
        repeat(6) { if (!focused("Edit") && !focused("Speak")) press(KeyEvent.KEYCODE_DPAD_UP) }
        repeat(3) { if (!focused("Edit")) press(if (focused("Speak")) KeyEvent.KEYCODE_DPAD_LEFT else KeyEvent.KEYCODE_DPAD_DOWN) }
        assertTrue("Edit can be reached: ${remoteOn()}", focused("Edit"))
        press(KeyEvent.KEYCODE_DPAD_CENTER); settle(600)
        assertTrue("back on the letters: ${remoteOn()}", focused("g"))
        assertTrue(compose.onAllNodes(androidx.compose.ui.test.hasText("gh")).fetchSemanticsNodes().isNotEmpty())
    }

    /** From anywhere in the rows, Back is the short way to the buttons of the video below, then to the menu. */
    @Test fun backReachesTheDock() {
        runBlocking { for (v in videos) c.db.history().upsert(HistoryEntry(v.id, v.title, v.channelName, "", v.thumbnail, 213, System.currentTimeMillis(), positionMs = 90_000)) }
        show(); settle(1_500)
        playing(); settle(800)
        back(); if (!onTheDock()) back()
        press(KeyEvent.KEYCODE_DPAD_UP); settle(600); press(KeyEvent.KEYCODE_DPAD_RIGHT)
        assertFalse("on a video: ${remoteOn()}", onTheDock())
        shot("dock_resting")
        back(); assertTrue("Back leads to the dock: ${remoteOn()}", onTheDock())
        shot("dock_reached")
        back(); assertTrue("then to the menu: ${remoteOn()}", focused("Home"))
        back(); assertFalse("asks first", compose.activity.isFinishing)
        // Up from the dock leads to the page again, not to the menu.
        press(KeyEvent.KEYCODE_DPAD_DOWN); settle(800); press(KeyEvent.KEYCODE_DPAD_RIGHT); back(); assertTrue(onTheDock())
        press(KeyEvent.KEYCODE_DPAD_UP); settle(600); assertFalse("${remoteOn()}", onTheDock() || focused("Home"))
    }

    @Test fun backLeavesTheVideoInTheDock() {
        playing()
        show()
        compose.runOnUiThread { compose.activity.onBackPressedDispatcher.onBackPressed() }; settle(300)
        compose.runOnUiThread { compose.activity.onBackPressedDispatcher.onBackPressed() }; settle(1_500)
        shot("dock")
        assertTrue("the remote is on the dock's Pause", focused("Play") || focused("Pause"))
        press(KeyEvent.KEYCODE_DPAD_RIGHT); assertTrue(focused("Full screen"))
        press(KeyEvent.KEYCODE_DPAD_RIGHT); if (!focused("Stop")) press(KeyEvent.KEYCODE_DPAD_RIGHT)
        assertTrue(focused("Stop"))
        press(KeyEvent.KEYCODE_DPAD_CENTER)
        assertEquals("Stop ends the video", null, flow<PlayerState>("_state").value.current)
        assertTrue(compose.onAllNodes(hasContentDescription("Full screen")).fetchSemanticsNodes().isEmpty())
        shot("dock_gone")
    }

    private fun back(wait: Long = 1_200) { compose.runOnUiThread { compose.activity.onBackPressedDispatcher.onBackPressed() }; settle(wait) }
    private fun onTheDock() = focused("Play") || focused("Pause") || focused("Full screen") || focused("Stop")

    /** From a video back to Home, with the video in the dock: every key answers, and Back never drops out of the app at once. */
    @Test fun homeAnswersWithAVideoInTheDock() {
        runBlocking { for (v in videos) c.db.history().upsert(HistoryEntry(v.id, v.title, v.channelName, "", v.thumbnail, 213, System.currentTimeMillis(), positionMs = 90_000)) }
        show(); settle(1_500)
        playing(); settle(800)
        compose.runOnUiThread { }
        back(); if (!onTheDock()) back()
        assertTrue("the remote is on the dock: ${remoteOn()}", onTheDock())
        shot("dock_home")
        press(KeyEvent.KEYCODE_DPAD_UP); settle(600)
        assertFalse("up leaves the dock: ${remoteOn()}", onTheDock() || remoteOn().isEmpty())
        press(KeyEvent.KEYCODE_DPAD_RIGHT)
        assertHomeAnswers("above the dock")
        repeat(6) { if (!focused("Home")) press(KeyEvent.KEYCODE_DPAD_UP) }
        assertTrue("up leads to the menu: ${remoteOn()}", focused("Home"))
        press(KeyEvent.KEYCODE_DPAD_DOWN); settle(800)
        assertFalse("down leaves the menu: ${remoteOn()}", focused("Home") || onTheDock() || remoteOn().isEmpty())
        // Another page and back, the video still in the dock.
        open("Subscriptions"); open("Home")
        assertHomeAnswers("after Subscriptions, above the dock")
    }

    /** With every button there is and a long name, the last one still is on the screen and the name has room. */
    @Test fun everyButtonFits() {
        playing()
        flow<PlayerState>("_state").let { f ->
            val s = f.value
            f.value = s.copy(details = s.details!!.copy(channelUrl = "https://www.youtube.com/channel/UCuAXFkgsw1L7xaCfnd5JJOw", channelName = "A channel with quite a long name"), queue = videos, queueIndex = 1,
                captions = listOf(com.streamtube.app.player.TrackOption("en", "English", "en")))
        }
        show()
        press(KeyEvent.KEYCODE_DPAD_DOWN)
        shot("player_full")
        val end = compose.onNode(hasContentDescription("Stop")).fetchSemanticsNode().boundsInRoot
        assertTrue("Stop is cut: $end", end.width > 40f && end.right <= compose.activity.resources.displayMetrics.widthPixels * 0.97f)
        val name = compose.onNode(hasContentDescription("Open the channel A channel with quite a long name")).fetchSemanticsNode().boundsInRoot
        assertTrue("no room for the name: $name", name.width > 200f)
    }

    /** One button leads from a video to Home, wherever it was opened, and the video goes on in the dock. */
    @Test fun homeFromThePlayer() {
        runBlocking { for (v in videos) c.db.history().upsert(HistoryEntry(v.id, v.title, v.channelName, "", v.thumbnail, 213, System.currentTimeMillis(), positionMs = 90_000)) }
        show(); settle(1_500)
        open("Subscriptions")
        playing(); settle(800)
        press(KeyEvent.KEYCODE_DPAD_DOWN)
        repeat(12) { if (!focused("Home, the video goes on below")) press(KeyEvent.KEYCODE_DPAD_RIGHT) }
        assertTrue("the remote reaches Home: ${remoteOn()}", focused("Home, the video goes on below"))
        press(KeyEvent.KEYCODE_DPAD_CENTER); settle(3_000)
        shot("player_home")
        assertFalse("the remote is on Home's videos: ${remoteOn()}", onTheDock() || focused("Home"))
        assertHomeAnswers("from the player")
        assertTrue("the video goes on", flow<PlayerState>("_state").value.current != null)
    }

    @Test fun backLeadsOutStepByStep() {
        runBlocking { for (v in videos) c.db.history().upsert(HistoryEntry(v.id, v.title, v.channelName, "", v.thumbnail, 213, System.currentTimeMillis(), positionMs = 90_000)) }
        show(); settle(1_500)
        playing(); settle(800)
        back(); if (!onTheDock()) back()
        assertTrue(onTheDock())
        back(); assertFalse("Back on the dock closed the app", compose.activity.isFinishing); assertFalse("still on the dock", onTheDock())
        back(); assertFalse("Back on a video closed the app", compose.activity.isFinishing); assertTrue("then the menu: ${remoteOn()}", focused("Home"))
        back(300); assertFalse("Back on the menu closed the app without asking", compose.activity.isFinishing)
        assertTrue(compose.onAllNodes(androidx.compose.ui.test.hasText("Press Back again", substring = true)).fetchSemanticsNodes().isNotEmpty())
        settle(2_000); back(200); assertFalse("a press much later asks anew", compose.activity.isFinishing)
        compose.runOnUiThread { compose.activity.onBackPressedDispatcher.onBackPressed() }
        assertTrue("the second one leaves", compose.activity.isFinishing)
    }

    /** The app's name is on Home, whatever the size of the screen. */
    @Test fun nameOnHome() {
        try {
            for ((edge, size) in listOf(0 to 100, 3 to 100, 5 to 110)) {
                runBlocking { c.settings.set(com.streamtube.app.data.prefs.K.tvEdge, edge); c.settings.set(com.streamtube.app.data.prefs.K.uiScale, size) }
                if (edge == 0) show() else settle(1_500)
                shot("name_$edge")
                val n = compose.onNode(hasContentDescription("BBM-Tube")).fetchSemanticsNode().boundsInRoot
                assertTrue("the name is cut: $n", n.width > 60f && n.left >= 0f)
                val settings = compose.onNode(hasContentDescription("Settings")).fetchSemanticsNode().boundsInRoot
                assertTrue("Settings is squeezed: $settings", settings.width > 30f)
            }
        } finally { runBlocking { c.settings.set(com.streamtube.app.data.prefs.K.tvEdge, 0); c.settings.set(com.streamtube.app.data.prefs.K.uiScale, 100) } }
    }

    @Test fun largerWithRoomAtTheEdges() {
        runBlocking {
            c.settings.set(com.streamtube.app.data.prefs.K.uiScale, 125); c.settings.set(com.streamtube.app.data.prefs.K.tvEdge, 5)
            c.settings.set(com.streamtube.app.data.prefs.K.tvMenuOpen, true); c.settings.set(com.streamtube.app.data.prefs.K.tvMini, "large"); c.settings.set(com.streamtube.app.data.prefs.K.tvHero, false)
        }
        try {
            playing()
            show()
            compose.runOnUiThread { compose.activity.onBackPressedDispatcher.onBackPressed() }; settle(300)
            compose.runOnUiThread { compose.activity.onBackPressedDispatcher.onBackPressed() }; settle(1_500)
            shot("large_dock")
            assertTrue("Stop is in view", compose.onNode(hasContentDescription("Stop")).fetchSemanticsNode().boundsInRoot.width > 30f)
            assertTrue("Settings is in view", compose.onNode(hasContentDescription("Settings")).fetchSemanticsNode().boundsInRoot.width > 30f)
            compose.runOnUiThread { c.player.stop() }; settle(600)
            for (n in listOf("Search", "Settings")) { open(n); shot("large_" + n.lowercase()) }
        } finally {
            runBlocking { c.settings.set(com.streamtube.app.data.prefs.K.uiScale, 100); c.settings.set(com.streamtube.app.data.prefs.K.tvEdge, 0); c.settings.set(com.streamtube.app.data.prefs.K.tvMenuOpen, false); c.settings.set(com.streamtube.app.data.prefs.K.tvMini, "small"); c.settings.set(com.streamtube.app.data.prefs.K.tvHero, true) }
        }
    }

    @Test fun detailsBesideThePicture() {
        playing()
        show()
        press(KeyEvent.KEYCODE_DPAD_DOWN)
        compose.onNode(hasContentDescription("Details") and androidx.compose.ui.test.hasClickAction()).performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick)
        settle(2_500)
        shot("details")
        assertTrue("the panel has the remote", focused("Subscribe"))
    }

    @Test fun theTvGoingOffPausesOnce() {
        var off = 0
        val power = com.streamtube.app.player.TvPower(c.context) { off++ }
        val main = org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper())
        power.hdmi(false); main.idleFor(java.time.Duration.ofSeconds(6)); assertEquals("a TV without a cable is not off", 0, off)
        power.hdmi(true); power.hdmi(false); main.idleFor(java.time.Duration.ofSeconds(1)); power.hdmi(true); main.idleFor(java.time.Duration.ofSeconds(6)); assertEquals("a change of picture mode is not off", 0, off)
        power.hdmi(false); main.idleFor(java.time.Duration.ofSeconds(6)); assertEquals(1, off)
    }

    @Test fun settingsOnTheTv() { show("streamtube://open/downloads"); shot("downloads") }

    @Test fun noticesOnTheTv() {
        runBlocking { c.db.notices().upsertAll(videos.take(4).mapIndexed { i, v -> com.streamtube.app.data.db.Notice("v:${v.id}", "video", v.title, v.channelName, v.thumbnail, "", "https://www.youtube.com/channel/UC$i", System.currentTimeMillis() - i * 20 * 3_600_000L, i > 1) }) }
        show("streamtube://open/notifications"); settle(1_500); shot("notices")
        repeat(4) { press(KeyEvent.KEYCODE_DPAD_DOWN) }; shot("notices_down")
        assertTrue("the remote is lost", compose.onAllNodes(isFocused()).fetchSemanticsNodes().isNotEmpty())
    }

    private fun key(action: Int, code: Int, repeat: Int = 0) = compose.runOnUiThread { compose.activity.dispatchKeyEvent(KeyEvent(0L, 0L, action, code, repeat)) }
    private fun hold(code: Int, repeats: Int) { for (i in 0..repeats) key(KeyEvent.ACTION_DOWN, code, i) }

    /** Every seek of the video, and none that only moves the mark on the timeline. */
    private fun seeks(): List<Long> {
        val all = mutableListOf<Long>()
        compose.runOnUiThread {
            c.player.player.addListener(object : androidx.media3.common.Player.Listener {
                override fun onPositionDiscontinuity(oldPosition: androidx.media3.common.Player.PositionInfo, newPosition: androidx.media3.common.Player.PositionInfo, reason: Int) {
                    if (reason == androidx.media3.common.Player.DISCONTINUITY_REASON_SEEK) all += newPosition.positionMs
                }
            })
        }
        return all
    }

    @Test fun holdingRightSeeksOnceAndBackCancels() {
        playing(); show()
        val seeks = seeks()
        hold(KeyEvent.KEYCODE_DPAD_RIGHT, 6)
        assertEquals("the video waits while the key is held", emptyList<Long>(), seeks.toList())
        key(KeyEvent.ACTION_UP, KeyEvent.KEYCODE_DPAD_RIGHT); settle(800)
        assertEquals("one seek, three steps on", listOf(104_000L), seeks.toList())

        hold(KeyEvent.KEYCODE_DPAD_RIGHT, 6)
        settle(100); shot("player_scrub")
        back(200)
        hold(KeyEvent.KEYCODE_DPAD_RIGHT, 0); settle(100); back(200)
        key(KeyEvent.ACTION_UP, KeyEvent.KEYCODE_DPAD_RIGHT); settle(2_000)
        assertEquals("Back leaves the video where it was", listOf(104_000L), seeks.toList())
        assertTrue("and the controls stay", compose.onAllNodes(hasContentDescription("Stop")).fetchSemanticsNodes().isNotEmpty())
    }

    @Test fun numberKeysJump() {
        playing(); show()
        val seeks = seeks()
        press(KeyEvent.KEYCODE_5)
        assertEquals(listOf(106_500L), seeks.toList())
        assertEquals(null, com.streamtube.app.ui.screens.watch.digitOf(KeyEvent.KEYCODE_DPAD_UP))
        assertEquals(9, com.streamtube.app.ui.screens.watch.digitOf(KeyEvent.KEYCODE_NUMPAD_9))
    }

    @Test fun controlsStayHiddenWhilePaused() {
        playing(); show()
        val controls = { compose.onAllNodes(hasContentDescription("Stop")).fetchSemanticsNodes().size }
        assertEquals(1, controls())
        back(2_500)
        assertEquals("hidden, and they stay so", 0, controls())
        assertTrue("still the full screen: ${remoteOn()}", focused("Video. OK"))
        press(KeyEvent.KEYCODE_DPAD_UP)
        assertEquals("up brings them back", 1, controls())
    }

    @Test fun chaptersAboveTheTimeline() {
        playing(); show()
        press(KeyEvent.KEYCODE_DPAD_UP)
        shot("player_chapters")
        assertTrue("the chapter that plays has the remote: ${remoteOn()}", focused("Chorus"))
        press(KeyEvent.KEYCODE_DPAD_DOWN)
        assertTrue("down leads back: ${remoteOn()}", remoteOn().isNotEmpty() && !focused("Chorus"))
    }

    @Test fun shortsWithTheRemote() {
        com.streamtube.app.ui.screens.shorts.ShortsViewModel.forTests = videos.map { it.copy(isShort = true, durationSec = 30) }
        try {
            runBlocking { for (v in videos) c.db.history().upsert(HistoryEntry(v.id, v.title, v.channelName, "", v.thumbnail, 213, System.currentTimeMillis(), positionMs = 90_000)) }
            show(); settle(1_500)
            repeat(4) { if (!focused("Home")) press(KeyEvent.KEYCODE_DPAD_UP) }
            press(KeyEvent.KEYCODE_DPAD_RIGHT)
            assertTrue("Shorts is next to Home: ${remoteOn()}", focused("Shorts"))
            press(KeyEvent.KEYCODE_DPAD_CENTER); settle(2_000)
            assertTrue("the first Short takes the remote: ${remoteOn()}", focused("Short: ${videos[0].title}"))
            press(KeyEvent.KEYCODE_DPAD_UP)
            assertTrue("up from it leads to the menu: ${remoteOn()}", focused("Shorts"))
            press(KeyEvent.KEYCODE_DPAD_DOWN); settle(600)
            assertTrue("down lands on the page: ${remoteOn()}", focused("Short: ${videos[0].title}"))
            press(KeyEvent.KEYCODE_DPAD_DOWN); settle(800)
            shot("shorts")
            assertTrue("down shows the next one: ${remoteOn()}", focused("Short: ${videos[1].title}"))
            press(KeyEvent.KEYCODE_DPAD_RIGHT)
            assertFalse("right leads to its buttons: ${remoteOn()}", focused("Short: ") || remoteOn().isEmpty())
            press(KeyEvent.KEYCODE_DPAD_LEFT)
            assertTrue("left leads back: ${remoteOn()}", focused("Short: ${videos[1].title}"))
        } finally { com.streamtube.app.ui.screens.shorts.ShortsViewModel.forTests = null }
    }

    @Test fun anOpenPageTakesTheRemoteAgain() {
        show(); open("Settings")
        compose.onNode(hasContentDescription("Settings") and androidx.compose.ui.test.hasClickAction()).performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.RequestFocus)
        settle(400)
        assertTrue("the remote is on Settings: ${remoteOn()}", focused("Settings"))
        press(KeyEvent.KEYCODE_DPAD_CENTER); settle(1_000)
        assertFalse("OK leads into the open page: ${remoteOn()}", focused("Settings") || remoteOn().isEmpty())
    }

    @Test fun nowPlayingLeadsToTheDock() {
        runBlocking { for (v in videos) c.db.history().upsert(HistoryEntry(v.id, v.title, v.channelName, "", v.thumbnail, 213, System.currentTimeMillis(), positionMs = 90_000)) }
        show(); settle(1_500)
        playing(); settle(800)
        back(); if (!onTheDock()) back()
        repeat(8) { if (!focused("Home")) press(KeyEvent.KEYCODE_DPAD_UP) }
        assertTrue("up leads to the menu: ${remoteOn()}", focused("Home"))
        repeat(7) { if (!focused("Now playing")) press(KeyEvent.KEYCODE_DPAD_LEFT) }
        shot("bar_now_playing")
        assertTrue("Now playing is in the bar: ${remoteOn()}", focused("Now playing"))
        press(KeyEvent.KEYCODE_DPAD_CENTER)
        assertTrue("it leads to the dock: ${remoteOn()}", onTheDock())
    }

    @Test fun captionsComeBackInTheirLanguage() {
        val pick = ::captionToShow
        val all = listOf("ar", "de", "en-GB").map { com.streamtube.app.player.TrackOption("t-$it", it, it) }
        assertEquals("de", pick(all, com.streamtube.app.player.TrackOption("old", "German", "de"), "en")!!.language)
        assertEquals("en-GB", pick(all, null, "en")!!.language)
        assertEquals("ar", pick(all, null, "fr")!!.language)
        assertEquals(null, pick(emptyList(), null, "en"))
    }

    @Test fun speedsAndUpNext() {
        assertEquals(1.25f, nextSpeed(1f)); assertEquals(1f, nextSpeed(0.75f)); assertEquals(1f, nextSpeed(3f))
        val s = PlayerState(videos[1], queue = videos, queueIndex = 1)
        assertEquals(videos.drop(2).map { it.id }, upNextList(s).map { it.id })
    }

    @Test fun transferCode() {
        com.streamtube.app.data.transfer.HomeNetwork.forTests = java.net.InetAddress.getByAddress(byteArrayOf(127, 0, 0, 1))
        try { show("streamtube://open/transfer"); compose.onNodeWithText("Close").assertExists(); shotAll("transfer") } finally { com.streamtube.app.data.transfer.HomeNetwork.forTests = null }
    }
}
