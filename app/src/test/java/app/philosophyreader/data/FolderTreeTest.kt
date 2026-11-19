package app.philosophyreader.data

import app.philosophyreader.data.db.BookmarkEntity
import app.philosophyreader.data.db.FolderEntity
import app.philosophyreader.data.db.FolderItemEntity
import app.philosophyreader.data.db.ItemType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class FolderTreeTest {
    private fun f(id: Long, parent: Long?, name: String, sort: Int = 0) = FolderEntity(id, parent, name, sort, 0)
    private fun b(id: Long, slug: String, sec: String = "") = BookmarkEntity(id, slug, sec, "", slug, "", "2026-01-01", 0)
    private fun item(folder: Long, id: Long, type: String = ItemType.BOOKMARK) = FolderItemEntity(folder, type, id, 0)

    private val folders = listOf(f(1, null, "Ethics 101"), f(2, 1, "Week 3"), f(3, 1, "Week 4", 1), f(4, null, "Thesis"))
    private val bookmarks = listOf(b(10, "kant-moral"), b(11, "kant-moral", "CatImp"), b(12, "consequentialism"), b(13, "frege"), b(14, "plato"))
    private val items = listOf(item(2, 10), item(2, 11), item(2, 12), item(4, 12), item(4, 13), item(1, 7, ItemType.CONCEPT))

    @Test fun buildsNestedTreeSortedWithRecursiveStats() {
        val tree = FolderTree.build(folders, items, bookmarks, isRead = { it == "consequentialism" }, isRevised = { it.slug == "kant-moral" })
        assertEquals(listOf("Ethics 101", "Thesis"), tree.map { it.folder.name })
        val ethics = tree[0]
        assertEquals(listOf("Week 3", "Week 4"), ethics.children.map { it.folder.name })
        assertEquals(listOf(7L), ethics.conceptIds)
        // 2 entries (kant-moral with its section bookmark counts once) + 1 concept
        assertEquals(FolderStats(items = 3, entries = 2, read = 1, revised = true), ethics.stats)
        assertEquals(FolderStats(items = 2, entries = 2, read = 1, revised = false), tree[1].stats)
    }

    @Test fun itemCanBeInSeveralFolders() {
        val tree = FolderTree.build(folders, items, bookmarks, { false }, { false })
        val week3 = tree[0].children[0]
        assertTrue(week3.bookmarks.any { it.id == 12L })
        assertTrue(tree[1].bookmarks.any { it.id == 12L })
    }

    @Test fun unfiledHoldsBookmarksInNoFolder() {
        assertEquals(listOf(14L), FolderTree.unfiled(bookmarks, items).map { it.id })
    }

    @Test fun descendantsAndCycleSafeMoves() {
        assertEquals(setOf(1L, 2L, 3L), FolderTree.descendants(folders, 1))
        assertFalse(FolderTree.canMove(folders, 1, 2))
        assertFalse(FolderTree.canMove(folders, 1, 1))
        assertTrue(FolderTree.canMove(folders, 2, 4))
        assertTrue(FolderTree.canMove(folders, 2, null))
    }
}
