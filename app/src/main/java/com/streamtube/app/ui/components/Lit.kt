package com.streamtube.app.ui.components

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.layer.CompositingStrategy
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.rememberVectorPainter
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.streamtube.app.ui.theme.StreamTubeTheme

private val AROUND = List(12) { i -> (Math.PI * 2 * i / 12).let { Offset(kotlin.math.cos(it).toFloat(), kotlin.math.sin(it).toFloat()) } }

/**
 * An icon with body, for use straight on a moving picture. It has two strokes: a dark one that keeps it
 * readable over any picture, and one in the accent colour along its lower right side, like the edge of
 * something solid. Its face is lit from above. It is painted once and then only copied, so a video under
 * it costs nothing extra.
 */
@Composable
fun LitIcon(icon: ImageVector, desc: String?, size: Dp, modifier: Modifier = Modifier, alpha: Float = 1f, mirrored: Boolean = false) {
    val painter = rememberVectorPainter(icon)
    val glow = StreamTubeTheme.extra.glow
    val flip = mirrored != (icon.autoMirror && LocalLayoutDirection.current == LayoutDirection.Rtl)
    Box(
        modifier.size(size).then(if (desc != null) Modifier.semantics { contentDescription = desc; role = Role.Image } else Modifier).drawWithCache {
            val pad = 4.dp.toPx()
            val face = this.size
            val whole = Size(face.width + pad * 2, face.height + pad * 2)
            val picture = obtainGraphicsLayer()
            val lit = obtainGraphicsLayer()
            fun androidx.compose.ui.graphics.drawscope.DrawScope.shape(at: Offset, color: Color, a: Float = 1f) = translate(pad + at.x, pad + at.y) {
                val paint: androidx.compose.ui.graphics.drawscope.DrawScope.() -> Unit = { with(painter) { draw(face, a, ColorFilter.tint(color)) } }
                if (flip) with(drawContext) {
                    canvas.save(); transform.scale(-1f, 1f, Offset(face.width / 2, face.height / 2)); paint(); canvas.restore()
                } else paint()
            }
            val area = IntSize(kotlin.math.ceil(whole.width).toInt(), kotlin.math.ceil(whole.height).toInt())
            lit.compositingStrategy = CompositingStrategy.Offscreen
            lit.record(size = area) {
                shape(Offset.Zero, Color.White)
                drawRect(Brush.verticalGradient(0.35f to Color.White, 1f to Color(0xFFCDD5E6), startY = pad, endY = pad + face.height), blendMode = BlendMode.SrcIn)
            }
            val edge = (face.minDimension * 0.045f).coerceIn(0.9.dp.toPx(), 1.7.dp.toPx())
            val rim = 1.1.dp.toPx()
            val depth = lerp(glow.last(), Color.Black, 0.25f)
            picture.compositingStrategy = CompositingStrategy.Offscreen
            picture.record(size = area) {
                // The dark stroke goes around both the face and its side.
                for (o in AROUND) { shape(o * rim, Color.Black, 0.5f); shape(o * rim + Offset(edge, edge), Color.Black, 0.5f) }
                shape(Offset(edge, edge), depth)
                shape(Offset(edge * 0.55f, edge * 0.55f), glow.first())
                drawLayer(lit)
            }
            picture.alpha = alpha
            onDrawBehind { translate(-pad, -pad) { drawLayer(picture) } }
        },
    )
}

/**
 * The ring of the main button: a dark lens lit from above, a fine rim inside, and around them a second
 * stroke that fills with the accent as the video plays. [played] is read while drawing only.
 */
@Composable
fun Modifier.playRing(played: () -> Float): Modifier {
    val glow = StreamTubeTheme.extra.glow
    return drawWithCache {
        val outer = 2.6.dp.toPx()
        val inset = outer / 2 + 1.dp.toPx()
        val mid = size.height / 2
        val lens = size.minDimension / 2 - inset - outer / 2 - 3.dp.toPx()
        val fill = Brush.verticalGradient(0f to Color(0x5CFFFFFF), 0.10f to Color(0x59333A48), 0.55f to Color(0x73090B10), 1f to Color(0x8C000000), startY = mid - lens, endY = mid + lens)
        val rim = Brush.verticalGradient(0f to Color(0xD9FFFFFF), 0.5f to Color(0x33FFFFFF), 1f to Color(0x66FFFFFF), startY = mid - lens, endY = mid + lens)
        val light = Brush.linearGradient(glow, Offset.Zero, Offset(size.width, size.height))
        val box = Size(size.width - inset * 2, size.height - inset * 2)
        val at = Offset(inset, inset)
        val case = Stroke(outer + 2.dp.toPx()); val track = Stroke(outer); val line = Stroke(outer, cap = androidx.compose.ui.graphics.StrokeCap.Round)
        val fine = Stroke(1.dp.toPx())
        onDrawBehind {
            drawCircle(fill, lens)
            drawCircle(rim, lens, style = fine)
            drawArc(Color(0x59000000), 0f, 360f, false, at, box, style = case)
            drawArc(Color(0x47FFFFFF), 0f, 360f, false, at, box, style = track)
            val part = played().coerceIn(0f, 1f)
            if (part > 0f) drawArc(light, -90f, 360f * part, false, at, box, style = line)
        }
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
