package app.philosophyreader.data.backup

import app.philosophyreader.data.db.AnnotationEntity
import app.philosophyreader.data.db.BookmarkEntity
import app.philosophyreader.data.db.ConceptEntity
import app.philosophyreader.data.db.ConceptItemEntity
import app.philosophyreader.data.db.EntryNoteEntity
import app.philosophyreader.data.db.FolderEntity
import app.philosophyreader.data.db.FolderItemEntity
import app.philosophyreader.data.db.ItemType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class MarkdownExporterTest {
    private val b = Backup(
        exportedAt = 0,
        annotations = listOf(AnnotationEntity("a1", "frege", "Gottlob Frege", "FreLif", "1. Life", "the  first\npredicate calculus", "", "", 0, 10, "yellow", "Key claim", "2026-08-01", "ok", 0, 0)),
        entryNotes = listOf(EntryNoteEntity("frege", "Gottlob Frege", "Read with Russell.", 0)),
        folders = listOf(FolderEntity(1, null, "Logic", 0, 0), FolderEntity(2, 1, "Week 1", 0, 0)),
        bookmarks = listOf(BookmarkEntity(5, "frege", "", "", "Gottlob Frege", "", "2026-08-01", 0)),
        folderItems = listOf(FolderItemEntity(2, ItemType.BOOKMARK, 5, 0), FolderItemEntity(1, ItemType.CONCEPT, 9, 0)),
        concepts = listOf(ConceptEntity(9, "Sense/reference", "Frege's distinction.", 0, 0)),
        conceptItems = listOf(ConceptItemEntity(1, 9, "passage", "frege", "Gottlob Frege", "FreLif", "1. Life", "a1", null, "sense", "", 0)),
    )

    @Test fun entryFileHasFrontmatterNotesAndHighlights() {
        val files = MarkdownExporter.export(b, mapOf("frege" to "Gottlob Frege"), mapOf("frege" to listOf("Edward N. Zalta")))
        val md = files.getValue("entries/frege.md")
        assertTrue(md.startsWith("---\ntitle: \"Gottlob Frege\"\nslug: frege\nurl: https://plato.stanford.edu/entries/frege/\nauthors: [\"Edward N. Zalta\"]\nfolders: [\"Logic / Week 1\"]\n---"))
        assertTrue(md.contains("## My notes\n\nRead with Russell."))
        assertTrue(md.contains("### 1. Life\n\n> the first predicate calculus\n>\n> — yellow\n\nKey claim"))
    }

    @Test fun conceptFileListsItemsAndFolders() {
        val md = MarkdownExporter.export(b, emptyMap(), emptyMap()).getValue("concepts/sense-reference.md")
        assertTrue(md.contains("type: concept\nfolders: [\"Logic\"]"))
        assertTrue(md.contains("## Passages\n\n> sense\n>\n> — [Gottlob Frege](https://plato.stanford.edu/entries/frege/), 1. Life"))
        assertEquals(2, MarkdownExporter.export(b, emptyMap(), emptyMap()).size)
    }
}
