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

/**
 * The icons' pictures, read once and kept. [warm] reads the rest of them in the background after the first
 * page has come up: reading them all at the start took the processor from that page and made it late.
 */
internal object WovenPictures {
    private val kept = java.util.concurrent.ConcurrentHashMap<Int, ImageBitmap>()

    fun get(resources: android.content.res.Resources, id: Int): ImageBitmap = kept[id] ?: ImageBitmap.imageResource(resources, id).also { kept[id] = it }

    suspend fun warm(resources: android.content.res.Resources) {
        // One at a time with a rest between, so that scrolling at the same moment stays smooth.
        for (id in ALL) { runCatching { get(resources, id) }; kotlinx.coroutines.delay(30) }
    }

    private val ALL get() = listOf(
        R.drawable.woven_home, R.drawable.woven_search, R.drawable.woven_shorts, R.drawable.woven_subscriptions,
        R.drawable.woven_library, R.drawable.woven_history, R.drawable.woven_downloads, R.drawable.woven_settings,
        R.drawable.woven_about, R.drawable.woven_account, R.drawable.woven_backup, R.drawable.woven_bells,
        R.drawable.woven_captions, R.drawable.woven_content, R.drawable.woven_dearrow, R.drawable.woven_engine,
        R.drawable.woven_fashion, R.drawable.woven_favorites, R.drawable.woven_gaming, R.drawable.woven_general,
        R.drawable.woven_gestures, R.drawable.woven_later, R.drawable.woven_learning, R.drawable.woven_liked,
        R.drawable.woven_listen, R.drawable.woven_live, R.drawable.woven_movies, R.drawable.woven_music,
        R.drawable.woven_network, R.drawable.woven_news, R.drawable.woven_offline, R.drawable.woven_player,
        R.drawable.woven_playlists, R.drawable.woven_podcasts, R.drawable.woven_privacy, R.drawable.woven_ryd,
        R.drawable.woven_sponsorblock, R.drawable.woven_sports, R.drawable.woven_trending, R.drawable.woven_window,
        R.drawable.woven_voice,
    )
}

@Composable
internal fun wovenPicture(@DrawableRes icon: Int): ImageBitmap {
    val resources = LocalResources.current
    return remember(icon) { WovenPictures.get(resources, icon) }
}

/** One stitched icon. Its colours are its own, so it takes no tint. */
@Composable
fun WovenIcon(@DrawableRes icon: Int, size: Dp, modifier: Modifier = Modifier, desc: String? = null) {
    Image(wovenPicture(icon), desc, modifier.size(size), filterQuality = FilterQuality.High)
}
