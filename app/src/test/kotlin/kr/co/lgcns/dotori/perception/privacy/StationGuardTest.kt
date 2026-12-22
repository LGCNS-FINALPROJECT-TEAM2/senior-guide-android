package kr.co.lgcns.dotori.perception.privacy

import kr.co.lgcns.dotori.perception.bounds.Position
import kr.co.lgcns.dotori.perception.resolver.PositionSamples
import org.junit.Assert.*
import org.junit.Test

class StationGuardTest {
    private val guard = StationGuard(true)
    private val placeholder = "역 이름 또는 초성 입력"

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
