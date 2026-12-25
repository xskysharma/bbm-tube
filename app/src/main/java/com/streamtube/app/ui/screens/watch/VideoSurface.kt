package com.streamtube.app.ui.screens.watch

import android.graphics.Color
import android.graphics.Typeface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.common.Player
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.CaptionStyleCompat
import androidx.media3.ui.PlayerView
import androidx.media3.ui.SubtitleView

/** The video picture and captions. Controls are drawn in Compose on top of it. */
@Composable
fun VideoSurface(
    player: Player,
    modifier: Modifier = Modifier,
    zoom: Boolean = false,
    captionScale: Float = 1f,
    captionBackground: Boolean = true,
    showCaptions: Boolean = true,
    /** This is the picture that screenshots and the glow are taken from. */
    main: Boolean = true,
) {
    // The small window over other apps has the picture while it is open.
    val container = com.streamtube.app.ui.LocalContainer.current
    val given by container.floating.shown.collectAsState()
    val mine = player.takeUnless { given && player === container.player.player }
    val television = com.streamtube.app.ui.LocalTelevision.current
    AndroidView(
        factory = { ctx ->
            (android.view.LayoutInflater.from(ctx).inflate(if (television) com.streamtube.app.R.layout.player_surface_view else com.streamtube.app.R.layout.player_texture_view, null, false) as PlayerView).apply {
                useController = false
                if (television) setEnableComposeSurfaceSyncWorkaround(true)
                this.player = mine
            }
        },
        update = { view ->
            if (view.player !== mine) view.player = mine
            if (main) com.streamtube.app.player.VideoFrames.attach(view.videoSurfaceView as? android.view.TextureView)
            view.resizeMode = if (zoom) AspectRatioFrameLayout.RESIZE_MODE_ZOOM else AspectRatioFrameLayout.RESIZE_MODE_FIT
            view.subtitleView?.apply {
                // WebVTT lines count from the very bottom; keep them off the edge.
                setPadding(0, 0, 0, (10 * resources.displayMetrics.density).toInt())
                visibility = if (showCaptions) android.view.View.VISIBLE else android.view.View.INVISIBLE
                setApplyEmbeddedStyles(false)
                setApplyEmbeddedFontSizes(false)
                setFractionalTextSize(SubtitleView.DEFAULT_TEXT_SIZE_FRACTION * captionScale)
                setStyle(
                    CaptionStyleCompat(
                        Color.WHITE,
                        if (captionBackground) Color.argb(190, 8, 8, 8) else Color.TRANSPARENT,
                        Color.TRANSPARENT,
                        if (captionBackground) CaptionStyleCompat.EDGE_TYPE_NONE else CaptionStyleCompat.EDGE_TYPE_OUTLINE,
                        Color.BLACK,
                        Typeface.create("sans-serif-medium", Typeface.NORMAL),
                    )
                )
            }
        },
        onRelease = { com.streamtube.app.player.VideoFrames.detach(it.videoSurfaceView as? android.view.TextureView); it.player = null },
        modifier = modifier,
    )
}
