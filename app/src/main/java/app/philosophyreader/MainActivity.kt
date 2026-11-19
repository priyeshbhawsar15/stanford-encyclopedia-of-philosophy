package app.philosophyreader

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.philosophyreader.data.settings.ReaderSettings
import app.philosophyreader.ui.AppRoot
import app.philosophyreader.ui.theme.PhilosophyTheme

class MainActivity : ComponentActivity() {
    /** Entry slug from a plato.stanford.edu link the user opened with this app. */
    private val deepLink = mutableStateOf<String?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        val container = (application as App).container
        deepLink.value = slugFrom(intent)
        setContent {
            val settings by container.settings.reader.collectAsStateWithLifecycle(initialValue = ReaderSettings())
            PhilosophyTheme(settings) {
                AppRoot(container, deepLink.value, onDeepLinkHandled = { deepLink.value = null })
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        slugFrom(intent)?.let { deepLink.value = it }
    }

    private fun slugFrom(intent: Intent?): String? =
        intent?.data?.path?.let { Regex("""^/entries/([a-z0-9-]+)""").find(it)?.groupValues?.get(1) }
}
