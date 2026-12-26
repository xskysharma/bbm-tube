package com.streamtube.app.ui.screens.subscriptions

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.foundation.combinedClickable
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material.icons.outlined.PersonRemove
import androidx.compose.material.icons.outlined.Person
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material.icons.outlined.GridView
import androidx.compose.material.icons.automirrored.outlined.ViewList
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.FileUpload
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.NewReleases
import androidx.compose.material.icons.outlined.QrCode2
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.SortByAlpha
import androidx.compose.material.icons.outlined.Subscriptions
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.streamtube.app.data.SubOrder
import com.streamtube.app.data.db.Subscription
import com.streamtube.app.data.model.VideoItem
import com.streamtube.app.data.prefs.K
import com.streamtube.app.ui.LocalActions
import com.streamtube.app.ui.LocalBarInset
import com.streamtube.app.ui.LocalContainer
import com.streamtube.app.ui.LocalSettings
import com.streamtube.app.ui.components.faceted
import com.streamtube.app.ui.components.Avatar
import com.streamtube.app.ui.components.BackTopBar
import com.streamtube.app.ui.components.Chip
import com.streamtube.app.ui.components.GlassMenu
import com.streamtube.app.ui.components.StateMessage
import com.streamtube.app.ui.components.pressable
import com.streamtube.app.ui.screens.tv.TvChannel
import com.streamtube.app.ui.screens.tv.TvPills
import com.streamtube.app.ui.theme.StreamTubeTheme
import com.streamtube.app.util.Format
import kotlinx.coroutines.launch

private val SubOrder.icon: ImageVector
    get() = when (this) {
        SubOrder.Name, SubOrder.NameBack -> Icons.Outlined.SortByAlpha
        SubOrder.Latest -> Icons.Outlined.NewReleases
        SubOrder.Added, SubOrder.Oldest -> Icons.Outlined.History
    }

/** Each channel's newest upload in the feed. What is still to come doesn't count. */
internal fun newestUploads(feed: List<VideoItem>): Map<String, Long> {
    val now = System.currentTimeMillis()
    val newest = HashMap<String, Long>()
    for (v in feed) v.uploadedAt?.takeIf { it <= now }?.let { at -> if (at > (newest[v.channelUrl] ?: 0)) newest[v.channelUrl] = at }
    return newest
}

/** Each channel's newest upload, as the video itself. */
internal fun newestVideos(feed: List<VideoItem>): Map<String, VideoItem> {
    val now = System.currentTimeMillis()
    return feed.filter { (it.uploadedAt ?: Long.MAX_VALUE) <= now }.groupBy { it.channelUrl }.mapValues { (_, v) -> v.maxBy { it.uploadedAt ?: 0 } }
}

/**
 * The channel's picture. An imported list has none, so it is looked up the first time the channel is on
 * the screen, and kept with the subscription.
 */
@Composable
internal fun pictureOf(s: Subscription): String? {
    val c = LocalContainer.current
    val saved = s.avatar?.takeIf { it.startsWith("https://") }
    val cached = remember(s.channelUrl, saved) { saved ?: c.youtube.knownAvatar(s.channelUrl) }
    val found by androidx.compose.runtime.produceState(cached, s.channelUrl, saved) {
        if (!cached.isNullOrBlank()) { value = cached; return@produceState }
        value = c.youtube.channelAvatar(s.channelUrl)?.takeIf { it.isNotBlank() }?.also { c.db.subscriptions().setAvatar(s.channelUrl, it) }
    }
    return found
}

internal fun isFresh(at: Long?) = at != null && System.currentTimeMillis() - at < 86_400_000L

/** The orders to choose from, in a menu under whatever opens it. */
@Composable
internal fun OrderMenu(open: Boolean, onClose: () -> Unit) {
    val c = LocalContainer.current
    val chosen = SubOrder.of(LocalSettings.current.subOrder)
    GlassMenu(open, onClose) {
        SubOrder.entries.forEach { o ->
            DropdownMenuItem(
                text = {
                    Column(Modifier.padding(vertical = 4.dp)) {
                        Text(o.label, fontWeight = if (o == chosen) FontWeight.Bold else FontWeight.Medium)
                        Text(o.detail, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                },
                onClick = { onClose(); c.scope.launch { c.settings.set(K.subOrder, o.key) } },
                leadingIcon = { Icon(o.icon, null, tint = if (o == chosen) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant) },
                trailingIcon = { if (o == chosen) Icon(Icons.Outlined.Check, "Chosen", tint = MaterialTheme.colorScheme.primary) },
            )
        }
    }
}

/** Says how the channels are sorted, and opens the other orders. */
@Composable
internal fun OrderPill(modifier: Modifier = Modifier) {
    var open by remember { mutableStateOf(false) }
    val order = SubOrder.of(LocalSettings.current.subOrder)
    Box(modifier) {
        Row(
            Modifier.clip(androidx.compose.foundation.shape.CircleShape).background(StreamTubeTheme.extra.chip).faceted(androidx.compose.foundation.shape.CircleShape).pressable(onClick = { open = true }, sink = 0.94f, corner = 19.dp)
                .semantics { contentDescription = "Sort: ${order.label}" }.heightIn(min = 38.dp).padding(start = 14.dp, end = 11.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(order.icon, null, Modifier.size(18.dp), tint = MaterialTheme.colorScheme.primary)
            Text(order.label, style = MaterialTheme.typography.labelLarge, maxLines = 1, modifier = Modifier.padding(start = 7.dp, end = 2.dp).clearAndSetSemantics {})
            Icon(Icons.Filled.KeyboardArrowDown, null, Modifier.size(18.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        OrderMenu(open) { open = false }
    }
}

/** A channel's picture; one with a video from the last day has a ring in the accent's colours. */
@Composable
internal fun RingedAvatar(url: String?, size: Dp, fresh: Boolean, name: String) {
    val ring = if (fresh) Brush.linearGradient(StreamTubeTheme.extra.glow) else SolidColor(MaterialTheme.colorScheme.onSurface.copy(alpha = 0.12f))
    Box(Modifier.size(size).border(if (fresh) 2.5.dp else 1.dp, ring, CircleShape).padding(if (fresh) 5.dp else 3.dp)) {
        Avatar(url, size - if (fresh) 10.dp else 6.dp, name = name)
    }
}

private sealed interface Entry {
    data class Letter(val letter: String) : Entry
    data class Channel(val channel: Subscription) : Entry
}

/** Every subscribed channel: searched, sorted, and by name under its letter with the alphabet at the side. */
@Composable
fun ChannelsScreen() {
    val c = LocalContainer.current
    val actions = LocalActions.current
    val order = SubOrder.of(LocalSettings.current.subOrder)
    val television = com.streamtube.app.ui.LocalTelevision.current
    val subs by c.library.subscriptions.collectAsState(null)
    val feed by c.feed.feed.collectAsState(emptyList())
    var query by rememberSaveable { mutableStateOf("") }
    val scope = rememberCoroutineScope()
    val grid = rememberLazyGridState()

    val newest = remember(feed) { newestUploads(feed) }
    val latest = remember(feed) { newestVideos(feed) }
    val tiles = LocalSettings.current.subTiles && !television
    var onlyNew by rememberSaveable { mutableStateOf(false) }
    val fresh = remember(subs, newest) { subs.orEmpty().count { isFresh(newest[it.channelUrl]) } }
    val shown = remember(subs, query, order, newest, onlyNew) {
        order.sort(subs.orEmpty().filter { (query.isBlank() || it.name.contains(query.trim(), ignoreCase = true)) && (!onlyNew || isFresh(newest[it.channelUrl])) }, newest)
    }
    val lettered = order.byName && query.isBlank() && !onlyNew && !tiles && shown.size >= 8
    val entries = remember(shown, lettered) {
        if (!lettered) shown.map { Entry.Channel(it) }
        else shown.groupBy { SubOrder.letter(it.name) }.flatMap { (letter, list) -> listOf(Entry.Letter(letter)) + list.map { Entry.Channel(it) } }
    }
    val letters = remember(entries) { entries.withIndex().mapNotNull { (i, e) -> (e as? Entry.Letter)?.let { it.letter to i } } }

    fun choose(o: SubOrder) {
        c.scope.launch { c.settings.set(K.subOrder, o.key) }
        scope.launch { grid.scrollToItem(0) }
    }

    Column(Modifier.fillMaxSize()) {
        BackTopBar(if (television) "Your channels" else "Subscriptions", subs?.let { "${it.size} channel${if (it.size == 1) "" else "s"}" + if (fresh > 0) ", $fresh with a new video" else "" }) {
            if (!television) IconButton(onClick = { c.scope.launch { c.settings.set(K.subTiles, !tiles) } }) {
                Icon(if (tiles) Icons.AutoMirrored.Outlined.ViewList else Icons.Outlined.GridView, if (tiles) "Show as a list" else "Show as large pictures")
            }
            IconButton(onClick = { actions.moveChannels() }) { Icon(Icons.Outlined.QrCode2, "Move channels by QR code") }
            IconButton(onClick = { actions.openSettings("backup") }) { Icon(Icons.Outlined.FileUpload, "Import or export") }
        }
        if (subs?.isEmpty() == true) {
            StateMessage(
                Icons.Outlined.Subscriptions, "No subscriptions",
                "Import them from YouTube (Google Takeout), NewPipe, FreeTube or an OPML file.",
                actionLabel = "Move from another device", onAction = { actions.moveChannels() }, secondLabel = "Import a file", onSecond = { actions.openSettings("backup") }, woven = com.streamtube.app.R.drawable.woven_subscriptions,
            )
            return
        }
        if (television) TvPills(SubOrder.entries.map { it.label }, order.ordinal) { choose(SubOrder.entries[it]) }
        else {
            SearchField(query, { query = it }, Modifier.padding(horizontal = com.streamtube.app.ui.sideRoom()).padding(horizontal = 16.dp, vertical = 6.dp))
            LazyRow(
                Modifier.padding(top = 4.dp, bottom = 8.dp), contentPadding = PaddingValues(horizontal = 16.dp + com.streamtube.app.ui.sideRoom()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                item { OrderPill() }
                item { Chip("All", !onlyNew) { onlyNew = false } }
                if (fresh > 0 || onlyNew) item { Chip("New today  $fresh", onlyNew, Icons.Outlined.NewReleases) { onlyNew = !onlyNew; scope.launch { grid.scrollToItem(0) } } }
            }
        }
        val sorted = "$order $query $onlyNew $tiles"
        var onTop by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf(sorted) }
        androidx.compose.runtime.LaunchedEffect(sorted) { if (onTop != sorted) { onTop = sorted; grid.scrollToItem(0) } }
        if (subs != null && shown.isEmpty()) {
            if (onlyNew && query.isBlank()) { StateMessage(Icons.Outlined.Subscriptions, "Nothing new today", "Channels with a video from the last day show up here.", actionLabel = "Show all", onAction = { onlyNew = false }); return }
            StateMessage(Icons.Outlined.Search, "No channel by that name", "Check the spelling, or look for it on YouTube.", actionLabel = "Search YouTube", onAction = { actions.openSearch(query.trim()) })
            return
        }
        Box(Modifier.weight(1f).fillMaxWidth()) {
            val room = if (television) 0.dp else com.streamtube.app.ui.sideRoom()
            LazyVerticalGrid(
                if (television) GridCells.Adaptive(96.dp) else if (tiles) GridCells.Adaptive(104.dp) else GridCells.Adaptive(330.dp), Modifier.fillMaxSize(), state = grid,
                horizontalArrangement = Arrangement.spacedBy(if (television) 0.dp else 8.dp), verticalArrangement = Arrangement.spacedBy(if (television) 0.dp else 8.dp),
                contentPadding = PaddingValues(start = room + if (television) 8.dp else 14.dp, end = room + if (television) 8.dp else if (lettered) 42.dp else 14.dp, top = if (television) 0.dp else 4.dp, bottom = 16.dp + LocalBarInset.current),
            ) {
                items(
                    entries, key = { if (it is Entry.Channel) it.channel.channelUrl else "letter ${(it as Entry.Letter).letter}" },
                    span = { GridItemSpan(if (it is Entry.Letter) maxLineSpan else 1) }, contentType = { it is Entry.Letter },
                ) { e ->
                    when (e) {
                        is Entry.Letter -> LetterHeading(e.letter)
                        is Entry.Channel -> if (television) Box(contentAlignment = Alignment.Center) {
                            TvChannel(e.channel.name, pictureOf(e.channel)) { actions.openChannel(e.channel.channelUrl, e.channel.name) }
                        } else {
                            val leave = {
                                scope.launch { c.library.unsubscribe(e.channel.channelUrl) }
                                actions.toast("Unsubscribed from ${e.channel.name}", "Undo") { c.scope.launch { c.db.subscriptions().upsert(e.channel) } }
                            }
                            val at = newest[e.channel.channelUrl]; val video = latest[e.channel.channelUrl]
                            if (tiles) ChannelTile(e.channel, at, video, Modifier.animateItem(), leave) else ChannelRow(e.channel, at, video, Modifier, leave)
                        }
                    }
                }
            }
            if (lettered && !television && letters.size > 1) {
                val here by remember(letters) { derivedStateOf { 
                    // The letter most of the page is about: the one a fifth of the way down, not the last row of the one before.
                    val info = grid.layoutInfo
                    val line = info.viewportStartOffset + (info.viewportEndOffset - info.viewportStartOffset) / 5
                    val at = info.visibleItemsInfo.lastOrNull { it.offset.y <= line }?.index ?: grid.firstVisibleItemIndex
                    letters.lastOrNull { it.second <= at }?.first
                } }
                LetterRail(letters.map { it.first }, here, Modifier.align(Alignment.CenterEnd).padding(end = room, bottom = LocalBarInset.current)) { letter ->
                    letters.firstOrNull { it.first == letter }?.let { scope.launch { grid.scrollToItem(it.second) } }
                }
            }
        }
    }
}

@Composable
private fun SearchField(query: String, onQuery: (String) -> Unit, modifier: Modifier) = Row(
    modifier.fillMaxWidth().height(44.dp).background(StreamTubeTheme.extra.chip, RoundedCornerShape(14.dp))
        .padding(start = 16.dp, end = 4.dp),
    verticalAlignment = Alignment.CenterVertically,
) {
    Icon(Icons.Outlined.Search, null, Modifier.size(20.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
    Box(Modifier.weight(1f).padding(horizontal = 12.dp), contentAlignment = Alignment.CenterStart) {
        if (query.isEmpty()) Text("Search your channels", color = MaterialTheme.colorScheme.onSurfaceVariant)
        BasicTextField(
            query, onQuery, singleLine = true, textStyle = MaterialTheme.typography.bodyLarge.copy(color = MaterialTheme.colorScheme.onSurface),
            cursorBrush = SolidColor(MaterialTheme.colorScheme.primary), modifier = Modifier.fillMaxWidth(),
        )
    }
    if (query.isNotEmpty()) IconButton(onClick = { onQuery("") }) { Icon(Icons.Filled.Close, "Clear", Modifier.size(20.dp)) }
}

@Composable
private fun LetterHeading(letter: String) = Row(Modifier.fillMaxWidth().padding(start = 6.dp, end = 6.dp, top = 8.dp, bottom = 0.dp), verticalAlignment = Alignment.CenterVertically) {
    Text(letter, style = TextStyle(brush = Brush.linearGradient(StreamTubeTheme.extra.glow), fontSize = 15.sp, fontWeight = FontWeight.Bold))
    Spacer(Modifier.width(12.dp))
    Box(Modifier.weight(1f).height(1.dp).background(MaterialTheme.colorScheme.onSurface.copy(alpha = 0.10f)))
}

/** What can be done with a channel, behind one small button, so that its name has the room. */
@Composable
private fun ChannelMenu(s: Subscription, video: VideoItem?, open: Boolean, onClose: () -> Unit, onUnsubscribe: () -> Unit) {
    val actions = LocalActions.current
    GlassMenu(open, onClose) {
        if (video != null) DropdownMenuItem({ Text("Play the newest video") }, { onClose(); actions.playVideo(video) }, leadingIcon = { Icon(Icons.Outlined.PlayArrow, null) })
        DropdownMenuItem({ Text("Open channel") }, { onClose(); actions.openChannel(s.channelUrl, s.name) }, leadingIcon = { Icon(Icons.Outlined.Person, null) })
        DropdownMenuItem({ Text("Share channel") }, { onClose(); actions.share(s.name, s.channelUrl) }, leadingIcon = { Icon(Icons.Outlined.Share, null) })
        DropdownMenuItem({ Text("Unsubscribe") }, { onClose(); onUnsubscribe() }, leadingIcon = { Icon(Icons.Outlined.PersonRemove, null) })
    }
}

@Composable
private fun cardColour(fresh: Boolean) =
    if (fresh) Brush.horizontalGradient(StreamTubeTheme.extra.glow.map { it.copy(alpha = 0.13f) }) else SolidColor(Color.Transparent)

@Composable
private fun ChannelRow(s: Subscription, newest: Long?, video: VideoItem?, modifier: Modifier, onUnsubscribe: () -> Unit) {
    val actions = LocalActions.current
    val fresh = isFresh(newest)
    var menu by remember { mutableStateOf(false) }
    Row(
        modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp))
            .background(MaterialTheme.colorScheme.surfaceContainerLow).background(cardColour(fresh))
            .border(1.dp, if (fresh) MaterialTheme.colorScheme.primary.copy(alpha = 0.30f) else MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.44f), RoundedCornerShape(16.dp))
            .pressable(onClick = { actions.openChannel(s.channelUrl, s.name) }, sink = 0.98f, corner = 16.dp).padding(start = 8.dp, top = 8.dp, bottom = 8.dp, end = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        RingedAvatar(pictureOf(s), 52.dp, fresh, s.name)
        Column(Modifier.weight(1f).padding(start = 13.dp, end = 4.dp), verticalArrangement = Arrangement.spacedBy(1.dp)) {
            Text(s.name, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold, maxLines = 2, overflow = TextOverflow.Ellipsis)
            if (video != null) Text(video.title, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Format.uploadTime(LocalResources.current, newest, null)?.let { ago ->
                Text(
                    ago, style = MaterialTheme.typography.labelMedium, fontWeight = if (fresh) FontWeight.Bold else FontWeight.Medium,
                    color = if (fresh) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1,
                )
            }
        }
        Box {
            IconButton(onClick = { menu = true }) { Icon(Icons.Filled.MoreVert, "More about ${s.name}", tint = MaterialTheme.colorScheme.onSurfaceVariant) }
            ChannelMenu(s, video, menu, { menu = false }, onUnsubscribe)
        }
    }
}

/** A channel as a large picture; holding it opens its menu. */
@Composable
private fun ChannelTile(s: Subscription, newest: Long?, video: VideoItem?, modifier: Modifier, onUnsubscribe: () -> Unit) {
    val actions = LocalActions.current
    val haptics = LocalHapticFeedback.current
    val fresh = isFresh(newest)
    var menu by remember { mutableStateOf(false) }
    Box(modifier) {
        Column(
            Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(cardColour(fresh))
                .combinedClickable(onLongClickLabel = "More", onLongClick = { haptics.performHapticFeedback(HapticFeedbackType.LongPress); menu = true }) { actions.openChannel(s.channelUrl, s.name) }
                .padding(horizontal = 8.dp, vertical = 14.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            RingedAvatar(pictureOf(s), 72.dp, fresh, s.name)
            Text(
                s.name, Modifier.padding(top = 9.dp), style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold, maxLines = 2,
                overflow = TextOverflow.Ellipsis, textAlign = androidx.compose.ui.text.style.TextAlign.Center,
            )
            Text(
                Format.uploadTime(LocalResources.current, newest, null) ?: "", style = MaterialTheme.typography.labelSmall, maxLines = 1, overflow = TextOverflow.Ellipsis,
                color = if (fresh) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        ChannelMenu(s, video, menu, { menu = false }, onUnsubscribe)
    }
}

/** The alphabet at the side: a finger on it, or moving along it, brings the list to that letter. */
@Composable
private fun LetterRail(letters: List<String>, here: String?, modifier: Modifier, onLetter: (String) -> Unit) {
    var held by remember { mutableStateOf<String?>(null) }
    val haptics = LocalHapticFeedback.current
    val glow = StreamTubeTheme.extra.glow
    Box(modifier.fillMaxHeight(), contentAlignment = Alignment.CenterEnd) {
        AnimatedVisibility(held != null, Modifier.align(Alignment.Center).padding(end = 96.dp), enter = fadeIn(), exit = fadeOut()) {
            Box(Modifier.size(72.dp).clip(RoundedCornerShape(24.dp)).background(Brush.linearGradient(glow)), contentAlignment = Alignment.Center) {
                Text(held ?: "", color = MaterialTheme.colorScheme.onPrimary, fontSize = 34.sp, fontWeight = FontWeight.ExtraBold)
            }
        }
        Column(
            Modifier.width(36.dp).heightIn(max = 23.dp * letters.size).clip(RoundedCornerShape(18.dp)).background(MaterialTheme.colorScheme.surfaceContainerHigh).semantics { contentDescription = "Letters" }.pointerInput(letters) {
                awaitEachGesture {
                    fun at(y: Float) = letters[(y / size.height * letters.size).toInt().coerceIn(0, letters.lastIndex)]
                    fun go(letter: String) { if (letter != held) { held = letter; haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove); onLetter(letter) } }
                    val down = awaitFirstDown(); down.consume(); go(at(down.position.y))
                    while (true) {
                        val change = awaitPointerEvent().changes.firstOrNull { it.id == down.id } ?: break
                        if (!change.pressed) break
                        change.consume(); go(at(change.position.y))
                    }
                    held = null
                }
            },
        ) {
            letters.forEach { l ->
                val on = l == (held ?: here)
                Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                    Box(Modifier.size(19.dp).clip(CircleShape).then(if (on) Modifier.background(Brush.linearGradient(glow)) else Modifier), contentAlignment = Alignment.Center) {
                        Text(
                            l, color = if (on) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 11.sp, lineHeight = 13.sp,
                            fontWeight = FontWeight.Bold, maxLines = 1, modifier = Modifier.clearAndSetSemantics {},
                        )
                    }
                }
            }
        }
    }
}
