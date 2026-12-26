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

/** How many panes lie on the video now: without one it is not recorded for the blur. */
internal val LocalVideoPanes = androidx.compose.runtime.staticCompositionLocalOf<androidx.compose.runtime.MutableIntState?> { null }

private val Rim = Brush.linearGradient(0f to Color(0x91FFFFFF), 0.35f to Color(0x26FFFFFF), 0.7f to Color(0x1AFFFFFF), 1f to Color(0x4DFFFFFF))
private val Sheen = Brush.verticalGradient(0f to Color(0x18FFFFFF), 0.42f to Color(0x04FFFFFF), 0.85f to Color(0x10000000), 1f to Color(0x0FFFFFFF))

/** Clear dark glass over the video. The tint alone keeps white icons readable over a white picture. */
@Composable
internal fun Modifier.videoGlass(shape: Shape): Modifier {
    val state = LocalVideoGlass.current
    val panes = LocalVideoPanes.current
    if (state != null && panes != null) androidx.compose.runtime.DisposableEffect(panes) { panes.intValue++; onDispose { panes.intValue-- } }
    // The look changes how much of the picture shows; white stays readable on the clearest over a white one.
    val own = when (com.streamtube.app.ui.LocalSettings.current.glassLook) { "clear" -> 0x85; "solid" -> 0xDB; else -> 0xA0 }
    val filled = if (state == null) clip(shape).background(Color(0xA50B101A)) else clip(shape).background(Color.Black.copy(alpha = 0.3f)).hazeEffect(state) {
        blurRadius = 16.dp
        noiseFactor = 0f
        // A third of the size is plenty for a blur, and keeps the video smooth.
        inputScale = HazeInputScale.Fixed(0.30f)
        backgroundColor = Color.Black
        tints = listOf(HazeTint(Color(0x08, 0x0D, 0x18, own)))
        fallbackTint = HazeTint(Color(0xA50B101A))
    }
    return filled.background(Sheen).border(0.8.dp, Rim, shape)
}

/** A round control of clear glass. Without [glass] only the icon shows, for those that share one pane. */
@Composable
internal fun GlassButton(icon: ImageVector, desc: String, size: Dp, enabled: Boolean = true, glass: Boolean = true, tint: Color = Color.White, onClick: () -> Unit) {
    val source = remember { MutableInteractionSource() }
    Box(
        Modifier.size(size).pressScale(source, 0.94f).then(if (glass) Modifier.videoGlass(CircleShape) else Modifier.clip(CircleShape))
            .clickable(interactionSource = source, indication = androidx.compose.material3.ripple(color = Color.White), enabled = enabled, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        val strength = if (enabled) tint.alpha else 0.35f
        Icon(icon, desc, tint = tint.copy(alpha = strength), modifier = Modifier.size(size * 0.53f))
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
