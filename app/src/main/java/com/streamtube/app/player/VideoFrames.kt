package com.streamtube.app.player

import android.content.ContentValues
import android.content.Context
import android.graphics.Bitmap
import android.os.Build
import android.provider.MediaStore
import android.view.TextureView
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.lang.ref.WeakReference

/** Access to the picture on screen, for screenshots and the ambient glow. */
object VideoFrames {
    private var view = WeakReference<TextureView>(null)

    fun attach(v: TextureView?) { view = WeakReference(v) }
    fun detach(v: TextureView?) { if (view.get() === v) view = WeakReference(null) }

    /** The current frame scaled to [width] x [height], or null when no picture is showing. */
    fun grab(width: Int, height: Int): Bitmap? =
        view.get()?.takeIf { it.isAvailable && width > 0 && height > 0 }?.let { runCatching { it.getBitmap(width, height) }.getOrNull() }

    /** Saves the current frame, at the video's own size, to Pictures/BBM-Tube. */
    suspend fun saveScreenshot(context: Context, title: String, width: Int, height: Int): Boolean {
        // Up to 2560 across: a whole 8K picture would not fit into the memory, and stops the app while it is read.
        val k = (2560f / maxOf(width, height, 1)).coerceAtMost(1f)
        val frame = grab((width * k).toInt(), (height * k).toInt()) ?: return false
        return withContext(Dispatchers.IO) {
            val name = title.replace(Regex("[\\\\/:*?\"<>|\\p{Cntrl}]"), "_").take(80).ifBlank { "video" }
            val values = ContentValues().apply {
                put(MediaStore.Images.Media.DISPLAY_NAME, "$name ${System.currentTimeMillis()}.png")
                put(MediaStore.Images.Media.MIME_TYPE, "image/png")
                if (Build.VERSION.SDK_INT >= 29) put(MediaStore.Images.Media.RELATIVE_PATH, "Pictures/BBM-Tube")
            }
            val resolver = context.contentResolver
            val uri = runCatching { resolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values) }.getOrNull() ?: return@withContext false
            val ok = runCatching { resolver.openOutputStream(uri)?.use { frame.compress(Bitmap.CompressFormat.PNG, 100, it) } == true }.getOrDefault(false)
            if (!ok) resolver.delete(uri, null, null)
            ok
        }
    }
}
