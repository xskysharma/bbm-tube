package com.streamtube.app.ui.screens.shorts

import android.view.KeyEvent
import androidx.compose.ui.draw.drawBehind
import androidx.lifecycle.repeatOnLifecycle
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.layout.statusBarsIgnoringVisibility
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.focusable
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.semantics
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.material.icons.filled.FastForward
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.pager.VerticalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Comment
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.ThumbDown
import androidx.compose.material.icons.filled.ThumbUp
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.VideocamOff
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import com.streamtube.app.ui.components.GlassSheet
import com.streamtube.app.ui.components.remoteLands
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.compose.LifecycleStartEffect
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import coil3.compose.AsyncImage
import com.streamtube.app.AppContainer
import com.streamtube.app.data.ContentFilter
import com.streamtube.app.data.SearchFilter
import com.streamtube.app.data.model.Comment
import com.streamtube.app.data.model.VideoDetails
import com.streamtube.app.data.model.VideoItem
import com.streamtube.app.data.services.Votes
import com.streamtube.app.player.MediaSources
import com.streamtube.app.ui.LocalActions
import com.streamtube.app.ui.LocalContainer
import com.streamtube.app.ui.LocalSettings
import com.streamtube.app.ui.Pager
import com.streamtube.app.ui.ShortsSession
import com.streamtube.app.ui.components.Avatar
import com.streamtube.app.ui.components.ErrorState
import com.streamtube.app.ui.components.OnNearEnd
import com.streamtube.app.ui.components.StateMessage
import com.streamtube.app.ui.components.SubscribeButton
import com.streamtube.app.ui.screens.watch.VideoSurface
import androidx.compose.ui.platform.LocalResources
import com.streamtube.app.ui.theme.OverVideoTheme
import com.streamtube.app.util.Format
import com.streamtube.app.util.speed
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

class ShortsViewModel(private val c: AppContainer, session: ShortsSession?) : ViewModel() {
    private val _items = MutableStateFlow(session?.list.orEmpty())
    val items: StateFlow<List<VideoItem>> = _items.asStateFlow()
    private val _loading = MutableStateFlow(session == null)
    val loading: StateFlow<Boolean> = _loading.asStateFlow()
    private val _error = MutableStateFlow<String?>(null)
    val error: StateFlow<String?> = _error.asStateFlow()
    val startIndex = session?.start ?: 0
    private var extending = false
    /** YouTube's own Shorts sequence: where it continues, and the Short it follows on from. */
    private var token: String? = null
    private var seed: String? = session?.list?.getOrNull(session.start)?.id
    /** Shorts opened from a list (a channel's page, say) stay whatever the filters say. */
    private val chosen = session?.list.orEmpty().map { it.id }.toSet()
    private var page = startIndex

    init {
        if (session == null) loadInitial()
    }

    fun loadInitial() {
        _loading.value = true
        _error.value = null
        viewModelScope.launch {
            try {
                val list = fetch()
                if (list.isEmpty()) {
                    // The sequence is empty only when YouTube is having trouble; fall back to a search.
                    val searched = c.youtube.search("#shorts", SearchFilter.Videos).items.filterIsInstance<VideoItem>().filter { it.isShort }
                    _items.value = searched
                    if (searched.isEmpty()) _error.value = "Couldn't load Shorts right now."
                } else {
                    _items.value = list
                }
            } catch (e: Exception) {
                _error.value = com.streamtube.app.ui.describe(e)
            } finally {
                _loading.value = false
            }
        }
    }

    private suspend fun fetch(): List<VideoItem> {
        forTests?.let { return it }
        val web = com.streamtube.app.data.innertube.YouTubeWeb
        val seedNow = if (token == null) seed else null
        // Signed in with the Google session, the feed is the account's own; if that's refused, the public one.
        val (list, next) = c.account.webAuth()?.let { auth -> runCatching { web.shortsFeed(token, seedNow, auth) }.getOrNull() }
            ?: web.shortsFeed(token, seedNow, null)
        token = next
        val filter = filter()
        return list.filter { filter.allowsVideo(it, allowShorts = true) }
    }

    /** Blocked channels and keywords, and Not interested. */
    private suspend fun filter() = ContentFilter(
        c.settings.current.copy(hideLive = false, hideUpcoming = false, hideWatched = false),
        c.library.blocked.first().map { it.url }.toSet(), emptySet(),
    )

    /** The sequence only carries ids, so a blocked channel or word shows once the details are in. */
    fun dropIfBlocked(v: VideoItem) {
        if (v.id in chosen) return
        viewModelScope.launch {
            if (filter().allowsVideo(v, allowShorts = true)) return@launch
            _items.update { cur -> cur.filterNot { it.id == v.id } }
            extendFrom(page)
        }
    }

    /** Keeps the feed going from YouTube's Shorts sequence (related Shorts as a fallback). */
    fun extendFrom(index: Int) {
        val list = _items.value
        page = index
        if (extending || index < list.size - 4) return
        extending = true
        viewModelScope.launch {
            try {
                var more = runCatching { fetch() }.getOrDefault(emptyList())
                if (more.isEmpty()) {
                    val anchor = list.getOrNull(index)
                    if (anchor != null) more = c.youtube.video(anchor.id).related.filterIsInstance<VideoItem>().filter { it.isShort }
                }
                _items.update { cur -> (cur + more).distinctBy { it.id } }
            } catch (_: Exception) {
            } finally { extending = false }
        }
    }

    fun prefetch(index: Int) {
        val v = _items.value.getOrNull(index) ?: return
        viewModelScope.launch { runCatching { c.youtube.video(v.id) } }
    }

    internal companion object {
        /** Stands in for YouTube's sequence where a test has no network. */
        var forTests: List<VideoItem>? = null
    }
}

@Composable
fun ShortsScreen(session: ShortsSession?, /** Android TV: takes the remote up to the menu. */ toMenu: () -> Unit = {}) {
    val television = com.streamtube.app.ui.LocalTelevision.current
    val c = LocalContainer.current
    val actions = LocalActions.current
    val settings = LocalSettings.current
    val vm: ShortsViewModel = viewModel(key = "shorts") { ShortsViewModel(c, session) }
    val items by vm.items.collectAsState()
    val loading by vm.loading.collectAsState()
    val error by vm.error.collectAsState()
    val deck = remember(c) { ShortsDeck(c) }
    val covered = com.streamtube.app.ui.LocalMediaActionOpen.current
    val actionOpen = androidx.compose.runtime.rememberUpdatedState(covered)
    DisposableEffect(deck, covered) {
        deck.covered = covered
        onDispose { }
    }
    var commentsFor by remember { mutableStateOf<VideoItem?>(null) }
    var descriptionFor by remember { mutableStateOf<VideoItem?>(null) }

    // Settings â€º Shorts â€º Full screen Shorts: hide the status and navigation bars while here.
    val view = androidx.compose.ui.platform.LocalView.current
    DisposableEffect(settings.shortsFullscreen) {
        val window = (view.context as? android.app.Activity)?.window
        val ctl = window?.let { androidx.core.view.WindowCompat.getInsetsController(it, view) }
        if (settings.shortsFullscreen && ctl != null) {
            ctl.systemBarsBehavior = androidx.core.view.WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            ctl.hide(androidx.core.view.WindowInsetsCompat.Type.systemBars())
        }
        onDispose { if (settings.shortsFullscreen) ctl?.show(androidx.core.view.WindowInsetsCompat.Type.systemBars()) }
    }

    DisposableEffect(Unit) {
        c.player.holdForShorts(true)
        onDispose { deck.close(); c.player.holdForShorts(false) }
    }
    LifecycleStartEffect(deck) {
        deck.backOnScreen()
        onStopOrDispose { deck.leftScreen() }
    }
    // The screen stays on while a Short plays and may turn off once it's paused.
    val playingNow by deck.busy.collectAsState()
    DisposableEffect(view, playingNow) {
        view.keepScreenOn = playingNow
        onDispose { view.keepScreenOn = false }
    }

    Box(Modifier.fillMaxSize().background(Color.Black)) {
        when {
            loading && items.isEmpty() -> ShortSkeleton(showComments = !settings.hideComments)
            error != null && items.isEmpty() -> Box(Modifier.align(Alignment.Center).remoteLands()) { ErrorState(error!!, onRetry = { vm.loadInitial() }) }
            items.isEmpty() -> StateMessage(Icons.Outlined.VideocamOff, "No Shorts", modifier = Modifier.align(Alignment.Center))
            else -> {
                val pager = rememberPagerState(initialPage = vm.startIndex.coerceIn(0, items.lastIndex)) { items.size }
                val scope = rememberCoroutineScope()
                LaunchedEffect(pager) {
                    snapshotFlow { pager.settledPage }.collect { page ->
                        vm.extendFrom(page)
                        vm.prefetch(page + 1)
                    }
                }
                // Move on by itself when a Short ends (Settings › Shorts).
                LaunchedEffect(settings.shortsAutoAdvance) {
                    deck.repeat = !settings.shortsAutoAdvance
                    deck.ended.collect {
                        if (!actionOpen.value && pager.currentPage < vm.items.value.lastIndex) scope.launch { pager.animateScrollToPage(pager.currentPage + 1) }
                    }
                }
                val remote = remember { ShortsRemote() }
                val stage = if (television) shortsStage(remote, pager, items, sheetOpen = commentsFor != null || descriptionFor != null, toMenu) else Modifier
                Box(stage.fillMaxSize()) {
                    VerticalPager(pager, Modifier.fillMaxSize(), userScrollEnabled = !covered, beyondViewportPageCount = 1, key = { items[it].id }) { page ->
                        OverVideoTheme(settings) {
                            ShortPage(items[page], active = pager.currentPage == page, deck = deck, onComments = { commentsFor = it }, onDescription = { descriptionFor = it }, onDetails = vm::dropIfBlocked, remote = remote)
                        }
                    }
                }
            }
        }
        // A TV has its menu here, with Search in it, and a Back key.
        if (!television) Row(Modifier.steadyStatusBar().fillMaxWidth().padding(4.dp), verticalAlignment = Alignment.CenterVertically) {
            if (session != null) IconButton(onClick = { actions.back() }) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back", tint = Color.White) }
            else Text("Shorts", color = Color.White, style = MaterialTheme.typography.titleLarge, modifier = Modifier.padding(start = 12.dp))
            Spacer(Modifier.weight(1f))
            IconButton(onClick = { actions.openSearch() }) { Icon(Icons.Outlined.Search, "Search", tint = Color.White) }
        }
        ShortsSheet(commentsFor, onDismiss = { commentsFor = null }) { v -> ShortsComments(c, v) { commentsFor = null } }
        ShortsSheet(descriptionFor, onDismiss = { descriptionFor = null }) { v -> ShortsDescription(c, v) { descriptionFor = null } }
    }
}

/** What the remote asks of the Short on the screen, and where its buttons are. */
private class ShortsRemote {
    val stage = androidx.compose.ui.focus.FocusRequester()
    val buttons = androidx.compose.ui.focus.FocusRequester()
    /** True plays, false pauses, null does the other of the two. */
    val presses = kotlinx.coroutines.flow.MutableSharedFlow<Boolean?>(extraBufferCapacity = 4)
}

/**
 * Shorts with a remote: up and down change the Short, OK plays or pauses, right leads to its buttons and
 * left or Back returns. From the first Short, up leads to the menu.
 */
@Composable
private fun shortsStage(remote: ShortsRemote, pager: androidx.compose.foundation.pager.PagerState, items: List<VideoItem>, sheetOpen: Boolean, toMenu: () -> Unit): Modifier {
    val actions = LocalActions.current
    val scope = rememberCoroutineScope()
    var onStage by remember { mutableStateOf(false) }
    var inside by remember { mutableStateOf(false) }
    fun toStage() { runCatching { remote.stage.requestFocus() } }
    fun go(by: Int) {
        val to = (pager.targetPage + by).coerceIn(0, items.lastIndex)
        if (to == pager.targetPage) return
        // The buttons belong to the Short that leaves.
        if (!onStage) toStage()
        scope.launch { pager.animateScrollToPage(to) }
    }
    // The first Short takes the remote, and so does the one behind a sheet that closes.
    LaunchedEffect(sheetOpen) {
        if (!sheetOpen) repeat(10) { androidx.compose.runtime.withFrameNanos { }; if (runCatching { remote.stage.requestFocus() }.getOrDefault(false)) return@LaunchedEffect }
    }
    androidx.activity.compose.BackHandler(inside && !onStage && !sheetOpen) { toStage() }
    return Modifier.onFocusChanged { inside = it.hasFocus; onStage = it.isFocused }.focusRequester(remote.stage).onPreviewKeyEvent { event ->
        val key = event.nativeKeyEvent
        val once = key.action == KeyEvent.ACTION_DOWN && key.repeatCount == 0
        when (key.keyCode) {
            KeyEvent.KEYCODE_MEDIA_NEXT, KeyEvent.KEYCODE_CHANNEL_UP -> { if (once) go(1); true }
            KeyEvent.KEYCODE_MEDIA_PREVIOUS, KeyEvent.KEYCODE_CHANNEL_DOWN -> { if (once) go(-1); true }
            KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE, KeyEvent.KEYCODE_HEADSETHOOK -> { if (once) remote.presses.tryEmit(null); true }
            KeyEvent.KEYCODE_MEDIA_PLAY -> { if (once) remote.presses.tryEmit(true); true }
            KeyEvent.KEYCODE_MEDIA_PAUSE -> { if (once) remote.presses.tryEmit(false); true }
            KeyEvent.KEYCODE_MENU, KeyEvent.KEYCODE_INFO -> { if (once) items.getOrNull(pager.currentPage)?.let { actions.showVideoMenu(it) }; true }
            KeyEvent.KEYCODE_DPAD_DOWN -> if (onStage) { if (once) go(1); true } else false
            KeyEvent.KEYCODE_DPAD_UP -> if (onStage) { if (once) { if (pager.targetPage == 0) toMenu() else go(-1) }; true } else false
            KeyEvent.KEYCODE_DPAD_RIGHT -> { if (once && onStage) runCatching { remote.buttons.requestFocus() }; true }
            KeyEvent.KEYCODE_DPAD_LEFT -> { if (once) { if (onStage) toMenu() else toStage() }; true }
            KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_ENTER, KeyEvent.KEYCODE_NUMPAD_ENTER -> if (onStage) { if (once) remote.presses.tryEmit(null); true } else false
            else -> false
        }
    }.focusable().semantics { contentDescription = "Short: ${items.getOrNull(pager.currentPage)?.title.orEmpty()}. OK plays or pauses, up and down change it, right leads to its buttons" }
}

/**
 * A panel over the bottom of the Short (comments, description): a fixed height, so its list
 * scrolls on its own instead of fighting a resizing sheet. Swipe it down, tap above it or go back to close.
 */
@Composable
private fun androidx.compose.foundation.layout.BoxScope.ShortsSheet(target: VideoItem?, onDismiss: () -> Unit, content: @Composable (VideoItem) -> Unit) {
    var last by remember { mutableStateOf(target) }
    if (target != null) last = target
    val open = com.streamtube.app.ui.LocalTelevision.current && target != null
    AnimatedVisibility(target != null, enter = fadeIn(), exit = fadeOut()) {
        // Touches above the panel close it and never reach the Shorts underneath.
        Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.35f)).pointerInput(Unit) {
            awaitEachGesture {
                awaitFirstDown()
                val up = waitForUpOrCancellation()
                if (up != null) onDismiss()
            }
        })
    }
    AnimatedVisibility(
        target != null, Modifier.align(Alignment.BottomCenter),
        enter = androidx.compose.animation.slideInVertically { it }, exit = androidx.compose.animation.slideOutVertically { it },
    ) {
        Box(
            Modifier.fillMaxWidth().fillMaxHeight(0.72f).then(Modifier.imePadding())
                // On a TV the open panel keeps the remote.
                .focusProperties { onExit = { if (open) cancelFocusChange() } }.remoteLands()
                .clip(RoundedCornerShape(topStart = 16.dp, topEnd = 16.dp))
                // Hit-testing stops here, so swipes on the panel can't page the Shorts behind it.
                .pointerInput(Unit) { awaitPointerEventScope { while (true) awaitPointerEvent() } }
        ) { last?.let { content(it) } }
    }
}

@Composable
private fun ShortPage(video: VideoItem, active: Boolean, deck: ShortsDeck, onComments: (VideoItem) -> Unit, onDescription: (VideoItem) -> Unit, onDetails: (VideoItem) -> Unit, remote: ShortsRemote) {
    val television = com.streamtube.app.ui.LocalTelevision.current
    val c = LocalContainer.current
    val actions = LocalActions.current
    val settings = LocalSettings.current
    // This page's own player. It lives exactly as long as the page, so no page ever shows another one's picture.
    val shorts = remember(deck, video.id) { deck.player(video.id) }
    DisposableEffect(shorts) { onDispose { deck.drop(shorts) } }
    var details by remember(video.id) { mutableStateOf<VideoDetails?>(c.youtube.cachedDetails(video.id)) }
    var loadError by remember { mutableStateOf<String?>(null) }
    val playError by shorts.error.collectAsState()
    val failed = if (active) loadError ?: playError else null
    val latestFailed = androidx.compose.runtime.rememberUpdatedState(failed)
    var attempt by remember { mutableStateOf(0) }
    var holding by remember { mutableStateOf(false) }
    var tapIcon by remember { mutableStateOf<ImageVector?>(null) }
    // Double-tap to like: a thumb bursts out where the finger was.
    var burst by remember { mutableStateOf<androidx.compose.ui.geometry.Offset?>(null) }
    var burstKey by remember { mutableStateOf(0) }
    val haptics = androidx.compose.ui.platform.LocalHapticFeedback.current
    val ready by shorts.ready.collectAsState()
    val shape by shorts.shape.collectAsState()
    val votes by produceState<Votes?>(null, video.id, settings.rydEnabled, settings.rydShorts) {
        value = if (settings.rydEnabled && settings.rydShorts) runCatching { c.dislikes.votes(video.id) }.getOrNull() else null
    }
    val subscribed by remember(details?.channelUrl) { details?.channelUrl?.let { c.library.isSubscribed(it) } ?: kotlinx.coroutines.flow.flowOf(false) }.collectAsState(false)
    val rating by remember(video.id) { c.engagement.rating(video.id) }.collectAsState(com.streamtube.app.data.Rating.None)
    val scope = rememberCoroutineScope()
    // The sequence only carries ids; neighbours fill in their title and channel before they're shown.
    LaunchedEffect(video.id) { if (details == null) runCatching { c.youtube.video(video.id) }.getOrNull()?.let { if (details == null) details = it } }
    LaunchedEffect(details) { details?.let { onDetails(it.toVideoItem().copy(isShort = true)) } }
    fun rate(to: com.streamtube.app.data.Rating) {
        val v = details?.toVideoItem()?.copy(isShort = true) ?: video
        scope.launch { c.engagement.rate(v, to)?.let { actions.toast(it) } }
    }
    val latestRating = androidx.compose.runtime.rememberUpdatedState(rating)
    val latestRate = androidx.compose.runtime.rememberUpdatedState<(com.streamtube.app.data.Rating) -> Unit>(::rate)

    LaunchedEffect(shorts, active, attempt) {
        loadError = null
        try {
            details = if (active) deck.play(shorts, video, fresh = attempt > 0) else deck.prepare(shorts, video) ?: details
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e // The page was scrolled away or recomposed; not a failure.
        } catch (e: Exception) {
            loadError = com.streamtube.app.ui.describe(e)
        }
    }
    fun tap(play: Boolean? = null) {
        if (latestFailed.value != null) attempt++
        else if (!(play ?: !shorts.player.isPlaying)) { shorts.player.pause(); tapIcon = Icons.Filled.Pause }
        else { shorts.player.play(); tapIcon = Icons.Filled.PlayArrow }
    }
    LaunchedEffect(active, shorts) { if (active) remote.presses.collect { tap(it) } }
    LaunchedEffect(tapIcon) { if (tapIcon != null) { delay(600); tapIcon = null } }

    Box(
        Modifier.fillMaxSize()
            // For a screen reader, which taps for you.
            .semantics { if (active) onClick("Play or pause") { if (shorts.player.isPlaying) shorts.player.pause() else shorts.player.play(); true } }
            .pointerInput(active, settings.holdForSpeed, settings.holdSpeed) {
            awaitEachGesture {
                val down = awaitFirstDown(requireUnconsumed = true)
                if (!active) return@awaitEachGesture
                val startTime = android.os.SystemClock.uptimeMillis()
                val upOrCancel = withTimeoutOrNull(viewConfiguration.longPressTimeoutMillis) {
                    waitForUpOrCancellation()
                }
                if (upOrCancel != null) {
                    val second = withTimeoutOrNull(viewConfiguration.doubleTapTimeoutMillis) { awaitFirstDown(requireUnconsumed = true) }
                    if (second != null) {
                        // Double tap: like (never unlike), and show it where the finger is.
                        if (latestRating.value != com.streamtube.app.data.Rating.Liked) latestRate.value(com.streamtube.app.data.Rating.Liked)
                        haptics.performHapticFeedback(androidx.compose.ui.hapticfeedback.HapticFeedbackType.LongPress)
                        burst = second.position; burstKey++
                        waitForUpOrCancellation()
                    } else tap()
                } else if (settings.holdForSpeed &&
                    android.os.SystemClock.uptimeMillis() - startTime >= viewConfiguration.longPressTimeoutMillis - 20L &&
                    currentEvent.changes.any { it.id == down.id && it.pressed && !it.isConsumed }
                ) {
                    holding = true
                    try {
                        if (!shorts.player.isPlaying) shorts.player.play()
                        shorts.player.setPlaybackSpeed(settings.holdSpeed)
                        waitForUpOrCancellation()
                    } finally {
                        shorts.player.setPlaybackSpeed(1f)
                        holding = false
                    }
                } else {
                    waitForUpOrCancellation()
                }
            }
        }
    ) {
        // A Short fills the screen when that hides next to nothing of it, like on YouTube; its cover is drawn the same way.
        BoxWithConstraints(Modifier.fillMaxSize()) {
            val fill = fillsScreen(maxHeight / maxWidth, shape)
            VideoSurface(shorts.player, Modifier.fillMaxSize(), zoom = fill, main = active)
            androidx.compose.animation.AnimatedVisibility(!ready, enter = androidx.compose.animation.EnterTransition.None, exit = fadeOut(androidx.compose.animation.core.tween(160))) {
                Box(Modifier.fillMaxSize().background(Color.Black)) {
                    AsyncImage(
                        com.streamtube.app.ui.components.ShortCover(video.id),
                        null, contentScale = if (fill) ContentScale.Crop else ContentScale.Fit, filterQuality = androidx.compose.ui.graphics.FilterQuality.High, modifier = Modifier.fillMaxSize(),
                    )
                }
            }
        }
        AnimatedVisibility(holding, Modifier.align(Alignment.TopCenter).steadyStatusBar().padding(top = 52.dp), enter = fadeIn() + scaleIn(initialScale = 0.9f), exit = fadeOut()) {
            Row(
                Modifier.clip(RoundedCornerShape(20.dp)).background(Color.Black.copy(alpha = 0.65f)).padding(horizontal = 14.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Text(Format.speed(settings.holdSpeed), color = Color.White, fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
                Icon(Icons.Filled.FastForward, null, tint = Color.White, modifier = Modifier.size(18.dp))
            }
        }
        burst?.let { at -> LikeBurst(at, burstKey) { if (burst == at) burst = null } }
        AnimatedVisibility(tapIcon != null, Modifier.align(Alignment.Center), enter = scaleIn() + fadeIn(), exit = scaleOut() + fadeOut()) {
            Box(Modifier.size(72.dp).clip(CircleShape).background(Color.Black.copy(alpha = 0.4f)), contentAlignment = Alignment.Center) {
                Icon(tapIcon ?: Icons.Filled.PlayArrow, null, tint = Color.White, modifier = Modifier.size(44.dp))
            }
        }
        if (failed != null) Text(
            "${com.streamtube.app.player.publicPlaybackMessage(failed)}\n" + if (television) "Press OK to try again" else "Tap to try again", color = Color.White, textAlign = androidx.compose.ui.text.style.TextAlign.Center,
            fontSize = 14.sp, lineHeight = 20.sp,
            // Clear of the buttons on the right.
            modifier = Modifier.align(Alignment.Center).padding(horizontal = 80.dp, vertical = 32.dp).widthIn(max = 360.dp).clip(RoundedCornerShape(16.dp)).background(Color.Black.copy(alpha = 0.6f)).padding(16.dp),
        )
        Box(Modifier.fillMaxWidth().height(260.dp).align(Alignment.BottomCenter).background(Brush.verticalGradient(listOf(Color.Transparent, Color.Black.copy(alpha = 0.7f)))))

        // Right action rail.
        // Up and down stay within the buttons: the next ones there belong to another Short.
        val held = if (!television) Modifier else (if (active) Modifier.focusRequester(remote.buttons) else Modifier).focusProperties { onExit = { if (requestedFocusDirection != FocusDirection.Enter) cancelFocusChange() } }.focusGroup()
        Column(held.align(Alignment.BottomEnd).padding(end = 8.dp, bottom = if (television) 12.dp else 28.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(if (television) 2.dp else ShortRailGap)) {
            val liked = rating == com.streamtube.app.data.Rating.Liked
            val disliked = rating == com.streamtube.app.data.Rating.Disliked
            RailButton(Icons.Filled.ThumbUp, (details?.likeCount?.takeIf { it >= 0 } ?: votes?.likes)?.takeIf { it >= 0 }?.let { Format.compact(LocalResources.current, it + if (liked) 1 else 0) } ?: "Like", active = liked) {
                rate(if (liked) com.streamtube.app.data.Rating.None else com.streamtube.app.data.Rating.Liked)
            }
            RailButton(Icons.Filled.ThumbDown, votes?.dislikes?.takeIf { it >= 0 }?.let { Format.compact(LocalResources.current, it + if (disliked) 1 else 0) } ?: "Dislike", active = disliked) {
                rate(if (disliked) com.streamtube.app.data.Rating.None else com.streamtube.app.data.Rating.Disliked)
            }
            if (!settings.hideComments) RailButton(Icons.AutoMirrored.Filled.Comment, "Comments") { onComments(video) }
            // On a TV Share is under More, and the rest fits below the menu.
            if (!television) RailButton(Icons.Filled.Share, "Share") { actions.share(video.title, "https://youtube.com/shorts/${video.id}") }
            if (settings.dlButtons) RailButton(Icons.Filled.Download, "Download") { actions.download(details?.toVideoItem()?.copy(isShort = true) ?: video) }
            // The channel and the title are out of the remote's way; these two lead to the same.
            if (television) {
                val url = details?.channelUrl?.takeIf { it.isNotBlank() } ?: video.channelUrl
                if (url.isNotBlank()) RailButton(Icons.Filled.Person, "Channel") { actions.openChannel(url, details?.channelName ?: video.channelName) }
                RailButton(Icons.Filled.Info, "Details") { onDescription(details?.toVideoItem()?.copy(isShort = true) ?: video) }
            }
            RailButton(Icons.Filled.MoreVert, "More") { actions.showVideoMenu(details?.toVideoItem()?.copy(isShort = true) ?: video) }
        }

        // Channel and title.
        val aside = if (television) Modifier.focusProperties { onEnter = { cancelFocusChange() } }.focusGroup() else Modifier
        Column(aside.align(Alignment.BottomStart).fillMaxWidth().padding(start = 14.dp, end = 86.dp, bottom = 24.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                val url = details?.channelUrl?.takeIf { it.isNotBlank() } ?: video.channelUrl
                val chName = details?.channelName ?: video.channelName
                Row(
                    Modifier.weight(1f, fill = false).clip(RoundedCornerShape(8.dp)).clickable(enabled = url.isNotBlank()) { actions.openChannel(url, chName) }.padding(vertical = 2.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Avatar(details?.channelAvatar ?: video.channelAvatar, 34.dp)
                    Spacer(Modifier.width(10.dp))
                    if (chName.isNotBlank()) Text("@" + chName.replace(" ", ""), color = Color.White, fontWeight = FontWeight.SemiBold, fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                Spacer(Modifier.width(10.dp))
                details?.let { d ->
                    SubscribeButton(subscribed, {
                        scope.launch { c.engagement.subscribe(d.channelUrl, d.channelName, d.channelAvatar, !subscribed)?.let { actions.toast(it) } }
                    }, compact = true)
                }
            }
            Spacer(Modifier.height(10.dp))
            // Like YouTube's, the title opens the Short's description.
            Text(
                details?.title ?: video.title, color = Color.White, style = MaterialTheme.typography.bodyMedium, maxLines = 2, overflow = TextOverflow.Ellipsis,
                modifier = Modifier.clip(RoundedCornerShape(6.dp)).clickable { onDescription(details?.toVideoItem()?.copy(isShort = true) ?: video) }.padding(vertical = 2.dp),
            )
        }

        if (active) ShortProgress(shorts.player, Modifier.align(Alignment.BottomStart))
    }
}

/** Whether a video [shape] times as tall as wide may fill a screen [screen] times as tall as wide: at most a seventh is cut off. */
internal fun fillsScreen(screen: Float, shape: Float): Boolean = shape > 1.2f && screen / shape in 0.86f..1.17f

/** Room for the status bar that stays the same while a sheet or the share window shows or hides it. */
@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
private fun Modifier.steadyStatusBar() = windowInsetsPadding(WindowInsets.statusBarsIgnoringVisibility)

private val ShortRailGap = 6.dp

/** The shape of a Short while the feed loads: rail buttons, channel and title placeholders. */
@Composable
private fun ShortSkeleton(showComments: Boolean) {
    val shimmer = Color.White.copy(alpha = 0.12f)
    Box(Modifier.fillMaxSize()) {
        // The placeholders have no labels; reserve space for them between circles.
        Column(Modifier.align(Alignment.BottomEnd).padding(end = 12.dp, bottom = 32.dp), verticalArrangement = Arrangement.spacedBy(ShortRailGap + 10.dp)) {
            repeat(if (showComments) 5 else 4) { Box(Modifier.size(44.dp).clip(CircleShape).background(shimmer)) }
        }
        Column(Modifier.align(Alignment.BottomStart).padding(start = 14.dp, bottom = 28.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(34.dp).clip(CircleShape).background(shimmer))
                Spacer(Modifier.width(10.dp))
                Box(Modifier.width(120.dp).height(14.dp).clip(RoundedCornerShape(4.dp)).background(shimmer))
            }
            Spacer(Modifier.height(12.dp))
            Box(Modifier.width(240.dp).height(14.dp).clip(RoundedCornerShape(4.dp)).background(shimmer))
            Spacer(Modifier.height(6.dp))
            Box(Modifier.width(180.dp).height(14.dp).clip(RoundedCornerShape(4.dp)).background(shimmer))
        }
        CircularProgressIndicator(Modifier.align(Alignment.Center).size(36.dp), color = Color.White.copy(alpha = 0.8f), strokeWidth = 3.dp)
    }
}

@Composable
private fun ShortProgress(player: Player, modifier: Modifier) {
    var scrubFrac by remember { mutableStateOf<Float?>(null) }
    val frac = remember(player) { androidx.compose.runtime.mutableFloatStateOf(0f) }
    val life = androidx.lifecycle.compose.LocalLifecycleOwner.current.lifecycle
    LaunchedEffect(player) {
        life.repeatOnLifecycle(androidx.lifecycle.Lifecycle.State.STARTED) {
            while (true) {
                val d = player.duration
                frac.floatValue = if (d != C.TIME_UNSET && d > 0) player.currentPosition.toFloat() / d else 0f
                delay(100)
            }
        }
    }
    val accent = MaterialTheme.colorScheme.primary
    val barH = if (scrubFrac != null) 5.dp else 2.5.dp
    Box(
        modifier
            .fillMaxWidth()
            .height(22.dp)
            .pointerInput(player) {
                detectTapGestures { offset ->
                    val d = player.duration
                    if (d != C.TIME_UNSET && d > 0 && size.width > 0) {
                        val f = (offset.x / size.width).coerceIn(0f, 1f)
                        player.seekTo((f * d).toLong())
                    }
                }
            }
            .pointerInput(player) {
                detectHorizontalDragGestures(
                    onDragStart = { offset ->
                        if (size.width > 0) scrubFrac = (offset.x / size.width).coerceIn(0f, 1f)
                    },
                    onHorizontalDrag = { change, _ ->
                        change.consume()
                        if (size.width > 0) scrubFrac = (change.position.x / size.width).coerceIn(0f, 1f)
                    },
                    onDragEnd = {
                        val d = player.duration
                        val f = scrubFrac
                        if (f != null && d != C.TIME_UNSET && d > 0) player.seekTo((f * d).toLong())
                        scrubFrac = null
                    },
                    onDragCancel = { scrubFrac = null },
                )
            },
        contentAlignment = Alignment.BottomStart,
    ) {
        // Only drawn again as the time moves, not laid out.
        Box(Modifier.fillMaxWidth().height(barH).drawBehind {
            drawRect(Color.White.copy(alpha = 0.25f))
            drawRect(accent, size = androidx.compose.ui.geometry.Size(size.width * (scrubFrac ?: frac.floatValue).coerceIn(0f, 1f), size.height))
        })
    }
}

@Composable
private fun RailButton(icon: ImageVector, label: String, active: Boolean = false, onClick: () -> Unit) {
    val pop = remember { androidx.compose.animation.core.Animatable(1f) }
    LaunchedEffect(active) {
        if (active) { pop.animateTo(1.25f, androidx.compose.animation.core.tween(110)); pop.animateTo(1f, androidx.compose.animation.core.spring(androidx.compose.animation.core.Spring.DampingRatioMediumBouncy)) }
    }
    val television = com.streamtube.app.ui.LocalTelevision.current
    var focused by remember { mutableStateOf(false) }
    val reached = if (television) Modifier.onFocusChanged { focused = it.isFocused } else Modifier
    Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = reached.width(76.dp).clip(RoundedCornerShape(12.dp)).background(Color.White.copy(alpha = if (focused) 0.26f else 0f))
        .border(2.dp, if (focused) Color.White else Color.Transparent, RoundedCornerShape(12.dp)).clickable(onClick = onClick).padding(vertical = if (television) 1.dp else 3.dp)) {
        Surface(shape = CircleShape, color = if (active) Color.White else Color.Black.copy(alpha = 0.3f), modifier = Modifier.size(if (television) 34.dp else 40.dp).graphicsLayer { scaleX = pop.value; scaleY = pop.value }) {
            Box(contentAlignment = Alignment.Center) { Icon(icon, label, tint = if (active) Color.Black else Color.White, modifier = Modifier.size(22.dp)) }
        }
        if (label.isNotEmpty()) Text(label, color = Color.White, fontSize = 11.sp, lineHeight = if (television) 13.sp else androidx.compose.ui.unit.TextUnit.Unspecified, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
private fun ShortsComments(c: AppContainer, video: VideoItem, onDismiss: () -> Unit) {
    val scope = rememberCoroutineScope()
    val ctrl = remember(video.id) { com.streamtube.app.ui.screens.comments.CommentsController(scope, c, video.id) }
    val state by ctrl.state.collectAsState()
    val actions = LocalActions.current
    val onLink: (String) -> Unit = { if (!actions.handleLink(it)) actions.openUrl(it) }
    androidx.activity.compose.BackHandler(onBack = onDismiss)
    com.streamtube.app.ui.screens.watch.PanelScaffold("Comments", subtitle = state.countText, onClose = onDismiss) {
        com.streamtube.app.ui.screens.comments.CommentsSection(
            ctrl = ctrl,
            onLink = onLink,
            modifier = Modifier.fillMaxSize(),
            onSignIn = { onDismiss(); actions.openAccount() },
            creatorAvatar = c.youtube.cachedDetails(video.id)?.channelAvatar ?: video.channelAvatar,
        )
    }
}

@Composable
private fun ShortsDescription(c: AppContainer, video: VideoItem, onDismiss: () -> Unit) {
    val actions = LocalActions.current
    val details by produceState(c.youtube.cachedDetails(video.id), video.id) {
        if (value == null) value = runCatching { c.youtube.video(video.id) }.getOrNull()
    }
    androidx.activity.compose.BackHandler(onBack = onDismiss)
    val d = details
    if (d == null) {
        com.streamtube.app.ui.screens.watch.PanelScaffold("Description", onClose = onDismiss) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { androidx.compose.material3.CircularProgressIndicator() }
        }
    } else {
        com.streamtube.app.ui.screens.watch.DescriptionPanel(
            d, d.likeCount, onLink = { if (!actions.handleLink(it)) actions.openUrl(it) }, onClose = onDismiss,
        )
    }
}

/** A thumbs-up that pops at [at], tilts, drifts up and fades: the double-tap like. */
@Composable
private fun LikeBurst(at: androidx.compose.ui.geometry.Offset, key: Int, onDone: () -> Unit) {
    val t = remember(key) { androidx.compose.animation.core.Animatable(0f) }
    LaunchedEffect(key) { t.animateTo(1f, androidx.compose.animation.core.tween(800, easing = androidx.compose.animation.core.LinearEasing)); onDone() }
    val density = androidx.compose.ui.platform.LocalDensity.current
    val size = 96.dp
    val half = with(density) { (size / 2).toPx() }
    Box(
        Modifier
            .graphicsLayer {
                val v = t.value
                // pop in with an overshoot, hold, then rise and fade
                val pop = if (v < 0.25f) androidx.compose.animation.core.FastOutSlowInEasing.transform(v / 0.25f) * 1.15f
                    else 1.15f - 0.15f * ((v - 0.25f) / 0.15f).coerceIn(0f, 1f)
                scaleX = pop; scaleY = pop
                rotationZ = -18f * (1f - (v / 0.3f).coerceIn(0f, 1f)) + 6f * ((v - 0.3f) / 0.7f).coerceIn(0f, 1f)
                translationX = at.x - half
                translationY = at.y - half - 90f * ((v - 0.5f) / 0.5f).coerceIn(0f, 1f) * density.density
                alpha = 1f - ((v - 0.6f) / 0.4f).coerceIn(0f, 1f)
            }
            .size(size),
    ) {
        // a soft shadow keeps the white thumb visible on a bright video
        Icon(Icons.Filled.ThumbUp, null, tint = Color.Black.copy(alpha = 0.28f), modifier = Modifier.fillMaxSize().graphicsLayer { translationY = 3.dp.toPx(); scaleX = 1.04f; scaleY = 1.04f })
        Icon(Icons.Filled.ThumbUp, null, tint = Color.White, modifier = Modifier.fillMaxSize())
    }
}
