package com.streamtube.app.ui.screens.watch

import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.semantics
import com.streamtube.app.data.innertube.EndScreenElement
import androidx.compose.foundation.focusGroup
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.animation.togetherWith
import kotlinx.coroutines.flow.first
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.fadeIn
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.draw.shadow
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.OpenInFull
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.wrapContentSize
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.lerp
import androidx.compose.ui.layout.layout
import coil3.request.allowHardware
import coil3.toBitmap
import androidx.compose.ui.unit.sp
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.media3.common.C
import com.streamtube.app.player.PlayerManager
import com.streamtube.app.ui.Adaptive
import com.streamtube.app.ui.LocalContainer
import com.streamtube.app.ui.LocalSettings
import com.streamtube.app.ui.components.rememberBranding
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** Where the player sheet is: 1 = full watch page, 0 = mini player above the bottom bar. */
@Stable
class PlayerSheetState(screenWidthDp: Int) {
    val progress = SheetProgress(1f)
    private var full by mutableStateOf(false)
    var fullscreen: Boolean
        get() = full
        set(on) { full = on; if (!on) locked = false }
    /** Fullscreen: touches do nothing until the lock is tapped. */
    var locked by mutableStateOf(false)
    /** Counts presses while locked, each of which shows the lock for a moment. */
    var lockTouches by mutableIntStateOf(0)
    var panel by mutableStateOf<WatchPanel?>(null)
    /** How far the expanded player is being pulled up towards fullscreen, 0..1. */
    var pullUp by mutableFloatStateOf(0f)
    /** How far the mini player is being swiped down to close, 0..1. */
    var dismiss by mutableFloatStateOf(0f)
    /** Fullscreen: how far the video is being swiped, as a share of its height (down > 0). */
    var fsPull by mutableFloatStateOf(0f)

    // The floating mini player (YouTube's style): where it is, in px, and how big.
    var floatX by mutableFloatStateOf(Float.NaN)
    var floatY by mutableFloatStateOf(Float.NaN)
    /** The floating player's width as a share of the screen's: half a phone's, 320 dp on a tablet. */
    var floatScale by mutableFloatStateOf((320f / screenWidthDp).coerceAtMost(0.5f))
    var minFloatScale by mutableFloatStateOf(floatScale.coerceAtMost(0.38f))
        private set
    /** The side of the bottom bar the mini player rests beside: -1 left, 1 right, 0 when it isn't down there. */
    var docked by mutableIntStateOf(0)
    /** How far up, in dp above the bar, the round buttons stand clear of the mini player; 0 when it isn't in their corner. */
    var clears by mutableIntStateOf(0)
    /** The same to the side, where there is no room above it. */
    var aside by mutableIntStateOf(0)
    private var sizedFor = screenWidthDp

    /** The window changed size (unfolded, turned, split): the mini player gets its usual size and corner again. */
    fun fit(screenWidthDp: Int) {
        if (screenWidthDp == sizedFor) return
        sizedFor = screenWidthDp
        floatScale = (320f / screenWidthDp).coerceAtMost(0.5f)
        minFloatScale = floatScale.coerceAtMost(0.38f)
        floatX = Float.NaN; floatY = Float.NaN
        tucked = 0
    }
    /** -1 / 1 while the floating player is tucked into the left / right edge, else 0. */
    var tucked by mutableIntStateOf(0)

    suspend fun expand(velocity: Float = 0f) = progress.animateTo(1f, velocity)
    suspend fun collapse(velocity: Float = 0f) {
        fullscreen = false
        progress.animateTo(0f, velocity)
    }
}

/**
 * The sheet's position. Drags change it synchronously on the gesture's frame (no coroutine per
 * event, which used to race the settle animation and leave the player stuck mid-screen), and a
 * drag always cancels a running animation first.
 */
@Stable
class SheetProgress(initial: Float) {
    /** On a TV nothing follows a finger: the picture glides to its place without a bounce. */
    var calm = false
    var value by mutableFloatStateOf(initial)
        private set
    var targetValue by mutableFloatStateOf(initial)
        private set
    private val mutex = androidx.compose.foundation.MutatorMutex()

    /** Stops any animation so the finger owns the sheet. */
    suspend fun stop() = mutex.mutate(androidx.compose.foundation.MutatePriority.UserInput) { targetValue = value }

    /** Moves by [delta] (in progress units) if no animation is running; returns what didn't fit. */
    fun dragBy(delta: Float): Float {
        var left = delta
        mutex.tryMutate {
            val next = (value + delta).coerceIn(0f, 1f)
            left = delta - (next - value)
            value = next
            targetValue = next
        }
        return left
    }

    suspend fun snapTo(v: Float) = mutex.mutate { value = v; targetValue = v }

    suspend fun animateTo(target: Float, velocity: Float = 0f) = mutex.mutate {
        targetValue = target
        androidx.compose.animation.core.animate(value, target, velocity, if (calm) spring(dampingRatio = 1f, stiffness = 520f, visibilityThreshold = 0.0005f) else spring(dampingRatio = 0.88f, stiffness = 900f)) { v, _ -> value = v }
    }
}

@Composable
fun PlayerSheet(
    manager: PlayerManager,
    sheet: PlayerSheetState,
    bottomBarHeight: Dp,
    onDownload: () -> Unit,
    onSave: () -> Unit,
    onClosed: () -> Unit,
    onPipRectChanged: (android.graphics.Rect?) -> Unit = {},
    /** Space under the bottom bar: the mini player may come down to here when there's room beside the bar. */
    bottomEdge: Dp = bottomBarHeight,
    onPip: (() -> Unit)? = null,
    /** Android TV: where the remote lands in the dock at the foot of the page. */
    dockFocus: androidx.compose.ui.focus.FocusRequester = remember { androidx.compose.ui.focus.FocusRequester() },
    /** Android TV: told when the remote reaches or leaves the dock, and asked to take it into the page. */
    onDock: (Boolean) -> Unit = {}, leaveDock: () -> Unit = {},
    /** Android TV: whether Back leads to the dock from the page above it, which the dock then says. */
    dockHint: Boolean = false,
    /** Android TV: Up from the dock, back to the video the remote came from. */
    dockUp: () -> Unit = {},
) {
    val television = com.streamtube.app.ui.LocalTelevision.current
    val c = LocalContainer.current
    val settings = LocalSettings.current
    val vm: WatchViewModel = viewModel { WatchViewModel(c) }
    val state by manager.state.collectAsState()
    val current = state.current ?: return
    val scope = rememberCoroutineScope()
    val density = LocalDensity.current
    var showSettings by remember { mutableStateOf(false) }
    var zoom by remember { mutableStateOf(settings.zoomToFill) }
    val translation by c.translator.state.collectAsState()
    val translating = translation.target != null && translation.videoId == current.id
    LaunchedEffect(current.id) { if (translation.videoId != null && translation.videoId != current.id) c.translator.stop() }
    var stats by remember { mutableStateOf(false) }
    val statusTop = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    val onLink = rememberLinkHandler(manager) { sheet.panel = null }

    BackHandler(enabled = sheet.progress.targetValue > 0.5f) {
        when {
            sheet.locked -> sheet.lockTouches++
            sheet.panel != null -> sheet.panel = null
            sheet.fullscreen && !television -> sheet.fullscreen = false
            else -> scope.launch { sheet.collapse() }
        }
    }

    // The layout switches to (or from) fullscreen once the screen has turned, not before: switching
    // first stretched the video over the upright screen and then rotated it, a jump at each end.
    val config = androidx.compose.ui.platform.LocalConfiguration.current
    val landscape by rememberUpdatedState(config.orientation == android.content.res.Configuration.ORIENTATION_LANDSCAPE)
    val tablet = config.smallestScreenWidthDp >= 600
    val portraitVideo by rememberUpdatedState(state.aspectRatio < 0.95f)
    var fs by remember { mutableStateOf(sheet.fullscreen) }
    val window = androidx.activity.compose.LocalActivity.current
    LaunchedEffect(sheet.fullscreen) {
        val on = sheet.fullscreen
        if (fs == on) return@LaunchedEffect
        // A window beside another app doesn't turn at all.
        if (window?.isInMultiWindowMode != true) kotlinx.coroutines.withTimeoutOrNull(500) {
            androidx.compose.runtime.snapshotFlow { if (on) portraitVideo || landscape else tablet || !landscape }.first { it }
        }
        fs = on
    }
    // A TV has no page around the video: it fills the screen or plays in the dock.
    LaunchedEffect(television, sheet.progress.targetValue > 0.5f) { if (television && sheet.progress.targetValue > 0.5f) sheet.fullscreen = true }
    LaunchedEffect(fs) {
        if (sheet.fsPull != 0f) androidx.compose.animation.core.animate(sheet.fsPull, 0f, animationSpec = spring(stiffness = Spring.StiffnessMediumLow)) { v, _ -> sheet.fsPull = v }
    }

    BoxWithConstraints(Modifier.fillMaxSize()) {
        // Read where the video is placed and drawn. Here only the steps below are read, which change a few times
        // while the player opens instead of once a frame.
        val at = sheet.progress
        val p by remember(at) {
            androidx.compose.runtime.derivedStateOf {
                val v = at.value
                when {
                    v <= 0.001f -> 0f; v <= 0.01f -> 0.005f; v < 0.05f -> 0.03f; v < 0.1f -> 0.07f; v < 0.25f -> 0.2f; v <= 0.5f -> 0.4f
                    v <= 0.6f -> 0.55f; v <= 0.9f -> 0.8f; v < 0.98f -> 0.95f; v < 1f -> 0.99f; else -> 1f
                }
            }
        }
        val fullW = maxWidth
        val fullH = maxHeight
        
        // Half folded on a table: the picture stays on the upright half.
        val hinge = rememberTabletopHinge()?.let { with(density) { it.toDp() } }?.takeIf { it > 120.dp && it < fullH - 120.dp }
        val wide = !television && !fs && hinge == null && Adaptive.watchBeside(fullW, fullH)
        val split = !television && !fs && hinge == null && sheet.panel != null && Adaptive.watchSplits(fullW, fullH)
        val splitW by androidx.compose.animation.core.animateDpAsState(if (split) Adaptive.splitVideoWidth(fullW) else fullW, spring(dampingRatio = 0.9f, stiffness = 420f), label = "split")
        val videoWExpanded = if (wide) Adaptive.watchVideoWidth(fullW, fullH) else if (fs || television) fullW else splitW.coerceAtMost(fullW)
        val aspect = state.aspectRatio.coerceIn(0.5f, 2.5f)
        val videoHExpanded = when {
            fs || television -> fullH
            wide -> videoWExpanded * 9f / 16f
            hinge != null -> hinge - statusTop
            else -> minOf(maxOf(videoWExpanded / aspect, videoWExpanded * 9f / 16f), fullH * 0.6f)
        }
        // "youtube": the floating window of YouTube's app; else the classic bar docked above the tabs.
        val floating = television || settings.miniPlayerStyle == "youtube"
        val miniH = 64.dp
        val miniW = miniH * 16f / 9f
        // Floating window: a 16:9 video the user can move, pinch to resize and tuck into an edge.
        val floatMargin = 10.dp
        val floatLimit = (fullW - floatMargin * 2).coerceAtLeast(1.dp)
        val edgeX = fullW * settings.tvEdge / 100f
        val edgeY = fullH * settings.tvEdge / 100f
        val dockPicture = com.streamtube.app.ui.screens.tv.tvDockPicture(settings)
        val dockX = edgeX + com.streamtube.app.ui.screens.tv.LocalTvRail.current + 8.dp
        val dockY = fullH - edgeY - 10.dp - dockPicture - 14.dp
        val floatW = if (television) dockPicture * 16f / 9f else (fullW * sheet.floatScale).coerceIn(minOf(150.dp, floatLimit), floatLimit)
        val floatH = floatW * 9f / 16f
        val floatMinY = statusTop + floatMargin
        val besideBar = Adaptive.miniBesideBar(fullW, floatW)
        val floatMaxY = (fullH - (if (besideBar) bottomEdge else bottomBarHeight) - floatH - floatMargin).coerceAtLeast(floatMinY)
        fun floatXAt(): androidx.compose.ui.unit.Dp {
            val raw = if (sheet.floatX.isNaN()) fullW - floatW - floatMargin else with(density) { sheet.floatX.toDp() }
            return if (television) dockX + 7.dp else if (sheet.tucked != 0) raw else raw.coerceIn(0.dp, (fullW - floatW).coerceAtLeast(0.dp))
        }
        fun floatYAt(): androidx.compose.ui.unit.Dp = if (television) dockY + 7.dp else if (sheet.floatY.isNaN()) floatMaxY
            else with(density) { sheet.floatY.toDp() }.coerceIn(floatMinY, if (sheet.dismiss > 0f) fullH else floatMaxY)
        val dock by remember(fullW, fullH, floatW, floatMaxY, floatMinY, bottomBarHeight, besideBar, floating, television) {
            androidx.compose.runtime.derivedStateOf {
                when {
                    television || !floating || !besideBar || sheet.tucked != 0 || floatYAt() + floatH < fullH - bottomBarHeight -> 0
                    floatXAt() + floatW / 2 > fullW / 2 -> 1
                    else -> -1
                }
            }
        }
        LaunchedEffect(dock) { sheet.docked = dock }
        // The round buttons in the corner stand above the small window or, where there is no room above it, beside it.
        val rightToLeft = androidx.compose.ui.platform.LocalLayoutDirection.current == androidx.compose.ui.unit.LayoutDirection.Rtl
        val clears by remember(fullW, fullH, floatW, floatMaxY, floatMinY, bottomBarHeight, floating, television, rightToLeft) {
            androidx.compose.runtime.derivedStateOf {
                val top = floatYAt()
                val room = com.streamtube.app.ui.SeekWidth + 28.dp
                val inTheWay = (if (rightToLeft) floatXAt() < room else floatXAt() + floatW > fullW - room) && top + floatH > fullH - bottomBarHeight - 90.dp
                // In steps, so that a dragged window doesn't rebuild the page at every frame.
                if (television || !floating || sheet.tucked != 0 || !inTheWay) 0 to 0
                else if (top >= statusTop + 200.dp) (((fullH - bottomBarHeight - top).value.toInt().coerceAtLeast(0) + 15) / 16 * 16) to 0
                else 0 to ((if (rightToLeft) floatXAt() + floatW else fullW - floatXAt()).coerceAtMost(fullW - room - 16.dp).value.toInt().coerceAtLeast(0) / 8 * 8)
            }
        }
        LaunchedEffect(clears) { sheet.clears = clears.first; sheet.aside = clears.second }
        fun collapsedTop() = if (floating) floatYAt() else fullH - bottomBarHeight - miniH
        // Where everything stands when the player is [q] of the way open.
        val topPad = if (fs || television) 0.dp else statusTop
        fun videoXAt(q: Float) = if (floating) lerp(floatXAt(), 0.dp, q) else 0.dp
        fun videoYAt(q: Float) = if (floating) lerp(floatYAt(), topPad * q, q) else topPad * q
        fun videoWAt(q: Float) = lerp(if (floating) floatW else miniW, videoWExpanded, q)
        fun videoHAt(q: Float) = lerp(if (floating) floatH else miniH, videoHExpanded, q)
        fun detailAt(q: Float) = ((q - 0.4f) / 0.6f).coerceIn(0f, 1f)
        fun rangePx() = with(density) { (collapsedTop() - (if (floating) statusTop else 0.dp)).toPx() }.coerceAtLeast(1f)
        val floatingRest = floating && p <= 0.001f && !fs
        LaunchedEffect(floating) { if (!floating) sheet.tucked = 0 }
        // Opening the player (a new video, the expand button) brings a tucked window back for next time.
        LaunchedEffect(p > 0.5f) { if (p > 0.5f && sheet.tucked != 0) { sheet.tucked = 0; sheet.floatX = Float.NaN } }

        var isDragging by remember { mutableStateOf(false) }
        val pullRangePx = with(density) { 160.dp.toPx() }
        val dismissRangePx = with(density) { 64.dp.toPx() }
        val drag = rememberDraggableState { delta ->
            // Dragging up past the top keeps pulling: that pull turns into fullscreen, like YouTube.
            val left = when {
                sheet.pullUp > 0f && delta > 0f -> { sheet.pullUp = (sheet.pullUp - delta / pullRangePx).coerceAtLeast(0f); 0f }
                sheet.dismiss > 0f && delta < 0f -> { sheet.dismiss = (sheet.dismiss + delta / dismissRangePx).coerceAtLeast(0f); 0f }
                else -> sheet.progress.dragBy(-delta / rangePx())
            }
            if (left > 0f && sheet.progress.value >= 1f) sheet.pullUp = (sheet.pullUp + left * rangePx() / pullRangePx).coerceAtMost(1f)
            // Swiping the mini player further down closes it.
            if (left < 0f && sheet.progress.value <= 0f && !floating) sheet.dismiss = (sheet.dismiss - left * rangePx() / dismissRangePx).coerceAtMost(1f)
        }
        val dragModifier = if (fs) Modifier else Modifier.draggable(
            drag, Orientation.Vertical,
            onDragStarted = {
                isDragging = true
                scope.launch { sheet.progress.stop() }
            },
            onDragStopped = { velocity ->
                isDragging = false
                scope.launch {
                    val pulled = sheet.pullUp
                    if (pulled > 0f) {
                        if (pulled > 0.15f || velocity < -1000f) { sheet.panel = null; sheet.fullscreen = true }
                        androidx.compose.animation.core.animate(pulled, 0f, animationSpec = spring(stiffness = Spring.StiffnessMedium)) { v, _ -> sheet.pullUp = v }
                        return@launch
                    }
                    val dismissed = sheet.dismiss
                    if (dismissed > 0f) {
                        if (dismissed > 0.5f || velocity > 1500f) {
                            androidx.compose.animation.core.animate(dismissed, 1f) { x, _ -> sheet.dismiss = x }
                            manager.stop(); onClosed()
                            sheet.dismiss = 0f
                        } else androidx.compose.animation.core.animate(dismissed, 0f, animationSpec = spring(stiffness = Spring.StiffnessMedium)) { x, _ -> sheet.dismiss = x }
                        return@launch
                    }
                    val v = -velocity / rangePx()
                    val target = when {
                        velocity > 1200f -> 0f
                        velocity < -1200f -> 1f
                        sheet.progress.value > 0.5f -> 1f
                        else -> 0f
                    }
                    if (target == 1f) sheet.expand(v) else sheet.collapse(v)
                }
            },
        )

        // Floating mini player: drag to move, pinch to resize, let go to snap to the nearer side;
        // pushed more than halfway off the screen it tucks into that edge and pauses.
        var floatControls by remember { mutableStateOf(false) }
        LaunchedEffect(floatControls, state.isPlaying) { if (floatControls && state.isPlaying) { delay(3000); floatControls = false } }
        val fullWPx = with(density) { fullW.toPx() }
        val marginPx = with(density) { floatMargin.toPx() }
        val minYPx = with(density) { floatMinY.toPx() }
        val maxYPx = with(density) { floatMaxY.toPx() }
        val floatWPx = with(density) { floatW.toPx() }
        fun settleFloat() {
            val x = if (sheet.floatX.isNaN()) fullWPx - floatWPx - marginPx else sheet.floatX
            val y = if (sheet.floatY.isNaN()) maxYPx else sheet.floatY.coerceIn(minYPx, maxYPx)
            val centre = x + floatWPx / 2f
            val tuck = when { centre < 0f -> -1; centre > fullWPx -> 1; else -> 0 }
            val targetX = when (tuck) {
                -1 -> -floatWPx
                1 -> fullWPx
                else -> if (centre < fullWPx / 2f) marginPx else fullWPx - floatWPx - marginPx
            }
            if (tuck != 0 && sheet.tucked == 0) manager.player.pause()
            sheet.tucked = tuck
            scope.launch {
                androidx.compose.animation.core.animate(x, targetX, animationSpec = spring(dampingRatio = 0.85f, stiffness = Spring.StiffnessMediumLow)) { v, _ -> sheet.floatX = v }
            }
            sheet.floatY = y
        }
        val floatHPx = floatWPx * 9f / 16f
        /** Slides the floating player out through the bottom edge, then stops playback. */
        fun dismissFloat(velocityY: Float) {
            val from = if (sheet.floatY.isNaN()) maxYPx else sheet.floatY
            val to = with(density) { fullH.toPx() } + 24f
            scope.launch {
                androidx.compose.animation.core.animate(from, to, initialVelocity = velocityY.coerceAtLeast(0f), animationSpec = spring(dampingRatio = 1f, stiffness = Spring.StiffnessMediumLow)) { y, _ ->
                    sheet.floatY = y
                    sheet.dismiss = ((y - maxYPx) / floatHPx).coerceIn(0f, 1f)
                }
                manager.stop(); onClosed()
                sheet.floatY = Float.NaN
                sheet.dismiss = 0f
            }
        }
        fun untuck() {
            val side = sheet.tucked
            if (side == 0) return
            sheet.tucked = 0
            val from = if (sheet.floatX.isNaN()) fullWPx else sheet.floatX
            val to = if (side < 0) marginPx else fullWPx - floatWPx - marginPx
            scope.launch { androidx.compose.animation.core.animate(from, to, animationSpec = spring(dampingRatio = 0.85f, stiffness = Spring.StiffnessMediumLow)) { v, _ -> sheet.floatX = v } }
            manager.player.play()
        }
        // The gestures live as long as the window; the screen around it turns and changes meanwhile.
        val room by rememberUpdatedState(FloatRoom(fullW, fullWPx, marginPx, minYPx, maxYPx, floatHPx))
        val settleNow by rememberUpdatedState({ settleFloat() })
        val dismissNow by rememberUpdatedState({ v: Float -> dismissFloat(v) })
        val floatGestures = Modifier
            .semantics { onClick("Open the player") { scope.launch { sheet.expand() }; true } }
            .pointerInput(Unit) {
                detectTapGestures(
                    onTap = { if (floatControls) { floatControls = false; scope.launch { sheet.expand() } } else floatControls = true },
                    onDoubleTap = { floatControls = false; scope.launch { sheet.expand() } },
                )
            }
            .pointerInput(Unit) {
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    var moved = false
                    var pinched = false
                    var travel = Offset.Zero
                    val velocity = androidx.compose.ui.input.pointer.util.VelocityTracker()
                    velocity.addPosition(down.uptimeMillis, down.position)
                    do {
                        val event = awaitPointerEvent()
                        val pan = event.calculatePan()
                        val zoom = event.calculateZoom()
                        if (zoom != 1f) pinched = true
                        event.changes.firstOrNull()?.let { velocity.addPosition(it.uptimeMillis, it.position) }
                        if (!moved) {
                            travel += pan
                            if (travel.getDistance() > viewConfiguration.touchSlop || zoom != 1f) moved = true
                        }
                        if (moved) {
                            val (fullW, fullWPx, marginPx, minYPx, maxYPx, floatHPx) = room
                            val oldW = with(density) { (fullW * sheet.floatScale).coerceIn(150.dp, (fullW - floatMargin * 2).coerceAtLeast(150.dp)).toPx() }
                            if (zoom != 1f) sheet.floatScale = (sheet.floatScale * zoom).coerceIn(sheet.minFloatScale, 0.9f)
                            val newW = with(density) { (fullW * sheet.floatScale).coerceIn(150.dp, (fullW - floatMargin * 2).coerceAtLeast(150.dp)).toPx() }
                            val x0 = if (sheet.floatX.isNaN()) fullWPx - oldW - marginPx else sheet.floatX
                            val y0 = if (sheet.floatY.isNaN()) maxYPx else sheet.floatY
                            sheet.floatX = x0 + pan.x - (newW - oldW) / 2f
                            // Below the bottom edge it follows the finger out (to close it), fading as it goes.
                            sheet.floatY = (y0 + pan.y - (newW - oldW) * 9f / 32f).coerceIn(minYPx - 40f, maxYPx + floatHPx)
                            sheet.dismiss = ((sheet.floatY - maxYPx) / floatHPx).coerceIn(0f, 1f)
                            event.changes.forEach { if (it.positionChanged()) it.consume() }
                        }
                    } while (event.changes.any { it.pressed })
                    if (moved) {
                        val v = velocity.calculateVelocity()
                        // As in YouTube's app: pulled out past the bottom, or flung down, it closes.
                        val flungDown = !pinched && v.y > 1800f && v.y > kotlin.math.abs(v.x) * 1.4f
                        if (sheet.dismiss > 0.5f || flungDown) dismissNow(v.y) else {
                            if (sheet.dismiss > 0f) scope.launch {
                                androidx.compose.animation.core.animate(sheet.dismiss, 0f, animationSpec = spring(stiffness = Spring.StiffnessMedium)) { d, _ -> sheet.dismiss = d }
                            }
                            settleNow()
                        }
                    }
                }
            }

        val ground = MaterialTheme.colorScheme.background
        val raised = MaterialTheme.colorScheme.surfaceContainer
        Box(
            Modifier.fillMaxWidth()
                .layout { m, c ->
                    val q = at.value
                    val placed = m.measure(androidx.compose.ui.unit.Constraints.fixed(c.maxWidth, (if (floating) fullH else lerp(miniH, fullH, q)).roundToPx()))
                    layout(placed.width, placed.height) { placed.place(0, if (floating) 0 else lerp(collapsedTop(), 0.dp, q).roundToPx()) }
                }
                .graphicsLayer { translationY = if (floating) 0f else sheet.dismiss * size.height; alpha = 1f - sheet.dismiss * 0.8f }
                .drawBehind { drawRect(if (floating) ground.copy(alpha = at.value) else if (at.value >= 0.98f) ground else raised) }
        ) {
            if (topPad > 0.dp) Box(Modifier.fillMaxWidth().height(topPad).drawBehind { drawRect(Color.Black, size = androidx.compose.ui.geometry.Size(size.width, size.height * at.value), alpha = if (floating) at.value else 1f) })

            // Details below the video (or beside it on wide screens). They are laid out once, at the size they
            // have in the open player, and only moved while it opens and closes: measuring a page anew in
            // every frame is what made that stutter.
            val restY = statusTop + videoHExpanded
            val restH = (fullH - restY).coerceAtLeast(0.dp)
            fun shift() = with(density) { at.value.let { videoYAt(it) + videoHAt(it) - restY }.toPx() }
            if (p > 0.01f && !fs && !television) {
                if (wide) {
                    Box(Modifier.offset(x = videoWExpanded).width(fullW - videoWExpanded).fillMaxHeight().padding(top = statusTop).graphicsLayer { alpha = detailAt(at.value); translationX = (1f - alpha) * 80f }) {
                        RelatedColumn(manager, state)
                    }
                    Box(Modifier.offset(y = restY).width(videoWExpanded).height(restH).graphicsLayer { alpha = detailAt(at.value); translationY = shift() }) {
                        if (settings.ambient && p > 0.9f && !state.audioOnly && MaterialTheme.colorScheme.background.luminance() < 0.3f) AmbientGlow(current.thumbnail)
                        WatchDetails(manager, state, vm, onPanel = { sheet.panel = it }, onDownload = onDownload, onSave = onSave, relatedColumns = 0)
                        AnimatedVisibility(
                            sheet.panel != null, enter = slideInVertically { it } + fadeIn(), exit = slideOutVertically { it } + fadeOut(),
                        ) {
                            val panel = sheet.panel
                            if (panel != null) PanelContent(panel, manager, state, vm, onLink, closable = true) { sheet.panel = null }
                        }
                    }
                } else {
                    val besideX = Adaptive.splitVideoWidth(fullW)
                    Box(
                        (if (split) Modifier.offset(x = besideX, y = topPad).width(fullW - besideX).height((fullH - topPad).coerceAtLeast(0.dp))
                        else Modifier.offset(y = restY).fillMaxWidth().height(restH)).graphicsLayer { alpha = detailAt(at.value); translationY = if (split) 0f else shift() }
                    ) {
                        if (settings.ambient && p > 0.9f && !state.audioOnly && MaterialTheme.colorScheme.background.luminance() < 0.3f) AmbientGlow(current.thumbnail)
                        WatchDetails(manager, state, vm, onPanel = { sheet.panel = it }, onDownload = onDownload, onSave = onSave, relatedColumns = if (split) 1 else Adaptive.relatedColumns(fullW))
                    }
                    Box(Modifier.offset(y = restY).width(if (split) besideX else fullW).height(restH).graphicsLayer { alpha = detailAt(at.value); translationY = shift() }) {
                        AnimatedVisibility(
                            sheet.panel != null, enter = slideInVertically { it } + fadeIn(), exit = slideOutVertically { it } + fadeOut(),
                        ) {
                            val panel = sheet.panel
                            if (panel != null) PanelContent(panel, manager, state, vm, onLink, closable = true) { sheet.panel = null }
                        }
                    }
                }
            }

            var docked by remember { mutableStateOf(false) }
            val shown = television && !fs && p < 0.6f
            if (television) {
                androidx.compose.runtime.DisposableEffect(shown) { onDispose { docked = false; onDock(false) } }
                // Back on the video's buttons leads into the page. It never leaves the app from here.
                BackHandler(shown && docked && sheet.progress.targetValue < 0.5f) { leaveDock() }
            }
            if (shown) com.streamtube.app.ui.screens.tv.TvDock(
                manager, state, dockPicture, dockFocus, reached = docked, hint = dockHint, open = { scope.launch { sheet.expand() } }, window = onPip.takeIf { !state.audioOnly }, stop = { manager.stop(); onClosed() },
                // Android's own search for the nearest place above skips the page and lands in the menu; below there is nothing.
                Modifier.onPreviewKeyEvent { e ->
                    val k = e.nativeKeyEvent
                    val up = k.keyCode == android.view.KeyEvent.KEYCODE_DPAD_UP
                    if (up && k.action == android.view.KeyEvent.ACTION_DOWN && k.repeatCount == 0) dockUp()
                    up || k.keyCode == android.view.KeyEvent.KEYCODE_DPAD_DOWN
                }.onFocusChanged { docked = it.hasFocus; onDock(it.hasFocus) }.offset(x = dockX, y = dockY).width(fullW - edgeX - dockX - 28.dp).height(dockPicture + 14.dp).graphicsLayer { alpha = (1f - at.value * 2.5f).coerceIn(0f, 1f) },
            )

            // Video.
            // In fullscreen a side panel (comments, chapters, chat) takes the right of the screen and the
            // picture moves into the space left of it, whole, like YouTube's.
            val panelW = if (fullW < 560.dp) fullW else (fullW * 0.38f).coerceIn(264.dp, 440.dp)
            val sideW by androidx.compose.animation.core.animateDpAsState(if (fs && sheet.panel != null) panelW else 0.dp, label = "sidePanel")
            var moreVideos by remember { mutableStateOf(false) }
            LaunchedEffect(sheet.fullscreen, current.id) { moreVideos = false }
            Box(
                (if (fs) Modifier.fillMaxSize() else Modifier
                    .layout { m, _ ->
                        val q = at.value
                        val placed = m.measure(androidx.compose.ui.unit.Constraints.fixed(videoWAt(q).roundToPx().coerceAtLeast(1), videoHAt(q).roundToPx().coerceAtLeast(1)))
                        layout(placed.width, placed.height) { placed.place(videoXAt(q).roundToPx(), videoYAt(q).roundToPx()) }
                    }
                    .then(if (floating && p < 1f) Modifier.graphicsLayer {
                        val small = (1f - at.value).coerceIn(0f, 1f)
                        shape = RoundedCornerShape(18.dp * small); clip = small > 0f; shadowElevation = (10.dp * small).toPx()
                    } else Modifier))
                    .graphicsLayer {
                        val down = sheet.fsPull.coerceIn(0f, 1f)
                        val up = sheet.fsPull.coerceIn(-1f, 0f)
                        val k = (1f + 0.06f * sheet.pullUp) * (1f - 0.12f * down)
                        scaleX = k; scaleY = k
                        translationY = size.height * (0.35f * down + 0.06f * up)
                        transformOrigin = androidx.compose.ui.graphics.TransformOrigin(0.5f, 0f)
                    }
                    .background(Color.Black).then(if (television) Modifier else if (floatingRest) floatGestures else dragModifier)
            ) {
                Box(Modifier.fillMaxSize().padding(end = if (fullW < 560.dp) 0.dp else sideW.coerceIn(0.dp, fullW), bottom = if (fs && hinge != null) fullH - hinge else 0.dp)) {
                    Box(Modifier.fillMaxSize().background(Color.Black)) {
                    if (state.audioOnly || state.details == null && state.loading) {
                        com.streamtube.app.ui.components.Poster(current.thumbnail, Modifier.fillMaxSize())
                    }
                    if (!state.audioOnly) {
                        androidx.compose.runtime.key(manager.player) {
                            VideoSurface(
                                manager.player,
                                Modifier.fillMaxSize().onGloballyPositioned { coords ->
                                    val b = coords.boundsInWindow()
                                    onPipRectChanged(android.graphics.Rect(b.left.toInt(), b.top.toInt(), b.right.toInt(), b.bottom.toInt()))
                                },
                                zoom = zoom && fs,
                                captionScale = settings.captionScale, captionBackground = settings.captionBackground,
                                showCaptions = p > 0.5f && !translating,
                            )
                        }
                    }
                    }
                    if (translating && p > 0.6f) TranslatedCaptions(
                        manager, current.id, settings.captionScale * (if (fs) 1.25f else 1f), settings.captionBackground,
                        Modifier.align(Alignment.BottomCenter).padding(bottom = if (fs) 28.dp else 14.dp),
                    )
                    if (p < 0.05f && !floating) {
                        Box(Modifier.fillMaxSize().clickable { scope.launch { sheet.expand() } })
                    }
                    if (floating && p < 0.05f && !television) FloatingOverlay(manager, state.isPlaying, floatControls, onExpand = { floatControls = false; scope.launch { sheet.expand() } }) {
                        manager.stop(); onClosed()
                    }
                    if (p > 0.6f && !sheet.locked) run {
                        PlayerControls(
                            manager, state, fs,
                            onToggleFullscreen = { sheet.fullscreen = !sheet.fullscreen },
                            onCollapse = { scope.launch { sheet.collapse() } },
                            onOpenSettings = { showSettings = true },
                            onOpenChapters = { sheet.panel = WatchPanel.Chapters },
                            onPip = onPip.takeIf { !state.audioOnly },
                            panel = sheet.panel, onPanel = { sheet.panel = it }, onStop = { manager.stop(); onClosed() },
                            onTitleClick = { if (state.details != null) sheet.panel = if (sheet.panel == WatchPanel.Description) null else WatchPanel.Description },
                            onPinch = { zoom = it },
                            onLock = { sheet.panel = null; sheet.lockTouches = 0; sheet.locked = true },
                            onSwipeDrag = { v ->
                                val canExit = moreVideos || settings.swipeToDismissFullscreen
                                val canMore = !moreVideos && state.details?.related?.any { it is com.streamtube.app.data.model.VideoItem } == true
                                sheet.fsPull = when {
                                    v > 0f && canExit && !moreVideos -> v
                                    v < 0f && canMore -> v
                                    else -> 0f
                                }
                            },
                            onSwipeRelease = {
                                scope.launch { androidx.compose.animation.core.animate(sheet.fsPull, 0f, animationSpec = spring(stiffness = Spring.StiffnessMediumLow)) { v, _ -> sheet.fsPull = v } }
                            },
                            onSwipeUp = { if (state.details?.related?.any { it is com.streamtube.app.data.model.VideoItem } == true) moreVideos = true },
                            onSwipeDown = { if (moreVideos) moreVideos = false else if (settings.swipeToDismissFullscreen) sheet.fullscreen = false },
                            fullscreenActions = {
                                FullscreenActions(
                                    vm, state,
                                    onComments = {
                                        val target = if (state.details?.isLive == true) WatchPanel.LiveChat else WatchPanel.Comments
                                        sheet.panel = if (sheet.panel == target) null else target
                                    },
                                    commentsOpen = sheet.panel == WatchPanel.Comments || sheet.panel == WatchPanel.LiveChat,
                                    onSave = onSave,
                                    onMore = { moreVideos = true },
                                    atMs = { state.current?.let { manager.sharePositionMs(it) } },
                                )
                            },
                            // While the player shrinks or grows its controls keep their size and are scaled with the picture.
                            modifier = (if (fs || television || p >= 1f || split) Modifier else Modifier.wrapContentSize(Alignment.TopStart, unbounded = true).size(videoWExpanded, videoHExpanded))
                                .graphicsLayer {
                                    alpha = ((sheet.progress.value - 0.6f) / 0.4f).coerceIn(0f, 1f)
                                    if (!fs && !television && !split && sheet.progress.value < 1f) {
                                        val k = lerp(if (floating) floatW else miniW, videoWExpanded, sheet.progress.value) / videoWExpanded
                                        scaleX = k; scaleY = k
                                        transformOrigin = androidx.compose.ui.graphics.TransformOrigin(0f, 0f)
                                    }
                                },
                        )
                    }
                    val appActions = com.streamtube.app.ui.LocalActions.current
                    val cards by vm.endScreen.collectAsState()
                    if (p > 0.6f && cards.isNotEmpty() && !moreVideos) EndScreen(manager, cards, state.aspectRatio) { card -> card.open(manager, appActions) { sheet.fullscreen = false } }
                    if (p > 0.6f) UpNextOverlay(state, manager, fs)
                    androidx.compose.animation.AnimatedVisibility(
                        fs && moreVideos, Modifier.align(Alignment.BottomCenter),
                        enter = androidx.compose.animation.slideInVertically { it } + fadeIn(),
                        exit = androidx.compose.animation.slideOutVertically { it } + fadeOut(),
                    ) {
                        val related = state.details?.related.orEmpty().filterIsInstance<com.streamtube.app.data.model.VideoItem>().filter { !it.isShort }.distinctBy { it.id }
                        MoreVideosShelf(related, onPlay = { v -> moreVideos = false; manager.play(v) }, onClose = { moreVideos = false })
                    }
                }
                if (fs && sheet.locked) LockOverlay(sheet.lockTouches, { sheet.lockTouches++ }) { sheet.locked = false }
                // Fullscreen: chapters, comments and the rest open beside the video, as on YouTube.
                androidx.compose.animation.AnimatedVisibility(
                    fs && sheet.panel != null, Modifier.align(Alignment.CenterEnd),
                    enter = androidx.compose.animation.slideInHorizontally { it } + fadeIn(),
                    exit = androidx.compose.animation.slideOutHorizontally { it } + fadeOut(),
                ) {
                    var lastPanel by remember { mutableStateOf(sheet.panel) }
                    sheet.panel?.let { lastPanel = it }
                    val panelFocus = remember { androidx.compose.ui.focus.FocusRequester() }
                    if (television) LaunchedEffect(sheet.panel) { if (sheet.panel != null) repeat(12) { delay(120); if (runCatching { panelFocus.requestFocus() }.getOrDefault(false)) return@LaunchedEffect } }
                    Box(
                        Modifier.fillMaxHeight().width(panelW)
                            .then(if (television) Modifier.focusRequester(panelFocus).focusProperties { onExit = { if (sheet.panel != null) cancelFocusChange() } }.focusGroup().padding(end = edgeX, top = edgeY + 8.dp, bottom = edgeY) else Modifier)
                            .background(MaterialTheme.colorScheme.background)
                            .windowInsetsPadding(WindowInsets.navigationBars.only(androidx.compose.foundation.layout.WindowInsetsSides.End))
                    ) {
                        if (television && lastPanel == WatchPanel.Description) TvDetails(manager, state, vm, onSave, onDownload)
                        else lastPanel?.let { PanelContent(it, manager, state, vm, onLink, closable = true) { sheet.panel = null } }
                    }
                }
                if (stats && p > 0.6f) StatsOverlay(manager, Modifier.align(Alignment.TopStart).padding(start = 12.dp, top = 48.dp))
            }

            // The pull tab left at the edge while the floating player is tucked away.
            if (floating && sheet.tucked != 0 && p <= 0.001f) {
                val tabW = 22.dp
                val right = sheet.tucked > 0
                Box(
                    Modifier.offset { androidx.compose.ui.unit.IntOffset((if (right) fullW - tabW else 0.dp).roundToPx(), (floatYAt() + floatH / 2 - 36.dp).roundToPx()) }
                        .size(tabW, 72.dp)
                        .shadow(6.dp, RoundedCornerShape(topStart = if (right) 12.dp else 0.dp, bottomStart = if (right) 12.dp else 0.dp, topEnd = if (right) 0.dp else 12.dp, bottomEnd = if (right) 0.dp else 12.dp))
                        .background(MaterialTheme.colorScheme.surfaceContainerHighest)
                        .clickable { untuck() }
                        .pointerInput(Unit) { detectHorizontalDragGestures { _, dx -> if ((right && dx < -6f) || (!right && dx > 6f)) untuck() } },
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        if (right) Icons.AutoMirrored.Filled.KeyboardArrowLeft else Icons.AutoMirrored.Filled.KeyboardArrowRight,
                        "Show the mini player", tint = MaterialTheme.colorScheme.onSurface,
                    )
                }
            }

            // Mini player row.
            if (!floating && (p < 0.25f || isDragging)) {
                val branding = rememberBranding(current)
                val progress = manager.progress.collectAsState()
                val line = MaterialTheme.colorScheme.primary
                Box(Modifier.fillMaxWidth().height(miniH).graphicsLayer { alpha = (1f - at.value * 4f).coerceIn(0f, 1f) }) {
                    Row(
                        Modifier.fillMaxSize().padding(start = miniW).then(dragModifier).clickable(enabled = p < 0.1f) { scope.launch { sheet.expand() } },
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
                            Text(branding.title ?: current.title, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(current.channelName, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
                        }
                        IconButton(onClick = { manager.togglePlay() }) {
                            androidx.compose.animation.AnimatedContent(
                                state.isPlaying,
                                transitionSpec = { (androidx.compose.animation.scaleIn(initialScale = 0.6f) + androidx.compose.animation.fadeIn()) togetherWith (androidx.compose.animation.scaleOut(targetScale = 0.6f) + androidx.compose.animation.fadeOut()) },
                                label = "miniPlay",
                            ) { playing -> Icon(if (playing) Icons.Filled.Pause else Icons.Filled.PlayArrow, if (playing) "Pause" else "Play") }
                        }
                        IconButton(onClick = { manager.stop(); onClosed() }) { Icon(Icons.Filled.Close, "Close") }
                    }
                    // Only drawn again as the time moves, not laid out.
                    Box(Modifier.align(Alignment.BottomStart).fillMaxWidth().height(2.dp).drawBehind {
                        val now = progress.value
                        if (now.durationMs > 0) drawRect(line, size = androidx.compose.ui.geometry.Size(size.width * (now.positionMs.toFloat() / now.durationMs).coerceIn(0f, 1f), size.height))
                    })
                }
            }
        }
    }

    if (showSettings) {
        PlayerSettingsSheet(manager, state, zoom, { zoom = it }, stats, { stats = it }) { showSettings = false }
    }
}

/** Where the floating player may go, as the screen is now. */
private data class FloatRoom(val fullW: androidx.compose.ui.unit.Dp, val fullWPx: Float, val marginPx: Float, val minYPx: Float, val maxYPx: Float, val floatHPx: Float)

@Composable
private fun PanelContent(
    panel: WatchPanel,
    manager: PlayerManager,
    state: com.streamtube.app.player.PlayerState,
    vm: WatchViewModel,
    onLink: (String) -> Unit,
    closable: Boolean,
    onClose: () -> Unit,
) {
    val votes by vm.votes.collectAsState()
    val close = if (closable) onClose else ({})
    val d = state.details
    when (panel) {
        WatchPanel.Description -> if (d != null) DescriptionPanel(d, votes?.likes ?: -1, onLink, close)
        WatchPanel.Comments -> CommentsPanel(vm, manager, onLink, close)
        WatchPanel.Chapters -> if (d != null) ChaptersPanel(manager, d, close)
        WatchPanel.Queue -> QueuePanel(manager, state, close)
        WatchPanel.LiveChat -> LiveChatPanel(vm, close)
        WatchPanel.Lyrics -> if (d != null) LyricsPanel(manager, d, close)
        WatchPanel.Transcript -> if (d != null) TranscriptPanel(manager, d, close)
    }
}

/** Reads the time for the cards at the end, so that nothing around them has to. */
@Composable
private fun EndScreen(manager: PlayerManager, cards: List<EndScreenElement>, aspect: Float, onOpen: (EndScreenElement) -> Unit) {
    val now by manager.progress.collectAsState()
    EndScreenOverlay(cards, now.positionMs, aspect, onOpen = onOpen)
}

/** The colour of the picture, spilling softly onto the page under it. */
@Composable
private fun AmbientGlow(thumbnail: String?) {
    // Never read back the playing TextureView. A single tiny poster sample avoids
    // synchronising the UI thread with the decoder on each playback transition.
    val context = androidx.compose.ui.platform.LocalContext.current.applicationContext
    var color by remember(thumbnail) { mutableStateOf(Color.Transparent) }
    LaunchedEffect(thumbnail) {
        if (thumbnail.isNullOrBlank()) return@LaunchedEffect
        delay(350)
        val request = coil3.request.ImageRequest.Builder(context)
            .data(thumbnail).allowHardware(false).size(32).build()
        val result = coil3.SingletonImageLoader.get(context).execute(request)
        if (result is coil3.request.SuccessResult) {
            color = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) {
                com.streamtube.app.ui.components.mainColor(result.image.toBitmap())?.copy(alpha = 0.32f)
                    ?: Color.Transparent
            }
        }
    }
    val shown by androidx.compose.animation.animateColorAsState(color, androidx.compose.animation.core.tween(700), label = "ambient")
    Box(Modifier.fillMaxWidth().height(220.dp).drawBehind { drawRect(androidx.compose.ui.graphics.Brush.verticalGradient(listOf(shown, Color.Transparent))) })
}

/** While the device stands half folded on a table, how far down the window its hinge is, in px. */
@Composable
private fun rememberTabletopHinge(): Int? {
    val context = androidx.compose.ui.platform.LocalContext.current
    val hinge by produceState<Int?>(null, context) {
        val activity = context as? android.app.Activity ?: return@produceState
        runCatching {
            androidx.window.layout.WindowInfoTracker.getOrCreate(activity).windowLayoutInfo(activity).collect { info ->
                value = info.displayFeatures.filterIsInstance<androidx.window.layout.FoldingFeature>().firstOrNull {
                    it.state == androidx.window.layout.FoldingFeature.State.HALF_OPENED && it.orientation == androidx.window.layout.FoldingFeature.Orientation.HORIZONTAL
                }?.bounds?.top
            }
        }.onFailure { if (it is kotlinx.coroutines.CancellationException) throw it }
    }
    return hinge
}

/** Live playback statistics, like the desktop app's Stats for nerds. */
@Composable
private fun StatsOverlay(manager: PlayerManager, modifier: Modifier) {
    val text by produceState("") {
        while (true) {
            val p = manager.player
            val v = p.videoFormat
            val a = p.audioFormat
            val dropped = p.videoDecoderCounters?.droppedBufferCount ?: 0
            val shown = p.videoDecoderCounters?.renderedOutputBufferCount ?: 0
            value = buildString {
                appendLine("Video: ${v?.let { "${it.width}x${it.height}@${it.frameRate.takeIf { f -> f > 0 }?.toInt() ?: "?"} ${it.codecs ?: it.sampleMimeType}" } ?: "none"}")
                appendLine("Audio: ${a?.let { "${it.codecs ?: it.sampleMimeType} ${it.sampleRate} Hz ${it.channelCount}ch" } ?: "none"}")
                appendLine("Bitrate: ${((v?.bitrate ?: 0) + (a?.bitrate ?: 0)).takeIf { it > 0 }?.let { "${it / 1000} kbps" } ?: "?"}")
                appendLine("Buffer health: ${"%.1f".format(p.totalBufferedDuration / 1000f)} s")
                appendLine("Frames: $dropped dropped of $shown")
                append("Speed: ${p.playbackParameters.speed}x  Volume: ${(p.volume * 100).toInt()}%")
                if (p.duration != C.TIME_UNSET) append("\nDuration: ${p.duration / 1000}s")
            }
            delay(500)
        }
    }
    Text(
        text, color = Color.White, fontSize = 11.sp, lineHeight = 14.sp, fontFamily = FontFamily.Monospace,
        modifier = modifier.clip(RoundedCornerShape(6.dp)).background(Color.Black.copy(alpha = 0.7f)).padding(8.dp),
    )
}

/** Over the floating mini player: expand, play / pause and close, then a thin progress line. */
@Composable
private fun FloatingOverlay(manager: PlayerManager, playing: Boolean, controls: Boolean, onExpand: () -> Unit, onClose: () -> Unit) {
    val progress by manager.progress.collectAsState()
    Box(Modifier.fillMaxSize()) {
        androidx.compose.animation.AnimatedVisibility(controls, enter = fadeIn(), exit = fadeOut(), modifier = Modifier.fillMaxSize()) {
            Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.4f))) {
                IconButton(onClick = onExpand, modifier = Modifier.align(Alignment.TopStart).size(36.dp)) {
                    Icon(Icons.Filled.OpenInFull, "Expand", tint = Color.White, modifier = Modifier.size(18.dp))
                }
                IconButton(onClick = onClose, modifier = Modifier.align(Alignment.TopEnd).size(36.dp)) {
                    Icon(Icons.Filled.Close, "Close", tint = Color.White, modifier = Modifier.size(20.dp))
                }
                IconButton(onClick = { manager.togglePlay() }, modifier = Modifier.align(Alignment.Center).size(44.dp)) {
                    Icon(if (playing) Icons.Filled.Pause else Icons.Filled.PlayArrow, if (playing) "Pause" else "Play", tint = Color.White, modifier = Modifier.size(32.dp))
                }
            }
        }
        val frac = if (progress.durationMs > 0) progress.positionMs.toFloat() / progress.durationMs else 0f
        Box(Modifier.align(Alignment.BottomStart).fillMaxWidth(frac.coerceIn(0f, 1f)).height(3.dp).background(MaterialTheme.colorScheme.primary))
    }
}
