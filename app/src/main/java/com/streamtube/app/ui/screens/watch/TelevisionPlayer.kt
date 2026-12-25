package com.streamtube.app.ui.screens.watch

import android.view.KeyEvent
import androidx.compose.foundation.background
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.streamtube.app.player.PlayerManager
import com.streamtube.app.player.PlayerState
import com.streamtube.app.util.Format
import kotlinx.coroutines.delay

internal fun remoteSeekMs(code: Int, repeat: Int): Long {
    val direction = when (code) {
        KeyEvent.KEYCODE_DPAD_LEFT, KeyEvent.KEYCODE_MEDIA_REWIND -> -1
        KeyEvent.KEYCODE_DPAD_RIGHT, KeyEvent.KEYCODE_MEDIA_FAST_FORWARD -> 1
        else -> return 0
    }
    return direction * if (repeat >= 8) 30_000L else 10_000L
}

@Composable
internal fun TelevisionPlayer(manager: PlayerManager, state: PlayerState, settings: () -> Unit,
                              exit: () -> Unit, modifier: Modifier) {
    val p by manager.progress.collectAsState()
    val remote = remember { FocusRequester() }
    var visible by remember { mutableStateOf(true) }
    var presses by remember { mutableIntStateOf(0) }
    val live = p.live || state.current?.isLive == true
    val seek = !live || p.canRewindLive
    LaunchedEffect(Unit) { remote.requestFocus() }
    LaunchedEffect(presses, state.isPlaying, state.current?.id) {
        visible = true
        if (state.isPlaying) { delay(4500); visible = false }
    }
    val hint = "OK  Play / pause     " + (if (seek) "◀ ▶  Seek     " else "") +
        "▲  Settings     ▼  " + (if (live && seek) "Go live" else "Details")
    BoxWithConstraints(modifier.fillMaxSize().focusRequester(remote).onPreviewKeyEvent { event ->
        val key = event.nativeKeyEvent
        val code = key.keyCode
        val delta = remoteSeekMs(code, key.repeatCount)
        val down = key.action == KeyEvent.ACTION_DOWN
        val once = down && key.repeatCount == 0
        when {
            delta != 0L -> if (down && seek && key.repeatCount % 4 == 0) manager.seekBy(delta)
            code == KeyEvent.KEYCODE_DPAD_CENTER || code == KeyEvent.KEYCODE_ENTER ||
                code == KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE -> if (once) manager.togglePlay()
            code == KeyEvent.KEYCODE_MEDIA_PLAY -> if (once) manager.player.play()
            code == KeyEvent.KEYCODE_MEDIA_PAUSE -> if (once) manager.player.pause()
            code == KeyEvent.KEYCODE_MEDIA_NEXT -> if (once && state.hasNext) manager.next()
            code == KeyEvent.KEYCODE_MEDIA_PREVIOUS -> if (once) manager.previous()
            code == KeyEvent.KEYCODE_DPAD_UP || code == KeyEvent.KEYCODE_MENU -> if (once) settings()
            code == KeyEvent.KEYCODE_DPAD_DOWN -> if (once) {
                if (live && seek) manager.goLive() else exit()
            }
            else -> return@onPreviewKeyEvent false
        }
        if (down) presses++
        true
    }.focusable().semantics { contentDescription = hint }) {
        if (state.buffering || state.loading) CircularProgressIndicator(Modifier.align(Alignment.Center), color = Color.White)
        if (visible) {
            val small = maxWidth < 650.dp
            val gutter = maxWidth * 0.05f
            val bottom = maxHeight * 0.05f
            Column(Modifier.align(Alignment.BottomCenter).fillMaxWidth()
                .background(Brush.verticalGradient(listOf(Color.Transparent, Color(0xEF080D19), Color(0xFF080D19))))
                .padding(start = gutter, end = gutter, top = 40.dp, bottom = bottom)) {
                Text(state.current?.title.orEmpty(), color = Color.White, maxLines = 1,
                    overflow = TextOverflow.Ellipsis, fontWeight = FontWeight.Bold, fontSize = if (small) 18.sp else 24.sp)
                val time = when {
                    live && !seek -> if (state.loading || state.buffering) "Connecting…" else "LIVE  •  No rewind"
                    live -> if (p.atLiveEdge) "● LIVE" else "LIVE   −" + Format.position(p.behindMs)
                    else -> Format.position(p.positionMs) + "  /  " + Format.position(p.durationMs)
                }
                Text((if (state.isPlaying) "" else "Paused    ") + time, color = if (live) Color(0xFFFF718B) else Color.White, fontSize = 16.sp)
                if (seek && p.railEndMs > 0) Seekbar(
                    positionMs = if (live && p.atLiveEdge) p.railEndMs else p.positionMs,
                    bufferedMs = p.bufferedMs, durationMs = p.railEndMs, segments = emptyList(),
                    chapters = emptyList(), onScrub = {}, onSeek = manager::seekTo, liveRail = live, resting = true,
                    modifier = Modifier.padding(bottom = 12.dp))
                Text(hint, color = Color(0xFFE2E9FF), fontSize = if (small) 13.sp else 16.sp,
                    modifier = Modifier.background(Color(0xFF212D48), RoundedCornerShape(12.dp)).padding(horizontal = 14.dp, vertical = 8.dp))
            }
        }
    }
}
