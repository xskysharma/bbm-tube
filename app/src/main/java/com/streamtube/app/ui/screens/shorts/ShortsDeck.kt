package com.streamtube.app.ui.screens.shorts

import android.app.ActivityManager
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.VideoSize
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.ExoPlayer
import com.streamtube.app.AppContainer
import com.streamtube.app.data.model.VideoDetails
import com.streamtube.app.data.model.VideoItem
import com.streamtube.app.player.MediaSources
import com.streamtube.app.player.applySilentVideo
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

/**
 * The players behind the Shorts pages. Each page on screen has one of its own: the Short being left keeps
 * its last frame until it is out of sight, and the next one already has its first frame when it slides in.
 * Only one plays at a time, on players of their own, so the main player keeps its queue.
 */
class ShortsDeck(private val c: AppContainer) {
    private val players = LinkedHashSet<ShortPlayer>()
    private var current: ShortPlayer? = null
    var covered = false
        set(value) {
            if (field == value) return
            field = value
            syncVisibility()
        }
    private var started = true
    private var onScreen = true
    private var resumeOnReturn = false
    /** Phones short of memory open one video decoder at a time. */
    private val roomy = c.context.getSystemService(ActivityManager::class.java)?.isLowRamDevice != true

    private val _busy = MutableStateFlow(false)
    /** Whether a Short plays or is about to: the screen stays on. */
    val busy: StateFlow<Boolean> = _busy.asStateFlow()
    private val _ended = MutableSharedFlow<Unit>(extraBufferCapacity = 1)
    /** The Short on screen has come to its end (when it doesn't repeat). */
    val ended: SharedFlow<Unit> = _ended.asSharedFlow()

    var repeat = true
        set(value) { field = value; players.forEach { it.repeats(value) } }

    fun player(id: String): ShortPlayer = ShortPlayer(c, id, ::changed).also { it.repeats(repeat); players += it }

    private fun changed(p: ShortPlayer, state: Int) {
        if (p !== current) return
        _busy.value = p.player.playWhenReady && (state == Player.STATE_READY || state == Player.STATE_BUFFERING)
        if (state == Player.STATE_ENDED && !repeat) _ended.tryEmit(Unit)
    }

    /** Plays this Short from its start and stops the one before it, which stays as it is on screen. */
    suspend fun play(p: ShortPlayer, v: VideoItem, fresh: Boolean): VideoDetails {
        if (current !== p) {
            current?.leave(keepDecoder = roomy)
            current = p
        }
        return p.enter(v, fresh) { if (onScreen) true else { resumeOnReturn = true; false } }
    }

    /** Gets a neighbour ready, once the Short on screen has what it needs. */
    suspend fun prepare(p: ShortPlayer, v: VideoItem): VideoDetails? {
        val now = current
        // The one just left stays ready for going back to it.
        if (p.wasOpen) return p.details
        // The first page is composed together with its neighbour: let it take its place first.
        if (now == null) delay(300)
        withTimeoutOrNull(8_000) { current?.ready?.first { it } }
        val d = runCatching { c.youtube.video(v.id) }.getOrNull() ?: return null
        if (roomy && p !== current) p.warmUp(d)
        return d
    }

    fun drop(p: ShortPlayer) {
        players -= p
        if (current === p) { current = null; _busy.value = false }
        p.release()
    }

    /** Shorts have no background playback: they stop with the app and go on when it's back. */
    fun leftScreen() {
        started = false
        syncVisibility()
        players.forEach { if (it !== current) it.cool() }
    }

    fun backOnScreen() {
        started = true
        syncVisibility()
    }

    // A chooser may also stop the activity. Only the first transition saves playback intent.
    private fun syncVisibility() {
        val visible = started && !covered
        if (visible == onScreen) return
        onScreen = visible
        if (!visible) {
            resumeOnReturn = current?.player?.playWhenReady == true
            current?.player?.pause()
        } else {
            if (resumeOnReturn) current?.player?.play()
            resumeOnReturn = false
        }
    }

    fun close() {
        players.toList().forEach(::drop)
    }
}

/** One Short and the player that belongs to it for as long as its page exists. */
class ShortPlayer(private val c: AppContainer, val id: String, private val onChange: (ShortPlayer, Int) -> Unit) {
    val player: ExoPlayer = ExoPlayer.Builder(c.context)
        .setAudioAttributes(AudioAttributes.Builder().setUsage(C.USAGE_MEDIA).setContentType(C.AUDIO_CONTENT_TYPE_MOVIE).build(), true)
        .setHandleAudioBecomingNoisy(true)
        // A Short that is swiped away must not hold up the next one.
        .setReleaseTimeoutMs(200)
        .setDetachSurfaceTimeoutMs(1_000)
        // Three of these exist at once: enough for a smooth start, without filling the memory.
        .setLoadControl(DefaultLoadControl.Builder().setBufferDurationsMs(8_000, 20_000, 500, 1_500).setTargetBufferBytes(16 * 1024 * 1024).setPrioritizeTimeOverSizeThresholds(false).build())
        .build()

    private val _ready = MutableStateFlow(false)
    /** The first frame of this very Short is drawn, so its cover can go. */
    val ready: StateFlow<Boolean> = _ready.asStateFlow()
    private val _shape = MutableStateFlow(16f / 9f)
    /** How many times as tall as wide the video is. */
    val shape: StateFlow<Float> = _shape.asStateFlow()
    private val _error = MutableStateFlow<String?>(null)
    /** Why it stopped, once a second try has failed too. */
    val error: StateFlow<String?> = _error.asStateFlow()

    var details: VideoDetails? = null
        private set
    var wasOpen = false
        private set
    private var open = false
    private var loaded = false
    private var retried = false
    private var released = false

    /** Its own report to the account's history, so the main player's goes on when it plays again. */
    private val reporter = com.streamtube.app.data.account.WatchReporter(c.account, c.settings, c.scope)
    private val position get() = player.currentPosition.coerceAtLeast(0) / 1000.0
    private val callMode = c.scope.launch(Dispatchers.Main.immediate) {
        var muted = false
        c.player.calls.silent.collect { next ->
            if (!released && next != muted) {
                muted = next
                player.applySilentVideo(next)
            }
        }
    }
    private val ticker = c.scope.launch(Dispatchers.Main) {
        while (true) {
            delay(1000)
            if (open && player.isPlaying) reporter.progress(position, playing = true)
        }
    }

    init {
        player.addListener(object : Player.Listener {
            override fun onRenderedFirstFrame() { _ready.value = true }

            override fun onVideoSizeChanged(size: VideoSize) {
                if (size.width > 0 && size.height > 0) _shape.value = size.height / (size.width * size.pixelWidthHeightRatio)
            }

            override fun onPlaybackStateChanged(state: Int) = onChange(this@ShortPlayer, state)
            override fun onPlayWhenReadyChanged(on: Boolean, reason: Int) = onChange(this@ShortPlayer, player.playbackState)

            override fun onIsPlayingChanged(isPlaying: Boolean) {
                if (open && !isPlaying && player.playbackState == Player.STATE_READY && !player.playWhenReady) reporter.progress(position, playing = false)
            }

            override fun onPositionDiscontinuity(oldPosition: Player.PositionInfo, newPosition: Player.PositionInfo, reason: Int) {
                if (open && reason == Player.DISCONTINUITY_REASON_SEEK) reporter.seeked(newPosition.positionMs / 1000.0)
            }

            // Stream addresses expire, and YouTube sometimes rejects one: fetch new ones once and go on.
            override fun onPlayerError(error: PlaybackException) {
                loaded = false
                // A neighbour that couldn't be warmed up starts afresh when it is its turn.
                if (!open) return
                if (retried) { _error.value = "This Short couldn't be played."; return }
                retried = true
                val at = player.currentPosition
                c.scope.launch(Dispatchers.Main) {
                    runCatching { c.youtube.video(id, forceRefresh = true) }
                        .mapCatching { if (!released) { val go = player.playWhenReady; load(it, at); if (go) player.play() } }
                        .onFailure { _error.value = com.streamtube.app.ui.describe(it) }
                }
            }
        })
    }

    fun repeats(on: Boolean) { player.repeatMode = if (on) Player.REPEAT_MODE_ONE else Player.REPEAT_MODE_OFF }

    // ExoPlayer may only be touched on the main thread, whatever thread a fetch resumed on.
    private suspend fun load(d: VideoDetails, atMs: Long) {
        // Writing and reading the list of streams takes a few frames' time.
        val source = withContext(Dispatchers.Default) { MediaSources.build(d, audioOnly = false) }
        place(d, source, atMs)
    }

    private suspend fun place(d: VideoDetails, source: androidx.media3.exoplayer.source.MediaSource, atMs: Long) = withContext(Dispatchers.Main.immediate) {
        if (released) return@withContext
        details = d
        player.setMediaSource(source, atMs)
        player.prepare()
        loaded = true
    }

    /** The first frame and a few seconds, without a sound. */
    suspend fun warmUp(d: VideoDetails) {
        if (loaded || open || released) return
        runCatching { load(d, 0) }
    }

    /** Out of sight a neighbour gives its decoder and its buffer back; it loads again when it is its turn. */
    fun cool() {
        if (open || !loaded || released) return
        loaded = false
        _ready.value = false
        player.stop()
    }

    suspend fun enter(v: VideoItem, fresh: Boolean, mayPlay: () -> Boolean): VideoDetails {
        open = true
        _error.value = null
        retried = false
        player.setPlaybackSpeed(1f)
        if (wasOpen && loaded) player.seekTo(0)
        wasOpen = true
        val d = if (loaded && !fresh) details ?: c.youtube.video(id) else c.youtube.video(id, forceRefresh = fresh).also { load(it, 0) }
        withContext(Dispatchers.Main.immediate) {
            if (released || !open) return@withContext
            if (mayPlay()) player.play()
            reporter.begin(d.id, 0.0, d.durationSec.toDouble())
        }
        c.library.recordWatch(d.toVideoItem().copy(isShort = true))
        return d
    }

    fun leave(keepDecoder: Boolean) {
        if (!open) return
        reporter.finish(position)
        open = false
        player.pause()
        if (!keepDecoder) { player.stop(); loaded = false }
    }

    fun release() {
        if (released) return
        released = true
        leave(keepDecoder = true)
        callMode.cancel()
        ticker.cancel()
        reporter.close()
        player.release()
    }
}
