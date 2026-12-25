package com.streamtube.app.ui.screens.tv

import android.view.KeyEvent
import androidx.compose.foundation.border
import androidx.compose.foundation.background
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.Backspace
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.Keyboard
import androidx.compose.material.icons.outlined.Mic
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.SpaceBar
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.focusRestorer
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.streamtube.app.R
import com.streamtube.app.data.SearchFilter
import com.streamtube.app.data.model.ChannelItem
import com.streamtube.app.data.model.PlaylistItem
import com.streamtube.app.data.model.VideoItem
import com.streamtube.app.ui.LocalActions
import com.streamtube.app.ui.LocalSettings
import com.streamtube.app.ui.components.ErrorState
import com.streamtube.app.ui.components.NameDialog
import com.streamtube.app.ui.components.OnNearEnd
import com.streamtube.app.ui.components.pressable
import com.streamtube.app.ui.screens.search.SearchViewModel
import com.streamtube.app.ui.theme.StreamTubeTheme
import kotlinx.coroutines.delay

/** The TV's Search: letters under the remote on the left, suggestions and results on the right. */
@Composable
fun TvSearchScreen(vm: SearchViewModel, initial: String?) {
    val actions = LocalActions.current
    val s = LocalSettings.current
    var text by rememberSaveable { mutableStateOf(initial.orEmpty()) }
    val submitted by vm.submitted.collectAsState()
    var typing by rememberSaveable { mutableStateOf(initial.isNullOrBlank()) }
    var system by remember { mutableStateOf(false) }
    val keys = remember { FocusRequester() }
    val results = remember { FocusRequester() }
    fun go(q: String) {
        if (q.isBlank() || actions.handleLink(q.trim())) return
        text = q; typing = false; vm.submit(q)
    }
    fun type(t: String) { text = t; vm.input.value = t; typing = true }
    val voice = com.streamtube.app.ui.screens.search.rememberVoiceSearch { go(it) }
    LaunchedEffect(Unit) { if (!initial.isNullOrBlank() && submitted == null) vm.submit(initial); delay(80); runCatching { keys.requestFocus() } }

    val state by vm.results.collectAsState()
    val filter by vm.filter.collectAsState()
    val rules by vm.contentFilter.collectAsState()
    val progress by vm.progress.collectAsState()
    val suggestions by vm.suggestions.collectAsState()
    val history by vm.history.collectAsState()
    val found = remember(state.items, rules) { rules?.apply(state.items, allowShorts = true) ?: state.items }
    // New results take the remote; without this it would stay on the letters.
    LaunchedEffect(typing, found.isNotEmpty(), submitted) { if (!typing && found.isNotEmpty()) { delay(80); runCatching { results.requestFocus() } } }

    Row(
        // A keyboard, or a phone used as the remote, can simply type.
        Modifier.fillMaxSize().onPreviewKeyEvent { e ->
            val k = e.nativeKeyEvent
            if (k.action != KeyEvent.ACTION_DOWN || system) return@onPreviewKeyEvent false
            when {
                k.keyCode == KeyEvent.KEYCODE_DEL -> { if (text.isNotEmpty()) type(text.dropLast(1)); true }
                k.keyCode == KeyEvent.KEYCODE_SEARCH -> { go(text); true }
                k.unicodeChar >= 32 && k.keyCode != KeyEvent.KEYCODE_ENTER -> { type(text + k.unicodeChar.toChar()); true }
                else -> false
            }
        },
    ) {
        Column(Modifier.width(minOf(276.dp, (androidx.compose.ui.platform.LocalConfiguration.current.screenWidthDp * 0.36f).dp)).fillMaxHeight().padding(start = 12.dp, top = 16.dp, bottom = 12.dp), verticalArrangement = Arrangement.spacedBy(9.dp)) {
            Row(
                Modifier.fillMaxWidth().height(50.dp).clip(RoundedCornerShape(18.dp)).background(StreamTubeTheme.extra.chip)
                    .border(1.dp, Brush.linearGradient(StreamTubeTheme.extra.glow.map { it.copy(alpha = 0.6f) }), RoundedCornerShape(18.dp)).padding(horizontal = 14.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(Icons.Outlined.Search, null, Modifier.size(20.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                Text(if (text.isEmpty()) "Search YouTube" else text.takeLast(26), color = if (text.isEmpty()) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface,
                    fontSize = 17.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Clip, modifier = Modifier.padding(start = 10.dp))
                if (typing) Box(Modifier.padding(start = 2.dp).width(2.dp).height(20.dp).background(MaterialTheme.colorScheme.primary))
            }
            Column(Modifier.focusRestorer(keys).focusGroup(), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                ("abcdefghijklmnopqrstuvwxyz1234567890").chunked(6).forEachIndexed { r, row ->
                    Row(horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                        row.forEachIndexed { i, ch -> TvKey(ch.toString(), null, Modifier.weight(1f).then(if (r == 0 && i == 0) Modifier.focusRequester(keys) else Modifier)) { type(text + ch) } }
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                    TvKey("Space", Icons.Outlined.SpaceBar, Modifier.weight(1f)) { type("$text ") }
                    TvKey("Delete", Icons.AutoMirrored.Outlined.Backspace, Modifier.weight(1f)) { type(text.dropLast(1)) }
                    TvKey("Clear", Icons.Outlined.Close, Modifier.weight(1f)) { type("") }
                    TvKey("Full keyboard, for every language", Icons.Outlined.Keyboard, Modifier.weight(1f)) { system = true }
                    if (voice != null) TvKey("Search by voice", Icons.Outlined.Mic, Modifier.weight(1f), onClick = voice)
                }
            }
            TvPill("Search", Modifier.fillMaxWidth(), icon = Icons.Outlined.Search) { go(text) }
        }
        Column(Modifier.weight(1f).fillMaxHeight().padding(start = 14.dp)) {
            if (typing || submitted == null) {
                val old = history.map { it.query }.filter { text.isBlank() || it.contains(text.trim(), true) }.take(if (text.isBlank()) 14 else 4)
                val fresh = if (text.isBlank()) emptyList() else suggestions.filter { q -> old.none { it.equals(q, true) } }
                TvHeader(if (text.isBlank()) "Recent searches" else "Suggestions", if (old.isEmpty() && fresh.isEmpty()) "Pick letters, then press Search" else null)
                LazyColumn(Modifier.focusRestorer().focusGroup(), contentPadding = PaddingValues(bottom = 40.dp)) {
                    items(old.size + fresh.size) { i ->
                        val q = if (i < old.size) old[i] else fresh[i - old.size]
                        TvLine(if (i < old.size) Icons.Outlined.History else Icons.Outlined.Search, q) { go(q) }
                    }
                }
            } else {
                TvHeader("Results for “$submitted”", "Hold OK on a video for more")
                TvPills(SearchFilter.entries.map { it.label }, filter.ordinal) { vm.setFilter(SearchFilter.entries[it]) }
                val error = state.error
                when {
                    state.loading && found.isEmpty() -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
                    error != null && found.isEmpty() -> ErrorState(error, onRetry = { vm.retry() })
                    state.loaded && found.isEmpty() -> TvEmpty(R.drawable.woven_search, "No results", "Try other words, or another filter above.")
                    else -> {
                        val grid = rememberLazyGridState()
                        grid.OnNearEnd { vm.loadMore() }
                        LazyVerticalGrid(videoColumns(s), Modifier.fillMaxSize().focusRestorer(results).focusGroup(), grid, contentPadding = PaddingValues(bottom = 48.dp)) {
                            items(found.size, key = { found[it].key }) { i ->
                                val m = if (i == 0) Modifier.focusRequester(results) else Modifier
                                when (val item = found[i]) {
                                    is VideoItem -> TvCell(item, progress[item.id] ?: 0f, modifier = m)
                                    is ChannelItem -> Box(Modifier.fillMaxWidth().padding(vertical = 14.dp), contentAlignment = Alignment.Center) { TvChannel(item.name, item.avatar, m) { actions.openChannel(item.url, item.name) } }
                                    is PlaylistItem -> Box(Modifier.padding(horizontal = 12.dp, vertical = 9.dp)) { TvPlaylistCard(item.name, item.thumbnail, item.count, item.uploader, m) { actions.openPlaylist(item.url) } }
                                }
                            }
                            if (state.loadingMore) item(span = { GridItemSpan(maxLineSpan) }) { Box(Modifier.fillMaxWidth().padding(20.dp), contentAlignment = Alignment.Center) { CircularProgressIndicator() } }
                        }
                    }
                }
            }
        }
    }
    if (system) NameDialog("Search", text, "Search", onDismiss = { system = false }) { system = false; go(it) }
}

@Composable
private fun TvKey(label: String, icon: ImageVector?, modifier: Modifier, onClick: () -> Unit) {
    var focused by remember { mutableStateOf(false) }
    val glow = StreamTubeTheme.extra.glow
    val ink = MaterialTheme.colorScheme.onSurface
    Box(
        modifier.onFocusChanged { focused = it.isFocused }.height(((androidx.compose.ui.platform.LocalConfiguration.current.screenHeightDp * (1f - LocalSettings.current.tvEdge / 50f) - 172f) / 7f - 5f).coerceIn(24f, 36f).dp).clip(RoundedCornerShape(11.dp))
            .drawBehind { if (focused) drawRect(Brush.linearGradient(glow)) else drawRect(ink.copy(alpha = 0.08f)) }
            .pressable(onClick = onClick, corner = 11.dp, highlight = false, ring = false).semantics { contentDescription = label },
        contentAlignment = Alignment.Center,
    ) {
        val c = if (focused) MaterialTheme.colorScheme.onPrimary else ink
        if (icon != null) Icon(icon, null, Modifier.size(19.dp), tint = c) else Text(label, color = c, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
    }
}

@Composable
private fun TvLine(icon: ImageVector, text: String, onClick: () -> Unit) {
    var focused by remember { mutableStateOf(false) }
    val glow = StreamTubeTheme.extra.glow
    Row(
        Modifier.padding(horizontal = 12.dp, vertical = 2.dp).fillMaxWidth().onFocusChanged { focused = it.isFocused }.height(44.dp).clip(RoundedCornerShape(15.dp))
            .drawBehind { if (focused) drawRect(Brush.horizontalGradient(glow)) }.pressable(onClick = onClick, corner = 15.dp, highlight = false, ring = false).padding(horizontal = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        val c = if (focused) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface
        Icon(icon, null, Modifier.size(20.dp), tint = c.copy(alpha = 0.8f))
        Text(text, color = c, fontSize = 15.5.sp, fontWeight = if (focused) FontWeight.Bold else FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(start = 14.dp))
    }
}
