package com.streamtube.app.ui.components

import androidx.compose.material.icons.outlined.Subscriptions
import androidx.compose.material.icons.outlined.VideoLibrary
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.Explore
import androidx.compose.material.icons.outlined.VideocamOff
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material.icons.outlined.SearchOff
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.runtime.setValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CloudOff
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.draw.drawBehind
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import com.streamtube.app.ui.FocusSurface
import com.streamtube.app.ui.theme.StreamTubeTheme
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filter

/** Moving highlight used by loading placeholders. */
fun Modifier.shimmer(shape: androidx.compose.ui.graphics.Shape = RoundedCornerShape(8.dp)): Modifier = composed {
    val base = StreamTubeTheme.extra.skeleton
    val transition = rememberInfiniteTransition(label = "shimmer")
    // Read while drawing only: a page full of these would otherwise be built anew in every frame.
    val x = transition.animateFloat(
        initialValue = -1f, targetValue = 2f,
        animationSpec = infiniteRepeatable(tween(1300, easing = LinearEasing), RepeatMode.Restart),
        label = "shimmerX",
    )
    val width = with(LocalDensity.current) { 600.dp.toPx() }
    val highlight = base.copy(alpha = (base.alpha * 2.2f).coerceAtMost(1f))
    val colors = remember(base, highlight) { listOf(base, highlight, base) }
    this.clip(shape).drawBehind {
        drawRect(Brush.linearGradient(colors, start = Offset(x.value * width - width / 2, 0f), end = Offset(x.value * width + width / 2, 0f)))
    }
}

@Composable
fun Avatar(url: String?, size: Dp, modifier: Modifier = Modifier, name: String? = null, onClick: (() -> Unit)? = null) {
    val m = modifier.size(size).clip(CircleShape).background(StreamTubeTheme.extra.skeleton)
        .let { if (onClick != null) it.clickable(onClick = onClick) else it }
    // Without a picture, or until it is there: the first letter of the name.
    val letter = remember(name) { name?.firstOrNull { it.isLetterOrDigit() }?.uppercase() }
    if (letter == null) { AsyncImage(model = url, contentDescription = null, contentScale = ContentScale.Crop, modifier = m); return }
    var loaded by remember(url) { mutableStateOf(false) }
    Box(m, contentAlignment = Alignment.Center) {
        if (!loaded) Text(
            letter, Modifier.clearAndSetSemantics { }, color = MaterialTheme.colorScheme.onSurfaceVariant, fontWeight = FontWeight.Bold,
            fontSize = with(LocalDensity.current) { (size * 0.42f).toSp() },
        )
        AsyncImage(model = url, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize(), onSuccess = { loaded = true })
    }
}

@Composable
fun ChipRow(
    labels: List<String>,
    selected: Int,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier,
    contentPadding: PaddingValues = PaddingValues(horizontal = 16.dp),
    /** A stitched icon for some of the chips. */
    icons: List<Int?> = emptyList(),
    /** Something of its own before the chips. */
    before: (@Composable () -> Unit)? = null,
) {
    LazyRow(
        modifier = modifier,
        contentPadding = contentPadding,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        if (before != null) item(key = "before") { before() }
        items(labels.size) { i -> Chip(labels[i], i == selected, woven = icons.getOrNull(i)) { onSelect(i) } }
    }
}

@Composable
fun Chip(label: String, selected: Boolean, leading: ImageVector? = null, woven: Int? = null, onClick: () -> Unit) {
    val extra = StreamTubeTheme.extra
    val on by androidx.compose.animation.core.animateFloatAsState(if (selected) 1f else 0f, tween(180), label = "chip")
    val fg by androidx.compose.animation.animateColorAsState(if (selected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface, tween(180), label = "chipFg")
    val glow = androidx.compose.runtime.remember(extra.glow) { androidx.compose.ui.graphics.Brush.linearGradient(extra.glow) }
    Surface(shape = CircleShape, color = extra.chip, contentColor = fg, modifier = Modifier.pressable(onClick = onClick, sink = 0.94f, corner = 19.dp, highlight = false)) {
        // Chosen, the glass fills with the accent.
        Row(Modifier.drawBehind { if (on > 0f) drawRect(glow, alpha = on) }.faceted(CircleShape).padding(start = if (woven != null) 7.dp else 17.dp, end = 17.dp).heightIn(min = 38.dp), verticalAlignment = Alignment.CenterVertically) {
            if (woven != null) {
                WovenIcon(woven, 24.dp)
                Spacer(Modifier.width(7.dp))
            }
            if (leading != null) {
                Icon(leading, null, Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
            }
            Text(label, style = MaterialTheme.typography.labelLarge, maxLines = 1)
        }
    }
}

/** The one main thing to do on a page or sheet, in the accent's colours. */
@Composable
fun BrandButton(label: String, modifier: Modifier = Modifier, icon: ImageVector? = null, onClick: () -> Unit) {
    val glow = StreamTubeTheme.extra.glow
    val ink = MaterialTheme.colorScheme.onPrimary
    Row(
        modifier.pressable(onClick = onClick, sink = 0.96f, corner = 26.dp, highlight = false).clip(CircleShape)
            .background(androidx.compose.ui.graphics.Brush.linearGradient(glow)).heightIn(min = 52.dp).padding(horizontal = 24.dp),
        horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically,
    ) {
        if (icon != null) { Icon(icon, null, Modifier.size(20.dp), tint = ink); Spacer(Modifier.width(10.dp)) }
        Text(label, color = ink, style = MaterialTheme.typography.titleSmall, maxLines = 1)
    }
}

@Composable
fun ErrorState(message: String, modifier: Modifier = Modifier, onRetry: (() -> Unit)? = null) {
    StateMessage(Icons.Outlined.CloudOff, "Something went wrong", message, modifier, if (onRetry != null) "Retry" else null, onRetry, woven = com.streamtube.app.R.drawable.woven_offline)
}

/** The woven picture that says the same as [icon]. */
private fun wovenFor(icon: ImageVector): Int? = when (icon) {
    Icons.Outlined.Subscriptions -> com.streamtube.app.R.drawable.woven_subscriptions
    Icons.Outlined.VideoLibrary -> com.streamtube.app.R.drawable.woven_library
    Icons.Outlined.History -> com.streamtube.app.R.drawable.woven_history
    Icons.Outlined.Download -> com.streamtube.app.R.drawable.woven_downloads
    Icons.Outlined.Explore -> com.streamtube.app.R.drawable.woven_trending
    Icons.Outlined.VideocamOff -> com.streamtube.app.R.drawable.woven_shorts
    Icons.Outlined.Tune -> com.streamtube.app.R.drawable.woven_settings
    Icons.Outlined.SearchOff -> com.streamtube.app.R.drawable.woven_search
    else -> null
}

@Composable
fun StateMessage(
    icon: ImageVector,
    title: String,
    message: String? = null,
    modifier: Modifier = Modifier,
    actionLabel: String? = null,
    onAction: (() -> Unit)? = null,
    woven: Int? = null,
    /** A second way on, under the first. */
    secondLabel: String? = null,
    onSecond: (() -> Unit)? = null,
) {
    Column(
        modifier.fillMaxWidth().padding(horizontal = 32.dp, vertical = 48.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        val picture = woven ?: wovenFor(icon)
        if (picture != null) WovenIcon(picture, 96.dp)
        else Box(
            Modifier.size(88.dp).clip(CircleShape).background(StreamTubeTheme.extra.chip),
            contentAlignment = Alignment.Center,
        ) { Icon(icon, null, Modifier.size(40.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant) }
        Spacer(Modifier.height(20.dp))
        Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold, textAlign = TextAlign.Center)
        if (!message.isNullOrBlank()) {
            Spacer(Modifier.height(6.dp))
            Text(message, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center)
        }
        if (actionLabel != null && onAction != null) {
            Spacer(Modifier.height(20.dp))
            FilledTonalButton(onClick = onAction, shape = RoundedCornerShape(20.dp), colors = ButtonDefaults.filledTonalButtonColors()) {
                if (actionLabel == "Retry") { Icon(Icons.Rounded.Refresh, null, Modifier.size(18.dp)); Spacer(Modifier.width(6.dp)) }
                Text(actionLabel)
            }
        }
        if (secondLabel != null && onSecond != null) androidx.compose.material3.TextButton(onClick = onSecond, modifier = Modifier.padding(top = 4.dp)) { Text(secondLabel) }
    }
}

@Composable
fun FullScreenState(content: @Composable () -> Unit) {
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { content() }
}

@Composable
fun SectionHeader(title: String, modifier: Modifier = Modifier, action: String? = null, onAction: (() -> Unit)? = null) {
    Row(
        modifier.fillMaxWidth().padding(start = 16.dp, end = 8.dp, top = 22.dp, bottom = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(title, style = MaterialTheme.typography.titleLarge.copy(fontSize = 23.sp, lineHeight = 28.sp, letterSpacing = (-0.4).sp), fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
        if (action != null && onAction != null) {
            FocusSurface(onClick = onAction, shape = RoundedCornerShape(11.dp), color = Color.Transparent) {
                Text(action, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary, modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp))
            }
        }
    }
}

/** Calls [onLoadMore] when the list is within a few items of its end. */
@Composable
fun LazyListState.OnNearEnd(buffer: Int = 5, onLoadMore: () -> Unit) {
    val latest by rememberUpdatedState(onLoadMore)
    val near by remember {
        derivedStateOf {
            val info = layoutInfo
            val last = info.visibleItemsInfo.lastOrNull()?.index ?: 0
            info.totalItemsCount > 0 && last >= info.totalItemsCount - 1 - buffer
        }
    }
    LaunchedEffect(this) { snapshotFlow { near }.distinctUntilChanged().filter { it }.collect { latest() } }
}

@Composable
fun LazyGridState.OnNearEnd(buffer: Int = 6, onLoadMore: () -> Unit) {
    val latest by rememberUpdatedState(onLoadMore)
    val near by remember {
        derivedStateOf {
            val info = layoutInfo
            val last = info.visibleItemsInfo.lastOrNull()?.index ?: 0
            info.totalItemsCount > 0 && last >= info.totalItemsCount - 1 - buffer
        }
    }
    LaunchedEffect(this) { snapshotFlow { near }.distinctUntilChanged().filter { it }.collect { latest() } }
}

/**
 * Pull to refresh whose spinner shows below the screen's top bar (which overlays the list), and
 * stays while the refresh runs, like YouTube's.
 */
@OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
@androidx.compose.runtime.Composable
fun RefreshBox(
    refreshing: Boolean,
    onRefresh: () -> Unit,
    topInset: androidx.compose.ui.unit.Dp,
    modifier: Modifier = Modifier,
    content: @androidx.compose.runtime.Composable androidx.compose.foundation.layout.BoxScope.() -> Unit,
) {
    val state = androidx.compose.material3.pulltorefresh.rememberPullToRefreshState()
    androidx.compose.material3.pulltorefresh.PullToRefreshBox(
        isRefreshing = refreshing, onRefresh = onRefresh, modifier = modifier, state = state,
        indicator = {
            androidx.compose.material3.pulltorefresh.PullToRefreshDefaults.Indicator(
                state = state, isRefreshing = refreshing,
                modifier = Modifier.align(androidx.compose.ui.Alignment.TopCenter).padding(top = topInset),
                containerColor = androidx.compose.material3.MaterialTheme.colorScheme.surfaceContainerHigh,
                color = androidx.compose.material3.MaterialTheme.colorScheme.primary,
            )
        },
        content = content,
    )
}

/** The top of a playlist: its picture over the words, or beside them where the picture would fill the screen. */
@Composable
fun PlaylistHeader(modifier: Modifier = Modifier, picture: @Composable (Modifier) -> Unit, words: @Composable androidx.compose.foundation.layout.ColumnScope.() -> Unit) {
    androidx.compose.foundation.layout.BoxWithConstraints(modifier) {
        val room = maxWidth
        if (room >= 560.dp) Row(verticalAlignment = Alignment.CenterVertically) {
            picture(Modifier.width((room * 0.42f).coerceAtMost(400.dp)))
            Spacer(Modifier.width(24.dp))
            Column(Modifier.weight(1f), content = words)
        } else Column {
            picture(Modifier.fillMaxWidth())
            Spacer(Modifier.height(14.dp))
            words()
        }
    }
}
