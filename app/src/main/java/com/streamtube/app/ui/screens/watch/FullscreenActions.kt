package com.streamtube.app.ui.screens.watch

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.Comment
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.ThumbDown
import androidx.compose.material.icons.filled.ThumbUp
import androidx.compose.material.icons.automirrored.outlined.PlaylistAdd
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material.icons.automirrored.outlined.Reply
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.material.icons.outlined.ThumbDown
import androidx.compose.material.icons.outlined.ThumbUp
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.streamtube.app.data.Rating
import com.streamtube.app.player.PlayerState
import com.streamtube.app.ui.LocalActions
import com.streamtube.app.ui.LocalSettings
import androidx.compose.ui.platform.LocalResources
import com.streamtube.app.util.Format

/** The row under the fullscreen seek bar, like YouTube's: like, dislike, comments, save, share. */
@Composable
fun FullscreenActions(vm: WatchViewModel, state: PlayerState, onComments: () -> Unit, onSave: () -> Unit, onMore: () -> Unit = {}, commentsOpen: Boolean = false, atMs: () -> Long?) {
    val actions = LocalActions.current
    val settings = LocalSettings.current
    val rating by vm.rating.collectAsState()
    val votes by vm.votes.collectAsState()
    val comments by vm.comments.collectAsState()
    val live by vm.liveChat.collectAsState()
    val d = state.details
    val liked = rating == Rating.Liked
    val disliked = rating == Rating.Disliked
    Row(
        Modifier.height(32.dp).videoGlass(RoundedCornerShape(16.dp), writing = true).horizontalScroll(rememberScrollState()).padding(horizontal = 3.dp),
        horizontalArrangement = Arrangement.spacedBy(2.dp), verticalAlignment = Alignment.CenterVertically,
    ) {
        val likes = (d?.likeCount?.takeIf { it >= 0 } ?: votes?.likes)?.takeIf { it >= 0 }
        FsButton(if (liked) Icons.Filled.ThumbUp else Icons.Outlined.ThumbUp, likes?.let { Format.compact(LocalResources.current, it + if (liked) 1 else 0) } ?: "Like") { vm.toggleLike() }
        FsButton(if (disliked) Icons.Filled.ThumbDown else Icons.Outlined.ThumbDown, votes?.dislikes?.takeIf { it >= 0 }?.let { Format.compact(LocalResources.current, it + if (disliked) 1 else 0) } ?: "Dislike") { vm.toggleDislike() }
        if (!settings.hideComments) {
            val label = if (live != null) "Live chat" else comments?.state?.collectAsState()?.value?.countText ?: "Comments"
            FsButton(Icons.AutoMirrored.Outlined.Comment, label, selected = commentsOpen, onClick = onComments)
        }
        FsButton(Icons.AutoMirrored.Outlined.PlaylistAdd, "Save", onClick = onSave)
        state.current?.let { v -> FsButton(Icons.AutoMirrored.Outlined.Reply, "Share", mirrorIcon = true) { actions.shareVideo(v, if (v.isLive) null else atMs()) } }
        if (state.details?.related?.any { it is com.streamtube.app.data.model.VideoItem } == true) {
            FsButton(Icons.Filled.KeyboardArrowUp, "More videos", onClick = onMore)
        }
    }
}

/** An icon, with its number when it has one; the word itself is only for a screen reader. */
@Composable
private fun FsButton(icon: ImageVector, label: String, selected: Boolean = false, mirrorIcon: Boolean = false, onClick: () -> Unit) {
    val bg by androidx.compose.animation.animateColorAsState(if (selected) Color.White else Color.Transparent, label = "fsBg")
    val fg = if (selected) Color.Black else Color.White
    val number = label.takeIf { it.firstOrNull()?.isDigit() == true }?.substringBefore(' ')?.takeIf { it != "0" }
        ?.let { n -> if (n.any(Char::isLetter)) n else n.filter(Char::isDigit).toLongOrNull()?.let { Format.compact(LocalResources.current, it) } ?: n }
    Row(
        Modifier.height(32.dp).clip(RoundedCornerShape(16.dp)).background(bg).clickable(onClick = onClick)
            .semantics { contentDescription = label }.padding(horizontal = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, null, tint = fg, modifier = Modifier.size(18.dp).graphicsLayer { if (mirrorIcon) scaleX = -1f })
        if (number != null) Text(number, Modifier.padding(start = 6.dp).clearAndSetSemantics { }, color = fg, fontSize = 12.sp, fontWeight = androidx.compose.ui.text.font.FontWeight.SemiBold, maxLines = 1)
    }
}
