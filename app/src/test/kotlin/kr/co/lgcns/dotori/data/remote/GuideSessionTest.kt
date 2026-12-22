package kr.co.lgcns.dotori.data.remote

import kotlinx.serialization.json.*
import kr.co.lgcns.dotori.BuildConfig
import kr.co.lgcns.dotori.guide.response.*
import kr.co.lgcns.dotori.guide.wait.*
import kr.co.lgcns.dotori.perception.privacy.*
import okhttp3.Request
import okio.Buffer
import org.junit.Assert.*
import org.junit.Test

class GuideSessionTest {
    private class Sent(val request: Request, val callback: (Result<String>) -> Unit) {
        var cancelled = false
        val body = Json.parseToJsonElement(Buffer().also { request.body!!.writeTo(it) }.readUtf8()).jsonObject
        fun reply(status: String, extra: JsonObjectBuilder.() -> Unit = {}) {
            callback(Result.success(buildJsonObject {
                put("sessionId", "s")
                put("status", status)
                for (k in listOf("requestId", "utteranceId", "snapshotId")) body[k]?.let { put(k, it) }
                extra()
            }.toString()))
        }
    }

    private val sent = mutableListOf<Sent>()
    private val results = mutableListOf<Pair<GuideAction, RailFrame?>>()
    private val errors = mutableListOf<Int?>()
    private val ended = mutableListOf<Boolean>()
    private var tick: (() -> Unit)? = null
    private val session = GuideSession(
        GuideTransport.Connection.create("https://example.test", "a.b.c")!!,
        GuideSender { request, callback ->
            val item = Sent(request, callback)
            sent.add(item)
            Cancelable { item.cancelled = true }
        },
        RetryTimer { _, task -> tick = task; Cancelable { tick = null } },
        { a, f -> results.add(a to f) }, { errors.add(it) }, { ended.add(it) }
    )
    private val env = RailEnvironment("6.0", 600, 1.3f, 1080, 2400)
    private val frame = RailFrame(1, mapOf(
        RailControl.FROM to listOf(10, 20, 100, 70),
        RailControl.TO to listOf(200, 20, 300, 70),
        RailControl.SEARCH to listOf(10, 300, 300, 380),
    ), mapOf(RailControl.TO to listOf(220, 25, 280, 65)))

    private fun open(type: GuideInput = GuideInput.TEXT) {
        assertTrue(session.guideIntent("기차표 예매", type, setOf(PrivacyGuard.RAIL, "other.package")))
        sent.last().reply("OPEN_APP") { putJsonObject("app") { put("package", PrivacyGuard.RAIL) } }
        assertTrue(results.last().first is GuideAction.OpenApp)
    }

    private fun Sent.guide() = reply("GUIDE") {
        putJsonObject("target") { put("idx", 4); put("text", "도착") }
    }

    private fun Sent.waiting() = reply("WAIT") {
        put("reason", "AI_PENDING")
        put("retryAfterMs", 300)
    }

    @Test fun realFieldsAndParentOnlyWithDotoriVersionOnEveryRoute() {
        open()
        assertTrue(session.guideNext(frame, env))
        val body = sent.last().body
        assertEquals(JsonPrimitive("s"), body["sessionId"])
        assertFalse(body.containsKey("goal"))
        assertEquals(Json.parseToJsonElement("""{"fontScale":1.3,"screenW":1080,"screenH":2400}"""), body["device"])
        assertTrue(PayloadValidator.matches(frame, body["app"], body["screen"], "6.0", 600))
        sent.last().guide()
        assertSame(frame, results.last().second)
        assertEquals(C1Target(4, "도착"), (results.last().first as GuideAction.Highlight).target)
        session.guideEnd()
        session.guideEnd()
        sent.last().reply("DONE")
        assertEquals(listOf(true), ended)
        assertEquals(listOf("intent","next","end"), sent.map { it.request.url.pathSegments.last() })
        sent.forEach { assertEquals(BuildConfig.VERSION_CODE.toString(), it.request.header("X-App-Version")) }
    }

    @Test fun voiceAndTextShareTheSameInputAndPackageFilter() {
        open(GuideInput.VOICE)
        open()
        val inputs = sent.map { it.body.getValue("input").jsonObject }
        assertEquals(inputs.first()["text"], inputs.last()["text"])
        assertEquals(listOf("VOICE","TEXT"), inputs.map { it.getValue("type").jsonPrimitive.content })
        sent.forEach { assertEquals(JsonArray(listOf(JsonPrimitive(PrivacyGuard.RAIL))), it.body["installedApps"]) }
        assertEquals(JsonPrimitive("s"), sent.last().body["sessionId"])
    }

    @Test fun waitPreservesAppsButDoesNotResendInput() {
        session.guideIntent("주문 취소", GuideInput.TEXT, supportedPackages)
        val first = sent.single().body
        sent.single().waiting()
        tick!!()
        val poll = sent.last().body
        assertEquals(first["installedApps"], poll["installedApps"])
        assertEquals(2, poll.getValue("installedApps").jsonArray.size)
        assertFalse(poll.containsKey("input"))
        assertEquals(first["utteranceId"], poll["utteranceId"])
        assertNotEquals(first["requestId"], poll["requestId"])
        assertEquals(JsonPrimitive("WAITING"), poll["stuck"])
        sent.last().reply("ASK") { putJsonObject("ask") { put("type", "APP"); put("text", "어느 앱인가요?") } }
        assertTrue(session.guideIntent("배달의민족", GuideInput.BUTTON, setOf("com.sampleapp")))
        assertEquals(JsonPrimitive("s"), sent.last().body["sessionId"])
        assertEquals(JsonPrimitive("배달의민족"), sent.last().body.getValue("input").jsonObject["value"])
    }

    @Test fun screenChangeCancelsOldCallAndOnlyNewFrameCanReachRenderer() {
        open()
        session.guideNext(frame, env)
        val old = sent.last()
        session.screenChanged()
        assertTrue(old.cancelled)
        val fresh = frame.copy(buttons = frame.buttons + (RailControl.DATE to listOf(10, 110, 300, 160)))
        session.guideNext(fresh, env)
        assertNotEquals(old.body["snapshotId"], sent.last().body["snapshotId"])
        old.guide()
        assertEquals(1, results.size)
        sent.last().guide()
        assertSame(fresh, results.last().second)
    }

    @Test fun endDuringWaitCancelsTimerAndSuppressesLateCallback() {
        open()
        session.guideNext(frame, env)
        sent.last().waiting()
        val late = tick!!
        session.guideEnd()
        assertNull(tick)
        late()
        assertEquals(3, sent.size)
        assertFalse(session.guideNext(frame, env))
    }

    @Test fun mismatchedReplyNeverReachesRenderer() {
        open()
        for (key in listOf("sessionId", "snapshotId", "requestId")) {
            session.guideNext(frame, env)
            sent.last().reply("GUIDE") {
                put(key, "other")
                putJsonObject("target") { put("idx", 4) }
            }
        }
        assertEquals(3, errors.size)
        assertEquals(1, results.size)
    }

    @Test fun nextWaitReusesSnapshotUntilNavigation() {
        open()
        session.guideNext(frame, env)
        val first = sent.last().body
        sent.last().waiting()
        tick!!()
        val poll = sent.last().body
        for (k in listOf("app", "device", "screen", "snapshotId", "sessionId")) assertEquals(first[k], poll[k])
        assertNotEquals(first["requestId"], poll["requestId"])
        sent.last().waiting()
        val late = tick!!
        session.screenChanged()
        late()
        assertEquals(3, sent.size)
        assertEquals(1, results.size)
    }

    @Test fun childNotSentAndMismatchedLabelAreRejected() {
        open()
        for (idx in listOf(104, 3)) {
            session.guideNext(frame, env)
            sent.last().reply("GUIDE") {
                putJsonObject("target") { put("idx", idx); put("text", "도착") }
            }
        }
        assertEquals(2, errors.size)
        assertEquals(1, results.size)
    }

    @Test fun expiredAuthenticationAndInvalidFramesDoNotHighlight() {
        assertFalse(session.guideNext(frame, env))
        open()
        assertFalse(session.guideNext(frame, env.copy(screenW = 100)))
        assertFalse(session.guideNext(frame, env.copy(fontScale = Float.NaN)))
        assertTrue(session.guideNext(frame, env))
        sent.last().callback(Result.failure(HttpFailure(401)))
        assertEquals(listOf(401), errors)
        assertEquals(1, results.size)
    }
}
