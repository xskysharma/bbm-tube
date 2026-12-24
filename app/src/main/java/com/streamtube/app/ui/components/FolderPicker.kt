package com.streamtube.app.ui.components

import android.content.ActivityNotFoundException
import android.net.Uri
import android.text.format.Formatter
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.streamtube.app.data.prefs.K
import com.streamtube.app.download.Folders
import com.streamtube.app.ui.LocalActions
import com.streamtube.app.ui.LocalContainer
import com.streamtube.app.ui.LocalSettings
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Opens Android's folder picker, which lists the phone, SD cards and USB drives, and keeps the choice. */
@Composable
fun rememberFolderPicker(): () -> Unit {
    val c = LocalContainer.current
    val actions = LocalActions.current
    val context = LocalContext.current
    val current = LocalSettings.current.dlFolder
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        if (uri != null) runCatching { Folders.keep(context, uri, current) }
            .onSuccess {
                c.scope.launch { c.settings.set(K.dlFolder, uri.toString()) }
                actions.toast("Downloads go to ${Folders.name(context, uri.toString())}")
            }
            .onFailure { actions.toast("Android doesn't let apps save there. Pick another folder.") }
    }
    return {
        try { picker.launch(current.takeIf { it.isNotEmpty() }?.let(Uri::parse)) } catch (_: ActivityNotFoundException) { actions.toast("This device has no folder picker") }
    }
}

/** Where downloads go and how much room is left there, with a way to change it. */
@Composable
fun FolderRow(modifier: Modifier = Modifier) {
    val c = LocalContainer.current
    val s = LocalSettings.current
    val context = LocalContext.current
    val pick = rememberFolderPicker()
    val ok = s.dlFolder.isEmpty() || Folders.usable(context, s.dlFolder)
    val free by produceState<Long?>(null, s.dlFolder) { value = withContext(Dispatchers.IO) { Folders.freeSpace(context, s.dlFolder) } }
    val place = when {
        s.dlFolder.isNotEmpty() -> Folders.name(context, s.dlFolder)
        s.dlPublicFolder -> "Phone storage › Download › BBM-Tube"
        else -> "BBM-Tube's own folder"
    }
    Column(modifier.fillMaxWidth().padding(vertical = 8.dp)) {
        Text("Save to", style = MaterialTheme.typography.bodyLarge)
        Text(place, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        when {
            !ok -> Text("This folder can't be reached, so files go to Download/BBM-Tube.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
            free != null -> Text("${Formatter.formatShortFileSize(context, free!!)} free", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            TextButton(onClick = pick) { Text("Choose folder or SD card") }
            if (s.dlFolder.isNotEmpty()) TextButton(onClick = { c.scope.launch { c.settings.set(K.dlFolder, "") } }) { Text("Use the usual one") }
        }
    }
}
