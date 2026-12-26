package com.streamtube.app.ui.transfer

import android.Manifest
import android.content.pm.PackageManager
import android.graphics.BitmapFactory
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.streamtube.app.data.transfer.HomeNetwork
import com.streamtube.app.data.transfer.Transfer
import com.streamtube.app.data.transfer.TransferCode
import com.streamtube.app.data.transfer.TransferEvent
import com.streamtube.app.data.transfer.TransferGuest
import com.streamtube.app.data.transfer.TransferHost
import com.streamtube.app.data.transfer.TransferPeer
import com.streamtube.app.ui.LocalContainer
import com.streamtube.app.ui.LocalTelevision
import com.streamtube.app.ui.components.Chip
import com.streamtube.app.ui.components.GlassSheet
import com.streamtube.app.ui.components.OnPanel
import com.streamtube.app.ui.components.PanelButton
import com.streamtube.app.ui.components.PanelShape
import com.streamtube.app.ui.components.panel
import com.streamtube.app.ui.components.remoteLands
import com.streamtube.app.ui.theme.StreamTubeTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

internal fun channels(n: Int) = if (n == 1) "1 channel" else "$n channels"

/** Moves channels to and from another device. [code]: from a link that was opened, shown before anything connects. */
@Composable
fun TransferPanel(code: String? = null, onDismiss: () -> Unit) {
    if (LocalTelevision.current) return TelevisionPanel(onDismiss)
    val scans = canScan(LocalContext.current)
    // 0 reads a code, 1 shows one, 2 keeps the channels in a file.
    var part by rememberSaveable { mutableIntStateOf(if (!scans && code == null) 1 else 0) }
    GlassSheet(onDismiss, sheetState = androidx.compose.material3.rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        Column(Modifier.verticalScroll(rememberScrollState()).padding(horizontal = 20.dp).padding(bottom = 14.dp).fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
            Text("Move your channels", style = MaterialTheme.typography.headlineSmall)
            Text(
                if (part == 2) "Keep your channels in a file, or bring them from another app. No Google account needed." else "Between phones, TVs and computers on the same Wi-Fi. No Google account needed.",
                Modifier.padding(top = 4.dp), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center,
            )
            Row(Modifier.horizontalScroll(rememberScrollState()).padding(vertical = 14.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Chip(if (scans) "Scan" else "Type a code", part == 0, Icons.Rounded.QrCodeScanner) { part = 0 }
                Chip("My code", part == 1) { part = 1 }
                Chip("Backup", part == 2) { part = 2 }
            }
            when (part) {
                0 -> ReadCode(code, scans, onDismiss)
                1 -> ShowCode { c, news -> CodeAndSteps(c, news) }
                else -> Backups()
            }
        }
    }
}

/** The channels, or everything, as a file: saved wherever the person likes, and read back from any known app's file. */
@Composable
private fun Backups() {
    val c = LocalContainer.current
    val context = LocalContext.current
    val s = com.streamtube.app.ui.LocalSettings.current
    val subs by c.library.subscriptions.collectAsState(null)
    val count = subs?.size ?: 0
    var busy by remember { mutableStateOf<String?>(null) }
    var said by rememberSaveable { mutableStateOf<String?>(null) }
    var failed by rememberSaveable { mutableStateOf(false) }
    // A backup of this app holds more than channels: which part comes back is asked.
    var whole by rememberSaveable { mutableStateOf<android.net.Uri?>(null) }

    /** In the app's own scope: closing the panel must not stop it half way. */
    fun work(doing: String, block: suspend () -> String) {
        busy = doing; said = null
        c.scope.launch {
            val r = runCatching { withContext(Dispatchers.Default) { block() } }
            withContext(Dispatchers.Main) { failed = r.isFailure; said = r.getOrElse { "That didn't work: ${it.message ?: it::class.java.simpleName}" }; busy = null }
        }
    }
    fun pick(launch: () -> Unit) {
        try { launch() } catch (_: android.content.ActivityNotFoundException) { failed = true; said = "This device has no file picker" }
    }
    suspend fun write(to: android.net.Uri, text: String) = withContext(Dispatchers.IO) { context.contentResolver.openOutputStream(to, "wt")!!.use { it.write(text.toByteArray()) } }
    val saveChannels = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
        if (uri != null) work("Saving\u2026") { val l = c.db.subscriptions().list(); write(uri, com.streamtube.app.data.backup.SubscriptionFormats.toNewPipe(l)); "${channels(l.size)} saved" }
    }
    val saveAll = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
        if (uri != null) work("Saving\u2026") { write(uri, com.streamtube.app.data.backup.FullBackup.export(c.db, c.settings)); "Everything is saved in one file" }
    }
    val open = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) work("Reading the file\u2026") {
            val format = withContext(Dispatchers.IO) { com.streamtube.app.data.backup.SubscriptionFormats.detect(com.streamtube.app.ui.screens.settings.readText(context, uri)) }
            if (format == com.streamtube.app.data.backup.SubscriptionFormats.Format.StreamTube) { withContext(Dispatchers.Main) { whole = uri }; "This file holds a full backup" }
            else com.streamtube.app.ui.screens.settings.importSubscriptions(c, context, uri)
        }
    }

    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        val from = whole
        if (from != null) {
            Text("What should come back?", style = MaterialTheme.typography.titleMedium)
            PanelButton({ whole = null; work("Restoring\u2026") { com.streamtube.app.ui.screens.settings.importSubscriptions(c, context, from) } }, main = true) { Text("Only the subscriptions") }
            PanelButton({
                whole = null
                work("Restoring\u2026") {
                    val r = com.streamtube.app.data.backup.FullBackup.restore(com.streamtube.app.ui.screens.settings.readText(context, from), c.db, c.settings)
                    c.bells.schedule()
                    "${channels(r.subscriptions)}, ${r.history} history entries and ${r.playlists} playlists came back"
                }
            }) { Text("Everything, settings included") }
            PanelButton({ whole = null; said = null }) { Text("Cancel") }
            return@Column
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            FileTile(Icons.Rounded.Subscriptions, "Save channels", if (count == 0) "None yet" else channels(count), Modifier.weight(1f), enabled = busy == null && count > 0) { pick { saveChannels.launch("bbm_tube_subscriptions.json") } }
            FileTile(Icons.Rounded.Inventory2, "Save everything", "History, playlists, settings", Modifier.weight(1f), enabled = busy == null) { pick { saveAll.launch("bbm_tube_backup.json") } }
        }
        Row(
            Modifier.fillMaxWidth().clip(RoundedCornerShape(22.dp)).background(Brush.linearGradient(StreamTubeTheme.extra.glow.map { it.copy(alpha = 0.22f) }))
                .clickable(enabled = busy == null) { pick { open.launch(arrayOf("*/*")) } }.padding(16.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(Icons.Rounded.FileOpen, null, Modifier.size(26.dp))
            Column(Modifier.weight(1f).padding(start = 14.dp)) {
                Text("Import a file", style = MaterialTheme.typography.titleMedium)
                Text("YouTube (Google Takeout), NewPipe, FreeTube, OPML or BBM-Tube", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Icon(Icons.Rounded.ChevronRight, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        val auto = s.autoBackupDays > 0
        val where = if (android.os.Build.VERSION.SDK_INT >= 29) "in Download/BBM-Tube/Backups" else "in the app's own folder, which goes with the app"
        Row(
            Modifier.fillMaxWidth().clip(RoundedCornerShape(22.dp)).background(MaterialTheme.colorScheme.onSurface.copy(alpha = 0.06f))
                .toggleable(auto, role = androidx.compose.ui.semantics.Role.Switch) { on -> c.scope.launch { c.settings.set(com.streamtube.app.data.prefs.K.autoBackupDays, if (on) 7 else 0) } }.padding(horizontal = 16.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(Icons.Rounded.EventRepeat, null, Modifier.size(24.dp))
            Column(Modifier.weight(1f).padding(horizontal = 14.dp)) {
                Text("Back up by itself", style = MaterialTheme.typography.titleSmall)
                Text(if (auto) "Every ${if (s.autoBackupDays == 1) "day" else "${s.autoBackupDays} days"}, $where" else "Every week, on this device", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            androidx.compose.material3.Switch(auto, null)
        }
        val note = busy ?: said
        if (note != null) Row(Modifier.fillMaxWidth().padding(top = 4.dp), horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) {
            if (busy != null) CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
            else Icon(if (failed) Icons.Rounded.ErrorOutline else Icons.Rounded.CheckCircle, null, Modifier.size(20.dp), tint = if (failed) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary)
            Text(note, Modifier.padding(start = 10.dp), style = MaterialTheme.typography.titleSmall)
        }
    }
}

@Composable
private fun FileTile(icon: ImageVector, title: String, detail: String, modifier: Modifier, enabled: Boolean, onClick: () -> Unit) = Column(
    modifier.clip(RoundedCornerShape(22.dp)).background(MaterialTheme.colorScheme.onSurface.copy(alpha = 0.07f)).clickable(enabled = enabled, onClick = onClick)
        .heightIn(min = 124.dp).padding(16.dp),
) {
    Box(Modifier.size(40.dp).clip(CircleShape).background(Brush.linearGradient(StreamTubeTheme.extra.glow)), contentAlignment = Alignment.Center) { Icon(icon, null, Modifier.size(21.dp), tint = MaterialTheme.colorScheme.onPrimary) }
    Text(title, Modifier.padding(top = 12.dp), style = MaterialTheme.typography.titleSmall, maxLines = 1)
    Text(detail, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 2)
}

/** The device that shows the code: listens while this is on the screen, and says what happened. */
@Composable
private fun ShowCode(content: @Composable (TransferCode?, TransferEvent?) -> Unit) {
    val c = LocalContainer.current
    val context = LocalContext.current
    var host by remember { mutableStateOf<TransferHost?>(null) }
    var news by remember { mutableStateOf<TransferEvent?>(null) }
    val tv = LocalTelevision.current
    LaunchedEffect(Unit) {
        try {
            while (true) {
                // The network can come later, or change while the code is up.
                val at = withContext(Dispatchers.IO) { HomeNetwork.address(context) }
                if (at != host?.code?.address) {
                    host?.close()
                    host = at?.let {
                        withContext(Dispatchers.IO) {
                            runCatching {
                                TransferHost(it, HomeNetwork.deviceName(context), tv, { c.db.subscriptions().list() }, { list -> c.takeIn(list) }) { e -> c.scope.launch { news = e } }
                            }.getOrNull()
                        }
                    }
                }
                delay(2_500)
            }
        } finally { host?.close() }
    }
    content(host?.code, news)
}

/** Adds the channels that aren't followed yet, and has their videos fetched. */
private suspend fun com.streamtube.app.AppContainer.takeIn(list: List<com.streamtube.app.data.db.Subscription>): Int {
    val added = library.importSubscriptions(list)
    if (added > 0) scope.launch { runCatching { feed.refresh() } }
    return added
}

private fun words(e: TransferEvent?) = when (e) {
    null -> "Waiting for the other device…"
    is TransferEvent.Joined -> "${e.device} is connected. Choose there what to move."
    is TransferEvent.Received -> if (e.added > 0) "Added ${channels(e.added)} from ${e.device}" else "${e.device} had nothing new for this device"
    is TransferEvent.Given -> "${e.device} now has ${channels(e.added)} from here"
}

@Composable
private fun News(e: TransferEvent?) {
    val done = e is TransferEvent.Received || e is TransferEvent.Given
    Row(
        Modifier.clip(RoundedCornerShape(14.dp)).background(if (done) Brush.linearGradient(StreamTubeTheme.extra.glow.map { it.copy(alpha = 0.26f) }) else SolidColor(MaterialTheme.colorScheme.onSurface.copy(alpha = 0.07f))).padding(horizontal = 14.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (done) Icon(Icons.Rounded.CheckCircle, null, Modifier.size(20.dp), tint = MaterialTheme.colorScheme.primary)
        else if (e != null) Icon(Icons.Rounded.Devices, null, Modifier.size(20.dp))
        else CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp)
        Text(words(e), Modifier.padding(start = 10.dp), style = MaterialTheme.typography.titleSmall)
    }
}

@Composable
private fun NoNetwork() = Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.padding(vertical = 24.dp)) {
    Icon(Icons.Rounded.WifiOff, null, Modifier.size(44.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
    Text("Connect to Wi-Fi first", Modifier.padding(top = 12.dp), style = MaterialTheme.typography.titleMedium)
    Text("The code appears as soon as this device is on the same network as the other one. One phone's hotspot works too.", Modifier.padding(top = 4.dp), color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center)
}

@Composable
private fun ColumnScope.CodeAndSteps(code: TransferCode?, news: TransferEvent?) {
    if (code == null) { NoNetwork(); return }
    QrCode(code.link, Modifier.size(272.dp))
    Text(
        "On the other phone, open BBM-Tube, press the QR button at the top and scan this. On a computer, type:",
        Modifier.padding(top = 14.dp), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center,
    )
    Text(code.typed, Modifier.padding(top = 6.dp, bottom = 14.dp), fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Bold, fontSize = 16.sp, textAlign = TextAlign.Center)
    News(news)
}

/** On a TV: the code as large as it can be, for a phone held on the sofa, and the three steps beside it. */
@Composable
private fun TelevisionPanel(onDismiss: () -> Unit) {
    Dialog(onDismiss, DialogProperties(usePlatformDefaultWidth = false)) {
        OnPanel {
            Row(Modifier.padding(28.dp).widthIn(max = 860.dp).panel(PanelShape).remoteLands().padding(28.dp), verticalAlignment = Alignment.CenterVertically) {
                ShowCode { code, news ->
                    if (code != null) QrCode(code.link, Modifier.size(312.dp)) else Box(Modifier.size(312.dp), contentAlignment = Alignment.Center) { NoNetwork() }
                    Column(Modifier.padding(start = 28.dp).weight(1f)) {
                        Text("Move your channels", style = MaterialTheme.typography.headlineMedium)
                        Text("To or from a phone, without a Google account.", Modifier.padding(top = 2.dp, bottom = 14.dp), color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Step(1, "Open BBM-Tube on your phone, on the same Wi-Fi.")
                        Step(2, "Press the QR button at the top, and point the camera here.")
                        Step(3, "Choose on the phone: TV to phone, phone to TV, or both.")
                        if (code != null) {
                            Text("Or type this code: ${code.typed}", Modifier.padding(top = 4.dp, bottom = 14.dp), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            News(news)
                        }
                        PanelButton(onDismiss, Modifier.padding(top = 16.dp).width(180.dp), main = news is TransferEvent.Received || news is TransferEvent.Given) { Text(if (news is TransferEvent.Received || news is TransferEvent.Given) "Done" else "Close") }
                    }
                }
            }
        }
    }
}

@Composable
private fun Step(n: Int, text: String) = Row(Modifier.padding(bottom = 10.dp), verticalAlignment = Alignment.CenterVertically) {
    Box(Modifier.size(26.dp).clip(CircleShape).background(Brush.linearGradient(StreamTubeTheme.extra.glow)), contentAlignment = Alignment.Center) { Text("$n", color = MaterialTheme.colorScheme.onPrimary, fontSize = 13.sp, fontWeight = FontWeight.Bold) }
    Text(text, Modifier.padding(start = 12.dp), style = MaterialTheme.typography.bodyMedium)
}

private sealed interface Reading {
    data object Looking : Reading
    /** A code from a link: someone else may have made it, so it waits for a press. */
    data class Asks(val code: TransferCode) : Reading
    data class Connecting(val code: TransferCode) : Reading
    data class Found(val guest: TransferGuest, val peer: TransferPeer, val here: List<com.streamtube.app.data.db.Subscription>) : Reading
    data class Moving(val from: Found) : Reading
    data class Done(val peer: TransferPeer, val came: Int, val went: Int) : Reading
    data class Failed(val message: String, val code: TransferCode?) : Reading
}

@Composable
private fun ReadCode(link: String?, scans: Boolean, onDismiss: () -> Unit) {
    val c = LocalContainer.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var at by remember { mutableStateOf<Reading>(link?.let { l -> TransferCode.read(l)?.let { Reading.Asks(it) } ?: Reading.Failed("This link isn't a BBM-Tube code.", null) } ?: Reading.Looking) }

    fun connect(code: TransferCode) {
        at = Reading.Connecting(code)
        scope.launch {
            at = runCatching {
                val guest = TransferGuest(code, HomeNetwork.deviceName(context), withContext(Dispatchers.IO) { HomeNetwork.ways(context) })
                Reading.Found(guest, guest.hello(), c.db.subscriptions().list())
            }.getOrElse {
                if (it is kotlinx.coroutines.CancellationException) throw it
                Reading.Failed("Couldn't reach the other device. Check that both are on the same Wi-Fi and that its code is still on the screen. A guest network often keeps devices apart; one phone's hotspot works instead.", code)
            }
        }
    }

    fun move(f: Reading.Found, bring: Boolean, give: Boolean) {
        at = Reading.Moving(f)
        // The app's own scope: closing the panel must not stop it half way.
        c.scope.launch {
            at = runCatching {
                val went = if (give) f.guest.give(Transfer.missing(f.here, f.peer.subs)) else 0
                val came = if (bring) c.takeIn(f.peer.subs) else 0
                if (bring) runCatching { f.guest.took(came) }
                Reading.Done(f.peer, came, went)
            }.getOrElse { Reading.Failed("The connection was lost. Channels that had arrived already are kept; you can simply try again.", null) }
        }
    }

    AnimatedContent(at, contentKey = { it::class }, label = "reading") { now ->
        Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
            when (now) {
                Reading.Looking -> Looking(scans) { text -> if (at == Reading.Looking) TransferCode.read(text)?.let { connect(it); true } ?: false else true }
                is Reading.Asks -> {
                    BigIcon(Icons.Rounded.QrCode2)
                    Text("Connect to the device that shows this code?", style = MaterialTheme.typography.titleMedium, textAlign = TextAlign.Center)
                    Text("Go on only if you have just scanned it from a device of your own.", Modifier.padding(top = 4.dp, bottom = 16.dp), color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center)
                    PanelButton({ connect(now.code) }, main = true) { Text("Connect") }
                }
                is Reading.Connecting -> Busy("Connecting…")
                is Reading.Moving -> Busy("Moving your channels…")
                is Reading.Found -> Choices(now, ::move, onDismiss)
                is Reading.Done -> {
                    BigIcon(Icons.Rounded.CheckCircle)
                    Text("Your channels have moved", style = MaterialTheme.typography.titleLarge)
                    Text(
                        listOfNotNull(
                            now.came.takeIf { it > 0 }?.let { "${channels(it)} added here" }, now.went.takeIf { it > 0 }?.let { "${channels(it)} added on ${now.peer.name}" },
                        ).joinToString("\n").ifBlank { "Both devices had them already." },
                        Modifier.padding(top = 6.dp, bottom = 18.dp), color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center,
                    )
                    PanelButton(onDismiss, main = true) { Text("Done") }
                }
                is Reading.Failed -> {
                    BigIcon(Icons.Rounded.WifiOff)
                    Text(now.message, Modifier.padding(bottom = 16.dp), textAlign = TextAlign.Center)
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        if (now.code != null) PanelButton({ connect(now.code) }, Modifier.weight(1f)) { Text("Try again") }
                        PanelButton({ at = Reading.Looking }, Modifier.weight(1f), main = true) { Text(if (scans) "Scan again" else "Type a code") }
                    }
                }
            }
        }
    }
}

@Composable
private fun BigIcon(icon: ImageVector) = Box(Modifier.padding(top = 6.dp, bottom = 14.dp).size(76.dp).clip(CircleShape).background(Brush.linearGradient(StreamTubeTheme.extra.glow.map { it.copy(alpha = 0.24f) })), contentAlignment = Alignment.Center) {
    Icon(icon, null, Modifier.size(38.dp), tint = MaterialTheme.colorScheme.primary)
}

@Composable
private fun Busy(text: String) {
    CircularProgressIndicator(Modifier.padding(top = 60.dp, bottom = 18.dp).size(44.dp))
    Text(text, Modifier.padding(bottom = 60.dp), style = MaterialTheme.typography.titleMedium)
}

@Composable
private fun Choices(f: Reading.Found, move: (Reading.Found, Boolean, Boolean) -> Unit, onDismiss: () -> Unit) {
    val come = Transfer.missing(f.peer.subs, f.here).size
    val go = Transfer.missing(f.here, f.peer.subs).size
    BigIcon(if (f.peer.tv) Icons.Rounded.Tv else Icons.Rounded.Devices)
    Text(f.peer.name, style = MaterialTheme.typography.titleLarge)
    Text("${channels(f.peer.subs.size)} there, ${channels(f.here.size)} here", Modifier.padding(top = 2.dp, bottom = 16.dp), color = MaterialTheme.colorScheme.onSurfaceVariant)
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        when {
            come == 0 && go == 0 -> {
                Text(if (f.here.isEmpty()) "Neither device follows a channel yet." else "Both already follow the same channels.", Modifier.fillMaxWidth(), textAlign = TextAlign.Center)
                PanelButton(onDismiss, main = true) { Text("Done") }
            }
            else -> {
                if (come > 0) PanelButton({ move(f, true, false) }, main = go == 0) { Text("Bring ${channels(come)} here") }
                if (go > 0) PanelButton({ move(f, false, true) }, main = come == 0) { Text("Send ${channels(go)} to ${f.peer.name}") }
                if (come > 0 && go > 0) PanelButton({ move(f, true, true) }, main = true) { Text("Both ways: the same list on both") }
                Text("Channels are only added. Nothing is removed from either device.", Modifier.fillMaxWidth(), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center)
            }
        }
    }
}

/** The camera, with a picture or typing as other ways in. [onText] says whether it was a code of ours. */
@Composable
private fun Looking(scans: Boolean, onText: (String) -> Boolean) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var allowed by remember { mutableStateOf(context.checkSelfPermission(Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED) }
    var asked by remember { mutableStateOf(false) }
    val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { allowed = it; asked = true }
    var typing by remember { mutableStateOf(!scans) }
    var note by remember { mutableStateOf<String?>(null) }
    var light by remember { mutableStateOf(false) }
    var hasLight by remember { mutableStateOf(false) }
    val pick = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) scope.launch {
            val text = withContext(Dispatchers.IO) {
                runCatching {
                    val size = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                    context.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, size) }
                    val smaller = BitmapFactory.Options().apply { inSampleSize = Integer.highestOneBit((maxOf(size.outWidth, size.outHeight) / 1600).coerceAtLeast(1)) }
                    context.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, smaller) }?.let(::readCode)
                }.getOrNull()
            }
            note = if (text == null) "No code found in that picture" else if (onText(text)) null else "That is a different QR code"
        }
    }
    LaunchedEffect(Unit) { if (scans && !allowed) ask.launch(Manifest.permission.CAMERA) }

    if (typing) TypeCode(onText)
    else Box(Modifier.size(280.dp).clip(RoundedCornerShape(28.dp)).background(Color.Black), contentAlignment = Alignment.Center) {
        if (allowed) {
            CodeScanner(Modifier.fillMaxSize(), light, { hasLight = it }, { note = "The camera isn't available. Choose a picture or type the code."; typing = true }) { note = if (onText(it)) null else "That is a different QR code" }
            Finder()
            if (hasLight) Box(
                Modifier.align(Alignment.BottomCenter).padding(12.dp).size(44.dp).clip(CircleShape).background(if (light) Color.White else Color.Black.copy(alpha = 0.5f)),
                contentAlignment = Alignment.Center,
            ) { androidx.compose.material3.IconButton({ light = !light }) { Icon(if (light) Icons.Rounded.FlashlightOff else Icons.Rounded.FlashlightOn, "Light", tint = if (light) Color.Black else Color.White) } }
        } else Column(Modifier.padding(22.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Icon(Icons.Rounded.PhotoCamera, null, Modifier.size(36.dp), tint = Color.White)
            Text("The camera reads the code. No picture is kept.", Modifier.padding(vertical = 12.dp), color = Color.White, textAlign = TextAlign.Center)
            PanelButton({
                // After a second No, Android no longer asks: its settings page is the only way.
                val activity = generateSequence(context) { (it as? android.content.ContextWrapper)?.baseContext }.filterIsInstance<android.app.Activity>().firstOrNull()
                if (asked && activity?.shouldShowRequestPermissionRationale(Manifest.permission.CAMERA) == false) runCatching {
                    context.startActivity(android.content.Intent(android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS, android.net.Uri.fromParts("package", context.packageName, null)))
                } else ask.launch(Manifest.permission.CAMERA)
            }, main = true) { Text("Allow the camera") }
        }
    }
    // Back from Android's settings with the camera allowed.
    val life = androidx.lifecycle.compose.LocalLifecycleOwner.current
    LaunchedEffect(life) { life.lifecycle.currentStateFlow.collect { if (it == androidx.lifecycle.Lifecycle.State.RESUMED) allowed = context.checkSelfPermission(Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED } }

    Text(
        note ?: if (typing) "The letters are under the QR code on the other device." else "On the other device, press the QR button at the top, then point the camera at its code.",
        Modifier.padding(top = 14.dp, bottom = 14.dp), style = MaterialTheme.typography.bodyMedium, textAlign = TextAlign.Center,
        color = if (note != null) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
    )
    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        PanelButton({ pick.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) }, Modifier.weight(1f)) { Text("Choose a picture") }
        if (scans) PanelButton({ typing = !typing; note = null }, Modifier.weight(1f)) { Text(if (typing) "Use the camera" else "Type the code") }
    }
}

/** Four corners and a line of light that moves over the picture: the camera is looking. */
@Composable
private fun Finder() {
    val glow = StreamTubeTheme.extra.glow
    val sweep = rememberInfiniteTransition(label = "finder").animateFloat(0.16f, 0.84f, infiniteRepeatable(tween(1900), RepeatMode.Reverse), label = "sweep")
    Box(Modifier.fillMaxSize().drawWithContent {
        val inset = size.width * 0.13f; val arm = 34.dp.toPx(); val w = 4.dp.toPx()
        for (right in listOf(false, true)) for (low in listOf(false, true)) {
            val x = if (right) size.width - inset else inset; val y = if (low) size.height - inset else inset
            val dx = if (right) -arm else arm; val dy = if (low) -arm else arm
            drawLine(Color.White, Offset(x, y), Offset(x + dx, y), w, androidx.compose.ui.graphics.StrokeCap.Round)
            drawLine(Color.White, Offset(x, y), Offset(x, y + dy), w, androidx.compose.ui.graphics.StrokeCap.Round)
        }
        val y = size.height * sweep.value
        drawRect(Brush.horizontalGradient(listOf(Color.Transparent, glow.first(), glow.last(), Color.Transparent)), Offset(inset, y), Size(size.width - 2 * inset, 2.5.dp.toPx()))
    })
}

@Composable
private fun TypeCode(onText: (String) -> Boolean) {
    var text by remember { mutableStateOf("") }
    val letters = text.count { it.isLetterOrDigit() }
    var wrong by remember { mutableStateOf(false) }
    Box(Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(MaterialTheme.colorScheme.onSurface.copy(alpha = 0.08f)).padding(16.dp)) {
        if (text.isEmpty()) Text("26 letters and numbers", color = MaterialTheme.colorScheme.onSurfaceVariant)
        BasicTextField(
            text, { text = it.uppercase().take(80); wrong = false; if (text.count { ch -> ch.isLetterOrDigit() } == 26) wrong = !onText(text) }, Modifier.fillMaxWidth(),
            textStyle = MaterialTheme.typography.titleMedium.copy(color = MaterialTheme.colorScheme.onSurface, fontFamily = FontFamily.Monospace, letterSpacing = 1.sp),
            cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
            keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Characters, autoCorrectEnabled = false, keyboardType = KeyboardType.Password),
        )
    }
    Text(if (wrong) "Check the letters: this isn't a BBM-Tube code" else "$letters of 26", Modifier.padding(top = 6.dp), style = MaterialTheme.typography.bodySmall, color = if (wrong) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant)
}
