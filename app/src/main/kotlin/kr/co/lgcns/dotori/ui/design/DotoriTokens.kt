package kr.co.lgcns.dotori.ui.design

/**
 * 공통 디자인 수치. 도토리 앱(Compose)과 다른 앱 위 오버레이(View)가 같은 값을 쓴다. 화면 코드에 숫자를 직접 쓰지 않는다.
 *
 * 값의 원본은 Design token(2026-12-28)이다.
 * 이름 끝이 _DP면 dp, _SP면 sp, _EM이면 글자 크기에 곱하는 배수, _MS면 밀리초, _ARGB면 색이다.
 * _DARK_ARGB는 어두운 화면의 색이고, 없으면 두 화면이 같다.
 */
object DotoriTokens {
    // ── 색 ── INK = 누를 것과 고른 것, WORKING = 토리가 하는 일, SAY = 토리의 말, ERROR = 안 된 것
    /** 제목과 본문, 주요 버튼, 사용자가 고른 것. */
    const val INK_ARGB = 0xFF12181B
    const val INK_DARK_ARGB = 0xFFF2F3F4
    const val INK_PRESSED_ARGB = 0xFF2A3136
    const val INK_PRESSED_DARK_ARGB = 0xFFD9DBDD
    const val ON_INK_ARGB = 0xFFFFFFFF
    const val ON_INK_DARK_ARGB = 0xFF12181B
    /** 덧붙인 글: 까닭, 묻는 말, 값의 아이콘. */
    const val SUB_ARGB = 0xFF3D4244
    const val SUB_DARK_ARGB = 0xFFB4B8BD
    /** 글이 아닌 표시: 화살표, 입력란의 테두리, 꺼진 스위치. 대비가 7:1에 못 미쳐 글자에는 쓰지 않는다. */
    const val FAINT_ARGB = 0xFF7F878C
    const val FAINT_DARK_ARGB = 0xFF8A9095
    /** 묶음 사이의 선. */
    const val LINE_ARGB = 0xFFE6EAED
    const val LINE_DARK_ARGB = 0xFF33373B
    /** 누르는 면: 보조 버튼. 줄은 누르는 동안에만 깔린다. 읽기만 하는 곳과 지금 못 누르는 버튼에는 깔지 않는다. */
    const val SOFT_ARGB = 0xFFEEF1F3
    const val SOFT_DARK_ARGB = 0xFF282A2D
    const val SOFT_PRESSED_ARGB = 0xFFDFE4E7
    const val SOFT_PRESSED_DARK_ARGB = 0xFF3A3F43
    /** 읽기만 하는 상자와 쓸 수 없는 칸의 선. */
    const val EDGE_ARGB = 0xFFD9DFE3
    const val EDGE_DARK_ARGB = 0xFF4A4F54
    /** 입력란에 미리 보이는 예시 글. 쓴 글로 보이지 않게 옅다. */
    const val HINT_ARGB = 0xFF5F676C
    const val HINT_DARK_ARGB = 0xFFA5ABB0
    /** 도토리 앱의 바탕. 창의 바탕색(themes.xml)과 같아야 한다. */
    const val BACKGROUND_ARGB = 0xFFFBFDFF
    const val BACKGROUND_DARK_ARGB = 0xFF141516
    const val CARD_ARGB = 0xFFFFFFFF
    const val CARD_DARK_ARGB = 0xFF222427
    /** 토리가 하고 있는 일: 듣는 중, 켜진 스위치. */
    const val WORKING_ARGB = 0xFFFFB650
    const val ON_WORKING_ARGB = 0xFF12181B
    /** 토리가 하는 말: 말풍선, 상태, 배너, 스낵바. */
    const val SAY_ARGB = 0xFF12181B
    const val SAY_DARK_ARGB = 0xFF303337
    const val ON_SAY_ARGB = 0xFFFFFFFF
    /** 안 된 것: 오류 글과 테두리, 되돌릴 수 없는 버튼의 글. */
    const val ERROR_ARGB = 0xFF962018
    const val ERROR_DARK_ARGB = 0xFFFFB4A6
    /** 카드와 누를 곳 뒤의 딤. */
    const val DIM_ARGB = 0x8512181B
    const val DIM_DARK_ARGB = 0x8512181B
    /**
     * 다른 앱 위의 카드에서 내비게이션 바 바로 위를 한 겹 더 어둡게. 카드 아래 틈으로 뒤 앱의 글이 잘려 보이지 않게 한다.
     * 위에서 투명하게 시작해 [DIM_LOW_STOP]에서 이 색이 된다.
     */
    const val DIM_LOW_ARGB = 0x9912181B
    const val DIM_LOW_HEIGHT_DP = 96f
    const val DIM_LOW_STOP = 0.88f

    /** 값의 아이콘. 토리의 깍정이 색. */
    const val ICON_VALUE_ARGB = 0xFFC85816
    const val ICON_VALUE_DARK_ARGB = 0xFFF0A35B
    /** 보조 버튼: 면, 누르는 동안, 둘레의 선, 그림자. 카드와 홈이 같다. */
    const val ACTION_2_ARGB: Long = 0xE6FFFFFF
    const val ACTION_2_DARK_ARGB = 0xFF4A4F54
    const val ACTION_2_PRESSED_ARGB = 0xFFEEF1F3
    const val ACTION_2_PRESSED_DARK_ARGB = 0xFF5A6066
    const val ACTION_2_LINE_ARGB: Long = 0x1712181B
    const val ACTION_2_LINE_DARK_ARGB: Long = 0x61FFFFFF
    const val ACTION_2_SHADOW_ARGB: Long = 0x1412181B
    const val ACTION_2_SHADOW_Y_DP = 2f
    const val ACTION_2_SHADOW_RADIUS_DP = 6f
    /** 진한 버튼의 그림자 두 겹. 누르는 동안에는 [ACTION_SHADOW_PRESSED_ARGB] 하나로 줄어든다. 어두운 화면에는 두지 않는다. */
    const val ACTION_SHADOW_ARGB: Long = 0x4212181B
    const val ACTION_SHADOW_Y_DP = 8f
    const val ACTION_SHADOW_RADIUS_DP = 18f
    const val ACTION_SHADOW_NEAR_ARGB: Long = 0x2912181B
    const val ACTION_SHADOW_NEAR_Y_DP = 2f
    const val ACTION_SHADOW_NEAR_RADIUS_DP = 4f
    const val ACTION_SHADOW_PRESSED_ARGB: Long = 0x3D12181B
    const val ACTION_SHADOW_PRESSED_Y_DP = 3f
    const val ACTION_SHADOW_PRESSED_RADIUS_DP = 8f
    /** 뒤 앱을 흐릴 수 있는 폰의 카드 면(위 → 아래)과 안쪽 선. 흐릴 수 없는 폰과 어두운 화면은 CARD를 쓴다. */
    const val GLASS_TOP_ARGB: Long = 0xEDFFFFFF
    const val GLASS_BOTTOM_ARGB: Long = 0xD6FBFDFF
    const val GLASS_EDGE_ARGB: Long = 0xF2FFFFFF
    const val GLASS_EDGE_DP = 1.5f
    /** 카드 뒤: 뒤 앱을 흐리고 그 위에 까는 색. 흐릴 수 없는 폰은 DIM을 쓴다. */
    const val VEIL_ARGB: Long = 0x33143A6E
    const val VEIL_BLUR_DP = 12f
    /** 다른 앱 위의 말풍선. 어두운 화면에서도 같다. */
    const val BUBBLE_ARGB = 0xFFFFFFFF
    const val ON_BUBBLE_ARGB = 0xFF12181B
    const val BUBBLE_SHADOW_ARGB: Long = 0x3812181B
    const val BUBBLE_SHADOW_Y_DP = 4f
    const val BUBBLE_SHADOW_RADIUS_DP = 16f
    /** 홈의 바탕: 맨 위 색에서 화면 높이의 [HOME_SKY_STOP]까지 BACKGROUND로 바뀐다. 그 위에 참나무 잎 그림을 얹는다. */
    const val HOME_SKY_ARGB = 0xFFCFE8FB
    const val HOME_SKY_DARK_ARGB = 0xFF0A2038
    const val HOME_SKY_STOP = 0.62f
    /** 듣는 중 고리: WORKING을 이만큼 옅게. */
    const val LISTENING_ALPHA = 0.42f

    // ── 글자 ── 네 단계와 두 굵기(Regular · Bold)만 쓴다.
    // 줄 높이가 배수라 폰 글자를 200%로 키워도 줄이 붙지 않는다
    // 카드에서 가장 큰 글 하나: 값, 값이 없으면 제목. 값이 [KEY_MANY_FROM]줄부터는 한 단계 작다
    const val KEY_SP = 27f
    const val KEY_LINE_EM = 1.333f
    const val KEY_TRACKING_EM = -0.03f
    const val KEY_MANY_SP = 22f
    const val KEY_MANY_LINE_EM = 1.27f
    const val KEY_MANY_TRACKING_EM = -0.02f
    const val KEY_MANY_FROM = 3
    /** 홈의 인사. */
    const val GREETING_SP = 24f
    const val GREETING_LINE_EM = 1.333f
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
    const val PRIMARY_BUTTON_HEIGHT_DP = 52f
    const val SECONDARY_BUTTON_HEIGHT_DP = 52f
    const val MIN_TOUCH_TARGET_DP = 56f
    /** 줄이나 상자처럼 넓은 누르는 면. 버튼은 끝이 완전히 둥글다. */
    const val BUTTON_CORNER_DP = 16f
    const val BUTTON_LABEL_SP = 18f
    /** 누르는 동안 내려가는 거리와 줄어드는 비율. */
    const val PRESS_DOWN_DP = 2f
    const val PRESS_SCALE = 0.985f
    const val PRESS_MS = 80
    const val BUTTON_PADDING_DP = 18f
    const val BUTTON_PADDING_Y_DP = 6f
    const val BUTTON_ICON_DP = 22f
    const val BUTTON_ICON_GAP_DP = 8f
    /** 기다리는 버튼: 면이 없어 좌우 안쪽을 비우지 않고, 두 눈은 조금 작다. */
    const val WAITING_EYES_SCALE = 0.9f
    const val WAITING_EYES_GAP_DP = 7f
    // 버튼 둘. 왼쪽은 늘 같은 폭이라 카드가 바뀌어도 자리가 그대로이고, 오른쪽이 남는 폭을 쓴다
    const val PAIR_LEFT_WIDTH_DP = 112f
    /** 나가는 것뿐인 흰 버튼의 가장 좁은 폭. */
    const val LEAVE_WIDTH_DP = 148f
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
    /** 글자를 키워 글이 높이를 넘을 때 위아래로 남길 여백. */
    const val SMALL_BUTTON_PADDING_Y_DP = 4f
    const val SMALL_BUTTON_CORNER_DP = 13f
    /** 누르는 자리가 양옆으로 나가는 폭. 위아래로는 [MIN_TOUCH_TARGET_DP]가 될 만큼 나간다. */
    const val SMALL_BUTTON_TOUCH_X_DP = 6f

    // 홈의 버튼 그룹(109 · 202). 면은 늘 CARD이고 듣는 중에는 오른쪽 칸만 WORKING이 된다. 칸의 값은 맨 끝의 「홈과 듣기」에 있다
    const val HOME_GROUP_MARGIN_DP = 20f
    const val HOME_GROUP_PADDING_DP = 6f
    const val HOME_GROUP_CORNER_DP = 22f
    const val HOME_GROUP_BORDER_ARGB: Long = 0x1712181B
    const val HOME_GROUP_BORDER_DARK_ARGB: Long = 0x1FFFFFFF
    const val HOME_GROUP_SHADOW_ARGB: Long = 0x1A12181B
    const val HOME_GROUP_SHADOW_Y_DP = 4f
    const val HOME_GROUP_SHADOW_RADIUS_DP = 12f

    // ── 읽기만 하는 상자 ── 약관 요약, 마이크 결과, 홈의 알림, 미리보기. 면 없이 EDGE 선만 두른다
    const val READ_BOX_CORNER_DP = 20f
    const val READ_BOX_EDGE_DP = 1f

    // ── 카드 · 다이얼로그 ──
    const val OVERLAY_SCREEN_MARGIN_DP = 8f
    const val CARD_CORNER_DP = 32f
    const val CARD_PADDING_DP = 20f
    const val CARD_PADDING_TOP_DP = 42f
    const val CARD_DONE_PADDING_TOP_DP = 42f
    const val CARD_ITEM_GAP_DP = 12f
    const val CARD_BODY_GAP_DP = 6f
    const val CARD_VALUES_GAP_DP = 12f
    const val CARD_ROWS_GAP_DP = 10f
    const val CARD_ACTIONS_GAP_DP = 22f
    /** 제목과 그 앞의 그림 사이. */
    const val CARD_LEADING_GAP_DP = 10f
    /** 화면 위쪽에 두는 카드(313.3)가 시작하는 자리. 봐 달라고 한 곳(호차 칸)이 카드 위로 보이게 내려 둔다. 화면 높이의 비율. */
    const val CARD_UP_TOP_RATIO = 0.215f
    /** 카드의 높이를 정해 주는 부모가 없을 때(스크롤 안) 화면에서 차지하는 최대 비율. */
    const val CARD_MAX_HEIGHT_RATIO = 0.85f
    /** 오른쪽 위의 닫기. 보이는 높이는 40이고 누르는 자리는 [MIN_TOUCH_TARGET_DP]다. 카드의 위 안쪽을 더 비워 제목과 겹치지 않게 한다. */
    const val CLOSE_INSET_DP = 12f
    const val CLOSE_HEIGHT_DP = 40f
    const val CLOSE_PADDING_DP = 15f
    /** 제목이 왼쪽에 있는 시트(103)에서 닫기와 겹치지 않게 비우는 폭. */
    const val CLOSE_TITLE_GAP_DP = 64f
    const val CARD_PADDING_TOP_CLOSE_DP = 54f
    const val CARD_PADDING_TOP_CLOSE_TELL_DP = 60f
    /** 카드의 그림자 두 겹. 넓은 것(LIFT)과 가까운 것(SHADOW). 어두운 화면에는 두지 않는다. */
    const val CARD_SHADOW_ARGB: Long = 0x1212181B
    const val CARD_SHADOW_Y_DP = 2f
    const val CARD_SHADOW_RADIUS_DP = 6f
    const val CARD_LIFT_ARGB: Long = 0x3312181B
    const val CARD_LIFT_Y_DP = 14f
    const val CARD_LIFT_RADIUS_DP = 36f
    const val CARD_LIFT_SPREAD_DP = 0f

    // 카드 윗선에 앉은 토리. 자리가 없으면 작게, 그래도 없으면 뺀다
    const val CARD_TORI_DP = 122f
    const val CARD_TORI_DONE_DP = 122f
    const val CARD_TORI_SMALL_DP = 84f
    const val CARD_TORI_OVERLAP_DP = 22f
    /** 알릴 것이 있을 때 토리의 오른쪽 위에 나오는 흰 말풍선(지금은 인터넷 끊김, 406). 자리는 토리의 가운데와 바닥에서 잰다. */
    const val SIGN_WIDTH_DP = 40f
    const val SIGN_HEIGHT_DP = 41f
    const val SIGN_RIGHT_DP = 48f
    const val SIGN_UP_DP = 101f
    const val SIGN_ICON_DP = 24f
    /** 카드 위에 앉은 토리의 발밑 그늘. */
    const val FOOT_WIDTH_DP = 88f
    const val FOOT_HEIGHT_DP = 12f
    const val FOOT_ARGB: Long = 0x4D12181B

    // 묻는 카드의 값
    const val VALUE_ROW_HEIGHT_DP = 50f
    const val VALUE_ROW_MANY_HEIGHT_DP = 42f
    const val VALUE_ROW_GAP_DP = 2f
    const val VALUE_ICON_DP = 26f
    const val VALUE_ICON_GAP_DP = 12f

    // 고르는 줄(204.3) · 할 일 줄(306). 면 없이 화살표로 누를 수 있음을 알린다. 카드에서 면이 있는 것은 맨 아래 버튼뿐이다
    const val CHOICE_ROW_HEIGHT_DP = 58f

    /** 여럿 가운데 하나를 고르는 버튼. 흰 버튼보다 떠 있고 진한 버튼보다 옅다. */
    const val CANDIDATE_HEIGHT_DP = 64f
    const val CANDIDATE_GAP_DP = 12f
    const val CANDIDATE_TOP_GAP_DP = 16f
    /** 스크롤되는 자리의 아래 끝에서 그림자가 잘리지 않게 비워 두는 만큼. */
    const val CANDIDATE_BOTTOM_ROOM_DP = 16f
    const val CANDIDATE_ACTIONS_GAP_DP = 4f
    const val CANDIDATE_PADDING_START_DP = 14f
    const val CANDIDATE_PADDING_END_DP = 24f
    const val CANDIDATE_PADDING_Y_DP = 8f
    const val CANDIDATE_ICON_GAP_DP = 16f
    const val CANDIDATE_SHADOW_ARGB: Long = 0x1F12181B
    const val CANDIDATE_SHADOW_Y_DP = 6f
    const val CANDIDATE_SHADOW_RADIUS_DP = 16f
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
    const val SEGMENT_SELECTED_DARK_ARGB = 0xFF4A4F54
    const val SEGMENT_EDGE_ARGB: Long = 0x1F12181B
    const val SEGMENT_SHADOW_ARGB: Long = 0x1F12181B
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
    const val BUBBLE_CORNER_DP = 24f
    const val BUBBLE_PADDING_X_DP = 19f
    const val BUBBLE_PADDING_Y_DP = 10f
    /** 첫 문장 아래의 덧붙이는 말(18). */
    const val BUBBLE_DETAIL_GAP_DP = 2f
    const val BUBBLE_DETAIL_LINE_EM = 1.45f
    // 누를 곳 곁의 말풍선. 꼬리가 테두리에 닿는다
    const val BUBBLE_POINT_WIDTH_DP = 18f
    const val BUBBLE_POINT_HEIGHT_DP = 9f
    const val BUBBLE_MAX_WIDTH_DP = 296f
    const val BUBBLE_TARGET_GAP_DP = 9f
    const val BUBBLE_TARGET_GAP_TIGHT_DP = 9f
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
    const val STATUS_PADDING_Y_DP = 11f
    /** 기다리는 상태의 점 셋. 너비는 셋을 합친 것이다. */
    const val STATUS_DOT_DP = 7f
    const val STATUS_DOTS_WIDTH_DP = 31f
    const val STATUS_DOTS_GAP_DP = 12f
    const val STATUS_DOT_LIFT_DP = 4f
    const val STATUS_SHADOW_ARGB: Long = 0x2412181B
    const val STATUS_SHADOW_Y_DP = 2f
    const val STATUS_SHADOW_RADIUS_DP = 8f
    const val STATUS_EDGE_ARGB: Long = 0x1412181B
    /** 상태 창에서 그림자가 잘리지 않게 말풍선 둘레에 비워 두는 자리. */
    const val STATUS_SHADOW_SPACE_DP = 14f
    /** 누른 뒤 이만큼 지나도 다음 안내가 없으면 상태를 보인다. 그 안에 끝나면 보이지 않는다. */
    const val STATUS_OPENING_AFTER_MS = 600L
    /** 다음 화면을 이보다 오래 기다리지 않고, 지금 화면에서 다시 알려 준다. */
    const val STATUS_OPENING_LONGEST_MS = 5_000L
    /** 서버의 답을 이만큼 기다리면 「생각 중」을 보인다(201.3). */
    const val STATUS_THINKING_AFTER_MS = 1_000L
    /** 상태가 이보다 오래 남지 않게 한다. */
    const val STATUS_LONGEST_MS = 10_000L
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
    const val HIGHLIGHT_HALO_DP = 6f
    const val HIGHLIGHT_HALO_MANY_DP = 0f
    /** 대상과 테두리 사이(10), 테두리가 차지하는 자리(6 + 1). 화면 명세 확정값이고 자리 계산(HighlightGeometry · HighlightFit)이 쓴다. */
    const val HIGHLIGHT_INSET_DP = 10f
    const val HIGHLIGHT_STROKE_DP = 6f
    const val HIGHLIGHT_OUTER_LINE_DP = 1f
    /** 구멍의 모서리. 이웃이 붙어 있어 대상 안쪽에 그리는 줄은 조금 작다. */
    const val HIGHLIGHT_CORNER_DP = 16f
    const val HIGHLIGHT_ROW_CORNER_DP = 14f
    /** 볼 곳(누르지 않는 곳): 딤을 이만큼만 남기고 테두리는 두르지 않는다. 다 걷으면 누를 곳으로 읽힌다. */
    const val HIGHLIGHT_LOOK_DIM_RATIO = 0.23f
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
    const val CARD_ENTER_MS = 340
    const val CARD_ENTER_SHIFT_DP = 70f
    const val CARD_EXIT_MS = 160
    const val DIM_MS = 300
    const val HIGHLIGHT_FADE_MS = 250
    const val LISTEN_MS = 180
    const val SWITCH_MS = 200
    /** 되풀이하는 것은 기다리는 동안의 두 눈과 읽는 중 막대뿐이다. */
    const val EYES_WAIT_MS = 2400
    const val LOADING_MS = 1500
    /** 카드의 토리가 사용자를 본 뒤 아래를 내려다보기까지. */
    const val TORI_LOOK_DOWN_MS = 750L

    // ── 홈과 듣기 ── 109 · 202 · 203
    /** 버튼 그룹의 오른쪽 칸이 안쪽 폭에서 차지하는 비율. 360dp 폰에서 187이고 두 눈과 「듣고 있어요」가 딱 들어간다. */
    const val TALK_RIGHT_RATIO = 0.607f
    const val TALK_CELL_PADDING_DP = 16f
    /** 아이콘이나 두 눈과 글 사이. 카드의 버튼보다 넓다. */
    const val TALK_CELL_GAP_DP = 10f
    const val TALK_CELL_ICON_DP = 26f
    /** 마이크가 이 안에 열리면 기다리는 모습을 거치지 않고 바로 듣는 모습이 된다. */
    const val MIC_OPEN_WAIT_MS = 500L

    // 상단 바: 왼쪽에 로고나 뒤로, 오른쪽에 작은 버튼 하나
    const val TOP_BAR_HEIGHT_DP = 56f
    const val TOP_BAR_PADDING_DP = 20f
    /** 뒤로 화살표는 누르는 자리가 넓어서 화면 끝에 더 붙여야 그림이 글과 나란해 보인다. */
    const val BACK_INSET_DP = 4f
    const val BACK_ICON_DP = 26f
    /** 잎 위에 놓인 작은 버튼은 둘레를 바탕색으로 이만큼 비운다. */
    const val SMALL_BUTTON_HALO_DP = 6f

    /** 토리의 가장 큰 너비. 자리가 모자라면 줄이고, [TALK_TORI_LEAST_DP]보다 작아지면 뺀다. */
    const val HOME_TORI_DP = 255f
    /** 알림이나 배너가 있는 홈. 토리가 조금 작아야 인사가 상단 바에 붙지 않는다. */
    const val HOME_TORI_NOTICE_DP = 190f
    /** 다른 앱 위의 듣기(202). */
    const val LISTEN_TORI_DP = 112f
    const val TALK_TORI_LEAST_DP = 60f
    /** 토리가 앉는 자리의 높이. 너비에 곱한다. 토리의 높이(1.16배)에 꼭지 위 여유를 조금 더한 값이다. */
    const val TALK_SEAT_RATIO = 1.17f
    /** 글의 길이가 달라져 토리의 크기가 바뀔 때. */
    const val TALK_TORI_RESIZE_MS = 300
    /** 버튼 그룹이 토리의 밑을 가리는 만큼. */
    const val TALK_TORI_OVERLAP_DP = 8f
    /** 토리를 누르는 동안 손가락이 이보다 많이 움직이면 누른 것이 아니라 쓸고 지나간 것으로 본다. */
    const val TALK_TORI_TAP_SLOP_DP = 16f
    const val TALK_BOTTOM_DP = 20f
    /** 토리를 뺄 만큼 좁을 때 버튼 그룹 아래의 여백. */
    const val TALK_BOTTOM_TIGHT_DP = 8f

    // 홈의 글
    const val HOME_WORDS_PADDING_DP = 24f
    const val HOME_WORDS_GAP_DP = 32f
    const val HOME_EXAMPLE_GAP_DP = 8f
    /** 들은 말은 여기까지만 보인다. 길어도 토리와 버튼이 밀려나지 않게. */
    const val HEARD_MAX_LINES = 3
    // 홈의 알림(109.4 · 109.5 · 109.7 · 109.12). 읽는 상자(READ_BOX) 안에 버튼 하나
    const val NOTICE_TOP_GAP_DP = 14f
    const val NOTICE_PADDING_TOP_DP = 18f
    const val NOTICE_PADDING_DP = 16f
    const val NOTICE_GAP_DP = 14f
    const val NOTICE_LINE_GAP_DP = 2f
    // 배너(109.10)
    const val BANNER_TOP_GAP_DP = 4f
    const val BANNER_PADDING_X_DP = 16f
    const val BANNER_PADDING_Y_DP = 10f
    const val BANNER_ICON_DP = 20f
    const val BANNER_ICON_GAP_DP = 10f
    /** 18에서 줄 사이가 좁은 글(배너 · 스낵바 · 이름 아래의 설명). */
    const val NOTE_LINE_EM = 1.45f

    // 홈의 참나무 잎 그림(home_leaves). 폭 360dp를 기준으로 가운데 맞춰 놓고, 넓은 폰에서는 폭에 맞춰 키운다
    const val LEAVES_BASE_DP = 360f
    const val LEAVES_LEFT_DP = -46f
    const val LEAVES_WIDTH_DP = 430f
    const val LEAVES_HEIGHT_DP = 645f
    /** 그림의 아래가 바탕으로 옅어지기 시작하는 곳. */
    const val LEAVES_FADE_TOP_DP = 400f

    // 홈의 말하기: 원, 원 안의 그림, 원과 이름 사이, 이름과 흰 버튼 사이
    const val TALK_CIRCLE_DP = 72f
    const val TALK_CIRCLE_ICON_DP = 38f
    const val TALK_NAME_GAP_DP = 6f
    const val TALK_BUTTONS_GAP_DP = 24f
    /** 듣는 중 고리의 크기. 원에 곱한다. 소리가 없을 때와 가장 클 때. */
    const val TALK_RING_LEAST = 1.16f
    const val TALK_RING_MOST = 1.28f
    const val TALK_BEAT_MS = 2000
    /** 토리의 바닥과 말하기 원 사이. */
    const val HOME_TORI_GAP_DP = 40f
    const val HOME_BOTTOM_DP = 26f

    /** 글이 바뀔 때 새 글이 나타나고, 말을 시작하면 예시가 사라지는 시간. 잎은 듣는 동안에도 그대로다. */
    const val WORDS_FADE_MS = 200
    /** 홈에 들어왔을 때 한 번 웃기까지, 그리고 웃는 동안. */
    const val HOME_SMILE_AFTER_MS = 1300L
    const val HOME_SMILE_MS = 1100L

    // 다른 앱 위의 듣기(202)
    /** 말풍선의 꼬리 끝이 토리의 꼭지에 닿는다. */
    const val LISTEN_WORDS_GAP_DP = -1f
    const val LISTEN_BUBBLE_MAX_WIDTH_DP = 300f
    const val LISTEN_BUBBLE_PADDING_X_DP = 18f
    const val LISTEN_BUBBLE_PADDING_Y_DP = 12f
    const val LISTEN_TAIL_WIDTH_DP = 20f
    const val LISTEN_TAIL_HEIGHT_DP = 10f
    /**
     * 딤의 맨 위를 한 겹 더 어둡게 해서 「그만하기」가 뒤 앱의 아이콘과 겹쳐 보이지 않게 한다. 어두운 화면에도 그린다.
     * 상태 표시줄 아래로 [DIM_TOP_SOLID_DP]까지 고르고 [DIM_TOP_HEIGHT_DP]에서 사라진다(견본의 상태 표시줄 36에서는 60과 148).
     */
    const val DIM_TOP_ARGB = 0xB312181B
    const val DIM_TOP_SOLID_DP = 24f
    const val DIM_TOP_HEIGHT_DP = 112f

    // 글자로 쓰기(203). 입력란의 면은 버튼 그룹과 같다
    const val WRITE_GAP_DP = 4f
    const val WRITE_TEXT_PADDING_X_DP = 4f
    const val WRITE_TEXT_PADDING_Y_DP = 8f
    const val WRITE_MAX_LINES = 3
    const val WRITE_ICON_DP = 26f
    const val WRITE_SEND_ICON_DP = 24f
    /** 마이크를 쓸 수 없어 아이콘이 없을 때 글 앞의 여백. */
    const val WRITE_NO_MIC_DP = 12f
    const val WRITE_KEYBOARD_GAP_DP = 8f

    // ── 설정과 입력 ── 도토리 앱의 100번대 화면에만 쓰는 값. 위의 「목록」 「고르기와 입력」에 있는 것은 그것을 쓴다
    // 화면의 레이아웃. 뒤로는 그대로 있고, 화면 이름부터 내용과 함께 밀린다
    const val SCREEN_SIDE_DP = 20f
    const val SCREEN_TITLE_TOP_DP = 4f
    const val SCREEN_TITLE_BOTTOM_DP = 14f
    /** 목록의 끝에 비워 두는 높이. 스낵바가 떠도 마지막 줄이 그 위에 온다. */
    const val SCREEN_END_DP = 76f
    /** 밀리는 글이 아래 끝(내비게이션 바나 고정한 버튼의 바로 위)에서 옅어지는 높이. */
    const val SCREEN_FADE_DP = 14f
    /** 고정한 버튼: 위의 글과의 사이, 내비게이션 바나 키보드와의 사이. */
    const val DOCK_GAP_DP = 12f
    const val DOCK_BOTTOM_DP = 20f

    // 목록의 줄. 이름은 왼쪽, 지금 값은 오른쪽
    const val SETTING_ROW_PADDING_Y_DP = 8f
    /** 설명이 있는 줄은 위아래를 더 비우고, 설명은 이름 줄 아래에 이만큼 띄운다. */
    const val SETTING_NOTE_ROW_PADDING_Y_DP = 14f
    const val SETTING_NOTE_GAP_DP = 2f
    const val SETTING_STATE_GAP_DP = 10f
    const val SETTING_ARROW_GAP_DP = 8f
    /** 화살표 그림은 스스로 여백을 갖고 있어, 그만큼 오른쪽으로 내보내야 끝이 맞는다. */
    const val SETTING_ARROW_OUT_DP = 4f
    /** 글자가 이 배율부터는 스위치 줄의 「켜짐」을 이름 아래로 내린다. 긴 이름이 스위치를 밀어내지 않게. */
    const val SETTING_LARGE_SCALE = 1.4f
    const val SETTING_GROUP_LINE_DP = 1f
    const val GROUP_TITLE_TOP_DP = 6f
    const val GROUP_TITLE_BOTTOM_DP = 2f
    /** 설정 첫 줄의 작은 토리. */
    const val ACCOUNT_TORI_WIDTH_DP = 44f
    const val ACCOUNT_TORI_DP = 52f
    /** 셋 가운데 하나: 칸의 안쪽과 그 위의 이름. */
    const val SEGMENT_CELL_PADDING_DP = 4f
    const val SEGMENT_NAME_TOP_DP = 8f
    const val SEGMENT_NAME_GAP_DP = 10f
    /** 앱 목록을 읽는 중에 보일 이름 막대의 너비. 이름처럼 보이게 줄마다 다르다. */
    val LOADING_APP_WIDTHS_DP = listOf(92f, 58f, 74f, 50f, 104f, 84f, 84f, 72f, 48f)
    const val APP_ICON_CORNER_DP = 11f
    // 빈 목록: 토리와 한 문장
    const val EMPTY_TOP_DP = 70f
    const val EMPTY_TORI_DP = 118f
    const val EMPTY_GAP_DP = 18f
    // 미리보기 상자: 안내할 때 실제로 보게 될 말풍선과 토리
    const val PREVIEW_TOP_DP = 16f
    const val PREVIEW_TOP_IN_GROUP_DP = 20f
    const val PREVIEW_PADDING_TOP_DP = 22f
    const val PREVIEW_PADDING_X_DP = 16f
    const val PREVIEW_PADDING_BOTTOM_DP = 20f
    const val PREVIEW_GAP_DP = 12f
    const val PREVIEW_TORI_WIDTH_DP = 60f
    const val PREVIEW_TORI_DP = 69f
    const val PREVIEW_BUBBLE_MAX_WIDTH_DP = 210f
    /**
     * 설정의 「글자 크기」. 폰의 글자 배율에 곱한다. 본문 20이 「크게」에서 24, 「아주 크게」에서 28이 된다.
     * 안드로이드는 배율이 커질수록 큰 글자를 덜 키우므로(28은 29 · 30.6이 된다) 1.2 · 1.4를 그대로 쓰면 본문이 그만큼 커지지 않는다.
     */
    const val TEXT_SIZE_LARGE = 1.333f
    const val TEXT_SIZE_LARGEST = 1.625f
    /**
     * 폰의 배율과 곱해 이 배율을 넘으면, 넘는 만큼은 [TEXT_SIZE_BEYOND]만 더한다. 안드로이드가 큰 글자를 덜 키우는 표는 200%에서 끝난다.
     * 그대로 곱하면 폰이 130%인 사람에게 화면 이름이 59로 보인다.
     */
    const val TEXT_SIZE_MOST = 2f
    const val TEXT_SIZE_BEYOND = 0.2f

    // 다이얼로그 · 스낵바
    const val DIALOG_PADDING_TOP_DP = 28f
    const val DIALOG_ACTIONS_GAP_DP = 24f
    const val SNACKBAR_PADDING_START_DP = 16f
    const val SNACKBAR_PADDING_END_DP = 8f
    const val SNACKBAR_PADDING_Y_DP = 6f
    const val SNACKBAR_GAP_DP = 12f
    const val SNACKBAR_BUTTON_PADDING_DP = 16f

    // 안 된 까닭 한 줄
    const val ERROR_ICON_DP = 22f
    const val ERROR_GAP_DP = 8f

    // 입력 화면(104 · 105). 위에서부터 제목, 까닭(번호나 안 된 까닭), 입력란이고 버튼은 키보드 바로 위에 붙는다
    const val FORM_NOTE_TOP_DP = 4f
    const val FORM_ERROR_TOP_DP = 10f
    /** 입력란 위의 간격. 글자를 키워 자리가 모자라면 [FORM_FIELD_TOP_TIGHT_DP]까지 줄인다. */
    const val FORM_FIELD_TOP_DP = 20f
    const val FORM_FIELD_TOP_TIGHT_DP = 6f
    // 작은 폰에서 글자까지 이만큼 키우면 버튼의 위아래도 줄이고 남은 시간을 뺀다. 키보드 위에 까닭과 입력란이 함께 보이게
    const val FORM_TIGHT_SCALE = 1.5f
    const val FORM_TIGHT_HEIGHT_DP = 700f
    const val DOCK_GAP_TIGHT_DP = 4f
    const val DOCK_BOTTOM_TIGHT_DP = 8f
    /** 남은 시간이 있는 줄은 글이 작아 위를 덜 비운다. */
    const val TIME_ROW_TOP_DP = 4f
    /** 입력란의 글이 커지는 한도. 화면 폭에 곱한다. 폰 글자를 200%로 키워도 휴대폰 번호 13글자가 한 줄에 다 보이게. */
    const val INPUT_MAX_TEXT_RATIO = 0.074f
    const val INPUT_MAX_HINT_RATIO = 0.062f
    const val INPUT_OFF_EDGE_DP = 1f
    /** 비어 있을 때 커서와 예시 글 사이. */
    const val INPUT_HINT_START_DP = 4f
    /** 칸 오른쪽 끝의 지우기. 누르는 자리는 [MIN_TOUCH_TARGET_DP]다. */
    const val INPUT_CLEAR_INSET_DP = 2f
    const val INPUT_CLEAR_DP = 30f
    const val INPUT_CLEAR_ICON_DP = 18f
    /** 인증번호 칸의 커서. 실제 입력란은 보이지 않아 따로 그린다. */
    const val CARET_WIDTH_DP = 2f
    const val CARET_HEIGHT_EM = 1.15f
    const val CARET_BLINK_MS = 550L
    const val TIME_GAP_DP = 10f

    // 약관 동의 시트(103)와 약관 전문(103.4 · 110.17)
    const val SHEET_PADDING_TOP_DP = 26f
    const val AGREE_TOP_DP = 14f
    const val AGREE_PADDING_X_DP = 14f
    const val AGREE_PADDING_Y_DP = 6f
    const val AGREE_ROW_PADDING_Y_DP = 4f
    const val AGREE_GAP_DP = 12f
    const val CHECKBOX_ICON_DP = 17f
    /** 내용 보기 화살표가 시트 안쪽 여백으로 나가는 폭. */
    const val AGREE_ARROW_OUT_DP = 12f
    const val AGREE_MISSING_EDGE_DP = 2f
    const val AGREE_MISSING_GAP_DP = 6f
    const val AGREE_ERROR_BOTTOM_DP = 10f
    const val AGREE_NOTE_TOP_DP = 16f
    const val AGREE_NOTE_BOTTOM_DP = 8f
    const val TERMS_FADE_DP = 30f
    const val TERMS_SUMMARY_PADDING_DP = 16f
    const val TERMS_SUMMARY_GAP_DP = 8f
    const val TERMS_SUMMARY_BOTTOM_DP = 26f
    const val TERMS_SUMMARY_DOT_DP = 4f
    const val TERMS_SUMMARY_INDENT_DP = 14f
    const val TERMS_TITLE_TOP_DP = 30f
    const val TERMS_TITLE_BOTTOM_DP = 8f
    const val TERMS_LINE_GAP_DP = 6f
    const val TERMS_PARAGRAPH_GAP_DP = 10f
    const val TERMS_INDENT_DP = 20f
    const val TERMS_DOT_DP = 6f
    const val TERMS_LINE_EM = 1.62f

    // 접근성 안내(106)와 순서 그림. 그림은 폰의 설정 화면이라 색도 폰의 것이고, 도토리의 글자 크기를 따르지 않는다
    const val PERMISSION_TITLE_TOP_DP = 14f
    const val PERMISSION_SIDE_DP = 24f
    const val PICTURE_TOP_DP = 20f
    const val PICTURE_WIDTH_DP = 302f
    const val PICTURE_HEIGHT_DP = 271f
    const val PICTURE_MIN_HEIGHT_DP = 200f
    const val PICTURE_FRAME_DP = 5f
    const val PICTURE_FRAME_ARGB = 0xFF4A433D
    const val PICTURE_FRAME_DARK_ARGB = 0xFF5A524B
    const val PICTURE_CORNER_DP = 34f
    const val PICTURE_FADE_DP = 26f
    const val PICTURE_CAPTION_TOP_DP = 18f
    const val PERMISSION_CALM_TOP_DP = 14f
    /** 버튼 바로 위 글과 버튼 사이는 이것과 [DOCK_GAP_DP]를 더한 20이다. */
    const val PERMISSION_CALM_BOTTOM_DP = 8f
    /** 다음 장으로 넘어가기까지. 끝나면 처음부터 되풀이한다. */
    const val PICTURE_STEP_MS = 4500L
}
