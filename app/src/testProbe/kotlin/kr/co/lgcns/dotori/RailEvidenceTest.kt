package kr.co.lgcns.dotori

import com.google.gson.JsonObject
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test

class RailEvidenceTest {
    private val frame = RailFrame(1, mapOf(
        RailControl.FROM to listOf(10, 10, 30, 30),
        RailControl.TO to listOf(50, 10, 80, 30),
        RailControl.SEARCH to listOf(10, 90, 80, 120),
    ))
    private val audit = RailAudit(frame, "7", 7) { true }
    private val evidence = audit.evidence
    private var calls = 0
    private val secret = "private-fixture"
    private fun runGuide(
        change: (JsonObject) -> Unit = {},
        reply: (JsonObject) -> Unit = {},
    ) {
        val flow = GuideFlow { _, q ->
            calls++
            JsonObject().apply {
                for (key in listOf("requestId", "snapshotId", "sessionId")) add(key, q[key])
                addProperty("status", "GUIDE")
                add("target", JsonObject().apply { addProperty("idx", 3) })
                reply(this)
            }
        }
        val packet = flow.next(secret, frame.payload("7", 7)).also(change)
        runBlocking { flow.run("next", packet, audit) {} }
    }

    private fun checkSummary(vararg values: String) {
        val summary = evidence.summary()
        for (value in values) assertTrue(summary, summary.contains(value))
        assertFalse(summary.contains(secret))
    }

    @Test fun malformedTargetCannotCountAsDeparture() {
        for (bad in listOf("""{"idx":"3"}""", """{"idx":[3]}""", """{"idx":3,"text":["출발"]}""")) {
            assertThrows(IllegalArgumentException::class.java) {
                runGuide { it.add("target", com.google.gson.JsonParser.parseString(bad)) }
            }
            checkSummary("단일 강조 미확인")
        }
    }

    @Test fun validReplyRequiresExactlyOneDraw() {
        runGuide { it.getAsJsonObject("target").addProperty("text", "출발") }
        checkSummary("금지 필드 0개", "요소 3개", "BUTTON 3개", "3 출발", "4 도착", "5 열차 조회",
            "요청 번호 일치", "화면 번호 일치", "target.idx 3", "target.text 일치", "단일 강조 미확인")
        evidence.onDrawn(RailControl.FROM)
        checkSummary("그리기 1개", "단일 강조 일치")
        evidence.onDrawn(RailControl.FROM)
        checkSummary("그리기 2개", "단일 강조 미확인")
    }

    @Test fun missingTextIsDistinctFromMismatch() {
        runGuide()
        checkSummary("target.text 없음")
        assertThrows(IllegalArgumentException::class.java) {
            runGuide { it.getAsJsonObject("target").addProperty("text", secret) }
        }
        checkSummary("target.text 불일치", "단일 강조 미확인")
    }

    @Test fun differentValidButtonDoesNotPassDeparture() {
        runGuide { it.getAsJsonObject("target").addProperty("idx", 4) }
        evidence.onDrawn(RailControl.TO)
        checkSummary("target.idx 4", "출발 번호 불일치", "단일 강조 미확인")
    }

    @Test fun mismatchedIdsDoNotReusePriorSuccess() {
        runGuide()
        evidence.onDrawn(RailControl.FROM)
        for (key in listOf("requestId", "snapshotId")) {
            assertThrows(IllegalArgumentException::class.java) {
                runGuide { it.addProperty(key, secret) }
            }
            checkSummary("불일치", "대상 확인 전", "단일 강조 미확인")
            assertFalse(evidence.summary().contains("target.idx"))
        }
    }

    @Test fun forbiddenFieldsAcrossLevelsAreCountedWithoutSending() {
        assertThrows(GuideFailure::class.java) {
            runGuide(change = { body ->
                body.addProperty("password", secret)
                body.getAsJsonObject("app").addProperty(secret, true)
                val screen = body.getAsJsonObject("screen")
                screen.addProperty("raw", secret)
                screen.getAsJsonArray("elements")[0].asJsonObject.addProperty("desc", secret)
            })
        }
        assertEquals(0, calls)
        checkSummary("금지 필드 4개", "전송 전 검사 미통과")
    }

    @Test fun sensitiveValueInAllowedFieldDoesNotPass() {
        assertThrows(GuideFailure::class.java) {
            runGuide(change = {
                val rows = it.getAsJsonObject("screen").getAsJsonArray("elements")
                rows[0].asJsonObject.addProperty("text", secret)
            })
        }
        assertEquals(0, calls)
        checkSummary("금지 필드 0개", "전송 전 검사 미통과")
    }

    @Test fun staleWindowPreventsPostEvenWhenNoKeysAreForbidden() {
        val stale = RailAudit(frame, "7", 7) { false }
        val flow = GuideFlow { _, _ -> calls++; error("unexpected post") }
        val request = flow.next(secret, frame.payload("7", 7))
        assertThrows(GuideFailure::class.java) {
            runBlocking { flow.run("next", request, stale) {} }
        }
        assertEquals(0, calls)
        assertTrue(stale.evidence.summary().contains("전송 전 검사 미통과"))
    }

    @Test fun failedPostDoesNotRetainAnEarlierDraw() {
        runGuide()
        evidence.onDrawn(RailControl.FROM)
        val flow = GuideFlow { _, _ -> throw GuideFailure(secret) }
        val request = flow.next(secret, frame.payload("7", 7))
        assertThrows(GuideFailure::class.java) {
            runBlocking { flow.run("next", request, audit) {} }
        }
        checkSummary("응답 미확인", "단일 강조 미확인")
    }

    @Test fun waitPollShowsOnlyFinalAttempt() {
        runGuide {
            if (calls == 1) {
                it.addProperty("status", "WAIT")
                it.addProperty("retryAfterMs", 250)
            }
        }
        assertEquals(2, calls)
        checkSummary("2회차", "target.idx 3", "요청 번호 일치")
        assertFalse(evidence.summary().contains("WAIT"))
    }
}
