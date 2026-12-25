package com.streamtube.app.player

import android.annotation.SuppressLint
import android.content.ComponentCallbacks
import android.content.Context
import android.content.Intent
import android.content.res.Configuration
import android.graphics.Color
import android.graphics.Outline
import android.graphics.PixelFormat
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.RippleDrawable
import android.graphics.drawable.StateListDrawable
import android.os.Build
import android.provider.Settings
import android.view.GestureDetector
import android.view.KeyEvent
import android.view.Gravity
import android.view.MotionEvent
import android.view.TextureView
import android.view.View
import android.view.ViewOutlineProvider
import android.view.WindowManager
import android.view.animation.DecelerateInterpolator
import android.widget.FrameLayout
import android.widget.ImageButton
import android.widget.LinearLayout
import androidx.media3.common.Player
import androidx.media3.common.VideoSize
import com.streamtube.app.AppContainer
import com.streamtube.app.MainActivity
import com.streamtube.app.R
import com.streamtube.app.data.prefs.K
import com.streamtube.app.ui.isTelevision
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

/** How wide the small window is, as a share of the screen's shorter side. */
enum class WindowSize(val key: String, val label: String, val share: Float) {
    Small("small", "Small", 0.46f), Medium("medium", "Medium", 0.66f), Large("large", "Large", 0.94f);

    fun next(): WindowSize = entries[(ordinal + 1) % entries.size]

    /** Width and height in pixels for a picture [ratio] times as wide as tall, inside a [screenW] x [screenH] screen. */
    fun measure(ratio: Float, screenW: Int, screenH: Int, density: Float): Pair<Int, Int> {
        // On tablets a share of the screen would be huge: each size has a ceiling, in dp.
        val ceiling = when (this) { Small -> 260f; Medium -> 400f; Large -> 640f } * density
        val shape = ratio.coerceIn(0.5f, 2.4f)
        // The same amount of picture whichever way the video stands.
        val side = minOf(minOf(screenW, screenH) * share, ceiling)
        var w = if (shape >= 1f) side else side * 0.72f
        var h = w / shape
        val tallest = screenH * when (this) { Small -> 0.5f; Medium -> 0.65f; Large -> 0.8f }
        if (h > tallest) { h = tallest; w = h * shape }
        return w.roundToInt() to h.roundToInt()
    }

    companion object {
        fun of(key: String): WindowSize? = entries.firstOrNull { it.key == key }
    }
}

/**
 * The app's own small window over other apps. Android decides the size of its picture-in-picture
 * window by itself; this one comes in three sizes, moves anywhere and has every control on it.
 * It needs the "Display over other apps" permission; without it Android's window is used.
 *
 * On a TV it listens to the remote for a few seconds after it opens from the app, and again after the
 * remote's Play/Pause key; then the keys go back to the app underneath.
 */
class FloatingWindow(private val c: AppContainer) {
    private var window: Shown? = null
    private val _shown = MutableStateFlow(false)
    /** While true, the player in the app gives up the picture to the window. */
    val shown: StateFlow<Boolean> = _shown.asStateFlow()

    private val television = c.context.isTelevision()
    /** Whether Android has a picture-in-picture window of its own; many TVs with little memory have none. */
    private val androidHasOne = c.context.packageManager.hasSystemFeature(android.content.pm.PackageManager.FEATURE_PICTURE_IN_PICTURE)

    /** The size chosen in Settings; null leaves the window to Android. */
    val size: WindowSize? get() = WindowSize.of(c.settings.current.pipSize) ?: WindowSize.Medium.takeIf { television && !androidHasOne }
    val allowed: Boolean get() = Settings.canDrawOverlays(c.context)
    val ready: Boolean get() = size != null && allowed

    /** [byRemote]: opened with a button in the app, so the remote starts on the window's buttons. */
    fun show(byRemote: Boolean = false): Boolean {
        if (window != null) return true
        val chosen = size?.takeIf { allowed } ?: return false
        val shown = runCatching { Shown(chosen).also { it.open(byRemote) } }.getOrNull() ?: return false
        window = shown
        c.player.inPictureInPicture = true
        _shown.value = true
        return true
    }

    /** Takes the window away. The app gets the picture back when it is on screen. */
    fun hide() {
        val w = window ?: return
        window = null
        w.close()
        c.player.inPictureInPicture = false
        _shown.value = false
    }

    private fun stopAndHide() { if (television) c.player.stop() else c.player.player.pause(); hide() }

    private fun listenOnly() {
        c.player.keepInBackground = true
        hide()
        c.player.dropPicture()
    }

    private fun backToApp() {
        c.context.startActivity(
            Intent(c.context, MainActivity::class.java).putExtra(MainActivity.EXTRA_OPEN_PLAYER, true)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP),
        )
    }

    private inner class Shown(private var size: WindowSize) : Player.Listener, ComponentCallbacks {
        @Suppress("DEPRECATION")
        private val context: Context = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val display = c.context.getSystemService(android.hardware.display.DisplayManager::class.java).getDisplay(android.view.Display.DEFAULT_DISPLAY)
            c.context.createDisplayContext(display).createWindowContext(WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY, null)
        } else c.context
        private val manager = context.getSystemService(WindowManager::class.java)
        private val density get() = context.resources.displayMetrics.density
        private val player = c.player.player
        private val picture = TextureView(context)
        private val play = button(R.drawable.ic_widget_pause, "Pause", 48) { c.player.togglePlay() }
        private val back = button(R.drawable.ic_window_back, "Back 10 seconds", 40) { c.player.seekBy(-10_000) }
        private val forward = button(R.drawable.ic_window_forward, "Forward 10 seconds", 40) { c.player.seekBy(10_000) }
        private var sizeButton: View? = null
        private val controls = FrameLayout(context)
        private val root = object : FrameLayout(context) {
            override fun dispatchKeyEvent(event: KeyEvent): Boolean {
                if (television && event.keyCode == KeyEvent.KEYCODE_BACK) {
                    if (event.action == KeyEvent.ACTION_UP) { removeCallbacks(hideControls); hideControls.run() }
                    return true
                }
                if (event.action == KeyEvent.ACTION_DOWN) wake()
                return super.dispatchKeyEvent(event)
            }
        }
        private val line = View(context)
        private val hideControls = Runnable { listen(false); controls.animate().alpha(0f).setDuration(180).withEndAction { controls.visibility = View.GONE } }
        private val tick = object : Runnable {
            override fun run() { progress(); root.postDelayed(this, 1000) }
        }
        @Suppress("DEPRECATION")
        private val params = WindowManager.LayoutParams(
            0, 0, WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS or WindowManager.LayoutParams.FLAG_HARDWARE_ACCELERATED,
            PixelFormat.TRANSLUCENT,
        ).apply { gravity = Gravity.TOP or Gravity.START; title = "BBM-Tube" }

        private fun dp(v: Int) = (v * density).roundToInt()

        private fun screen(): Pair<Int, Int> = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            manager.maximumWindowMetrics.bounds.let { it.width() to it.height() }
        } else context.resources.displayMetrics.let { it.widthPixels to it.heightPixels }

        private fun button(icon: Int, label: String, sizeDp: Int, onClick: () -> Unit) = ImageButton(context).apply {
            setImageResource(icon)
            contentDescription = label
            setColorFilter(Color.WHITE)
            scaleType = android.widget.ImageView.ScaleType.CENTER_INSIDE
            val pad = dp(sizeDp) / 5
            setPadding(pad, pad, pad, pad)
            fun disc(fill: Int, edge: Int) = GradientDrawable().apply { shape = GradientDrawable.OVAL; setColor(fill); setStroke(dp(if (television) 2 else 1), edge) }
            val rest = disc(0x7A101114, 0x40FFFFFF)
            background = RippleDrawable(android.content.res.ColorStateList.valueOf(0x55FFFFFF), if (!television) rest else StateListDrawable().apply {
                addState(intArrayOf(android.R.attr.state_focused), disc(c.settings.current.accent.toInt() or (0xFF shl 24), Color.WHITE))
                addState(intArrayOf(), rest)
            }, null)
            if (television) { isFocusable = true; defaultFocusHighlightEnabled = false }
            setOnClickListener { onClick(); wake() }
        }

        private fun layoutControls() {
            controls.removeAllViews()
            listOf(play, back, forward).forEach { (it.parent as? android.view.ViewGroup)?.removeView(it) }
            controls.setBackgroundColor(0x66000000)
            val top = LinearLayout(context).apply { gravity = Gravity.CENTER_VERTICAL }
            fun add(row: LinearLayout, v: View, s: Int, gap: Int) = row.addView(v, LinearLayout.LayoutParams(dp(s), dp(s)).apply { marginStart = dp(gap) })
            add(top, button(R.drawable.ic_window_close, "Stop and close", 32) { stopAndHide() }, 32, 0)
            top.addView(View(context), LinearLayout.LayoutParams(0, 1, 1f))
            if (!television) add(top, button(R.drawable.ic_pip_background, "Play in background", 32) { listenOnly() }, 32, 4)
            add(top, button(R.drawable.ic_window_size, "Size: ${size.label}. Change", 32) { resize(size.next(), remember = true) }.also { sizeButton = it }, 32, 4)
            add(top, button(R.drawable.ic_window_open, "Back to BBM-Tube", 32) { backToApp() }, 32, 4)
            controls.addView(top, FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.WRAP_CONTENT, Gravity.TOP).apply { setMargins(dp(6), dp(6), dp(6), 0) })
            val centre = LinearLayout(context).apply { gravity = Gravity.CENTER }
            // The smallest window has room for one big button only.
            val roomy = params.width >= dp(210)
            if (roomy) add(centre, back, 40, 0)
            add(centre, play, 48, if (roomy) 14 else 0)
            if (roomy) add(centre, forward, 40, 14)
            controls.addView(centre, FrameLayout.LayoutParams(FrameLayout.LayoutParams.WRAP_CONTENT, FrameLayout.LayoutParams.WRAP_CONTENT, Gravity.CENTER).apply { topMargin = if (params.height < dp(130)) dp(14) else 0 })
        }

        @SuppressLint("ClickableViewAccessibility")
        fun open(byRemote: Boolean) {
            root.setBackgroundColor(Color.BLACK)
            root.clipToOutline = true
            root.outlineProvider = object : ViewOutlineProvider() {
                override fun getOutline(view: View, outline: Outline) = outline.setRoundRect(0, 0, view.width, view.height, dp(18).toFloat())
            }
            root.addView(picture, FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT))
            line.setBackgroundColor(c.settings.current.accent.toInt())
            line.pivotX = 0f
            root.addView(line, FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, dp(3), Gravity.BOTTOM))
            root.addView(controls, FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT))
            measure()
            val (sw, sh) = screen()
            // Bottom right, clear of the navigation bar, as Android's own window starts.
            params.x = sw - params.width - dp(if (television) 40 else 12)
            params.y = sh - params.height - dp(if (television) 32 else 96)
            layoutControls()
            root.setOnTouchListener(Drag())
            manager.addView(root, params)
            player.addListener(this)
            context.registerComponentCallbacks(this)
            player.setVideoTextureView(picture)
            playState()
            root.post(tick)
            wake()
            // Only once it is on screen: Android ignores the change before that.
            if (byRemote) root.post { listen(true) }
        }

        fun close() {
            root.removeCallbacks(tick)
            root.removeCallbacks(hideControls)
            player.removeListener(this)
            context.unregisterComponentCallbacks(this)
            player.clearVideoTextureView(picture)
            runCatching { manager.removeViewImmediate(root) }
        }

        private fun measure() {
            val (sw, sh) = screen()
            val (w, h) = size.measure(c.player.state.value.aspectRatio, sw, sh, density)
            params.width = w
            params.height = h
        }

        private fun keepInside() {
            val (sw, sh) = screen()
            val m = dp(8)
            params.x = params.x.coerceIn(m, (sw - params.width - m).coerceAtLeast(m))
            params.y = params.y.coerceIn(dp(28), (sh - params.height - dp(28)).coerceAtLeast(dp(28)))
        }

        private fun apply() { if (root.isAttachedToWindow) manager.updateViewLayout(root, params) }

        fun resize(to: WindowSize, remember: Boolean) {
            size = to
            // Grows and shrinks from the nearest corner, so it stays where it was put.
            val (sw, sh) = screen()
            val right = params.x + params.width / 2 > sw / 2
            val low = params.y + params.height / 2 > sh / 2
            val (oldW, oldH) = params.width to params.height
            measure()
            if (right) params.x += oldW - params.width
            if (low) params.y += oldH - params.height
            keepInside()
            val onSize = sizeButton?.isFocused == true
            layoutControls()
            apply()
            root.invalidateOutline()
            if (onSize) sizeButton?.requestFocus()
            if (remember) c.scope.launch { c.settings.set(K.pipSize, to.key) }
        }

        fun wake() {
            root.removeCallbacks(hideControls)
            controls.animate().cancel()
            controls.visibility = View.VISIBLE
            controls.alpha = 1f
            root.postDelayed(hideControls, if (television) 8000 else 3000)
        }

        /** On a TV: takes the remote's keys, or gives them back to the app underneath. */
        private fun listen(on: Boolean) {
            if (!television) return
            val none = WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
            params.flags = if (on) params.flags and none.inv() else params.flags or none
            apply()
            if (on) play.post { if (!root.hasFocus()) play.requestFocus() }
        }

        private fun playState() {
            val on = player.isPlaying || (player.playWhenReady && player.playbackState == Player.STATE_BUFFERING)
            play.setImageResource(if (on) R.drawable.ic_widget_pause else R.drawable.ic_widget_play)
            play.contentDescription = if (on) "Pause" else "Play"
            params.flags = if (on) params.flags or WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON else params.flags and WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON.inv()
            apply()
        }

        private fun progress() {
            val length = player.duration
            line.scaleX = if (length > 0 && !player.isCurrentMediaItemLive) (player.currentPosition.toFloat() / length).coerceIn(0f, 1f) else 1f
        }

        override fun onIsPlayingChanged(isPlaying: Boolean) = playState()
        override fun onPlayWhenReadyChanged(playWhenReady: Boolean, reason: Int) {
            if (television && reason == Player.PLAY_WHEN_READY_CHANGE_REASON_USER_REQUEST) { wake(); listen(true) }
        }
        override fun onVideoSizeChanged(videoSize: VideoSize) { if (videoSize.width > 0) root.post { resize(size, remember = false) } }

        override fun onConfigurationChanged(newConfig: Configuration) { measure(); keepInside(); layoutControls(); apply() }
        @Deprecated("Deprecated in Java")
        override fun onLowMemory() = Unit

        /** Drag to move, let go near a side to rest there, tap for the controls, double tap for the next size. */
        private inner class Drag : View.OnTouchListener {
            private var startX = 0; private var startY = 0
            private var downX = 0f; private var downY = 0f
            private val taps = GestureDetector(context, object : GestureDetector.SimpleOnGestureListener() {
                override fun onDown(e: MotionEvent) = true
                override fun onSingleTapConfirmed(e: MotionEvent): Boolean {
                    if (controls.visibility == View.VISIBLE) { root.removeCallbacks(hideControls); hideControls.run() } else wake()
                    return true
                }
                override fun onDoubleTap(e: MotionEvent): Boolean { resize(size.next(), remember = true); return true }
            })

            @SuppressLint("ClickableViewAccessibility")
            override fun onTouch(v: View, e: MotionEvent): Boolean {
                taps.onTouchEvent(e)
                when (e.actionMasked) {
                    MotionEvent.ACTION_DOWN -> { startX = params.x; startY = params.y; downX = e.rawX; downY = e.rawY }
                    MotionEvent.ACTION_MOVE -> { params.x = startX + (e.rawX - downX).roundToInt(); params.y = startY + (e.rawY - downY).roundToInt(); apply() }
                    MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> settle()
                }
                return true
            }

            private fun settle() {
                val (fromX, fromY) = params.x to params.y
                keepInside()
                val sw = screen().first
                val edge = dp(48)
                if (params.x < edge) params.x = dp(8) else if (params.x + params.width > sw - edge) params.x = sw - params.width - dp(8)
                val (toX, toY) = params.x to params.y
                if (fromX == toX && fromY == toY) return
                android.animation.ValueAnimator.ofFloat(0f, 1f).apply {
                    duration = 220
                    interpolator = DecelerateInterpolator()
                    addUpdateListener { a ->
                        val f = a.animatedValue as Float
                        params.x = (fromX + (toX - fromX) * f).roundToInt()
                        params.y = (fromY + (toY - fromY) * f).roundToInt()
                        apply()
                    }
                }.start()
            }
        }
    }
}
