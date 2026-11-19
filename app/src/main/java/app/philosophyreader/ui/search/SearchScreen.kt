package app.philosophyreader.ui.search

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.philosophyreader.AppContainer
import app.philosophyreader.data.db.ContentsEntity
import app.philosophyreader.data.Chronology
import app.philosophyreader.data.sep.NewsItem
import app.philosophyreader.data.sep.RssKind
import app.philosophyreader.data.sep.SearchResult
import app.philosophyreader.ui.components.Badge
import app.philosophyreader.ui.components.highlighted
import app.philosophyreader.ui.components.queryHits
import java.time.YearMonth
import java.time.format.DateTimeFormatter
import app.philosophyreader.ui.Nav
import app.philosophyreader.ui.components.Chip
import app.philosophyreader.ui.components.ContentWidth
import app.philosophyreader.ui.components.ErrorBox
import app.philosophyreader.ui.components.Loading
import app.philosophyreader.ui.components.ScreenTitle
import app.philosophyreader.ui.components.SectionLabel
import app.philosophyreader.ui.theme.PhilTheme
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun SearchScreen(container: AppContainer, nav: Nav) {
    val c = PhilTheme.colors
    val scope = rememberCoroutineScope()
    val focus = LocalFocusManager.current
    val keyboard = androidx.compose.ui.platform.LocalSoftwareKeyboardController.current
    var query by rememberSaveable { mutableStateOf("") }
    var mode by rememberSaveable { mutableStateOf(0) } // 0 search, 1 browse A–Z, 2 chronological
    var submitted by rememberSaveable { mutableStateOf("") }
    var results by remember { mutableStateOf<Result<List<SearchResult>>?>(null) }
    var searching by remember { mutableStateOf(false) }
    var titleMatches by remember { mutableStateOf<List<ContentsEntity>>(emptyList()) }
    val recent by container.db.index().recentSearches().collectAsStateWithLifecycle(emptyList())
    val contents by container.db.index().observeContents().collectAsStateWithLifecycle(emptyList())
    var contentsError by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) { runCatching { container.entries.refreshContents() }.onFailure { contentsError = true } }
    LaunchedEffect(query) {
        delay(150)
        titleMatches = if (query.length >= 2) container.db.index().titleLike(query.trim(), 6) else emptyList()
    }
    fun runSearch(q: String) {
        if (q.isBlank()) return
        submitted = q; mode = 0; focus.clearFocus(); keyboard?.hide()
        searching = true
        scope.launch { results = runCatching { container.entries.search(q) }; searching = false }
    }
    LaunchedEffect(Unit) { if (submitted.isNotBlank() && results == null) runSearch(submitted) }

    ContentWidth(modifier = Modifier.windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal))) {
        Column(Modifier.fillMaxSize()) {
            ScreenTitle("Search")
            OutlinedTextField(
                query, { query = it },
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
                placeholder = { Text("Search the encyclopedia") },
                leadingIcon = { Icon(Icons.Outlined.Search, null, tint = c.ink3) },
                trailingIcon = { if (query.isNotEmpty()) IconButton(onClick = { query = "" }) { Icon(Icons.Outlined.Close, "Clear", tint = c.ink3) } },
                singleLine = true, shape = RoundedCornerShape(14.dp),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                keyboardActions = KeyboardActions(onSearch = { runSearch(query) }),
                colors = OutlinedTextFieldDefaults.colors(focusedBorderColor = c.accent, unfocusedBorderColor = c.rule, focusedContainerColor = c.surface, unfocusedContainerColor = c.surface),
            )
            Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 10.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Chip("Search", mode == 0, { mode = 0 })
                Chip("A–Z", mode == 1, { mode = 1 })
                Chip("Chronological", mode == 2, { mode = 2 })
            }
            if (mode == 2) {
                Chronological(container, query) { nav.entry(it) }
                return@Column
            }
            if (mode == 1) {
                Browse(contents.filter { query.isBlank() || it.title.contains(query.trim(), ignoreCase = true) }, query, contentsError, onRetry = {
                    contentsError = false
                    scope.launch { runCatching { container.entries.refreshContents(force = true) }.onFailure { contentsError = true } }
                }) { nav.entry(it) }
                return@Column
            }
            LazyColumn(Modifier.fillMaxSize()) {
                if (titleMatches.isNotEmpty() && query != submitted) {
                    item { SectionLabel("Entries") }
                    items(titleMatches, key = { "t-" + it.slug + it.title }) { t ->
                        Text(highlighted(t.title + if (t.alias) " →" else "", queryHits(t.title, query), c.ink), fontFamily = PhilTheme.serif, fontSize = 17.sp, color = c.ink,
                            modifier = Modifier.fillMaxWidth().clickable { nav.entry(t.slug) }.padding(horizontal = 20.dp, vertical = 10.dp))
                    }
                    item {
                        Text("Search all text for “${query.trim()}”", color = c.accent, style = MaterialTheme.typography.bodyLarge,
                            modifier = Modifier.fillMaxWidth().clickable { runSearch(query) }.padding(horizontal = 20.dp, vertical = 12.dp))
                    }
                }
                when {
                    searching -> item { Loading() }
                    submitted.isBlank() || results == null -> {
                        if (recent.isNotEmpty() && titleMatches.isEmpty()) {
                            item { SectionLabel("Recent searches") }
                            items(recent, key = { "h-" + it.query }) { r ->
                                Row(Modifier.fillMaxWidth().clickable { query = r.query; runSearch(r.query) }.padding(start = 20.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                                    Icon(Icons.Outlined.History, null, tint = c.ink3, modifier = Modifier.size(18.dp))
                                    Spacer(Modifier.width(12.dp))
                                    Text(r.query, color = c.ink, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
                                    IconButton(onClick = { scope.launch { container.db.index().deleteSearch(r.query) } }) { Icon(Icons.Outlined.Close, "Remove", tint = c.ink3, modifier = Modifier.size(18.dp)) }
                                }
                            }
                        }
                    }
                    else -> results!!.fold(
                        onSuccess = { list ->
                            item { SectionLabel(if (list.isEmpty()) "No results for “$submitted”" else "Results for “$submitted”") }
                            items(list, key = { "s-" + it.slug }) { r ->
                                Column(Modifier.fillMaxWidth().clickable { nav.entry(r.slug) }.padding(horizontal = 20.dp, vertical = 12.dp)) {
                                    // As on plato.stanford.edu: regular title and snippet, query terms in bold.
                                    Text(highlighted(r.title, r.titleHits, c.ink), fontFamily = PhilTheme.serif, fontSize = 18.sp, color = c.ink)
                                    if (r.authors.isNotBlank()) Text(r.authors, style = MaterialTheme.typography.bodySmall, color = c.ink3)
                                    if (r.snippet.isNotBlank()) Text(highlighted(r.snippet, r.snippetHits, c.ink), fontFamily = PhilTheme.serif, fontSize = 15.sp, lineHeight = 21.sp, color = c.ink2, maxLines = 4, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 3.dp))
                                }
                            }
                        },
                        onFailure = { item { ErrorBox("Search needs a connection to the SEP.", onRetry = { runSearch(submitted) }) } },
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun Browse(items: List<ContentsEntity>, query: String, error: Boolean, onRetry: () -> Unit, onOpen: (String) -> Unit) {
    val c = PhilTheme.colors
    val scope = rememberCoroutineScope()
    val state = rememberLazyListState()
    val groups = remember(items) { items.groupBy { it.title.firstOrNull()?.uppercaseChar()?.takeIf { ch -> ch.isLetter() } ?: '#' }.toSortedMap() }
    val letterIndex = remember(groups) {
        var i = 0
        groups.map { (k, v) -> val idx = i; i += v.size + 1; k to idx }
    }
    if (items.isEmpty()) {
        if (error) ErrorBox("The entry list needs a connection the first time.", onRetry) else Loading()
        return
    }
    Column {
        LazyRow(Modifier.fillMaxWidth().padding(bottom = 4.dp), contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 12.dp)) {
            items(letterIndex, key = { it.first }) { (letter, idx) ->
                Text(letter.toString(), color = c.accent, style = MaterialTheme.typography.labelLarge,
                    modifier = Modifier.clip(RoundedCornerShape(8.dp)).clickable { scope.launch { state.scrollToItem(idx) } }.padding(horizontal = 10.dp, vertical = 8.dp))
            }
        }
        LazyColumn(state = state, modifier = Modifier.fillMaxSize()) {
            groups.forEach { (letter, list) ->
                stickyHeader(key = "h-$letter") {
                    Text(letter.toString(), style = MaterialTheme.typography.labelLarge, color = c.ink3,
                        modifier = Modifier.fillMaxWidth().background(c.bg).padding(horizontal = 20.dp, vertical = 6.dp))
                }
                items(list, key = { "b-" + it.slug + it.title }) { e ->
                    Text(highlighted(e.title, queryHits(e.title, query), c.ink), fontFamily = PhilTheme.serif, fontSize = 17.sp, color = c.ink, maxLines = 2, overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.fillMaxWidth().clickable { onOpen(e.slug) }.padding(horizontal = 20.dp, vertical = 10.dp))
                }
            }
        }
    }
}

private val monthFmt = DateTimeFormatter.ofPattern("MMMM yyyy")
private val dayFmt = DateTimeFormatter.ofPattern("MMM d")
private val longFmt = DateTimeFormatter.ofPattern("MMMM d, yyyy")

/**
 * New and revised entries in reverse chronological order, from SEP's What's New list (the last
 * three months), extended back one archived edition at a time on request.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun Chronological(container: AppContainer, query: String, onOpen: (String) -> Unit) {
    val c = PhilTheme.colors
    val scope = rememberCoroutineScope()
    var data by remember { mutableStateOf<Chronology?>(null) }
    var error by remember { mutableStateOf(false) }
    var loadingMore by remember { mutableStateOf(false) }
    var moreError by remember { mutableStateOf(false) }
    var kind by rememberSaveable { mutableStateOf(0) } // 0 all, 1 new, 2 revised
    fun load(force: Boolean) {
        error = false
        scope.launch { runCatching { container.entries.chronology(force) }.onSuccess { data = it }.onFailure { error = true } }
    }
    LaunchedEffect(Unit) { load(false) }
    val d = data
    if (d == null) {
        if (error) ErrorBox("The chronological list needs a connection to the SEP.", onRetry = { load(true) }) else Loading()
        return
    }
    val q = query.trim()
    val shown = remember(d, kind, q) {
        d.items.filter {
            (kind == 0 || (kind == 1) == (it.kind == RssKind.NEW)) &&
                (q.isEmpty() || it.title.contains(q, true) || it.authors.contains(q, true))
        }
    }
    val months = remember(shown) { shown.groupBy { YearMonth.from(it.date) } }
    Column {
        Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(start = 16.dp, end = 16.dp, bottom = 6.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            Chip("All", kind == 0, { kind = 0 })
            Chip("New", kind == 1, { kind = 1 })
            Chip("Revised", kind == 2, { kind = 2 })
        }
        LazyColumn(Modifier.fillMaxSize()) {
            if (shown.isEmpty()) item {
                Text(if (q.isEmpty()) "Nothing listed." else "No new or revised entries match “$q” in this period.",
                    color = c.ink3, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(20.dp))
            }
            months.forEach { (month, list) ->
                stickyHeader(key = "m-$month") {
                    Text(month.format(monthFmt), style = MaterialTheme.typography.labelLarge, color = c.ink3,
                        modifier = Modifier.fillMaxWidth().background(c.bg).padding(horizontal = 20.dp, vertical = 6.dp))
                }
                items(list, key = { "n-${it.slug}-${it.kind}-${it.date}" }) { item -> NewsRow(item, q) { onOpen(item.slug) } }
            }
            item {
                Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 16.dp)) {
                    d.items.minOfOrNull { it.date }?.let {
                        Text("Updates since ${it.format(longFmt)}", style = MaterialTheme.typography.bodySmall, color = c.ink3)
                    }
                    when {
                        loadingMore -> Loading()
                        d.next != null -> TextButton(onClick = {
                            loadingMore = true; moreError = false
                            scope.launch {
                                runCatching { container.entries.loadEarlier() }.onSuccess { data = it }.onFailure { moreError = true }
                                loadingMore = false
                            }
                        }, modifier = Modifier.padding(top = 4.dp)) { Text(if (moreError) "Couldn't load. Try again" else "Show earlier updates") }
                        else -> Text("No earlier lists are available.", style = MaterialTheme.typography.bodySmall, color = c.ink3)
                    }
                    Spacer(Modifier.size(24.dp))
                }
            }
        }
    }
}

@Composable
private fun NewsRow(item: NewsItem, query: String, onClick: () -> Unit) {
    val c = PhilTheme.colors
    Column(Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 20.dp, vertical = 10.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Badge(if (item.kind == RssKind.NEW) "New" else "Revised")
            Spacer(Modifier.width(8.dp))
            Text(item.date.format(dayFmt), style = MaterialTheme.typography.labelSmall, color = c.ink3)
        }
        Text(highlighted(item.title, queryHits(item.title, query), c.ink), fontFamily = PhilTheme.serif, fontSize = 17.sp,
            fontWeight = FontWeight.SemiBold, color = c.ink, modifier = Modifier.padding(top = 3.dp))
        if (item.authors.isNotBlank()) Text(item.authors, style = MaterialTheme.typography.bodySmall, color = c.ink3)
        item.changes?.let { Text("Changes to: $it", style = MaterialTheme.typography.labelSmall, color = c.ink3, modifier = Modifier.padding(top = 2.dp)) }
    }
}
