package com.streamtube.app.ui.screens.tv

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import com.streamtube.app.ui.LocalContainer
import com.streamtube.app.data.update.UpdateState
import com.streamtube.app.data.db.DownloadEntity
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Download
import com.streamtube.app.ui.components.pressable
import com.streamtube.app.ui.theme.StreamTubeTheme
import kotlinx.coroutines.delay

/** How much of the top of a page the bar takes. */
val TvBarHeight = 66.dp

/** What a page keeps free at the left while the bar is at the top. */
val TvBarGutter = 26.dp

/** A place in the top bar: with its name in the middle, as an icon alone at either end. */
class TvPlace(val key: String, val label: String, val icon: ImageVector, val open: () -> Unit)

/**
 * The TV's places along the top, always with their names, so the page below has the whole width.
 * Up from a page leads here, down leads back, and the remote lands on the place it is in.
 */
@Composable
fun TvBar(
    before: List<TvPlace>, places: List<TvPlace>, after: List<TvPlace>, current: String?, modifier: Modifier,
    here: FocusRequester, edgeX: Dp = 0.dp, edgeY: Dp = 0.dp, onLeave: () -> Unit,
) {
    val page = MaterialTheme.colorScheme.background
    val rim = MaterialTheme.colorScheme.onSurface
    val glow = StreamTubeTheme.extra.glow
    val onEnd = (before + after).any { it.key == current }
    BoxWithConstraints(
        modifier.fillMaxWidth().height(edgeY + TvBarHeight + 14.dp)
            .background(Brush.verticalGradient(0f to page.copy(alpha = 0.96f), 0.62f to page.copy(alpha = 0.8f), 1f to page.copy(alpha = 0f)))
            .onPreviewKeyEvent { if (it.key != Key.DirectionDown) false else { if (it.type == KeyEventType.KeyDown && it.nativeKeyEvent.repeatCount == 0) onLeave(); true } }
            // The remote always lands on the place it is in, not on the button it used last.
            .focusProperties { onEnter = { runCatching { here.requestFocus() } } }.focusGroup(),
    ) {
        val room = maxWidth - edgeX * 2
        val container = LocalContainer.current
        val downloads by container.downloads.downloads.collectAsState(emptyList())
        val update by container.updater.state.collectAsState()
        val active = remember(downloads) { downloads.filter { it.status in DownloadEntity.ACTIVE && it.status != DownloadEntity.PAUSED } }
        val first = active.firstOrNull { it.status == DownloadEntity.RUNNING } ?: active.firstOrNull()
        val app = when (val u = update) {
            is UpdateState.Downloading -> if (u.waiting) "Update waiting" else "Update ${percent(u.progress)}"
            is UpdateState.Ready -> "Update ready"
            is UpdateState.Installing -> "Installing"
            is UpdateState.Available -> "App update"
            else -> null
        }
        val text = if (room >= 1000.dp) 15.sp else 14.sp
        val side = if (room >= 1000.dp) 12.dp else 9.dp
        val kept = places.filterNot { it.key == "downloads" }
        val download = places.firstOrNull { it.key == "downloads" }
        Row(Modifier.padding(start = edgeX + TvBarGutter, end = edgeX + 24.dp, top = edgeY + 12.dp).fillMaxWidth().height(46.dp), verticalAlignment = Alignment.CenterVertically) {
            com.streamtube.app.ui.components.AppLogo(
                Modifier.padding(end = 9.dp).semantics(mergeDescendants = true) { contentDescription = "BBM-Tube" },
                premium = true, under = true,
            )
            Row(
                Modifier.weight(1f).horizontalScroll(rememberScrollState()).padding(horizontal = 4.dp),
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.Center,
            ) {
                // The remote goes left from Home to Time to spare, Search and Now playing.
                before.forEach { TvBarIcon(it, it.key == current, if (it.key == current) Modifier.focusRequester(here) else Modifier) }
                Spacer(Modifier.width(6.dp))
                kept.forEachIndexed { i, p ->
                    val chosen = p.key == current
                    var focused by remember { mutableStateOf(false) }
                    val lit = MaterialTheme.colorScheme.onSurface
                    Box(
                        (if (chosen || (i == 0 && !onEnd && current != "downloads" && kept.none { it.key == current })) Modifier.focusRequester(here) else Modifier)
                            .onFocusChanged { focused = it.isFocused }.height(36.dp).clip(RoundedCornerShape(18.dp))
                            .drawBehind { if (focused) drawRect(lit) else if (chosen) { drawRect(rim.copy(alpha = 0.15f)); drawRect(Brush.verticalGradient(listOf(glow.first().copy(alpha = 0.30f), androidx.compose.ui.graphics.Color.Transparent))) } }
                            .pressable(onClick = p.open, corner = 18.dp, highlight = false, ring = false)
                            .semantics { contentDescription = p.label; selected = chosen }.padding(horizontal = side),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(p.label, color = if (focused) MaterialTheme.colorScheme.background else rim.copy(alpha = if (chosen) 1f else 0.9f), fontSize = text, fontWeight = if (focused || chosen) FontWeight.Bold else FontWeight.SemiBold, maxLines = 1)
                    }
                }
            }
            // Keep Settings reachable even at large UI scales and with both transfers active.
            after.forEach { TvBarIcon(it, it.key == current, if (it.key == current) Modifier.focusRequester(here) else Modifier) }
            if (download != null) {
                val m = if (current == "downloads") Modifier.focusRequester(here) else Modifier
                if (first == null) TvBarIcon(download, current == "downloads", m)
                else {
                    val status = when (first.status) {
                        DownloadEntity.RUNNING -> percent(first.progress)
                        DownloadEntity.MERGING -> "Saving"
                        else -> "Queued"
                    }
                    Transfer(if (active.size == 1) status else "${active.size} items", first.progress, m, download.open)
                }
            }
            if (app != null) Transfer(app, (update as? UpdateState.Downloading)?.progress) { container.updater.showDialog(true) }
            else if (room >= 1050.dp) TvClock(Modifier.padding(start = 12.dp))
        }
    }
}

@Composable
private fun TvBarIcon(place: TvPlace, chosen: Boolean, modifier: Modifier) {
    var focused by remember { mutableStateOf(false) }
    val grow by animateFloatAsState(if (focused) 1.1f else 1f, spring(dampingRatio = 0.6f, stiffness = 520f), label = "barIcon")
    val lit = MaterialTheme.colorScheme.onSurface
    val rim = MaterialTheme.colorScheme.onSurface
    // The microphone is a bead of the accent's own light, as on the phone.
    val bead = place.key == "voice"
    val glow = StreamTubeTheme.extra.glow
    Box(
        modifier.padding(horizontal = 1.dp).graphicsLayer { scaleX = grow; scaleY = grow }.onFocusChanged { focused = it.isFocused }.size(40.dp).clip(RoundedCornerShape(20.dp))
            .drawBehind { if (focused) drawRect(lit) else if (bead) drawRect(Brush.linearGradient(glow)) else if (chosen) drawRect(rim.copy(alpha = 0.2f)) }
            .pressable(onClick = place.open, corner = 21.dp, highlight = false, ring = false).semantics { contentDescription = place.label; selected = chosen },
        contentAlignment = Alignment.Center,
    ) { Icon(place.icon, null, Modifier.size(22.dp), tint = if (focused) MaterialTheme.colorScheme.background else if (bead) MaterialTheme.colorScheme.onPrimary else rim) }
}

@Composable
private fun TvClock(modifier: Modifier) {
    val format = android.text.format.DateFormat.getTimeFormat(androidx.compose.ui.platform.LocalContext.current)
    val now by produceState(format.format(java.util.Date())) {
        while (true) { delay(60_000 - System.currentTimeMillis() % 60_000 + 50); value = format.format(java.util.Date()) }
    }
    Text(now, modifier, color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.85f), fontSize = 15.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
}

private fun percent(value: Float) = "${(value.coerceIn(0f, 1f) * 100).toInt()}%"

@Composable
private fun Transfer(label: String, progress: Float?, modifier: Modifier = Modifier, open: () -> Unit) {
    var focused by remember { mutableStateOf(false) }
    val colors = MaterialTheme.colorScheme
    val ink = if (focused) colors.surface else colors.onSurface
    Box(modifier.padding(start = 5.dp).height(39.dp).onFocusChanged { focused = it.isFocused }
        .clip(RoundedCornerShape(12.dp)).background(if (focused) colors.onSurface else colors.surfaceContainer)
        .pressable(onClick = open, corner = 12.dp, ring = false, highlight = false), contentAlignment = Alignment.Center) {
        Row(Modifier.padding(horizontal = 9.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Rounded.Download, "Download", Modifier.size(18.dp), tint = ink)
            Text(label, Modifier.padding(start = 4.dp), color = ink, fontSize = 13.sp, fontWeight = FontWeight.Bold, maxLines = 1)
        }
        if (progress != null) Box(Modifier.matchParentSize(), contentAlignment = Alignment.BottomStart) {
            Box(Modifier.fillMaxWidth(progress.coerceIn(0f, 1f)).height(3.dp).background(if (focused) ink else colors.primary))
        }
    }
}
