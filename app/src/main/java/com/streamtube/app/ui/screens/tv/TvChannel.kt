package com.streamtube.app.ui.screens.tv

import androidx.compose.foundation.focusGroup
import androidx.compose.ui.focus.focusRestorer
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Block
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import com.streamtube.app.data.model.VideoItem
import com.streamtube.app.ui.LocalActions
import com.streamtube.app.ui.LocalSettings
import com.streamtube.app.ui.components.Avatar
import com.streamtube.app.ui.components.ContentItemRow
import com.streamtube.app.ui.components.ErrorState
import com.streamtube.app.ui.components.OnNearEnd
import com.streamtube.app.ui.components.ShortCard
import com.streamtube.app.ui.screens.channel.ChannelViewModel
import com.streamtube.app.util.Format
import kotlinx.coroutines.delay

/** A channel on the TV: its picture across the top, then its videos, one page of the remote at a time. */
@Composable
fun TvChannelScreen(vm: ChannelViewModel, url: String, name: String?) {
    val actions = LocalActions.current
    val s = LocalSettings.current
    val details by vm.details.collectAsState()
    val error by vm.error.collectAsState()
    val subscribed by vm.subscribed.collectAsState()
    val blocked by vm.blocked.collectAsState()
    val d = details ?: return Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        error?.let { ErrorState(it, onRetry = { vm.load() }) } ?: CircularProgressIndicator()
    }
    val tabs = remember(d) { d.tabs.filter { it.handler != null && it.name != "Home" } }
    var open by rememberSaveable(url) { mutableIntStateOf(0) }
    val tab = tabs.getOrNull(open)
    val pager = remember(tab) { tab?.let(vm::pager) }
    LaunchedEffect(pager) { pager?.load() }
    val state = pager?.state?.collectAsState()?.value
    val progress by vm.progress.collectAsState()
    val filter by vm.filter.collectAsState()
    val shorts = tab?.name == "Shorts"
    val items = remember(state?.items, filter, d) {
        state?.items.orEmpty().map { if (it is VideoItem) it.copy(channelName = it.channelName.ifBlank { d.name }, channelUrl = it.channelUrl.ifBlank { d.url }, isShort = it.isShort || shorts) else it }
            .filter { filter?.allows(it, allowShorts = true) != false }
    }
    val videos = remember(items) { items.filterIsInstance<VideoItem>() }
    val grid = rememberLazyGridState()
    grid.OnNearEnd { pager?.loadMore() }
    val main = remember { FocusRequester() }
    LaunchedEffect(Unit) { delay(80); runCatching { main.requestFocus() } }
    LazyVerticalGrid(if (shorts) GridCells.Adaptive(132.dp) else videoColumns(s), Modifier.fillMaxSize().focusRestorer().focusGroup(), grid, contentPadding = PaddingValues(bottom = 48.dp)) {
        item(key = "head", span = { GridItemSpan(maxLineSpan) }) {
            Column {
                Box(Modifier.padding(start = 12.dp, end = 12.dp, top = 12.dp).fillMaxWidth().height(164.dp).clip(RoundedCornerShape(26.dp)).background(MaterialTheme.colorScheme.surfaceContainer)) {
                    if (d.banner != null) AsyncImage(d.banner, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
                    Box(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(Color(0x33000000), Color(0xE6000000)))))
                    Row(Modifier.align(Alignment.BottomStart).padding(18.dp), verticalAlignment = Alignment.CenterVertically) {
                        Avatar(d.avatar, 74.dp, name = d.name)
                        Spacer(Modifier.width(16.dp))
                        Column(Modifier.weight(1f)) {
                            Text(d.name, color = Color.White, fontSize = 25.sp, fontWeight = FontWeight.ExtraBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(Format.meta(d.handle, if (!s.hideSubscriberCounts && d.subscribers >= 0) Format.subscribers(LocalResources.current, d.subscribers) else null), color = Color.White.copy(alpha = 0.85f), fontSize = 14.sp, maxLines = 1)
                            if (d.description.isNotBlank()) Text(d.description.lineSequence().first { it.isNotBlank() }, color = Color.White.copy(alpha = 0.75f), fontSize = 12.5.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }
                }
                Row(Modifier.padding(horizontal = 12.dp, vertical = 10.dp), horizontalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(9.dp)) {
                    TvPill(if (subscribed) "Subscribed" else "Subscribe", Modifier.focusRequester(main), icon = if (subscribed) Icons.Outlined.Check else null, chosen = subscribed) { vm.toggleSubscribe() }
                    if (videos.isNotEmpty() && !shorts) TvPill("Play all", icon = Icons.Outlined.PlayArrow) { actions.playVideo(videos.first(), videos, d.name) }
                    TvPill("Search", icon = Icons.Outlined.Search) { actions.openSearch(d.name) }
                    val off = blocked.any { it.url == url }
                    TvPill(if (off) "Unblock" else "Block", icon = Icons.Outlined.Block, chosen = off) { vm.toggleBlock(d.name); actions.toast(if (off) "${d.name} unblocked" else "Videos from ${d.name} won't be shown") }
                }
                if (tabs.size > 1) TvPills(tabs.map { it.name }, open) { open = it }
            }
        }
        if (state?.error != null && items.isEmpty()) item(span = { GridItemSpan(maxLineSpan) }) { ErrorState(state.error, onRetry = { pager?.load(refresh = true) }) }
        if (state != null && state.loaded && items.isEmpty()) item(span = { GridItemSpan(maxLineSpan) }) {
            Text("Nothing here yet", color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 15.sp, modifier = Modifier.padding(24.dp))
        }
        items(items.size, key = { items[it].key }, span = { if (items[it] is VideoItem) GridItemSpan(1) else GridItemSpan(maxLineSpan) }) { i ->
            when (val item = items[i]) {
                is VideoItem -> if (shorts) ShortCard(item, videos, Modifier.padding(8.dp)) else TvCell(item, progress[item.id] ?: 0f, videos)
                else -> ContentItemRow(item, progress)
            }
        }
        if (state != null && (state.loadingMore || (state.loading && items.isEmpty()))) item(span = { GridItemSpan(maxLineSpan) }) {
            Box(Modifier.fillMaxWidth().padding(24.dp), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
        }
    }
}
