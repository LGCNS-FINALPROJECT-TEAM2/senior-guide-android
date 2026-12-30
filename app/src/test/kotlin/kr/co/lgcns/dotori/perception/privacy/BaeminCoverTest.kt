package kr.co.lgcns.dotori.perception.privacy

import android.view.accessibility.AccessibilityWindowInfo
import kr.co.lgcns.dotori.guide.response.C1Target
import kr.co.lgcns.dotori.perception.bounds.PixelBox
import kr.co.lgcns.dotori.perception.bounds.Position
import kr.co.lgcns.dotori.perception.parser.BaeminNode
import kr.co.lgcns.dotori.perception.parser.collectBaeminScreen
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** 좌표는 갤럭시 S24 울트라의 가게 화면 실측이고, 메뉴 이름은 가상 값이다. */
class BaeminCoverTest {
    private val screen = PixelBox(0, 0, 1080, 2340)
    private val density = 3.375f
    private val row = PixelBox(0, 478, 1080, 954)
    private val handle = BaeminCover(AccessibilityWindowInfo.TYPE_SYSTEM, "com.sec.android.app.launcher", PixelBox(1033, 460, 1080, 802))

    /** 읽기 코드와 같은 순서로 손잡이를 빼고 메뉴 줄의 위치를 묻는다. */
    private fun position(vararg above: BaeminCover, popup: Boolean = false): Position {
        val nodes = mutableListOf(BaeminNode(null, screen),
            BaeminNode(0, row, clickable = true, hasLabel = true, label = BaeminLabel("가상 메뉴", null)))
        if (popup) nodes += listOf(
            BaeminNode(0, PixelBox(0, 0, 1080, 1200), clickable = true, hasLabel = true, closeLabel = true),
            BaeminNode(0, PixelBox(0, 1200, 1080, 2340)),
            BaeminNode(3, PixelBox(40, 1240, 1040, 1300), hasLabel = true, timeSaleLabel = true),
            BaeminNode(3, PixelBox(40, 2200, 1040, 2300), clickable = true, hasLabel = true, closeLabel = true),
        )
        val covers = above.filterNot { it.isEdgeHandle(screen, density) }.map { it.bounds }
        return collectBaeminScreen("s", screen, nodes, covers)!!.guidePosition(C1Target(1, null), "s")
    }

    @Test fun edgeHandleDoesNotHoldTheMenu() {
        assertTrue(handle.isEdgeHandle(screen, density))
        assertTrue("왼쪽에 둔 손잡이", handle.copy(bounds = PixelBox(0, 460, 47, 802)).isEdgeHandle(screen, density))
        assertEquals(Position.Highlight(row), position(handle))
    }

    @Test fun everyOtherWindowStillHoldsTheMenu() {
        for ((name, cover) in listOf(
            "주인을 모르는 얇은 창" to handle.copy(owner = null),
            "다른 앱의 얇은 창" to handle.copy(owner = "com.example.other"),
            "시스템 창이 아님" to handle.copy(type = AccessibilityWindowInfo.TYPE_APPLICATION),
            "화면 끝에서 떨어짐" to handle.copy(bounds = PixelBox(900, 460, 947, 802)),
            "열린 엣지 패널" to handle.copy(bounds = PixelBox(700, 300, 1080, 1900)),
            "화면만큼 긴 창" to handle.copy(bounds = PixelBox(1033, 0, 1080, 2340)),
            "팝업" to BaeminCover(AccessibilityWindowInfo.TYPE_SYSTEM, "com.android.systemui", PixelBox(100, 300, 980, 1500)),
        )) {
            assertFalse(name, cover.isEdgeHandle(screen, density))
            assertEquals(name, Position.Hold.COVERED, position(cover))
            assertEquals("$name + 손잡이", Position.Hold.COVERED, position(handle, cover))
        }
    }

    @Test fun baeminPopupStillHoldsTheMenuUnderTheHandle() {
        assertEquals(Position.Hold.COVERED, position(popup = true))
        assertEquals(Position.Hold.COVERED, position(handle, popup = true))
    }

    @Test fun trialNoteHasNoForeignAppName() {
        assertEquals("엣지손잡이(종류=3 1033,460-1080,802)", handle.note(screen, density))
        assertFalse("example" in handle.copy(owner = "com.example.other").note(screen, density))
    }
}
