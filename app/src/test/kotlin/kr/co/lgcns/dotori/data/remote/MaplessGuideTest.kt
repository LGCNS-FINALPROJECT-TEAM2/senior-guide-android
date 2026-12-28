package kr.co.lgcns.dotori.data.remote

import kr.co.lgcns.dotori.data.route.AppSupport
import kr.co.lgcns.dotori.guide.response.GuideAction
import kr.co.lgcns.dotori.guide.response.GuideHttpError
import kr.co.lgcns.dotori.guide.wait.Cancelable
import kr.co.lgcns.dotori.guide.wait.RetryTimer
import kr.co.lgcns.dotori.perception.bounds.PixelBox
import kr.co.lgcns.dotori.perception.bounds.Position
import kr.co.lgcns.dotori.perception.parser.BaeminNode
import kr.co.lgcns.dotori.perception.parser.collectBaeminScreen
import kr.co.lgcns.dotori.perception.privacy.BaeminLabel
import kr.co.lgcns.dotori.perception.privacy.PrivacyGuard
import kr.co.lgcns.dotori.perception.privacy.maskBaeminLabel
import kotlinx.serialization.json.*
import okhttp3.Request
import okio.Buffer
import org.junit.Assert.*
import org.junit.Test
import java.io.IOException
import java.time.Instant

/** 커넥톰 없는 앱: 지원 상태 응답과 다음 안내 응답을 재생한다. 화면과 메뉴는 가상 값이다. */
class MaplessGuideTest {
    private class Sent(
        val request: Request, val callback: (Result<String>) -> Unit, val observed: (String?) -> Unit = {},
    ) {
        var cancelled = false
        val path get() = request.url.encodedPath
        val body: JsonObject by lazy {
            Json.parseToJsonElement(Buffer().also { request.body!!.writeTo(it) }.readUtf8()).jsonObject
        }
        fun reply(status: String, traceId: String? = null, extra: JsonObjectBuilder.() -> Unit = {}) {
            observed(traceId)
            callback(Result.success(buildJsonObject {
                put("sessionId", "s")
                put("status", status)
                for (k in listOf("requestId", "utteranceId", "snapshotId")) body[k]?.let { put(k, it) }
                extra()
            }.toString()))
        }
        fun support(value: String, reason: String? = null) = callback(Result.success(buildJsonObject {
            put("package", request.url.pathSegments.last())
            put("category", JsonNull)
            put("support", value)
            put("reason", reason)
        }.toString()))
        fun guide(idx: Int = 2, text: String = "담기", source: String = "AI", confidence: Double = 0.95,
                  traceId: String? = null) = reply("GUIDE", traceId) {
            put("source", source)
            put("confidence", confidence)
            put("say", "담기를 눌러 주세요")
            putJsonObject("target") { put("idx", idx); put("text", text) }
        }
    }

    private val sent = mutableListOf<Sent>()
    private val results = mutableListOf<GuideAction>()
    private val errors = mutableListOf<GuideHttpError?>()
    private val decisions = mutableListOf<AppSupport>()
    private val answers = mutableListOf<MaplessAnswer>()
    private val clickLogs = mutableListOf<String>()
    private val clicks = BaeminTestClicks(clickLogs::add)
    private val clickedAt = Instant.parse("2026-12-29T06:12:03.456Z")
    private var tick: (() -> Unit)? = null
    private val session = GuideSession(
        GuideTransport.Connection.create("https://example.test", "a.b.c")!!,
        object : GuideSender {
            override fun send(request: Request, receive: (Result<String>) -> Unit) = sendObserved(request, {}, receive)
            override fun sendObserved(request: Request, onResponse: (String?) -> Unit,
                                      receive: (Result<String>) -> Unit): Cancelable {
                val item = Sent(request, receive, onResponse).also { sent += it }
                return Cancelable { item.cancelled = true }
            }
        },
        RetryTimer { _, task -> tick = task; Cancelable { tick = null } },
        { action, _ -> results += action }, { errors += it }, {}, {}, testClicks = clicks,
    )
    private val env = RailEnvironment("16.33.1", 26001179, 1.3f, 1080, 2400)

    private fun button(idx: Int, text: String?, top: Int, enabled: Boolean = true) = MaplessElement(
        idx, MaplessElement.Role.BUTTON, PixelBox(0, top, 1080, top + 100), text, clickable = true, enabled = enabled)
    private val title = MaplessElement(0, MaplessElement.Role.TEXT, PixelBox(0, 0, 1080, 90), "가상 메뉴")
    private fun screen(
        vararg items: MaplessElement, pkg: String = FOOD, window: Int = 1, snapshot: String = "snap-1",
    ) = MaplessScreen(pkg, snapshot, window, items.toList())
    private fun text(idx: Int, value: String, parent: Int, top: Int) = MaplessElement(
        idx, MaplessElement.Role.TEXT, PixelBox(10, top, 500, top + 50), value, parentIdx = parent)
    private val menu = screen(title, button(1, "옵션", 200), button(2, "담기", 400))

    private fun open(pkg: String = FOOD) {
        assertTrue(session.guideIntent("가상 주문", GuideInput.TEXT, supportedPackages))
        sent.last().reply("OPEN_APP") {
            putJsonObject("app") { put("package", pkg) }
            putJsonObject("goal") { put("package", pkg); put("task", "order_food") }
        }
    }
    private fun check() = session.checkSupport { decisions += it }
    private fun ask(on: MaplessScreen = menu) = session.guideNextWithoutMap(on, env) { answers += it }
    private fun learning() { open(); assertTrue(check()); sent.last().support("LEARNING") }
    private fun nextCount() = sent.count { it.path == "/v1/guide/next" }

    @Test fun learningAppAsksServerWithItsOwnPackageAndMaskedScreen() {
        open()
        assertFalse("지원 상태를 묻기 전", ask())
        assertTrue(check())
        assertEquals("GET", sent.last().request.method)
        assertEquals("/v1/apps/$FOOD", sent.last().path)
        assertFalse("답이 오기 전", ask())
        sent.last().support("LEARNING")
        assertEquals(listOf<AppSupport>(AppSupport.Learning), decisions)
        assertTrue(ask())
        val body = sent.last().body
        assertEquals(JsonPrimitive(FOOD), body.getValue("app").jsonObject["package"])
        assertEquals(JsonPrimitive("NONE"), body["stuck"])
        assertFalse("목표는 서버가 갖고 있다", "goal" in body)
        val items = body.getValue("screen").jsonObject.getValue("elements").jsonArray
        assertEquals(listOf(0, 1, 2), items.map { it.jsonObject.getValue("idx").jsonPrimitive.int })
        assertTrue("확정 전인 칸은 보내지 않는다", items.none { "isPopup" in it.jsonObject })
        sent.last().guide()
        assertTrue(answers.single().action is GuideAction.Highlight)
        assertSame(menu, answers.single().screen)
        assertTrue("커넥톰 안내 콜백으로 새지 않는다", results.none { it is GuideAction.Highlight })
    }

    @Test fun onlyLearningStartsAndOthersSendNothing() {
        for ((value, expected) in listOf(
            "SUPPORTED" to AppSupport.Supported,
            "EXCLUDED" to AppSupport.Refused("이유"),
            "BLOCKED" to AppSupport.Refused("이유"),
            "NOT_YET" to AppSupport.Hold,
        )) {
            MaplessGuideTest().run {
                open()
                assertTrue(check())
                sent.last().support(value, "이유")
                assertEquals(value, expected, decisions.single())
                assertFalse(value, ask())
                assertEquals(value, 0, nextCount())
                assertTrue(value, answers.isEmpty())
            }
        }
    }

    @Test fun decisionIsReusedButHoldCanBeAskedAgain() {
        open()
        assertTrue(check())
        assertFalse("묻는 중에는 겹쳐 묻지 않는다", check())
        sent.last().callback(Result.failure(IOException()))
        assertEquals(AppSupport.Hold, decisions.last())
        assertTrue(check())
        sent.last().support("LEARNING")
        val count = sent.size
        assertTrue(check())
        assertEquals(AppSupport.Learning, decisions.last())
        assertEquals("같은 안내에서는 다시 묻지 않는다", count, sent.size)
    }

    @Test fun railGoalNeverUsesMaplessRoute() {
        open(PrivacyGuard.RAIL)
        assertFalse(check())
        assertFalse(ask(screen(button(1, "열차 조회", 200), pkg = PrivacyGuard.RAIL)))
        assertEquals(1, sent.size)
    }

    @Test fun screenThatCannotBeAnalyzedMakesNoProgress() {
        learning()
        val bad = mapOf(
            "빈 화면" to screen(),
            "글자만" to screen(title),
            "이름 없는 버튼" to screen(title, button(1, null, 200)),
            "꺼진 버튼" to screen(button(1, "담기", 200, enabled = false)),
            "번호 중복" to screen(button(1, "담기", 200), button(1, "옵션", 400)),
            "화면 밖" to screen(button(1, "담기", 2350)),
            "보호할 글자" to screen(button(1, "담기", 200), button(2, "카드번호", 400)),
            "입력 칸 값" to screen(button(1, "담기", 200),
                MaplessElement(2, MaplessElement.Role.INPUT, PixelBox(0, 400, 1080, 500), "값")),
            "번호표 없음" to screen(button(1, "담기", 200), snapshot = " "),
            "없는 부모" to screen(button(1, "담기", 200),
                MaplessElement(2, MaplessElement.Role.TEXT, PixelBox(0, 210, 90, 250), "담기", parentIdx = 9)),
            "다른 앱" to screen(button(1, "담기", 200), pkg = "other.app"),
        )
        for ((name, value) in bad) assertFalse(name, ask(value))
        assertEquals(0, nextCount())
        assertTrue(answers.isEmpty())
    }

    @Test fun progressIsHiddenAndLearningIsAnnouncedOnce() {
        learning()
        ask()
        sent.last().guide()
        ask()
        sent.last().guide()
        assertEquals(listOf(true, false), answers.map { it.firstLearning })
        assertTrue(answers.all { it.progress == null })
    }

    @Test fun learnSourceAloneDoesNotGuide() {
        learning()
        ask()
        sent.last().guide(source = "LEARN", confidence = 0.5)
        assertTrue("점수가 낮으면 짚지 않는다", answers.single().action is GuideAction.PickByUser)
        MaplessGuideTest().run {
            open()
            check()
            sent.last().support("NOT_YET")
            assertFalse(ask())
            // 지원 상태를 모르는 채 도착한 LEARN 응답은 받을 요청이 없다.
            assertEquals(0, nextCount())
            assertTrue(answers.isEmpty())
        }
    }

    @Test fun onlyNewScreenIsJudgedAfterChange() {
        learning()
        ask()
        val old = sent.last()
        session.screenChanged()
        assertTrue(old.cancelled)
        val cart = screen(button(5, "주문하기", 600), window = 2, snapshot = "snap-2")
        assertTrue(ask(cart))
        assertNotEquals(old.body["snapshotId"], sent.last().body["snapshotId"])
        old.guide()
        assertTrue("옛 화면의 답", answers.isEmpty())
        sent.last().guide(5, "주문하기")
        assertSame(cart, answers.single().screen)
    }

    @Test fun cancelledSupportAnswerCannotStartGuide() {
        open()
        check()
        val late = sent.last()
        session.interrupt()
        assertTrue(late.cancelled)
        late.support("LEARNING")
        assertTrue(session.resume())
        assertTrue(decisions.isEmpty())
        assertFalse(ask())
        assertEquals(0, nextCount())
    }

    @Test fun cancelledNextAnswerCannotResumeGuide() {
        for (stop in listOf<GuideSession.() -> Unit>({ interrupt() }, { guideEnd() }, { protectScreen(1) })) {
            MaplessGuideTest().run {
                learning()
                ask()
                val late = sent.last()
                session.stop()
                assertTrue(late.cancelled)
                late.guide()
                assertTrue(answers.isEmpty())
            }
        }
    }

    @Test fun waitAsksAgainForSameScreenAndStopsAfterChange() {
        learning()
        ask()
        val first = sent.last()
        first.reply("WAIT") { put("reason", "AI_PENDING"); put("retryAfterMs", 300) }
        tick!!()
        assertEquals(JsonPrimitive("WAITING"), sent.last().body["stuck"])
        assertEquals(first.body["snapshotId"], sent.last().body["snapshotId"])
        val poll = sent.last()
        session.screenChanged()
        poll.guide()
        assertTrue(answers.isEmpty())
    }

    @Test fun clickUsesTheObservedButtonAndFirstTraceAcrossWait() {
        learning()
        val option = button(1, "옵션", 200)
        val label = text(7, "가상 옵션", 1, 220)
        assertTrue(ask(screen(title, option, label, button(2, "담기", 400))))
        sent.last().reply("WAIT", "0123456789abcdef") { put("reason", "AI_PENDING"); put("retryAfterMs", 300) }
        tick!!()
        sent.last().guide(idx = 2, traceId = "1111222233334444")
        clicks.activeWindowChanged(1)

        // The user tapped the other button via its child label.
        clicks.clicked(1, clickedAt, label.bounds, option.bounds)
        assertEquals(buildJsonObject {
            put("time", "2026-12-29T15:12:03.456+09:00")
            put("trace_id", "0123456789abcdef")
            put("app", FOOD)
            put("tapped_idx", 1)
        }, Json.parseToJsonElement(clickLogs.single()))
    }

    @Test fun ambiguousClickAndMissingFirstHeaderStayUnknownAndNull() {
        learning()
        val option = button(1, "옵션", 200)
        assertTrue(ask(screen(option, button(3, "다른 옵션", 200), button(2, "담기", 400))))
        sent.last().reply("WAIT") { put("reason", "AI_PENDING"); put("retryAfterMs", 300) }
        tick!!()
        sent.last().guide(traceId = "1111222233334444")

        clicks.clicked(1, Instant.parse("2026-12-29T15:12:03Z"), option.bounds, option.bounds)
        val logged = Json.parseToJsonElement(clickLogs.single()).jsonObject
        assertEquals(buildJsonObject {
            put("time", "2026-12-30T00:12:03.000+09:00")
            put("trace_id", JsonNull)
            put("app", FOOD)
            put("tapped_idx", "UNKNOWN")
        }, logged)
    }

    @Test fun clickAfterContentChangeDoesNotReuseAButtonNumber() {
        learning()
        assertTrue(ask())
        sent.last().guide()
        clicks.contentChanged(1)
        clicks.clicked(1, clickedAt, menu.elements[1].bounds, null)
        assertEquals(JsonPrimitive("UNKNOWN"), Json.parseToJsonElement(clickLogs.single()).jsonObject["tapped_idx"])
    }

    @Test fun cancelledScreenAndUnrelatedWindowsCannotProduceClickRecords() {
        learning()
        assertTrue(ask())
        val pending = sent.last()
        clicks.clicked(9, clickedAt, menu.elements[1].bounds, null)
        session.interrupt()
        pending.guide(traceId = "0123456789abcdef")
        clicks.clicked(1, clickedAt, menu.elements[1].bounds, null)
        assertTrue(clickLogs.isEmpty())
    }

    @Test fun invalidHeaderIsNotLoggedAndNewWindowClearsTheOldScreen() {
        learning()
        assertTrue(ask())
        sent.last().guide(traceId = "unexpected-header-value")
        clicks.clicked(1, clickedAt, menu.elements[1].bounds, null)
        assertEquals(JsonNull, Json.parseToJsonElement(clickLogs.single()).jsonObject["trace_id"])

        assertTrue(ask(screen(button(2, "담기", 400), snapshot = "snap-2")))
        sent.last().guide()
        clicks.activeWindowChanged(9)
        clicks.clicked(1, clickedAt, menu.elements[1].bounds, null)
        assertEquals(1, clickLogs.size)
    }

    @Test fun targetOutsideThisScreenIsRejected() {
        for ((idx, text) in listOf(9 to "담기", 0 to "가상 메뉴", 2 to "주문하기")) {
            MaplessGuideTest().run {
                learning()
                ask()
                sent.last().guide(idx, text)
                assertTrue(answers.isEmpty())
                assertEquals(1, errors.size)
            }
        }
    }

    /** 3.3.2.3이 붙인 번호와 snapshotId가 요청을 거쳐 그대로 돌아오는지 본다. 글자는 가상 값이다. */
    @Test fun baeminScreenNumbersSurviveTheRoundTrip() {
        val row = PixelBox(0, 300, 1080, 500)
        val read = requireNotNull(collectBaeminScreen("baemin-7", PixelBox(0, 0, 1080, 2400), listOf(
            BaeminNode(null, PixelBox(0, 0, 1080, 2400)),
            BaeminNode(0, row, clickable = true),
            BaeminNode(1, PixelBox(40, 320, 600, 380), hasLabel = true,
                label = BaeminLabel(maskBaeminLabel("가상 메뉴"), null)),
            BaeminNode(1, PixelBox(40, 400, 600, 460), hasLabel = true,
                label = BaeminLabel(maskBaeminLabel("문의 010-0000-0000"), null)),
        )))
        // 서버는 고른 글자의 부모 버튼 번호와 그 글자를 함께 준다(C1 parentIdx). 글자 번호가 와도 같은 버튼이다.
        for (idx in listOf(1, 2)) MaplessGuideTest().run {
            learning()
            assertTrue("버튼 이름이 자식 글자에만 있어도 보낸다", ask(read.toMapless(FOOD, 1)))
            val body = sent.last().body
            assertEquals(JsonPrimitive("baemin-7"), body["snapshotId"])
            val items = body.getValue("screen").jsonObject.getValue("elements").jsonArray.map { it.jsonObject }
            assertEquals(listOf(1, 2, 3), items.map { it.getValue("idx").jsonPrimitive.int })
            assertFalse("글자가 없는 버튼은 비워 보낸다", "text" in items[0])
            assertEquals(JsonPrimitive("가상 메뉴"), items[1]["text"])
            assertEquals(JsonPrimitive(1), items[1]["parentIdx"])
            assertEquals(JsonPrimitive("문의 [가림]"), items[2]["text"])
            assertFalse("0000" in body.toString())
            sent.last().guide(idx, "가상 메뉴")
            val answer = answers.single()
            val target = (answer.action as GuideAction.Highlight).target
            assertEquals(Position.Highlight(row), read.guidePosition(target, answer.screen.snapshotId))
        }
    }

    @Test fun labelFromAnotherRowIsRejected() {
        val rows = screen(button(1, null, 200), text(2, "커피", 1, 210), button(3, null, 400), text(4, "빵", 3, 410))
        learning()
        ask(rows)
        sent.last().guide(1, "빵")
        assertTrue(answers.isEmpty())
        assertEquals(1, errors.size)
    }

    @Test fun sensitiveScreenStopsAndProtects() {
        learning()
        ask()
        sent.last().reply("STOP") { put("reason", "SENSITIVE_SCREEN") }
        assertTrue(session.isProtected)
        assertTrue(answers.isEmpty())
        assertFalse(ask())
    }

    private companion object { const val FOOD = "com.sampleapp" }
}
