package app.philosophyreader.data.db

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey
import kotlinx.serialization.Serializable

/** Cached SEP entry (fetched by the device, stored only on the device). */
@Entity(tableName = "entries")
data class EntryEntity(
    @PrimaryKey val slug: String,
    val title: String,
    /** Author display names joined with '\n'. */
    val authors: String,
    val issued: String?,
    val modified: String?,
    val pubInfo: String,
    val preview: String,
    val html: String,
    val sectionsJson: String,
    val relatedJson: String,
    val hasNotes: Boolean,
    /** JSON map note-id → html, filled lazily from notes.html. */
    val notesJson: String? = null,
    val wordCount: Int,
    val fetchedAt: Long,
    val revised: Boolean = false,
    val revisedNote: String? = null,
)

/** Light projection for lists (never loads the article HTML). */
data class EntrySummary(
    val slug: String,
    val title: String,
    val authors: String,
    val modified: String?,
    val preview: String,
    val sectionsJson: String,
    val wordCount: Int,
    val revised: Boolean,
    val revisedNote: String?,
    val fetchedAt: Long,
)

@Entity(tableName = "pages", primaryKeys = ["slug", "page"])
data class PageEntity(val slug: String, val page: String, val title: String, val html: String, val fetchedAt: Long)

@Serializable
@Entity(tableName = "reading_state")
data class ReadingStateEntity(
    @PrimaryKey val slug: String,
    val block: Int,
    val frac: Float,
    val percent: Float,
    val sectionId: String?,
    val updatedAt: Long,
)

@Serializable
@Entity(tableName = "section_progress", primaryKeys = ["slug", "sectionId"])
data class SectionProgressEntity(val slug: String, val sectionId: String, val readAt: Long)

@Serializable
@Entity(tableName = "history", indices = [Index("slug"), Index("openedAt")])
data class HistoryEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val slug: String,
    val title: String,
    val openedAt: Long,
)

@Entity(tableName = "contents_index", primaryKeys = ["slug", "title"], indices = [Index("title")])
data class ContentsEntity(val slug: String, val title: String, val alias: Boolean)

@Entity(tableName = "rss_items")
data class RssItemEntity(
    @PrimaryKey val slug: String,
    val title: String,
    val kind: String,
    val authors: String,
    val changes: String?,
    val summary: String,
    val pubDate: Long,
)

@Serializable
@Entity(tableName = "search_history")
data class SearchHistoryEntity(@PrimaryKey val query: String, val at: Long)

object AnnotationStatus {
    const val OK = "ok"
    const val DETACHED = "detached"
}

/**
 * Highlight (color != null) or passage note (color == null). Anchored by a W3C-style
 * text-quote selector (quote/prefix/suffix) plus a text-position selector
 * (start/end within the section's text), the section id and the entry version.
 */
@Serializable
@Entity(tableName = "annotations", indices = [Index("slug")])
data class AnnotationEntity(
    @PrimaryKey val id: String,
    val slug: String,
    val entryTitle: String,
    val sectionId: String,
    val sectionTitle: String,
    val quote: String,
    val prefix: String,
    val suffix: String,
    val start: Int,
    val end: Int,
    val color: String?,
    val note: String,
    val entryModified: String?,
    val status: String = AnnotationStatus.OK,
    val createdAt: Long,
    val updatedAt: Long,
)

@Serializable
@Entity(tableName = "entry_notes")
data class EntryNoteEntity(@PrimaryKey val slug: String, val title: String, val body: String, val updatedAt: Long)

@Serializable
@Entity(tableName = "folders", indices = [Index("parentId")])
data class FolderEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val parentId: Long?,
    val name: String,
    val sort: Int,
    val createdAt: Long,
)

/** sectionId == "" means a bookmark on the whole entry. */
@Serializable
@Entity(tableName = "bookmarks", indices = [Index(value = ["slug", "sectionId"], unique = true)])
data class BookmarkEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val slug: String,
    val sectionId: String,
    val sectionTitle: String,
    val title: String,
    val note: String,
    val savedModified: String?,
    val createdAt: Long,
)

object ItemType {
    const val BOOKMARK = "bookmark"
    const val CONCEPT = "concept"
}

@Serializable
@Entity(tableName = "folder_items", primaryKeys = ["folderId", "itemType", "itemId"], indices = [Index(value = ["itemType", "itemId"])])
data class FolderItemEntity(val folderId: Long, val itemType: String, val itemId: Long, val sort: Int)

@Serializable
@Entity(tableName = "concepts", indices = [Index(value = ["name"], unique = true)])
data class ConceptEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val summary: String,
    val createdAt: Long,
    val updatedAt: Long,
)

object ConceptItemType {
    const val PASSAGE = "passage"
    const val DEFINITION = "definition"
    const val EXPLANATION = "explanation"
}

@Serializable
@Entity(tableName = "concept_items", indices = [Index("conceptId")])
data class ConceptItemEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val conceptId: Long,
    val type: String,
    val slug: String?,
    val entryTitle: String?,
    val sectionId: String?,
    val sectionTitle: String?,
    val annotationId: String?,
    val term: String?,
    val text: String,
    val source: String,
    val createdAt: Long,
)

@Serializable
@Entity(tableName = "lookups_cache")
data class LookupCacheEntity(@PrimaryKey val key: String, val source: String, val payload: String, val createdAt: Long)
