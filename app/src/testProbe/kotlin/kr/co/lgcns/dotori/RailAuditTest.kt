package kr.co.lgcns.dotori

import com.google.gson.JsonArray
import com.google.gson.JsonObject
import com.google.gson.JsonPrimitive
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test

class RailAuditTest {
    private val frame = RailFrame(1, mapOf(
        RailControl.FROM to listOf(101, 496, 472, 631),
        RailControl.TO to listOf(602, 496, 979, 631),
        RailControl.SEARCH to listOf(56, 1004, 1024, 1139),
    ))
    private fun payload() = frame.payload("7.1.5", 70100500)
    private fun audit(current: () -> Boolean = { true }) = RailAudit(frame, "7.1.5", 70100500, current)
    private fun JsonObject.rows() = getAsJsonObject("screen").getAsJsonArray("elements")

    @Test fun countOnlyClickableButtonsWithoutEchoingData() {
        assertEquals(RailCounts(6, 3, 0), screenCounts(sample))
        val body = payload()
        body.rows()[0].asJsonObject.addProperty("clickable", false)
        body.addProperty("sessionId", "fake-session")
        body.addProperty("token", "fake-secret")
        assertEquals("전체 요소 3개 · 버튼 2개 · 차단 0건", screenCounts(body).summary())
    }

    private fun blocked(change: (JsonObject) -> Unit) {
        var sent = 0
        val flow = GuideFlow { _, _ -> sent++; error("unexpected post") }
        val request = flow.next("fake-session", payload()).also(change)
        val failure = assertThrows(GuideFailure::class.java) {
            runBlocking { flow.run("next", request, audit()) {} }
        }
        assertEquals(0, sent)
        assertTrue(failure.detail.endsWith("차단 1건"))
        assertFalse(failure.detail.contains("fake"))
    }

    @Test fun rejectRawValuesExtraFieldsAndMalformedRowsBeforePost() {
        for (field in listOf("text", "desc", "rid", "password", "input", "role", "src", "idx")) {
            blocked { it.rows()[0].asJsonObject.addProperty(field, "fake-input") }
        }
        blocked { it.rows()[0].asJsonObject.addProperty("text", "도착") }
        blocked { it.rows()[0].asJsonObject.addProperty("idx", 3.5) }
        blocked { it.rows()[0].asJsonObject.addProperty("clickable", "true") }
        blocked { it.rows()[0].asJsonObject.getAsJsonArray("bounds").set(0, JsonPrimitive(102)) }
        blocked { it.rows().remove(0) }
        blocked { it.rows().add(it.rows()[0].deepCopy()) }
        blocked { it.rows().set(0, JsonArray()) }
        blocked { it.getAsJsonObject("screen").addProperty("image", "fake-image") }
        blocked { it.getAsJsonObject("app").addProperty("token", "fake-token") }
        blocked { it.addProperty("goal", "fake-input") }
        blocked { it.addProperty("input", "fake-input") }
        blocked { it.addProperty("stuck", "fake-state") }
        blocked { it.add("sessionId", JsonObject().apply { addProperty("input", "fake-input") }) }
    }

    @Test fun liveFrameCannotUseSyntheticPath() {
        val flow = GuideFlow { _, _ -> error("unexpected post") }
        val live = flow.next("fake-session", payload()).apply { addProperty("requestId", "fake-id") }
        assertThrows(GuideFailure::class.java) { verifyNext(live, null) }
        val changed = flow.next("fake-session").apply { addProperty("requestId", "fake-id") }
        verifyNext(changed, null)
        changed.rows()[0].asJsonObject.addProperty("text", "fake-input")
        assertThrows(GuideFailure::class.java) { verifyNext(changed, null) }
    }

    private fun waitReply(q: JsonObject) = JsonObject().apply {
        add("requestId", q["requestId"])
        add("snapshotId", q["snapshotId"])
        addProperty("status", "WAIT")
        addProperty("retryAfterMs", 250)
    }

    @Test fun unchangedWaitReusesSnapshotAndDoesNotReadTree() = runBlocking {
        val sent = mutableListOf<JsonObject>()
        val watch = RailWatch(frame) { error("unexpected tree read") }
        val flow = GuideFlow { _, q ->
            sent.add(q)
            waitReply(q).apply { if (sent.size == 2) addProperty("status", "DONE") }
        }
        val guard = audit { watch.current(full = false, changed = false) }
        flow.run("next", flow.next("fake-session", payload()), guard) {}
        assertEquals(2, sent.size)
        assertEquals(0, watch.reads)
        assertNotEquals(sent.first()["requestId"], sent.last()["requestId"])
        for (key in listOf("snapshotId", "sessionId", "screen")) {
            assertEquals(sent.first()[key], sent.last()[key])
        }
        assertEquals("WAITING", sent.last().str("stuck"))
    }

    @Test fun changedFrameBlocksSecondPost() {
        var sent = 0
        val watch = RailWatch(frame) { null }
        val guard = audit { watch.current(full = false, changed = sent > 0) }
        val flow = GuideFlow { _, q -> sent++; waitReply(q) }
        assertThrows(GuideFailure::class.java) {
            runBlocking { flow.run("next", flow.next("fake-session", payload()), guard) {} }
        }
        assertEquals(1, sent)
        assertEquals(1, watch.reads)
    }

    @Test fun repeatedWindowChecksDoNotRescanUntilContentChangesOrBeforeDrawing() {
        var actualReads = 0
        val watch = RailWatch(frame) { actualReads++; frame }
        repeat(4) { assertTrue(watch.current(full = false, changed = false)) }
        assertEquals(0, actualReads)
        assertTrue(watch.current(full = false, changed = true))
        assertEquals(1, actualReads)
        assertTrue(watch.current(full = true, changed = false))
        assertEquals(2, actualReads)
        assertEquals(actualReads, watch.reads)
    }
}
