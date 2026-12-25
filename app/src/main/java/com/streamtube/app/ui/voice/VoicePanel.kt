package com.streamtube.app.ui.voice

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameMillis
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.media3.common.Player
import com.streamtube.app.ui.LocalContainer
import com.streamtube.app.ui.LocalTelevision
import com.streamtube.app.ui.components.GlassCard
import com.streamtube.app.ui.components.pressable
import com.streamtube.app.ui.components.remoteLands
import com.streamtube.app.ui.theme.StreamTubeTheme
import kotlin.math.PI
import kotlin.math.sin

/**
 * The voice button's window. It asks for the microphone the first time, holds the video while it
 * listens, and closes itself with the words. [onClose] gets null when there was nothing to do, and
 * what makes the video go on.
 */
@Composable
fun VoicePanel(onClose: (said: String?, resume: () -> Unit) -> Unit) {
    val context = LocalContext.current
    val player = LocalContainer.current.player.player
    val answer by rememberUpdatedState(onClose)
    // Otherwise the microphone hears the video.
    val held = remember { (player.playWhenReady && player.playbackState != Player.STATE_ENDED && player.playbackState != Player.STATE_IDLE).also { if (it) player.pause() } }
    var answered by remember { mutableStateOf(false) }
    fun close(said: String?) { if (!answered) { answered = true; answer(said) { if (held) player.play() } } }
    DisposableEffect(Unit) { onDispose { if (held && !answered) player.play() } }
    fun allowed() = ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
    var ready by remember { mutableStateOf(allowed() && SpeechRecognizer.isRecognitionAvailable(context)) }
    var missing by remember { mutableStateOf<String?>(null) }

    // The system's own speech window has the microphone already: used when this app may not have it.
    val window = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { r ->
        close(r.data?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)?.firstOrNull()?.takeIf { it.isNotBlank() })
    }
    fun other(why: String) {
        val ask = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_WEB_SEARCH).putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1)
        runCatching { window.launch(ask) }.onFailure { missing = why }
    }
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { yes ->
        if (yes) ready = true else other("Allow the microphone for BBM-Tube in your device's settings to search by voice.")
    }
    LaunchedEffect(Unit) {
        when {
            ready -> Unit
            !SpeechRecognizer.isRecognitionAvailable(context) -> other("This device has no speech service. \u201cSpeech Recognition & Synthesis\u201d by Google adds one.")
            else -> runCatching { permission.launch(Manifest.permission.RECORD_AUDIO) }.onFailure { other("The microphone can't be used on this device.") }
        }
    }

    val message = missing
    if (message != null) Shell({ close(null) }) { Voice(Hearing.Failed, "", message, { 0f }, { close(null) }) }
    else if (ready) {
        val listener = remember { Listener(context.applicationContext) { close(it) } }
        DisposableEffect(listener) { listener.start(); onDispose { listener.release() } }
        LifecycleEventEffect(Lifecycle.Event.ON_PAUSE) { close(null) }
        Shell({ close(null) }) {
            Voice(listener.hearing, listener.words, listener.problem, { listener.level }) { if (listener.hearing == Hearing.Listening) listener.finish() else if (listener.hearing != Hearing.Thinking) listener.start() }
        }
    }
}

@Composable
private fun Shell(onDismiss: () -> Unit, content: @Composable () -> Unit) {
    val wide = LocalTelevision.current || LocalConfiguration.current.let { it.screenWidthDp >= 600 || it.screenHeightDp < 480 }
    Dialog(onDismiss, DialogProperties(usePlatformDefaultWidth = false)) {
        Box(Modifier.fillMaxSize().pointerInput(Unit) { detectTapGestures { onDismiss() } }, contentAlignment = if (wide) Alignment.Center else Alignment.BottomCenter) {
            // A tap on the card itself doesn't close it.
            GlassCard(Modifier.navigationBarsPadding().padding(12.dp).widthIn(max = 480.dp).fillMaxWidth().pointerInput(Unit) { detectTapGestures { } }) { content() }
        }
    }
}

@Composable
internal fun Voice(hearing: Hearing, words: String, problem: String, level: () -> Float, press: () -> Unit) {
    val ink = MaterialTheme.colorScheme.onSurface
    val low = LocalConfiguration.current.screenHeightDp < 480
    Column(Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = if (low) 14.dp else 24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Text(
            when (hearing) { Hearing.Starting -> "One moment\u2026"; Hearing.Listening -> "Listening"; Hearing.Thinking -> "Working it out\u2026"; Hearing.Nothing -> "Didn't catch that"; Hearing.Failed -> "Voice search" },
            Modifier.semantics { liveRegion = LiveRegionMode.Polite }, color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 13.5.sp, fontWeight = FontWeight.SemiBold,
        )
        // Two lines from the start, so the card keeps its height as words come in.
        Box(Modifier.padding(top = 8.dp).fillMaxWidth().heightIn(min = if (low) 62.dp else 68.dp), contentAlignment = Alignment.Center) {
            val hint = when (hearing) { Hearing.Nothing -> "Press the button and try again"; Hearing.Failed -> problem; else -> "Say what you'd like to watch" }
            Text(words.ifBlank { hint }, color = if (words.isBlank()) ink.copy(alpha = 0.72f) else ink, fontSize = if (hearing == Hearing.Failed) 16.sp else 23.sp, lineHeight = if (hearing == Hearing.Failed) 22.sp else 30.sp, fontWeight = if (words.isBlank()) FontWeight.Medium else FontWeight.Bold,
                textAlign = TextAlign.Center, maxLines = if (hearing == Hearing.Failed) 3 else 2, overflow = TextOverflow.StartEllipsis)
        }
        Orb(hearing, level, press, Modifier.padding(vertical = if (low) 4.dp else 12.dp))
        Text("\u201cPlay lo-fi music\u201d \u2022 \u201cPause\u201d \u2022 \u201cOpen downloads\u201d", color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 12.5.sp, textAlign = TextAlign.Center, maxLines = 2)
    }
}

/** The microphone, between bars that move with the voice. Everything that moves is only drawn. */
@Composable
private fun Orb(hearing: Hearing, level: () -> Float, press: () -> Unit, modifier: Modifier) {
    val glow = StreamTubeTheme.extra.glow
    val live = hearing == Hearing.Listening || hearing == Hearing.Thinking
    val time = remember { mutableFloatStateOf(0f) }
    // No frames are asked for while nothing moves.
    LaunchedEffect(live) { if (live) { val from = withFrameMillis { it }; while (true) withFrameMillis { time.floatValue = (it - from) / 1000f } } }
    val loud = animateFloatAsState(if (hearing == Hearing.Listening) level() else 0f, spring(dampingRatio = 0.7f, stiffness = 420f), label = "voice")
    Box(modifier.fillMaxWidth().heightIn(min = 104.dp).drawBehind {
        if (!live) return@drawBehind
        val brush = Brush.linearGradient(glow)
        val step = 9.dp.toPx(); val bar = 4.dp.toPx(); val inner = 56.dp.toPx()
        for (i in 0 until 11) {
            val x = inner + i * step
            if (x > size.width / 2) break
            val fade = 1f - i / 11f
            val wave = if (hearing == Hearing.Thinking) 0.22f * (0.5f + 0.5f * sin(time.floatValue * 6f - i * 0.6f)) else (0.10f + loud.value * 0.9f) * (0.55f + 0.45f * sin(time.floatValue * 9f - i * 0.9f))
            val h = 5.dp.toPx() + wave * fade * 62.dp.toPx()
            for (side in intArrayOf(-1, 1)) drawRoundRect(brush, Offset(size.width / 2 + side * x - bar / 2, size.height / 2 - h / 2), Size(bar, h), CornerRadius(bar / 2), alpha = 0.35f + 0.65f * fade)
        }
        drawCircle(brush, radius = 38.dp.toPx() + loud.value * 9.dp.toPx() + 1.5.dp.toPx() * sin(time.floatValue * 2f * PI.toFloat() / 2.4f), alpha = 0.26f)
    }, contentAlignment = Alignment.Center) {
        Box(
            Modifier.size(72.dp).remoteLands().pressable(onClick = press, corner = 36.dp).clip(CircleShape).background(Brush.linearGradient(glow))
                .semantics { contentDescription = if (hearing == Hearing.Listening) "Done speaking" else "Speak again" },
            contentAlignment = Alignment.Center,
        ) { Icon(if (hearing == Hearing.Thinking) Icons.Rounded.Check else Icons.Rounded.Mic, null, Modifier.size(32.dp), tint = MaterialTheme.colorScheme.onPrimary) }
    }
}
