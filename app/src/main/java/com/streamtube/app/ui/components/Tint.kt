package com.streamtube.app.ui.components

import android.graphics.Bitmap
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import coil3.SingletonImageLoader
import coil3.request.ImageRequest
import coil3.request.SuccessResult
import coil3.request.allowHardware
import coil3.toBitmap
import com.streamtube.app.ui.LocalSettings
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** A picture's main colour: its pixels averaged, vivid ones counting the most. Null for a grey picture. */
fun mainColor(b: Bitmap): Color? {
    val small = Bitmap.createScaledBitmap(b, 16, 16, true)
    val px = IntArray(256)
    small.getPixels(px, 0, 16, 0, 0, 16, 16)
    return mainColor(px)
}

internal fun mainColor(pixels: IntArray): Color? {
    var r = 0.0; var g = 0.0; var b = 0.0; var total = 0.0
    for (p in pixels) {
        val pr = p shr 16 and 255; val pg = p shr 8 and 255; val pb = p and 255
        val max = maxOf(pr, pg, pb); val min = minOf(pr, pg, pb)
        if (max < 24) continue
        val w = 0.02 + (max - min) / 255.0
        r += pr * w; g += pg * w; b += pb * w; total += w
    }
    if (total <= 0.0) return null
    val c = Triple(r / total, g / total, b / total)
    if (maxOf(c.first, c.second, c.third) - minOf(c.first, c.second, c.third) < 14) return null
    return Color(c.first.toInt().coerceIn(0, 255), c.second.toInt().coerceIn(0, 255), c.third.toInt().coerceIn(0, 255))
}

private val pictureColors = android.util.LruCache<String, Color>(400)

/** The main colour of [image], kept once found; transparent until then, or when cards stay plain. */
@Composable
fun rememberPictureColor(image: String?): Color {
    if (image == null || !LocalSettings.current.pageTint) return Color.Transparent
    val context = LocalContext.current
    val color by produceState(pictureColors.get(image) ?: Color.Transparent, image) {
        value = pictureColors.get(image) ?: run {
            // The smallest picture is plenty for one colour; it costs a few kilobytes at most.
            val small = Posters.videoId(image)?.let { "https://i.ytimg.com/vi/$it/default.jpg" } ?: image
            val r = SingletonImageLoader.get(context).execute(ImageRequest.Builder(context).data(small).allowHardware(false).size(32).build())
            val found = (r as? SuccessResult)?.let { withContext(Dispatchers.Default) { mainColor(it.image.toBitmap()) ?: Color.Transparent } } ?: return@produceState
            pictureColors.put(image, found)
            found
        }
    }
    return color
}

/** Washes the top of a page in the main colour of [image] (Settings › General). */
@Composable
fun Modifier.pageTint(image: String?): Modifier {
    if (!LocalSettings.current.pageTint) return this
    val context = LocalContext.current
    val color by produceState<Color?>(null, image) {
        if (image == null) { value = null; return@produceState }
        val r = SingletonImageLoader.get(context).execute(ImageRequest.Builder(context).data(image).allowHardware(false).size(64).build())
        value = (r as? SuccessResult)?.let { withContext(Dispatchers.Default) { mainColor(it.image.toBitmap()) } }
    }
    val shown by animateColorAsState(color?.copy(alpha = 0.38f) ?: Color.Transparent, tween(500), label = "tint")
    return drawBehind { if (shown.alpha > 0f) drawRect(Brush.verticalGradient(listOf(shown, Color.Transparent), endY = size.height * 0.45f)) }
}
