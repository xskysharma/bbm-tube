package com.streamtube.app.ui.components

import androidx.annotation.DrawableRes
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.imageResource
import androidx.compose.ui.unit.Dp
import com.streamtube.app.R

/** The stitched icons that belong to the app's badge; art/woven.py makes them. */
object Woven {
    @DrawableRes
    fun settings(key: String): Int = when (key) {
        "tv" -> R.drawable.woven_window
        "general" -> R.drawable.woven_general
        "content" -> R.drawable.woven_content
        "player" -> R.drawable.woven_player
        "window" -> R.drawable.woven_window
        "gestures" -> R.drawable.woven_gestures
        "captions" -> R.drawable.woven_captions
        "shorts" -> R.drawable.woven_shorts
        "sponsorblock" -> R.drawable.woven_sponsorblock
        "ryd" -> R.drawable.woven_ryd
        "dearrow" -> R.drawable.woven_dearrow
        "downloads" -> R.drawable.woven_downloads
        "engine" -> R.drawable.woven_engine
        "bells" -> R.drawable.woven_bells
        "privacy" -> R.drawable.woven_privacy
        "backup" -> R.drawable.woven_backup
        "network" -> R.drawable.woven_network
        else -> R.drawable.woven_about
    }
}

/** One stitched icon. Its colours are its own, so it takes no tint. */
@Composable
fun WovenIcon(@DrawableRes icon: Int, size: Dp, modifier: Modifier = Modifier, desc: String? = null) {
    val resources = LocalResources.current
    val picture = remember(icon, resources) { ImageBitmap.imageResource(resources, icon) }
    Image(picture, desc, modifier.size(size), filterQuality = FilterQuality.High)
}
