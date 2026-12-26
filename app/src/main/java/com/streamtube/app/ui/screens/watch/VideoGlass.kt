package com.streamtube.app.ui.screens.watch

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.FastForward
import androidx.compose.material.icons.rounded.FastRewind
import androidx.compose.material.icons.rounded.Forward10
import androidx.compose.material.icons.rounded.Forward30
import androidx.compose.material.icons.rounded.Forward5
import androidx.compose.material.icons.rounded.Replay10
import androidx.compose.material.icons.rounded.Replay30
import androidx.compose.material.icons.rounded.Replay5
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.streamtube.app.ui.components.pressScale

private val Rim = Brush.linearGradient(0f to Color(0xB3FFFFFF), 0.3f to Color(0x33FFFFFF), 0.7f to Color(0x1FFFFFFF), 1f to Color(0x66FFFFFF))
private val Sheen = Brush.verticalGradient(0f to Color(0x3DFFFFFF), 0.22f to Color(0x12FFFFFF), 0.5f to Color(0x00FFFFFF), 0.8f to Color(0x14000000), 1f to Color(0x1FFFFFFF))

/** The dark of the glass: enough for white icons, or for writing, over a white picture. See GlassTest. */
internal fun videoTint(look: String, writing: Boolean) = when (look) { "clear" -> if (writing) 0.60f else 0.46f; "solid" -> 0.82f; else -> if (writing) 0.64f else 0.52f }
internal val VideoGlassBase = Color(0xFF080D18)

/**
 * Clear glass over the video, with the depth of a real bead: light from above on its shoulder, a dark waist,
 * a faint glow at its foot. The picture shows through as it is. Nothing is blurred, because a blur of a
 * moving picture is made anew for every frame and costs more than the video itself.
 */
@Composable
internal fun Modifier.videoGlass(shape: Shape, writing: Boolean = false): Modifier {
    val look = com.streamtube.app.ui.LocalSettings.current.glassLook
    val body = remember(look, writing) { VideoGlassBase.copy(alpha = videoTint(look, writing)) }
    return clip(shape).background(body).background(Sheen).border(0.8.dp, Rim, shape)
}

/** A round control of clear glass. Without [glass] only the icon shows, for those that share one pane. */
@Composable
internal fun GlassButton(
    icon: ImageVector, desc: String, size: Dp, enabled: Boolean = true, glass: Boolean = true, tint: Color = Color.White,
    /** How large the glass is; what can be touched is [size]. */
    bead: Dp = size, onClick: () -> Unit,
) {
    val source = remember { MutableInteractionSource() }
    Box(
        Modifier.size(size).pressScale(source, 0.90f)
            .clickable(interactionSource = source, indication = androidx.compose.material3.ripple(bounded = false, radius = bead / 2, color = Color.White), enabled = enabled, role = androidx.compose.ui.semantics.Role.Button, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        if (glass) Box(Modifier.size(bead).videoGlass(CircleShape))
        val strength = if (enabled) tint.alpha else 0.35f
        Icon(icon, desc, tint = tint.copy(alpha = strength), modifier = Modifier.size(bead * 0.56f))
    }
}

internal fun seekIcon(seconds: Int, forward: Boolean): ImageVector = when (seconds) {
    5 -> if (forward) Icons.Rounded.Forward5 else Icons.Rounded.Replay5
    10 -> if (forward) Icons.Rounded.Forward10 else Icons.Rounded.Replay10
    30 -> if (forward) Icons.Rounded.Forward30 else Icons.Rounded.Replay30
    else -> if (forward) Icons.Rounded.FastForward else Icons.Rounded.FastRewind
}

/** Brightness or volume while swiping: an upright glass capsule that fills up. */
@Composable
internal fun LevelCapsule(icon: ImageVector, level: Float, modifier: Modifier = Modifier) {
    Column(
        modifier.width(46.dp).videoGlass(RoundedCornerShape(23.dp)).padding(vertical = 14.dp),
        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Box(Modifier.width(8.dp).height(110.dp).clip(CircleShape).background(Color.White.copy(alpha = 0.25f)), contentAlignment = Alignment.BottomCenter) {
            Box(Modifier.fillMaxWidth().fillMaxHeight(level.coerceIn(0f, 1f)).clip(CircleShape).background(Color.White))
        }
        Icon(icon, null, tint = Color.White, modifier = Modifier.size(20.dp))
    }
}
