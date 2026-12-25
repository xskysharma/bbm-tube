package com.streamtube.app.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.ThumbUp
import androidx.compose.material.icons.outlined.VisibilityOff
import androidx.compose.material.icons.outlined.WatchLater
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import com.streamtube.app.data.db.AppDatabase
import com.streamtube.app.ui.components.Avatar
import com.streamtube.app.ui.components.LiquidPane
import com.streamtube.app.ui.components.liquidBase
import com.streamtube.app.ui.components.pressable
import com.streamtube.app.ui.screens.subscriptions.isFresh
import com.streamtube.app.ui.screens.subscriptions.newestVideos
import com.streamtube.app.ui.screens.subscriptions.pictureOf
import dev.chrisbanes.haze.HazeState
import kotlinx.coroutines.launch

/** The places of the bar that open a small pane of their own when held. */
enum class Flyout { Subscriptions, You }

/** Comes up into place a moment after the one before it. Only drawing changes, and nothing runs once all are there. */
fun Modifier.inTurn(place: Int): Modifier = composed {
    val at = remember { Animatable(0f) }
    LaunchedEffect(Unit) {
        kotlinx.coroutines.delay(40L + place.coerceAtMost(9) * 28L)
        at.animateTo(1f, spring(dampingRatio = 0.82f, stiffness = 420f))
    }
    graphicsLayer { alpha = at.value.coerceIn(0f, 1f); translationY = (1f - at.value) * 14.dp.toPx() }
}

/**
 * A pane of glass that springs out of the place in the bar that is held: the channels with the newest
 * videos, or the pages of your own. [centre] is the middle of that place, from the left edge.
 */
@Composable
internal fun BarFlyout(which: Flyout, centre: Dp, above: Dp, glass: HazeState?, onSeeAll: () -> Unit, onClose: () -> Unit) {
    val at = remember { Animatable(0f) }
    var going by remember { mutableStateOf(false) }
    LaunchedEffect(going) {
        if (going) { at.animateTo(0f, tween(130)); onClose() } else at.animateTo(1f, spring(dampingRatio = 0.72f, stiffness = 460f))
    }
    BackHandler { going = true }
    BoxWithConstraints(
        Modifier.zIndex(3f).fillMaxSize().drawBehind { drawRect(Color.Black.copy(alpha = 0.38f * at.value.coerceIn(0f, 1f))) }.pointerInput(Unit) { detectTapGestures { going = true } },
    ) {
        val width = minOf(310.dp, maxWidth - 24.dp)
        val left = (centre - width / 2).coerceIn(12.dp, maxWidth - width - 12.dp)
        val shape = RoundedCornerShape(28.dp)
        Box(
            Modifier.align(Alignment.BottomStart).offset(x = left).padding(bottom = above + 10.dp).width(width)
                .graphicsLayer {
                    alpha = (at.value * 1.5f).coerceIn(0f, 1f)
                    val k = 0.82f + 0.18f * at.value
                    scaleX = k; scaleY = k
                    transformOrigin = TransformOrigin(((centre - left) / width).coerceIn(0f, 1f), 1f)
                }
                .pointerInput(Unit) { detectTapGestures { } }.semantics { paneTitle = if (which == Flyout.You) "You" else "Subscriptions" },
        ) {
            val dark = MaterialTheme.colorScheme.background.luminance() < 0.5f
            if (glass != null) LiquidPane(glass, shape, 28.dp, Modifier.matchParentSize())
            else Box(Modifier.matchParentSize().clip(shape).background(liquidBase(dark)))
            CompositionLocalProvider(LocalContentColor provides if (dark) Color.White else Color.Black) {
                Column(Modifier.padding(vertical = 10.dp)) {
                    // Going somewhere takes the pane away with it.
                    val then: (() -> Unit) -> Unit = { it(); onClose() }
                    if (which == Flyout.You) Yours(then) else Channels(then, onSeeAll)
                }
            }
        }
    }
}

@Composable
private fun ColumnScope.Channels(then: (() -> Unit) -> Unit, onSeeAll: () -> Unit) {
    val c = LocalContainer.current
    val actions = LocalActions.current
    val subs by c.library.subscriptions.collectAsState(null)
    val feed by c.feed.feed.collectAsState(emptyList())
    val list = subs ?: return
    val latest = remember(feed) { newestVideos(feed) }
    val shown = remember(list, latest) { list.sortedWith(compareByDescending<com.streamtube.app.data.db.Subscription> { latest[it.channelUrl]?.uploadedAt ?: 0L }.thenBy(String.CASE_INSENSITIVE_ORDER) { it.name }).take(6) }
    Title("Subscriptions", if (list.isEmpty()) null else "${list.size}")
    if (list.isEmpty()) Text("Channels you follow show up here.", Modifier.padding(horizontal = 20.dp, vertical = 8.dp).inTurn(0), style = MaterialTheme.typography.bodyMedium)
    shown.forEachIndexed { i, s ->
        val video = latest[s.channelUrl]
        Entry(i, s.name, video?.title, leading = { Avatar(pictureOf(s), 38.dp, name = s.name) }, dot = isFresh(video?.uploadedAt)) { then { actions.openChannel(s.channelUrl, s.name) } }
    }
    Entry(shown.size, "See all", null, leading = null) { then(onSeeAll) }
}

@Composable
private fun ColumnScope.Yours(then: (() -> Unit) -> Unit) {
    val c = LocalContainer.current
    val actions = LocalActions.current
    val hidden = LocalSettings.current.incognito
    Title("You", null)
    val rows = listOf<Triple<ImageVector, String, () -> Unit>>(
        Triple(Icons.Outlined.History, "History") { actions.openHistory() },
        Triple(Icons.Outlined.WatchLater, "Watch later") { actions.openLocalPlaylist(AppDatabase.WATCH_LATER) },
        Triple(Icons.Outlined.ThumbUp, "Liked videos") { actions.openLocalPlaylist(AppDatabase.LIKED) },
        Triple(Icons.Outlined.Download, "Downloads") { actions.openDownloads() },
        Triple(Icons.Outlined.VisibilityOff, if (hidden) "Turn off Incognito" else "Turn on Incognito") {
            c.scope.launch { c.settings.set(com.streamtube.app.data.prefs.K.incognito, !hidden) }
            actions.toast(if (hidden) "Incognito is off" else "Incognito is on")
        },
        Triple(Icons.Outlined.Settings, "Settings") { actions.openSettings() },
    )
    rows.forEachIndexed { i, (icon, label, open) -> Entry(i, label, null, leading = { Icon(icon, null, Modifier.size(24.dp)) }) { then(open) } }
}

@Composable
private fun Title(text: String, count: String?) = Row(Modifier.padding(start = 20.dp, end = 20.dp, top = 6.dp, bottom = 6.dp), verticalAlignment = Alignment.CenterVertically) {
    Text(text, Modifier.semantics { heading() }, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
    if (count != null) Text(count, Modifier.padding(start = 8.dp), style = MaterialTheme.typography.bodyMedium, color = LocalContentColor.current.copy(alpha = 0.8f))
}

@Composable
private fun Entry(place: Int, title: String, text: String?, leading: (@Composable () -> Unit)?, dot: Boolean = false, onClick: () -> Unit) = Row(
    Modifier.inTurn(place).fillMaxWidth().padding(horizontal = 8.dp).pressable(onClick = onClick, sink = 0.98f, corner = 18.dp).padding(horizontal = 12.dp, vertical = if (text == null && leading != null) 11.dp else 7.dp),
    verticalAlignment = Alignment.CenterVertically,
) {
    if (leading != null) { leading() }
    Column(Modifier.weight(1f).padding(start = if (leading != null) 14.dp else 0.dp, end = 8.dp)) {
        Text(title, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
        if (text != null) Text(text, style = MaterialTheme.typography.bodySmall, color = LocalContentColor.current.copy(alpha = 0.86f), maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
    if (dot) Box(Modifier.size(8.dp).clip(CircleShape).background(MaterialTheme.colorScheme.primary))
    else Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, null, Modifier.size(20.dp), tint = LocalContentColor.current.copy(alpha = 0.6f))
}
