package com.streamtube.app.ui.components

import androidx.compose.ui.res.stringResource
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsTopHeight
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.outlined.Mic
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.outlined.Notifications
import androidx.compose.material.icons.outlined.QrCodeScanner
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.VisibilityOff
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.streamtube.app.R
import com.streamtube.app.ui.LocalActions
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

/**
 * A screen whose header slides away while scrolling down and comes back on any scroll up,
 * then settles fully shown or hidden, like YouTube's top bar.
 */
@Composable
fun HideOnScrollScaffold(
    header: @Composable () -> Unit,
    modifier: Modifier = Modifier,
    content: @Composable BoxScope.(PaddingValues) -> Unit,
) {
    var headerHeight by remember { mutableIntStateOf(0) }
    // Written straight from the scroll: a coroutine for each of its steps came a frame late and cost one.
    var offset by remember { mutableFloatStateOf(0f) }
    // A finger that takes over ends the settling: whoever came last moves the header.
    val turn = remember { intArrayOf(0) }
    suspend fun settle(to: Float) {
        val mine = ++turn[0]
        androidx.compose.animation.core.animate(offset, to, animationSpec = tween(180)) { v, _ -> if (turn[0] == mine) offset = v }
    }
    val connection = remember {
        object : NestedScrollConnection {
            override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
                turn[0]++
                offset = (offset + available.y).coerceIn(-headerHeight.toFloat(), 0f)
                return Offset.Zero
            }

            override suspend fun onPostFling(consumed: Velocity, available: Velocity): Velocity {
                val h = headerHeight.toFloat()
                if (offset != 0f && offset != -h) settle(if (offset < -h / 2) -h else 0f)
                return Velocity.Zero
            }
        }
    }
    // Tapping the current tab again scrolls to the top: bring the header back too.
    val reselect = com.streamtube.app.ui.LocalTabReselect.current
    androidx.compose.runtime.LaunchedEffect(reselect) { reselect.collect { settle(0f) } }
    val density = LocalDensity.current
    Box(modifier.fillMaxSize().nestedScroll(connection)) {
        val top = with(density) { headerHeight.toDp() }
        content(PaddingValues(top = top))
        Box(
            Modifier.fillMaxWidth()
                .offset { IntOffset(0, offset.roundToInt()) }
                .onSizeChanged { headerHeight = it.height }
                .background(MaterialTheme.colorScheme.background).pageLight()
        ) { header() }
        Box(Modifier.fillMaxWidth().windowInsetsTopHeight(WindowInsets.statusBars).background(MaterialTheme.colorScheme.background).pageLight())
    }
}

@Composable
fun AppLogo(modifier: Modifier = Modifier) {
    Row(modifier, verticalAlignment = Alignment.CenterVertically) {
        Image(wovenPicture(R.drawable.ic_logo_badge), null, Modifier.size(28.dp))
        Spacer(Modifier.width(7.dp))
        Text(
            buildAnnotatedString {
                withStyle(SpanStyle(color = MaterialTheme.colorScheme.onSurface)) { append("BBM-") }
                withStyle(SpanStyle(color = MaterialTheme.colorScheme.primary)) { append("Tube") }
            },
            fontSize = 19.sp, fontWeight = FontWeight.Bold, letterSpacing = (-0.5).sp,
            color = MaterialTheme.colorScheme.onSurface, maxLines = 1,
        )
    }
}

/** Top bar of the four main tabs: logo, search and settings. */
@Composable
fun MainTopBar(extraActions: @Composable RowScope.() -> Unit = {}) {
    val actions = LocalActions.current
    Row(
        Modifier.fillMaxWidth().statusBarsPadding().height(52.dp).padding(start = 14.dp, end = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        AppLogo()
        Spacer(Modifier.weight(1f))
        extraActions()
        if (com.streamtube.app.ui.LocalSettings.current.incognito) {
            val c = com.streamtube.app.ui.LocalContainer.current
            IconButton(onClick = {
                c.scope.launch { c.settings.set(com.streamtube.app.data.prefs.K.incognito, false) }
                actions.toast("Incognito is off")
            }) { Icon(Icons.Outlined.VisibilityOff, "Incognito is on. Turn it off", tint = MaterialTheme.colorScheme.primary) }
        }
        IconButton(onClick = { actions.openSearch() }) { Icon(Icons.Outlined.Search, stringResource(R.string.action_search), Modifier.size(22.dp)) }
        IconButton(onClick = { actions.moveChannels() }) { Icon(Icons.Outlined.QrCodeScanner, "Move channels by QR code", Modifier.size(22.dp)) }
        // The row is full on a phone; there the microphone is in the bottom bar.
        if (!com.streamtube.app.ui.LocalSettings.current.incognito && androidx.compose.ui.platform.LocalConfiguration.current.screenWidthDp >= 480) IconButton(onClick = { actions.listen() }) { Icon(Icons.Outlined.Mic, "Search by voice", Modifier.size(22.dp)) }
        NoticeBell()
        IconButton(onClick = { actions.openSettings() }) { Icon(Icons.Outlined.Settings, stringResource(R.string.action_settings), Modifier.size(22.dp)) }
    }
}

/** The way to the notification centre: how many are new, and a ring that fills while an update is fetched. */
@Composable
private fun NoticeBell() {
    val c = com.streamtube.app.ui.LocalContainer.current
    val actions = LocalActions.current
    val news by androidx.compose.runtime.remember { c.notices.unread }.collectAsState(0)
    val update by c.updater.state.collectAsState()
    val getting = update as? com.streamtube.app.data.update.UpdateState.Downloading
    val accent = MaterialTheme.colorScheme.primary
    val track = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.14f)
    IconButton(onClick = { actions.openNotices() }) {
        Box(
            Modifier.size(34.dp).drawBehind {
                if (getting == null) return@drawBehind
                val line = androidx.compose.ui.graphics.drawscope.Stroke(2.dp.toPx(), cap = androidx.compose.ui.graphics.StrokeCap.Round)
                val at = Offset(1.dp.toPx(), 1.dp.toPx()); val room = androidx.compose.ui.geometry.Size(size.width - at.x * 2, size.height - at.y * 2)
                drawArc(track, 0f, 360f, false, at, room, style = line)
                drawArc(accent, -90f, 360f * getting.progress.coerceAtLeast(0.02f), false, at, room, style = line)
            },
            contentAlignment = Alignment.Center,
        ) {
            Icon(if (news > 0) Icons.Filled.Notifications else Icons.Outlined.Notifications, if (news > 0) "Notifications, $news new" else "Notifications", Modifier.size(if (getting != null) 18.dp else 22.dp))
            if (news > 0) Box(
                Modifier.align(Alignment.TopEnd).offset(x = 3.dp, y = (-1).dp).defaultMinSize(16.dp, 16.dp).clip(androidx.compose.foundation.shape.CircleShape)
                    .background(accent).padding(horizontal = 4.dp).clearAndSetSemantics { },
                contentAlignment = Alignment.Center,
            ) { Text(if (news > 99) "99+" else "$news", color = MaterialTheme.colorScheme.onPrimary, fontSize = 10.sp, lineHeight = 12.sp, fontWeight = FontWeight.Bold) }
        }
    }
}

/** Top bar of secondary pages: back arrow, title and actions. */
@Composable
fun BackTopBar(title: String, subtitle: String? = null, actions: @Composable RowScope.() -> Unit = {}) {
    val app = LocalActions.current
    // The remote has its own Back key.
    if (com.streamtube.app.ui.LocalTelevision.current) return com.streamtube.app.ui.screens.tv.TvHeader(title, subtitle, actions)
    Row(
        Modifier.fillMaxWidth().statusBarsPadding().height(52.dp).padding(horizontal = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        IconButton(onClick = { app.back() }) { Icon(Icons.AutoMirrored.Filled.ArrowBack, stringResource(R.string.action_back)) }
        Column(Modifier.weight(1f).padding(start = 4.dp)) {
            Text(title, style = MaterialTheme.typography.titleLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (subtitle != null) Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
        }
        actions()
    }
}
