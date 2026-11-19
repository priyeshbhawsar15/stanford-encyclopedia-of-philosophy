package app.philosophyreader.ui.home

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Casino
import androidx.compose.material.icons.outlined.MoreVert
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.philosophyreader.AppContainer
import app.philosophyreader.data.db.ContinueRow
import app.philosophyreader.data.parseSections
import app.philosophyreader.ui.Nav
import app.philosophyreader.ui.Route
import app.philosophyreader.ui.components.Badge
import app.philosophyreader.ui.components.ContentWidth
import app.philosophyreader.ui.components.MiniRail
import app.philosophyreader.ui.components.ScreenTitle
import app.philosophyreader.ui.components.SectionLabel
import app.philosophyreader.ui.components.readingMinutes
import app.philosophyreader.ui.components.relativeTime
import app.philosophyreader.ui.theme.PhilTheme
import kotlinx.coroutines.launch

@Composable
fun HomeScreen(container: AppContainer, nav: Nav) {
    val c = PhilTheme.colors
    val scope = rememberCoroutineScope()
    val continueRows by container.db.reading().continueReading(8).collectAsStateWithLifecycle(emptyList())
    val progress by container.db.reading().observeAllProgress().collectAsStateWithLifecycle(emptyList())
    val rss by container.db.index().observeRss().collectAsStateWithLifecycle(emptyList())
    var refreshing by remember { mutableStateOf(false) }
    var randomBusy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    val snackbar = remember { SnackbarHostState() }
    fun remove(row: ContinueRow, alsoHistory: Boolean) {
        scope.launch {
            val undo = container.entries.forgetReading(row.slug, alsoHistory)
            snackbar.currentSnackbarData?.dismiss()
            val r = snackbar.showSnackbar(
                if (alsoHistory) "Removed “${row.title}” from Continue reading and History" else "Removed “${row.title}” from Continue reading",
                actionLabel = "Undo", duration = SnackbarDuration.Long,
            )
            if (r == SnackbarResult.ActionPerformed) container.entries.undoForget(undo)
        }
    }
    val readBySlug = remember(progress) { progress.groupBy { it.slug }.mapValues { e -> e.value.map { it.sectionId }.toSet() } }

    LaunchedEffect(Unit) {
        runCatching { container.entries.refreshRss() }
        runCatching { container.entries.refreshContents() }
    }

    Box(Modifier.fillMaxSize()) {
    ContentWidth(modifier = Modifier.windowInsetsPadding(WindowInsets.safeDrawing)) {
        LazyColumn(Modifier.fillMaxSize()) {
            item {
                ScreenTitle("Philosophy Reader") {
                    IconButton(onClick = { nav.open(Route.History) }) { Icon(Icons.Outlined.History, "History", tint = c.ink2) }
                    IconButton(onClick = { nav.open(Route.Settings) }) { Icon(Icons.Outlined.Settings, "Settings", tint = c.ink2) }
                }
            }
            item {
                Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    QuickAction(Icons.Outlined.Search, "Search", Modifier.weight(1f)) { nav.open(Route.Search) }
                    QuickAction(Icons.Outlined.Casino, if (randomBusy) "Finding…" else "Random", Modifier.weight(1f)) {
                        if (randomBusy) return@QuickAction
                        randomBusy = true
                        scope.launch {
                            runCatching { container.entries.randomSlug() }
                                .onSuccess { nav.entry(it) }.onFailure { error = "Couldn't reach the SEP." }
                            randomBusy = false
                        }
                    }
                }
                error?.let { Text(it, color = c.ink3, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(horizontal = 20.dp)) }
            }
            if (continueRows.isNotEmpty()) {
                item { SectionLabel("Continue reading") }
                items(continueRows, key = { "c-" + it.slug }) { row ->
                    ContinueCard(row, readBySlug[row.slug] ?: emptySet(), onRemove = { remove(row, it) }, modifier = Modifier.animateItem()) { nav.entry(row.slug) }
                }
            } else {
                item {
                    Column(Modifier.fillMaxWidth().padding(20.dp).clip(RoundedCornerShape(16.dp)).background(c.accentSoft).padding(18.dp)) {
                        Text("Start reading", fontFamily = PhilTheme.serif, fontSize = 20.sp, fontWeight = FontWeight.SemiBold, color = c.ink)
                        Spacer(Modifier.height(4.dp))
                        Text("Search the encyclopedia or open a new or revised entry below. Your place in every entry is remembered.",
                            style = MaterialTheme.typography.bodyMedium, color = c.ink2)
                    }
                }
            }
            item {
                SectionLabel("What's new") {
                    IconButton(onClick = {
                        refreshing = true
                        scope.launch { runCatching { container.entries.refreshRss(force = true) }.onFailure { error = "Couldn't refresh." }; refreshing = false }
                    }, enabled = !refreshing) { Icon(Icons.Outlined.Refresh, "Refresh", tint = c.ink3, modifier = Modifier.size(20.dp)) }
                }
            }
            if (rss.isEmpty()) item {
                Text(if (refreshing) "Loading…" else "New and revised entries appear here when you're online.", color = c.ink3,
                    style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(horizontal = 20.dp))
            }
            items(rss.take(15), key = { "r-" + it.slug }) { item ->
                Column(Modifier.fillMaxWidth().clickable { nav.entry(item.slug) }.padding(horizontal = 20.dp, vertical = 12.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Badge(if (item.kind == "NEW") "New" else if (item.kind == "REVISED") "Revised" else "Updated")
                        Spacer(Modifier.width(8.dp))
                        Text(relativeTime(item.pubDate), style = MaterialTheme.typography.labelSmall, color = c.ink3)
                    }
                    Text(item.title, fontFamily = PhilTheme.serif, fontSize = 18.sp, fontWeight = FontWeight.SemiBold, color = c.ink,
                        modifier = Modifier.padding(top = 4.dp))
                    if (item.authors.isNotBlank()) Text(item.authors, style = MaterialTheme.typography.bodySmall, color = c.ink3)
                    Text(item.summary, style = MaterialTheme.typography.bodyMedium, color = c.ink2, maxLines = 2, overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(top = 4.dp))
                    item.changes?.let { Text("Changes to: $it", style = MaterialTheme.typography.labelSmall, color = c.ink3, modifier = Modifier.padding(top = 2.dp)) }
                }
            }
            item {
                TextButton(onClick = { nav.open(Route.Search) }, modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)) { Text("Browse all entries A–Z") }
                Spacer(Modifier.height(24.dp))
            }
        }
    }
    app.philosophyreader.ui.components.PhilSnackbarHost(snackbar, Modifier.align(Alignment.BottomCenter).windowInsetsPadding(WindowInsets.safeDrawing).padding(12.dp))
    }
}

@Composable
private fun QuickAction(icon: androidx.compose.ui.graphics.vector.ImageVector, label: String, modifier: Modifier, onClick: () -> Unit) {
    val c = PhilTheme.colors
    Row(
        modifier.clip(RoundedCornerShape(14.dp)).border(1.dp, c.rule, RoundedCornerShape(14.dp)).clickable(onClick = onClick).padding(horizontal = 14.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, null, tint = c.accent, modifier = Modifier.size(20.dp))
        Spacer(Modifier.width(10.dp))
        Text(label, style = MaterialTheme.typography.labelLarge, color = c.ink, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
private fun ContinueCard(row: ContinueRow, read: Set<String>, onRemove: (alsoHistory: Boolean) -> Unit, modifier: Modifier = Modifier, onClick: () -> Unit) {
    val c = PhilTheme.colors
    var menu by remember { mutableStateOf(false) }
    val sections = remember(row.sectionsJson) { parseSections(row.sectionsJson) }
    val current = sections.firstOrNull { it.id == row.sectionId }?.title
    val minutesLeft = readingMinutes((row.wordCount * (1 - row.percent)).toInt())
    Column(
        modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp).clip(RoundedCornerShape(16.dp))
            .background(c.surface).border(1.dp, c.rule, RoundedCornerShape(16.dp)).clickable(onClick = onClick)
            .padding(start = 16.dp, top = 6.dp, end = 4.dp, bottom = 16.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(row.title, fontFamily = PhilTheme.serif, fontSize = 19.sp, fontWeight = FontWeight.SemiBold, color = c.ink,
                maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f).padding(top = 10.dp))
            if (row.revised) { Spacer(Modifier.width(8.dp)); Badge("Revised") }
            Box {
                IconButton(onClick = { menu = true }) { Icon(Icons.Outlined.MoreVert, "More options for ${row.title}", tint = c.ink3) }
                DropdownMenu(menu, onDismissRequest = { menu = false }, containerColor = c.surface) {
                    DropdownMenuItem(text = { Text("Remove from Continue reading", color = c.ink) }, onClick = { menu = false; onRemove(false) })
                    DropdownMenuItem(text = { Text("Remove from Continue reading and History", color = c.ink) }, onClick = { menu = false; onRemove(true) })
                }
            }
        }
        Column(Modifier.padding(end = 12.dp)) {
        Text(row.authors.replace("\n", ", "), style = MaterialTheme.typography.bodySmall, color = c.ink3, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Spacer(Modifier.height(12.dp))
        MiniRail(sections, read, row.percent)
        Spacer(Modifier.height(8.dp))
        Text(
            "${(row.percent * 100).toInt()}%" + (current?.let { " · $it" } ?: "") + " · $minutesLeft min left",
            style = MaterialTheme.typography.labelMedium, color = c.ink2, maxLines = 1, overflow = TextOverflow.Ellipsis,
        )
        }
    }
}
