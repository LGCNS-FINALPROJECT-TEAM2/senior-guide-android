package kr.co.lgcns.dotori.guide.wait

import kr.co.lgcns.dotori.guide.wait.ConnectionEffect.Banner
import kr.co.lgcns.dotori.guide.wait.ConnectionEffect.Card
import kr.co.lgcns.dotori.guide.wait.ConnectionEffect.EndGuide
import kr.co.lgcns.dotori.guide.wait.ConnectionEffect.ForgetHighlight
import kr.co.lgcns.dotori.guide.wait.ConnectionEffect.Hide
import kr.co.lgcns.dotori.guide.wait.ConnectionEffect.RereadAndAsk
import kr.co.lgcns.dotori.guide.wait.ConnectionEffect.SpeakAgain
import kr.co.lgcns.dotori.guide.wait.ConnectionEffect.Speak
import kr.co.lgcns.dotori.guide.wait.ConnectionEffect.StopRequest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ConnectionLossFlowTest {
    private var sound = true
    private val flow = ConnectionLossFlow { sound }
    private fun card(effects: List<ConnectionEffect>) = effects.filterIsInstance<Card>().single()

    @Test fun requestingCardHasStopAndSpeakAgain() {
        val effects = flow.lost(ConnectionPhase.REQUESTING, canContinue = false)
        val card = card(effects)
        assertEquals(ConnectionChoice.STOP_REQUEST to ConnectionChoice.SPEAK_AGAIN, card.secondary to card.primary)
        assertEquals(ConnectionLossFlow.REQUEST_LOST to null, card.title to card.body)
        assertTrue(Speak(ConnectionLossFlow.REQUEST_LOST) in effects)
        assertEquals(listOf(Hide, SpeakAgain), flow.choose(card.key, ConnectionChoice.SPEAK_AGAIN))
    }

    @Test fun guidingCardHasEndAndTryAgain() {
        val effects = flow.lost(ConnectionPhase.GUIDING, canContinue = false)
        val card = card(effects)
        assertEquals(ConnectionLossFlow.GUIDE_LOST to ConnectionLossFlow.GUIDE_LOST_BODY, card.title to card.body)
        assertTrue(Speak("${ConnectionLossFlow.GUIDE_LOST}. ${ConnectionLossFlow.GUIDE_LOST_BODY}") in effects)
        assertEquals(ConnectionChoice.END_GUIDE to ConnectionChoice.TRY_AGAIN, card.secondary to card.primary)
        assertEquals(listOf(Hide, RereadAndAsk), flow.choose(card.key, ConnectionChoice.TRY_AGAIN))
    }

    @Test fun stopAndEndAreDistinct() {
        val request = card(flow.lost(ConnectionPhase.REQUESTING, false))
        assertEquals(listOf(Hide, StopRequest), flow.choose(request.key, ConnectionChoice.STOP_REQUEST))
        val guide = card(flow.lost(ConnectionPhase.GUIDING, false))
        assertEquals(listOf(Hide, EndGuide), flow.choose(guide.key, ConnectionChoice.END_GUIDE))
    }

    @Test fun buttonFromTheOtherPhaseIsIgnored() {
        val card = card(flow.lost(ConnectionPhase.REQUESTING, false))
        assertEquals(emptyList<ConnectionEffect>(), flow.choose(card.key, ConnectionChoice.TRY_AGAIN))
    }

    @Test fun oldHighlightIsForgottenFirst() {
        flow.highlightShown()
        val effects = flow.lost(ConnectionPhase.GUIDING, false)
        assertEquals(ForgetHighlight, effects.first())
        assertEquals(1, effects.count { it == ForgetHighlight })
    }

    @Test fun continuableLossShowsOnlyBannerAndRereadsOnRestore() {
        flow.highlightShown()
        val effects = flow.lost(ConnectionPhase.GUIDING, canContinue = true)
        assertEquals(listOf(ForgetHighlight, Banner(ConnectionLossFlow.BANNER), Speak(ConnectionLossFlow.BANNER)), effects)
        assertTrue(effects.none { it is Card })
        assertEquals(listOf(Hide, RereadAndAsk), flow.restored())
        assertEquals(emptyList<ConnectionEffect>(), flow.restored())
    }

    @Test fun sameLossAgainIsNotShownOrReadAgain() {
        flow.lost(ConnectionPhase.GUIDING, false)
        assertEquals(emptyList<ConnectionEffect>(), flow.lost(ConnectionPhase.GUIDING, false))
        flow.restored()
        val banner = ConnectionLossFlow { sound }
        banner.lost(ConnectionPhase.GUIDING, true)
        assertEquals(emptyList<ConnectionEffect>(), banner.lost(ConnectionPhase.GUIDING, true))
    }

    @Test fun lateOrSecondPressIsIgnored() {
        val first = card(flow.lost(ConnectionPhase.GUIDING, false))
        flow.choose(first.key, ConnectionChoice.TRY_AGAIN)
        assertEquals(emptyList<ConnectionEffect>(), flow.choose(first.key, ConnectionChoice.END_GUIDE))
        val second = card(flow.lost(ConnectionPhase.GUIDING, false))
        assertEquals(emptyList<ConnectionEffect>(), flow.choose(first.key, ConnectionChoice.TRY_AGAIN))
        assertEquals(listOf(Hide, EndGuide), flow.choose(second.key, ConnectionChoice.END_GUIDE))
    }

    @Test fun mutedDoesNotSpeak() {
        sound = false
        val all = flow.lost(ConnectionPhase.REQUESTING, false) + ConnectionLossFlow { sound }.lost(ConnectionPhase.GUIDING, true)
        assertTrue(all.none { it is Speak })
    }

    @Test fun nothingAfterClose() {
        val card = card(flow.lost(ConnectionPhase.GUIDING, false))
        flow.close()
        assertEquals(emptyList<ConnectionEffect>(), flow.choose(card.key, ConnectionChoice.TRY_AGAIN))
        assertEquals(emptyList<ConnectionEffect>(), flow.restored())
    }

    // 12/30 석주님 #105 리뷰(a77254f 기준)
    @Test fun guidingCardTurnsIntoBannerWhenTheGuideCanContinue() {
        val fresh = ConnectionLossFlow { false }
        val old = card(fresh.lost(ConnectionPhase.GUIDING, canContinue = false))
        assertEquals(listOf(Hide, Banner(ConnectionLossFlow.BANNER)), fresh.lost(ConnectionPhase.GUIDING, canContinue = true))
        // 닫힌 카드의 버튼은 받지 않는다.
        assertEquals(emptyList<ConnectionEffect>(), fresh.choose(old.key, ConnectionChoice.TRY_AGAIN))
    }

    @Test fun oldCardKeyIsIgnoredAfterSwitchingToBanner() {
        val fresh = ConnectionLossFlow { false }
        val old = card(fresh.lost(ConnectionPhase.REQUESTING, canContinue = false))
        assertTrue(fresh.lost(ConnectionPhase.GUIDING, canContinue = true).contains(Banner(ConnectionLossFlow.BANNER)))
        assertEquals(emptyList<ConnectionEffect>(), fresh.choose(old.key, ConnectionChoice.SPEAK_AGAIN))
    }

    @Test fun bannerTurnsIntoCardWhenTheGuideCannotContinue() {
        val fresh = ConnectionLossFlow { false }
        fresh.lost(ConnectionPhase.GUIDING, canContinue = true)
        val effects = fresh.lost(ConnectionPhase.GUIDING, canContinue = false)
        assertEquals(Hide, effects.first())
        assertEquals(ConnectionLossFlow.GUIDE_LOST, card(effects).title)
        // 배너가 내려갔으니 복구 알림은 카드를 건드리지 않는다.
        assertEquals(emptyList<ConnectionEffect>(), fresh.restored())
    }
}
