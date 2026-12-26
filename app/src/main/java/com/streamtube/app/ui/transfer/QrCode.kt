package com.streamtube.app.ui.transfer

import android.graphics.Bitmap
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.google.zxing.BarcodeFormat
import com.google.zxing.BinaryBitmap
import com.google.zxing.DecodeHintType
import com.google.zxing.EncodeHintType
import com.google.zxing.LuminanceSource
import com.google.zxing.RGBLuminanceSource
import com.google.zxing.common.HybridBinarizer
import com.google.zxing.qrcode.QRCodeReader
import com.google.zxing.qrcode.QRCodeWriter
import com.google.zxing.qrcode.decoder.ErrorCorrectionLevel

/**
 * A QR code, dark on white in either theme, since many cameras can't read one the other way round. Its
 * squares run into each other as soft drops, its corners carry the accent, and the badge sits in the middle:
 * the code has a quarter of itself in reserve, and the badge covers far less than that.
 */
@Composable
fun QrCode(text: String, modifier: Modifier = Modifier) {
    val m = remember(text) { QRCodeWriter().encode(text, BarcodeFormat.QR_CODE, 0, 0, mapOf(EncodeHintType.MARGIN to 0, EncodeHintType.ERROR_CORRECTION to ErrorCorrectionLevel.Q)) }
    val glow = com.streamtube.app.ui.theme.StreamTubeTheme.extra.glow
    // Dark enough for any camera, whatever the accent.
    val lead = remember(glow) { glow.map { c -> androidx.compose.ui.graphics.lerp(c, Ink, 0.45f).let { var x = it; while (0.2126f * x.red + 0.7152f * x.green + 0.0722f * x.blue > 0.30f) x = androidx.compose.ui.graphics.lerp(x, Ink, 0.15f); x } } }
    val badge = com.streamtube.app.ui.components.wovenPicture(com.streamtube.app.R.drawable.ic_logo_badge)
    Box(modifier.clip(RoundedCornerShape(30.dp)).background(Color.White).semantics { contentDescription = "QR code to move your channels" }, contentAlignment = androidx.compose.ui.Alignment.Center) {
        Canvas(Modifier.fillMaxSize().padding(20.dp)) {
            val n = m.width
            // Whole pixels: a hair of white between two squares would make it harder to read.
            val each = kotlin.math.floor(size.minDimension / n).coerceAtLeast(1f)
            val at = kotlin.math.floor((size.minDimension - each * n) / 2)
            fun eye(x: Int, y: Int) = (x < 7 && y < 7) || (x >= n - 7 && y < 7) || (x < 7 && y >= n - 7)
            val hole = (n * 0.20f).toInt().let { if (it % 2 == n % 2) it else it + 1 }
            val from = (n - hole) / 2
            fun on(x: Int, y: Int) = x in 0 until n && y in 0 until n && m.get(x, y) && !eye(x, y) && !(x in from until from + hole && y in from until from + hole)
            val path = androidx.compose.ui.graphics.Path()
            for (y in 0 until n) for (x in 0 until n) {
                if (!on(x, y)) continue
                val up = on(x, y - 1); val down = on(x, y + 1); val left = on(x - 1, y); val right = on(x + 1, y)
                val r = CornerRadius(each * 0.48f)
                fun corner(a: Boolean, b: Boolean) = if (a || b) CornerRadius.Zero else r
                path.addRoundRect(androidx.compose.ui.geometry.RoundRect(at + x * each, at + y * each, at + (x + 1) * each, at + (y + 1) * each, corner(up, left), corner(up, right), corner(down, right), corner(down, left)))
            }
            drawPath(path, Ink)
            val brush = androidx.compose.ui.graphics.Brush.linearGradient(lead, Offset.Zero, Offset(size.width, size.height))
            for ((x, y) in listOf(0 to 0, n - 7 to 0, 0 to n - 7)) {
                fun ring(inset: Int, round: Float, white: Boolean = false) {
                    val o = Offset(at + (x + inset) * each, at + (y + inset) * each); val s = Size((7 - 2 * inset) * each, (7 - 2 * inset) * each)
                    if (white) drawRoundRect(Color.White, o, s, CornerRadius(round * each)) else drawRoundRect(brush, o, s, CornerRadius(round * each))
                }
                ring(0, 2.2f); ring(1, 1.4f, white = true); ring(2, 1.1f)
            }
        }
        androidx.compose.foundation.Image(badge, null, Modifier.fillMaxSize(0.17f))
    }
}

private val Ink = Color(0xFF0A0A0F)

/** The text of a QR code in the picture, also of one that is light on dark. */
internal fun readCode(source: LuminanceSource): String? {
    val hints = mapOf(DecodeHintType.TRY_HARDER to true)
    for (s in listOf(source, source.invert())) runCatching { return QRCodeReader().decode(BinaryBitmap(HybridBinarizer(s)), hints).text }
    return null
}

internal fun readCode(picture: Bitmap): String? {
    // A photo from a camera is far larger than the code in it needs.
    val most = 1600f / maxOf(picture.width, picture.height)
    val b = if (most < 1f) Bitmap.createScaledBitmap(picture, (picture.width * most).toInt().coerceAtLeast(1), (picture.height * most).toInt().coerceAtLeast(1), true) else picture
    val pixels = IntArray(b.width * b.height).also { b.getPixels(it, 0, b.width, 0, 0, b.width, b.height) }
    return readCode(RGBLuminanceSource(b.width, b.height, pixels))
}
