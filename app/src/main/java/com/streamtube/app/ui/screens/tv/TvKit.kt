package com.streamtube.app.ui.screens.tv

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.focusRestorer
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.streamtube.app.data.prefs.AppSettings
import com.streamtube.app.ui.LocalTelevision
import com.streamtube.app.ui.components.pressable
import com.streamtube.app.ui.theme.StreamTubeTheme

/** Room the side menu takes from the left of a page. */
val LocalTvRail = staticCompositionLocalOf { TvRailWidth }

/** How wide a video in a row is, from Settings › TV screen. */
fun tvCardWidth(s: AppSettings): Dp = when (s.tvCards) { "small" -> 164.dp; "large" -> 252.dp; else -> 200.dp }

/** The columns of a page of videos. */
@Composable
fun videoColumns(s: AppSettings): GridCells = when {
    LocalTelevision.current -> GridCells.Adaptive(tvCardWidth(s) - 8.dp)
    s.gridColumns > 0 -> GridCells.Fixed(s.gridColumns)
    else -> GridCells.Adaptive(340.dp)
}

/** The top of a TV page: what it is, what it holds and what can be done with it. */
@Composable
fun TvHeader(title: String, subtitle: String? = null, actions: @Composable RowScope.() -> Unit = {}) {
    Row(Modifier.fillMaxWidth().padding(start = 12.dp, top = 14.dp, end = 12.dp, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(title, color = MaterialTheme.colorScheme.onBackground, fontSize = 27.sp, lineHeight = 32.sp, fontWeight = FontWeight.ExtraBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (!subtitle.isNullOrBlank()) Text(subtitle, color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 13.5.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        Row(Modifier.focusGroup(), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically, content = actions)
    }
}

/** A button for the remote: glass at rest, the accent's light while it has the focus. */
@Composable
fun TvPill(label: String, modifier: Modifier = Modifier, icon: ImageVector? = null, chosen: Boolean = false, onClick: () -> Unit) {
    var focused by remember { mutableStateOf(false) }
    val grow by animateFloatAsState(if (focused) 1.05f else 1f, spring(dampingRatio = 0.6f, stiffness = 520f), label = "tvPill")
    val lit = MaterialTheme.colorScheme.onSurface
    val glow = StreamTubeTheme.extra.glow
    val ink = MaterialTheme.colorScheme.onSurface
    val shape = RoundedCornerShape(21.dp)
    Row(
        modifier.graphicsLayer { scaleX = grow; scaleY = grow }.onFocusChanged { focused = it.isFocused }.height(42.dp).defaultMinSize(minWidth = 42.dp).clip(shape)
            .drawBehind {
                if (focused) drawRect(lit)
                else if (chosen) { drawRect(ink.copy(alpha = 0.18f)); drawRect(Brush.verticalGradient(listOf(glow.first().copy(alpha = 0.32f), androidx.compose.ui.graphics.Color.Transparent))) }
                else drawRect(ink.copy(alpha = 0.09f))
            }
            .border(1.dp, ink.copy(alpha = if (focused) 0.6f else if (chosen) 0.3f else 0.12f), shape)
            .pressable(onClick = onClick, corner = 21.dp, highlight = false, ring = false).semantics { contentDescription = label; selected = chosen }.padding(horizontal = 15.dp),
        horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically,
    ) {
        val c = if (focused) MaterialTheme.colorScheme.background else ink
        if (icon != null) { Icon(icon, null, Modifier.size(20.dp), tint = c); Spacer(Modifier.width(8.dp)) }
        Text(label, color = c, fontSize = 14.sp, fontWeight = if (focused || chosen) FontWeight.Bold else FontWeight.SemiBold, maxLines = 1)
    }
}

/** A row of choices; coming back to it, the remote finds the one it left. */
@Composable
fun TvPills(labels: List<String>, chosen: Int, modifier: Modifier = Modifier, onSelect: (Int) -> Unit) {
    LazyRow(modifier.focusRestorer().focusGroup(), contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp), horizontalArrangement = Arrangement.spacedBy(9.dp)) {
        items(labels.size) { i -> TvPill(labels[i], chosen = i == chosen) { onSelect(i) } }
    }
}

/** A tile that leads somewhere: a stitched icon, its name and a detail. */
@Composable
fun TvTile(woven: Int, label: String, detail: String?, modifier: Modifier = Modifier, onClick: () -> Unit) {
    var focused by remember { mutableStateOf(false) }
    val grow by animateFloatAsState(if (focused) 1.06f else 1f, spring(dampingRatio = 0.65f, stiffness = 480f), label = "tvTile")
    val lit = MaterialTheme.colorScheme.onSurface
    val base = MaterialTheme.colorScheme.surfaceContainer
    val rim = MaterialTheme.colorScheme.onSurface
    Row(
        modifier.graphicsLayer { scaleX = grow; scaleY = grow }.onFocusChanged { focused = it.isFocused }.width(196.dp).height(74.dp).clip(RoundedCornerShape(20.dp))
            .drawBehind { drawRect(base); if (focused) drawRect(lit) }
            .border(1.dp, rim.copy(alpha = if (focused) 0.55f else 0.1f), RoundedCornerShape(20.dp))
            .pressable(onClick = onClick, corner = 20.dp, highlight = false, ring = false).padding(horizontal = 13.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        com.streamtube.app.ui.components.WovenIcon(woven, 44.dp)
        Spacer(Modifier.width(12.dp))
        val ink = if (focused) MaterialTheme.colorScheme.background else rim
        Column(Modifier.weight(1f)) {
            Text(label, color = ink, fontSize = 15.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (detail != null) Text(detail, color = ink.copy(alpha = 0.75f), fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

/** A list of places down the side of a page; resting on one shows it. */
@Composable
fun TvMenu(entries: List<Triple<String, String, Int>>, open: String, onOpen: (String) -> Unit) {
    val lit = MaterialTheme.colorScheme.onSurface
    val glow = StreamTubeTheme.extra.glow
    val ink = MaterialTheme.colorScheme.onSurface
    val here = remember { androidx.compose.ui.focus.FocusRequester() }
    androidx.compose.runtime.LaunchedEffect(Unit) { kotlinx.coroutines.delay(80); runCatching { here.requestFocus() } }
    androidx.compose.foundation.lazy.LazyColumn(
        Modifier.fillMaxSize().focusRestorer(here).focusGroup(), contentPadding = PaddingValues(start = 12.dp, end = 8.dp, bottom = 40.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
        state = androidx.compose.foundation.lazy.rememberLazyListState((entries.indexOfFirst { it.first == open } - 2).coerceAtLeast(0)),
    ) {
        items(entries.size, key = { entries[it].first }) { i ->
            val (key, label, icon) = entries[i]
            var focused by remember { mutableStateOf(false) }
            // The page follows once the remote rests, so passing over the list stays quick.
            androidx.compose.runtime.LaunchedEffect(focused) { if (focused && key != open) { kotlinx.coroutines.delay(160); onOpen(key) } }
            Row(
                Modifier.then(if (key == open) Modifier.focusRequester(here) else Modifier).fillMaxWidth().onFocusChanged { focused = it.isFocused }.height(48.dp).clip(RoundedCornerShape(16.dp))
                    .drawBehind {
                        if (focused) drawRect(lit)
                        else if (key == open) { drawRect(ink.copy(alpha = 0.13f)); drawRect(Brush.verticalGradient(listOf(glow.first().copy(alpha = 0.26f), androidx.compose.ui.graphics.Color.Transparent))) }
                    }
                    .pressable(onClick = { onOpen(key) }, corner = 16.dp, highlight = false, ring = false).semantics { selected = key == open }.padding(horizontal = 9.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                com.streamtube.app.ui.components.WovenIcon(icon, 34.dp)
                Text(label, color = if (focused) MaterialTheme.colorScheme.background else MaterialTheme.colorScheme.onSurface, fontSize = 15.sp, fontWeight = if (focused || key == open) FontWeight.Bold else FontWeight.Medium,
                    maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(start = 12.dp))
            }
        }
    }
}

/** A round picture with a name, for channels. */
@Composable
fun TvChannel(name: String, avatar: String?, modifier: Modifier = Modifier, onClick: () -> Unit) {
    var focused by remember { mutableStateOf(false) }
    val grow by animateFloatAsState(if (focused) 1.1f else 1f, spring(dampingRatio = 0.65f, stiffness = 480f), label = "tvChannel")
    val lit = MaterialTheme.colorScheme.onSurface
    Column(
        modifier.graphicsLayer { scaleX = grow; scaleY = grow }.onFocusChanged { focused = it.isFocused }.width(86.dp).pressable(onClick = onClick, corner = 18.dp, highlight = false, ring = false).padding(vertical = 5.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(Modifier.size(64.dp).clip(RoundedCornerShape(50)).then(if (focused) Modifier.background(lit) else Modifier).padding(3.dp).clip(RoundedCornerShape(50)).background(MaterialTheme.colorScheme.background)) {
            com.streamtube.app.ui.components.Avatar(avatar, 58.dp, name = name)
        }
        Text(name, color = MaterialTheme.colorScheme.onBackground, fontSize = 11.5.sp, lineHeight = 15.sp, fontWeight = if (focused) FontWeight.Bold else FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 5.dp, start = 3.dp, end = 3.dp))
    }
}

/** The name of a row, with an optional detail after it. */
@Composable
fun TvRowTitle(title: String, modifier: Modifier = Modifier) =
    Text(title, color = MaterialTheme.colorScheme.onBackground, fontSize = 17.sp, fontWeight = FontWeight.Bold, modifier = modifier.padding(start = 12.dp, top = 8.dp))

@Composable
fun TvEmpty(woven: Int, title: String, text: String, action: String? = null, onAction: () -> Unit = {}) = Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
    Column(Modifier.width(460.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
        com.streamtube.app.ui.components.WovenIcon(woven, 92.dp)
        Text(title, color = MaterialTheme.colorScheme.onBackground, fontSize = 20.sp, fontWeight = FontWeight.Bold)
        Text(text, color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 14.sp, textAlign = androidx.compose.ui.text.style.TextAlign.Center)
        if (action != null) TvPill(action, Modifier.padding(top = 8.dp), onClick = onAction)
    }
}
