package kr.co.lgcns.dotori.guide.session

import kotlinx.serialization.json.Json
import kr.co.lgcns.dotori.guide.response.C1IntentResponse
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 3.5.2.2 판정표의 모의 시험. 응답은 앱 파트가 C1 0.11.0 모양(korail ok02 · ok03)을 따라 만든 값이고
 * 실제 서버에서 받은 답이 아니다. 07 앱 되묻기 · 08 할 일 되묻기 · 09 추가 답변으로 조건 하나 고치기.
 *
 * 08 · 09-B · 09-A의 package나 task 한쪽만 있는 goal은 [모의] 부분 목표 가정이다. C1 0.11.0 Goal은
 * goal이 있으면 package와 task를 모두 요구하므로, 실제 응답 형식은 석주님 · 우진님 대조 뒤 맞춘다.
 */
class GoalKeeperTest {

    private val json = Json { ignoreUnknownKeys = true }

    private fun response(body: String): C1IntentResponse = json.decodeFromString(body)

    private fun intent(
        utt: String,
        status: String = "ASK",
        ask: String? = null,
        goal: String? = null,
        session: String = "gs_mock",
        extra: String = "",
    ): C1IntentResponse = response(
        """
        {"sessionId":"$session","requestId":"req-$utt","utteranceId":"$utt","status":"$status"
        ${ask?.let { ""","ask":$it""" } ?: ""}
        ${goal?.let { ""","goal":$it""" } ?: ""}
        $extra}
        """.trimIndent(),
    )

    private val confirm = """{"type":"CONFIRM","text":"맞으세요?","options":["YES","NO"]}"""

    private fun rail(arrival: String = "대전", date: String? = "2026-12-24", passengers: Int = 2) =
        """{"package":"com.korail.talk","task":"book_ticket","slots":{"departure":"서울","arrival":"$arrival"""" +
            (date?.let { ""","date":"$it"""" } ?: "") + ""","passengers":$passengers}}"""

    private fun railOpen(utt: String) = intent(
        utt,
        status = "OPEN_APP",
        goal = rail(),
        extra = ""","app":{"package":"com.korail.talk"}""",
    )

    // 07 실행할 앱이 애매함
    @Test
    fun case07AppAskFixesChosenAppAndKeepsSession() {
        val keeper = GoalKeeper()
        val ask = """{"type":"QUESTION","text":"어떤 앱을 도와드릴까요?","options":["코레일톡","카카오톡"]}"""

        val first = keeper.accept(intent("utt-07-1", ask = ask))
        assertEquals(GoalVerdict.UNVERIFIED, first.verdict)
        assertNull(keeper.goal)

        val answer = keeper.accept(intent("utt-07-2", ask = confirm, goal = rail()))
        assertEquals(AskKind.APP, answer.asked)
        assertEquals(GoalVerdict.CHANGED, answer.verdict)
        assertTrue(answer.sameSession && answer.newUtterance)
        assertTrue("package" in answer.filled)
        assertEquals("\"com.korail.talk\"", keeper.goal!!.values["package"].toString())
    }

    // 08 할 일이 애매함
    @Test
    fun case08TaskAskKeepsChosenApp() {
        val keeper = GoalKeeper()
        val ask = """{"type":"QUESTION","text":"카카오톡에서 무엇을 도와드릴까요?","options":["메시지 보내기","사진 보내기"]}"""
        keeper.accept(intent("utt-08-1", ask = ask, goal = """{"package":"com.kakao.talk"}"""))

        val answer = keeper.accept(
            intent("utt-08-2", ask = confirm, goal = """{"package":"com.kakao.talk","task":"send_message"}"""),
        )
        assertEquals(AskKind.TASK, answer.asked)
        assertEquals(GoalVerdict.CHANGED, answer.verdict)
        assertEquals(setOf("package"), answer.kept)
        assertEquals(setOf("task"), answer.filled)
    }

    @Test
    fun case08AppSwitchedAfterTaskAskIsBroken() {
        val keeper = GoalKeeper()
        val ask = """{"type":"QUESTION","text":"무엇을 도와드릴까요?","options":["메시지 보내기"]}"""
        keeper.accept(intent("utt-08-1", ask = ask, goal = """{"package":"com.kakao.talk"}"""))

        val answer = keeper.accept(
            intent("utt-08-2", ask = confirm, goal = """{"package":"com.sampleapp.baemin","task":"order_food"}"""),
        )
        assertEquals(GoalVerdict.BROKEN, answer.verdict)
        assertEquals(setOf("package"), answer.changed)
        assertEquals("\"com.kakao.talk\"", keeper.goal!!.values["package"].toString())
    }

    // 12/22 실서버 08 → 09-B → 네 흐름을 모의 응답으로 재생. 실제 서버 응답 원문이 아니다.
    @Test
    fun case09bTaskAnswerAlsoFillsConditionsThenYesKeepsAll() {
        val keeper = GoalKeeper()
        val ask = """{"type":"QUESTION","text":"코레일톡에서 무엇을 도와드릴까요?","options":[]}"""
        keeper.accept(intent("utt-08-1", ask = ask, goal = """{"package":"com.korail.talk"}"""))

        val answer = keeper.accept(intent("utt-09b-2", ask = confirm, goal = rail()))
        assertEquals(AskKind.TASK, answer.asked)
        assertEquals(GoalVerdict.CHANGED, answer.verdict)
        assertEquals(setOf("package"), answer.kept)
        assertEquals(
            setOf("task", "slots.departure", "slots.arrival", "slots.date", "slots.passengers"),
            answer.filled,
        )

        val yes = keeper.accept(railOpen("utt-09b-3"))
        assertEquals(AskKind.CONFIRM, yes.asked)
        assertEquals(GoalVerdict.KEPT, yes.verdict)
        assertEquals(3, keeper.log.count { it.applied })
    }

    // 최초 목표가 비어 있는 경우: 앱 질문 → 앱만 답함 → 할 일 질문 (12/22 오후 09-A와 같은 순서)
    @Test
    fun case09aEmptyGoalIsFilledStepByStep() {
        val keeper = GoalKeeper()
        val appAsk = """{"type":"QUESTION","text":"어느 앱으로 하실까요?","options":[]}"""
        val first = keeper.accept(intent("utt-07-1", ask = appAsk))
        assertEquals(GoalVerdict.UNVERIFIED, first.verdict)

        val taskAsk = """{"type":"QUESTION","text":"무엇을 도와드릴까요?","options":[]}"""
        val app = keeper.accept(intent("utt-09a-2", ask = taskAsk, goal = """{"package":"com.sampleapp.baemin"}"""))
        assertEquals(AskKind.APP, app.asked)
        assertEquals(GoalVerdict.CHANGED, app.verdict)
        assertEquals(setOf("package"), app.filled)

        val task = keeper.accept(
            intent("utt-09a-3", ask = confirm, goal = """{"package":"com.sampleapp.baemin","task":"cancel_order"}"""),
        )
        assertEquals(AskKind.TASK, task.asked)
        assertEquals(GoalVerdict.CHANGED, task.verdict)
        assertEquals(setOf("package"), task.kept)
    }

    // 기존 목표가 있는 경우: 주문 취소를 정한 뒤 앱만 물음 (07 → 09-A)
    private val cancelOnly = """{"task":"cancel_order"}"""
    private val appAsk = """{"type":"QUESTION","text":"어느 앱으로 하실까요?","options":["배달의민족"]}"""

    @Test
    fun case09aAppAnswerKeepsCancelOrder() {
        val keeper = GoalKeeper()
        keeper.accept(intent("utt-07-1", ask = appAsk, goal = cancelOnly))

        val answer = keeper.accept(
            intent("utt-09a-2", ask = confirm, goal = """{"package":"com.sampleapp.baemin","task":"cancel_order"}"""),
        )
        assertEquals(AskKind.APP, answer.asked)
        assertEquals(GoalVerdict.CHANGED, answer.verdict)
        assertEquals(setOf("task"), answer.kept)
        assertEquals(setOf("package"), answer.filled)
    }

    @Test
    fun case09aCancelTurnedIntoReorderIsBroken() {
        val keeper = GoalKeeper()
        keeper.accept(intent("utt-07-1", ask = appAsk, goal = cancelOnly))

        val answer = keeper.accept(
            intent("utt-09a-2", ask = confirm, goal = """{"package":"com.sampleapp.baemin","task":"reorder"}"""),
        )
        assertEquals(GoalVerdict.BROKEN, answer.verdict)
        assertEquals(setOf("task"), answer.changed)
        assertEquals("\"cancel_order\"", keeper.goal!!.values["task"].toString())
        assertNull(keeper.goal!!.values["package"])
    }

    @Test
    fun case09aCancelDroppedAfterAppAnswerIsBroken() {
        val keeper = GoalKeeper()
        keeper.accept(intent("utt-07-1", ask = appAsk, goal = cancelOnly))

        val answer = keeper.accept(intent("utt-09a-2", ask = confirm, goal = """{"package":"com.sampleapp.baemin"}"""))
        assertEquals(GoalVerdict.BROKEN, answer.verdict)
        assertEquals(setOf("task"), answer.lost)
        assertEquals("\"cancel_order\"", keeper.goal!!.values["task"].toString())
    }

    // 09 추가 답변으로 조건 하나만 수정
    @Test
    fun case09OnlyArrivalChangesAndOtherConditionsStay() {
        val keeper = GoalKeeper()
        keeper.accept(intent("utt-09-1", ask = confirm, goal = rail()))

        val answer = keeper.accept(intent("utt-09-2", ask = confirm, goal = rail(arrival = "부산")))
        assertEquals(AskKind.CONFIRM, answer.asked)
        assertEquals(GoalVerdict.CHANGED, answer.verdict)
        assertTrue(answer.sameSession && answer.newUtterance)
        assertEquals(setOf("slots.arrival"), answer.changed)
        assertEquals(
            setOf("package", "task", "slots.departure", "slots.date", "slots.passengers"),
            answer.kept,
        )
        assertTrue(answer.lost.isEmpty())
    }

    @Test
    fun case09DroppedDateIsBrokenAndOldGoalStays() {
        val keeper = GoalKeeper()
        keeper.accept(intent("utt-09-1", ask = confirm, goal = rail()))

        val answer = keeper.accept(intent("utt-09-2", ask = confirm, goal = rail(arrival = "부산", date = null)))
        assertEquals(GoalVerdict.BROKEN, answer.verdict)
        assertEquals(setOf("slots.date"), answer.lost)
        assertEquals("\"대전\"", keeper.goal!!.values["slots.arrival"].toString())
    }

    // 09 도착역만 고쳤는데 날짜까지 바뀌는 경우(#38 리뷰). 고칠 값의 근거는 플랫폼과 협의 중이라 [모의]로 넣는다.
    private val arrivalOnly = setOf("slots.arrival")

    @Test
    fun case09ArrivalAndDateBothChangedWithoutEvidenceIsUnverified() {
        val keeper = GoalKeeper()
        keeper.accept(intent("utt-09-1", ask = confirm, goal = rail()))

        val answer = keeper.accept(intent("utt-09-2", ask = confirm, goal = rail(arrival = "부산", date = "2026-12-25")))
        assertEquals(GoalVerdict.UNVERIFIED, answer.verdict)
        assertEquals(setOf("slots.arrival", "slots.date"), answer.changed)
        assertNull(answer.fixTarget)
        assertEquals("\"대전\"", keeper.goal!!.values["slots.arrival"].toString())
        assertEquals("\"2026-12-24\"", keeper.goal!!.values["slots.date"].toString())
    }

    @Test
    fun case09ArrivalTargetButDateAlsoChangedIsBroken() {
        val keeper = GoalKeeper()
        keeper.accept(intent("utt-09-1", ask = confirm, goal = rail()))

        val answer = keeper.accept(
            intent("utt-09-2", ask = confirm, goal = rail(arrival = "부산", date = "2026-12-25")),
            fixTarget = arrivalOnly,
        )
        assertEquals(GoalVerdict.BROKEN, answer.verdict)
        assertEquals(arrivalOnly, answer.fixTarget)
        assertEquals("\"대전\"", keeper.goal!!.values["slots.arrival"].toString())
        assertEquals("\"2026-12-24\"", keeper.goal!!.values["slots.date"].toString())
    }

    @Test
    fun case09ArrivalTargetAndOnlyArrivalChangedIsChanged() {
        val keeper = GoalKeeper()
        keeper.accept(intent("utt-09-1", ask = confirm, goal = rail()))

        val answer = keeper.accept(intent("utt-09-2", ask = confirm, goal = rail(arrival = "부산")), fixTarget = arrivalOnly)
        assertEquals(GoalVerdict.CHANGED, answer.verdict)
        assertEquals("\"부산\"", keeper.goal!!.values["slots.arrival"].toString())
        assertEquals("\"2026-12-24\"", keeper.goal!!.values["slots.date"].toString())
    }

    // OPEN_APP의 실행 대상이 확인한 목표 앱과 다르면 막는다(#38 리뷰)
    @Test
    fun openAppForOtherPackageIsBrokenAndOldGoalStays() {
        val keeper = GoalKeeper()
        keeper.accept(intent("utt-1", ask = confirm, goal = rail()))

        val open = keeper.accept(
            intent("utt-2", status = "OPEN_APP", goal = rail(), extra = ""","app":{"package":"org.example.other"}"""),
        )
        assertEquals(GoalVerdict.BROKEN, open.verdict)
        assertTrue(open.appMismatch)
        assertEquals("\"com.korail.talk\"", keeper.goal!!.values["package"].toString())
    }

    @Test
    fun yesAfterConfirmKeepsEverything() {
        val keeper = GoalKeeper()
        keeper.accept(intent("utt-1", ask = confirm, goal = rail()))

        val open = keeper.accept(railOpen("utt-2"))
        assertEquals(AskKind.CONFIRM, open.asked)
        assertEquals(GoalVerdict.KEPT, open.verdict)
        assertTrue(open.changed.isEmpty() && open.filled.isEmpty())
    }

    // 같은 응답을 다시 넣어도 한 번만 반영한다
    @Test
    fun sameResponseTwiceIsAppliedOnce() {
        val keeper = GoalKeeper()
        keeper.accept(intent("utt-09-1", ask = confirm, goal = rail()))
        val changed = intent("utt-09-2", ask = confirm, goal = rail(arrival = "부산"))
        keeper.accept(changed)

        val again = keeper.accept(changed)
        assertEquals(GoalVerdict.DUPLICATE, again.verdict)
        assertFalse(again.applied)
        assertEquals(2, keeper.log.count { it.applied })
        assertEquals("\"부산\"", keeper.goal!!.values["slots.arrival"].toString())
    }

    @Test
    fun waitDoesNotUseUpTheUtterance() {
        val keeper = GoalKeeper()
        keeper.accept(intent("utt-1", ask = confirm, goal = rail()))

        val wait = keeper.accept(intent("utt-2", status = "WAIT", extra = ""","retryAfterMs":3000,"reason":"AI_TIMEOUT""""))
        assertEquals(GoalVerdict.WAITING, wait.verdict)
        assertFalse(wait.applied)

        val answer = keeper.accept(intent("utt-2", ask = confirm, goal = rail(arrival = "부산")))
        assertEquals(GoalVerdict.CHANGED, answer.verdict)
    }

    // 서버 증거가 없으면 미검증
    @Test
    fun missingGoalAfterAnswerIsUnverifiedAndKeepsOldGoal() {
        val keeper = GoalKeeper()
        keeper.accept(intent("utt-1", ask = confirm, goal = rail()))

        val answer = keeper.accept(intent("utt-2", ask = confirm))
        assertEquals(GoalVerdict.UNVERIFIED, answer.verdict)
        assertTrue(answer.lost.isEmpty())
        assertEquals("\"대전\"", keeper.goal!!.values["slots.arrival"].toString())
    }

    // 모르는 명령 · 다른 세션은 실행하지 않는다
    @Test
    fun unknownStatusAndOtherSessionAreRejected() {
        val keeper = GoalKeeper()
        keeper.accept(intent("utt-1", ask = confirm, goal = rail()))

        val unknown = keeper.accept(intent("utt-2", status = "TELEPORT", goal = rail(arrival = "부산")))
        assertEquals(GoalVerdict.REJECTED, unknown.verdict)

        val other = keeper.accept(intent("utt-3", ask = confirm, goal = rail(arrival = "부산"), session = "gs_other"))
        assertEquals(GoalVerdict.REJECTED, other.verdict)
        assertFalse(other.sameSession)

        assertEquals("\"대전\"", keeper.goal!!.values["slots.arrival"].toString())
        assertEquals(1, keeper.log.count { it.applied })
    }

    @Test
    fun newRequestWithoutQuestionMayOnlyChangeConditions() {
        val keeper = GoalKeeper()
        keeper.accept(railOpen("utt-1"))

        val switched = keeper.accept(railOpen("utt-2").copy(goal = json.parseToJsonElement(
            """{"package":"com.korail.talk","task":"refund_ticket","slots":{"departure":"서울","arrival":"대전","date":"2026-12-24","passengers":2}}""",
        ) as kotlinx.serialization.json.JsonObject))
        assertNull(switched.asked)
        assertEquals(GoalVerdict.BROKEN, switched.verdict)
    }
}
