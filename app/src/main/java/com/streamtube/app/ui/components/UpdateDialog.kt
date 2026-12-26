package com.streamtube.app.ui.components

import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.Build
import androidx.compose.material.icons.rounded.ClosedCaption
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.PictureInPictureAlt
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.QrCode2
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.Subscriptions
import androidx.compose.material.icons.rounded.Tv
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.semantics.contentDescription
import com.streamtube.app.data.update.Change
import kotlinx.coroutines.launch
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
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
import androidx.compose.material.icons.rounded.InstallMobile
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
import com.streamtube.app.data.update.about
import com.streamtube.app.ui.LocalTelevision
import com.streamtube.app.ui.theme.StreamTubeTheme

/** A new version, offered when the app opens. [free] is false while a video fills the screen: it waits for that. */
@Composable
fun UpdateDialog(updater: AppUpdater, free: Boolean = true) {
    val shown by updater.dialog.collectAsState()
    if (!shown) return
    val explicit by updater.explicit.collectAsState()
    if (!free && !explicit) return
    val state by updater.state.collectAsState()
    val release = state.about ?: return
    Dialog({ updater.later() }, DialogProperties(usePlatformDefaultWidth = false, dismissOnClickOutside = false)) {
        Box(Modifier.padding(horizontal = 20.dp, vertical = 24.dp)) {
            UpdateCard(release, state, onUpdate = { if (state is UpdateState.Ready) updater.install(release) else updater.fetch(release) }, onLater = { if (state is UpdateState.Available || state is UpdateState.Ready) updater.later() else updater.showDialog(false) })
        }
    }
}

/** The card itself: the badge in its light, the way from one version to the next, what changed, and the answer. */
@Composable
internal fun UpdateCard(release: AppRelease, state: UpdateState, onUpdate: () -> Unit, onLater: () -> Unit) {
    val screen = androidx.compose.ui.platform.LocalConfiguration.current
    // A TV, or a phone on its side, is wide and low: the badge stands beside the changes instead of over them.
    val beside = LocalTelevision.current || (screen.screenWidthDp > screen.screenHeightDp && screen.screenHeightDp < 560)
    val low = !beside && screen.screenHeightDp < 620
    val glow = StreamTubeTheme.extra.glow
    val card = Modifier.widthIn(max = if (beside) 760.dp else 440.dp).fillMaxWidth().panel(PanelShape).drawBehind {
        // The accent's light comes in from above and fades out before the text.
        val h = if (beside) size.height else 210.dp.toPx()
        drawRect(Brush.verticalGradient(listOf(glow.first().copy(alpha = 0.26f), Color.Transparent), endY = h), size = androidx.compose.ui.geometry.Size(size.width, h))
        drawCircle(Brush.radialGradient(listOf(glow.last().copy(alpha = 0.34f), Color.Transparent), androidx.compose.ui.geometry.Offset(size.width * 0.92f, 0f), 200.dp.toPx()), 200.dp.toPx(), androidx.compose.ui.geometry.Offset(size.width * 0.92f, 0f))
    }
    val body = @Composable {
        if (beside) Row(card, verticalAlignment = Alignment.CenterVertically) {
            Hero(release, false, Modifier.weight(0.38f).padding(start = 20.dp, top = 16.dp, bottom = 16.dp))
            Column(Modifier.weight(0.62f).padding(start = 20.dp, top = 22.dp, end = 24.dp, bottom = 20.dp)) { Changes(release, Modifier.weight(1f, fill = false)); Foot(state, onUpdate, onLater) }
        } else Column(card) {
            Hero(release, low, Modifier.fillMaxWidth().padding(top = if (low) 14.dp else 26.dp, bottom = if (low) 8.dp else 16.dp))
            Column(Modifier.weight(1f, fill = false).padding(start = 22.dp, end = 22.dp, bottom = 20.dp)) { Changes(release, Modifier.weight(1f, fill = false)); Foot(state, onUpdate, onLater) }
        }
    }
    OnPanel(body)
}

@Composable
private fun Hero(release: AppRelease, low: Boolean, modifier: Modifier) {
    val glow = StreamTubeTheme.extra.glow
    val ink = MaterialTheme.colorScheme.onSurface
    val beat = rememberInfiniteTransition(label = "badge").animateFloat(0f, 1f, infiniteRepeatable(tween(2600, easing = LinearOutSlowInEasing), RepeatMode.Restart), label = "ring")
    Column(modifier, horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
        if (!low) Box(
            Modifier.size(104.dp).drawBehind {
                drawCircle(Brush.radialGradient(listOf(glow.first().copy(alpha = 0.55f), glow.last().copy(alpha = 0.16f), Color.Transparent), radius = size.width * 0.78f), size.width * 0.78f)
                // Two rings of light leave the badge, one half a beat behind the other.
                for (late in 0..1) {
                    val t = (beat.value + late * 0.5f) % 1f
                    drawCircle(glow.last().copy(alpha = 0.5f * (1f - t)), size.width * (0.36f + 0.32f * t), style = androidx.compose.ui.graphics.drawscope.Stroke(1.5.dp.toPx()))
                }
            },
            contentAlignment = Alignment.Center,
        ) { Image(wovenPicture(R.drawable.ic_logo_badge), null, Modifier.size(72.dp)) }
        Text("BBM-Tube ${release.version}", Modifier.padding(top = if (low) 0.dp else 10.dp, start = 12.dp, end = 12.dp).semantics { heading() }, color = ink, fontSize = 25.sp, lineHeight = 30.sp, fontWeight = FontWeight.Bold, letterSpacing = (-0.5).sp, textAlign = androidx.compose.ui.text.style.TextAlign.Center)
        Text("Aakash Sharma", Modifier.padding(top = 3.dp), color = MaterialTheme.colorScheme.onSurface, fontSize = 15.sp, lineHeight = 20.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
        Text("Developer", color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 12.sp, lineHeight = 16.sp, maxLines = 1)
        Row(Modifier.padding(top = 12.dp).semantics(mergeDescendants = true) { contentDescription = "From version ${BuildConfig.VERSION_NAME.substringBefore('-')} to ${release.version}, ${release.apkSize / 1_048_576} megabytes" }, verticalAlignment = Alignment.CenterVertically) {
            Text(BuildConfig.VERSION_NAME.substringBefore('-'), color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 13.sp, fontWeight = FontWeight.Medium)
            Icon(Icons.AutoMirrored.Rounded.ArrowForward, null, Modifier.padding(horizontal = 7.dp).size(15.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(release.version, Modifier.clip(CircleShape).background(Brush.linearGradient(glow)).padding(horizontal = 11.dp, vertical = 3.dp), color = MaterialTheme.colorScheme.onPrimary, fontSize = 13.sp, fontWeight = FontWeight.Bold)
            Text("${release.apkSize / 1_048_576} MB", Modifier.padding(start = 10.dp), color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 13.sp)
        }
    }
}

/** A picture for a change, by what it is about: its title says more than the line under it. */
private fun pictureFor(c: Change): ImageVector = pictureFor(c.title) ?: pictureFor(c.text) ?: Icons.Rounded.AutoAwesome

private fun pictureFor(words: String): ImageVector? {
    val t = words.lowercase()
    fun has(vararg w: String) = w.any { Regex("\\b$it").containsMatchIn(t) }
    return when {
        has("qr", "scan") -> Icons.Rounded.QrCode2
        has("small window", "floating", "picture-in-picture", "pip\\b") -> Icons.Rounded.PictureInPictureAlt
        has("android tv", "tv\\b", "remote") -> Icons.Rounded.Tv
        has("subscri", "channel") -> Icons.Rounded.Subscriptions
        has("secur", "privat", "encrypt", "safe") -> Icons.Rounded.Shield
        has("download") -> Icons.Rounded.Download
        has("subtitle", "caption") -> Icons.Rounded.ClosedCaption
        has("fast", "smooth", "lag", "stutter", "performance", "quick") -> Icons.Rounded.Bolt
        has("fix", "bug", "error", "repair") -> Icons.Rounded.Build
        has("design", "look", "panel", "theme", "colour", "screen") -> Icons.Rounded.Palette
        has("play", "video", "live") -> Icons.Rounded.PlayArrow
        else -> null
    }
}

@Composable
private fun Changes(release: AppRelease, modifier: Modifier) {
    val changes = remember(release.notes) { AppUpdater.changes(release.notes) }
    if (changes.isEmpty()) return
    val glow = StreamTubeTheme.extra.glow
    val ink = MaterialTheme.colorScheme.onSurface
    val at = rememberScrollState()
    val scope = rememberCoroutineScope()
    val television = LocalTelevision.current
    Column(
        // The list fades where it goes on, so nobody takes a cut line for the end.
        modifier.fillMaxWidth().then(
            // A remote reads on with up and down, and leaves the list at its ends.
            if (!television || at.maxValue == 0) Modifier else Modifier.onKeyEvent { e ->
                val by = when (e.key) { Key.DirectionDown -> 240f; Key.DirectionUp -> -240f; else -> return@onKeyEvent false }
                if (if (by > 0) !at.canScrollForward else !at.canScrollBackward) return@onKeyEvent false
                if (e.type == KeyEventType.KeyDown) scope.launch { at.animateScrollBy(by) }
                true
            }.focusable()
        ).graphicsLayer(compositingStrategy = androidx.compose.ui.graphics.CompositingStrategy.Offscreen).drawWithContent {
            drawContent()
            val f = 26.dp.toPx()
            if (at.canScrollForward) drawRect(Brush.verticalGradient(listOf(Color.Black, Color.Transparent), size.height - f, size.height), topLeft = androidx.compose.ui.geometry.Offset(0f, size.height - f), size = androidx.compose.ui.geometry.Size(size.width, f), blendMode = androidx.compose.ui.graphics.BlendMode.DstIn)
            if (at.canScrollBackward) drawRect(Brush.verticalGradient(listOf(Color.Transparent, Color.Black), 0f, f), size = androidx.compose.ui.geometry.Size(size.width, f), blendMode = androidx.compose.ui.graphics.BlendMode.DstIn)
        }.verticalScroll(at).padding(vertical = 4.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        changes.forEach { c ->
            Row(verticalAlignment = if (c.text.isEmpty()) Alignment.CenterVertically else Alignment.Top) {
                Box(Modifier.size(36.dp).clip(RoundedCornerShape(11.dp)).background(Brush.linearGradient(glow.map { it.copy(alpha = 0.24f) })), contentAlignment = Alignment.Center) {
                    Icon(pictureFor(c), null, Modifier.size(19.dp), tint = MaterialTheme.colorScheme.primary)
                }
                Column(Modifier.padding(start = 13.dp)) {
                    Text(c.title, color = ink, fontSize = 15.sp, lineHeight = 20.sp, fontWeight = FontWeight.SemiBold)
                    if (c.text.isNotEmpty()) Text(c.text, Modifier.padding(top = 1.dp), color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 13.sp, lineHeight = 18.sp)
                }
            }
        }
    }
}

@Composable
private fun Foot(state: UpdateState, onUpdate: () -> Unit, onLater: () -> Unit) {
    val note = when (state) {
        is UpdateState.Error -> state.message
        is UpdateState.Installing -> "Android asks you to confirm, then BBM-Tube opens again."
        is UpdateState.Downloading -> if (state.waiting) "Waiting for a connection. It goes on by itself." else "Go on with anything you like. The download continues in the background."
        is UpdateState.Ready -> "Downloaded and checked. Your library and settings stay."
        else -> "It downloads in the background while you go on. Your library and settings stay."
    }
    Text(note, Modifier.fillMaxWidth().padding(top = 14.dp, bottom = 12.dp), color = if (state is UpdateState.Error) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 13.sp, textAlign = androidx.compose.ui.text.style.TextAlign.Center)
    if (state is UpdateState.Downloading || state is UpdateState.Installing) {
        Filling(if (state is UpdateState.Downloading) state.progress else 1f, state is UpdateState.Installing)
        Pill("Continue browsing", null, Modifier.padding(top = 8.dp).fillMaxWidth(), main = false, onClick = onLater)
    } else Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Pill("Later", null, Modifier.weight(0.38f), main = false, onClick = onLater)
        val failed = state is UpdateState.Error
        val ready = state is UpdateState.Ready
        Pill(if (failed) "Try again" else if (ready) "Install now" else "Update now", if (failed) Icons.Rounded.Refresh else if (ready) Icons.Rounded.InstallMobile else Icons.Rounded.Download, Modifier.weight(0.62f).remoteLands(), main = true, onClick = onUpdate)
    }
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
        modifier.height(50.dp).pressable(onClick = onClick, corner = 26.dp).clip(shape)
            .then(if (main) Modifier.background(Brush.linearGradient(glow)) else Modifier.background(ink.copy(alpha = 0.08f))),
        horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically,
    ) {
        if (icon != null) Icon(icon, null, Modifier.padding(end = 8.dp).size(21.dp), tint = ink)
        Text(label, color = ink, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
    }
}
