package kr.co.lgcns.dotori

import android.content.Context
import android.os.Handler
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener

/** Screen changes may interrupt overlay directions, but never a question or a notice. */
internal class GuideSpeech(
    private val play: (String, () -> Unit, () -> Unit) -> Unit,
    private val stop: () -> Unit,
) {
    private var screenOwner: Any? = null

    fun readScreen(message: String, started: () -> Unit = {}) {
        val owner = Any()
        screenOwner = owner
        play(message, { if (screenOwner === owner) started() }) { if (screenOwner === owner) screenOwner = null }
    }

    fun read(message: String, resume: () -> Unit) {
        screenOwner = null
        play(message, {}, resume)
    }

    fun cancelScreen() {
        if (screenOwner != null) cancel()
    }

    fun cancel() {
        screenOwner = null
        stop()
    }
}

/** Debug only. Keep the displayed message if a local Korean voice is unavailable. */
internal class DebugGuideSpeech(private val context: Context, private val handler: Handler) {
    private var reader: TextToSpeech? = null
    private var completion: Runnable? = null

    fun read(message: String, started: () -> Unit, resume: () -> Unit) {
        cancel()
        val done = object : Runnable {
            override fun run() {
                if (completion !== this) return
                cancel()
                resume()
            }
        }
        completion = done
        // A broken speech service must not leave an otherwise valid session blocked.
        handler.postDelayed(done, 30_000)
        reader = TextToSpeech(context) { status ->
            handler.post {
                if (completion !== done) return@post
                val engine = reader
                if (engine == null || status != TextToSpeech.SUCCESS) return@post done.run()
                val voice = engine.voices?.firstOrNull {
                    it.locale.language == "ko" && !it.isNetworkConnectionRequired &&
                        TextToSpeech.Engine.KEY_FEATURE_NOT_INSTALLED !in it.features.orEmpty()
                } ?: return@post done.run()
                if (engine.setVoice(voice) != TextToSpeech.SUCCESS) return@post done.run()
                engine.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                    override fun onStart(id: String?) {
                        handler.post { if (completion === done) started() }
                    }
                    override fun onDone(id: String?) { handler.post(done) }
                    @Deprecated("Android TTS callback")
                    override fun onError(id: String?) { handler.post(done) }
                })
                if (engine.speak(message, TextToSpeech.QUEUE_FLUSH, null, "intent-guide") != TextToSpeech.SUCCESS)
                    done.run()
            }
        }
    }

    fun cancel() {
        completion?.let { handler.removeCallbacks(it) }
        completion = null
        reader?.stop()
        reader?.shutdown()
        reader = null
    }
}
