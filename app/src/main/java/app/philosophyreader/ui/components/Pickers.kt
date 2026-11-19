package app.philosophyreader.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.CreateNewFolder
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material.icons.outlined.Inbox
import androidx.compose.material.icons.outlined.Lightbulb
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.philosophyreader.AppContainer
import app.philosophyreader.data.FolderTree
import app.philosophyreader.data.db.ConceptEntity
import app.philosophyreader.data.db.FolderEntity
import app.philosophyreader.ui.theme.PhilTheme
import kotlinx.coroutines.launch

/** Standard bottom sheet with the app's colours and a title row. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PhilSheet(
    onDismiss: () -> Unit,
    title: String? = null,
    subtitle: String? = null,
    skipPartial: Boolean = false,
    dim: Boolean = true,
    content: @Composable ColumnScope.() -> Unit,
) {
    val c = PhilTheme.colors
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = skipPartial),
        containerColor = c.sheet, contentColor = c.ink, scrimColor = if (dim) c.ink.copy(alpha = if (c.dark) 0.5f else 0.3f) else androidx.compose.ui.graphics.Color.Transparent,
        tonalElevation = 0.dp,
    ) {
        Column(Modifier.fillMaxWidth().navigationBarsPadding().padding(bottom = 12.dp)) {
            if (title != null) {
                Text(title, style = MaterialTheme.typography.titleLarge, color = c.ink, modifier = Modifier.padding(horizontal = 20.dp),
                    maxLines = 2, overflow = TextOverflow.Ellipsis)
                if (subtitle != null) Text(subtitle, style = MaterialTheme.typography.bodySmall, color = c.ink3,
                    modifier = Modifier.padding(horizontal = 20.dp, vertical = 2.dp), maxLines = 2, overflow = TextOverflow.Ellipsis)
                Spacer(Modifier.size(10.dp))
            }
            content()
        }
    }
}

/** Rows of all folders (depth-first) for pickers. */
fun flattenFolders(folders: List<FolderEntity>): List<Pair<FolderEntity, Int>> {
    val byParent = folders.groupBy { it.parentId }
    val out = mutableListOf<Pair<FolderEntity, Int>>()
    fun walk(parent: Long?, depth: Int) {
        byParent[parent].orEmpty().sortedWith(compareBy({ it.sort }, { it.name.lowercase() })).forEach { f ->
            out += f to depth; walk(f.id, depth + 1)
        }
    }
    walk(null, 0)
    return out
}

/** Multi-select "save to folders" list. Changes apply immediately. */
@Composable
fun FolderPickerList(container: AppContainer, itemType: String, itemId: Long, modifier: Modifier = Modifier) {
    val c = PhilTheme.colors
    val scope = rememberCoroutineScope()
    val folders by container.db.library().observeFolders().collectAsStateWithLifecycle(emptyList())
    var selected by remember { mutableStateOf<Set<Long>?>(null) }
    var creating by remember { mutableStateOf(false) }
    LaunchedEffect(itemId) { selected = container.library.foldersOf(itemType, itemId) }
    val sel = selected ?: return
    val rows = remember(folders) { flattenFolders(folders) }

    fun apply(next: Set<Long>) {
        selected = next
        scope.launch { container.library.setFolders(itemType, itemId, next) }
    }

    Column(modifier) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Outlined.Inbox, null, tint = c.ink3, modifier = Modifier.size(20.dp))
            Spacer(Modifier.width(12.dp))
            Text(if (sel.isEmpty()) "In Unfiled" else "In ${sel.size} folder${if (sel.size > 1) "s" else ""}",
                style = MaterialTheme.typography.bodyMedium, color = c.ink2, modifier = Modifier.weight(1f))
            TextButton(onClick = { creating = true }) {
                Icon(Icons.Outlined.CreateNewFolder, null, modifier = Modifier.size(18.dp)); Spacer(Modifier.width(6.dp)); Text("New folder")
            }
        }
        LazyColumn(Modifier.heightIn(max = 380.dp)) {
            items(rows, key = { it.first.id }) { (f, depth) ->
                Row(
                    Modifier.fillMaxWidth().clickable { apply(if (f.id in sel) sel - f.id else sel + f.id) }
                        .padding(start = (16 + depth * 20).dp, end = 16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Checkbox(checked = f.id in sel, onCheckedChange = { apply(if (it) sel + f.id else sel - f.id) },
                        colors = CheckboxDefaults.colors(checkedColor = c.accent, checkmarkColor = c.accentInk, uncheckedColor = c.ink3))
                    Icon(Icons.Outlined.Folder, null, tint = c.ink3, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(10.dp))
                    Text(f.name, style = MaterialTheme.typography.bodyLarge, color = c.ink, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
        }
        if (rows.isEmpty()) {
            Text("No folders yet. Create one to organise your bookmarks.", color = c.ink3, style = MaterialTheme.typography.bodySmall,
                modifier = Modifier.padding(horizontal = 20.dp, vertical = 8.dp))
        }
    }
    if (creating) {
        NewFolderDialog(folders, onDismiss = { creating = false }) { name, parent ->
            creating = false
            scope.launch {
                val id = container.library.createFolder(name, parent)
                apply(sel + id)
            }
        }
    }
}

@Composable
fun NewFolderDialog(
    folders: List<FolderEntity>,
    initialParent: Long? = null,
    title: String = "New folder",
    initialName: String = "",
    showParent: Boolean = true,
    onDismiss: () -> Unit,
    onCreate: (String, Long?) -> Unit,
) {
    val c = PhilTheme.colors
    var name by remember { mutableStateOf(initialName) }
    var parent by remember { mutableStateOf(initialParent) }
    val rows = remember(folders) { flattenFolders(folders) }
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = c.sheet,
        title = { Text(title) },
        text = {
            Column {
                OutlinedTextField(name, { name = it }, singleLine = true, label = { Text("Name") }, modifier = Modifier.fillMaxWidth())
                if (showParent && rows.isNotEmpty()) {
                    Spacer(Modifier.size(12.dp))
                    Text("Inside", style = MaterialTheme.typography.labelLarge, color = c.ink2)
                    LazyColumn(Modifier.heightIn(max = 220.dp)) {
                        item {
                            Row(Modifier.fillMaxWidth().clickable { parent = null }, verticalAlignment = Alignment.CenterVertically) {
                                RadioButton(parent == null, { parent = null }); Text("Top level")
                            }
                        }
                        items(rows, key = { it.first.id }) { (f, depth) ->
                            Row(Modifier.fillMaxWidth().clickable { parent = f.id }.padding(start = (depth * 16).dp), verticalAlignment = Alignment.CenterVertically) {
                                RadioButton(parent == f.id, { parent = f.id }); Text(f.name, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                        }
                    }
                }
            }
        },
        confirmButton = { TextButton(enabled = name.isNotBlank(), onClick = { onCreate(name.trim(), parent) }) { Text(if (initialName.isEmpty()) "Create" else "Save") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

/** Ranks concept names against a query: prefix > word prefix > substring > subsequence. */
fun fuzzyScore(name: String, q: String): Int {
    if (q.isBlank()) return 1
    val n = name.lowercase(); val k = q.lowercase().trim()
    return when {
        n == k -> 100
        n.startsWith(k) -> 80
        n.split(Regex("[^a-z0-9]+")).any { it.startsWith(k) } -> 60
        n.contains(k) -> 40
        else -> {
            var i = 0
            for (ch in n) if (i < k.length && ch == k[i]) i++
            if (i == k.length) 10 else 0
        }
    }
}

/** Picks an existing concept (fuzzy search) or creates a new one. */
@Composable
fun ConceptPickerList(container: AppContainer, suggestedName: String, onPick: (ConceptEntity?, String) -> Unit) {
    val c = PhilTheme.colors
    val concepts by container.db.concepts().observeConcepts().collectAsStateWithLifecycle(emptyList())
    var q by remember { mutableStateOf(suggestedName.take(60)) }
    val matches = concepts.map { it to fuzzyScore(it.name, q) }.filter { it.second > 0 }.sortedByDescending { it.second }.map { it.first }
    val exact = concepts.any { it.name.equals(q.trim(), ignoreCase = true) }
    Column {
        OutlinedTextField(q, { q = it }, singleLine = true, label = { Text("Concept") },
            modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp))
        Spacer(Modifier.size(8.dp))
        LazyColumn(Modifier.heightIn(max = 360.dp)) {
            if (q.isNotBlank() && !exact) {
                item {
                    Row(
                        Modifier.fillMaxWidth().clickable { onPick(null, q.trim()) }.padding(horizontal = 20.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(Icons.Outlined.Add, null, tint = c.accent); Spacer(Modifier.width(12.dp))
                        Text("New concept “${q.trim()}”", color = c.accent, style = MaterialTheme.typography.bodyLarge)
                    }
                }
            }
            items(matches, key = { it.id }) { concept ->
                Row(
                    Modifier.fillMaxWidth().clickable { onPick(concept, concept.name) }.padding(horizontal = 20.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(Icons.Outlined.Lightbulb, null, tint = c.ink3, modifier = Modifier.size(20.dp)); Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text(concept.name, style = MaterialTheme.typography.bodyLarge, color = c.ink)
                        if (concept.summary.isNotBlank()) Text(concept.summary, style = MaterialTheme.typography.bodySmall, color = c.ink3, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
        }
    }
}

@Composable
fun Chip(text: String, selected: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val c = PhilTheme.colors
    Text(
        text, modifier = modifier.clip(RoundedCornerShape(10.dp))
            .background(if (selected) c.accentSoft else c.surface2)
            .clickable(onClick = onClick).padding(horizontal = 12.dp, vertical = 8.dp),
        color = if (selected) c.accent else c.ink2, style = MaterialTheme.typography.labelLarge, maxLines = 1,
    )
}
