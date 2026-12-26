package com.streamtube.app.ui.screens.tv

import androidx.compose.foundation.verticalScroll
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.foundation.background
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.gestures.BringIntoViewSpec
import androidx.compose.foundation.gestures.LocalBringIntoViewSpec
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.HourglassTop
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.focusRestorer
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import androidx.lifecycle.viewmodel.compose.viewModel
import com.streamtube.app.R
import com.streamtube.app.data.model.VideoItem
import com.streamtube.app.ui.LocalActions
import com.streamtube.app.ui.LocalContainer
import com.streamtube.app.ui.LocalSettings
import com.streamtube.app.ui.components.Poster
import com.streamtube.app.ui.components.VideoThumbnail
import com.streamtube.app.ui.components.WovenIcon
import com.streamtube.app.ui.components.pressable
import com.streamtube.app.ui.screens.home.HomeTab
import com.streamtube.app.ui.screens.home.HomeViewModel
import com.streamtube.app.ui.theme.StreamTubeTheme
import com.streamtube.app.util.Format
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch

/** One line of the TV's side menu. */
class TvEntry(val key: String, val label: String, val woven: Int, val open: () -> Unit)

val TvRailWidth = 76.dp
val TvRailPinned = 196.dp

/** The side menu: stitched icons, which open out with their names as the remote reaches them. */
@Composable
fun TvRail(entries: List<TvEntry>, current: String?, modifier: Modifier = Modifier, pinned: Boolean = false, edgeX: androidx.compose.ui.unit.Dp = 0.dp, edgeY: androidx.compose.ui.unit.Dp = 0.dp, here: FocusRequester = remember { FocusRequester() }, onLeave: () -> Unit = {}) {
    var reached by remember { mutableStateOf(false) }
    val open = reached || pinned
    val width by animateDpAsState(if (reached) 236.dp else if (pinned) TvRailPinned else TvRailWidth, spring(dampingRatio = 0.85f, stiffness = 420f), label = "rail")
    val page = MaterialTheme.colorScheme.background
    val lit = MaterialTheme.colorScheme.onSurface
    val glow = StreamTubeTheme.extra.glow
    // Every place fits on the screen, whatever the interface size.
    val row = ((androidx.compose.ui.platform.LocalConfiguration.current.screenHeightDp.dp - edgeY * 2 - 28.dp) / entries.size - 5.dp).coerceIn(28.dp, 46.dp)
    Column(
        modifier.fillMaxHeight().width(edgeX + width + if (reached) 40.dp else 14.dp)
            .background(Brush.horizontalGradient(0f to page, 0.8f to page.copy(alpha = if (open) 0.97f else 0.86f), 1f to page.copy(alpha = 0f)))
            .onFocusChanged { reached = it.hasFocus }
            .onPreviewKeyEvent {
                if (it.key != Key.DirectionRight) false else { if (it.type == KeyEventType.KeyDown && it.nativeKeyEvent.repeatCount == 0) onLeave(); true }
            }
            // Coming from the page, the remote lands on the place it is in.
            .focusRestorer(here).focusGroup()
            .padding(start = edgeX + 12.dp, top = edgeY + 14.dp, bottom = edgeY + 14.dp)
            .verticalScroll(androidx.compose.foundation.rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(5.dp, Alignment.CenterVertically),
    ) {
        entries.forEach { e ->
            val chosen = e.key == current
            var focused by remember { mutableStateOf(false) }
            val lift by animateFloatAsState(if (focused) 1.08f else 1f, spring(dampingRatio = 0.6f, stiffness = 500f), label = "railItem")
            Row(
                Modifier.width(width - 12.dp).height(row)
                    .then(if (chosen || (current == null && e === entries.first())) Modifier.focusRequester(here) else Modifier)
                    .onFocusChanged { focused = it.isFocused }
                    .clip(RoundedCornerShape(16.dp))
                    .drawBehind {
                        if (focused) drawRect(lit)
                        else if (chosen) drawRect(Brush.horizontalGradient(glow.map { it.copy(alpha = 0.26f) }))
                    }
                    .pressable(onClick = e.open, corner = 16.dp, highlight = false, ring = false)
                    .semantics { contentDescription = e.label; selected = chosen }
                    .padding(horizontal = 9.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                WovenIcon(e.woven, minOf(34.dp, row - 6.dp), Modifier.graphicsLayer { scaleX = lift; scaleY = lift })
                AnimatedVisibility(open, enter = fadeIn(tween(160, delayMillis = 60)) + expandHorizontally(), exit = fadeOut(tween(60)) + shrinkHorizontally(tween(60))) {
                    Text(e.label, color = if (focused) MaterialTheme.colorScheme.background else MaterialTheme.colorScheme.onSurface, fontWeight = if (focused || chosen) FontWeight.Bold else FontWeight.Medium,
                        fontSize = 15.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(start = 13.dp))
                }
            }
        }
    }
}

/** Compared by what it holds, so that a row which did not change is not drawn anew. */
@Immutable
private data class Shelf(val key: String, val title: String, val videos: List<VideoItem>, val loading: Boolean, val tab: HomeTab? = null)

/** The TV's Home: the chosen video fills the top of the screen, and every topic has a row of its own. */
@Composable
fun TvHomeScreen(active: Boolean = true, barOnTop: Boolean = false, spare: Int = 0, inPage: Boolean = false, toDock: () -> Boolean = { false }, toMenu: () -> Unit = {}) {
    val c = LocalContainer.current
    val vm: HomeViewModel = viewModel { HomeViewModel(c) }
    val settings = LocalSettings.current
    val filter by vm.filter.collectAsState()
    val progress by vm.progress.collectAsState()
    val unfinished by vm.unfinished.collectAsState()
    val tabs = if (settings.hideExplore) vm.tabs.take(2) else vm.tabs
    val lists = tabs.map { it to vm.pager(it).state.collectAsState().value }
    // One after another, so that the first row is never held up by the others.
    LaunchedEffect(tabs.size) { tabs.forEach { vm.pager(it).load(); delay(350) } }
    val goOn = stringResource(R.string.home_continue)
    val names = tabs.map { if (it == HomeTab.ForYou) stringResource(R.string.tv_for_you) else stringResource(it.label) }
    val shelves = remember(unfinished, lists, filter, goOn, names) { buildList {
        if (unfinished.isNotEmpty()) add(Shelf("continue", goOn, unfinished, false))
        lists.forEachIndexed { i, (tab, state) ->
            val videos = (filter?.apply(state.items, allowShorts = false) ?: state.items).filterIsInstance<VideoItem>()
                // Upright clips of up to a minute come as ordinary videos in some lists.
                .filter { !it.isShort && (it.isLive || it.durationSec !in 1..61) }
            if (videos.isNotEmpty() || (state.loading && !state.loaded)) add(Shelf(tab.toString(), names[i], videos, state.loading, tab))
        }
    } }
    val failed = shelves.isEmpty() && lists.all { it.second.loaded || it.second.error != null }
    if (failed) return Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        com.streamtube.app.ui.components.ErrorState(lists.firstNotNullOfOrNull { it.second.error } ?: stringResource(R.string.home_empty), onRetry = { tabs.forEach { vm.pager(it).load(refresh = true) } })
    }

    var shown by remember { mutableStateOf<VideoItem?>(null) }
    var reached by remember { mutableStateOf<VideoItem?>(null) }
    // The big picture follows once the remote rests, so moving fast stays smooth.
    LaunchedEffect(Unit) { snapshotFlow { reached }.collectLatest { if (it != null) { delay(220); shown = it } } }
    val opening = shelves.firstNotNullOfOrNull { it.videos.firstOrNull() }
    val first = remember { FocusRequester() }
    val ready = shelves.firstOrNull()?.videos?.isNotEmpty() == true
    // Only while Home is in front: the open player keeps the remote to itself.
    // And only once: coming back from a video, the remote stays where it was.
    var landed by remember { mutableStateOf(false) }
    LaunchedEffect(ready, active) {
        if (ready && active && !landed) {
            repeat(5) {
                androidx.compose.runtime.withFrameNanos { }
                if (runCatching { first.requestFocus() }.getOrDefault(false)) {
                    landed = true
                    return@LaunchedEffect
                }
                delay(40)
            }
        }
    }

    // Back leads to the video that plays below, if there is one, and then up to the menu, wherever in the rows the remote is.
    val rows = androidx.compose.foundation.lazy.rememberLazyListState()
    val scope = rememberCoroutineScope()
    androidx.activity.compose.BackHandler(inPage) { if (!toDock()) { scope.launch { rows.scrollToItem(0) }; toMenu() } }

    BoxWithConstraints(Modifier.fillMaxSize()) {
        val bar = if (barOnTop) TvBarHeight else 0.dp
        val top = if (settings.tvHero) minOf(maxHeight * 0.50f, maxHeight - 218.dp).coerceAtLeast(bar) else bar + 20.dp
        if (settings.tvHero) TvHero({ shown ?: opening }, Modifier.fillMaxWidth().height(maxHeight * 0.68f), top)
        // A row the remote reaches moves up until its title is at the top; within a row Android's own TV rule stays.
        val within = LocalBringIntoViewSpec.current
        val titleRoom = with(androidx.compose.ui.platform.LocalDensity.current) { 34.dp.toPx() }
        val byRow = remember(titleRoom) {
            object : BringIntoViewSpec {
                override fun calculateScrollDistance(offset: Float, size: Float, containerSize: Float) = offset - titleRoom
            }
        }
        CompositionLocalProvider(LocalBringIntoViewSpec provides byRow) { LazyColumn(
            Modifier.fillMaxSize().padding(top = top).focusRestorer().focusGroup(),
            state = rows,
            contentPadding = PaddingValues(bottom = 60.dp),
        ) {
            items(shelves, key = { it.key }) { s ->
                CompositionLocalProvider(LocalBringIntoViewSpec provides within) {
                    TvShelf(s, progress, if (s.key == shelves.first().key) first else null, more = { s.tab?.let { vm.pager(it).loadMore() } }) { reached = it }
                }
            }
        } }
        var sparing by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf(false) }
        LaunchedEffect(spare) { if (spare > 0) sparing = true }
        // Rows end softly above the video at the foot of the page.
        if (!active) Box(Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(34.dp).background(Brush.verticalGradient(listOf(Color.Transparent, MaterialTheme.colorScheme.background))))
        if (!barOnTop) TvPill("Time to spare", Modifier.align(Alignment.TopEnd).padding(top = 26.dp, end = 40.dp).background(MaterialTheme.colorScheme.background.copy(alpha = 0.72f), RoundedCornerShape(21.dp)), Icons.Rounded.HourglassTop) { sparing = true }
        if (sparing) com.streamtube.app.ui.components.SparePanel(vm.homeVideos(), progress) { sparing = false }
    }
}

@Composable
private fun TvHero(chosen: () -> VideoItem?, modifier: Modifier, textHeight: androidx.compose.ui.unit.Dp) {
    val video = chosen()
    val page = MaterialTheme.colorScheme.background
    val glow = StreamTubeTheme.extra.glow
    Box(modifier) {
        // Only the picture fades from one to the next; the shades over it are drawn once.
        Crossfade(video?.thumbnail, Modifier.align(Alignment.TopEnd).fillMaxHeight().fillMaxWidth(0.72f), animationSpec = tween(320), label = "hero") { t ->
            if (t != null) Poster(t, Modifier.fillMaxSize())
        }
        val shades = remember(page, glow) {
            listOf(
                Brush.horizontalGradient(0f to page, 0.28f to page, 0.62f to page.copy(alpha = 0.35f), 1f to page.copy(alpha = 0.05f)),
                // The menu stays readable over a bright picture.
                Brush.verticalGradient(0f to page.copy(alpha = 0.86f), 0.2f to page.copy(alpha = 0.5f), 0.36f to Color.Transparent),
                Brush.verticalGradient(0f to Color.Transparent, 0.45f to Color.Transparent, 0.9f to page),
                Brush.radialGradient(listOf(glow.first().copy(alpha = 0.16f), Color.Transparent), center = androidx.compose.ui.geometry.Offset.Zero, radius = 900f),
            )
        }
        Box(Modifier.fillMaxSize().drawBehind { shades.forEach { drawRect(it) } })
        video.let { v ->
            Box(Modifier.fillMaxSize()) {
                if (v != null) Column(Modifier.height(textHeight).fillMaxWidth(0.56f).padding(start = LocalTvRail.current + 22.dp, top = 30.dp, bottom = 16.dp), verticalArrangement = Arrangement.Bottom) {
                    if (v.isLive) Text(stringResource(R.string.meta_live_badge), color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.Bold,
                        modifier = Modifier.clip(RoundedCornerShape(6.dp)).background(Color(0xFFE5173F)).padding(horizontal = 8.dp, vertical = 3.dp))
                    Text(v.title.replace('\n', ' '), color = MaterialTheme.colorScheme.onBackground, fontSize = 27.sp, lineHeight = 32.sp, fontWeight = FontWeight.ExtraBold, maxLines = ((textHeight - TvBarHeight - 73.dp) / 32.dp).toInt().coerceIn(1, 3), overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 8.dp))
                    val res = androidx.compose.ui.platform.LocalContext.current.resources
                    Text(
                        Format.meta(v.channelName, if (v.viewCount < 0) null else if (v.isLive) Format.watching(res, v.viewCount) else Format.views(res, v.viewCount), Format.uploadTime(res, v.uploadedAt, v.uploadedText), Format.duration(v.durationSec)),
                        color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 8.dp),
                    )
                    Text("OK plays  •  hold OK for more", color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f), fontSize = 12.sp, maxLines = 1, modifier = Modifier.padding(top = 6.dp))
                }
            }
        }
    }
}

@Composable
private fun TvShelf(shelf: Shelf, progress: Map<String, Float>, first: FocusRequester?, more: () -> Unit, onReach: (VideoItem) -> Unit) = Column(Modifier.padding(bottom = 10.dp)) {
    val actions = LocalActions.current
    Text(shelf.title, color = MaterialTheme.colorScheme.onBackground, fontSize = 17.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(start = LocalTvRail.current + 22.dp, bottom = 2.dp))
    LazyRow(
        Modifier.focusRestorer().focusGroup(),
        contentPadding = PaddingValues(start = LocalTvRail.current + 22.dp, end = 48.dp, top = 9.dp, bottom = 6.dp),
        horizontalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        if (shelf.videos.isEmpty() && shelf.loading) items(5) {
            Box(Modifier.width(tvCardWidth(LocalSettings.current)).aspectRatio(16f / 9f).clip(RoundedCornerShape(16.dp)).background(StreamTubeTheme.extra.skeleton))
        }
        items(shelf.videos.size, key = { shelf.videos[it].id }) { i ->
            val v = shelf.videos[i]
            if (i >= shelf.videos.size - 4) LaunchedEffect(shelf.videos.size) { more() }
            TvCard(v, progress[v.id] ?: 0f, Modifier.then(if (i == 0 && first != null) Modifier.focusRequester(first) else Modifier), width = tvCardWidth(LocalSettings.current), onReach = { onReach(v) }) {
                actions.playVideo(v, shelf.videos, shelf.title)
            }
        }
    }
}

/** A video on the TV: it grows and lights up while the remote is on it. */
@Composable
fun TvCard(video: VideoItem, progress: Float, modifier: Modifier = Modifier, width: androidx.compose.ui.unit.Dp? = 200.dp, fromHistory: Boolean = false, playlistId: Long? = null, menu: Boolean = true, onReach: () -> Unit = {}, onClick: () -> Unit) {
    val actions = LocalActions.current
    var focused by remember { mutableStateOf(false) }
    val grow by animateFloatAsState(if (focused) 1.03f else 1f, spring(dampingRatio = 1f, stiffness = 520f), label = "tvCard")
    val accent = MaterialTheme.colorScheme.primary
    val focusRim = remember(accent) {
        Brush.verticalGradient(listOf(Color.White, androidx.compose.ui.graphics.lerp(Color.White, accent, 0.55f), accent))
    }
    Column(
        modifier.zIndex(if (focused) 1f else 0f).then(if (width == null) Modifier.fillMaxWidth() else Modifier.width(width))
            .onFocusChanged { if (it.isFocused && !focused) onReach(); focused = it.isFocused }
            .graphicsLayer { scaleX = grow; scaleY = grow }
            // The glass edge stays inside shelf padding even on large cards. No blur or stacked halos.
            .drawBehind {
                if (!focused) return@drawBehind
                val h = size.width * 9f / 16f
                val shadow = 4.dp.toPx()
                val edge = 2.5.dp.toPx()
                drawRoundRect(
                    Color.Black.copy(alpha = 0.42f),
                    androidx.compose.ui.geometry.Offset(-shadow, -shadow),
                    androidx.compose.ui.geometry.Size(size.width + 2 * shadow, h + 2 * shadow),
                    androidx.compose.ui.geometry.CornerRadius(16.dp.toPx() + shadow),
                )
                drawRoundRect(
                    focusRim,
                    androidx.compose.ui.geometry.Offset(-edge, -edge),
                    androidx.compose.ui.geometry.Size(size.width + 2 * edge, h + 2 * edge),
                    androidx.compose.ui.geometry.CornerRadius(16.dp.toPx() + edge),
                )
            }
            // Menu and Info do what holding OK does.
            .onPreviewKeyEvent {
                val code = it.nativeKeyEvent.keyCode
                if (!menu || (code != android.view.KeyEvent.KEYCODE_MENU && code != android.view.KeyEvent.KEYCODE_INFO)) false
                else { if (it.type == KeyEventType.KeyDown && it.nativeKeyEvent.repeatCount == 0) actions.showVideoMenu(video, playlistId, fromHistory); true }
            }
            .pressable(onClick = onClick, onLongClick = if (menu) ({ actions.showVideoMenu(video, playlistId, fromHistory) }) else null, corner = 16.dp, sink = 0.96f, ring = false),
    ) {
        // Read only formats already resolved for playback. A poster's size says nothing about the stream.
        val details = if (video.id.isBlank()) null else LocalContainer.current.youtube.cachedDetails(video.id)
        val height = remember(details) {
            details?.let { d ->
                (d.videoStreams.asSequence() + d.muxedStreams.asSequence())
                    .map { if (it.width > 0) minOf(it.width, it.height) else it.height }
                    .filter { it > 0 }.maxOrNull()
            }
        }
        VideoThumbnail(video, Modifier.fillMaxWidth(), shape = RoundedCornerShape(16.dp), progress = progress) {
            if (height != null) Text(
                "${height}p", color = Color.White, fontSize = 12.sp, lineHeight = 16.sp, fontWeight = FontWeight.Bold,
                modifier = Modifier.align(Alignment.TopStart).padding(8.dp)
                    .background(Color.Black.copy(alpha = 0.82f), RoundedCornerShape(6.dp)).padding(horizontal = 6.dp, vertical = 2.dp),
            )
        }
        Text(video.title.replace('\n', ' '), color = MaterialTheme.colorScheme.onBackground, fontSize = 14.sp, lineHeight = 18.sp, fontWeight = if (focused) FontWeight.Bold else FontWeight.SemiBold, maxLines = if (width == null) 2 else 1, minLines = if (width == null) 2 else 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(start = 6.dp, end = 6.dp, top = 7.dp))
        Text(video.channelName, color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 12.5.sp, lineHeight = 16.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(start = 6.dp, end = 6.dp, bottom = 5.dp))
    }
}
