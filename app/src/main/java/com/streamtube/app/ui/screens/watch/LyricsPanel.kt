package com.streamtube.app.ui.screens.watch

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.streamtube.app.data.model.VideoDetails
import com.streamtube.app.data.services.Lyrics
import com.streamtube.app.data.services.SongLyrics
import com.streamtube.app.player.PlayerManager

/** The words of a song. Timed ones follow the singing, and a tap on a line plays from it. */
@Composable
fun LyricsPanel(manager: PlayerManager, d: VideoDetails, onClose: () -> Unit) {
    var reload by remember { mutableIntStateOf(0) }
    val found by produceState<Result<SongLyrics?>?>(null, d.id, reload) {
        value = null
        value = runCatching { Lyrics.find(d.title, d.channelName, d.durationSec) }
    }
    val song = found?.getOrNull()
    PanelScaffold("Lyrics", subtitle = song?.let { "${it.track} • ${it.artist}" }, onClose = onClose) {
        val r = found
        when {
            r == null -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
            r.isFailure -> Column(Modifier.fillMaxSize().padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                Text("Couldn't load the lyrics. ${r.exceptionOrNull()?.message.orEmpty()}", style = MaterialTheme.typography.bodyMedium)
                TextButton(onClick = { reload++ }) { Text("Retry") }
            }
            song == null -> Text(
                "LRCLIB, the free lyrics library, doesn't have this song yet.",
                style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(24.dp),
            )
            song.cues.isNotEmpty() -> CueList(manager, song.cues, "", follow = true)
            else -> Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp)) {
                Text("These lyrics have no timing, so they don't follow the song.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text(song.plain, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.padding(top = 12.dp, bottom = 32.dp))
            }
        }
    }
}
