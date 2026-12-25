package com.streamtube.app.ui.screens.watch

import androidx.compose.animation.core.tween
import androidx.compose.foundation.border
import androidx.compose.foundation.focusGroup
import androidx.compose.ui.focus.focusRestorer
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.PlaylistAdd
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.Person
import androidx.compose.material.icons.outlined.ThumbUp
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
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.streamtube.app.data.Rating
import com.streamtube.app.player.PlayerManager
import com.streamtube.app.player.PlayerState
import com.streamtube.app.ui.LocalActions
import com.streamtube.app.ui.LocalSettings
import com.streamtube.app.ui.components.Avatar
import com.streamtube.app.ui.components.rememberRichText
import com.streamtube.app.ui.screens.tv.TvPill
import com.streamtube.app.util.Format
import kotlinx.coroutines.launch

/** Everything about the video beside its picture: what can be done with it, then its description, which up and down scroll. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun TvDetails(manager: PlayerManager, state: PlayerState, vm: WatchViewModel, onSave: () -> Unit, onDownload: () -> Unit) {
    val actions = LocalActions.current
    val s = LocalSettings.current
    val video = state.current ?: return
    val d = state.details
    val subscribed by vm.subscribed.collectAsState()
    val rating by vm.rating.collectAsState()
    val votes by vm.votes.collectAsState()
    val scroll = rememberScrollState()
    val scope = rememberCoroutineScope()
    var reading by remember { mutableStateOf(false) }
    val res = LocalResources.current
    Column(Modifier.fillMaxSize().padding(horizontal = 18.dp, vertical = 14.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(d?.title ?: video.title, color = MaterialTheme.colorScheme.onSurface, fontSize = 19.sp, lineHeight = 24.sp, fontWeight = FontWeight.ExtraBold, maxLines = 3, overflow = TextOverflow.Ellipsis)
        Row(verticalAlignment = Alignment.CenterVertically) {
            Avatar(d?.channelAvatar ?: video.channelAvatar, 38.dp, name = d?.channelName ?: video.channelName)
            Column(Modifier.padding(start = 11.dp)) {
                Text(d?.channelName ?: video.channelName, color = MaterialTheme.colorScheme.onSurface, fontSize = 15.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                val views = d?.viewCount ?: video.viewCount
                Text(Format.meta(if (views < 0 || s.hideViewCounts) null else Format.views(res, views), Format.uploadTime(res, d?.uploadedAt ?: video.uploadedAt, d?.uploadedText ?: video.uploadedText)), color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 12.5.sp, maxLines = 1)
            }
        }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            val url = d?.channelUrl?.ifBlank { null } ?: video.channelUrl
            if (d != null) TvPill(if (subscribed) "Subscribed" else "Subscribe", icon = if (subscribed) Icons.Outlined.Check else null, chosen = subscribed) { vm.toggleSubscribe() }
            if (d != null) TvPill((d.likeCount.takeIf { it >= 0 } ?: votes?.likes)?.takeIf { it >= 0 }?.let { Format.compact(res, it) } ?: "Like", icon = Icons.Outlined.ThumbUp, chosen = rating == Rating.Liked) { vm.toggleLike() }
            TvPill("Save", icon = Icons.AutoMirrored.Outlined.PlaylistAdd, onClick = onSave)
            if (d?.isLive != true) TvPill("Download", icon = Icons.Outlined.Download, onClick = onDownload)
            if (url.isNotBlank()) TvPill("Channel", icon = Icons.Outlined.Person) { actions.openChannel(url, video.channelName) }
        }
        val text = d?.description.orEmpty()
        if (text.isNotBlank() && !s.hideDescription) {
            val edge = if (reading) MaterialTheme.colorScheme.primary else Color.Transparent
            Column(
                Modifier.weight(1f).fillMaxWidth().onFocusChanged { reading = it.isFocused }
                    .onKeyEvent { e ->
                        val step = when (e.key) { Key.DirectionDown -> 220f; Key.DirectionUp -> -220f; else -> 0f }
                        val room = if (step > 0) scroll.canScrollForward else scroll.canScrollBackward
                        if (step == 0f || !room) false else { if (e.type == KeyEventType.KeyDown) scope.launch { scroll.animateScrollBy(step, tween(160)) }; true }
                    }
                    .focusable().border(2.dp, edge, RoundedCornerShape(16.dp)).padding(12.dp).verticalScroll(scroll),
            ) {
                Text(rememberRichText(text, d?.descriptionIsHtml == true) {}, color = MaterialTheme.colorScheme.onSurface, fontSize = 14.sp, lineHeight = 21.sp)
            }
        }
        val next = remember(state.queue, state.queueIndex, state.details) { upNextList(state) }
        if (next.isNotEmpty()) Column {
            Text(state.queueTitle ?: "Up next", color = MaterialTheme.colorScheme.onSurface, fontSize = 15.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            androidx.compose.foundation.lazy.LazyRow(
                Modifier.focusRestorer().focusGroup(), contentPadding = androidx.compose.foundation.layout.PaddingValues(start = 6.dp, end = 6.dp, top = 9.dp, bottom = 2.dp), horizontalArrangement = Arrangement.spacedBy(13.dp),
            ) { items(next.size, key = { next[it].id }) { i -> com.streamtube.app.ui.screens.tv.TvCard(next[i], 0f, width = 140.dp) { manager.playFrom(state, next[i]) } } }
        }
    }
}
