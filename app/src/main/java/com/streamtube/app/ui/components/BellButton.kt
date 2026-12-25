package com.streamtube.app.ui.components

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.NotificationsActive
import androidx.compose.material.icons.outlined.NotificationsNone
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.ContextCompat
import com.streamtube.app.ui.LocalActions
import com.streamtube.app.ui.LocalContainer
import kotlinx.coroutines.launch

/** Turns notifications about a channel's new uploads on or off. Works without subscribing. */
@Composable
fun BellButton(channelUrl: String, name: String, modifier: Modifier = Modifier) {
    if (channelUrl.isBlank()) return
    val c = LocalContainer.current
    val actions = LocalActions.current
    val context = LocalContext.current
    val on by remember(channelUrl) { c.bells.isOn(channelUrl) }.collectAsState(false)
    val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (!granted) actions.toast("Android blocks BBM-Tube's notifications", "Settings") { com.streamtube.app.ui.screens.notices.openNoticeSettings(context) }
    }
    IconButton(onClick = {
        val turnOn = !on
        c.scope.launch { c.bells.set(channelUrl, name, turnOn) }
        if (turnOn && Build.VERSION.SDK_INT >= 33 && ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
            ask.launch(Manifest.permission.POST_NOTIFICATIONS)
        } else actions.toast(if (turnOn) "You'll be told when $name uploads" else "No more notifications from $name")
    }, modifier = modifier) {
        Icon(
            if (on) Icons.Filled.NotificationsActive else Icons.Outlined.NotificationsNone,
            if (on) "Turn off notifications" else "Notify me about new videos",
            tint = if (on) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
        )
    }
}
