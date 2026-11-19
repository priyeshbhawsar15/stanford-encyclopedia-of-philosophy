package app.philosophyreader

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import app.philosophyreader.data.EntryRepository
import app.philosophyreader.data.FolderTree
import app.philosophyreader.data.LibraryRepository
import app.philosophyreader.data.backup.BackupManager
import app.philosophyreader.data.db.AppDatabase
import app.philosophyreader.data.db.ItemType
import app.philosophyreader.data.sep.SepClient
import app.philosophyreader.data.sep.SepRateLimiter
import app.philosophyreader.data.settings.SettingsStore
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import okhttp3.OkHttpClient
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter

@RunWith(AndroidJUnit4::class)
class RepositoryTest {
    private val ctx = InstrumentationRegistry.getInstrumentation().targetContext
    private lateinit var db: AppDatabase
    private lateinit var lib: LibraryRepository
    private lateinit var server: MockWebServer
    private var now = 1_000_000L

    @Before fun setUp() {
        db = AppDatabase.create(ctx, inMemory = true)
        lib = LibraryRepository(db) { now }
        server = MockWebServer().also { it.start() }
    }

    @After fun tearDown() { db.close(); server.close() }

    private fun entryHtml(modified: String, extra: String = "") = """
        <html><head><meta name="citation_title" content="Test Entry"/><meta name="citation_author" content="Hale, Miriam"/>
        <meta name="DCTERMS.modified" content="$modified"/></head><body><div id="aueditable"><h1>Test Entry</h1>
        <div id="pubinfo"><em>First published 2001</em></div><div id="preamble"><p>Opening paragraph $extra.</p></div>
        <div id="main-text"><h2 id="One">1. One</h2><p>Body text of section one.</p></div></div></body></html>"""

    private fun repo(): EntryRepository {
        val client = SepClient(OkHttpClient(), SepRateLimiter(0), server.url("").toString().trimEnd('/'))
        return EntryRepository(db, client, SettingsStore(ctx)) { now }
    }

    @Test fun rssFlagsCachedEntryAsRevisedAndRevalidateFetchesNewVersion() = runTest {
        val r = repo()
        server.enqueue(MockResponse.Builder().body(entryHtml("2026-03-02")).build())
        val e = r.fetchAndStore("test-entry")
        assertEquals("2026-03-02", e.modified)
        assertFalse(e.revised)

        val pub = ZonedDateTime.now().format(DateTimeFormatter.RFC_1123_DATE_TIME)
        now = 2_000_000L
        server.enqueue(MockResponse.Builder().body("""<rss><channel><item><title>Test Entry</title>
            <link>https://plato.stanford.edu/entries/test-entry/</link>
            <description>[Revised entry by Miriam Hale on today. Changes to: Main text]
             Summary.</description><pubDate>$pub</pubDate></item></channel></rss>""").build())
        assertEquals(1, r.refreshRss(force = true))
        val flagged = db.entries().get("test-entry")!!
        assertTrue(flagged.revised)
        assertEquals("Changes to: Main text", flagged.revisedNote)
        assertEquals(1, db.index().observeRss().first().size)

        server.enqueue(MockResponse.Builder().body(entryHtml("2026-11-01", "revised")).build())
        val fresh = r.revalidate("test-entry")
        assertNotNull(fresh)
        assertEquals("2026-11-01", fresh!!.modified)
        assertFalse(db.entries().get("test-entry")!!.revised)

        server.enqueue(MockResponse.Builder().body(entryHtml("2026-11-01", "revised")).build())
        assertNull("unchanged version is not reported", r.revalidate("test-entry"))
    }

    @Test fun deletingFolderKeepsItemsAndRemovesSubfolders() = runTest {
        val ethics = lib.createFolder("Ethics", null)
        val week = lib.createFolder("Week 3", ethics)
        val thesis = lib.createFolder("Thesis", null)
        val b1 = lib.addBookmark("kant-moral", "Kant", modified = "2026-01-01")
        val b2 = lib.addBookmark("frege", "Frege", modified = "2026-01-01")
        lib.setFolders(ItemType.BOOKMARK, b1, setOf(week, thesis))   // in two folders
        lib.setFolders(ItemType.BOOKMARK, b2, setOf(week))
        assertEquals(setOf(week, thesis), lib.foldersOf(ItemType.BOOKMARK, b1))

        assertFalse("can't move into own subtree", lib.moveFolder(ethics, week))
        assertTrue(lib.moveFolder(thesis, ethics))

        lib.deleteFolder(ethics)   // deletes Ethics, Week 3 and (moved) Thesis
        assertTrue(db.library().folders().isEmpty())
        val bms = db.library().bookmarks()
        assertEquals(2, bms.size)
        assertEquals(bms.map { it.id }.toSet(), FolderTree.unfiled(bms, db.library().folderItems()).map { it.id }.toSet())
    }

    @Test fun bookmarkingTwiceReturnsSameBookmarkAndSectionBookmarksAreSeparate() = runTest {
        val a = lib.addBookmark("frege", "Frege", modified = null)
        val b = lib.addBookmark("frege", "Frege", modified = null)
        val s = lib.addBookmark("frege", "Frege", "FreLif", "1. Life", null)
        assertEquals(a, b)
        assertTrue(s != a)
        lib.deleteBookmark(a)
        assertNull(lib.bookmark("frege"))
        assertNotNull(lib.bookmark("frege", "FreLif"))
    }

    @Test fun conceptsDeduplicateByNameAndCleanUpOnDelete() = runTest {
        val id = lib.createConcept("Supervenience")
        assertEquals(id, lib.createConcept("supervenience "))
        val f = lib.createFolder("Metaphysics", null)
        lib.setFolders(ItemType.CONCEPT, id, setOf(f))
        lib.deleteConcept(id)
        assertTrue(db.concepts().concepts().isEmpty())
        assertTrue(db.library().folderItems().isEmpty())
    }

    @Test fun backupRoundTripRestoresEverything() = runTest {
        val f = lib.createFolder("Logic", null)
        val b = lib.addBookmark("frege", "Frege", modified = null)
        lib.setFolders(ItemType.BOOKMARK, b, setOf(f))
        lib.createConcept("Sense")
        lib.saveEntryNote("frege", "Frege", "Read with Russell")
        val mgr = BackupManager(ctx, db, SettingsStore(ctx)) { now }
        val json = mgr.exportJson()

        val other = AppDatabase.create(ctx, inMemory = true)
        try {
            BackupManager(ctx, other, SettingsStore(ctx)).restore(mgr.parse(json))
            assertEquals(1, other.library().folders().size)
            assertEquals(1, other.library().folderItems().size)
            assertEquals("Read with Russell", other.annotations().entryNote("frege")!!.body)
            assertEquals(listOf("Sense"), other.concepts().concepts().map { it.name })
        } finally { other.close() }
    }
}
