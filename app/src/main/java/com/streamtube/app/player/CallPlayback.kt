package com.streamtube.app.player

import android.content.Context
import android.media.AudioManager
import android.os.Build
import androidx.media3.common.C
import androidx.media3.exoplayer.ExoPlayer
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch

// No phone-state permission, call log, microphone or changes to system audio routing.
internal fun silentVideo(mode: Int, manual: Boolean): Boolean =
    manual || mode == AudioManager.MODE_IN_CALL || mode == AudioManager.MODE_IN_COMMUNICATION

/** Shared by the main player and preloaded Shorts. All changes run on the app's main scope. */
internal class CallPlayback(context: Context, scope: CoroutineScope) {
    private val audio = context.getSystemService(AudioManager::class.java)
    val silent = MutableStateFlow(false)
    val manual = MutableStateFlow(false)

    init {
        val service = audio
        if (Build.VERSION.SDK_INT >= 31 && service != null) {
            scope.launch {
                val listener = AudioManager.OnModeChangedListener { refresh() }
                val registered = runCatching { service.addOnModeChangedListener(context.mainExecutor, listener) }.isSuccess
                try {
                    refresh()
                    awaitCancellation()
                } finally {
                    if (registered) runCatching { service.removeOnModeChangedListener(listener) }
                }
            }
        }
    }

    fun setManual(enabled: Boolean) {
        manual.value = enabled
        refresh()
    }

    fun refresh() {
        val mode = if (Build.VERSION.SDK_INT >= 31) runCatching { audio?.mode }.getOrNull() else null
        silent.value = silentVideo(mode ?: AudioManager.MODE_NORMAL, manual.value)
    }
}

internal fun ExoPlayer.applySilentVideo(silent: Boolean) {
    // Restore focus handling before enabling the audio renderer. Never start playback
    // from a call callback or unexpectedly send sound to a speaker after hang-up.
    if (!silent) {
        pause()
        setAudioAttributes(audioAttributes, true)
    }
    trackSelectionParameters = trackSelectionParameters.buildUpon()
        .setTrackTypeDisabled(C.TRACK_TYPE_AUDIO, silent).build()
    if (silent) setAudioAttributes(audioAttributes, false)
}
