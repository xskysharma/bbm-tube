package com.streamtube.app.data.captions

import com.google.android.gms.tasks.Task
import com.google.mlkit.common.model.DownloadConditions
import com.google.mlkit.nl.translate.TranslateLanguage
import com.google.mlkit.nl.translate.Translation
import com.google.mlkit.nl.translate.TranslatorOptions
import com.streamtube.app.data.model.CaptionTrack
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import java.util.Locale
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

data class TranslationState(
    val videoId: String? = null,
    /** Two-letter code of the language being translated into; null when off. */
    val target: String? = null,
    val cues: List<Cue> = emptyList(),
    val status: String? = null,
    val error: String? = null,
)

/**
 * Translates a video's captions on the phone. The words never leave it: only the language packs
 * (about 30 MB each) are downloaded, once.
 */
class CaptionTranslator(private val scope: CoroutineScope) {
    private val _state = MutableStateFlow(TranslationState())
    val state: StateFlow<TranslationState> = _state.asStateFlow()
    private var job: Job? = null

    fun start(videoId: String, track: CaptionTrack, target: String, positionMs: () -> Long) {
        job?.cancel()
        _state.value = TranslationState(videoId, target, status = "Loading captions…")
        job = scope.launch {
            try {
                val cues = Transcript.load(track)
                if (cues.isEmpty()) throw IllegalStateException("These captions are empty.")
                translate(videoId, track.language, target, cues, positionMs)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _state.value = TranslationState(videoId, target, error = e.message ?: "Couldn't translate these captions.")
            }
        }
    }

    fun stop() {
        job?.cancel()
        job = null
        _state.value = TranslationState()
    }

    private suspend fun translate(videoId: String, from: String, target: String, cues: List<Cue>, positionMs: () -> Long) {
        val source = TranslateLanguage.fromLanguageTag(from.substringBefore('-')) ?: throw IllegalStateException("This caption language can't be translated on the phone.")
        val into = TranslateLanguage.fromLanguageTag(target) ?: throw IllegalStateException("That language isn't available.")
        if (source == into) throw IllegalStateException("The captions are already in ${languageName(target)}.")
        val client = Translation.getClient(TranslatorOptions.Builder().setSourceLanguage(source).setTargetLanguage(into).build())
        try {
            _state.value = TranslationState(videoId, target, status = "Getting the ${languageName(target)} language pack…")
            client.downloadModelIfNeeded(DownloadConditions.Builder().build()).await()
            val done = arrayOfNulls<Cue>(cues.size)
            var next = Transcript.indexAt(cues, positionMs()).coerceAtLeast(0)
            var left = cues.size
            while (left > 0) {
                // Always work just ahead of what is playing, then fill in what was passed over.
                val now = Transcript.indexAt(cues, positionMs()).coerceAtLeast(0)
                if (now > next || now < next - 60) next = now
                var i = next
                while (i < cues.size && done[i] != null) i++
                if (i == cues.size) i = done.indexOfFirst { it == null }
                done[i] = cues[i].copy(text = client.translate(cues[i].text).await())
                next = i + 1
                left--
                if (left % 5 == 0 || cues.size - left <= 10) {
                    _state.value = TranslationState(videoId, target, done.filterNotNull(), status = if (left > 0) "Translating…" else null)
                }
            }
        } finally {
            client.close()
        }
    }

    companion object {
        /** Languages offered, by name in the phone's language. */
        fun languages(): List<Pair<String, String>> =
            TranslateLanguage.getAllLanguages().map { it to languageName(it) }.sortedBy { it.second.lowercase() }

        fun languageName(code: String): String =
            Locale.forLanguageTag(code).getDisplayLanguage(Locale.getDefault()).replaceFirstChar { it.titlecase(Locale.getDefault()) }
    }
}

private suspend fun <T> Task<T>.await(): T = suspendCancellableCoroutine { c ->
    addOnSuccessListener { c.resume(it) }
    addOnFailureListener { c.resumeWithException(it) }
    addOnCanceledListener { c.cancel() }
}
