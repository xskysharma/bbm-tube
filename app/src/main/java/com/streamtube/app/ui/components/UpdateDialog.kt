package com.streamtube.app.ui.components

import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.streamtube.app.BuildConfig
import com.streamtube.app.R
import com.streamtube.app.data.update.AppRelease
import com.streamtube.app.data.update.AppUpdater
import com.streamtube.app.data.update.UpdateState
import com.streamtube.app.ui.LocalTelevision
import com.streamtube.app.ui.theme.StreamTubeTheme

/** A new version, offered when the app opens. [free] is false while a video fills the screen: it waits for that. */
@Composable
fun UpdateDialog(updater: AppUpdater, free: Boolean = true) {
    val shown by updater.dialog.collectAsState()
    val state by updater.state.collectAsState()
    if (!shown || !free) return
    val release = when (val s = state) {
        is UpdateState.Available -> s.release
        is UpdateState.Downloading -> s.release
        is UpdateState.Installing -> s.release
        is UpdateState.Error -> s.release ?: return
        else -> return
    }
    Dialog({ updater.showDialog(false) }, DialogProperties(usePlatformDefaultWidth = false, dismissOnClickOutside = false)) {
        Box(Modifier.padding(horizontal = 20.dp, vertical = 24.dp)) {
            UpdateCard(release, state, onUpdate = { updater.install(release) }, onLater = { updater.showDialog(false) })
        }
    }
}

/** The card itself: the badge in a pulsing light, what changed, and one large button. */
@Composable
internal fun UpdateCard(release: AppRelease, state: UpdateState, onUpdate: () -> Unit, onLater: () -> Unit) {
    val screen = androidx.compose.ui.platform.LocalConfiguration.current
    // A TV, or a phone on its side, is wide and low: the badge stands beside the changes instead of over them.
    val beside = LocalTelevision.current || (screen.screenWidthDp > screen.screenHeightDp && screen.screenHeightDp < 560)
    val low = !beside && screen.screenHeightDp < 620
    val glass = LocalGlass.current
    val shape = RoundedCornerShape(30.dp)
    val card = Modifier.widthIn(max = if (beside) 720.dp else 440.dp).fillMaxWidth()
        .then(if (glass != null) Modifier.glass(glass, shape) else Modifier.clip(shape).background(MaterialTheme.colorScheme.surfaceContainerHigh))
    val body = @Composable {
        if (beside) Row(card, verticalAlignment = Alignment.CenterVertically) {
            Hero(release, false, Modifier.weight(0.42f).padding(vertical = 16.dp))
            Column(Modifier.weight(0.58f).padding(top = 24.dp, end = 24.dp, bottom = 22.dp)) { Changes(release, Modifier.weight(1f, fill = false)); Foot(state, onUpdate, onLater) }
        } else Column(card) {
            Hero(release, low, Modifier.fillMaxWidth().padding(top = if (low) 16.dp else 28.dp, bottom = if (low) 10.dp else 18.dp))
            Column(Modifier.weight(1f, fill = false).padding(start = 22.dp, end = 22.dp, bottom = 20.dp)) { Changes(release, Modifier.weight(1f, fill = false)); Foot(state, onUpdate, onLater) }
        }
    }
    if (glass != null) OnGlass(body) else body()
}

@Composable
private fun Hero(release: AppRelease, low: Boolean, modifier: Modifier) {
    val glow = StreamTubeTheme.extra.glow
    val beat = rememberInfiniteTransition(label = "badge").animateFloat(0f, 1f, infiniteRepeatable(tween(2600, easing = LinearOutSlowInEasing), RepeatMode.Restart), label = "ring")
    Column(modifier, horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
        Box(
            Modifier.size(if (low) 76.dp else 132.dp).drawBehind {
                drawCircle(Brush.radialGradient(listOf(glow.first().copy(alpha = 0.55f), glow.last().copy(alpha = 0.16f), Color.Transparent), radius = size.width * 0.72f), size.width * 0.72f)
                // Two rings of light leave the badge, one half a beat behind the other.
                for (late in 0..1) {
                    val t = (beat.value + late * 0.5f) % 1f
                    drawCircle(glow.last().copy(alpha = 0.5f * (1f - t)), size.width * (0.33f + 0.30f * t), style = androidx.compose.ui.graphics.drawscope.Stroke(1.5.dp.toPx()))
                }
            },
            contentAlignment = Alignment.Center,
        ) { Image(wovenPicture(R.drawable.ic_logo_badge), null, Modifier.size(if (low) 50.dp else 84.dp)) }
        if (!low) Text("Update available", Modifier.padding(top = 10.dp).clip(CircleShape).background(Brush.linearGradient(glow)).padding(horizontal = 12.dp, vertical = 4.dp),
            color = MaterialTheme.colorScheme.onPrimary, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
        Text("BBM-Tube ${release.version}", Modifier.padding(top = 8.dp).semantics { heading() }, color = MaterialTheme.colorScheme.onSurface, fontSize = 25.sp, fontWeight = FontWeight.Bold)
        Text("You have ${BuildConfig.VERSION_NAME} \u2022 ${release.apkSize / 1_048_576} MB", Modifier.padding(top = 3.dp), color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 13.sp)
    }
}

@Composable
private fun Changes(release: AppRelease, modifier: Modifier) {
    val points = AppUpdater.highlights(release.notes)
    if (points.isEmpty()) return
    val glow = StreamTubeTheme.extra.glow
    val ink = MaterialTheme.colorScheme.onSurface
    Column(
        modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(ink.copy(alpha = 0.06f)).border(1.dp, ink.copy(alpha = 0.08f), RoundedCornerShape(20.dp))
            .verticalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        points.forEach { point ->
            Row {
                Box(Modifier.padding(top = 6.dp).size(7.dp).clip(CircleShape).background(Brush.linearGradient(glow)))
                Text(point, Modifier.padding(start = 11.dp), color = ink, fontSize = 14.sp, lineHeight = 20.sp)
            }
        }
    }
}

@Composable
private fun Foot(state: UpdateState, onUpdate: () -> Unit, onLater: () -> Unit) {
    val note = when (state) {
        is UpdateState.Error -> state.message
        is UpdateState.Installing -> "Android asks you to confirm, then BBM-Tube opens again."
        is UpdateState.Downloading -> "You can go on watching. The download continues."
        else -> "Your subscriptions, history and settings stay."
    }
    Text(note, Modifier.fillMaxWidth().padding(top = 14.dp, bottom = 12.dp), color = if (state is UpdateState.Error) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 13.sp)
    when (state) {
        is UpdateState.Downloading, is UpdateState.Installing -> Filling(if (state is UpdateState.Downloading) state.progress else 1f, state is UpdateState.Installing)
        else -> Pill(if (state is UpdateState.Error) "Try again" else "Update now", if (state is UpdateState.Error) Icons.Rounded.Refresh else Icons.Rounded.Download, Modifier.remoteLands(), main = true, onClick = onUpdate)
    }
    Pill(if (state is UpdateState.Available || state is UpdateState.Error) "Later" else "Hide", null, Modifier.padding(top = 8.dp), main = false, onClick = onLater)
}

/** The button turned into the download's progress. */
@Composable
private fun Filling(progress: Float, installing: Boolean) {
    val glow = StreamTubeTheme.extra.glow
    val ink = MaterialTheme.colorScheme.onSurface
    val filled = animateFloatAsState(progress.coerceIn(0f, 1f), tween(350), label = "download")
    Column(Modifier.fillMaxWidth().height(52.dp), verticalArrangement = Arrangement.Center) {
        Row(Modifier.fillMaxWidth().padding(bottom = 9.dp)) {
            Text(if (installing) "Installing" else "Downloading", Modifier.weight(1f), color = ink, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
            if (!installing) Text("${(progress * 100).toInt()}%", color = ink, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
        }
        Box(Modifier.fillMaxWidth().height(8.dp).clip(CircleShape).semantics { progressBarRangeInfo = ProgressBarRangeInfo(progress, 0f..1f) }.drawBehind {
            drawRect(ink.copy(alpha = 0.14f))
            val w = size.width * filled.value
            drawRoundRect(Brush.linearGradient(glow, end = androidx.compose.ui.geometry.Offset(size.width, 0f)), size = androidx.compose.ui.geometry.Size(w, size.height), cornerRadius = androidx.compose.ui.geometry.CornerRadius(size.height / 2))
        })
    }
}

@Composable
private fun Pill(label: String, icon: ImageVector?, modifier: Modifier, main: Boolean, onClick: () -> Unit) {
    val glow = StreamTubeTheme.extra.glow
    val ink = if (main) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface
    val shape = RoundedCornerShape(26.dp)
    Row(
        modifier.fillMaxWidth().height(if (main) 52.dp else 44.dp).pressable(onClick = onClick, corner = 26.dp).clip(shape)
            .then(if (main) Modifier.background(Brush.linearGradient(glow)) else Modifier.background(ink.copy(alpha = 0.08f))),
        horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically,
    ) {
        if (icon != null) Icon(icon, null, Modifier.padding(end = 8.dp).size(21.dp), tint = ink)
        Text(label, color = ink, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
    }
}
