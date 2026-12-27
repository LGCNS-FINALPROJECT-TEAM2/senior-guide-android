package kr.co.lgcns.dotori.guide.menu

import kr.co.lgcns.dotori.guide.highlight.HighlightCommand
import kr.co.lgcns.dotori.guide.highlight.HighlightDisplay
import kr.co.lgcns.dotori.interaction.overlay.*
import org.junit.Assert.*
import org.junit.Test

internal class RecordingMenu : MenuOutput, HighlightDisplay {
    var card: GuideCard? = null
    var choose: (GuideChoice) -> Unit = { error("no card") }
    val spoken = mutableListOf<GuideEffect.Speak>()
    val notices = mutableListOf<GuideLine>()
    var available = true
    var showing = false
    var pending: GuideEffect.Speak? = null
    var releases = 0
    var help: String? = null
    override fun explain(text: String) { help = text }

    override fun card(event: GuideEffect.ShowCard, title: String?, choose: (GuideChoice) -> Unit): Boolean {
        this.choose = choose
        if (available) card = event.card
        return available
    }
    override fun notice(line: GuideLine): Boolean {
        notices += line
        return available
    }
    override fun show(command: HighlightCommand.Show, neighbors: List<Box>, keepClear: List<Box>): Boolean {
        showing = available
        return available
    }
    override fun hide() { card = null; showing = false }
    override fun speak(event: GuideEffect.Speak) { spoken += event; pending = event }
    override fun stop() { pending = null }
    override fun release() { releases++ }
}

class GuideMenuSessionTest {
    private val ui = RecordingMenu()
    private val events = mutableListOf<GuideEffect>()
    private var sound = true
    private val menu = GuideMenuSession(ui, ui, { sound }) { events += it }
    private val box = Box(10f, 10f, 100f, 70f)

    @Test fun toriTapOpensOneCardAndReplaysOnceWithoutChangingMute() {
        sound = false
        menu.stepChanged("302", "출발역")
        val router = ToriTapRouter({ true }, { error("duplicate start") }, { menu.open() }, TapGate(600) { 0L })
        assertEquals(ToriRoute.OPEN_MENU, router.onEvent(OverlayEvent.ToriTapped))
        assertEquals(ToriRoute.IGNORED, router.onEvent(OverlayEvent.ToriTapped))
        assertEquals(GuideCard.MENU, ui.card)
        assertTrue(ui.spoken.isEmpty())
        repeat(2) { ui.choose(GuideChoice.REPLAY) }
        assertEquals(GuideEffect.Speak(null, "출발역", true), ui.spoken.single())
        assertFalse(sound)
    }

    @Test fun dismissingMenuWindowDoesNotCancelManualReplayBeforeSpeechStarts() {
        sound = false
        menu.stepChanged("203", "요청을 글로 써 주세요.")
        assertTrue(menu.open())
        ui.choose(GuideChoice.REPLAY)
        menu.invalidateHighlight()
        assertEquals(GuideEffect.Speak(null, "요청을 글로 써 주세요.", true), ui.pending)
        assertEquals(1, ui.spoken.size)
        assertFalse(sound)
    }

    @Test fun invalidatingTheHighlightStillCancelsItsOwnSpeech() {
        assertTrue(menu.highlight("302", "출발역", box))
        assertNotNull(ui.pending)
        menu.invalidateHighlight()
        assertNull(ui.pending)
    }

    @Test fun writingAndOldCardInputs() {
        menu.stepChanged("a", "안내")
        menu.open()
        val old = ui.choose
        menu.stepChanged("b", "입력", StepKind.WRITING)
        menu.open()
        old(GuideChoice.EDIT)
        ui.choose(GuideChoice.REPLAY)
        assertEquals(GuideCard.MENU_WRITING, ui.card)
        ui.choose(GuideChoice.DONE_WRITING)
        assertEquals(listOf(GuideEffect.WritingDone), events)
    }

    @Test fun noSpeechOnFailureAndSpeakOnceAfterSuccessfulHighlight() {
        ui.available = false
        assertFalse(menu.highlight("302", "출발역", box))
        assertTrue(ui.spoken.isEmpty())
        ui.available = true
        repeat(2) { assertTrue(menu.highlight("302", "출발역", box)) }
        assertEquals("출발역", ui.spoken.single().text)
    }

    @Test fun directionChangesOnlyAfterDisplay() {
        repeat(2) { menu.scroll("a", "아래", ScrollDirection.DOWN) }
        menu.scroll("a", "위", ScrollDirection.UP)
        assertEquals(listOf("아래", "위"), ui.spoken.map { it.text })
    }

    @Test fun repaintingTheSameListDoesNotCancelItsFirstDirectionOrRepeatIt() {
        assertTrue(menu.scroll("station", "아래", ScrollDirection.DOWN))
        menu.invalidateHighlight()
        assertEquals("아래", ui.pending?.text)
        assertTrue(menu.scroll("station", "아래", ScrollDirection.DOWN))
        assertEquals(listOf("아래"), ui.spoken.map { it.text })
        menu.stopDirection()
        assertNull(ui.pending)
    }

    @Test fun failedWindowDoesNotSpeakAndRetryWorks() {
        menu.stepChanged("a", "안내")
        ui.available = false
        assertFalse(menu.open())
        assertTrue(ui.spoken.isEmpty())
        ui.available = true
        assertTrue(menu.open())
        assertEquals("안내", ui.spoken.single().text)
    }

    @Test fun lateChoiceAndDelayedSpeechAfterDisposeAreDropped() {
        menu.stepChanged("302", "출발역")
        menu.open()
        menu.dispose()
        menu.dispose()
        ui.choose(GuideChoice.END)
        assertFalse(menu.open())
        assertNull(ui.pending)
        assertNull(ui.card)
        assertTrue(events.isEmpty())
        assertEquals(1, ui.releases)
    }

    @Test fun protectedWaitRejectsOldInputsAndDoesNotSpeakOnEnd() {
        menu.stepChanged("a", "예약")
        menu.open()
        val old = ui.choose
        menu.protectedEntered(Protected.PAYMENT, false)
        old(GuideChoice.DONT_KNOW)
        menu.offTrack()
        assertFalse(menu.highlight("a", "예약", box))
        menu.open()
        assertEquals(GuideCard.WAITING, ui.card)
        ui.choose(GuideChoice.END)
        assertEquals(GuideCard.ENDED, ui.card)
        assertEquals(listOf(null, GuideLine.PAY_YOURSELF), ui.spoken.map { it.line })
        assertEquals(listOf(GuideEffect.Waiting(Protected.PAYMENT), GuideEffect.Interrupted), events)
        ui.choose(GuideChoice.RESUME)
        assertFalse(menu.canGuide)
        menu.protectedLeft()
        assertTrue(menu.canGuide)
    }

    @Test fun interruptedScreenCanBeReopenedAfterLockAndOnlyClosedOnce() {
        menu.open()
        ui.choose(GuideChoice.END)
        val old = ui.choose
        menu.suspendDisplay()
        assertFalse(menu.open())
        assertNull(ui.pending)
        menu.restoreDisplay()
        assertTrue(menu.open())
        old(GuideChoice.RESUME)
        assertEquals(GuideCard.ENDED, ui.card)
        repeat(2) { ui.choose(GuideChoice.CLOSE) }
        assertEquals(listOf(GuideEffect.Interrupted, GuideEffect.Closed), events)
    }

    @Test fun offTrackFirstNoticeThenContinueOnce() {
        menu.offTrack()
        assertEquals(GuideLine.OFF_TRACK_FIRST, ui.notices.single())
        menu.offTrack()
        assertEquals(GuideCard.OFF_TRACK, ui.card)
        repeat(2) { ui.choose(GuideChoice.CONTINUE) }
        assertEquals(listOf(GuideEffect.Continued), events)
    }

    @Test fun engineReceivesOnlyTheExpectedActionsOnce() {
        val delivered = mutableListOf<String>()
        val link = MenuEngineLink(
            { listOf("pause") }, { listOf("resume") }, { listOf("end") },
            { listOf("continue") }, { listOf("reread") }, { listOf("edit") },
            { delivered += "written" }, { delivered += it }, { delivered += it },
        )
        val session = GuideMenuSession(ui, ui, { false }, link)
        fun choose(choice: GuideChoice) {
            assertTrue(session.open())
            val callback = ui.choose
            repeat(2) { callback(choice) }
        }
        session.stepChanged("302", "안내")
        choose(GuideChoice.EDIT)
        choose(GuideChoice.DONT_KNOW)
        session.stepChanged("304", "입력", StepKind.WRITING)
        choose(GuideChoice.DONE_WRITING)
        session.protectedEntered(Protected.LOGIN, false)
        choose(GuideChoice.DONE)
        assertTrue(session.waiting)
        session.protectedLeft()
        repeat(2) { session.offTrack() }
        ui.choose(GuideChoice.CONTINUE)
        choose(GuideChoice.END)
        ui.choose(GuideChoice.RESUME)
        choose(GuideChoice.END)
        ui.choose(GuideChoice.CLOSE)
        assertEquals(listOf("edit","302","written","reread","continue","pause","resume","pause","end"), delivered)
    }

    @Test fun protectionClearsHighlightAndPendingSpeechEvenWhenAlreadyNotified() {
        assertTrue(menu.highlight("302", "역", box))
        menu.protectedEntered(Protected.LOGIN, true)
        assertNull(ui.pending)
        assertFalse(ui.showing)
        menu.explainCurrent()
        assertNull(ui.help)
        assertTrue(ui.notices.isEmpty())
    }

    @Test fun disabledSpeechDoesNotPlayDuringProtection() {
        sound = false
        menu.protectedEntered(Protected.PAYMENT, false)
        menu.open()
        ui.choose(GuideChoice.END)
        assertEquals(listOf(GuideLine.PAY_YOURSELF), ui.notices)
        assertTrue(ui.spoken.isEmpty())
    }

    @Test fun staleMenuActionsWhile315IsVisibleDoNotExplainOrSpeak() {
        menu.stepChanged("e10c-to-payment", "결제 진입 안내")
        assertTrue(menu.open())
        val previous = ui.choose
        menu.protectedEntered(Protected.PAYMENT, true)
        assertTrue(menu.open())
        val waiting = ui.choose
        val before = ui.spoken.size
        for (choice in listOf(GuideChoice.DONT_KNOW, GuideChoice.REPLAY, GuideChoice.EDIT)) {
            previous(choice)
            waiting(choice)
        }
        assertEquals(listOf(GuideChoice.DONE, GuideChoice.END), ui.card?.choices)
        assertNull(ui.help)
        assertEquals(before, ui.spoken.size)
        assertTrue(events.none { it is GuideEffect.OpenExplain || it == GuideEffect.OpenEdit })
    }
}
