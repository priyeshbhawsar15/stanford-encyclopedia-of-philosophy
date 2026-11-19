package app.philosophyreader.reader

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.OpenInNew
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.outlined.BookmarkBorder
import androidx.compose.material.icons.outlined.CenterFocusStrong
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.EditNote
import androidx.compose.material.icons.outlined.FormatQuote
import androidx.compose.material.icons.outlined.Headphones
import androidx.compose.material.icons.outlined.LinkOff
import androidx.compose.material.icons.outlined.Lightbulb
import androidx.compose.material.icons.outlined.Pause
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material.icons.outlined.SkipNext
import androidx.compose.material.icons.outlined.SkipPrevious
import androidx.compose.material.icons.outlined.Stop
import androidx.compose.material.icons.outlined.StickyNote2
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.fromHtml
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.philosophyreader.AppContainer
import app.philosophyreader.data.db.ConceptItemEntity
import app.philosophyreader.data.db.ConceptItemType
import app.philosophyreader.data.db.ItemType
import app.philosophyreader.data.sep.SepExtractor
import app.philosophyreader.data.settings.ReaderSettings
import app.philosophyreader.tts.TtsBus
import app.philosophyreader.tts.TtsService
import app.philosophyreader.ui.Nav
import app.philosophyreader.ui.components.Chip
import app.philosophyreader.ui.components.ConceptPickerList
import app.philosophyreader.ui.components.FolderPickerList
import app.philosophyreader.ui.components.Loading
import app.philosophyreader.ui.components.PhilSheet
import app.philosophyreader.ui.components.copyText
import app.philosophyreader.ui.components.openUrl
import app.philosophyreader.ui.components.readingMinutes
import app.philosophyreader.ui.components.shareText
import app.philosophyreader.ui.theme.PhilTheme
import app.philosophyreader.ui.theme.parseHex
import kotlinx.coroutines.launch
import org.jsoup.Jsoup
import kotlin.math.roundToInt

@Composable
fun ReaderSheets(vm: ReaderViewModel, ui: ReaderUi, container: AppContainer, nav: Nav, startTts: () -> Unit) {
    val close = { vm.openSheet(null) }
    when (val s = ui.sheet) {
        null -> {}
        Sheet.TextSettings -> TextSettingsSheet(container, close)
        Sheet.Sections -> SectionsSheet(vm, ui, close)
        Sheet.More -> MoreSheet(vm, ui, nav, startTts, close)
        is Sheet.Footnote -> FootnoteSheet(s, vm, close)
        is Sheet.Preview -> PreviewSheet(s, nav, close)
        is Sheet.AnnotationEdit -> AnnotationSheet(s.id, vm, ui, close)
        is Sheet.NoteEditor -> NoteEditorSheet(s, vm, close)
        Sheet.EntryNote -> EntryNoteSheet(vm, ui, close)
        Sheet.Detached -> DetachedSheet(vm, ui, close)
        is Sheet.Folders -> FoldersSheet(s, vm, container, close)
        is Sheet.Lookup -> LookupSheet(s.selection, vm, ui, container, nav, close)
        is Sheet.ConceptPick -> ConceptPickSheet(s.payload, vm, ui, container, close)
        Sheet.Tts -> TtsSheet(vm, container, close)
    }
}

// ----------------------------------------------------------------- Aa settings
private val THEMES = listOf("light" to "Light", "sepia" to "Sepia", "dark" to "Dark", "amoled" to "AMOLED", "system" to "System", "custom" to "Custom")
private val FONTS = listOf("Literata", "Source Serif 4", "EB Garamond", "Atkinson Hyperlegible", "System serif", "System sans")
private val CUSTOM_BG = listOf("#FFFFFF", "#F6F1E7", "#E8EDE4", "#1E1E1E", "#0B1A2A", "#000000")
private val CUSTOM_INK = listOf("#111111", "#3A2F22", "#22313F", "#E6E6E6", "#D8E3EE", "#B9C2B5")

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun TextSettingsSheet(container: AppContainer, close: () -> Unit) {
    val settings by container.settings.reader.collectAsStateWithLifecycle(initialValue = null)
    val s = settings ?: return
    val scope = rememberCoroutineScope()
    val c = PhilTheme.colors
    fun set(f: (ReaderSettings) -> ReaderSettings) = scope.launch { container.settings.updateReader(f) }

    PhilSheet(onDismiss = close, dim = false, skipPartial = true) {
        Column(Modifier.heightIn(max = 460.dp).verticalScroll(rememberScrollState()).padding(horizontal = 20.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                OutlinedButton(onClick = { set { it.copy(size = (it.size - 1).coerceAtLeast(12)) } }) { Text("A−") }
                Text("${s.size}", modifier = Modifier.weight(1f), textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                    style = MaterialTheme.typography.titleMedium, color = c.ink)
                OutlinedButton(onClick = { set { it.copy(size = (it.size + 1).coerceAtMost(34)) } }) { Text("A+") }
            }
            Label("Theme")
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                THEMES.forEach { (id, name) -> ThemeSwatch(id, name, s.theme == id, s) { set { it.copy(theme = id) } } }
            }
            if (s.theme == "system") {
                Spacer(Modifier.height(8.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("When dark, use", color = c.ink2, style = MaterialTheme.typography.bodyMedium)
                    Spacer(Modifier.width(10.dp))
                    Chip("Dark", s.systemDark == "dark", { set { it.copy(systemDark = "dark") } })
                    Spacer(Modifier.width(6.dp))
                    Chip("AMOLED", s.systemDark == "amoled", { set { it.copy(systemDark = "amoled") } })
                }
            }
            if (s.theme == "custom") {
                Label("Background")
                ColorRow(CUSTOM_BG, s.customBg) { hex -> set { it.copy(customBg = hex) } }
                Label("Text")
                ColorRow(CUSTOM_INK, s.customInk) { hex -> set { it.copy(customInk = hex) } }
                var bgHex by remember(s.customBg) { mutableStateOf(s.customBg) }
                var inkHex by remember(s.customInk) { mutableStateOf(s.customInk) }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(top = 8.dp)) {
                    OutlinedTextField(bgHex, { bgHex = it; if (validHex(it)) set { s2 -> s2.copy(customBg = if (it.startsWith("#")) it else "#$it") } }, label = { Text("Background") }, singleLine = true, modifier = Modifier.weight(1f))
                    OutlinedTextField(inkHex, { inkHex = it; if (validHex(it)) set { s2 -> s2.copy(customInk = if (it.startsWith("#")) it else "#$it") } }, label = { Text("Text") }, singleLine = true, modifier = Modifier.weight(1f))
                }
            }

            Label("Font")
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FONTS.forEach { f -> Chip(f, s.font == f, { set { it.copy(font = f) } }) }
            }
            SliderRow("Line height", s.lineHeight, 1.2f..2.2f, 19, "%.2f".format(s.lineHeight)) { v -> set { it.copy(lineHeight = (v * 20).roundToInt() / 20f) } }
            SliderRow("Paragraph spacing", s.paraSpacing, 0.3f..2.0f, 16, "%.1f".format(s.paraSpacing)) { v -> set { it.copy(paraSpacing = (v * 10).roundToInt() / 10f) } }
            SliderRow("Margins", s.margin.toFloat(), 8f..56f, 23, "${s.margin}") { v -> set { it.copy(margin = v.roundToInt()) } }
            SliderRow("Line width", if (s.maxWidth == 0) 70f else s.maxWidth.toFloat(), 24f..70f, 22, if (s.maxWidth == 0) "No limit" else "${s.maxWidth} em") { v ->
                set { it.copy(maxWidth = if (v >= 69f) 0 else v.roundToInt()) }
            }

            Label("Alignment")
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Chip("Left", s.align == "left", { set { it.copy(align = "left") } })
                Chip("Justified", s.align == "justify", { set { it.copy(align = "justify") } })
            }
            ToggleRow("Hyphenation", s.hyphenate) { v -> set { it.copy(hyphenate = v) } }
            ToggleRow("Section rail", s.showRail) { v -> set { it.copy(showRail = v) } }
            Spacer(Modifier.height(12.dp))
        }
    }
}

private fun validHex(s: String) = Regex("^#?[0-9a-fA-F]{6}$").matches(s)

@Composable
private fun ThemeSwatch(id: String, name: String, selected: Boolean, s: ReaderSettings, onClick: () -> Unit) {
    val c = PhilTheme.colors
    val (bg, fg) = when (id) {
        "sepia" -> Color(0xFFF3ECDD) to Color(0xFF3A2F22)
        "dark" -> Color(0xFF17191C) to Color(0xFFDADDD7)
        "amoled" -> Color(0xFF000000) to Color(0xFFC6CAC4)
        "custom" -> parseHex(s.customBg, Color.White) to parseHex(s.customInk, Color.Black)
        "system" -> Color(0xFFFBFBF9) to Color(0xFF17191C)
        else -> Color(0xFFFBFBF9) to Color(0xFF1B1E22)
    }
    Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.clip(RoundedCornerShape(12.dp)).clickable(onClick = onClick).padding(4.dp)) {
        Box(
            Modifier.size(48.dp).clip(RoundedCornerShape(12.dp)).background(bg)
                .border(if (selected) 2.dp else 1.dp, if (selected) c.accent else c.rule, RoundedCornerShape(12.dp)),
            contentAlignment = Alignment.Center,
        ) { Text("Aa", color = fg, fontFamily = PhilTheme.serif, fontSize = 17.sp) }
        Text(name, style = MaterialTheme.typography.labelSmall, color = if (selected) c.accent else c.ink2, modifier = Modifier.padding(top = 4.dp))
    }
}

@Composable
private fun ColorRow(options: List<String>, current: String, onPick: (String) -> Unit) {
    val c = PhilTheme.colors
    Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.horizontalScroll(rememberScrollState())) {
        options.forEach { hex ->
            Box(Modifier.size(36.dp).clip(CircleShape).background(parseHex(hex, Color.Gray))
                .border(if (hex.equals(current, true)) 3.dp else 1.dp, if (hex.equals(current, true)) c.accent else c.rule, CircleShape)
                .clickable { onPick(hex) })
        }
    }
}

@Composable
private fun Label(text: String) {
    Text(text, style = MaterialTheme.typography.labelLarge, color = PhilTheme.colors.ink2, modifier = Modifier.padding(top = 16.dp, bottom = 8.dp))
}

@Composable
private fun SliderRow(label: String, value: Float, range: ClosedFloatingPointRange<Float>, steps: Int, display: String, onChange: (Float) -> Unit) {
    val c = PhilTheme.colors
    Row(Modifier.fillMaxWidth().padding(top = 12.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(label, style = MaterialTheme.typography.labelLarge, color = c.ink2, modifier = Modifier.weight(1f))
        Text(display, style = MaterialTheme.typography.labelMedium, color = c.ink3)
    }
    Slider(value, onChange, valueRange = range, steps = steps,
        colors = SliderDefaults.colors(thumbColor = c.accent, activeTrackColor = c.accent, inactiveTrackColor = c.rule, activeTickColor = Color.Transparent, inactiveTickColor = Color.Transparent))
}

@Composable
private fun ToggleRow(label: String, value: Boolean, onChange: (Boolean) -> Unit) {
    val c = PhilTheme.colors
    Row(Modifier.fillMaxWidth().clickable { onChange(!value) }.padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(label, style = MaterialTheme.typography.bodyLarge, color = c.ink, modifier = Modifier.weight(1f))
        Switch(value, onChange, colors = SwitchDefaults.colors(checkedTrackColor = c.accent, checkedThumbColor = c.accentInk))
    }
}

// ----------------------------------------------------------------- sections
@Composable
private fun SectionsSheet(vm: ReaderViewModel, ui: ReaderUi, close: () -> Unit) {
    val c = PhilTheme.colors
    val readCount = ui.sections.count { it.id in ui.read }
    val minutesLeft = readingMinutes(ui.sections.filter { it.id !in ui.read }.sumOf { it.words })
    PhilSheet(onDismiss = close, title = "Sections", subtitle = "$readCount of ${ui.sections.size} read · about $minutesLeft min left", skipPartial = true) {
        LazyColumn(Modifier.heightIn(max = 560.dp)) {
            items(ui.sections, key = { it.id }) { s ->
                val current = s.id == ui.currentSection
                val read = s.id in ui.read
                Row(
                    Modifier.fillMaxWidth().background(if (current) c.accentSoft else Color.Transparent)
                        .clickable { vm.jumpToSection(s.id) }
                        .padding(start = (8 + (s.level - 1).coerceAtLeast(0) * 14).dp, end = 4.dp, top = 2.dp, bottom = 2.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    IconButton(onClick = { vm.toggleSectionRead(s.id) }) {
                        Icon(if (read) Icons.Filled.CheckCircle else Icons.Outlined.CheckCircle, if (read) "Mark unread" else "Mark read",
                            tint = if (read) c.accent else c.ink3, modifier = Modifier.size(20.dp))
                    }
                    Column(Modifier.weight(1f).padding(vertical = 6.dp)) {
                        Text(s.title, style = if (s.level <= 2) MaterialTheme.typography.bodyLarge else MaterialTheme.typography.bodyMedium,
                            fontWeight = if (s.level <= 2) FontWeight.SemiBold else FontWeight.Normal,
                            color = if (read && !current) c.ink2 else c.ink, maxLines = 2, overflow = TextOverflow.Ellipsis)
                        Text("${readingMinutes(s.words)} min", style = MaterialTheme.typography.labelSmall, color = c.ink3)
                    }
                    val bookmarked = s.id in ui.sectionBookmarks
                    IconButton(onClick = { vm.bookmark(s.id, s.title) }) {
                        Icon(if (bookmarked) Icons.Filled.Bookmark else Icons.Outlined.BookmarkBorder, "Bookmark section",
                            tint = if (bookmarked) c.accent else c.ink3, modifier = Modifier.size(20.dp))
                    }
                }
            }
        }
    }
}

// ----------------------------------------------------------------- more
@Composable
private fun MoreSheet(vm: ReaderViewModel, ui: ReaderUi, nav: Nav, startTts: () -> Unit, close: () -> Unit) {
    val context = LocalContext.current
    PhilSheet(onDismiss = close, title = ui.title, subtitle = ui.authors.joinToString(", ")) {
        MenuRow(Icons.Outlined.StickyNote2, if (ui.hasEntryNote) "Entry note" else "Add entry note") { vm.openSheet(Sheet.EntryNote) }
        MenuRow(Icons.Outlined.Headphones, "Listen from here") { close(); startTts() }
        MenuRow(Icons.Outlined.CenterFocusStrong, "Focus mode") { close(); vm.toggleFocus() }
        MenuRow(Icons.Outlined.FormatQuote, "Copy citation") { copyText(context, vm.citation(), "Citation copied"); close() }
        if (ui.detached.isNotEmpty()) MenuRow(Icons.Outlined.LinkOff, "Detached highlights (${ui.detached.size})") { vm.openSheet(Sheet.Detached) }
        MenuRow(Icons.Outlined.Share, "Share link") { shareText(context, SepExtractor.entryUrl(ui.slug)); close() }
        MenuRow(Icons.AutoMirrored.Outlined.OpenInNew, "Open on the SEP website") { openUrl(context, SepExtractor.entryUrl(ui.slug)); close() }
        MenuRow(Icons.Outlined.Refresh, "Refresh entry") { close(); vm.load(force = true) }
        if (ui.related.isNotEmpty()) {
            Text("Related entries", style = MaterialTheme.typography.labelLarge, color = PhilTheme.colors.ink3, modifier = Modifier.padding(start = 20.dp, top = 12.dp, bottom = 4.dp))
            ui.related.take(12).forEach { r ->
                Text(r.title, color = PhilTheme.colors.accent, style = MaterialTheme.typography.bodyLarge,
                    modifier = Modifier.fillMaxWidth().clickable { vm.loadPreview(r.slug, "", r.title) }.padding(horizontal = 20.dp, vertical = 10.dp))
            }
        }
    }
}

@Composable
fun MenuRow(icon: ImageVector, label: String, tint: Color = PhilTheme.colors.ink, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 20.dp, vertical = 14.dp), verticalAlignment = Alignment.CenterVertically) {
        Icon(icon, null, tint = if (tint == PhilTheme.colors.ink) PhilTheme.colors.ink2 else tint, modifier = Modifier.size(22.dp))
        Spacer(Modifier.width(16.dp))
        Text(label, style = MaterialTheme.typography.bodyLarge, color = tint)
    }
}

// ----------------------------------------------------------------- footnote & preview
/** SEP note HTML (already sanitised, links as data-x) → AnnotatedString with tappable links. */
@Composable
fun noteText(html: String, onLink: (kind: String, value: String) -> Unit): AnnotatedString {
    val c = PhilTheme.colors
    return remember(html, c) {
        val doc = Jsoup.parseBodyFragment(html)
        doc.select("a[data-x]").forEach { a ->
            val href = when (a.attr("data-x")) {
                "entry" -> "app://entry/" + a.attr("data-slug")
                "ext" -> a.attr("data-href")
                "note" -> "app://note/" + a.attr("data-id")
                "supp" -> "app://supp/" + a.attr("data-page")
                "main", "anchor" -> "app://main/" + a.attr("data-id")
                else -> ""
            }
            a.attr("href", href)
        }
        val cleaned = doc.body().html().replace("\\(", "").replace("\\)", "").replace("\\[", "").replace("\\]", "")
        AnnotatedString.fromHtml(
            cleaned,
            linkStyles = TextLinkStyles(SpanStyle(color = c.accent, textDecoration = TextDecoration.Underline)),
            linkInteractionListener = { link ->
                val url = (link as? LinkAnnotation.Url)?.url ?: return@fromHtml
                if (url.startsWith("app://")) {
                    val rest = url.removePrefix("app://")
                    onLink(rest.substringBefore('/'), rest.substringAfter('/'))
                } else onLink("ext", url)
            },
        )
    }
}

@Composable
private fun FootnoteSheet(s: Sheet.Footnote, vm: ReaderViewModel, close: () -> Unit) {
    val context = LocalContext.current
    PhilSheet(onDismiss = close, title = "Note ${s.label}") {
        when {
            s.error != null -> Text(s.error, color = PhilTheme.colors.ink2, modifier = Modifier.padding(20.dp))
            s.html == null -> Loading()
            else -> {
                val text = noteText(s.html) { kind, value ->
                    when (kind) {
                        "entry" -> vm.loadPreview(value, "", value)
                        "ext" -> openUrl(context, value)
                        "main" -> { vm.openSheet(null); vm.onJsMessage("""{"type":"link","kind":"anchor","id":"$value"}""") }
                        else -> {}
                    }
                }
                SelectionContainer {
                    Text(text, modifier = Modifier.heightIn(max = 520.dp).verticalScroll(rememberScrollState()).padding(horizontal = 20.dp),
                        fontFamily = PhilTheme.serif, fontSize = 16.sp, lineHeight = 25.sp, color = PhilTheme.colors.ink)
                }
            }
        }
    }
}

@Composable
private fun PreviewSheet(s: Sheet.Preview, nav: Nav, close: () -> Unit) {
    val c = PhilTheme.colors
    PhilSheet(onDismiss = close, title = s.title, subtitle = s.authors.ifBlank { null }) {
        when {
            s.error != null -> Text(s.error, color = c.ink2, modifier = Modifier.padding(20.dp))
            s.text == null -> Loading()
            else -> Text(s.text, modifier = Modifier.heightIn(max = 360.dp).verticalScroll(rememberScrollState()).padding(horizontal = 20.dp),
                fontFamily = PhilTheme.serif, fontSize = 16.sp, lineHeight = 25.sp, color = c.ink2, maxLines = 14, overflow = TextOverflow.Ellipsis)
        }
        Row(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 14.dp), horizontalArrangement = Arrangement.End) {
            TextButton(onClick = close) { Text("Close") }
            Spacer(Modifier.width(8.dp))
            Button(onClick = { close(); nav.entry(s.slug, anchor = s.frag) }, enabled = s.error == null,
                colors = ButtonDefaults.buttonColors(containerColor = c.accent, contentColor = c.accentInk)) { Text("Open entry") }
        }
    }
}

// ----------------------------------------------------------------- annotations
@Composable
private fun AnnotationSheet(id: String, vm: ReaderViewModel, ui: ReaderUi, close: () -> Unit) {
    val a = ui.annotations[id] ?: run { close(); return }
    val c = PhilTheme.colors
    val context = LocalContext.current
    PhilSheet(onDismiss = close) {
        Text("“${a.quote.replace(Regex("\\s+"), " ").trim()}”", fontFamily = PhilTheme.serif, fontSize = 16.sp, lineHeight = 24.sp,
            color = c.ink, maxLines = 6, overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(horizontal = 20.dp).background(c.highlight(a.color)).padding(4.dp))
        if (a.note.isNotBlank()) {
            Text(a.note, style = MaterialTheme.typography.bodyMedium, color = c.ink2,
                modifier = Modifier.padding(horizontal = 20.dp, vertical = 10.dp).clickable { vm.openSheet(Sheet.NoteEditor(id, null, a.note)) })
        }
        Row(Modifier.padding(horizontal = 16.dp, vertical = 10.dp), horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
            listOf("yellow", "green", "blue", "pink").forEach { col ->
                Box(Modifier.size(34.dp).clip(CircleShape).background(c.swatch(col))
                    .border(if (a.color == col) 3.dp else 0.dp, c.ink, CircleShape)
                    .clickable { vm.updateAnnotation(id, color = col) })
            }
            Chip("Note only", a.color == null, { vm.updateAnnotation(id, clearColor = true) })
        }
        MenuRow(Icons.Outlined.EditNote, if (a.note.isBlank()) "Add note" else "Edit note") { vm.openSheet(Sheet.NoteEditor(id, null, a.note)) }
        MenuRow(Icons.Outlined.Search, "Look up") {
            vm.openSheet(Sheet.Lookup(SelectionInfo(a.sectionId, a.sectionTitle, a.quote, a.prefix, a.suffix, a.start, a.end, a.quote.replace(Regex("\\s+"), " ").trim())))
        }
        MenuRow(Icons.Outlined.Lightbulb, "Save as concept") {
            vm.openSheet(Sheet.ConceptPick(ConceptPayload(a.quote.trim().take(60), ConceptItemType.PASSAGE, a.quote.replace(Regex("\\s+"), " ").trim(), "", annotationId = a.id)))
        }
        MenuRow(Icons.Outlined.ContentCopy, "Copy") { copyText(context, a.quote.replace(Regex("\\s+"), " ").trim()); close() }
        MenuRow(Icons.Outlined.Delete, "Delete", tint = MaterialTheme.colorScheme.error) { vm.deleteAnnotation(id) }
    }
}

@Composable
private fun NoteEditorSheet(s: Sheet.NoteEditor, vm: ReaderViewModel, close: () -> Unit) {
    var text by remember { mutableStateOf(s.initial) }
    val c = PhilTheme.colors
    PhilSheet(onDismiss = close, title = if (s.annotationId == null) "Note on passage" else "Note", skipPartial = true) {
        s.selection?.let {
            Text("“${it.text}”", fontFamily = PhilTheme.serif, fontStyle = FontStyle.Italic, color = c.ink2, maxLines = 4, overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(horizontal = 20.dp, vertical = 4.dp))
        }
        OutlinedTextField(text, { text = it }, modifier = Modifier.fillMaxWidth().heightIn(min = 140.dp).padding(horizontal = 20.dp, vertical = 8.dp),
            placeholder = { Text("Write your note…") })
        Row(Modifier.fillMaxWidth().padding(horizontal = 20.dp), horizontalArrangement = Arrangement.End) {
            TextButton(onClick = close) { Text("Cancel") }
            Spacer(Modifier.width(8.dp))
            Button(onClick = {
                if (s.annotationId != null) vm.updateAnnotation(s.annotationId, note = text.trim())
                else vm.annotate(color = null, note = text.trim(), sel = s.selection)
                close()
            }, colors = ButtonDefaults.buttonColors(containerColor = c.accent, contentColor = c.accentInk)) { Text("Save") }
        }
    }
}

@Composable
private fun EntryNoteSheet(vm: ReaderViewModel, ui: ReaderUi, close: () -> Unit) {
    var text by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(Unit) { text = vm.entryNote() }
    val c = PhilTheme.colors
    val save = { text?.let(vm::saveEntryNote); close() }
    PhilSheet(onDismiss = save, title = "Entry note", subtitle = ui.title, skipPartial = true) {
        val t = text ?: run { Loading(); return@PhilSheet }
        OutlinedTextField(t, { text = it }, modifier = Modifier.fillMaxWidth().heightIn(min = 220.dp).padding(horizontal = 20.dp, vertical = 8.dp),
            placeholder = { Text("Your thoughts on this entry…") })
        Row(Modifier.fillMaxWidth().padding(horizontal = 20.dp), horizontalArrangement = Arrangement.End) {
            Button(onClick = save, colors = ButtonDefaults.buttonColors(containerColor = c.accent, contentColor = c.accentInk)) { Text("Save") }
        }
    }
}

@Composable
private fun DetachedSheet(vm: ReaderViewModel, ui: ReaderUi, close: () -> Unit) {
    val c = PhilTheme.colors
    val context = LocalContext.current
    PhilSheet(onDismiss = close, title = "Detached", subtitle = "These passages changed or were removed when the entry was revised. Your highlights and notes are kept here.") {
        LazyColumn(Modifier.heightIn(max = 520.dp)) {
            items(ui.detached, key = { it.id }) { a ->
                Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 10.dp)) {
                    Text("“${a.quote.replace(Regex("\\s+"), " ").trim()}”", fontFamily = PhilTheme.serif, color = c.ink, fontSize = 15.sp)
                    if (a.note.isNotBlank()) Text(a.note, color = c.ink2, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(top = 4.dp))
                    Text("${a.sectionTitle.ifBlank { "Preamble" }} · version of ${a.entryModified ?: "unknown date"}", color = c.ink3, style = MaterialTheme.typography.labelSmall, modifier = Modifier.padding(top = 4.dp))
                    Row {
                        TextButton(onClick = { openUrl(context, vm.archiveUrl(a)) }) { Text("View archived edition") }
                        TextButton(onClick = { vm.deleteAnnotation(a.id) }) { Text("Delete", color = MaterialTheme.colorScheme.error) }
                    }
                }
            }
        }
    }
}

// ----------------------------------------------------------------- folders / concepts / tts
@Composable
private fun FoldersSheet(s: Sheet.Folders, vm: ReaderViewModel, container: AppContainer, close: () -> Unit) {
    val scope = rememberCoroutineScope()
    var note by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(s.bookmarkId) { note = container.db.library().bookmarkById(s.bookmarkId)?.note.orEmpty() }
    val save = { note?.let { n -> scope.launch { container.library.setBookmarkNote(s.bookmarkId, n.trim()) } }; close() }
    PhilSheet(onDismiss = save, title = "Saved", subtitle = s.title, skipPartial = true) {
        note?.let { n ->
            OutlinedTextField(n, { note = it }, label = { Text("Why I saved this (optional)") }, singleLine = false, maxLines = 3,
                modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp))
        }
        Spacer(Modifier.height(6.dp))
        FolderPickerList(container, ItemType.BOOKMARK, s.bookmarkId)
        Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp), horizontalArrangement = Arrangement.SpaceBetween) {
            TextButton(onClick = { vm.removeBookmark(s.bookmarkId) }) { Text("Remove bookmark", color = MaterialTheme.colorScheme.error) }
            TextButton(onClick = save) { Text("Done") }
        }
    }
}

@Composable
private fun ConceptPickSheet(p: ConceptPayload, vm: ReaderViewModel, ui: ReaderUi, container: AppContainer, close: () -> Unit) {
    val scope = rememberCoroutineScope()
    PhilSheet(onDismiss = close, title = "Save as concept", subtitle = p.text.take(140), skipPartial = true) {
        ConceptPickerList(container, p.term) { existing, name ->
            scope.launch {
                val conceptId = existing?.id ?: container.library.createConcept(name)
                // A passage saved from a fresh selection is also highlighted, so it can be found again in the entry.
                val annId = p.annotationId ?: if (p.type == ConceptItemType.PASSAGE && p.selection != null) vm.annotate("blue", sel = p.selection) else null
                val sel = p.selection
                container.library.addConceptItem(
                    ConceptItemEntity(
                        conceptId = conceptId, type = p.type, slug = ui.slug, entryTitle = ui.title,
                        sectionId = sel?.sectionId ?: ui.annotations[annId]?.sectionId,
                        sectionTitle = sel?.sectionTitle ?: ui.annotations[annId]?.sectionTitle,
                        annotationId = annId, term = p.term.take(80), text = p.text, source = p.source, createdAt = 0,
                    )
                )
                vm.clearSelection()
                vm.openSheet(null)
                vm.message("Saved to “${existing?.name ?: name}”")
            }
        }
    }
}

@Composable
private fun TtsSheet(vm: ReaderViewModel, container: AppContainer, close: () -> Unit) {
    val state by TtsBus.state.collectAsStateWithLifecycle()
    val settings by container.settings.reader.collectAsStateWithLifecycle(initialValue = null)
    val scope = rememberCoroutineScope()
    val c = PhilTheme.colors
    PhilSheet(onDismiss = close, title = "Listen", subtitle = when {
        state.error != null -> state.error
        state.active -> "Paragraph ${state.index + 1} of ${state.total}" + if (state.paused) " · paused" else ""
        else -> "Stopped"
    }) {
        Row(Modifier.fillMaxWidth().padding(vertical = 8.dp), horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = { vm.tts.command(TtsService.ACTION_PREV) }) { Icon(Icons.Outlined.SkipPrevious, "Previous paragraph", tint = c.ink) }
            IconButton(onClick = {
                if (!state.active) vm.startTts()
                else vm.tts.command(if (state.paused) TtsService.ACTION_RESUME else TtsService.ACTION_PAUSE)
            }, modifier = Modifier.size(64.dp).clip(CircleShape).background(c.accent)) {
                Icon(if (state.active && !state.paused) Icons.Outlined.Pause else Icons.Outlined.PlayArrow, "Play or pause", tint = c.accentInk, modifier = Modifier.size(32.dp))
            }
            IconButton(onClick = { vm.tts.command(TtsService.ACTION_NEXT) }) { Icon(Icons.Outlined.SkipNext, "Next paragraph", tint = c.ink) }
            IconButton(onClick = { vm.tts.command(TtsService.ACTION_STOP) }) { Icon(Icons.Outlined.Stop, "Stop", tint = c.ink) }
        }
        settings?.let { s ->
            Column(Modifier.padding(horizontal = 20.dp)) {
                SliderRow("Speed", s.ttsRate, 0.6f..2.0f, 13, "%.1f×".format(s.ttsRate)) { v ->
                    val r = (v * 10).roundToInt() / 10f
                    TtsBus.setRate(r)
                    scope.launch { container.settings.updateReader { it.copy(ttsRate = r) } }
                }
                Text("Speed changes apply from the next paragraph. Reading continues with the screen off.", style = MaterialTheme.typography.bodySmall, color = c.ink3)
            }
        }
    }
}
