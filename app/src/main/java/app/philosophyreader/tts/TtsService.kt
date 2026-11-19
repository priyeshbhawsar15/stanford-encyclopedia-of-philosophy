package app.philosophyreader.tts

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.Bundle
import android.os.IBinder
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import app.philosophyreader.MainActivity
import app.philosophyreader.R
import app.philosophyreader.reader.TtsBlock
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import java.util.Locale

data class TtsState(
    val active: Boolean = false,
    val paused: Boolean = false,
    val index: Int = 0,
    val total: Int = 0,
    val block: Int? = null,
    val title: String = "",
    val error: String? = null,
)

/** Shared between the reader and the service: the queue and what is being spoken. */
object TtsBus {
    private val _state = MutableStateFlow(TtsState())
    val state: StateFlow<TtsState> = _state.asStateFlow()
    var queue: List<TtsBlock> = emptyList(); private set
    var rate: Float = 1f; private set

    fun load(blocks: List<TtsBlock>, title: String, rate: Float) {
        queue = blocks; this.rate = rate
        _state.value = TtsState(active = true, paused = false, index = 0, total = blocks.size, block = blocks.firstOrNull()?.b, title = title)
    }
    internal fun update(f: (TtsState) -> TtsState) = _state.update(f)
    fun setRate(r: Float) { rate = r }
}

/** Foreground media service so read-aloud continues with the screen off. */
class TtsService : Service(), TextToSpeech.OnInitListener {
    private var tts: TextToSpeech? = null
    private var ready = false
    private var pendingSpeak = false

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_START -> {
                startInForeground()
                if (tts == null) tts = TextToSpeech(this, this)
                if (ready) speakCurrent() else pendingSpeak = true
            }
            ACTION_PAUSE -> { tts?.stop(); TtsBus.update { it.copy(paused = true) }; notifyState() }
            ACTION_RESUME -> { TtsBus.update { it.copy(paused = false) }; speakCurrent(); notifyState() }
            ACTION_NEXT -> skip(1)
            ACTION_PREV -> skip(-1)
            ACTION_STOP -> stopAll()
        }
        return START_NOT_STICKY
    }

    override fun onInit(status: Int) {
        if (status != TextToSpeech.SUCCESS) {
            TtsBus.update { it.copy(active = false, error = "Text-to-speech isn't available on this device.") }
            stopAll(); return
        }
        tts?.language = Locale.getDefault().takeIf { tts?.isLanguageAvailable(it) ?: -1 >= 0 } ?: Locale.US
        tts?.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
            override fun onStart(id: String) {}
            override fun onDone(id: String) { onChunkDone(id) }
            @Deprecated("Deprecated in Java") override fun onError(id: String) { onChunkDone(id) }
        })
        ready = true
        if (pendingSpeak) { pendingSpeak = false; speakCurrent() }
    }

    private fun skip(d: Int) {
        val s = TtsBus.state.value
        val i = (s.index + d).coerceIn(0, (TtsBus.queue.size - 1).coerceAtLeast(0))
        TtsBus.update { it.copy(index = i, block = TtsBus.queue.getOrNull(i)?.b, paused = false) }
        tts?.stop()
        speakCurrent()
    }

    private fun speakCurrent() {
        val t = tts ?: return
        val s = TtsBus.state.value
        if (!s.active || s.paused) return
        val block = TtsBus.queue.getOrNull(s.index) ?: run { stopAll(); return }
        TtsBus.update { it.copy(block = block.b) }
        t.setSpeechRate(TtsBus.rate)
        val chunks = chunk(block.text, maxOf(500, TextToSpeech.getMaxSpeechInputLength() - 100))
        chunks.forEachIndexed { j, text ->
            t.speak(text, if (j == 0) TextToSpeech.QUEUE_FLUSH else TextToSpeech.QUEUE_ADD, Bundle(), "${s.index}:$j:${chunks.size}")
        }
        notifyState()
    }

    private fun onChunkDone(id: String) {
        val parts = id.split(":")
        val idx = parts.getOrNull(0)?.toIntOrNull() ?: return
        val j = parts.getOrNull(1)?.toIntOrNull() ?: return
        val n = parts.getOrNull(2)?.toIntOrNull() ?: return
        val s = TtsBus.state.value
        if (j != n - 1 || idx != s.index || s.paused || !s.active) return
        if (idx + 1 >= TtsBus.queue.size) { stopAll(); return }
        TtsBus.update { it.copy(index = idx + 1, block = TtsBus.queue[idx + 1].b) }
        speakCurrent()
    }

    private fun stopAll() {
        tts?.stop()
        TtsBus.update { it.copy(active = false, paused = false, block = null) }
        ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    override fun onDestroy() {
        tts?.shutdown(); tts = null
        TtsBus.update { it.copy(active = false, block = null) }
        super.onDestroy()
    }

    private fun startInForeground() {
        val nm = getSystemService(NotificationManager::class.java)
        if (Build.VERSION.SDK_INT >= 26 && nm.getNotificationChannel(CHANNEL) == null) {
            nm.createNotificationChannel(NotificationChannel(CHANNEL, "Read aloud", NotificationManager.IMPORTANCE_LOW))
        }
        ServiceCompat.startForeground(this, NOTIF_ID, notification(),
            if (Build.VERSION.SDK_INT >= 29) ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK else 0)
    }

    private fun notifyState() {
        if (!TtsBus.state.value.active) return
        getSystemService(NotificationManager::class.java).notify(NOTIF_ID, notification())
    }

    private fun action(a: String, req: Int) = PendingIntent.getService(this, req, Intent(this, TtsService::class.java).setAction(a), PendingIntent.FLAG_IMMUTABLE)

    private fun notification(): Notification {
        val s = TtsBus.state.value
        val open = PendingIntent.getActivity(this, 0, Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP), PendingIntent.FLAG_IMMUTABLE)
        return NotificationCompat.Builder(this, CHANNEL)
            .setSmallIcon(R.drawable.ic_launcher_fg)
            .setContentTitle(s.title.ifBlank { "Reading aloud" })
            .setContentText(if (s.paused) "Paused" else "Paragraph ${s.index + 1} of ${s.total}")
            .setContentIntent(open)
            .setOngoing(!s.paused)
            .setSilent(true)
            .addAction(0, "Back", action(ACTION_PREV, 1))
            .addAction(0, if (s.paused) "Play" else "Pause", action(if (s.paused) ACTION_RESUME else ACTION_PAUSE, 2))
            .addAction(0, "Stop", action(ACTION_STOP, 3))
            .setStyle(androidx.media.app.NotificationCompat.MediaStyle().setShowActionsInCompactView(0, 1, 2))
            .build()
    }

    companion object {
        const val ACTION_START = "tts.start"
        const val ACTION_PAUSE = "tts.pause"
        const val ACTION_RESUME = "tts.resume"
        const val ACTION_STOP = "tts.stop"
        const val ACTION_NEXT = "tts.next"
        const val ACTION_PREV = "tts.prev"
        private const val CHANNEL = "tts"
        private const val NOTIF_ID = 42

        /** Splits long paragraphs at sentence boundaries to stay under the engine's input limit. */
        fun chunk(text: String, max: Int): List<String> {
            if (text.length <= max) return listOf(text)
            val out = mutableListOf<String>()
            val sb = StringBuilder()
            for (sentence in text.split(Regex("(?<=[.!?;:])\\s+"))) {
                if (sb.length + sentence.length + 1 > max && sb.isNotEmpty()) { out += sb.toString(); sb.clear() }
                if (sentence.length > max) sentence.chunked(max).forEach { out += it } else sb.append(if (sb.isEmpty()) "" else " ").append(sentence)
            }
            if (sb.isNotEmpty()) out += sb.toString()
            return out
        }
    }
}
