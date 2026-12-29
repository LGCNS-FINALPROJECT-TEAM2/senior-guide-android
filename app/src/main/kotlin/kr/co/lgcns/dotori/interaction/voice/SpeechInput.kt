package kr.co.lgcns.dotori.interaction.voice

import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

/** 말하기 한 번 동안 일어난 일. 화면 상태를 바꾸는 데만 쓰고 소리와 문장은 남기지 않는다. */
internal sealed interface SpeechEvent {
    data object Ready : SpeechEvent
    data object Speaking : SpeechEvent
    data object Thinking : SpeechEvent

    /** 인식된 첫 문장. */
    data class Heard(val text: String) : SpeechEvent

    /** 못 알아들었거나 말이 없었다(시간 초과 포함). */
    data object Missed : SpeechEvent

    /** 마이크 권한이 없다. */
    data object NoPermission : SpeechEvent

    /** 기기 안 한국어 인식을 쓸 수 없다. */
    data object Unavailable : SpeechEvent
}

/**
 * 기기 안 음성 인식만 쓴다(외부로 소리를 보내지 않음). P1 시험 앱 GuideVoice의 듣기 부분을 일반 앱으로 옮겼다.
 * 소리를 저장하거나 인식 문장을 기록하지 않는다. 한 번에 하나만 듣고, 새로 들으면 이전 것은 취소한다.
 */
internal class SpeechInput(private val context: Context) {
    private val main = Handler(Looper.getMainLooper())
    private var recognizer: SpeechRecognizer? = null
    private var onEvent: ((SpeechEvent) -> Unit)? = null
    private val timeout = Runnable { finish(SpeechEvent.Missed) }

    /** 지금 들리는 소리의 크기(0 ~ 1). 화면의 막대와 고리만 따라간다. 듣고 있지 않으면 null. */
    var level by mutableStateOf<Float?>(null)
        private set

    fun isAvailable(): Boolean =
        Build.VERSION.SDK_INT >= 31 && SpeechRecognizer.isOnDeviceRecognitionAvailable(context)

    fun listen(onEvent: (SpeechEvent) -> Unit) {
        cancel()
        // 같은 함수 안에서 API 31을 확인해야 lint가 아래 기기 안 인식기 생성을 안전하다고 본다.
        if (Build.VERSION.SDK_INT < 31 || !SpeechRecognizer.isOnDeviceRecognitionAvailable(context)) {
            onEvent(SpeechEvent.Unavailable)
            return
        }
        this.onEvent = onEvent
        try {
            val speech = SpeechRecognizer.createOnDeviceSpeechRecognizer(context)
            recognizer = speech
            speech.setRecognitionListener(Listener(speech))
            main.postDelayed(timeout, TIMEOUT_MS)
            speech.startListening(Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                putExtra(RecognizerIntent.EXTRA_LANGUAGE, "ko-KR")
                putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1)
                putExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE, true)
                putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, false)
            })
        } catch (_: RuntimeException) {
            finish(SpeechEvent.Unavailable)
        }
    }

    /** 듣기를 멈춘다. 결과는 오지 않는다. */
    fun cancel() {
        main.removeCallbacks(timeout)
        onEvent = null
        level = null
        val old = recognizer
        recognizer = null
        old?.cancel()
        old?.destroy()
    }

    private fun emit(speech: SpeechRecognizer, event: SpeechEvent) {
        if (recognizer === speech) onEvent?.invoke(event)
    }

    private fun finish(event: SpeechEvent) {
        val receiver = onEvent
        cancel()
        receiver?.invoke(event)
    }

    private inner class Listener(private val speech: SpeechRecognizer) : RecognitionListener {
        override fun onReadyForSpeech(params: Bundle?) = emit(speech, SpeechEvent.Ready)
        override fun onBeginningOfSpeech() = emit(speech, SpeechEvent.Speaking)
        override fun onEndOfSpeech() = emit(speech, SpeechEvent.Thinking)

        override fun onResults(results: Bundle?) {
            if (recognizer !== speech) return
            val first = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull()
            finish(if (first.isNullOrBlank()) SpeechEvent.Missed else SpeechEvent.Heard(first))
        }

        override fun onError(error: Int) {
            if (recognizer !== speech) return
            finish(
                when (error) {
                    SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> SpeechEvent.NoPermission
                    SpeechRecognizer.ERROR_LANGUAGE_UNAVAILABLE,
                    SpeechRecognizer.ERROR_LANGUAGE_NOT_SUPPORTED,
                    SpeechRecognizer.ERROR_RECOGNIZER_BUSY,
                    SpeechRecognizer.ERROR_CLIENT,
                    SpeechRecognizer.ERROR_SERVER_DISCONNECTED,
                    -> SpeechEvent.Unavailable
                    else -> SpeechEvent.Missed
                },
            )
        }

        // 안드로이드는 이 값의 범위를 정해 두지 않았다. 흔히 쓰는 -2 ~ 10으로 두고, 시험폰에서 보고 맞춘다.
        override fun onRmsChanged(rmsdB: Float) {
            if (recognizer === speech) level = ((rmsdB - QUIET_DB) / (LOUD_DB - QUIET_DB)).coerceIn(0f, 1f)
        }
        override fun onBufferReceived(buffer: ByteArray?) = Unit
        override fun onPartialResults(partialResults: Bundle?) = Unit
        override fun onEvent(eventType: Int, params: Bundle?) = Unit
    }

    companion object {
        private const val TIMEOUT_MS = 20_000L
        private const val QUIET_DB = -2f
        private const val LOUD_DB = 10f
    }
}
