package app.philosophyreader.ui.history

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.History
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.runtime.remember
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.philosophyreader.AppContainer
import app.philosophyreader.ui.Nav
import app.philosophyreader.ui.components.ContentWidth
import app.philosophyreader.ui.components.EmptyState
import app.philosophyreader.ui.components.relativeTime
import app.philosophyreader.ui.theme.PhilTheme
import kotlinx.coroutines.launch

@Composable
fun HistoryScreen(container: AppContainer, nav: Nav) {
    val c = PhilTheme.colors
    val scope = rememberCoroutineScope()
    val rows by container.db.reading().history(500).collectAsStateWithLifecycle(emptyList())
    val snackbar = remember { SnackbarHostState() }
    Box(Modifier.fillMaxSize()) {
    ContentWidth(modifier = Modifier.windowInsetsPadding(WindowInsets.safeDrawing)) {
        Column(Modifier.fillMaxSize()) {
            Row(Modifier.fillMaxWidth().padding(4.dp), verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = nav.back) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back", tint = c.ink) }
                Text("History", fontFamily = PhilTheme.serif, fontSize = 24.sp, fontWeight = FontWeight.SemiBold, color = c.ink, modifier = Modifier.weight(1f))
                if (rows.isNotEmpty()) TextButton(onClick = { scope.launch { container.db.reading().clearHistory() } }) { Text("Clear") }
            }
            if (rows.isEmpty()) { EmptyState(Icons.Outlined.History, "No history yet", "Every entry you open is listed here."); return@Column }
            LazyColumn {
                items(rows, key = { it.slug }) { r ->
                    Row(Modifier.animateItem().fillMaxWidth().clickable { nav.entry(r.slug) }.padding(start = 20.dp, end = 4.dp, top = 6.dp, bottom = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(r.title, fontFamily = PhilTheme.serif, fontSize = 17.sp, color = c.ink)
                            Text(relativeTime(r.openedAt), style = MaterialTheme.typography.labelSmall, color = c.ink3)
                        }
                        Spacer(Modifier.width(12.dp))
                        r.percent?.let { Text(if (it >= 0.98f) "Read" else "${(it * 100).toInt()}%", style = MaterialTheme.typography.labelMedium, color = c.ink2) }
                        IconButton(onClick = {
                            scope.launch {
                                val undo = container.entries.forgetHistory(r.slug)
                                snackbar.currentSnackbarData?.dismiss()
                                if (snackbar.showSnackbar("Removed “${r.title}” from History", "Undo", duration = SnackbarDuration.Long) == SnackbarResult.ActionPerformed)
                                    container.entries.undoForget(undo)
                            }
                        }) { Icon(Icons.Outlined.Close, "Remove ${r.title} from History", tint = c.ink3, modifier = Modifier.size(18.dp)) }
                    }
                }
            }
        }
    }
    app.philosophyreader.ui.components.PhilSnackbarHost(snackbar, Modifier.align(Alignment.BottomCenter).windowInsetsPadding(WindowInsets.safeDrawing).padding(12.dp))
    }
}
