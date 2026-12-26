package com.streamtube.app.ui.components

import android.text.format.Formatter
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.RadioButtonUnchecked
import androidx.compose.material.icons.rounded.Videocam
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.Layout
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.toggleableState
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import coil3.compose.AsyncImage
import com.streamtube.app.data.innertube.J
import com.streamtube.app.data.innertube.J.get
import com.streamtube.app.data.model.VideoDetails
import com.streamtube.app.data.model.VideoItem
import com.streamtube.app.data.prefs.K
import com.streamtube.app.data.ytdlp.DownloadFormat
import com.streamtube.app.data.ytdlp.DownloadPlan
import com.streamtube.app.download.Folders
import com.streamtube.app.ui.LocalActions
import com.streamtube.app.ui.LocalContainer
import com.streamtube.app.ui.LocalSettings
import com.streamtube.app.ui.LocalTelevision
import com.streamtube.app.ui.theme.StreamTubeTheme
import com.streamtube.app.util.Format
import kotlinx.coroutines.launch

/** What can be had of a video that is open in the player: its heights, and how large each file gets. */
internal class DownloadChoices(private val d: VideoDetails?) {
    private fun tier(h: Int) = HEIGHTS.minBy { kotlin.math.abs(it - h) }
    private val offered = d?.videoStreams.orEmpty().filter { it.height > 0 }.groupBy { tier(if (it.width in 1 until it.height) it.width else it.height) }

    /** Largest first. Everything when the video isn't known yet. */
    val heights: List<Int> = HEIGHTS.filter { it in offered }.ifEmpty { HEIGHTS }

    /** The height a wish for [wanted] ends up with: the closest one that isn't above it. */
    fun closest(wanted: Int): Int = heights.firstOrNull { it <= wanted } ?: heights.last()

    /** Bytes, or null when YouTube doesn't say. */
    fun size(format: DownloadFormat, height: Int): Long? {
        val sounds = d?.audioStreams.orEmpty().filter { it.contentLength > 0 }
        val sound = when (format) {
            DownloadFormat.M4a, DownloadFormat.Mp4 -> sounds.filter { "mp4" in it.mimeType }
            else -> sounds.filter { "webm" in it.mimeType }
        }.ifEmpty { sounds }.maxOfOrNull { it.contentLength }
        // An MP3 is made anew, at about 245 kbit/s.
        if (format == DownloadFormat.Mp3) return d?.durationSec?.takeIf { it > 0 }?.let { it * 245_000 / 8 }
        if (format.audio) return sound
        val pictures = offered[height].orEmpty().filter { it.contentLength > 0 }
        val picture = when {
            format == DownloadFormat.Mp4 && height <= 1080 -> pictures.filter { "avc" in it.codec }
            format == DownloadFormat.Mp4 -> pictures.filter { "mp4" in it.mimeType }
            else -> pictures.filter { "avc" !in it.codec }
        }.ifEmpty { pictures }.maxOfOrNull { it.contentLength } ?: return null
        return picture + (sound ?: 0)
    }

    companion object { val HEIGHTS = listOf(4320, 2160, 1440, 1080, 720, 480, 360, 240, 144) }
}

/** Pick what to download. A link to another site has the link as its id, and yt-dlp looks it up. */
@Composable
fun DownloadDialog(video: VideoItem, batch: List<VideoItem> = emptyList(), onDismiss: () -> Unit) {
    val c = LocalContainer.current
    val s = LocalSettings.current
    val actions = LocalActions.current
    var submitted by remember(video.id) { mutableStateOf(false) }
    val otherSite = video.id.contains("://")
    var videoFormat by remember { mutableStateOf(DownloadFormat.of(s.dlFormat).takeIf { !it.audio } ?: DownloadFormat.Mp4) }
    var audioFormat by remember { mutableStateOf(DownloadFormat.of(s.dlFormat).takeIf { it.audio } ?: DownloadFormat.M4a) }
    var audio by remember { mutableStateOf(s.dlAudioOnly || DownloadFormat.of(s.dlFormat).audio) }
    val choices = remember(video.id) { DownloadChoices(c.player.state.value.details?.takeIf { it.id == video.id } ?: c.youtube.cachedDetails(video.id)) }
    var quality by remember { mutableIntStateOf(choices.closest(s.dlQuality)) }
    val first = remember { quality }
    var every by remember { mutableStateOf(false) }
    var more by remember { mutableStateOf(false) }
    var subtitles by remember { mutableStateOf(s.dlSubtitles) }
    var cut by remember { mutableStateOf(s.dlCutSponsors) }
    var picked by remember { mutableStateOf(batch.map { it.id }.toSet()) }
    var picking by remember { mutableStateOf(false) }
    // What yt-dlp says about another site's link; a link it can't read still can be tried.
    val found by produceState(video, video.id) {
        if (otherSite) runCatching { c.ytdlp.info(video.id) }.onSuccess { j ->
            value = video.copy(
                title = J.str(j["title"]) ?: video.title, channelName = J.str(j["uploader"]) ?: J.str(j["extractor_key"]).orEmpty(),
                thumbnail = J.str(j["thumbnail"]).orEmpty(), durationSec = J.double(j["duration"])?.toLong() ?: 0,
            )
        }.onFailure { value = video.copy(channelName = it.message ?: "yt-dlp can't read this link") }
    }
    val format = if (audio) audioFormat else videoFormat

    fun start(close: () -> Unit) {
        if (submitted) return
        submitted = true
        val plan = DownloadPlan(format, quality, subtitles && !format.audio, cut && !otherSite)
        val item = found
        val chosen = batch.filter { it.id in picked }
        // The app scope: closing the sheet would cancel a scope of its own before the download is queued.
        c.scope.launch {
            c.settings.set(K.dlFormat, format.key)
            c.settings.set(K.dlSubtitles, subtitles)
            c.settings.set(K.dlCutSponsors, cut)
            if (batch.isEmpty()) c.downloads.enqueue(item, plan) else c.downloads.enqueueAll(chosen, plan)
        }
        actions.toast(if (batch.isEmpty()) "Download started" else "${chosen.size} downloads queued", "View") { actions.openDownloads() }
        close()
    }

    val head = @Composable { modifier: Modifier, tall: Boolean ->
        DownloadHead(if (batch.isEmpty()) found else found.copy(thumbnail = batch.first().thumbnail), if (batch.isEmpty()) null else "${picked.size} of ${batch.size} videos", if (otherSite) found.channelName.ifBlank { "Looking up this link\u2026" } else found.channelName, tall, modifier)
    }
    val options = @Composable {
        if (batch.isNotEmpty()) VideoPicker(batch, picked, picking, { picking = !picking }) { picked = it }
        Segments(audio) { audio = it }
        // Three good answers, and all the others one tap away. Both sides are measured and one is shown,
        // so the panel keeps its height when they change places.
        val quick = remember(choices, first) { setOf(choices.heights.first(), choices.closest(1080), choices.closest(480), first).sortedDescending() }
        Stacked(if (audio) 1 else 0,
            {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (every) Tiles(choices.heights, if (androidx.compose.ui.platform.LocalDensity.current.fontScale > 1.3f) 2 else 3) { h, m ->
                        Tile(heightName(h), choices.size(videoFormat, h)?.let { fileSize(it) } ?: heightNote(h), h == quality, m) { quality = h }
                    } else quick.forEach { h ->
                        Tile(
                            heightName(h) + when { h == choices.heights.first() -> "  Sharpest"; h == choices.closest(480) -> "  Small file"; h == choices.closest(1080) -> "  Balanced"; else -> "  Your usual" },
                            choices.size(videoFormat, h)?.let { fileSize(it) } ?: heightNote(h), h == quality, Modifier.fillMaxWidth(), wide = true,
                        ) { quality = h }
                    }
                    if (choices.heights.size > quick.size) Fold(if (every) "Fewer qualities" else "All qualities", null, every) { every = !every }
                }
            },
            {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(DownloadFormat.M4a, DownloadFormat.Opus, DownloadFormat.Mp3).forEach { f ->
                        Tile(f.label.removeSuffix(" audio"), listOfNotNull(f.detail, choices.size(f, 0)?.let { fileSize(it) }).joinToString(" \u2022 "), f == audioFormat, Modifier.fillMaxWidth(), wide = true) { audioFormat = f }
                    }
                }
            },
        )
        val extras = listOfNotNull(if (audio) null else if (videoFormat == DownloadFormat.Mp4) "MP4" else "MKV", "subtitles".takeIf { subtitles && !audio }, "no sponsors".takeIf { cut && !otherSite })
        Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(MaterialTheme.colorScheme.onSurface.copy(alpha = 0.06f))) {
            Fold("Options", extras.joinToString(" \u2022 ").replaceFirstChar { it.uppercase() }.ifEmpty { null }, more, Modifier.padding(horizontal = 14.dp)) { more = !more }
            androidx.compose.animation.AnimatedVisibility(more) {
                Column(Modifier.padding(bottom = 8.dp)) {
                    if (!audio) Box(Modifier.padding(horizontal = 12.dp, vertical = 4.dp)) {
                        Tiles(listOf(DownloadFormat.Mp4, DownloadFormat.Best), 2) { f, m ->
                            Tile(if (f == DownloadFormat.Mp4) "MP4" else "MKV", if (f == DownloadFormat.Mp4) "Plays everywhere" else "Best picture and sound", f == videoFormat, m) { videoFormat = f }
                        }
                    }
                    if (!audio) Option("Subtitles in the file", "English and the original language", subtitles) { subtitles = it }
                    if (!otherSite) Option("Cut out sponsors", "The parts SponsorBlock users marked", cut) { cut = it }
                }
            }
        }
        SaveTo()
    }
    val button = @Composable { close: () -> Unit ->
        val size = choices.size(format, quality)
        MainPill(
            when { batch.isNotEmpty() -> "Download ${picked.size} videos"; size != null -> "Download \u2022 ${fileSize(size)}"; else -> "Download" },
            if (audio) audioFormat.label.removeSuffix(" audio") else "${heightName(quality)} ${if (videoFormat == DownloadFormat.Mp4) "MP4" else "MKV"}",
            enabled = batch.isEmpty() || picked.isNotEmpty(),
        ) { start(close) }
    }

    val screen = LocalConfiguration.current
    if (LocalTelevision.current || (screen.screenWidthDp > screen.screenHeightDp && screen.screenHeightDp < 560)) {
        // Wide and low: the video stands beside the choices.
        Dialog(onDismiss, DialogProperties(usePlatformDefaultWidth = false)) {
            GlassCard(Modifier.padding(horizontal = 24.dp, vertical = 16.dp).widthIn(max = 820.dp).fillMaxWidth()) {
                Row(Modifier.padding(20.dp), horizontalArrangement = Arrangement.spacedBy(22.dp)) {
                    Column(Modifier.weight(0.40f)) {
                        head(Modifier.weight(1f, fill = false), true)
                        Box(Modifier.padding(top = 14.dp)) { button(onDismiss) }
                    }
                    Column(Modifier.weight(0.60f).verticalScroll(rememberScrollState()).remoteLands(), verticalArrangement = Arrangement.spacedBy(14.dp)) { options() }
                }
            }
        }
    } else {
        // Fixed bounds keep scrolling, asynchronous metadata and insets independent
        // of a draggable sheet anchor. Avoid sampling the moving video for blur.
        Dialog(onDismiss, DialogProperties(usePlatformDefaultWidth = false)) {
            val palette = MaterialTheme.colorScheme
            val shape = RoundedCornerShape(26.dp)
            Column(
                Modifier.padding(horizontal = 10.dp, vertical = 12.dp)
                    .widthIn(max = 560.dp).fillMaxWidth().heightIn(max = 760.dp)
                    .clip(shape).background(palette.surfaceContainerHigh)
                    .background(Brush.linearGradient(listOf(palette.primary.copy(alpha = 0.07f), Color.Transparent, palette.primary.copy(alpha = 0.045f))))
                    .faceted(shape).padding(horizontal = 16.dp)
            ) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text("Download", Modifier.weight(1f).semantics { heading() }, fontSize = 20.sp, fontWeight = FontWeight.Bold, color = palette.onSurface)
                    androidx.compose.material3.TextButton(onClick = onDismiss) { Text("Cancel") }
                }
                Column(Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    head(Modifier, false)
                    options()
                }
                Box(Modifier.padding(vertical = 12.dp)) { button(onDismiss) }
            }
        }
    }
}

private fun heightName(h: Int) = when (h) { 4320 -> "8K"; 2160 -> "4K"; else -> "${h}p" }
private fun heightNote(h: Int) = when (h) { 4320 -> "4320p"; 2160 -> "2160p"; 1440 -> "Quad HD"; 1080 -> "Full HD"; 720 -> "HD"; 480 -> "Standard"; 360 -> "Small"; 240 -> "Smaller"; else -> "Smallest" }

@Composable
private fun fileSize(bytes: Long): String = Formatter.formatShortFileSize(LocalContext.current, bytes)

/** A dialog's body, of glass when the glass theme is on. */
@Composable
internal fun GlassCard(modifier: Modifier, content: @Composable () -> Unit) {
    OnPanel { Box(modifier.panel(PanelShape)) { content() } }
}

@Composable
private fun DownloadHead(video: VideoItem, count: String?, from: String, tall: Boolean, modifier: Modifier) {
    val picture = @Composable { m: Modifier ->
        Box(m.aspectRatio(16f / 9f).clip(RoundedCornerShape(if (tall) 18.dp else 12.dp)).background(MaterialTheme.colorScheme.onSurface.copy(alpha = 0.08f))) {
            if (video.thumbnail.isNotEmpty()) AsyncImage(video.thumbnail, null, Modifier.fillMaxWidth().aspectRatio(16f / 9f), contentScale = ContentScale.Crop)
            else Icon(Icons.Rounded.Download, null, Modifier.align(Alignment.Center).size(26.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
            if (video.durationSec > 0) Text(Format.duration(video.durationSec), Modifier.align(Alignment.BottomEnd).padding(5.dp).clip(RoundedCornerShape(6.dp)).background(androidx.compose.ui.graphics.Color.Black.copy(alpha = 0.78f)).padding(horizontal = 5.dp, vertical = 1.dp),
                color = androidx.compose.ui.graphics.Color.White, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
        }
    }
    val words = @Composable {
        if (tall) Text("Download", Modifier.semantics { heading() }, color = MaterialTheme.colorScheme.onSurface, fontSize = 20.sp, fontWeight = FontWeight.Bold)
        Text(video.title, Modifier.padding(top = 2.dp), color = MaterialTheme.colorScheme.onSurface, fontSize = 15.sp, lineHeight = 20.sp, fontWeight = FontWeight.SemiBold, maxLines = if (tall) 3 else 2, overflow = TextOverflow.Ellipsis)
        val line = count ?: from
        if (line.isNotBlank()) Text(line, Modifier.padding(top = 1.dp), color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 12.5.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
    if (tall) Column(modifier) { picture(Modifier.weight(1f, fill = false)); Column(Modifier.padding(top = 12.dp)) { words() } }
    else Row(modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) { picture(Modifier.width(if (LocalConfiguration.current.screenWidthDp < 360) 92.dp else 116.dp)); Column(Modifier.padding(start = 14.dp).weight(1f)) { words() } }
}

@Composable
private fun Label(text: String) = Text(text, color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)

/** False inside the side that is only measured: a remote must not find its buttons. */
private val LocalInUse = compositionLocalOf { true }

/** A line that folds something out below it, with what is set in there. */
@Composable
private fun Fold(title: String, note: String?, open: Boolean, modifier: Modifier = Modifier, toggle: () -> Unit) {
    val turn by animateFloatAsState(if (open) 180f else 0f, label = "fold")
    Row(Modifier.fillMaxWidth().pressable(onClick = toggle, enabled = LocalInUse.current, corner = 14.dp).heightIn(min = 46.dp).then(modifier), verticalAlignment = Alignment.CenterVertically) {
        Text(title, color = MaterialTheme.colorScheme.onSurface, fontSize = 14.5.sp, fontWeight = FontWeight.SemiBold)
        Text(note.orEmpty(), Modifier.weight(1f).padding(horizontal = 10.dp), color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.End)
        Icon(Icons.Rounded.KeyboardArrowDown, if (open) "Fold up" else "Fold out", Modifier.size(22.dp).graphicsLayer { rotationZ = turn }, tint = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

/** Measures every side and shows the [shown] one; the others can't be seen, pressed or read aloud. */
@Composable
private fun Stacked(shown: Int, vararg sides: @Composable () -> Unit) {
    val all = sides.mapIndexed { i, side ->
        @Composable {
            CompositionLocalProvider(LocalInUse provides (i == shown)) { Box(if (i == shown) Modifier else Modifier.clearAndSetSemantics {}) { side() } }
        }
    }
    Layout(contents = all, Modifier.fillMaxWidth()) { measured, limits ->
        val placed = measured.map { side -> side.map { it.measure(limits) } }
        val h = placed.maxOf { side -> side.maxOfOrNull { it.height } ?: 0 }
        layout(limits.maxWidth, h) { placed[shown].forEach { it.placeRelative(0, 0) } }
    }
}

@Composable
private fun Segments(audio: Boolean, pick: (Boolean) -> Unit) {
    val glow = StreamTubeTheme.extra.glow
    val ink = MaterialTheme.colorScheme.onSurface
    val at = animateFloatAsState(if (audio) 1f else 0f, spring(dampingRatio = 0.8f, stiffness = 500f), label = "segment")
    Row(
        Modifier.fillMaxWidth().height(44.dp).clip(CircleShape).background(ink.copy(alpha = 0.08f)).faceted(CircleShape).drawBehind {
            val m = 4.dp.toPx()
            val w = size.width / 2
            val left = if (layoutDirection == androidx.compose.ui.unit.LayoutDirection.Rtl) w * (1f - at.value) else w * at.value
            drawRoundRect(Brush.linearGradient(glow, Offset(left, 0f), Offset(left + w, size.height)), Offset(left + m, m), Size(w - 2 * m, size.height - 2 * m), CornerRadius(size.height / 2))
        },
    ) {
        @Composable fun side(on: Boolean, icon: ImageVector, text: String, value: Boolean) {
            val colour by animateColorAsState(if (on) MaterialTheme.colorScheme.onPrimary else ink, label = "segmentText")
            Row(Modifier.weight(1f).height(44.dp).pressable(onClick = { pick(value) }, corner = 24.dp, highlight = false, role = Role.Tab).semantics { selected = on }, horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) {
                Icon(icon, null, Modifier.size(19.dp), tint = colour)
                Text(text, Modifier.padding(start = 7.dp), color = colour, fontSize = 14.5.sp, fontWeight = FontWeight.SemiBold)
            }
        }
        side(!audio, Icons.Rounded.Videocam, "Video", false)
        side(audio, Icons.Rounded.MusicNote, "Sound only", true)
    }
}

@Composable
private fun <T> Tiles(all: List<T>, across: Int, tile: @Composable (T, Modifier) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        all.chunked(across).forEach { row ->
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                row.forEach { tile(it, Modifier.weight(1f)) }
                repeat(across - row.size) { Box(Modifier.weight(1f)) }
            }
        }
    }
}

@Composable
private fun Tile(name: String, note: String, on: Boolean, modifier: Modifier, wide: Boolean = false, onClick: () -> Unit) {
    val glow = StreamTubeTheme.extra.glow
    val ink = MaterialTheme.colorScheme.onSurface
    val lit by animateFloatAsState(if (on) 1f else 0f, label = "tile")
    val shape = RoundedCornerShape(16.dp)
    val body = modifier.pressable(onClick = onClick, enabled = LocalInUse.current, corner = 16.dp, role = Role.RadioButton).semantics { selected = on }.clip(shape).background(ink.copy(alpha = 0.06f))
        .drawBehind {
            drawRect(Brush.linearGradient(glow), alpha = 0.14f * lit)
            if (on && !wide) drawCircle(ink, 2.5.dp.toPx(), Offset(size.width - 10.dp.toPx(), 10.dp.toPx()))
        }
        .faceted(shape, on)
        .border(1.5.dp, if (on) Brush.linearGradient(glow) else Brush.linearGradient(listOf(ink.copy(alpha = 0.07f), ink.copy(alpha = 0.11f))), shape)
    if (wide) Row(body.heightIn(min = 50.dp).padding(horizontal = 14.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        val words = name.split("  ")
        Text(words[0], Modifier.widthIn(min = 56.dp), color = ink, fontSize = 15.5.sp, fontWeight = FontWeight.Bold)
        if (words.size > 1) Text(words[1], Modifier.weight(1f).padding(start = 8.dp), color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Text(note, if (words.size > 1) Modifier else Modifier.weight(1f).padding(start = 8.dp), color = if (words.size > 1) ink else MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 13.sp, lineHeight = 17.sp)
        Icon(if (on) Icons.Rounded.CheckCircle else Icons.Rounded.RadioButtonUnchecked, null, Modifier.padding(start = 10.dp).size(22.dp), tint = if (on) ink else ink.copy(alpha = 0.4f))
    } else Column(body.heightIn(min = 56.dp).padding(horizontal = 6.dp, vertical = 8.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
        Text(name, color = ink, fontSize = 15.5.sp, fontWeight = FontWeight.Bold, maxLines = 1)
        Text(note, color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 11.5.sp, maxLines = 1, textAlign = TextAlign.Center, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
private fun Option(title: String, detail: String, on: Boolean, enabled: Boolean = true, set: (Boolean) -> Unit) {
    val faint = if (enabled) 1f else 0.45f
    Row(Modifier.fillMaxWidth().pressable(onClick = { set(!on) }, enabled = enabled, corner = 18.dp, role = Role.Switch).semantics { toggleableState = ToggleableState(on) }.padding(horizontal = 14.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(title, color = MaterialTheme.colorScheme.onSurface.copy(alpha = faint), fontSize = 14.5.sp, fontWeight = FontWeight.Medium)
            Text(detail, color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = faint), fontSize = 12.5.sp, lineHeight = 16.sp)
        }
        Switch(on, null, Modifier.padding(start = 10.dp), enabled = enabled)
    }
}

/** Where the file goes, in one line that opens the folder picker. */
@Composable
private fun SaveTo() {
    val s = LocalSettings.current
    val context = LocalContext.current
    val pick = rememberFolderPicker()
    val fallback = if (s.dlFolder.isEmpty() && !s.dlPublicFolder) "BBM-Tube's own folder" else "Download › BBM-Tube"
    val storage by produceState<Triple<Boolean, String, Long?>?>(null, s.dlFolder, s.dlPublicFolder) {
        value = null
        value = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
            val folder = s.dlFolder
            val ok = folder.isEmpty() || runCatching { Folders.usable(context, folder) }.getOrDefault(false)
            val label = if (ok && folder.isNotEmpty()) runCatching { Folders.name(context, folder) }.getOrNull() else null
            Triple(ok, label ?: fallback, runCatching { Folders.freeSpace(context, folder) }.getOrNull())
        }
    }
    val reachable = storage?.first ?: true
    val place = storage?.second ?: "Checking storage…"
    val free = storage?.third
    Row(
        Modifier.fillMaxWidth().pressable(onClick = pick, corner = 18.dp).clip(RoundedCornerShape(18.dp)).background(MaterialTheme.colorScheme.onSurface.copy(alpha = 0.06f)).padding(horizontal = 14.dp, vertical = 11.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(Icons.Rounded.Folder, null, Modifier.size(22.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
        Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
            Text(place, color = MaterialTheme.colorScheme.onSurface, fontSize = 14.5.sp, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
            // One line from the start, so the free space moves nothing when it is known.
            Text(if (!reachable) "The chosen folder can't be reached" else free?.takeIf { it > 0 }?.let { "${fileSize(it)} free" } ?: "Phone storage or SD card", color = if (reachable) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.error, fontSize = 12.5.sp, maxLines = 1)
        }
        Text("Change", color = MaterialTheme.colorScheme.primary, fontSize = 13.5.sp, fontWeight = FontWeight.SemiBold)
    }
}

@Composable
private fun MainPill(label: String, chosen: String, enabled: Boolean, onClick: () -> Unit) {
    val primary = MaterialTheme.colorScheme.primary
    val ink = MaterialTheme.colorScheme.onPrimary
    Row(
        Modifier.fillMaxWidth().height(54.dp).pressable(onClick = onClick, enabled = enabled, corner = 27.dp).clip(CircleShape)
            .background(primary.copy(alpha = if (enabled) 1f else 0.35f)).faceted(CircleShape).padding(start = 14.dp, end = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(Icons.Rounded.Download, null, Modifier.size(22.dp), tint = ink)
        Text(label, Modifier.weight(1f).padding(start = 10.dp), color = ink, fontSize = 15.5.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Text(chosen, Modifier.widthIn(max = 126.dp).clip(CircleShape).background(androidx.compose.ui.graphics.Color.Black.copy(alpha = 0.30f)).padding(horizontal = 12.dp, vertical = 7.dp), color = Color.White, fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

/** A playlist's videos, to leave some out. */
@Composable
private fun VideoPicker(batch: List<VideoItem>, picked: Set<String>, open: Boolean, toggle: () -> Unit, set: (Set<String>) -> Unit) {
    val ink = MaterialTheme.colorScheme.onSurface
    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(ink.copy(alpha = 0.06f))) {
        Row(Modifier.fillMaxWidth().height(46.dp).padding(start = 14.dp, end = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(if (open) "Hide the list" else "Choose videos", Modifier.weight(1f).pressable(onClick = toggle), color = ink, fontSize = 14.5.sp, fontWeight = FontWeight.Medium)
            if (open) Text(if (picked.isEmpty()) "Select all" else "Select none", Modifier.pressable(onClick = { set(if (picked.isEmpty()) batch.map { it.id }.toSet() else emptySet()) }).padding(8.dp), color = MaterialTheme.colorScheme.primary, fontSize = 13.5.sp, fontWeight = FontWeight.SemiBold)
        }
        // The list has a height of its own, so it can scroll inside the sheet.
        if (open) LazyColumn(Modifier.fillMaxWidth().heightIn(max = 260.dp)) {
            items(batch) { v ->
                val on = v.id in picked
                Row(
                    Modifier.fillMaxWidth().pressable(onClick = { set(if (on) picked - v.id else picked + v.id) }, role = Role.Checkbox).semantics { toggleableState = ToggleableState(on) }.padding(horizontal = 14.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(if (on) Icons.Rounded.CheckCircle else Icons.Rounded.RadioButtonUnchecked, null, Modifier.size(22.dp), tint = if (on) MaterialTheme.colorScheme.primary else ink.copy(alpha = 0.4f))
                    Text(v.title, Modifier.padding(start = 12.dp), color = ink, fontSize = 14.sp, lineHeight = 18.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
                }
            }
        }
    }
}
