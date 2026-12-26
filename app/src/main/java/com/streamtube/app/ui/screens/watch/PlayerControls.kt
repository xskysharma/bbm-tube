package com.streamtube.app.ui.screens.watch

import android.app.Activity
import android.content.Context
import android.media.AudioManager
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.displayCutoutPadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.BrightnessMedium
import androidx.compose.material.icons.filled.ClosedCaption
import androidx.compose.material.icons.filled.FastForward
import androidx.compose.material.icons.filled.Fullscreen
import androidx.compose.material.icons.filled.FullscreenExit
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Replay
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.SkipPrevious
import androidx.compose.material.icons.outlined.ClosedCaptionOff
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.ChevronLeft
import androidx.compose.material.icons.outlined.PhotoCamera
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.LockOpen
import androidx.compose.material.icons.rounded.Link
import androidx.compose.material.icons.rounded.AllInclusive
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.PictureInPictureAlt
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.Replay
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Fullscreen
import androidx.compose.material.icons.rounded.FullscreenExit
import androidx.compose.material.icons.rounded.KeyboardDoubleArrowRight
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import com.streamtube.app.ui.components.pressScale
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.material.icons.rounded.Headphones
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.streamtube.app.player.PlayerManager
import com.streamtube.app.player.PlayerState
import com.streamtube.app.ui.FocusSurface
import com.streamtube.app.ui.LocalSettings
import com.streamtube.app.util.Format
import com.streamtube.app.util.speed
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

private enum class SeekSide { Back, Forward }

/**
 * Everything drawn over the video: the controls shade, double-tap seeking, hold for 2x,
 * fullscreen swipe controls, the seek bar with previews, and SponsorBlock's skip button.
 */
@Composable
fun PlayerControls(
    manager: PlayerManager,
    state: PlayerState,
    fullscreen: Boolean,
    onToggleFullscreen: () -> Unit,
    onCollapse: () -> Unit,
    onOpenSettings: () -> Unit,
    onOpenChapters: () -> Unit,
    modifier: Modifier = Modifier,
    /** Like, dislike, comments, save and share, under the seek bar in fullscreen (as on YouTube). */
    fullscreenActions: (@Composable () -> Unit)? = null,
    /** Fullscreen: swiping up on the video shows More videos. */
    onSwipeUp: () -> Unit = {},
    /** Fullscreen: swiping down closes More videos, else leaves fullscreen (when that setting is on). */
    onSwipeDown: () -> Unit = {},
    /** Fullscreen: a vertical swipe in progress, as a share of the height (down > 0). */
    onSwipeDrag: (Float) -> Unit = {},
    /** Fullscreen: the swipe ended, whatever it did. */
    onSwipeRelease: () -> Unit = {},
    /** Fullscreen: tapping the title opens the description beside the video, as on YouTube. */
    onTitleClick: () -> Unit = {},
    /** Fullscreen: ignores touches until unlocked. */
    onLock: () -> Unit = {},
    /** Fullscreen: pinching out fills the screen, pinching in shows the whole picture. */
    onPinch: (Boolean) -> Unit = {},
    /** Opens the small window that stays over other apps; null where the device has none. */
    onPip: (() -> Unit)? = null,
    /** Android TV: the panel beside the picture, and what its Stop button does. */
    panel: WatchPanel? = null,
    onPanel: (WatchPanel?) -> Unit = {},
    onStop: () -> Unit = {},
) {
    if (com.streamtube.app.ui.LocalTelevision.current) {
        if (fullscreen) androidx.compose.runtime.CompositionLocalProvider(com.streamtube.app.ui.screens.tv.LocalOverVideo provides true) {
            TelevisionPlayer(manager, state, onOpenSettings, onCollapse, modifier, panel, onPanel, onPip, onStop)
        }
        return
    }
    val appActions = com.streamtube.app.ui.LocalActions.current
    val container = com.streamtube.app.ui.LocalContainer.current
    val uiScope = rememberCoroutineScope()
    val settings = LocalSettings.current
    val progress by manager.progress.collectAsState()
    val context = LocalContext.current
    val hostActivity = androidx.activity.compose.LocalActivity.current as? com.streamtube.app.MainActivity
    var visible by remember { mutableStateOf(true) }
    var interaction by remember { mutableIntStateOf(0) }
    var scrubMs by remember { mutableStateOf<Long?>(null) }
    var seekSide by remember { mutableStateOf<SeekSide?>(null) }
    var seekAmount by remember { mutableIntStateOf(0) }
    var seekTick by remember { mutableIntStateOf(0) }
    var holding by remember { mutableStateOf(false) }
    val latestHaptics = androidx.compose.ui.platform.LocalHapticFeedback.current
    var swipe by remember { mutableStateOf<Pair<ImageVector, Float>?>(null) }
    // Zero turns off side gestures only. Keep the transport buttons usable.
    val step = settings.doubleTapSeekSec.takeIf { it > 0 } ?: 10

    // Auto-hide while playing.
    LaunchedEffect(visible, interaction, state.isPlaying, scrubMs) {
        if (visible && state.isPlaying && scrubMs == null) {
            delay(settings.controlsTimeoutSec * 1000L)
            visible = false
        }
    }
    LaunchedEffect(seekTick) {
        if (seekSide != null) {
            delay(800)
            seekSide = null
            seekAmount = 0
        }
    }
    val latestState by rememberUpdatedState(state)
    val latestSettings by rememberUpdatedState(settings)
    val tapScope = rememberCoroutineScope()
    val latestPinch by rememberUpdatedState(onPinch)
    val latestSwipeUp by rememberUpdatedState(onSwipeUp)
    val latestSwipeDown by rememberUpdatedState(onSwipeDown)
    val latestSwipeDrag by rememberUpdatedState(onSwipeDrag)
    val latestSwipeRelease by rememberUpdatedState(onSwipeRelease)

    BoxWithConstraints(modifier.fillMaxSize()) {
        // Gesture layer.
        Box(
            Modifier.fillMaxSize()
                // For a screen reader, which taps for you.
                .semantics { onClick(if (visible) "Hide the controls" else "Show the controls") { visible = !visible; interaction++; true } }
                .pointerInput(Unit) {
                    // YouTube's taps: one tap shows or hides the controls; a double tap on the left or
                    // right seeks; while that seek is showing, each further tap on the same side seeks
                    // again at once. Sides come from the player's size now, never a stale one.
                    var lastUpAt = 0L
                    var lastUpPos = Offset.Zero
                    var pendingTap: kotlinx.coroutines.Job? = null
                    val slop = 48.dp.toPx()
                    awaitEachGesture {
                        val down = awaitFirstDown(requireUnconsumed = false)
                        val up = withTimeoutOrNull(viewConfiguration.longPressTimeoutMillis) { waitForUpOrCancellation() }
                        if (up == null) {
                            // Held (or dragged away): hold for 2x while it stays down.
                            val s = latestSettings
                            val pressed = currentEvent.changes.any { it.pressed }
                            if (pressed && s.holdForSpeed && latestState.isPlaying && latestState.current?.isLive != true &&
                                currentEvent.changes.none { it.isConsumed }) {
                                pendingTap?.cancel()
                                latestHaptics.performHapticFeedback(androidx.compose.ui.hapticfeedback.HapticFeedbackType.LongPress)
                                holding = true
                                val before = manager.player.playbackParameters.speed
                                manager.player.setPlaybackSpeed(s.holdSpeed)
                                visible = false
                                // Also when the player goes small under the finger.
                                try { waitForUpOrCancellation() } finally {
                                    holding = false
                                    manager.player.setPlaybackSpeed(before)
                                }
                            }
                            return@awaitEachGesture
                        }
                        val w = size.width.toFloat()
                        val x = up.position.x
                        val side = when {
                            x < w * 0.4f -> SeekSide.Back
                            x > w * 0.6f -> SeekSide.Forward
                            else -> null
                        }
                        val gestureSeconds = latestSettings.doubleTapSeekSec
                        val stepMs = gestureSeconds * 1000L
                        val now = up.uptimeMillis
                        val quick = now - lastUpAt < viewConfiguration.doubleTapTimeoutMillis + 100 && (up.position - lastUpPos).getDistance() < slop * 3
                        val active = seekSide
                        when {
                            gestureSeconds > 0 && active != null && side == active -> {
                                pendingTap?.cancel()
                                manager.seekBy(if (side == SeekSide.Back) -stepMs else stepMs)
                                seekAmount += gestureSeconds; seekTick++
                            }
                            quick && pendingTap?.isActive == true -> {
                                pendingTap?.cancel()
                                if (side == null) {
                                    manager.togglePlay(); visible = true; interaction++
                                } else if (gestureSeconds > 0) {
                                    manager.seekBy(if (side == SeekSide.Back) -stepMs else stepMs)
                                    seekSide = side; seekAmount = gestureSeconds; seekTick++
                                    visible = false
                                }
                            }
                            else -> {
                                seekSide = null
                                pendingTap = tapScope.launch {
                                    delay(viewConfiguration.doubleTapTimeoutMillis)
                                    visible = !visible; interaction++
                                }
                            }
                        }
                        lastUpAt = now
                        lastUpPos = up.position
                    }
                }
                .then(
                    if (fullscreen) Modifier.pointerInput(settings.swipeBrightness, settings.swipeVolume, settings.swipeToDismissFullscreen) {
                        var mode = 0 // 1 brightness, 2 volume, 3 dismiss / more videos
                        var startY = 0f
                        var value = 0f
                        val audio = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
                        val maxVol = audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC).toFloat()
                        detectVerticalDragGestures(
                            onDragStart = { o ->
                                val w = size.width.toFloat()
                                val h = size.height.toFloat()
                                startY = o.y
                                mode = when {
                                    o.y > h * 0.72f -> 3
                                    o.x < w * 0.28f && settings.swipeBrightness -> 1
                                    o.x > w * 0.72f && settings.swipeVolume -> 2
                                    else -> 3
                                }
                                value = when (mode) {
                                    1 -> currentBrightness(context)
                                    2 -> audio.getStreamVolume(AudioManager.STREAM_MUSIC) / maxVol
                                    else -> 0f
                                }
                            },
                            onDragEnd = {
                                if (mode == 3) {
                                    if (value < -0.06f) latestSwipeUp()
                                    else if (value > 0.10f) latestSwipeDown()
                                    latestSwipeRelease()
                                }
                                swipe = null; mode = 0
                            },
                            onDragCancel = { if (mode == 3) latestSwipeRelease(); swipe = null; mode = 0 },
                            onVerticalDrag = { change, dy ->
                                change.consume()
                                val h = size.height.toFloat().coerceAtLeast(1f)
                                when (mode) {
                                    1 -> {
                                        value = (value - dy / (h * 0.8f)).coerceIn(0.01f, 1f)
                                        setBrightness(context, value)
                                        swipe = Icons.Filled.BrightnessMedium to value
                                    }
                                    2 -> {
                                        value = (value - dy / (h * 0.8f)).coerceIn(0f, 1f)
                                        audio.setStreamVolume(AudioManager.STREAM_MUSIC, (value * maxVol).roundToInt(), 0)
                                        swipe = Icons.AutoMirrored.Filled.VolumeUp to value
                                    }
                                    3 -> { value += dy / h; latestSwipeDrag(value) }
                                }
                            },
                        )
                    } else Modifier
                )
                .then(
                    if (fullscreen) Modifier.pointerInput(Unit) {
                        awaitEachGesture {
                            awaitFirstDown(requireUnconsumed = false)
                            var scale = 1f
                            var told = false
                            do {
                                val event = awaitPointerEvent()
                                if (event.changes.count { it.pressed } >= 2) {
                                    scale *= event.calculateZoom()
                                    event.changes.forEach { it.consume() }
                                    if (!told && (scale > 1.12f || scale < 0.9f)) { told = true; latestPinch(scale > 1f) }
                                }
                            } while (event.changes.any { it.pressed })
                        }
                    } else Modifier
                )
        )

        // Double-tap seek feedback.
        AnimatedVisibility(seekSide == SeekSide.Back, Modifier.align(Alignment.CenterStart).fillMaxHeight().width(maxWidth * 0.4f), enter = fadeIn(), exit = fadeOut()) {
            SeekRipple(seekAmount, forward = false)
        }
        AnimatedVisibility(seekSide == SeekSide.Forward, Modifier.align(Alignment.CenterEnd).fillMaxHeight().width(maxWidth * 0.4f), enter = fadeIn(), exit = fadeOut()) {
            SeekRipple(seekAmount, forward = true)
        }

        // Seeking ahead: offer the part most people came for, when it is still to come.
        val length by remember { androidx.compose.runtime.derivedStateOf { progress.durationMs } }
        val peakMs = remember(state.heatmap, length) { com.streamtube.app.data.innertube.Heatmap.peak(state.heatmap)?.let { (it * length).toLong() } }
        var offerJump by remember { mutableStateOf(false) }
        LaunchedEffect(seekTick) {
            if (seekSide == SeekSide.Forward) { offerJump = true; delay(3500); offerJump = false }
        }
        AnimatedVisibility(
            offerJump && peakMs != null && peakMs > progress.positionMs + 15_000,
            Modifier.align(Alignment.BottomCenter).padding(bottom = if (fullscreen) 86.dp else 52.dp), enter = fadeIn(), exit = fadeOut(),
        ) {
            FocusSurface(onClick = { peakMs?.let { manager.seekTo((it - 2000).coerceAtLeast(0)) }; offerJump = false }, shape = RoundedCornerShape(18.dp), color = Color.White, contentColor = Color.Black) {
                Text("Jump to the most replayed part", fontSize = 13.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp))
            }
        }

        // What is being tried while a stubborn video loads.
        state.note?.let { note -> Box(Modifier.align(Alignment.BottomCenter).padding(bottom = 40.dp)) { Pill { Text(note, color = Color.White, fontSize = 13.sp) } } }

        // The picture stands still and the controls are away: say so, or the app seems to hang.
        val waits = (state.buffering || state.loading) && state.error == null
        var showWait by remember { mutableStateOf(false) }
        LaunchedEffect(waits) { if (waits) { delay(400); showWait = true } else showWait = false }
        AnimatedVisibility(showWait && !visible && scrubMs == null, Modifier.align(Alignment.Center), enter = fadeIn(), exit = fadeOut()) {
            CircularProgressIndicator(color = Color.White, strokeWidth = 3.dp, strokeCap = androidx.compose.ui.graphics.StrokeCap.Round, modifier = Modifier.size(34.dp))
        }

        // Hold-for-speed pill.
        AnimatedVisibility(holding, Modifier.align(Alignment.TopCenter).padding(top = 14.dp), enter = fadeIn() + scaleIn(initialScale = 0.9f), exit = fadeOut()) {
            Pill { Text(Format.speed(settings.holdSpeed), color = Color.White, fontWeight = FontWeight.SemiBold, fontSize = 14.sp); Icon(Icons.Filled.FastForward, null, tint = Color.White, modifier = Modifier.size(18.dp)) }
        }

        // Brightness on the left, volume on the right, each beside the finger that sets it.
        swipe?.let { (icon, v) ->
            val left = icon == Icons.Filled.BrightnessMedium
            LevelCapsule(icon, v, Modifier.align(if (left) Alignment.CenterStart else Alignment.CenterEnd).padding(horizontal = 28.dp))
        }

        // Main controls.
        // The time moves five times a second. Only what shows it reads it; the rest reads what seldom changes.
        val liveNow by remember { androidx.compose.runtime.derivedStateOf { progress.live } }
        val live = state.current?.isLive == true || liveNow
        val canRewind by remember { androidx.compose.runtime.derivedStateOf { progress.canRewindLive } }
        val atEdgeNow by remember { androidx.compose.runtime.derivedStateOf { progress.atLiveEdge } }
        val started by remember { androidx.compose.runtime.derivedStateOf { !progress.live && progress.positionMs > 3000 } }
        val railEnd = { progress.railEndMs }
        val railPosition = { if (live && progress.atLiveEdge) progress.railEndMs else progress.positionMs }
        LaunchedEffect(live, canRewind) { if (live && !canRewind) scrubMs = null }
        val canSeek = !live || canRewind
        var showTotal by remember { mutableStateOf(false) }
        // On a big player the controls grow a little, so that they are as easy to see and hit as on a phone.
        val base = androidx.compose.ui.platform.LocalDensity.current
        val grow = (maxWidth / 740.dp).coerceIn(1f, 1.15f)
        androidx.compose.runtime.CompositionLocalProvider(androidx.compose.ui.platform.LocalDensity provides androidx.compose.ui.unit.Density(base.density * grow, base.fontScale)) {
        AnimatedVisibility(
            visible = visible || scrubMs != null,
            enter = fadeIn(tween(180)),
            exit = fadeOut(tween(180)),
            modifier = Modifier.fillMaxSize(),
        ) {
            val fsPad = if (fullscreen) Modifier.displayCutoutPadding().navigationBarsPadding() else Modifier
            val controlWidth = this@BoxWithConstraints.maxWidth
            val roomy = controlWidth >= 330.dp && this@BoxWithConstraints.maxHeight >= 184.dp
            // An upright phone's player has no room for a second row over the time line: what belongs there goes up beside the arrow.
            val low = this@BoxWithConstraints.maxHeight < 300.dp
            val chapters = state.details?.chapters.orEmpty()
            val inChapter by remember(chapters) { androidx.compose.runtime.derivedStateOf { chapters.lastOrNull { it.startSec * 1000 <= progress.positionMs } } }
            val chapter = inChapter.takeIf { !settings.hideChapters && scrubMs == null }
            val behind = live && !atEdgeNow && canRewind
            val glide = androidx.compose.animation.core.spring<IntOffset>(dampingRatio = 0.82f, stiffness = 500f)
            Box(Modifier.fillMaxSize()) {
// Dark only behind the writing at the edges: the picture itself stays as it is.
                val edge = if (fullscreen) 0.42f else 0.26f
                Box(Modifier.fillMaxSize().background(androidx.compose.ui.graphics.Brush.verticalGradient(0f to Color.Black.copy(alpha = edge), 0.26f to Color.Transparent, 0.72f to Color.Transparent, 1f to Color.Black.copy(alpha = edge))))
                // Top row: back, the title in fullscreen, and one capsule with autoplay, captions and settings.
                Row(
                    fsPad.fillMaxWidth().align(Alignment.TopStart).padding(horizontal = if (fullscreen) 10.dp else 4.dp, vertical = if (fullscreen) 8.dp else 0.dp)
                        .animateEnterExit(androidx.compose.animation.slideInVertically(glide) { -it }, androidx.compose.animation.slideOutVertically(glide) { -it }),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    GlassButton(Icons.Rounded.KeyboardArrowDown, "Minimize", 44.dp, bead = 32.dp) { if (fullscreen) onToggleFullscreen() else onCollapse() }
                    if (onPip != null) {
                        GlassButton(Icons.Rounded.PictureInPictureAlt, "Picture-in-picture", 48.dp, bead = 38.dp, onClick = onPip)
                    }
                    if (fullscreen && settings.showTitleInPlayer) {
                        Column(Modifier.weight(1f).padding(horizontal = 8.dp).clip(RoundedCornerShape(12.dp)).clickable { interaction++; onTitleClick() }.padding(horizontal = 6.dp, vertical = 2.dp)) {
                            Text(state.current?.title.orEmpty(), color = Color.White, style = MaterialTheme.typography.titleMedium.copy(shadow = androidx.compose.ui.graphics.Shadow(Color.Black.copy(alpha = 0.6f), blurRadius = 10f)), maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(state.current?.channelName.orEmpty(), color = Color.White.copy(alpha = 0.86f), style = MaterialTheme.typography.bodySmall.copy(shadow = androidx.compose.ui.graphics.Shadow(Color.Black.copy(alpha = 0.6f), blurRadius = 8f)), maxLines = 1)
                        }
                    } else Box(Modifier.weight(1f).padding(horizontal = 8.dp)) {
                        if (low && behind) CatchUpChip(state.catchingUp, { progress.catchUpMs }) { interaction++; manager.catchUp(!state.catchingUp) }
                        else if (low && chapter != null && controlWidth >= 330.dp) ChapterChip(chapter.title) { onOpenChapters() }
                    }
                    GlassStrip {
                        if (!live && controlWidth >= 300.dp) GlassButton(Icons.Rounded.Link, "Copy a link to this moment", if (fullscreen) 42.dp else 38.dp, glass = false, bead = 34.dp) {
                            interaction++
                            state.current?.let { appActions.copyMoment(it, manager.sharePositionMs(it)) }
                        }
                        if (!live && controlWidth >= 480.dp) GlassButton(
                            Icons.Rounded.AllInclusive, "Autoplay", if (fullscreen) 42.dp else 38.dp, glass = false, bead = 34.dp,
                            tint = Color.White.copy(alpha = if (settings.autoplayNext) 1f else 0.4f),
                        ) {
                            interaction++
                            val on = !settings.autoplayNext
                            uiScope.launch { container.settings.set(com.streamtube.app.data.prefs.K.autoplayNext, on) }
                            appActions.toast(if (on) "Autoplay is on" else "Autoplay is off")
                        }
                        if (controlWidth >= 270.dp) GlassButton(
                            if (state.selectedCaption != null) Icons.Filled.ClosedCaption else Icons.Outlined.ClosedCaptionOff, "Captions", if (fullscreen) 42.dp else 38.dp, glass = false, bead = 34.dp,
                            tint = Color.White.copy(alpha = if (state.captions.isEmpty()) 0.4f else 1f),
                        ) {
                            interaction++
                            when {
                                state.captions.isEmpty() -> appActions.toast("Captions aren't available for this video")
                                state.selectedCaption != null -> manager.selectCaption(null)
                                else -> manager.selectCaption(state.captions.firstOrNull { it.language?.startsWith(java.util.Locale.getDefault().language) == true }?.id ?: state.captions.first().id)
                            }
                        }
                        if (hostActivity != null && controlWidth >= 218.dp) {
                            GlassButton(Icons.Rounded.Headphones, "Listen in background", if (fullscreen) 42.dp else 38.dp, glass = false, bead = 34.dp) {
                                hostActivity.listenInBackground()
                            }
                        }
                        GlassButton(Icons.Rounded.Tune, "Settings", if (fullscreen) 42.dp else 38.dp, glass = false, bead = 34.dp) { interaction++; onOpenSettings() }
                    }
                }

                // Five beads that stand apart, so that the picture shows between them as well.
                val large = fullscreen && controlWidth >= 480.dp && roomy
                val showSkip = (!live || (roomy && controlWidth >= 460.dp)) && controlWidth >= 254.dp
                val showSeek = roomy || (live && canSeek && controlWidth >= 215.dp)
                val gap = if (large) 22.dp else if (controlWidth >= 350.dp) 12.dp else 2.dp
                Row(
                    Modifier.align(Alignment.Center).animateEnterExit(scaleIn(tween(155), initialScale = 0.94f), scaleOut(tween(120), targetScale = 0.97f)),
                    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(gap),
                ) {
                    if (showSkip) GlassButton(Icons.Rounded.SkipPrevious, "Previous", 48.dp, bead = if (large) 36.dp else 32.dp, enabled = state.hasPrevious || started) { manager.previous(); interaction++ }
                    if (showSeek) GlassButton(seekIcon(step, forward = false), "Back $step seconds", 48.dp, bead = if (large) 40.dp else 36.dp, enabled = canSeek) { manager.seekBy(-step * 1000L); interaction++ }
                    val main = if (large) 54.dp else 46.dp
                    Box(Modifier.size(if (large) 56.dp else 48.dp), contentAlignment = Alignment.Center) {
                        if (state.buffering || state.loading) {
                            CircularProgressIndicator(color = Color.White, strokeWidth = 3.dp, strokeCap = androidx.compose.ui.graphics.StrokeCap.Round, modifier = Modifier.size(30.dp))
                        } else {
                            val playSource = remember { androidx.compose.foundation.interaction.MutableInteractionSource() }
                            Box(
                                Modifier.size(main).pressScale(playSource, 0.90f).videoGlass(CircleShape)
                                    .clickable(interactionSource = playSource, indication = androidx.compose.material3.ripple(color = Color.White), role = androidx.compose.ui.semantics.Role.Button) { manager.togglePlay(); interaction++ },
                                contentAlignment = Alignment.Center,
                            ) {
                                AnimatedContent(
                                    targetState = when { state.ended -> 2; state.isPlaying -> 1; else -> 0 },
                                    transitionSpec = { (scaleIn(initialScale = 0.7f) + fadeIn()) togetherWith (scaleOut(targetScale = 0.8f) + fadeOut()) },
                                    label = "playIcon",
                                ) { s ->
                                    Icon(
                                        when (s) { 2 -> Icons.Rounded.Replay; 1 -> Icons.Rounded.Pause; else -> Icons.Rounded.PlayArrow },
                                        if (s == 1) "Pause" else "Play", Modifier.size(if (large) 34.dp else 29.dp), tint = Color.White,
                                    )
                                }
                            }
                        }
                    }
                    if (showSeek) GlassButton(seekIcon(step, forward = true), "Forward $step seconds", 48.dp, bead = if (large) 40.dp else 36.dp, enabled = canSeek) { manager.seekBy(step * 1000L); interaction++ }
                    if (showSkip) GlassButton(Icons.Rounded.SkipNext, "Next", 48.dp, bead = if (large) 36.dp else 32.dp, enabled = state.hasNext) { manager.next(); interaction++ }
                }

                // The foot: the line and its times in one slim pane, and under it in fullscreen one row of icons.
                val dim = androidx.compose.ui.graphics.Shadow(Color.Black.copy(alpha = 0.6f), blurRadius = 8f)
                val clock = androidx.compose.ui.text.TextStyle(fontSize = 12.sp, fontWeight = FontWeight.SemiBold, fontFeatureSettings = "tnum", shadow = dim)
                val length: @Composable () -> Unit = {
                    if (!live) Text(
                        if (showTotal) Format.position(progress.durationMs) else "-" + Format.position((progress.durationMs - (scrubMs ?: progress.positionMs)).coerceAtLeast(0)),
                        color = Color.White.copy(alpha = 0.78f), style = clock, maxLines = 1,
                        modifier = Modifier.clip(RoundedCornerShape(8.dp)).clickable(onClickLabel = "Change between time left and length") { showTotal = !showTotal; interaction++ }.padding(horizontal = 4.dp, vertical = 8.dp),
                    )
                }
                val passed: @Composable () -> Unit = {
                    if (live) LiveBadge(scrubMs?.let { (railEnd() - it).coerceAtLeast(0) } ?: progress.behindMs, atEdge = !canSeek || (scrubMs == null && progress.atLiveEdge)) { interaction++; manager.goLive() }
                    else Text(Format.position(scrubMs ?: progress.positionMs), color = Color.White, style = clock, maxLines = 1)
                }
                val line: @Composable (Modifier) -> Unit = { m ->
                    if (canSeek) Seekbar(
                        positionMs = railPosition(), bufferedMs = progress.bufferedMs, durationMs = railEnd(), liveRail = live,
                        segments = if (settings.sbEnabled) state.segments else emptyList(),
                        chapters = if (settings.seekbarChapters) state.details?.chapters.orEmpty() else emptyList(),
                        heat = state.heatmap, scrubMs = scrubMs,
                        onScrub = { scrubMs = it; interaction++ }, onSeek = { manager.seekTo(it) }, modifier = m,
                    ) else Text(if (state.loading || state.buffering) "Connecting…" else "No rewind", color = Color.White.copy(alpha = 0.82f), style = clock, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = m)
                }
                Column(
                    fsPad.align(Alignment.BottomCenter).fillMaxWidth()
                        .padding(horizontal = if (fullscreen) 16.dp else 8.dp).padding(bottom = if (fullscreen) 2.dp else 0.dp)
                        .animateEnterExit(androidx.compose.animation.slideInVertically(glide) { it / 2 }, androidx.compose.animation.slideOutVertically(glide) { it / 2 }),
                ) {
                    if (roomy && !low && chapter != null) ChapterChip(chapter.title, Modifier.padding(bottom = 4.dp)) { onOpenChapters() }
                    if (!low && behind) CatchUpChip(state.catchingUp, { progress.catchUpMs }, Modifier.padding(bottom = 4.dp)) { interaction++; manager.catchUp(!state.catchingUp) }
                    Box(contentAlignment = Alignment.Center) {
                        // Behind the row, not around it: the most watched parts rise above the line.
                        Box(Modifier.fillMaxWidth().height(26.dp).videoGlass(RoundedCornerShape(13.dp), writing = true))
                        Row(Modifier.fillMaxWidth().height(40.dp).padding(start = if (live) 5.dp else 12.dp, end = if (fullscreen) 8.dp else 1.dp), verticalAlignment = Alignment.CenterVertically) {
                            passed()
                            line(Modifier.weight(1f).padding(horizontal = 10.dp))
                            length()
                            if (!fullscreen) GlassButton(Icons.Rounded.Fullscreen, "Fullscreen", 40.dp, glass = false, bead = 36.dp) { interaction++; onToggleFullscreen() }
                        }
                    }
                    if (fullscreen) Row(Modifier.padding(top = 4.dp).fillMaxWidth().height(44.dp), verticalAlignment = Alignment.CenterVertically) {
                        Box(Modifier.weight(1f).padding(end = 10.dp)) { fullscreenActions?.invoke() }
                        GlassStrip {
                        if (roomy && !state.isPlaying && !state.buffering && !live) {
                            GlassButton(Icons.Rounded.ChevronLeft, "Previous frame", 42.dp, glass = false, bead = 34.dp) { interaction++; manager.stepFrame(false) }
                            GlassButton(Icons.Rounded.ChevronRight, "Next frame", 42.dp, glass = false, bead = 34.dp) { interaction++; manager.stepFrame(true) }
                        }
                        GlassButton(Icons.Rounded.LockOpen, "Lock the screen", 42.dp, glass = false, bead = 34.dp) { onLock() }
                        if (!state.audioOnly) GlassButton(Icons.Outlined.PhotoCamera, "Screenshot", 42.dp, glass = false, bead = 34.dp) {
                            interaction++
                            saveScreenshot(container.scope, context, manager, state.current?.title.orEmpty(), appActions)
                        }
                        GlassButton(Icons.Rounded.FullscreenExit, "Exit full screen", 42.dp, glass = false, bead = 34.dp) { interaction++; onToggleFullscreen() }
                        }
                    }
                }
            }
        }
        }

        // With the controls away, only a thin line along the bottom edge.
        AnimatedVisibility(
            !visible && scrubMs == null && !fullscreen && canSeek && settings.progressWhenHidden,
            Modifier.align(Alignment.BottomStart), enter = fadeIn(), exit = fadeOut(tween(90)),
        ) {
            Seekbar(
                positionMs = railPosition(), bufferedMs = progress.bufferedMs, durationMs = railEnd(), liveRail = live,
                segments = if (settings.sbEnabled) state.segments else emptyList(),
                chapters = if (settings.seekbarChapters) state.details?.chapters.orEmpty() else emptyList(),
                resting = true, onScrub = {}, onSeek = {},
            )
        }

        // Scrub preview.
        scrubMs?.let { ms ->
            val frac = (ms.toFloat() / railEnd().coerceAtLeast(1)).coerceIn(0f, 1f)
            BoxWithConstraints(Modifier.fillMaxSize()) {
                val previewW = 170.dp
                val x = (maxWidth * frac - previewW / 2).coerceIn(8.dp, (maxWidth - previewW - 8.dp).coerceAtLeast(8.dp))
                ScrubPreview(
                    ms, railEnd(), state.details?.storyboards.orEmpty(), state.details?.chapters.orEmpty(), live = live,
                    showThumbnail = settings.seekbarThumbnails,
                    modifier = Modifier.align(Alignment.BottomStart).offset(x = x, y = (if (fullscreen) (-84).dp else (-48).dp) - (if (state.heatmap.isEmpty()) 0.dp else 16.dp)).width(previewW),
                )
            }
        }

        // SponsorBlock skip prompt.
        AnimatedVisibility(
            state.skipPrompt != null,
            Modifier.align(Alignment.BottomEnd).padding(end = 12.dp, bottom = if (!visible) 24.dp else if (fullscreen) 100.dp else 60.dp),
            enter = slideInHorizontally { it / 2 } + fadeIn(), exit = slideOutHorizontally { it / 2 } + fadeOut(),
        ) {
            val seg = state.skipPrompt
            FocusSurface(onClick = { manager.skipPrompted() }, shape = RoundedCornerShape(20.dp), color = Color.White, contentColor = Color.Black) {
                Row(Modifier.padding(start = 12.dp, end = 8.dp, top = 8.dp, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(8.dp).clip(CircleShape).background(Color(seg?.category?.color ?: 0xFF00D400)))
                    Spacer(Modifier.width(8.dp))
                    Text(if (seg?.isHighlight == true) "Skip to highlight" else "Skip ${seg?.category?.label?.lowercase() ?: "segment"}", fontSize = 14.sp, fontWeight = FontWeight.Medium)
                    Icon(Icons.Rounded.KeyboardDoubleArrowRight, null, Modifier.size(20.dp))
                }
            }
        }

        // Error overlay.
        state.error?.let { err ->
            Column(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.85f)).padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
                val regional = com.streamtube.app.player.BLOCKED_HERE in err || listOf("available in your country", "available in your region", "blocked in your country", "blocked in your region", "geo-restricted").any { err.contains(it, ignoreCase = true) }
                val title = state.current?.title.orEmpty().trim()
                if (regional && title.isNotBlank()) {
                    val recovery = com.streamtube.app.ui.LocalActions.current
                    Text("Unavailable in your region", color = Color.White, fontWeight = FontWeight.SemiBold)
                    androidx.compose.material3.FilledTonalButton(onClick = { recovery.openSearch(title) }) {
                        Text("Find other uploads")
                    }
                } else Text(err, color = Color.White, style = MaterialTheme.typography.bodyMedium, textAlign = androidx.compose.ui.text.style.TextAlign.Center)
                Spacer(Modifier.height(12.dp))
                Row(horizontalArrangement = Arrangement.Center) {
                    TextButton(onClick = { manager.retry() }) { Text("Retry", color = Color.White, fontWeight = FontWeight.SemiBold) }
                    if (com.streamtube.app.player.BOT_CHECK in err) {
                        RetryOnNewNetwork(manager)
                        val actions = com.streamtube.app.ui.LocalActions.current
                        TextButton(onClick = { actions.openAccount() }) { Text("Sign in", color = Color.White, fontWeight = FontWeight.SemiBold) }
                    }
                    if (regional) {
                        val actions = com.streamtube.app.ui.LocalActions.current
                        TextButton(onClick = { actions.openSettings("network") }) { Text("Network settings", color = Color.White) }
                    }
                }
            }
        }
    }
}

/** Tries once more when the device moves to another network while YouTube's question is on the screen. */
@Composable
internal fun RetryOnNewNetwork(manager: com.streamtube.app.player.PlayerManager) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    androidx.compose.runtime.DisposableEffect(manager) {
        val networks = context.getSystemService(android.net.ConnectivityManager::class.java)
        val before = networks?.activeNetwork
        val watch = object : android.net.ConnectivityManager.NetworkCallback() {
            private var tried = false
            override fun onAvailable(network: android.net.Network) {
                scope.launch { if (network != before && !tried) { tried = true; manager.retry() } }
            }
        }
        val on = runCatching { networks?.registerDefaultNetworkCallback(watch) }.isSuccess
        onDispose { if (on) runCatching { networks?.unregisterNetworkCallback(watch) } }
    }
}

@Composable
private fun SeekRipple(seconds: Int, forward: Boolean) {
    val shape = if (forward) RoundedCornerShape(topStartPercent = 100, bottomStartPercent = 100) else RoundedCornerShape(topEndPercent = 100, bottomEndPercent = 100)
    Box(Modifier.fillMaxSize().clip(shape).background(Color.White.copy(alpha = 0.14f)), contentAlignment = Alignment.Center) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Chevrons(forward)
            Spacer(Modifier.height(4.dp))
            Text("$seconds seconds", color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.Medium)
        }
    }
}

/** Three chevrons that light up in sequence, pointing the way of the seek. */
@Composable
private fun Chevrons(forward: Boolean) {
    var phase by remember { mutableIntStateOf(0) }
    LaunchedEffect(Unit) { while (true) { delay(160); phase = (phase + 1) % 4 } }
    Row {
        for (i in 0 until 3) {
            val idx = if (forward) i else 2 - i
            val a = if (idx == phase || idx == phase - 1) 1f else 0.35f
            Icon(
                if (forward) Icons.Filled.PlayArrow else Icons.Filled.PlayArrow, null,
                tint = Color.White.copy(alpha = a),
                modifier = Modifier.size(18.dp).graphicsLayer { scaleX = if (forward) 1f else -1f },
            )
        }
    }
}


/** Icons that share one slim pane; each can be touched well past it. */
@Composable
private fun GlassStrip(content: @Composable androidx.compose.foundation.layout.RowScope.() -> Unit) = Box(contentAlignment = Alignment.Center) {
    Box(Modifier.matchParentSize().padding(vertical = 4.dp).videoGlass(CircleShape))
    Row(Modifier.padding(horizontal = 4.dp).height(40.dp), verticalAlignment = Alignment.CenterVertically, content = content)
}

@Composable
private fun Pill(content: @Composable androidx.compose.foundation.layout.RowScope.() -> Unit) {
    Row(
        Modifier.videoGlass(RoundedCornerShape(20.dp), writing = true).padding(horizontal = 14.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp),
        content = content,
    )
}

/** Saves the picture on screen and says so. */
internal fun saveScreenshot(scope: kotlinx.coroutines.CoroutineScope, context: Context, manager: PlayerManager, title: String, actions: com.streamtube.app.ui.AppActions) {
    val size = manager.player.videoSize
    scope.launch {
        val ok = com.streamtube.app.player.VideoFrames.saveScreenshot(context.applicationContext, title, size.width, size.height)
        actions.toast(if (ok) "Screenshot saved to Pictures/BBM-Tube" else "Couldn't take a screenshot")
    }
}

private fun currentBrightness(context: Context): Float {
    val activity = context as? Activity ?: return 0.5f
    val b = activity.window.attributes.screenBrightness
    if (b >= 0) return b
    return runCatching {
        android.provider.Settings.System.getInt(context.contentResolver, android.provider.Settings.System.SCREEN_BRIGHTNESS) / 255f
    }.getOrDefault(0.5f)
}

private fun setBrightness(context: Context, value: Float) {
    val activity = context as? Activity ?: return
    val lp = activity.window.attributes
    lp.screenBrightness = value
    activity.window.attributes = lp
}


/** The chapter playing now; a tap opens the list of them. */
@Composable
private fun ChapterChip(title: String, modifier: Modifier = Modifier, onClick: () -> Unit) = Row(
    modifier.widthIn(max = 320.dp).videoGlass(RoundedCornerShape(13.dp), writing = true).clickable(onClickLabel = "Chapters", onClick = onClick).padding(start = 12.dp, end = 6.dp, top = 5.dp, bottom = 5.dp),
    verticalAlignment = Alignment.CenterVertically,
) {
    Text(title, color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, false))
    Icon(Icons.Rounded.ChevronRight, null, tint = Color.White.copy(alpha = 0.8f), modifier = Modifier.size(16.dp))
}

/** Plays what was missed at one and a half times the speed, until it is live again. */
@Composable
private fun CatchUpChip(on: Boolean, leftMs: () -> Long, modifier: Modifier = Modifier, onClick: () -> Unit) {
    val minutes = (leftMs() + 59_999) / 60_000
    Text(
        if (on) "1.5x  •  " + (if (minutes < 60) "live in $minutes min" else "live in ${minutes / 60} h ${minutes % 60} min") else "Catch up",
        color = if (on) Color.Black else Color.White, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, maxLines = 1,
        modifier = modifier.then(if (on) Modifier.clip(RoundedCornerShape(16.dp)).background(Color.White) else Modifier.videoGlass(RoundedCornerShape(16.dp), writing = true))
            .clickable(onClickLabel = if (on) "Back to normal speed" else "Play faster until it is live again", onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 7.dp),
    )
}

/** Red at the newest moment; otherwise how far behind it is, and a tap goes back to live. */
@Composable
internal fun LiveBadge(behindMs: Long, atEdge: Boolean, onGoLive: () -> Unit) {
    Row(
        Modifier.clip(CircleShape).background(if (atEdge) Color(0xFFE5173F) else Color(0x33FFFFFF))
            .clickable(enabled = !atEdge, onClickLabel = "Go to live", onClick = onGoLive)
            .padding(horizontal = 10.dp, vertical = 5.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(8.dp).clip(CircleShape).background(if (atEdge) Color.White else Color(0xFFFF4569)))
        Spacer(Modifier.width(6.dp))
        Text("LIVE", color = Color.White, fontSize = 11.sp, letterSpacing = 0.7.sp, fontWeight = FontWeight.Bold, maxLines = 1)
        if (!atEdge) Text("  −" + Format.position(behindMs), color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.Medium, maxLines = 1)
    }
}
