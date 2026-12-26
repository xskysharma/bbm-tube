package com.streamtube.app.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.offset
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.input.pointer.pointerInput
import kotlinx.coroutines.launch
import androidx.compose.foundation.combinedClickable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.streamtube.app.R
import com.streamtube.app.ui.icons.AppIcons
import com.streamtube.app.ui.components.LiquidPane
import com.streamtube.app.ui.components.beadAccent
import com.streamtube.app.ui.components.beadInk
import com.streamtube.app.ui.components.pressScale
import com.streamtube.app.ui.theme.StreamTubeTheme
import dev.chrisbanes.haze.HazeState

/** The bar's own height; [BarGap] is what it keeps from the screen's lower edge as glass. */
internal val BarHeight = 56.dp
internal val BarGap = 10.dp
/** The round button for search and voice, and what it keeps from the bar and the screen's side. */
internal val SeekSize = 58.dp
internal val SeekWidth = 136.dp
internal val SeekGap = 14.dp

class BarPlace(val label: String, val short: String, val icon: ImageVector, val iconSelected: ImageVector, val held: ((Dp) -> Unit)? = null, val picture: String? = null, val open: () -> Unit)

/**
 * The four places at the foot of the screen, and nothing else. With [glass] they stand on a pane of clear
 * glass over the page; otherwise on one solid row. A finger can also slide along it and let go on a place.
 */
@Composable
internal fun BottomBar(places: List<BarPlace>, chosen: Int, names: Boolean, glass: HazeState?, sees: Boolean = true, modifier: Modifier = Modifier) {
    Box(modifier.fillMaxWidth().height(BarHeight)) {
        if (glass != null) LiquidPane(glass, Round, BarHeight / 2, Modifier.matchParentSize(), sees, writing = names)
        Places(places, chosen, names)
    }
}

private val Round = RoundedCornerShape(BarHeight / 2)

@Composable
private fun Places(places: List<BarPlace>, chosen: Int, names: Boolean) = BoxWithConstraints(Modifier.fillMaxSize()) {
    val inset = 5.dp
    val each = (maxWidth - inset * 2) / places.size
    // The lens glides to the chosen place, stretched a little by its own speed. Both are read while drawing only.
    val spot = remember { Animatable(chosen.toFloat()) }
    val scope = rememberCoroutineScope()
    var sliding by remember { mutableStateOf(false) }
    LaunchedEffect(chosen, sliding) { if (!sliding) spot.animateTo(chosen.toFloat(), spring(dampingRatio = 0.76f, stiffness = 430f)) }
    // It lifts off the glass while a finger holds it.
    val lift = animateFloatAsState(if (sliding) 1f else 0f, spring(dampingRatio = 0.7f, stiffness = 500f), label = "lift")
    val haptics = androidx.compose.ui.platform.LocalHapticFeedback.current
    val rtl = androidx.compose.ui.platform.LocalLayoutDirection.current == LayoutDirection.Rtl
    val now by rememberUpdatedState(places)
    val at by rememberUpdatedState(chosen)
    val dark = MaterialTheme.colorScheme.background.luminance() < 0.5f
    val accent = MaterialTheme.colorScheme.primary
    val ink = if (dark) Color.White else Color.Black
    val tint = remember(accent, dark) {
        Brush.verticalGradient(listOf(accent.copy(alpha = beadAccent(dark)), Color.Transparent))
    }
    val rim = remember(ink) {
        Brush.linearGradient(listOf(ink.copy(alpha = 0.34f), ink.copy(alpha = 0.05f), ink.copy(alpha = 0.20f)))
    }
    Row(
        Modifier.fillMaxSize().padding(horizontal = inset).pointerInput(places.size, rtl) {
            var over = -1
            var x = 0f
            fun under(): Int {
                val i = (x / size.width * places.size).toInt().coerceIn(0, places.size - 1)
                return if (rtl) places.size - 1 - i else i
            }
            fun follow() {
                val raw = x / size.width * places.size - 0.5f
                val to = (if (rtl) places.size - 1 - raw else raw).coerceIn(0f, places.size - 1f)
                scope.launch { spot.animateTo(to, spring(dampingRatio = 0.9f, stiffness = 1400f)) }
                if (under() != over) { over = under(); haptics.performHapticFeedback(androidx.compose.ui.hapticfeedback.HapticFeedbackType.SegmentTick) }
            }
            detectHorizontalDragGestures(
                onDragStart = { x = it.x; over = under(); sliding = true; follow() },
                onDragCancel = { sliding = false },
                onDragEnd = { val to = under(); sliding = false; if (to != at) now[to].open() },
            ) { change, by -> change.consume(); x += by; follow() }
        }.drawBehind {
            val w = size.width / places.size
            val stretch = (kotlin.math.abs(spot.velocity) * 0.012f).coerceAtMost(0.22f)
            val place = if (layoutDirection == LayoutDirection.Rtl) places.size - 1 - spot.value else spot.value
            val grow = 1f + 0.10f * lift.value
            val width = (w - 2.dp.toPx()).coerceIn(0f, 104.dp.toPx()) * (1f + stretch) * grow
            val lens = Size(width.coerceAtMost(size.width), (size.height - 10.dp.toPx()).coerceAtLeast(0f) * (1f - stretch * 0.36f) * grow)
            val left = (w * (place + 0.5f) - lens.width / 2).coerceIn(0f, size.width - lens.width)
            val from = Offset(left, (size.height - lens.height) / 2)
            val r = CornerRadius(lens.height / 2)
            drawRoundRect(ink.copy(alpha = beadInk() + 0.05f * lift.value), from, lens, r)
            drawRoundRect(tint, from, lens, r)
            drawRoundRect(rim, from, lens, r, style = Stroke(1.dp.toPx()))
        },
    ) {
        places.forEachIndexed { i, p -> Place(p, i == chosen, names, each, Modifier.weight(1f)) }
    }
}

@Composable
private fun Place(place: BarPlace, on: Boolean, names: Boolean, room: Dp, modifier: Modifier) {
    val source = remember { MutableInteractionSource() }
    val pop = remember { Animatable(1f) }
    val haptics = androidx.compose.ui.platform.LocalHapticFeedback.current
    val density = androidx.compose.ui.platform.LocalDensity.current
    var middle by remember { androidx.compose.runtime.mutableFloatStateOf(0f) }
    val before = remember { booleanArrayOf(on) }
    LaunchedEffect(on) {
        if (on && !before[0]) pop.snapTo(0.92f)
        // Remember before suspending so a rapid second tap never leaves the previous icon scaled.
        before[0] = on
        if (on) pop.animateTo(1f, spring(dampingRatio = 0.78f, stiffness = 650f))
        else pop.snapTo(1f)
    }
    Column(
        modifier.fillMaxHeight().focusRing().onGloballyPositioned { middle = it.boundsInRoot().center.x }
            .combinedClickable(
                interactionSource = source, indication = null, role = Role.Tab, onClick = place.open,
                onLongClickLabel = place.held?.let { "Show more" }, onLongClick = place.held?.let { held -> { haptics.performHapticFeedback(androidx.compose.ui.hapticfeedback.HapticFeedbackType.LongPress); held(with(density) { middle.toDp() }) } },
            )
            .semantics(mergeDescendants = true) { selected = on; contentDescription = place.label },
        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center,
    ) {
        val ink = MaterialTheme.colorScheme.onSurface.copy(alpha = if (on) 1f else 0.93f)
        val mark = Modifier.pressScale(source, 0.90f).graphicsLayer { scaleX = pop.value; scaleY = pop.value }
        if (place.picture != null) Box(mark.size(if (names) 26.dp else 30.dp).then(if (on) Modifier.border(1.5.dp, ink, CircleShape) else Modifier).padding(if (on) 3.dp else 1.dp)) {
            com.streamtube.app.ui.components.Avatar(place.picture, if (names) 20.dp else 24.dp, name = place.label)
        } else Icon(if (on) place.iconSelected else place.icon, null, mark.size(if (names) 25.dp else 28.dp), tint = ink)
        // The whole word where there is room for it.
        if (names) Text(if (room.value >= 98f * density.fontScale) place.label else place.short, Modifier.padding(top = 1.dp), color = ink, fontSize = if (room >= 56.dp) 12.sp else 11.sp, lineHeight = 15.sp, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis, letterSpacing = 0.sp, fontWeight = if (on) FontWeight.Bold else FontWeight.SemiBold, maxLines = 1, softWrap = false)
    }
}

/**
 * One pill of lit glass under the thumb: search at its left, voice at its right. It runs from the accent into its
 * companion and wears a glowing rim. It steps aside while the page is read downwards ([away]) and returns with the
 * first move up.
 */
@Composable
internal fun SeekButtons(away: Boolean, onSearch: () -> Unit, onVoice: () -> Unit, modifier: Modifier = Modifier) {
    val gone = animateFloatAsState(if (away) 1f else 0f, spring(dampingRatio = 0.8f, stiffness = 480f), label = "seek")
    if (away && gone.value > 0.99f) return
    val glow = StreamTubeTheme.extra.glow
    val ink = MaterialTheme.colorScheme.onPrimary
    val body = remember(glow, ink) {
        // Deeper towards the microphone, where the ink on it is light.
        val deep = if (ink.luminance() > 0.5f) lerp(glow.last(), Color(0xFF12041F), 0.42f) else glow.last()
        Brush.linearGradient(listOf(glow.first(), lerp(glow.first(), deep, 0.62f), deep))
    }
    val sheen = remember { Brush.verticalGradient(0f to Color.White.copy(alpha = 0.26f), 0.42f to Color.White.copy(alpha = 0.02f), 1f to Color.Black.copy(alpha = 0.12f)) }
    val rim = remember(glow) { Brush.linearGradient(listOf(lerp(glow.first(), Color.White, 0.30f), lerp(glow.last(), Color.White, 0.38f), lerp(glow.last(), Color.White, 0.10f))) }
    val shine = remember(glow) { lerp(glow.first(), glow.last(), 0.6f) }
    Row(
        modifier.graphicsLayer { val k = 1f - gone.value; alpha = k.coerceIn(0f, 1f); scaleX = 0.6f + 0.4f * k; scaleY = scaleX }
            .drawBehind {
                // The light around the rim: wider and fainter from step to step.
                for (n in 5 downTo 1) {
                    val out = n * 2.2.dp.toPx()
                    drawRoundRect(shine.copy(alpha = 0.075f), Offset(-out, -out), Size(size.width + out * 2, size.height + out * 2), CornerRadius(size.height / 2 + out))
                }
                val round = CornerRadius(size.height / 2)
                drawRoundRect(body, cornerRadius = round); drawRoundRect(sheen, cornerRadius = round)
                val line = 2.dp.toPx()
                drawRoundRect(rim, Offset(line / 2, line / 2), Size(size.width - line, size.height - line), CornerRadius((size.height - line) / 2), style = Stroke(line))
                val middle = size.width / 2; val third = size.height * 0.26f
                drawLine(ink.copy(alpha = 0.26f), Offset(middle, third), Offset(middle, size.height - third), 1.dp.toPx())
            }.size(SeekWidth, SeekSize),
    ) {
        Half("Search", !away, RoundedCornerShape(topStart = SeekSize / 2, bottomStart = SeekSize / 2), Modifier.weight(1f), onSearch) { Icon(AppIcons.SearchBold, null, Modifier.offset(x = 3.dp).size(28.dp), tint = ink) }
        Half("Voice", !away, RoundedCornerShape(topEnd = SeekSize / 2, bottomEnd = SeekSize / 2), Modifier.weight(1f), onVoice) { Icon(androidx.compose.material.icons.Icons.Rounded.Mic, null, Modifier.offset(x = (-3).dp).size(28.dp), tint = ink) }
    }
}

/** One side of the pill; what is on it shrinks a little under the finger. */
@Composable
private fun Half(label: String, enabled: Boolean, shape: androidx.compose.ui.graphics.Shape, modifier: Modifier, onClick: () -> Unit, content: @Composable () -> Unit) {
    val source = remember { MutableInteractionSource() }
    Box(
        modifier.fillMaxHeight().clip(shape).focusRing()
            .combinedClickable(interactionSource = source, indication = androidx.compose.material3.ripple(), role = Role.Button, enabled = enabled, onClick = onClick)
            .semantics { contentDescription = label },
        contentAlignment = Alignment.Center,
    ) { Box(Modifier.pressScale(source, 0.86f)) { content() } }
}
