package kr.co.lgcns.dotori.interaction.overlay

/** 토리 버튼을 한 번 눌렀을 때 실제로 일어난 일. 시험과 기록에 쓴다. */
enum class ToriRoute {
    /** 대기 중이라 요청을 시작했다(202). */
    START_REQUEST,

    /** 안내 중이라 306 메뉴 열기를 요청했다. 새 안내는 시작하지 않는다. */
    OPEN_MENU,

    /** 연속 누름, 다른 이벤트, 시작 거절(서비스 미연결·이미 시작됨)이라 아무것도 하지 않았다. */
    IGNORED,
}

/**
 * 짧은 시간 안의 연속 누름을 한 번으로 본다. 손이 떨려 두 번 눌려도 이벤트는 한 번만 보낸다.
 * 시간은 [now]로 받아서 단위 테스트에서 시계를 바꿀 수 있다.
 */
class TapGate(private val intervalMs: Long, private val now: () -> Long) {
    private var last: Long? = null

    fun pass(): Boolean {
        val time = now()
        val previous = last
        if (previous != null && time - previous < intervalMs) return false
        last = time
        return true
    }
}

/**
 * [OverlayEvent.ToriTapped]를 받아 지금 상태에 맞는 한 가지만 실행한다.
 *
 * - 대기 중: [startRequest] 한 번(공통 실행 기반의 startGuide(GuideSource.TORI), 202).
 * - 안내 중: [openMenu] 한 번(306). 새 안내 세션은 만들지 않는다.
 *
 * 버튼은 눌린 사실만 전한다. 대기인지 안내 중인지는 [isGuiding]이 알려 주며,
 * 안내 상태 관리(수경, 3.5.1.1)가 연결되면 그쪽 값으로 바꾼다. 지금은 공통 실행 기반의 activeSource를 쓴다.
 * 결제·로그인 대기(315)와 못 끝낸 일(504) 분기는 안내 상태 관리에서 정한다.
 */
internal class ToriTapRouter(
    private val isGuiding: () -> Boolean,
    private val startRequest: () -> Boolean,
    private val openMenu: () -> Unit,
    private val gate: TapGate,
) {
    /** 306 메뉴 본문(3.2.1.3, 12/24)이 연결되기 전까지 메뉴 열기 요청 횟수를 남긴다. */
    var menuRequests: Int = 0
        private set

    fun onEvent(event: OverlayEvent): ToriRoute {
        if (event != OverlayEvent.ToriTapped) return ToriRoute.IGNORED
        if (!gate.pass()) return ToriRoute.IGNORED
        if (isGuiding()) {
            menuRequests++
            openMenu()
            return ToriRoute.OPEN_MENU
        }
        return if (startRequest()) ToriRoute.START_REQUEST else ToriRoute.IGNORED
    }

    companion object {
        /** 이 시간 안의 두 번째 누름은 같은 누름으로 본다. */
        const val REPEAT_TAP_MS = 600L
    }
}
