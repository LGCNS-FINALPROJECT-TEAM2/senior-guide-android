package kr.co.lgcns.dotori.interaction.voice

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.speech.tts.TextToSpeech
import android.widget.Toast
import java.util.Locale
import kr.co.lgcns.dotori.R

/** 기존 Android 재생기에 연결한다. 준비 중에는 마지막 한 건만 유지한다. */
internal class MenuVoice(context: Context) {
    private val app = context.applicationContext
    private val main = Handler(Looper.getMainLooper())
    private var engine: TextToSpeech? = null
    private var ready = false
    private var pending: String? = null
    private var released = false
    private var serial = 0L

    fun play(text: String) {
        if (released) return
        pending = text
        if (ready) return flush()
        if (engine != null) return
        engine = TextToSpeech(app) { status ->
            main.post {
                val player = engine ?: return@post
                val korean = if (status == TextToSpeech.SUCCESS) player.voices?.firstOrNull {
                    it.locale.language == Locale.KOREAN.language && !it.isNetworkConnectionRequired &&
                        TextToSpeech.Engine.KEY_FEATURE_NOT_INSTALLED !in it.features
                } else null
                if (korean != null && player.setVoice(korean) == TextToSpeech.SUCCESS) {
                    ready = true
                    flush()
                } else {
                    player.shutdown()
                    engine = null
                    if (pending != null) unavailable()
                }
            }
        }
    }

    private fun flush() {
        val text = pending ?: return
        pending = null
        if (engine?.speak(text, TextToSpeech.QUEUE_FLUSH, null, "menu-${++serial}") != TextToSpeech.SUCCESS) {
            unavailable()
        }
    }

    private fun unavailable() {
        pending = null
        Toast.makeText(app, R.string.menu_voice_missing, Toast.LENGTH_SHORT).show()
    }

    fun stop() {
        pending = null
        if (ready) engine?.stop()
    }

    fun release() {
        released = true
        stop()
        engine?.shutdown()
        engine = null
        ready = false
    }
}
