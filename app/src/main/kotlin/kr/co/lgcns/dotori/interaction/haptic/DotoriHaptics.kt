package kr.co.lgcns.dotori.interaction.haptic

import android.view.HapticFeedbackConstants
import android.view.View

/**
 * 도토리가 진동을 주는 순간. 여기 없는 순간에는 진동을 쓰지 않는다.
 * 듣는 중과 알아보는 중에는 쓰지 않는다(마이크에 섞인다). 다른 곳을 눌렀을 때도 쓰지 않는다(틀렸다고 하지 않는다).
 */
enum class DotoriHaptic(internal val effect: Int) {
    /** 「말하기」를 누른 순간. 마이크를 열기 **전에** 부른다. 202 · 109.2 */
    TALK(HapticFeedbackConstants.CONTEXT_CLICK),

    /** 강조한 곳을 맞게 눌렀을 때. 302.3 */
    CORRECT(HapticFeedbackConstants.CONFIRM),

    /** 주요 버튼. DotoriPrimaryButton이 직접 부르므로 화면에서 따로 부르지 않는다. */
    PRIMARY(HapticFeedbackConstants.CONTEXT_CLICK),

    /** 접근성 권한이 켜졌을 때. 106.3 */
    GRANTED(HapticFeedbackConstants.CONFIRM),

    /** 목표 완료. 501.1 */
    DONE(HapticFeedbackConstants.CONFIRM),

    /** 다시 시도했는데 안 됐을 때. 406.3 */
    RETRY_FAILED(HapticFeedbackConstants.REJECT),
}

/**
 * 진동은 이 클래스로만 준다. 폰의 기본 터치 진동을 쓰므로 진동 권한이 필요 없고, 터치 진동을 끈 사람에게는 울리지 않는다.
 * 세기를 직접 정하지는 못한다. 실제 폰에서 느껴 보고 약하면 그때 Vibrator(VIBRATE 권한)로 바꾼다.
 */
class DotoriHaptics(private val view: View) {
    fun play(haptic: DotoriHaptic) {
        view.performHapticFeedback(haptic.effect)
    }
}
