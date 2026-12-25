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
import androidx.compose.runtime.compositionLocalOf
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
import dev.chrisbanes.haze.HazeInputScale
import dev.chrisbanes.haze.HazeState
import dev.chrisbanes.haze.HazeTint
import dev.chrisbanes.haze.hazeEffect

/** The running video, for controls that blur it; null where there is no blur (before Android 12, or glass turned off). */
val LocalVideoGlass = compositionLocalOf<HazeState?> { null }

private val Rim = Brush.linearGradient(0f to Color(0xB3FFFFFF), 0.35f to Color(0x1FFFFFFF), 0.7f to Color(0x17FFFFFF), 1f to Color(0x66FFFFFF))
private val ControlDepth = Brush.verticalGradient(listOf(Color(0x76232A39), Color(0x98090C14)))
private val Sheen = Brush.verticalGradient(0f to Color(0x24FFFFFF), 0.5f to Color(0x0AFFFFFF), 1f to Color.Transparent)

/** Clear dark glass over the video. The tint alone keeps white icons readable over a white picture. */
@Composable
internal fun Modifier.videoGlass(shape: Shape): Modifier {
    val state = LocalVideoGlass.current
    // The look changes how much of the picture shows; white stays readable on the clearest over a white one.
    val own = when (com.streamtube.app.ui.LocalSettings.current.glassLook) { "clear" -> 0x80; "solid" -> 0xB8; else -> 0x99 }
    val filled = if (state == null) clip(shape).background(Color(0xBD121317)) else clip(shape).background(Color.Black.copy(alpha = 0.3f)).hazeEffect(state) {
        blurRadius = 22.dp
        noiseFactor = 0f
        // A third of the size is plenty for a blur, and keeps the video smooth.
        inputScale = HazeInputScale.Fixed(0.33f)
        backgroundColor = Color.Black
        tints = listOf(HazeTint(Color(0x0C, 0x0D, 0x10, own)))
        fallbackTint = HazeTint(Color(0xBD121317))
    }
    return filled.background(Sheen).border(0.8.dp, Rim, shape)
}

/** A round control. Without [glass] only the icon shows, for the lesser ones. */
@Composable
internal fun GlassButton(icon: ImageVector, desc: String, size: Dp, enabled: Boolean = true, glass: Boolean = true, tint: Color = Color.White, onClick: () -> Unit) {
    val source = remember { MutableInteractionSource() }
    Box(
        Modifier.size(size).pressScale(source, 0.94f).then(if (glass) Modifier.videoGlass(CircleShape) else Modifier.clip(CircleShape)
            .background(ControlDepth)
            .border(0.75.dp, Rim, CircleShape))
            .clickable(interactionSource = source, indication = androidx.compose.material3.ripple(color = Color.White), enabled = enabled, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        val strength = if (enabled) tint.alpha else 0.35f
        if (glass) Icon(icon, desc, tint = tint.copy(alpha = strength), modifier = Modifier.size(size * 0.56f))
        else com.streamtube.app.ui.components.LitIcon(icon, desc, size * 0.57f, alpha = strength)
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
