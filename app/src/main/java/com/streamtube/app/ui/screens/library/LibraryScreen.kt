package com.streamtube.app.ui.screens.library

import com.streamtube.app.R
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.foundation.layout.heightIn
import com.streamtube.app.util.Format
import androidx.compose.ui.platform.LocalResources
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.outlined.AccountCircle
import com.streamtube.app.ui.components.Avatar
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.VisibilityOff
import androidx.compose.material.icons.outlined.Subscriptions
import androidx.compose.material.icons.outlined.ThumbUp
import androidx.compose.material.icons.outlined.WatchLater
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import com.streamtube.app.ui.LocalBarInset
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.streamtube.app.data.db.AppDatabase
import com.streamtube.app.data.db.PlaylistSummary
import com.streamtube.app.data.db.SavedPlaylist
import com.streamtube.app.ui.LocalActions
import com.streamtube.app.ui.LocalContainer
import com.streamtube.app.ui.LocalSettings
import com.streamtube.app.ui.components.HideOnScrollScaffold
import com.streamtube.app.ui.components.MainTopBar
import com.streamtube.app.ui.components.NameDialog
import com.streamtube.app.ui.components.PlaylistThumb
import com.streamtube.app.ui.components.SectionHeader
import com.streamtube.app.ui.components.VideoThumbnail
import com.streamtube.app.ui.components.pressable
import com.streamtube.app.ui.theme.StreamTubeTheme
import kotlinx.coroutines.launch

@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
/** The "You" tab: history, playlists, downloads and subscriptions. */
@Composable
fun LibraryScreen() {
    if (com.streamtube.app.ui.LocalTelevision.current) return com.streamtube.app.ui.screens.tv.TvLibraryScreen()
    val c = LocalContainer.current
    val actions = LocalActions.current
    val settings = LocalSettings.current
    val history by c.library.history.collectAsState(null)
    val playlists by c.library.playlists.collectAsState(emptyList())
    val saved by c.library.savedPlaylists.collectAsState(emptyList())
    val progress by c.library.progress.collectAsState(emptyMap())
    val downloads by c.downloads.downloads.collectAsState(emptyList())
    val subs by c.library.subscriptions.collectAsState(emptyList())
    val account by c.account.account.collectAsState(null)
    var creating by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()

    val listState = androidx.compose.foundation.lazy.rememberLazyListState()
    // The rows reorder as things are watched and saved: show them from their start, like YouTube.
    val historyRow = androidx.compose.foundation.lazy.rememberLazyListState()
    val playlistRow = androidx.compose.foundation.lazy.rememberLazyListState()
    val historyHead = history?.firstOrNull()?.videoId
    androidx.compose.runtime.LaunchedEffect(historyHead) { historyRow.scrollToItem(0) }
    val playlistOrder = playlists.map { it.id }
    androidx.compose.runtime.LaunchedEffect(playlistOrder) { playlistRow.scrollToItem(0) }
    val syncing by c.accountSync.running.collectAsState()
    var refreshing by remember { mutableStateOf(false) }
    com.streamtube.app.ui.OnTabReselect(com.streamtube.app.ui.LibraryRoute) { listState.animateScrollToItem(0) }
    val refresh: () -> Unit = {
        if (!refreshing) {
            refreshing = true
            scope.launch {
                try {
                    if (account != null) c.accountSync.sync()
                    else kotlinx.coroutines.delay(400)
                } finally { refreshing = false }
            }
        }
    }

    HideOnScrollScaffold(header = { MainTopBar() }) { padding ->
      com.streamtube.app.ui.components.RefreshBox(refreshing || syncing, refresh, padding.calculateTopPadding(), Modifier.fillMaxSize()) {
        LazyColumn(Modifier.fillMaxSize(), state = listState, contentPadding = PaddingValues(top = padding.calculateTopPadding(), bottom = 24.dp + LocalBarInset.current)) {
            item(key = "account") { AccountHeader(account) { actions.openAccount() } }
            item(key = "history") {
                SectionHeader("History", action = "View all", onAction = { actions.openHistory() })
                val list = history.orEmpty().take(20)
                when {
                    history == null -> Spacer(Modifier.height(120.dp))
                    list.isEmpty() -> Text(
                        if (settings.saveWatchHistory) "Videos you watch will show up here." else "Watch history is paused.",
                        style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
                    )
                    else -> LazyRow(state = historyRow, contentPadding = PaddingValues(horizontal = 12.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        items(list, key = { it.videoId }) { h ->
                            val v = h.toVideo()
                            Column(
                                Modifier.width(176.dp).clip(RoundedCornerShape(18.dp))
                                    .combinedClickable(onClick = { actions.playVideo(v) }, onLongClick = { actions.showVideoMenu(v, fromHistory = true) })
                                    .animateItem(),
                            ) {
                                VideoThumbnail(v, Modifier.fillMaxWidth(), shape = RoundedCornerShape(18.dp), progress = progress[v.id] ?: 0f)
                                Row {
                                    Column(Modifier.weight(1f).padding(top = 6.dp)) {
                                        Text(v.title, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium, maxLines = 2, overflow = TextOverflow.Ellipsis)
                                        Text(v.channelName, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    }
                                    Icon(
                                        Icons.Filled.MoreVert, "More actions",
                                        Modifier.padding(top = 4.dp).size(28.dp).clip(CircleShape).clickable { actions.showVideoMenu(v, fromHistory = true) }.padding(4.dp),
                                    )
                                }
                            }
                        }
                    }
                }
                Spacer(Modifier.height(8.dp))
            }
            item(key = "playlists-header") {
                SectionHeader("Playlists", action = "New", onAction = { creating = true })
            }
            item(key = "playlists") {
                LazyRow(state = playlistRow, contentPadding = PaddingValues(horizontal = 12.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    items(playlists, key = { "l" + it.id }) { p -> LocalPlaylistTile(p) { actions.openLocalPlaylist(p.id) } }
                    items(saved, key = { "s" + it.url }) { p -> SavedPlaylistTile(p) { actions.openPlaylist(p.url) } }
                    item(key = "new") { NewPlaylistTile { creating = true } }
                }
                Spacer(Modifier.height(12.dp))
            }
            item(key = "links") {
                val links = listOf<@Composable () -> Unit>(
                    { LibraryLink(R.drawable.woven_history, "History", null) { actions.openHistory() } },
                    { LibraryLink(R.drawable.woven_later, "Watch later", playlists.firstOrNull { it.id == AppDatabase.WATCH_LATER }?.count?.let { Format.videos(LocalResources.current, it.toLong()) }) { actions.openLocalPlaylist(AppDatabase.WATCH_LATER) } },
                    { LibraryLink(R.drawable.woven_liked, "Liked videos", playlists.firstOrNull { it.id == AppDatabase.LIKED }?.count?.let { Format.videos(LocalResources.current, it.toLong()) }) { actions.openLocalPlaylist(AppDatabase.LIKED) } },
                    { LibraryLink(R.drawable.woven_downloads, "Downloads", downloads.size.takeIf { it > 0 }?.let { "$it ${if (it == 1) "file" else "files"}" }) { actions.openDownloads() } },
                    { LibraryLink(R.drawable.woven_subscriptions, "Subscriptions", subs.size.takeIf { it > 0 }?.let { "$it channels" }) { actions.openSubscriptionsManager() } },
                    { LibraryLink(R.drawable.woven_privacy, if (settings.incognito) "Turn off Incognito" else "Turn on Incognito", if (settings.incognito) "On" else null) {
                        c.scope.launch { c.settings.set(com.streamtube.app.data.prefs.K.incognito, !settings.incognito) }
                    } },
                    { LibraryLink(R.drawable.woven_settings, "Settings", null) { actions.openSettings() } },
                )
                androidx.compose.foundation.layout.BoxWithConstraints(Modifier.padding(horizontal = 12.dp)) {
                    // Two side by side on a phone, up to four on a wide screen; one where the letters are large.
                    val each = 168.dp * LocalDensity.current.fontScale.coerceAtLeast(1f)
                    val columns = (maxWidth / each).toInt().coerceIn(1, 4)
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        links.chunked(columns).forEach { row ->
                            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                row.forEach { link -> Box(Modifier.weight(1f)) { link() } }
                                repeat(columns - row.size) { Spacer(Modifier.weight(1f)) }
                            }
                        }
                    }
                }
            }
        }
      }
    }
    if (creating) NameDialog("New playlist", "", "Create", onDismiss = { creating = false }) { name ->
        creating = false
        scope.launch {
            val id = c.library.createPlaylist(name)
            actions.toast("Created \"$name\"", "Open") { actions.openLocalPlaylist(id) }
        }
    }
}

/** The account at the top of the You tab, like YouTube's: avatar, name and handle, or a sign-in prompt. */
@Composable
private fun AccountHeader(account: com.streamtube.app.data.account.AccountInfo?, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (account != null) {
            Avatar(account.avatar, 64.dp)
        } else {
            Box(Modifier.size(64.dp).clip(CircleShape).background(StreamTubeTheme.extra.chip), contentAlignment = Alignment.Center) {
                Icon(Icons.Outlined.AccountCircle, null, Modifier.size(36.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        Spacer(Modifier.width(16.dp))
        Column(Modifier.weight(1f)) {
            Text(account?.name ?: "You're not signed in", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(
                account?.let { listOfNotNull(it.handle, "Manage account").joinToString(" · ") } ?: "Sign in to like, subscribe and comment ›",
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun LocalPlaylistTile(p: PlaylistSummary, onClick: () -> Unit) {
    Column(Modifier.width(176.dp).pressable(onClick = onClick, sink = 0.97f, corner = 16.dp)) {
        PlaylistThumb(p.thumbnail, p.count.toLong(), Modifier.fillMaxWidth())
        Spacer(Modifier.height(6.dp))
        Text(p.name, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Text(if (p.system != 0) "Private • Auto" else "Private", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun SavedPlaylistTile(p: SavedPlaylist, onClick: () -> Unit) {
    Column(Modifier.width(176.dp).pressable(onClick = onClick, sink = 0.97f, corner = 16.dp)) {
        PlaylistThumb(p.thumbnail, p.count, Modifier.fillMaxWidth())
        Spacer(Modifier.height(6.dp))
        Text(p.name, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Text(p.uploader, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
private fun NewPlaylistTile(onClick: () -> Unit) {
    Column(Modifier.width(176.dp).pressable(onClick = onClick, sink = 0.97f, corner = 16.dp)) {
        Box(
            Modifier.fillMaxWidth().aspectRatio(16f / 9f).clip(RoundedCornerShape(16.dp)).background(StreamTubeTheme.extra.chip),
            contentAlignment = Alignment.Center,
        ) { Icon(Icons.Outlined.Add, null, Modifier.size(32.dp)) }
        Spacer(Modifier.height(6.dp))
        Text("New playlist", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
    }
}

@Composable
internal fun LibraryLink(icon: Int, label: String, detail: String?, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().heightIn(min = 66.dp).clip(RoundedCornerShape(16.dp)).background(MaterialTheme.colorScheme.surfaceContainer).clickable(onClick = onClick).padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        com.streamtube.app.ui.components.WovenIcon(icon, 40.dp)
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(label, style = MaterialTheme.typography.titleSmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
            if (detail != null) Text(detail, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
        }
    }
}

