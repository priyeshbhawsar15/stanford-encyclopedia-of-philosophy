package app.philosophyreader.ui.settings

import android.content.Intent
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.philosophyreader.AppContainer
import app.philosophyreader.BuildConfig
import app.philosophyreader.data.backup.Backup
import app.philosophyreader.data.backup.BackupManager
import app.philosophyreader.data.settings.AppSettings
import app.philosophyreader.data.settings.KeyVault
import app.philosophyreader.reader.TextSettingsSheet
import app.philosophyreader.ui.Nav
import app.philosophyreader.ui.components.Chip
import app.philosophyreader.ui.components.ContentWidth
import app.philosophyreader.ui.components.Hairline
import app.philosophyreader.ui.components.SectionLabel
import app.philosophyreader.ui.components.relativeTime
import app.philosophyreader.ui.theme.PhilTheme
import kotlinx.coroutines.launch
import java.time.LocalDate

@Composable
fun SettingsScreen(container: AppContainer, nav: Nav) {
    val c = PhilTheme.colors
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val app by container.settings.app.collectAsStateWithLifecycle(initialValue = AppSettings())
    val backup = remember { BackupManager(context, container.db, container.settings) }
    var textSheet by remember { mutableStateOf(false) }
    var status by remember { mutableStateOf<String?>(null) }
    var pendingRestore by remember { mutableStateOf<Backup?>(null) }
    var confirmClear by remember { mutableStateOf(false) }
    var cacheBytes by remember { mutableStateOf<Long?>(null) }
    var keyInput by remember { mutableStateOf("") }
    var modelInput by remember(app.model) { mutableStateOf(app.model) }
    LaunchedEffect(Unit) { cacheBytes = container.entries.cacheBytes() }
    val hasKey = app.apiKeyEnc.isNotBlank()

    val exportLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
        uri ?: return@rememberLauncherForActivityResult
        scope.launch { status = runCatching { backup.writeTo(uri) }.fold({ "Backup saved." }, { "Backup failed: ${it.message}" }) }
    }
    val restoreLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        uri ?: return@rememberLauncherForActivityResult
        scope.launch { runCatching { backup.readFrom(uri) }.onSuccess { pendingRestore = it }.onFailure { status = "Not a valid backup file." } }
    }
    val markdownLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/zip")) { uri ->
        uri ?: return@rememberLauncherForActivityResult
        scope.launch { status = runCatching { backup.exportMarkdownZip(uri) }.fold({ "Markdown export saved." }, { "Export failed: ${it.message}" }) }
    }
    val folderLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri: Uri? ->
        uri ?: return@rememberLauncherForActivityResult
        context.contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION)
        scope.launch {
            container.settings.updateApp { it.copy(autoBackupUri = uri.toString()) }
            status = runCatching { backup.autoBackup(uri, app.autoBackupKeep) }.fold({ "Auto-backup on. First backup written: $it" }, { "Couldn't write to that folder." })
            container.settings.updateApp { it.copy(lastAutoBackup = System.currentTimeMillis()) }
        }
    }

    ContentWidth(modifier = Modifier.windowInsetsPadding(WindowInsets.safeDrawing)) {
        Column(Modifier.fillMaxSize()) {
            Row(Modifier.fillMaxWidth().padding(4.dp), verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = nav.back) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back", tint = c.ink) }
                Text("Settings", fontFamily = PhilTheme.serif, fontSize = 24.sp, fontWeight = FontWeight.SemiBold, color = c.ink)
            }
            Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
                status?.let { Text(it, color = c.accent, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(horizontal = 20.dp, vertical = 6.dp)) }

                SectionLabel("Reading")
                Row_("Text, theme and layout", "Font, size, spacing, margins, Light / Sepia / Dark / AMOLED") { textSheet = true }

                SectionLabel("Explain with Claude")
                Text(
                    if (hasKey) "An API key is saved (encrypted on this device)." else "Add your Anthropic API key to explain terms in context. Only the term, its paragraph and headings are sent.",
                    style = MaterialTheme.typography.bodyMedium, color = c.ink2, modifier = Modifier.padding(horizontal = 20.dp),
                )
                OutlinedTextField(
                    keyInput, { keyInput = it }, singleLine = true, label = { Text(if (hasKey) "Replace API key" else "API key") },
                    visualTransformation = PasswordVisualTransformation(), keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 6.dp),
                )
                Row(Modifier.padding(horizontal = 12.dp)) {
                    TextButton(enabled = keyInput.isNotBlank(), onClick = {
                        val enc = KeyVault.encrypt(keyInput.trim()); keyInput = ""
                        scope.launch { container.settings.updateApp { it.copy(apiKeyEnc = enc) }; status = "API key saved." }
                    }) { Text("Save key") }
                    if (hasKey) TextButton(onClick = { scope.launch { container.settings.updateApp { it.copy(apiKeyEnc = "") }; status = "API key removed." } }) {
                        Text("Remove key", color = MaterialTheme.colorScheme.error)
                    }
                }
                OutlinedTextField(modelInput, { modelInput = it }, singleLine = true, label = { Text("Model") },
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 6.dp))
                Row(Modifier.padding(horizontal = 12.dp)) {
                    TextButton(enabled = modelInput.isNotBlank() && modelInput != app.model, onClick = {
                        scope.launch { container.settings.updateApp { it.copy(model = modelInput.trim()) }; status = "Model set to ${modelInput.trim()}." }
                    }) { Text("Save model") }
                    TextButton(onClick = { modelInput = AppSettings.DEFAULT_MODEL; scope.launch { container.settings.updateApp { it.copy(model = AppSettings.DEFAULT_MODEL) } } }) { Text("Reset") }
                }

                SectionLabel("Backup")
                Row_("Export backup", "All highlights, notes, bookmarks, folders, concepts and progress, as one JSON file") {
                    exportLauncher.launch("philosophy-reader-backup-${LocalDate.now()}.json")
                }
                Row_("Restore from backup", "Replaces your current data") { restoreLauncher.launch(arrayOf("application/json", "text/plain", "*/*")) }
                Row_(
                    if (app.autoBackupUri.isBlank()) "Turn on daily auto-backup" else "Auto-backup folder",
                    if (app.autoBackupUri.isBlank()) "Pick a folder (for example one synced by Drive or Syncthing)"
                    else "On · keeps ${app.autoBackupKeep} copies" + (if (app.lastAutoBackup > 0) " · last ${relativeTime(app.lastAutoBackup)}" else ""),
                ) { folderLauncher.launch(null) }
                if (app.autoBackupUri.isNotBlank()) {
                    Row(Modifier.padding(horizontal = 20.dp, vertical = 4.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text("Keep", color = c.ink2, style = MaterialTheme.typography.bodyMedium)
                        listOf(3, 7, 14, 30).forEach { n -> Chip("$n", app.autoBackupKeep == n, { scope.launch { container.settings.updateApp { it.copy(autoBackupKeep = n) } } }) }
                    }
                    Row(Modifier.padding(horizontal = 12.dp)) {
                        TextButton(onClick = {
                            scope.launch {
                                status = runCatching { backup.autoBackup(Uri.parse(app.autoBackupUri), app.autoBackupKeep) }.fold({ "Backed up: $it" }, { "Backup failed: ${it.message}" })
                                container.settings.updateApp { it.copy(lastAutoBackup = System.currentTimeMillis()) }
                            }
                        }) { Text("Back up now") }
                        TextButton(onClick = { scope.launch { container.settings.updateApp { it.copy(autoBackupUri = "") }; status = "Auto-backup off." } }) { Text("Turn off") }
                    }
                }
                Row_("Export as Markdown", "Notes, highlights and concepts, one file per entry and per concept, zipped") {
                    markdownLauncher.launch("philosophy-reader-notes-${LocalDate.now()}.zip")
                }

                SectionLabel("Updates & storage")
                Row_("Check for revised entries", "Uses SEP's What's New feed; runs automatically once a day") {
                    scope.launch {
                        status = runCatching { container.entries.refreshRss(force = true) }.fold({ n -> if (n == 0) "No saved entries were revised." else "$n saved entr${if (n == 1) "y was" else "ies were"} revised." }, { "Couldn't reach the SEP." })
                    }
                }
                Row_("Refresh entry list", "The A–Z list is refreshed weekly") {
                    scope.launch { status = runCatching { container.entries.refreshContents(force = true) }.fold({ "Entry list updated." }, { "Couldn't reach the SEP." }) }
                }
                Row_("Clear cache", "Cached pages: ${cacheBytes?.let { "%.1f MB".format(it / 1_000_000.0) } ?: "…"} · entries you've read or annotated are kept") { confirmClear = true }

                SectionLabel("About")
                Column(Modifier.padding(horizontal = 20.dp)) {
                    Text("Philosophy Reader ${BuildConfig.VERSION_NAME}", style = MaterialTheme.typography.titleMedium, color = c.ink)
                    Spacer(Modifier.height(4.dp))
                    Text(
                        "Unofficial — not affiliated with the Stanford Encyclopedia of Philosophy or Stanford University. " +
                            "Entries are fetched by this device from plato.stanford.edu for personal reading and are © their authors and the SEP. " +
                            "Definitions from Wiktionary (CC BY-SA 4.0). Explanations by Claude (Anthropic) when you add a key. " +
                            "Fonts: Literata, Source Serif 4, EB Garamond, Atkinson Hyperlegible, Schibsted Grotesk (SIL OFL). Math by MathJax (Apache 2.0).",
                        style = MaterialTheme.typography.bodySmall, color = c.ink2,
                    )
                    Spacer(Modifier.height(32.dp))
                }
            }
        }
    }

    if (textSheet) TextSettingsSheet(container) { textSheet = false }
    pendingRestore?.let { b ->
        AlertDialog(
            onDismissRequest = { pendingRestore = null }, containerColor = c.sheet,
            title = { Text("Replace your data?") },
            text = { Text("This backup has ${b.annotations.size} highlights/notes, ${b.bookmarks.size} bookmarks, ${b.folders.size} folders and ${b.concepts.size} concepts (from ${relativeTime(b.exportedAt)}). Your current data will be replaced.") },
            confirmButton = { TextButton(onClick = { pendingRestore = null; scope.launch { status = runCatching { backup.restore(b) }.fold({ "Restored." }, { "Restore failed: ${it.message}" }) } }) { Text("Replace", color = MaterialTheme.colorScheme.error) } },
            dismissButton = { TextButton(onClick = { pendingRestore = null }) { Text("Cancel") } },
        )
    }
    if (confirmClear) AlertDialog(
        onDismissRequest = { confirmClear = false }, containerColor = c.sheet,
        title = { Text("Clear cache?") },
        text = { Text("Removes cached supplements, dictionary lookups and entries you haven't read, bookmarked or annotated. Saved AI explanations are kept.") },
        confirmButton = { TextButton(onClick = { confirmClear = false; scope.launch { container.entries.clearCache(); cacheBytes = container.entries.cacheBytes(); status = "Cache cleared." } }) { Text("Clear") } },
        dismissButton = { TextButton(onClick = { confirmClear = false }) { Text("Cancel") } },
    )
}

@Composable
private fun Row_(title: String, subtitle: String, onClick: () -> Unit) {
    val c = PhilTheme.colors
    Column(Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 20.dp, vertical = 12.dp)) {
        Text(title, style = MaterialTheme.typography.bodyLarge, color = c.ink)
        Text(subtitle, style = MaterialTheme.typography.bodySmall, color = c.ink3)
    }
    Hairline(Modifier.padding(start = 20.dp))
}
