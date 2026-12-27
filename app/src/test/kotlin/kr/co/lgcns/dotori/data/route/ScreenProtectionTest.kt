package kr.co.lgcns.dotori.data.route

import kr.co.lgcns.dotori.guide.engine.ContinuousGuide
import kr.co.lgcns.dotori.guide.engine.GuideTurn
import kr.co.lgcns.dotori.perception.privacy.StationGuard
import org.junit.Assert.*
import org.junit.Test
import java.time.LocalDate

class ScreenProtectionTest {
    private fun text(s: String) = UiText("TEXT", s)
    private fun button(s: String) = UiText("BUTTON", s)
    private val input = UiText("INPUT", "가상 입력 987654", editable = true)
    private val payment = listOf(text("결제할 티켓"))
    private val tie = payment + button("닫기")
    private val map = KorailV6.map
    private val sample = map.copy(screens = map.screens.filter { it.key in setOf("K6P_PAYMENT", "K0N_NOTICE") })

    private fun guide(source: Connectome) =
        ContinuousGuide(today = { LocalDate.of(2026, 12, 23) }) { source }.apply {
            assertTrue(start("book_ticket", mapOf("arrival" to "대전", "date" to "2026-12-24")))
        }

    @Test fun loginAndPaymentButtonsAloneAreNotForms() {
        for (s in listOf("로그인", "결제", "예매", "삭제")) {
            assertEquals(Protection.CONFIRM_LIKE, SensitiveScreen.classify(listOf(button(s))))
        }
        for (s in listOf("회원 가입", "본인 인증", "회원번호", "로그인", "비밀번호")) {
            assertEquals(Protection.SELF_INPUT, SensitiveScreen.classify(listOf(text(s), input)))
        }
        assertEquals(Protection.NONE, SensitiveScreen.classify(listOf(text("열차 조회"))))
        assertFalse(SensitiveScreen.isSensitive(listOf(button("로그인"), input.copy(role = "SEARCH"))))
        assertFalse(SensitiveScreen.isSensitive(listOf(button("결제 수단 선택"))))
        assertFalse(SensitiveScreen.isSensitive(listOf(text("결제 수단을 선택해 주세요"))))
    }

    @Test fun neverUseEditableContentsToIdentifyWindows() {
        val labels = listOf(text("역 선택"))
        assertEquals(SensitiveScreen.classify(labels + input),
            SensitiveScreen.classify(labels + input.copy(text = "로그인 카드번호")))
        assertEquals(ScreenMatch.None, ScreenMatcher.identify(sample, listOf(input.copy(text = "결제할 티켓"))))
        assertEquals(Protection.SECURE, SensitiveScreen.classify(listOf(input)))
    }

    @Test fun platformSignalsOverrideOrdinaryLabels() {
        val home = listOf(button("열차 조회"))
        assertEquals(Protection.SECURE, SensitiveScreen.classify(home, secure = true))
        assertEquals(Protection.SELF_INPUT, SensitiveScreen.classify(home, password = true))
        assertTrue(SensitiveScreen.classify(home, "com.kakaopay.app").blocked)
        assertFalse(SensitiveScreen.classify(home, "com.kakao.talk").blocked)
        assertTrue(SensitiveScreen.classify(home + text("카카오페이"), "com.kakao.talk").blocked)
    }

    @Test fun splitPaymentAndTransferEvidenceWorksInEitherOrder() {
        for (labels in listOf(listOf("12,300원 결제", "결제 동의"), listOf("보낼 금액", "받는 분", "송금하기"))) {
            for (order in listOf(labels, labels.reversed())) {
                assertTrue(SensitiveScreen.isSensitive(order.map(::text)))
                val guard = StationGuard(false)
                assertFalse(order.all { guard.acceptLabel(it, true) })
            }
        }
    }

    @Test fun tiedPaymentAndNoticeUseOnlyRequestMetadata() {
        val elements = tie + text("가상 정보 987654") + input
        assertTrue(ScreenMatcher.identify(sample, elements, listOf("K0N_NOTICE")) is ScreenMatch.Ambiguous)
        assertEquals(Protection.CONFIRM_LIKE, SensitiveScreen.classify(elements))
        val request = guide(sample).onScreen("new", elements)
        assertEquals(GuideTurn.AskServer("new", ConnectomeStep.Reason.AMBIGUOUS), request)
        assertFalse(request.toString().contains("987654"))
    }

    @Test fun sensitiveEvidenceOverridesTheSameTie() {
        for (signal in listOf("카드 번호", "결제 수단", "보안 키패드", "본인 인증")) {
            val elements = tie + text(signal) + input
            assertTrue(ScreenMatcher.identify(sample, elements) is ScreenMatch.Ambiguous)
            val wait = guide(sample).onScreen("new", elements) as GuideTurn.Wait
            assertFalse(wait.step.sendScreen)
            assertNull(wait.step.say)
        }
    }

    @Test fun mapAloneCanBlockEvenAnOrdinaryScreen() {
        val onlyProtected = sample.copy(screens = sample.screens.map { it.copy(risk = "WAIT") })
        assertEquals(ScreenMatch.Protected, ScreenMatcher.identify(onlyProtected, tie))
        assertFalse((guide(onlyProtected).onScreen("both", tie) as GuideTurn.Wait).step.sendScreen)
        for (risk in listOf("WAIT", "STOP")) {
            val blocked = map.copy(screens = map.screens.map { if (it.key == "K0N_NOTICE") it.copy(risk = risk) else it })
            val step = ConnectomeDecider.decideOn(blocked, GuideSession("book_ticket"), "K0N_NOTICE", listOf(button("닫기")))
            assertFalse((step as ConnectomeStep.Wait).sendScreen)
        }
    }

    @Test fun paymentWaitSpeaksOnlyOnceAndOnlyWithoutPriorSpeech() {
        for (played in listOf(false, true)) for (sound in listOf(false, true)) {
            val g = guide(map)
            g.onScreen("reserve", listOf(text("좌석 선택"), text("순방향"), text("창측"), text("내측"), button("예매"), button("닫기")))
            val entry = g.onScreen("entry", listOf(text("승차권 예약이 완료되었습니다"), button("결제"))) as GuideTurn.Confirm
            assertEquals("예약됐어요. 결제가 남았어요. 결제는 직접 해 주세요. 기다리고 있을게요", entry.step.say)
            if (played) g.paymentEntryPlayed()
            if (played) {
                g.repeatLast()
                assertNull(g.onScreen("duplicate", listOf(text("승차권 예약이 완료되었습니다"), button("결제"))))
            }
            val wait = g.onScreen("pay", payment, soundEnabled = sound) as GuideTurn.Wait
            assertEquals(if (sound && !played) "여기부터는 직접 해 주세요. 다 하시면 이어서 도와드릴게요" else null, wait.step.say)
            g.onTap(button("59,800원 결제"))
            repeat(3) {
                g.repeatLast()
                assertFalse(g.changeGoal(mapOf("arrival" to "부산")))
                assertEquals(listOf(ContinuousGuide.WaitAction.DONE, ContinuousGuide.WaitAction.END), g.protectedMenu())
                assertNull(g.onScreen("again", payment))
            }
            assertNull(g.onScreen("unknown", List(20) { text("미등록") }))
            assertTrue(g.waiting)
            assertTrue(g.onScreen("paid", listOf(text("결제 완료"))) is GuideTurn.Done)
            assertNull(g.protectedMenu())
        }
    }
}
