package kr.co.lgcns.dotori.ui.theme

import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import kr.co.lgcns.dotori.ui.design.DotoriTokens as T

/** 도토리의 색. 값과 뜻은 [T]에만 있다. 화면 코드는 `LocalDotoriColors.current`로 읽는다. */
@Immutable
data class DotoriColors(
    val ink: Color, val inkPressed: Color, val onInk: Color,
    val sub: Color, val faint: Color, val hint: Color,
    val line: Color, val edge: Color,
    val soft: Color, val softPressed: Color,
    val background: Color, val card: Color,
    val dim: Color, val dimLow: Color,
    val working: Color, val onWorking: Color,
    val say: Color, val onSay: Color,
    val error: Color,
    val segmentSelected: Color,
    val iconValue: Color,
    val action2: Color, val action2Pressed: Color, val action2Line: Color,
    val sky: Color,
    /** 어두운 화면이면 그림자를 두지 않는다. */
    val dark: Boolean,
    val homeGroupBorder: Color,
)

internal val LightDotoriColors = DotoriColors(
    ink = Color(T.INK_ARGB), inkPressed = Color(T.INK_PRESSED_ARGB), onInk = Color(T.ON_INK_ARGB),
    sub = Color(T.SUB_ARGB), faint = Color(T.FAINT_ARGB), hint = Color(T.HINT_ARGB),
    line = Color(T.LINE_ARGB), edge = Color(T.EDGE_ARGB),
    soft = Color(T.SOFT_ARGB), softPressed = Color(T.SOFT_PRESSED_ARGB),
    background = Color(T.BACKGROUND_ARGB), card = Color(T.CARD_ARGB),
    dim = Color(T.DIM_ARGB), dimLow = Color(T.DIM_LOW_ARGB),
    working = Color(T.WORKING_ARGB), onWorking = Color(T.ON_WORKING_ARGB),
    say = Color(T.SAY_ARGB), onSay = Color(T.ON_SAY_ARGB),
    error = Color(T.ERROR_ARGB),
    segmentSelected = Color(T.SEGMENT_SELECTED_ARGB),
    iconValue = Color(T.ICON_VALUE_ARGB),
    action2 = Color(T.ACTION_2_ARGB), action2Pressed = Color(T.ACTION_2_PRESSED_ARGB), action2Line = Color(T.ACTION_2_LINE_ARGB),
    sky = Color(T.HOME_SKY_ARGB), dark = false,
    homeGroupBorder = Color(T.HOME_GROUP_BORDER_ARGB),
)

internal val DarkDotoriColors = DotoriColors(
    ink = Color(T.INK_DARK_ARGB), inkPressed = Color(T.INK_PRESSED_DARK_ARGB), onInk = Color(T.ON_INK_DARK_ARGB),
    sub = Color(T.SUB_DARK_ARGB), faint = Color(T.FAINT_DARK_ARGB), hint = Color(T.HINT_DARK_ARGB),
    line = Color(T.LINE_DARK_ARGB), edge = Color(T.EDGE_DARK_ARGB),
    soft = Color(T.SOFT_DARK_ARGB), softPressed = Color(T.SOFT_PRESSED_DARK_ARGB),
    background = Color(T.BACKGROUND_DARK_ARGB), card = Color(T.CARD_DARK_ARGB),
    dim = Color(T.DIM_DARK_ARGB), dimLow = Color(T.DIM_LOW_ARGB),
    working = Color(T.WORKING_ARGB), onWorking = Color(T.ON_WORKING_ARGB),
    say = Color(T.SAY_DARK_ARGB), onSay = Color(T.ON_SAY_ARGB),
    error = Color(T.ERROR_DARK_ARGB),
    segmentSelected = Color(T.SEGMENT_SELECTED_DARK_ARGB),
    iconValue = Color(T.ICON_VALUE_DARK_ARGB),
    action2 = Color(T.ACTION_2_DARK_ARGB), action2Pressed = Color(T.ACTION_2_PRESSED_DARK_ARGB), action2Line = Color(T.ACTION_2_LINE_DARK_ARGB),
    sky = Color(T.HOME_SKY_DARK_ARGB), dark = true,
    homeGroupBorder = Color(T.HOME_GROUP_BORDER_DARK_ARGB),
)

val LocalDotoriColors = staticCompositionLocalOf { LightDotoriColors }
