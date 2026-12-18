package fit.daft.app.audio

import android.content.Context
import android.speech.tts.TextToSpeech
import java.util.Locale

/**
 * On-device Android TextToSpeech coach for spoken interval transitions, countdowns, and lap announcements.
 */
class TtsCueEngine(context: Context) {
    @Volatile
    private var ready = false
    private var tts: TextToSpeech? = null

    init {
        tts = TextToSpeech(context.applicationContext) { status ->
            if (status == TextToSpeech.SUCCESS) {
                tts?.language = Locale.US
                tts?.setSpeechRate(1.05f)
                ready = true
            }
        }
    }

    fun speak(message: String, enabled: Boolean) {
        if (!enabled || !ready || message.isBlank()) return
        runCatching {
            tts?.speak(message, TextToSpeech.QUEUE_FLUSH, null, "daft_cue_${System.currentTimeMillis()}")
        }
    }

    fun shutdown() {
        ready = false
        runCatching {
            tts?.stop()
            tts?.shutdown()
        }
        tts = null
    }
}
