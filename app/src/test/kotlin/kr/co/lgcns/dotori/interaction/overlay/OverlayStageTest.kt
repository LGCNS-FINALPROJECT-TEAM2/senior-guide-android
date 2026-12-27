package kr.co.lgcns.dotori.interaction.overlay

import kr.co.lgcns.dotori.ui.tori.ToriPose
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class OverlayStageTest {
    private class FakeTori : ToriOnStage {
        var hidden = false
        override val box: Box? get() = null
        override val dragging = false
        override fun boxWith(areas: List<Box>): Box? = null
        override var pose = ToriPose.Calm
        override fun say(text: String?, pose: ToriPose) = true
        override fun hideForCard(open: Boolean) { hidden = open }
    }

    private val tori = FakeTori()
    private val menu = Any()
    private val booking = Any()

    private val told = mutableListOf<Boolean>()
    private val highlight = CardWatcher { told += it }

    @After fun clear() {
        OverlayStage.unwatch(highlight)
        OverlayStage.behindCard = null
        OverlayStage.onBehindCard = null
        OverlayStage.cardGone(menu)
        OverlayStage.cardGone(booking)
        OverlayStage.leave(tori)
    }

    /** 카드 위에 앉은 토리가 있으므로 버튼은 숨는다. 화면에 토리는 늘 하나다. */
    @Test fun theButtonHidesWhileAnyCardIsOpen() {
        OverlayStage.enter(tori)
        OverlayStage.cardShown(menu)
        assertTrue(tori.hidden)
        OverlayStage.cardShown(booking)
        OverlayStage.cardGone(menu)
        assertTrue("다른 카드가 남아 있음", tori.hidden)
        OverlayStage.cardGone(booking)
        assertFalse(tori.hidden)
    }

    @Test fun replacingACardCountsOnce() {
        OverlayStage.enter(tori)
        OverlayStage.cardShown(menu)
        OverlayStage.cardShown(menu)
        OverlayStage.cardGone(menu)
        assertFalse(tori.hidden)
    }

    /** 창 추가가 늦어 카드보다 나중에 뜬 버튼도 숨은 채로 시작한다. */
    @Test fun aButtonThatArrivesLateStartsHidden() {
        OverlayStage.cardShown(menu)
        OverlayStage.enter(tori)
        assertTrue(tori.hidden)
    }

    @Test fun anotherButtonLeavingDoesNotRemoveThisOne() {
        OverlayStage.enter(tori)
        OverlayStage.leave(FakeTori())
        assertEquals(tori, OverlayStage.tori)
        OverlayStage.leave(tori)
        assertNull(OverlayStage.tori)
    }

    // ── 카드가 떠 있는 동안의 강조 ──

    /** 강조 창은 카드가 뜨면 내려가고, 마지막 카드가 닫혀야 돌아온다. 카드 위에 있으면 그 딤이 카드를 덮는다. */
    @Test fun theHighlightStepsAsideUntilTheLastCardCloses() {
        OverlayStage.watch(highlight)
        assertFalse(OverlayStage.cardOpen)
        OverlayStage.cardShown(menu)
        assertTrue(OverlayStage.cardOpen)
        OverlayStage.cardShown(booking)
        OverlayStage.cardGone(menu)
        assertEquals("다른 카드가 남아 있으면 돌아오지 않는다", listOf(true, true), told)
        OverlayStage.cardGone(booking)
        assertEquals(listOf(true, true, false), told)
        OverlayStage.cardGone(booking)
        assertEquals("이미 닫힌 카드는 다시 알리지 않는다", 3, told.size)
    }

    /** 카드 뒤의 딤은 강조가 바뀔 때마다 다시 그리고, 카드가 모두 닫히면 옛 강조를 남기지 않는다. */
    @Test fun theDimBehindTheCardFollowsTheHighlight() {
        val drawn = mutableListOf<HighlightScene?>()
        val scene = HighlightScene(Box(0f, 0f, 10f, 10f), "도착역을 눌러 주세요")
        OverlayStage.onBehindCard = { drawn += OverlayStage.behindCard }
        OverlayStage.cardShown(menu)
        OverlayStage.behindCard = scene
        OverlayStage.cardGone(menu)
        assertEquals(listOf(scene, null), drawn)
        assertNull(OverlayStage.behindCard)
    }

    // ── 말풍선의 글 나누기 ──

    @Test fun theFirstSentenceIsTheThingToDo() {
        assertEquals("다른 곳이 열렸어요" to "이어서 할게요", splitSay("다른 곳이 열렸어요. 이어서 할게요"))
        assertEquals("줄바꿈도 문장의 끝이다", "화면을 위로 밀어 주세요" to "누를 곳이 아래에 있어요", splitSay("화면을 위로 밀어 주세요\n누를 곳이 아래에 있어요"))
        assertEquals("물음표는 남긴다", "대전으로 할까요?" to "처음에는 부산이라고 하셨어요", splitSay("대전으로 할까요? 처음에는 부산이라고 하셨어요"))
    }

    @Test fun oneSentenceIsLeftAlone() {
        assertEquals("출발역을 눌러 주세요." to null, splitSay("출발역을 눌러 주세요."))
        assertEquals("숫자의 점은 문장의 끝이 아니다", "요금은 1.5배예요" to null, splitSay(" 요금은 1.5배예요 "))
    }
}
