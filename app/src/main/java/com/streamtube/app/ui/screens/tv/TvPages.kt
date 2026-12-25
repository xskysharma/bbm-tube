package com.streamtube.app.ui.screens.tv

import androidx.compose.foundation.background
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material.icons.outlined.Pause
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.SortByAlpha
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.focusRestorer
import androidx.compose.ui.unit.dp
import com.streamtube.app.R
import com.streamtube.app.data.db.AppDatabase
import com.streamtube.app.data.db.Subscription
import com.streamtube.app.data.model.VideoItem
import com.streamtube.app.data.prefs.K
import com.streamtube.app.ui.LocalActions
import com.streamtube.app.ui.LocalContainer
import com.streamtube.app.ui.LocalSettings
import com.streamtube.app.ui.components.GlassDialog
import com.streamtube.app.ui.components.PanelButton
import com.streamtube.app.ui.components.NameDialog
import com.streamtube.app.ui.components.ShortCard
import kotlinx.coroutines.launch

/** The TV's Library: places first, then rows of what was watched, kept and saved. */
@Composable
fun TvLibraryScreen() {
    val c = LocalContainer.current
    val actions = LocalActions.current
    val s = LocalSettings.current
    val scope = rememberCoroutineScope()
    val history by c.library.history.collectAsState(emptyList())
    val playlists by c.library.playlists.collectAsState(emptyList())
    val saved by c.library.savedPlaylists.collectAsState(emptyList())
    val progress by c.library.progress.collectAsState(emptyMap())
    val downloads by c.downloads.downloads.collectAsState(emptyList())
    val subs by c.library.subscriptions.collectAsState(emptyList())
    val account by c.account.account.collectAsState(null)
    var creating by remember { mutableStateOf(false) }
    fun count(id: Long) = playlists.firstOrNull { it.id == id }?.count?.let { "$it ${if (it == 1) "video" else "videos"}" }
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 40.dp)) {
        item(key = "title") { TvHeader("Library", account?.name ?: "Everything you keep stays on this TV") }
        item(key = "tiles") {
            LazyRow(Modifier.focusRestorer().focusGroup(), contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                item { TvTile(R.drawable.woven_later, "Watch later", count(AppDatabase.WATCH_LATER)) { actions.openLocalPlaylist(AppDatabase.WATCH_LATER) } }
                item { TvTile(R.drawable.woven_liked, "Liked videos", count(AppDatabase.LIKED)) { actions.openLocalPlaylist(AppDatabase.LIKED) } }
                item { TvTile(R.drawable.woven_history, "History", if (s.saveWatchHistory) "${history.size} videos" else "Paused") { actions.openHistory() } }
                item { TvTile(R.drawable.woven_downloads, "Downloads", "${downloads.size} files") { actions.openDownloads() } }
                item { TvTile(R.drawable.woven_subscriptions, "Channels", "${subs.size} followed") { actions.openSubscriptionsManager() } }
                item { TvTile(R.drawable.woven_account, account?.name ?: "Account", if (account == null) "Optional sign-in" else "Signed in") { actions.openAccount() } }
                item { TvTile(R.drawable.woven_privacy, "Incognito", if (s.incognito) "On" else "Off") { c.scope.launch { c.settings.set(K.incognito, !s.incognito) } } }
            }
        }
        if (history.isNotEmpty()) item(key = "history") {
            val videos = remember(history) { history.take(30).map { it.toVideo() } }
            TvRowTitle("Watched lately")
            LazyRow(Modifier.focusRestorer().focusGroup(), contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                items(videos.size, key = { videos[it].id }) { i -> TvCard(videos[i], progress[videos[i].id] ?: 0f, width = tvCardWidth(s), fromHistory = true) { actions.playVideo(videos[i]) } }
            }
        }
        item(key = "playlists") {
            TvRowTitle("Playlists")
            LazyRow(Modifier.focusRestorer().focusGroup(), contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                item(key = "new") { TvTile(R.drawable.woven_playlists, "New playlist", "Name it with the keyboard") { creating = true } }
                val mine = playlists.filter { it.system == 0 }
                items(mine.size, key = { "l" + mine[it].id }) { i -> TvPlaylistCard(mine[i].name, mine[i].thumbnail, mine[i].count.toLong(), "On this TV") { actions.openLocalPlaylist(mine[i].id) } }
                items(saved.size, key = { "s" + saved[it].url }) { i -> TvPlaylistCard(saved[i].name, saved[i].thumbnail, saved[i].count, saved[i].uploader) { actions.openPlaylist(saved[i].url) } }
            }
        }
    }
    if (creating) NameDialog("New playlist", "", "Create", onDismiss = { creating = false }) { name ->
        creating = false
        scope.launch { actions.openLocalPlaylist(c.library.createPlaylist(name)) }
    }
}

/** The TV's Subscriptions: the channels along the top, their videos below. */
@Composable
fun TvSubscriptions(
    subs: List<Subscription>?, videos: List<VideoItem>?, progress: Map<String, Float>, refreshing: Boolean, done: Float,
    chips: List<String>, chip: Int, onChip: (Int) -> Unit,
    groups: List<String>, group: String?, onGroup: (String) -> Unit, onGroups: () -> Unit, onRefresh: () -> Unit,
) {
    val actions = LocalActions.current
    val s = LocalSettings.current
    if (subs != null && subs.isEmpty()) return Column(Modifier.fillMaxSize()) {
        TvHeader("Subscriptions")
        TvEmpty(R.drawable.woven_subscriptions, "No subscriptions yet", "Open a channel and press Subscribe, or bring your list from YouTube, NewPipe or FreeTube.", "Import subscriptions") { actions.openSettings("backup") }
    }
    val list = videos.orEmpty()
    LazyVerticalGrid(videoColumns(s), Modifier.fillMaxSize().focusRestorer().focusGroup(), contentPadding = PaddingValues(bottom = 48.dp)) {
        item(key = "head", span = { GridItemSpan(maxLineSpan) }) {
            Column {
                TvHeader("Subscriptions", if (refreshing) "Checking your channels, ${(done * 100).toInt()}%" else subs?.let { "${it.size} channels" }) {
                    var sorting by remember { mutableStateOf(false) }
                    Box {
                        TvPill(com.streamtube.app.data.SubOrder.of(s.subOrder).label, icon = Icons.Outlined.SortByAlpha) { sorting = true }
                        com.streamtube.app.ui.screens.subscriptions.OrderMenu(sorting) { sorting = false }
                    }
                    TvPill("Groups", icon = Icons.Outlined.Folder, onClick = onGroups)
                    TvPill("Refresh", icon = Icons.Outlined.Refresh, onClick = onRefresh)
                }
                if (refreshing) Box(Modifier.padding(horizontal = 12.dp).fillMaxWidth(done.coerceIn(0.02f, 1f)).height(3.dp).background(MaterialTheme.colorScheme.primary))
                LazyRow(Modifier.focusRestorer().focusGroup(), contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp)) {
                    items(subs.orEmpty().size, key = { subs!![it].channelUrl }) { i -> subs!![i].let { ch -> TvChannel(ch.name, com.streamtube.app.ui.screens.subscriptions.pictureOf(ch)) { actions.openChannel(ch.channelUrl, ch.name) } } }
                }
                TvPills(chips + groups, if (group != null) chips.size + groups.indexOf(group) else chip) { if (it < chips.size) onChip(it) else onGroup(groups[it - chips.size]) }
            }
        }
        if (videos != null && list.isEmpty() && !refreshing) item(span = { GridItemSpan(maxLineSpan) }) {
            Box(Modifier.fillMaxWidth().height(230.dp)) { TvEmpty(R.drawable.woven_subscriptions, "Nothing new", "Press Refresh to look for new videos.") }
        }
        items(list.size, key = { list[it].id }) { i -> TvCell(list[i], progress[list[i].id] ?: 0f, list) }
    }
}

/** The TV's History, a grid under each day's name. */
@Composable
fun TvHistoryScreen() {
    val c = LocalContainer.current
    val s = LocalSettings.current
    val actions = LocalActions.current
    val history by c.library.history.collectAsState(null)
    val progress by c.library.progress.collectAsState(emptyMap())
    var clearing by remember { mutableStateOf(false) }
    val days = remember(history) { history.orEmpty().groupBy { com.streamtube.app.ui.screens.library.dayLabel(it.watchedAt) }.mapValues { (_, l) -> l.map { it.toVideo() } } }
    if (history?.isEmpty() == true) return Column(Modifier.fillMaxSize()) {
        TvHeader("History")
        TvEmpty(R.drawable.woven_history, "No watch history", if (s.saveWatchHistory) "Videos you watch show up here." else "Watch history is paused.", if (s.saveWatchHistory) null else "Turn it on") { c.scope.launch { c.settings.set(K.saveWatchHistory, true) } }
    }
    LazyVerticalGrid(videoColumns(s), Modifier.fillMaxSize().focusRestorer().focusGroup(), contentPadding = PaddingValues(bottom = 48.dp)) {
        item(key = "head", span = { GridItemSpan(maxLineSpan) }) {
            TvHeader("History", if (s.saveWatchHistory) "Hold OK on a video for more" else "Paused: new videos aren't added") {
                TvPill(if (s.saveWatchHistory) "Pause history" else "Turn on", icon = if (s.saveWatchHistory) Icons.Outlined.Pause else Icons.Outlined.PlayArrow) { c.scope.launch { c.settings.set(K.saveWatchHistory, !s.saveWatchHistory) } }
                TvPill("Clear all", icon = Icons.Outlined.Delete) { clearing = true }
            }
        }
        days.forEach { (day, videos) ->
            item(key = "d$day", span = { GridItemSpan(maxLineSpan) }) { TvRowTitle(day) }
            items(videos.size, key = { "$day/${videos[it].id}" }) { i -> TvCell(videos[i], progress[videos[i].id] ?: 0f, fromHistory = true) }
        }
    }
    if (clearing) GlassDialog(
        onDismissRequest = { clearing = false },
        title = { Text("Clear watch history?") },
        text = { Text("All videos you've watched and their resume positions will be removed. This can't be undone.") },
        confirmButton = { PanelButton(main = true, danger = true, onClick = { clearing = false; c.scope.launch { c.library.clearHistory() }; actions.toast("Watch history cleared") }) { Text("Clear") } },
        dismissButton = { PanelButton(onClick = { clearing = false }) { Text("Cancel") } },
    )
}

/** A video in a page's grid. */
@Composable
fun TvCell(video: VideoItem, progress: Float, queue: List<VideoItem>? = null, fromHistory: Boolean = false, modifier: Modifier = Modifier) {
    val actions = LocalActions.current
    val s = LocalSettings.current
    if (video.isShort && !s.shortsInRegularPlayer) ShortCard(video, queue ?: listOf(video), modifier.padding(horizontal = 12.dp, vertical = 9.dp))
    else TvCard(video, progress, modifier.padding(horizontal = 12.dp, vertical = 9.dp), width = null, fromHistory = fromHistory) { actions.playVideo(video, queue) }
}

@Composable
fun TvPlaylistCard(name: String, picture: String?, count: Long, detail: String, modifier: Modifier = Modifier, onClick: () -> Unit) {
    val s = LocalSettings.current
    val cover = remember(picture, name) { VideoItem("", name, channelName = "$count videos" + if (detail.isBlank()) "" else " • $detail", thumbnail = picture.orEmpty()) }
    TvCard(cover, 0f, modifier, width = tvCardWidth(s), menu = false, onClick = onClick)
}

