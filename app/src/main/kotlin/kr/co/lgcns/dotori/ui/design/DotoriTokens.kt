package kr.co.lgcns.dotori.ui.design

/**
 * 공통 디자인 수치. 도토리 앱(Compose)과 다른 앱 위 오버레이(View)가 같은 값을 쓴다.
 *
 * 확정값은 화면 명세 확정본(12/17)과 공통 디자인 수치(TEAM-752)를 따른다.
 * 임시값은 12/21 Design token을 받으면 이 파일만 바꾼다. 화면 코드에 숫자를 직접 쓰지 않는다.
 */
object DotoriTokens {
    // 버튼과 터치 영역 (확정, dp)
    const val PRIMARY_BUTTON_HEIGHT_DP = 72f
    const val SECONDARY_BUTTON_HEIGHT_DP = 56f
    const val MIN_TOUCH_TARGET_DP = 56f
    const val BUTTON_GAP_DP = 20f
    const val STACKED_BUTTON_GAP_DP = 12f

    // 카드 (오버레이 바깥 여백은 확정, 카드 안 여백은 12/21까지 임시)
    const val OVERLAY_SCREEN_MARGIN_DP = 8f
    const val CARD_PADDING_DP = 16f
    const val CARD_ITEM_GAP_DP = 12f

    // 글자 (확정, 보통 단계 기준 sp)
    const val BODY_SP = 20f
    const val BODY_LINE_SP = 30f
    const val TITLE_SP = 24f
    const val TITLE_LINE_SP = 32f
    const val LABEL_LARGE_SP = 22f

    // 강조 테두리 (확정, dp)
    const val HIGHLIGHT_STROKE_DP = 6f
    const val HIGHLIGHT_OUTER_LINE_DP = 1f
    const val HIGHLIGHT_INSET_DP = 10f

    // 임시값 (12/21 Design token으로 교체)
    const val HIGHLIGHT_ARGB = 0xFFE8590C
    const val HIGHLIGHT_OUTER_ARGB = 0xFFFFFFFF
    const val HIGHLIGHT_CORNER_DP = 12f
    const val CARD_CORNER_DP = 20f
    const val BUTTON_CORNER_DP = 16f
}
