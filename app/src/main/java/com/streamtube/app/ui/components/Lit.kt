package com.streamtube.app.ui.components

import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.streamtube.app.ui.theme.StreamTubeTheme

/** A fine ring just inside the main button, which fills with white as the video plays. [played] is read while drawing only. */
fun Modifier.playRing(played: () -> Float): Modifier = drawWithCache {
    val line = Stroke(2.2.dp.toPx(), cap = androidx.compose.ui.graphics.StrokeCap.Round)
    val inset = 3.6.dp.toPx()
    val box = Size(size.width - inset * 2, size.height - inset * 2)
    onDrawBehind {
        val part = played().coerceIn(0f, 1f)
        if (part > 0f) drawArc(Color.White.copy(alpha = 0.9f), -90f, 360f * part, false, Offset(inset, inset), box, style = line)
    }
}

/**
 * Gives a pill or card body: light along its upper edge, shade along its lower one, and a second fine
 * stroke just inside. Drawn over the pill's own colour.
 */
@Composable
fun Modifier.raised(corner: Dp): Modifier {
    val dark = StreamTubeTheme.extra.isDark
    return drawWithCache {
        val r = CornerRadius(corner.toPx())
        val one = 1.dp.toPx()
        val gap = 2.5.dp.toPx()
        val body = Brush.verticalGradient(listOf(Color.White.copy(alpha = if (dark) 0.075f else 0.55f), Color.Transparent, Color.Black.copy(alpha = if (dark) 0.16f else 0.035f)))
        val outer = Brush.verticalGradient(listOf(Color.White.copy(alpha = if (dark) 0.30f else 1f), (if (dark) Color.White else Color.Black).copy(alpha = if (dark) 0.07f else 0.10f), if (dark) Color.Black.copy(alpha = 0.55f) else Color.Black.copy(alpha = 0.16f)))
        val inner = Brush.verticalGradient(listOf((if (dark) Color.White else Color.Black).copy(alpha = if (dark) 0.02f else 0.02f), (if (dark) Color.White else Color.Black).copy(alpha = if (dark) 0.11f else 0.08f)))
        val line = Stroke(one)
        onDrawBehind {
            drawRoundRect(body, Offset.Zero, size, r)
            drawRoundRect(outer, Offset(one / 2, one / 2), Size(size.width - one, size.height - one), r, style = line)
            if (size.minDimension > gap * 4) drawRoundRect(inner, Offset(gap, gap), Size(size.width - gap * 2, size.height - gap * 2), CornerRadius((corner.toPx() - gap).coerceAtLeast(0f)), style = line)
        }
    }
}
