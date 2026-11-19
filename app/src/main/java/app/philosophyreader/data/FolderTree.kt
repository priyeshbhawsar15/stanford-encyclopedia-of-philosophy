package app.philosophyreader.data

import app.philosophyreader.data.db.BookmarkEntity
import app.philosophyreader.data.db.FolderEntity
import app.philosophyreader.data.db.FolderItemEntity
import app.philosophyreader.data.db.ItemType

data class FolderStats(val items: Int, val entries: Int, val read: Int, val revised: Boolean)

data class FolderNode(
    val folder: FolderEntity,
    val children: List<FolderNode>,
    val bookmarks: List<BookmarkEntity>,
    val conceptIds: List<Long>,
    val stats: FolderStats,
)

/** Folders are collections, not locations: an item may sit in many folders. */
object FolderTree {
    fun build(
        folders: List<FolderEntity>,
        items: List<FolderItemEntity>,
        bookmarks: List<BookmarkEntity>,
        isRead: (slug: String) -> Boolean,
        isRevised: (BookmarkEntity) -> Boolean,
    ): List<FolderNode> {
        val byParent = folders.groupBy { it.parentId }
        val byId = bookmarks.associateBy { it.id }
        val itemsByFolder = items.groupBy { it.folderId }

        fun node(f: FolderEntity): FolderNode {
            val children = (byParent[f.id] ?: emptyList()).sortedWith(compareBy({ it.sort }, { it.name.lowercase() })).map(::node)
            val own = itemsByFolder[f.id] ?: emptyList()
            val bms = own.filter { it.itemType == ItemType.BOOKMARK }.sortedBy { it.sort }.mapNotNull { byId[it.itemId] }
            val concepts = own.filter { it.itemType == ItemType.CONCEPT }.sortedBy { it.sort }.map { it.itemId }
            val allBms = mutableSetOf<BookmarkEntity>()
            val allConcepts = mutableSetOf<Long>()
            fun collect(n: FolderNode) { allBms += n.bookmarks; allConcepts += n.conceptIds; n.children.forEach(::collect) }
            allBms += bms; allConcepts += concepts; children.forEach(::collect)
            val slugs = allBms.map { it.slug }.toSet()
            val stats = FolderStats(
                items = slugs.size + allConcepts.size,
                entries = slugs.size,
                read = slugs.count(isRead),
                revised = allBms.any(isRevised),
            )
            return FolderNode(f, children, bms, concepts, stats)
        }
        return (byParent[null] ?: emptyList()).sortedWith(compareBy({ it.sort }, { it.name.lowercase() })).map(::node)
    }

    fun unfiled(bookmarks: List<BookmarkEntity>, items: List<FolderItemEntity>): List<BookmarkEntity> {
        val filed = items.filter { it.itemType == ItemType.BOOKMARK }.map { it.itemId }.toSet()
        return bookmarks.filter { it.id !in filed }
    }

    fun descendants(folders: List<FolderEntity>, id: Long): Set<Long> {
        val byParent = folders.groupBy { it.parentId }
        val out = mutableSetOf<Long>()
        fun walk(x: Long) { if (out.add(x)) byParent[x]?.forEach { walk(it.id) } }
        walk(id)
        return out
    }

    fun canMove(folders: List<FolderEntity>, id: Long, newParent: Long?): Boolean =
        newParent == null || newParent !in descendants(folders, id)

    /** "Ethics 101 / Week 3" style path for pickers. */
    fun path(folders: List<FolderEntity>, id: Long): String {
        val byId = folders.associateBy { it.id }
        val parts = mutableListOf<String>()
        var cur = byId[id]
        var guard = 0
        while (cur != null && guard++ < 64) { parts += cur.name; cur = cur.parentId?.let(byId::get) }
        return parts.reversed().joinToString(" / ")
    }
}
