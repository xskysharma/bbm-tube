package com.streamtube.app.ui.transfer

import android.graphics.Bitmap
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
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

/** A QR code, dark on white in either theme, since many cameras can't read one the other way round. */
@Composable
fun QrCode(text: String, modifier: Modifier = Modifier) {
    val m = remember(text) { QRCodeWriter().encode(text, BarcodeFormat.QR_CODE, 0, 0, mapOf(EncodeHintType.MARGIN to 0, EncodeHintType.ERROR_CORRECTION to ErrorCorrectionLevel.M)) }
    Canvas(modifier.clip(RoundedCornerShape(20.dp)).background(Color.White).padding(18.dp).semantics { contentDescription = "QR code to move your channels" }) {
        val n = m.width
        // Whole pixels: a hair of white between two squares would make it harder to read.
        val each = kotlin.math.floor(size.minDimension / n).coerceAtLeast(1f)
        val at = kotlin.math.floor((size.minDimension - each * n) / 2)
        val ink = Color(0xFF0A0A0F)
        fun eye(x: Int, y: Int) = (x < 7 && y < 7) || (x >= n - 7 && y < 7) || (x < 7 && y >= n - 7)
        for (y in 0 until n) {
            var x = 0
            while (x < n) {
                if (!m.get(x, y) || eye(x, y)) { x++; continue }
                val from = x
                while (x < n && m.get(x, y) && !eye(x, y)) x++
                drawRect(ink, Offset(at + from * each, at + y * each), Size((x - from) * each, each))
            }
        }
        for ((x, y) in listOf(0 to 0, n - 7 to 0, 0 to n - 7)) {
            fun ring(inset: Int, colour: Color, round: Float) = drawRoundRect(colour, Offset(at + (x + inset) * each, at + (y + inset) * each), Size((7 - 2 * inset) * each, (7 - 2 * inset) * each), CornerRadius(round * each))
            ring(0, ink, 1.8f); ring(1, Color.White, 1.1f); ring(2, ink, 0.8f)
        }
    }
}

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
