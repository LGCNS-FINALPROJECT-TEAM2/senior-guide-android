package kr.co.lgcns.dotori

/** 306 메뉴 열기 요청을 받을지 정한다. 서비스가 연결되어 있고 안내가 진행 중일 때만 받는다. */
internal object GuideMenu {
    fun accepts(connected: Boolean, active: GuideSource?): Boolean = connected && active != null
}
