package app.philosophyreader.data.db

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase

@Database(
    entities = [
        EntryEntity::class, PageEntity::class, ReadingStateEntity::class, SectionProgressEntity::class,
        HistoryEntity::class, ContentsEntity::class, RssItemEntity::class, SearchHistoryEntity::class,
        AnnotationEntity::class, EntryNoteEntity::class, FolderEntity::class, BookmarkEntity::class,
        FolderItemEntity::class, ConceptEntity::class, ConceptItemEntity::class, LookupCacheEntity::class,
    ],
    version = 1,
    exportSchema = true,
)
abstract class AppDatabase : RoomDatabase() {
    abstract fun entries(): EntryDao
    abstract fun reading(): ReadingDao
    abstract fun index(): IndexDao
    abstract fun annotations(): AnnotationDao
    abstract fun library(): LibraryDao
    abstract fun concepts(): ConceptDao
    abstract fun cache(): CacheDao
    abstract fun backup(): BackupDao

    companion object {
        fun create(context: Context, inMemory: Boolean = false): AppDatabase =
            (if (inMemory) Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java)
            else Room.databaseBuilder(context, AppDatabase::class.java, "reader.db"))
                .build()
    }
}
