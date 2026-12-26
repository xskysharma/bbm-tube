package com.streamtube.app.ui.components

import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.rounded.Check
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.focus.focusRequester
import androidx.compose.foundation.focusGroup
import com.streamtube.app.ui.theme.StreamTubeTheme
import com.streamtube.app.ui.LocalTelevision
import com.streamtube.app.ui.LocalSettings
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.runtime.remember
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material3.BottomSheetDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.SheetState
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import dev.chrisbanes.haze.HazeState
import dev.chrisbanes.haze.HazeTint
import dev.chrisbanes.haze.hazeEffect

/** What menus, sheets and dialogs blur behind them; null while the glass theme is off. */
val LocalGlass = compositionLocalOf<HazeState?> { null }

/** Counts the panels that are open on [LocalGlass]. */
val LocalGlassUsers = androidx.compose.runtime.staticCompositionLocalOf<androidx.compose.runtime.MutableIntState?> { null }

/**
 * How frosted glass looks. Whatever lies behind it, the colour of the glass itself is strong enough
 * for text on it to keep the contrast the accessibility guidelines ask for (4.5 : 1); GlassTest
 * works that out for every look, theme and accent, with the worst picture behind.
 */
object GlassLook {
    /** The share of the glass's own colour, by the "Glass look" setting. */
    fun tint(look: String) = when (look) { "clear" -> 0.78f; "solid" -> 0.92f; else -> 0.85f }

    /** How much of the accent the glass takes on. */
    fun accent(look: String) = when (look) { "clear" -> 0.05f; "solid" -> 0.05f; else -> 0.06f }

    /** The light that falls on its upper part. */
    fun sheen(dark: Boolean) = if (dark) 0.05f else 0.30f

    /** Grey text is lifted towards the main colour: the usual grey would sink into a bright picture. */
    fun secondaryText(dark: Boolean) = if (dark) Color(0xFFE6E6EA) else Color(0xFF303034)

    /** The accent as text on glass, moved towards white or black until it can be read on [ground]. */
    fun readable(accent: Color, ground: Color): Color {
        val towards = if (ground.luminance() < 0.18f) Color.White else Color.Black
        var c = accent
        repeat(12) { if (contrast(c, ground) >= 4.5f) return c; c = androidx.compose.ui.graphics.lerp(c, towards, 0.15f) }
        return c
    }

    fun contrast(a: Color, b: Color): Float {
        val (x, y) = a.luminance() + 0.05f to b.luminance() + 0.05f
        return maxOf(x, y) / minOf(x, y)
    }

    /** What the glass looks like with [behind] under it, at its brightest or darkest spot. */
    fun over(behind: Color, base: Color, accent: Color, look: String, dark: Boolean): Color {
        val glass = accent.copy(alpha = accent(look)).compositeOver(base.copy(alpha = tint(look)).compositeOver(behind))
        return if (dark) Color.White.copy(alpha = sheen(true)).compositeOver(glass) else glass
    }
}

/**
 * Frosted glass in [shape] over whatever [state] sees: a deep blur, the glass's own colour with a
 * breath of the accent, light falling on its upper part, and a rim that catches it at two corners.
 */
@Composable
fun Modifier.glass(state: HazeState, shape: Shape, base: Color = MaterialTheme.colorScheme.surfaceContainer): Modifier {
    val look = LocalSettings.current.glassLook
    // A TV's chip has its hands full with the video: there the glass is drawn without the blur.
    val blurs = !LocalTelevision.current
    val users = LocalGlassUsers.current
    if (blurs && users != null && state === LocalGlass.current) androidx.compose.runtime.DisposableEffect(users) { users.intValue++; onDispose { users.intValue-- } }
    val dark = MaterialTheme.colorScheme.background.luminance() < 0.5f
    val glow = StreamTubeTheme.extra.glow
    val light = Color.White.copy(alpha = GlassLook.sheen(dark))
    val own = if (blurs) GlassLook.tint(look) else 0.94f
    val filled = if (blurs) clip(shape).hazeEffect(state) {
        blurRadius = if (look == "clear") 26.dp else 36.dp
        noiseFactor = 0f
        // Blurred at a third of the size: it looks the same, for a ninth of the work in every frame of scrolling.
        inputScale = dev.chrisbanes.haze.HazeInputScale.Fixed(0.33f)
        backgroundColor = base
        tints = listOf(HazeTint(base.copy(alpha = own)), HazeTint(glow.first().copy(alpha = GlassLook.accent(look))))
        // Before Android 12 there is no blur, so the glass is nearly solid.
        fallbackTint = HazeTint(base.copy(alpha = 0.96f))
    } else clip(shape).background(base.copy(alpha = own)).background(Brush.linearGradient(glow.map { it.copy(alpha = 0.10f) }))
    return filled.drawWithCache {
        val sheen = Brush.verticalGradient(
            0f to light, 0.32f to light.copy(alpha = light.alpha * 0.35f),
            1f to Color.Transparent, endY = minOf(size.height, 160.dp.toPx()).coerceAtLeast(1f),
        )
        onDrawBehind { drawRect(sheen) }
    }.border(1.dp, glassRim(dark, glow.last()), shape)
}


/** A cached bevel for scrolling cards. No backdrop sampling or extra layout passes. */
@Composable
internal fun Modifier.faceted(shape: Shape, active: Boolean = false): Modifier {
    val colors = MaterialTheme.colorScheme
    if (!LocalSettings.current.glassTheme) return this
    val dark = colors.background.luminance() < 0.5f
    return drawWithCache {
        val edge = Brush.verticalGradient(
            0f to Color.White.copy(alpha = if (dark) 0.12f else 0.48f),
            0.18f to Color.White.copy(alpha = if (dark) 0.03f else 0.12f),
            0.6f to Color.Transparent,
            1f to Color.Black.copy(alpha = if (dark) 0.10f else 0.035f),
        )
        onDrawBehind { drawRect(edge) }
    }.border(1.dp, if (active) Brush.linearGradient(StreamTubeTheme.extra.glow) else glassRim(dark, colors.primary), shape)
}

/** The lit edge: bright where the light comes from, faint along the sides, a glint of the accent opposite. */
fun glassRim(dark: Boolean, accent: Color): Brush = Brush.linearGradient(
    0f to Color.White.copy(alpha = if (dark) 0.38f else 0.98f),
    0.32f to (if (dark) Color.White else Color.Black).copy(alpha = 0.12f),
    0.70f to (if (dark) Color.White else Color.Black).copy(alpha = 0.09f),
    0.86f to accent.copy(alpha = 0.23f),
    1f to Color.White.copy(alpha = if (dark) 0.23f else 0.88f),
)

/** Text colours for things written on glass. */
@Composable
internal fun OnGlass(content: @Composable () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    val look = LocalSettings.current.glassLook
    val dark = scheme.background.luminance() < 0.5f
    val primary = remember(scheme.primary, look, dark) {
        GlassLook.readable(scheme.primary, GlassLook.over(if (dark) Color.White else Color.Black, scheme.surfaceContainer, scheme.primary, look, dark))
    }
    MaterialTheme(
        colorScheme = scheme.copy(onSurfaceVariant = GlassLook.secondaryText(dark), primary = primary),
        typography = MaterialTheme.typography, shapes = MaterialTheme.shapes, content = content,
    )
}

/** The round of every panel's corners. */
internal val PanelShape = androidx.compose.foundation.shape.RoundedCornerShape(32.dp)

/** Whether panels come in at the side: on a TV, on a wide screen, and on a phone held sideways. */
@Composable
fun sidePanels(): Boolean {
    val screen = androidx.compose.ui.platform.LocalConfiguration.current
    return LocalTelevision.current || screen.screenWidthDp >= 840 || (screen.screenWidthDp > screen.screenHeightDp && screen.screenWidthDp >= 600)
}

/**
 * What every sheet, dialog and menu is made of: frosted glass with the glass theme, and otherwise a
 * solid surface with the accent's light in its upper corners. Both have the same lit rim.
 */
@Composable
internal fun Modifier.panel(shape: Shape): Modifier {
    LocalGlass.current?.let { return glass(it, shape) }
    val scheme = MaterialTheme.colorScheme
    val dark = scheme.background.luminance() < 0.5f
    val glow = StreamTubeTheme.extra.glow
    val base = scheme.surfaceContainerHigh
    return clip(shape).drawWithCache {
        val reach = maxOf(minOf(size.width, 420.dp.toPx()), 1f)
        val left = Brush.radialGradient(listOf(glow.first().copy(alpha = if (dark) 0.15f else 0.12f), Color.Transparent), androidx.compose.ui.geometry.Offset.Zero, reach)
        val right = Brush.radialGradient(listOf(glow.last().copy(alpha = if (dark) 0.11f else 0.10f), Color.Transparent), androidx.compose.ui.geometry.Offset(size.width, 0f), reach * 0.8f)
        onDrawBehind { drawRect(base); drawRect(left); drawRect(right) }
    }.border(1.dp, glassRim(dark, glow.last()), shape)
}

/** Text on a panel: on glass its greys and accent are lifted. */
@Composable
internal fun OnPanel(content: @Composable () -> Unit) {
    val inked = @Composable {
        androidx.compose.runtime.CompositionLocalProvider(androidx.compose.material3.LocalContentColor provides MaterialTheme.colorScheme.onSurface, content = content)
    }
    if (LocalGlass.current == null) inked() else OnGlass(inked)
}

/** The handle of a panel, in the accent's colours. */
@Composable
private fun Handle(modifier: Modifier) {
    val glow = StreamTubeTheme.extra.glow
    Box(modifier.padding(top = 12.dp, bottom = 10.dp).size(44.dp, 5.dp).clip(androidx.compose.foundation.shape.CircleShape).background(Brush.horizontalGradient(glow)))
}

/** The app's panel: it floats above the lower edge of a phone, and beside the right edge of a wide screen or a TV. */
@Composable
fun GlassSheet(
    onDismissRequest: () -> Unit,
    sheetState: SheetState = rememberModalBottomSheetState(),
    sheetMaxWidth: Dp = BottomSheetDefaults.SheetMaxWidth,
    content: @Composable ColumnScope.() -> Unit,
) {
    if (sidePanels()) return SidePanel(onDismissRequest, content)
    ModalBottomSheet(
        onDismissRequest, sheetState = sheetState, sheetMaxWidth = sheetMaxWidth, dragHandle = null, shape = androidx.compose.ui.graphics.RectangleShape,
        containerColor = Color.Transparent, contentColor = MaterialTheme.colorScheme.onSurface,
        contentWindowInsets = { WindowInsets(0, 0, 0, 0) },
    ) {
        OnPanel {
            Column(Modifier.windowInsetsPadding(BottomSheetDefaults.windowInsets).padding(start = 10.dp, end = 10.dp, bottom = 10.dp).fillMaxWidth().panel(PanelShape).padding(bottom = 6.dp)) {
                Handle(Modifier.align(Alignment.CenterHorizontally))
                content()
            }
        }
    }
}

/** A panel's way in: it springs from a little smaller, or from the side, as it fades in. Only drawing changes. */
@Composable
private fun Modifier.arrives(fromSide: Boolean): Modifier {
    val at = remember { androidx.compose.animation.core.Animatable(0f) }
    androidx.compose.runtime.LaunchedEffect(Unit) { at.animateTo(1f, androidx.compose.animation.core.spring(dampingRatio = 0.78f, stiffness = 420f)) }
    return graphicsLayer {
        alpha = (at.value * 1.6f).coerceIn(0f, 1f)
        if (fromSide) translationX = (1f - at.value) * 72.dp.toPx()
        else { val s = 0.9f + 0.1f * at.value; scaleX = s; scaleY = s; translationY = (1f - at.value) * 22.dp.toPx() }
    }
}

@Composable
private fun SidePanel(onDismiss: () -> Unit, content: @Composable ColumnScope.() -> Unit) {
    val tv = LocalTelevision.current
    androidx.compose.ui.window.Dialog(onDismiss, androidx.compose.ui.window.DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
        Box(
            Modifier.fillMaxSize().pointerInput(Unit) { detectTapGestures { onDismiss() } }
                .windowInsetsPadding(WindowInsets.safeDrawing).padding(horizontal = if (tv) 24.dp else 12.dp, vertical = if (tv) 18.dp else 12.dp),
            contentAlignment = Alignment.CenterEnd,
        ) {
            OnPanel {
                // A tap on the panel itself doesn't close it.
                Column(Modifier.arrives(true).widthIn(max = 420.dp).fillMaxWidth().panel(PanelShape).pointerInput(Unit) { detectTapGestures { } }.remoteLands().padding(top = 18.dp, bottom = 10.dp)) { content() }
            }
        }
    }
}

/** The app's dialog: a floating panel whose answers are two wide buttons. Put [PanelButton]s in the slots. */
@Composable
fun GlassDialog(
    onDismissRequest: () -> Unit,
    confirmButton: @Composable () -> Unit,
    dismissButton: (@Composable () -> Unit)? = null,
    title: (@Composable () -> Unit)? = null,
    text: (@Composable () -> Unit)? = null,
) {
    androidx.compose.ui.window.Dialog(onDismissRequest, androidx.compose.ui.window.DialogProperties(usePlatformDefaultWidth = false)) {
        OnPanel {
            Column(Modifier.arrives(false).padding(horizontal = 24.dp, vertical = 16.dp).widthIn(max = 420.dp).fillMaxWidth().panel(PanelShape).remoteLands().padding(22.dp)) {
                if (title != null) Box(Modifier.semantics { heading() }) {
                    androidx.compose.material3.ProvideTextStyle(MaterialTheme.typography.titleLarge.copy(fontWeight = androidx.compose.ui.text.font.FontWeight.Bold)) { title() }
                }
                if (text != null) Box(Modifier.padding(top = 10.dp).weight(1f, fill = false).verticalScroll(rememberScrollState())) {
                    androidx.compose.runtime.CompositionLocalProvider(androidx.compose.material3.LocalContentColor provides MaterialTheme.colorScheme.onSurfaceVariant) {
                        androidx.compose.material3.ProvideTextStyle(MaterialTheme.typography.bodyLarge) { text() }
                    }
                }
                Row(Modifier.padding(top = 22.dp).fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    if (dismissButton != null) Box(Modifier.weight(1f)) { dismissButton() }
                    Box(Modifier.weight(1f), propagateMinConstraints = true) { confirmButton() }
                }
            }
        }
    }
}

/** An answer in a dialog: [main] is filled with the accent, or with red where something goes for good. */
@Composable
fun PanelButton(onClick: () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true, main: Boolean = false, danger: Boolean = false, content: @Composable () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    val glow = StreamTubeTheme.extra.glow
    val fill = when {
        danger -> androidx.compose.ui.graphics.SolidColor(scheme.error)
        main -> Brush.linearGradient(glow)
        else -> androidx.compose.ui.graphics.SolidColor(scheme.onSurface.copy(alpha = 0.10f))
    }
    val ink = if (danger) scheme.onError else if (main) scheme.onPrimary else scheme.onSurface
    Box(
        modifier.graphicsLayer { alpha = if (enabled) 1f else 0.4f }.pressable(onClick = onClick, enabled = enabled, sink = 0.95f, corner = 24.dp)
            .clip(androidx.compose.foundation.shape.CircleShape).background(fill).fillMaxWidth().heightIn(min = 48.dp).padding(horizontal = 14.dp, vertical = 8.dp),
        contentAlignment = Alignment.Center,
    ) {
        androidx.compose.runtime.CompositionLocalProvider(androidx.compose.material3.LocalContentColor provides ink) {
            androidx.compose.material3.ProvideTextStyle(MaterialTheme.typography.titleSmall.copy(textAlign = androidx.compose.ui.text.style.TextAlign.Center)) { content() }
        }
    }
}

/** A small panel beside what opened it. */
@Composable
fun GlassMenu(expanded: Boolean, onDismissRequest: () -> Unit, modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    val shape = androidx.compose.foundation.shape.RoundedCornerShape(22.dp)
    OnPanel {
        DropdownMenu(
            expanded, onDismissRequest, Modifier.panel(shape).then(modifier),
            shape = shape, containerColor = Color.Transparent, tonalElevation = 0.dp, shadowElevation = 0.dp, content = content,
        )
    }
}

/** One of several: every choice is a wide row, the chosen one lit in the accent. */
@Composable
fun ChoicePanel(title: String, note: String?, options: List<String>, notes: List<String>?, selected: Int, onDismiss: () -> Unit, onSelect: (Int) -> Unit) {
    val glow = StreamTubeTheme.extra.glow
    val rows = androidx.compose.foundation.lazy.rememberLazyListState((selected - 2).coerceAtLeast(0))
    GlassSheet(onDismiss, rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        androidx.compose.material3.Text(title, Modifier.padding(horizontal = 22.dp).semantics { heading() }, style = MaterialTheme.typography.titleLarge, fontWeight = androidx.compose.ui.text.font.FontWeight.Bold)
        if (note != null) androidx.compose.material3.Text(note, Modifier.padding(start = 22.dp, end = 22.dp, top = 4.dp), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        androidx.compose.foundation.lazy.LazyColumn(
            Modifier.weight(1f, fill = false).selectableGroup(), state = rows,
            contentPadding = androidx.compose.foundation.layout.PaddingValues(start = 12.dp, end = 12.dp, top = 14.dp, bottom = 12.dp), verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            items(options.size) { i ->
                val on = i == selected
                val shape = androidx.compose.foundation.shape.RoundedCornerShape(20.dp)
                val ink = MaterialTheme.colorScheme.onSurface
                Row(
                    Modifier.fillMaxWidth().pressable(onClick = { onSelect(i) }, sink = 0.975f, corner = 20.dp).semantics(mergeDescendants = true) { this.selected = on; role = androidx.compose.ui.semantics.Role.RadioButton }.clip(shape)
                        .background(if (on) Brush.linearGradient(glow.map { it.copy(alpha = 0.24f) }) else androidx.compose.ui.graphics.SolidColor(ink.copy(alpha = 0.05f)))
                        .then(if (on) Modifier.border(1.5.dp, Brush.linearGradient(glow), shape) else Modifier)
                        .heightIn(min = 56.dp).padding(horizontal = 16.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(Modifier.weight(1f)) {
                        androidx.compose.material3.Text(options[i], style = MaterialTheme.typography.titleSmall, fontWeight = if (on) androidx.compose.ui.text.font.FontWeight.Bold else androidx.compose.ui.text.font.FontWeight.Medium)
                        notes?.getOrNull(i)?.let { androidx.compose.material3.Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
                    }
                    Box(
                        Modifier.padding(start = 12.dp).size(24.dp).clip(androidx.compose.foundation.shape.CircleShape)
                            .then(if (on) Modifier.background(Brush.linearGradient(glow)) else Modifier.border(1.5.dp, ink.copy(alpha = 0.3f), androidx.compose.foundation.shape.CircleShape)),
                        contentAlignment = Alignment.Center,
                    ) { if (on) androidx.compose.material3.Icon(androidx.compose.material.icons.Icons.Rounded.Check, null, Modifier.size(16.dp), tint = MaterialTheme.colorScheme.onPrimary) }
                }
            }
        }
    }
}

/** The short message at the foot of the screen: a small panel, with its action as a lit pill. */
@Composable
fun MessagePanel(message: String, action: String?, modifier: Modifier = Modifier, onAction: () -> Unit) {
    val shape = androidx.compose.foundation.shape.RoundedCornerShape(24.dp)
    OnPanel {
        Row(modifier.padding(horizontal = 14.dp).widthIn(max = 520.dp).panel(shape).heightIn(min = 48.dp).padding(start = 18.dp, end = if (action != null) 7.dp else 18.dp, top = 7.dp, bottom = 7.dp), verticalAlignment = Alignment.CenterVertically) {
            androidx.compose.material3.Text(message, Modifier.weight(1f, fill = false), style = MaterialTheme.typography.bodyMedium, fontWeight = androidx.compose.ui.text.font.FontWeight.Medium, maxLines = 3, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
            if (action != null) Box(
                Modifier.padding(start = 14.dp).pressable(onClick = onAction, sink = 0.94f, corner = 18.dp).clip(androidx.compose.foundation.shape.CircleShape)
                    .background(Brush.linearGradient(StreamTubeTheme.extra.glow)).heightIn(min = 36.dp).padding(horizontal = 16.dp),
                contentAlignment = Alignment.Center,
            ) { androidx.compose.material3.Text(action, color = MaterialTheme.colorScheme.onPrimary, style = MaterialTheme.typography.labelLarge, fontWeight = androidx.compose.ui.text.font.FontWeight.Bold) }
        }
    }
}

/** The soft light in the accent colour at the top of a page, which gives the glass something to show. */
@Composable
fun Modifier.pageLight(): Modifier {
    val s = LocalSettings.current
    if (!s.glassTheme) return this
    val glow = StreamTubeTheme.extra.glow
    val strength = when (s.glassLook) { "clear" -> 0.15f; "solid" -> 0.05f; else -> 0.09f }
    return drawWithCache {
        // By width alone, so a header paints the same light as the page it lies on.
        val left = Brush.radialGradient(listOf(glow.first().copy(alpha = strength), Color.Transparent), androidx.compose.ui.geometry.Offset(size.width * 0.1f, 0f), size.width * 0.8f)
        val right = Brush.radialGradient(listOf(glow.last().copy(alpha = strength * 0.7f), Color.Transparent), androidx.compose.ui.geometry.Offset(size.width, 0f), size.width * 0.6f)
        onDrawBehind { drawRect(left); drawRect(right) }
    }
}

/** On a TV, what has just opened takes the remote. */
@Composable
fun Modifier.remoteLands(): Modifier {
    if (!LocalTelevision.current) return this
    val focus = remember { androidx.compose.ui.focus.FocusRequester() }
    androidx.compose.runtime.LaunchedEffect(Unit) {
        repeat(10) { kotlinx.coroutines.delay(100); if (runCatching { focus.requestFocus() }.getOrDefault(false)) return@LaunchedEffect }
    }
    return focusRequester(focus).focusGroup()
}
