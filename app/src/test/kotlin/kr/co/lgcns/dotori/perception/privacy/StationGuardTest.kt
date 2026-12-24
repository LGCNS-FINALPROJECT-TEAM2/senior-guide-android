package kr.co.lgcns.dotori.perception.privacy

import kr.co.lgcns.dotori.perception.bounds.Position
import kr.co.lgcns.dotori.perception.resolver.PositionSamples
import org.junit.Assert.*
import org.junit.Test

class StationGuardTest {
    @Test fun paymentEvidenceIsCombinedOnlyWithinOneScreen() {
        for (pair in listOf("12000원" to "결제 동의", "결제 동의" to "12000원")) {
            val guard = StationGuard(true)
            assertTrue(guard.acceptLabel(pair.first, true))
            assertFalse(guard.acceptLabel(pair.second, true))
            assertTrue(StationGuard(true).acceptLabel(pair.second, true))
        }
        assertFalse(StationGuard(true).acceptLabel("보안 키패드", true))
    }

    private val guard = StationGuard(true)
    private val placeholder = "역 이름 또는 초성 입력"

    private fun StationGuard.wrapper(
        password: Boolean = false, marked: Boolean = false, visible: Boolean = true,
        focused: Boolean = false, children: Int = 2, editText: Boolean = true,
        showing: Boolean = false, hint: Boolean = false, selection: Boolean = false,
    ) = skipWrappedSearch(password, marked, visible, focused, children, editText, showing, { hint }, { selection })

    @Test fun wrappedSearchNeedsBothVisibleTabsAndAnIndependentHeading() {
        for (title in listOf("출발역 선택", "도착역 선택")) {
            val g = StationGuard(true)
            assertTrue(g.acceptLabel("가까운 역", false))
            assertTrue(g.wrapper())
            assertTrue(g.acceptLabel(title, true))
            assertNull(g.finish())
            assertTrue(g.acceptLabel("주요역", false, visible = false))
            assertTrue(g.acceptLabel("주요역 안내", false))
            assertNull(g.finish())
            assertTrue(g.acceptLabel("주요역", false))
            assertEquals(true, g.finish())
            assertFalse(g.acceptLabel("비밀번호", true))
        }
    }

    @Test fun tabsAloneOrClickableTitleCannotAuthorizeWrappedSearch() {
        assertTrue(guard.wrapper())
        assertTrue(guard.acceptLabel("가까운 역", false))
        assertTrue(guard.acceptLabel("주요역", false))
        assertTrue(guard.acceptLabel("출발역 선택", false))
        assertNull(guard.finish())
    }

    @Test fun wrappedSearchRejectsActiveSensitiveUnknownAndDuplicateFields() {
        assertFalse(guard.wrapper(password = true))
        assertFalse(guard.wrapper(marked = true))
        assertFalse(guard.wrapper(visible = false))
        assertFalse(guard.wrapper(focused = true))
        assertFalse(guard.wrapper(children = 1))
        assertFalse(guard.wrapper(children = 3))
        assertFalse(guard.wrapper(editText = false))
        assertFalse(guard.wrapper(showing = true))
        assertFalse(guard.wrapper(hint = true))
        assertFalse(guard.wrapper(selection = true))
        assertFalse(StationGuard(false).wrapper())
        assertTrue(guard.wrapper())
        assertFalse(guard.wrapper())
        assertFalse(guard.search())
        val other = StationGuard(true)
        assertTrue(other.search())
        assertFalse(other.wrapper())
    }

    private fun StationGuard.search(hint: String? = placeholder) =
        skipSearch(false, false, true, true, false, true) { hint }

    @Test fun emptySearchAndHeadingAllowMarkerOnlyInEitherOrder() {
        assertTrue(guard.search())
        assertTrue(guard.acceptLabel("도착역 선택", true))
        assertEquals(true, guard.finish())
        val reverse = StationGuard(true)
        assertTrue(reverse.acceptLabel("출발역 선택", true))
        assertTrue(reverse.search())
        assertEquals(true, reverse.finish())
        val station = PositionSamples.screen.copy(station = true)
        assertNull(station.homeFrame())
        assertEquals(Position.Hold.STALE, station.resolve(RailControl.FROM, station.window))
    }

    @Test fun sensitiveOrActiveInputNeverRequestsHint() {
        fun rejected(password: Boolean = false, marked: Boolean = false, leaf: Boolean = true,
                     visible: Boolean = true, focused: Boolean = false, showing: Boolean = true) {
            assertFalse(guard.skipSearch(password, marked, leaf, visible, focused, showing) {
                error("Blocked input must not be inspected")
            })
        }
        rejected(password = true)
        rejected(marked = true)
        rejected(focused = true)
        rejected(showing = false)
        rejected(visible = false)
        rejected(leaf = false)
    }

    @Test fun unknownHintAndDuplicateInputsRejectTraversal() {
        assertFalse(guard.search(null))
        assertFalse(guard.search("검색"))
        assertTrue(guard.search())
        assertFalse(guard.search())
    }

    @Test fun searchWithoutStandaloneHeadingCannotPassAsHome() {
        assertTrue(guard.search())
        assertTrue(guard.acceptLabel("출발역 선택", false))
        assertNull(guard.finish())
    }

    @Test fun conflictingTitlesAndProtectionOverrideStation() {
        assertTrue(guard.acceptLabel("도착역 선택", true))
        assertFalse(guard.acceptLabel("출발역 선택", true))
        assertFalse(guard.acceptLabel("카드 번호", false))
    }

    @Test fun probeStillRejectsEveryInput() {
        val probe = StationGuard(false)
        assertTrue(probe.acceptLabel("출발역 선택", true))
        assertEquals(false, probe.finish())
        assertFalse(probe.search())
    }
}
