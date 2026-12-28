package kr.co.lgcns.dotori.ui.design

import kr.co.lgcns.dotori.ui.component.ButtonSpill
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import kotlin.math.pow
import kr.co.lgcns.dotori.ui.design.DotoriTokens as T

class DotoriTokensTest {
    private fun light(argb: Long): Double {
        fun c(shift: Int) = ((argb shr shift and 255) / 255.0).let { if (it <= .03928) it / 12.92 else ((it + .055) / 1.055).pow(2.4) }
        return .2126 * c(16) + .7152 * c(8) + .0722 * c(0)
    }

    private fun contrast(a: Long, b: Long): Double = (maxOf(light(a), light(b)) + .05) / (minOf(light(a), light(b)) + .05)

    /** 투명도가 있는 [top]을 [under] 위에 올렸을 때 보이는 색. */
    private fun over(top: Long, under: Long): Long {
        val alpha = (top shr 24 and 255) / 255.0
        fun c(shift: Int) = ((top shr shift and 255) * alpha + (under shr shift and 255) * (1 - alpha)).toLong() shl shift
        return 0xFF000000 or c(16) or c(8) or c(0)
    }

    private fun check(least: Double, vararg pairs: Triple<String, Long, Long>) = pairs.forEach { (name, front, back) ->
        assertTrue("$name ${"%.2f".format(contrast(front, back))}", contrast(front, back) >= least)
    }

    /** 화면 명세: 읽을 글은 7:1 이상. */
    @Test fun everyTextKeepsSevenToOneOnLightScreens() = check(
        7.0,
        Triple("제목", T.INK_ARGB, T.CARD_ARGB), Triple("까닭과 묻는 말", T.SUB_ARGB, T.CARD_ARGB),
        Triple("바탕 위의 글", T.INK_ARGB, T.BACKGROUND_ARGB), Triple("바탕 위의 설명", T.SUB_ARGB, T.BACKGROUND_ARGB),
        Triple("주요 버튼", T.ON_INK_ARGB, T.INK_ARGB), Triple("주요 버튼, 누름", T.ON_INK_ARGB, T.INK_PRESSED_ARGB),
        Triple("보조 버튼", T.INK_ARGB, over(T.ACTION_2_ARGB, T.CARD_ARGB)), Triple("보조 버튼, 누름", T.INK_ARGB, T.SOFT_PRESSED_ARGB),
        Triple("고르지 않은 칸", T.SUB_ARGB, T.SOFT_ARGB), Triple("되돌릴 수 없는 버튼", T.ERROR_ARGB, T.SOFT_ARGB),
        Triple("오류 글", T.ERROR_ARGB, T.BACKGROUND_ARGB), Triple("카드 위의 오류 글", T.ERROR_ARGB, T.CARD_ARGB), Triple("듣는 중", T.ON_WORKING_ARGB, T.WORKING_ARGB),
        Triple("토리의 말", T.ON_SAY_ARGB, T.SAY_ARGB), Triple("고른 칸", T.INK_ARGB, T.SEGMENT_SELECTED_ARGB),
        Triple("스낵바의 버튼", T.ON_SAY_ARGB, over(T.SNACKBAR_BUTTON_ARGB, T.SAY_ARGB)),
        Triple("말풍선", T.ON_BUBBLE_ARGB, T.BUBBLE_ARGB), Triple("맑은 카드의 묻는 말, 뒤가 검은 앱", T.SUB_ARGB, over(T.GLASS_TOP_ARGB, 0xFF000000)),
    )

    @Test fun everyTextKeepsSevenToOneOnDarkScreens() = check(
        7.0,
        Triple("제목", T.INK_DARK_ARGB, T.CARD_DARK_ARGB), Triple("까닭과 묻는 말", T.SUB_DARK_ARGB, T.CARD_DARK_ARGB),
        Triple("바탕 위의 글", T.INK_DARK_ARGB, T.BACKGROUND_DARK_ARGB), Triple("바탕 위의 설명", T.SUB_DARK_ARGB, T.BACKGROUND_DARK_ARGB),
        Triple("주요 버튼", T.ON_INK_DARK_ARGB, T.INK_DARK_ARGB), Triple("주요 버튼, 누름", T.ON_INK_DARK_ARGB, T.INK_PRESSED_DARK_ARGB),
        Triple("보조 버튼", T.INK_DARK_ARGB, T.ACTION_2_DARK_ARGB), Triple("보조 버튼, 누름", T.INK_DARK_ARGB, T.SOFT_PRESSED_DARK_ARGB),
        Triple("고르지 않은 칸", T.SUB_DARK_ARGB, T.SOFT_DARK_ARGB), Triple("되돌릴 수 없는 버튼", T.ERROR_DARK_ARGB, T.SOFT_DARK_ARGB),
        Triple("오류 글", T.ERROR_DARK_ARGB, T.BACKGROUND_DARK_ARGB), Triple("카드 위의 오류 글", T.ERROR_DARK_ARGB, T.CARD_DARK_ARGB), Triple("듣는 중", T.ON_WORKING_ARGB, T.WORKING_ARGB),
        Triple("토리의 말", T.ON_SAY_ARGB, T.SAY_DARK_ARGB), Triple("고른 칸", T.INK_DARK_ARGB, T.SEGMENT_SELECTED_DARK_ARGB),
        Triple("스낵바의 버튼", T.ON_SAY_ARGB, over(T.SNACKBAR_BUTTON_ARGB, T.SAY_DARK_ARGB)),
    )

    /** 예시 글은 쓴 글보다 옅되 읽을 수 있어야 한다. */
    @Test fun hintKeepsFourAndAHalfToOne() = check(
        4.5,
        Triple("예시 글", T.HINT_ARGB, T.BACKGROUND_ARGB), Triple("예시 글(어두운)", T.HINT_DARK_ARGB, T.BACKGROUND_DARK_ARGB),
        Triple("카드 위의 예시 글(어두운)", T.HINT_DARK_ARGB, T.CARD_DARK_ARGB),
    )

    /** 글이 아닌 표시(화살표 · 테두리 · 스위치)는 3:1 이상. */
    @Test fun marksKeepThreeToOne() = check(
        3.0,
        Triple("값의 아이콘", T.ICON_VALUE_ARGB, T.CARD_ARGB), Triple("값의 아이콘(어두운)", T.ICON_VALUE_DARK_ARGB, T.CARD_DARK_ARGB),
        Triple("화살표", T.FAINT_ARGB, T.SOFT_ARGB), Triple("화살표(어두운)", T.FAINT_DARK_ARGB, T.SOFT_DARK_ARGB),
        Triple("입력란의 테두리", T.FAINT_ARGB, T.BACKGROUND_ARGB), Triple("입력란의 테두리(어두운)", T.FAINT_DARK_ARGB, T.BACKGROUND_DARK_ARGB),
        // 켜진 스위치의 WORKING 면은 3:1이 안 된다. 그래서 스위치 앞에 「켜짐」 · 「꺼짐」을 늘 함께 쓴다.
        Triple("꺼진 스위치의 손잡이", T.SWITCH_THUMB_ARGB, T.FAINT_ARGB), Triple("꺼진 스위치의 손잡이(어두운)", T.SWITCH_THUMB_ARGB, T.FAINT_DARK_ARGB),
    )

    @Test fun touchTargetsAreAtLeastFiftySix() {
        listOf(
            // 버튼은 52로 보이고 누르는 자리만 위아래로 넓다
            T.PRIMARY_BUTTON_HEIGHT_DP + ButtonSpill.value * 2, T.SECONDARY_BUTTON_HEIGHT_DP + ButtonSpill.value * 2, T.TALK_CIRCLE_DP, T.CHOICE_ROW_HEIGHT_DP, T.SETTING_ROW_HEIGHT_DP,
            T.SEGMENT_CELL_HEIGHT_DP, T.INPUT_HEIGHT_DP, T.SNACKBAR_BUTTON_HEIGHT_DP, T.TORI_BUTTON_DP, T.TOP_BAR_HEIGHT_DP,
        ).forEach { assertTrue("$it", it >= T.MIN_TOUCH_TARGET_DP) }
    }

    /** 창의 바탕색은 XML에도 있다. 토큰과 어긋나면 앱이 열릴 때 다른 색이 번쩍인다. */
    @Test fun windowBackgroundMatchesTheTokens() {
        fun colour(folder: String): Long {
            val xml = File("src/main/res/$folder/themes.xml").readText()
            return 0xFF000000 or Regex("windowBackground\">#([0-9A-F]{6})<").find(xml)!!.groupValues[1].toLong(16)
        }
        assertEquals(T.BACKGROUND_ARGB, colour("values"))
        assertEquals(T.BACKGROUND_DARK_ARGB, colour("values-night"))
    }
}
