package kr.co.lgcns.dotori

import com.google.gson.JsonObject
import java.io.IOException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import org.junit.Assert.*
import org.junit.Test

class GuideSessionReviewTest {
    @Test fun failedEndAllowsOneManualRetryAndSuccessBlocksFurtherTaps() = runBlocking {
        val close = ProbeClose()
        var last = Reply(session = "test-session", status = "INTERRUPTED")
        var calls = 0
        val flow = GuideFlow { route, body ->
            assertEquals("end", route)
            assertEquals("test-session", body.str("sessionId"))
            assertEquals("USER_STOP", body.str("endType"))
            assertTrue(close.ending)
            assertFalse(close.claim(last))
            if (++calls == 1) throw IOException("offline")
            JsonObject().apply {
                add("sessionId", body["sessionId"])
                addProperty("status", "DONE")
            }
        }
        suspend fun tap(): Reply? {
            if (!close.claim(last)) return null
            return close.request { flow.run("end", flow.end(last)) {} }
        }
        try {
            tap()
            fail("first request should fail")
        } catch (_: IOException) {
            assertEquals(1, calls)
            last = close.retryReply(last)
        }
        assertFalse(close.ending)
        assertEquals("DONE", tap()?.status)
        assertNull(tap())
        assertEquals(2, calls)
    }

    @Test fun unconfirmedEndRetainsReasonButDoesNotRestoreOldControls() = runBlocking {
        val close = ProbeClose()
        val flow = GuideFlow { _, _ ->
            JsonObject().apply {
                addProperty("sessionId", "wrong")
                addProperty("status", "DONE")
            }
        }
        val last = Reply("s", "ASK", "old", listOf("old"), reason = "OUT_OF_SCOPE")
        assertTrue(close.claim(last))
        try {
            close.request { flow.run("end", flow.end(last)) {} }
            fail("unrelated DONE")
        } catch (_: IllegalArgumentException) {
            assertFalse(close.ending)
        }
        val retry = close.retryReply(last)
        assertEquals("OUT_OF_SCOPE", flow.end(retry).str("endType"))
        assertFalse(retry.acceptsInput())
        assertTrue(retry.options.isEmpty())
        assertTrue(close.claim(retry))
        assertEquals("COMPLETED", flow.end(close.retryReply(Reply("s", "DONE"))).str("endType"))
    }

    @Test fun firstWaitKeepsSessionWithoutShowingOrPollingOnChangedScreen() = stale("WAIT")
    @Test fun firstGuideKeepsSessionWhenFinalScreenCheckFails() = stale("GUIDE")
    @Test fun firstGuideKeepsSessionWhenWindowChangesDuringAwait() = stale("GUIDE", windowChanged = true)

    @Test fun serverClosedClarificationCannotBeClosedAgain() {
        val close = ProbeClose()
        assertFalse(close.claim(Reply(session = "s", status = "STOP", reason = "CLARIFY_LIMIT")))
        assertFalse(close.ending)
    }

    private fun response(q: JsonObject, status: String) = JsonObject().apply {
        add("requestId", q["requestId"])
        add("snapshotId", q["snapshotId"])
        addProperty("sessionId", "server-session")
        addProperty("status", status)
        addProperty("retryAfterMs", 250)
        addProperty("say", "example")
        if (status == "GUIDE") add("target", JsonObject().apply { addProperty("idx", 3) })
    }

    @Test fun wrongSnapshotCannotSupplyASession() = runBlocking {
        val flow = GuideFlow { _, q ->
            response(q, "GUIDE").apply { addProperty("snapshotId", "different") }
        }
        try {
            requestRailGuide(flow, flow.startRailGoal(sample), null, ProbeDiagnostics(),
                { true }, { fail("unverified session") }, { fail("unexpected wait") }, {})
            fail("snapshot mismatch")
        } catch (_: IllegalArgumentException) {
            // GuideFlow rejected the reply before the session callback.
        }
    }

    @Test fun cancelledDirectStartIgnoresLateSession() = runBlocking {
        val started = CompletableDeferred<Unit>()
        val release = CompletableDeferred<Unit>()
        val flow = GuideFlow { _, q ->
            withContext(NonCancellable) {
                started.complete(Unit)
                release.await()
                response(q, "GUIDE")
            }
        }
        val job = launch {
            requestRailGuide(flow, flow.startRailGoal(sample), null, ProbeDiagnostics(),
                { true }, { fail("cancelled session") }, { fail("unexpected wait") }, {})
            fail("cancelled guide")
        }
        started.await()
        job.cancel()
        release.complete(Unit)
        job.cancelAndJoin()
    }

    @Test fun currentScreenStillPollsAndReturnsTheGuide() = runBlocking {
        var calls = 0
        var waits = 0
        var saved = Reply()
        val flow = GuideFlow { _, q ->
            response(q, if (++calls == 1) "WAIT" else "GUIDE")
        }
        val result = requestRailGuide(flow, flow.startRailGoal(sample), null, ProbeDiagnostics(),
            { true }, { saved = it }, { waits++ }, {})
        assertEquals(2, calls)
        assertEquals(1, waits)
        assertEquals("server-session", saved.session)
        assertEquals(result, saved)
        assertEquals(3, result.highlight)
    }

    private fun stale(status: String, windowChanged: Boolean = false) = runBlocking {
        val routes = mutableListOf<String>()
        val flow = GuideFlow { route, q ->
            routes += route
            if (route == "end") assertEquals("server-session", q.str("sessionId"))
            response(q, if (route == "end") "DONE" else status)
        }
        var saved = Reply()
        try {
            requestRailGuide(flow, flow.startRailGoal(sample), null, ProbeDiagnostics(),
                current = { full -> !full && !windowChanged && status != "WAIT" },
                onSession = { saved = it }, showWait = { fail("stale WAIT") }, hideWait = {})
            fail("stale guide must not reach drawing or speech")
        } catch (_: GuideFailure) {
            assertEquals(Reply(session = "server-session"), saved)
        }
        assertEquals("DONE", flow.run("end", flow.end(saved)) {}.status)
        assertEquals(listOf("next", "end"), routes)
    }
}
