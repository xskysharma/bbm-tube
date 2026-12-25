package com.streamtube.app.ui.components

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
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AlertDialogDefaults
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
    val dark = MaterialTheme.colorScheme.background.luminance() < 0.5f
    val glow = StreamTubeTheme.extra.glow
    val light = Color.White.copy(alpha = GlassLook.sheen(dark))
    val own = if (blurs) GlassLook.tint(look) else 0.94f
    val filled = if (blurs) clip(shape).hazeEffect(state) {
        blurRadius = if (look == "clear") 26.dp else 36.dp
        noiseFactor = 0.04f
        backgroundColor = base
        tints = listOf(HazeTint(base.copy(alpha = own)), HazeTint(glow.first().copy(alpha = GlassLook.accent(look))))
        // Before Android 12 there is no blur, so the glass is nearly solid.
        fallbackTint = HazeTint(base.copy(alpha = 0.96f))
    } else clip(shape).background(base.copy(alpha = own)).background(Brush.linearGradient(glow.map { it.copy(alpha = 0.10f) }))
    return filled.drawWithCache {
        val sheen = Brush.verticalGradient(listOf(light, Color.Transparent), endY = minOf(size.height, 160.dp.toPx()))
        onDrawBehind { drawRect(sheen) }
    }.border(1.dp, glassRim(dark, glow.last()), shape)
}

/** The lit edge: bright where the light comes from, faint along the sides, a glint of the accent opposite. */
fun glassRim(dark: Boolean, accent: Color): Brush = Brush.linearGradient(
    0f to Color.White.copy(alpha = if (dark) 0.42f else 0.95f),
    0.32f to (if (dark) Color.White else Color.Black).copy(alpha = 0.08f),
    0.70f to (if (dark) Color.White else Color.Black).copy(alpha = 0.06f),
    1f to accent.copy(alpha = 0.45f),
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

/** Material's bottom sheet, of glass when the glass theme is on. */
@Composable
fun GlassSheet(
    onDismissRequest: () -> Unit,
    sheetState: SheetState = rememberModalBottomSheetState(),
    sheetMaxWidth: Dp = BottomSheetDefaults.SheetMaxWidth,
    dragHandle: (@Composable () -> Unit)? = { BottomSheetDefaults.DragHandle() },
    content: @Composable ColumnScope.() -> Unit,
) {
    val state = LocalGlass.current
    if (state == null) {
        ModalBottomSheet(onDismissRequest, sheetState = sheetState, sheetMaxWidth = sheetMaxWidth, dragHandle = dragHandle, content = content)
        return
    }
    ModalBottomSheet(
        onDismissRequest, sheetState = sheetState, sheetMaxWidth = sheetMaxWidth, dragHandle = null,
        containerColor = Color.Transparent, contentColor = MaterialTheme.colorScheme.onSurface,
        contentWindowInsets = { WindowInsets(0, 0, 0, 0) },
    ) {
        val insets = BottomSheetDefaults.windowInsets
        OnGlass {
            Column(Modifier.fillMaxWidth().glass(state, BottomSheetDefaults.ExpandedShape).windowInsetsPadding(insets).remoteLands()) {
                dragHandle?.let { Box(Modifier.align(Alignment.CenterHorizontally)) { it() } }
                content()
            }
        }
    }
}

/** Material's dialog, of glass when the glass theme is on. */
@Composable
fun GlassDialog(
    onDismissRequest: () -> Unit,
    confirmButton: @Composable () -> Unit,
    dismissButton: (@Composable () -> Unit)? = null,
    title: (@Composable () -> Unit)? = null,
    text: (@Composable () -> Unit)? = null,
) {
    val state = LocalGlass.current
    if (state == null) AlertDialog(onDismissRequest, confirmButton, dismissButton = dismissButton, title = title, text = text)
    else OnGlass {
        AlertDialog(
            onDismissRequest, confirmButton, Modifier.glass(state, AlertDialogDefaults.shape), dismissButton,
            title = title, text = text, containerColor = Color.Transparent, tonalElevation = 0.dp,
        )
    }
}

/** Material's drop-down menu, of glass when the glass theme is on. */
@Composable
fun GlassMenu(expanded: Boolean, onDismissRequest: () -> Unit, modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    val state = LocalGlass.current
    val shape = MaterialTheme.shapes.medium
    if (state == null) DropdownMenu(expanded, onDismissRequest, modifier, shape = shape, containerColor = MaterialTheme.colorScheme.surfaceContainerHigh, content = content)
    else OnGlass {
        DropdownMenu(
            expanded, onDismissRequest, Modifier.glass(state, shape).then(modifier),
            shape = shape, containerColor = Color.Transparent, tonalElevation = 0.dp, shadowElevation = 0.dp, content = content,
        )
    }
}

/** The soft light in the accent colour at the top of a page, which gives the glass something to show. */
@Composable
fun Modifier.pageLight(): Modifier {
    val s = LocalSettings.current
    if (!s.glassTheme) return this
    val glow = StreamTubeTheme.extra.glow
    val strength = when (s.glassLook) { "clear" -> 0.24f; "solid" -> 0.10f; else -> 0.17f }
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
