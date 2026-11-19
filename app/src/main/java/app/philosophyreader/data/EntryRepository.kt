package app.philosophyreader.data

import app.philosophyreader.data.db.AppDatabase
import app.philosophyreader.data.db.ContentsEntity
import app.philosophyreader.data.db.EntryEntity
import app.philosophyreader.data.db.HistoryEntity
import app.philosophyreader.data.db.PageEntity
import app.philosophyreader.data.db.ReadingStateEntity
import app.philosophyreader.data.db.RssItemEntity
import app.philosophyreader.data.db.SearchHistoryEntity
import app.philosophyreader.data.db.SectionProgressEntity
import app.philosophyreader.data.sep.Editions
import app.philosophyreader.data.sep.EntryRef
import app.philosophyreader.data.sep.NewsItem
import app.philosophyreader.data.sep.NotFoundException
import app.philosophyreader.data.sep.RssKind
import app.philosophyreader.data.sep.SearchResult
import app.philosophyreader.data.sep.SectionInfo
import app.philosophyreader.data.sep.SepClient
import app.philosophyreader.data.sep.SepExtractor
import app.philosophyreader.data.sep.SepParsers
import app.philosophyreader.data.settings.SettingsStore
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.builtins.MapSerializer
import kotlinx.serialization.builtins.serializer
import kotlinx.serialization.json.Json

/**
 * Chronological list of new and revised entries assembled from SEP's What's New pages.
 * [next] is the archived edition whose list would be loaded next (null when there are no more).
 */
data class Chronology(val items: List<NewsItem>, val next: Editions.Edition?)

data class EntryPreview(val slug: String, val title: String, val authors: String, val text: String)

val AppJson = Json { ignoreUnknownKeys = true; encodeDefaults = true }

fun EntryEntity.sections(): List<SectionInfo> = parseSections(sectionsJson)
fun EntryEntity.authorList(): List<String> = authors.split('\n').filter { it.isNotBlank() }
fun EntryEntity.related(): List<EntryRef> =
    runCatching { AppJson.decodeFromString(ListSerializer(EntryRef.serializer()), relatedJson) }.getOrDefault(emptyList())

fun parseSections(json: String): List<SectionInfo> =
    runCatching { AppJson.decodeFromString(ListSerializer(SectionInfo.serializer()), json) }.getOrDefault(emptyList())

class EntryRepository(
    private val db: AppDatabase,
    private val client: SepClient,
    private val settings: SettingsStore,
    private val now: () -> Long = System::currentTimeMillis,
) {
    private val notesSer = MapSerializer(String.serializer(), String.serializer())

    suspend fun cached(slug: String): EntryEntity? = db.entries().get(slug)

    /** Fetches, extracts and stores the entry; keeps already-fetched notes when the version is unchanged. */
    suspend fun fetchAndStore(slug: String, background: Boolean = false): EntryEntity {
        val html = client.entry(slug, background)
        val x = SepExtractor.extract(html, slug)
        val old = db.entries().get(slug)
        val e = EntryEntity(
            slug = slug, title = x.title, authors = x.authors.joinToString("\n"), issued = x.issued,
            modified = x.modified, pubInfo = x.pubInfo, preview = x.preview, html = x.html,
            sectionsJson = AppJson.encodeToString(ListSerializer(SectionInfo.serializer()), x.sections),
            relatedJson = AppJson.encodeToString(ListSerializer(EntryRef.serializer()), x.related),
            hasNotes = x.hasNotes,
            notesJson = old?.notesJson?.takeIf { old.modified == x.modified },
            wordCount = x.sections.sumOf { it.words },
            fetchedAt = now(),
            revised = false,
            revisedNote = old?.revisedNote?.takeIf { old.revised || old.modified != x.modified },
        )
        db.entries().upsert(e)
        if (old != null && old.modified != x.modified) db.entries().deletePages(slug)
        return e
    }

    suspend fun openOrFetch(slug: String): EntryEntity = cached(slug) ?: fetchAndStore(slug)

    /** Re-fetches the entry. Returns the new version only if SEP's modified date changed. */
    suspend fun revalidate(slug: String): EntryEntity? {
        val old = cached(slug) ?: return null
        val fresh = fetchAndStore(slug)
        return if (fresh.modified != old.modified) fresh else null
    }

    suspend fun notes(slug: String): Map<String, String> {
        val e = cached(slug)
        e?.notesJson?.let { return AppJson.decodeFromString(notesSer, it) }
        val notes = SepExtractor.extractNotes(client.page(slug, "notes.html"), slug)
        if (e != null) db.entries().setNotes(slug, AppJson.encodeToString(notesSer, notes))
        return notes
    }

    suspend fun page(slug: String, page: String, force: Boolean = false): PageEntity {
        if (!force) db.entries().page(slug, page)?.takeIf { it.html.isNotEmpty() }?.let { return it }
        val x = SepExtractor.extractPage(client.page(slug, page), slug, page)
        return PageEntity(slug, page, x.title, x.html, now()).also { db.entries().upsertPage(it) }
    }

    suspend fun preview(slug: String): EntryPreview {
        val e = openOrFetch(slug)
        return EntryPreview(slug, e.title, e.authorList().let(SepExtractor::joinAuthors), e.preview)
    }

    suspend fun search(query: String): List<SearchResult> {
        val q = query.trim()
        db.index().addSearch(SearchHistoryEntity(q, now()))
        return SepParsers.searchResults(client.search(q))
    }

    suspend fun searchNoHistory(query: String): List<SearchResult> = SepParsers.searchResults(client.search(query.trim()))

    suspend fun randomSlug(): String = client.randomSlug()

    // What's New pages are not stored; the parsed list is kept in memory for this session only.
    private val newsLock = Mutex()
    private var chronology: Chronology? = null

    /** The last three months (live new.html), loaded once per session unless [force]. */
    suspend fun chronology(force: Boolean = false): Chronology = newsLock.withLock {
        chronology?.takeIf { !force }?.let { return it }
        val items = SepParsers.whatsNew(client.whatsNew()).sortedByDescending { it.date }
        Chronology(items, Editions.of(java.time.LocalDate.now())).also { chronology = it }
    }

    /**
     * Appends the next archived edition's What's New list (each covers the three months before that
     * edition was fixed). Editions without a list are skipped; after a few misses the list ends.
     */
    suspend fun loadEarlier(): Chronology = newsLock.withLock {
        val current = chronology ?: error("chronology() first")
        var edition = current.next ?: return current
        repeat(3) {
            val html = try { client.whatsNew(edition.code) } catch (_: NotFoundException) { null }
            if (html != null) {
                val seen = current.items.mapTo(HashSet()) { Triple(it.slug, it.kind, it.date) }
                val oldest = current.items.minOfOrNull { it.date }
                val more = SepParsers.whatsNew(html)
                    .filter { Triple(it.slug, it.kind, it.date) !in seen && (oldest == null || it.date <= oldest) }
                    .sortedByDescending { it.date }
                return Chronology(current.items + more, Editions.previous(edition)).also { chronology = it }
            }
            edition = Editions.previous(edition)
        }
        current.copy(next = null).also { chronology = it }
    }

    /** contents.html is refreshed at most weekly; only slug + title pairs are stored. */
    suspend fun refreshContents(force: Boolean = false, background: Boolean = false) {
        val app = settings.app()
        if (!force && db.index().contentsCount() > 0 && now() - app.contentsFetchedAt < WEEK) return
        val items = SepParsers.contents(client.contents(background))
        if (items.isEmpty()) return
        db.index().replaceContents(items.map { ContentsEntity(it.slug, it.title, it.alias) })
        settings.updateApp { it.copy(contentsFetchedAt = now()) }
    }

    /**
     * Fetches the RSS feed at most once a day and flags cached entries that were revised
     * after we fetched them. Returns the number of entries newly flagged.
     */
    suspend fun refreshRss(force: Boolean = false, background: Boolean = false): Int {
        val app = settings.app()
        if (!force && now() - app.lastRssCheck < DAY) return 0
        val items = SepParsers.rss(client.rss(background))
        db.index().replaceRss(items.map {
            RssItemEntity(it.slug, it.title, it.kind.name, it.authors, it.changes, it.summary, it.pubDateMillis)
        })
        settings.updateApp { it.copy(lastRssCheck = now()) }
        var flagged = 0
        val cached = db.entries().summaries(items.map { it.slug }).associateBy { it.slug }
        for (item in items) {
            if (item.kind != RssKind.REVISED) continue
            val e = cached[item.slug] ?: continue
            if (item.pubDateMillis > e.fetchedAt && !e.revised) {
                db.entries().setRevised(item.slug, true, item.changes?.let { "Changes to: $it" } ?: "Revised")
                flagged++
            }
        }
        return flagged
    }

    suspend fun recordOpen(e: EntryEntity) {
        db.reading().addHistory(HistoryEntity(slug = e.slug, title = e.title, openedAt = now()))
        db.library().setSavedModified(e.slug, e.modified)
    }

    /** What [forgetReading] removed, so it can be undone. */
    data class Forgotten(val state: ReadingStateEntity?, val history: List<HistoryEntity>)

    /** Takes an entry off Continue reading (forgets the reading position); optionally off History too. */
    suspend fun forgetReading(slug: String, alsoHistory: Boolean): Forgotten {
        val f = Forgotten(db.reading().state(slug), if (alsoHistory) db.reading().historyFor(slug) else emptyList())
        db.reading().deleteState(slug)
        if (alsoHistory) db.reading().deleteHistory(slug)
        return f
    }

    /** Removes an entry from History only (its reading position is kept). */
    suspend fun forgetHistory(slug: String): Forgotten =
        Forgotten(null, db.reading().historyFor(slug)).also { db.reading().deleteHistory(slug) }

    suspend fun undoForget(f: Forgotten) {
        f.state?.let { db.reading().saveState(it) }
        if (f.history.isNotEmpty()) db.reading().restoreHistory(f.history)
    }

    suspend fun saveState(slug: String, block: Int, frac: Float, percent: Float, sectionId: String?) =
        db.reading().saveState(ReadingStateEntity(slug, block, frac, percent, sectionId, now()))

    suspend fun markSectionRead(slug: String, sectionId: String, read: Boolean = true) {
        if (read) db.reading().markRead(SectionProgressEntity(slug, sectionId, now()))
        else db.reading().unmarkRead(slug, sectionId)
    }

    suspend fun cacheBytes(): Long = db.entries().cacheBytes() + db.entries().pagesBytes() + db.cache().bytes()

    /** Clears cached SEP content. Entries with annotations/bookmarks are re-fetched on next open. */
    suspend fun clearCache() {
        db.entries().clearPages(); db.cache().clearNonAi(); db.entries().deleteUnused()
    }

    companion object {
        const val DAY = 24 * 60 * 60 * 1000L
        const val WEEK = 7 * DAY
    }
}
