package kr.co.lgcns.dotori.guide.highlight

import kr.co.lgcns.dotori.interaction.overlay.BubblePlacement
import kr.co.lgcns.dotori.interaction.overlay.Box
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class HighlightPresenterTest {
    private class FakeDisplay(var works: Boolean = true) : HighlightDisplay {
        val shown = mutableListOf<String>()
        val messages = mutableListOf<String>()
        val keepClears = mutableListOf<List<Box>>()
        var visible = false
        var hides = 0
        override fun show(command: HighlightCommand.Show, neighbors: List<Box>, keepClear: List<Box>): Boolean {
            if (!works) return false
            shown += command.step
            messages += command.message
            keepClears += keepClear
            visible = true
            return true
        }
        override fun hide() {
            hides++
            visible = false
        }
    }

    private val display = FakeDisplay()
    private val spoken = mutableListOf<String>()
    private val presenter = HighlightPresenter(display) { step, _ -> spoken += step }
    private val departure = Box(101f, 496f, 472f, 631f)
    private val station = Box(40f, 1040f, 1040f, 1170f)

    @Test fun showDrawsAndSpeaksOnce() {
        assertTrue(presenter.show("302", departure, "출발역을 눌러 주세요"))
        assertEquals(listOf("302"), display.shown)
        assertEquals(listOf("302"), spoken)
    }

    @Test fun samePositionAgainIsNotRedrawnOrRespoken() {
        presenter.show("302", departure, "출발역을 눌러 주세요")
        assertTrue(presenter.show("302", departure, "출발역을 눌러 주세요"))
        assertEquals(1, display.shown.size)
        assertEquals(1, spoken.size)
    }

    @Test fun movedPositionOfTheSameStepRedrawsWithoutSpeaking() {
        presenter.show("305", station, "대전을 눌러 주세요")
        presenter.show("305", Box(40f, 740f, 1040f, 870f), "대전을 눌러 주세요")
        assertEquals(2, display.shown.size)
        assertEquals(listOf("305"), spoken)
    }

    @Test fun hideRemovesRightAway() {
        presenter.show("302", departure, "출발역을 눌러 주세요")
        presenter.hide()
        assertFalse(display.visible)
        assertFalse(presenter.isShowing)
    }

    @Test fun afterScreenChangeANewPositionShowsAgain() {
        presenter.show("302", departure, "출발역을 눌러 주세요")
        presenter.hide()
        assertTrue(presenter.show("305", station, "대전을 눌러 주세요"))
        assertTrue(display.visible)
    }

    @Test fun scrollHidesAndOnlyANewPositionAfterStoppingRestores() {
        presenter.show("305", station, "대전을 눌러 주세요")
        presenter.scrollStarted()
        assertFalse(display.visible)
        assertFalse(presenter.show("305", station, "대전을 눌러 주세요")) // 스크롤 중
        presenter.scrollSettled()
        assertTrue(presenter.show("305", Box(40f, 740f, 1040f, 870f), "대전을 눌러 주세요"))
        assertEquals(listOf("305"), spoken) // 복구는 읽지 않음
    }

    @Test fun failedDisplayDoesNotSpeak() {
        display.works = false
        assertFalse(presenter.show("302", departure, "출발역을 눌러 주세요"))
        assertTrue(spoken.isEmpty())
        display.works = true
        assertTrue(presenter.show("302", departure, "출발역을 눌러 주세요"))
        assertEquals(listOf("302"), spoken)
    }

    @Test fun nothingShowsAfterClose() {
        presenter.show("302", departure, "출발역을 눌러 주세요")
        presenter.close()
        assertFalse(presenter.show("305", station, "대전을 눌러 주세요"))
        assertFalse(display.visible)
        assertEquals(listOf("302"), spoken)
    }

    @Test fun restartBeginsANewGuide() {
        presenter.show("302", departure, "출발역을 눌러 주세요")
        presenter.close()
        presenter.restart()
        assertTrue(presenter.show("302", departure, "출발역을 눌러 주세요"))
        assertEquals(listOf("302", "302"), spoken)
    }

    @Test fun waitClearsTheHighlight() {
        presenter.show("302", departure, "출발역을 눌러 주세요")
        presenter.waiting()
        assertFalse(display.visible)
    }

    @Test fun bubbleOnlyShowsWithoutATargetAndSpeaksOnce() {
        assertTrue(presenter.showBubble("300", "코레일톡 첫 화면이에요"))
        assertTrue(presenter.showBubble("300", "코레일톡 첫 화면이에요"))
        assertEquals(listOf("300"), display.shown)
        assertEquals(listOf("300"), spoken)
    }

    @Test fun bubbleOnlyIsRemovedOnScreenChange() {
        presenter.showBubble("300", "코레일톡 첫 화면이에요")
        presenter.hideBubble()
        assertFalse(display.visible)
        assertFalse(presenter.isShowing)
    }

    @Test fun highlightReplacesABubbleOfTheSameStep() {
        presenter.showBubble("302", "출발역을 눌러 주세요")
        assertTrue(presenter.show("302", departure, "출발역을 눌러 주세요"))
        assertEquals(2, display.shown.size)
        assertEquals(listOf("302"), spoken) // 같은 단계라 다시 읽지 않음
    }

    private val dateRow = Box(40f, 700f, 1040f, 830f)
    private val swapIcon = Box(480f, 520f, 600f, 610f)

    @Test fun sameTargetWithNewKeepClearIsLaidOutAgainWithoutSpeaking() {
        presenter.show("302", departure, "출발역을 눌러 주세요", keepClear = listOf(dateRow))
        presenter.show("302", departure, "출발역을 눌러 주세요", keepClear = listOf(dateRow, swapIcon))
        assertEquals(2, display.shown.size)
        assertEquals(listOf(dateRow, swapIcon), display.keepClears.last())
        assertEquals(listOf("302"), spoken)
    }

    @Test fun sameTargetWithNewNeighborsIsLaidOutAgain() {
        presenter.show("305", station, "대전을 눌러 주세요", neighbors = listOf(station))
        presenter.show("305", station, "대전을 눌러 주세요", neighbors = listOf(station, Box(40f, 1180f, 1040f, 1310f)))
        assertEquals(2, display.shown.size)
        assertEquals(listOf("305"), spoken)
    }

    @Test fun sameTargetAndSameAreasAreNotRedrawn() {
        presenter.show("302", departure, "출발역을 눌러 주세요", keepClear = listOf(dateRow))
        presenter.show("302", departure, "출발역을 눌러 주세요", keepClear = listOf(dateRow))
        assertEquals(1, display.shown.size)
    }

    @Test fun bubbleOnlyWithNewKeepClearIsLaidOutAgainWithoutSpeaking() {
        presenter.showBubble("300", "코레일톡 첫 화면이에요", listOf(dateRow))
        presenter.showBubble("300", "코레일톡 첫 화면이에요", listOf(dateRow, swapIcon))
        assertEquals(2, display.shown.size)
        assertEquals(listOf("300"), spoken)
    }

    @Test fun nothingIsRelaidWhileScrolling() {
        presenter.show("305", station, "대전을 눌러 주세요", keepClear = listOf(dateRow))
        presenter.scrollStarted()
        presenter.show("305", station, "대전을 눌러 주세요", keepClear = listOf(swapIcon))
        assertEquals(1, display.shown.size)
        assertFalse(display.visible)
    }

    // ── 12/24 석주님 리뷰 ② 재배치 실패 시 표시 상태 정리 ──

    @Test fun failedRelayoutClearsTheShowingStateAndTheNextShowRestoresWithoutSpeaking() {
        val guardA = listOf(Box(0f, 700f, 1080f, 830f))
        val guardB = listOf(Box(0f, 300f, 1080f, 440f))
        assertTrue(presenter.show("302", departure, "안내", keepClear = guardA))
        display.works = false
        assertFalse("재배치 실패는 false", presenter.show("302", departure, "안내", keepClear = guardB))
        assertFalse("실패 직후 표시 중이 아님", presenter.isShowing)
        assertFalse(display.visible)
        display.works = true
        assertTrue("정상 조건에서 다시 그림", presenter.show("302", departure, "안내", keepClear = guardA))
        assertTrue(presenter.isShowing)
        assertTrue(display.visible)
        assertEquals(listOf("302", "302"), display.shown)
        assertEquals("같은 단계는 한 번만 읽음", listOf("302"), spoken)
    }

    @Test fun successfulRelayoutKeepsShowingWithoutSpeaking() {
        presenter.show("302", departure, "안내", keepClear = emptyList())
        assertTrue(presenter.show("302", departure, "안내", keepClear = listOf(Box(0f, 700f, 1080f, 830f))))
        assertTrue(presenter.isShowing)
        assertEquals(2, display.shown.size)
        assertEquals(listOf("302"), spoken)
    }

    // ── 12/24 석주님 리뷰 ① 같은 단계 · 위치에서 문구만 바뀌면 새 글로 ──

    @Test fun sameStepAndPlaceWithNewTextRedrawsTheNewTextWithoutSpeaking() {
        presenter.showBubble("scroll", "아래로 스크롤해 주세요.")
        presenter.showBubble("scroll", "위로 스크롤해 주세요.")
        presenter.showBubble("scroll", "위로 스크롤해 주세요.")
        assertEquals("두 번만 그린다", 2, display.shown.size)
        assertEquals("위로 스크롤해 주세요.", display.messages.last())
        assertEquals("방향이 바뀐 때 읽기는 3.2.1.3에서", listOf("scroll"), spoken)
        assertTrue(presenter.isShowing)
    }

    @Test fun newTextOnTheSameHighlightAlsoRedraws() {
        presenter.show("305", station, "대전을 눌러 주세요")
        presenter.show("305", station, "아래로 스크롤해 주세요")
        presenter.show("305", station, "아래로 스크롤해 주세요")
        assertEquals(2, display.shown.size)
        assertEquals("아래로 스크롤해 주세요", display.messages.last())
        assertEquals(listOf("305"), spoken)
    }

    // ── 12/24 석주님 리뷰 ② 말풍선만 표시할 때 배치 실패는 표시 실패 ──

    /** [HighlightOverlay]처럼 말풍선만 그릴 때 놓을 자리가 없으면 창을 띄우지 않고 false를 돌려주는 표시 객체. */
    private class PlacingDisplay : HighlightDisplay {
        var drawn = 0
        var visible = false
        override fun show(command: HighlightCommand.Show, neighbors: List<Box>, keepClear: List<Box>): Boolean {
            if (command.target == null) {
                val spot = BubblePlacement.alone(
                    bubbleWidth = 864f, bubbleHeight = 84f, screenWidth = 1080f, screenHeight = 2340f,
                    margin = 22f, keepClear = keepClear + neighbors,
                )
                if (!spot.clear) {
                    visible = false
                    return false
                }
            }
            drawn++
            visible = true
            return true
        }
        override fun hide() {
            visible = false
        }
    }

    private val topAndBottom = listOf(Box(0f, 0f, 1080f, 400f), Box(0f, 1940f, 1080f, 2340f))

    @Test fun bubbleOnlyWithNoRoomIsNotShownOrSpokenUntilThereIsRoom() {
        val placing = PlacingDisplay()
        val said = mutableListOf<String>()
        val p = HighlightPresenter(placing) { step, _ -> said += step }
        assertFalse(p.showBubble("300", "코레일톡 첫 화면이에요", topAndBottom))
        assertFalse("표시 중 상태가 남지 않음", p.isShowing)
        assertEquals("발화 0회", 0, said.size)
        assertEquals(0, placing.drawn)
        assertTrue("보호 영역을 풀고 같은 안내", p.showBubble("300", "코레일톡 첫 화면이에요"))
        assertTrue(p.isShowing)
        assertTrue(placing.visible)
        assertEquals("이때 처음 1회 읽음", listOf("300"), said)
    }

    @Test fun highlightStaysWhenOnlyTheBubbleHasNoRoom() {
        val placing = PlacingDisplay()
        val said = mutableListOf<String>()
        val p = HighlightPresenter(placing) { step, _ -> said += step }
        assertTrue("강조선은 보이므로 표시 성공", p.show("302", departure, "출발역을 눌러 주세요", keepClear = topAndBottom))
        assertTrue(p.isShowing)
        assertEquals(listOf("302"), said)
    }
}
