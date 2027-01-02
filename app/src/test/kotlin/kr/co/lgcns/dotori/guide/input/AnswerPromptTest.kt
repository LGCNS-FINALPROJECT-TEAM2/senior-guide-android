package kr.co.lgcns.dotori.guide.input

import kr.co.lgcns.dotori.guide.response.C1Ask
import kr.co.lgcns.dotori.guide.response.GuideAction
import kr.co.lgcns.dotori.guide.response.GuideResponseInterpreter
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AnswerPromptTest {
    private fun sample(name: String): String =
        requireNotNull(javaClass.classLoader?.getResource("c1/sample/$name.response.json")).readText()

    private fun prompt(name: String, intent: Boolean = true): AnswerPrompt {
        val result = if (intent) GuideResponseInterpreter.intent(sample(name)) else GuideResponseInterpreter.next(sample(name))
        return requireNotNull(AnswerPrompt.from(result.action as GuideAction.Ask, result.key))
    }

    @Test fun appCandidates07() {
        val p = prompt("sample01-intent-ask-app")
        assertEquals("어떤 앱을 도와드릴까요?", p.question)
        assertEquals(listOf("코레일톡", "카카오톡", "배달의민족"), p.options)
    }

    @Test fun taskCandidates08() {
        assertEquals(listOf("메시지 보내기", "사진 보내기"), prompt("sample02-intent-ask-task").options)
    }

    @Test fun moreAnswer09KeepsItsOwnChoices() {
        val p = prompt("sample03-next-ask-more", intent = false)
        assertTrue(p.hasOptions)
        assertEquals(listOf("랜치", "마요네즈"), p.options)
    }

    @Test fun tappingACandidateTwiceSendsOnce() {
        val p = prompt("sample01-intent-ask-app")
        val gate = AnswerGate()
        assertEquals("코레일톡", gate.answer(p, "코레일톡"))
        assertNull(gate.answer(p, "코레일톡"))
        assertNull(gate.answer(p, "카카오톡"))
    }

    @Test fun nextQuestionCanBeAnsweredOnceAgain() {
        val gate = AnswerGate()
        val first = prompt("sample01-intent-ask-app")
        val second = prompt("sample02-intent-ask-task")
        assertEquals("코레일톡", gate.answer(first, "코레일톡"))
        assertEquals("메시지 보내기", gate.answer(second, "메시지 보내기"))
        assertNull(gate.answer(second, "사진 보내기"))
    }

    @Test fun blankAnswerDoesNotUseTheQuestion() {
        val p = prompt("sample01-intent-ask-app")
        val gate = AnswerGate()
        assertNull(gate.answer(p, " "))
        assertEquals("코레일톡", gate.answer(p, "코레일톡"))
    }

    @Test fun noOptionsMeansSpeakOrTypeTheAnswer() {
        val p = AnswerPrompt("k", "며칠에 가세요?", emptyList())
        assertFalse(p.hasOptions)
    }

    @Test fun ordinaryQuestionKeepsTheNormalScreen() {
        assertEquals(AnswerView.NORMAL, prompt("sample01-intent-ask-app").view)
        assertEquals(AnswerView.NORMAL, AnswerPrompt("k", "어떤 앱을 도와드릴까요?", emptyList()).view)
    }

    @Test fun limitReachedWithCandidatesShowsOnlyTheCandidates() {
        val action = GuideResponseInterpreter.intent(sample("sample01-intent-ask-app"))
        val p = requireNotNull(AnswerPrompt.from(action.action as GuideAction.Ask, action.key, limitReached = true))
        assertEquals(AnswerView.PICK_ONLY, p.view)
        assertEquals("한도 도달 뒤에는 앞의 두 후보만", listOf("코레일톡", "카카오톡"), p.options)
    }

    @Test fun serverLimitSignalReachesTheScreenRule() {
        val body = requireNotNull(javaClass.getResource("/c1/korail/ok36-intent-clarify-limit-buttons.response.json")).readText()
        val action = GuideResponseInterpreter.intent(body)
        val p = requireNotNull(AnswerPrompt.from(action.action as GuideAction.Ask, action.key))
        assertTrue(p.limitReached)
        assertEquals(AnswerView.PICK_ONLY, p.view)
        assertEquals(listOf("코레일톡", "배달의민족"), p.options)
    }

    @Test fun otherReasonsAndConfirmationsAreNotTheLimit() {
        fun limit(type: String, reason: String?) =
            GuideAction.Ask(C1Ask(type, "질문", listOf("가", "나")), null, reason).limitReached
        assertTrue(limit("QUESTION", "CLARIFY_LIMIT"))
        assertFalse(limit("QUESTION", null))
        assertFalse(limit("QUESTION", "AI_UNSURE"))
        assertFalse("확인 질문은 한도 신호를 쓰지 않는다", limit("CONFIRM", "CLARIFY_LIMIT"))
    }

    @Test fun requestEndsOnlyWhenTheLimitLeavesNothingToChoose() {
        fun korail(name: String) = GuideResponseInterpreter.intent(
            requireNotNull(javaClass.getResource("/c1/korail/$name.response.json")).readText()).action
        assertTrue(AnswerPrompt.endsRequest(korail("ok37-intent-clarify-limit-stop")))
        assertFalse(AnswerPrompt.endsRequest(korail("ok36-intent-clarify-limit-buttons")))
        fun ask(reason: String?, vararg options: String) =
            GuideAction.Ask(C1Ask("QUESTION", "질문", options.toList()), null, reason)
        assertTrue("누를 버튼이 없는 한도 질문", AnswerPrompt.endsRequest(ask("CLARIFY_LIMIT", " ")))
        assertFalse("평소 질문은 후보가 없어도 말로 답한다", AnswerPrompt.endsRequest(ask(null)))
        assertFalse("다른 이유의 중단", AnswerPrompt.endsRequest(GuideAction.Stop("OUT_OF_SCOPE", null, null)))
    }

    @Test fun limitReachedWithoutCandidatesEnds() {
        assertEquals(AnswerView.END, AnswerPrompt("k", "어떤 앱을 도와드릴까요?", emptyList(), limitReached = true).view)
    }

    @Test fun limitScreenStillSendsACandidateOnlyOnce() {
        val p = AnswerPrompt("k", "어떤 앱을 도와드릴까요?", listOf("코레일톡", "배달의민족"), limitReached = true)
        val gate = AnswerGate()
        assertEquals("배달의민족", gate.answer(p, "배달의민족"))
        assertNull(gate.answer(p, "코레일톡"))
    }

    // ── 12/23 석주님 리뷰: 되묻기 한도 도달 시 후보 최대 2개 ──

    private fun ask(vararg options: String) =
        GuideAction.Ask(C1Ask(type = "app", text = "어떤 앱을 도와드릴까요?", options = options.toList()), say = null, reason = null)

    private fun limited(vararg options: String) = requireNotNull(AnswerPrompt.from(ask(*options), "k", limitReached = true))

    @Test fun limitWithOneValidCandidateShowsOneButton() {
        val p = limited("코레일톡", " ", "코레일톡")
        assertEquals(listOf("코레일톡"), p.options)
        assertEquals(AnswerView.PICK_ONLY, p.view)
    }

    @Test fun limitWithTwoValidCandidatesShowsTwoButtons() {
        val p = limited("코레일톡", "카카오톡")
        assertEquals(listOf("코레일톡", "카카오톡"), p.options)
        assertEquals(AnswerView.PICK_ONLY, p.view)
    }

    @Test fun limitWithFourCandidatesShowsOnlyTheFirstTwoInServerOrder() {
        val p = limited("배달의민족", "코레일톡", "카카오톡", "유튜브")
        assertEquals(listOf("배달의민족", "코레일톡"), p.options)
        assertEquals("말하기 · 글자 입력은 열지 않는다", AnswerView.PICK_ONLY, p.view)
    }

    @Test fun limitCountsAfterRemovingBlanksAndDuplicates() {
        assertEquals(listOf("코레일톡", "카카오톡"), limited(" ", "코레일톡", "코레일톡", "", "카카오톡", "유튜브").options)
    }

    @Test fun ordinaryQuestionStillShowsUpToFour() {
        val p = requireNotNull(AnswerPrompt.from(ask("배달의민족", "코레일톡", "카카오톡", "유튜브", "지도"), "k"))
        assertEquals(listOf("배달의민족", "코레일톡", "카카오톡", "유튜브"), p.options)
        assertEquals(AnswerView.NORMAL, p.view)
    }

    @Test fun limitWithNoValidCandidateStillEnds() {
        assertEquals(AnswerView.END, limited(" ", "").view)
    }
}
