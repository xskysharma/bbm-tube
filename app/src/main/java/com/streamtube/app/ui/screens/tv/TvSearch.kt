package com.streamtube.app.ui.screens.tv

import androidx.compose.ui.zIndex
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.material.icons.outlined.Language
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.animateFloatAsState
import android.view.KeyEvent
import androidx.compose.foundation.border
import androidx.compose.foundation.background
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.Backspace
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.Keyboard
import androidx.compose.material.icons.outlined.Mic
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.SpaceBar
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.focusRestorer
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.streamtube.app.R
import com.streamtube.app.data.SearchFilter
import com.streamtube.app.data.model.ChannelItem
import com.streamtube.app.data.model.PlaylistItem
import com.streamtube.app.data.model.VideoItem
import com.streamtube.app.ui.LocalActions
import com.streamtube.app.ui.LocalSettings
import com.streamtube.app.ui.components.ErrorState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.OutlinedTextField
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.TextRange
import com.streamtube.app.ui.components.OnNearEnd
import com.streamtube.app.ui.components.pressable
import com.streamtube.app.ui.screens.search.SearchViewModel
import com.streamtube.app.ui.theme.StreamTubeTheme
import kotlinx.coroutines.delay

/** The TV's Search: a keyboard under the remote with suggestions beside it, then the results across the whole page. */
@Composable
fun TvSearchScreen(vm: SearchViewModel, initial: String?) {
    val actions = LocalActions.current
    val s = LocalSettings.current
    var text by rememberSaveable { mutableStateOf(initial.orEmpty()) }
    val submitted by vm.submitted.collectAsState()
    var typing by rememberSaveable { mutableStateOf(initial.isNullOrBlank()) }
    var system by remember { mutableStateOf(false) }
    var edits by remember { mutableStateOf(0) }
    val keys = remember { FocusRequester() }
    val results = remember { FocusRequester() }
    var editing by remember { mutableStateOf(false) }
    fun erase() { if (text.isNotEmpty()) {
        text = text.substring(0, Character.offsetByCodePoints(text, text.length, -1))
        vm.input.value = text
        typing = true
    } }
    fun go(q: String) {
        if (q.isBlank() || actions.handleLink(q.trim())) return
        text = q; typing = false; vm.submit(q)
    }
    fun type(t: String) { text = t; vm.input.value = t; typing = true }
    LaunchedEffect(Unit) { if (!initial.isNullOrBlank() && submitted == null) vm.submit(initial); delay(80); runCatching { keys.requestFocus() } }

    LaunchedEffect(edits) { if (edits > 0) { delay(60); runCatching { keys.requestFocus() } } }
    val state by vm.results.collectAsState()
    val filter by vm.filter.collectAsState()
    val rules by vm.contentFilter.collectAsState()
    val progress by vm.progress.collectAsState()
    val suggestions by vm.suggestions.collectAsState()
    val history by vm.history.collectAsState()
    val found = remember(state.items, rules) { rules?.apply(state.items, allowShorts = true) ?: state.items }
    // New results take the remote; without this it would stay on the letters.
    LaunchedEffect(typing, found.isNotEmpty(), submitted) { if (!typing && found.isNotEmpty()) { delay(80); runCatching { results.requestFocus() } } }

    Row(
        // A keyboard, or a phone used as the remote, can simply type.
        Modifier.fillMaxSize().onPreviewKeyEvent { e ->
            val k = e.nativeKeyEvent
            if (k.action != KeyEvent.ACTION_DOWN || system) return@onPreviewKeyEvent false
            when {
                k.keyCode == KeyEvent.KEYCODE_DEL -> { erase(); true }
                k.keyCode == KeyEvent.KEYCODE_SEARCH || (typing && k.device?.keyboardType == android.view.InputDevice.KEYBOARD_TYPE_ALPHABETIC && (k.keyCode == KeyEvent.KEYCODE_ENTER || k.keyCode == KeyEvent.KEYCODE_NUMPAD_ENTER)) -> { go(text); true }
                k.unicodeChar in 32..Character.MAX_CODE_POINT && k.keyCode != KeyEvent.KEYCODE_ENTER -> { type(text + String(Character.toChars(k.unicodeChar))); true }
                else -> false
            }
        },
    ) {
        if (typing || submitted == null) Column(Modifier.width(minOf(470.dp, (androidx.compose.ui.platform.LocalConfiguration.current.screenWidthDp * 0.56f).dp)).fillMaxHeight().padding(start = 12.dp, top = 14.dp, bottom = 10.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(
                Modifier.fillMaxWidth().height(50.dp).clip(RoundedCornerShape(25.dp)).background(StreamTubeTheme.extra.chip)
                    .onFocusChanged { editing = it.isFocused }
                    .border(if (editing) 3.dp else 1.dp, if (editing) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.outline, RoundedCornerShape(25.dp))
                    .pressable(onClick = { system = true }, corner = 25.dp)
                    .semantics { contentDescription = "Open system keyboard. $text" }.padding(horizontal = 18.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(Icons.Outlined.Keyboard, null, Modifier.size(21.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                Text(if (text.isEmpty()) "Type or press OK" else text.takeLast(38), color = if (text.isEmpty()) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface,
                    fontSize = 18.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Clip, modifier = Modifier.weight(1f, false).padding(start = 12.dp))
                Box(Modifier.padding(start = 2.dp).width(2.dp).height(22.dp).background(MaterialTheme.colorScheme.primary))
            }
            TvKeyboard(keys, Modifier.weight(1f, fill = false), type = { type(text + it) }, delete = { erase() }, clear = { type("") },
                speak = { actions.listen { go(it) } }, system = { system = true }, search = { go(text) })
        }
        Column(Modifier.weight(1f).fillMaxHeight().padding(start = 14.dp)) {
            if (typing || submitted == null) {
                val old = history.map { it.query }.filter { text.isBlank() || it.contains(text.trim(), true) }.take(if (text.isBlank()) 14 else 4)
                val fresh = if (text.isBlank()) emptyList() else suggestions.filter { q -> old.none { it.equals(q, true) } }
                TvHeader(if (text.isBlank()) "Recent searches" else "Suggestions", if (old.isEmpty() && fresh.isEmpty()) "Type with the remote, or press the microphone" else null)
                LazyColumn(Modifier.focusRestorer().focusGroup(), contentPadding = PaddingValues(bottom = 40.dp)) {
                    items(old.size + fresh.size) { i ->
                        val q = if (i < old.size) old[i] else fresh[i - old.size]
                        TvLine(if (i < old.size) Icons.Outlined.History else Icons.Outlined.Search, q) { go(q) }
                    }
                }
            } else {
                TvHeader("Results for $submitted", "Hold OK on a video for more") {
                    TvPill("Edit", icon = Icons.Outlined.Keyboard) { typing = true; edits++ }
                    TvPill("Speak", icon = Icons.Outlined.Mic) { actions.listen { go(it) } }
                }
                TvPills(SearchFilter.entries.map { it.label }, filter.ordinal) { vm.setFilter(SearchFilter.entries[it]) }
                val error = state.error
                when {
                    state.loading && found.isEmpty() -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
                    error != null && found.isEmpty() -> ErrorState(error, onRetry = { vm.retry() })
                    state.loaded && found.isEmpty() -> TvEmpty(R.drawable.woven_search, "No results", "Try other words, or another filter above.")
                    else -> {
                        val grid = rememberLazyGridState()
                        grid.OnNearEnd { vm.loadMore() }
                        LazyVerticalGrid(videoColumns(s), Modifier.fillMaxSize().focusRestorer(results).focusGroup(), grid, contentPadding = PaddingValues(bottom = 48.dp)) {
                            items(found.size, key = { found[it].key }) { i ->
                                val m = if (i == 0) Modifier.focusRequester(results) else Modifier
                                when (val item = found[i]) {
                                    is VideoItem -> TvCell(item, progress[item.id] ?: 0f, modifier = m)
                                    is ChannelItem -> Box(Modifier.fillMaxWidth().padding(vertical = 14.dp), contentAlignment = Alignment.Center) { TvChannel(item.name, item.avatar, m) { actions.openChannel(item.url, item.name) } }
                                    is PlaylistItem -> Box(Modifier.padding(horizontal = 12.dp, vertical = 9.dp)) { TvPlaylistCard(item.name, item.thumbnail, item.count, item.uploader, m) { actions.openPlaylist(item.url) } }
                                }
                            }
                            if (state.loadingMore) item(span = { GridItemSpan(maxLineSpan) }) { Box(Modifier.fillMaxWidth().padding(20.dp), contentAlignment = Alignment.Center) { CircularProgressIndicator() } }
                        }
                    }
                }
            }
        }
    }
    if (system) {
        var query by rememberSaveable(stateSaver = TextFieldValue.Saver) {
            mutableStateOf(TextFieldValue(text, TextRange(text.length)))
        }
        val field = remember { FocusRequester() }
        val keyboard = LocalSoftwareKeyboardController.current
        fun close() { keyboard?.hide(); system = false }
        fun search() {
            val q = query.text.trim()
            if (q.isNotEmpty()) { close(); go(q) }
        }
        AlertDialog(
            onDismissRequest = { close() },
            title = { Text("Search YouTube") },
            text = {
                OutlinedTextField(
                    value = query, onValueChange = { query = it },
                    modifier = Modifier.fillMaxWidth().focusRequester(field),
                    singleLine = true, placeholder = { Text("Videos, channels or links") },
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                    keyboardActions = KeyboardActions(onSearch = { search() }),
                )
                LaunchedEffect(Unit) {
                    field.requestFocus()
                    androidx.compose.runtime.withFrameNanos { }
                    keyboard?.show()
                }
            },
            confirmButton = { TvPill("Search", icon = Icons.Outlined.Search) { search() } },
            dismissButton = { TvPill("Cancel") { close() } },
        )
    }
}

private val Letters = listOf("1234567890", "qwertyuiop", "asdfghjkl", "zxcvbnm")
private val Signs = listOf("1234567890", "@#$%&-+()/", "*\"':;!?,.", "_=~|€£₹")

/**
 * A keyboard laid out as on the phone: four rows, the middle one set in by half a key, and the long keys below. The
 * remote starts in the middle, where no letter is far.
 */
@Composable
private fun TvKeyboard(
    start: FocusRequester, modifier: Modifier, type: (String) -> Unit, delete: () -> Unit, clear: () -> Unit,
    speak: () -> Unit, system: () -> Unit, search: () -> Unit,
) {
    var signs by rememberSaveable { mutableStateOf(false) }
    BoxWithConstraints(modifier) {
        val gap = 6.dp
        val tall = ((maxHeight - 20.dp - gap * 4) / 5).coerceIn(25.dp, 46.dp)
        Column(
            Modifier.fillMaxWidth().clip(RoundedCornerShape(22.dp)).background(MaterialTheme.colorScheme.surfaceContainer)
                .border(1.dp, com.streamtube.app.ui.components.glassRim(StreamTubeTheme.extra.isDark, StreamTubeTheme.extra.glow.last()), RoundedCornerShape(22.dp))
                .padding(10.dp).focusRestorer(start).focusGroup(),
            verticalArrangement = Arrangement.spacedBy(gap),
        ) {
            (if (signs) Signs else Letters).forEachIndexed { r, row ->
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(gap)) {
                    if (r == 2) Spacer(Modifier.weight(0.42f))
                    if (r == 3) TvKey(if (signs) "ABC" else "?123", null, Modifier.weight(1.5f), tall, Kind.Tool) { signs = !signs }
                    row.forEachIndexed { i, ch -> TvKey(ch.toString(), null, Modifier.weight(1f).then(if (r == 2 && i == 4) Modifier.focusRequester(start) else Modifier), tall, if (r == 0) Kind.Number else Kind.Letter) { type(ch.toString()) } }
                    if (r == 2) Spacer(Modifier.weight(0.42f))
                    if (r == 3) TvKey("Delete. Hold OK to clear", Icons.AutoMirrored.Outlined.Backspace, Modifier.weight(1.5f), tall, Kind.Tool, onHold = clear, onClick = delete)
                }
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(gap)) {
                TvKey("Full keyboard, for every language", Icons.Outlined.Language, Modifier.weight(1.5f), tall, Kind.Tool, onClick = system)
                TvKey("Speak", Icons.Outlined.Mic, Modifier.weight(1.5f), tall, Kind.Tool, onClick = speak)
                TvKey("Space", Icons.Outlined.SpaceBar, Modifier.weight(5f), tall, Kind.Letter) { type(" ") }
                TvKey("Search", Icons.Outlined.Search, Modifier.weight(2f), tall, Kind.Go, onClick = search)
            }
        }
    }
}

private enum class Kind { Letter, Number, Tool, Go }

@Composable
private fun TvKey(label: String, icon: ImageVector?, modifier: Modifier, tall: Dp, kind: Kind, onHold: (() -> Unit)? = null, onClick: () -> Unit) {
    var focused by remember { mutableStateOf(false) }
    // The key under the remote rises, as a phone's does under the finger.
    val grow = animateFloatAsState(if (focused) 1.13f else 1f, spring(dampingRatio = 0.72f, stiffness = 900f), label = "key")
    val lit = MaterialTheme.colorScheme.onSurface
    val glow = StreamTubeTheme.extra.glow
    val round = if (kind == Kind.Letter || kind == Kind.Number) 9.dp else tall / 2
    Box(
        modifier.zIndex(if (focused) 1f else 0f).graphicsLayer { scaleX = grow.value; scaleY = grow.value }.onFocusChanged { focused = it.isFocused }.height(tall).clip(RoundedCornerShape(round))
            .drawBehind {
                when {
                    focused -> drawRect(lit)
                    kind == Kind.Go -> drawRect(Brush.linearGradient(glow))
                    kind == Kind.Tool -> drawRect(glow.first().copy(alpha = 0.24f))
                    kind == Kind.Letter -> drawRect(lit.copy(alpha = 0.13f))
                }
            }
            .pressable(onClick = onClick, onLongClick = onHold, corner = round, highlight = false, ring = false).semantics { contentDescription = label },
        contentAlignment = Alignment.Center,
    ) {
        val c = if (focused) MaterialTheme.colorScheme.background else if (kind == Kind.Go) MaterialTheme.colorScheme.onPrimary else lit
        if (icon != null) Icon(icon, null, Modifier.size(21.dp), tint = c)
        else Text(label, color = c, fontSize = if (kind == Kind.Tool) 13.5.sp else if (kind == Kind.Number) 15.sp else 18.sp, fontWeight = FontWeight.Medium, maxLines = 1, softWrap = false)
    }
}

@Composable
private fun TvLine(icon: ImageVector, text: String, onClick: () -> Unit) {
    var focused by remember { mutableStateOf(false) }
    val lit = MaterialTheme.colorScheme.onSurface
    Row(
        Modifier.padding(horizontal = 12.dp, vertical = 2.dp).fillMaxWidth().onFocusChanged { focused = it.isFocused }.height(44.dp).clip(RoundedCornerShape(15.dp))
            .drawBehind { if (focused) drawRect(lit) }.pressable(onClick = onClick, corner = 15.dp, highlight = false, ring = false).padding(horizontal = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        val c = if (focused) MaterialTheme.colorScheme.background else MaterialTheme.colorScheme.onSurface
        Icon(icon, null, Modifier.size(20.dp), tint = c.copy(alpha = 0.8f))
        Text(text, color = c, fontSize = 15.5.sp, fontWeight = if (focused) FontWeight.Bold else FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(start = 14.dp))
    }
}
