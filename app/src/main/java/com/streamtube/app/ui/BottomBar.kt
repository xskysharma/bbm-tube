package com.streamtube.app.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.width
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
import androidx.compose.ui.graphics.luminance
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
internal val BarHeight = 66.dp
internal val BarGap = 8.dp

private val Tools = 104.dp

class BarPlace(val label: String, val short: String, val icon: ImageVector, val iconSelected: ImageVector, val held: ((Dp) -> Unit)? = null, val open: () -> Unit)

/**
 * The places at the foot of the screen, and beside them search and voice, all in reach of the thumb.
 * With [glass] they stand on a single pane of clear glass over the page; otherwise on one solid row.
 */
@Composable
internal fun BottomBar(places: List<BarPlace>, chosen: Int, names: Boolean, glass: HazeState?, sees: Boolean = true, onSearch: () -> Unit, onVoice: () -> Unit, modifier: Modifier = Modifier) {
    // One backdrop capture, including the tools, preserves width for four 48 dp tabs on a 320 dp phone.
    Box(modifier.fillMaxWidth().height(BarHeight)) {
        if (glass != null) LiquidPane(glass, Round, BarHeight / 2, Modifier.matchParentSize(), sees)
        val ink = MaterialTheme.colorScheme.onSurface
        Row(Modifier.fillMaxSize(), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.weight(1f).fillMaxHeight()) { Places(places, chosen, names) }
            Row(
                Modifier.width(Tools).fillMaxHeight().drawBehind {
                    val x = if (layoutDirection == LayoutDirection.Rtl) size.width else 0f
                    drawLine(ink.copy(alpha = 0.18f), Offset(x, size.height * 0.28f), Offset(x, size.height * 0.72f), 1.dp.toPx())
                }.padding(end = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Tool("Search", onSearch, Modifier.weight(1f)) { Icon(AppIcons.SearchBold, null, Modifier.size(26.dp), tint = ink) }
                VoiceTool(onVoice)
            }
        }
    }
}

private val Round = RoundedCornerShape(BarHeight / 2)

@Composable
private fun Places(places: List<BarPlace>, chosen: Int, names: Boolean) = BoxWithConstraints(Modifier.fillMaxSize()) {
    val inset = if (maxWidth >= 48.dp * places.size + 8.dp) 4.dp else 0.dp
    val each = (maxWidth - inset * 2) / places.size
    // The lens glides to the chosen place, stretched a little by its own speed. Both are read while drawing only.
    val spot = remember { Animatable(chosen.toFloat()) }
    LaunchedEffect(chosen) { spot.animateTo(chosen.toFloat(), spring(dampingRatio = 0.88f, stiffness = 520f)) }
    val dark = MaterialTheme.colorScheme.background.luminance() < 0.5f
    val accent = MaterialTheme.colorScheme.primary
    val ink = if (dark) Color.White else Color.Black
    val tint = remember(accent, dark) {
        Brush.verticalGradient(listOf(accent.copy(alpha = beadAccent(dark)), Color.Transparent))
    }
    val rim = remember(ink) {
        Brush.linearGradient(listOf(ink.copy(alpha = 0.26f), ink.copy(alpha = 0.04f), ink.copy(alpha = 0.14f)))
    }
    Row(
        Modifier.fillMaxSize().padding(horizontal = inset).drawBehind {
            val w = size.width / places.size
            val stretch = (kotlin.math.abs(spot.velocity) * 0.010f).coerceAtMost(0.18f)
            val at = if (layoutDirection == LayoutDirection.Rtl) places.size - 1 - spot.value else spot.value
            val width = (w - 2.dp.toPx()).coerceIn(0f, 116.dp.toPx()) * (1f + stretch)
            val lens = Size(width.coerceAtMost(size.width), (size.height - 10.dp.toPx()).coerceAtLeast(0f) * (1f - stretch * 0.36f))
            val x = (w * (at + 0.5f) - lens.width / 2).coerceIn(0f, size.width - lens.width)
            val from = Offset(x, (size.height - lens.height) / 2)
            val r = CornerRadius(lens.height / 2)
            drawRoundRect(ink.copy(alpha = beadInk()), from, lens, r)
            drawRoundRect(tint, from, lens, r)
            drawRoundRect(rim, from, lens, r, style = Stroke(0.8.dp.toPx()))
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
        Icon(if (on) place.iconSelected else place.icon, null, Modifier.pressScale(source, 0.93f).graphicsLayer { scaleX = pop.value; scaleY = pop.value }.size(if (names) 26.dp else 29.dp), tint = ink)
        // The whole word where there is room for it.
        if (names) Text(if (room.value >= 98f * density.fontScale) place.label else place.short, Modifier.padding(top = 2.dp), color = ink, fontSize = if (room >= 56.dp) 12.sp else 11.sp, lineHeight = 15.sp, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis, letterSpacing = 0.sp, fontWeight = if (on) FontWeight.Bold else FontWeight.SemiBold, maxLines = 1, softWrap = false)
    }
}

@Composable
private fun Tool(label: String, onClick: () -> Unit, modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    val source = remember { MutableInteractionSource() }
    Box(
        modifier.pressScale(source, 0.88f).size(48.dp).clip(CircleShape).focusRing().clickable(interactionSource = source, indication = androidx.compose.material3.ripple(), role = Role.Button, onClick = onClick).semantics { contentDescription = label },
        contentAlignment = Alignment.Center,
    ) { content() }
}

/** The microphone: a bead of the accent's own light, with the sound waves around the mark. */
@Composable
private fun VoiceTool(onClick: () -> Unit) {
    val glow = StreamTubeTheme.extra.glow
    val halo = remember(glow) { Brush.radialGradient(listOf(glow.first().copy(alpha = 0.34f), Color.Transparent)) }
    val body = remember(glow) { Brush.linearGradient(glow) }
    val sheen = remember { Brush.verticalGradient(0f to Color.White.copy(alpha = 0.30f), 0.42f to Color.White.copy(alpha = 0.04f), 1f to Color.Black.copy(alpha = 0.10f)) }
    val edge = remember { Brush.verticalGradient(listOf(Color.White.copy(alpha = 0.75f), Color.White.copy(alpha = 0.10f))) }
    Tool(
        "Voice", onClick,
        Modifier.drawBehind { drawCircle(halo, size.width * 0.62f) },
    ) {
        Box(
            Modifier.fillMaxSize().drawBehind {
                drawRect(body)
                drawRect(sheen)
                drawCircle(edge, size.width / 2 - 0.5.dp.toPx(), style = Stroke(1.dp.toPx()))
            },
            contentAlignment = Alignment.Center,
        ) { Icon(painterResource(R.drawable.ic_voice_wave), null, Modifier.size(29.dp), tint = MaterialTheme.colorScheme.onPrimary) }
    }
}
