package com.streamtube.app.ui.voice

import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.os.SystemClock
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import java.util.Locale

internal enum class Hearing { Starting, Listening, Thinking, Nothing, Failed }

/**
 * Listens once. The microphone is open only between [start] and the end of the sentence, and the
 * recogniser is let go of as soon as there is an answer, so nothing stays in memory or uses power.
 */
internal class Listener(private val context: Context, private val heard: (String) -> Unit) {
    var hearing by mutableStateOf(Hearing.Starting)
        private set
    /** The words so far. */
    var words by mutableStateOf("")
        private set
    var problem by mutableStateOf("")
        private set
    /** Loudness, 0 to 1. Read it only while drawing. */
    var level by mutableFloatStateOf(0f)
        private set
    private var recogniser: SpeechRecognizer? = null
    private var onDevice = false
    private var startedAt = 0L

    fun start(preferOnDevice: Boolean = true) {
        release()
        hearing = Hearing.Starting; words = ""; problem = ""; level = 0f
        startedAt = SystemClock.elapsedRealtime()
        onDevice = preferOnDevice && Build.VERSION.SDK_INT >= 33 && runCatching { SpeechRecognizer.isOnDeviceRecognitionAvailable(context) }.getOrDefault(false)
        val r = runCatching {
            if (onDevice && Build.VERSION.SDK_INT >= 31) SpeechRecognizer.createOnDeviceSpeechRecognizer(context) else SpeechRecognizer.createSpeechRecognizer(context)
        }.getOrNull() ?: return fail("Speech recognition isn't available")
        recogniser = r
        r.setRecognitionListener(Ears(r))
        runCatching { r.startListening(request()) }.onFailure { fail("Speech recognition isn't available") }
    }

    private fun request() = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
        .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_WEB_SEARCH)
        .putExtra(RecognizerIntent.EXTRA_LANGUAGE, Locale.getDefault().toLanguageTag())
        .putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
        .putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1)
        .putExtra(RecognizerIntent.EXTRA_CALLING_PACKAGE, context.packageName)

    /** Takes what was said so far. */
    fun finish() { if (hearing == Hearing.Listening) { hearing = Hearing.Thinking; level = 0f; runCatching { recogniser?.stopListening() } } }

    fun release() {
        val r = recogniser ?: return
        recogniser = null
        runCatching { r.cancel() }
        runCatching { r.destroy() }
    }

    private fun fail(why: String) { release(); level = 0f; problem = why; hearing = Hearing.Failed }

    private inner class Ears(private val mine: SpeechRecognizer) : RecognitionListener {
        /** Calls of a recogniser that was let go of may still arrive. */
        private val current get() = recogniser === mine

        override fun onReadyForSpeech(params: Bundle?) { if (current) hearing = Hearing.Listening }
        override fun onBeginningOfSpeech() { if (current) hearing = Hearing.Listening }
        override fun onRmsChanged(rmsdB: Float) { if (current) level = ((rmsdB + 2f) / 12f).coerceIn(0f, 1f) }
        override fun onBufferReceived(buffer: ByteArray?) = Unit
        override fun onEndOfSpeech() { if (current) { hearing = Hearing.Thinking; level = 0f } }
        override fun onPartialResults(partialResults: Bundle?) { if (current) partialResults.first()?.let { words = it } }
        override fun onEvent(eventType: Int, params: Bundle?) = Unit

        override fun onResults(results: Bundle?) {
            if (!current) return
            val text = results.first() ?: words
            release(); level = 0f
            if (text.isBlank()) hearing = Hearing.Nothing else { words = text; heard(text) }
        }

        override fun onError(error: Int) {
            if (!current) return
            when {
                // Some recognisers close with an error although they have heard the words.
                words.isNotBlank() && error in listOf(SpeechRecognizer.ERROR_NO_MATCH, SpeechRecognizer.ERROR_SPEECH_TIMEOUT, SpeechRecognizer.ERROR_CLIENT) -> { release(); heard(words) }
                error == SpeechRecognizer.ERROR_NO_MATCH || error == SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> { release(); level = 0f; hearing = Hearing.Nothing }
                // The device's own model may lack this language: then the usual service is asked, once.
                onDevice && SystemClock.elapsedRealtime() - startedAt < 4_000 -> start(preferOnDevice = false)
                else -> fail(when (error) {
                    SpeechRecognizer.ERROR_AUDIO -> "The microphone is in use or switched off"
                    SpeechRecognizer.ERROR_NETWORK, SpeechRecognizer.ERROR_NETWORK_TIMEOUT -> "No connection to the speech service"
                    SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> "The speech service may not use the microphone"
                    SpeechRecognizer.ERROR_RECOGNIZER_BUSY, 10 /* ERROR_TOO_MANY_REQUESTS */ -> "The speech service is busy"
                    12, 13 /* language not supported, not downloaded */ -> "The speech service doesn't have your language yet"
                    else -> "The speech service stopped"
                })
            }
        }

        private fun Bundle?.first(): String? = this?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull()?.takeIf { it.isNotBlank() }
    }
}
