package com.streamtube.app.ui.components

import android.graphics.RenderEffect
import android.graphics.RuntimeShader
import android.os.Build
import androidx.annotation.RequiresApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.asComposeRenderEffect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.streamtube.app.ui.LocalSettings
import com.streamtube.app.ui.theme.StreamTubeTheme
import dev.chrisbanes.haze.HazeState
import dev.chrisbanes.haze.HazeTint
import dev.chrisbanes.haze.hazeEffect

/**
 * Bends the picture under a pane towards its edge, parts its colours a little there, and lights the rim,
 * as thick glass does. It works on the pane's own small, already blurred picture, so it costs one more
 * pass over that and nothing else.
 */
internal const val LENS = """
uniform shader content;
uniform float2 size;
uniform float radius;
uniform float rim;
uniform float bend;
uniform float dark;

float box(float2 p, float2 b, float r) {
    float2 q = abs(p) - b + r;
    return min(max(q.x, q.y), 0.0) + length(max(q, float2(0.0))) - r;
}

half4 main(float2 at) {
    float2 b = size * 0.5;
    float2 p = at - b;
    float d = box(p, b, radius);
    float slope = 1.0 - clamp(-d / rim, 0.0, 1.0);
    float2 e = float2(1.0, 0.0);
    float2 n = float2(box(p + e.xy, b, radius) - box(p - e.xy, b, radius), box(p + e.yx, b, radius) - box(p - e.yx, b, radius));
    n = n / max(length(n), 0.0001);
    float lift = 1.0 - sqrt(max(1.0 - slope * slope, 0.0));
    float2 by = -n * lift * bend;
    half4 c = content.eval(clamp(at + by, float2(0.5), size - 0.5));
    c.r = content.eval(clamp(at + by * 1.10, float2(0.5), size - 0.5)).r;
    c.b = content.eval(clamp(at + by * 0.90, float2(0.5), size - 0.5)).b;
    float edge = smoothstep(0.80, 1.0, slope);
    float lit = pow(abs(dot(n, normalize(float2(-0.55, -0.85)))), 2.5);
    c.rgb += half3(edge * (0.05 + 0.26 * lit) * mix(0.6, 1.0, dark));
    return half4(clamp(c.rgb, half3(0.0), half3(c.a)), c.a);
}
"""

@RequiresApi(33)
internal fun lensEffect(width: Float, height: Float, radius: Float, density: Float, dark: Boolean, s: RuntimeShader = RuntimeShader(LENS)): RenderEffect {
    s.setFloatUniform("size", width, height)
    s.setFloatUniform("radius", radius.coerceAtMost(minOf(width, height) / 2))
    s.setFloatUniform("rim", 22f * density)
    s.setFloatUniform("bend", 34f * density)
    s.setFloatUniform("dark", if (dark) 1f else 0f)
    return RenderEffect.createRuntimeShaderEffect(s, "content")
}

/** How much of its own colour the clear glass has: enough for white or black writing over any picture, see GlassTest. */
internal fun liquidTint(look: String, writing: Boolean = true) = if (writing) when (look) { "clear" -> 0.76f; "solid" -> 0.90f; else -> 0.80f }
    // Large marks alone need less behind them than words do, so the page shows through far more.
    else when (look) { "clear" -> 0.52f; "solid" -> 0.82f; else -> 0.60f }

/** The chosen place in a bar: a veil of the text colour and one of the accent, which fades towards the foot. */
internal fun beadInk() = 0.06f
internal fun beadAccent(dark: Boolean) = if (dark) 0.16f else 0.14f

internal fun liquidBase(dark: Boolean) = if (dark) Color(0xFF15161B) else Color(0xFFF7F7FA)

/** One pane of clear glass over what [state] sees. Only the glass: what stands on it is drawn on top, unbent. */
@Composable
fun LiquidPane(state: HazeState, shape: Shape, corner: Dp, modifier: Modifier = Modifier, sees: Boolean = true, writing: Boolean = true) {
    val look = LocalSettings.current.glassLook
    val dark = MaterialTheme.colorScheme.background.luminance() < 0.5f
    val accent = StreamTubeTheme.extra.glow.last()
    // Android 13 brought the shaders. A driver that refuses this one gets the plain frosted glass.
    val lens = remember(dark) { if (Build.VERSION.SDK_INT >= 33) Lens(dark) else null }
    val base = liquidBase(dark)
    val rim = remember(dark, accent, lens) {
        if (dark) Brush.linearGradient(listOf(Color.White.copy(alpha = 0.34f), Color.White.copy(alpha = 0.08f), Color.White.copy(alpha = 0.06f), Color.White.copy(alpha = 0.22f)))
        else Brush.linearGradient(listOf(Color.White, Color.Black.copy(alpha = 0.08f), Color.Black.copy(alpha = 0.06f), Color.White.copy(alpha = 0.9f)))
    }
    Box(modifier.border(0.8.dp, rim, shape).clip(shape)) {
        if (!sees) Box(Modifier.matchParentSize().background(base))
        else Box(
            Modifier.matchParentSize()
                .graphicsLayer {
                    if (lens != null && Build.VERSION.SDK_INT >= 33) renderEffect = lens.at(size.width, size.height, corner.toPx(), density)
                }
                .hazeEffect(state) {
                    blurRadius = if (writing) 7.dp else 5.dp
                    noiseFactor = 0f
                    inputScale = dev.chrisbanes.haze.HazeInputScale.Fixed(0.5f)
                    backgroundColor = base
                    tints = listOf(HazeTint(base.copy(alpha = liquidTint(look, writing))))
                    fallbackTint = HazeTint(base.copy(alpha = 0.95f))
                },
        )
        Box(Modifier.matchParentSize().background(Brush.verticalGradient(0f to Color.White.copy(alpha = if (dark) 0.07f else 0.5f), 0.5f to Color.Transparent)))
    }
}

/** Keeps the effect of one pane, made anew only when the pane changes its size. */
@RequiresApi(33)
private class Lens(private val dark: Boolean) {
    // A dock resize changes the uniforms, never the program. Avoid a compilation per animation frame.
    private val shader by lazy { runCatching { RuntimeShader(LENS) }.getOrNull() }
    private var width = -1f
    private var height = -1f
    private var radius = -1f
    private var scale = -1f
    private var made: androidx.compose.ui.graphics.RenderEffect? = null

    fun at(w: Float, h: Float, r: Float, density: Float): androidx.compose.ui.graphics.RenderEffect? {
        if (w < 1f || h < 1f) return null
        val program = shader ?: return null
        if (w != width || h != height || r != radius || density != scale) {
            width = w
            height = h
            radius = r
            scale = density
            made = runCatching { lensEffect(w, h, r, density, dark, program).asComposeRenderEffect() }.getOrNull()
        }
        return made
    }
}

/** Clear glass on the page itself, where nothing moves behind it: a light body and the same rim, without a blur. */
@Composable
fun Modifier.capsule(shape: Shape = androidx.compose.foundation.shape.CircleShape): Modifier {
    val dark = MaterialTheme.colorScheme.background.luminance() < 0.5f
    val ink = if (dark) Color.White else Color.Black
    val body = remember(dark) { Brush.verticalGradient(listOf(ink.copy(alpha = if (dark) 0.13f else 0.05f), ink.copy(alpha = if (dark) 0.07f else 0.03f))) }
    val rim = remember(dark) { Brush.linearGradient(listOf(ink.copy(alpha = if (dark) 0.30f else 0.14f), ink.copy(alpha = 0.06f), ink.copy(alpha = if (dark) 0.18f else 0.10f))) }
    return clip(shape).background(body).border(0.8.dp, rim, shape)
}
