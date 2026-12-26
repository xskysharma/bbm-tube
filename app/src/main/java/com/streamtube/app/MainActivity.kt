package com.streamtube.app

import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import com.streamtube.app.ui.isTelevision
import android.app.PendingIntent
import android.app.PictureInPictureParams
import android.app.RemoteAction
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ActivityInfo
import android.content.res.Configuration
import android.graphics.drawable.Icon
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.util.Rational
import android.view.OrientationEventListener
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.content.ContextCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.lifecycleScope
import androidx.media3.common.Player
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import com.google.common.util.concurrent.ListenableFuture
import com.streamtube.app.player.PlaybackService
import com.streamtube.app.ui.ActivityHooks
import com.streamtube.app.ui.RotationExit
import com.streamtube.app.ui.StreamTubeRoot
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity(), ActivityHooks {
    private val container get() = (application as StreamTubeApp).container
    private val links = MutableSharedFlow<String>(replay = 1, extraBufferCapacity = 4)
    private val openPlayer = Channel<Unit>(Channel.CONFLATED)
    private val playerRequests = openPlayer.receiveAsFlow()
    private val openDownloads = Channel<Unit>(Channel.CONFLATED)
    private val downloadRequests = openDownloads.receiveAsFlow()
    private lateinit var playerListener: Player.Listener
    private var pip by mutableStateOf(false)
    private var controllerFuture: ListenableFuture<MediaController>? = null
    private var orientationListener: OrientationEventListener? = null
    /** Watches for the device turned upright while a landscape video is fullscreen (#488). */
    private var exitListener: OrientationEventListener? = null
    private val exitFullscreenFlow = MutableSharedFlow<Unit>(extraBufferCapacity = 1)
    private var exitPending = false
    // still upright a moment later: leave fullscreen, unless auto-rotate was switched off meanwhile
    private val exitIfUpright = Runnable {
        exitPending = false
        if (fullscreen && autoRotateOn()) {
            exitListener?.disable()
            exitFullscreenFlow.tryEmit(Unit)
        }
    }
    override val exitFullscreen get() = exitFullscreenFlow
    private var fullscreen = false
    private var pipSourceRect: android.graphics.Rect? = null

    override val isInPictureInPicture: Boolean get() = pip

    private val television by lazy { isTelevision() }

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        if (savedInstanceState == null) handleIntent(intent)
        val sizes = container.settings.settings.map { it.uiScale }.distinctUntilChanged()
        setContent {
            val config = androidx.compose.ui.platform.LocalConfiguration.current
            val size by sizes.collectAsState(container.settings.current.uiScale)
            val scale = (if (television) com.streamtube.app.ui.tvScale(config.screenWidthDp, config.screenHeightDp) else 1f) * size / 100f
            androidx.compose.runtime.CompositionLocalProvider(com.streamtube.app.ui.LocalTelevision provides television) {
                com.streamtube.app.ui.Scaled(scale) { StreamTubeRoot(container, this, links, playerRequests, downloadRequests) }
            }
        }
        playerListener = object : Player.Listener {
            override fun onIsPlayingChanged(isPlaying: Boolean) {
                updatePipParams()
                updateKeepScreenOn()
            }
            override fun onVideoSizeChanged(videoSize: androidx.media3.common.VideoSize) = updatePipParams()
        }
        container.player.player.addListener(playerListener)
        lifecycleScope.launch {
            container.player.state.collect {
                updatePipParams()
                updateKeepScreenOn()
            }
        }
        lifecycleScope.launch {
            combine(container.settings.settings, container.player.videoRate) { s, fps -> s.highRefresh to (if (television && s.tvMatchRate) fps else 0f) }
                .distinctUntilChanged().collect { (high, fps) -> setRefreshRate(high, fps) }
        }
        val filter = IntentFilter(ACTION_PIP)
        ContextCompat.registerReceiver(this, pipReceiver, filter, ContextCompat.RECEIVER_NOT_EXPORTED)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handleIntent(intent)
    }

    private fun handleIntent(intent: Intent?) {
        intent ?: return
        val link = when (intent.action) {
            Intent.ACTION_SEND -> intent.getStringExtra(Intent.EXTRA_TEXT)?.let { t -> Regex("https?://\\S+").find(t)?.value ?: t }?.also {
                val seen = getSharedPreferences("links", MODE_PRIVATE)
                if (!television && isYouTubeLink(it) && com.streamtube.app.ui.LinkSetup.ours(this) == false && !seen.getBoolean("told", false)) {
                    seen.edit().putBoolean("told", true).apply()
                    lifecycleScope.launch { kotlinx.coroutines.delay(2_500); links.emit(com.streamtube.app.ui.LINKS_HINT) }
                }
            }
            Intent.ACTION_VIEW -> intent.dataString?.let(com.streamtube.app.ui.VideoLink::usual)?.let { d ->
                // Any web page can open these links, so they lead to YouTube and the app's own pages only.
                // Links to other sites are looked up at once, and come from "Share" or are typed in.
                if (d.startsWith("streamtube://open/") || d.startsWith(com.streamtube.app.data.transfer.TransferCode.LINK, ignoreCase = true)) d
                else (if (d.startsWith("streamtube://")) runCatching { android.net.Uri.parse(d).getQueryParameter("url") }.getOrNull() else d)?.takeIf(::isYouTubeLink)
            }
            else -> null
        }
        if (!link.isNullOrBlank()) lifecycleScope.launch { links.emit(link) }
        intent.getStringExtra(EXTRA_NOTICE)?.let { id -> container.scope.launch { container.notices.read(id) } }
        if (intent.getBooleanExtra(EXTRA_OPEN_PLAYER, false)) openPlayer.trySend(Unit)
        if (intent.getBooleanExtra(EXTRA_OPEN_DOWNLOADS, false)) openDownloads.trySend(Unit)
    }

    /**
     * Asks for the screen's fastest mode at its current resolution; phones often hold unknown apps at 60 Hz.
     * With [fps], a TV gets the mode that shows every picture of the video for the same time.
     */
    private fun setRefreshRate(high: Boolean, fps: Float) {
        val screen = ContextCompat.getDisplayOrDefault(this)
        val now = screen.mode
        val best = screen.supportedModes.filter { it.physicalWidth == now.physicalWidth && it.physicalHeight == now.physicalHeight }.maxByOrNull { it.refreshRate }
        val even = if (fps > 0f) evenRate(screen.supportedModes.filter { it.physicalWidth == now.physicalWidth && it.physicalHeight == now.physicalHeight }.associate { it.modeId to it.refreshRate }, fps) else null
        window.attributes = window.attributes.apply { preferredDisplayModeId = even ?: if (high) best?.modeId ?: 0 else 0 }
    }

    // ------------------------------------------------------------ media session

    /** The remote's Search key, on every page. */
    override fun onSearchRequested(): Boolean {
        if (!television) return super.onSearchRequested()
        lifecycleScope.launch { links.emit("streamtube://open/search") }
        return true
    }

    override fun ensureMediaSession() {
        if (controllerFuture != null) return
        val token = SessionToken(this, ComponentName(this, PlaybackService::class.java))
        controllerFuture = MediaController.Builder(this, token).buildAsync()
    }

    // --------------------------------------------------------------- fullscreen

    override fun setFullscreen(on: Boolean, portraitVideo: Boolean) {
        val controller = WindowCompat.getInsetsController(window, window.decorView)
        if (television) {
            fullscreen = on
            if (on) controller.hide(WindowInsetsCompat.Type.systemBars()) else controller.show(WindowInsetsCompat.Type.systemBars())
            return
        }
        orientationListener?.disable()
        exitListener?.disable()
        exitListener = null
        window.decorView.removeCallbacks(exitIfUpright)
        exitPending = false
        if (on) {
            controller.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            controller.hide(WindowInsetsCompat.Type.systemBars())
            if (!portraitVideo) {
                requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
                if (autoRotateOn()) {
                    val exit = RotationExit(naturalLandscape(), startArmed = resources.configuration.orientation == Configuration.ORIENTATION_LANDSCAPE)
                    exitListener = object : OrientationEventListener(this) {
                        override fun onOrientationChanged(o: Int) {
                            if (o == ORIENTATION_UNKNOWN) return
                            if (exit.onAngle(o)) {
                                if (!exitPending) {
                                    exitPending = true
                                    window.decorView.postDelayed(exitIfUpright, 400)
                                }
                            } else {
                                window.decorView.removeCallbacks(exitIfUpright)
                                exitPending = false
                            }
                        }
                    }.takeIf { it.canDetectOrientation() }?.also { it.enable() }
                }
            }
        } else {
            controller.show(WindowInsetsCompat.Type.systemBars())
            // A tablet's natural orientation is landscape; forcing portrait on exit
            // would leave it stuck there until the app restarts (#454). Foldables
            // switch between phone and tablet widths, so decide from this configuration.
            val tablet = resources.configuration.smallestScreenWidthDp >= 600
            if (tablet) {
                // Skip the portrait step unconditionally: the configuration may still
                // report landscape here, and waiting for an upright tablet never ends.
                requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
            } else if (fullscreen && resources.configuration.orientation == Configuration.ORIENTATION_LANDSCAPE) {
                // Back to portrait now; follow the sensor again once the phone is held upright,
                // so it doesn't flip straight back into fullscreen.
                requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_USER_PORTRAIT
                orientationListener = object : OrientationEventListener(this) {
                    override fun onOrientationChanged(o: Int) {
                        if (o != ORIENTATION_UNKNOWN && (o <= 25 || o >= 335)) {
                            requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
                            disable()
                        }
                    }
                }.also { if (it.canDetectOrientation()) it.enable() else requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED }
            } else {
                requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
            }
        }
        fullscreen = on
    }

    // ------------------------------------------------------ picture-in-picture

    private val hasPip by lazy { packageManager.hasSystemFeature(android.content.pm.PackageManager.FEATURE_PICTURE_IN_PICTURE) }

    override val enterPip: (() -> Unit)? get() = if (!hasPip && !container.floating.ready && !television) null else ({
        ensureMediaSession()
        when {
            container.floating.show(byRemote = television) -> {
                if (television) say("To come back: open BBM-Tube, or press Home twice for the window's buttons")
                moveTaskToBack(true)
            }
            hasPip -> {
                if (television) say("Hold Home on the remote to pause, stop or open the small window")
                enterSystemPip()
            }
            else -> {
                say("This TV has no picture-in-picture of its own. Allow BBM-Tube to display over other apps, then press the button again")
                val page = Intent(android.provider.Settings.ACTION_MANAGE_OVERLAY_PERMISSION)
                runCatching { startActivity(page.setData(android.net.Uri.fromParts("package", packageName, null))) }
                    .recoverCatching { startActivity(page.setData(null)) }
                    .onFailure { say("In the TV's settings, open Apps, Special app access, Display over other apps, and allow BBM-Tube") }
            }
        }
    })

    private fun say(text: String) = android.widget.Toast.makeText(this, text, android.widget.Toast.LENGTH_LONG).show()

    private fun enterSystemPip() {
        val opened = runCatching { enterPictureInPictureMode(pipParams()) }.getOrDefault(false)
        if (!opened) android.widget.Toast.makeText(this, "Allow picture-in-picture for BBM-Tube in Android's settings", android.widget.Toast.LENGTH_LONG).show()
    }

    /** Whether leaving the app opens the small window. Never on a TV: there only its own button does, and Home means leaving. */
    private fun pipAllowed(): Boolean {
        if (television) return false
        val s = container.settings.current
        val st = container.player.state.value
        return !container.player.keepInBackground && s.autoPip && st.current != null && !st.audioOnly && container.player.player.isPlaying && (hasPip || container.floating.ready)
    }

    override fun setPipSourceRect(rect: android.graphics.Rect?) {
        if (pipSourceRect != rect) {
            pipSourceRect = rect
            // Each of these asks the system several times: once the video has come to rest is soon enough.
            window.decorView.removeCallbacks(pushPip)
            window.decorView.postDelayed(pushPip, 120)
        }
    }

    private val pushPip = Runnable { updatePipParams() }

    private fun pipParams(): PictureInPictureParams {
        val ratio = container.player.state.value.aspectRatio.coerceIn(0.42f, 2.39f)
        val playing = container.player.player.isPlaying
        val b = PictureInPictureParams.Builder()
            .setAspectRatio(Rational((ratio * 1000).toInt(), 1000))
            .setActions(
                listOfNotNull(
                    // A TV shows no notification with the controls, so its window offers Stop instead.
                    if (television) null else remoteAction(com.streamtube.app.R.drawable.ic_pip_background, "Play in background", 4),
                    // Most devices show three buttons.
                    remoteAction(android.R.drawable.ic_media_rew, "Back 10 seconds", 1).takeIf { maxNumPictureInPictureActions > 3 },
                    if (playing) remoteAction(android.R.drawable.ic_media_pause, "Pause", 2) else remoteAction(android.R.drawable.ic_media_play, "Play", 2),
                    remoteAction(android.R.drawable.ic_media_ff, "Forward 10 seconds", 3),
                    if (television) remoteAction(com.streamtube.app.R.drawable.ic_pip_stop, "Stop", 5) else null,
                )
            )
        pipSourceRect?.takeIf { !it.isEmpty }?.let { b.setSourceRectHint(it) }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            b.setAutoEnterEnabled(pipAllowed() && !container.floating.ready)
            b.setSeamlessResizeEnabled(true)
        }
        return b.build()
    }

    private fun remoteAction(icon: Int, title: String, code: Int): RemoteAction {
        val pi = PendingIntent.getBroadcast(
            this, code, Intent(ACTION_PIP).setPackage(packageName).putExtra(EXTRA_PIP_CONTROL, code),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        return RemoteAction(Icon.createWithResource(this, icon), title, title, pi)
    }

    private fun updateKeepScreenOn() {
        val st = container.player.state.value
        val keepOn = container.player.player.isPlaying && (!st.audioOnly || pip)
        if (keepOn) window.addFlags(android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        else window.clearFlags(android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
    }

    private var pipTold: List<Any?>? = null

    private fun updatePipParams() {
        // Android is asked several times for one set of these, so only when something in it has changed.
        val now = listOf(container.player.state.value.aspectRatio, container.player.player.isPlaying, pipSourceRect?.let { android.graphics.Rect(it) }, pipAllowed(), container.floating.ready)
        if (now == pipTold) return
        pipTold = now
        runCatching { setPictureInPictureParams(pipParams()) }
    }

    override fun onUserLeaveHint() {
        super.onUserLeaveHint()
        if (container.floating.ready) {
            if (pipAllowed()) { ensureMediaSession(); container.floating.show() }
        } else if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S && pipAllowed()) {
            runCatching { enterPictureInPictureMode(pipParams()) }
        }
    }

    override fun onPictureInPictureModeChanged(isInPictureInPictureMode: Boolean, newConfig: Configuration) {
        super.onPictureInPictureModeChanged(isInPictureInPictureMode, newConfig)
        pip = isInPictureInPictureMode
        container.player.inPictureInPicture = isInPictureInPictureMode
        // The window's own cross means stop. Its background button and going back into the app do not.
        if (!isInPictureInPictureMode && !lifecycle.currentState.isAtLeast(androidx.lifecycle.Lifecycle.State.STARTED) && !container.player.keepInBackground) {
            container.player.player.pause()
        }
        updateKeepScreenOn()
    }

    internal fun listenInBackground() {
        val manager = container.player
        if (manager.state.value.current == null) return
        ensureMediaSession()
        manager.keepInBackground = true
        updatePipParams()
        if (!manager.player.playWhenReady) manager.player.play()
        // Finish only the visible PiP activity. Playback belongs to the app's media service.
        if (isInPictureInPictureMode) {
            manager.inPictureInPicture = false
            finish()
        }
        else if (!moveTaskToBack(true)) {
            manager.keepInBackground = false
            updatePipParams()
        }
    }

    private val pipReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            val m = container.player
            when (intent?.getIntExtra(EXTRA_PIP_CONTROL, 0)) {
                1 -> m.seekBy(-10_000)
                2 -> m.togglePlay()
                3 -> m.seekBy(10_000)
                4 -> {
                    // Closes the little window; the sound goes on, with its controls in the notifications.
                    if (isInPictureInPictureMode) listenInBackground()
                    return
                }
                5 -> {
                    m.stop()
                    if (isInPictureInPictureMode) finish()
                    return
                }
            }
            updatePipParams()
        }
    }

    // the rotation exit only listens while the app is on screen
    override fun onPause() {
        super.onPause()
        exitListener?.disable()
        window.decorView.removeCallbacks(exitIfUpright)
        exitPending = false
        // Android can take ten seconds to tell an app that it has left the screen; the sound must not go on that long.
        if (television) window.decorView.postDelayed(leftTv, 700)
    }

    private val leftTv = Runnable {
        if (!isInPictureInPictureMode && !container.floating.shown.value) container.player.player.pause()
    }

    override fun onResume() {
        super.onResume()
        window.decorView.removeCallbacks(leftTv)
        if (!isInPictureInPictureMode) {
            // Opened again from the TV's own Home: straight back to the video that was in the window.
            if (television && container.floating.shown.value) openPlayer.trySend(Unit)
            container.floating.hide()
            container.player.keepInBackground = false
            updatePipParams()
        }
        if (fullscreen) exitListener?.enable()
    }

    private fun autoRotateOn(): Boolean =
        runCatching { Settings.System.getInt(contentResolver, Settings.System.ACCELEROMETER_ROTATION) == 1 }.getOrDefault(false)

    /** Whether the device's 0° sensor angle is landscape (most tablets), from the display rotation. */
    private fun naturalLandscape(): Boolean {
        @Suppress("DEPRECATION")
        val rotation = windowManager.defaultDisplay.rotation
        val landscape = resources.configuration.orientation == Configuration.ORIENTATION_LANDSCAPE
        val turned = rotation == android.view.Surface.ROTATION_90 || rotation == android.view.Surface.ROTATION_270
        return landscape != turned
    }

    override fun onDestroy() {
        window.decorView.removeCallbacks(pushPip)
        container.player.player.removeListener(playerListener)
        if (isFinishing && container.player.keepInBackground) container.player.inPictureInPicture = false
        runCatching { unregisterReceiver(pipReceiver) }
        orientationListener?.disable()
        exitListener?.disable()
        controllerFuture?.let { MediaController.releaseFuture(it) }
        super.onDestroy()
    }

    companion object {
        private val YOUTUBE = Regex("(?:.+\\.)?(?:youtube\\.com|youtu\\.be|youtube-nocookie\\.com)", RegexOption.IGNORE_CASE)

        /** By the address's host: "https://evil.example/?youtube.com" isn't one. */
        fun isYouTubeLink(link: String): Boolean {
            val uri = android.net.Uri.parse(link)
            return uri.scheme?.lowercase() in setOf("https", "http") && uri.host?.let(YOUTUBE::matches) == true
        }

        const val EXTRA_NOTICE = "notice"
        const val EXTRA_OPEN_PLAYER = "open_player"
        const val EXTRA_OPEN_DOWNLOADS = "open_downloads"
        private const val ACTION_PIP = "com.streamtube.app.PIP_CONTROL"
        private const val EXTRA_PIP_CONTROL = "control"
    }
}

/** Which of the screen's [modes] (id to rate) shows each picture of a video at [fps] equally long: the fastest whole multiple, if there is one. */
internal fun evenRate(modes: Map<Int, Float>, fps: Float): Int? = modes.mapNotNull { (id, rate) ->
    val times = rate / fps
    val whole = Math.round(times)
    // 60 for 29.97 still slips a picture every half a minute, so 59.94 goes first where the screen has it.
    val off = if (whole < 1) 1f else kotlin.math.abs(times - whole) / whole
    if (off < 0.002f) Triple(id, off < 0.0005f, rate) else null
}.maxWithOrNull(compareBy({ it.second }, { it.third }))?.first
