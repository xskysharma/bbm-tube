package com.streamtube.app.ui.components

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.drag
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.HourglassTop
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.streamtube.app.data.TimeToSpare
import com.streamtube.app.data.db.AppDatabase
import com.streamtube.app.data.model.VideoItem
import com.streamtube.app.ui.LocalActions
import com.streamtube.app.ui.LocalContainer
import com.streamtube.app.ui.theme.StreamTubeTheme
import com.streamtube.app.util.Format
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import kotlin.math.PI
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.roundToInt
import kotlin.math.sin

/** The places of the dial: fine steps while the time is short, wider ones after an hour. */
internal val SpareStops: List<Int> = (5..60 step 5) + (70..120 step 10) + (135..180 step 15)

private fun minutesText(m: Int) = if (m < 60) "$m min" else if (m % 60 == 0) "${m / 60} h" else "${m / 60} h ${m % 60} min"

/** The pill on Home that opens the dial. */
@Composable
fun SparePill(modifier: Modifier = Modifier, onClick: () -> Unit) {
    val glow = StreamTubeTheme.extra.glow
    Row(
        modifier.pressable(onClick = onClick, sink = 0.93f, corner = 20.dp, highlight = false).clip(CircleShape)
            .background(Brush.linearGradient(glow.map { it.copy(alpha = 0.22f) })).border(1.dp, Brush.linearGradient(glow), CircleShape)
            .heightIn(min = 36.dp).padding(start = 10.dp, end = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(Icons.Rounded.HourglassTop, null, Modifier.size(18.dp), tint = MaterialTheme.colorScheme.onSurface)
        Text("Time to spare", Modifier.padding(start = 6.dp), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurface, maxLines = 1)
    }
}

/** How long have you got? The dial answers with videos that fit: from Watch later, what was left unfinished, the subscriptions and Home. */
@Composable
fun SparePanel(home: List<VideoItem>, progress: Map<String, Float>, onDismiss: () -> Unit) {
    val c = LocalContainer.current
    val actions = LocalActions.current
    var stop by rememberSaveable { mutableIntStateOf(SpareStops.indexOf(20)) }
    var round by rememberSaveable { mutableIntStateOf(0) }
    var pool by remember { mutableStateOf<List<VideoItem>?>(null) }
    LaunchedEffect(home.size) {
        pool = withContext(Dispatchers.IO) {
            val unfinished = c.db.history().recent(60).filter { (progress[it.videoId] ?: 0f) in 0.04f..0.93f }.map { it.toVideo() }
            val later = c.library.playlistVideos(AppDatabase.WATCH_LATER).first().map { it.toVideo() }
            val fresh = c.db.feed().latest(60).map { it.toVideo(null) }
            // One from each in turn, so no source crowds the others out.
            val from = listOf(later, unfinished, fresh, home)
            (0 until (from.maxOfOrNull { it.size } ?: 0)).flatMap { i -> from.mapNotNull { it.getOrNull(i) } }.distinctBy { it.id }
        }
    }
    val minutes = SpareStops[stop]
    val speed = c.player.state.value.speed
    var lineup by remember { mutableStateOf(TimeToSpare.Lineup(emptyList(), 0)) }
    LaunchedEffect(pool, minutes, round) { pool?.let { p -> lineup = withContext(Dispatchers.Default) { TimeToSpare.pick(p, minutes, progress, speed, round) } } }

    GlassSheet(onDismiss, rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        Column(Modifier.navigationBarsPadding().padding(horizontal = 20.dp)) {
            val words = @Composable {
                Text("How long have you got?", Modifier.semantics { heading() }, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                Text("Turn the dial, and get videos that end on time.", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            val count = @Composable { modifier: Modifier ->
                Text(
                    when {
                        pool == null -> "Looking through your videos\u2026"
                        lineup.videos.isEmpty() -> "Nothing fits yet. Open Home for a moment, or save videos to Watch later."
                        else -> "${lineup.videos.size} ${if (lineup.videos.size == 1) "video" else "videos"} \u2022 ${Format.duration(lineup.seconds)}"
                    },
                    modifier, style = MaterialTheme.typography.titleSmall,
                )
                if (lineup.videos.isNotEmpty()) Row(
                    Modifier.pressable(onClick = { round++ }, sink = 0.93f, corner = 18.dp).clip(CircleShape).background(MaterialTheme.colorScheme.onSurface.copy(alpha = 0.10f)).heightIn(min = 36.dp).padding(horizontal = 14.dp),
                    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) { Icon(Icons.Rounded.Shuffle, null, Modifier.size(17.dp)); Text("Others", style = MaterialTheme.typography.labelLarge) }
            }
            if (androidx.compose.ui.platform.LocalConfiguration.current.screenHeightDp < 560) {
                // A TV or a phone on its side: the words stand beside the dial, which leaves room for the videos.
                Row(Modifier.fillMaxWidth().padding(bottom = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                    Dial(stop, Modifier) { stop = it }
                    Column(Modifier.padding(start = 14.dp).weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) { words(); count(Modifier) }
                }
            } else {
                words()
                Dial(stop, Modifier.align(Alignment.CenterHorizontally).padding(vertical = 10.dp)) { stop = it }
                Row(Modifier.fillMaxWidth().padding(bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) { count(Modifier.weight(1f)) }
            }
            LazyColumn(Modifier.weight(1f, fill = false).heightIn(max = 230.dp), contentPadding = PaddingValues(vertical = 2.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                items(lineup.videos.size, key = { lineup.videos[it].id }) { i ->
                    val v = lineup.videos[i]
                    Row(
                        Modifier.animateItem().fillMaxWidth().pressable(onClick = { onDismiss(); actions.playVideo(v, lineup.videos, "${minutesText(minutes)} to spare") }, sink = 0.98f, corner = 14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        VideoThumbnail(v, Modifier.width(96.dp), shape = RoundedCornerShape(12.dp), progress = progress[v.id] ?: 0f)
                        Column(Modifier.padding(start = 12.dp).weight(1f)) {
                            Text(v.title, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(v.channelName, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }
                }
            }
            PanelButton(
                onClick = { lineup.videos.firstOrNull()?.let { onDismiss(); actions.playVideo(it, lineup.videos, "${minutesText(minutes)} to spare") } },
                Modifier.padding(top = 14.dp, bottom = 12.dp), enabled = lineup.videos.isNotEmpty(), main = true,
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) { Icon(Icons.Rounded.PlayArrow, null, Modifier.size(22.dp)); Text("Play ${minutesText(minutes)}", Modifier.padding(start = 6.dp)) }
            }
        }
    }
}

private const val START = 135f
private const val SWEEP = 270f

/** A dial to turn with a finger, a remote's left and right, or a keyboard. Turning it only draws. */
@Composable
internal fun Dial(stop: Int, modifier: Modifier = Modifier, onStop: (Int) -> Unit) {
    val glow = StreamTubeTheme.extra.glow
    val ink = MaterialTheme.colorScheme.onSurface
    val haptics = LocalHapticFeedback.current
    val last = SpareStops.lastIndex
    val at = animateFloatAsState(stop / last.toFloat(), spring(dampingRatio = 0.72f, stiffness = 520f), label = "dial")
    var held by remember { mutableStateOf(false) }
    var focused by remember { mutableStateOf(false) }
    val swell = animateFloatAsState(if (held || focused) 1f else 0f, spring(dampingRatio = 0.7f, stiffness = 500f), label = "dialHeld")
    val now by androidx.compose.runtime.rememberUpdatedState(stop)
    val turn = { to: Int -> val n = to.coerceIn(0, last); if (n != now) { haptics.performHapticFeedback(HapticFeedbackType.SegmentTick); onStop(n) } }
    val low = androidx.compose.ui.platform.LocalConfiguration.current.screenHeightDp < 560
    Box(
        modifier.widthIn(max = if (low) 132.dp else 208.dp).fillMaxWidth().aspectRatio(1f)
            .semantics(mergeDescendants = true) {
                contentDescription = "Minutes to spare"
                stateDescription = minutesText(SpareStops[stop])
                progressBarRangeInfo = ProgressBarRangeInfo(stop.toFloat(), 0f..last.toFloat(), last - 1)
                setProgress { turn(it.roundToInt()); true }
            }
            .onFocusChanged { focused = it.isFocused }
            .onPreviewKeyEvent {
                val by = when (it.key) { Key.DirectionRight -> 1; Key.DirectionLeft -> -1; else -> 0 }
                if (by == 0) false else { if (it.type == KeyEventType.KeyDown) turn(now + by); true }
            }
            .focusable()
            .pointerInput(Unit) {
                fun place(p: Offset): Int {
                    val angle = (atan2(p.y - size.height / 2f, p.x - size.width / 2f) * 180f / PI.toFloat() - START + 720f) % 360f
                    val part = if (angle > SWEEP + (360f - SWEEP) / 2) 0f else (angle / SWEEP).coerceAtMost(1f)
                    return (part * last).roundToInt()
                }
                awaitEachGesture {
                    val down = awaitFirstDown()
                    // Only the ring turns the dial; the middle leaves the panel free to be pulled.
                    if (hypot(down.position.x - size.width / 2f, down.position.y - size.height / 2f) < size.width * 0.27f) return@awaitEachGesture
                    held = true; down.consume(); turn(place(down.position))
                    try {
                        drag(down.id) { change ->
                            change.consume()
                            val to = place(change.position)
                            // Across the gap at the foot it stays at its end instead of leaping to the other.
                            if (kotlin.math.abs(to - now) <= last / 2) turn(to)
                        }
                    } finally { held = false }
                }
            },
        contentAlignment = Alignment.Center,
    ) {
        Canvas(Modifier.fillMaxSize()) {
            val wide = 15.dp.toPx() + 4.dp.toPx() * swell.value
            val inset = 16.dp.toPx()
            val area = Size(size.width - inset * 2, size.height - inset * 2)
            val from = Offset(inset, inset)
            val r = area.width / 2
            drawCircle(Brush.radialGradient(listOf(glow.first().copy(alpha = 0.10f + 0.12f * swell.value), Color.Transparent)))
            drawArc(ink.copy(alpha = 0.10f), START, SWEEP, false, from, area, style = Stroke(wide, cap = StrokeCap.Round))
            drawArc(Brush.linearGradient(glow), START, SWEEP * at.value.coerceIn(0.001f, 1f), false, from, area, style = Stroke(wide, cap = StrokeCap.Round))
            for (i in 0..last) {
                val a = (START + SWEEP * i / last) * PI.toFloat() / 180f
                val d = r - 17.dp.toPx()
                drawCircle(ink.copy(alpha = if (i / last.toFloat() <= at.value) 0.55f else 0.20f), if (SpareStops[i] % 30 == 0) 2.2.dp.toPx() else 1.2.dp.toPx(), center + Offset(cos(a) * d, sin(a) * d))
            }
            val a = (START + SWEEP * at.value) * PI.toFloat() / 180f
            val knob = center + Offset(cos(a) * r, sin(a) * r)
            drawCircle(Color.Black.copy(alpha = 0.25f), 13.dp.toPx() + 3.dp.toPx() * swell.value, knob + Offset(0f, 1.5.dp.toPx()))
            drawCircle(Color.White, 12.dp.toPx() + 3.dp.toPx() * swell.value, knob)
            drawCircle(glow.last(), 5.dp.toPx(), knob)
        }
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            AnimatedContent(SpareStops[stop], transitionSpec = { fadeIn() togetherWith fadeOut() }, label = "minutes") { m ->
                Text(if (m < 60) "$m" else "${m / 60}:${(m % 60).toString().padStart(2, '0')}", fontSize = if (low) 30.sp else 46.sp, fontWeight = FontWeight.ExtraBold, maxLines = 1)
            }
            Text(if (SpareStops[stop] < 60) "minutes" else "hours", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}
