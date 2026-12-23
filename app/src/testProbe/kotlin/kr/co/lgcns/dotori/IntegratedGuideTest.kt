package kr.co.lgcns.dotori

import com.google.gson.JsonObject
import kr.co.lgcns.dotori.guide.session.GuideCloseGate
import kotlinx.coroutines.*
import org.junit.Assert.*
import org.junit.Test

class IntegratedGuideTest {
    private fun reply(q: JsonObject, status: String) = JsonObject().apply {
        add("sessionId", q["sessionId"])
        add("requestId", q["requestId"])
        add("snapshotId", q["snapshotId"])
        addProperty("status", status)
        addProperty("retryAfterMs", 250)
    }

    @Test fun retryDiagnosticDoesNotRetainOrPrintRawValues() = runBlocking {
        val diagnostics = ProbeDiagnostics()
        var posts = 0
        val flow = GuideFlow { _, q -> reply(q, if (++posts == 1) "WAIT" else "DONE") }
        flow.run("next", flow.next("fake-private-value"), diagnostics = diagnostics) {}
        assertEquals(2, posts)
        assertEquals(1, diagnostics.retries)
        assertTrue(diagnostics.consistent)
        assertFalse(diagnostics.summary().contains("fake-private-value"))
    }

    @Test fun interruptWaitThenCloseOnceWithoutNewPollOrLateDisplay() = runBlocking {
        val diagnostics = ProbeDiagnostics()
        val gate = GuideCloseGate()
        val routes = mutableListOf<String>()
        val flow = GuideFlow { route, q ->
            routes += route
            if (route == "end") assertEquals("USER_STOP", q.str("endType"))
            reply(q, if (route == "end") "DONE" else "WAIT")
        }
        val waiting = CompletableDeferred<Reply>()
        var shown = 0
        val task = launch {
            flow.run("next", flow.next("fake"), diagnostics = diagnostics) { waiting.complete(it) }
            shown++
        }
        val session = waiting.await()
        task.cancel()
        task.cancelAndJoin()
        assertFalse(gate.claim(GuideCloseGate.Event.INTERRUPTED, session.session))
        assertEquals(0, diagnostics.ends)
        repeat(2) {
            if (gate.claim(GuideCloseGate.Event.CLOSE, session.session))
                flow.run("end", flow.end(session), diagnostics = diagnostics) {}
        }
        assertEquals(listOf("next", "end"), routes)
        assertEquals(1, diagnostics.ends)
        assertEquals(0, diagnostics.retries)
        assertEquals(0, shown)
    }

    @Test fun cancellationDuringFinalAuditPreventsFirstPost() = runBlocking {
        val frame = RailFrame(1, mapOf(
            RailControl.FROM to listOf(0,0,40,20), RailControl.TO to listOf(50,0,90,20),
            RailControl.SEARCH to listOf(0,30,90,50)))
        var posts = 0
        val flow = GuideFlow { _, _ -> posts++; error("unexpected network") }
        var audited = false
        val task = launch {
            val audit = RailAudit(frame, "7", 7) { audited = true; cancel(); true }
            flow.run("next", flow.next("fake", frame.payload("7", 7)), audit) {}
        }
        task.join()
        assertTrue(audited && task.isCancelled)
        assertEquals(0, posts)
    }

    @Test fun changedWindowStopsRetryWithoutCountingAsExplicitCancellation() = runBlocking {
        val frame = RailFrame(1, mapOf(
            RailControl.FROM to listOf(0,0,40,20), RailControl.TO to listOf(50,0,90,20),
            RailControl.SEARCH to listOf(0,30,90,50)))
        val diagnostics = ProbeDiagnostics()
        var current = true
        var posts = 0
        val flow = GuideFlow { _, q -> posts++; reply(q, "WAIT") }
        val audit = RailAudit(frame, "7", 7) { current }
        val result = runCatching {
            flow.run("next", flow.next("fake", frame.payload("7", 7)), audit, diagnostics) {
                current = false
            }
        }
        assertTrue(result.exceptionOrNull() is GuideFailure)
        assertEquals(1, posts)
        assertEquals(0, diagnostics.cancellations)
        assertEquals(0, diagnostics.ends)
    }

    @Test fun simulatedPairCannotChangeInstalledApps() {
        val flow = GuideFlow { _, _ -> error("unexpected network") }
        assertTrue(candidateSummary(true, null) { error("mock must not query packages") }.contains("모의"))
        assertEquals(0, flow.intent("", "example", installed = emptyList()).getAsJsonArray("installedApps").size())
        assertEquals(1, flow.intent("", "example", installed = listOf(RAIL)).getAsJsonArray("installedApps").size())
    }

    @Test fun installedPreviewUsesOnlySupportedNames() {
        assertEquals("코레일톡", installedSummary(listOf(RAIL)))
        assertEquals("배달의민족", installedSummary(listOf(BAEMIN)))
        assertEquals("코레일톡, 배달의민족", installedSummary(GUIDE_APPS))
        assertFalse(installedSummary(listOf("private.app")).contains("private.app"))
        assertTrue(candidateSummary(false, null) { emptyList() }.contains("요청 전"))
    }

    @Test fun followUpAndWaitKeepActualListDistinctFromMockAndUnknown() = runBlocking {
        val diagnostics = ProbeDiagnostics()
        for (apps in listOf(null, emptyList(), listOf(BAEMIN), GUIDE_APPS)) {
            val sent = mutableListOf<JsonObject>()
            val flow = GuideFlow { _, q ->
                sent.add(q)
                reply(q, if (sent.size == 1) "WAIT" else "ASK").apply {
                    add("utteranceId", q["utteranceId"])
                }
            }
            flow.run("intent", flow.intent("s", "YES", button = true, installed = apps),
                diagnostics = diagnostics) {}
            assertEquals(2, sent.size)
            for (q in sent) assertEquals(apps, q.getAsJsonArray("installedApps")?.map { it.asString })
            assertFalse(sent.last().has("input"))
            val actual = candidateSummary(false, diagnostics.lastApps) { error("unexpected lookup") }
            assertTrue(actual.contains("마지막 발화 요청"))
            assertTrue(actual.contains(when {
                apps == null -> "조회 실패 · 설치 목록 생략"
                apps.isEmpty() -> "설치된 지원 앱 없음 · 빈 목록"
                else -> "배달의민족"
            }))
            assertFalse(actual.contains("모의"))
        }
    }
}
