package com.streamtube.app.ui.screens.tv

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.streamtube.app.ui.components.pressable
import com.streamtube.app.ui.theme.StreamTubeTheme

/** True where buttons lie on the picture, which is dark at its edges in either theme. */
val LocalOverVideo = staticCompositionLocalOf { false }

/** True inside a pane that several buttons share: they have no glass of their own there. */
val LocalInPane = staticCompositionLocalOf { false }

/** One pane of glass under a group of buttons. */
@Composable
fun TvPane(content: @Composable androidx.compose.foundation.layout.RowScope.() -> Unit) = Row(Modifier.clip(RoundedCornerShape(25.dp)).drawBehind { drawRect(Brush.verticalGradient(listOf(Color.White.copy(alpha = 0.17f), Color.White.copy(alpha = 0.09f)))) }
    .border(0.8.dp, Brush.linearGradient(listOf(Color.White.copy(alpha = 0.42f), Color.White.copy(alpha = 0.10f), Color.White.copy(alpha = 0.26f))), RoundedCornerShape(25.dp)).padding(2.dp), horizontalArrangement = Arrangement.spacedBy(3.dp), verticalAlignment = Alignment.CenterVertically) {
    androidx.compose.runtime.CompositionLocalProvider(LocalInPane provides true) { content() }
}

/** A round glass button; the remote fills it with white light and shows its name. */
@Composable
fun TvRound(icon: ImageVector?, label: String, modifier: Modifier = Modifier, named: Boolean = false, grows: Boolean = true, on: Boolean = false, onReach: ((String?) -> Unit)? = null, onClick: () -> Unit) {
    var focused by remember { mutableStateOf(false) }
    val grow by animateFloatAsState(if (focused) 1.045f else 1f, spring(dampingRatio = 0.88f, stiffness = 520f), label = "tvButton")
    val base = if (LocalOverVideo.current) Color.White else androidx.compose.material3.MaterialTheme.colorScheme.onSurface
    val shape = RoundedCornerShape(23.dp)
    val bare = LocalInPane.current
    Row(
        modifier.graphicsLayer { scaleX = grow; scaleY = grow }.onFocusChanged { if (it.isFocused != focused) onReach?.invoke(label.takeIf { _ -> it.isFocused }); focused = it.isFocused }.height(46.dp).defaultMinSize(minWidth = 46.dp).clip(shape)
            .drawBehind {
                if (on || !bare) drawRect(base.copy(alpha = if (on) 0.30f else 0.13f))
                if (focused) drawRect(base.copy(alpha = 0.95f))
            }
            .border(if (focused) 2.dp else 1.dp, base.copy(alpha = if (focused) 0.94f else if (bare) 0f else 0.24f), shape)
            .pressable(onClick = onClick, corner = 23.dp, highlight = false, ring = false).semantics { contentDescription = label }.padding(horizontal = 11.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.Center,
    ) {
        val ink = if (focused) (if (LocalOverVideo.current) Color(0xFF0B0D12) else androidx.compose.material3.MaterialTheme.colorScheme.background) else base
        if (icon != null) Icon(icon, null, Modifier.size(24.dp), tint = ink)
        if (named || (focused && grows)) Text(label, color = ink, fontSize = 13.5.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, modifier = Modifier.padding(start = 7.dp, end = 4.dp))
    }
}

/** The channel in a row of buttons: its picture and its name, as wide as [nameWidth] allows. */
@Composable
fun TvChannel(name: String, avatar: String?, nameWidth: androidx.compose.ui.unit.Dp, onReach: ((String?) -> Unit)? = null, onClick: () -> Unit) {
    var focused by remember { mutableStateOf(false) }
    val grow by animateFloatAsState(if (focused) 1.03f else 1f, spring(dampingRatio = 0.88f, stiffness = 520f), label = "tvChannel")
    Row(
        Modifier.graphicsLayer { scaleX = grow; scaleY = grow }.onFocusChanged { if (it.isFocused != focused) onReach?.invoke("Open the channel".takeIf { _ -> it.isFocused }); focused = it.isFocused }
            .height(46.dp).clip(RoundedCornerShape(23.dp)).drawBehind { if (focused) drawRect(Color.White.copy(alpha = 0.95f)) }
            .pressable(onClick = onClick, corner = 23.dp, highlight = false, ring = false).semantics { contentDescription = "Open the channel $name" }.padding(start = 6.dp, end = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        com.streamtube.app.ui.components.Avatar(avatar, 34.dp, Modifier.border(1.dp, Color.White.copy(alpha = 0.5f), androidx.compose.foundation.shape.CircleShape), name = name)
        if (nameWidth >= 56.dp) Text(name, Modifier.padding(start = 9.dp).widthIn(max = nameWidth), color = if (focused) Color(0xFF0B0D12) else Color.White, fontSize = 14.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
    }
}
