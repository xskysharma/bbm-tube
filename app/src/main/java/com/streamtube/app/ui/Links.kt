package com.streamtube.app.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.pm.verify.domain.DomainVerificationManager
import android.content.pm.verify.domain.DomainVerificationUserState
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Remove
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import com.streamtube.app.data.model.VideoItem
import com.streamtube.app.ui.components.GlassSheet
import com.streamtube.app.ui.components.PanelButton
import com.streamtube.app.ui.components.Poster
import com.streamtube.app.util.Format

/** What an address of YouTube's leads to, and the addresses the app gives to others. */
object VideoLink {
    /** The short address of a video, from [atMs] on when given. */
    fun of(id: String, atMs: Long? = null): String = "https://youtu.be/$id" + (atMs?.div(1000)?.takeIf { it > 0 }?.let { "?t=$it" } ?: "")

    /** Where the address says to start, in seconds: 74, 74s, 1m14s or 1h2m3s, as t=, start= or time_continue=. */
    fun startOf(url: String): Long {
        val t = Regex("[?&#](?:t|start|time_continue)=([0-9hms]+)").find(url)?.groupValues?.get(1) ?: return 0
        t.toLongOrNull()?.let { return it }
        return Regex("(\\d+)([hms])").findAll(t).sumOf {
            (it.groupValues[1].toLongOrNull() ?: 0L) * when (it.groupValues[2]) { "h" -> 3600L; "m" -> 60L; else -> 1L }
        }
    }

    /** "vnd.youtube:ID", as some apps write it, in the usual form. */
    fun usual(url: String): String {
        if (!url.startsWith("vnd.youtube", ignoreCase = true)) return url
        val rest = url.substringAfter(':').removePrefix("//")
        Regex("(?:.*[?&])?v=([\\w-]{11})(.*)").matchEntire(rest)?.let { return "https://youtu.be/${it.groupValues[1]}" + it.groupValues[2].replaceFirst('&', '?') }
        if (rest.contains("youtube.com/") || rest.contains("youtu.be/")) return "https://" + rest.substringAfter("https://")
        return "https://youtu.be/$rest"
    }

    /** The words of a search page's address. */
    fun searchOf(url: String): String? {
        val uri = Uri.parse(url)
        return if (uri.path == "/results") uri.getQueryParameter("search_query") ?: uri.getQueryParameter("q") else null
    }
}

/** What to share of the video that plays: its address, from this very moment on or from the start. */
@Composable
fun ShareVideoPanel(video: VideoItem, nowMs: Long?, onDismiss: () -> Unit, onShare: (String) -> Unit) = GlassSheet(onDismiss) {
    val context = LocalContext.current
    val actions = LocalActions.current
    var at by remember { mutableLongStateOf((nowMs ?: 0L) / 1000) }
    var from by remember { mutableStateOf(nowMs != null && nowMs >= 1000) }
    val most = if (video.durationSec > 0) video.durationSec.toLong() else Long.MAX_VALUE
    val link = VideoLink.of(video.id, if (from) at * 1000 else null)
    Column(Modifier.padding(horizontal = 18.dp).padding(bottom = 12.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Poster(video.thumbnail, Modifier.width(112.dp).aspectRatio(16f / 9f).clip(RoundedCornerShape(12.dp)))
            Column(Modifier.weight(1f).padding(start = 14.dp)) {
                Text(video.title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold, maxLines = 2, overflow = TextOverflow.Ellipsis)
                Text(link.removePrefix("https://"), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
        // A live stream has no time that would still be right later.
        if (nowMs != null) Row(
            Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(MaterialTheme.colorScheme.onSurface.copy(alpha = 0.07f)).padding(start = 16.dp, end = 12.dp, top = 6.dp, bottom = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f)) {
                Text("Start at " + Format.position(at * 1000), style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.SemiBold)
                Text(if (from) "Opens at this moment" else "Opens from the beginning", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            if (from) {
                IconButton({ at = (at - 1).coerceAtLeast(0) }) { Icon(Icons.Rounded.Remove, "One second earlier") }
                IconButton({ at = (at + 1).coerceAtMost(most) }) { Icon(Icons.Rounded.Add, "One second later") }
            }
            Switch(from, { from = it }, Modifier.semantics { contentDescription = "Start at this time" })
        }
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            PanelButton({
                context.getSystemService(ClipboardManager::class.java)?.setPrimaryClip(ClipData.newPlainText("Link", link))
                // Android 13 and later say so themselves.
                if (Build.VERSION.SDK_INT < 33) actions.toast("Link copied")
                onDismiss()
            }, Modifier.weight(1f)) { Text("Copy link") }
            PanelButton({ onDismiss(); onShare(link) }, Modifier.weight(1f), main = true) { Text("Share") }
        }
    }
}

/** How Android treats YouTube's addresses at this moment. */
object LinkSetup {
    private const val YOUTUBE_APP = "com.google.android.youtube"

    /** Whether they open in this app; null where Android doesn't say (before version 12). */
    fun ours(context: Context): Boolean? {
        if (Build.VERSION.SDK_INT < 31) return null
        val state = stateOf(context, context.packageName) ?: return null
        return state.isLinkHandlingAllowed && listOf("youtu.be", "www.youtube.com").all { (state.hostToStateMap[it] ?: 0) != DomainVerificationUserState.DOMAIN_STATE_NONE }
    }

    /** Whether YouTube's own app is there and still takes them: Android lets only one app have an address. */
    fun youTubeTakesThem(context: Context): Boolean {
        val there = runCatching { context.packageManager.getApplicationInfo(YOUTUBE_APP, 0).enabled }.getOrDefault(false)
        if (!there) return false
        return if (Build.VERSION.SDK_INT >= 31) stateOf(context, YOUTUBE_APP)?.isLinkHandlingAllowed ?: true else true
    }

    private fun stateOf(context: Context, app: String): DomainVerificationUserState? =
        if (Build.VERSION.SDK_INT < 31) null else runCatching { context.getSystemService(DomainVerificationManager::class.java)?.getDomainVerificationUserState(app) }.getOrNull()

    fun openPage(context: Context, youTube: Boolean = false) {
        val app = Uri.parse("package:" + if (youTube) YOUTUBE_APP else context.packageName)
        val pages = listOfNotNull(if (Build.VERSION.SDK_INT >= 31) Settings.ACTION_APP_OPEN_BY_DEFAULT_SETTINGS else null, Settings.ACTION_APPLICATION_DETAILS_SETTINGS)
        // Some makers leave the first page out.
        pages.firstOrNull { runCatching { context.startActivity(Intent(it, app).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }.isSuccess }
    }
}

/** Guides through Android's own switches: no app may take these addresses by itself. */
@Composable
fun LinkSetupPanel(onDismiss: () -> Unit) = GlassSheet(onDismiss) {
    val context = LocalContext.current
    var look by remember { mutableIntStateOf(0) }
    LifecycleResumeEffect(Unit) { look++; onPauseOrDispose { } }
    val ours = remember(look) { LinkSetup.ours(context) }
    val theirs = remember(look) { LinkSetup.youTubeTakesThem(context) }
    var hadTheirs by remember { mutableStateOf(theirs) }
    if (theirs) hadTheirs = true
    Column(Modifier.padding(horizontal = 18.dp).padding(bottom = 12.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(if (ours == true) "YouTube links open here" else "Open YouTube links in BBM-Tube", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
        Text(
            if (ours == true) "Tap a YouTube link in any app and BBM-Tube plays it, from the moment the link names."
            else "Android asks you to allow this once. After that a YouTube link in any app opens here.",
            style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        var n = 1
        if (hadTheirs) Step(n++, "Free the links from YouTube", "Turn off \"Open supported links\" on YouTube's page", done = !theirs) { LinkSetup.openPage(context, youTube = true) }
        Step(n, "Give them to BBM-Tube", "Turn on \"Open supported links\", then tap \"Add link\" and tick every address", done = ours == true) { LinkSetup.openPage(context) }
        Text("In any other case, tap Share on a video and choose BBM-Tube.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        PanelButton(onDismiss, main = ours == true) { Text(if (ours == true) "Done" else "Later") }
    }
}

@Composable
private fun Step(number: Int, title: String, text: String, done: Boolean, open: () -> Unit) = Row(
    Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(MaterialTheme.colorScheme.onSurface.copy(alpha = 0.07f)).padding(12.dp),
    verticalAlignment = Alignment.CenterVertically,
) {
    Box(Modifier.size(32.dp).clip(CircleShape).background(MaterialTheme.colorScheme.primary), contentAlignment = Alignment.Center) {
        if (done) Icon(Icons.Rounded.Check, "Done", Modifier.size(20.dp), tint = MaterialTheme.colorScheme.onPrimary)
        else Text("$number", color = MaterialTheme.colorScheme.onPrimary, fontWeight = FontWeight.Bold)
    }
    Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
        Text(title, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.SemiBold)
        Text(text, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
    PanelButton(open, Modifier.width(84.dp), main = !done) { Text("Open") }
}
