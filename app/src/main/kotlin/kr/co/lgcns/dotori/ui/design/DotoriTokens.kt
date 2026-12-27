package kr.co.lgcns.dotori.ui.design

/**
 * 공통 디자인 수치. 도토리 앱(Compose)과 다른 앱 위 오버레이(View)가 같은 값을 쓴다. 화면 코드에 숫자를 직접 쓰지 않는다.
 *
 * 값의 원본은 디자인 견본의 디자인.css(12/28)다.
 * 이름 끝이 _DP면 dp, _SP면 sp, _EM이면 글자 크기에 곱하는 배수, _MS면 밀리초, _ARGB면 색이다.
 * _DARK_ARGB는 어두운 화면의 색이고, 없으면 두 화면이 같다.
 */
object DotoriTokens {
    // ── 색 ── INK = 누를 것과 고른 것, WORKING = 토리가 하는 일, SAY = 토리의 말, ERROR = 안 된 것
    /** 제목과 본문, 주요 버튼, 사용자가 고른 것. */
    const val INK_ARGB = 0xFF211C18
    const val INK_DARK_ARGB = 0xFFF3F0ED
    const val INK_PRESSED_ARGB = 0xFF3B342E
    const val INK_PRESSED_DARK_ARGB = 0xFFD8D3CE
    const val ON_INK_ARGB = 0xFFFFFFFF
    const val ON_INK_DARK_ARGB = 0xFF211C18
    /** 덧붙인 글: 까닭, 묻는 말, 값의 아이콘. */
    const val SUB_ARGB = 0xFF554D46
    const val SUB_DARK_ARGB = 0xFFC9C3BD
    /** 글이 아닌 표시: 화살표, 입력란의 테두리, 꺼진 스위치. 대비가 7:1에 못 미쳐 글자에는 쓰지 않는다. */
    const val FAINT_ARGB = 0xFF8C857E
    const val FAINT_DARK_ARGB = 0xFF8F8881
    /** 묶음 사이의 선. */
    const val LINE_ARGB = 0xFFE9E6E3
    const val LINE_DARK_ARGB = 0xFF3A3530
    /** 누르는 면: 보조 버튼. 줄은 누르는 동안에만 깔린다. 읽기만 하는 곳과 지금 못 누르는 버튼에는 깔지 않는다. */
    const val SOFT_ARGB = 0xFFEFECE8
    const val SOFT_DARK_ARGB = 0xFF35302C
    const val SOFT_PRESSED_ARGB = 0xFFE1DDD8
    const val SOFT_PRESSED_DARK_ARGB = 0xFF463F39
    /** 읽기만 하는 상자와 쓸 수 없는 칸의 선. */
    const val EDGE_ARGB = 0xFFDDD8D3
    const val EDGE_DARK_ARGB = 0xFF4A443E
    /** 입력란에 미리 보이는 예시 글. 쓴 글로 보이지 않게 옅다. */
    const val HINT_ARGB = 0xFF736C65
    const val HINT_DARK_ARGB = 0xFFA8A19A
    /** 도토리 앱의 바탕. 창의 바탕색(themes.xml)과 같아야 한다. */
    const val BACKGROUND_ARGB = 0xFFFFFFFF
    const val BACKGROUND_DARK_ARGB = 0xFF161412
    const val CARD_ARGB = 0xFFFFFFFF
    const val CARD_DARK_ARGB = 0xFF25211E
    /** 토리가 하고 있는 일: 듣는 중, 켜진 스위치. */
    const val WORKING_ARGB = 0xFFEFA540
    const val ON_WORKING_ARGB = 0xFF211C18
    /** 토리가 하는 말: 말풍선, 상태, 배너, 스낵바. */
    const val SAY_ARGB = 0xFF4A2A18
    const val SAY_DARK_ARGB = 0xFF5A3520
    const val ON_SAY_ARGB = 0xFFFFFFFF
    /** 안 된 것: 오류 글과 테두리, 되돌릴 수 없는 버튼의 글. */
    const val ERROR_ARGB = 0xFF962018
    const val ERROR_DARK_ARGB = 0xFFFFB4A6
    /** 카드와 누를 곳 뒤의 딤. */
    const val DIM_ARGB = 0x8014110F
    const val DIM_DARK_ARGB = 0x9E0A0807
    /**
     * 다른 앱 위의 카드에서 내비게이션 바 바로 위를 한 겹 더 어둡게. 카드 아래 틈으로 뒤 앱의 글이 잘려 보이지 않게 한다.
     * 위에서 투명하게 시작해 [DIM_LOW_STOP]에서 이 색이 된다.
     */
    const val DIM_LOW_ARGB = 0x9914110F
    const val DIM_LOW_HEIGHT_DP = 96f
    const val DIM_LOW_STOP = 0.88f

    // ── 글자 ── 네 단계와 두 굵기(Regular · Bold)만 쓴다.
    // 줄 높이가 배수라 폰 글자를 200%로 키워도 줄이 붙지 않는다
    /** 홈의 인사, 화면 이름, 끝난 카드의 제목. */
    const val TITLE_LARGE_SP = 28f
    const val TITLE_LARGE_LINE_EM = 1.36f
    const val TITLE_LARGE_TRACKING_EM = -0.022f
    /** 알리는 카드의 제목, 묻는 카드의 값, 입력란의 글. */
    const val TITLE_SP = 24f
    const val TITLE_LINE_EM = 1.38f
    const val TITLE_TRACKING_EM = -0.018f
    /** 본문, 버튼, 목록의 이름, 말풍선. */
    const val BODY_SP = 20f
    const val BODY_LINE_EM = 1.5f
    const val BODY_TRACKING_EM = -0.006f
    /** 목록의 값과 설명, 상태, 배너. */
    const val SMALL_SP = 18f
    const val SMALL_LINE_EM = 1.5f
    /** 크기는 20 그대로, 줄 높이나 자간만 다른 곳: 버튼 · 줄의 이름 · 말풍선 첫 줄 · 묻는 말. */
    const val LABEL_LINE_EM = 1.3f
    const val ROW_LINE_EM = 1.4f
    const val STRONG_TRACKING_EM = -0.01f

    // ── 버튼 ──
    const val PRIMARY_BUTTON_HEIGHT_DP = 56f
    const val SECONDARY_BUTTON_HEIGHT_DP = 56f
    const val MIN_TOUCH_TARGET_DP = 56f
    const val BUTTON_CORNER_DP = 16f
    const val BUTTON_PADDING_DP = 18f
    const val BUTTON_PADDING_Y_DP = 6f
    const val BUTTON_ICON_DP = 26f
    const val BUTTON_ICON_GAP_DP = 8f
    /** 기다리는 버튼: 면이 없어 좌우 안쪽을 비우지 않고, 두 눈은 조금 작다. */
    const val WAITING_EYES_SCALE = 0.9f
    const val WAITING_EYES_GAP_DP = 7f
    // 버튼 둘. 왼쪽은 늘 같은 폭이라 카드가 바뀌어도 자리가 그대로이고, 오른쪽이 남는 폭을 쓴다
    const val PAIR_LEFT_WIDTH_DP = 112f
    /** 자리가 모자라면 글이 접히기 전에 좌우 안쪽을 여기까지 줄인다. */
    const val PRIMARY_LEAST_PADDING_DP = 14f
    const val SECONDARY_LEAST_PADDING_DP = 8f
    const val BUTTON_GAP_DP = 8f
    const val STACKED_BUTTON_GAP_DP = 8f
    /** 되돌릴 수 없는 버튼(빨간 글)이 위아래로 놓였을 때. 잘못 누르지 않게 멀리 둔다. */
    const val STACKED_DANGER_GAP_DP = 24f
    /** 새로 뜬 카드 · 다이얼로그 · 화면의 버튼이 누름을 받지 않는 시간. 앞 화면에서 두 번 누른 것이 다음 화면을 누르지 않게. */
    const val PRESS_GUARD_MS = 600L
    /** 작은 버튼(오른쪽 위의 설정 · 그만하기). 보이는 면은 40이고 누르는 자리는 56이다. */
    const val SMALL_BUTTON_HEIGHT_DP = 40f
    const val SMALL_BUTTON_PADDING_DP = 14f
    const val SMALL_BUTTON_CORNER_DP = 13f

    // 홈의 버튼 그룹(109 · 202). 면은 늘 CARD이고 듣는 중에는 오른쪽 칸만 WORKING이 된다
    const val HOME_GROUP_MARGIN_DP = 20f
    const val HOME_GROUP_PADDING_DP = 6f
    const val HOME_GROUP_CORNER_DP = 22f
    const val HOME_GROUP_BORDER_ARGB: Long = 0x12211C18
    const val HOME_GROUP_BORDER_DARK_ARGB: Long = 0x1FFFFFFF
    const val HOME_GROUP_SHADOW_ARGB: Long = 0x1A211C18
    const val HOME_GROUP_SHADOW_Y_DP = 4f
    const val HOME_GROUP_SHADOW_RADIUS_DP = 12f

    // ── 읽기만 하는 상자 ── 약관 요약, 마이크 결과, 홈의 알림, 미리보기. 면 없이 EDGE 선만 두른다
    const val READ_BOX_CORNER_DP = 20f
    const val READ_BOX_EDGE_DP = 1f

    // ── 카드 · 다이얼로그 ──
    const val OVERLAY_SCREEN_MARGIN_DP = 8f
    const val CARD_CORNER_DP = 28f
    const val CARD_PADDING_DP = 20f
    const val CARD_PADDING_TOP_DP = 26f
    const val CARD_DONE_PADDING_TOP_DP = 28f
    const val CARD_ITEM_GAP_DP = 12f
    const val CARD_BODY_GAP_DP = 8f
    const val CARD_VALUES_GAP_DP = 14f
    const val CARD_ROWS_GAP_DP = 10f
    const val CARD_ACTIONS_GAP_DP = 22f
    /** 제목과 그 앞의 그림 사이. */
    const val CARD_LEADING_GAP_DP = 10f
    /** 화면 위쪽에 두는 카드(313.3)가 시작하는 자리. 봐 달라고 한 곳(호차 칸)이 카드 위로 보이게 내려 둔다. 화면 높이의 비율. */
    const val CARD_UP_TOP_RATIO = 0.215f
    /** 카드의 높이를 정해 주는 부모가 없을 때(스크롤 안) 화면에서 차지하는 최대 비율. */
    const val CARD_MAX_HEIGHT_RATIO = 0.85f
    /** 오른쪽 위의 닫기. 누르는 자리는 [MIN_TOUCH_TARGET_DP]이고, 제목은 양옆을 이만큼 비워 닫기와 겹치지 않게 한다. */
    const val CLOSE_INSET_DP = 6f
    const val CLOSE_ICON_DP = 24f
    const val CLOSE_TITLE_GAP_DP = 34f
    /** 카드 둘레의 1dp 선과 그림자. 딤이 없는 카드(402)만 넓은 그림자를 쓴다. */
    const val CARD_EDGE_ARGB: Long = 0x14211C18
    const val CARD_EDGE_DARK_ARGB: Long = 0x24FFFFFF
    const val CARD_SHADOW_ARGB: Long = 0x1F211C18
    const val CARD_SHADOW_Y_DP = 2f
    const val CARD_SHADOW_RADIUS_DP = 6f
    const val CARD_LIFT_ARGB: Long = 0x4D211C18
    const val CARD_LIFT_DARK_ARGB = 0xA6000000
    const val CARD_LIFT_Y_DP = 12f
    const val CARD_LIFT_RADIUS_DP = 16f
    const val CARD_LIFT_SPREAD_DP = -8f

    // 카드 윗선에 앉은 토리. 자리가 없으면 작게, 그래도 없으면 뺀다
    const val CARD_TORI_DP = 84f
    const val CARD_TORI_DONE_DP = 120f
    const val CARD_TORI_SMALL_DP = 60f
    const val CARD_TORI_OVERLAP_DP = 8f
    /** 인터넷이 끊겼을 때 토리 오른쪽 아래에 붙는 표시(406). 가로 자리는 토리 높이에 곱하는 비율이다. */
    const val OFFLINE_MARK_DP = 26f
    const val OFFLINE_MARK_RING_DP = 3f
    const val OFFLINE_MARK_ICON_DP = 16f
    const val OFFLINE_MARK_SIDE_RATIO = 0.27f
    const val OFFLINE_MARK_UP_DP = 34f

    // 묻는 카드의 값
    const val VALUE_ROW_HEIGHT_DP = 36f
    const val VALUE_ROW_GAP_DP = 6f
    const val VALUE_ICON_DP = 26f
    const val VALUE_ICON_GAP_DP = 12f

    // 고르는 줄(204.3) · 할 일 줄(306). 면 없이 화살표로 누를 수 있음을 알린다. 카드에서 면이 있는 것은 맨 아래 버튼뿐이다
    const val CHOICE_ROW_HEIGHT_DP = 58f
    /** 왼쪽만 비운다. 오른쪽은 화살표 그림이 스스로 여백을 갖고 있다. */
    const val CHOICE_ROW_PADDING_START_DP = 4f
    const val CHOICE_ROW_PADDING_Y_DP = 7f
    /** 앱 아이콘이 있는 줄은 아이콘끼리 붙지 않게 줄 사이와 첫 줄 위를 이만큼 더 띄운다. */
    const val APP_ROW_GAP_DP = 2f
    const val APP_ROWS_TOP_GAP_DP = 4f
    const val ROW_ICON_DP = 24f
    const val ROW_ICON_GAP_DP = 14f
    const val ROW_APP_ICON_DP = 44f
    const val ROW_APP_ICON_GAP_DP = 12f
    const val ROW_ARROW_DP = 20f

    // 읽는 중 막대. 값이나 까닭이 들어올 줄과 높이가 같아, 값이 와도 카드의 높이가 그대로다
    const val LOADING_VALUE_BAR_DP = 22f
    const val LOADING_BODY_BAR_DP = 18f
    const val LOADING_BODY_ROW_DP = 30f
    const val LOADING_BAR_CORNER_DP = 9f
    /** 막대의 너비. 글처럼 보이게 줄마다 다르다. 값의 줄은 dp, 본문은 카드 안쪽 폭의 비율이다. */
    val LOADING_VALUE_WIDTHS_DP = listOf(114f, 218f, 206f)
    val LOADING_BODY_WIDTH_RATIOS = listOf(0.58f, 0.74f, 0.66f)

    // ── 목록 ──
    const val SETTING_ROW_HEIGHT_DP = 60f
    const val SETTING_ROW_PADDING_DP = 20f
    /** 묶음 사이는 이만큼 + 1dp 선 + 이만큼. */
    const val SETTING_GROUP_GAP_DP = 12f
    /** 스위치. 켜짐은 WORKING 면, 꺼짐은 FAINT 면이고 테두리가 없다. 손잡이는 둘 다 같은 크기의 흰 동그라미다. */
    const val SWITCH_WIDTH_DP = 52f
    const val SWITCH_HEIGHT_DP = 32f
    const val SWITCH_THUMB_ARGB = 0xFFFFFFFF
    const val SWITCH_THUMB_DP = 24f
    const val SWITCH_PADDING_DP = 4f

    // ── 고르기와 입력 ──
    /** 셋 중 하나. 고른 칸만 솟고 굵어진다. */
    const val SEGMENT_CORNER_DP = 18f
    const val SEGMENT_PADDING_DP = 4f
    const val SEGMENT_CELL_HEIGHT_DP = 56f
    const val SEGMENT_CELL_CORNER_DP = 14f
    const val SEGMENT_SELECTED_ARGB = 0xFFFFFFFF
    const val SEGMENT_SELECTED_DARK_ARGB = 0xFF514942
    const val SEGMENT_EDGE_ARGB: Long = 0x1F211C18
    const val SEGMENT_SHADOW_ARGB: Long = 0x1F211C18
    const val SEGMENT_SHADOW_Y_DP = 1f
    const val SEGMENT_SHADOW_RADIUS_DP = 4f
    const val CHECKBOX_DP = 26f
    const val CHECKBOX_CORNER_DP = 8f
    const val CHECKBOX_EDGE_DP = 2f
    const val INPUT_HEIGHT_DP = 60f
    const val INPUT_CORNER_DP = 16f
    const val INPUT_PADDING_DP = 16f
    const val INPUT_EDGE_DP = 1.5f
    const val INPUT_ACTIVE_EDGE_DP = 2f
    /** 인증번호 여섯 칸. */
    const val CODE_CELL_HEIGHT_DP = 60f
    const val CODE_CELL_MAX_WIDTH_DP = 52f
    const val CODE_CELL_CORNER_DP = 14f
    const val CODE_CELL_GAP_DP = 7f

    // ── 토리의 말 ── 말풍선 · 상태 · 배너 · 스낵바
    const val BUBBLE_CORNER_DP = 16f
    const val BUBBLE_PADDING_X_DP = 14f
    const val BUBBLE_PADDING_Y_DP = 11f
    /** 첫 문장 아래의 덧붙이는 말(18). */
    const val BUBBLE_DETAIL_GAP_DP = 2f
    const val BUBBLE_DETAIL_LINE_EM = 1.45f
    // 누를 곳 곁의 말풍선. 꼬리가 없고 오른쪽 아래 모서리만 작다
    const val BUBBLE_NEAR_CORNER_DP = 5f
    const val BUBBLE_MAX_WIDTH_DP = 296f
    const val BUBBLE_TARGET_GAP_DP = 12f
    const val BUBBLE_TARGET_GAP_TIGHT_DP = 6f
    /** 덮으면 안 되는 곳에 걸리면 같은 줄에서 옆으로 이만큼씩 밀어 본다. */
    const val BUBBLE_SHIFT_DP = 4f
    /** 폰 글자가 이 배율부터는 폭을 화면 끝 여백까지 쓰고 위아래 안쪽을 줄인다. */
    const val BUBBLE_LARGE_SCALE = 1.4f
    const val BUBBLE_LARGE_PADDING_Y_DP = 8f
    // 누를 곳이 없는 말풍선과 상태. 토리 옆에 두고, 꼬리는 토리 쪽 옆면 가운데에서 나온다
    const val BUBBLE_TORI_MAX_WIDTH_DP = 270f
    // 화면을 밀라는 말(305)은 글 앞에 화살표가 붙고, 그만큼 넓게 쓴다
    const val BUBBLE_ARROW_DP = 20f
    const val BUBBLE_ARROW_GAP_DP = 7f
    const val BUBBLE_ARROW_LINE_DP = 2.3f
    const val BUBBLE_ARROW_MAX_WIDTH_DP = 280f
    const val BUBBLE_TORI_GAP_DP = 10f
    const val BUBBLE_TAIL_WIDTH_DP = 9f
    const val BUBBLE_TAIL_HEIGHT_DP = 18f
    const val STATUS_PADDING_Y_DP = 9f
    const val BANNER_HEIGHT_DP = 48f
    const val SNACKBAR_HEIGHT_DP = 60f
    const val SNACKBAR_BUTTON_HEIGHT_DP = 56f
    const val SNACKBAR_BUTTON_CORNER_DP = 12f
    const val SNACKBAR_BUTTON_ARGB: Long = 0x24FFFFFF

    // ── 강조 ── 누를 곳만 밝게 두고, 구멍 바로 바깥에 흰 선, 그 바깥에 옅은 테를 두른다. 여러 곳이면 가늘게(_MANY)
    const val HIGHLIGHT_LINE_ARGB = 0xFFFFFFFF
    const val HIGHLIGHT_LINE_DP = 3f
    const val HIGHLIGHT_LINE_MANY_DP = 2.4f
    const val HIGHLIGHT_HALO_ARGB: Long = 0x47FFFFFF
    const val HIGHLIGHT_HALO_MANY_ARGB: Long = 0x3DFFFFFF
    const val HIGHLIGHT_HALO_DP = 6f
    const val HIGHLIGHT_HALO_MANY_DP = 3.4f
    /** 대상과 테두리 사이(10), 테두리가 차지하는 자리(6 + 1). 화면 명세 확정값이고 자리 계산(HighlightGeometry · HighlightFit)이 쓴다. */
    const val HIGHLIGHT_INSET_DP = 10f
    const val HIGHLIGHT_STROKE_DP = 6f
    const val HIGHLIGHT_OUTER_LINE_DP = 1f
    /** 구멍의 모서리. 이웃이 붙어 있어 대상 안쪽에 그리는 줄은 조금 작다. */
    const val HIGHLIGHT_CORNER_DP = 18f
    const val HIGHLIGHT_ROW_CORNER_DP = 14f
    /** 볼 곳(누르지 않는 곳): 딤을 이만큼만 남기고 테두리는 두르지 않는다. 다 걷으면 누를 곳으로 읽힌다. */
    const val HIGHLIGHT_LOOK_DIM_RATIO = 0.42f
    const val HIGHLIGHT_LOOK_CORNER_DP = 10f

    // ── 단계 표시 ── 튜토리얼의 여섯 칸. 지나온 칸은 INK, 남은 칸은 FAINT
    const val STEP_HEIGHT_DP = 4f
    const val STEP_GAP_DP = 5f

    // ── 토리의 두 눈 ── 듣는 중과 기다리는 중에만 쓴다
    const val EYES_WIDTH_DP = 51f
    const val EYES_HEIGHT_DP = 25f
    const val EYE_RADIUS_DP = 10.5f
    const val EYE_DISTANCE_DP = 26f
    const val EYE_EDGE_DP = 1.5f
    const val EYE_ARGB = 0xFFFFFFFF
    const val EYE_PUPIL_ARGB = 0xFF17130F
    const val EYE_PUPIL_DP = 5f
    /** 듣는 중에 소리가 없을 때와 가장 클 때의 눈동자. */
    const val EYE_PUPIL_QUIET_DP = 4f
    const val EYE_PUPIL_LOUD_DP = 7.7f
    /** 기다리는 중에 오른쪽 위를 볼 때 눈동자가 가는 거리(가로 · 세로 같음). */
    const val EYE_LOOK_DP = 2.6f

    // ── 토리 ──
    /** 201 토리 버튼의 크기 · 여백 · 처음 자리(화면 명세 확정값). 크기는 너비이고, 그림은 꼭지까지 [TORI_BUTTON_HEIGHT_DP]다. */
    const val TORI_BUTTON_DP = 60f
    const val TORI_BUTTON_HEIGHT_DP = 70f
    const val TORI_EDGE_MARGIN_DP = 8f
    const val TORI_START_Y_RATIO = 0.4f
    /** 다른 앱 위의 토리에 까는 그림자. 그리는 쪽이 Int로 받는다. 창이 그림자를 자르지 않게 그림 둘레를 이만큼 더 넓힌다. */
    const val TORI_SHADOW_ARGB = 0x3D000000
    const val TORI_SHADOW_SPACE_DP = 4f
    /** 이보다 작게 그릴 때는 깍정이의 무늬를 뺀다(뭉쳐 보임). 그림의 너비 기준. */
    const val TORI_DETAIL_MIN_WIDTH_DP = 64f

    // ── 움직임 ── 폰에서 애니메이션을 끄면 모두 바로 마지막 모습이 된다
    /** 나타나는 움직임의 곡선 (x1, y1, x2, y2). */
    const val EASE_X1 = 0.2f
    const val EASE_Y1 = 0f
    const val EASE_X2 = 0f
    const val EASE_Y2 = 1f
    const val CARD_ENTER_MS = 220
    const val CARD_ENTER_SHIFT_DP = 8f
    const val CARD_EXIT_MS = 160
    const val DIM_MS = 300
    const val HIGHLIGHT_FADE_MS = 180
    const val LISTEN_MS = 180
    const val SWITCH_MS = 200
    /** 되풀이하는 것은 기다리는 동안의 두 눈과 읽는 중 막대뿐이다. */
    const val EYES_WAIT_MS = 2400
    const val LOADING_MS = 1500
    /** 카드의 토리가 사용자를 본 뒤 아래를 내려다보기까지. */
    const val TORI_LOOK_DOWN_MS = 750L
}
