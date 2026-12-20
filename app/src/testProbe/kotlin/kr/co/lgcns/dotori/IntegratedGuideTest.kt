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
        assertTrue(candidateSummary(true, false).contains("모의"))
        assertEquals(0, flow.intent("", "example", railInstalled = false).getAsJsonArray("installedApps").size())
        assertEquals(1, flow.intent("", "example", railInstalled = true).getAsJsonArray("installedApps").size())
    }
}
