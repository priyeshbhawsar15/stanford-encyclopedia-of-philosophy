package app.philosophyreader

import android.content.Context
import app.philosophyreader.data.EntryRepository
import app.philosophyreader.data.LibraryRepository
import app.philosophyreader.data.db.AppDatabase
import app.philosophyreader.data.lookup.LookupRepository
import app.philosophyreader.data.sep.SepClient
import app.philosophyreader.data.sep.SepRateLimiter
import app.philosophyreader.data.settings.SettingsStore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.Dispatchers
import okhttp3.OkHttpClient
import java.util.concurrent.TimeUnit

/** Hand-wired dependencies; one instance per process. */
class AppContainer(val context: Context) {
    val appScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    val db: AppDatabase = AppDatabase.create(context)
    val http: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(20, TimeUnit.SECONDS)
        .readTimeout(60, TimeUnit.SECONDS)
        .build()
    val sepLimiter = SepRateLimiter()
    val sep = SepClient(http, sepLimiter)
    val settings = SettingsStore(context)
    val entries = EntryRepository(db, sep, settings)
    val library = LibraryRepository(db)
    val lookup = LookupRepository(db, http, settings)
}
