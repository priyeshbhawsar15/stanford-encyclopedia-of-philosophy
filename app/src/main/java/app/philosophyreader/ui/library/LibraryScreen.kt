package app.philosophyreader.ui.library

import androidx.compose.foundation.clickable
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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.Article
import androidx.compose.material.icons.outlined.Bookmarks
import androidx.compose.material.icons.outlined.ChevronRight
import androidx.compose.material.icons.outlined.CreateNewFolder
import androidx.compose.material.icons.outlined.ExpandMore
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material.icons.outlined.FolderOpen
import androidx.compose.material.icons.outlined.Inbox
import androidx.compose.material.icons.outlined.Lightbulb
import androidx.compose.material.icons.outlined.MoreVert
import androidx.compose.material.icons.outlined.SubdirectoryArrowRight
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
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
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.philosophyreader.AppContainer
import app.philosophyreader.data.FolderNode
import app.philosophyreader.data.FolderStats
import app.philosophyreader.data.FolderTree
import app.philosophyreader.data.db.BookmarkEntity
import app.philosophyreader.data.db.ConceptEntity
import app.philosophyreader.data.db.FolderEntity
import app.philosophyreader.data.db.ItemType
import app.philosophyreader.data.work.Workers
import app.philosophyreader.ui.Nav
import app.philosophyreader.ui.Route
import app.philosophyreader.ui.components.ContentWidth
import app.philosophyreader.ui.components.Dot
import app.philosophyreader.ui.components.EmptyState
import app.philosophyreader.ui.components.FolderPickerList
import app.philosophyreader.ui.components.NewFolderDialog
import app.philosophyreader.ui.components.PhilSheet
import app.philosophyreader.ui.components.ScreenTitle
import app.philosophyreader.ui.components.flattenFolders
import app.philosophyreader.ui.theme.PhilTheme
import kotlinx.coroutines.launch

private sealed interface LibRow {
    val key: String
    data class FolderRow(val node: FolderNode, val depth: Int, val expanded: Boolean) : LibRow { override val key = "f${node.folder.id}" }
    data class EntryRow(val folderId: Long?, val slug: String, val title: String, val bookmark: BookmarkEntity?, val depth: Int) : LibRow { override val key = "e$folderId-$slug" }
    data class SectionRow(val folderId: Long?, val bookmark: BookmarkEntity, val depth: Int) : LibRow { override val key = "s$folderId-${bookmark.id}" }
    data class ConceptRow(val folderId: Long, val concept: ConceptEntity, val depth: Int) : LibRow { override val key = "c$folderId-${concept.id}" }
    data class UnfiledRow(val count: Int, val expanded: Boolean) : LibRow { override val key = "unfiled" }
}

private sealed interface LibDialog {
    data class NewFolder(val parent: Long?) : LibDialog
    data class Rename(val folder: FolderEntity) : LibDialog
    data class Move(val folder: FolderEntity) : LibDialog
    data class Delete(val folder: FolderEntity, val stats: FolderStats) : LibDialog
    data class Folders(val type: String, val id: Long, val title: String) : LibDialog
    data class Note(val bookmark: BookmarkEntity) : LibDialog
}

@Composable
fun LibraryScreen(container: AppContainer, nav: Nav) {
    val c = PhilTheme.colors
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    val lib = container.db.library()
    val folders by lib.observeFolders().collectAsStateWithLifecycle(emptyList())
    val items by lib.observeFolderItems().collectAsStateWithLifecycle(emptyList())
    val bookmarks by lib.observeBookmarks().collectAsStateWithLifecycle(emptyList())
    val concepts by container.db.concepts().observeConcepts().collectAsStateWithLifecycle(emptyList())
    val states by container.db.reading().observeStates().collectAsStateWithLifecycle(emptyList())
    val summaries by container.db.entries().observeSummaries().collectAsStateWithLifecycle(emptyList())
    var expanded by rememberSaveable { mutableStateOf(setOf<Long>()) }
    var unfiledOpen by rememberSaveable { mutableStateOf(true) }
    var dialog by remember { mutableStateOf<LibDialog?>(null) }
    var toast by remember { mutableStateOf<String?>(null) }

    val pct = remember(states) { states.associate { it.slug to it.percent } }
    val entryBySlug = remember(summaries) { summaries.associateBy { it.slug } }
    val isRead = { slug: String -> (pct[slug] ?: 0f) >= 0.98f }
    val isRevised = { b: BookmarkEntity -> entryBySlug[b.slug]?.let { e -> e.revised || (b.savedModified != null && e.modified != null && e.modified != b.savedModified) } ?: false }
    val tree = remember(folders, items, bookmarks, pct, entryBySlug) { FolderTree.build(folders, items, bookmarks, isRead, isRevised) }
    val unfiled = remember(bookmarks, items) { FolderTree.unfiled(bookmarks, items) }
    val conceptById = remember(concepts) { concepts.associateBy { it.id } }

    fun entryRows(folderId: Long?, bms: List<BookmarkEntity>, depth: Int): List<LibRow> =
        bms.groupBy { it.slug }.flatMap { (slug, group) ->
            val entryBm = group.firstOrNull { it.sectionId.isEmpty() }
            listOf<LibRow>(LibRow.EntryRow(folderId, slug, group.first().title, entryBm, depth)) +
                group.filter { it.sectionId.isNotEmpty() }.map { LibRow.SectionRow(folderId, it, depth + 1) }
        }

    val rows = remember(tree, expanded, unfiled, unfiledOpen, conceptById) {
        val out = mutableListOf<LibRow>()
        fun walk(n: FolderNode, depth: Int) {
            val open = n.folder.id in expanded
            out += LibRow.FolderRow(n, depth, open)
            if (!open) return
            n.children.forEach { walk(it, depth + 1) }
            out += entryRows(n.folder.id, n.bookmarks, depth + 1)
            n.conceptIds.mapNotNull(conceptById::get).forEach { out += LibRow.ConceptRow(n.folder.id, it, depth + 1) }
        }
        tree.forEach { walk(it, 0) }
        if (unfiled.isNotEmpty()) {
            out += LibRow.UnfiledRow(unfiled.map { it.slug }.distinct().size, unfiledOpen)
            if (unfiledOpen) out += entryRows(null, unfiled, 1)
        }
        out
    }

    ContentWidth(modifier = Modifier.windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal))) {
        Column(Modifier.fillMaxSize()) {
            ScreenTitle("Library") {
                TextButton(onClick = { dialog = LibDialog.NewFolder(null) }) {
                    Icon(Icons.Outlined.CreateNewFolder, null, modifier = Modifier.size(18.dp)); Spacer(Modifier.width(6.dp)); Text("Folder")
                }
            }
            toast?.let { Text(it, color = c.accent, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(horizontal = 20.dp)) }
            if (rows.isEmpty()) {
                EmptyState(Icons.Outlined.Bookmarks, "No bookmarks yet",
                    "Tap the bookmark icon while reading an entry. Organise bookmarks and concepts into nested folders here; an item can live in several folders.")
                return@Column
            }
            LazyColumn(Modifier.fillMaxSize()) {
                items(rows, key = { it.key }) { row ->
                    when (row) {
                        is LibRow.FolderRow -> FolderRowView(row,
                            onToggle = { expanded = if (row.expanded) expanded - row.node.folder.id else expanded + row.node.folder.id },
                            onAction = { action ->
                                val f = row.node.folder
                                when (action) {
                                    "sub" -> dialog = LibDialog.NewFolder(f.id)
                                    "rename" -> dialog = LibDialog.Rename(f)
                                    "move" -> dialog = LibDialog.Move(f)
                                    "up" -> scope.launch { container.library.reorderFolder(f.id, -1) }
                                    "down" -> scope.launch { container.library.reorderFolder(f.id, 1) }
                                    "offline" -> {
                                        val slugs = mutableSetOf<String>()
                                        fun collect(n: FolderNode) { slugs += n.bookmarks.map { it.slug }; n.children.forEach(::collect) }
                                        collect(row.node)
                                        Workers.makeOffline(context, f.id, slugs.toList())
                                        toast = "Downloading ${slugs.size} entr${if (slugs.size == 1) "y" else "ies"} for offline reading (5 s apart)…"
                                    }
                                    "delete" -> dialog = LibDialog.Delete(f, row.node.stats)
                                }
                            })
                        is LibRow.EntryRow -> ItemRow(
                            icon = Icons.AutoMirrored.Outlined.Article, title = row.title, depth = row.depth,
                            subtitle = listOfNotNull(
                                pct[row.slug]?.let { p -> if (p >= 0.98f) "Read" else "${(p * 100).toInt()}%" },
                                row.bookmark?.note?.takeIf { it.isNotBlank() },
                            ).joinToString(" · "),
                            revised = row.bookmark?.let(isRevised) ?: false,
                            onClick = { nav.entry(row.slug) },
                            menu = if (row.bookmark != null) listOf(
                                "Folders…" to { dialog = LibDialog.Folders(ItemType.BOOKMARK, row.bookmark.id, row.title) },
                                "Note…" to { dialog = LibDialog.Note(row.bookmark) },
                                "Remove bookmark" to { scope.launch { container.library.deleteBookmark(row.bookmark.id) } },
                            ) else emptyList(),
                        )
                        is LibRow.SectionRow -> ItemRow(
                            icon = Icons.Outlined.SubdirectoryArrowRight, title = row.bookmark.sectionTitle, depth = row.depth, serif = false,
                            subtitle = row.bookmark.note, revised = false,
                            onClick = { nav.entry(row.bookmark.slug, sectionId = row.bookmark.sectionId) },
                            menu = listOf(
                                "Folders…" to { dialog = LibDialog.Folders(ItemType.BOOKMARK, row.bookmark.id, row.bookmark.sectionTitle) },
                                "Note…" to { dialog = LibDialog.Note(row.bookmark) },
                                "Remove bookmark" to { scope.launch { container.library.deleteBookmark(row.bookmark.id) } },
                            ),
                        )
                        is LibRow.ConceptRow -> ItemRow(
                            icon = Icons.Outlined.Lightbulb, title = row.concept.name, depth = row.depth, subtitle = row.concept.summary, revised = false,
                            onClick = { nav.open(Route.Concept(row.concept.id)) },
                            menu = listOf(
                                "Folders…" to { dialog = LibDialog.Folders(ItemType.CONCEPT, row.concept.id, row.concept.name) },
                                "Remove from this folder" to { scope.launch { container.library.removeFromFolder(row.folderId, ItemType.CONCEPT, row.concept.id) } },
                            ),
                        )
                        is LibRow.UnfiledRow -> Row(
                            Modifier.fillMaxWidth().clickable { unfiledOpen = !unfiledOpen }.padding(start = 12.dp, end = 20.dp, top = 12.dp, bottom = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Icon(if (row.expanded) Icons.Outlined.ExpandMore else Icons.Outlined.ChevronRight, null, tint = c.ink3, modifier = Modifier.size(20.dp))
                            Spacer(Modifier.width(6.dp))
                            Icon(Icons.Outlined.Inbox, null, tint = c.ink2, modifier = Modifier.size(20.dp))
                            Spacer(Modifier.width(10.dp))
                            Text("Unfiled", style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.SemiBold, color = c.ink, modifier = Modifier.weight(1f))
                            Text("${row.count}", style = MaterialTheme.typography.labelMedium, color = c.ink3)
                        }
                    }
                }
                item { Spacer(Modifier.height(24.dp)) }
            }
        }
    }

    when (val d = dialog) {
        null -> {}
        is LibDialog.NewFolder -> NewFolderDialog(folders, initialParent = d.parent, onDismiss = { dialog = null }) { name, parent ->
            dialog = null
            scope.launch { container.library.createFolder(name, parent); if (parent != null) expanded = expanded + parent }
        }
        is LibDialog.Rename -> NewFolderDialog(folders, title = "Rename folder", initialName = d.folder.name, showParent = false, onDismiss = { dialog = null }) { name, _ ->
            dialog = null; scope.launch { container.library.renameFolder(d.folder.id, name) }
        }
        is LibDialog.Move -> MoveDialog(folders, d.folder, onDismiss = { dialog = null }) { parent ->
            dialog = null
            scope.launch { if (!container.library.moveFolder(d.folder.id, parent)) toast = "A folder can't be moved inside itself." }
        }
        is LibDialog.Delete -> AlertDialog(
            onDismissRequest = { dialog = null }, containerColor = c.sheet,
            title = { Text("Delete “${d.folder.name}”?") },
            text = { Text("Its subfolders are deleted too. Bookmarks and concepts are kept; items in no other folder move to Unfiled.") },
            confirmButton = { TextButton(onClick = { dialog = null; scope.launch { container.library.deleteFolder(d.folder.id) } }) { Text("Delete", color = MaterialTheme.colorScheme.error) } },
            dismissButton = { TextButton(onClick = { dialog = null }) { Text("Cancel") } },
        )
        is LibDialog.Folders -> PhilSheet(onDismiss = { dialog = null }, title = "Folders", subtitle = d.title, skipPartial = true) {
            FolderPickerList(container, d.type, d.id)
            Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp)) { Spacer(Modifier.weight(1f)); TextButton(onClick = { dialog = null }) { Text("Done") } }
        }
        is LibDialog.Note -> {
            var text by remember(d) { mutableStateOf(d.bookmark.note) }
            AlertDialog(
                onDismissRequest = { dialog = null }, containerColor = c.sheet,
                title = { Text("Why I saved this") },
                text = { OutlinedTextField(text, { text = it }, modifier = Modifier.fillMaxWidth().heightIn(min = 100.dp)) },
                confirmButton = { TextButton(onClick = { dialog = null; scope.launch { container.library.setBookmarkNote(d.bookmark.id, text.trim()) } }) { Text("Save") } },
                dismissButton = { TextButton(onClick = { dialog = null }) { Text("Cancel") } },
            )
        }
    }
}

@Composable
private fun FolderRowView(row: LibRow.FolderRow, onToggle: () -> Unit, onAction: (String) -> Unit) {
    val c = PhilTheme.colors
    var menu by remember { mutableStateOf(false) }
    val s = row.node.stats
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onToggle).padding(start = (12 + row.depth * 20).dp, end = 4.dp, top = 4.dp, bottom = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(if (row.expanded) Icons.Outlined.ExpandMore else Icons.Outlined.ChevronRight, if (row.expanded) "Collapse" else "Expand", tint = c.ink3, modifier = Modifier.size(20.dp))
        Spacer(Modifier.width(6.dp))
        Icon(if (row.expanded) Icons.Outlined.FolderOpen else Icons.Outlined.Folder, null, tint = c.accent, modifier = Modifier.size(20.dp))
        Spacer(Modifier.width(10.dp))
        Column(Modifier.weight(1f).padding(vertical = 6.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(row.node.folder.name, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.SemiBold, color = c.ink, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
                if (s.revised) { Spacer(Modifier.width(8.dp)); Dot(c.badge, 7.dp) }
            }
            Text(
                when {
                    s.items == 0 -> "Empty"
                    s.entries == 0 -> "${s.items} item${if (s.items > 1) "s" else ""}"
                    else -> "${s.read} of ${s.entries} read" + if (s.items > s.entries) " · ${s.items - s.entries} concept${if (s.items - s.entries > 1) "s" else ""}" else ""
                },
                style = MaterialTheme.typography.labelMedium, color = c.ink3,
            )
        }
        Box {
            IconButton(onClick = { menu = true }) { Icon(Icons.Outlined.MoreVert, "Folder actions", tint = c.ink3) }
            DropdownMenu(menu, { menu = false }, containerColor = c.sheet) {
                listOf("sub" to "New subfolder", "rename" to "Rename", "move" to "Move to…", "up" to "Move up", "down" to "Move down",
                    "offline" to "Make available offline", "delete" to "Delete").forEach { (k, label) ->
                    DropdownMenuItem(text = { Text(label, color = if (k == "delete") MaterialTheme.colorScheme.error else c.ink) }, onClick = { menu = false; onAction(k) })
                }
            }
        }
    }
}

@Composable
private fun ItemRow(
    icon: ImageVector, title: String, depth: Int, subtitle: String, revised: Boolean,
    onClick: () -> Unit, menu: List<Pair<String, () -> Unit>>, serif: Boolean = true,
) {
    val c = PhilTheme.colors
    var open by remember { mutableStateOf(false) }
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onClick).padding(start = (12 + depth * 20 + 26).dp, end = 4.dp, top = 2.dp, bottom = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, null, tint = c.ink3, modifier = Modifier.size(18.dp))
        Spacer(Modifier.width(10.dp))
        Column(Modifier.weight(1f).padding(vertical = 8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(title, fontFamily = if (serif) PhilTheme.serif else null, fontSize = if (serif) 16.sp else 14.sp, color = c.ink,
                    maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
                if (revised) { Spacer(Modifier.width(8.dp)); Dot(c.badge, 7.dp); Spacer(Modifier.width(4.dp)); Text("revised", style = MaterialTheme.typography.labelSmall, color = c.badge) }
            }
            if (subtitle.isNotBlank()) Text(subtitle, style = MaterialTheme.typography.labelMedium, color = c.ink3, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        if (menu.isNotEmpty()) Box {
            IconButton(onClick = { open = true }) { Icon(Icons.Outlined.MoreVert, "Actions", tint = c.ink3, modifier = Modifier.size(20.dp)) }
            DropdownMenu(open, { open = false }, containerColor = c.sheet) {
                menu.forEach { (label, action) -> DropdownMenuItem(text = { Text(label) }, onClick = { open = false; action() }) }
            }
        }
    }
}

@Composable
private fun MoveDialog(folders: List<FolderEntity>, folder: FolderEntity, onDismiss: () -> Unit, onMove: (Long?) -> Unit) {
    val c = PhilTheme.colors
    val blocked = remember(folders) { FolderTree.descendants(folders, folder.id) }
    val rows = remember(folders) { flattenFolders(folders).filter { it.first.id !in blocked } }
    var parent by remember { mutableStateOf(folder.parentId) }
    AlertDialog(
        onDismissRequest = onDismiss, containerColor = c.sheet,
        title = { Text("Move “${folder.name}”") },
        text = {
            LazyColumn(Modifier.heightIn(max = 320.dp)) {
                item { Row(Modifier.fillMaxWidth().clickable { parent = null }, verticalAlignment = Alignment.CenterVertically) { RadioButton(parent == null, { parent = null }); Text("Top level") } }
                items(rows, key = { it.first.id }) { (f, depth) ->
                    Row(Modifier.fillMaxWidth().clickable { parent = f.id }.padding(start = (depth * 16).dp), verticalAlignment = Alignment.CenterVertically) {
                        RadioButton(parent == f.id, { parent = f.id }); Text(f.name, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = { onMove(parent) }) { Text("Move") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}
