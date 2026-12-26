package kr.co.lgcns.dotori.guide.response

import kotlinx.serialization.json.*
import org.junit.Assert.*
import org.junit.Test

/** C1 0.18.0 examples from senior-guide-backend 3ee7551, contracts/examples/korail. */
class IntentGuideTest {
    private fun example(name: String) = requireNotNull(
        javaClass.getResource("/c1/korail/$name.response.json")
    ).readText()

    private fun action(name: String) = GuideResponseInterpreter.intent(example(name)).action

    @Test fun changeAnswersUseReturnedGoalAndSay() {
        val yes = action("ok38-intent-change-yes") as GuideAction.Notify
        val no = action("ok39-intent-change-no") as GuideAction.Notify
        assertEquals(listOf("바꾼 대로 이어서 안내할게요"), yes.messages)
        assertEquals(listOf("그대로 이어서 안내할게요"), no.messages)
        val after = requireNotNull(yes.goal)["slots"]!!.jsonObject
        val before = requireNotNull(no.goal)["slots"]!!.jsonObject
        assertEquals("부산", after["arrival"]!!.jsonPrimitive.content)
        assertEquals("대전", before["arrival"]!!.jsonPrimitive.content)
        assertEquals(before - "arrival", after - "arrival")
    }

    @Test fun existingNoticeTakesPrecedenceOverSay() {
        val reply = action("ok10-intent-oos-guiding") as GuideAction.Notify
        assertEquals(listOf(reply.notices.single().text), reply.messages)
        assertNull(reply.say)
        assertEquals("book_ticket", reply.goal?.get("task")?.jsonPrimitive?.content)
    }

    @Test fun noticesKeepWireOrderAndNeedNoGoal() {
        val r = C1IntentResponse("s", "r", "u", "GUIDE", notices = listOf(
            C1Notice("NO_INSTALLED_APP", "첫째"), C1Notice("DEVICE_SETTING", "둘째")
        ), say = "둘째")
        assertEquals(listOf("첫째", "둘째"), (GuideResponseInterpreter.intent(r) as GuideAction.Notify).messages)
    }

    @Test fun malformedChangeAnswersNeverResume() {
        for (name in listOf("bad25-intent-guide-no-notices-no-say", "bad26-intent-guide-no-notices-no-goal",
            "bad27-intent-guide-goal-null", "bad28-intent-guide-blank-say")) {
            assertTrue(name, action(name) is GuideAction.Reject)
        }
    }

    @Test fun invalidNoticesAndPartialGoalsCannotFallBackToSay() {
        val r = Json.decodeFromString<C1IntentResponse>(example("ok38-intent-change-yes"))
        val goal = requireNotNull(r.goal)
        for (bad in listOf(
            r.copy(goal = JsonObject(goal - "package")),
            r.copy(goal = JsonObject(goal + ("task" to JsonPrimitive(42)))),
            r.copy(goal = JsonObject(goal + ("slots" to JsonArray(emptyList())))),
            r.copy(notices = listOf(C1Notice("DEVICE_SETTING", " "))),
            r.copy(notices = List(6) { C1Notice("DEVICE_SETTING", "안내") })
        )) assertTrue(GuideResponseInterpreter.intent(bad) is GuideAction.Reject)
    }
}
