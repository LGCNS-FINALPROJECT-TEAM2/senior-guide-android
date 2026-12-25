package kr.co.lgcns.dotori.guide.engine

import kotlinx.serialization.json.*
import kr.co.lgcns.dotori.perception.bounds.PixelBox
import kr.co.lgcns.dotori.perception.resolver.*
import org.junit.Assert.*
import org.junit.Test

class RailSelectionTest {
    private val box = PixelBox(12, 10, 40, 20)
    private val other = PixelBox(12, 30, 40, 40)
    private val screen = RailTargets(1, PixelBox(0, 0, 100, 100), emptyList(),
        labels = listOf(LocalLabel("대전", box), LocalLabel("대전역", other)))
    private val selector = buildJsonObject { put("role", "BUTTON"); put("text", "{arrival}") }
    private val slots = mapOf("arrival" to "대전")

    @Test fun onlyVisibleUnambiguousLiveStationCanBeHighlighted() {
        assertEquals(box, screen.selection(selector, slots))
        assertNull(screen.selection(selector, emptyMap()))
        assertNull(screen.copy(covers = listOf(box)).selection(selector, slots))
        assertNull(screen.copy(scrolling = true).selection(selector, slots))
        assertNull(screen.copy(labels = screen.labels + LocalLabel("대전", other)).selection(selector, slots))
        assertNull(screen.copy(viewport = PixelBox(0, 0, 20, 20)).selection(selector, slots))
    }

    @Test fun sameBoxIsSafeOnlyForOneOwner() {
        val first = LocalLabel("대전", box, 1)
        val duplicate = screen.copy(labels = listOf(first, first))
        assertEquals(box, duplicate.selection(selector, slots))
        assertNull(screen.copy(labels = listOf(first, first.copy(owner = 2))).selection(selector, slots))
    }

    @Test fun stationSwapNeverSubstitutesForDeparture() {
        val home = screen.copy(labels = listOf(LocalLabel("출발역 선택", box), LocalLabel("출발역 바꾸기", other)))
        val from = buildJsonObject {
            put("role", "BUTTON")
            put("text_has", "출발역")
            put("text_not_has", "바꾸기")
        }
        assertEquals(box, home.selection(from, emptyMap()))
    }
}
