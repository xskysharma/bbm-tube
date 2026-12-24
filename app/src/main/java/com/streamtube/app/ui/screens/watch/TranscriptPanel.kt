package com.streamtube.app.ui.screens.watch

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.MoreVert
import androidx.compose.material.icons.outlined.MyLocation
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material.icons.outlined.Subtitles
import androidx.compose.material3.CircularProgressIndicator
import com.streamtube.app.ui.components.GlassMenu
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
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.streamtube.app.data.captions.Cue
import com.streamtube.app.data.captions.Transcript
import com.streamtube.app.data.model.VideoDetails
import com.streamtube.app.player.PlayerManager
import com.streamtube.app.ui.LocalActions
import com.streamtube.app.ui.theme.StreamTubeTheme
import com.streamtube.app.util.Format

/** The words of the video: follows along, can be searched, and a tap on a line plays from it. */
@Composable
fun TranscriptPanel(manager: PlayerManager, d: VideoDetails, onClose: () -> Unit) {
    val context = LocalContext.current
    val actions = LocalActions.current
    var track by remember(d.id) { mutableStateOf(Transcript.pick(d.captions)) }
    var reload by remember { mutableIntStateOf(0) }
    val loaded by produceState<Result<List<Cue>>?>(null, track, reload) {
        value = null
        value = track?.let { t -> runCatching { Transcript.load(t) } } ?: Result.success(emptyList())
    }
    var query by remember { mutableStateOf("") }
    var follow by remember { mutableStateOf(true) }
    var menu by remember { mutableStateOf(false) }
    val cues = loaded?.getOrNull().orEmpty()
    val shown = remember(cues, query) { if (query.isBlank()) cues else cues.filter { it.text.contains(query.trim(), ignoreCase = true) } }

    PanelScaffold("Transcript", subtitle = track?.label, onClose = onClose) {
        Column(Modifier.fillMaxSize()) {
            Row(Modifier.fillMaxWidth().padding(start = 12.dp, end = 4.dp, top = 8.dp, bottom = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                OutlinedTextField(
                    query, { query = it }, singleLine = true, placeholder = { Text("Search the words") },
                    leadingIcon = { Icon(Icons.Outlined.Search, null) },
                    trailingIcon = if (query.isEmpty()) null else ({ IconButton(onClick = { query = "" }) { Icon(Icons.Outlined.Close, "Clear") } }),
                    shape = RoundedCornerShape(24.dp), modifier = Modifier.weight(1f),
                )
                IconButton(onClick = { follow = !follow }) {
                    Icon(Icons.Outlined.MyLocation, if (follow) "Stop following the video" else "Follow the video", tint = if (follow) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Box {
                    IconButton(onClick = { menu = true }) { Icon(Icons.Outlined.MoreVert, "Transcript options") }
                    GlassMenu(menu, { menu = false }) {
                        DropdownMenuItem({ Text("Copy all text") }, {
                            menu = false
                            (context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager).setPrimaryClip(ClipData.newPlainText("Transcript", Transcript.toText(cues)))
                        }, leadingIcon = { Icon(Icons.Outlined.ContentCopy, null) }, enabled = cues.isNotEmpty())
                        DropdownMenuItem({ Text("Share as text") }, { menu = false; shareTranscript(context, d.title, "txt", Transcript.toText(cues)) }, leadingIcon = { Icon(Icons.Outlined.Share, null) }, enabled = cues.isNotEmpty())
                        DropdownMenuItem({ Text("Share as subtitles (SRT)") }, { menu = false; shareTranscript(context, d.title, "srt", Transcript.toSrt(cues)) }, leadingIcon = { Icon(Icons.Outlined.Subtitles, null) }, enabled = cues.isNotEmpty())
                        d.captions.forEach { t ->
                            DropdownMenuItem({ Text(t.label, color = if (t == track) MaterialTheme.colorScheme.primary else Color.Unspecified) }, { menu = false; track = t })
                        }
                    }
                }
            }
            val r = loaded
            when {
                r == null -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
                r.isFailure -> Column(Modifier.fillMaxSize().padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    Text("Couldn't load the transcript. ${r.exceptionOrNull()?.message.orEmpty()}", style = MaterialTheme.typography.bodyMedium)
                    TextButton(onClick = { reload++ }) { Text("Retry") }
                }
                shown.isEmpty() -> Text(
                    if (cues.isEmpty()) "This video has no captions, so there is no transcript." else "No line has \"${query.trim()}\".",
                    style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(24.dp),
                )
                else -> CueList(manager, shown, query.trim(), follow && query.isBlank())
            }
        }
    }
}

@Composable
internal fun CueList(manager: PlayerManager, cues: List<Cue>, query: String, follow: Boolean) {
    val progress by manager.progress.collectAsState()
    val current by remember(cues) { derivedStateOf { Transcript.indexAt(cues, progress.positionMs) } }
    val list = rememberLazyListState(initialFirstVisibleItemIndex = remember(cues) { (Transcript.indexAt(cues, manager.progress.value.positionMs) - 2).coerceAtLeast(0) })
    LaunchedEffect(current, follow) {
        // Not while a finger is on the list.
        if (follow && current >= 0 && !list.isScrollInProgress) list.animateScrollToItem((current - 2).coerceAtLeast(0))
    }
    val mark = MaterialTheme.colorScheme.primary
    LazyColumn(Modifier.fillMaxSize(), state = list, contentPadding = PaddingValues(bottom = 32.dp)) {
        itemsIndexed(cues, key = { i, _ -> i }) { i, cue ->
            val on = i == current && query.isEmpty()
            Row(
                Modifier.fillMaxWidth().background(if (on) StreamTubeTheme.extra.chip else Color.Transparent)
                    .clickable { manager.seekTo(cue.startMs) }.padding(horizontal = 16.dp, vertical = 9.dp),
            ) {
                Text(
                    Format.position(cue.startMs), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.secondary,
                    modifier = Modifier.width(58.dp).padding(top = 2.dp),
                )
                val text = remember(cue.text, query, mark) {
                    buildAnnotatedString {
                        append(cue.text)
                        if (query.isNotEmpty()) {
                            var at = cue.text.indexOf(query, ignoreCase = true)
                            while (at >= 0) {
                                addStyle(SpanStyle(color = mark, fontWeight = FontWeight.Bold), at, at + query.length)
                                at = cue.text.indexOf(query, at + query.length, ignoreCase = true)
                            }
                        }
                    }
                }
                Text(text, style = MaterialTheme.typography.bodyMedium, fontWeight = if (on) FontWeight.SemiBold else FontWeight.Normal)
            }
        }
    }
}

private fun shareTranscript(context: Context, title: String, ext: String, body: String) {
    val dir = java.io.File(context.cacheDir, "shared").apply { mkdirs() }
    val file = java.io.File(dir, com.streamtube.app.download.DownloadRepository.sanitize(title) + "." + ext).apply { writeText(body) }
    val uri = androidx.core.content.FileProvider.getUriForFile(context, context.packageName + ".files", file)
    val send = Intent(Intent.ACTION_SEND).setType(if (ext == "srt") "application/x-subrip" else "text/plain").putExtra(Intent.EXTRA_STREAM, uri).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    context.startActivity(Intent.createChooser(send, title).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
}

/** Captions translated on the phone, drawn where the player's own captions go. */
@Composable
fun TranslatedCaptions(manager: PlayerManager, videoId: String, scale: Float, boxed: Boolean, modifier: Modifier = Modifier) {
    val translator = com.streamtube.app.ui.LocalContainer.current.translator
    val t by translator.state.collectAsState()
    if (t.target == null || t.videoId != videoId) return
    val progress by manager.progress.collectAsState()
    val cue = t.cues.getOrNull(Transcript.indexAt(t.cues, progress.positionMs))?.takeIf { progress.positionMs < it.endMs + 300 }
    val text = cue?.text ?: t.error ?: t.status?.takeIf { t.cues.isEmpty() } ?: return
    Text(
        text, color = Color.White, textAlign = androidx.compose.ui.text.style.TextAlign.Center,
        style = MaterialTheme.typography.bodyLarge.copy(
            fontSize = MaterialTheme.typography.bodyLarge.fontSize * scale, fontWeight = FontWeight.Medium,
            shadow = if (boxed) null else androidx.compose.ui.graphics.Shadow(Color.Black, blurRadius = 8f),
        ),
        modifier = modifier.padding(horizontal = 24.dp).clip(RoundedCornerShape(4.dp))
            .then(if (boxed) Modifier.background(Color.Black.copy(alpha = 0.75f)) else Modifier).padding(horizontal = 8.dp, vertical = 3.dp),
    )
}
