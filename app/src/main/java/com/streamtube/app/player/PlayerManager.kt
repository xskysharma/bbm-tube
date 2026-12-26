package com.streamtube.app.player

import com.streamtube.app.ui.isTelevision
import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import androidx.compose.runtime.Immutable
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.ProcessLifecycleOwner
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.Format
import androidx.media3.common.MimeTypes
import androidx.media3.common.PlaybackException
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.Player
import androidx.media3.common.TrackSelectionOverride
import androidx.media3.common.Tracks
import androidx.media3.common.VideoSize
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.trackselection.DefaultTrackSelector
import com.streamtube.app.data.LibraryRepository
import com.streamtube.app.data.YouTubeRepository
import com.streamtube.app.data.account.WatchReporter
import com.streamtube.app.data.model.VideoDetails
import com.streamtube.app.data.model.VideoItem
import com.streamtube.app.data.prefs.K
import com.streamtube.app.data.prefs.SegmentAction
import com.streamtube.app.data.prefs.SettingsRepository
import com.streamtube.app.data.services.Segment
import com.streamtube.app.data.services.SponsorBlock
import com.streamtube.app.data.ytdlp.YtDlp
import com.streamtube.app.data.ytdlp.YtDlpDetails
import com.streamtube.app.ui.youTubeReason
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.async
import kotlinx.coroutines.launch
import kotlin.math.min

@Immutable
data class QualityOption(val height: Int, val fps: Int, val label: String)

@Immutable
data class TrackOption(val id: String, val label: String, val language: String?)

@Immutable
data class PlayerState(
    val current: VideoItem? = null,
    val details: VideoDetails? = null,
    val loading: Boolean = false,
    val error: String? = null,
    val isPlaying: Boolean = false,
    val buffering: Boolean = false,
    val ended: Boolean = false,
    val speed: Float = 1f,
    /** A live stream is playing faster until it is live again. */
    val catchingUp: Boolean = false,
    val loop: Boolean = false,
    val audioOnly: Boolean = false,
    val queue: List<VideoItem> = emptyList(),
    val queueIndex: Int = 0,
    val queueTitle: String? = null,
    val qualities: List<QualityOption> = emptyList(),
    val selectedQuality: Int = 0,
    val playingQuality: Int = 0,
    val renderedSize: String? = null,
    val audioTracks: List<TrackOption> = emptyList(),
    val selectedAudio: String? = null,
    val captions: List<TrackOption> = emptyList(),
    val selectedCaption: String? = null,
    val segments: List<Segment> = emptyList(),
    val skipPrompt: Segment? = null,
    val aspectRatio: Float = 16f / 9f,
    val sleepAt: Long = 0,
    val sleepAtEnd: Boolean = false,
    /** Playing a downloaded file instead of a YouTube stream. */
    val offline: Boolean = false,
    /** Seconds until autoplay moves on to Up next (0: no countdown). */
    val autoplayIn: Int = 0,
    /** What is being tried while a stubborn video loads. */
    val note: String? = null,
    /** The "most replayed" curve, 0..1 along the video; empty when YouTube has none. */
    val heatmap: List<Float> = emptyList(),
) {
    /** Only rendered frames establish the current resolution, even with a fixed track. */
    val qualitySummary: String get() = when {
        audioOnly -> "Audio only"
        selectedQuality == 0 -> if (playingQuality > 0) "Auto (${playingQuality}p)" else "Auto"
        playingQuality <= 0 -> "${selectedQuality}p requested"
        playingQuality == selectedQuality -> "${playingQuality}p"
        else -> "${playingQuality}p now"
    }

    val hasNext: Boolean get() = queueIndex < queue.lastIndex || (details?.related?.any { it is VideoItem } == true)
    val hasPrevious: Boolean get() = queueIndex > 0
    /** Adds [video] to the queue, moving it if it was already there; the current video keeps its place. */
    fun withQueued(video: VideoItem, next: Boolean): PlayerState {
        val playing = current ?: return this
        fun moves(v: VideoItem) = v.id == video.id && v.id != playing.id
        val index = queueIndex - queue.take(queueIndex).count(::moves)
        val q = queue.filterNot(::moves).toMutableList()
        q.add(if (next) (index + 1).coerceAtMost(q.size) else q.size, video)
        return copy(queue = q, queueIndex = index)
    }

    val upNext: VideoItem? get() = queue.getOrNull(queueIndex + 1) ?: details?.related?.filterIsInstance<VideoItem>()?.firstOrNull { !it.isLive }
}

@Immutable
data class Progress(val positionMs: Long = 0, val durationMs: Long = 0, val bufferedMs: Long = 0, val live: Boolean = false,
    val seekable: Boolean = true,
    val liveTargetMs: Long? = null,
) {
    // A live window usually extends past the safe playback point by several segments.
    val railEndMs: Long get() = if (live) (liveTargetMs ?: durationMs).coerceIn(0L, durationMs.coerceAtLeast(0L)) else durationMs
    private val toleranceMs: Long get() = if (liveTargetMs == null) LIVE_EDGE_MS else 2_000L
    /** How far behind the newest moment a live stream is playing. */
    val behindMs: Long get() = if (live) (railEndMs - positionMs).coerceAtLeast(0) else 0
    val atLiveEdge: Boolean get() = behindMs <= toleranceMs
    /** Whether there is enough of a live stream to go back in. */
    val canRewindLive: Boolean get() = live && seekable && railEndMs > 2_000L
    /** How long catching up takes: each second of it gains half a second. */
    val catchUpMs: Long get() = ((behindMs - toleranceMs).coerceAtLeast(0) / (CATCH_UP_SPEED - 1f)).toLong()

    companion object {
        /** Playback runs about 15 s before the last segment and playlists refresh every few seconds. */
        const val LIVE_EDGE_MS = 30_000L
        const val CATCH_UP_SPEED = 1.5f
    }
}

sealed interface PlayerEvent {
    data class Skipped(val segment: Segment, val fromMs: Long) : PlayerEvent
    data class Message(val text: String) : PlayerEvent
}

/**
 * Owns the app's single ExoPlayer: loading videos, the play queue, quality / audio /
 * caption choices, SponsorBlock skipping, resume positions and history.
 * The watch page, mini player, notification and picture-in-picture all show this player.
 */
private const val AUTOPLAY_SECONDS = 5
private const val MAX_RECOVERIES = 5

/** How YouTube, NewPipe and yt-dlp all put it. */
/** In the message shown when YouTube doubts this network. */
const val BOT_CHECK = "temporarily declined this playback request"
internal const val NO_PUBLIC_STREAM = "YouTube did not provide a public stream for this video."

internal fun publicPlaybackMessage(message: String): String {
    val lower = message.lowercase()
    return if (listOf("sign in", "sign-in", "log in", "login_required", "age_check_required",
            "confirm your age", "not a bot", "--cookies", "members-only").any { it in lower })
        NO_PUBLIC_STREAM else message
}

internal const val BLOCKED_HERE = "in your country"

class PlayerManager(
    private val context: Context,
    private val scope: CoroutineScope,
    private val yt: YouTubeRepository,
    private val library: LibraryRepository,
    private val settings: SettingsRepository,
    private val sponsorBlock: SponsorBlock,
    private val reporter: WatchReporter? = null,
    private val engine: YtDlp? = null,
) {
    internal val calls = CallPlayback(context, scope)
    val trackSelector = DefaultTrackSelector(context)

    val player: ExoPlayer = ExoPlayer.Builder(context, DefaultRenderersFactory(context).setEnableDecoderFallback(true))
        .setTrackSelector(trackSelector)
        .setLoadControl(
            DefaultLoadControl.Builder()
                // Starts after under a second of video, then reads well ahead.
                // What was watched counts against the same memory: 20 s of it left a 4K video next to nothing ahead,
                // and the picture stood still at every hiccup. Rewinds come from the cache on disk instead.
                .setBufferDurationsMs(30_000, 90_000, 750, 1_500)
                .setBackBuffer(if (context.isTelevision()) 2_000 else 4_000, true)
                // The buffer is part of the app's own memory, which a small TV box has little of:
                // filling it leaves Android tidying up memory in the middle of the picture.
                .setTargetBufferBytes((Runtime.getRuntime().maxMemory() / 4).coerceIn(24L shl 20, 112L shl 20).toInt())
                .build()
        )
        .setAudioAttributes(AudioAttributes.Builder().setUsage(C.USAGE_MEDIA).setContentType(C.AUDIO_CONTENT_TYPE_MOVIE).build(), true)
        .setHandleAudioBecomingNoisy(true)
        .setWakeMode(C.WAKE_MODE_NETWORK)
        .setSeekBackIncrementMs(10_000)
        .setSeekForwardIncrementMs(10_000)
        // The caller, which is the screen, waits for these.
        .setDetachSurfaceTimeoutMs(1_000)
        .build()

    /** Pictures a second of the video that is playing; 0 while there is none or it is unknown. */
    val videoRate = MutableStateFlow(0f)
    private val _state = MutableStateFlow(PlayerState())
    val state: StateFlow<PlayerState> = _state.asStateFlow()

    private val _progress = MutableStateFlow(Progress())
    val progress: StateFlow<Progress> = _progress.asStateFlow()

    private val _events = MutableSharedFlow<PlayerEvent>(extraBufferCapacity = 8)
    val events: SharedFlow<PlayerEvent> = _events

    /** Set by the activity: while in picture-in-picture the app counts as visible. */
    @Volatile var inPictureInPicture = false
    /** Asked for with the little window's background button: overrides the background setting until the app is opened again. */
    @Volatile var keepInBackground = false
    private val television = context.isTelevision()

    private val smooth = SmoothPlayback()
    private var wasReady = false
    private var lastSeek = 0L
    /** The video whose quality was picked by hand: that stays as it is. */
    private var pickedFor: String? = null
    private var loadJob: Job? = null
    /** New addresses are on their way after an error: Play then only says that it should go on. */
    private var recovery: Job? = null
    /** Looks after a video that waits and waits. */
    private var waiting: Job? = null
    private var reconnected = false
    /** Counts loads, so a slow answer for a video that was left can't replace the one playing now. */
    private var loadId = 0
    private var tickJob: Job? = null
    private var skippedThisView = mutableSetOf<String>()
    private var recordedHistory = false
    private var retriedAfterError = false
    /** Reloads after an error for this video, so one that keeps failing stops instead of looping. */
    private var recoveries = 0
    private var engineTried = false
    /** This live stream's DASH source failed: play HLS, which reaches back less far. */
    private var liveHls = false
    /** YouTube refused to serve a DASH live stream: don't lose time on it again until the app restarts. */
    private var dashRefused = false
    private var lastRecovery = 0L
    private var lastEdgeReset: Long? = null
    private var liveDashPlayed = false
    private var prefetched: String? = null
    private var loudness: android.media.audiofx.LoudnessEnhancer? = null
    private var equaliser: Equaliser? = null
    private var lastSavedAt = 0L

    init {
        if (!television) scope.launch {
            var muted = false
            calls.silent.collect { next ->
                if (next != muted) {
                    muted = next
                    if (next && C.TRACK_TYPE_VIDEO in player.trackSelectionParameters.disabledTrackTypes) player.pause()
                    player.applySilentVideo(next)
                    if (next && _state.value.audioOnly) setAudioOnly(false)
                }
            }
        }
        player.addAnalyticsListener(object : androidx.media3.exoplayer.analytics.AnalyticsListener {
            override fun onDroppedVideoFrames(eventTime: androidx.media3.exoplayer.analytics.AnalyticsListener.EventTime, droppedFrames: Int, elapsedMs: Long) {
                val now = android.os.SystemClock.elapsedRealtime()
                if (now - lastSeek > 5_000 && smooth.dropped(droppedFrames, elapsedMs, videoRate.value, now)) stepDown("this device")
            }
        })
        player.addListener(object : Player.Listener {
            override fun onIsPlayingChanged(isPlaying: Boolean) {
                _state.update { it.copy(isPlaying = isPlaying) }
                if (isPlaying) startTicker() else savePosition()
                // A pause by the user (not buffering or the end) goes to the account's history at once.
                if (!isPlaying && player.playbackState == Player.STATE_READY && !player.playWhenReady) {
                    reporter?.progress(seconds(player.currentPosition), playing = false)
                }
            }

            override fun onPositionDiscontinuity(oldPosition: Player.PositionInfo, newPosition: Player.PositionInfo, reason: Int) {
                if (reason == Player.DISCONTINUITY_REASON_SEEK) lastSeek = android.os.SystemClock.elapsedRealtime()
                if (reason == Player.DISCONTINUITY_REASON_SEEK) reporter?.seeked(seconds(newPosition.positionMs))
            }

            override fun onPlaybackStateChanged(playbackState: Int) {
                // Waiting in the middle of a video, and not because of a seek.
                if (playbackState == Player.STATE_BUFFERING && wasReady && player.playWhenReady && android.os.SystemClock.elapsedRealtime() - lastSeek > 5_000 && smooth.stalled(android.os.SystemClock.elapsedRealtime())) stepDown("the connection")
                wasReady = playbackState == Player.STATE_READY
                watchWaiting()
                _state.update {
                    it.copy(buffering = playbackState == Player.STATE_BUFFERING, ended = playbackState == Player.STATE_ENDED)
                }
                if (playbackState == Player.STATE_READY) {
                    retriedAfterError = false
                    if (_state.value.details?.isLive == true && !liveHls) liveDashPlayed = true
                    if (!recordedHistory) {
                        recordedHistory = true
                        _state.value.details?.let { d ->
                            scope.launch { library.recordWatch(d.toVideoItem()) }
                            reporter?.begin(d.id, seconds(player.currentPosition), d.durationSec.toDouble())
                        }
                    }
                }
                if (playbackState == Player.STATE_ENDED) onEnded()
                updateProgress()
            }

            override fun onPlayWhenReadyChanged(playWhenReady: Boolean, reason: Int) = watchWaiting()

            override fun onMediaItemTransition(mediaItem: androidx.media3.common.MediaItem?, reason: Int) {
                // Each time round a loop skips its segments again.
                if (reason == Player.MEDIA_ITEM_TRANSITION_REASON_REPEAT) skippedThisView.clear()
            }

            override fun onTracksChanged(tracks: Tracks) = readTracks(tracks)

            override fun onRenderedFirstFrame() {
                // A replacement source may render the same size without a new size event.
                val size = player.videoSize
                if (size.width > 0 && size.height > 0) {
                    _state.update { it.copy(playingQuality = DashManifest.quality(size.width, size.height), renderedSize = "${size.width} x ${size.height}") }
                }
            }

            override fun onVideoSizeChanged(videoSize: VideoSize) {
                videoRate.value = if (videoSize.width > 0) player.videoFormat?.frameRate?.takeIf { it > 1f } ?: 0f else 0f
                if (videoSize.width > 0 && videoSize.height > 0) {
                    val ratio = videoSize.width * videoSize.pixelWidthHeightRatio / videoSize.height
                    _state.update { it.copy(aspectRatio = ratio, playingQuality = DashManifest.quality(videoSize.width, videoSize.height), renderedSize = "${videoSize.width} x ${videoSize.height}") }
                } else {
                    _state.update { it.copy(playingQuality = 0, renderedSize = null) }
                }
            }

            override fun onPlaybackParametersChanged(playbackParameters: PlaybackParameters) {
                _state.update { it.copy(speed = playbackParameters.speed) }
            }

            override fun onPlayerError(error: PlaybackException) = handleError(error)

            override fun onAudioSessionIdChanged(audioSessionId: Int) {
                runCatching { loudness?.release() }
                loudness = null
                runCatching { equaliser?.release() }
                equaliser = null
                applySound()
            }
        })

        ProcessLifecycleOwner.get().lifecycle.addObserver(object : DefaultLifecycleObserver {
            override fun onStart(owner: LifecycleOwner) {
                if (!television) calls.refresh()
                keepInBackground = false
                heldAway = false
                // Also while only the sound plays: whatever comes next may have a picture.
                trackSelector.parameters = trackSelector.buildUponParameters()
                    .setTrackTypeDisabled(C.TRACK_TYPE_VIDEO, false)
                    .build()
            }

            override fun onStop(owner: LifecycleOwner) {
                savePosition()
                // A TV keeps playing only in its small window: nothing on it would show the sound's controls.
                val background = !television && !calls.silent.value && (settings.current.backgroundPlay || keepInBackground)
                if (!inPictureInPicture && !background) {
                    // What is still loading must not start once nobody is there.
                    heldAway = true
                    cancelAutoplay()
                    player.pause()
                    // Left for longer than a glance: the decoder goes back to the phone.
                    idle.postDelayed(letGo, 30_000)
                } else if (!inPictureInPicture && background) {
                    dropPicture()
                }
            }
        })
        if (television) TvPower(context) { savePosition(); player.pause() }.watch()
        applyTrackPreferences()
        applySound()
    }

    /** Skip silence, the equaliser and the extra loudness, from Settings. */
    /** Set while a video that is still loading must not start: the app was left, or Shorts are on screen. */
    private var heldAway = false
    private var heldByShorts = false

    /** Shorts take over: the video stops, and one that is still loading waits. */
    fun holdForShorts(on: Boolean) {
        heldByShorts = on
        if (on) { cancelAutoplay(); player.pause() }
    }

    /** Drops video decoding while playing in the background, so the sound stays smooth and the battery lasts. */
    private val idle = android.os.Handler(android.os.Looper.getMainLooper())
    private val letGo = Runnable { if (heldAway && !inPictureInPicture) dropPicture() }

    fun dropPicture() {
        trackSelector.parameters = trackSelector.buildUponParameters().setTrackTypeDisabled(C.TRACK_TYPE_VIDEO, true).build()
    }

    fun applySound() {
        val s = settings.current
        player.skipSilenceEnabled = s.skipSilence
        val session = player.audioSessionId
        val preset = SoundPreset.of(s.equaliser)
        // Not every phone has an equaliser: without one the sound just stays as it is.
        if (session != C.AUDIO_SESSION_ID_UNSET && (preset != SoundPreset.Off || equaliser != null)) runCatching {
            (equaliser ?: Equaliser(session).also { equaliser = it }).apply(preset)
        }
        if (s.volumeBoost <= 0) { runCatching { loudness?.enabled = false }; return }
        if (session == C.AUDIO_SESSION_ID_UNSET) return
        runCatching {
            val e = loudness ?: android.media.audiofx.LoudnessEnhancer(session).also { loudness = it }
            e.setTargetGain(s.volumeBoost * 100)
            e.enabled = true
        }
    }

    // ------------------------------------------------------------------ loading

    /** Plays [video]. With [queue], plays through it; otherwise the related videos follow. */
    fun play(video: VideoItem, queue: List<VideoItem>? = null, queueTitle: String? = null, startMs: Long? = null) {
        val q = queue?.takeIf { it.isNotEmpty() } ?: listOf(video)
        val index = q.indexOfFirst { it.id == video.id }.coerceAtLeast(0)
        _state.update { it.copy(queue = q, queueIndex = index, queueTitle = if (queue != null) queueTitle else null) }
        load(video, startMs)
    }

    fun playQueueIndex(index: Int) {
        val q = _state.value.queue
        if (index !in q.indices) return
        _state.update { it.copy(queueIndex = index) }
        load(q[index], null)
    }

    fun addToQueue(video: VideoItem, next: Boolean) {
        if (_state.value.current == null) play(video) else _state.update { it.withQueued(video, next) }
    }

    fun removeFromQueue(index: Int) {
        _state.update { s ->
            if (index == s.queueIndex || index !in s.queue.indices) return@update s
            val q = s.queue.toMutableList().apply { removeAt(index) }
            s.copy(queue = q, queueIndex = if (index < s.queueIndex) s.queueIndex - 1 else s.queueIndex)
        }
    }

    fun moveInQueue(from: Int, to: Int) {
        _state.update { s ->
            if (from !in s.queue.indices || to !in s.queue.indices) return@update s
            val q = s.queue.toMutableList()
            val item = q.removeAt(from)
            q.add(to, item)
            val cur = s.current?.id
            s.copy(queue = q, queueIndex = q.indexOfFirst { it.id == cur }.coerceAtLeast(0))
        }
    }

    /** Plays a downloaded file. Details (comments, related) still load from YouTube when online. */
    fun playOffline(video: VideoItem, uri: android.net.Uri) {
        cancelAutoplay()
        stopCatchingUp()
        heldByShorts = false
        savePosition()
        finishReport()
        loadJob?.cancel()
        recovery?.cancel(); waiting?.cancel()
        loadId++
        com.streamtube.app.data.net.NetworkOptions.detour(false)
        skippedThisView = mutableSetOf()
        smooth.reset()
        recordedHistory = false
        pickedFor = null
        retriedAfterError = true
        val stub = VideoDetails(
            id = video.id, title = video.title, description = "", descriptionIsHtml = false,
            channelName = video.channelName, channelUrl = video.channelUrl, channelAvatar = video.channelAvatar,
            channelSubscribers = -1, channelVerified = false, viewCount = -1, likeCount = -1,
            uploadedText = null, uploadedAt = null, durationSec = video.durationSec, thumbnail = video.thumbnail,
            isLive = false, isShort = false, hlsUrl = null, dashUrl = null, videoStreams = emptyList(),
            audioStreams = emptyList(), muxedStreams = emptyList(), chapters = emptyList(), captions = emptyList(),
            storyboards = emptyList(), related = emptyList(), tags = emptyList(), category = null, license = null, ageLimit = 0,
        )
        _state.update {
            PlayerState(
                current = video, details = stub, queue = listOf(video), offline = true, speed = it.speed,
                aspectRatio = 16f / 9f, sleepAt = it.sleepAt, sleepAtEnd = it.sleepAtEnd,
            )
        }
        _progress.value = Progress(durationMs = video.durationSec * 1000)
        val meta = androidx.media3.common.MediaMetadata.Builder()
            .setTitle(video.title)
            .setArtist(video.channelName)
            .setDisplayTitle(video.title)
            .apply { if (video.thumbnail.isNotBlank()) setArtworkUri(android.net.Uri.parse(video.thumbnail)) }
            .build()
        player.stop()
        player.setMediaItem(androidx.media3.common.MediaItem.Builder().setUri(uri).setMediaId(video.id).setMediaMetadata(meta).build())
        applyRepeat()
        player.prepare()
        player.playWhenReady = true
        loadJob = scope.launch {
            val length = video.durationSec * 1000
            val start = if (!settings.current.resumePlayback) null else library.resumePosition(video.id).takeIf { it > 5_000 && (length <= 0 || it < length - 15_000) }
            if (start != null) player.seekTo(start)
            // Fill in description, chapters and comments when the network allows it.
            runCatching { yt.video(video.id) }.onSuccess { d ->
                if (_state.value.current?.id == video.id) _state.update {
                    it.copy(details = d.copy(videoStreams = emptyList(), audioStreams = emptyList(), muxedStreams = emptyList(), storyboards = emptyList()), current = mergeItem(video, d))
                }
            }
        }
    }

    private fun load(video: VideoItem, startMs: Long?) {
        cancelAutoplay()
        heldByShorts = false
        stopCatchingUp()
        savePosition()
        // A retry of the same video goes on with the same report.
        if (video.id != _state.value.current?.id) {
            pickedFor = null
            finishReport()
        }
        loadJob?.cancel()
        recovery?.cancel(); waiting?.cancel()
        loadId++
        com.streamtube.app.data.net.NetworkOptions.detour(false)
        skippedThisView = mutableSetOf()
        recordedHistory = false
        recoveries = 0
        lastEdgeReset = null
        engineTried = false
        liveHls = dashRefused
        liveDashPlayed = false
        retriedAfterError = false
        val s = settings.current
        _state.update {
            it.copy(
                current = video, details = null, loading = true, error = null, ended = false, offline = false,
                note = null, heatmap = emptyList(), segments = emptyList(), skipPrompt = null, qualities = emptyList(), captions = emptyList(),
                audioTracks = emptyList(), aspectRatio = 16f / 9f, playingQuality = 0, renderedSize = null,
                audioOnly = s.audioOnly && (television || !calls.silent.value), loop = it.loop || (s.loop && it.current == null),
                selectedQuality = if (video.id == pickedFor) it.selectedQuality else defaultQuality(),
            )
        }
        player.stop()
        player.clearMediaItems()
        _progress.value = Progress(durationMs = video.durationSec * 1000)
        loadJob = scope.launch {
            try {
                // Where it was left is looked up meanwhile.
                val saved = saving
                val left = async { saved?.join(); if (s.resumePlayback && startMs == null) runCatching { library.resumePosition(video.id) }.getOrDefault(0L) else 0L }
                val details = fetch(video.id)
                if (s.heatmap && !details.isLive) scope.launch {
                    val curve = runCatching { com.streamtube.app.data.innertube.Heatmap.fetch(details.id) }.getOrDefault(emptyList())
                    if (_state.value.details?.id == details.id) _state.update { it.copy(heatmap = curve) }
                }
                val sbJob = if (s.sbEnabled && !details.isLive) scope.launch { loadSegments(details.id) } else null
                _state.update { it.copy(details = details, current = mergeItem(video, details)) }
                val start = startMs?.takeIf { it > 0 }
                    ?: if (s.resumePlayback && !details.isLive) (if (details.id == video.id && startMs == null) left.await() else library.resumePosition(details.id)).takeIf {
                        it > 5_000 && (details.durationSec == 0L || it < details.durationSec * 1000 - 15_000)
                    } ?: 0L else 0L
                prepare(details, start, ready = sourceOf(details))
                applySpeed(details)
                sbJob?.join()
            } catch (e: Exception) {
                if (e is kotlinx.coroutines.CancellationException) throw e
                _state.update { it.copy(loading = false, note = null, error = friendlyError(e)) }
            }
        }
    }

    /** The video's details from the built-in extractor or, when that has nothing playable, from yt-dlp. */
    private suspend fun fetch(id: String, forceRefresh: Boolean = false): VideoDetails {
        val failure = try {
            val d = yt.video(id, forceRefresh)
            if (MediaSources.playable(d)) return d
            IllegalStateException("No playable streams were found for this video")
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: Exception) {
            e
        }
        val net = com.streamtube.app.data.net.NetworkOptions
        if (blockedHere(failure) && net.canDetour) {
            net.detour(true)
            _state.update { if (it.current?.id == id) it.copy(note = "Blocked in your country: trying your proxy…") else it }
            try {
                val d = yt.video(id, true)
                if (MediaSources.playable(d)) return d
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                android.util.Log.w("PlayerManager", "the proxy didn't help", e)
            } finally {
                _state.update { if (it.current?.id == id) it.copy(note = null) else it }
            }
        }
        if (!worthAskingEngine(failure)) throw failure
        return fromEngine(id) ?: throw failure
    }

    private fun worthAskingEngine(e: Throwable): Boolean {
        val name = e::class.java.simpleName
        return engine != null && settings.current.ytdlpFallback && !name.contains("Private") &&
            e !is java.net.UnknownHostException && e !is java.net.ConnectException
    }

    private suspend fun fromEngine(id: String): VideoDetails? {
        val e = engine ?: return null
        engineTried = true
        _state.update { if (it.current?.id == id) it.copy(note = "Trying yt-dlp…") else it }
        return try {
            val d = YtDlpDetails.load(e, id)
            if (!MediaSources.playable(d)) return null
            // yt-dlp only describes the video itself: Up next and the avatar come from YouTube's pages.
            d.copy(
                related = runCatching { com.streamtube.app.data.innertube.YouTubeWeb.related(id) }.getOrDefault(emptyList()),
                channelAvatar = runCatching { yt.channelAvatar(d.channelUrl) }.getOrNull(),
            )
        } catch (x: kotlinx.coroutines.CancellationException) {
            throw x
        } catch (x: Exception) {
            android.util.Log.w("PlayerManager", "yt-dlp fallback failed", x)
            null
        } finally {
            _state.update { if (it.current?.id == id) it.copy(note = null) else it }
        }
    }

    private fun mergeItem(v: VideoItem, d: VideoDetails) = d.toVideoItem().copy(
        thumbnail = v.thumbnail.ifBlank { d.thumbnail },
        channelAvatar = d.channelAvatar ?: v.channelAvatar,
    )

    /** The list of streams takes a few frames' time to write and read: not on the thread that draws. */
    private suspend fun sourceOf(details: VideoDetails): Pair<Boolean, androidx.media3.exoplayer.source.MediaSource> {
        val soundOnly = _state.value.audioOnly
        val hls = liveHls
        return soundOnly to kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) { MediaSources.build(details, soundOnly, hls) }
    }

    private fun prepare(details: VideoDetails, startMs: Long, play: Boolean = true, ready: Pair<Boolean, androidx.media3.exoplayer.source.MediaSource>? = null) {
        // Sound only may have been switched meanwhile.
        val source = ready?.takeIf { it.first == _state.value.audioOnly }?.second ?: MediaSources.build(details, _state.value.audioOnly, liveHls)
        _state.update { it.copy(playingQuality = 0, renderedSize = null) }
        // A live stream starts at its newest moment, not hours back at the start of what is kept.
        if (details.isLive && startMs <= 0) player.setMediaSource(source) else player.setMediaSource(source, startMs)
        applyRepeat()
        player.prepare()
        player.playWhenReady = play && !heldAway && !heldByShorts
        _state.update { it.copy(loading = false, error = null) }
    }

    private suspend fun loadSegments(id: String) {
        val s = settings.current
        val segs = runCatching { sponsorBlock.segments(s.sbServer, id) }.getOrDefault(emptyList())
        val minMs = (s.sbMinDuration * 1000).toLong()
        val visible = segs.filter { seg ->
            s.sbAction(seg.category) != SegmentAction.Off && (seg.isHighlight || seg.durationMs >= minMs)
        }
        if (_state.value.details?.id == id) _state.update { it.copy(segments = visible) }
    }

    private suspend fun applySpeed(d: VideoDetails) {
        val s = settings.current
        val speed = if (s.musicNormalSpeed && d.category.equals("Music", ignoreCase = true)) 1f
        else (if (s.rememberSpeedPerChannel) settings.channelSpeed(d.channelUrl) else null) ?: s.defaultSpeed
        player.setPlaybackSpeed(speed)
    }

    fun retry() {
        val cur = _state.value.current ?: return
        val pos = player.currentPosition.takeIf { it > 0 }
        val id = loadId
        _state.update { it.copy(loading = true, error = null) }
        scope.launch {
            runCatching { yt.video(cur.id, forceRefresh = true) }
            if (loadId == id) load(cur, pos)
        }
    }

    /**
     * A connection can die without a word, and the picture then stands still for a minute until something
     * notices. When a video waits and nothing at all arrives for 10 s it connects anew, and when that
     * doesn't help either it gets fresh addresses.
     */
    private fun watchWaiting() {
        val state = player.playbackState
        if (state == Player.STATE_READY) reconnected = false
        if (state != Player.STATE_BUFFERING || !player.playWhenReady || _state.value.offline) { waiting?.cancel(); waiting = null; return }
        if (waiting?.isActive == true) return
        waiting = scope.launch {
            var had = player.bufferedPosition
            var still = 0
            while (still < 10) {
                kotlinx.coroutines.delay(2_000)
                val has = player.bufferedPosition
                still = if (has == had) still + 2 else 0
                had = has
            }
            waiting = null
            // Each way out passes through another state, which starts this watch anew.
            if (!reconnected) { reconnected = true; player.stop(); player.prepare() }
            else recover(java.io.IOException("Nothing arrives"))
        }
    }

    /** Fetches new addresses for the video that plays and goes on where it was. */
    private fun recover(why: Exception, engineFirst: Boolean = false, atStart: Boolean = false) {
        val d = _state.value.details ?: return
        if (recovery?.isActive == true) return
        if (recoveries >= MAX_RECOVERIES) { _state.update { it.copy(error = friendlyError(why), loading = false) }; return }
        recoveries++
        val pos = if (atStart) 0L else player.currentPosition
        val id = loadId
        _state.update { it.copy(loading = true, error = null) }
        waiting?.cancel()
        recovery = scope.launch {
            try {
                val fresh = kotlinx.coroutines.withTimeoutOrNull(60_000) {
                    if (engineFirst) fromEngine(d.id)?.copy(storyboards = d.storyboards, related = d.related, chapters = d.chapters) else fetch(d.id, forceRefresh = true)
                } ?: throw why
                if (loadId != id) return@launch
                val source = sourceOf(fresh)
                if (loadId != id) return@launch
                _state.update { it.copy(details = fresh) }
                // Someone who paused doesn't want it to start by itself once the stream is back.
                prepare(fresh, pos, player.playWhenReady, source)
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                if (loadId == id) _state.update { it.copy(error = friendlyError(e), loading = false) }
            }
        }
    }

    private fun handleError(error: PlaybackException) {
        val d = _state.value.details
        // Paused for longer than YouTube keeps the stream: carry on from now.
        val edgeTime = android.os.SystemClock.elapsedRealtime()
        if (error.errorCode == PlaybackException.ERROR_CODE_BEHIND_LIVE_WINDOW &&
            lastEdgeReset?.let { edgeTime - it < 15_000L } != true) {
            lastEdgeReset = edgeTime
            player.seekToDefaultPosition()
            player.prepare()
            return
        }
        val atEdge = _progress.value.atLiveEdge
        // The limit is for a video that keeps failing, not for a stream left on all day.
        val now = android.os.SystemClock.elapsedRealtime()
        if (now - lastRecovery > 10 * 60_000) recoveries = 0
        lastRecovery = now
        val onDash = d != null && d.isLive && !liveHls && d.dashUrl != null && d.hlsUrl != null
        // Refused outright, before a single frame: play HLS at once. The addresses in hand are still good.
        if (d != null && onDash && !liveDashPlayed && error.errorCode == PlaybackException.ERROR_CODE_IO_BAD_HTTP_STATUS) {
            dashRefused = true
            liveHls = true
            prepare(d, 0, player.playWhenReady)
            return
        }
        // Second live failure: the other kind of playlist, before asking yt-dlp.
        val switchToHls = onDash && (retriedAfterError || recoveries >= 2)
        if (switchToHls) liveHls = true
        // Stream URLs expire, and YouTube sometimes rejects one: refetch once and continue.
        val again = !retriedAfterError
        val useEngine = retriedAfterError && !switchToHls && !engineTried && engine != null && settings.current.ytdlpFallback
        if (d != null && (again || switchToHls || useEngine) && recoveries < MAX_RECOVERIES && !_state.value.offline) {
            retriedAfterError = true
            recover(java.io.IOException(error.localizedMessage), engineFirst = useEngine, atStart = d.isLive && (atEdge || switchToHls || useEngine))
            return
        }
        _state.update { it.copy(error = publicPlaybackMessage(error.localizedMessage ?: "Playback failed (${error.errorCodeName})"), loading = false) }
    }

    private fun blockedHere(e: Throwable) = e::class.java.simpleName.contains("Geographic") || BLOCKED_HERE in e.message.orEmpty()

    private fun friendlyError(e: Throwable): String {
        val name = e::class.java.simpleName
        val msg = e.message.orEmpty()
        return when {
            name.contains("AgeRestricted") -> NO_PUBLIC_STREAM
            name.contains("Private") -> "This video is private."
            blockedHere(e) -> "This video is blocked $BLOCKED_HERE. " +
                if (com.streamtube.app.data.net.NetworkOptions.proxied) "Your proxy didn't help: it has to be in a country where the video is allowed." else "It can play through a VPN, or a proxy in a country where it is allowed."
            name.contains("ReCaptcha") || msg.contains("bot", true) -> "YouTube $BOT_CHECK. Try again later."
            publicPlaybackMessage(msg) == NO_PUBLIC_STREAM -> NO_PUBLIC_STREAM
            name.contains("ContentNotAvailable") -> youTubeReason(msg).ifBlank { "This video is unavailable." }
            e is java.io.IOException -> "Couldn't reach YouTube. Check your connection."
            else -> msg.ifBlank { "Something went wrong loading this video." }
        }
    }

    // ------------------------------------------------------------- transport

    fun togglePlay() {
        if (player.playbackState == Player.STATE_ENDED) { seekTo(0); player.play(); return }
        if (player.isPlaying) player.pause() else {
            if (player.playbackState == Player.STATE_IDLE && _state.value.details != null && recovery?.isActive != true) player.prepare()
            player.play()
        }
    }

    /** Jumps to the newest moment of a live stream. */
    fun goLive() {
        stopCatchingUp()
        player.seekToDefaultPosition()
        player.play()
        updateProgress()
    }

    fun seekTo(ms: Long) {
        cancelAutoplay()
        // The last seconds of a live stream are still arriving: that far means "live".
        val live = _progress.value
        if (live.live) {
            if (!live.canRewindLive) return
            if (ms >= live.railEndMs - 500L) { goLive(); return }
        }
        if (ms <= 0) skippedThisView.clear() // from the start again: segments skip again too
        player.seekTo(ms.coerceAtLeast(0))
        updateProgress()
        _state.update { it.copy(skipPrompt = null) }
    }

    fun seekBy(deltaMs: Long) {
        val dur = player.duration.takeIf { it != C.TIME_UNSET } ?: Long.MAX_VALUE
        seekTo((player.currentPosition + deltaMs).coerceIn(0, dur))
    }

    fun next() {
        val s = _state.value
        if (s.queueIndex < s.queue.lastIndex) { playQueueIndex(s.queueIndex + 1); return }
        val nextVideo = s.upNext ?: return
        _state.update { it.copy(queue = it.queue + nextVideo, queueIndex = it.queue.size) }
        load(nextVideo, null)
    }

    fun previous() {
        // "From the start" means nothing in a live stream, where it would go hours back.
        if (_progress.value.live && _state.value.queueIndex == 0) return
        if (!_progress.value.live && (player.currentPosition > 3_000 || _state.value.queueIndex == 0)) { seekTo(0); return }
        playQueueIndex(_state.value.queueIndex - 1)
    }

    private fun onEnded() {
        savePosition(ended = true)
        finishReport()
        val s = _state.value
        if (s.sleepAtEnd) {
            _state.update { it.copy(sleepAtEnd = false) }
            applyRepeat()
            return
        }
        if (s.loop) return
        // A queue or playlist goes straight on; Up next counts down first, like YouTube, and can be cancelled.
        if (s.queueIndex < s.queue.lastIndex) { next(); return }
        if (!settings.current.autoplayNext || s.upNext == null) return
        autoplayJob?.cancel()
        autoplayJob = scope.launch {
            for (left in AUTOPLAY_SECONDS downTo 1) {
                _state.update { it.copy(autoplayIn = left) }
                kotlinx.coroutines.delay(1000)
            }
            _state.update { it.copy(autoplayIn = 0) }
            next()
        }
    }

    private var autoplayJob: kotlinx.coroutines.Job? = null

    /** Stops the Up next countdown (Cancel, a seek, or another video). */
    fun cancelAutoplay() {
        autoplayJob?.cancel()
        autoplayJob = null
        if (_state.value.autoplayIn != 0) _state.update { it.copy(autoplayIn = 0) }
    }

    /** Plays what was missed of a live stream faster, and at the normal speed again once it is live. */
    fun catchUp(on: Boolean) {
        if (!on) { stopCatchingUp(); return }
        if (!_progress.value.live || _progress.value.atLiveEdge) return
        _state.update { it.copy(catchingUp = true) }
        player.setPlaybackSpeed(Progress.CATCH_UP_SPEED)
        player.play()
    }

    private fun stopCatchingUp() {
        if (!_state.value.catchingUp) return
        _state.update { it.copy(catchingUp = false) }
        player.setPlaybackSpeed(1f)
    }

    /** Plays Up next now instead of waiting for the countdown. */
    fun playUpNext() {
        cancelAutoplay()
        next()
    }

    fun setSpeed(speed: Float) {
        _state.update { it.copy(catchingUp = false) }
        player.setPlaybackSpeed(speed)
        val ch = _state.value.details?.channelUrl
        if (settings.current.rememberSpeedPerChannel && !ch.isNullOrBlank()) scope.launch { settings.setChannelSpeed(ch, speed) }
    }

    fun setLoop(loop: Boolean) {
        _state.update { it.copy(loop = loop) }
        applyRepeat()
    }

    /** A looping video never ends, so "sleep at the end of the video" holds the loop back. */
    private fun applyRepeat() {
        val s = _state.value
        player.repeatMode = if (s.loop && !s.sleepAtEnd) Player.REPEAT_MODE_ONE else Player.REPEAT_MODE_OFF
    }

    fun setAudioOnly(audioOnly: Boolean) {
        if (audioOnly && !television && calls.silent.value) return
        val d = _state.value.details ?: run { _state.update { it.copy(audioOnly = audioOnly) }; return }
        if (d.isLive) return
        val pos = player.currentPosition
        val playing = player.playWhenReady
        _state.update { it.copy(audioOnly = audioOnly) }
        prepare(d, pos)
        player.playWhenReady = playing
    }

    fun setSleepTimer(minutes: Int) {
        _state.update { it.copy(sleepAt = if (minutes > 0) System.currentTimeMillis() + minutes * 60_000L else 0, sleepAtEnd = minutes == -1) }
        applyRepeat()
        if (minutes != 0) startTicker()
    }

    fun stop() {
        cancelAutoplay()
        savePosition()
        finishReport()
        loadJob?.cancel()
        recovery?.cancel(); waiting?.cancel()
        loadId++
        player.stop()
        pickedFor = null
        player.clearMediaItems()
        _state.value = PlayerState()
        _progress.value = Progress()
    }

    // -------------------------------------------------------------- tracks

    private fun defaultQuality(): Int {
        val s = settings.current
        if (s.rememberQuality && s.lastQuality > 0) return s.lastQuality
        return if (isMetered()) s.qualityMobile else s.qualityWifi
    }

    private fun isMetered(): Boolean {
        val cm = context.getSystemService(ConnectivityManager::class.java) ?: return false
        val caps = cm.getNetworkCapabilities(cm.activeNetwork) ?: return false
        return !caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_METERED)
    }

    /** Applies codec, audio-language and caption preferences from Settings to the selector. */
    fun applyTrackPreferences() {
        val s = settings.current
        val mimes = when (s.preferredCodec) {
            "av1" -> arrayOf(MimeTypes.VIDEO_AV1, MimeTypes.VIDEO_VP9, MimeTypes.VIDEO_H264)
            "vp9" -> arrayOf(MimeTypes.VIDEO_VP9, MimeTypes.VIDEO_H264)
            "h264" -> arrayOf(MimeTypes.VIDEO_H264)
            else -> emptyArray()
        }
        val captionLang = s.captionLanguage.ifBlank { java.util.Locale.getDefault().language }
        trackSelector.setParameters(
            trackSelector.buildUponParameters()
                .setPreferredVideoMimeTypes(*mimes)
                .setPreferredAudioRoleFlags(if (s.forceOriginalAudio) C.ROLE_FLAG_MAIN else 0)
                .setPreferredTextLanguage(captionLang)
                .setPreferredTextRoleFlags(C.ROLE_FLAG_SUBTITLE)
                .setSelectUndeterminedTextLanguage(false)
                .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, !s.captionsByDefault && _state.value.selectedCaption == null)
                .setAllowVideoMixedMimeTypeAdaptiveness(false)
                .setExceedRendererCapabilitiesIfNecessary(false)
        )
    }

    private fun readTracks(tracks: Tracks) {
        val qualities = mutableMapOf<Int, QualityOption>()
        val audio = mutableListOf<TrackOption>()
        val text = mutableListOf<TrackOption>()
        var selectedAudio: String? = null
        var selectedText: String? = null
        for (g in tracks.groups) {
            for (i in 0 until g.length) {
                if (!g.isTrackSupported(i)) continue
                val f = g.getTrackFormat(i)
                when (g.type) {
                    C.TRACK_TYPE_VIDEO -> {
                        val q = DashManifest.quality(f.width, f.height)
                        if (q > 0 && f.width > 0 && f.height > 0) {
                            val fps = f.frameRate.takeIf { it > 0 }?.toInt() ?: 30
                            val prev = qualities[q]
                            if (prev == null || prev.fps < fps) qualities[q] = QualityOption(q, fps, DashManifest.qualityLabel(q, fps))
                        }
                    }
                    C.TRACK_TYPE_AUDIO -> if (i == 0) {
                        val id = g.mediaTrackGroup.id
                        audio += TrackOption(id, audioLabel(f), f.language)
                        if (g.isSelected) selectedAudio = id
                    }
                    C.TRACK_TYPE_TEXT -> {
                        val id = g.mediaTrackGroup.id
                        text += TrackOption(id, f.label ?: f.language ?: "Captions", f.language)
                        if (g.isTrackSelected(i)) selectedText = id
                    }
                }
            }
        }
        _state.update {
            it.copy(
                qualities = qualities.values.sortedByDescending { q -> q.height },
                audioTracks = audio.distinctBy { a -> a.label },
                selectedAudio = selectedAudio,
                captions = text,
                selectedCaption = selectedText,
            )
        }
        // Source recovery and live manifest changes can replace the group behind an override.
        if (qualities.isNotEmpty()) selectVideoTrack(_state.value.selectedQuality, tracks)
    }

    private fun audioLabel(f: Format): String {
        val name = f.label ?: f.language?.let { java.util.Locale.forLanguageTag(it).displayName } ?: "Default"
        return when {
            f.roleFlags and C.ROLE_FLAG_MAIN != 0 -> "$name (original)"
            f.roleFlags and C.ROLE_FLAG_DESCRIBES_VIDEO != 0 -> "$name (descriptive)"
            else -> name
        }
    }

    /** Takes the next lower quality for this video, and says so. */
    private fun stepDown(why: String) {
        val s = _state.value
        if (!settings.current.smooth || s.offline || s.audioOnly || s.speed > 1f || s.current?.id == pickedFor) return
        val now = player.videoFormat?.let { DashManifest.quality(it.width, it.height) }?.takeIf { it > 0 } ?: return
        val heights = player.currentTracks.groups.filter { it.type == C.TRACK_TYPE_VIDEO }.flatMap { g -> (0 until g.length).filter { g.isTrackSupported(it) }.map { i -> g.getTrackFormat(i).let { DashManifest.quality(it.width, it.height) } } }
        val next = SmoothPlayback.lower(heights, now) ?: return
        applyQuality(next, remember = false)
        _events.tryEmit(PlayerEvent.Message("Playing in ${next}p, so that $why keeps up"))
    }

    /** A quality chosen in the player's menu. */
    fun pickQuality(height: Int) { pickedFor = _state.value.current?.id?.takeIf { height > 0 }; applyQuality(height) }

    /** [height] 0 means automatic: adaptive within the available qualities. */
    fun applyQuality(height: Int, remember: Boolean = true) {
        _state.update { it.copy(selectedQuality = height) }
        selectVideoTrack(height, player.currentTracks)
        if (remember && settings.current.rememberQuality) scope.launch { settings.set(K.lastQuality, height) }
    }

    private fun selectVideoTrack(height: Int, tracks: Tracks) {
        val params = trackSelector.buildUponParameters().clearOverridesOfType(C.TRACK_TYPE_VIDEO)
        if (height > 0) {
            // Match across all supported codec groups before considering the current codec.
            // Use the same resolution labels and frame rate as the quality menu.
            val candidates = tracks.groups.filter { it.type == C.TRACK_TYPE_VIDEO }.flatMap { group ->
                (0 until group.length).mapNotNull { index ->
                    val format = group.getTrackFormat(index)
                    if (group.isTrackSupported(index) && min(format.width, format.height) > 0)
                        Triple(group, index, format) else null
                }
            }
            val sizes = candidates.map { DashManifest.quality(it.third.width, it.third.height) }
            val target = if (height in sizes) height else sizes.filter { it < height }.maxOrNull() ?: sizes.minOrNull()
            val pick = candidates.filter { DashManifest.quality(it.third.width, it.third.height) == target }
                .maxWithOrNull(compareBy<Triple<Tracks.Group, Int, Format>> {
                    it.third.frameRate.takeIf { rate -> rate > 0 } ?: 30f
                }.thenBy { min(it.third.width, it.third.height) }.thenBy { it.first.isSelected }.thenBy { it.third.bitrate })
            if (pick != null) params.addOverride(TrackSelectionOverride(pick.first.mediaTrackGroup, pick.second))
        }
        // A selector change itself triggers onTracksChanged. Avoid reselecting the same track.
        val updated = params.build()
        if (updated != trackSelector.parameters) trackSelector.parameters = updated
    }

    fun selectAudio(id: String) {
        val g = player.currentTracks.groups.firstOrNull { it.type == C.TRACK_TYPE_AUDIO && it.mediaTrackGroup.id == id } ?: return
        trackSelector.setParameters(
            trackSelector.buildUponParameters().clearOverridesOfType(C.TRACK_TYPE_AUDIO)
                .addOverride(TrackSelectionOverride(g.mediaTrackGroup, 0))
        )
    }

    /** [id] null turns captions off. */
    fun selectCaption(id: String?) {
        val p = trackSelector.buildUponParameters().clearOverridesOfType(C.TRACK_TYPE_TEXT)
        if (id == null) {
            p.setTrackTypeDisabled(C.TRACK_TYPE_TEXT, true)
            _state.update { it.copy(selectedCaption = null) }
        } else {
            val g = player.currentTracks.groups.firstOrNull { it.type == C.TRACK_TYPE_TEXT && it.mediaTrackGroup.id == id }
            p.setTrackTypeDisabled(C.TRACK_TYPE_TEXT, false)
            if (g != null) p.addOverride(TrackSelectionOverride(g.mediaTrackGroup, 0))
        }
        trackSelector.setParameters(p)
    }

    // ------------------------------------------------------- SponsorBlock

    fun skipPrompted() {
        val seg = _state.value.skipPrompt ?: return
        skippedThisView += seg.uuid
        if (seg.isHighlight) seekTo(seg.startMs) else {
            val from = player.currentPosition
            seekTo(seg.endMs)
            _events.tryEmit(PlayerEvent.Skipped(seg, from))
        }
        _state.update { it.copy(skipPrompt = null) }
    }

    fun dismissSkipPrompt() {
        _state.value.skipPrompt?.let { skippedThisView += it.uuid }
        _state.update { it.copy(skipPrompt = null) }
    }

    fun undoSkip(event: PlayerEvent.Skipped) {
        player.seekTo(event.fromMs)
    }

    private fun checkSegments(pos: Long) {
        val s = settings.current
        if (!s.sbEnabled) return
        val st = _state.value
        var prompt: Segment? = null
        for (seg in st.segments) {
            val action = s.sbAction(seg.category)
            if (seg.isHighlight) {
                if (action != SegmentAction.Off && pos < 15_000 && seg.uuid !in skippedThisView && seg.startMs > pos + 5_000) prompt = seg
                continue
            }
            if (pos < seg.startMs || pos >= seg.endMs - 300) continue
            if (seg.uuid in skippedThisView) continue
            when (action) {
                SegmentAction.Skip -> {
                    skippedThisView += seg.uuid
                    val dur = player.duration
                    val target = if (dur != C.TIME_UNSET && seg.endMs >= dur - 500) dur else seg.endMs
                    player.seekTo(target)
                    if (s.sbShowToast) _events.tryEmit(PlayerEvent.Skipped(seg, pos))
                    scope.launch { sponsorBlock.reportSkip(s.sbServer, seg.uuid) }
                    return
                }
                SegmentAction.Ask -> prompt = seg
                else -> Unit
            }
        }
        if (prompt != st.skipPrompt) _state.update { it.copy(skipPrompt = prompt) }
    }

    // ---------------------------------------------------------------- ticker

    private fun startTicker() {
        if (tickJob?.isActive == true) return
        tickJob = scope.launch {
            while (isActive) {
                updateProgress()
                val st = _state.value
                if (player.isPlaying) {
                    checkSegments(player.currentPosition)
                    prefetchNext()
                    reporter?.progress(seconds(player.currentPosition), playing = true)
                    if (System.currentTimeMillis() - lastSavedAt > 15_000) savePosition()
                }
                if (st.sleepAt in 1..System.currentTimeMillis()) {
                    player.pause()
                    _state.update { it.copy(sleepAt = 0) }
                    _events.tryEmit(PlayerEvent.Message("Sleep timer: playback paused"))
                }
                if (!player.isPlaying && st.sleepAt == 0L) break
                delay(200)
            }
        }
    }

    /** Reads the next video's details ahead, so it starts without a pause: soon after the start on Wi-Fi, near the end on mobile data. */
    private var meteredLook = 0L
    private fun prefetchNext() {
        val s = _state.value
        val left = player.duration.takeIf { it != C.TIME_UNSET }?.minus(player.currentPosition) ?: return
        val next = s.upNext ?: return
        // Once early and, should that have failed or be too long ago, once more near the end.
        val mark = if (left > 30_000) next.id else next.id + "/end"
        // Addresses read through the proxy for blocked videos would not fit the next one, which plays without it.
        if (s.offline || prefetched == mark || com.streamtube.app.data.net.NetworkOptions.detoured) return
        if (left > 30_000) {
            // Only once this video itself has plenty in hand.
            if (player.currentPosition < 8_000 || player.totalBufferedDuration < 15_000) return
            // The network is asked now and then, not at every tick.
            val now = android.os.SystemClock.elapsedRealtime()
            if (now - meteredLook < 10_000) return
            meteredLook = now
            if (isMetered()) return
        } else if (s.loop || !settings.current.autoplayNext) return
        prefetched = mark
        scope.launch { runCatching { yt.video(next.id) } }
    }

    /** Moves one frame while paused. */
    fun stepFrame(forward: Boolean) {
        player.pause()
        val fps = player.videoFormat?.frameRate?.takeIf { it > 1f } ?: 30f
        val step = (1000f / fps).toLong().coerceAtLeast(1)
        player.setSeekParameters(androidx.media3.exoplayer.SeekParameters.EXACT)
        player.seekTo((player.currentPosition + if (forward) step + 1 else -step).coerceAtLeast(0))
        player.setSeekParameters(androidx.media3.exoplayer.SeekParameters.DEFAULT)
        updateProgress()
    }

    private val playbackWindow = androidx.media3.common.Timeline.Window()

    fun updateProgress() {
        val dur = player.duration.takeIf { it != C.TIME_UNSET && it > 0 } ?: ((_state.value.details?.durationSec ?: 0) * 1000)
        val live = player.isCurrentMediaItemLive || _state.value.details?.isLive == true
        val timeline = player.currentTimeline
        val index = player.currentMediaItemIndex
        val window = if (live && index in 0 until timeline.windowCount) timeline.getWindow(index, playbackWindow) else null
        val length = if (live) window?.durationMs?.takeIf { it > 0 } ?: player.duration.coerceAtLeast(0) else dur
        val edge = if (live) window?.defaultPositionMs?.takeIf { it in 1..length } ?: length else null
        _progress.value = Progress(player.currentPosition.coerceAtLeast(0), length, player.bufferedPosition,
            live = live, seekable = !live || player.isCurrentMediaItemSeekable, liveTargetMs = edge)
        if (_state.value.catchingUp && player.playbackState == Player.STATE_READY && _progress.value.atLiveEdge) stopCatchingUp()
    }

    private fun seconds(ms: Long) = ms.coerceAtLeast(0) / 1000.0

    /** The last report to the account's history for the video being left. */
    private fun finishReport() {
        if (_state.value.current != null) reporter?.finish(seconds(player.currentPosition))
    }

    private fun savePosition(ended: Boolean = false) {
        val finished = ended || player.playbackState == Player.STATE_ENDED
        val d = _state.value.details ?: return
        if (d.isLive) return
        val pos = if (finished) 0L else player.currentPosition
        if (pos <= 0 && !finished) return
        lastSavedAt = System.currentTimeMillis()
        saving = scope.launch { library.savePosition(d.id, pos) }
    }
    private var saving: Job? = null
}
