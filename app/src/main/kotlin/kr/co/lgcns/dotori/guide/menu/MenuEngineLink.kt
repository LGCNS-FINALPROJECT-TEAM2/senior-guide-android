package kr.co.lgcns.dotori.guide.menu

/**
 * 3.5.1.4 처리기와 연결하는 경계. 화면을 읽거나 서버 요청을 직접 만들지 않는다.
 * 실행기는 명령을 순서대로 소비하고, 보호 상태는 처리기의 판정 뒤에만 바꾼다.
 */
internal class MenuEngineLink<C>(
    private val interrupt: () -> List<C>,
    private val resume: () -> List<C>,
    private val close: () -> List<C>,
    private val continueHere: () -> List<C>,
    private val protectedDone: () -> List<C>,
    private val edit: () -> List<C>,
    private val writingDone: () -> Unit,
    private val explain: (String) -> Unit,
    private val deliver: (List<C>) -> Unit,
) : (GuideEffect) -> Unit {
    override fun invoke(effect: GuideEffect) {
        when (effect) {
            GuideEffect.Interrupted -> deliver(interrupt())
            GuideEffect.Resumed -> deliver(resume())
            GuideEffect.Closed -> deliver(close())
            GuideEffect.Continued -> deliver(continueHere())
            GuideEffect.ProtectedDone -> deliver(protectedDone())
            GuideEffect.OpenEdit -> deliver(edit())
            GuideEffect.WritingDone -> writingDone()
            is GuideEffect.OpenExplain -> explain(effect.step)
            // Waiting·WaitingOver는 엔진이 이미 판단한 결과다. 재조회하지 않는다.
            else -> Unit
        }
    }
}
