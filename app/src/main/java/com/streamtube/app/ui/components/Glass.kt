package com.streamtube.app.ui.components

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

/** How frosted glass looks. The tint is strong enough for text to stay readable over any picture. */
object GlassLook {
    const val TINT = 0.78f

    /** Grey text is lifted towards the main colour: the usual grey would sink into a bright picture. */
    fun secondaryText(dark: Boolean) = if (dark) Color(0xFFD0D0D0) else Color(0xFF3A3A3A)
}

/** Frosted glass in [shape] over whatever [state] sees, with a lit upper rim. */
@Composable
fun Modifier.glass(state: HazeState, shape: Shape, tint: Float = GlassLook.TINT): Modifier {
    val base = MaterialTheme.colorScheme.surfaceContainer
    val rim = MaterialTheme.colorScheme.onSurface
    return clip(shape)
        .hazeEffect(state) {
            blurRadius = 32.dp
            noiseFactor = 0.03f
            backgroundColor = base
            tints = listOf(HazeTint(base.copy(alpha = tint)))
            // Before Android 12 there is no blur, so the glass is nearly solid.
            fallbackTint = HazeTint(base.copy(alpha = 0.96f))
        }
        .border(1.dp, Brush.verticalGradient(listOf(rim.copy(alpha = 0.24f), rim.copy(alpha = 0.04f))), shape)
}

/** Text colours for things written on glass. */
@Composable
private fun OnGlass(content: @Composable () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    MaterialTheme(
        colorScheme = scheme.copy(onSurfaceVariant = GlassLook.secondaryText(scheme.background.luminance() < 0.5f)),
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
            Column(Modifier.fillMaxWidth().glass(state, BottomSheetDefaults.ExpandedShape).windowInsetsPadding(insets)) {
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
