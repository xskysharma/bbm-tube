package com.streamtube.app.ui.screens.notices

import android.Manifest
import android.content.Context
import android.content.Intent
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.MoreVert
import androidx.compose.material.icons.outlined.Notifications
import androidx.compose.material.icons.outlined.NotificationsOff
import androidx.compose.material.icons.outlined.PersonOutline
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.WatchLater
import androidx.compose.material.icons.rounded.DoneAll
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SwipeToDismissBox
import androidx.compose.material3.SwipeToDismissBoxValue
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import com.streamtube.app.BuildConfig
import com.streamtube.app.R
import com.streamtube.app.data.db.AppDatabase
import com.streamtube.app.data.db.Notice
import com.streamtube.app.data.update.UpdateState
import com.streamtube.app.data.update.about
import com.streamtube.app.ui.LocalActions
import com.streamtube.app.ui.LocalBarInset
import com.streamtube.app.ui.LocalContainer
import com.streamtube.app.ui.LocalTelevision
import com.streamtube.app.ui.components.BackTopBar
import com.streamtube.app.ui.components.Chip
import com.streamtube.app.ui.components.GlassMenu
import com.streamtube.app.ui.components.Poster
import com.streamtube.app.ui.components.StateMessage
import com.streamtube.app.ui.components.WovenIcon
import com.streamtube.app.ui.components.pressable
import com.streamtube.app.ui.sideRoom
import com.streamtube.app.ui.theme.StreamTubeTheme
import com.streamtube.app.util.Format
import kotlinx.coroutines.launch
import java.util.Calendar

private enum class Kind(val label: String, val holds: (Notice) -> Boolean) {
    All("All", { true }),
    Videos("Videos", { it.kind == Notice.VIDEO }),
    Downloads("Downloads", { it.kind == Notice.DOWNLOAD || it.kind == Notice.FAILED }),
    Updates("Updates", { it.kind == Notice.UPDATE }),
}

/** Which part of the list a time belongs to, seen from [now]. */
internal fun dayOf(at: Long, now: Long): String {
    val midnight = Calendar.getInstance().apply { timeInMillis = now; set(Calendar.HOUR_OF_DAY, 0); set(Calendar.MINUTE, 0); set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0) }
    if (at >= midnight.timeInMillis) return "Today"
    midnight.add(Calendar.DAY_OF_YEAR, -1)
    if (at >= midnight.timeInMillis) return "Yesterday"
    midnight.add(Calendar.DAY_OF_YEAR, -5)
    return if (at >= midnight.timeInMillis) "This week" else "Earlier"
}

/** How an update stands, in one line. */
internal fun updateLine(state: UpdateState): String = when (state) {
    UpdateState.Idle -> "Version ${BuildConfig.VERSION_NAME}"
    UpdateState.Checking -> "Checking…"
    UpdateState.UpToDate -> "You have the newest version"
    is UpdateState.Available -> "Version ${state.release.version} is out"
    is UpdateState.Downloading -> when {
        state.waiting -> "Queued · Waiting for network or retry"
        state.progress >= 1f -> "Verifying download and signature…"
        else -> "${(state.progress * 100 + .5f).toInt()}% · ${(state.release.apkSize * state.progress / 1_048_576).toInt()} of ${state.release.apkSize / 1_048_576} MB"
    }
    is UpdateState.Ready -> "Version ${state.release.version} is ready to install"
    is UpdateState.Installing -> "Installing version ${state.release.version}"
    is UpdateState.Error -> state.message
}

fun openNoticeSettings(context: Context) {
    com.streamtube.app.data.notices.Notices.channels(context)
    val page = Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    runCatching { context.startActivity(page) }.recoverCatching { context.startActivity(Intent(Settings.ACTION_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
}

/** The notification centre: what was told and when, with an update on its way at the top. */
@Composable
fun NoticesScreen() {
    val context = LocalContext.current
    val c = LocalContainer.current
    val actions = LocalActions.current
    val tv = LocalTelevision.current
    val all by remember { c.notices.all }.collectAsState(null)
    var kind by rememberSaveable { mutableStateOf(Kind.All) }
    val list = all ?: emptyList()
    val groups = remember(all, kind) { val now = System.currentTimeMillis(); list.filter(kind.holds).groupBy { dayOf(it.at, now) } }
    val unread = remember(all) { list.count { !it.seen } }

    fun open(n: Notice) {
        c.scope.launch { c.notices.read(n.id) }
        when (n.kind) {
            Notice.VIDEO -> actions.playVideo(n.toVideo())
            Notice.UPDATE -> if (c.updater.state.value.about != null) c.updater.showDialog(true) else c.scope.launch { c.updater.check(manual = true) }
            else -> actions.openDownloads()
        }
    }
    fun remove(n: Notice) {
        c.scope.launch { c.notices.remove(n.id) }
        actions.toast("Notification removed", "Undo") { c.scope.launch { c.notices.putBack(listOf(n)) } }
    }

    Column(Modifier.fillMaxSize()) {
        BackTopBar("Notifications", if (unread > 0) "$unread new" else null) {
            if (unread > 0) IconButton(onClick = { c.scope.launch { c.notices.readAll() } }) { Icon(Icons.Rounded.DoneAll, "Mark all as read") }
            if (list.isNotEmpty()) IconButton(onClick = {
                val gone = list
                c.scope.launch { c.notices.clear() }
                actions.toast("Notifications cleared", "Undo") { c.scope.launch { c.notices.putBack(gone) } }
            }) { Icon(Icons.Outlined.Delete, "Clear all") }
            IconButton(onClick = { actions.openSettings("bells") }) { Icon(Icons.Outlined.Settings, "Notification settings") }
        }
        // An empty list would forget how far down it was; the stored one is here in a moment.
        if (all == null) return@Column
        val side = 14.dp + sideRoom(860.dp)
        LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(start = side, end = side, top = 4.dp, bottom = 28.dp + LocalBarInset.current)) {
            item(key = "update") { UpdateStrip() }
            item(key = "allow") { PermissionCard() }
            if (list.isNotEmpty()) item(key = "kinds") {
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp), contentPadding = PaddingValues(vertical = 8.dp)) {
                    items(Kind.entries.size) { i -> Chip(Kind.entries[i].label, kind == Kind.entries[i]) { kind = Kind.entries[i] } }
                }
            }
            if (groups.isEmpty()) item(key = "empty") {
                if (list.isEmpty()) StateMessage(
                    Icons.Outlined.Notifications, "Nothing new", "Turn on a channel's bell and its new videos show up here, with your downloads and app updates.", woven = R.drawable.woven_bells,
                    actionLabel = "Turn on every bell",
                    onAction = { c.scope.launch { val n = c.bells.setAll(true); bellsToast(n, c, actions, context) } },
                    secondLabel = "Notification settings", onSecond = { actions.openSettings("bells") },
                ) else StateMessage(Icons.Outlined.Notifications, "None of these", "Choose All to see the rest.", woven = R.drawable.woven_bells)
            }
            groups.forEach { (day, notices) ->
                item(key = "day $day", contentType = "day") {
                    Text(day, Modifier.padding(start = 6.dp, top = 16.dp, bottom = 8.dp).semantics { heading() }, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                }
                items(notices, key = { it.id }, contentType = { "notice" }) { n ->
                    Box(Modifier.animateItem().padding(bottom = 8.dp)) {
                        if (tv) NoticeRow(n, { open(n) }, { remove(n) })
                        else Swipeable(n.id, { remove(n) }) { NoticeRow(n, { open(n) }, { remove(n) }) }
                    }
                }
            }
        }
    }
}

@Composable
private fun Swipeable(id: String, onGone: () -> Unit, content: @Composable () -> Unit) {
    // Not saved with the list: a row that is brought back must not come back swiped away.
    val state = remember(id) { androidx.compose.material3.SwipeToDismissBoxState(SwipeToDismissBoxValue.Settled, { it * 0.4f }) }
    SwipeToDismissBox(
        state, onDismiss = { onGone() },
        backgroundContent = {
            val left = state.dismissDirection == SwipeToDismissBoxValue.StartToEnd
            Box(
                Modifier.fillMaxSize().clip(RoundedCornerShape(20.dp)).background(MaterialTheme.colorScheme.error.copy(alpha = 0.18f)).padding(horizontal = 22.dp),
                contentAlignment = if (left) Alignment.CenterStart else Alignment.CenterEnd,
            ) { Icon(Icons.Outlined.Delete, null, tint = MaterialTheme.colorScheme.error) }
        },
    ) { content() }
}

@Composable
private fun NoticeRow(n: Notice, onOpen: () -> Unit, onRemove: () -> Unit) {
    val c = LocalContainer.current
    val actions = LocalActions.current
    val accent = MaterialTheme.colorScheme.primary
    val shape = RoundedCornerShape(20.dp)
    var menu by remember { mutableStateOf(false) }
    val time = Format.uploadTime(LocalResources.current, n.at, null)
    Row(
        Modifier.fillMaxWidth().pressable(onClick = onOpen, onLongClick = { menu = true }, corner = 20.dp, sink = 0.985f).clip(shape)
            .background(MaterialTheme.colorScheme.background).background(if (n.seen) MaterialTheme.colorScheme.surfaceContainer else accent.copy(alpha = 0.08f))
            .semantics(mergeDescendants = true) { if (!n.seen) contentDescription = "New" }
            .heightIn(min = 76.dp).padding(start = 10.dp, top = 10.dp, bottom = 10.dp, end = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (n.image.isNotBlank()) Poster(n.image, Modifier.width(112.dp).aspectRatio(16f / 9f).clip(RoundedCornerShape(12.dp)).background(StreamTubeTheme.extra.chip))
        else Box(Modifier.size(56.dp), contentAlignment = Alignment.Center) { WovenIcon(if (n.kind == Notice.UPDATE) R.drawable.woven_about else if (n.kind == Notice.VIDEO) R.drawable.woven_subscriptions else R.drawable.woven_downloads, 46.dp) }
        Column(Modifier.weight(1f).padding(start = 12.dp)) {
            Text(n.title, style = MaterialTheme.typography.bodyMedium, fontWeight = if (n.seen) FontWeight.Medium else FontWeight.SemiBold, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Text(
                Format.meta(n.text, time), Modifier.padding(top = 3.dp), style = MaterialTheme.typography.bodySmall,
                color = if (n.kind == Notice.FAILED) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 2, overflow = TextOverflow.Ellipsis,
            )
        }
        if (!n.seen) Box(Modifier.padding(start = 8.dp).size(8.dp).clip(CircleShape).background(accent))
        Box {
            IconButton(onClick = { menu = true }) { Icon(Icons.Outlined.MoreVert, "More for ${n.title}", Modifier.size(20.dp)) }
            GlassMenu(menu, { menu = false }) {
                fun act(block: suspend () -> Unit) { menu = false; c.scope.launch { block() } }
                if (n.kind == Notice.VIDEO) {
                    DropdownMenuItem({ Text("Save to Watch later") }, { act { c.library.addToPlaylist(AppDatabase.WATCH_LATER, n.toVideo()); actions.toast("Saved to Watch later") } }, leadingIcon = { Icon(Icons.Outlined.WatchLater, null) })
                    DropdownMenuItem({ Text("Download") }, { menu = false; actions.download(n.toVideo()) }, leadingIcon = { Icon(Icons.Outlined.Download, null) })
                    if (n.channelUrl.isNotBlank()) {
                        DropdownMenuItem({ Text("Open channel") }, { menu = false; actions.openChannel(n.channelUrl, n.text) }, leadingIcon = { Icon(Icons.Outlined.PersonOutline, null) })
                        DropdownMenuItem({ Text("Mute this channel") }, { act { c.bells.set(n.channelUrl, n.text, false); actions.toast("No more notifications from ${n.text}") } }, leadingIcon = { Icon(Icons.Outlined.NotificationsOff, null) })
                    }
                }
                if (!n.seen) DropdownMenuItem({ Text("Mark as read") }, { act { c.notices.read(n.id) } }, leadingIcon = { Icon(Icons.Rounded.DoneAll, null) })
                DropdownMenuItem({ Text("Remove") }, { menu = false; onRemove() }, leadingIcon = { Icon(Icons.Outlined.Delete, null) })
            }
        }
    }
}

/** A button as wide as its word. */
@Composable
private fun Act(label: String, main: Boolean = false, onClick: () -> Unit) {
    val fill = if (main) androidx.compose.ui.graphics.Brush.horizontalGradient(StreamTubeTheme.extra.glow) else androidx.compose.ui.graphics.SolidColor(MaterialTheme.colorScheme.onSurface.copy(alpha = 0.10f))
    Box(Modifier.pressable(onClick = onClick, corner = 20.dp).clip(CircleShape).background(fill).heightIn(min = 40.dp).padding(horizontal = 18.dp), contentAlignment = Alignment.Center) {
        Text(label, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold, color = if (main) androidx.compose.ui.graphics.Color.White else MaterialTheme.colorScheme.onSurface, maxLines = 1)
    }
}

/** An app update: its progress while it comes, then the button that installs it. */
@Composable
private fun UpdateStrip() {
    val c = LocalContainer.current
    val state by c.updater.state.collectAsState()
    val release = state.about ?: return
    val glow = StreamTubeTheme.extra.glow
    val track = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.14f)
    Column(Modifier.padding(vertical = 6.dp).fillMaxWidth().clip(RoundedCornerShape(22.dp)).background(MaterialTheme.colorScheme.surfaceContainerHigh).padding(14.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            WovenIcon(R.drawable.ic_logo_badge, 42.dp)
            Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
                Text("BBM-Tube ${release.version}", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                Text(updateLine(state), style = MaterialTheme.typography.bodySmall, color = if (state is UpdateState.Error) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant)
            }
            when (state) {
                is UpdateState.Ready -> Act("Install", main = true) { c.updater.install(release) }
                is UpdateState.Available -> Act("View", main = true) { c.updater.showDialog(true) }
                is UpdateState.Error -> Act("Try again", main = true) { c.updater.fetch(release) }
                is UpdateState.Downloading -> Act("Pause") { c.updater.stop() }
                else -> Unit
            }
        }
        (state as? UpdateState.Downloading)?.let { d ->
            Spacer(Modifier.height(12.dp))
            Box(Modifier.fillMaxWidth().height(6.dp).clip(CircleShape).semantics { progressBarRangeInfo = ProgressBarRangeInfo(d.progress, 0f..1f) }.drawBehind {
                drawRect(track)
                drawRect(androidx.compose.ui.graphics.Brush.horizontalGradient(glow, 0f, size.width), size = androidx.compose.ui.geometry.Size(size.width * d.progress, size.height))
            })
        }
    }
}

/** Whether Android shows BBM-Tube's notifications, looked at again on each return from its settings. */
@Composable
private fun rememberAllowed(): Pair<Boolean, () -> Unit> {
    val c = LocalContainer.current
    val context = LocalContext.current
    var look by remember { mutableIntStateOf(0) }
    LifecycleResumeEffect(Unit) { look++; onPauseOrDispose { } }
    val activity = androidx.activity.compose.LocalActivity.current
    fun mayAskAgain() = activity != null && Build.VERSION.SDK_INT >= 33 && activity.shouldShowRequestPermissionRationale(Manifest.permission.POST_NOTIFICATIONS)
    var before by remember { mutableStateOf(false) }
    val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        look++
        // After two refusals Android no longer asks; its settings are the only way then. A single "no" is left at that.
        if (!granted && !before && !mayAskAgain()) openNoticeSettings(context)
    }
    val allowed = remember(look) { c.notices.allowed() }
    return allowed to { if (Build.VERSION.SDK_INT >= 33) { before = mayAskAgain(); ask.launch(Manifest.permission.POST_NOTIFICATIONS) } else openNoticeSettings(context) }
}

@Composable
private fun PermissionCard() {
    val (allowed, allow) = rememberAllowed()
    // A TV has no notification shade to speak of: there the list here is what counts.
    if (allowed || LocalTelevision.current) return
    Row(
        Modifier.padding(vertical = 6.dp).fillMaxWidth().clip(RoundedCornerShape(22.dp)).background(MaterialTheme.colorScheme.surfaceContainerHigh).padding(14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        WovenIcon(R.drawable.woven_bells, 42.dp)
        Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
            Text("Notifications are off", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
            Text("Allow them to hear about new videos while the app is closed", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Act("Allow", main = true) { allow() }
    }
}

/** After "Turn on every bell": also says when Android would keep them silent. */
internal fun bellsToast(n: Int, c: com.streamtube.app.AppContainer, actions: com.streamtube.app.ui.AppActions, context: Context) {
    if (n > 0 && !c.notices.allowed()) actions.toast("Bells are on, but Android blocks BBM-Tube's notifications", "Allow") { openNoticeSettings(context) }
    else actions.toast(if (n == 0) "Subscribe to a channel first" else "Bells are on for all your channels")
}

/** The first row of Settings › Notifications. */
@Composable
fun PermissionRow() {
    val (allowed, allow) = rememberAllowed()
    val context = LocalContext.current
    val c = LocalContainer.current
    var look by remember { mutableIntStateOf(0) }
    LifecycleResumeEffect(Unit) { look++; onPauseOrDispose { } }
    val off = remember(look, allowed) { if (allowed) c.notices.blockedKinds() else emptyList() }
    val fine = allowed && off.isEmpty()
    Row(
        Modifier.fillMaxWidth().pressable(onClick = { if (allowed) openNoticeSettings(context) else allow() }, corner = 0.dp, sink = 1f).padding(horizontal = 18.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        com.streamtube.app.ui.screens.settings.PrefIcon(if (fine) Icons.Rounded.NotificationsActive else Icons.Outlined.NotificationsOff, if (fine) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.error)
        Column(Modifier.weight(1f).padding(start = 16.dp)) {
            Text(if (!allowed) "Notifications are blocked" else if (fine) "Notifications are allowed" else "Android blocks some kinds", style = MaterialTheme.typography.bodyLarge)
            Text(if (!allowed) "Tap to allow them in Android" else if (fine) "Android shows what you choose below" else off.joinToString(", ") + ". Tap to switch on", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}
