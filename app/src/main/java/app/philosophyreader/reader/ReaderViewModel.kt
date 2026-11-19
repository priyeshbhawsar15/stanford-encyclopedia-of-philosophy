package app.philosophyreader.reader

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.philosophyreader.AppContainer
import app.philosophyreader.data.AppJson
import app.philosophyreader.data.authorList
import app.philosophyreader.data.db.AnnotationEntity
import app.philosophyreader.data.db.AnnotationStatus
import app.philosophyreader.data.db.BookmarkEntity
import app.philosophyreader.data.db.EntryEntity
import app.philosophyreader.data.related
import app.philosophyreader.data.sections
import app.philosophyreader.data.sep.EntryRef
import app.philosophyreader.data.sep.Editions
import app.philosophyreader.data.sep.NotFoundException
import app.philosophyreader.data.sep.SectionInfo
import app.philosophyreader.data.settings.ReaderSettings
import app.philosophyreader.ui.Route
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.builtins.serializer
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import java.util.UUID

/** Layout values only Compose knows (insets, resolved theme); merged into the JS settings. */
data class ReaderLayout(val resolvedTheme: String, val padTop: Int, val padBottom: Int, val railTop: Int, val railBottom: Int)

sealed interface Sheet {
    data object TextSettings : Sheet
    data object Sections : Sheet
    data object More : Sheet
    data class Footnote(val id: String, val label: String, val html: String? = null, val error: String? = null) : Sheet
    data class Preview(val slug: String, val frag: String, val title: String, val text: String? = null, val authors: String = "", val error: String? = null) : Sheet
    data class AnnotationEdit(val id: String) : Sheet
    /** Editing the note of an existing annotation, or a new passage note from the selection. */
    data class NoteEditor(val annotationId: String?, val selection: SelectionInfo?, val initial: String) : Sheet
    data object EntryNote : Sheet
    data object Detached : Sheet
    data class Folders(val bookmarkId: Long, val title: String) : Sheet
    data class Lookup(val selection: SelectionInfo) : Sheet
    data class ConceptPick(val payload: ConceptPayload) : Sheet
    data object Tts : Sheet
}

/** What "Save as concept" is saving. */
data class ConceptPayload(
    val term: String,
    val type: String,
    val text: String,
    val source: String,
    val selection: SelectionInfo? = null,
    val annotationId: String? = null,
)

data class ReaderUi(
    val loading: Boolean = true,
    val error: String? = null,
    val slug: String = "",
    val page: String = "",
    val title: String = "",
    val pageTitle: String = "",
    val authors: List<String> = emptyList(),
    val modified: String? = null,
    val sections: List<SectionInfo> = emptyList(),
    val related: List<EntryRef> = emptyList(),
    val read: Set<String> = emptySet(),
    val percent: Float = 0f,
    val currentSection: String? = null,
    val chrome: Boolean = true,
    val focus: Boolean = false,
    val selection: SelectionInfo? = null,
    val sheet: Sheet? = null,
    val annotations: Map<String, AnnotationEntity> = emptyMap(),
    val entryBookmark: BookmarkEntity? = null,
    val sectionBookmarks: Set<String> = emptySet(),
    val revisedNote: String? = null,
    val newVersion: Boolean = false,
    val backAnchor: JsAnchor? = null,
    val message: String? = null,
    val hasEntryNote: Boolean = false,
) {
    val detached: List<AnnotationEntity> get() = annotations.values.filter { it.status == AnnotationStatus.DETACHED }
    val isPage: Boolean get() = page.isNotEmpty()
}

class ReaderViewModel(private val c: AppContainer, private val args: Route.Reader) : ViewModel() {
    private val _ui = MutableStateFlow(ReaderUi(slug = args.slug, page = args.page))
    val ui: StateFlow<ReaderUi> = _ui.asStateFlow()

    /** JS snippets for the WebView to evaluate. */
    private val _js = Channel<String>(Channel.UNLIMITED)
    val js = _js.receiveAsFlow()

    /** One-shot navigation requests. */
    private val _nav = Channel<Route>(Channel.UNLIMITED)
    val nav = _nav.receiveAsFlow()

    /** External URLs to open in the browser. */
    private val _external = Channel<String>(Channel.UNLIMITED)
    val external = _external.receiveAsFlow()

    private var entry: EntryEntity? = null
    private var pageHtml: String? = null
    private var jsReady = false
    private var loadedInJs = false
    private var settings: ReaderSettings? = null
    private var layout: ReaderLayout? = null
    private var lastAnchor: JsAnchor? = null
    private var pendingJump: JsJump? = jumpFromArgs()
    private var saveJob: Job? = null

    val tts = TtsController(c.context, ::onTtsBlock)

    init {
        viewModelScope.launch { c.settings.reader.collectLatest { s -> settings = s; pushSettings() } }
        viewModelScope.launch {
            c.db.library().observeBookmarksFor(args.slug).collectLatest { bms ->
                _ui.update { u -> u.copy(entryBookmark = bms.firstOrNull { it.sectionId.isEmpty() }, sectionBookmarks = bms.filter { it.sectionId.isNotEmpty() }.map { it.sectionId }.toSet()) }
            }
        }
        viewModelScope.launch {
            c.db.annotations().observeEntryNote(args.slug).collectLatest { n -> _ui.update { it.copy(hasEntryNote = !n?.body.isNullOrBlank()) } }
        }
        load()
    }

    private fun jumpFromArgs(): JsJump? = when {
        args.annotationId.isNotEmpty() -> JsJump(annotationId = args.annotationId)
        args.anchor.isNotEmpty() -> JsJump(anchor = args.anchor)
        args.sectionId.isNotEmpty() -> JsJump(sectionId = args.sectionId)
        else -> null
    }

    fun load(force: Boolean = false) {
        _ui.update { it.copy(loading = true, error = null) }
        viewModelScope.launch {
            try {
                if (args.page.isNotEmpty()) loadPage(force) else loadEntry(force)
            } catch (e: NotFoundException) {
                _ui.update { it.copy(loading = false, error = "This page doesn't exist on the SEP.") }
            } catch (e: Exception) {
                _ui.update { it.copy(loading = false, error = "Couldn't load. Check your connection.\n(${e.message ?: e.javaClass.simpleName})") }
            }
        }
    }

    private suspend fun loadEntry(force: Boolean) {
        val repo = c.entries
        var e = repo.cached(args.slug)
        var fetchedNow = false
        if (e == null || force) { e = repo.fetchAndStore(args.slug); fetchedNow = true }
        else if (e.revised) {
            // Spec: opening a revised entry fetches the new version first, then re-anchors.
            runCatching { repo.fetchAndStore(args.slug) }.onSuccess { e = it; fetchedNow = true }
        }
        val entry = e!!
        this.entry = entry
        repo.recordOpen(entry)
        val anns = c.library.annotations(args.slug)
        val read = c.db.reading().readSections(args.slug).toSet()
        val state = c.db.reading().state(args.slug)
        if (pendingJump == null && state != null && !force) lastAnchor = JsAnchor(state.block, state.frac)
        _ui.update {
            it.copy(
                loading = false, title = entry.title, authors = entry.authorList(), modified = entry.modified,
                sections = entry.sections(), related = entry.related(), read = read,
                percent = state?.percent ?: 0f, currentSection = state?.sectionId,
                annotations = anns.associateBy { a -> a.id },
                revisedNote = entry.revisedNote, newVersion = false,
            )
        }
        loadedInJs = false
        sendLoad()
        // Quietly check for a newer version of entries fetched a while ago.
        if (!fetchedNow && System.currentTimeMillis() - entry.fetchedAt > REVALIDATE_MS) {
            viewModelScope.launch {
                runCatching { repo.revalidate(args.slug) }.getOrNull()?.let { fresh ->
                    _ui.update { it.copy(newVersion = true, revisedNote = fresh.revisedNote ?: "A revised version of this entry is available.") }
                }
            }
        }
    }

    private suspend fun loadPage(force: Boolean) {
        val p = c.entries.page(args.slug, args.page, force)
        pageHtml = p.html
        val title = c.entries.cached(args.slug)?.title ?: ""
        _ui.update { it.copy(loading = false, title = title, pageTitle = p.title, sections = emptyList()) }
        loadedInJs = false
        sendLoad()
    }

    fun reloadNewVersion() {
        _ui.update { it.copy(newVersion = false) }
        pendingJump = null
        load(force = false)
    }

    // ------------------------------------------------------------ JS plumbing
    fun setLayout(l: ReaderLayout) {
        if (layout == l) return
        layout = l
        pushSettings()
    }

    private fun settingsJson(): JsonElement? {
        val s = settings ?: return null
        val l = layout ?: return null
        val base = AppJson.encodeToJsonElement(ReaderSettings.serializer(), s).jsonObject
        return JsonObject(base + mapOf(
            "resolvedTheme" to JsonPrimitive(l.resolvedTheme),
            "padTop" to JsonPrimitive(l.padTop), "padBottom" to JsonPrimitive(l.padBottom),
            "railTop" to JsonPrimitive(l.railTop), "railBottom" to JsonPrimitive(l.railBottom),
            "showRail" to JsonPrimitive(s.showRail && !_ui.value.isPage),
        ))
    }

    private fun pushSettings() {
        val json = settingsJson() ?: return
        if (loadedInJs) send(buildJsonObject { put("type", "settings"); put("settings", json) })
        else sendLoad()
    }

    private fun jsAnnotations(): JsonElement = AppJson.encodeToJsonElement(
        ListSerializer(JsAnnotation.serializer()),
        _ui.value.annotations.values.sortedBy { it.createdAt }.map { it.toJs() },
    )

    private fun AnnotationEntity.toJs() = JsAnnotation(id, sectionId, quote, prefix, suffix, start, end, color, note.isNotBlank())

    private fun sendLoad() {
        if (!jsReady) return
        val s = settingsJson() ?: return
        val html = if (args.page.isNotEmpty()) pageHtml?.let { pageWrap(it) } else entry?.html
        html ?: return
        val jump = pendingJump
        send(buildJsonObject {
            put("type", "load")
            put("mode", if (args.page.isNotEmpty()) "page" else "entry")
            put("html", html)
            put("settings", s)
            put("annotations", if (args.page.isEmpty()) jsAnnotations() else AppJson.parseToJsonElement("[]"))
            put("read", AppJson.encodeToJsonElement(ListSerializer(String.serializer()), _ui.value.read.toList()))
            lastAnchor?.let { a -> put("resume", AppJson.encodeToJsonElement(JsAnchor.serializer(), a)) }
            jump?.let { j -> put("jump", AppJson.encodeToJsonElement(JsJump.serializer(), j)) }
        })
        loadedInJs = true
    }

    private fun pageWrap(html: String): String =
        "<header class=\"entry-head\"><p class=\"supp-head\">Supplement · ${escape(_ui.value.title)}</p></header>" +
            "<section data-sec=\"page\" data-level=\"1\">$html</section>"

    private fun escape(s: String) = s.replace("&", "&amp;").replace("<", "&lt;")

    private fun send(msg: JsonObject) {
        if (!jsReady) return
        _js.trySend("Reader.receive(${msg})")
    }

    /** A new WebView starts without the reader script; wait for its "ready" before sending. */
    fun webViewCreated() {
        jsReady = false
        loadedInJs = false
    }

    fun onJsMessage(raw: String) {
        val o = runCatching { AppJson.parseToJsonElement(raw).jsonObject }.getOrNull() ?: return
        when (o["type"]?.jsonPrimitive?.content) {
            "ready" -> { jsReady = true; loadedInJs = false; sendLoad() }
            "loaded" -> onLoaded(o)
            "progress" -> onProgress(o)
            "sectionRead" -> o["id"]?.jsonPrimitive?.content?.let { id ->
                if (args.page.isNotEmpty()) return
                _ui.update { it.copy(read = it.read + id) }
                viewModelScope.launch { c.entries.markSectionRead(args.slug, id) }
            }
            "scrollDir" -> {
                val down = o["dir"]?.jsonPrimitive?.content == "down"
                val atTop = o["atTop"]?.jsonPrimitive?.content == "true"
                _ui.update { it.copy(chrome = atTop || !down) }
            }
            "selection" -> o["sel"]?.let { s ->
                runCatching { AppJson.decodeFromJsonElement(SelectionInfo.serializer(), s) }
                    .onFailure { android.util.Log.w("Reader", "bad selection message", it) }
                    .getOrNull()?.let { sel -> _ui.update { it.copy(selection = sel) } }
            }
            "selectionCleared" -> _ui.update { it.copy(selection = null) }
            "link" -> runCatching { AppJson.decodeFromJsonElement(LinkMsg.serializer(), o) }.getOrNull()?.let(::onLink)
            "annotationTap" -> o["id"]?.jsonPrimitive?.content?.let { id -> _ui.update { it.copy(sheet = Sheet.AnnotationEdit(id)) } }
            "tap" -> _ui.update { u -> if (u.sheet == null && u.selection == null) u.copy(chrome = !u.chrome) else u }
            "jumped" -> o["from"]?.let { f ->
                runCatching { AppJson.decodeFromJsonElement(JsAnchor.serializer(), f) }.getOrNull()?.let { a -> _ui.update { it.copy(backAnchor = a) } }
            }
            "anchored" -> o["result"]?.let { r ->
                runCatching { AppJson.decodeFromJsonElement(AnchorResult.serializer(), r) }.getOrNull()?.let { res ->
                    if (res.status != "ok") message("Couldn't place that highlight in the text.")
                }
            }
            "ttsBlocks" -> o["blocks"]?.let { b ->
                val blocks = runCatching { AppJson.decodeFromJsonElement(ListSerializer(TtsBlock.serializer()), b) }.getOrDefault(emptyList())
                tts.start(blocks, _ui.value.title, settings?.ttsRate ?: 1f)
            }
        }
    }

    private fun onLoaded(o: JsonObject) {
        val results = runCatching {
            AppJson.decodeFromJsonElement(ListSerializer(AnchorResult.serializer()), o["results"]!!)
        }.getOrDefault(emptyList())
        pendingJump = null
        if (results.isEmpty()) return
        val modified = entry?.modified
        viewModelScope.launch {
            val anns = _ui.value.annotations.toMutableMap()
            val detachedIds = mutableListOf<String>()
            for (r in results) {
                val a = anns[r.id] ?: continue
                if (r.status == "ok") {
                    val moved = r.start != a.start || r.end != a.end || r.sectionId != a.sectionId
                    if (moved || a.status != AnnotationStatus.OK || a.entryModified != modified) {
                        val updated = a.copy(
                            start = r.start ?: a.start, end = r.end ?: a.end, sectionId = r.sectionId ?: a.sectionId,
                            entryModified = modified, status = AnnotationStatus.OK,
                        )
                        anns[a.id] = updated
                        c.library.saveAnnotation(updated)
                    }
                } else if (a.status != AnnotationStatus.DETACHED) {
                    detachedIds += a.id
                    anns[a.id] = a.copy(status = AnnotationStatus.DETACHED)
                }
            }
            if (detachedIds.isNotEmpty()) {
                c.db.annotations().setStatus(detachedIds, AnnotationStatus.DETACHED)
                message("${detachedIds.size} highlight${if (detachedIds.size > 1) "s" else ""} couldn't be found after the revision. See Detached.")
            }
            _ui.update { it.copy(annotations = anns) }
        }
    }

    private fun onProgress(o: JsonObject) {
        val block = o["block"]?.jsonPrimitive?.content?.toIntOrNull() ?: return
        val frac = o["frac"]?.jsonPrimitive?.content?.toFloatOrNull() ?: 0f
        val pct = o["percent"]?.jsonPrimitive?.content?.toFloatOrNull() ?: 0f
        val sec = o["sectionId"]?.jsonPrimitive?.content?.takeIf { it != "null" }
        lastAnchor = JsAnchor(block, frac)
        _ui.update { it.copy(percent = pct, currentSection = sec ?: it.currentSection) }
        if (args.page.isNotEmpty()) return
        saveJob?.cancel()
        saveJob = viewModelScope.launch {
            delay(600)
            c.entries.saveState(args.slug, block, frac, pct, sec)
        }
    }

    private fun onLink(l: LinkMsg) {
        when (l.kind) {
            "note" -> openFootnote(l.id, l.text)
            "entry" -> _ui.update { it.copy(sheet = Sheet.Preview(l.slug, l.frag, l.text)) }.also { loadPreview(l.slug, l.frag, l.text) }
            "supp" -> _nav.trySend(Route.Reader(args.slug, page = l.page, anchor = l.frag))
            "main" -> _nav.trySend(Route.Reader(args.slug, anchor = l.id))
            "ext" -> _external.trySend(l.href)
            "anchor" -> send(buildJsonObject { put("type", "jump"); put("anchor", l.id) })
        }
    }

    private fun openFootnote(id: String, label: String) {
        _ui.update { it.copy(sheet = Sheet.Footnote(id, label)) }
        viewModelScope.launch {
            val r = runCatching { c.entries.notes(args.slug)[id] }
            _ui.update { u ->
                val sh = u.sheet as? Sheet.Footnote ?: return@update u
                if (sh.id != id) return@update u
                u.copy(sheet = r.fold(
                    { html -> sh.copy(html = html ?: "", error = if (html == null) "Note not found." else null) },
                    { sh.copy(error = "Couldn't load the note.") },
                ))
            }
        }
    }

    fun loadPreview(slug: String, frag: String, title: String) {
        _ui.update { it.copy(sheet = Sheet.Preview(slug, frag, title)) }
        viewModelScope.launch {
            val r = runCatching { c.entries.preview(slug) }
            _ui.update { u ->
                val sh = u.sheet as? Sheet.Preview ?: return@update u
                if (sh.slug != slug) return@update u
                u.copy(sheet = r.fold(
                    { p -> sh.copy(title = p.title, text = p.text, authors = p.authors) },
                    { e -> sh.copy(error = if (e is NotFoundException) "Entry not found." else "Couldn't load the preview.") },
                ))
            }
        }
    }

    // ------------------------------------------------------------ actions
    fun showChrome(v: Boolean) = _ui.update { it.copy(chrome = v) }
    fun toggleFocus() = _ui.update { it.copy(focus = !it.focus, chrome = it.focus) }
    fun openSheet(s: Sheet?) = _ui.update { it.copy(sheet = s) }
    fun message(m: String?) = _ui.update { it.copy(message = m) }

    fun clearSelection() {
        send(buildJsonObject { put("type", "clearSelection") })
        _ui.update { it.copy(selection = null) }
    }

    fun jumpToSection(id: String) {
        send(buildJsonObject { put("type", "jump"); put("sectionId", id) })
        _ui.update { it.copy(sheet = null) }
    }

    fun jumpToAnnotation(id: String) {
        send(buildJsonObject { put("type", "jump"); put("annotationId", id) })
        _ui.update { it.copy(sheet = null) }
    }

    fun goBackToAnchor() {
        val a = _ui.value.backAnchor ?: return
        send(buildJsonObject { put("type", "restore"); put("anchor", AppJson.encodeToJsonElement(JsAnchor.serializer(), a)) })
        _ui.update { it.copy(backAnchor = null) }
    }

    fun dismissRevised() {
        _ui.update { it.copy(revisedNote = null) }
        viewModelScope.launch { c.db.entries().setRevised(args.slug, false, null) }
    }

    fun dismissBackAnchor() = _ui.update { it.copy(backAnchor = null) }

    fun toggleSectionRead(id: String) {
        val read = id !in _ui.value.read
        _ui.update { it.copy(read = if (read) it.read + id else it.read - id) }
        send(buildJsonObject { put("type", "setRead"); put("id", id); put("read", read) })
        viewModelScope.launch { c.entries.markSectionRead(args.slug, id, read) }
    }

    /** Creates a highlight (color) or passage note (color = null) from the current selection. */
    fun annotate(color: String?, note: String = "", sel: SelectionInfo? = _ui.value.selection): String? {
        val s = sel ?: return null
        val e = entry ?: return null
        val now = System.currentTimeMillis()
        val a = AnnotationEntity(
            id = UUID.randomUUID().toString(), slug = args.slug, entryTitle = e.title,
            sectionId = s.sectionId, sectionTitle = s.sectionTitle, quote = s.quote, prefix = s.prefix, suffix = s.suffix,
            start = s.start, end = s.end, color = color, note = note, entryModified = e.modified,
            createdAt = now, updatedAt = now,
        )
        _ui.update { it.copy(annotations = it.annotations + (a.id to a), selection = null) }
        viewModelScope.launch { c.library.saveAnnotation(a) }
        send(buildJsonObject { put("type", "addAnnotation"); put("a", AppJson.encodeToJsonElement(JsAnnotation.serializer(), a.toJs())) })
        return a.id
    }

    fun updateAnnotation(id: String, color: String? = null, note: String? = null, clearColor: Boolean = false) {
        val a = _ui.value.annotations[id] ?: return
        val u = a.copy(color = if (clearColor) null else color ?: a.color, note = note ?: a.note)
        _ui.update { it.copy(annotations = it.annotations + (id to u)) }
        viewModelScope.launch { c.library.saveAnnotation(u) }
        if (u.status == AnnotationStatus.OK)
            send(buildJsonObject { put("type", "updateAnnotation"); put("a", AppJson.encodeToJsonElement(JsAnnotation.serializer(), u.toJs())) })
    }

    fun deleteAnnotation(id: String) {
        _ui.update { it.copy(annotations = it.annotations - id, sheet = null) }
        viewModelScope.launch { c.library.deleteAnnotation(id) }
        send(buildJsonObject { put("type", "removeAnnotation"); put("id", id) })
    }

    fun saveEntryNote(body: String) {
        val e = entry ?: return
        viewModelScope.launch { c.library.saveEntryNote(args.slug, e.title, body) }
    }

    suspend fun entryNote(): String = c.library.entryNote(args.slug)?.body.orEmpty()

    /** Bookmarks the entry (or a section) and opens the folder picker. */
    fun bookmark(sectionId: String = "", sectionTitle: String = "") {
        val e = entry ?: return
        viewModelScope.launch {
            val id = c.library.addBookmark(args.slug, e.title, sectionId, sectionTitle, e.modified)
            _ui.update { it.copy(sheet = Sheet.Folders(id, if (sectionTitle.isNotEmpty()) sectionTitle else e.title)) }
        }
    }

    fun removeBookmark(id: Long) {
        viewModelScope.launch { c.library.deleteBookmark(id) }
        _ui.update { it.copy(sheet = null) }
        message("Bookmark removed")
    }

    fun citation(selection: SelectionInfo? = null, sectionTitle: String? = null): String {
        val e = entry
        val title = e?.title ?: _ui.value.title
        val base = Editions.citation(_ui.value.authors, title, args.slug)
        val sec = selection?.sectionTitle?.takeIf { it.isNotBlank() } ?: sectionTitle
        return when {
            selection != null -> "“${selection.text}”\n\n$base" + (sec?.let { " Section: $it." } ?: "")
            sec != null -> "$base Section: $sec."
            else -> base
        }
    }

    fun archiveUrl(a: AnnotationEntity) = Editions.archiveForVersion(args.slug, a.entryModified)

    fun startTts() {
        send(buildJsonObject { put("type", "ttsBlocks"); put("fromCurrent", true) })
        _ui.update { it.copy(sheet = Sheet.Tts) }
    }

    private fun onTtsBlock(block: Int?) {
        send(buildJsonObject { put("type", "ttsAt"); put("block", block ?: -1) })
    }

    override fun onCleared() {
        tts.release()
        lastAnchor?.let { a ->
            if (args.page.isEmpty()) c.appScope.launch { c.entries.saveState(args.slug, a.block, a.frac, _ui.value.percent, _ui.value.currentSection) }
        }
    }

    companion object {
        const val REVALIDATE_MS = 12 * 60 * 60 * 1000L
    }
}

