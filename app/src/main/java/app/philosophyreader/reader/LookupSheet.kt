package app.philosophyreader.reader

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.Lightbulb
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.PrimaryTabRow
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRowDefaults
import androidx.compose.material3.TabRowDefaults.tabIndicatorOffset
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.philosophyreader.AppContainer
import app.philosophyreader.data.EntryPreview
import app.philosophyreader.data.db.ConceptItemType
import app.philosophyreader.data.lookup.DictResult
import app.philosophyreader.data.lookup.ExplainEvent
import app.philosophyreader.data.lookup.ExplainRequest
import app.philosophyreader.data.lookup.LookupRepository
import app.philosophyreader.data.lookup.MissingApiKeyException
import app.philosophyreader.data.sep.SearchResult
import app.philosophyreader.ui.Nav
import app.philosophyreader.ui.Route
import app.philosophyreader.ui.components.ErrorBox
import app.philosophyreader.ui.components.Loading
import app.philosophyreader.ui.components.PhilSheet
import app.philosophyreader.ui.components.openUrl
import app.philosophyreader.ui.theme.PhilTheme

private data class SepTab(val exact: EntryPreview?, val results: List<SearchResult>)

@Composable
fun LookupSheet(sel: SelectionInfo, vm: ReaderViewModel, ui: ReaderUi, container: AppContainer, nav: Nav, close: () -> Unit) {
    val term = sel.text.take(120)
    var tab by remember { mutableIntStateOf(0) }
    var explainStarted by remember { mutableStateOf(false) }
    val c = PhilTheme.colors
    val saveConcept = { type: String, text: String, source: String ->
        vm.openSheet(Sheet.ConceptPick(ConceptPayload(term, type, text, source, selection = if (type == ConceptItemType.PASSAGE) sel else null)))
    }
    PhilSheet(onDismiss = { vm.clearSelection(); close() }, title = term, subtitle = sel.sectionTitle.takeIf { it.isNotBlank() }?.let { "Selected in $it" }, skipPartial = true) {
        PrimaryTabRow(
            selectedTabIndex = tab, containerColor = c.sheet, contentColor = c.ink,
            indicator = { TabRowDefaults.PrimaryIndicator(Modifier.tabIndicatorOffset(tab), color = c.accent, width = 48.dp) },
            divider = { Spacer(Modifier.fillMaxWidth().height(1.dp).background(c.rule)) },
        ) {
            listOf("SEP", "Dictionary", "Explain").forEachIndexed { i, label ->
                Tab(selected = tab == i, onClick = { tab = i; if (i == 2) explainStarted = true },
                    text = {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(label, color = if (tab == i) c.accent else c.ink2)
                            if (i == 2) { Spacer(Modifier.width(4.dp)); Icon(Icons.Outlined.AutoAwesome, null, tint = if (tab == i) c.accent else c.ink3, modifier = Modifier.size(14.dp)) }
                        }
                    })
            }
        }
        Column(Modifier.heightIn(min = 240.dp, max = 520.dp).verticalScroll(rememberScrollState()).padding(top = 8.dp)) {
            when (tab) {
                0 -> SepTabContent(term, container, onOpen = { slug, title -> vm.loadPreview(slug, "", title) })
                1 -> DictTabContent(term, container, onSave = { text -> saveConcept(ConceptItemType.DEFINITION, text, "Wiktionary") })
                2 -> if (explainStarted) ExplainTabContent(
                    ExplainRequest(term, sel.paragraph.ifBlank { sel.text }, sel.sectionTitle, ui.title, ui.slug, sel.block),
                    container,
                    onOpen = { slug, title -> vm.loadPreview(slug, "", title) },
                    onSearch = { q -> nav.open(Route.Search) ; vm.message("Search for “$q”") },
                    onSettings = { close(); nav.open(Route.Settings) },
                    onSave = { text -> saveConcept(ConceptItemType.EXPLANATION, text, "Claude") },
                )
            }
            Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp), horizontalArrangement = Arrangement.End) {
                TextButton(onClick = { saveConcept(ConceptItemType.PASSAGE, sel.text, "") }) {
                    Icon(Icons.Outlined.Lightbulb, null, modifier = Modifier.size(18.dp)); Spacer(Modifier.width(6.dp)); Text("Save passage as concept")
                }
            }
        }
    }
}

@Composable
private fun SepTabContent(term: String, container: AppContainer, onOpen: (String, String) -> Unit) {
    var state by remember { mutableStateOf<Result<SepTab>?>(null) }
    var attempt by remember { mutableIntStateOf(0) }
    val c = PhilTheme.colors
    LaunchedEffect(term, attempt) {
        state = null
        state = runCatching {
            runCatching { container.entries.refreshContents() }
            val exactSlug = container.db.index().exactTitle(term.trim()).firstOrNull()?.slug
            val exact = exactSlug?.let { runCatching { container.entries.preview(it) }.getOrNull() }
            val results = container.entries.searchNoHistory(term).filter { it.slug != exactSlug }
            SepTab(exact, results)
        }
    }
    val r = state ?: run { Loading(); return }
    r.fold(
        onSuccess = { t ->
            t.exact?.let { e ->
                Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp).clip(RoundedCornerShape(14.dp)).background(c.accentSoft)
                    .clickable { onOpen(e.slug, e.title) }.padding(14.dp)) {
                    Text("SEP ENTRY", style = MaterialTheme.typography.labelSmall, color = c.accent, fontWeight = FontWeight.SemiBold)
                    Text(e.title, fontFamily = PhilTheme.serif, fontSize = 18.sp, fontWeight = FontWeight.SemiBold, color = c.ink)
                    Text(e.text, style = MaterialTheme.typography.bodyMedium, color = c.ink2, maxLines = 4, overflow = TextOverflow.Ellipsis)
                }
            }
            if (t.results.isEmpty() && t.exact == null) Text("No SEP entries mention “$term”.", color = c.ink3, modifier = Modifier.padding(20.dp))
            t.results.take(10).forEach { s ->
                Column(Modifier.fillMaxWidth().clickable { onOpen(s.slug, s.title) }.padding(horizontal = 20.dp, vertical = 10.dp)) {
                    Text(app.philosophyreader.ui.components.highlighted(s.title, s.titleHits, c.ink), fontFamily = PhilTheme.serif, fontSize = 17.sp, color = c.ink)
                    if (s.snippet.isNotBlank()) Text(app.philosophyreader.ui.components.highlighted(s.snippet, s.snippetHits, c.ink), style = MaterialTheme.typography.bodySmall, color = c.ink2, maxLines = 3, overflow = TextOverflow.Ellipsis)
                    if (s.authors.isNotBlank()) Text(s.authors, style = MaterialTheme.typography.labelSmall, color = c.ink3)
                }
            }
        },
        onFailure = { ErrorBox("Couldn't search the SEP. Check your connection.", onRetry = { attempt++ }) },
    )
}

@Composable
private fun DictTabContent(term: String, container: AppContainer, onSave: (String) -> Unit) {
    var state by remember { mutableStateOf<Result<DictResult>?>(null) }
    var attempt by remember { mutableIntStateOf(0) }
    val c = PhilTheme.colors
    val context = LocalContext.current
    LaunchedEffect(term, attempt) { state = null; state = runCatching { container.lookup.define(term) } }
    val r = state ?: run { Loading(); return }
    r.fold(
        onSuccess = { d ->
            if (d.senses.isEmpty()) Text("No dictionary entry for “$term”. Try the SEP or Explain tabs.", color = c.ink3, modifier = Modifier.padding(20.dp))
            d.senses.groupBy { it.partOfSpeech }.forEach { (pos, senses) ->
                Text(pos, style = MaterialTheme.typography.labelLarge, color = c.accent, modifier = Modifier.padding(start = 20.dp, top = 10.dp))
                senses.forEachIndexed { i, s ->
                    Row(Modifier.fillMaxWidth().clickable { onSave("$term ($pos): ${s.definition}") }.padding(horizontal = 20.dp, vertical = 6.dp)) {
                        Text("${i + 1}.", color = c.ink3, modifier = Modifier.width(22.dp))
                        Column(Modifier.weight(1f)) {
                            Text(s.definition, color = c.ink, style = MaterialTheme.typography.bodyMedium)
                            s.examples.forEach { ex -> Text(ex, color = c.ink3, fontStyle = FontStyle.Italic, style = MaterialTheme.typography.bodySmall) }
                        }
                    }
                }
            }
            if (d.senses.isNotEmpty()) {
                Text("Tap a definition to save it to a concept.", style = MaterialTheme.typography.labelSmall, color = c.ink3, modifier = Modifier.padding(start = 20.dp, top = 8.dp))
                Text("From Wiktionary, available under CC BY-SA 4.0", style = MaterialTheme.typography.labelSmall, color = c.accent,
                    modifier = Modifier.padding(horizontal = 20.dp, vertical = 6.dp).clickable { openUrl(context, "https://en.wiktionary.org/wiki/" + term.replace(' ', '_')) })
            }
        },
        onFailure = { ErrorBox("Couldn't reach Wiktionary.", onRetry = { attempt++ }) },
    )
}

@Composable
private fun ExplainTabContent(
    req: ExplainRequest, container: AppContainer,
    onOpen: (String, String) -> Unit, onSearch: (String) -> Unit, onSettings: () -> Unit, onSave: (String) -> Unit,
) {
    var text by remember { mutableStateOf("") }
    var done by remember { mutableStateOf(false) }
    var cached by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var noKey by remember { mutableStateOf(false) }
    var attempt by remember { mutableIntStateOf(0) }
    val c = PhilTheme.colors
    LaunchedEffect(req, attempt) {
        text = ""; done = false; error = null; noKey = false
        try {
            container.lookup.explain(req).collect { ev ->
                when (ev) {
                    is ExplainEvent.Text -> text += ev.delta
                    is ExplainEvent.Done -> { text = ev.full; done = true; cached = ev.cached }
                    is ExplainEvent.Refused -> { error = ev.message; done = true }
                }
            }
        } catch (e: MissingApiKeyException) {
            noKey = true
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: Exception) {
            error = app.philosophyreader.data.lookup.explainErrorMessage(e)
        }
    }
    if (noKey) {
        Column(Modifier.padding(20.dp)) {
            Text("Add your Anthropic API key in Settings to get explanations of terms in context.", color = c.ink2)
            TextButton(onClick = onSettings) { Text("Open Settings") }
        }
        return
    }
    error?.let { ErrorBox(it, onRetry = { attempt++ }); return }
    if (text.isEmpty()) {
        Row(Modifier.padding(20.dp), verticalAlignment = Alignment.CenterVertically) {
            Loading(Modifier.width(40.dp))
            Text("Reading the passage…", color = c.ink3)
        }
        return
    }
    val (passage, general, next) = LookupRepository.parseExplanation(text)
    Column(Modifier.padding(horizontal = 20.dp)) {
        if (passage.isNotBlank()) {
            Text("In this passage", style = MaterialTheme.typography.labelLarge, color = c.accent)
            Text(passage, fontFamily = PhilTheme.serif, fontSize = 16.sp, lineHeight = 25.sp, color = c.ink, modifier = Modifier.padding(top = 2.dp, bottom = 10.dp))
        }
        if (general.isNotBlank()) {
            Text("In general", style = MaterialTheme.typography.labelLarge, color = c.accent)
            Text(general, style = MaterialTheme.typography.bodyMedium, color = c.ink2, modifier = Modifier.padding(top = 2.dp, bottom = 10.dp))
        }
        if (next.isNotEmpty() && done) {
            Text("Read next", style = MaterialTheme.typography.labelLarge, color = c.accent)
            next.forEach { n ->
                Text(n.title, color = c.accent, style = MaterialTheme.typography.bodyLarge,
                    modifier = Modifier.fillMaxWidth().clickable { if (n.slug != null) onOpen(n.slug, n.title) else onSearch(n.title) }.padding(vertical = 6.dp))
            }
        }
        if (done) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(if (cached) "Saved explanation · Claude" else "Claude · may contain mistakes", style = MaterialTheme.typography.labelSmall, color = c.ink3, modifier = Modifier.weight(1f))
                TextButton(onClick = { onSave(listOf(passage, general).filter { it.isNotBlank() }.joinToString("\n\n")) }) { Text("Save to concept") }
            }
        }
    }
}
