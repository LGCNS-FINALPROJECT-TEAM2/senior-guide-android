package kr.co.lgcns.dotori.ui.home

import kr.co.lgcns.dotori.ui.input.VoiceState

/**
 * 홈(109)이 보일 것. 처음 둘 말고는 모두 기본값이 있어, 앱이 아는 것만 채우면 된다.
 *
 * @property activeGuideText 인사 아래에 예시 대신 보일 글.
 * @property name 부를 이름. 없으면 「무엇을 도와드릴까요?」만 보인다(109.9).
 * @property example 말할 거리. null이면 앱에 든 예시 하나를 쓰고, 빈 글이면 두지 않는다.
 * @property notice 알릴 것 하나. 둘이면 먼저 풀어야 하는 것을 준다. 말하는 동안에는 보이지 않는다.
 * @property offline 인터넷이 끊김(109.10). 상단 바 아래에 배너가 생긴다.
 * @property micOff 마이크를 거절함(109.6). 「말하기」 자리에 「글자로 쓰기」가 온다.
 * @property voice 듣는 중 · 알아보는 중의 상태(109.2 · 109.3 · 109.15). null이면 말하기 전이다.
 * @property heard 알아보는 중에 보일 들은 말.
 */
internal data class HomeUiState(
    val activeGuideText: String?,
    val debugVersion: String?,
    val name: String? = null,
    val example: String? = null,
    val notice: HomeNotice? = null,
    val offline: Boolean = false,
    val micOff: Boolean = false,
    val voice: VoiceState? = null,
    val heard: String? = null,
) {
    companion object {
        fun initial(isDebug: Boolean, versionName: String) = HomeUiState(
            activeGuideText = null,
            debugVersion = versionName.takeIf { isDebug && it.isNotBlank() },
        )
    }
}

/**
 * 홈의 알림. 인사 아래에 상자 하나와 버튼 하나로 보인다.
 *
 * @property blocks 이대로는 안내를 받을 수 없으면 true. 알림의 버튼이 주요 버튼이 되고 「말하기」가 물러나며, 토리는 눈을 감는다.
 */
internal sealed class HomeNotice(val blocks: Boolean = false) {
    /** 못 끝낸 일이 있음(109.4). [task]는 「대전 가는 기차표 예매」, [step]은 「열차 고르기부터」, [app]은 그 앱의 패키지 이름. 「이어서 하기」. */
    data class Unfinished(val task: String, val step: String, val app: String? = null) : HomeNotice()

    /** 접근성이 꺼짐(109.5). 「다시 켜기」. */
    data object ServiceOff : HomeNotice(blocks = true)

    /** 토리 버튼을 꺼 둠(109.7). 「버튼 켜기」. */
    data object ToriButtonOff : HomeNotice()

    /** 외부 인공지능 이용을 끔(109.12). 「설정 열기」. */
    data object AiOff : HomeNotice(blocks = true)
}
