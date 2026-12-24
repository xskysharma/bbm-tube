package com.streamtube.app.ui.components

import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.streamtube.app.data.innertube.J
import com.streamtube.app.data.innertube.J.get
import com.streamtube.app.data.model.VideoItem
import com.streamtube.app.data.prefs.K
import com.streamtube.app.data.ytdlp.DownloadFormat
import com.streamtube.app.data.ytdlp.DownloadPlan
import com.streamtube.app.ui.LocalActions
import com.streamtube.app.ui.LocalContainer
import com.streamtube.app.ui.LocalSettings
import kotlinx.coroutines.launch

/** Pick what to download. A link to another site has the link as its id, and yt-dlp looks it up. */
@Composable
fun DownloadDialog(video: VideoItem, batch: List<VideoItem> = emptyList(), onDismiss: () -> Unit) {
    val c = LocalContainer.current
    val s = LocalSettings.current
    val actions = LocalActions.current
    val otherSite = video.id.contains("://")
    var format by remember { mutableStateOf(if (s.dlAudioOnly) DownloadFormat.M4a else DownloadFormat.of(s.dlFormat)) }
    var quality by remember { mutableIntStateOf(s.dlQuality) }
    var subtitles by remember { mutableStateOf(s.dlSubtitles) }
    var cut by remember { mutableStateOf(s.dlCutSponsors) }
    // What yt-dlp says about another site's link; a link it can't read still can be tried.
    val found by produceState(video, video.id) {
        if (otherSite) runCatching { c.ytdlp.info(video.id) }.onSuccess { j ->
            value = video.copy(
                title = J.str(j["title"]) ?: video.title, channelName = J.str(j["uploader"]) ?: J.str(j["extractor_key"]).orEmpty(),
                thumbnail = J.str(j["thumbnail"]).orEmpty(), durationSec = J.double(j["duration"])?.toLong() ?: 0,
            )
        }.onFailure { value = video.copy(channelName = it.message ?: "yt-dlp can't read this link") }
    }
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        Column(Modifier.verticalScroll(rememberScrollState()).navigationBarsPadding().padding(horizontal = 20.dp).padding(bottom = 16.dp)) {
            Text(if (batch.isEmpty()) "Download" else "Download ${batch.size} videos", style = MaterialTheme.typography.titleLarge)
            Text(found.title, style = MaterialTheme.typography.bodyMedium, maxLines = 2, overflow = TextOverflow.Ellipsis, color = MaterialTheme.colorScheme.onSurfaceVariant)
            if (otherSite) Text(found.channelName.ifBlank { "Looking up this link…" }, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Spacer(Modifier.height(8.dp))
            DownloadFormat.entries.forEach { f ->
                Row(Modifier.fillMaxWidth().clickable { format = f }.padding(vertical = 2.dp), verticalAlignment = Alignment.CenterVertically) {
                    RadioButton(format == f, { format = f })
                    Column {
                        Text(f.label, style = MaterialTheme.typography.bodyLarge)
                        Text(f.detail, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
            if (!format.audio) {
                Row(Modifier.horizontalScroll(rememberScrollState()).padding(vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    HEIGHTS.forEach { h -> FilterChip(quality == h, { quality = h }, { Text(if (h == 4320) "8K" else if (h == 2160) "4K" else "${h}p") }) }
                }
                Text("If a video doesn't have this quality, the closest lower one is used.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Option("Put subtitles in the file", "English and the original language, when there are any", subtitles) { subtitles = it }
            }
            if (!otherSite) Option("Cut out sponsors", "Removes the parts SponsorBlock users marked", cut) { cut = it }
            Spacer(Modifier.height(12.dp))
            Button(onClick = {
                val plan = DownloadPlan(format, quality, subtitles && !format.audio, cut && !otherSite)
                val item = found
                // The app scope: closing the sheet would cancel a scope of its own before the download is queued.
                c.scope.launch {
                    c.settings.set(K.dlFormat, format.key)
                    c.settings.set(K.dlSubtitles, subtitles)
                    c.settings.set(K.dlCutSponsors, cut)
                    if (batch.isEmpty()) c.downloads.enqueue(item, plan) else c.downloads.enqueueAll(batch, plan)
                }
                actions.toast(if (batch.isEmpty()) "Download started" else "${batch.size} downloads queued", "View") { actions.openDownloads() }
                onDismiss()
            }, modifier = Modifier.fillMaxWidth()) { Text("Download") }
        }
    }
}

private val HEIGHTS = listOf(4320, 2160, 1440, 1080, 720, 480, 360, 240, 144)

@Composable
private fun Option(title: String, detail: String, on: Boolean, set: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth().clickable { set(!on) }.padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyLarge)
            Text(detail, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Switch(on, set)
    }
}
