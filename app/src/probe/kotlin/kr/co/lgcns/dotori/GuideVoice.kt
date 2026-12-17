package kr.co.lgcns.dotori

import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import java.util.Locale

internal fun speechChoices(raw: List<String>) = raw.map { it.trim() }
    .filter { it.isNotEmpty() && it.length <= 500 }.distinct().take(3)

/** Activity-scoped, local Korean engines only. Never retain audio or log recognized strings. */
internal class GuideVoice(private val context: Context) {
    var listening by mutableStateOf(false)
        private set
    var recognition by mutableStateOf("")
        private set
    var alternatives by mutableStateOf(emptyList<String>())
        private set
    var output by mutableStateOf("한국어 음성 준비 중")
        private set
    var enabled by mutableStateOf(true)
        private set
    private val main = Handler(Looper.getMainLooper())
    private var reader: TextToSpeech? = null
    private var ready = false
    private var recognizer: SpeechRecognizer? = null
    private var reading = 0
    private val timeout = Runnable { cancelInput("시간 초과 · 다시 말해 주세요.") }

    fun prepare() {
        reader = TextToSpeech(context) { status ->
            main.post {
                val engine = reader ?: return@post
                if (status == TextToSpeech.SUCCESS) {
                    val local = engine.voices.orEmpty().filter {
                        it.locale.language == Locale.KOREAN.language && !it.isNetworkConnectionRequired &&
                            TextToSpeech.Engine.KEY_FEATURE_NOT_INSTALLED !in it.features.orEmpty()
                    }.maxByOrNull { it.quality }
                    ready = local != null && engine.setVoice(local) == TextToSpeech.SUCCESS
                }
                output = if (ready) "한국어 읽기 준비됨" else "기기에 한국어 읽기 음성을 설치해 주세요."
            }
        }.also { engine ->
            engine.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                private fun update(id: String?, message: String) {
                    main.post { if (reader != null && id == reading.toString()) output = message }
                }
                override fun onStart(id: String?) = update(id, "안내 읽는 중")
                override fun onDone(id: String?) = update(id, "안내 읽기 완료")
                @Deprecated("Android callback")
                override fun onError(id: String?) = update(id, "읽기 실패 · 한국어 음성을 확인하세요.")
            })
        }
    }

    fun silence() {
        reading++
        reader?.stop()
        if (ready) output = if (enabled) "한국어 읽기 준비됨" else "읽기 꺼짐"
    }

    fun toggle() {
        enabled = !enabled
        silence()
    }

    fun speak(message: String) {
        if (!enabled || !ready || listening || message.isBlank()) return
        if (reader?.speak(message.take(1000), TextToSpeech.QUEUE_FLUSH, null, (++reading).toString())
            != TextToSpeech.SUCCESS) output = "음성 출력 실패"
    }

    fun cancelInput(message: String = "") {
        main.removeCallbacks(timeout)
        val old = recognizer
        recognizer = null
        old?.cancel()
        old?.destroy()
        listening = false
        alternatives = emptyList()
        recognition = message
    }

    fun listen(accept: (String) -> Unit) {
        cancelInput()
        silence()
        if (Build.VERSION.SDK_INT < 31 || !SpeechRecognizer.isOnDeviceRecognitionAvailable(context)) {
            recognition = "기기 내 인식을 지원하지 않습니다. 텍스트로 입력해 주세요."
            return
        }
        try {
            val speech = SpeechRecognizer.createOnDeviceSpeechRecognizer(context)
            recognizer = speech
            listening = true
            recognition = "마이크 준비 중"
            speech.setRecognitionListener(object : RecognitionListener {
                override fun onReadyForSpeech(params: Bundle?) {
                    if (recognizer === speech) recognition = "지금 말씀하세요."
                }
                override fun onBeginningOfSpeech() {
                    if (recognizer === speech) recognition = "듣고 있습니다."
                }
                override fun onEndOfSpeech() {
                    if (recognizer === speech) recognition = "인식 중"
                }
                override fun onResults(results: Bundle?) {
                    if (recognizer !== speech) return
                    val raw = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION).orEmpty()
                    val choices = speechChoices(raw)
                    when {
                        choices.isEmpty() -> cancelInput("인식하지 못했습니다. 500자 이내로 다시 말해 주세요.")
                        else -> {
                            cancelInput("음성 인식 완료 · 날짜와 역 이름을 확인하세요. 잘못된 부분은 직접 수정할 수 있습니다.")
                            alternatives = choices.drop(1)
                            accept(choices.first())
                        }
                    }
                }
                override fun onError(error: Int) {
                    if (recognizer !== speech) return
                    cancelInput(when (error) {
                        SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> "마이크 권한을 허용해 주세요."
                        SpeechRecognizer.ERROR_LANGUAGE_UNAVAILABLE,
                        SpeechRecognizer.ERROR_LANGUAGE_NOT_SUPPORTED -> "기기 내 한국어 음성 인식팩을 확인하세요."
                        SpeechRecognizer.ERROR_SPEECH_TIMEOUT, SpeechRecognizer.ERROR_NO_MATCH ->
                            "잘 듣지 못했습니다. 다시 말해 주세요."
                        else -> "음성 인식 실패 ($error) · 다시 말하거나 직접 입력해 주세요."
                    })
                }
                override fun onRmsChanged(rmsdB: Float) {}
                override fun onBufferReceived(buffer: ByteArray?) {}
                override fun onPartialResults(partialResults: Bundle?) {}
                override fun onEvent(eventType: Int, params: Bundle?) {}
            })
            main.postDelayed(timeout, 20000)
            speech.startListening(Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                putExtra(RecognizerIntent.EXTRA_LANGUAGE, "ko-KR")
                putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 3)
                if (Build.VERSION.SDK_INT >= 34) {
                    putStringArrayListExtra(RecognizerIntent.EXTRA_BIASING_STRINGS,
                        arrayListOf("오늘", "내일", "모레", "기차표", "출발역", "도착역"))
                }
                putExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE, true)
                putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, false)
            })
        } catch (_: RuntimeException) {
            cancelInput("마이크를 시작하지 못했습니다. 텍스트로 입력해 주세요.")
        }
    }

    fun close() {
        cancelInput()
        silence()
        reader?.shutdown()
        reader = null
        main.removeCallbacksAndMessages(null)
    }
}
