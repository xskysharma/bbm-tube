package com.streamtube.app.ui.screens.subscriptions

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import com.streamtube.app.ui.components.GlassSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.streamtube.app.data.db.Subscription
import com.streamtube.app.ui.components.Avatar
import com.streamtube.app.ui.components.NameDialog

/** Makes, renames, fills and deletes subscription groups. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun GroupsSheet(groups: Map<String, Set<String>>, subs: List<Subscription>, onChange: (Map<String, Set<String>>) -> Unit, onDismiss: () -> Unit) {
    GlassSheet(onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        GroupsEditor(groups, subs, onChange)
    }
}

@Composable
internal fun GroupsEditor(groups: Map<String, Set<String>>, subs: List<Subscription>, onChange: (Map<String, Set<String>>) -> Unit) {
    var open by remember { mutableStateOf<String?>(null) }
    var naming by remember { mutableStateOf<String?>(null) } // "" makes a new group, else the group to rename
    val group = open?.takeIf { it in groups }
    Column(Modifier.navigationBarsPadding().padding(bottom = 12.dp)) {
        Row(Modifier.fillMaxWidth().padding(start = if (group == null) 20.dp else 8.dp, end = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            if (group != null) IconButton(onClick = { open = null }) { Icon(Icons.AutoMirrored.Outlined.ArrowBack, "Back") }
            Text(group ?: "Groups", style = MaterialTheme.typography.titleLarge, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
            if (group != null) {
                IconButton(onClick = { naming = group }) { Icon(Icons.Outlined.Edit, "Rename group") }
                IconButton(onClick = { onChange(groups - group); open = null }) { Icon(Icons.Outlined.Delete, "Delete group") }
            }
        }
        if (group == null) {
            Text(
                "Sort your subscriptions into groups. Each one becomes a filter above the feed.",
                style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(horizontal = 20.dp, vertical = 4.dp),
            )
            LazyColumn(Modifier.heightIn(max = 480.dp)) {
                items(groups.keys.toList(), key = { it }) { name ->
                    val n = groups.getValue(name).count { url -> subs.any { it.channelUrl == url } }
                    Row(Modifier.fillMaxWidth().clickable { open = name }.padding(horizontal = 20.dp, vertical = 14.dp)) {
                        Text(name, style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                        Text("$n channel${if (n == 1) "" else "s"}", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
            Row(Modifier.fillMaxWidth().clickable { naming = "" }.padding(horizontal = 20.dp, vertical = 14.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Outlined.Add, null, tint = MaterialTheme.colorScheme.primary)
                Spacer(Modifier.width(12.dp))
                Text("New group", color = MaterialTheme.colorScheme.primary)
            }
        } else {
            val members = groups.getValue(group)
            LazyColumn(Modifier.heightIn(max = 560.dp)) {
                items(subs, key = { it.channelUrl }) { s ->
                    val on = s.channelUrl in members
                    fun toggle() = onChange(groups + (group to if (on) members - s.channelUrl else members + s.channelUrl))
                    Row(Modifier.fillMaxWidth().clickable { toggle() }.padding(start = 20.dp, end = 8.dp, top = 4.dp, bottom = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                        Avatar(s.avatar, 36.dp, name = s.name)
                        Spacer(Modifier.width(12.dp))
                        Text(s.name, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                        Checkbox(on, { toggle() })
                    }
                }
            }
        }
    }
    naming?.let { old ->
        NameDialog(if (old.isEmpty()) "New group" else "Rename group", old, if (old.isEmpty()) "Create" else "Rename", onDismiss = { naming = null }) { typed ->
            val name = typed.trim()
            naming = null
            when {
                name.isEmpty() || name == old -> Unit
                name in groups -> open = name
                else -> {
                    // Rebuilt in order, so a renamed group keeps its place.
                    onChange(if (old.isEmpty()) groups + (name to emptySet()) else groups.entries.associate { (k, v) -> (if (k == old) name else k) to v })
                    open = name
                }
            }
        }
    }
}
