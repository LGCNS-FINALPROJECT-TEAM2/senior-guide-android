package kr.co.lgcns.dotori.guide.state

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonPrimitive
import kr.co.lgcns.dotori.guide.response.C1IntentResponse
import kr.co.lgcns.dotori.guide.response.GuideAction
import kr.co.lgcns.dotori.guide.session.GoalVerdict
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * #38 리뷰 반영: 취소 · 중단 응답 전달, 확인한 앱과 열 앱의 일치, 고칠 값 밖의 조건 변경.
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

    // ---------- 고칠 값 밖의 조건 변경 ----------

    @Test
    fun arrivalFixThatAlsoMovesDateIsHeld() {
        val chat = confirming()
        chat.answer("도착지만 부산으로")
        val moved = rail.replace("대전", "부산").replace("2026-12-24", "2026-12-25")

        val step = chat.receive(
            intent("utt-2", extra = ""","ask":{"type":"CONFIRM","text":"맞으세요?","options":["YES","NO"]},"goal":$moved"""),
            fixTarget = setOf("slots.arrival"),
        )

        assertEquals(GoalVerdict.BROKEN, (step as GoalStep.Hold).verdict)
        assertEquals("대전", value(chat, "slots.arrival"))
        assertEquals("2026-12-24", value(chat, "slots.date"))
    }
}
