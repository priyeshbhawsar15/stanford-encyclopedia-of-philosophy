package app.philosophyreader.ui.notebook

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.FilterList
import androidx.compose.material.icons.outlined.FormatColorFill
import androidx.compose.material.icons.outlined.Lightbulb
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.StickyNote2
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.philosophyreader.AppContainer
import app.philosophyreader.data.FolderTree
import app.philosophyreader.data.db.AnnotationEntity
import app.philosophyreader.data.db.AnnotationStatus
import app.philosophyreader.data.db.ItemType
import app.philosophyreader.ui.Nav
import app.philosophyreader.ui.Route
import app.philosophyreader.ui.components.Chip
import app.philosophyreader.ui.components.ContentWidth
import app.philosophyreader.ui.components.EmptyState
import app.philosophyreader.ui.components.ScreenTitle
import app.philosophyreader.ui.components.relativeTime
import app.philosophyreader.ui.theme.PhilTheme
import kotlinx.coroutines.launch

private data class Filters(val slug: String? = null, val color: String? = null, val folderId: Long? = null, val conceptId: Long? = null)

@Composable
fun NotebookScreen(container: AppContainer, nav: Nav) {
    val c = PhilTheme.colors
    val scope = rememberCoroutineScope()
    var tab by rememberSaveable { mutableStateOf(0) }
    var query by rememberSaveable { mutableStateOf("") }
    var filters by remember { mutableStateOf(Filters()) }
    var newConcept by remember { mutableStateOf(false) }
    val annotations by container.db.annotations().observeAll().collectAsStateWithLifecycle(emptyList())
    val entryNotes by container.db.annotations().observeEntryNotes().collectAsStateWithLifecycle(emptyList())
    val concepts by container.db.concepts().observeConcepts().collectAsStateWithLifecycle(emptyList())
    val conceptItems by container.db.concepts().observeAllItems().collectAsStateWithLifecycle(emptyList())
    val folders by container.db.library().observeFolders().collectAsStateWithLifecycle(emptyList())
    val folderItems by container.db.library().observeFolderItems().collectAsStateWithLifecycle(emptyList())
    val bookmarks by container.db.library().observeBookmarks().collectAsStateWithLifecycle(emptyList())

    val entries = remember(annotations, entryNotes) {
        (annotations.map { it.slug to it.entryTitle } + entryNotes.map { it.slug to it.title }).distinctBy { it.first }.sortedBy { it.second.lowercase() }
    }
    val folderSlugs = remember(filters.folderId, folders, folderItems, bookmarks) {
        filters.folderId?.let { fid ->
            val ids = FolderTree.descendants(folders, fid)
            val bmIds = folderItems.filter { it.folderId in ids && it.itemType == ItemType.BOOKMARK }.map { it.itemId }.toSet()
            bookmarks.filter { it.id in bmIds }.map { it.slug }.toSet()
        }
    }
    val conceptAnnIds = remember(filters.conceptId, conceptItems) {
        filters.conceptId?.let { cid -> conceptItems.filter { it.conceptId == cid }.mapNotNull { it.annotationId }.toSet() }
    }
    val q = query.trim().lowercase()
    fun AnnotationEntity.matches(): Boolean =
        (filters.slug == null || slug == filters.slug) &&
            (filters.color == null || color == filters.color) &&
            (folderSlugs == null || slug in folderSlugs) &&
            (conceptAnnIds == null || id in conceptAnnIds) &&
            (q.isEmpty() || quote.lowercase().contains(q) || note.lowercase().contains(q) || entryTitle.lowercase().contains(q))

    val highlights = annotations.filter { it.color != null && it.matches() }
    val notes = annotations.filter { (it.note.isNotBlank() || it.color == null) && it.matches() }
    val shownEntryNotes = entryNotes.filter {
        filters.color == null && filters.conceptId == null &&
            (filters.slug == null || it.slug == filters.slug) && (folderSlugs == null || it.slug in folderSlugs) &&
            (q.isEmpty() || it.body.lowercase().contains(q) || it.title.lowercase().contains(q))
    }
    val shownConcepts = concepts.filter { q.isEmpty() || it.name.lowercase().contains(q) || it.summary.lowercase().contains(q) }
        .filter { con -> folderSlugs == null || folderItems.any { fi -> fi.itemType == ItemType.CONCEPT && fi.itemId == con.id && fi.folderId in FolderTree.descendants(folders, filters.folderId!!) } }
    val itemCount = remember(conceptItems) { conceptItems.groupingBy { it.conceptId }.eachCount() }

    ContentWidth(modifier = Modifier.windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal))) {
        Column(Modifier.fillMaxSize()) {
            ScreenTitle("Notebook") {
                if (tab == 2) TextButton(onClick = { newConcept = true }) { Icon(Icons.Outlined.Add, null, modifier = Modifier.size(18.dp)); Spacer(Modifier.width(4.dp)); Text("Concept") }
            }
            Row(Modifier.padding(horizontal = 16.dp, vertical = 4.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Chip("Highlights", tab == 0, { tab = 0 })
                Chip("Notes", tab == 1, { tab = 1 })
                Chip("Concepts", tab == 2, { tab = 2 })
            }
            OutlinedTextField(
                query, { query = it }, singleLine = true, placeholder = { Text("Search your notebook") },
                leadingIcon = { Icon(Icons.Outlined.Search, null, tint = c.ink3) },
                trailingIcon = { if (query.isNotEmpty()) IconButton(onClick = { query = "" }) { Icon(Icons.Outlined.Close, "Clear", tint = c.ink3) } },
                shape = RoundedCornerShape(14.dp), modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp),
                colors = OutlinedTextFieldDefaults.colors(focusedBorderColor = c.accent, unfocusedBorderColor = c.rule),
            )
            FilterBar(filters, entries, folders.map { it.id to FolderTree.path(folders, it.id) }.sortedBy { it.second.lowercase() },
                concepts.map { it.id to it.name }, showColor = tab == 0, showConcept = tab != 2) { filters = it }
            LazyColumn(Modifier.fillMaxSize()) {
                when (tab) {
                    0 -> {
                        if (highlights.isEmpty()) item { EmptyState(Icons.Outlined.FormatColorFill, "No highlights", if (annotations.isEmpty()) "Select text while reading and tap a colour." else "Nothing matches these filters.") }
                        items(highlights, key = { it.id }) { a -> AnnotationCard(a) { nav.entry(a.slug, annotationId = a.id) } }
                    }
                    1 -> {
                        if (notes.isEmpty() && shownEntryNotes.isEmpty()) item { EmptyState(Icons.Outlined.StickyNote2, "No notes", "Add a note to a passage from the selection bar, or an entry note from the reader's menu.") }
                        items(shownEntryNotes, key = { "en-" + it.slug }) { n ->
                            Column(Modifier.fillMaxWidth().clickable { nav.entry(n.slug) }.padding(horizontal = 20.dp, vertical = 12.dp)) {
                                Text("ENTRY NOTE", style = MaterialTheme.typography.labelSmall, color = c.accent, fontWeight = FontWeight.SemiBold)
                                Text(n.title, fontFamily = PhilTheme.serif, fontSize = 16.sp, fontWeight = FontWeight.SemiBold, color = c.ink)
                                Text(n.body, style = MaterialTheme.typography.bodyMedium, color = c.ink2, maxLines = 6, overflow = TextOverflow.Ellipsis)
                                Text(relativeTime(n.updatedAt), style = MaterialTheme.typography.labelSmall, color = c.ink3)
                            }
                        }
                        items(notes, key = { "n-" + it.id }) { a -> AnnotationCard(a) { nav.entry(a.slug, annotationId = a.id) } }
                    }
                    else -> {
                        if (shownConcepts.isEmpty()) item { EmptyState(Icons.Outlined.Lightbulb, "No concepts", "Save passages, definitions and explanations as concepts from the reader, or create one here.") }
                        items(shownConcepts, key = { "c-" + it.id }) { con ->
                            Row(Modifier.fillMaxWidth().clickable { nav.open(Route.Concept(con.id)) }.padding(horizontal = 20.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                                Icon(Icons.Outlined.Lightbulb, null, tint = c.accent, modifier = Modifier.size(20.dp))
                                Spacer(Modifier.width(12.dp))
                                Column(Modifier.weight(1f)) {
                                    Text(con.name, fontFamily = PhilTheme.serif, fontSize = 17.sp, fontWeight = FontWeight.SemiBold, color = c.ink)
                                    if (con.summary.isNotBlank()) Text(con.summary, style = MaterialTheme.typography.bodySmall, color = c.ink2, maxLines = 2, overflow = TextOverflow.Ellipsis)
                                }
                                Text("${itemCount[con.id] ?: 0}", style = MaterialTheme.typography.labelMedium, color = c.ink3)
                            }
                        }
                    }
                }
                item { Spacer(Modifier.height(24.dp)) }
            }
        }
    }
    if (newConcept) {
        var name by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { newConcept = false }, containerColor = c.sheet,
            title = { Text("New concept") },
            text = { OutlinedTextField(name, { name = it }, singleLine = true, label = { Text("Name") }) },
            confirmButton = {
                TextButton(enabled = name.isNotBlank(), onClick = {
                    newConcept = false
                    scope.launch { val id = container.library.createConcept(name); nav.open(Route.Concept(id)) }
                }) { Text("Create") }
            },
            dismissButton = { TextButton(onClick = { newConcept = false }) { Text("Cancel") } },
        )
    }
}

@Composable
private fun FilterBar(
    f: Filters, entries: List<Pair<String, String>>, folders: List<Pair<Long, String>>, concepts: List<Pair<Long, String>>,
    showColor: Boolean, showConcept: Boolean, onChange: (Filters) -> Unit,
) {
    val c = PhilTheme.colors
    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
        Icon(Icons.Outlined.FilterList, null, tint = c.ink3, modifier = Modifier.size(18.dp))
        Picker("Entry", entries.firstOrNull { it.first == f.slug }?.second, entries.map { it.first to it.second }) { onChange(f.copy(slug = it)) }
        if (showColor) {
            listOf("yellow", "green", "blue", "pink").forEach { col ->
                Box(Modifier.size(28.dp).clip(RoundedCornerShape(14.dp)).background(if (f.color == col) c.ink else c.rule).padding(3.dp)
                    .clip(RoundedCornerShape(12.dp)).background(c.swatch(col)).clickable { onChange(f.copy(color = if (f.color == col) null else col)) })
            }
        }
        Picker("Folder", folders.firstOrNull { it.first == f.folderId }?.second, folders.map { it.first to it.second }) { onChange(f.copy(folderId = it)) }
        if (showConcept) Picker("Concept", concepts.firstOrNull { it.first == f.conceptId }?.second, concepts) { onChange(f.copy(conceptId = it)) }
    }
}

@Composable
private fun <K> Picker(label: String, current: String?, options: List<Pair<K, String>>, onPick: (K?) -> Unit) {
    var open by remember { mutableStateOf(false) }
    val c = PhilTheme.colors
    Box {
        Chip(current?.let { "$label: ${it.take(22)}" } ?: label, current != null, { if (current != null) onPick(null) else open = true })
        DropdownMenu(open, { open = false }, containerColor = c.sheet, modifier = Modifier.heightIn(max = 360.dp)) {
            if (options.isEmpty()) DropdownMenuItem(text = { Text("Nothing yet", color = c.ink3) }, onClick = { open = false })
            options.forEach { (k, name) -> DropdownMenuItem(text = { Text(name, maxLines = 1, overflow = TextOverflow.Ellipsis) }, onClick = { open = false; onPick(k) }) }
        }
    }
}

@Composable
fun AnnotationCard(a: AnnotationEntity, onClick: () -> Unit) {
    val c = PhilTheme.colors
    Row(Modifier.fillMaxWidth().clickable(onClick = onClick).padding(start = 20.dp, end = 20.dp, top = 12.dp, bottom = 12.dp)) {
        Box(Modifier.width(4.dp).height(56.dp).clip(RoundedCornerShape(2.dp)).background(if (a.color == null) c.ink3 else c.swatch(a.color)))
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(a.quote.replace(Regex("\\s+"), " ").trim(), fontFamily = PhilTheme.serif, fontSize = 15.5.sp, lineHeight = 23.sp, color = c.ink, maxLines = 5, overflow = TextOverflow.Ellipsis)
            if (a.note.isNotBlank()) {
                Text(a.note, style = MaterialTheme.typography.bodyMedium, color = c.ink2, modifier = Modifier.padding(top = 6.dp), maxLines = 4, overflow = TextOverflow.Ellipsis)
            }
            Text(
                listOf(a.entryTitle, a.sectionTitle.ifBlank { "Preamble" }, relativeTime(a.updatedAt)).joinToString(" · ") + if (a.status == AnnotationStatus.DETACHED) " · detached" else "",
                style = MaterialTheme.typography.labelSmall, color = if (a.status == AnnotationStatus.DETACHED) c.badge else c.ink3,
                modifier = Modifier.padding(top = 6.dp), maxLines = 1, overflow = TextOverflow.Ellipsis,
            )
        }
    }
}
