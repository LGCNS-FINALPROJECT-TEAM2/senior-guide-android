package kr.co.lgcns.dotori.guide.menu

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class GuideMenuFlowTest {
    private var sound = true
    private val effects = mutableListOf<GuideEffect>()
    private val flow = GuideMenuFlow(soundOn = { sound }) { effects += it }

    private fun lastCard() = effects.filterIsInstance<GuideEffect.ShowCard>().last()
    private fun speeches() = effects.filterIsInstance<GuideEffect.Speak>()
    private fun <T> count(type: Class<T>) = effects.count { type.isInstance(it) }

    private fun normal() = flow.stepChanged("303", "열차를 골라 주세요")

    // ── 306 메뉴 ──

    @Test fun menuOnANormalStepHasReplayEditDontKnowEndAndClose() {
        normal()
        assertTrue(flow.openMenu())
        assertEquals(GuideCard.MENU, lastCard().card)
        assertEquals(
            listOf(GuideChoice.REPLAY, GuideChoice.EDIT, GuideChoice.DONT_KNOW, GuideChoice.END, GuideChoice.CLOSE),
            lastCard().card.choices,
        )
    }

    /** 306의 「안내 계속하기」는 닫기로 온다. 메뉴를 띄울 때 거둔 강조를 다시 보이게 알려야 한다. */
    @Test fun closingTheMenuGoesOnGuiding() {
        normal()
        flow.openMenu()
        assertTrue(flow.choose(lastCard().key, GuideChoice.CLOSE))
        assertEquals(1, count(GuideEffect.Continued::class.java))
        assertEquals(0, count(GuideEffect.Closed::class.java))
    }

    @Test fun writingStepHidesReplayAndEdit() {
        flow.stepChanged("304", "동과 호수를 써 주세요", StepKind.WRITING)
        flow.openMenu()
        val card = lastCard().card
        assertEquals(GuideCard.MENU_WRITING, card)
        assertFalse(GuideChoice.REPLAY in card.choices)
        assertFalse(GuideChoice.EDIT in card.choices)
        assertTrue(GuideChoice.DONE_WRITING in card.choices)
        assertTrue(flow.choose(lastCard().key, GuideChoice.DONE_WRITING))
        assertEquals(1, count(GuideEffect.WritingDone::class.java))
    }

    @Test fun replayWhileMutedReadsOnlyThePressedOneAndKeepsTheSetting() {
        sound = false
        normal()
        flow.openMenu()
        assertTrue(speeches().isEmpty())
        val key = lastCard().key
        assertTrue(flow.choose(key, GuideChoice.REPLAY))
        assertFalse("같은 카드 두 번 누름은 무시", flow.choose(key, GuideChoice.REPLAY))
        assertEquals(listOf(GuideEffect.Speak(null, "열차를 골라 주세요", forced = true)), speeches())
        assertFalse("설정은 그대로(무음)", sound)
        assertFalse("다시 듣기 뒤에도 자동 읽기 없음", speeches().any { !it.forced })
    }

    @Test fun editOpens204AndDontKnowOpens307() {
        normal()
        flow.openMenu()
        flow.choose(lastCard().key, GuideChoice.EDIT)
        assertEquals(1, count(GuideEffect.OpenEdit::class.java))
        flow.openMenu()
        flow.choose(lastCard().key, GuideChoice.DONT_KNOW)
        assertEquals(listOf(GuideEffect.OpenExplain("303")), effects.filterIsInstance<GuideEffect.OpenExplain>())
    }

    @Test fun closeButtonOnlyHidesTheMenu() {
        normal()
        flow.openMenu()
        flow.choose(lastCard().key, GuideChoice.CLOSE)
        assertFalse(flow.isClosed)
        assertEquals(0, count(GuideEffect.Closed::class.java))
        assertEquals(null, flow.openCard)
    }

    @Test fun choiceFromAnOlderCardIsIgnored() {
        normal()
        flow.openMenu()
        val old = lastCard().key
        flow.openMenu()
        assertFalse(flow.choose(old, GuideChoice.DONT_KNOW))
        assertEquals(0, count(GuideEffect.OpenExplain::class.java))
    }

    @Test fun soundOnReadsTheMenuOncePerStep() {
        normal()
        flow.openMenu()
        flow.choose(lastCard().key, GuideChoice.CLOSE)
        flow.openMenu()
        assertEquals(1, speeches().count { !it.forced })
    }

    // ── 310 ──

    @Test fun firstOffTrackIsOneLineAndSecondAsksEndOrContinueOnly() {
        normal()
        flow.offTrack()
        assertEquals(listOf(GuideEffect.Notice(GuideLine.OFF_TRACK_FIRST)), effects.filterIsInstance<GuideEffect.Notice>())
        assertEquals(0, count(GuideEffect.ShowCard::class.java))
        flow.offTrack()
        assertEquals(GuideCard.OFF_TRACK, lastCard().card)
        assertEquals(listOf(GuideChoice.END, GuideChoice.CONTINUE), lastCard().card.choices)
    }

    @Test fun offTrackContinueKeepsGoing() {
        normal()
        flow.offTrack()
        flow.offTrack()
        assertTrue(flow.choose(lastCard().key, GuideChoice.CONTINUE))
        assertEquals(1, count(GuideEffect.Continued::class.java))
        assertFalse(flow.isInterrupted)
    }

    @Test fun offTrackCountRestartsOnANewStep() {
        normal()
        flow.offTrack()
        flow.stepChanged("302", "좌석 선택을 눌러 주세요")
        flow.offTrack()
        assertEquals(0, count(GuideEffect.ShowCard::class.java))
    }

    // ── 503 ──

    @Test fun endShows503ThenResumeOnce() {
        normal()
        flow.openMenu()
        flow.choose(lastCard().key, GuideChoice.END)
        assertEquals(1, count(GuideEffect.Interrupted::class.java))
        assertEquals(GuideCard.ENDED, lastCard().card)
        assertFalse(flow.allowsGuideSpeech)
        val key = lastCard().key
        assertTrue(flow.choose(key, GuideChoice.RESUME))
        assertFalse(flow.choose(key, GuideChoice.RESUME))
        assertEquals(1, count(GuideEffect.Resumed::class.java))
        assertTrue(flow.allowsGuideSpeech)
    }

    @Test fun endFrom310SecondAsk() {
        normal()
        flow.offTrack()
        flow.offTrack()
        flow.choose(lastCard().key, GuideChoice.END)
        assertEquals(GuideCard.ENDED, lastCard().card)
    }

    @Test fun closeOn503StopsEverythingAndLateSpeechIsZero() {
        normal()
        flow.end()
        flow.choose(lastCard().key, GuideChoice.CLOSE)
        assertTrue(flow.isClosed)
        assertEquals(1, count(GuideEffect.Closed::class.java))
        val before = effects.size
        assertFalse(flow.openMenu())
        flow.offTrack()
        flow.protectedEntered(Protected.PAYMENT, notifiedBefore = false)
        flow.end()
        assertEquals("닫은 뒤 표시 · 음성 0건", before, effects.size)
        assertFalse(flow.allowsGuideSpeech)
    }

    @Test fun soundOnReads503AndThe310AskOnce() {
        normal()
        flow.offTrack()
        flow.offTrack()
        assertTrue(speeches().any { it.line == GuideLine.OFF_TRACK_ASK })
        flow.choose(lastCard().key, GuideChoice.END)
        assertEquals(1, speeches().count { it.line == GuideLine.ENDED })
    }

    // ── 315 보호 대기 ──

    @Test fun waitingMenuShowsOnlyDoneAndEnd() {
        normal()
        flow.protectedEntered(Protected.PAYMENT, notifiedBefore = true)
        flow.openMenu()
        assertEquals(GuideCard.WAITING, lastCard().card)
        assertEquals(listOf(GuideChoice.DONE, GuideChoice.END), lastCard().card.choices)
        assertFalse(flow.choose(lastCard().key, GuideChoice.DONT_KNOW))
        assertTrue(flow.choose(lastCard().key, GuideChoice.DONE))
        assertEquals(1, count(GuideEffect.ProtectedDone::class.java))
    }

    @Test fun lateDontKnowFromTheOldMenuDoesNotOpen307() {
        // 석주님 댓글: 결제 대기로 바뀐 뒤 이전 메뉴에서 늦게 온 「모르겠어요」도 307을 열지 않는다.
        normal()
        flow.openMenu()
        val old = lastCard().key
        flow.protectedEntered(Protected.PAYMENT, notifiedBefore = true)
        assertFalse(flow.choose(old, GuideChoice.DONT_KNOW))
        assertEquals(0, count(GuideEffect.OpenExplain::class.java))
    }

    @Test fun withoutPriorNoticeShowsTheLineAndReadsItOnlyTheFirstTime() {
        normal()
        flow.protectedEntered(Protected.PAYMENT, notifiedBefore = false)
        assertTrue(GuideEffect.Notice(GuideLine.PAY_YOURSELF) in effects)
        assertEquals(1, speeches().count { it.line == GuideLine.PAY_YOURSELF })
        flow.protectedLeft()
        flow.protectedEntered(Protected.LOGIN, notifiedBefore = false)
        assertEquals("두 번째부터는 조용히 기다린다", 0, speeches().count { it.line == GuideLine.LOGIN_YOURSELF })
        assertFalse(GuideEffect.Notice(GuideLine.LOGIN_YOURSELF) in effects)
    }

    @Test fun withoutPriorNoticeAndSoundOffShowsOnlyTheLine() {
        sound = false
        normal()
        flow.protectedEntered(Protected.LOGIN, notifiedBefore = false)
        assertTrue(GuideEffect.Notice(GuideLine.LOGIN_YOURSELF) in effects)
        assertTrue(speeches().isEmpty())
    }

    @Test fun withPriorNoticeStaysSilent() {
        normal()
        flow.protectedEntered(Protected.PAYMENT, notifiedBefore = true)
        assertTrue(speeches().isEmpty())
        assertEquals(0, count(GuideEffect.Notice::class.java))
    }

    @Test fun whileWaitingNoExtraSpeechNo307AndNoOffTrack() {
        normal()
        flow.protectedEntered(Protected.PAYMENT, notifiedBefore = false)
        val spoken = speeches().size
        assertFalse(flow.allowsGuideSpeech)
        flow.offTrack()
        flow.openMenu()
        flow.choose(lastCard().key, GuideChoice.DONT_KNOW)
        assertEquals("최초 안내 뒤 추가 음성 0", spoken, speeches().size)
        assertEquals(0, count(GuideEffect.OpenExplain::class.java))
        assertEquals("315 카드는 자동으로 읽지 않음", GuideCard.WAITING, lastCard().card)
    }

    @Test fun waitingInterruptAndResumeAreDeliveredOnceEach() {
        normal()
        flow.protectedEntered(Protected.PAYMENT, notifiedBefore = true)
        flow.openMenu()
        flow.choose(lastCard().key, GuideChoice.END)
        assertEquals(1, count(GuideEffect.Interrupted::class.java))
        flow.choose(lastCard().key, GuideChoice.RESUME)
        assertEquals(1, count(GuideEffect.Resumed::class.java))
    }

    @Test fun enteringProtectionHidesAnOpenMenuAndLeavingContinuesWithoutAsking() {
        normal()
        flow.openMenu()
        flow.protectedEntered(Protected.PAYMENT, notifiedBefore = true)
        assertEquals(null, flow.openCard)
        assertTrue(GuideEffect.Waiting(Protected.PAYMENT) in effects)
        flow.protectedLeft()
        assertEquals(1, count(GuideEffect.WaitingOver::class.java))
        assertFalse(flow.isWaiting)
        assertTrue(flow.allowsGuideSpeech)
    }

    // ── 12/24 석주님 리뷰: 결제 대기 중 315 「끝내기」 뒤 503은 읽지 않음 ──

    @Test fun endFromTheWaitingCardShows503WithoutSpeaking() {
        normal()
        flow.protectedEntered(Protected.PAYMENT, notifiedBefore = true)
        flow.openMenu()
        assertTrue(flow.isWaiting)
        assertTrue(flow.choose(lastCard().key, GuideChoice.END))
        assertTrue(flow.isWaiting)
        assertEquals("중단 신호 1회", 1, count(GuideEffect.Interrupted::class.java))
        assertEquals("503 표시 1회", 1, effects.count { it is GuideEffect.ShowCard && it.card == GuideCard.ENDED })
        assertTrue("추가 음성 0건", speeches().isEmpty())
        assertTrue(flow.choose(lastCard().key, GuideChoice.RESUME))
        assertEquals("재개 신호 1회", 1, count(GuideEffect.Resumed::class.java))
        assertTrue(speeches().isEmpty())
    }

    @Test fun endOutsideWaitingStillReads503Once() {
        normal()
        flow.openMenu()
        flow.choose(lastCard().key, GuideChoice.END)
        assertEquals(1, speeches().count { it.line == GuideLine.ENDED })
    }
}
