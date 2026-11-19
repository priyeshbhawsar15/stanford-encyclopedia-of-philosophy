package app.philosophyreader.data.backup

import android.content.Context
import android.net.Uri
import androidx.documentfile.provider.DocumentFile
import androidx.room.withTransaction
import app.philosophyreader.data.AppJson
import app.philosophyreader.data.db.AnnotationEntity
import app.philosophyreader.data.db.AppDatabase
import app.philosophyreader.data.db.BookmarkEntity
import app.philosophyreader.data.db.ConceptEntity
import app.philosophyreader.data.db.ConceptItemEntity
import app.philosophyreader.data.db.EntryNoteEntity
import app.philosophyreader.data.db.FolderEntity
import app.philosophyreader.data.db.FolderItemEntity
import app.philosophyreader.data.db.HistoryEntity
import app.philosophyreader.data.db.LookupCacheEntity
import app.philosophyreader.data.db.ReadingStateEntity
import app.philosophyreader.data.db.SearchHistoryEntity
import app.philosophyreader.data.db.SectionProgressEntity
import app.philosophyreader.data.settings.ReaderSettings
import app.philosophyreader.data.settings.SettingsStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import java.io.IOException
import java.time.LocalDate
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

/** Everything the user created. Never contains SEP article text beyond their own quoted highlights. */
@Serializable
data class Backup(
    val format: String = FORMAT,
    val version: Int = 1,
    val exportedAt: Long,
    val annotations: List<AnnotationEntity> = emptyList(),
    val entryNotes: List<EntryNoteEntity> = emptyList(),
    val folders: List<FolderEntity> = emptyList(),
    val bookmarks: List<BookmarkEntity> = emptyList(),
    val folderItems: List<FolderItemEntity> = emptyList(),
    val concepts: List<ConceptEntity> = emptyList(),
    val conceptItems: List<ConceptItemEntity> = emptyList(),
    val readingStates: List<ReadingStateEntity> = emptyList(),
    val sectionProgress: List<SectionProgressEntity> = emptyList(),
    val history: List<HistoryEntity> = emptyList(),
    val searches: List<SearchHistoryEntity> = emptyList(),
    val explanations: List<LookupCacheEntity> = emptyList(),
    val readerSettings: ReaderSettings? = null,
) {
    companion object { const val FORMAT = "philosophy-reader-backup" }
}

class BackupManager(
    private val context: Context,
    private val db: AppDatabase,
    private val settings: SettingsStore,
    private val now: () -> Long = System::currentTimeMillis,
) {
    suspend fun snapshot(): Backup = Backup(
        exportedAt = now(),
        annotations = db.annotations().all(),
        entryNotes = db.annotations().allEntryNotes(),
        folders = db.library().folders(),
        bookmarks = db.library().bookmarks(),
        folderItems = db.library().folderItems(),
        concepts = db.concepts().concepts(),
        conceptItems = db.concepts().allItems(),
        readingStates = db.reading().allStates(),
        sectionProgress = db.reading().allProgress(),
        history = db.reading().allHistory(),
        searches = db.backup().searches(),
        explanations = db.backup().aiExplanations(),
        readerSettings = settings.reader(),
    )

    suspend fun exportJson(): String = AppJson.encodeToString(Backup.serializer(), snapshot())

    suspend fun writeTo(uri: Uri) = withContext(Dispatchers.IO) {
        val json = exportJson()
        context.contentResolver.openOutputStream(uri, "wt")?.use { it.write(json.toByteArray()) }
            ?: throw IOException("Can't write to $uri")
    }

    fun parse(json: String): Backup {
        val b = AppJson.decodeFromString(Backup.serializer(), json)
        if (b.format != Backup.FORMAT) throw IOException("Not a Philosophy Reader backup")
        return b
    }

    suspend fun readFrom(uri: Uri): Backup = withContext(Dispatchers.IO) {
        val text = context.contentResolver.openInputStream(uri)?.use { it.readBytes().decodeToString() }
            ?: throw IOException("Can't read $uri")
        parse(text)
    }

    /** Replaces all user data with the backup's contents. Cached SEP entries are kept. */
    suspend fun restore(b: Backup) {
        val d = db.backup()
        db.withTransaction {
            d.clearAnnotations(); d.clearEntryNotes(); d.clearFolders(); d.clearBookmarks(); d.clearFolderItems()
            d.clearConcepts(); d.clearConceptItems(); d.clearReadingStates(); d.clearSectionProgress()
            d.clearHistory(); d.clearSearches()
            d.annotations(b.annotations); d.entryNotes(b.entryNotes); d.folders(b.folders); d.bookmarks(b.bookmarks)
            d.folderItems(b.folderItems); d.concepts(b.concepts); d.conceptItems(b.conceptItems)
            d.readingStates(b.readingStates); d.sectionProgress(b.sectionProgress); d.history(b.history)
            d.searches(b.searches); d.lookups(b.explanations)
        }
        b.readerSettings?.let { rs -> settings.updateReader { rs } }
    }

    /** Writes a dated backup into the user-picked folder and keeps only the newest [keep] copies. */
    suspend fun autoBackup(treeUri: Uri, keep: Int): String = withContext(Dispatchers.IO) {
        val dir = DocumentFile.fromTreeUri(context, treeUri) ?: throw IOException("Backup folder unavailable")
        val name = "philosophy-reader-backup-${LocalDate.now()}.json"
        dir.findFile(name)?.delete()
        val file = dir.createFile("application/json", name) ?: throw IOException("Can't create $name")
        context.contentResolver.openOutputStream(file.uri, "wt")?.use { it.write(exportJson().toByteArray()) }
        dir.listFiles()
            .filter { it.name?.startsWith("philosophy-reader-backup-") == true }
            .sortedByDescending { it.name }
            .drop(keep.coerceAtLeast(1))
            .forEach { it.delete() }
        name
    }

    suspend fun exportMarkdownZip(uri: Uri) = withContext(Dispatchers.IO) {
        val b = snapshot()
        val titles = b.bookmarks.associate { it.slug to it.title } + b.annotations.associate { it.slug to it.entryTitle } +
            b.entryNotes.associate { it.slug to it.title }
        val authors = titles.keys.associateWith { slug -> db.entries().summary(slug)?.authors?.split('\n')?.filter { it.isNotBlank() } ?: emptyList() }
        val files = MarkdownExporter.export(b, titles, authors)
        context.contentResolver.openOutputStream(uri, "wt")?.use { out ->
            ZipOutputStream(out).use { zip ->
                files.forEach { (path, content) ->
                    zip.putNextEntry(ZipEntry(path)); zip.write(content.toByteArray()); zip.closeEntry()
                }
            }
        } ?: throw IOException("Can't write to $uri")
    }
}
