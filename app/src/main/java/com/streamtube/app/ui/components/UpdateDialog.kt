package com.streamtube.app.ui.components

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import com.streamtube.app.ui.components.GlassDialog
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.streamtube.app.data.update.AppUpdater
import com.streamtube.app.data.update.UpdateState

/** A new version: what changed, its download, and the way in. */
@Composable
fun UpdateDialog(updater: AppUpdater) {
    val shown by updater.dialog.collectAsState()
    val state by updater.state.collectAsState()
    if (!shown) return
    val s = state
    val release = when (s) {
        is UpdateState.Available -> s.release
        is UpdateState.Downloading -> s.release
        is UpdateState.Installing -> s.release
        is UpdateState.Error -> s.release ?: return
        else -> return
    }
    GlassDialog(
        onDismissRequest = { updater.showDialog(false) },
        title = { Text("BBM-Tube ${release.version}") },
        text = {
            Column {
                if (release.notes.isNotBlank()) Text(release.notes, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.heightIn(max = 260.dp).verticalScroll(rememberScrollState()))
                Spacer(Modifier.height(12.dp))
                when (s) {
                    is UpdateState.Downloading -> {
                        LinearProgressIndicator(progress = { s.progress }, modifier = Modifier.fillMaxWidth())
                        Spacer(Modifier.height(4.dp))
                        Text("Downloading, ${(s.progress * 100).toInt()}%", style = MaterialTheme.typography.bodySmall)
                    }
                    is UpdateState.Installing -> Text("Installing. BBM-Tube closes for a moment.", style = MaterialTheme.typography.bodySmall)
                    is UpdateState.Error -> Text(s.message, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                    else -> Text("Your subscriptions, history and settings are kept.", style = MaterialTheme.typography.bodySmall)
                }
            }
        },
        confirmButton = {
            if (s is UpdateState.Available || s is UpdateState.Error) TextButton(onClick = { updater.install(release) }) { Text(if (s is UpdateState.Error) "Try again" else "Update") }
        },
        dismissButton = { TextButton(onClick = { updater.showDialog(false) }) { Text(if (s is UpdateState.Available) "Later" else "Hide") } },
    )
}
