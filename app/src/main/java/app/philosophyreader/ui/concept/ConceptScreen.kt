package app.philosophyreader.ui.concept

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material.icons.outlined.Lightbulb
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.philosophyreader.AppContainer
import app.philosophyreader.data.db.ConceptItemEntity
import app.philosophyreader.data.db.ConceptItemType
import app.philosophyreader.data.db.ItemType
import app.philosophyreader.ui.Nav
import app.philosophyreader.ui.components.ContentWidth
import app.philosophyreader.ui.components.EmptyState
import app.philosophyreader.ui.components.FolderPickerList
import app.philosophyreader.ui.components.PhilSheet
import app.philosophyreader.ui.components.SectionLabel
import app.philosophyreader.ui.components.relativeTime
import app.philosophyreader.ui.theme.PhilTheme
import kotlinx.coroutines.launch

@Composable
fun ConceptScreen(container: AppContainer, nav: Nav, id: Long) {
    val c = PhilTheme.colors
    val scope = rememberCoroutineScope()
    val concept by container.db.concepts().observeConcept(id).collectAsStateWithLifecycle(null)
    val items by container.db.concepts().observeItems(id).collectAsStateWithLifecycle(emptyList())
    var name by remember { mutableStateOf<String?>(null) }
    var summary by remember { mutableStateOf<String?>(null) }
    var folders by remember { mutableStateOf(false) }
    var confirmDelete by remember { mutableStateOf(false) }
    LaunchedEffect(concept?.id) { concept?.let { if (name == null) { name = it.name; summary = it.summary } } }
    val con = concept

    fun save() {
        val n = name ?: return
        if (n.isBlank()) return
        scope.launch { container.library.updateConcept(id, n, summary.orEmpty()) }
    }

    ContentWidth(modifier = Modifier.windowInsetsPadding(WindowInsets.safeDrawing)) {
        Column(Modifier.fillMaxSize()) {
            Row(Modifier.fillMaxWidth().padding(4.dp), verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = { save(); nav.back() }) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back", tint = c.ink) }
                Spacer(Modifier.weight(1f))
                IconButton(onClick = { folders = true }) { Icon(Icons.Outlined.Folder, "Folders", tint = c.ink2) }
                IconButton(onClick = { confirmDelete = true }) { Icon(Icons.Outlined.Delete, "Delete concept", tint = c.ink2) }
            }
            if (con == null || name == null) return@Column
            LazyColumn(Modifier.fillMaxSize()) {
                item {
                    Column(Modifier.padding(horizontal = 20.dp)) {
                        OutlinedTextField(name!!, { name = it }, singleLine = true, label = { Text("Concept") },
                            textStyle = MaterialTheme.typography.titleLarge.copy(fontFamily = PhilTheme.serif), modifier = Modifier.fillMaxWidth())
                        Spacer(Modifier.height(8.dp))
                        OutlinedTextField(summary!!, { summary = it }, label = { Text("Summary in your own words") },
                            modifier = Modifier.fillMaxWidth().heightIn(min = 90.dp))
                        Row { Spacer(Modifier.weight(1f)); TextButton(onClick = ::save) { Text("Save") } }
                    }
                }
                if (items.isEmpty()) item {
                    EmptyState(Icons.Outlined.Lightbulb, "Nothing pinned yet", "While reading, select a passage or look up a term, then choose “Save as concept”.")
                }
                listOf(ConceptItemType.PASSAGE to "Passages", ConceptItemType.DEFINITION to "Definitions", ConceptItemType.EXPLANATION to "Explanations").forEach { (type, label) ->
                    val xs = items.filter { it.type == type }
                    if (xs.isNotEmpty()) {
                        item(key = "h-$type") { SectionLabel(label) }
                        items(xs, key = { it.id }) { i -> ConceptItemRow(i, onOpen = {
                            val slug = i.slug ?: return@ConceptItemRow
                            when {
                                i.annotationId != null -> nav.entry(slug, annotationId = i.annotationId)
                                !i.sectionId.isNullOrBlank() -> nav.entry(slug, sectionId = i.sectionId)
                                else -> nav.entry(slug)
                            }
                        }, onDelete = { scope.launch { container.library.deleteConceptItem(i.id) } }) }
                    }
                }
                item { Spacer(Modifier.height(32.dp)) }
            }
        }
    }
    if (folders) PhilSheet(onDismiss = { folders = false }, title = "Folders", subtitle = con?.name, skipPartial = true) {
        FolderPickerList(container, ItemType.CONCEPT, id)
        Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp)) { Spacer(Modifier.weight(1f)); TextButton(onClick = { folders = false }) { Text("Done") } }
    }
    if (confirmDelete) AlertDialog(
        onDismissRequest = { confirmDelete = false }, containerColor = c.sheet,
        title = { Text("Delete “${con?.name}”?") },
        text = { Text("Its pinned items are removed. Highlights in entries stay.") },
        confirmButton = { TextButton(onClick = { confirmDelete = false; scope.launch { container.library.deleteConcept(id); nav.back() } }) { Text("Delete", color = MaterialTheme.colorScheme.error) } },
        dismissButton = { TextButton(onClick = { confirmDelete = false }) { Text("Cancel") } },
    )
}

@Composable
private fun ConceptItemRow(i: ConceptItemEntity, onOpen: () -> Unit, onDelete: () -> Unit) {
    val c = PhilTheme.colors
    Row(Modifier.fillMaxWidth().clickable(enabled = i.slug != null, onClick = onOpen).padding(start = 20.dp, end = 4.dp, top = 10.dp, bottom = 10.dp)) {
        Column(Modifier.weight(1f)) {
            Text(i.text, fontFamily = if (i.type == ConceptItemType.PASSAGE) PhilTheme.serif else null,
                fontStyle = if (i.type == ConceptItemType.PASSAGE) FontStyle.Normal else FontStyle.Normal,
                fontSize = 15.sp, lineHeight = 22.sp, color = c.ink)
            val src = listOfNotNull(i.entryTitle, i.sectionTitle?.takeIf { it.isNotBlank() }, i.source.takeIf { it.isNotBlank() }, relativeTime(i.createdAt))
            Text(src.joinToString(" · "), style = MaterialTheme.typography.labelSmall, color = c.ink3, fontWeight = FontWeight.Normal, modifier = Modifier.padding(top = 4.dp))
        }
        IconButton(onClick = onDelete) { Icon(Icons.Outlined.Delete, "Remove", tint = c.ink3, modifier = Modifier.size(18.dp)) }
        Spacer(Modifier.width(4.dp))
    }
}
