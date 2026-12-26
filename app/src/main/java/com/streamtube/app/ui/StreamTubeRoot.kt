package com.streamtube.app.ui

import androidx.compose.material.icons.rounded.Notifications
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.HourglassTop
import androidx.compose.material.icons.rounded.QrCode2
import androidx.compose.material.icons.rounded.PlayCircle
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.Subscriptions
import androidx.compose.material.icons.rounded.VideoLibrary
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Mic
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.foundation.layout.navigationBarsIgnoringVisibility
import com.streamtube.app.ui.components.glass
import com.streamtube.app.ui.components.pageLight
import androidx.compose.foundation.focusGroup
import androidx.compose.ui.focus.focusRestorer
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.res.stringResource
import com.streamtube.app.R
import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.content.res.Configuration
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContentTransitionScope
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.graphics.graphicsLayer
import com.streamtube.app.ui.components.pressScale
import androidx.compose.ui.Modifier
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.ui.draw.clip
import dev.chrisbanes.haze.hazeEffect
import dev.chrisbanes.haze.hazeSource
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.navigation.NavBackStackEntry
import androidx.navigation.NavDestination.Companion.hasRoute
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.toRoute
import com.streamtube.app.AppContainer
import com.streamtube.app.data.ResolvedLink
import com.streamtube.app.data.model.VideoItem
import com.streamtube.app.data.update.about
import com.streamtube.app.player.PlayerEvent
import com.streamtube.app.ui.components.DownloadDialog
import com.streamtube.app.ui.components.LocalGlass
import com.streamtube.app.ui.components.SaveToPlaylistSheet
import com.streamtube.app.ui.components.VideoMenuSheet
import com.streamtube.app.ui.focusRing
import com.streamtube.app.ui.icons.AppIcons
import com.streamtube.app.ui.screens.channel.ChannelScreen
import com.streamtube.app.ui.screens.downloads.DownloadsScreen
import com.streamtube.app.ui.screens.home.HomeScreen
import com.streamtube.app.ui.screens.subscriptions.ChannelsScreen
import com.streamtube.app.ui.screens.library.HistoryScreen
import com.streamtube.app.ui.screens.library.LibraryScreen
import com.streamtube.app.ui.screens.library.LocalPlaylistScreen
import com.streamtube.app.ui.screens.playlist.PlaylistScreen
import com.streamtube.app.ui.screens.search.SearchScreen
import com.streamtube.app.ui.voice.VoiceAsk
import com.streamtube.app.ui.voice.VoicePanel
import com.streamtube.app.ui.screens.settings.SettingsScreen
import com.streamtube.app.ui.screens.shorts.ShortsScreen
import com.streamtube.app.ui.screens.subscriptions.SubscriptionsScreen
import com.streamtube.app.ui.screens.watch.PlayerSheet
import com.streamtube.app.ui.screens.watch.PlayerSheetState
import com.streamtube.app.ui.screens.watch.VideoSurface
import com.streamtube.app.ui.theme.OverVideoTheme
import com.streamtube.app.ui.theme.StatusBarOverVideo
import com.streamtube.app.ui.theme.StreamTubeTheme
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

/** What the activity does for the UI: fullscreen, picture-in-picture, the media session. */
internal val LocalMediaActionOpen = androidx.compose.runtime.compositionLocalOf { false }

internal class MediaTapGate {
    private var next = 0L
    fun accept(now: Long): Boolean {
        if (now < next) return false
        next = now + 550L
        return true
    }
}

interface ActivityHooks {
    val isInPictureInPicture: Boolean
    fun setFullscreen(on: Boolean, portraitVideo: Boolean)
    fun ensureMediaSession()
    fun setPipSourceRect(rect: android.graphics.Rect?) {}
    /** Opens the small window now; null where the device has none. */
    val enterPip: (() -> Unit)? get() = null
    /** Emits when the device is turned upright during landscape fullscreen (#488). */
    val exitFullscreen: kotlinx.coroutines.flow.Flow<Unit> get() = kotlinx.coroutines.flow.emptyFlow()
}

private data class MenuTarget(val video: VideoItem, val playlistId: Long?, val fromHistory: Boolean)

data class ShortsSession(val list: List<VideoItem>, val start: Int)

internal const val LINKS_HINT = "streamtube://open/links-hint"

private data class Tab(val route: Any, val label: Int, val icon: ImageVector, val iconSelected: ImageVector)

@Composable
fun StreamTubeRoot(container: AppContainer, hooks: ActivityHooks, links: Flow<String>, openPlayer: Flow<Unit>, openDownloads: Flow<Unit>) {
    val settings by container.settings.settings.collectAsState()
    StreamTubeTheme(settings) {
        val context = LocalContext.current
        val nav = rememberNavController()
        val television = LocalTelevision.current
        val screenWidth = LocalConfiguration.current.screenWidthDp
        val sheet = remember { PlayerSheetState(screenWidth) }
        sheet.progress.calm = LocalTelevision.current
        LaunchedEffect(screenWidth) { sheet.fit(screenWidth) }
        val snackbar = remember { SnackbarHostState() }
        val scope = rememberCoroutineScope()
        var menuFor by remember { mutableStateOf<MenuTarget?>(null) }
        var saveFor by remember { mutableStateOf<VideoItem?>(null) }
        var downloadFor by remember { mutableStateOf<VideoItem?>(null) }
        var listening by remember { mutableStateOf(false) }
        var shareFor by remember { mutableStateOf<Pair<VideoItem, Long?>?>(null) }
        var flyout by remember { mutableStateOf<Pair<Flyout, androidx.compose.ui.unit.Dp>?>(null) }
        var settingLinks by remember { mutableStateOf(false) }
        // Whether channels are being moved, and the code of the link that was opened for it.
        var movingChannels by rememberSaveable { mutableStateOf(false) }
        var movingCode by rememberSaveable { mutableStateOf<String?>(null) }
        var searchBySpeech by remember { mutableStateOf<((String) -> Unit)?>(null) }
        var shortsSession by remember { mutableStateOf<ShortsSession?>(null) }
        val reselect = remember { kotlinx.coroutines.flow.MutableSharedFlow<Any>(extraBufferCapacity = 4) }
        var activeTab by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf<String?>(null) }
        val manager = container.player
        val playerState by manager.state.collectAsState()
        val notificationPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { }

        val taps = remember { MediaTapGate() }
        var sharing by remember { mutableStateOf(false) }
        // Some share menus never say that they were left.
        androidx.lifecycle.compose.LifecycleResumeEffect(Unit) { sharing = false; onPauseOrDispose { } }
        val chooser = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { sharing = false }
        fun blocked() = sharing || downloadFor != null || !taps.accept(android.os.SystemClock.elapsedRealtime())
        // From the player to Home in one step: the remote then goes to the videos, not to the dock.
        var homeward by remember { mutableStateOf(false) }
        val actions = remember(nav) {
            object : AppActions {
                private var opened: Any? = null
                private var openedAt = 0L
                /** Two quick taps on one thing open it once. */
                private fun go(route: Any, options: androidx.navigation.NavOptionsBuilder.() -> Unit = {}) {
                    val now = android.os.SystemClock.uptimeMillis()
                    if (route == opened && now - openedAt < 320) return
                    opened = route; openedAt = now
                    nav.navigate(route, options)
                }
                override fun playVideo(video: VideoItem, queue: List<VideoItem>?, queueTitle: String?, startMs: Long?) {
                    manager.play(video, queue, queueTitle, startMs)
                    sheet.panel = null
                    scope.launch { if (television) sheet.fullscreen = true; sheet.expand() }
                }
                override fun playOffline(video: VideoItem, uri: android.net.Uri) {
                    manager.playOffline(video, uri)
                    sheet.panel = null
                    scope.launch { if (television) sheet.fullscreen = true; sheet.expand() }
                }
                override fun openShort(video: VideoItem, list: List<VideoItem>) {
                    val shorts = list.filter { it.isShort }.ifEmpty { listOf(video) }
                    shortsSession = ShortsSession(shorts, shorts.indexOfFirst { it.id == video.id }.coerceAtLeast(0))
                    collapsePlayer()
                    go(ShortsViewerRoute)
                }
                override fun openChannel(url: String, name: String?) { collapsePlayer(); go(ChannelRoute(url, name)) }
                override fun openPlaylist(url: String) { collapsePlayer(); go(PlaylistRoute(url)) }
                override fun openLocalPlaylist(id: Long) { collapsePlayer(); go(LocalPlaylistRoute(id)) }
                override fun openSearch(query: String?) { collapsePlayer(); go(SearchRoute(query)) }
                override fun listen(search: ((String) -> Unit)?) { searchBySpeech = search; listening = true }
                override fun openSettings(category: String?) { collapsePlayer(); go(SettingsRoute(category)) }
                override fun moveChannels(code: String?) { movingCode = code; movingChannels = true }
                override fun openHistory() { go(HistoryRoute) }
                override fun openAccount() { collapsePlayer(); go(AccountRoute) { launchSingleTop = true } }
                override fun openDownloads() { collapsePlayer(); go(DownloadsRoute) }
                override fun openNotices() { collapsePlayer(); go(NoticesRoute) }
                override fun openSubscriptionsManager() { go(ChannelsRoute) }
                override fun showVideoMenu(video: VideoItem, playlistId: Long?, fromHistory: Boolean) { menuFor = MenuTarget(video, playlistId, fromHistory) }
                override fun download(video: VideoItem) {
                    if (blocked()) return
                    val s = container.settings.current
                    if (!s.dlOneTap) { downloadFor = video; return }
                    // The app scope: the page may be gone before the row is written.
                    container.scope.launch {
                        val had = container.db.downloads().latest(video.id)
                        val message = when (had?.status) {
                            null, com.streamtube.app.data.db.DownloadEntity.FAILED -> { container.downloads.enqueueAll(listOf(video), com.streamtube.app.data.ytdlp.DownloadPlan.usual(s)); "Download started" }
                            com.streamtube.app.data.db.DownloadEntity.DONE -> "Already downloaded"
                            else -> "Already downloading"
                        }
                        toast(message, "View") { openDownloads() }
                    }
                }
                override fun share(title: String, url: String) {
                    val send = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, url).putExtra(Intent.EXTRA_SUBJECT, title)
                    if (blocked()) return
                    sharing = true
                    try {
                        chooser.launch(Intent.createChooser(send, "Share").addFlags(Intent.FLAG_ACTIVITY_NO_USER_ACTION))
                    } catch (_: RuntimeException) {
                        sharing = false
                        toast("Could not open the share menu")
                    }
                }
                override fun copyMoment(video: VideoItem, atMs: Long?) {
                    if (blocked()) return
                    val link = VideoLink.of(video.id, atMs)
                    context.getSystemService(android.content.ClipboardManager::class.java)?.setPrimaryClip(android.content.ClipData.newPlainText("Link", link))
                    toast(if (atMs != null && atMs >= 1000) "Link at ${com.streamtube.app.util.Format.position(atMs)} copied" else "Link copied", "Share") { share(video.title, link) }
                }
                override fun shareVideo(video: VideoItem, atMs: Long?) { if (!blocked()) shareFor = video to atMs }
                override fun setUpLinks() { settingLinks = true }
                override fun openUrl(url: String) {
                    // YouTube's addresses may lead back here: these few are for the browser.
                    if (com.streamtube.app.MainActivity.isYouTubeLink(url)) {
                        val web = Intent.makeMainSelectorActivity(Intent.ACTION_MAIN, Intent.CATEGORY_APP_BROWSER).setData(android.net.Uri.parse(url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                        runCatching { context.startActivity(web) }.onFailure { toast("This page can only be opened in a browser") }
                        return
                    }
                    runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, android.net.Uri.parse(url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
                        // Most TVs have no browser.
                        .onFailure { toast("Open ${url.removePrefix("https://")} on your phone or computer") }
                }
                override fun toast(message: String, actionLabel: String?, action: (() -> Unit)?) {
                    scope.launch {
                        snackbar.currentSnackbarData?.dismiss()
                        val r = snackbar.showSnackbar(message, actionLabel, duration = SnackbarDuration.Short)
                        if (r == SnackbarResult.ActionPerformed) action?.invoke()
                    }
                }
                override fun goHome() {
                    opened = null
                    homeward = true
                    nav.navigate(HomeRoute) { popUpTo(nav.graph.findStartDestination().id); launchSingleTop = true }
                    scope.launch { sheet.collapse(); kotlinx.coroutines.delay(2_000); homeward = false }
                }
                override fun back() {
                    // Two quick taps on the arrow must not take the first page away as well.
                    if (nav.previousBackStackEntry != null) {
                        opened = null
                        nav.popBackStack()
                    }
                }
                override fun handleLink(url: String): Boolean {
                    if (!Regex("(youtube\\.com|youtu\\.be|youtube-nocookie\\.com)", RegexOption.IGNORE_CASE).containsMatchIn(url)) return false
                    VideoLink.searchOf(url)?.let { openSearch(it); return true }
                    when (android.net.Uri.parse(url).path?.trimEnd('/')) {
                        "" -> return true
                        "/feed/subscriptions" -> { openSubscriptionsManager(); return true }
                        "/feed/history" -> { openHistory(); return true }
                    }
                    scope.launch {
                        when (val r = container.youtube.resolveLink(url)) {
                            is ResolvedLink.Video -> playVideo(VideoItem(r.id, ""), startMs = r.startSec * 1000)
                            is ResolvedLink.Channel -> openChannel(r.url)
                            is ResolvedLink.Playlist -> openPlaylist(r.url)
                            null -> openUrl(url)
                        }
                    }
                    return true
                }
                private fun collapsePlayer() {
                    if (sheet.progress.value > 0.5f && manager.state.value.current != null) scope.launch { sheet.collapse() }
                }
            }
        }

        LaunchedEffect(Unit) {
            links.collect {
                when {
                    // Shared from another app because it doesn't open here by itself yet: said once.
                    it == LINKS_HINT -> actions.toast("YouTube links can open here by themselves", "Set up") { settingLinks = true }
                    it == "streamtube://open/search" -> actions.openSearch()
                    it == "streamtube://open/voice" -> actions.listen()
                    it == "streamtube://open/transfer" -> actions.moveChannels()
                    it.startsWith(com.streamtube.app.data.transfer.TransferCode.LINK, ignoreCase = true) -> actions.moveChannels(it)
                    it == "streamtube://open/downloads" -> actions.openDownloads()
                    it == com.streamtube.app.data.notices.Notices.CENTRE -> actions.openNotices()
                    it == com.streamtube.app.data.notices.Notices.UPDATE -> {
                        if (container.updater.state.value.about != null) container.updater.showDialog(true)
                        else container.scope.launch { container.updater.check(manual = true) }
                    }
                    it == "streamtube://open/history" -> actions.openHistory()
                    it == "streamtube://open/incognito" -> {
                        container.settings.set(com.streamtube.app.data.prefs.K.incognito, true)
                        actions.toast("Incognito is on")
                    }
                    actions.handleLink(it) -> Unit
                    // A link to another site: yt-dlp knows well over a thousand of them.
                    it.startsWith("http://") || it.startsWith("https://") -> downloadFor = VideoItem(id = it, title = it, thumbnail = "")
                    else -> actions.openSearch(it)
                }
            }
        }
        LaunchedEffect(Unit) { openPlayer.collect { if (manager.state.value.current != null) { if (television) sheet.fullscreen = true; sheet.expand() } } }
        LaunchedEffect(Unit) { openDownloads.collect { actions.openDownloads() } }
        // An update that came in the background says so once, and waits: it never covers what is being watched.
        LaunchedEffect(Unit) {
            var getting = false
            container.updater.state.collect { s ->
                if (s is com.streamtube.app.data.update.UpdateState.Ready && getting) actions.toast("BBM-Tube ${s.release.version} is ready", "Install") { container.updater.install(s.release) }
                if (s is com.streamtube.app.data.update.UpdateState.Error && getting) actions.toast("The update stopped", "View") { actions.openNotices() }
                getting = s is com.streamtube.app.data.update.UpdateState.Downloading
            }
        }
        LaunchedEffect(Unit) { container.accountSync.results.collect { actions.toast(it.summary()) } }
        LaunchedEffect(Unit) {
            manager.events.collect { e ->
                when (e) {
                    is PlayerEvent.Skipped -> actions.toast("Skipped ${e.segment.category.label.lowercase()}", "Undo") { manager.undoSkip(e) }
                    is PlayerEvent.Message -> actions.toast(e.text)
                }
            }
        }
        val hasPlayer = playerState.current != null
        LaunchedEffect(hasPlayer) {
            if (hasPlayer) {
                hooks.ensureMediaSession()
                if (!television && Build.VERSION.SDK_INT >= 33 && ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
                    notificationPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
                }
            } else {
                sheet.fullscreen = false
                sheet.progress.snapTo(1f)
            }
        }
        // Fullscreen follows the sheet; rotating to landscape opens it (Settings › Player).
        val portraitVideo = playerState.aspectRatio < 0.95f
        LaunchedEffect(sheet.fullscreen, portraitVideo) { hooks.setFullscreen(sheet.fullscreen, portraitVideo) }
        val orientation = LocalConfiguration.current.orientation
        // A tablet or an open foldable has room for the whole watch page when it lies on its side.
        val largeScreen = LocalConfiguration.current.smallestScreenWidthDp >= 600
        var autoFullscreen by remember { mutableStateOf(false) }
        LaunchedEffect(Unit) { hooks.exitFullscreen.collect { if (sheet.fullscreen && !sheet.locked) { sheet.fullscreen = false; autoFullscreen = false } } }
        LaunchedEffect(orientation) {
            if (orientation == Configuration.ORIENTATION_LANDSCAPE && !largeScreen && hasPlayer && sheet.progress.value > 0.5f && settings.rotateToFullscreen && !sheet.fullscreen) {
                sheet.fullscreen = true; autoFullscreen = true
            } else if (orientation == Configuration.ORIENTATION_PORTRAIT && sheet.fullscreen && autoFullscreen && !portraitVideo && !sheet.locked) {
                sheet.fullscreen = false; autoFullscreen = false
            }
        }

        val pages = androidx.compose.runtime.saveable.rememberSaveableStateHolder()
        CompositionLocalProvider(LocalContainer provides container, LocalSettings provides settings, LocalActions provides actions, LocalMediaActionOpen provides (sharing || downloadFor != null), LocalTabReselect provides reselect) {
            if (hooks.isInPictureInPicture && hasPlayer) {
                Box(Modifier.fillMaxSize().background(Color.Black)) {
                    VideoSurface(manager.player, Modifier.fillMaxSize(), showCaptions = !translatingNow(container, playerState.current?.id), captionScale = settings.captionScale * 0.8f, captionBackground = settings.captionBackground)
                    playerState.current?.let { com.streamtube.app.ui.screens.watch.TranslatedCaptions(manager, it.id, settings.captionScale * 0.7f, settings.captionBackground, Modifier.align(Alignment.BottomCenter).padding(bottom = 6.dp)) }
                }
                return@CompositionLocalProvider
            }
            // The pages leave while only the small window shows: their places and what was typed come back with them.
            pages.SaveableStateProvider("pages") {
            val backStack by nav.currentBackStackEntryAsState()
            val dest = backStack?.destination
            val showBottomBar = dest != null && !(dest.hasRoute<SearchRoute>() || dest.hasRoute<SettingsRoute>() || dest.hasRoute<ShortsViewerRoute>() || (settings.shortsFullscreen && dest.hasRoute<ShortsRoute>()) || dest.hasRoute<WebSignInRoute>() || dest.hasRoute<AccountRoute>())
            // The room the system bars need, whether they show at this moment or not: a sheet or Android's own
            // share window brings them back or hides them, and the page must not move with that.
            @OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
            val navInset = WindowInsets.navigationBarsIgnoringVisibility.asPaddingValues().calculateBottomPadding()
            // Frosted glass: the bar floats over the page, which scrolls on underneath it.
            val glass = settings.glassBar && showBottomBar
            val glassGap = if (glass) BarGap else 0.dp
            val barHeight = if (showBottomBar && !television) BarHeight + glassGap + navInset else navInset
            val haze = dev.chrisbanes.haze.rememberHazeState()
            // Reading on downwards clears the way: the round button leaves and the bar draws in a little.
            var reading by remember { mutableStateOf(false) }
            val way = remember { floatArrayOf(0f) }
            val showButtons = remember { { reading = false; way[0] = 0f } }
            LaunchedEffect(dest?.id) { showButtons() }
            // Sent to the top by its own tab, a page doesn't scroll under a finger.
            LaunchedEffect(reselect) { reselect.collect { showButtons() } }
            val scrolls = remember {
                object : androidx.compose.ui.input.nestedscroll.NestedScrollConnection {
                    override fun onPostScroll(consumed: androidx.compose.ui.geometry.Offset, available: androidx.compose.ui.geometry.Offset, source: androidx.compose.ui.input.nestedscroll.NestedScrollSource): androidx.compose.ui.geometry.Offset {
                        val y = consumed.y
                        if (y == 0f) { if (available.y > 0f) reading = false else if (available.y < 0f) reading = true; return androidx.compose.ui.geometry.Offset.Zero }
                        way[0] = if (way[0] * y < 0f) y else (way[0] + y).coerceIn(-400f, 400f)
                        if (way[0] < -90f) reading = true else if (way[0] > 40f) reading = false
                        return androidx.compose.ui.geometry.Offset.Zero
                    }
                }
            }
            val drawn = androidx.compose.animation.core.animateFloatAsState(if (reading) 1f else 0f, androidx.compose.animation.core.spring(dampingRatio = 0.85f, stiffness = 380f), label = "drawnIn")
            // Read where things are placed, not here: this whole screen would be built anew on each frame of the player's movement.
            val open = { if (hasPlayer) sheet.progress.value else 0f }
            val overHalf by remember(hasPlayer) { androidx.compose.runtime.derivedStateOf { hasPlayer && sheet.progress.value >= 0.5f } }
            // Shorts is dark with its bottom bar in either theme, and the open player has black behind the status bar.
            val inShorts = dest != null && (dest.hasRoute<ShortsRoute>() || dest.hasRoute<ShortsViewerRoute>())
            val playerOpen by remember { androidx.compose.runtime.derivedStateOf { sheet.progress.value > 0.5f } }
            StatusBarOverVideo(settings, overVideo = inShorts || (hasPlayer && playerOpen), navBarToo = inShorts && !(hasPlayer && playerOpen))
            // Shorts has no mini player over it, as on YouTube. It's back on the next page.
            val minimized by remember { androidx.compose.runtime.derivedStateOf { sheet.progress.targetValue < 0.5f && sheet.progress.value < 0.02f } }
            val showPlayer = hasPlayer && !(inShorts && minimized)
            // The floating mini player sits over the page, as on YouTube; the docked bar takes its own row.
            val miniSpace = if (television) (if (showPlayer) com.streamtube.app.ui.screens.tv.tvDockHeight(settings) else 0.dp) else if (showPlayer && !sheet.fullscreen && settings.miniPlayerStyle != "youtube") 64.dp else 0.dp

            val tabs = buildList {
                add(Tab(HomeRoute, R.string.nav_home, AppIcons.HomeOutlined, AppIcons.Home))
                if (!settings.hideShortsNavButton) add(Tab(ShortsRoute, R.string.nav_shorts, AppIcons.ShortsOutlined, AppIcons.Shorts))
                add(Tab(SubscriptionsRoute, R.string.nav_subs, AppIcons.SubsOutlined, AppIcons.Subs))
                add(Tab(LibraryRoute, R.string.nav_you, AppIcons.LibraryOutlined, AppIcons.Library))
            }
            val start: Any = remember {
                when (settings.startPage) {
                    "shorts" -> ShortsRoute
                    "subscriptions" -> SubscriptionsRoute
                    "library" -> LibraryRoute
                    else -> HomeRoute
                }
            }

            // The tab whose pages are showing: the last tab root on the way to the current page.
            LaunchedEffect(dest) {
                val d = dest ?: return@LaunchedEffect
                tabs.firstOrNull { d.hasRoute(it.route::class) }?.let { activeTab = it.route::class.qualifiedName }
            }
            // Another page or a video takes the bar's pane away with it.
            LaunchedEffect(dest?.id, sheet.progress.targetValue > 0.5f) { flyout = null }
            val currentTab = activeTab ?: start::class.qualifiedName

            // Only a black strip lies behind the bar over Shorts, and no bar lies over other pages: nothing to look through there.
            val sees = glass && !television && !inShorts

            // On a wide window the mini player rests beside the bar, which makes way for it.
            val docked = if (!television && showPlayer && settings.miniPlayerStyle == "youtube") sheet.docked else 0
            val floatW = if (docked != 0) (screenWidth.dp * sheet.floatScale).coerceAtLeast(150.dp) else 150.dp
            val place = Adaptive.bar(screenWidth.dp, floatW, docked)
            val barWidth by androidx.compose.animation.core.animateDpAsState(place.width, androidx.compose.animation.core.spring(dampingRatio = 0.8f, stiffness = 380f), label = "barWidth")
            val barShift by androidx.compose.animation.core.animateDpAsState(place.shift, androidx.compose.animation.core.spring(dampingRatio = 0.8f, stiffness = 380f), label = "barShift")
            // Lists can scroll their last rows clear of the mini player.
            val miniRoom = if (docked != 0) (floatW * 9f / 16f - 54.dp).coerceAtLeast(0.dp) else 0.dp

            // Android TV: the side menu's width, the room kept free at the screen's edges, and where the remote goes.
            val config = LocalConfiguration.current
            // Search and Settings have a column of their own beside the menu, so its names step aside there.
            val barOnTop = television && settings.tvMenu != "side"
            val namesShown = !barOnTop && settings.tvMenuOpen && config.screenWidthDp >= 800 && dest?.hasRoute<SettingsRoute>() != true && dest?.hasRoute<SearchRoute>() != true
            val rail = if (barOnTop) com.streamtube.app.ui.screens.tv.TvBarGutter else if (namesShown) com.streamtube.app.ui.screens.tv.TvRailPinned else com.streamtube.app.ui.screens.tv.TvRailWidth
            val edge = if (television) Modifier.padding(horizontal = (config.screenWidthDp * settings.tvEdge / 100f).dp, vertical = (config.screenHeightDp * settings.tvEdge / 100f).dp) else Modifier
            val pageFocus = remember { androidx.compose.ui.focus.FocusRequester() }
            val dockFocus = remember { androidx.compose.ui.focus.FocusRequester() }
            val inDock = television && showPlayer && minimized
            var wasInDock by remember { mutableStateOf(false) }
            LaunchedEffect(inDock) {
                // Back from the full screen, the remote is on the dock's Pause; once that is gone, on the page.
                if (inDock && !homeward) for (i in 1..15) { kotlinx.coroutines.delay(100); if (runCatching { dockFocus.requestFocus() }.getOrDefault(false)) break }
                else if (wasInDock && !hasPlayer) runCatching { pageFocus.requestFocus() }
                wasInDock = inDock
            }

            // The remote goes from the side menu into the page by a step of its own: Home reaches under the
            // menu, where Android's search for the nearest place finds no way across.
            var inMenu by remember { mutableStateOf(false) }
            var inPage by remember { mutableStateOf(false) }
            var enter by remember { mutableStateOf(0) }
            var spare by remember { mutableStateOf(0) }
            val menuFocus = remember { androidx.compose.ui.focus.FocusRequester() }
            val covered = hasPlayer && !minimized
            var wasCovered by remember { mutableStateOf(covered) }
            // Whether the remote is on the buttons of the video at the foot of the page, and whether it is anywhere at all.
            var onDock by remember { mutableStateOf(false) }
            var held by remember { mutableStateOf(false) }
            // Back goes from the videos to the one that plays below, then up to the menu. Not to the dock again
            // when the remote only just came from there: then Back means further out.
            var browsed by remember { mutableStateOf(false) }
            var dockByBack by remember { mutableStateOf(false) }
            fun toDock(): Boolean {
                if (!inDock || !browsed || onDock || inMenu) return false
                dockByBack = true
                return runCatching { dockFocus.requestFocus() }.getOrDefault(false).also { if (!it) dockByBack = false }
            }
            suspend fun intoPage() {
                // A page that is still loading has nowhere to go yet.
                repeat(24) {
                    if (inPage) return
                    runCatching { pageFocus.requestFocus() }
                    androidx.compose.runtime.withFrameNanos { }
                    if (inPage) return
                    kotlinx.coroutines.delay(65)
                }
            }
            LaunchedEffect(enter, backStack?.id) { if (enter > 0 && television && (inMenu || onDock) && !covered) intoPage() }
            // A page chosen in the menu, or come back to, takes the remote. Search places it itself.
            LaunchedEffect(backStack?.id, covered) {
                if (!television || dest == null || dest.hasRoute<SearchRoute>()) return@LaunchedEffect
                val fromVideo = wasCovered
                wasCovered = covered
                kotlinx.coroutines.delay(DURATION + 16L)
                // Straight from the full screen the remote goes to the dock, not into the page above it.
                if (!covered && !(inDock && !homeward && (fromVideo || onDock)) && (inMenu || !inPage)) intoPage()
            }
            // Whatever a page or the player does, the remote is never left without a place for longer than a moment.
            val focus = androidx.compose.ui.platform.LocalFocusManager.current
            val webPage = dest?.hasRoute<WebSignInRoute>() == true
            if (television && !webPage) LaunchedEffect(held) {
                while (!held) {
                    kotlinx.coroutines.delay(450)
                    if (held) break
                    val order = if (covered) emptyList() else if (inDock && !homeward) listOf(dockFocus, pageFocus, menuFocus) else listOf(pageFocus, menuFocus)
                    for (o in order) { if (runCatching { o.requestFocus() }.getOrDefault(false) || held) break }
                    if (!held) runCatching { focus.moveFocus(androidx.compose.ui.focus.FocusDirection.Enter) }
                }
            }
            // The last step of Back on a TV: up to the menu, then a question, and only then out of the app.
            var leaving by remember { mutableStateOf(false) }
            LaunchedEffect(leaving) { if (leaving) { kotlinx.coroutines.delay(2_600); leaving = false } }
            androidx.activity.compose.BackHandler(television && !leaving) {
                if (toDock()) return@BackHandler
                if (inMenu || !runCatching { menuFocus.requestFocus() }.getOrDefault(false)) { leaving = true; actions.toast("Press Back again to close BBM-Tube") }
            }

            val behindGlass = dev.chrisbanes.haze.rememberHazeState()
            // How many panels look through it: the page is recorded for them only while there is one.
            val panels = remember { androidx.compose.runtime.mutableIntStateOf(0) }
            CompositionLocalProvider(LocalGlass provides if (settings.glassTheme && !television) behindGlass else null, com.streamtube.app.ui.components.LocalGlassUsers provides panels, com.streamtube.app.ui.screens.tv.LocalTvRail provides rail) {
            val glow = StreamTubeTheme.extra.glow
            // A TV's pages lie on a soft light in the accent colour, so its glass has something to show.
            val lit = if (television && settings.glassTheme) Modifier.drawBehind {
                drawRect(androidx.compose.ui.graphics.Brush.radialGradient(listOf(glow.first().copy(alpha = 0.12f), Color.Transparent), androidx.compose.ui.geometry.Offset(size.width * 0.12f, 0f), size.width * 0.55f))
                drawRect(androidx.compose.ui.graphics.Brush.radialGradient(listOf(glow.last().copy(alpha = 0.09f), Color.Transparent), androidx.compose.ui.geometry.Offset(size.width, size.height), size.width * 0.5f))
            } else Modifier
            // Nothing on a TV is blurred: recording the whole page for it is more than a small box can do each frame.
            Box(Modifier.fillMaxSize().then(if (television) Modifier.onFocusChanged { held = it.hasFocus } else Modifier).then(if (settings.glassTheme && !television && panels.intValue > 0) Modifier.hazeSource(behindGlass) else Modifier).background(MaterialTheme.colorScheme.background).then(lit)) {
                // With the glass bar each page ends at the screen's edge: lists leave room at their end
                // (LocalBarInset), and pages that aren't lists stop above the bar. Shorts is black in either
                // theme, so the strip around its bar is too.
                @Composable fun Above(height: androidx.compose.ui.unit.Dp, behindBar: Color = Color.Unspecified, content: @Composable () -> Unit) =
                    Box(Modifier.fillMaxSize().background(behindBar).padding(bottom = if (settings.glassBar) height else 0.dp)) { content() }
                CompositionLocalProvider(LocalShowButtons provides showButtons, LocalBarInset provides if (settings.glassBar && !television) BarHeight + BarGap + navInset + miniRoom else miniRoom) {
                NavHost(
                    navController = nav,
                    startDestination = start,
                    modifier = Modifier.fillMaxSize().then(if (television) Modifier else Modifier.nestedScroll(scrolls)).then(edge).then(if (television) Modifier.onFocusChanged { inPage = it.hasFocus }.onPreviewKeyEvent { if (it.nativeKeyEvent.keyCode in android.view.KeyEvent.KEYCODE_DPAD_UP..android.view.KeyEvent.KEYCODE_DPAD_CENTER) browsed = true; false }.focusRequester(pageFocus).focusGroup() else Modifier).then(if (sees) Modifier.hazeSource(haze) else Modifier).then(if (television) Modifier else Modifier.background(MaterialTheme.colorScheme.background))
                        .then(if (television) Modifier.padding(start = if (dest?.hasRoute<HomeRoute>() == true) 0.dp else rail + 8.dp, end = if (dest?.hasRoute<HomeRoute>() == true) 0.dp else 30.dp, top = if (dest?.hasRoute<HomeRoute>() == true) 0.dp else if (barOnTop && !inShorts) com.streamtube.app.ui.screens.tv.TvBarHeight else 12.dp) else Modifier)
                        .padding(bottom = (if (settings.glassBar) 0.dp else barHeight) + miniSpace),
                    enterTransition = { enter(television) },
                    exitTransition = { exit(television) },
                    popEnterTransition = { popEnter(television) },
                    popExitTransition = { popExit(television) },
                    predictivePopEnterTransition = { edge -> if (television) popEnter(true) else swipeEnter(edge) },
                    predictivePopExitTransition = { edge -> if (television) popExit(true) else swipeExit(edge) },
                ) {
                    page<HomeRoute> { if (television) com.streamtube.app.ui.screens.tv.TvHomeScreen(active = !hasPlayer, barOnTop = barOnTop, spare = spare, inPage = inPage && !inMenu && !covered, toDock = ::toDock, toMenu = { runCatching { menuFocus.requestFocus() }; Unit }) else HomeScreen() }
                    page<ShortsRoute> { Above(if (settings.shortsFullscreen || television) 0.dp else BarHeight + BarGap + navInset, Color.Black) { ShortsScreen(session = null, toMenu = { runCatching { menuFocus.requestFocus() } }) } }
                    page<SubscriptionsRoute> { SubscriptionsScreen() }
                    page<LibraryRoute> { LibraryScreen() }
                    page<SearchRoute> { Above(navInset) { SearchScreen(it.toRoute<SearchRoute>().query) } }
                    page<ChannelRoute> { val r = it.toRoute<ChannelRoute>(); ChannelScreen(r.url, r.name) }
                    page<PlaylistRoute> { PlaylistScreen(it.toRoute<PlaylistRoute>().url) }
                    page<LocalPlaylistRoute> { LocalPlaylistScreen(it.toRoute<LocalPlaylistRoute>().id) }
                    page<HistoryRoute> { HistoryScreen() }
                    page<DownloadsRoute> { DownloadsScreen() }
                    page<NoticesRoute> { com.streamtube.app.ui.screens.notices.NoticesScreen() }
                    page<ChannelsRoute> { ChannelsScreen() }
                    page<SettingsRoute> { Above(navInset) { SettingsScreen(it.toRoute<SettingsRoute>().category) } }
                    page<ShortsViewerRoute> { Above(if (settings.shortsFullscreen) 0.dp else navInset, Color.Black) { ShortsScreen(session = shortsSession, toMenu = { runCatching { menuFocus.requestFocus() } }) } }
                    page<AccountRoute> { Above(navInset) { com.streamtube.app.ui.screens.account.AccountScreen(onWebSignIn = { nav.navigate(WebSignInRoute) { launchSingleTop = true } }) } }
                    page<WebSignInRoute> {
                        Above(navInset) {
                            com.streamtube.app.ui.screens.account.WebSignInScreen { message ->
                                nav.popBackStack()
                                message?.let { actions.toast(it) }
                            }
                        }
                    }
                }
                }

                // Bottom navigation slides away as the player opens.
                if (television && !sheet.fullscreen && !overHalf && dest?.hasRoute<WebSignInRoute>() != true) {
                    val news by container.notices.unread.collectAsState(0)
                    fun go(route: Any) { if (dest?.hasRoute(route::class) == true) enter++ else nav.navigate(route) { popUpTo(nav.graph.findStartDestination().id) { saveState = true }; launchSingleTop = true; restoreState = true } }
                    // The page that is open already takes the remote; no other step would follow.
                    fun visit(route: Any) { if (dest?.hasRoute(route::class) == true) enter++ else nav.navigate(route) { launchSingleTop = true } }
                    if (barOnTop) {
                        fun place(key: String, label: String, icon: androidx.compose.ui.graphics.vector.ImageVector, open: () -> Unit) = com.streamtube.app.ui.screens.tv.TvPlace(key, label, icon, open)
                        com.streamtube.app.ui.screens.tv.TvBar(
                            before = buildList {
                                if (inDock) add(place("playing", "Now playing", Icons.Rounded.PlayCircle) { runCatching { dockFocus.requestFocus() } })
                                add(place("search", "Search", Icons.Rounded.Search) { if (dest?.hasRoute<SearchRoute>() != true) nav.navigate(SearchRoute(null)) else enter++ })
                                add(place("voice", "Voice", Icons.Rounded.Mic) { actions.listen() })
                                add(place("move", "Move channels by QR code", Icons.Rounded.QrCode2) { actions.moveChannels() })
                                add(place("spare", "Time to spare", Icons.Rounded.HourglassTop) { go(HomeRoute); spare++ })
                            },
                            places = buildList {
                                add(place("home", "Home", Icons.Rounded.Home) { go(HomeRoute) })
                                if (!settings.hideShortsNavButton) add(place("shorts", "Shorts", Icons.Rounded.Bolt) { go(ShortsRoute) })
                                add(place("subs", "Subscriptions", Icons.Rounded.Subscriptions) { go(SubscriptionsRoute) })
                                add(place("library", "Library", Icons.Rounded.VideoLibrary) { go(LibraryRoute) })
                                add(place("history", "History", Icons.Rounded.History) { visit(HistoryRoute) })
                                add(place("downloads", "Downloads", Icons.Rounded.Download) { visit(DownloadsRoute) })
                            },
                            after = listOf(place("notices", if (news > 0) "Notifications, $news new" else "Notifications", if (news > 0) Icons.Rounded.NotificationsActive else Icons.Rounded.Notifications) { visit(NoticesRoute) }, place("settings", "Settings", Icons.Rounded.Settings) { visit(SettingsRoute(null)) }),
                            current = when {
                                dest == null -> null
                                dest.hasRoute<SearchRoute>() -> "search"
                                dest.hasRoute<HomeRoute>() -> "home"
                                inShorts -> "shorts"
                                dest.hasRoute<SubscriptionsRoute>() || dest.hasRoute<ChannelsRoute>() -> "subs"
                                dest.hasRoute<HistoryRoute>() -> "history"
                                dest.hasRoute<DownloadsRoute>() -> "downloads"
                                dest.hasRoute<NoticesRoute>() -> "notices"
                                dest.hasRoute<SettingsRoute>() -> "settings"
                                dest.hasRoute<LibraryRoute>() -> "library"
                                else -> null
                            },
                            modifier = Modifier.align(Alignment.TopCenter).onFocusChanged { inMenu = it.hasFocus }, here = menuFocus,
                            edgeX = (config.screenWidthDp * settings.tvEdge / 100f).dp, edgeY = (config.screenHeightDp * settings.tvEdge / 100f).dp, onLeave = { enter++ },
                        )
                    } else com.streamtube.app.ui.screens.tv.TvRail(
                        buildList {
                            fun add(key: String, label: String, icon: Int, open: () -> Unit) = add(com.streamtube.app.ui.screens.tv.TvEntry(key, label, icon, open))
                            if (inDock) add("playing", "Now playing", R.drawable.woven_player) { runCatching { dockFocus.requestFocus() } }
                            add("search", "Search", R.drawable.woven_search) { if (dest?.hasRoute<SearchRoute>() != true) nav.navigate(SearchRoute(null)) else enter++ }
                            add("move", "Move channels", R.drawable.woven_backup) { actions.moveChannels() }
                            add("voice", "Voice", R.drawable.woven_voice) { actions.listen() }
                            add("home", "Home", R.drawable.woven_home) { go(HomeRoute) }
                            if (!settings.hideShortsNavButton) add("shorts", "Shorts", R.drawable.woven_shorts) { go(ShortsRoute) }
                            add("subs", "Subscriptions", R.drawable.woven_subscriptions) { go(SubscriptionsRoute) }
                            add("library", "Library", R.drawable.woven_library) { go(LibraryRoute) }
                            add("history", "History", R.drawable.woven_history) { visit(HistoryRoute) }
                            add("downloads", "Downloads", R.drawable.woven_downloads) { visit(DownloadsRoute) }
                            add("notices", if (news > 0) "Notifications ($news)" else "Notifications", R.drawable.woven_bells) { visit(NoticesRoute) }
                            add("settings", "Settings", R.drawable.woven_settings) { visit(SettingsRoute(null)) }
                        },
                        when {
                            dest == null -> null
                            dest.hasRoute<SearchRoute>() -> "search"
                            dest.hasRoute<HomeRoute>() -> "home"
                            inShorts -> "shorts"
                            dest.hasRoute<SubscriptionsRoute>() -> "subs"
                            dest.hasRoute<HistoryRoute>() -> "history"
                            dest.hasRoute<DownloadsRoute>() -> "downloads"
                            dest.hasRoute<NoticesRoute>() -> "notices"
                            dest.hasRoute<SettingsRoute>() -> "settings"
                            dest.hasRoute<LibraryRoute>() -> "library"
                            else -> null
                        },
                        Modifier.align(Alignment.CenterStart).onFocusChanged { inMenu = it.hasFocus }, pinned = namesShown, here = menuFocus, onLeave = { enter++ },
                        edgeX = (config.screenWidthDp * settings.tvEdge / 100f).dp, edgeY = (config.screenHeightDp * settings.tvEdge / 100f).dp,
                    )
                }

                if (showBottomBar && !television && !sheet.fullscreen) OverVideoTheme(settings, active = inShorts) {
                    val page = MaterialTheme.colorScheme.background
                    val account by container.account.account.collectAsState(null)
                    val places = tabs.map { t ->
                        val name = t.route::class.qualifiedName
                        BarPlace(stringResource(t.label), if (t.route == SubscriptionsRoute) stringResource(R.string.nav_subs_short) else stringResource(t.label), t.icon, t.iconSelected,
                            held = when (t.route) { SubscriptionsRoute -> { at -> flyout = Flyout.Subscriptions to at }; LibraryRoute -> { at -> flyout = Flyout.You to at }; else -> null }, picture = account?.avatar?.takeIf { t.route == LibraryRoute }) {
                            val onRoot = dest?.hasRoute(t.route::class) == true
                            when {
                                // Already on the tab's main page: scroll it to the top (or refresh), like YouTube.
                                onRoot -> reselect.tryEmit(t.route)
                                // Deeper inside the same tab: back to its main page.
                                currentTab == name -> {
                                    if (!nav.popBackStack(t.route, inclusive = false)) {
                                        nav.navigate(t.route) {
                                            popUpTo(nav.graph.findStartDestination().id)
                                            launchSingleTop = true
                                        }
                                    }
                                }
                                else -> {
                                    activeTab = name
                                    nav.navigate(t.route) {
                                        popUpTo(nav.graph.findStartDestination().id) { saveState = true }
                                        launchSingleTop = true
                                        restoreState = true
                                    }
                                }
                            }
                        }
                    }
                    Column(
                        // It slides away under the opening player; the shift is read while placing it, not while building it.
                        Modifier.align(Alignment.BottomCenter)
                            .offset { androidx.compose.ui.unit.IntOffset((barShift * (1f - open())).roundToPx(), ((barHeight + 12.dp) * open()).roundToPx()) }
                            .then(if (glass) Modifier.graphicsLayer { val k = 1f - 0.07f * drawn.value; scaleX = k; scaleY = k; transformOrigin = androidx.compose.ui.graphics.TransformOrigin(0.5f, 0.85f) } else Modifier)
                            .then(if (glass) Modifier.padding(bottom = navInset + glassGap).width(barWidth) else Modifier.then(if (docked != 0) Modifier.width(barWidth) else Modifier.fillMaxWidth()).background(page)),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        if (!glass) Box(Modifier.fillMaxWidth().height(1.dp).background(StreamTubeTheme.extra.divider))
                        BottomBar(
                            places, tabs.indexOfFirst { it.route::class.qualifiedName == currentTab }.coerceAtLeast(0), settings.showNavLabels, haze.takeIf { glass }, sees = sees,
                            modifier = if (glass) Modifier else Modifier.widthIn(max = 680.dp),
                        )
                        if (!glass) Spacer(Modifier.height(navInset))
                    }
                    // The small window at the right stands under the button, never behind it.
                    val rise by androidx.compose.animation.core.animateDpAsState(miniSpace + if (showPlayer && settings.miniPlayerStyle == "youtube") sheet.clears.dp else 0.dp, androidx.compose.animation.core.spring(dampingRatio = 0.85f, stiffness = 380f), label = "rise")
                    // On the bar's own pages only: the others have a search of their own, or buttons in that corner.
                    if (!inShorts && dest != null && tabs.any { dest.hasRoute(it.route::class) }) SeekButtons(
                        away = reading, onSearch = { actions.openSearch() }, onVoice = { actions.listen() },
                        modifier = Modifier.align(Alignment.BottomEnd).padding(end = 18.dp, bottom = barHeight + SeekGap)
                            .offset { androidx.compose.ui.unit.IntOffset(((SeekWidth + 40.dp) * open() - (if (showPlayer) sheet.aside.dp else 0.dp)).roundToPx(), -rise.roundToPx()) },
                    )
                    flyout?.let { (which, centre) ->
                        val open = places.getOrNull(tabs.indexOfFirst { it.route == SubscriptionsRoute })?.open
                        BarFlyout(which, centre, barHeight, haze.takeIf { sees }, onSeeAll = { if (currentTab != SubscriptionsRoute::class.qualifiedName) open?.invoke() else actions.openSubscriptionsManager() }) { flyout = null }
                    }
                }

                if (showPlayer) {
                    PlayerSheet(
                        manager, sheet, bottomBarHeight = barHeight, bottomEdge = if (glass || !showBottomBar) navInset else barHeight,
                        onDownload = { playerState.current?.let { downloadFor = it } },
                        onSave = { playerState.current?.let { saveFor = it } },
                        onClosed = { hooks.setPipSourceRect(null) },
                        onPipRectChanged = { rect -> hooks.setPipSourceRect(rect) },
                        onPip = hooks.enterPip, dockFocus = dockFocus, onDock = { onDock = it; if (it) browsed = false else dockByBack = false }, leaveDock = { if (dockByBack) runCatching { menuFocus.requestFocus() } else enter++ },
                        dockUp = { enter++ }, dockHint = dest != null && tabs.any { dest.hasRoute(it.route::class) },
                    )
                }

                SnackbarHost(
                    snackbar,
                    Modifier.align(Alignment.BottomCenter).padding(bottom = if (overHalf) navInset + 8.dp else barHeight + miniSpace +
                        (if (showBottomBar && !television && !inShorts) SeekGap + 62.dp else 8.dp)),
                ) { data ->
                    val message = data.visuals.message
                    if (!television && (message == "Download started" || message.endsWith(" downloads queued"))) {
                        // Subscribe to byte updates only during this short notice.
                        val rows by container.downloads.downloads.collectAsState(emptyList())
                        val running = rows.firstOrNull { it.status == com.streamtube.app.data.db.DownloadEntity.RUNNING }
                        Column(Modifier.widthIn(max = 360.dp).padding(horizontal = 18.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                            com.streamtube.app.ui.components.MessagePanel(message, "View") { data.performAction() }
                            val fraction = running?.progress ?: 0f
                            if (fraction > 0f) androidx.compose.material3.LinearProgressIndicator(
                                progress = { fraction.coerceIn(0f, 1f) }, modifier = Modifier.fillMaxWidth(0.62f).height(3.dp))
                            else androidx.compose.material3.LinearProgressIndicator(Modifier.fillMaxWidth(0.62f).height(3.dp))
                        }
                    } else com.streamtube.app.ui.components.MessagePanel(message, data.visuals.actionLabel) { data.performAction() }
                }
            }

            // Over a moving video the glass would have to be made anew for every picture, which makes a sheet
            // stutter; there it is a plain one. Settled when the first sheet opens, so it never changes under way.
            val anySheet = shareFor != null || menuFor != null || saveFor != null || downloadFor != null
            val moving = remember(anySheet) { inShorts || overHalf }
            CompositionLocalProvider(LocalGlass provides if (moving) null else LocalGlass.current) {
            menuFor?.let { (v, pid, fromHistory) ->
                VideoMenuSheet(v, pid, fromHistory = fromHistory, onDismiss = { menuFor = null }, onSave = { saveFor = v }, onDownload = { downloadFor = v })
            }
            saveFor?.let { v -> SaveToPlaylistSheet(v) { saveFor = null } }
            com.streamtube.app.ui.components.UpdateDialog(container.updater, free = !overHalf && !inShorts)
            downloadFor?.let { v -> DownloadDialog(v) { downloadFor = null } }
            }
            shareFor?.let { (v, at) -> ShareVideoPanel(v, at, { shareFor = null }) { link -> actions.share(v.title, link) } }
            if (settingLinks) LinkSetupPanel { settingLinks = false }
            if (movingChannels) com.streamtube.app.ui.transfer.TransferPanel(movingCode) { movingChannels = false }
            if (listening) VoicePanel { said, resume ->
                listening = false
                val ask = said?.let { VoiceAsk.of(it, playing = manager.state.value.current != null) }
                val search = searchBySpeech ?: { q: String -> actions.openSearch(q) }
                // What was paused to listen goes on, unless the words were about it.
                if (ask !is VoiceAsk.Pause && ask !is VoiceAsk.Stop && ask !is VoiceAsk.Play) resume()
                fun open(route: Any) {
                    scope.launch { if (sheet.progress.value > 0.5f && manager.state.value.current != null) sheet.collapse() }
                    nav.navigate(route) { popUpTo(nav.graph.findStartDestination().id) { saveState = true }; launchSingleTop = true; restoreState = true }
                }
                when (ask) {
                    null, VoiceAsk.Pause -> Unit
                    VoiceAsk.Resume -> manager.player.play()
                    VoiceAsk.Next -> manager.next()
                    VoiceAsk.Previous -> manager.previous()
                    VoiceAsk.Stop -> manager.stop()
                    is VoiceAsk.Skip -> manager.seekBy(ask.seconds * 1000L)
                    is VoiceAsk.Open -> when (ask.page) {
                        VoiceAsk.Page.Home -> open(HomeRoute)
                        VoiceAsk.Page.Shorts -> open(ShortsRoute)
                        VoiceAsk.Page.Subscriptions -> open(SubscriptionsRoute)
                        VoiceAsk.Page.Library -> open(LibraryRoute)
                        VoiceAsk.Page.History -> actions.openHistory()
                        VoiceAsk.Page.Downloads -> actions.openDownloads()
                        VoiceAsk.Page.Settings -> actions.openSettings()
                    }
                    is VoiceAsk.Search -> search(ask.words)
                    is VoiceAsk.Play -> scope.launch {
                        val rules = com.streamtube.app.data.ContentFilter(container.settings.current, container.library.blocked.first().map { it.url }.toSet(), emptySet())
                        val first = runCatching { container.youtube.search(ask.words, com.streamtube.app.data.SearchFilter.Videos) }.getOrNull()?.items?.firstOrNull { it is VideoItem && rules.allows(it) } as? VideoItem
                        if (first == null) { resume(); search(ask.words) } else { container.library.addSearch(ask.words); actions.playVideo(first) }
                    }
                }
            }
            }
            }
        }
    }
}

@Composable
private fun translatingNow(container: AppContainer, videoId: String?): Boolean {
    val t by container.translator.state.collectAsState()
    return t.target != null && t.videoId == videoId
}

// Material motion: fade through between tabs, shared X axis for pushed pages.
private const val DURATION = 145
/** How long a page takes to come in or leave. */
private const val SLIDE = 185
/** Starts at once and settles softly, so an answer to a tap is seen in the first frame. */
private val Settle = androidx.compose.animation.core.CubicBezierEasing(0.2f, 0.75f, 0.2f, 1f)

private typealias Pages = AnimatedContentTransitionScope<NavBackStackEntry>

private fun NavBackStackEntry.isTab() = destination.let { it.hasRoute<HomeRoute>() || it.hasRoute<ShortsRoute>() || it.hasRoute<SubscriptionsRoute>() || it.hasRoute<LibraryRoute>() }
private fun NavBackStackEntry.isSignIn() = destination.hasRoute<WebSignInRoute>() || destination.hasRoute<AccountRoute>()
private fun Pages.betweenTabs() = initialState.isTab() && targetState.isTab()

/*
 * How pages change. Every page is solid and slides whole over the one before it: nothing shows through,
 * and the screen has only two pictures to move, not two to blend. Going back is the same way in reverse.
 * Between the main tabs, the old page gives way at once and the new one comes up. A TV's pages lie on a
 * shared light, so there the old one goes before the new one appears.
 */
private fun Pages.enter(tv: Boolean): EnterTransition = when {
    tv -> fadeIn(tween(105, delayMillis = 35))
    targetState.isTab() -> tabIn()
    targetState.isSignIn() -> EnterTransition.None
    else -> slideInHorizontally(tween(SLIDE, easing = Settle)) { it }
}
private fun Pages.exit(tv: Boolean): ExitTransition = when {
    tv -> fadeOut(tween(35))
    targetState.isTab() -> ExitTransition.None
    targetState.isSignIn() -> ExitTransition.None
    else -> slideOutHorizontally(tween(SLIDE, easing = Settle)) { -it / 4 }
}
private fun Pages.popEnter(tv: Boolean): EnterTransition = when {
    tv -> fadeIn(tween(105, delayMillis = 35))
    betweenTabs() -> tabIn()
    initialState.isSignIn() -> EnterTransition.None
    else -> slideInHorizontally(tween(SLIDE, easing = Settle)) { -it / 4 }
}
private fun Pages.popExit(tv: Boolean): ExitTransition = when {
    tv -> fadeOut(tween(35))
    betweenTabs() -> ExitTransition.None
    initialState.isSignIn() -> ExitTransition.None
    else -> slideOutHorizontally(tween(SLIDE, easing = Settle)) { it }
}
private fun tabIn(): EnterTransition = fadeIn(tween(95), initialAlpha = 0.55f)

/** The Back swipe: the page follows the finger, away from the edge it came from. */
private fun swipeAway(edge: Int) = if (edge == androidx.navigationevent.NavigationEvent.EDGE_RIGHT) -1 else 1
private fun swipeEnter(edge: Int): EnterTransition = slideInHorizontally(tween(SLIDE, easing = androidx.compose.animation.core.LinearEasing)) { -swipeAway(edge) * it / 4 }
private fun swipeExit(edge: Int): ExitTransition = slideOutHorizontally(tween(SLIDE, easing = androidx.compose.animation.core.LinearEasing)) { swipeAway(edge) * it }

/** A page of the app: solid, with the page's own light, and a shade along its sides that shows while it moves. */
@Composable
private fun Page(content: @Composable () -> Unit) {
    if (LocalTelevision.current) return Box(Modifier.fillMaxSize()) { content() }
    Box(Modifier.fillMaxSize().pageEdges().background(MaterialTheme.colorScheme.background).pageLight()) { content() }
}

/** Outside the page, so nothing of it shows while the page lies still. */
private fun Modifier.pageEdges() = drawBehind {
    val w = 22.dp.toPx()
    val shade = Color.Black.copy(alpha = 0.42f)
    drawRect(androidx.compose.ui.graphics.Brush.horizontalGradient(listOf(Color.Transparent, shade), startX = -w, endX = 0f), androidx.compose.ui.geometry.Offset(-w, 0f), androidx.compose.ui.geometry.Size(w, size.height))
    drawRect(androidx.compose.ui.graphics.Brush.horizontalGradient(listOf(shade, Color.Transparent), startX = size.width, endX = size.width + w), androidx.compose.ui.geometry.Offset(size.width, 0f), androidx.compose.ui.geometry.Size(w, size.height))
    val line = 1.dp.toPx()
    drawRect(Color.White.copy(alpha = 0.16f), androidx.compose.ui.geometry.Offset(-line, 0f), androidx.compose.ui.geometry.Size(line, size.height))
    drawRect(Color.White.copy(alpha = 0.16f), androidx.compose.ui.geometry.Offset(size.width, 0f), androidx.compose.ui.geometry.Size(line, size.height))
}

private inline fun <reified T : Any> androidx.navigation.NavGraphBuilder.page(noinline content: @Composable (NavBackStackEntry) -> Unit) =
    composable<T> { entry -> Page { content(entry) } }
