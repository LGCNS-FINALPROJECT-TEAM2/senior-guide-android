package kr.co.lgcns.dotori

import com.google.gson.JsonParser
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test

class GuideContractTest {
    private fun reply(route: String, json: String): Reply = runBlocking {
        val flow = GuideFlow { _, request ->
            JsonParser.parseString(json).asJsonObject.apply {
                addProperty("sessionId", "s")
                add("requestId", request["requestId"])
                val key = if (route == "next") "snapshotId" else "utteranceId"
                add(key, request[key])
            }
        }
        val body = if (route == "next") flow.next("s") else flow.intent("s", "시험")
        flow.run(route, body) {}
    }

    @Test fun ok35ExplicitNullAndOmittedFieldsGiveSameReply() {
        val fields = """"status":"PICK_BY_USER","reason":"AI_UNSURE","say":"직접 골라 주세요""""
        val expected = reply("next", "{$fields}")
        assertNull(expected.highlight)
        assertEquals("직접 골라 주세요", expected.message)
        for (extra in listOf(""""target":null""", """"scroll":null""", """"target":null,"scroll":null""")) {
            assertEquals(expected, reply("next", "{$fields,$extra}"))
        }
    }

    @Test fun nullableSiblingDoesNotHideValidHighlightOrScroll() {
        val tap = reply("next", """{"status":"GUIDE","target":{"idx":3},"scroll":null}""")
        assertEquals(3, tap.highlight)
        val scroll = reply("next", """{"status":"GUIDE","target":null,"scroll":{"dir":"NEXT"}}""")
        assertEquals("NEXT", scroll.message)
        assertNull(scroll.highlight)
    }

    @Test fun malformedObjectIsNotTreatedAsMissing() {
        for (key in listOf("target", "scroll")) {
            assertThrows(IllegalStateException::class.java) {
                reply("next", """{"status":"PICK_BY_USER","$key":false}""")
            }
        }
    }

    @Test fun ok36OnlyServerChoicesCanBeSentAtLimit() {
        val question = reply("intent", """{"status":"ASK","reason":"CLARIFY_LIMIT",
            "ask":{"type":"QUESTION","text":"눌러서 골라 주세요","options":["코레일톡","배달의민족"]}}""")
        assertFalse(question.acceptsInput())
        assertTrue(question.acceptsInput("코레일톡"))
        assertTrue(question.acceptsInput("배달의민족"))
        assertFalse(question.acceptsInput("다른 답변"))
        assertFalse(question.clarificationEnded)
    }

    @Test fun ok37ServerStopDoesNotAcceptMoreAnswers() {
        val stop = reply("intent", """{"status":"STOP","reason":"CLARIFY_LIMIT","say":"처음부터 말씀해 주세요"}""")
        assertTrue(stop.clarificationEnded)
        assertFalse(stop.acceptsInput())
        assertFalse(stop.acceptsInput("코레일톡"))
        assertEquals("처음부터 말씀해 주세요", stop.message)
        assertTrue(Reply().acceptsInput())
        assertFalse(Reply(status = "STOP", reason = "SENSITIVE_SCREEN").clarificationEnded)
    }

    @Test fun invalidLimitResponsesCannotFallBackToFreeInput() {
        for (fields in listOf(
            """"status":"PICK_BY_USER"""",
            """"status":"ASK","ask":{"type":"QUESTION"}""",
            """"status":"ASK","ask":{"type":"QUESTION","options":[]}""",
            """"status":"ASK","ask":{"type":"QUESTION","options":[" "]}""",
            """"status":"ASK","ask":{"type":"CONFIRM","options":["YES"]}"""
        )) {
            assertThrows(IllegalArgumentException::class.java) {
                reply("intent", """{"reason":"CLARIFY_LIMIT",$fields}""")
            }
        }
    }

    @Test fun ordinaryQuestionAndConfirmationRetainTheirInputModes() {
        val ask = reply("intent", """{"status":"ASK","ask":{"type":"QUESTION","options":["코레일톡"]}}""")
        assertTrue(ask.acceptsInput())
        assertTrue(ask.acceptsInput("코레일톡"))
        val confirm = reply("intent", """{"status":"ASK","ask":{"type":"CONFIRM","options":["YES","NO"]}}""")
        assertFalse(confirm.acceptsInput())
        assertTrue(confirm.acceptsInput("NO"))
    }
}
