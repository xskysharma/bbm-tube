package com.streamtube.app.ui.screens.watch

import android.content.res.Configuration
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.VolumeUp
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.outlined.Bedtime
import androidx.compose.material.icons.outlined.ClosedCaption
import androidx.compose.material.icons.outlined.Headphones
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.Loop
import androidx.compose.material.icons.outlined.PlayCircleOutline
import androidx.compose.material.icons.outlined.Speed
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material.icons.outlined.AspectRatio
import androidx.compose.material.icons.outlined.Equalizer
import androidx.compose.material.icons.outlined.GraphicEq
import androidx.compose.material.icons.outlined.PhotoCamera
import androidx.compose.material.icons.outlined.Translate
import androidx.compose.runtime.collectAsState
import com.streamtube.app.data.prefs.K
import kotlinx.coroutines.launch
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material3.BottomSheetDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import com.streamtube.app.ui.components.GlassSheet
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.unit.dp
import com.streamtube.app.player.PlayerManager
import com.streamtube.app.player.PlayerState
import com.streamtube.app.player.SoundPreset
import com.streamtube.app.util.Format
import com.streamtube.app.util.speed

private enum class Page { Main, Quality, Speed, Captions, Translate, Audio, Boost, Equaliser, Sleep }

/** The player's gear menu: quality, speed, captions, audio track, loop, sleep timer... */
@Composable
fun PlayerSettingsSheet(
    manager: PlayerManager,
    state: PlayerState,
    zoom: Boolean,
    onZoom: (Boolean) -> Unit,
    showStats: Boolean,
    onStats: (Boolean) -> Unit,
    onDismiss: () -> Unit,
) {
    var page by remember { mutableStateOf(Page.Main) }
    val container = com.streamtube.app.ui.LocalContainer.current
    val settings = com.streamtube.app.ui.LocalSettings.current
    val actions = com.streamtube.app.ui.LocalActions.current
    val context = androidx.compose.ui.platform.LocalContext.current
    val manualSilence by manager.calls.manual.collectAsState()
    val silent by manager.calls.silent.collectAsState()
    val translation by container.translator.state.collectAsState()
    val videoId = state.current?.id
    val target = translation.target?.takeIf { translation.videoId == videoId }
    fun <T> set(key: androidx.datastore.preferences.core.Preferences.Key<T>, v: T) { container.scope.launch { container.settings.set(key, v) } }
    fun translate(lang: String) {
        val tracks = state.details?.captions.orEmpty()
        val track = com.streamtube.app.data.captions.Transcript.pick(tracks.filter { !it.language.startsWith(lang) }.ifEmpty { tracks }, "en") ?: return
        set(K.translateTo, lang)
        container.translator.start(videoId ?: return, track, lang) { manager.player.currentPosition }
    }
    val cfg = LocalConfiguration.current
    val isLandscape = cfg.screenWidthDp > cfg.screenHeightDp
    GlassSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
    ) {
        AnimatedContent(
            page,
            transitionSpec = {
                if (targetState != Page.Main) (slideInHorizontally { it / 3 } + fadeIn()) togetherWith (slideOutHorizontally { -it / 3 } + fadeOut())
                else (slideInHorizontally { -it / 3 } + fadeIn()) togetherWith (slideOutHorizontally { it / 3 } + fadeOut())
            },
            label = "playerSettings",
        ) { p ->
            Column(Modifier.fillMaxWidth().weight(1f, fill = false).verticalScroll(rememberScrollState()).navigationBarsPadding().padding(top = if (isLandscape) 6.dp else 0.dp, bottom = if (isLandscape) 6.dp else 12.dp)) {
                when (p) {
                    Page.Main -> {
                        if (!state.audioOnly && state.qualities.isNotEmpty()) MenuRow(Icons.Outlined.Tune, "Quality", state.qualitySummary, isLandscape) { page = Page.Quality }
                        if (state.current?.isLive != true) MenuRow(Icons.Outlined.Speed, "Playback speed", if (state.speed == 1f) "Normal" else Format.speed(state.speed), isLandscape) { page = Page.Speed }
                        MenuRow(Icons.Outlined.ClosedCaption, "Captions", state.captions.firstOrNull { it.id == state.selectedCaption }?.label ?: if (state.captions.isEmpty()) "Unavailable" else "Off", isLandscape) {
                            if (state.captions.isNotEmpty()) page = Page.Captions
                        }
                        if (state.details?.captions?.isNotEmpty() == true) MenuRow(Icons.Outlined.Translate, "Translate captions", target?.let { com.streamtube.app.data.captions.CaptionTranslator.languageName(it) } ?: "Off", isLandscape) { page = Page.Translate }
                        if (state.audioTracks.size > 1) MenuRow(Icons.AutoMirrored.Outlined.VolumeUp, "Audio track", state.audioTracks.firstOrNull { it.id == state.selectedAudio }?.label ?: "Default", isLandscape) { page = Page.Audio }
                        ToggleRow(Icons.Outlined.PlayCircleOutline, "Autoplay next video", settings.autoplayNext, isLandscape) { set(K.autoplayNext, it) }
                        ToggleRow(Icons.Outlined.Loop, "Loop video", state.loop, isLandscape) { manager.setLoop(it) }
                        if (!com.streamtube.app.ui.LocalTelevision.current) {
                            ToggleRow(Icons.Outlined.Headphones,
                                if (silent && !manualSilence) "Video muted · stay silent after call" else "Watch silently during calls",
                                manualSilence, isLandscape) { manager.calls.setManual(it) }
                        }
                        if (!silent && state.current?.isLive != true) ToggleRow(Icons.Outlined.Headphones, "Audio only", state.audioOnly, isLandscape) { manager.setAudioOnly(it); onDismiss() }
                        ToggleRow(Icons.Outlined.GraphicEq, "Skip silence", settings.skipSilence, isLandscape) { set(K.skipSilence, it) }
                        MenuRow(Icons.AutoMirrored.Outlined.VolumeUp, "Volume boost", if (settings.volumeBoost > 0) "+${settings.volumeBoost} dB" else "Off", isLandscape) { page = Page.Boost }
                        MenuRow(Icons.Outlined.Equalizer, "Equaliser", SoundPreset.of(settings.equaliser).label, isLandscape) { page = Page.Equaliser }
                        if (!state.audioOnly) MenuRow(Icons.Outlined.PhotoCamera, "Save a screenshot", "", isLandscape) {
                            saveScreenshot(container.scope, context, manager, state.current?.title.orEmpty(), actions); onDismiss()
                        }
                        ToggleRow(Icons.Outlined.AspectRatio, "Zoom to fill", zoom, isLandscape) { onZoom(it) }
                        MenuRow(Icons.Outlined.Bedtime, "Sleep timer", when {
                            state.sleepAtEnd -> "End of video"
                            state.sleepAt > 0 -> "${((state.sleepAt - System.currentTimeMillis()) / 60_000 + 1)} min left"
                            else -> "Off"
                        }, isLandscape) { page = Page.Sleep }
                        ToggleRow(Icons.Outlined.Info, "Stats for nerds", showStats, isLandscape) { onStats(it); onDismiss() }
                    }
                    Page.Quality -> {
                        Header("Quality", isLandscape) { page = Page.Main }
                        state.renderedSize?.takeUnless { state.audioOnly }?.let { size ->
                            Text("Video resolution  $size", Modifier.padding(horizontal = 20.dp, vertical = 4.dp),
                                style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        if (state.selectedQuality > 0 && state.playingQuality != state.selectedQuality) {
                            val actual = if (state.playingQuality > 0) "Playing ${state.playingQuality}p" else "Waiting for video"
                            val status = if (state.qualities.any { it.height == state.selectedQuality }) "requested" else "unavailable"
                            Text("$actual, ${state.selectedQuality}p $status", Modifier.padding(horizontal = 20.dp, vertical = 6.dp),
                                style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        Choice("Auto", "Adjusts to your connection", state.selectedQuality == 0, isLandscape) { manager.pickQuality(0); onDismiss() }
                        state.qualities.forEach { q ->
                            Choice(q.label, if (q.height >= 4320) "8K" else if (q.height >= 2160) "4K" else if (q.height >= 1440) "2K" else if (q.height >= 720) "HD" else null, state.selectedQuality == q.height, isLandscape) {
                                manager.pickQuality(q.height); onDismiss()
                            }
                        }
                    }
                    Page.Speed -> {
                        Header("Playback speed", isLandscape) { page = Page.Main }
                        var custom by remember { mutableFloatStateOf(state.speed) }
                        Column(Modifier.padding(horizontal = 24.dp, vertical = 8.dp)) {
                            Text(Format.speed(custom), style = MaterialTheme.typography.headlineSmall, modifier = Modifier.align(Alignment.CenterHorizontally))
                            Slider(value = custom, onValueChange = { custom = (Math.round(it * 20) / 20f) }, valueRange = 0.25f..4f, onValueChangeFinished = { manager.setSpeed(custom) })
                        }
                        listOf(0.25f, 0.5f, 0.75f, 1f, 1.25f, 1.5f, 1.75f, 2f, 3f).forEach { s ->
                            Choice(if (s == 1f) "Normal" else Format.speed(s), null, state.speed == s, isLandscape) { manager.setSpeed(s); onDismiss() }
                        }
                    }
                    Page.Captions -> {
                        Header("Captions", isLandscape) { page = Page.Main }
                        Choice("Off", null, state.selectedCaption == null, isLandscape) { manager.selectCaption(null); onDismiss() }
                        state.captions.forEach { c -> Choice(c.label, null, state.selectedCaption == c.id, isLandscape) { manager.selectCaption(c.id); onDismiss() } }
                    }
                    Page.Translate -> {
                        Header("Translate captions", isLandscape) { page = Page.Main }
                        Text(
                            "Translated on this phone. A language is downloaded once (about 30 MB).",
                            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(horizontal = 24.dp, vertical = 4.dp),
                        )
                        Choice("Off", null, target == null, isLandscape) { container.translator.stop(); onDismiss() }
                        val languages = remember {
                            val first = listOf(settings.translateTo, java.util.Locale.getDefault().language)
                            com.streamtube.app.data.captions.CaptionTranslator.languages().sortedBy { l -> first.indexOf(l.first).let { if (it < 0) 9 else it } }
                        }
                        languages.forEach { (code, name) -> Choice(name, null, target == code, isLandscape) { translate(code); onDismiss() } }
                    }
                    Page.Boost -> {
                        Header("Volume boost", isLandscape) { page = Page.Main }
                        listOf(0, 3, 6, 9, 12, 15).forEach { db ->
                            Choice(if (db == 0) "Off" else "+$db dB", if (db >= 12) "May distort" else null, settings.volumeBoost == db, isLandscape) { set(K.volumeBoost, db); onDismiss() }
                        }
                    }
                    Page.Equaliser -> {
                        Header("Equaliser", isLandscape) { page = Page.Main }
                        SoundPreset.entries.forEach { p -> Choice(p.label, p.detail, settings.equaliser == p.key, isLandscape) { set(K.equaliser, p.key); onDismiss() } }
                    }
                    Page.Audio -> {
                        Header("Audio track", isLandscape) { page = Page.Main }
                        state.audioTracks.forEach { a -> Choice(a.label, null, state.selectedAudio == a.id, isLandscape) { manager.selectAudio(a.id); onDismiss() } }
                    }
                    Page.Sleep -> {
                        Header("Sleep timer", isLandscape) { page = Page.Main }
                        Choice("Off", null, state.sleepAt == 0L && !state.sleepAtEnd, isLandscape) { manager.setSleepTimer(0); onDismiss() }
                        listOf(10, 15, 20, 30, 45, 60).forEach { m -> Choice("$m minutes", null, false, isLandscape) { manager.setSleepTimer(m); onDismiss() } }
                        Choice("End of video", null, state.sleepAtEnd, isLandscape) { manager.setSleepTimer(-1); onDismiss() }
                    }
                }
            }
        }
    }
}

@Composable
private fun Header(title: String, compact: Boolean = false, onBack: () -> Unit) {
    Row(Modifier.fillMaxWidth().clickable(onClick = onBack).padding(horizontal = 16.dp, vertical = if (compact) 8.dp else 14.dp), verticalAlignment = Alignment.CenterVertically) {
        Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back")
        Spacer(Modifier.width(20.dp))
        Text(title, style = MaterialTheme.typography.titleMedium)
    }
}

@Composable
private fun MenuRow(icon: ImageVector, title: String, value: String, compact: Boolean = false, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 20.dp, vertical = if (compact) 8.dp else 14.dp), verticalAlignment = Alignment.CenterVertically) {
        Icon(icon, null)
        Spacer(Modifier.width(20.dp))
        Text(title, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
        Text(value, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
        Icon(Icons.Rounded.ChevronRight, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun ToggleRow(icon: ImageVector, title: String, checked: Boolean, compact: Boolean = false, onChange: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth().clickable { onChange(!checked) }.padding(horizontal = 20.dp, vertical = if (compact) 2.dp else 6.dp), verticalAlignment = Alignment.CenterVertically) {
        Icon(icon, null)
        Spacer(Modifier.width(20.dp))
        Text(title, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
        Switch(checked = checked, onCheckedChange = onChange, modifier = if (compact) Modifier.scale(0.8f) else Modifier)
    }
}

@Composable
private fun Choice(title: String, badge: String?, selected: Boolean, compact: Boolean = false, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 20.dp, vertical = if (compact) 8.dp else 14.dp), verticalAlignment = Alignment.CenterVertically) {
        Icon(Icons.Filled.Check, null, Modifier.size(22.dp), tint = if (selected) MaterialTheme.colorScheme.primary else androidx.compose.ui.graphics.Color.Transparent)
        Spacer(Modifier.width(20.dp))
        Text(title, style = MaterialTheme.typography.bodyLarge)
        if (badge != null) {
            Spacer(Modifier.width(6.dp))
            Text(badge, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
        }
    }
}
