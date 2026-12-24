package kr.co.lgcns.dotori.guide.state

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kr.co.lgcns.dotori.guide.response.C1IntentResponse
import kr.co.lgcns.dotori.guide.session.GoalVerdict
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 3.5.2.2 완료 기준 3: 일반 앱 상태(GoalConversation)에서 07 · 08 · 09를 모의 응답으로 재생한다.
 * 응답은 `c1/goal-keep/replay.json`의 [모의] 값이다. 실서버 재생 결과가 아니다.
 */
class GoalReplayTest {

    private val json = Json { ignoreUnknownKeys = true }

    private class Step(val response: C1IntentResponse, val answer: String?)

    private val scenarios: Map<String, List<Step>> by lazy {
        val text = requireNotNull(javaClass.classLoader?.getResource("c1/goal-keep/replay.json")) { "재생 자료 없음" }
            .readText()
        json.parseToJsonElement(text).jsonObject["scenarios"]!!.jsonArray.associate { s ->
            val o = s.jsonObject
            o["id"]!!.jsonPrimitive.content to (o["steps"] as JsonArray).map { step ->
                val st = step.jsonObject
                Step(
                    json.decodeFromJsonElement(C1IntentResponse.serializer(), st["response"] as JsonObject),
                    st["answer"]?.jsonPrimitive?.contentOrNull,
                )
            }
        }
    }

    /** 응답을 차례로 받고, 답이 있으면 한 번 답한다. 받은 단계 목록을 돌려준다. */
    private fun play(id: String, chat: GoalConversation = GoalConversation()): Pair<GoalConversation, List<GoalStep>> {
        val steps = scenarios.getValue(id).map { step ->
            val shown = chat.receive(step.response)
            step.answer?.let { answer ->
                val sent = chat.answer(answer)
                assertEquals("$id: 답은 같은 세션으로", step.response.sessionId, sent?.sessionId)
            }
            shown
        }
        return chat to steps
    }

    private fun value(chat: GoalConversation, key: String) = chat.goal?.values?.get(key)?.jsonPrimitive?.content

    private fun verdicts(chat: GoalConversation) =
        chat.log.filterIsInstance<GoalLogLine.Received>().map { it.judgement.verdict }

    @Test
    fun allScenariosArePresent() {
        assertEquals(setOf("07-app", "08-task", "09b-add", "09-fix", "09a-kept", "09a-reorder"), scenarios.keys)
    }

    @Test
    fun replay07AppQuestionThenConfirmThenOpen() {
        val (chat, steps) = play("07-app")
        assertTrue(steps[0] is GoalStep.Question)
        assertEquals(listOf("코레일톡", "카카오톡"), (steps[0] as GoalStep.Question).options)
        assertTrue(steps[1] is GoalStep.Confirm)
        assertEquals(GoalStep.OpenApp("com.korail.talk"), steps[2])
        assertEquals(listOf(GoalVerdict.UNVERIFIED, GoalVerdict.CHANGED, GoalVerdict.KEPT), verdicts(chat))
        assertEquals(2, chat.answersSent)
    }

    @Test
    fun replay08KeepsAppAndFillsTask() {
        val (chat, steps) = play("08-task")
        assertEquals(GoalStep.OpenApp("com.kakao.talk"), steps.last())
        assertEquals("com.kakao.talk", value(chat, "package"))
        assertEquals("send_message", value(chat, "task"))
        assertEquals(listOf(GoalVerdict.CHANGED, GoalVerdict.CHANGED, GoalVerdict.KEPT), verdicts(chat))
    }

    @Test
    fun replay09bConditionsAddedAndKeptAfterYes() {
        val (chat, steps) = play("09b-add")
        assertTrue("09-B 할 일 질문은 후보 없는 되묻기", steps[0] is GoalStep.Question)
        assertTrue("네 · 아니요는 단순 확인", steps[1] is GoalStep.Confirm)
        assertEquals(GoalStep.OpenApp("com.korail.talk"), steps[2])
        assertEquals("서울", value(chat, "slots.departure"))
        assertEquals("대전", value(chat, "slots.arrival"))
        assertEquals("2026-12-24", value(chat, "slots.date"))
        assertEquals("2", value(chat, "slots.passengers"))
    }

    @Test
    fun replay09OnlyArrivalChanges() {
        val (chat, _) = play("09-fix")
        val fix = chat.log.filterIsInstance<GoalLogLine.Received>()[1].judgement
        assertEquals(setOf("slots.arrival"), fix.changed)
        assertTrue(fix.kept.containsAll(setOf("slots.departure", "slots.date", "slots.passengers")))
        assertEquals("부산", value(chat, "slots.arrival"))
        assertEquals("2026-12-24", value(chat, "slots.date"))
    }

    @Test
    fun replay09aAppAnswerKeepsCancelOrder() {
        val (chat, steps) = play("09a-kept")
        assertEquals(GoalStep.OpenApp("com.sampleapp.baemin"), steps.last())
        assertEquals("cancel_order", value(chat, "task"))
    }

    @Test
    fun replay09aReorderIsHeldAndNotConfirmed() {
        val (chat, steps) = play("09a-reorder")
        val held = steps.last() as GoalStep.Hold
        assertEquals(GoalVerdict.BROKEN, held.verdict)
        assertEquals("cancel_order", value(chat, "task"))
        assertNull("확인 단계로 넘기지 않으므로 패키지도 반영하지 않음", value(chat, "package"))
        assertNull("깨진 응답의 확인 질문에는 답할 수 없음", chat.answer("네"))
        assertEquals(1, chat.answersSent)
    }

    // 후보를 빠르게 두 번 눌러도, 같은 응답을 다시 받아도 요청은 한 건
    @Test
    fun doubleTapAndRepeatedResponseSendOnce() {
        val chat = GoalConversation()
        val first = scenarios.getValue("07-app")[0].response
        chat.receive(first)
        assertEquals("코레일톡", chat.answer("코레일톡")?.text)
        assertNull(chat.answer("코레일톡"))
        assertNull(chat.answer("카카오톡"))

        assertEquals(GoalStep.Ignore(GoalVerdict.DUPLICATE), chat.receive(first))
        assertNull(chat.answer("코레일톡"))
        assertEquals(1, chat.answersSent)
    }

    // 다른 세션 응답은 끼워 넣지 않는다
    @Test
    fun otherSessionIsIgnored() {
        val (chat, _) = play("08-task")
        val other = scenarios.getValue("07-app")[1].response
        assertEquals(GoalStep.Ignore(GoalVerdict.REJECTED), chat.receive(other))
        assertEquals("com.kakao.talk", value(chat, "package"))
        assertEquals(2, chat.answersSent)
    }
}
