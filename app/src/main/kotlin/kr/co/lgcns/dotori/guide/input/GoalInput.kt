package kr.co.lgcns.dotori.guide.input

/** 사용자가 목표를 전한 방법. 같은 문장이면 어느 쪽으로 넣어도 같은 목표로 보낸다. */
enum class InputMode { VOICE, TEXT }

/** 203 글자 입력으로 바꾼 이유. 화면 문구와 기록에 쓴다. */
enum class TextReason {
    /** 마이크 권한을 거절했다. */
    MIC_DENIED,

    /** 기기 안 음성 인식을 쓸 수 없다. 외부로 소리를 보내지 않으므로 글자로 받는다. */
    NO_ON_DEVICE,

    /** 일반 호출에서 두 번 못 알아들었다. */
    VOICE_FAILED,

    /** 사용자가 「글자로 쓰기」를 눌렀다. */
    CHOSEN,
}

/** 입력 단계에서 다음에 할 일 하나. */
sealed interface InputStep {
    /** 202 말하기를 (다시) 듣는다. [retry]는 한 번 못 알아들은 뒤인지. */
    data class Listen(val retry: Boolean) : InputStep

    /** 203 글자 입력을 연다. */
    data class Type(val reason: TextReason) : InputStep

    /** 목표 문장을 한 번 보낸다. 같은 입력 단계에서 다시 나오지 않는다. */
    data class Send(val text: String, val mode: InputMode) : InputStep

    /** 아무것도 하지 않는다(빈 글자, 이미 보낸 뒤 등). */
    data object Ignored : InputStep
}

/** 목표 문장 정리. 앞뒤 공백을 지우고 줄바꿈 · 연속 공백을 하나로 줄인다. 비었거나 [MAX_LENGTH]를 넘으면 null. */
object GoalText {
    const val MAX_LENGTH = 500

    fun clean(raw: String?): String? {
        val text = raw?.replace(Regex("\\s+"), " ")?.trim().orEmpty()
        return text.takeIf { it.isNotEmpty() && it.length <= MAX_LENGTH }
    }
}

/**
 * 202 말하기 · 203 글자 입력 흐름(3.2.1.2, 화면 명세 202 · 203).
 *
 * - 마이크를 거절했거나 기기 안 인식을 못 쓰면 바로 203.
 * - 일반 호출에서 [maxVoiceFailures]번 못 알아들으면 203. 서버가 되묻는 횟수와는 따로 센다.
 * - 목표 문장은 [begin]부터 한 번만 보낸다. 빠르게 두 번 보내거나 말하기와 글자 입력이 겹쳐도 두 번째는 무시한다.
 *
 * 소리와 인식 문장은 여기에 남기지 않는다. 보낼 문장만 [InputStep.Send]로 한 번 돌려준다.
 */
class InputFlow(private val maxVoiceFailures: Int = 2) {
    private var failures = 0
    private var sent = false

    /** 새 요청을 시작한다. 토리 버튼이나 홈에서 부를 때마다 처음부터 센다. */
    fun begin(micGranted: Boolean, onDeviceAvailable: Boolean): InputStep {
        failures = 0
        sent = false
        return when {
            !micGranted -> InputStep.Type(TextReason.MIC_DENIED)
            !onDeviceAvailable -> InputStep.Type(TextReason.NO_ON_DEVICE)
            else -> InputStep.Listen(retry = false)
        }
    }

    /** 못 알아들었거나 말이 없었다. */
    fun voiceFailed(): InputStep {
        if (sent) return InputStep.Ignored
        failures++
        return if (failures >= maxVoiceFailures) {
            InputStep.Type(TextReason.VOICE_FAILED)
        } else {
            InputStep.Listen(retry = true)
        }
    }

    /** 말하는 도중 기기 안 인식을 쓸 수 없다고 나왔다(언어팩 없음 등). 외부로 보내지 않고 203으로 간다. */
    fun unavailable(): InputStep = if (sent) InputStep.Ignored else InputStep.Type(TextReason.NO_ON_DEVICE)

    /** 말하는 도중 마이크 권한이 없다고 나왔다. */
    fun micLost(): InputStep = if (sent) InputStep.Ignored else InputStep.Type(TextReason.MIC_DENIED)

    /** 인식 결과 첫 문장. 비었으면 못 알아들은 것으로 본다. */
    fun heard(raw: String?): InputStep {
        val text = GoalText.clean(raw) ?: return voiceFailed()
        return send(text, InputMode.VOICE)
    }

    /** 203에서 보내기(화살표)를 눌렀다. 비었으면 아무것도 하지 않는다. */
    fun typed(raw: String?): InputStep {
        val text = GoalText.clean(raw) ?: return InputStep.Ignored
        return send(text, InputMode.TEXT)
    }

    /** 202에서 「글자로 쓰기」를 눌렀다. */
    fun chooseTyping(): InputStep = if (sent) InputStep.Ignored else InputStep.Type(TextReason.CHOSEN)

    private fun send(text: String, mode: InputMode): InputStep {
        if (sent) return InputStep.Ignored
        sent = true
        return InputStep.Send(text, mode)
    }
}
