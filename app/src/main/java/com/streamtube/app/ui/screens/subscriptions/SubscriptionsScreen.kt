package com.streamtube.app.ui.screens.subscriptions

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material.icons.outlined.Subscriptions
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import com.streamtube.app.ui.LocalBarInset
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import com.streamtube.app.AppContainer
import com.streamtube.app.data.ContentFilter
import com.streamtube.app.data.SubscriptionGroups
import com.streamtube.app.data.db.Subscription
import com.streamtube.app.data.model.VideoItem
import com.streamtube.app.data.prefs.K
import com.streamtube.app.ui.LocalActions
import com.streamtube.app.ui.LocalContainer
import com.streamtube.app.ui.LocalSettings
import com.streamtube.app.ui.components.Chip
import com.streamtube.app.ui.components.pressable
import com.streamtube.app.ui.components.HideOnScrollScaffold
import com.streamtube.app.ui.components.MainTopBar
import com.streamtube.app.ui.components.StateMessage
import com.streamtube.app.ui.components.VideoCard
import com.streamtube.app.ui.components.VideoCardSkeleton
import com.streamtube.app.ui.screens.home.ShortsShelf
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

data class RefreshState(val running: Boolean = false, val done: Int = 0, val total: Int = 0, val failed: Int = 0)

class SubscriptionsViewModel(private val c: AppContainer) : ViewModel() {
    val subscriptions = c.library.subscriptions.stateIn(viewModelScope, SharingStarted.Eagerly, null)
    val feed = c.feed.feed.stateIn(viewModelScope, SharingStarted.Eagerly, null)
    val progress = c.library.progress.stateIn(viewModelScope, SharingStarted.Eagerly, emptyMap())
    val filter = combine(c.settings.settings, c.library.blocked, c.library.hiddenWatched(c.settings.settings)) { s, blocked, watched ->
        ContentFilter(s, blocked.map { it.url }.toSet(), watched)
    }.stateIn(viewModelScope, SharingStarted.Eagerly, null)

    val grid = androidx.compose.foundation.lazy.grid.LazyGridState()

    private val _refresh = MutableStateFlow(RefreshState())
    val refresh: StateFlow<RefreshState> = _refresh.asStateFlow()
    private var refreshedOnce = false
    private var told: RefreshState? = null

    /** True once for each refresh: coming back to the page isn't news. */
    fun tellFailed(): Boolean = (told !== _refresh.value).also { told = _refresh.value }

    fun refreshIfStale(subs: List<Subscription>) {
        if (refreshedOnce || subs.isEmpty()) return
        refreshedOnce = true
        if (System.currentTimeMillis() - c.feed.lastRefresh > 30 * 60_000L) refresh()
    }

    fun refresh() {
        if (_refresh.value.running) return
        refreshedOnce = true
        _refresh.value = RefreshState(running = true)
        viewModelScope.launch {
            val failed = c.feed.refresh { done, total -> _refresh.value = RefreshState(true, done, total) }
            _refresh.value = RefreshState(false, failed = failed)
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class)
@Composable
fun SubscriptionsScreen() {
    val c = LocalContainer.current
    val actions = LocalActions.current
    val settings = LocalSettings.current
    val vm: SubscriptionsViewModel = viewModel { SubscriptionsViewModel(c) }
    val subs by vm.subscriptions.collectAsState()
    val feed by vm.feed.collectAsState()
    val refresh by vm.refresh.collectAsState()
    val progress by vm.progress.collectAsState()
    val filter by vm.filter.collectAsState()
    var chip by rememberSaveable { mutableIntStateOf(0) }
    val groups = remember(settings.subGroups) { SubscriptionGroups.decode(settings.subGroups) }
    var groupName by rememberSaveable { mutableStateOf<String?>(null) }
    val members = groupName?.let { groups[it] }
    var editing by remember { mutableStateOf(false) }
    val chips = listOf("All", "Today", "Videos", "Shorts", "Live")
    val newest = remember(feed) { newestUploads(feed.orEmpty()) }
    val ordered = remember(subs, newest, settings.subOrder) { com.streamtube.app.data.SubOrder.of(settings.subOrder).sort(subs.orEmpty(), newest) }

    LaunchedEffect(subs) { subs?.let { vm.refreshIfStale(it) } }
    com.streamtube.app.ui.OnTabReselect(com.streamtube.app.ui.SubscriptionsRoute) {
        val g = vm.grid
        if (g.firstVisibleItemIndex == 0 && g.firstVisibleItemScrollOffset == 0) vm.refresh()
        else if (g.firstVisibleItemIndex > 12) g.scrollToItem(0) else g.animateScrollToItem(0)
    }
    // A new chip starts from the top.
    var onTop by rememberSaveable { mutableStateOf("$chip $groupName") }
    LaunchedEffect(chip, groupName) { if (onTop != "$chip $groupName") { onTop = "$chip $groupName"; vm.grid.scrollToItem(0) } }
    LaunchedEffect(refresh.failed, refresh.running) {
        if (!refresh.running && refresh.failed > 0 && vm.tellFailed()) actions.toast("${refresh.failed} channel${if (refresh.failed == 1) "" else "s"} couldn't be refreshed")
    }

    if (editing) GroupsSheet(groups, subs.orEmpty(), { g -> c.scope.launch { c.settings.set(K.subGroups, SubscriptionGroups.encode(g)) } }) { editing = false }

    if (com.streamtube.app.ui.LocalTelevision.current) {
        val shown = remember(feed, filter, chip, members) { feed?.let { chosenVideos(it, filter, chip, members) } }
        com.streamtube.app.ui.screens.tv.TvSubscriptions(
            subs?.let { ordered }, shown, progress, refresh.running, if (refresh.total > 0) refresh.done.toFloat() / refresh.total else 0f,
            chips, chip, { chip = it; groupName = null }, groups.keys.toList(), groupName?.takeIf { members != null }, { groupName = it; chip = 0 }, { editing = true }, { vm.refresh() },
        )
        return
    }

    val showButtons = com.streamtube.app.ui.LocalShowButtons.current
    LaunchedEffect(chip, groupName) { showButtons() }
    HideOnScrollScaffold(header = {
        Column {
            MainTopBar()
            if (!subs.isNullOrEmpty()) {
                val list = remember(ordered, members) { ordered.filter { members == null || it.channelUrl in members } }
                Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 6.dp, top = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(groupName?.takeIf { members != null } ?: "Your channels", style = MaterialTheme.typography.titleLarge.copy(letterSpacing = androidx.compose.ui.unit.TextUnit(-0.4f, androidx.compose.ui.unit.TextUnitType.Sp)), fontWeight = androidx.compose.ui.text.font.FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        val fresh = list.count { isFresh(newest[it.channelUrl]) }
                        Text(
                            "${list.size} channel${if (list.size == 1) "" else "s"}" + if (fresh > 0) " • $fresh with new videos" else "",
                            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis,
                        )
                    }
                    OrderPill()
                    TextButton(onClick = { actions.openSubscriptionsManager() }) { Text("See all") }
                }
                val strip = androidx.compose.foundation.lazy.rememberLazyListState()
                var stripFor by rememberSaveable { mutableStateOf("${settings.subOrder} $groupName") }
                LaunchedEffect(settings.subOrder, groupName) { val now = "${settings.subOrder} $groupName"; if (stripFor != now) { stripFor = now; strip.scrollToItem(0) } }
                LazyRow(Modifier.fillMaxWidth().padding(top = 14.dp), state = strip, contentPadding = PaddingValues(horizontal = 12.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    items(list, key = { it.channelUrl }) { s -> ChannelBubble(s, isFresh(newest[s.channelUrl])) { actions.openChannel(s.channelUrl, s.name) } }
                }
                // What to show and whose, in one row.
                LazyRow(Modifier.padding(top = 16.dp, bottom = 18.dp), contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                    items(chips.size) { i -> Chip(chips[i], i == chip) { chip = i } }
                    item(key = "|") { Box(Modifier.width(1.dp).height(22.dp).background(MaterialTheme.colorScheme.onSurface.copy(alpha = 0.18f))) }
                    items(groups.keys.toList(), key = { "group $it" }) { name -> Chip(name, name == groupName && members != null) { groupName = if (groupName == name) null else name } }
                    item(key = "+") { Chip(if (groups.isEmpty()) "Make groups" else "Edit groups", false, Icons.Outlined.Folder) { editing = true } }
                }
            }
            AnimatedVisibility(refresh.running, enter = expandVertically(), exit = shrinkVertically()) {
                val f = if (refresh.total > 0) refresh.done.toFloat() / refresh.total else 0f
                LinearProgressIndicator(progress = { f }, modifier = Modifier.fillMaxWidth().height(2.dp))
            }
        }
    }) { padding ->
        val list = subs
        when {
            list == null -> Unit
            list.isEmpty() -> Box(Modifier.fillMaxSize().padding(padding), contentAlignment = Alignment.Center) {
                StateMessage(
                    Icons.Outlined.Subscriptions, "No subscriptions yet",
                    "Subscribe to channels to see their latest videos here. Scan a code to bring the ones on your TV, old phone or computer, or import a file from YouTube, NewPipe or FreeTube.",
                    actionLabel = "Move from another device", onAction = { actions.moveChannels() }, secondLabel = "Import a file", onSecond = { actions.openSettings("backup") },
                )
            }
            else -> {
                val all = feed.orEmpty()
                val visible = remember(all, filter, chip, members) { chosenVideos(all, filter, chip, members) }
                val gridState = vm.grid
                val columns = com.streamtube.app.ui.screens.tv.videoColumns(settings)
                com.streamtube.app.ui.components.RefreshBox(refresh.running && all.isNotEmpty(), { vm.refresh() }, padding.calculateTopPadding(), Modifier.fillMaxSize()) {
                    when {
                        feed == null || (all.isEmpty() && refresh.running) -> LazyVerticalGrid(columns, contentPadding = padding, userScrollEnabled = false) {
                            items(4) { VideoCardSkeleton() }
                        }
                        visible.isEmpty() -> Box(Modifier.fillMaxSize().padding(padding), contentAlignment = Alignment.Center) {
                            StateMessage(Icons.Outlined.Subscriptions, "Nothing new", "Pull down to check for new videos.")
                        }
                        else -> {
                            val shorts = if (chip == 0 && !settings.hideShorts) visible.filter { it.isShort }.take(12) else emptyList()
                            val regular = if (chip == 3) visible else visible.filter { !it.isShort }
                            LazyVerticalGrid(columns, state = gridState, contentPadding = PaddingValues(top = padding.calculateTopPadding(), bottom = 16.dp + LocalBarInset.current), modifier = Modifier.fillMaxSize()) {
                                val head = if (shorts.isNotEmpty()) regular.take(3) else regular
                                items(head, key = { it.id }) { VideoCard(it, Modifier.animateItem(), progress = progress[it.id] ?: 0f) }
                                if (shorts.isNotEmpty()) {
                                    item(span = { GridItemSpan(maxLineSpan) }, key = "shelf") { ShortsShelf(shorts) }
                                    items(regular.drop(3), key = { it.id }) { VideoCard(it, Modifier.animateItem(), progress = progress[it.id] ?: 0f) }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

/** What a chip (all, today, videos, Shorts, live) and a group leave of the feed. */
private fun chosenVideos(all: List<VideoItem>, filter: ContentFilter?, chip: Int, members: Collection<String>?): List<VideoItem> {
    val dayAgo = System.currentTimeMillis() - 86_400_000L
    val mine = if (members == null) all else all.filter { it.channelUrl in members }
    val base = filter?.apply(mine, allowShorts = true)?.filterIsInstance<VideoItem>() ?: mine
    return when (chip) {
        1 -> base.filter { (it.uploadedAt ?: 0) >= dayAgo }
        2 -> base.filter { !it.isShort && !it.isLive }
        3 -> base.filter { it.isShort }
        4 -> base.filter { it.isLive || it.isUpcoming }
        else -> base
    }
}

@Composable
private fun ChannelBubble(s: Subscription, fresh: Boolean, onClick: () -> Unit) {
    Column(
        Modifier.width(74.dp).pressable(onClick = onClick, sink = 0.93f, corner = 16.dp).padding(vertical = 6.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        RingedAvatar(pictureOf(s), 60.dp, fresh, s.name)
        Spacer(Modifier.height(5.dp))
        Text(
            s.name, style = MaterialTheme.typography.labelSmall, maxLines = 1, overflow = TextOverflow.Ellipsis,
            textAlign = TextAlign.Center, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(horizontal = 4.dp),
        )
    }
}
