package com.streamtube.app.ui.screens.downloads

import androidx.compose.foundation.focusGroup
import androidx.compose.ui.focus.focusRestorer
import com.streamtube.app.ui.showChooser
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.contentDescription
import android.content.ActivityNotFoundException
import android.content.Intent
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import com.streamtube.app.ui.components.faceted
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyGridScope
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.OpenInNew
import androidx.compose.material.icons.automirrored.rounded.Sort
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material.icons.outlined.FolderOpen
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material.icons.rounded.AddLink
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DoneAll
import androidx.compose.material.icons.rounded.Headphones
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.lifecycle.findViewTreeLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.semantics.selected
import com.streamtube.app.ui.components.pressable
import androidx.compose.foundation.layout.widthIn
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.streamtube.app.data.db.DownloadEntity
import com.streamtube.app.data.model.VideoItem
import com.streamtube.app.download.Folders
import com.streamtube.app.download.Pace
import com.streamtube.app.ui.LocalActions
import com.streamtube.app.ui.LocalBarInset
import com.streamtube.app.ui.LocalContainer
import com.streamtube.app.ui.LocalSettings
import com.streamtube.app.ui.components.BackTopBar
import com.streamtube.app.ui.components.Chip
import com.streamtube.app.ui.components.DownloadDialog
import com.streamtube.app.ui.components.GlassDialog
import com.streamtube.app.ui.components.PanelButton
import com.streamtube.app.ui.components.GlassMenu
import com.streamtube.app.ui.components.Poster
import com.streamtube.app.ui.components.StateMessage
import com.streamtube.app.ui.components.rememberFolderPicker
import com.streamtube.app.ui.sideRoom
import com.streamtube.app.ui.theme.StreamTubeTheme
import com.streamtube.app.util.Format
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private val CardShape = RoundedCornerShape(22.dp)

/**
 * The download manager: room on the device, downloads under way with their speed, then what is
 * already here. The grid gives a phone one column and a wide screen as many as fit.
 */
@Composable
fun DownloadsScreen() {
    val c = LocalContainer.current
    val actions = LocalActions.current
    val context = LocalContext.current
    val list by c.downloads.downloads.collectAsState(null)
    val pace by c.downloads.pace.collectAsState()
    // One foreground-only sampler feeds both ETA expiry and the one-minute graph.
    val owner = androidx.compose.ui.platform.LocalView.current.findViewTreeLifecycleOwner()
    val speeds = remember { androidx.compose.runtime.mutableStateListOf<Long>() }
    val latestPace by androidx.compose.runtime.rememberUpdatedState(pace)
    val meterNow by produceState(System.nanoTime() / 1_000_000L, pace.isNotEmpty(), owner) {
        if (pace.isEmpty()) { speeds.clear(); return@produceState }
        owner?.lifecycle?.repeatOnLifecycle(androidx.lifecycle.Lifecycle.State.STARTED) {
            speeds.clear()
            while (true) {
                val now = System.nanoTime() / 1_000_000L
                value = now
                speeds += latestPace.values.sumOf { if (now - it.sampledAt < 5000L) it.bytesPerSec else 0L }
                if (speeds.size > 60) speeds.removeAt(0)
                kotlinx.coroutines.delay(1000)
            }
        }
    }
    var filter by rememberSaveable { mutableStateOf(DownloadFilter.All) }
    var sort by rememberSaveable { mutableStateOf(DownloadSort.Newest) }
    var searching by rememberSaveable { mutableStateOf(false) }
    var query by rememberSaveable { mutableStateOf("") }
    var picked by remember { mutableStateOf(emptySet<Long>()) }
    var deleting by remember { mutableStateOf<List<DownloadEntity>>(emptyList()) }
    var addLink by rememberSaveable { mutableStateOf(false) }
    var plan by remember { mutableStateOf<VideoItem?>(null) }
    val all = list
    val groups = remember(all, filter, sort, query) { groupDownloads(all.orEmpty(), filter, sort, query) }
    val chosen = remember(all, picked) { all.orEmpty().filter { it.id in picked } }
    val selecting = chosen.isNotEmpty()

    // The work outlives the page: leaving it must not stop a delete halfway.
    fun work(block: suspend () -> Unit) { c.scope.launch { block() } }
    fun toggle(d: DownloadEntity) { picked = if (d.id in picked) picked - d.id else picked + d.id }

    fun openExternally(d: DownloadEntity) {
        val uri = c.downloads.uriFor(d) ?: return
        val intent = Intent(Intent.ACTION_VIEW).setDataAndType(uri, d.mimeType ?: if (d.audioOnly) "audio/*" else "video/*")
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
        try { context.showChooser(Intent.createChooser(intent, "Open with")) }
        catch (_: ActivityNotFoundException) { actions.toast("No app can open this file") }
    }

    fun share(files: List<DownloadEntity>) {
        val uris = files.mapNotNull { c.downloads.uriFor(it) }
        if (uris.isEmpty()) return
        val type = if (files.all { it.audioOnly }) "audio/*" else if (files.none { it.audioOnly }) "video/*" else "*/*"
        val intent = if (uris.size == 1) Intent(Intent.ACTION_SEND).putExtra(Intent.EXTRA_STREAM, uris[0])
        else Intent(Intent.ACTION_SEND_MULTIPLE).putParcelableArrayListExtra(Intent.EXTRA_STREAM, ArrayList<Uri>(uris))
        intent.setType(files.singleOrNull()?.mimeType ?: type).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        // Every file has to be named here, or the other app may not read it.
        intent.clipData = android.content.ClipData.newUri(context.contentResolver, "Downloads", uris[0]).apply { uris.drop(1).forEach { addItem(android.content.ClipData.Item(it)) } }
        context.showChooser(Intent.createChooser(intent, if (files.size == 1) files[0].title else "Share ${files.size} files"))
    }

    fun play(d: DownloadEntity) {
        val uri = c.downloads.uriFor(d) ?: return
        actions.playOffline(VideoItem(id = d.videoId, title = d.title, channelName = d.channelName, thumbnail = d.thumbnail, durationSec = d.durationSec), uri)
    }

    BackHandler(selecting || searching) { if (selecting) picked = emptySet() else { searching = false; query = "" } }

    Column(Modifier.fillMaxSize()) {
        AnimatedContent(
            if (selecting) 1 else if (searching) 2 else 0, transitionSpec = { fadeIn(tween(160)) togetherWith fadeOut(tween(90)) }, label = "downloadsBar",
        ) { bar ->
            when (bar) {
                1 -> PlainBar(Icons.Rounded.Close, "Stop selecting", { picked = emptySet() }) {
                    Text("${chosen.size} selected", style = MaterialTheme.typography.titleLarge, maxLines = 1, modifier = Modifier.weight(1f).padding(start = 4.dp))
                    IconButton(onClick = { picked = groups.done.map { it.id }.toSet() }) { Icon(Icons.Rounded.DoneAll, "Select all") }
                    IconButton(onClick = { share(chosen) }) { Icon(Icons.Outlined.Share, "Share") }
                    IconButton(onClick = { deleting = chosen }) { Icon(Icons.Outlined.Delete, "Delete") }
                }
                2 -> PlainBar(Icons.Rounded.Close, "Close search", { searching = false; query = "" }) {
                    val focus = remember { FocusRequester() }
                    LaunchedEffect(Unit) { runCatching { focus.requestFocus() } }
                    Box(Modifier.weight(1f).padding(end = 12.dp).height(44.dp).clip(CircleShape).background(StreamTubeTheme.extra.chip).padding(horizontal = 18.dp), contentAlignment = Alignment.CenterStart) {
                        if (query.isEmpty()) Text("Search downloads", color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodyLarge)
                        BasicTextField(
                            query, { query = it }, singleLine = true, textStyle = MaterialTheme.typography.bodyLarge.copy(color = MaterialTheme.colorScheme.onSurface),
                            cursorBrush = SolidColor(MaterialTheme.colorScheme.primary), modifier = Modifier.fillMaxWidth().focusRequester(focus),
                        )
                    }
                }
                else -> BackTopBar("Downloads") {
                    if (!all.isNullOrEmpty()) IconButton(onClick = { searching = true }) { Icon(Icons.Rounded.Search, "Search downloads") }
                    IconButton(onClick = { addLink = true }) { Icon(Icons.Rounded.AddLink, "Download from a link") }
                }
            }
        }
        if (all == null) return@Column
        val side = 16.dp + sideRoom(1320.dp)
        val television = com.streamtube.app.ui.LocalTelevision.current
        @Composable fun Empty() {
            Box(Modifier.fillMaxWidth().padding(top = if (com.streamtube.app.ui.LocalTelevision.current) 0.dp else 36.dp), contentAlignment = Alignment.Center) {
                if (all.isEmpty()) StateMessage(Icons.Outlined.Download, "Nothing downloaded yet", "Tap the arrow on any video, or paste a link from another site with the button at the top.", woven = com.streamtube.app.R.drawable.woven_downloads)
                else StateMessage(Icons.Rounded.Search, "No downloads match", "Try other words, or choose All.")
            }
        }
        LazyVerticalGrid(
            GridCells.Adaptive(320.dp), Modifier.fillMaxSize().then(if (com.streamtube.app.ui.LocalTelevision.current) Modifier.focusRestorer().focusGroup() else Modifier),
            contentPadding = PaddingValues(start = side, end = side, top = 8.dp, bottom = 24.dp + LocalBarInset.current),
            horizontalArrangement = Arrangement.spacedBy(14.dp), verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            // On a TV, what lies below the last button is out of the remote's reach.
            val tv = television
            if (tv && groups.isEmpty) wide("empty") { Empty() }
            // On a TV the remote would land on its foot and push an empty page half out of sight.
            if (!television || all.isNotEmpty()) wide("storage") { StorageCard(all, speeds) }
            if (all.isNotEmpty()) wide("filters") {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    val counts = remember(all) { listOf(all.size, all.count { !it.audioOnly }, all.count { it.audioOnly }) }
                    if (television) Row(Modifier.weight(1f).horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        DownloadFilter.entries.forEach { f -> Chip(f.label, filter == f) { filter = f } }
                    } else Row(Modifier.weight(1f)) { FilterStrip(filter, counts) { filter = it } }
                    SortButton(sort) { sort = it }
                }
            }
            if (groups.active.isNotEmpty()) {
                wide("active-header") {
                    val running = groups.active.any { it.status != DownloadEntity.PAUSED && it.status != DownloadEntity.MERGING }
                    val total = groups.active.filter { it.status == DownloadEntity.RUNNING }.sumOf { pace[it.id]?.takeIf { meterNow - it.sampledAt < 5000L }?.bytesPerSec ?: 0L }
                    Header("In progress", listOfNotNull("${groups.active.size}", if (total > 0) "${Format.bytes(total)}/s" else null).joinToString(" • ")) {
                        // The waiting ones first: pausing a running one would start them.
                        if (running) SmallAction(Icons.Rounded.Pause, "Pause all") { work { groups.active.sortedBy { if (it.status == DownloadEntity.WAITING) 0 else 1 }.forEach { c.downloads.pause(it) } } }
                        else SmallAction(Icons.Rounded.PlayArrow, "Resume all") { work { c.downloads.resumeAll(groups.active) } }
                    }
                }
                items(groups.active, key = { it.id }) { d ->
                    ActiveCard(
                        d, pace[d.id]?.let { if (meterNow - it.sampledAt >= 5000L) it.copy(bytesPerSec = 0, secondsLeft = -1) else it }, Modifier.animateItem(),
                        onPause = { work { if (d.status == DownloadEntity.PAUSED) c.downloads.resume(d) else c.downloads.pause(d) } }, onCancel = { deleting = listOf(d) },
                    )
                }
            }
            if (groups.failed.isNotEmpty()) {
                wide("failed-header") {
                    Header("Couldn't finish", "${groups.failed.size}") {
                        SmallAction(Icons.Rounded.Refresh, "Retry all") { work { groups.failed.forEach { c.downloads.retry(it) } } }
                        SmallAction(Icons.Outlined.Delete, "Clear") { work { groups.failed.forEach { c.downloads.delete(it) } } }
                    }
                }
                items(groups.failed, key = { it.id }) { d ->
                    FailedCard(d, Modifier.animateItem(), onRetry = { work { c.downloads.retry(d) } }, onDelete = { work { c.downloads.delete(d) } })
                }
            }
            if (groups.done.isNotEmpty()) {
                wide("done-header") { Header("On this device", "${groups.done.size}") {} }
                items(groups.done, key = { it.id }) { d ->
                    DoneCard(
                        d, Modifier.animateItem(), selecting = selecting, picked = d.id in picked,
                        onOpen = { if (selecting) toggle(d) else play(d) }, onPick = { toggle(d) },
                        onOpenExternally = { openExternally(d) }, onShare = { share(listOf(d)) }, onDelete = { deleting = listOf(d) },
                    )
                }
            }
            if (!tv && groups.isEmpty) wide("empty") { Empty() }
        }
    }

    if (deleting.isNotEmpty()) {
        val done = deleting.all { it.status == DownloadEntity.DONE }
        GlassDialog(
            onDismissRequest = { deleting = emptyList() },
            title = { Text(if (!done) "Cancel download?" else if (deleting.size == 1) "Delete download?" else "Delete ${deleting.size} downloads?") },
            text = { Text(if (deleting.size == 1) "\"${deleting[0].title}\" will be removed from this device." else "${Format.bytes(deleting.sumOf { it.totalBytes })} will be freed on this device.") },
            confirmButton = {
                PanelButton(main = true, danger = true, onClick = {
                    val gone = deleting
                    deleting = emptyList(); picked = emptySet()
                    work { gone.forEach { c.downloads.delete(it) } }
                }) { Text(if (done) "Delete" else "Cancel download") }
            },
            dismissButton = { PanelButton(onClick = { deleting = emptyList() }) { Text("Keep") } },
        )
    }
    if (addLink) LinkDialog(onDismiss = { addLink = false }) { link ->
        addLink = false
        c.scope.launch {
            val youTube = runCatching { c.youtube.resolveLink(link) }.getOrNull()
            withContext(Dispatchers.Main) {
                when (youTube) {
                    is com.streamtube.app.data.ResolvedLink.Video -> plan = VideoItem(youTube.id, "YouTube video")
                    null -> plan = VideoItem(id = link, title = link, thumbnail = "")
                    // A playlist or channel page has its own way to choose videos.
                    else -> actions.handleLink(link)
                }
            }
        }
    }
    plan?.let { DownloadDialog(it) { plan = null } }
}

private fun LazyGridScope.wide(key: String, content: @Composable () -> Unit) = item(key = key, span = { GridItemSpan(maxLineSpan) }) { content() }

@Composable
private fun PlainBar(icon: ImageVector, desc: String, onClick: () -> Unit, content: @Composable RowScope.() -> Unit) = Row(
    Modifier.fillMaxWidth().statusBarsPadding().height(56.dp).padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically,
) {
    IconButton(onClick = onClick) { Icon(icon, desc) }
    content()
}

/** What the downloads take, what is still free, and where they go. */
@Composable
private fun StorageCard(all: List<DownloadEntity>, speeds: List<Long>) {
    val context = LocalContext.current
    val s = LocalSettings.current
    val pickFolder = rememberFolderPicker()
    val (count, video, audio) = remember(all) {
        val done = all.filter { it.status == DownloadEntity.DONE }
        Triple(done.size, done.sumOf { if (!it.audioOnly) it.totalBytes.coerceAtLeast(0L) else 0L },
            done.sumOf { if (it.audioOnly) it.totalBytes.coerceAtLeast(0L) else 0L })
    }
    val free by produceState<Long?>(null, s.dlFolder, count) {
        value = withContext(Dispatchers.IO) { runCatching { Folders.freeSpace(context, s.dlFolder) }.getOrNull() }
    }
    val accent = MaterialTheme.colorScheme.primary
    val glow = StreamTubeTheme.extra.glow
    val second = glow[1]
    Column(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(28.dp))
            .background(MaterialTheme.colorScheme.surfaceContainer)
            .background(Brush.linearGradient(listOf(glow[0].copy(alpha = 0.16f), Color.Transparent, glow[1].copy(alpha = 0.08f))))
            .faceted(RoundedCornerShape(28.dp))
            .padding(20.dp),
    ) {
        val whole = (video + audio + (free ?: 0L)).coerceAtLeast(1L).toFloat()
        val a by animateFloatAsState(video / whole, spring(stiffness = 120f), label = "videos")
        val b by animateFloatAsState(audio / whole, spring(stiffness = 120f), label = "audio")
        val track = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.11f)
        val speed = speeds.lastOrNull() ?: 0L
        Row(verticalAlignment = Alignment.Bottom) {
            Column(Modifier.weight(1f)) {
                Text(Format.bytes(video + audio), fontSize = 32.sp, lineHeight = 36.sp, fontWeight = FontWeight.Bold, letterSpacing = (-1).sp, maxLines = 1)
                Text(if (count == 1) "in 1 download" else "in $count downloads", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            free?.takeIf { it > 0 }?.let {
                Column(horizontalAlignment = Alignment.End) {
                    Text(Format.bytes(it), style = MaterialTheme.typography.titleMedium.copy(fontFeatureSettings = "tnum"), fontWeight = FontWeight.Bold, maxLines = 1)
                    Text("free", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
        // The device's room as one strip: videos, audio, and what is left.
        Canvas(Modifier.padding(top = 16.dp).fillMaxWidth().height(12.dp).clip(CircleShape)) {
            drawRect(track)
            val gap = 2.dp.toPx()
            val least = 6.dp.toPx()
            val v = if (video > 0) (size.width * a).coerceAtLeast(least) else 0f
            val s2 = if (audio > 0) (size.width * b).coerceAtLeast(least) else 0f
            if (v > 0f) drawRect(Brush.horizontalGradient(listOf(accent, accent.copy(alpha = 0.82f)), 0f, v), size = Size(v, size.height))
            if (s2 > 0f) drawRect(second, Offset(if (v > 0f) v + gap else 0f, 0f), Size(s2, size.height))
        }
        Row(Modifier.padding(top = 12.dp), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            Legend(accent, "Videos", Format.bytes(video))
            Legend(second, "Audio", Format.bytes(audio))
        }
        AnimatedVisibility(speeds.any { it > 0 }) {
            Row(Modifier.padding(top = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(Format.bytes(speed) + "/s", Modifier.width(92.dp), style = MaterialTheme.typography.titleMedium.copy(fontFeatureSettings = "tnum"), fontWeight = FontWeight.Bold, maxLines = 1)
                SpeedGraph(speeds, glow, Modifier.weight(1f).height(34.dp))
            }
        }
        val place by produceState("Checking folder\u2026", s.dlFolder, s.dlPublicFolder) {
            value = when {
                s.dlFolder.isNotEmpty() -> withContext(Dispatchers.IO) {
                    runCatching { Folders.name(context, s.dlFolder) }.getOrNull() ?: "Folder unavailable"
                }
                s.dlPublicFolder -> "Download \u203a BBM-Tube"
                else -> "BBM-Tube's own folder"
            }
        }
        Row(
            Modifier.padding(top = 10.dp).fillMaxWidth().clip(RoundedCornerShape(14.dp)).clickable(onClick = pickFolder).heightIn(min = 44.dp).padding(horizontal = if (com.streamtube.app.ui.LocalTelevision.current) 12.dp else 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(Icons.Outlined.FolderOpen, null, Modifier.size(18.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(place, style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f).padding(horizontal = 10.dp))
            Text("Change", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
        }
    }
}

/** The speed over the last minute, as a lit line; the newest moment is on the right. */
@Composable
private fun SpeedGraph(speeds: List<Long>, glow: List<Color>, modifier: Modifier) {
    val line = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.08f)
    Canvas(modifier.semantics { contentDescription = "Download speed over the last minute" }) {
        repeat(3) { drawLine(line, Offset(0f, size.height * (it + 1) / 4), Offset(size.width, size.height * (it + 1) / 4), 1.dp.toPx()) }
        if (speeds.size < 2) return@Canvas
        val top = speeds.max().coerceAtLeast(1L) * 1.12f
        val step = size.width / 59f
        val start = size.width - step * (speeds.size - 1)
        val points = speeds.mapIndexed { i, v -> Offset(start + step * i, size.height * (1f - v / top)) }
        val path = Path().apply {
            moveTo(points[0].x, points[0].y)
            for (i in 1 until points.size) {
                val (a, b) = points[i - 1] to points[i]
                cubicTo((a.x + b.x) / 2, a.y, (a.x + b.x) / 2, b.y, b.x, b.y)
            }
        }
        val area = Path().apply { addPath(path); lineTo(points.last().x, size.height); lineTo(points[0].x, size.height); close() }
        drawPath(area, Brush.verticalGradient(listOf(glow[0].copy(alpha = 0.38f), Color.Transparent)))
        drawPath(path, Brush.horizontalGradient(glow.reversed(), start, size.width), style = Stroke(2.5.dp.toPx(), cap = StrokeCap.Round))
        drawCircle(glow[0].copy(alpha = 0.3f), 7.dp.toPx(), points.last())
        drawCircle(glow[0], 3.5.dp.toPx(), points.last())
    }
}

@Composable
private fun Legend(color: Color, label: String, value: String) = Row(verticalAlignment = Alignment.CenterVertically) {
    Box(Modifier.size(8.dp).clip(CircleShape).background(color))
    Text("$label $value", Modifier.padding(start = 6.dp), style = MaterialTheme.typography.bodySmall.copy(fontFeatureSettings = "tnum"), color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
}

/** All, videos or audio, each with how many there are; the light glides to the chosen one. */
@Composable
private fun FilterStrip(chosen: DownloadFilter, counts: List<Int>, pick: (DownloadFilter) -> Unit) {
    val glow = StreamTubeTheme.extra.glow
    val ink = MaterialTheme.colorScheme.onSurface
    val at = animateFloatAsState(chosen.ordinal.toFloat(), spring(dampingRatio = 0.8f, stiffness = 480f), label = "filter")
    Row(
        Modifier.fillMaxWidth().widthIn(max = 460.dp).height(46.dp).clip(CircleShape).background(ink.copy(alpha = 0.07f)).faceted(CircleShape).drawBehind {
            val m = 4.dp.toPx(); val w = size.width / counts.size
            val left = if (layoutDirection == androidx.compose.ui.unit.LayoutDirection.Rtl) w * (counts.size - 1 - at.value) else w * at.value
            drawRoundRect(Brush.linearGradient(glow, Offset(left, 0f), Offset(left + w, size.height)), Offset(left + m, m), Size(w - 2 * m, size.height - 2 * m), CornerRadius(size.height / 2))
        },
    ) {
        DownloadFilter.entries.forEachIndexed { i, f ->
            val colour by animateColorAsState(if (f == chosen) MaterialTheme.colorScheme.onPrimary else ink, label = "filterText")
            Row(
                Modifier.weight(1f).height(46.dp).pressable(onClick = { pick(f) }, corner = 23.dp, highlight = false, role = androidx.compose.ui.semantics.Role.Tab).semantics { selected = f == chosen },
                horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(f.label, color = colour, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold, maxLines = 1)
                if (androidx.compose.ui.platform.LocalDensity.current.fontScale < 1.3f) Text("${counts[i]}", Modifier.padding(start = 6.dp), color = colour, style = MaterialTheme.typography.labelMedium.copy(fontFeatureSettings = "tnum"), maxLines = 1)
            }
        }
    }
}

@Composable
private fun SortButton(sort: DownloadSort, onSort: (DownloadSort) -> Unit) {
    var open by remember { mutableStateOf(false) }
    Box {
        IconButton(onClick = { open = true }) { Icon(Icons.AutoMirrored.Rounded.Sort, "Sort: ${sort.label}") }
        GlassMenu(open, { open = false }) {
            DownloadSort.entries.forEach { o ->
                DropdownMenuItem(
                    { Text(o.label, fontWeight = if (o == sort) FontWeight.SemiBold else FontWeight.Normal) }, { open = false; onSort(o) },
                    trailingIcon = { if (o == sort) Icon(Icons.Rounded.Check, null, tint = MaterialTheme.colorScheme.primary) },
                )
            }
        }
    }
}

@Composable
private fun Header(title: String, detail: String, actions: @Composable RowScope.() -> Unit) = Row(
    Modifier.fillMaxWidth().heightIn(min = 48.dp).padding(start = 6.dp), verticalAlignment = Alignment.CenterVertically,
) {
    Text(title, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold, maxLines = 1)
    Text(detail, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f).padding(start = 8.dp))
    actions()
}

@Composable
private fun SmallAction(icon: ImageVector, label: String, onClick: () -> Unit) = Row(
    Modifier.heightIn(min = 40.dp).clip(CircleShape).clickable(onClick = onClick).padding(horizontal = 10.dp), verticalAlignment = Alignment.CenterVertically,
) {
    Icon(icon, null, Modifier.size(18.dp), tint = MaterialTheme.colorScheme.primary)
    Spacer(Modifier.width(6.dp))
    Text(label, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary, maxLines = 1)
}

@Composable
private fun Picture(d: DownloadEntity, modifier: Modifier, badge: Boolean = true) = Box(modifier.aspectRatio(16f / 9f).clip(RoundedCornerShape(14.dp)).background(StreamTubeTheme.extra.skeleton)) {
    Poster(d.thumbnail, Modifier.fillMaxSize())
    if (badge) Row(
        Modifier.align(Alignment.BottomEnd).padding(5.dp).clip(RoundedCornerShape(6.dp)).background(Color.Black.copy(alpha = 0.72f)).padding(horizontal = 5.dp, vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (d.audioOnly) Icon(Icons.Rounded.Headphones, "Audio", tint = Color.White, modifier = Modifier.padding(end = 3.dp).size(12.dp))
        if (d.durationSec > 0) Text(Format.duration(d.durationSec), color = Color.White, fontSize = 11.sp, lineHeight = 13.sp, fontWeight = FontWeight.Medium)
    }
}

@Composable
private fun ActiveCard(d: DownloadEntity, pace: Pace?, modifier: Modifier, onPause: () -> Unit, onCancel: () -> Unit) {
    val paused = d.status == DownloadEntity.PAUSED
    val tint = com.streamtube.app.ui.components.rememberPictureColor(d.thumbnail)
    Column(modifier.fillMaxWidth().clip(CardShape).background(MaterialTheme.colorScheme.surfaceContainer)
        .background(Brush.horizontalGradient(listOf(tint.copy(alpha = tint.alpha * 0.20f), Color.Transparent))).faceted(CardShape).padding(16.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            if (androidx.compose.ui.platform.LocalConfiguration.current.screenWidthDp >= 360) {
                Picture(d, Modifier.width(96.dp), badge = false)
                Spacer(Modifier.width(10.dp))
            }
            Column(Modifier.weight(1f)) {
                Text(d.title, style = MaterialTheme.typography.titleSmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
                Text(Format.meta(d.qualityLabel, d.channelName.ifBlank { null }), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            if (d.status != DownloadEntity.MERGING) RoundAction(if (paused) Icons.Rounded.PlayArrow else Icons.Rounded.Pause, if (paused) "Resume" else "Pause", onPause)
            RoundAction(Icons.Rounded.Close, "Cancel", onCancel, quiet = true)
        }
        Spacer(Modifier.height(12.dp))
        val running = d.status == DownloadEntity.RUNNING
        if (running && d.progress <= 0f) androidx.compose.material3.LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
        else FlowBar(d)
        Spacer(Modifier.height(10.dp))
        val label = MaterialTheme.typography.labelLarge.copy(fontFeatureSettings = "tnum")
        val speed = pace?.bytesPerSec ?: 0L
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(if (!running) statusText(d) else if (speed > 0) Format.bytes(speed) + "/s" else "Measuring speed…",
                style = label, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary, modifier = Modifier.weight(1f))
            if (running && d.progress > 0) Text(percent(d), style = label, fontWeight = FontWeight.Bold)
        }
        if (running || paused) {
            val total = pace?.total?.takeIf { it > 0 } ?: d.totalBytes
            val received = pace?.received?.takeIf { it >= 0 } ?: if (d.totalBytes > 0) (d.progress / 0.97f * d.totalBytes).toLong().coerceIn(0L, d.totalBytes) else -1L
            val sizes = when {
                total > 0 && received >= 0 -> Format.bytes(received) + " / " + Format.bytes(total)
                received >= 0 -> Format.bytes(received) + " received"
                total > 0 -> Format.bytes(total)
                else -> "Size unknown"
            }
            val prefix = if (pace?.part == true && total > 0) "Current part ≈ " else ""
            val eta = pace?.takeIf { running && speed > 0 && it.secondsLeft > 0 }?.let { timeLeft(it.secondsLeft) }
            Text(Format.meta(prefix + sizes, eta), style = MaterialTheme.typography.bodySmall.copy(fontFeatureSettings = "tnum"),
                color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 3.dp))
        }
    }
}

/** The progress of one download, with a soft light running along it while data is coming in. */
@Composable
private fun FlowBar(d: DownloadEntity) {
    val p by animateFloatAsState(d.progress.coerceIn(0f, 1f), spring(stiffness = 90f), label = "progress")
    val moving = d.status == DownloadEntity.RUNNING || d.status == DownloadEntity.MERGING
    val accent by animateColorAsState(if (d.status == DownloadEntity.PAUSED) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.primary, label = "progressColour")
    val glow = StreamTubeTheme.extra.glow
    val track = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.12f)
    Canvas(Modifier.fillMaxWidth().height(8.dp).semantics { progressBarRangeInfo = ProgressBarRangeInfo(d.progress.coerceIn(0f, 1f), 0f..1f) }) {
        val round = CornerRadius(size.height / 2)
        drawRoundRect(track, cornerRadius = round)
        val w = size.width * p
        if (w <= 0f) return@Canvas
        val filled = Size(w.coerceAtLeast(size.height), size.height)
        if (moving) drawRoundRect(Brush.horizontalGradient(glow, 0f, filled.width), size = filled, cornerRadius = round) else drawRoundRect(accent, size = filled, cornerRadius = round)
        // The highlight follows the bytes, with no perpetual animation for each row.
        if (moving) drawCircle(Color.White.copy(alpha = 0.82f), size.height * 0.25f, Offset(filled.width - size.height / 2, size.height / 2))
    }
}

@Composable
private fun RoundAction(icon: ImageVector, desc: String, onClick: () -> Unit, quiet: Boolean = false) = IconButton(onClick = onClick) {
    Box(Modifier.size(36.dp).clip(CircleShape).background(if (quiet) Color.Transparent else MaterialTheme.colorScheme.primary.copy(alpha = 0.18f)), contentAlignment = Alignment.Center) {
        Icon(icon, desc, Modifier.size(20.dp), tint = if (quiet) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.primary)
    }
}

@Composable
private fun FailedCard(d: DownloadEntity, modifier: Modifier, onRetry: () -> Unit, onDelete: () -> Unit) = Row(
    modifier.fillMaxWidth().clip(CardShape).background(MaterialTheme.colorScheme.error.copy(alpha = 0.08f)).faceted(CardShape).padding(12.dp), verticalAlignment = Alignment.CenterVertically,
) {
    Icon(Icons.Outlined.ErrorOutline, null, Modifier.padding(horizontal = 6.dp).size(24.dp), tint = MaterialTheme.colorScheme.error)
    Column(Modifier.weight(1f).padding(horizontal = 8.dp)) {
        Text(d.title, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Text(statusText(d), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error, maxLines = 3, overflow = TextOverflow.Ellipsis)
    }
    RoundAction(Icons.Rounded.Refresh, "Retry", onRetry)
    RoundAction(Icons.Rounded.Close, "Remove", onDelete, quiet = true)
}

@Composable
private fun DoneCard(
    d: DownloadEntity, modifier: Modifier, selecting: Boolean, picked: Boolean,
    onOpen: () -> Unit, onPick: () -> Unit, onOpenExternally: () -> Unit, onShare: () -> Unit, onDelete: () -> Unit,
) {
    var menu by remember { mutableStateOf(false) }
    val back by animateColorAsState(if (picked) MaterialTheme.colorScheme.primary.copy(alpha = 0.18f) else Color.Transparent, label = "pickedColour")
    Row(
        modifier.fillMaxWidth().clip(CardShape).background(back).then(if (picked) Modifier.faceted(CardShape, true) else Modifier).combinedClickable(onClick = onOpen, onLongClick = onPick, onLongClickLabel = "Select").padding(start = 6.dp, top = 6.dp, bottom = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(contentAlignment = Alignment.Center) {
            Picture(d, Modifier.width(148.dp))
            if (picked) Box(Modifier.size(34.dp).clip(CircleShape).background(MaterialTheme.colorScheme.primary), contentAlignment = Alignment.Center) { Icon(Icons.Rounded.Check, "Selected", tint = MaterialTheme.colorScheme.onPrimary) }
        }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(d.title, style = MaterialTheme.typography.titleSmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Spacer(Modifier.height(3.dp))
            if (d.channelName.isNotBlank()) Text(d.channelName, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(statusText(d), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        if (selecting) Spacer(Modifier.width(12.dp)) else Box {
            IconButton(onClick = { menu = true }) { Icon(Icons.Filled.MoreVert, "More", Modifier.size(20.dp)) }
            GlassMenu(menu, { menu = false }) {
                DropdownMenuItem({ Text("Play") }, { menu = false; onOpen() }, leadingIcon = { Icon(Icons.Outlined.PlayArrow, null) })
                DropdownMenuItem({ Text("Open with…") }, { menu = false; onOpenExternally() }, leadingIcon = { Icon(Icons.AutoMirrored.Outlined.OpenInNew, null) })
                DropdownMenuItem({ Text("Share file") }, { menu = false; onShare() }, leadingIcon = { Icon(Icons.Outlined.Share, null) })
                DropdownMenuItem({ Text("Select") }, { menu = false; onPick() }, leadingIcon = { Icon(Icons.Outlined.CheckCircle, null) })
                DropdownMenuItem({ Text("Delete") }, { menu = false; onDelete() }, leadingIcon = { Icon(Icons.Outlined.Delete, null) })
            }
        }
    }
}

@Composable
private fun LinkDialog(onDismiss: () -> Unit, onLink: (String) -> Unit) {
    var text by rememberSaveable { mutableStateOf("") }
    val link = Regex("https?://\\S+").find(text)?.value
    GlassDialog(
        onDismissRequest = onDismiss,
        title = { Text("Download from a link") },
        text = {
            Column {
                Text("YouTube, and well over a thousand other sites.", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Spacer(Modifier.height(12.dp))
                OutlinedTextField(text, { text = it }, singleLine = true, placeholder = { Text("https://") }, shape = RoundedCornerShape(14.dp), modifier = Modifier.fillMaxWidth())
            }
        },
        confirmButton = { PanelButton(main = true, onClick = { link?.let(onLink) }, enabled = link != null) { Text("Continue") } },
        dismissButton = { PanelButton(onClick = onDismiss) { Text("Cancel") } },
    )
}
