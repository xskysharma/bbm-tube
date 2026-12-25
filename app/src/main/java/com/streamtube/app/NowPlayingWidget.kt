package com.streamtube.app

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Shader
import android.os.Build
import android.os.Bundle
import android.util.SizeF
import android.widget.RemoteViews
import androidx.core.content.ContextCompat
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import coil3.SingletonImageLoader
import coil3.request.ImageRequest
import coil3.request.SuccessResult
import coil3.request.allowHardware
import coil3.toBitmap
import com.streamtube.app.player.PlaybackService
import com.streamtube.app.player.PlayerState
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

/** What is playing, on the home screen: its cover, title and controls, from one cell to a whole row of them. */
class NowPlayingWidget : AppWidgetProvider() {
    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) {
        val container = (context.applicationContext as StreamTubeApp).container
        val pending = goAsync()
        container.scope.launch { try { draw(context.applicationContext, ids, Shown.of(container.player.state.value)) } finally { pending?.finish() } }
    }

    override fun onAppWidgetOptionsChanged(context: Context, manager: AppWidgetManager, id: Int, options: Bundle) = onUpdate(context, manager, intArrayOf(id))

    override fun onReceive(context: Context, intent: Intent) {
        val command = intent.action?.removePrefix(PREFIX)?.takeIf { intent.action!!.startsWith(PREFIX) } ?: return super.onReceive(context, intent)
        val app = context.applicationContext as StreamTubeApp
        if (app.container.player.state.value.current == null) {
            // Android ended the app meanwhile: say so instead of showing buttons that do nothing.
            val m = AppWidgetManager.getInstance(app)
            onUpdate(app, m, m.getAppWidgetIds(ComponentName(app, NowPlayingWidget::class.java)))
            return
        }
        // Through the media session, so that playing from here gets its notification and may go on.
        val pending = goAsync()
        val future = MediaController.Builder(app, SessionToken(app, ComponentName(app, PlaybackService::class.java))).buildAsync()
        future.addListener({
            runCatching {
                val c = future.get()
                when (command) {
                    "toggle" -> if (c.isPlaying) c.pause() else { app.container.player.keepInBackground = true; c.play() }
                    "next" -> c.seekToNext()
                    "previous" -> c.seekToPrevious()
                }
            }
            app.container.scope.launch {
                kotlinx.coroutines.delay(1_500)
                MediaController.releaseFuture(future)
                pending?.finish()
            }
        }, ContextCompat.getMainExecutor(app))
    }

    data class Shown(val title: String, val channel: String, val cover: String, val playing: Boolean, val hasPrevious: Boolean, val hasNext: Boolean) {
        companion object {
            fun of(s: PlayerState) = s.current?.let { v -> Shown(v.title, v.channelName, v.thumbnail, s.isPlaying, s.hasPrevious, s.hasNext) }
        }
    }

    companion object {
        private const val PREFIX = "com.streamtube.app.widget."

        /** Keeps the widgets, if there are any, in step with the player. */
        fun follow(context: Context, scope: CoroutineScope, states: Flow<PlayerState>) {
            val app = context.applicationContext
            scope.launch {
                states.map(Shown::of).distinctUntilChanged().collectLatest { shown ->
                    val ids = AppWidgetManager.getInstance(app)?.getAppWidgetIds(ComponentName(app, NowPlayingWidget::class.java)) ?: return@collectLatest
                    if (ids.isNotEmpty()) runCatching { draw(app, ids, shown) }.onFailure { if (it is kotlinx.coroutines.CancellationException) throw it }
                }
            }
        }

        internal suspend fun draw(context: Context, ids: IntArray, shown: Shown?) {
            val manager = AppWidgetManager.getInstance(context)
            // The home screen is for everyone to see: incognito shows no title and no cover.
            val hidden = (context as StreamTubeApp).container.settings.current.incognito
            val cover = if (shown == null || hidden) null else cover(context, shown.cover)
            val sizes = views(context, shown, hidden, cover)
            for (id in ids) manager.show(id, sizes)
        }

        internal fun views(context: Context, shown: Shown?, hidden: Boolean, cover: Bitmap?): List<Pair<SizeF, RemoteViews>> {
            val round = cover?.let { rounded(it, it.height * 0.18f) }
            // Drawn small and stretched, the cover turns into soft colour.
            val soft = cover?.let { Bitmap.createScaledBitmap(Bitmap.createScaledBitmap(it, 6, 4, true), 48, 32, true) }
            fun view(layout: Int) = RemoteViews(context.packageName, layout).apply {
                val large = layout == R.layout.widget_playing_large
                val small = layout == R.layout.widget_playing_small
                val back = if (large || small) cover else soft
                if (back != null && Build.VERSION.SDK_INT >= 31) setImageViewBitmap(R.id.widget_backdrop, back) else setImageViewResource(R.id.widget_backdrop, android.R.color.transparent)
                setOnClickPendingIntent(android.R.id.background, open(context))
                setContentDescription(R.id.widget_toggle, when {
                    shown == null -> "Open BBM-Tube"
                    shown.playing -> "Pause"
                    else -> "Play"
                })
                setImageViewResource(R.id.widget_toggle, if (shown?.playing == true) R.drawable.ic_widget_pause else R.drawable.ic_widget_play)
                setOnClickPendingIntent(R.id.widget_toggle, if (shown == null) open(context) else command(context, "toggle"))
                if (small) return@apply
                setTextViewText(R.id.widget_title, when { shown == null -> context.getString(R.string.widget_idle); hidden -> context.getString(R.string.widget_private); else -> shown.title })
                setTextViewText(R.id.widget_channel, when { shown == null -> context.getString(R.string.widget_idle_hint); hidden -> "BBM-Tube"; else -> shown.channel })
                if (!large) { if (round != null) setImageViewBitmap(R.id.widget_cover, round) else setImageViewResource(R.id.widget_cover, R.drawable.ic_logo_badge) }
                setViewVisibility(R.id.widget_next, if (shown == null) android.view.View.GONE else android.view.View.VISIBLE)
                if (large) setViewVisibility(R.id.widget_previous, if (shown == null) android.view.View.GONE else android.view.View.VISIBLE)
                for ((id, on, name) in listOf(Triple(R.id.widget_previous, shown?.hasPrevious == true, "previous"), Triple(R.id.widget_next, shown?.hasNext == true, "next"))) {
                    if (!large && name == "previous") continue
                    setOnClickPendingIntent(id, if (shown == null) open(context) else command(context, name))
                    setInt(id, "setImageAlpha", if (on) 255 else 90)
                }
            }
            return listOf(SizeF(50f, 50f) to view(R.layout.widget_playing_small), SizeF(245f, 50f) to view(R.layout.widget_playing_wide), SizeF(170f, 130f) to view(R.layout.widget_playing_large))
        }

        private fun open(context: Context) = PendingIntent.getActivity(
            context, 41, Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP).putExtra(MainActivity.EXTRA_OPEN_PLAYER, true),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )

        private fun command(context: Context, name: String) = PendingIntent.getBroadcast(
            context, name.hashCode(), Intent(context, NowPlayingWidget::class.java).setAction(PREFIX + name),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )

        private suspend fun cover(context: Context, url: String): Bitmap? {
            if (url.isBlank()) return null
            val r = SingletonImageLoader.get(context).execute(ImageRequest.Builder(context).data(url).size(640, 360).allowHardware(false).build())
            val b = (r as? SuccessResult)?.image?.toBitmap() ?: return null
            // Without the black bars of a 4:3 picture, and within what a widget may hold.
            val h = minOf(b.height, b.width * 9 / 16)
            return Bitmap.createScaledBitmap(Bitmap.createBitmap(b, 0, (b.height - h) / 2, b.width, h), 640, 360, true)
        }

        private fun rounded(b: Bitmap, radius: Float): Bitmap = Bitmap.createBitmap(b.width, b.height, Bitmap.Config.ARGB_8888).also { out ->
            val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { shader = BitmapShader(b, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP) }
            Canvas(out).drawRoundRect(0f, 0f, b.width.toFloat(), b.height.toFloat(), radius, radius, paint)
        }
    }
}
