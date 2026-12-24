package kr.co.lgcns.dotori.guide.input

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

/**
 * 202 말하기 · 203 글자 입력 단계를 화면 밖(앱 프로세스)에 둔다.
 * 화면 회전이나 글자 크기 변경으로 Activity가 다시 만들어져도 지금 단계, 못 알아들은 횟수, 이미 보냈는지가 그대로 남는다.
 * 그래서 다시 만들어진 화면은 같은 단계를 이어서 보여 주고, 이미 보낸 목표를 또 보내지 않는다.
 *
 * [attempt]는 202에 들어간 횟수다. 다시 만들어진 화면은 같은 값으로 듣기를 한 번 다시 시작한다(실패로 세지 않음).
 */
class InputSession(maxVoiceFailures: Int = 2) {
    val flow = InputFlow(maxVoiceFailures)

    var step by mutableStateOf<InputStep?>(null)
        private set
    var attempt by mutableIntStateOf(0)
        private set

    /** [next]로 넘어간다. 202면 새로 듣도록 [attempt]를 늘린다. [InputStep.Ignored]는 단계를 바꾸지 않는다. */
    fun moveTo(next: InputStep) {
        if (next == InputStep.Ignored) return
        step = next
        if (next is InputStep.Listen) attempt++
    }

    /** 안내를 닫았다. 다음 요청은 [InputFlow.begin]부터 다시 센다. */
    fun clear() {
        step = null
    }
}
