package com.streamtube.app.ui.screens.watch

import androidx.compose.material.icons.outlined.AccountCircle
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material.icons.rounded.PictureInPictureAlt
import androidx.compose.material.icons.rounded.CloseFullscreen
import androidx.compose.material.icons.rounded.Forum
import android.view.KeyEvent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AddCircle
import androidx.compose.material.icons.rounded.ClosedCaption
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.FastForward
import androidx.compose.material.icons.rounded.Forward10
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Replay10
import androidx.compose.material.icons.rounded.Sensors
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.focusRestorer
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.streamtube.app.data.model.VideoItem
import com.streamtube.app.player.PlayerManager
import com.streamtube.app.player.PlayerState
import com.streamtube.app.player.Progress
import com.streamtube.app.player.TrackOption
import com.streamtube.app.ui.LocalSettings
import com.streamtube.app.ui.components.pressable
import com.streamtube.app.ui.screens.tv.TvCard
import com.streamtube.app.ui.screens.tv.TvRound
import com.streamtube.app.ui.theme.StreamTubeTheme
import com.streamtube.app.util.Format
import com.streamtube.app.util.speed
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

internal fun remoteSeekMs(code: Int, repeat: Int): Long {
    val direction = when (code) {
        KeyEvent.KEYCODE_DPAD_LEFT, KeyEvent.KEYCODE_MEDIA_REWIND -> -1
        KeyEvent.KEYCODE_DPAD_RIGHT, KeyEvent.KEYCODE_MEDIA_FAST_FORWARD -> 1
        else -> return 0
    }
    // Held down, the steps grow, so a film can be crossed in seconds.
    return direction * when { repeat >= 24 -> 60_000L; repeat >= 8 -> 30_000L; else -> 10_000L }
}

/** The same steps while the key moves only the mark on the timeline: held on, they grow with the video. */
internal fun scrubStepMs(code: Int, repeat: Int, lengthMs: Long): Long {
    val step = remoteSeekMs(code, repeat)
    return if (repeat < 40) step else if (step < 0) minOf(step, -lengthMs / 50) else maxOf(step, lengthMs / 50)
}

/** 0 to 9 for the remote's number keys, null for every other key. */
internal fun digitOf(code: Int): Int? = when (code) {
    in KeyEvent.KEYCODE_0..KeyEvent.KEYCODE_9 -> code - KeyEvent.KEYCODE_0
    in KeyEvent.KEYCODE_NUMPAD_0..KeyEvent.KEYCODE_NUMPAD_9 -> code - KeyEvent.KEYCODE_NUMPAD_0
    else -> null
}

/** The captions to turn on: the ones used last, else the language from Settings (or of the device), else the first. */
internal fun captionToShow(captions: List<TrackOption>, last: TrackOption?, language: String): TrackOption? =
    captions.firstOrNull { it.id == last?.id && it.language == last.language }
        ?: last?.language?.let { l -> captions.firstOrNull { it.language == l } }
        ?: captions.firstOrNull { it.language?.substringBefore('-') == language.substringBefore('-') }
        ?: captions.firstOrNull()

/** Kept while the app runs, so the captions key brings back the language it turned off, on the next video too. */
private var lastCaption: TrackOption? = null

/** What the buttons depend on, so that they are not built anew with every tick of the time. */
private data class Rail(val live: Boolean, val seek: Boolean, val behind: Boolean, val shown: Boolean)

private fun railOf(p: Progress, isLive: Boolean): Rail {
    val live = p.live || isLive
    val seek = !live || p.canRewindLive
    return Rail(live, seek, live && seek && !p.atLiveEdge, seek && p.railEndMs > 0)
}

private val SPEEDS = listOf(1f, 1.25f, 1.5f, 1.75f, 2f, 0.75f)
internal fun nextSpeed(now: Float): Float = SPEEDS[(SPEEDS.indexOfFirst { it == now } + 1) % SPEEDS.size]

/**
 * The TV's full-screen player. With the picture alone, left and right seek, OK pauses and up or down
 * brings the controls: the timeline, a row of buttons and, below them, what comes next. Up from the
 * timeline opens the chapters. The video seeks once, when the key that moved the mark is let go.
 */
@Composable
internal fun TelevisionPlayer(manager: PlayerManager, state: PlayerState, settings: () -> Unit,
                              exit: () -> Unit, modifier: Modifier, panel: WatchPanel? = null, onPanel: (WatchPanel?) -> Unit = {},
                              onWindow: (() -> Unit)? = null, onStop: () -> Unit = {}) {
    // Read where the time is shown, never here: the whole player would be built anew five times a second.
    val progress = manager.progress.collectAsState()
    val isLive = state.current?.isLive == true
    val rail by remember(progress, isLive) { derivedStateOf { railOf(progress.value, isLive) } }
    val scope = rememberCoroutineScope()
    val prefs = LocalSettings.current
    val picture = remember { FocusRequester() }
    val timeline = remember { FocusRequester() }
    val mainButton = remember { FocusRequester() }
    val quickFocus = remember { FocusRequester() }
    val nextFocus = remember { FocusRequester() }
    var visible by remember { mutableStateOf(true) }
    // When a key was last pressed. Not a state: nothing on the screen changes with it.
    val pressed = remember { longArrayOf(android.os.SystemClock.uptimeMillis()) }
    // The release of a key that was used up here must not press the button that got the focus meanwhile.
    var swallow by remember { mutableIntStateOf(0) }
    var lower by remember { mutableStateOf(false) }
    var onRail by remember { mutableStateOf(false) }
    var onButtons by remember { mutableStateOf(false) }
    /** The row above the timeline: chapters, or quality, speed and captions. */
    var quick by remember { mutableStateOf(false) }
    var inQuick by remember { mutableStateOf(false) }
    /** A second quick press of down asks for the videos that come next. */
    var toNext by remember { mutableStateOf(false) }
    val shownAt = remember { longArrayOf(-10_000L) }
    var held by remember { mutableStateOf(true) }
    /** What the button under the remote does; said in one place, so the buttons never move. */
    var hint by remember { mutableStateOf<String?>(null) }
    val (live, seek, behind, railed) = rail
    val skip = state.skipPrompt

    // Where a held key has moved the mark to. The video follows once, when the key is let go; Back drops it.
    val scrub = remember { mutableStateOf<Long?>(null) }
    val scrubbing by remember { derivedStateOf { scrub.value != null } }
    val landing = remember { arrayOfNulls<Job>(1) }
    val dropped = remember { booleanArrayOf(false) }
    fun dropScrub() { landing[0]?.cancel(); landing[0] = null; scrub.value = null }
    fun land() { val to = scrub.value; dropScrub(); if (to != null) manager.seekTo(to) }
    fun landIn(ms: Long) { landing[0]?.cancel(); landing[0] = scope.launch { delay(ms); landing[0] = null; land() } }
    fun scrubBy(delta: Long) {
        val p = progress.value
        visible = true
        if (p.railEndMs <= 0) { manager.seekBy(delta); return }
        scrub.value = ((scrub.value ?: p.positionMs) + delta).coerceIn(0L, p.railEndMs)
        // Some remotes never tell that a key was let go.
        landIn(1_500)
    }
    LaunchedEffect(state.current?.id) { dropScrub() }

    // The media keys leave the picture alone: a small sign in the middle, not all the controls.
    var cue by remember { mutableIntStateOf(0) }
    var cueShown by remember { mutableStateOf(false) }
    var cuePlays by remember { mutableStateOf(false) }
    val quietUntil = remember { longArrayOf(0L) }
    fun quietly(action: () -> Unit) {
        if (visible) return action()
        quietUntil[0] = android.os.SystemClock.uptimeMillis() + 1_500
        action()
        cuePlays = manager.player.playWhenReady; cue++
    }
    LaunchedEffect(cue) { if (cue > 0) { cueShown = true; delay(700); cueShown = false } }

    LaunchedEffect(state.selectedCaption, state.captions) { state.captions.firstOrNull { it.id == state.selectedCaption }?.let { lastCaption = it } }
    val captions: () -> Unit = {
        val language = prefs.captionLanguage.ifBlank { java.util.Locale.getDefault().language }
        manager.selectCaption(if (state.selectedCaption != null) null else captionToShow(state.captions, lastCaption, language)?.id)
    }

    fun takeRemote() { runCatching { if (!visible) picture.requestFocus() else if (railed && !lower) timeline.requestFocus() else mainButton.requestFocus() } }
    // An open panel beside the picture has the remote to itself.
    LaunchedEffect(visible, panel) {
        if (panel != null) return@LaunchedEffect
        if (!visible) { lower = false; quick = false; toNext = false; picture.requestFocus() }
        else { withFrameNanos { }; takeRemote() }
    }
    // A button that goes away under the remote hands it on at once.
    LaunchedEffect(held, panel) { if (!held && panel == null) { withFrameNanos { }; if (!held) takeRemote() } }
    LaunchedEffect(quick) {
        if (!quick) return@LaunchedEffect
        repeat(8) { withFrameNanos { }; if (runCatching { quickFocus.requestFocus() }.getOrDefault(false)) return@LaunchedEffect }
        quick = false
    }
    LaunchedEffect(toNext) {
        if (!toNext) return@LaunchedEffect
        for (i in 1..12) { lower = true; withFrameNanos { }; if (runCatching { nextFocus.requestFocus() }.getOrDefault(false)) break }
        toNext = false
    }
    // A pause brings the controls once. Hidden again with Back or Info, they stay away.
    LaunchedEffect(state.isPlaying, state.current?.id, panel) {
        if (panel != null) visible = false
        else if (!state.isPlaying && !state.buffering && android.os.SystemClock.uptimeMillis() >= quietUntil[0]) visible = true
    }
    LaunchedEffect(visible, state.isPlaying, state.current?.id, panel) {
        if (!visible || !state.isPlaying || panel != null) return@LaunchedEffect
        pressed[0] = android.os.SystemClock.uptimeMillis()
        while (true) {
            val left = pressed[0] + (if (lower || quick) 9_000L else 5_000L) - android.os.SystemClock.uptimeMillis()
            if (left <= 0) break
            delay(left)
        }
        visible = false
    }
    androidx.activity.compose.BackHandler(visible && panel == null && state.error == null) { visible = false }
    androidx.activity.compose.BackHandler(state.autoplayIn > 0) { manager.cancelAutoplay() }
    androidx.activity.compose.BackHandler(quick && inQuick && panel == null) { takeRemoteTo(timeline.takeIf { railed } ?: mainButton) }
    androidx.activity.compose.BackHandler(scrubbing) { dropped[0] = true; dropScrub() }
    val next = remember(state.queue, state.queueIndex, state.details) { upNextList(state) }

    BoxWithConstraints(modifier.fillMaxSize().onFocusChanged { held = it.hasFocus }.focusProperties { onExit = { if (panel == null) cancelFocusChange() } }.focusGroup().focusRequester(picture).onPreviewKeyEvent { event ->
        val key = event.nativeKeyEvent
        val code = key.keyCode
        val down = key.action == KeyEvent.ACTION_DOWN
        val jump = when (code) { KeyEvent.KEYCODE_MEDIA_SKIP_FORWARD -> 30_000L; KeyEvent.KEYCODE_MEDIA_SKIP_BACKWARD -> -30_000L; else -> 0L }
        if (!down && scrubbing && (jump != 0L || remoteSeekMs(code, 0) != 0L)) {
            // A few taps in a row are one seek as well.
            if (code == swallow) swallow = 0
            landIn(280)
            return@onPreviewKeyEvent true
        }
        if (!down && code == swallow) { swallow = 0; return@onPreviewKeyEvent true }
        val once = down && key.repeatCount == 0
        val ok = code == KeyEvent.KEYCODE_DPAD_CENTER || code == KeyEvent.KEYCODE_ENTER || code == KeyEvent.KEYCODE_NUMPAD_ENTER
        val side = code == KeyEvent.KEYCODE_DPAD_LEFT || code == KeyEvent.KEYCODE_DPAD_RIGHT
        val upward = code == KeyEvent.KEYCODE_DPAD_UP
        val downward = code == KeyEvent.KEYCODE_DPAD_DOWN
        val delta = if (jump != 0L) jump else if (down) scrubStepMs(code, key.repeatCount, progress.value.railEndMs) else remoteSeekMs(code, 0)
        val digit = digitOf(code)
        if (down) pressed[0] = android.os.SystemClock.uptimeMillis()
        if (once) dropped[0] = false
        fun used(): Boolean { if (down) swallow = code; return true }
        when {
            // Keys with one meaning work whatever is on the screen.
            code == KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE || code == KeyEvent.KEYCODE_HEADSETHOOK -> { if (once) quietly { manager.togglePlay() }; used() }
            code == KeyEvent.KEYCODE_MEDIA_PLAY -> { if (once) quietly { manager.player.play() }; used() }
            code == KeyEvent.KEYCODE_MEDIA_PAUSE -> { if (once) quietly { manager.player.pause() }; used() }
            code == KeyEvent.KEYCODE_MEDIA_STOP -> { if (once) onStop(); used() }
            code == KeyEvent.KEYCODE_MEDIA_NEXT || code == KeyEvent.KEYCODE_CHANNEL_UP -> { if (once && state.hasNext) manager.next(); used() }
            code == KeyEvent.KEYCODE_MEDIA_PREVIOUS || code == KeyEvent.KEYCODE_CHANNEL_DOWN -> { if (once) manager.previous(); used() }
            code == KeyEvent.KEYCODE_CAPTIONS -> { if (once) captions(); used() }
            code == KeyEvent.KEYCODE_MENU || code == KeyEvent.KEYCODE_SETTINGS -> { if (once) settings(); used() }
            code == KeyEvent.KEYCODE_INFO -> { if (once) visible = !visible; used() }
            // While the next video counts down, OK starts it now and the arrows do nothing; Back stays with this one.
            state.autoplayIn > 0 && (ok || delta != 0L || upward || downward) -> { if (once && ok) manager.playUpNext(); used() }
            // 1 to 9 lead to a tenth to nine tenths of the video, 0 to its start.
            digit != null -> {
                val length = progress.value.durationMs
                if (once && !live && length > 0) { dropScrub(); manager.seekTo(length * digit / 10); visible = true }
                used()
            }
            // The arrows seek while the picture is alone or the timeline has the remote; elsewhere they move.
            delta != 0L && (!side || !visible || onRail) -> {
                if (down && !dropped[0]) { if (!seek) visible = true else if (key.repeatCount % 3 == 0) scrubBy(delta) }
                used()
            }
            ok && scrubbing -> { if (once) land(); used() }
            ok && !visible -> { if (once) { if (skip != null) manager.skipPrompted() else { manager.togglePlay(); visible = true } }; used() }
            ok && onRail -> { if (once) manager.togglePlay(); used() }
            !visible && (upward || downward) -> { if (once) { visible = true; if (downward) shownAt[0] = key.eventTime }; used() }
            downward && once && !lower && next.isNotEmpty() && key.eventTime - shownAt[0] < 700 -> { shownAt[0] = -10_000L; toNext = true; used() }
            upward && (onRail || (onButtons && !railed)) -> { if (once) quick = true; used() }
            downward && inQuick -> { if (once) takeRemoteTo(timeline.takeIf { railed } ?: mainButton); used() }
            else -> false
        }
    }.focusable().semantics { contentDescription = "Video. OK plays or pauses, left and right seek, up or down shows the controls" }) {
        val safe = maxOf(0.05f, prefs.tvEdge / 100f + 0.015f)
        val gutter = maxWidth * safe
        val low = maxHeight * safe
        val shortScreen = maxHeight < 480.dp
        if ((state.buffering || state.loading) && state.error == null) CircularProgressIndicator(Modifier.align(Alignment.Center), color = Color.White)
        state.error?.let { message ->
            Column(Modifier.align(Alignment.Center).padding(horizontal = gutter), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(14.dp)) {
                Text(message, color = Color.White, fontSize = 18.sp, fontWeight = FontWeight.SemiBold, textAlign = androidx.compose.ui.text.style.TextAlign.Center)
                TvRound(Icons.Rounded.Refresh, "Try again", named = true) { manager.retry() }
                if (com.streamtube.app.player.BOT_CHECK in message) {
                    RetryOnNewNetwork(manager)
                    val actions = com.streamtube.app.ui.LocalActions.current
                    TvRound(Icons.Outlined.AccountCircle, "Sign in", named = true) { actions.openAccount() }
                }
                if (com.streamtube.app.player.BLOCKED_HERE in message) {
                    val actions = com.streamtube.app.ui.LocalActions.current
                    state.current?.title?.takeIf { it.isNotBlank() }?.let { t -> TvRound(Icons.Rounded.Search, "Find other uploads", named = true) { actions.openSearch(t) } }
                    TvRound(Icons.Rounded.Settings, "Set up another route", named = true) { actions.openSettings("network") }
                }
            }
        }
        AnimatedVisibility(visible, enter = fadeIn(), exit = fadeOut()) {
            Column(Modifier.fillMaxWidth().background(Brush.verticalGradient(listOf(Color(0xF205070C), Color(0xE505070C), Color.Transparent))).padding(start = gutter, end = gutter, top = low, bottom = 64.dp)) {
                Text(state.current?.title.orEmpty(), color = Color.White, maxLines = if (lower || quick || shortScreen) 1 else 2, overflow = TextOverflow.Ellipsis, fontWeight = FontWeight.ExtraBold, fontSize = 24.sp, lineHeight = 29.sp)
                Text(Format.meta(state.current?.channelName, state.playingQuality.takeIf { it > 0 }?.let { "${it}p" }, state.queueTitle), color = Color.White.copy(alpha = 0.92f), fontSize = 16.sp, maxLines = 1, modifier = Modifier.padding(top = 3.dp))
            }
        }
        AnimatedVisibility(visible, Modifier.align(Alignment.BottomCenter), enter = fadeIn(), exit = fadeOut()) {
            Column(Modifier.fillMaxWidth().background(Brush.verticalGradient(if (lower) listOf(Color.Transparent, Color(0xDC05070C), Color(0xF205070C), Color(0xF805070C), Color(0xFA05070C), Color(0xFC05070C)) else listOf(Color.Transparent, Color(0xD905070C), Color(0xF505070C), Color(0xF805070C)))).padding(top = 52.dp, bottom = low)) {
                TvScrubPicture(scrub, progress, state, live, prefs.seekbarThumbnails, gutter)
                if (quick) TvQuickRow(manager, state, live, progress, quickFocus, gutter, settings, captions,
                    Modifier.onFocusChanged { if (inQuick && !it.hasFocus) quick = false; inQuick = it.hasFocus })
                Row(Modifier.padding(horizontal = gutter), verticalAlignment = Alignment.CenterVertically) {
                    TvTime(progress, scrub, state, live, seek, Modifier.weight(1f))
                    hint?.takeIf { lower }?.let { Text(it, color = Color.White, fontSize = 16.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, modifier = Modifier.clip(RoundedCornerShape(12.dp)).background(Color.White.copy(alpha = 0.16f)).padding(horizontal = 12.dp, vertical = 3.dp)) }
                }
                if (railed) {
                    val swell by animateFloatAsState(if (onRail) 1f else 0f, label = "rail")
                    Box(Modifier.padding(horizontal = gutter - 6.dp, vertical = 1.dp).focusRequester(timeline).onFocusChanged { onRail = it.isFocused; if (it.isFocused) lower = false }
                        .focusable().clip(RoundedCornerShape(14.dp)).background(Color.White.copy(alpha = 0.19f * swell)).padding(horizontal = 6.dp)) {
                        TvTimeline(progress, scrub, manager::seekTo, if (prefs.sbEnabled) state.segments else emptyList(), if (prefs.seekbarChapters) state.details?.chapters.orEmpty() else emptyList(), live, onRail)
                    }
                }
                val c = com.streamtube.app.ui.LocalContainer.current
                val actions = com.streamtube.app.ui.LocalActions.current
                val channel = state.details?.channelUrl?.ifBlank { null } ?: state.current?.channelUrl.orEmpty()
                val subscribed by remember(channel) { c.library.isSubscribed(channel) }.collectAsState(null)
                BoxWithConstraints {
                val room = maxWidth - gutter * 2
                val fast = !live && state.speed != 1f
                val right = (if (state.captions.isNotEmpty()) 1 else 0) + (if (fast) 1 else 0) + (if (prefs.hideComments) 0 else 1) + (if (onWindow != null) 1 else 0) + 4
                val reach: (String?) -> Unit = { name -> if (name != null) hint = name else hint = null }
                Row(
                    Modifier.fillMaxWidth().onFocusChanged { onButtons = it.hasFocus; if (it.hasFocus) lower = true }.focusRestorer(mainButton).focusGroup().padding(horizontal = gutter, vertical = 5.dp).horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(7.dp, Alignment.CenterHorizontally), verticalAlignment = Alignment.CenterVertically,
                ) {
                    com.streamtube.app.ui.screens.tv.TvPane {
                    TvRound(if (state.isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow, if (state.isPlaying) "Pause" else "Play", Modifier.focusRequester(mainButton), grows = false, onReach = reach) { manager.togglePlay() }
                    if (behind) {
                        TvCatchUp(manager, state.catchingUp, progress)
                        TvRound(Icons.Rounded.Sensors, "Go live", named = true) {
                            // This button goes away with the press.
                            runCatching { mainButton.requestFocus() }
                            manager.goLive()
                        }
                    }
                    if (state.hasPrevious) TvRound(Icons.Rounded.SkipPrevious, "Previous video", grows = false, onReach = reach) { manager.previous() }
                    // While the next video loads nothing is known to follow it yet: the button keeps its place, and the remote.
                    if (state.hasNext || state.loading) TvRound(Icons.Rounded.SkipNext, "Next video", grows = false, onReach = reach) { manager.next() }
                    }
                    if (channel.isNotBlank()) subscribed?.let { on -> com.streamtube.app.ui.screens.tv.TvPane {
                        val name = state.details?.channelName?.ifBlank { null } ?: state.current?.channelName.orEmpty()
                        val picture = state.details?.channelAvatar ?: state.current?.channelAvatar
                        // The name has what the other buttons leave: nothing is ever pushed off the screen.
                        val round = 1 + (if (state.hasPrevious) 1 else 0) + (if (state.hasNext || state.loading) 1 else 0) + right
                        val taken = 49.dp * round + (if (on) 108.dp else 100.dp) + (if (behind) 210.dp else 0.dp) + 96.dp
                        com.streamtube.app.ui.screens.tv.TvChannel(name, picture, (room - taken).coerceIn(0.dp, 230.dp), reach) { actions.openChannel(channel, name) }
                        TvRound(null, if (on) "Subscribed" else "Subscribe", named = true, grows = false, on = !on, onReach = reach) {
                            c.scope.launch { actions.toast(c.engagement.subscribe(channel, name, picture, !on) ?: if (on) "Unsubscribed from $name" else "Subscribed to $name") }
                        }
                    } }
                    com.streamtube.app.ui.screens.tv.TvPane {
                    if (state.captions.isNotEmpty()) TvRound(Icons.Rounded.ClosedCaption, "Captions", grows = false, on = state.selectedCaption != null, onReach = reach) { captions() }
                    // The speed is set in Quality and settings; here only while it isn't the usual one.
                    if (fast) {
                        TvRound(Icons.Rounded.Speed, Format.speed(state.speed), named = false, grows = false, on = state.speed != 1f, onReach = reach) { manager.setSpeed(nextSpeed(state.speed)) }
                    }
                    if (!prefs.hideComments) TvRound(Icons.Rounded.Forum, if (live) "Live chat" else "Comments", grows = false, onReach = reach) { onPanel(if (live) WatchPanel.LiveChat else WatchPanel.Comments) }
                    TvRound(Icons.Rounded.Info, "Details", grows = false, onReach = reach) { onPanel(WatchPanel.Description) }
                    if (onWindow != null) TvRound(Icons.Rounded.PictureInPictureAlt, "Small window over other apps", grows = false, onReach = reach, onClick = onWindow)
                    }
                    com.streamtube.app.ui.screens.tv.TvPane {
                    TvRound(Icons.Rounded.Home, "Home, the video goes on below", grows = false, onReach = reach) { actions.goHome() }
                    TvRound(Icons.Rounded.Tune, "Quality and settings", grows = false, onReach = reach) { settings() }
                    TvRound(Icons.Rounded.Stop, "Stop", grows = false, onReach = reach, onClick = onStop)
                    }
                }
                }
                AnimatedVisibility(lower && next.isNotEmpty(), enter = fadeIn() + expandVertically(), exit = fadeOut() + shrinkVertically()) {
                    Column {
                        Text(state.queueTitle ?: "Up next", color = Color.White, fontSize = 17.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(start = gutter, top = 6.dp))
                        LazyRow(Modifier.focusRequester(nextFocus).onFocusChanged { if (it.hasFocus) lower = true }.focusRestorer().focusGroup(), contentPadding = PaddingValues(start = gutter, end = gutter, top = 10.dp, bottom = 4.dp), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                            items(next.size, key = { next[it].id }) { i -> TvCard(next[i], 0f, width = 158.dp) { manager.playFrom(state, next[i]) } }
                        }
                    }
                }
            }
        }
        AnimatedVisibility(cueShown && !visible, Modifier.align(Alignment.Center), enter = fadeIn(), exit = fadeOut()) {
            Box(Modifier.size(84.dp).clip(RoundedCornerShape(42.dp)).background(Color(0x99101318)), contentAlignment = Alignment.Center) {
                Icon(if (cuePlays) Icons.Rounded.PlayArrow else Icons.Rounded.Pause, null, Modifier.size(46.dp), tint = Color.White)
            }
        }
        // These come by themselves, so they show over the bare picture too.
        if (skip != null && !visible) TvNotice("Skip ${skip.category.label.lowercase()}", "Press OK", Modifier.align(Alignment.BottomEnd).padding(end = gutter, bottom = low + 24.dp))
    }
}

private fun com.streamtube.app.data.model.Chapter.startMs(): Long = startSec * 1000L

/** What the row under the buttons holds: the rest of the queue, then related videos. */
internal fun upNextList(state: PlayerState): List<VideoItem> =
    (state.queue.drop(state.queueIndex + 1) + state.details?.related.orEmpty().filterIsInstance<VideoItem>()).filter { it.id != state.current?.id && !it.isShort }.distinctBy { it.id }.take(24)

internal fun PlayerManager.playFrom(state: PlayerState, video: VideoItem) {
    val i = state.queue.indexOfFirst { it.id == video.id }
    if (i >= 0) playQueueIndex(i) else play(video)
}

/** Hands the remote to [place], if that is on the screen. */
private fun takeRemoteTo(place: FocusRequester) { runCatching { place.requestFocus() } }

/** The time and the chapter, or where the mark is while a key moves it. Written anew only when the words change. */
@Composable
private fun TvTime(progress: State<Progress>, scrub: State<Long?>, state: PlayerState, live: Boolean, seek: Boolean, modifier: Modifier) {
    val waiting = state.loading || state.buffering
    val time by remember(progress, scrub, live, seek, waiting) {
        derivedStateOf {
            val p = progress.value
            val at = scrub.value ?: p.positionMs
            when {
                live && !seek -> if (waiting) "Connecting…" else "LIVE  •  No rewind"
                live -> if (scrub.value == null && p.atLiveEdge) "● LIVE" else "LIVE   −" + Format.position((p.railEndMs - at).coerceAtLeast(0))
                else -> Format.position(at) + "  /  " + Format.position(p.durationMs)
            }
        }
    }
    val chapters = state.details?.chapters.orEmpty()
    val chapter by remember(progress, scrub, chapters) { derivedStateOf { val at = scrub.value ?: progress.value.positionMs; chapters.lastOrNull { it.startMs() <= at }?.title } }
    Row(modifier, verticalAlignment = Alignment.CenterVertically) {
        Text(time, color = if (live) Color(0xFFFF8199) else Color.White, fontSize = 17.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
        chapter?.takeIf { !live }?.let { Text("   •   $it", color = Color.White.copy(alpha = 0.92f), fontSize = 16.sp, maxLines = 1, overflow = TextOverflow.Ellipsis) }
    }
}

@Composable
private fun TvTimeline(progress: State<Progress>, scrub: State<Long?>, onSeek: (Long) -> Unit, segments: List<com.streamtube.app.data.services.Segment>, chapters: List<com.streamtube.app.data.model.Chapter>, live: Boolean, reached: Boolean) {
    val p = progress.value
    Seekbar(
        positionMs = if (live && p.atLiveEdge) p.railEndMs else p.positionMs, bufferedMs = p.bufferedMs, durationMs = p.railEndMs,
        segments = segments, chapters = chapters, onScrub = {}, onSeek = onSeek, scrubMs = scrub.value, liveRail = live, resting = !reached && scrub.value == null,
    )
}

/** The picture at the mark, above it, while a key moves it. */
@Composable
private fun TvScrubPicture(scrub: State<Long?>, progress: State<Progress>, state: PlayerState, live: Boolean, pictures: Boolean, gutter: androidx.compose.ui.unit.Dp) {
    val at = scrub.value ?: return
    val end = progress.value.railEndMs.coerceAtLeast(1)
    BoxWithConstraints(Modifier.fillMaxWidth().padding(horizontal = gutter)) {
        val width = 170.dp
        val x = (maxWidth * (at.toFloat() / end).coerceIn(0f, 1f) - width / 2).coerceIn(0.dp, (maxWidth - width).coerceAtLeast(0.dp))
        ScrubPreview(at, end, state.details?.storyboards.orEmpty(), state.details?.chapters.orEmpty(), showThumbnail = pictures, modifier = Modifier.padding(start = x, bottom = 6.dp).width(width), live = live)
    }
}

@Composable
private fun TvCatchUp(manager: PlayerManager, on: Boolean, progress: State<Progress>) {
    val left by remember(progress) { derivedStateOf { Format.position(progress.value.catchUpMs) } }
    TvRound(Icons.Rounded.FastForward, if (on) "1.5x • live in $left" else "Catch up", named = true, on = on) { manager.catchUp(!on) }
}

/** Above the timeline: the chapters, or where there are none the quality, the speed and the captions. */
@Composable
private fun TvQuickRow(manager: PlayerManager, state: PlayerState, live: Boolean, progress: State<Progress>, focus: FocusRequester, gutter: androidx.compose.ui.unit.Dp,
                       settings: () -> Unit, captions: () -> Unit, modifier: Modifier) {
    val chapters = if (live) emptyList() else state.details?.chapters.orEmpty()
    if (chapters.isEmpty()) {
        Row(modifier.focusGroup().padding(start = gutter, end = gutter, bottom = 10.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            TvRound(Icons.Rounded.Tune, "Quality" + if (state.playingQuality > 0) "  ${state.playingQuality}p" else "", Modifier.focusRequester(focus), named = true, grows = false, onClick = settings)
            if (!live) TvRound(Icons.Rounded.Speed, "Speed  " + Format.speed(state.speed), named = true, grows = false, on = state.speed != 1f) { manager.setSpeed(nextSpeed(state.speed)) }
            if (state.captions.isNotEmpty()) TvRound(Icons.Rounded.ClosedCaption, "Captions  " + (state.captions.firstOrNull { it.id == state.selectedCaption }?.label ?: "Off"), named = true, grows = false, on = state.selectedCaption != null, onClick = captions)
        }
        return
    }
    val here = remember(chapters) { chapters.indexOfLast { it.startMs() <= progress.value.positionMs }.coerceAtLeast(0) }
    LazyRow(modifier.focusGroup().padding(bottom = 10.dp), rememberLazyListState(here), contentPadding = PaddingValues(horizontal = gutter), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        items(chapters.size) { i ->
            val chapter = chapters[i]
            var focused by remember { mutableStateOf(false) }
            val ink = if (focused) Color(0xFF0B0D12) else Color.White
            Column(
                (if (i == here) Modifier.focusRequester(focus) else Modifier).onFocusChanged { focused = it.isFocused }.width(184.dp).clip(RoundedCornerShape(16.dp))
                    .drawBehind { drawRect(Color.White.copy(alpha = if (focused) 0.95f else if (i == here) 0.28f else 0.14f)) }
                    .pressable(onClick = { manager.seekTo(chapter.startMs()) }, corner = 16.dp, highlight = false, ring = false)
                    .semantics { contentDescription = "Chapter ${i + 1}, ${chapter.title}" }.padding(horizontal = 14.dp, vertical = 9.dp),
            ) {
                Text(Format.position(chapter.startMs()), color = ink.copy(alpha = 0.75f), fontSize = 12.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
                Text(chapter.title, color = ink, fontSize = 16.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}

@Composable
private fun TvNotice(title: String, text: String, modifier: Modifier) {
    Column(modifier.widthIn(max = 300.dp).clip(RoundedCornerShape(18.dp)).background(Color(0xE6101318)).border(1.dp, Color.White.copy(alpha = 0.22f), RoundedCornerShape(18.dp)).padding(horizontal = 18.dp, vertical = 11.dp)) {
        Text(title, color = Color.White, fontSize = 16.sp, fontWeight = FontWeight.Bold)
        Text(text, color = Color.White.copy(alpha = 0.92f), fontSize = 15.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
    }
}
