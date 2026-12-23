package kr.co.lgcns.dotori.guide.confirm

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ReserveConfirmFlowTest {
    private val delivered = mutableListOf<ReserveChoice>()
    private val ids = mutableListOf<String?>()
    private val flow = ReserveConfirmFlow { id, choice ->
        ids += id
        delivered += choice
    }
    private val full = ReserveJourney("서울 → 대전", "12월 24일(목) 09:00", "5호차 12A")

    @Test fun fullJourneyShowsTheDefaultCard() {
        assertEquals(ReserveCard.Journey(full), flow.show(full))
        assertEquals("서울 → 대전 · 12월 24일(목) 09:00 · 5호차 12A", full.line())
    }

    @Test fun missingSeatAsksToCheckTheSeat() {
        val card = flow.show(full.copy(seat = null))
        assertEquals(ReserveCard.Unreadable(full.copy(seat = null), seatOnly = true), card)
    }

    @Test fun nothingReadAsksToLookDirectly() {
        val card = flow.show(ReserveJourney())
        assertEquals(ReserveCard.Unreadable(ReserveJourney(), seatOnly = false), card)
    }

    @Test fun missingRouteOrDateIsNotSeatOnly() {
        val card = flow.show(full.copy(date = null)) as ReserveCard.Unreadable
        assertFalse(card.seatOnly)
    }

    @Test fun approveIsDeliveredOnceAndAllowsTheReserveButton() {
        flow.show(full)
        assertTrue(flow.approve())
        assertFalse(flow.approve())
        assertFalse(flow.edit())
        assertEquals(listOf(ReserveChoice.APPROVE), delivered)
        assertTrue(flow.isApproved)
    }

    @Test fun editIsDeliveredOnceAndDoesNotAllowTheReserveButton() {
        flow.show(full)
        assertTrue(flow.edit())
        assertFalse(flow.approve())
        assertEquals(listOf(ReserveChoice.EDIT), delivered)
        assertFalse(flow.isApproved)
    }

    @Test fun unreadableCardSendsCheckedForTheApproveButton() {
        flow.show(ReserveJourney())
        assertTrue(flow.approve()) // 「확인했어요」
        assertEquals(listOf(ReserveChoice.CHECKED), delivered)
        assertTrue(flow.isApproved)
    }

    @Test fun theConfirmIdGoesBackWithTheChoice() {
        flow.show(full, confirmId = "c-1")
        flow.edit()
        flow.show(full, confirmId = "c-2")
        flow.approve()
        assertEquals(listOf("c-1", "c-2"), ids)
    }

    @Test fun nothingIsDeliveredWhileChecking() {
        flow.checking()
        assertFalse(flow.approve())
        assertFalse(flow.edit())
        assertTrue(delivered.isEmpty())
    }

    @Test fun nothingIsDeliveredWithoutACard() {
        assertFalse(flow.approve())
        assertTrue(delivered.isEmpty())
        assertFalse(flow.isApproved)
    }

    @Test fun aNewJourneyAsksAgainAndDropsTheOldApproval() {
        flow.show(full)
        flow.approve()
        flow.show(full.copy(seat = "5호차 13A"))
        assertFalse(flow.isApproved)
        assertTrue(flow.approve())
        assertEquals(listOf(ReserveChoice.APPROVE, ReserveChoice.APPROVE), delivered)
    }

    @Test fun closingDropsTheApproval() {
        flow.show(full)
        flow.approve()
        flow.close()
        assertFalse(flow.isApproved)
        assertFalse(flow.approve())
    }
}
