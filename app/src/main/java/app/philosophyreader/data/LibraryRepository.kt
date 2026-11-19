package app.philosophyreader.data

import androidx.room.withTransaction
import app.philosophyreader.data.db.AnnotationEntity
import app.philosophyreader.data.db.AppDatabase
import app.philosophyreader.data.db.BookmarkEntity
import app.philosophyreader.data.db.ConceptEntity
import app.philosophyreader.data.db.ConceptItemEntity
import app.philosophyreader.data.db.EntryNoteEntity
import app.philosophyreader.data.db.FolderEntity
import app.philosophyreader.data.db.FolderItemEntity
import app.philosophyreader.data.db.ItemType

/** All user-created data: annotations, entry notes, bookmarks, folders, concepts. */
class LibraryRepository(private val db: AppDatabase, private val now: () -> Long = System::currentTimeMillis) {

    // ------------------------------------------------------------ annotations
    suspend fun saveAnnotation(a: AnnotationEntity) = db.annotations().upsert(a.copy(updatedAt = now()))
    suspend fun annotation(id: String) = db.annotations().get(id)
    suspend fun annotations(slug: String) = db.annotations().forEntry(slug)

    suspend fun deleteAnnotation(id: String) = db.withTransaction {
        db.concepts().detachAnnotation(id)
        db.annotations().delete(id)
    }

    suspend fun entryNote(slug: String) = db.annotations().entryNote(slug)
    suspend fun saveEntryNote(slug: String, title: String, body: String) =
        db.annotations().upsertEntryNote(EntryNoteEntity(slug, title, body, now()))

    // -------------------------------------------------------------- bookmarks
    suspend fun bookmark(slug: String, sectionId: String = "") = db.library().bookmark(slug, sectionId)

    /** Creates the bookmark (Unfiled) if missing; returns its id. */
    suspend fun addBookmark(slug: String, title: String, sectionId: String = "", sectionTitle: String = "", modified: String?): Long {
        db.library().bookmark(slug, sectionId)?.let { return it.id }
        val id = db.library().insertBookmark(BookmarkEntity(0, slug, sectionId, sectionTitle, title, "", modified, now()))
        return if (id > 0) id else db.library().bookmark(slug, sectionId)!!.id
    }

    suspend fun deleteBookmark(id: Long) = db.withTransaction {
        db.library().removeItemEverywhere(ItemType.BOOKMARK, id)
        db.library().deleteBookmark(id)
    }

    suspend fun setBookmarkNote(id: Long, note: String) = db.library().setBookmarkNote(id, note)

    suspend fun foldersOf(type: String, id: Long): Set<Long> = db.library().foldersOf(type, id).toSet()

    /** Replaces the item's folder memberships with [folderIds] (empty = Unfiled). */
    suspend fun setFolders(type: String, id: Long, folderIds: Set<Long>) = db.withTransaction {
        val current = db.library().foldersOf(type, id).toSet()
        (current - folderIds).forEach { db.library().removeFromFolder(it, type, id) }
        (folderIds - current).forEach { f -> db.library().addToFolder(FolderItemEntity(f, type, id, db.library().nextItemSort(f))) }
    }

    suspend fun removeFromFolder(folderId: Long, type: String, id: Long) = db.library().removeFromFolder(folderId, type, id)

    // ---------------------------------------------------------------- folders
    suspend fun createFolder(name: String, parentId: Long?): Long =
        db.library().insertFolder(FolderEntity(0, parentId, name.trim(), db.library().nextFolderSort(parentId), now()))

    suspend fun renameFolder(id: Long, name: String) = db.library().renameFolder(id, name.trim())

    /** Moves a folder under [newParent] (null = top level). Refuses moves into its own subtree. */
    suspend fun moveFolder(id: Long, newParent: Long?): Boolean = db.withTransaction {
        val all = db.library().folders()
        if (!FolderTree.canMove(all, id, newParent)) return@withTransaction false
        db.library().moveFolder(id, newParent, db.library().nextFolderSort(newParent))
        true
    }

    /** Swaps a folder with its previous/next sibling. */
    suspend fun reorderFolder(id: Long, delta: Int) = db.withTransaction {
        val all = db.library().folders()
        val me = all.firstOrNull { it.id == id } ?: return@withTransaction
        val siblings = all.filter { it.parentId == me.parentId }.sortedWith(compareBy({ it.sort }, { it.name.lowercase() }))
        val i = siblings.indexOfFirst { it.id == id }
        val j = (i + delta).coerceIn(0, siblings.lastIndex)
        if (i == j) return@withTransaction
        val reordered = siblings.toMutableList().apply { add(j, removeAt(i)) }
        reordered.forEachIndexed { k, f -> db.library().setFolderSort(f.id, k) }
    }

    /** Deletes the folder and its subfolders. Items are never deleted; they just leave these folders. */
    suspend fun deleteFolder(id: Long) = db.withTransaction {
        val ids = FolderTree.descendants(db.library().folders(), id).toList()
        db.library().removeFolderItems(ids)
        db.library().deleteFolders(ids)
    }

    // --------------------------------------------------------------- concepts
    suspend fun createConcept(name: String, summary: String = ""): Long {
        db.concepts().byName(name.trim())?.let { return it.id }
        return db.concepts().insert(ConceptEntity(0, name.trim(), summary, now(), now()))
    }

    suspend fun updateConcept(id: Long, name: String, summary: String) = db.concepts().update(id, name.trim(), summary, now())

    suspend fun deleteConcept(id: Long) = db.withTransaction {
        db.library().removeItemEverywhere(ItemType.CONCEPT, id)
        db.concepts().deleteItemsOf(id)
        db.concepts().delete(id)
    }

    suspend fun addConceptItem(item: ConceptItemEntity): Long {
        val id = db.concepts().insertItem(item.copy(createdAt = now()))
        db.concepts().touch(item.conceptId, now())
        return id
    }

    suspend fun deleteConceptItem(id: Long) = db.concepts().deleteItem(id)
}
