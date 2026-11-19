package app.philosophyreader.reader

import android.content.Context
import android.content.Intent
import androidx.core.content.ContextCompat
import app.philosophyreader.tts.TtsBus
import app.philosophyreader.tts.TtsService
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

/** Starts/stops read-aloud in [TtsService] and mirrors the spoken block back into the reader. */
class TtsController(private val context: Context, private val onBlock: (Int?) -> Unit) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private var owns = false

    init {
        scope.launch {
            TtsBus.state.map { if (owns && it.active) it.block else null }.distinctUntilChanged().collect { onBlock(it) }
        }
    }

    fun start(blocks: List<TtsBlock>, title: String, rate: Float) {
        if (blocks.isEmpty()) return
        owns = true
        TtsBus.load(blocks, title, rate)
        ContextCompat.startForegroundService(context, Intent(context, TtsService::class.java).setAction(TtsService.ACTION_START))
    }

    fun command(action: String) {
        if (!TtsBus.state.value.active) return
        context.startService(Intent(context, TtsService::class.java).setAction(action))
    }

    fun release() {
        if (owns && TtsBus.state.value.active) command(TtsService.ACTION_STOP)
        scope.cancel()
    }
}
