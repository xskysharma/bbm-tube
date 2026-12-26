package com.streamtube.app

import androidx.activity.ComponentActivity
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToIndex
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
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
private const val COVER = "w360dp-h380dp-port-night-xxhdpi"
private const val FOLD = "sw748dp-w748dp-h832dp-port-night-xhdpi"
private const val PASSPORT = "sw680dp-w900dp-h680dp-land-night-xhdpi"
private const val TABLET = "sw800dp-w1280dp-h800dp-land-night-xhdpi"
private const val TABLET_UP = "sw800dp-w800dp-h1280dp-port-night-xhdpi"

/** The whole app at the sizes it must suit, from a flip phone's cover to a tablet. The pictures are for looking at. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class ScreenSizesTest {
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
        .map { (id, t) -> VideoItem(id, t, channelName = "Channel $id", channelUrl = "", durationSec = 213, viewCount = 1_400_000, uploadedText = "2 years ago") }

    @Suppress("UNCHECKED_CAST")
    private fun playing(queue: Boolean = false) {
        val v = videos[0]
        val details = VideoDetails(v.id, v.title, "About this video", false, "Rick Astley", "", null, 4_300_000, true, v.viewCount, 18_000_000, "2 years ago", null, 213, v.thumbnail,
            false, false, null, null, emptyList(), emptyList(), emptyList(), listOf(Chapter("The first verse", 0, null), Chapter("Chorus", 60, null)), emptyList(), emptyList(), videos.drop(1), emptyList(), "Music", null, 0)
        val field = c.player.javaClass.getDeclaredField("_state").apply { isAccessible = true }
        (field.get(c.player) as MutableStateFlow<PlayerState>).value = PlayerState(v, details, isPlaying = false, audioOnly = true, queue = if (queue) videos else emptyList(), queueTitle = "Mix: Rick Astley")
        val p = c.player.javaClass.getDeclaredField("_progress").apply { isAccessible = true }
        (p.get(c.player) as MutableStateFlow<com.streamtube.app.player.Progress>).value = com.streamtube.app.player.Progress(positionMs = 74_000, durationMs = 213_000, bufferedMs = 120_000)
    }

    private fun downloads() = runBlocking {
        val base = DownloadEntity(videoId = "dQw4w9WgXcQ", title = videos[0].title, channelName = "Rick Astley", thumbnail = videos[0].thumbnail, durationSec = 213, audioOnly = false, qualityLabel = "2160p", status = DownloadEntity.DONE, progress = 1f, totalBytes = 1_520_000_000)
        val dao = c.db.downloads()
        videos.drop(1).forEachIndexed { i, v -> dao.insert(base.copy(videoId = v.id, title = v.title, channelName = v.channelName, thumbnail = v.thumbnail, totalBytes = 90_000_000L * (i + 1), audioOnly = i == 1, qualityLabel = if (i == 1) "Audio • M4A" else "1080p", createdAt = i.toLong())) }
        val running = dao.insert(base.copy(status = DownloadEntity.RUNNING, progress = 0.42f))
        dao.insert(base.copy(title = "Paused video", status = DownloadEntity.PAUSED, progress = 0.7f, thumbnail = videos[1].thumbnail))
        dao.insert(base.copy(title = "A video that is gone", status = DownloadEntity.FAILED, error = "This video is private"))
        c.downloads.pace.value = mapOf(running to Pace(6_400_000, 95))
    }

    private fun show(name: String, page: String? = null, collapse: Boolean = false, tap: String? = null, then: String? = null) {
        compose.mainClock.autoAdvance = false
        compose.setContent { StreamTubeRoot(c, hooks, if (page != null) flowOf(page) else emptyFlow(), emptyFlow(), emptyFlow()) }
        settle(2_500)
        if (tap != null) { compose.onAllNodes(androidx.compose.ui.test.hasText(tap) or androidx.compose.ui.test.hasContentDescription(tap))[0].performClick(); settle(3_000) }
        if (then != null) { compose.onAllNodes(androidx.compose.ui.test.hasText(then) or androidx.compose.ui.test.hasContentDescription(then))[0].performClick(); settle(3_000) }
        if (collapse) { compose.runOnUiThread { compose.activity.onBackPressedDispatcher.onBackPressed() }; settle(1_500) }
        compose.onRoot().captureRoboImage("screenshots/size_$name.png")
    }

    private fun settle(ms: Long) {
        val end = System.currentTimeMillis() + ms
        while (System.currentTimeMillis() < end) {
            compose.mainClock.advanceTimeBy(100)
            org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idleFor(java.time.Duration.ofMillis(100))
            Thread.sleep(50)
        }
    }

    private fun followed() = runBlocking {
        val now = System.currentTimeMillis()
        listOf("Zee Music Company", "Adele", "Sai Ki Mahima and the Shirdi Temple Channel", "Arijit Singh", "BBC News", "Coldplay", "CarryMinati", "Dude Perfect", "Ed Sheeran", "Éric Rohmer", "Google", "MKBHD", "Marques Two", "NASA", "Numberphile", "Rick Astley", "SET India", "T-Series", "Veritasium", "Vsauce", "3Blue1Brown", "24 News")
            .forEachIndexed { i, n -> c.db.subscriptions().upsert(com.streamtube.app.data.db.Subscription("https://www.youtube.com/channel/UC$i", "UC$i", n, "https://i.ytimg.com/vi/${videos[i % videos.size].id}/mqdefault.jpg", subscribedAt = now - i * 86_400_000L)) }
        val at = videos.mapIndexed { i, v -> com.streamtube.app.data.db.FeedVideo(videoId = v.id, channelUrl = "https://www.youtube.com/channel/UC${i * 3}", title = v.title, channelName = v.channelName, thumbnail = v.thumbnail, durationSec = 213, uploadedAt = now - (i + 1) * 9 * 3_600_000L, viewCount = 1_000_000, isShort = false) }
        c.db.feed().upsert(at)
        c.feed.lastRefresh = now
    }
    @Test @Config(qualifiers = PHONE) fun subscriptionsPhone() { followed(); runBlocking { c.settings.set(com.streamtube.app.data.prefs.K.theme, "dark") }; show("subs_phone", tap = "Subscriptions") }
    @Test @Config(qualifiers = PHONE) fun subscriptionsLight() { followed(); runBlocking { c.settings.set(com.streamtube.app.data.prefs.K.theme, "light") }; show("subs_light", tap = "Subscriptions") }
    @Test @Config(qualifiers = PHONE) fun channelsPhone() { followed(); runBlocking { c.settings.set(com.streamtube.app.data.prefs.K.theme, "dark") }; show("channels_phone", tap = "Subscriptions", then = "See all") }
    @Test @Config(qualifiers = "w1000dp-h720dp-land-hdpi") fun channelsTablet() { followed(); show("channels_tablet", tap = "Subscriptions", then = "See all") }

    @Test @Config(qualifiers = PHONE) fun channelsLight() { followed(); runBlocking { c.settings.set(com.streamtube.app.data.prefs.K.theme, "light"); c.settings.set(com.streamtube.app.data.prefs.K.glassTheme, true) }; show("channels_light", tap = "Subscriptions", then = "See all") }
    @Test @Config(qualifiers = PHONE) fun channelsTiles() { followed(); runBlocking { c.settings.set(com.streamtube.app.data.prefs.K.theme, "dark"); c.settings.set(com.streamtube.app.data.prefs.K.subTiles, true) }; show("channels_tiles", tap = "Subscriptions", then = "See all") }

    /** Shorts is black in either theme: nothing of the light page may show around its bar. */
    private fun shortsBar(name: String, glass: Boolean) {
        runBlocking { c.settings.set(com.streamtube.app.data.prefs.K.theme, "light"); c.settings.set(com.streamtube.app.data.prefs.K.glassBar, glass) }
        show(name, tap = "Shorts")
        val image = android.graphics.BitmapFactory.decodeFile("screenshots/size_$name.png")
        // Left and right edge, beside the bar; above that is the video's own picture.
        val bar = (52 * compose.activity.resources.displayMetrics.density).toInt()
        for (x in listOf(3, image.width - 4)) for (y in image.height - bar until image.height step 3) {
            val p = image.getPixel(x, y)
            org.junit.Assert.assertTrue("light at $x, $y: ${Integer.toHexString(p)}", android.graphics.Color.luminance(p) < 0.25f)
        }
    }
    @Test @Config(qualifiers = PHONE) fun shortsLightGlass() = shortsBar("shorts_light_glass", glass = true)
    @Test @Config(qualifiers = PHONE) fun shortsLightPlain() = shortsBar("shorts_light_plain", glass = false)
    @Test @Config(qualifiers = "w1000dp-h720dp-land-hdpi") fun shortsLightTablet() = shortsBar("shorts_light_tablet", glass = true)

    private fun settings(name: String) {
        compose.mainClock.autoAdvance = false
        compose.setContent {
            val s = c.settings.settings.value
            com.streamtube.app.ui.theme.StreamTubeTheme(s) {
                androidx.compose.runtime.CompositionLocalProvider(com.streamtube.app.ui.LocalContainer provides c, com.streamtube.app.ui.LocalSettings provides s, com.streamtube.app.ui.LocalActions provides java.lang.reflect.Proxy.newProxyInstance(javaClass.classLoader, arrayOf(com.streamtube.app.ui.AppActions::class.java)) { _, m, _ -> if (m.returnType == Boolean::class.javaPrimitiveType) false else null } as com.streamtube.app.ui.AppActions) {
                    androidx.compose.material3.Surface { com.streamtube.app.ui.screens.settings.SettingsScreen(null) }
                }
            }
        }
        settle(1_000)
        compose.onRoot().captureRoboImage("screenshots/size_$name.png")
    }

    @Test @Config(qualifiers = PHONE) fun watchLivePhone() {
        playing()
        val s = c.player.javaClass.getDeclaredField("_state").apply { isAccessible = true }.get(c.player) as MutableStateFlow<PlayerState>
        s.value = s.value.copy(current = videos[0].copy(isLive = true), catchingUp = true)
        val p = c.player.javaClass.getDeclaredField("_progress").apply { isAccessible = true }.get(c.player) as MutableStateFlow<com.streamtube.app.player.Progress>
        p.value = com.streamtube.app.player.Progress(positionMs = 9_000_000, durationMs = 14_400_000, bufferedMs = 9_100_000, live = true)
        show("watch_live_phone")
    }
    /** The bar at the foot of the screen: whole on every width, each place wide enough for a thumb and its word uncut. */
    private fun bar(name: String, light: Boolean = false, glass: Boolean = true) {
        runBlocking { c.settings.set(com.streamtube.app.data.prefs.K.theme, if (light) "light" else "dark"); c.settings.set(com.streamtube.app.data.prefs.K.glassBar, glass) }
        try {
            show(name)
            for (n in listOf("Home", "Shorts", "Subscriptions", "You", "Search", "Voice")) {
                val b = compose.onAllNodes(androidx.compose.ui.test.hasContentDescription(n)).fetchSemanticsNodes().maxBy { it.boundsInRoot.top }.boundsInRoot
                val d = compose.density.density
                org.junit.Assert.assertTrue("$n is too small: ${b.width / d} x ${b.height / d}", b.width / d >= 46f && b.height / d >= 46f)
            }
        } finally { runBlocking { c.settings.set(com.streamtube.app.data.prefs.K.theme, "dark"); c.settings.set(com.streamtube.app.data.prefs.K.glassBar, true) } }
    }

    @Test @Config(qualifiers = PHONE) fun barPhone() = bar("bar_phone")
    @Test @Config(qualifiers = PHONE) fun barLight() = bar("bar_light", light = true)
    @Test @Config(qualifiers = PHONE) fun barSolid() = bar("bar_solid", glass = false)
    @Test @Config(qualifiers = "w360dp-h760dp-420dpi") fun barNarrow() { bar("bar_narrow"); compose.onNodeWithText("Premium").assertIsDisplayed() }
    @Test @Config(qualifiers = TABLET) fun barTablet() = bar("bar_tablet")

    /** A finger that slides along the bar chooses the place it lets go on; the voice button listens. */
    @Test @Config(qualifiers = PHONE) fun barSlides() {
        runBlocking { c.settings.set(com.streamtube.app.data.prefs.K.theme, "dark") }
        show("bar_still")
        val bar = compose.onNodeWithContentDescription("Home")
        val d = compose.density.density
        bar.performTouchInput { down(center); moveBy(androidx.compose.ui.geometry.Offset(30 * d, 0f)); moveBy(androidx.compose.ui.geometry.Offset(width * 1.5f, 0f)) }
        settle(500); compose.onRoot().captureRoboImage("screenshots/size_bar_sliding.png")
        bar.performTouchInput { moveBy(androidx.compose.ui.geometry.Offset(width * 1.2f, 0f)); up() }
        settle(1_200)
        compose.onNodeWithContentDescription("You").assertIsSelected()
        compose.onNodeWithContentDescription("Voice").performClick(); settle(1_200)
        // The first time, the microphone is asked for.
        val asked = org.robolectric.Shadows.shadowOf(compose.activity).lastRequestedPermission
        val started = org.robolectric.Shadows.shadowOf(compose.activity).nextStartedActivity
        org.junit.Assert.assertTrue("it listens: $asked $started", asked != null || started != null || compose.onAllNodes(androidx.compose.ui.test.isRoot()).fetchSemanticsNodes().size > 1)
    }
    @Test @Config(qualifiers = PHONE) fun transferBackup() { atHome(); show("transfer_backup", "streamtube://open/transfer", tap = "Backup"); compose.onNodeWithText("Import a file").assertExists() }

    private fun flyout(name: String, tab: String, light: Boolean = false) {
        followed(); runBlocking { c.settings.set(com.streamtube.app.data.prefs.K.theme, if (light) "light" else "dark") }
        show("bar_phone")
        compose.onNodeWithContentDescription(tab).performTouchInput { longClick() }; settle(1_200)
        compose.onRoot().captureRoboImage("screenshots/size_$name.png")
        compose.onNodeWithText(if (tab == "You") "Watch later" else "See all").assertExists()
        // Held, a place does not open its page.
        compose.onNodeWithText("Your channels").assertDoesNotExist()
    }
    @Test @Config(qualifiers = PHONE) fun flyoutSubscriptions() = flyout("flyout_subs", "Subscriptions")
    @Test @Config(qualifiers = PHONE) fun flyoutYou() = flyout("flyout_you", "You", light = true)

    /** The lens is accepted by the system's own shader compiler. */
    @Test @Config(qualifiers = PHONE) fun lensCompiles() { com.streamtube.app.ui.components.lensEffect(800f, 180f, 90f, 3f, true) }

    /** Share asks for the moment, and the link says it. */
    @Test @Config(qualifiers = PHONE) fun sharePhone() {
        playing(); show("watch_share")
        compose.onAllNodesWithText("Share").onFirst().performClick(); settle(1_500)
        compose.onNodeWithText("Start at", substring = true).assertExists()
        shotTop("share")
        compose.onNodeWithText("Copy link").performClick(); settle(800)
        val clip = compose.activity.getSystemService(android.content.ClipboardManager::class.java).primaryClip!!.getItemAt(0).text.toString()
        org.junit.Assert.assertTrue(clip, Regex("https://youtu\\.be/[\\w-]{11}(\\?t=\\d+)?").matches(clip))
    }
    @Test @Config(qualifiers = PHONE) fun linksPhone() {
        compose.mainClock.autoAdvance = false
        compose.setContent { com.streamtube.app.ui.theme.StreamTubeTheme(c.settings.current) { androidx.compose.runtime.CompositionLocalProvider(com.streamtube.app.ui.LocalContainer provides c, com.streamtube.app.ui.LocalSettings provides c.settings.current) { com.streamtube.app.ui.LinkSetupPanel {} } } }
        settle(1_500); shotTop("links")
        compose.onNodeWithText("Give them to BBM-Tube").assertExists()
    }
    /** A panel lives in a window of its own: the topmost one is the picture. */
    private fun shotTop(name: String) { compose.onAllNodes(androidx.compose.ui.test.isRoot()).let { it[it.fetchSemanticsNodes().size - 1] }.captureRoboImage("screenshots/size_$name.png") }

    @Test @Config(qualifiers = PHONE) fun watchPhone() { playing(); show("watch_phone") }
    @Test @Config(qualifiers = "w874dp-h402dp-land-420dpi") fun watchFullscreen() { playing(); show("watch_fullscreen") }
    @Test @Config(qualifiers = COVER) fun watchCover() { playing(); show("watch_cover") }
    @Test @Config(qualifiers = FOLD) fun watchFold() { playing(); show("watch_fold") }
    @Test @Config(qualifiers = PASSPORT) fun watchPassport() { playing(queue = true); show("watch_passport") }
    @Test @Config(qualifiers = TABLET) fun watchTablet() { playing(queue = true); show("watch_tablet") }
    @Test @Config(qualifiers = TABLET_UP) fun watchTabletUpright() { playing(queue = true); show("watch_tablet_up") }
    @Test @Config(qualifiers = TABLET_UP) fun commentsTabletUpright() { playing(queue = true); show("comments_tablet_up", tap = "Comments") }
    @Test @Config(qualifiers = TABLET) fun miniTablet() { playing(); show("mini_tablet", collapse = true) }
    @Test @Config(qualifiers = PHONE) fun miniPhone() {
        playing(); show("mini_phone", collapse = true)
        // Both round buttons stand clear of the small window, not under it.
        val pixels = compose.density.density
        val window = compose.activity.resources.displayMetrics.heightPixels
        val search = compose.onNodeWithContentDescription("Search").fetchSemanticsNode().boundsInRoot
        org.junit.Assert.assertTrue("search ends at ${search.bottom} of $window", window - search.bottom > 150 * pixels)
    }
    /** YouTube doubts the network: the viewer is told what helps, and can do it from there. */
    @Test @Config(qualifiers = PHONE) fun notABot() {
        playing(); show("not_a_bot_before")
        @Suppress("UNCHECKED_CAST")
        val state = c.player.javaClass.getDeclaredField("_state").apply { isAccessible = true }.get(c.player) as kotlinx.coroutines.flow.MutableStateFlow<com.streamtube.app.player.PlayerState>
        state.value = state.value.copy(loading = false, error = "YouTube ${com.streamtube.app.player.BOT_CHECK}. This comes from YouTube, not from the app, and mostly passes after a while or on another network. Signing in with Google often helps.")
        settle(600)
        compose.onRoot().captureRoboImage("screenshots/size_not_a_bot.png")
        compose.onNodeWithText("Retry").assertExists()
        compose.onNodeWithText("Sign in").performClick(); settle(1_500)
        compose.onRoot().captureRoboImage("screenshots/size_not_a_bot_account.png")
    }
    private fun accent(name: String, colour: Long, light: Boolean) { runBlocking { c.settings.set(com.streamtube.app.data.prefs.K.accent, colour) }; try { bar(name, light) } finally { runBlocking { c.settings.set(com.streamtube.app.data.prefs.K.accent, 0xFFFF0033) } } }
    @Test @Config(qualifiers = PHONE) fun accentBlue() = accent("accent_blue", 0xFF2F7DF6, false)
    @Test @Config(qualifiers = PHONE) fun accentYellow() = accent("accent_yellow", 0xFFFFC400, true)
    @Test @Config(qualifiers = PHONE) fun accentWhite() = accent("accent_white", 0xFFF2F2F2, false)
    /** Sideways there is no room above the small window: the pill stands beside it. */
    @Test @Config(qualifiers = "w800dp-h360dp-land-night-xhdpi") fun miniSideways() {
        playing(); show("mini_sideways", collapse = true)
        // The first way back only left the full screen.
        compose.runOnUiThread { compose.activity.onBackPressedDispatcher.onBackPressed() }; settle(1_500)
        compose.onRoot().captureRoboImage("screenshots/size_mini_sideways.png")
        for (n in listOf("Search", "Voice")) {
            val b = compose.onNodeWithContentDescription(n).fetchSemanticsNode().boundsInRoot
            org.junit.Assert.assertTrue("$n ends at ${b.right / 2f} dp", b.right / 2f < 800f - 200f && b.left > 0f)
        }
    }
    @Test @Config(qualifiers = PHONE) fun downloadsPhone() { downloads(); show("downloads_phone", "streamtube://open/downloads") }
    @Test @Config(qualifiers = COVER) fun downloadsCover() { downloads(); show("downloads_cover", "streamtube://open/downloads") }
    @Test @Config(qualifiers = TABLET) fun downloadsTablet() { downloads(); show("downloads_tablet", "streamtube://open/downloads") }
    @Test @Config(qualifiers = TABLET_UP) fun downloadsTabletUpright() { downloads(); show("downloads_tablet_up", "streamtube://open/downloads") }
    @Test @Config(qualifiers = PHONE) fun settingsPhone() = settings("settings_phone")
    @Test @Config(qualifiers = TABLET) fun settingsTablet() = settings("settings_tablet")
    @Test @Config(qualifiers = COVER) fun settingsCover() = settings("settings_cover")

    // Moving channels by QR code
    private fun atHome() {
        com.streamtube.app.data.transfer.HomeNetwork.forTests = java.net.NetworkInterface.getNetworkInterfaces().asSequence().flatMap { it.inetAddresses.asSequence() }.firstOrNull { it is java.net.Inet4Address && (it.isSiteLocalAddress || it.isLinkLocalAddress) } ?: java.net.InetAddress.getByAddress(byteArrayOf(127, 0, 0, 1))
        org.robolectric.Shadows.shadowOf(c.context.packageManager).setSystemFeature(android.content.pm.PackageManager.FEATURE_CAMERA_ANY, true)
    }
    @org.junit.After fun leaveHome() { com.streamtube.app.data.transfer.HomeNetwork.forTests = null }
    @Test @Config(qualifiers = PHONE) fun transferScan() { atHome(); show("transfer_scan", "streamtube://open/transfer") }
    @Test @Config(qualifiers = PHONE) fun transferCode() {
        atHome(); show("transfer_code", "streamtube://open/transfer", tap = "My code")
        // As a camera sees it: rounded corners, the logo's colours and all.
        val seen = com.streamtube.app.ui.transfer.readCode(android.graphics.BitmapFactory.decodeFile("screenshots/size_transfer_code.png"))
        org.junit.Assert.assertTrue("read: $seen", seen!!.startsWith(com.streamtube.app.data.transfer.TransferCode.LINK) && seen.length == 44)
    }
    @Test @Config(qualifiers = TABLET) fun transferTablet() { atHome(); show("transfer_tablet", "streamtube://open/transfer", tap = "My code") }
    @Test @Config(qualifiers = PHONE) fun transferLinkAsksFirst() {
        atHome()
        show("transfer_link", com.streamtube.app.data.transfer.TransferCode.new(java.net.InetAddress.getByAddress(byteArrayOf(10, 0, 0, 7)), 50000).link)
        compose.onNodeWithText("Connect").assertExists()
    }
    @Test @Config(qualifiers = PHONE) fun transferChoices() = runBlocking {
        atHome()
        fun ch(n: Int) = com.streamtube.app.data.db.Subscription("https://www.youtube.com/channel/UC" + "$n".padStart(22, 'a'), "UC" + "$n".padStart(22, 'a'), "Channel $n", null)
        c.db.subscriptions().insertAll((1..12).map(::ch))
        val here = com.streamtube.app.data.transfer.HomeNetwork.address(c.context)!!
        org.junit.Assume.assumeFalse(here.isLoopbackAddress)
        com.streamtube.app.data.transfer.TransferHost(here, "Living room TV", true, { (9..60).map(::ch) }, { it.size }) {}.use { h -> show("transfer_choices", h.code.link, tap = "Connect") }
    }

    // The notification centre
    @Suppress("UNCHECKED_CAST")
    private fun update(state: com.streamtube.app.data.update.UpdateState) {
        (c.updater.javaClass.getDeclaredField("_state").apply { isAccessible = true }.get(c.updater) as MutableStateFlow<com.streamtube.app.data.update.UpdateState>).value = state
    }
    private val release = com.streamtube.app.data.update.AppRelease("2.1.0", "New things", "y.apk", "https://github.com/x/y.apk", 90_000_000, "ab")
    private fun notices(theme: String = "dark") {
        runBlocking {
            c.settings.set(com.streamtube.app.data.prefs.K.theme, theme)
            val now = System.currentTimeMillis(); val h = 3_600_000L
            fun n(i: Int, kind: String, title: String, text: String, hours: Long, seen: Boolean) = com.streamtube.app.data.db.Notice("${kind.first()}:$i", kind, title, text, if (kind == "update") "" else videos[i % videos.size].thumbnail, "", if (kind == "video") "https://www.youtube.com/channel/UC$i" else "", now - hours * h, seen)
            c.db.notices().clear()
            c.db.notices().upsertAll(listOf(
                n(0, "video", videos[0].title, "Rick Astley", 0, false), n(1, "video", videos[1].title, "officialpsy", 1, false), n(2, "download", videos[2].title, "Downloaded, 214 MB", 2, false),
                n(3, "failed", videos[3].title, "This video is private", 26, true), n(4, "video", videos[4].title, "Ed Sheeran", 30, true), n(5, "update", "BBM-Tube 2.0.5 is ready", "Open to install it", 200, true),
            ))
        }
        update(com.streamtube.app.data.update.UpdateState.Downloading(release, 0.62f, false))
    }
    @Test @Config(qualifiers = PHONE) fun noticesPhone() { notices(); show("notices_phone", "streamtube://open/notifications"); compose.onNodeWithText("Downloads").performClick(); settle(800); compose.onNodeWithText(videos[0].title).assertDoesNotExist(); update(com.streamtube.app.data.update.UpdateState.Idle) }
    @Test @Config(qualifiers = PHONE) fun noticesLight() { notices("light"); update(com.streamtube.app.data.update.UpdateState.Ready(release)); show("notices_light", "streamtube://open/notifications"); update(com.streamtube.app.data.update.UpdateState.Idle) }
    @Test @Config(qualifiers = TABLET) fun noticesTablet() { notices(); show("notices_tablet", "streamtube://open/notifications"); update(com.streamtube.app.data.update.UpdateState.Idle) }
    @Test @Config(qualifiers = PHONE) fun noticesNone() { runBlocking { c.db.notices().clear() }; show("notices_none", "streamtube://open/notifications") }
    @Test @Config(qualifiers = PHONE) fun homeBell() { notices(); show("home_bell"); compose.onNode(androidx.compose.ui.test.hasContentDescription("Notifications", substring = true)).performClick(); settle(2_000); compose.onNodeWithText("Today").assertExists(); update(com.streamtube.app.data.update.UpdateState.Idle) }
    @Test @Config(qualifiers = PHONE) fun settingsNotices() = show("settings_notices", "streamtube://open/notifications", tap = null).also {
        compose.onNode(androidx.compose.ui.test.hasContentDescription("Notification settings")).performClick(); settle(2_000); compose.onRoot().captureRoboImage("screenshots/size_settings_notices.png")
    }

    /** The small window puts the pages away and brings them back as they were. */
    @Test @Config(qualifiers = PHONE) fun pagesComeBackFromTheSmallWindow() {
        playing()
        runBlocking { c.db.notices().clear(); c.db.notices().upsertAll((1..60).map { com.streamtube.app.data.db.Notice("v:$it", "video", "Video number $it", "Someone", "", "", "", System.currentTimeMillis() - it * 1000L, true) }) }
        var small by androidx.compose.runtime.mutableStateOf(false)
        val h = object : ActivityHooks by hooks { override val isInPictureInPicture get() = small }
        compose.mainClock.autoAdvance = false
        compose.setContent { StreamTubeRoot(c, h, flowOf("streamtube://open/notifications"), emptyFlow(), emptyFlow()) }
        settle(2_500)
        compose.onNode(androidx.compose.ui.test.hasScrollToIndexAction() and androidx.compose.ui.test.hasAnyDescendant(androidx.compose.ui.test.hasText("Video number 1"))).performScrollToIndex(40)
        settle(500)
        val seen = compose.onAllNodes(androidx.compose.ui.test.hasText("Video number", substring = true)).fetchSemanticsNodes().size
        org.junit.Assert.assertTrue("scrolled", seen > 0 && compose.onAllNodes(androidx.compose.ui.test.hasText("Video number 1")).fetchSemanticsNodes().isEmpty())
        small = true; settle(500)
        compose.onNodeWithText("Notifications").assertDoesNotExist()
        small = false; settle(1_500)
        compose.onNodeWithText("Notifications").assertExists()
        compose.onNodeWithText("Video number 1").assertDoesNotExist()
        runBlocking { c.db.notices().clear() }
    }
}
