package kr.co.lgcns.dotori.guide.state

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonPrimitive
import kr.co.lgcns.dotori.guide.response.C1IntentResponse
import kr.co.lgcns.dotori.guide.response.GuideAction
import kr.co.lgcns.dotori.guide.session.AskKind
import kr.co.lgcns.dotori.guide.session.GoalVerdict
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.assertFalse
import org.junit.Test

/**
 * #38 리뷰 반영: 취소 · 중단 응답 전달, 확인한 앱과 열 앱의 일치, 확인 거절 뒤 수정 질문.
 * 응답은 앱 파트가 C1 0.11.0 모양을 따라 만든 [모의] 값이고 실제 서버 응답이 아니다.
 */
class GoalConversationTest {

    private val json = Json { ignoreUnknownKeys = true }

    private fun intent(utt: String, status: String = "ASK", extra: String = ""): C1IntentResponse =
        json.decodeFromString("""{"sessionId":"gs_mock","requestId":"req-$utt","utteranceId":"$utt","status":"$status"$extra}""")

    private val rail =
        """{"package":"com.korail.talk","task":"book_ticket","slots":{"departure":"서울","arrival":"대전","date":"2026-12-24","passengers":2}}"""
    private val confirm = ""","ask":{"type":"CONFIRM","text":"맞으세요?","options":["YES","NO"]},"goal":$rail"""

    /** 코레일톡 목표의 확인 질문까지 받은 대화 */
    private fun confirming(): GoalConversation = GoalConversation().apply {
        assertTrue(receive(intent("utt-1", extra = confirm)) is GoalStep.Confirm)
    }

    private fun value(chat: GoalConversation, key: String) = chat.goal?.values?.get(key)?.jsonPrimitive?.content

    // ---------- 취소와 중단은 다음 처리기로 ----------

    @Test
    fun cancelAnswerPassesOnDoneAndEnds() {
        val chat = confirming()
        assertNotNull(chat.answer("그만할래"))

        val step = chat.receive(intent("utt-2", status = "DONE", extra = ""","reason":"USER_CANCELLED""""))

        val done = (step as GoalStep.PassOn).action as GuideAction.Done
        assertTrue("취소 사유가 그대로 전달된다", done.userCancelled)
        assertNull("취소 뒤에는 이전 확인 질문이 남지 않는다", chat.prompt)
        assertNull(chat.answer("네"))
        assertEquals(1, chat.answersSent)
    }

    @Test
    fun declineAnswerPassesOnStopAndKeepsSession() {
        val chat = confirming()
        assertNotNull(chat.answer("아니요"))

        val step = chat.receive(intent("utt-2", status = "STOP", extra = ""","reason":"USER_DECLINED""""))

        val stop = (step as GoalStep.PassOn).action as GuideAction.Stop
        assertEquals("USER_DECLINED", stop.reason)
        assertNull("진행은 멈춘다", chat.prompt)
        assertEquals("목표는 그대로 둔다", "com.korail.talk", value(chat, "package"))

        // 세션은 유지된다: 같은 세션의 다음 질문을 다시 받을 수 있다.
        val next = chat.receive(intent("utt-3", extra = confirm))
        assertTrue(next is GoalStep.Confirm)
        assertEquals("gs_mock", chat.answer("네")?.sessionId)
    }

    // ---------- 되묻기 한도 ----------

    @Test
    fun clarifyLimitIsToldApartFromTheSameOrdinaryQuestion() {
        val ask = ""","ask":{"type":"QUESTION","text":"어떤 앱을 도와드릴까요?","options":["코레일톡","배달의민족"]}"""
        val ordinary = GoalConversation().receive(intent("utt-1", extra = ask)) as GoalStep.Question
        val limited = GoalConversation()
            .receive(intent("utt-1", extra = ""","reason":"CLARIFY_LIMIT"$ask""")) as GoalStep.Question

        assertFalse(ordinary.limitReached)
        assertTrue(limited.limitReached)
        assertEquals("한도 표시 말고는 같은 질문이다", ordinary, limited.copy(limitReached = false))
    }

    @Test
    fun clarifyLimitAcceptsOnlyAShownCandidateAndOnlyOnce() {
        val ask = ""","ask":{"type":"QUESTION","text":"골라 주세요","options":["코레일톡","배달의민족","카카오톡"]}"""
        val chat = GoalConversation()
        chat.receive(intent("utt-1", extra = ""","reason":"CLARIFY_LIMIT"$ask"""))

        assertNull("후보에 없는 말", chat.answer("유튜브"))
        assertNull("버튼으로 보이지 않은 세 번째 후보", chat.answer("카카오톡"))
        assertEquals(GoalAnswer("gs_mock", "utt-1", "배달의민족"), chat.answer("배달의민족"))
        assertNull("두 번째 답", chat.answer("코레일톡"))
    }

    // ---------- 확인 거절 뒤 수정 질문 ----------

    private val fixQuestion = ""","ask":{"type":"QUESTION","text":"어떻게 바꿀까요?","options":[]}"""

    private fun railWith(arrival: String, pkg: String = "com.korail.talk") =
        """{"package":"$pkg","task":"book_ticket","slots":{"departure":"서울","arrival":"$arrival","date":"2026-12-24","passengers":2}}"""

    /** 확인 질문에 「아니요」라고 답하고, 같은 세션의 새 발화로 goal 없는 수정 질문을 받은 대화 */
    private fun declinedThenAsked(): Pair<GoalConversation, GoalStep> {
        val chat = confirming()
        assertNotNull(chat.answer("아니요"))
        return chat to chat.receive(intent("utt-2", extra = fixQuestion))
    }

    @Test
    fun declineThenGoallessQuestionIsShownAndAnsweredOnce() {
        val (chat, step) = declinedThenAsked()

        assertEquals(GoalStep.Question("utt-2", "어떻게 바꿀까요?", emptyList()), step)
        assertEquals("새 질문이 화면에 남는다", step, chat.prompt)
        assertEquals("goal이 없으니 목표는 그대로", "대전", value(chat, "slots.arrival"))
        assertEquals("com.korail.talk", value(chat, "package"))

        assertEquals(GoalAnswer("gs_mock", "utt-2", "부산으로"), chat.answer("부산으로"))
        assertNull("같은 질문에 두 번째 답은 보내지 않는다", chat.answer("부산으로"))
        assertEquals(2, chat.answersSent)

        // 같은 응답을 다시 받아도 다시 답할 수 없다.
        assertEquals(GoalStep.Ignore(GoalVerdict.DUPLICATE), chat.receive(intent("utt-2", extra = fixQuestion)))
        assertNull(chat.answer("부산으로"))
        assertEquals(2, chat.answersSent)
    }

    @Test
    fun answerToFixQuestionChangesOnlyArrival() {
        val (chat, _) = declinedThenAsked()
        assertNotNull(chat.answer("부산으로"))

        val step = chat.receive(intent("utt-3", extra = ""","ask":{"type":"CONFIRM","text":"맞으세요?","options":["YES","NO"]},"goal":${railWith("부산")}"""))

        assertTrue(step is GoalStep.Confirm)
        val judged = (chat.log.last() as GoalLogLine.Received).judgement
        assertEquals(GoalVerdict.CHANGED, judged.verdict)
        assertEquals(setOf("slots.arrival"), judged.changed)
        assertEquals("부산", value(chat, "slots.arrival"))
    }

    @Test
    fun fixQuestionKeepsGoalProtection() {
        val (chat, _) = declinedThenAsked()
        assertNotNull(chat.answer("부산으로"))

        // 수정 질문 뒤라도 물어보지 않은 앱이 바뀌면 깨진 목표다.
        val broken = chat.receive(intent("utt-3", extra = ""","ask":{"type":"CONFIRM","text":"맞으세요?","options":["YES","NO"]},"goal":${railWith("부산", pkg = "org.example.other")}"""))
        assertEquals(GoalVerdict.BROKEN, (broken as GoalStep.Hold).verdict)
        assertEquals("com.korail.talk", value(chat, "package"))
        assertEquals("대전", value(chat, "slots.arrival"))
    }

    @Test
    fun goallessConfirmOrOpenAppAfterDeclineIsStillHeld() {
        val chat = confirming()
        chat.answer("아니요")

        val confirmStep = chat.receive(intent("utt-2", extra = ""","ask":{"type":"CONFIRM","text":"맞으세요?","options":["YES","NO"]}"""))
        assertEquals(GoalVerdict.UNVERIFIED, (confirmStep as GoalStep.Hold).verdict)
        assertNull("근거 없는 확인에는 답하지 않는다", chat.answer("네"))

        val open = chat.receive(intent("utt-3", status = "OPEN_APP", extra = ""","app":{"package":"com.korail.talk"}"""))
        assertEquals(GoalVerdict.UNVERIFIED, (open as GoalStep.Hold).verdict)

        // QUESTION · CONFIRM이 아닌 모르는 질문 종류는 실행하지 않는다.
        val unknown = chat.receive(intent("utt-4", extra = ""","ask":{"type":"SELECT","text":"고르세요","options":[]}"""))
        assertEquals(GoalStep.Ignore(GoalVerdict.REJECTED), unknown)
        assertNull(chat.answer("부산으로"))
        assertEquals(1, chat.answersSent)
    }

    @Test
    fun fixQuestionFromOtherSessionIsIgnored() {
        val chat = confirming()
        chat.answer("아니요")

        val other: C1IntentResponse = json.decodeFromString(
            """{"sessionId":"gs_other","requestId":"req-x","utteranceId":"utt-2","status":"ASK"$fixQuestion}""",
        )
        assertEquals(GoalStep.Ignore(GoalVerdict.REJECTED), chat.receive(other))
        assertNull("이전 확인 질문에 이미 답했으므로 보낼 것이 없다", chat.answer("부산으로"))
        assertEquals(1, chat.answersSent)
    }

    // ---------- 지원하지 않는 질문 유형 ----------

    private val unknownAsk = ""","ask":{"type":"UNKNOWN","text":"고르세요","options":["가","나"]}"""

    @Test
    fun unknownFirstAskWithoutGoalMakesNoQuestion() {
        val chat = GoalConversation()
        assertEquals(GoalStep.Ignore(GoalVerdict.REJECTED), chat.receive(intent("utt-1", extra = unknownAsk)))
        assertNull(chat.prompt)
        assertNull(chat.goal)
        assertNull(chat.answer("가"))
        assertEquals(0, chat.answersSent)
    }

    @Test
    fun unknownFirstAskWithGoalDoesNotStoreIt() {
        val chat = GoalConversation()
        assertEquals(GoalStep.Ignore(GoalVerdict.REJECTED), chat.receive(intent("utt-1", extra = """$unknownAsk,"goal":$rail""")))
        assertNull(chat.prompt)
        assertNull("목표를 저장하지 않는다", chat.goal)
        assertNull(chat.answer("가"))
        // 그 뒤에 온 정상 확인은 처음처럼 받는다.
        assertTrue(chat.receive(intent("utt-2", extra = confirm)) is GoalStep.Confirm)
        assertNotNull(chat.answer("네"))
    }

    @Test
    fun unknownAskWithChangedGoalKeepsTheGoal() {
        val chat = confirming()
        assertNotNull(chat.answer("부산으로"))
        val step = chat.receive(intent("utt-2", extra = """$unknownAsk,"goal":${railWith("부산")}"""))
        assertEquals(GoalStep.Ignore(GoalVerdict.REJECTED), step)
        assertEquals("대전", value(chat, "slots.arrival"))
        assertNull(chat.answer("가"))
        assertEquals(1, chat.answersSent)
    }

    // ---------- 안내 중 안내 밖 말 알림(GUIDE + notices) ----------

    private val notices = ""","notices":[{"reason":"DEVICE_SETTING","text":"글자 크기는 휴대폰 설정에서 바꿔 주세요"}]"""

    /** 도착지를 부산으로 고치고 앱까지 열어 안내 중인 대화 */
    private fun guidingToBusan(): GoalConversation = confirming().apply {
        answer("부산으로")
        val edited = ""","ask":{"type":"CONFIRM","text":"맞으세요?","options":["YES","NO"]},"goal":${railWith("부산")}"""
        assertTrue(receive(intent("utt-2", extra = edited)) is GoalStep.Confirm)
        answer("네")
        val open = ""","goal":${railWith("부산")},"app":{"package":"com.korail.talk"}"""
        assertEquals(GoalStep.OpenApp("com.korail.talk"), receive(intent("utt-3", status = "OPEN_APP", extra = open)))
    }

    private fun notified(step: GoalStep) = ((step as GoalStep.PassOn).action as GuideAction.Notify).notices.single()

    @Test
    fun noticeAfterEditPassesOnAndKeepsEditedGoal() {
        val chat = guidingToBusan()
        val before = chat.goal
        val step = chat.receive(intent("utt-4", status = "GUIDE", extra = notices))

        assertEquals("DEVICE_SETTING", notified(step).reason)
        assertEquals("고친 목표 그대로", before, chat.goal)
        assertEquals("부산", value(chat, "slots.arrival"))
        // 같은 알림이 다시 와도 한 번만 넘긴다.
        assertEquals(GoalStep.Ignore(GoalVerdict.DUPLICATE), chat.receive(intent("utt-4", status = "GUIDE", extra = notices)))
    }

    @Test
    fun noticeNeverChangesTheGoal() {
        // 알림에 다른 목표가 섞여 와도 알림만 넘긴다. 조건이 바뀐 것, 채워진 것, 빠진 것 모두 같다.
        val odd = listOf(
            railWith("대전"),
            railWith("부산").replace("\"passengers\":2", "\"passengers\":2,\"time\":\"15:00\""),
            """{"package":"com.korail.talk","task":"book_ticket","slots":{"arrival":"부산"}}""",
        )
        for (goal in odd) {
            val chat = guidingToBusan()
            val before = chat.goal
            notified(chat.receive(intent("utt-4", status = "GUIDE", extra = """$notices,"goal":$goal""")))
            assertEquals(goal, before, chat.goal)
            assertEquals(GoalVerdict.BROKEN, (chat.log.last() as GoalLogLine.Received).judgement.verdict)
        }
    }

    @Test
    fun noticeWhileConfirmingLeavesTheQuestionOpen() {
        val chat = confirming()
        assertNotNull(chat.answer("글자 크게 해 줘"))
        notified(chat.receive(intent("utt-2", status = "GUIDE", extra = """$notices,"goal":$rail""")))
        assertTrue(chat.prompt is GoalStep.Confirm)
        assertNotNull("확인 질문에 다시 답할 수 있다", chat.answer("네"))
        assertNull(chat.answer("네"))
        // 다음 응답도 확인 질문 뒤의 답으로 판정한다.
        chat.receive(intent("utt-3", status = "OPEN_APP", extra = ""","goal":$rail,"app":{"package":"com.korail.talk"}"""))
        assertEquals(AskKind.CONFIRM, (chat.log.last() as GoalLogLine.Received).judgement.asked)
    }

    @Test
    fun noticeAfterALimitChoiceKeepsItAnsweredUntilANewQuestion() {
        fun limit(first: String, second: String) =
            ""","reason":"CLARIFY_LIMIT","ask":{"type":"QUESTION","text":"골라 주세요","options":["$first","$second"]}"""
        val chat = GoalConversation()
        chat.receive(intent("utt-1", extra = limit("코레일톡", "배달의민족")))
        assertNotNull(chat.answer("코레일톡"))
        notified(chat.receive(intent("utt-2", status = "GUIDE", extra = notices)))
        assertNull("이미 고른 후보", chat.answer("코레일톡"))
        assertNull("같은 질문의 다른 후보", chat.answer("배달의민족"))

        chat.receive(intent("utt-3", extra = limit("부산", "대전")))
        assertNotNull("새 질문", chat.answer("부산"))
        assertNull(chat.answer("부산"))
        assertEquals(2, chat.answersSent)
    }

    @Test
    fun decliningAnEditWhileGuidingRestoresTheRunningGoal() {
        val chat = guidingToBusan()
        val running = chat.goal
        val add = railWith("대전").replace("\"passengers\":2", "\"passengers\":2,\"time\":\"15:00\"")
        val edited = ""","ask":{"type":"CONFIRM","text":"맞으세요?","options":["YES","NO"]},"goal":$add"""
        assertTrue(chat.receive(intent("utt-4", extra = edited)) is GoalStep.Confirm)
        assertEquals("대전", value(chat, "slots.arrival"))

        // 확인을 기다리는 중 온 알림은 고친 목표와 질문을 그대로 둔다.
        chat.answer("글자 크게 해 줘")
        notified(chat.receive(intent("utt-5", status = "GUIDE", extra = """$notices,"goal":$add""")))
        assertEquals("대전", value(chat, "slots.arrival"))
        assertTrue(chat.prompt is GoalStep.Confirm)

        // 「아니요」 뒤 서버가 안내하던 목표를 돌려보내면 그 목표로 돌아가고 확인 질문을 닫는다.
        chat.answer("아니요")
        notified(chat.receive(intent("utt-6", status = "GUIDE", extra = """$notices,"goal":${railWith("부산")}""")))
        assertEquals(running, chat.goal)
        assertNull(chat.prompt)
        assertNull(chat.answer("네"))
    }

    @Test
    fun noticesThatComeWithAQuestionAreKept() {
        val text = "글자 크기는 휴대폰 설정에서 바꿔 주세요"
        // 되묻는 중 안내 밖 말을 하면 서버가 알림과 질문을 같이 보낸다.
        val asking = GoalConversation()
        val question = asking.receive(intent("utt-1", extra = ""","ask":{"type":"QUESTION","text":"아까 여쭌 것에 답해 주세요"}$notices"""))
        assertEquals("아까 여쭌 것에 답해 주세요", (question as GoalStep.Question).text)
        assertEquals(listOf(text), question.notices.map { it.text })
        assertNotNull(asking.answer("대전"))

        val asked = GoalConversation().receive(intent("utt-1", extra = "$confirm$notices")) as GoalStep.Confirm
        assertEquals(listOf(text), asked.notices.map { it.text })

        for ((status, reason) in listOf("DONE" to "USER_CANCELLED", "STOP" to "OUT_OF_SCOPE")) {
            val step = confirming().receive(intent("utt-2", status = status, extra = ""","reason":"$reason"$notices""")) as GoalStep.PassOn
            assertEquals(status, listOf(text), step.notices.map { it.text })
        }
        // 알림이 없으면 비어 있고, 안내 중 알림은 Notify 안에만 있어 두 번 읽지 않는다.
        assertTrue((confirming().prompt as GoalStep.Confirm).notices.isEmpty())
        val passed = guidingToBusan().receive(intent("utt-4", status = "GUIDE", extra = notices)) as GoalStep.PassOn
        assertEquals(1, (passed.action as GuideAction.Notify).notices.size)
        assertTrue(passed.notices.isEmpty())
    }

    @Test
    fun noticeFromOtherSessionOrWithoutNoticesIsIgnored() {
        val chat = guidingToBusan()
        val other: C1IntentResponse = json.decodeFromString(
            """{"sessionId":"gs_other","requestId":"req-x","utteranceId":"utt-4","status":"GUIDE"$notices}""",
        )
        assertEquals(GoalStep.Ignore(GoalVerdict.REJECTED), chat.receive(other))
        assertEquals(GoalStep.Ignore(GoalVerdict.REJECTED), chat.receive(intent("utt-5", status = "GUIDE")))
        assertEquals("부산", value(chat, "slots.arrival"))
    }

    // ---------- 확인한 앱과 열 앱 ----------

    @Test
    fun openAppWithConfirmedPackageOpens() {
        val chat = confirming()
        chat.answer("네")

        val step = chat.receive(intent("utt-2", status = "OPEN_APP", extra = ""","goal":$rail,"app":{"package":"com.korail.talk"}"""))

        assertEquals(GoalStep.OpenApp("com.korail.talk"), step)
    }

    @Test
    fun openAppWithOtherPackageIsHeld() {
        val chat = confirming()
        chat.answer("네")

        val step = chat.receive(intent("utt-2", status = "OPEN_APP", extra = ""","goal":$rail,"app":{"package":"org.example.other"}"""))

        val held = step as GoalStep.Hold
        assertEquals(GoalVerdict.BROKEN, held.verdict)
        assertEquals("이전 목표 유지", "com.korail.talk", value(chat, "package"))
    }
}
