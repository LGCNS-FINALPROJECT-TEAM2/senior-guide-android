package kr.co.lgcns.dotori.guide.highlight

import kr.co.lgcns.dotori.interaction.overlay.Box
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class HighlightSessionTest {
    private val session = HighlightSession()

    /** 코레일톡 7.1.5 실측 출발 버튼(석주님 12/22), 그 밖은 시험용 위치. */
    private val departure = Box(101f, 496f, 472f, 631f)
    private val daejeon = Box(40f, 1200f, 1040f, 1340f)
    private val daejeonAfterScroll = Box(40f, 900f, 1040f, 1040f)
    private val train = Box(40f, 700f, 1040f, 880f)

    private fun show(step: String, target: Box, seq: Long) = session.confirmed(step, target, "$step 안내", seq)

    @Test fun firstCoordinatesShowAndSpeakOnce() {
        val cmd = show("302", departure, 1)
        assertEquals(HighlightCommand.Show("302", departure, "302 안내", speak = true), cmd)
        session.displayed("302")
        assertEquals("같은 좌표가 다시 와도 다시 그리거나 읽지 않는다", HighlightCommand.Keep, show("302", departure, 2))
    }

    @Test fun replays302Then305Then303WithOnlyTheNewPosition() {
        assertTrue((show("302", departure, 1) as HighlightCommand.Show).speak)
        session.displayed("302")
        val s305 = show("305", daejeon, 2) as HighlightCommand.Show
        assertEquals(daejeon, s305.target)
        assertTrue(s305.speak)
        session.displayed("305")
        val s303 = show("303", train, 3) as HighlightCommand.Show
        assertEquals("화면에는 새 위치 하나만", train, s303.target)
        assertTrue(s303.speak)
    }

    @Test fun scrollHidesAndOldCoordinatesAreNotReused() {
        show("305", daejeon, 1); session.displayed("305")
        assertEquals(HighlightCommand.Hide(HideReason.SCROLLING), session.scrollStarted(issuedSeq = 2))
        assertEquals("스크롤 중 도착한 좌표는 쓰지 않는다", HighlightCommand.Keep, show("305", daejeonAfterScroll, 3))
        session.scrollSettled()
        assertEquals("스크롤 전에 보낸 요청(2번)의 늦은 응답은 버린다", HighlightCommand.Keep, show("305", daejeon, 2))
        assertFalse(session.isShowing)
    }

    @Test fun simpleRestoreAfterScrollDoesNotSpeakAgain() {
        show("305", daejeon, 1); session.displayed("305")
        session.scrollStarted(issuedSeq = 1)
        session.scrollSettled()
        val restored = show("305", daejeonAfterScroll, 2) as HighlightCommand.Show
        assertEquals(daejeonAfterScroll, restored.target)
        assertFalse("같은 단계 복구는 음성 · 진동 0회", restored.speak)
    }

    @Test fun lateResponseIsIgnored() {
        show("302", departure, 5); session.displayed("302")
        assertEquals(HighlightCommand.Keep, show("305", daejeon, 4))
    }

    @Test fun unexpectedScreenRemovesAtOnceAndWaitsForNewCoordinates() {
        show("303", train, 1); session.displayed("303")
        assertEquals(HighlightCommand.Hide(HideReason.UNEXPECTED_SCREEN), session.unexpectedScreen(issuedSeq = 2))
        assertEquals("옛 화면에 보낸 요청의 응답은 버린다", HighlightCommand.Keep, show("303", train, 2))
        assertTrue(show("303", train, 3) is HighlightCommand.Show)
    }

    @Test fun waitHidesTheHighlight() {
        show("302", departure, 1); session.displayed("302")
        assertEquals(HighlightCommand.Hide(HideReason.WAITING), session.waiting())
        val back = show("302", departure, 2) as HighlightCommand.Show
        assertFalse("대기 뒤 같은 단계로 돌아오면 다시 읽지 않는다", back.speak)
    }

    @Test fun nothingShowsOrSpeaksAfterCancel() {
        show("302", departure, 1); session.displayed("302")
        assertEquals(HighlightCommand.Hide(HideReason.CANCELLED), session.cancel())
        assertEquals(HighlightCommand.Keep, show("305", daejeon, 2))
        assertEquals(HighlightCommand.Keep, session.scrollStarted(3))
        assertEquals(HighlightCommand.Keep, session.waiting())
        assertEquals(HighlightCommand.Keep, session.cancel())
        assertTrue(session.isClosed)
        assertFalse(session.isShowing)
    }

    @Test fun cancelWithNothingShownHasNothingToHide() {
        assertEquals(HighlightCommand.Keep, session.cancel())
        assertEquals(HighlightCommand.Keep, show("302", departure, 1))
    }

    @Test fun failedDisplayDoesNotCountAsSpoken() {
        show("302", departure, 1)
        session.displayFailed()
        val retry = show("302", departure, 2) as HighlightCommand.Show
        assertTrue("표시 성공 전에는 읽지 않았으니 다시 시도할 때 읽는다", retry.speak)
    }

    @Test fun hidingWhenNothingIsShownIsANoOp() {
        assertEquals(HighlightCommand.Keep, session.waiting())
        assertEquals(HighlightCommand.Keep, session.unexpectedScreen(0))
    }

    @Test fun bubbleOnlyFollowsTheSameRules() {
        val s = HighlightSession()
        val first = s.bubble("300", "코레일톡 첫 화면이에요", 1)
        assertTrue(first is HighlightCommand.Show && first.target == null && first.speak)
        s.displayed("300")
        assertEquals(HighlightCommand.Keep, s.bubble("300", "코레일톡 첫 화면이에요", 2))
        s.unexpectedScreen(2)
        assertEquals(HighlightCommand.Keep, s.bubble("300", "코레일톡 첫 화면이에요", 2)) // 늦은 응답
        s.cancel()
        assertEquals(HighlightCommand.Keep, s.bubble("301", "다음", 9))
    }
}
