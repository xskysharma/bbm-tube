package com.streamtube.app.ui.screens.watch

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
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AddCircle
import androidx.compose.material.icons.rounded.ClosedCaption
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.FastForward
import androidx.compose.material.icons.rounded.Forward10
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
import com.streamtube.app.ui.LocalSettings
import com.streamtube.app.ui.components.pressable
import com.streamtube.app.ui.screens.tv.TvCard
import com.streamtube.app.ui.screens.tv.TvRound
import com.streamtube.app.ui.theme.StreamTubeTheme
import com.streamtube.app.util.Format
import com.streamtube.app.util.speed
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

private val SPEEDS = listOf(1f, 1.25f, 1.5f, 1.75f, 2f, 0.75f)
internal fun nextSpeed(now: Float): Float = SPEEDS[(SPEEDS.indexOfFirst { it == now } + 1) % SPEEDS.size]

/**
 * The TV's full-screen player. With the picture alone, left and right seek, OK pauses and up or down
 * brings the controls: the timeline, a row of buttons and, below them, what comes next.
 */
@Composable
internal fun TelevisionPlayer(manager: PlayerManager, state: PlayerState, settings: () -> Unit,
                              exit: () -> Unit, modifier: Modifier, panel: WatchPanel? = null, onPanel: (WatchPanel?) -> Unit = {},
                              onWindow: (() -> Unit)? = null, onStop: () -> Unit = {}) {
    val p by manager.progress.collectAsState()
    val prefs = LocalSettings.current
    val picture = remember { FocusRequester() }
    val timeline = remember { FocusRequester() }
    val mainButton = remember { FocusRequester() }
    var visible by remember { mutableStateOf(true) }
    var presses by remember { mutableIntStateOf(0) }
    // The release of a key that was used up here must not press the button that got the focus meanwhile.
    var swallow by remember { mutableIntStateOf(0) }
    var lower by remember { mutableStateOf(false) }
    var onRail by remember { mutableStateOf(false) }
    /** What the button under the remote does; said in one place, so the buttons never move. */
    var hint by remember { mutableStateOf<String?>(null) }
    val live = p.live || state.current?.isLive == true
    val seek = !live || p.canRewindLive
    val behind = live && seek && !p.atLiveEdge
    val skip = state.skipPrompt
    // An open panel beside the picture has the remote to itself.
    LaunchedEffect(visible, panel) {
        if (panel != null) return@LaunchedEffect
        if (!visible) { lower = false; picture.requestFocus() }
        else { withFrameNanos { }; runCatching { if (seek && p.railEndMs > 0) timeline.requestFocus() else mainButton.requestFocus() } }
    }
    LaunchedEffect(presses, state.isPlaying, state.current?.id, panel) {
        if (panel != null) visible = false else if (state.isPlaying) { delay(if (lower) 9000 else 5000); visible = false } else visible = true
    }
    androidx.activity.compose.BackHandler(visible && state.isPlaying && panel == null) { visible = false }
    androidx.activity.compose.BackHandler(state.autoplayIn > 0) { manager.cancelAutoplay() }

    BoxWithConstraints(modifier.fillMaxSize().focusProperties { onExit = { if (panel == null) cancelFocusChange() } }.focusGroup().focusRequester(picture).onPreviewKeyEvent { event ->
        val key = event.nativeKeyEvent
        val code = key.keyCode
        val down = key.action == KeyEvent.ACTION_DOWN
        if (!down && code == swallow) { swallow = 0; return@onPreviewKeyEvent true }
        val once = down && key.repeatCount == 0
        val ok = code == KeyEvent.KEYCODE_DPAD_CENTER || code == KeyEvent.KEYCODE_ENTER || code == KeyEvent.KEYCODE_NUMPAD_ENTER
        val side = code == KeyEvent.KEYCODE_DPAD_LEFT || code == KeyEvent.KEYCODE_DPAD_RIGHT
        val delta = remoteSeekMs(code, key.repeatCount)
        if (down && code != KeyEvent.KEYCODE_BACK) presses++
        fun used(): Boolean { if (down) swallow = code; return true }
        when {
            // Keys with one meaning work whatever is on the screen.
            code == KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE || code == KeyEvent.KEYCODE_HEADSETHOOK -> { if (once) manager.togglePlay(); used() }
            code == KeyEvent.KEYCODE_MEDIA_PLAY -> { if (once) manager.player.play(); used() }
            code == KeyEvent.KEYCODE_MEDIA_PAUSE -> { if (once) manager.player.pause(); used() }
            code == KeyEvent.KEYCODE_MEDIA_STOP -> { if (once) onStop(); used() }
            code == KeyEvent.KEYCODE_MEDIA_NEXT || code == KeyEvent.KEYCODE_CHANNEL_UP -> { if (once && state.hasNext) manager.next(); used() }
            code == KeyEvent.KEYCODE_MEDIA_PREVIOUS || code == KeyEvent.KEYCODE_CHANNEL_DOWN -> { if (once) manager.previous(); used() }
            code == KeyEvent.KEYCODE_CAPTIONS -> { if (once) manager.toggleCaptions(state); used() }
            code == KeyEvent.KEYCODE_MENU || code == KeyEvent.KEYCODE_SETTINGS -> { if (once) settings(); used() }
            code == KeyEvent.KEYCODE_INFO -> { if (once) visible = !visible; used() }
            // While the next video counts down, OK starts it now.
            ok && state.autoplayIn > 0 -> { if (once) manager.playUpNext(); used() }
            // The arrows seek while the picture is alone or the timeline has the remote; elsewhere they move.
            delta != 0L && (!side || !visible || onRail) -> { if (down && seek && key.repeatCount % 3 == 0) { manager.seekBy(delta); visible = true }; used() }
            ok && !visible -> { if (once) { if (skip != null) manager.skipPrompted() else { manager.togglePlay(); visible = true } }; used() }
            ok && onRail -> { if (once) manager.togglePlay(); used() }
            !visible && (code == KeyEvent.KEYCODE_DPAD_UP || code == KeyEvent.KEYCODE_DPAD_DOWN) -> { if (once) visible = true; used() }
            else -> false
        }
    }.focusable().semantics { contentDescription = "Video. OK plays or pauses, left and right seek, up or down shows the controls" }) {
        val safe = maxOf(0.05f, prefs.tvEdge / 100f + 0.015f)
        val gutter = maxWidth * safe
        val low = maxHeight * safe
        if ((state.buffering || state.loading) && state.error == null) CircularProgressIndicator(Modifier.align(Alignment.Center), color = Color.White)
        state.error?.let { message ->
            Column(Modifier.align(Alignment.Center).padding(horizontal = gutter), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(14.dp)) {
                Text(message, color = Color.White, fontSize = 18.sp, fontWeight = FontWeight.SemiBold, textAlign = androidx.compose.ui.text.style.TextAlign.Center)
                TvRound(Icons.Rounded.Refresh, "Try again", named = true) { manager.retry() }
                if (com.streamtube.app.player.BLOCKED_HERE in message) {
                    val actions = com.streamtube.app.ui.LocalActions.current
                    state.current?.title?.takeIf { it.isNotBlank() }?.let { t -> TvRound(Icons.Rounded.Search, "Find other uploads", named = true) { actions.openSearch(t) } }
                    TvRound(Icons.Rounded.Settings, "Set up another route", named = true) { actions.openSettings("network") }
                }
            }
        }
        AnimatedVisibility(visible, enter = fadeIn(), exit = fadeOut()) {
            Column(Modifier.fillMaxWidth().background(Brush.verticalGradient(listOf(Color(0xF205070C), Color(0xC405070C), Color.Transparent))).padding(start = gutter, end = gutter, top = low, bottom = 64.dp)) {
                Text(state.current?.title.orEmpty(), color = Color.White, maxLines = 1, overflow = TextOverflow.Ellipsis, fontWeight = FontWeight.ExtraBold, fontSize = 23.sp)
                Text(Format.meta(state.current?.channelName, state.playingQuality.takeIf { it > 0 }?.let { "${it}p" }, state.queueTitle), color = Color.White.copy(alpha = 0.78f), fontSize = 14.sp, maxLines = 1, modifier = Modifier.padding(top = 3.dp))
            }
        }
        AnimatedVisibility(visible, Modifier.align(Alignment.BottomCenter), enter = fadeIn(), exit = fadeOut()) {
            Column(Modifier.fillMaxWidth().background(Brush.verticalGradient(if (lower) listOf(Color.Transparent, Color(0xDC05070C), Color(0xF205070C), Color(0xF805070C), Color(0xFA05070C), Color(0xFC05070C)) else listOf(Color.Transparent, Color(0xD905070C), Color(0xF505070C), Color(0xF805070C)))).padding(top = 52.dp, bottom = low)) {
                Row(Modifier.padding(horizontal = gutter), verticalAlignment = Alignment.CenterVertically) {
                    val chapter = state.details?.chapters?.lastOrNull { it.startMs() <= p.positionMs }
                    val time = when {
                        live && !seek -> if (state.loading || state.buffering) "Connecting…" else "LIVE  •  No rewind"
                        live -> if (p.atLiveEdge) "● LIVE" else "LIVE   −" + Format.position(p.behindMs)
                        else -> Format.position(p.positionMs) + "  /  " + Format.position(p.durationMs)
                    }
                    Text(time, color = if (live) Color(0xFFFF8199) else Color.White, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                    if (!live && chapter != null) Text("   •   ${chapter.title}", color = Color.White.copy(alpha = 0.8f), fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, false))
                    Spacer(Modifier.weight(1f))
                    hint?.takeIf { lower }?.let { Text(it, color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, modifier = Modifier.clip(RoundedCornerShape(12.dp)).background(Color.White.copy(alpha = 0.16f)).padding(horizontal = 12.dp, vertical = 3.dp)) }
                }
                if (seek && p.railEndMs > 0) {
                    val swell by animateFloatAsState(if (onRail) 1f else 0f, label = "rail")
                    Box(Modifier.padding(horizontal = gutter - 6.dp, vertical = 1.dp).focusRequester(timeline).onFocusChanged { onRail = it.isFocused; if (it.isFocused) lower = false }
                        .focusable().clip(RoundedCornerShape(14.dp)).background(Color.White.copy(alpha = 0.085f * swell)).padding(horizontal = 6.dp)) {
                        Seekbar(
                            positionMs = if (live && p.atLiveEdge) p.railEndMs else p.positionMs, bufferedMs = p.bufferedMs, durationMs = p.railEndMs,
                            segments = if (prefs.sbEnabled) state.segments else emptyList(), chapters = if (prefs.seekbarChapters) state.details?.chapters.orEmpty() else emptyList(),
                            onScrub = {}, onSeek = manager::seekTo, liveRail = live, resting = !onRail,
                        )
                    }
                }
                val c = com.streamtube.app.ui.LocalContainer.current
                val actions = com.streamtube.app.ui.LocalActions.current
                val channel = state.details?.channelUrl?.ifBlank { null } ?: state.current?.channelUrl.orEmpty()
                val subscribed by remember(channel) { c.library.isSubscribed(channel) }.collectAsState(null)
                BoxWithConstraints {
                // A larger interface has fewer buttons: those the arrows and Back do as well go first.
                val tight = maxWidth - gutter * 2 < 800.dp
                val reach: (String?) -> Unit = { name -> if (name != null) hint = name else hint = null }
                Row(
                    Modifier.fillMaxWidth().onFocusChanged { if (it.hasFocus) lower = true }.focusRestorer(mainButton).focusGroup().padding(horizontal = gutter, vertical = 5.dp),
                    horizontalArrangement = Arrangement.spacedBy(7.dp), verticalAlignment = Alignment.CenterVertically,
                ) {
                    com.streamtube.app.ui.screens.tv.TvPane {
                    TvRound(if (state.isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow, if (state.isPlaying) "Pause" else "Play", Modifier.focusRequester(mainButton), grows = false, onReach = reach) { manager.togglePlay() }
                    if (seek && !tight) {
                        TvRound(Icons.Rounded.Replay10, "Back 10 seconds", grows = false, onReach = reach) { manager.seekBy(-10_000) }
                        TvRound(Icons.Rounded.Forward10, "Forward 10 seconds", grows = false, onReach = reach) { manager.seekBy(10_000) }
                    }
                    if (behind) {
                        TvRound(Icons.Rounded.FastForward, if (state.catchingUp) "1.5x • live in ${Format.position(p.catchUpMs)}" else "Catch up", named = true, on = state.catchingUp) { manager.catchUp(!state.catchingUp) }
                        TvRound(Icons.Rounded.Sensors, "Go live", named = true) { manager.goLive() }
                    }
                    if (state.hasPrevious) TvRound(Icons.Rounded.SkipPrevious, "Previous video", grows = false, onReach = reach) { manager.previous() }
                    if (state.hasNext) TvRound(Icons.Rounded.SkipNext, "Next video", grows = false, onReach = reach) { manager.next() }
                    }
                    if (channel.isNotBlank()) subscribed?.let { on -> com.streamtube.app.ui.screens.tv.TvPane {
                        val name = state.details?.channelName ?: state.current?.channelName.orEmpty()
                        TvRound(if (on) Icons.Rounded.NotificationsActive else Icons.Rounded.AddCircle, if (on) "Subscribed" else "Subscribe", named = !on && !behind && !tight, grows = false, on = on, onReach = reach) {
                            c.scope.launch { actions.toast(c.engagement.subscribe(channel, name, state.details?.channelAvatar ?: state.current?.channelAvatar, !on) ?: if (on) "Unsubscribed from $name" else "Subscribed to $name") }
                        }
                        if (!behind) TvRound(Icons.Rounded.Person, "Open the channel", grows = false, onReach = reach) { actions.openChannel(channel, name) }
                    } }
                    Spacer(Modifier.weight(1f))
                    com.streamtube.app.ui.screens.tv.TvPane {
                    if (state.captions.isNotEmpty()) TvRound(Icons.Rounded.ClosedCaption, "Captions", grows = false, on = state.selectedCaption != null, onReach = reach) { manager.toggleCaptions(state) }
                    if (!live) {
                        TvRound(Icons.Rounded.Speed, if (state.speed == 1f) "Speed" else Format.speed(state.speed), named = state.speed != 1f, grows = false, on = state.speed != 1f, onReach = reach) { manager.setSpeed(nextSpeed(state.speed)) }
                    }
                    if (!prefs.hideComments) TvRound(Icons.Rounded.Forum, if (live) "Live chat" else "Comments", grows = false, onReach = reach) { onPanel(if (live) WatchPanel.LiveChat else WatchPanel.Comments) }
                    TvRound(Icons.Rounded.Info, "Details", grows = false, onReach = reach) { onPanel(WatchPanel.Description) }
                    if (!tight) TvRound(Icons.Rounded.CloseFullscreen, "Back to the app, video at the bottom", grows = false, onReach = reach, onClick = exit)
                    if (onWindow != null) TvRound(Icons.Rounded.PictureInPictureAlt, "Small window over other apps", grows = false, onReach = reach, onClick = onWindow)
                    TvRound(Icons.Rounded.Tune, "Quality and settings", grows = false, onReach = reach) { settings() }
                    TvRound(Icons.Rounded.Stop, "Stop", grows = false, onReach = reach, onClick = onStop)
                    }
                }
                }
                val next = remember(state.queue, state.queueIndex, state.details) { upNextList(state) }
                AnimatedVisibility(lower && next.isNotEmpty(), enter = fadeIn() + expandVertically(), exit = fadeOut() + shrinkVertically()) {
                    Column {
                        Text(state.queueTitle ?: "Up next", color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(start = gutter, top = 6.dp))
                        LazyRow(Modifier.onFocusChanged { if (it.hasFocus) lower = true }.focusRestorer().focusGroup(), contentPadding = PaddingValues(start = gutter, end = gutter, top = 10.dp, bottom = 4.dp), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                            items(next.size, key = { next[it].id }) { i -> TvCard(next[i], 0f, width = 158.dp) { manager.playFrom(state, next[i]) } }
                        }
                    }
                }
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

private fun PlayerManager.toggleCaptions(state: PlayerState) = selectCaption(if (state.selectedCaption != null) null else state.captions.firstOrNull()?.id)

@Composable
private fun TvNotice(title: String, text: String, modifier: Modifier) {
    Column(modifier.widthIn(max = 300.dp).clip(RoundedCornerShape(18.dp)).background(Color(0xE6101318)).border(1.dp, Color.White.copy(alpha = 0.22f), RoundedCornerShape(18.dp)).padding(horizontal = 18.dp, vertical = 11.dp)) {
        Text(title, color = Color.White, fontSize = 16.sp, fontWeight = FontWeight.Bold)
        Text(text, color = Color.White.copy(alpha = 0.78f), fontSize = 13.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
    }
}
