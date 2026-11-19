package app.philosophyreader.data.db

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Upsert
import kotlinx.coroutines.flow.Flow

@Dao
interface EntryDao {
    @Query("SELECT * FROM entries WHERE slug = :slug")
    suspend fun get(slug: String): EntryEntity?

    @Query("SELECT * FROM entries WHERE slug = :slug")
    fun observe(slug: String): Flow<EntryEntity?>

    @Query("SELECT slug, title, authors, modified, preview, sectionsJson, wordCount, revised, revisedNote, fetchedAt FROM entries WHERE slug = :slug")
    suspend fun summary(slug: String): EntrySummary?

    @Query("SELECT slug, title, authors, modified, preview, sectionsJson, wordCount, revised, revisedNote, fetchedAt FROM entries WHERE slug IN (:slugs)")
    suspend fun summaries(slugs: List<String>): List<EntrySummary>

    @Query("SELECT slug, title, authors, modified, preview, sectionsJson, wordCount, revised, revisedNote, fetchedAt FROM entries")
    fun observeSummaries(): Flow<List<EntrySummary>>

    @Query("SELECT slug FROM entries")
    suspend fun cachedSlugs(): List<String>

    @Upsert
    suspend fun upsert(e: EntryEntity)

    @Query("UPDATE entries SET notesJson = :json WHERE slug = :slug")
    suspend fun setNotes(slug: String, json: String)

    @Query("UPDATE entries SET revised = :revised, revisedNote = :note WHERE slug = :slug")
    suspend fun setRevised(slug: String, revised: Boolean, note: String?)

    @Query("SELECT COALESCE(SUM(LENGTH(html) + COALESCE(LENGTH(notesJson),0)), 0) FROM entries")
    suspend fun cacheBytes(): Long

    @Query("DELETE FROM entries")
    suspend fun clear()

    @Query("SELECT * FROM pages WHERE slug = :slug AND page = :page")
    suspend fun page(slug: String, page: String): PageEntity?

    @Upsert
    suspend fun upsertPage(p: PageEntity)

    @Query("SELECT COALESCE(SUM(LENGTH(html)), 0) FROM pages")
    suspend fun pagesBytes(): Long

    @Query("DELETE FROM pages")
    suspend fun clearPages()

    @Query("DELETE FROM pages WHERE slug = :slug")
    suspend fun deletePages(slug: String)

    /** Drops cached entries the user has no reading state, bookmark or annotation for. */
    @Query("""DELETE FROM entries WHERE slug NOT IN (SELECT slug FROM reading_state)
              AND slug NOT IN (SELECT slug FROM bookmarks) AND slug NOT IN (SELECT slug FROM annotations)""")
    suspend fun deleteUnused()
}

data class ContinueRow(
    val slug: String,
    val title: String,
    val authors: String,
    val percent: Float,
    val sectionId: String?,
    val sectionsJson: String,
    val wordCount: Int,
    val revised: Boolean,
    val updatedAt: Long,
)

data class HistoryRow(val slug: String, val title: String, val openedAt: Long, val percent: Float?)

@Dao
interface ReadingDao {
    @Query("SELECT * FROM reading_state WHERE slug = :slug")
    suspend fun state(slug: String): ReadingStateEntity?

    @Upsert
    suspend fun saveState(s: ReadingStateEntity)

    @Query("SELECT * FROM reading_state")
    suspend fun allStates(): List<ReadingStateEntity>

    @Query("SELECT * FROM reading_state")
    fun observeStates(): Flow<List<ReadingStateEntity>>

    @Query(
        """SELECT r.slug, e.title, e.authors, r.percent, r.sectionId, e.sectionsJson, e.wordCount, e.revised, r.updatedAt
           FROM reading_state r JOIN entries e ON e.slug = r.slug
           WHERE r.percent < 0.985 ORDER BY r.updatedAt DESC LIMIT :limit"""
    )
    fun continueReading(limit: Int): Flow<List<ContinueRow>>

    @Query("SELECT sectionId FROM section_progress WHERE slug = :slug")
    suspend fun readSections(slug: String): List<String>

    @Query("SELECT sectionId FROM section_progress WHERE slug = :slug")
    fun observeReadSections(slug: String): Flow<List<String>>

    @Query("SELECT * FROM section_progress")
    fun observeAllProgress(): Flow<List<SectionProgressEntity>>

    @Query("SELECT * FROM section_progress")
    suspend fun allProgress(): List<SectionProgressEntity>

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun markRead(p: SectionProgressEntity)

    @Query("DELETE FROM section_progress WHERE slug = :slug AND sectionId = :sectionId")
    suspend fun unmarkRead(slug: String, sectionId: String)

    @Insert
    suspend fun addHistory(h: HistoryEntity)

    @Query(
        """SELECT h.slug, h.title, MAX(h.openedAt) AS openedAt, r.percent AS percent
           FROM history h LEFT JOIN reading_state r ON r.slug = h.slug
           GROUP BY h.slug ORDER BY openedAt DESC LIMIT :limit"""
    )
    fun history(limit: Int): Flow<List<HistoryRow>>

    @Query("SELECT * FROM history")
    suspend fun allHistory(): List<HistoryEntity>

    @Query("DELETE FROM history")
    suspend fun clearHistory()

    @Query("DELETE FROM history WHERE slug = :slug")
    suspend fun deleteHistory(slug: String)

    @Query("SELECT * FROM history WHERE slug = :slug")
    suspend fun historyFor(slug: String): List<HistoryEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun restoreHistory(rows: List<HistoryEntity>)

    @Query("DELETE FROM reading_state WHERE slug = :slug")
    suspend fun deleteState(slug: String)
}

@Dao
interface IndexDao {
    @Query("SELECT COUNT(*) FROM contents_index")
    suspend fun contentsCount(): Int

    @Query("SELECT * FROM contents_index WHERE alias = 0 ORDER BY title COLLATE NOCASE")
    fun observeContents(): Flow<List<ContentsEntity>>

    @Query("SELECT * FROM contents_index WHERE title = :title COLLATE NOCASE LIMIT 5")
    suspend fun exactTitle(title: String): List<ContentsEntity>

    @Query("SELECT * FROM contents_index WHERE slug = :slug AND alias = 0 LIMIT 1")
    suspend fun bySlug(slug: String): ContentsEntity?

    @Query("SELECT * FROM contents_index WHERE title LIKE '%' || :q || '%' ORDER BY LENGTH(title) LIMIT :limit")
    suspend fun titleLike(q: String, limit: Int): List<ContentsEntity>

    @Transaction
    suspend fun replaceContents(items: List<ContentsEntity>) {
        clearContents(); insertContents(items)
    }

    @Query("DELETE FROM contents_index")
    suspend fun clearContents()

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertContents(items: List<ContentsEntity>)

    @Query("SELECT * FROM rss_items ORDER BY pubDate DESC")
    fun observeRss(): Flow<List<RssItemEntity>>

    @Transaction
    suspend fun replaceRss(items: List<RssItemEntity>) {
        clearRss(); insertRss(items)
    }

    @Query("DELETE FROM rss_items")
    suspend fun clearRss()

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertRss(items: List<RssItemEntity>)

    @Upsert
    suspend fun addSearch(s: SearchHistoryEntity)

    @Query("SELECT * FROM search_history ORDER BY at DESC LIMIT 12")
    fun recentSearches(): Flow<List<SearchHistoryEntity>>

    @Query("DELETE FROM search_history WHERE `query` = :q")
    suspend fun deleteSearch(q: String)

    @Query("DELETE FROM search_history")
    suspend fun clearSearches()
}

@Dao
interface AnnotationDao {
    @Query("SELECT * FROM annotations WHERE slug = :slug ORDER BY createdAt")
    suspend fun forEntry(slug: String): List<AnnotationEntity>

    @Query("SELECT * FROM annotations WHERE slug = :slug ORDER BY createdAt")
    fun observeForEntry(slug: String): Flow<List<AnnotationEntity>>

    @Query("SELECT * FROM annotations ORDER BY updatedAt DESC")
    fun observeAll(): Flow<List<AnnotationEntity>>

    @Query("SELECT * FROM annotations")
    suspend fun all(): List<AnnotationEntity>

    @Query("SELECT * FROM annotations WHERE id = :id")
    suspend fun get(id: String): AnnotationEntity?

    @Upsert
    suspend fun upsert(a: AnnotationEntity)

    @Query("UPDATE annotations SET status = :status WHERE id IN (:ids)")
    suspend fun setStatus(ids: List<String>, status: String)

    @Query("UPDATE annotations SET start = :start, `end` = :end, entryModified = :modified, status = 'ok' WHERE id = :id")
    suspend fun reanchor(id: String, start: Int, end: Int, modified: String?)

    @Query("DELETE FROM annotations WHERE id = :id")
    suspend fun delete(id: String)

    @Query("SELECT * FROM entry_notes WHERE slug = :slug")
    suspend fun entryNote(slug: String): EntryNoteEntity?

    @Query("SELECT * FROM entry_notes WHERE slug = :slug")
    fun observeEntryNote(slug: String): Flow<EntryNoteEntity?>

    @Query("SELECT * FROM entry_notes WHERE body != '' ORDER BY updatedAt DESC")
    fun observeEntryNotes(): Flow<List<EntryNoteEntity>>

    @Query("SELECT * FROM entry_notes")
    suspend fun allEntryNotes(): List<EntryNoteEntity>

    @Upsert
    suspend fun upsertEntryNote(n: EntryNoteEntity)
}

@Dao
interface LibraryDao {
    @Query("SELECT * FROM folders ORDER BY sort, name COLLATE NOCASE")
    fun observeFolders(): Flow<List<FolderEntity>>

    @Query("SELECT * FROM folders")
    suspend fun folders(): List<FolderEntity>

    @Insert
    suspend fun insertFolder(f: FolderEntity): Long

    @Query("UPDATE folders SET name = :name WHERE id = :id")
    suspend fun renameFolder(id: Long, name: String)

    @Query("UPDATE folders SET parentId = :parentId, sort = :sort WHERE id = :id")
    suspend fun moveFolder(id: Long, parentId: Long?, sort: Int)

    @Query("UPDATE folders SET sort = :sort WHERE id = :id")
    suspend fun setFolderSort(id: Long, sort: Int)

    @Query("DELETE FROM folders WHERE id IN (:ids)")
    suspend fun deleteFolders(ids: List<Long>)

    @Query("SELECT COALESCE(MAX(sort), -1) + 1 FROM folders WHERE parentId IS :parentId")
    suspend fun nextFolderSort(parentId: Long?): Int

    @Query("SELECT * FROM bookmarks ORDER BY createdAt DESC")
    fun observeBookmarks(): Flow<List<BookmarkEntity>>

    @Query("SELECT * FROM bookmarks")
    suspend fun bookmarks(): List<BookmarkEntity>

    @Query("SELECT * FROM bookmarks WHERE slug = :slug")
    fun observeBookmarksFor(slug: String): Flow<List<BookmarkEntity>>

    @Query("SELECT * FROM bookmarks WHERE slug = :slug AND sectionId = :sectionId")
    suspend fun bookmark(slug: String, sectionId: String): BookmarkEntity?

    @Query("SELECT * FROM bookmarks WHERE id = :id")
    suspend fun bookmarkById(id: Long): BookmarkEntity?

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertBookmark(b: BookmarkEntity): Long

    @Query("UPDATE bookmarks SET note = :note WHERE id = :id")
    suspend fun setBookmarkNote(id: Long, note: String)

    @Query("UPDATE bookmarks SET savedModified = :modified WHERE slug = :slug")
    suspend fun setSavedModified(slug: String, modified: String?)

    @Query("DELETE FROM bookmarks WHERE id = :id")
    suspend fun deleteBookmark(id: Long)

    @Query("SELECT * FROM folder_items ORDER BY sort")
    fun observeFolderItems(): Flow<List<FolderItemEntity>>

    @Query("SELECT * FROM folder_items")
    suspend fun folderItems(): List<FolderItemEntity>

    @Query("SELECT folderId FROM folder_items WHERE itemType = :type AND itemId = :id")
    suspend fun foldersOf(type: String, id: Long): List<Long>

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun addToFolder(i: FolderItemEntity)

    @Query("DELETE FROM folder_items WHERE folderId = :folderId AND itemType = :type AND itemId = :id")
    suspend fun removeFromFolder(folderId: Long, type: String, id: Long)

    @Query("DELETE FROM folder_items WHERE itemType = :type AND itemId = :id")
    suspend fun removeItemEverywhere(type: String, id: Long)

    @Query("DELETE FROM folder_items WHERE folderId IN (:ids)")
    suspend fun removeFolderItems(ids: List<Long>)

    @Query("SELECT COALESCE(MAX(sort), -1) + 1 FROM folder_items WHERE folderId = :folderId")
    suspend fun nextItemSort(folderId: Long): Int
}

@Dao
interface ConceptDao {
    @Query("SELECT * FROM concepts ORDER BY name COLLATE NOCASE")
    fun observeConcepts(): Flow<List<ConceptEntity>>

    @Query("SELECT * FROM concepts")
    suspend fun concepts(): List<ConceptEntity>

    @Query("SELECT * FROM concepts WHERE id = :id")
    fun observeConcept(id: Long): Flow<ConceptEntity?>

    @Query("SELECT * FROM concepts WHERE name = :name COLLATE NOCASE")
    suspend fun byName(name: String): ConceptEntity?

    @Insert
    suspend fun insert(c: ConceptEntity): Long

    @Query("UPDATE concepts SET name = :name, summary = :summary, updatedAt = :at WHERE id = :id")
    suspend fun update(id: Long, name: String, summary: String, at: Long)

    @Query("UPDATE concepts SET updatedAt = :at WHERE id = :id")
    suspend fun touch(id: Long, at: Long)

    @Query("DELETE FROM concepts WHERE id = :id")
    suspend fun delete(id: Long)

    @Query("SELECT * FROM concept_items WHERE conceptId = :id ORDER BY createdAt DESC")
    fun observeItems(id: Long): Flow<List<ConceptItemEntity>>

    @Query("SELECT * FROM concept_items ORDER BY createdAt DESC")
    fun observeAllItems(): Flow<List<ConceptItemEntity>>

    @Query("SELECT * FROM concept_items")
    suspend fun allItems(): List<ConceptItemEntity>

    @Insert
    suspend fun insertItem(i: ConceptItemEntity): Long

    @Query("DELETE FROM concept_items WHERE id = :id")
    suspend fun deleteItem(id: Long)

    @Query("DELETE FROM concept_items WHERE conceptId = :id")
    suspend fun deleteItemsOf(id: Long)

    @Query("UPDATE concept_items SET annotationId = NULL WHERE annotationId = :annotationId")
    suspend fun detachAnnotation(annotationId: String)
}

@Dao
interface CacheDao {
    @Query("SELECT * FROM lookups_cache WHERE `key` = :key")
    suspend fun get(key: String): LookupCacheEntity?

    @Upsert
    suspend fun put(e: LookupCacheEntity)

    @Query("SELECT COALESCE(SUM(LENGTH(payload)), 0) FROM lookups_cache")
    suspend fun bytes(): Long

    @Query("DELETE FROM lookups_cache WHERE source != 'claude'")
    suspend fun clearNonAi()
}

/** Bulk access used only by backup/restore. */
@Dao
interface BackupDao {
    @Query("SELECT * FROM lookups_cache WHERE source = 'claude'")
    suspend fun aiExplanations(): List<LookupCacheEntity>

    @Query("SELECT * FROM search_history")
    suspend fun searches(): List<SearchHistoryEntity>

    @Query("DELETE FROM annotations") suspend fun clearAnnotations()
    @Query("DELETE FROM entry_notes") suspend fun clearEntryNotes()
    @Query("DELETE FROM folders") suspend fun clearFolders()
    @Query("DELETE FROM bookmarks") suspend fun clearBookmarks()
    @Query("DELETE FROM folder_items") suspend fun clearFolderItems()
    @Query("DELETE FROM concepts") suspend fun clearConcepts()
    @Query("DELETE FROM concept_items") suspend fun clearConceptItems()
    @Query("DELETE FROM reading_state") suspend fun clearReadingStates()
    @Query("DELETE FROM section_progress") suspend fun clearSectionProgress()
    @Query("DELETE FROM history") suspend fun clearHistory()
    @Query("DELETE FROM search_history") suspend fun clearSearches()

    @Insert(onConflict = OnConflictStrategy.REPLACE) suspend fun annotations(x: List<AnnotationEntity>)
    @Insert(onConflict = OnConflictStrategy.REPLACE) suspend fun entryNotes(x: List<EntryNoteEntity>)
    @Insert(onConflict = OnConflictStrategy.REPLACE) suspend fun folders(x: List<FolderEntity>)
    @Insert(onConflict = OnConflictStrategy.REPLACE) suspend fun bookmarks(x: List<BookmarkEntity>)
    @Insert(onConflict = OnConflictStrategy.REPLACE) suspend fun folderItems(x: List<FolderItemEntity>)
    @Insert(onConflict = OnConflictStrategy.REPLACE) suspend fun concepts(x: List<ConceptEntity>)
    @Insert(onConflict = OnConflictStrategy.REPLACE) suspend fun conceptItems(x: List<ConceptItemEntity>)
    @Insert(onConflict = OnConflictStrategy.REPLACE) suspend fun readingStates(x: List<ReadingStateEntity>)
    @Insert(onConflict = OnConflictStrategy.REPLACE) suspend fun sectionProgress(x: List<SectionProgressEntity>)
    @Insert(onConflict = OnConflictStrategy.REPLACE) suspend fun history(x: List<HistoryEntity>)
    @Insert(onConflict = OnConflictStrategy.REPLACE) suspend fun searches(x: List<SearchHistoryEntity>)
    @Insert(onConflict = OnConflictStrategy.REPLACE) suspend fun lookups(x: List<LookupCacheEntity>)
}
