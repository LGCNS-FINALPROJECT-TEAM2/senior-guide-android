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
    private val full = ReserveJourney("서울 → 대전", "12월 24일(목) 15:45", "18호차 6C, 어른 1명")

    @Test fun fullJourneyShowsTheDefaultCard() {
        assertEquals(ReserveCard.Journey(full), flow.show(full))
        assertEquals("서울 → 대전\n12월 24일(목) 15:45\n18호차 6C, 어른 1명", full.lines())
    }

    @Test fun anyMissingLineAsksToLookDirectly() {
        assertEquals(ReserveCard.Unreadable(full.copy(seat = null)), flow.show(full.copy(seat = null)))
        assertEquals(ReserveCard.Unreadable(full.copy(date = null)), flow.show(full.copy(date = null)))
        assertEquals(ReserveCard.Unreadable(ReserveJourney()), flow.show(ReserveJourney()))
    }

    @Test fun onlyReadLinesAreShown() {
        assertEquals("서울 → 대전\n18호차 6C, 어른 1명", full.copy(date = null).lines())
        assertEquals("", ReserveJourney().lines())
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
        flow.show(full.copy(seat = "18호차 7C, 어른 1명"))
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

    // ── 12/24 석주님 요청: 313 음성 입력 연결(3.2.1.2 → 수경님 #67 onVoice) ──

    /** 수경님 #67 `ConfirmingGuide`를 흉내 낸 모의 처리기: 기본 카드 「네」 → 승인, 「아니요」 → 수정, 직접 확인 카드의 「네」는 승인 아님. 결과가 나면 카드를 닫는다. */
    private class FakeGuide {
        val voices = mutableListOf<Pair<String, String>>()
        val choices = mutableListOf<ReserveChoice>()
        lateinit var flow: ReserveConfirmFlow
        fun onVoice(id: String, text: String) {
            voices += id to text
            val direct = flow.card is ReserveCard.Unreadable
            when (text) {
                "네" -> if (!direct) take(ReserveChoice.APPROVE)
                "아니요" -> take(ReserveChoice.EDIT)
            }
        }
        fun onChoice(choice: ReserveChoice) = take(choice)
        private fun take(choice: ReserveChoice) {
            if (choices.isNotEmpty()) return // #67: 먼저 온 하나만
            choices += choice
            flow.close() // #67이 Clear를 내면 부르는 쪽이 close()
        }
    }

    private fun voiceFlow(): Pair<ReserveConfirmFlow, FakeGuide> {
        val guide = FakeGuide()
        val f = ReserveConfirmFlow(deliverVoice = guide::onVoice) { _, choice -> guide.onChoice(choice) }
        guide.flow = f
        return f to guide
    }

    @Test fun heardSentenceGoesToTheGuideWithTheCardsConfirmId() {
        val (f, guide) = voiceFlow()
        f.show(full, confirmId = "c-1")
        val key = f.listeningFor()
        assertEquals("c-1", key)
        assertTrue(f.heard(key, " 네 "))
        assertEquals(listOf("c-1" to "네"), guide.voices)
        assertEquals("음성 「네」로 승인", listOf(ReserveChoice.APPROVE), guide.choices)
    }

    @Test fun voiceNoMeansEdit() {
        val (f, guide) = voiceFlow()
        f.show(full, confirmId = "c-1")
        f.heard(f.listeningFor(), "아니요")
        assertEquals(listOf(ReserveChoice.EDIT), guide.choices)
    }

    @Test fun voiceForAClosedCardIsDropped() {
        val (f, guide) = voiceFlow()
        f.show(full, confirmId = "c-1")
        val key = f.listeningFor()
        f.close()
        assertFalse(f.heard(key, "네"))
        assertTrue(guide.voices.isEmpty())
        assertTrue(guide.choices.isEmpty())
    }

    @Test fun voiceForAReplacedCardIsDroppedAndTheNewCardStillListens() {
        val (f, guide) = voiceFlow()
        f.show(full, confirmId = "c-1")
        val old = f.listeningFor()
        f.show(full.copy(seat = "18호차 7C, 어른 1명"), confirmId = "c-2")
        assertFalse("교체 전 카드의 음성은 버림", f.heard(old, "네"))
        assertTrue(f.heard(f.listeningFor(), "네"))
        assertEquals(listOf("c-2" to "네"), guide.voices)
        assertEquals(listOf(ReserveChoice.APPROVE), guide.choices)
    }

    @Test fun buttonThenVoiceDeliversOnlyTheButton() {
        val (f, guide) = voiceFlow()
        f.show(full, confirmId = "c-1")
        val key = f.listeningFor()
        assertTrue(f.edit())
        assertFalse("버튼을 누른 카드의 음성은 보내지 않음", f.heard(key, "네"))
        assertEquals(listOf(ReserveChoice.EDIT), guide.choices)
    }

    @Test fun voiceThenButtonDeliversOnlyTheVoice() {
        val (f, guide) = voiceFlow()
        f.show(full, confirmId = "c-1")
        f.heard(f.listeningFor(), "네")
        assertFalse("음성으로 카드가 닫힌 뒤 버튼은 무시", f.approve())
        assertFalse(f.edit())
        assertEquals("선택은 한 번만", listOf(ReserveChoice.APPROVE), guide.choices)
    }

    @Test fun directCheckCardIsNotApprovedByVoiceYesOnlyByTheButton() {
        val (f, guide) = voiceFlow()
        f.show(full.copy(seat = null), confirmId = "c-1")
        assertTrue(f.heard(f.listeningFor(), "네"))
        assertTrue("「네」로 승인되지 않음", guide.choices.isEmpty())
        assertFalse(f.isApproved)
        assertTrue(f.approve()) // 「확인했어요」
        assertEquals(listOf(ReserveChoice.CHECKED), guide.choices)
    }

    @Test fun nothingToListenForWhileCheckingOrWithoutACard() {
        val (f, guide) = voiceFlow()
        assertEquals(null, f.listeningFor())
        f.checking()
        assertEquals(null, f.listeningFor())
        assertFalse(f.heard("c-1", "네"))
        f.show(full, confirmId = "c-1")
        assertFalse("빈 문장은 보내지 않음", f.heard("c-1", "  "))
        assertTrue(guide.voices.isEmpty())
    }
}
