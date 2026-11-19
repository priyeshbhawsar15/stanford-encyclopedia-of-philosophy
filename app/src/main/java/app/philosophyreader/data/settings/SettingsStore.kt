package app.philosophyreader.data.settings

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/** Everything the reader web app needs to lay out text. Sent to JS as-is. */
@Serializable
data class ReaderSettings(
    /** light | sepia | dark | amoled | custom | system */
    val theme: String = "light",
    /** Theme used for "system" when the system is dark: dark | amoled */
    val systemDark: String = "dark",
    val font: String = "Literata",
    val size: Int = 18,
    val lineHeight: Float = 1.65f,
    val paraSpacing: Float = 1.0f,
    val margin: Int = 22,
    /** Max line width in em; 0 = no limit. */
    val maxWidth: Int = 38,
    /** left | justify */
    val align: String = "left",
    val hyphenate: Boolean = true,
    val customBg: String = "#FFFFFF",
    val customInk: String = "#222222",
    val showRail: Boolean = true,
    val ttsRate: Float = 1.0f,
)

@Serializable
data class AppSettings(
    val model: String = DEFAULT_MODEL,
    val apiKeyEnc: String = "",
    val autoBackupUri: String = "",
    val autoBackupKeep: Int = 7,
    val lastRssCheck: Long = 0,
    val contentsFetchedAt: Long = 0,
    val lastAutoBackup: Long = 0,
) {
    companion object { const val DEFAULT_MODEL = "claude-opus-5-5" }
}

private val Context.dataStore: DataStore<Preferences> by preferencesDataStore("settings")

class SettingsStore(private val context: Context) {
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }
    private val readerKey = stringPreferencesKey("reader")
    private val appKey = stringPreferencesKey("app")

    val reader: Flow<ReaderSettings> = context.dataStore.data.map { p ->
        p[readerKey]?.let { runCatching { json.decodeFromString<ReaderSettings>(it) }.getOrNull() } ?: ReaderSettings()
    }
    val app: Flow<AppSettings> = context.dataStore.data.map { p ->
        p[appKey]?.let { runCatching { json.decodeFromString<AppSettings>(it) }.getOrNull() } ?: AppSettings()
    }

    suspend fun reader(): ReaderSettings = reader.first()
    suspend fun app(): AppSettings = app.first()

    suspend fun updateReader(f: (ReaderSettings) -> ReaderSettings) {
        context.dataStore.edit { p ->
            val cur = p[readerKey]?.let { runCatching { json.decodeFromString<ReaderSettings>(it) }.getOrNull() } ?: ReaderSettings()
            p[readerKey] = json.encodeToString(f(cur))
        }
    }

    suspend fun updateApp(f: (AppSettings) -> AppSettings) {
        context.dataStore.edit { p ->
            val cur = p[appKey]?.let { runCatching { json.decodeFromString<AppSettings>(it) }.getOrNull() } ?: AppSettings()
            p[appKey] = json.encodeToString(f(cur))
        }
    }

    fun readerJson(s: ReaderSettings): String = json.encodeToString(s)
}
