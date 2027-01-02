package kr.co.lgcns.dotori

import kotlinx.serialization.json.*
import kr.co.lgcns.dotori.data.remote.*
import kr.co.lgcns.dotori.data.route.AppSupport
import kr.co.lgcns.dotori.guide.highlight.HighlightCommand
import kr.co.lgcns.dotori.guide.highlight.HighlightDisplay
import kr.co.lgcns.dotori.guide.baemin.BaeminGuideFlow
import kr.co.lgcns.dotori.guide.response.C1Target
import kr.co.lgcns.dotori.guide.response.GuideAction
import kr.co.lgcns.dotori.guide.wait.Cancelable
import kr.co.lgcns.dotori.guide.wait.RetryTimer
import kr.co.lgcns.dotori.interaction.overlay.Box
import kr.co.lgcns.dotori.perception.bounds.PixelBox
import kr.co.lgcns.dotori.perception.bounds.Position
import kr.co.lgcns.dotori.perception.parser.BaeminNode
import kr.co.lgcns.dotori.perception.parser.BaeminScreen
import kr.co.lgcns.dotori.perception.parser.collectBaeminScreen
import kr.co.lgcns.dotori.perception.privacy.BaeminLabel
import kr.co.lgcns.dotori.perception.privacy.BaeminPlaces
import kr.co.lgcns.dotori.perception.privacy.RawBaeminLabel
import okhttp3.Request
import okio.Buffer
import org.junit.Assert.*
import org.junit.Test
import java.io.IOException

/** 배민 화면 읽기부터 강조까지. 화면, 메뉴 이름, 서버 응답은 모두 가상 값이다. */
class BaeminGuideTest {
    private class Sent(val request: Request, val callback: (Result<String>) -> Unit) {
        var cancelled = false
        val body: JsonObject by lazy {
            Json.parseToJsonElement(Buffer().also { request.body!!.writeTo(it) }.readUtf8()).jsonObject
        }
        fun reply(status: String, extra: JsonObjectBuilder.() -> Unit = {}) = callback(Result.success(buildJsonObject {
            put("sessionId", "s")
            put("status", status)
            for (k in listOf("requestId", "utteranceId", "snapshotId")) body[k]?.let { put(k, it) }
            extra()
        }.toString()))
        fun tap(idx: Int, text: String, say: String = "$text 버튼을 눌러 주세요") = reply("GUIDE") {
            put("source", "AI")
            put("confidence", 0.95)
            put("say", say)
            putJsonObject("target") { put("idx", idx); put("text", text) }
        }
        fun pick() = reply("PICK_BY_USER") { put("reason", "AI_UNSURE"); put("say", "직접 골라 주세요") }
    }

    // 가상 시계
    private var now = 0L
    private class Timed(val at: Long, val run: () -> Unit)
    private val timers = mutableListOf<Timed>()
    private val timer = RetryTimer { delay, run ->
        val item = Timed(now + delay, run)
        timers += item
        Cancelable { timers -= item }
    }
    private fun advance(ms: Long) {
        val end = now + ms
        while (true) {
            val next = timers.filter { it.at <= end }.minByOrNull { it.at } ?: break
            timers -= next
            now = next.at
            next.run()
        }
        now = end
    }

    // 가상 배민 화면
    private var nodes: List<BaeminNode>? = null
    private var covers = emptyList<PixelBox>()
    private var window = 7
    private var cartTitle = false // [page]로 만든 화면에 버튼 밖의 「장바구니」 제목이 있는지
    private var last: Pair<Int, BaeminScreen>? = null
    private val replayPlaces = BaeminPlaces()
    private var replayRaw: List<RawBaeminLabel?>? = null
    private fun capture(id: String) = nodes?.let {
        collectBaeminScreen(id, PixelBox(0, 0, 1080, 2400), it, covers)
    }?.let { screen ->
        val raw = replayRaw
        if (raw == null) screen.withLabels(screen.labels, cartTitle = cartTitle) else replayPlaces.forRequest(screen, requireNotNull(nodes), raw)
    }?.let { window to it }
    private val source = object : BaeminSource {
        override fun window() = window.takeIf { front }
        override fun read(snapshotId: String): MaplessScreen? {
            last = capture(snapshotId)
            return last?.let { (window, screen) -> screen.toMapless(FOOD, window) }
        }
        override fun unchanged(snapshotId: String, compareCovers: Boolean): Boolean {
            val before = last?.takeIf { it.second.snapshotId == snapshotId } ?: return false
            val current = capture(snapshotId) ?: return false
            return before.first == current.first && before.second.matches(current.second, compareCovers)
        }
        override fun locate(target: C1Target, snapshotId: String): Position {
            val before = last?.takeIf { it.second.snapshotId == snapshotId } ?: return Position.Hold.STALE
            val current = capture(snapshotId) ?: return Position.Hold.STALE
            if (before.first != current.first || !before.second.matchesForHighlight(current.second, target.idx)) {
                return Position.Hold.STALE
            }
            return current.second.guidePosition(target, snapshotId)
        }
    }
    private fun page(vararg rows: Pair<String, Int>, ad: String = "광고 가") =
        listOf(BaeminNode(null, PixelBox(0, 0, 1080, 2400))) +
            BaeminNode(0, PixelBox(0, 100, 1080, 300), clickable = true, hasLabel = true, label = BaeminLabel(ad, null)) +
            rows.map { (name, top) ->
                BaeminNode(0, PixelBox(0, top, 1080, top + 120), clickable = true, hasLabel = true,
                    label = BaeminLabel(name, null))
            }

    // 연결
    private val sent = mutableListOf<Sent>()
    private val results = mutableListOf<GuideAction>()
    private val session = GuideSession(
        GuideTransport.Connection.create("https://example.test", "a.b.c")!!,
        { request, callback ->
            Sent(request, callback).also { sent += it }.let { item -> Cancelable { item.cancelled = true } }
        },
        timer, { action, _ -> results += action }, { guide.halt() }, {}, {},
        onWait = { guide.waiting() },
    )
    private val shown = mutableListOf<HighlightCommand.Show>()
    private var visible: HighlightCommand.Show? = null
    private var bubbleFits = true
    private var avoided = emptyList<Box>()
    private val spoken = mutableListOf<String>()
    private val speech = GuideSpeech({ line, started, _ -> spoken += line; started() }, {})
    private var soundOn = true
    private val display = BaeminDisplay(object : HighlightDisplay {
        override fun show(command: HighlightCommand.Show, neighbors: List<Box>, keepClear: List<Box>): Boolean {
            if (command.target == null && !bubbleFits) return false
            shown += command
            avoided = keepClear
            visible = command
            return true
        }
        override fun hide() { visible = null }
    }, speech, "익히는 중") { soundOn }
    private var menuClosed = true
    private var confirmed = true
    private val others = mutableListOf<GuideAction>()
    private val statuses = mutableListOf<BaeminStatus>()
    private val wrong = mutableListOf<BaeminMisjudge>()
    private var front = true
    private val notices = mutableListOf<BaeminNotice>()
    private val env = RailEnvironment("16.33.1", 26001179, 1.3f, 1080, 2400)
    private val guide: BaeminGuide = BaeminGuide(source, object : BaeminOutput {
        override val ready get() = menuClosed
        override fun ask(screen: MaplessScreen, answer: (MaplessAnswer) -> Unit) =
            confirmed && session.guideNextWithoutMap(screen, env, answer)
        override fun cancelRequest() = session.screenChanged()
        override fun show(step: String, line: String, target: PixelBox?, avoid: List<PixelBox>) {
            display.show(step, line, target, avoid)
        }
        override fun firstLearning() = display.announceLearning()
        override fun hide() = display.hide()
        override fun other(action: GuideAction) { others += action }
        override fun status(value: BaeminStatus) { statuses += value }
        override fun misjudged(value: BaeminMisjudge) { wrong += value }
        override val canNotify get() = confirmed && front
        override fun notice(value: BaeminNotice) {
            notices += value
            display.show("notice-${notices.size}", value.name, null, emptyList())
        }
    }, timer, flow = BaeminGuideFlow { soundOn }.apply { begin(inTargetApp = true, learning = false); confirm() })

    private val next get() = sent.filter { it.request.url.encodedPath == "/v1/guide/next" }
    private fun event(kind: BaeminGuide.Event) = guide.event(kind)

    /** 목표를 확인하고 지원 상태까지 받은 뒤 안내를 시작한다. */
    private fun begin(first: List<BaeminNode>? = page("주문하기" to 2000)) {
        assertTrue(session.guideIntent("가상 주문", GuideInput.TEXT, supportedPackages))
        sent.last().reply("OPEN_APP") {
            putJsonObject("app") { put("package", FOOD) }
            putJsonObject("goal") { put("package", FOOD); put("task", "order_food") }
        }
        assertTrue(session.checkSupport {})
        sent.last().callback(Result.success(buildJsonObject {
            put("package", FOOD); put("category", JsonNull); put("support", "LEARNING"); put("reason", JsonNull)
        }.toString()))
        nodes = first
        guide.start()
    }

    private enum class ReplayMenu(val sends: Boolean) {
        PRICED(true), NAME_ONLY(false), SAME_CARD_ACTION(true), OTHER_CARD_ACTION(false),
        UNCERTAIN_PLACE(false), UNCERTAIN_CARD_LABEL(false),
    }

    private fun replayHome() {
        val home = PixelBox(20, 50, 400, 120)
        val search = PixelBox(20, 600, 420, 680)
        replayRaw = listOf(null, RawBaeminLabel(home, null, "우리집, 현재 위치를 변경할 수 있습니다.", true),
            RawBaeminLabel(search, "검색", null))
        begin(listOf(BaeminNode(null, PixelBox(0, 0, 1080, 2400)),
            BaeminNode(0, home, clickable = true, hasLabel = true), BaeminNode(0, search, clickable = true, hasLabel = true)))
        advance(1_000)
        next.single().tap(2, "검색 버튼")
        assertNotNull(visible?.target)
    }

    private fun replayShop(menu: ReplayMenu, top: Int) {
        val row = PixelBox(10, top, 600, top + 150)
        val heading = PixelBox(20, top - 65, 400, top - 10)
        val title = PixelBox(20, top + 10, 400, top + 60)
        val price = PixelBox(20, top + 70, 240, top + 120)
        val action = PixelBox(410, top + 70, 550, top + 130)
        val place = PixelBox(600, 1600, 900, 1670)
        val tree = mutableListOf(BaeminNode(null, PixelBox(0, 0, 1080, 2400)),
            BaeminNode(0, PixelBox(10, top - 65, 600, top + 150)),
            BaeminNode(1, heading, hasLabel = true, heading = true),
            BaeminNode(1, row, clickable = true), BaeminNode(REPLAY_MENU_BUTTON, title, hasLabel = true))
        val raw = mutableListOf(null, null, RawBaeminLabel(heading, "메뉴", null), null,
            RawBaeminLabel(title, "커피콩빵", "커피콩빵"))
        if (menu == ReplayMenu.PRICED) {
            tree += BaeminNode(REPLAY_MENU_BUTTON, price, hasLabel = true)
            raw += RawBaeminLabel(price, "2,500원", null)
        }
        if (menu != ReplayMenu.PRICED && menu != ReplayMenu.NAME_ONLY) {
            val owner = if (menu == ReplayMenu.OTHER_CARD_ACTION) 0 else REPLAY_MENU_BUTTON
            val bounds = if (owner == 0) PixelBox(640, top + 70, 780, top + 130) else action
            tree += BaeminNode(owner, bounds, clickable = true, hasLabel = true)
            raw += RawBaeminLabel(bounds, null, "옵션 선택")
        }
        if (menu == ReplayMenu.UNCERTAIN_PLACE) {
            tree += BaeminNode(0, place, clickable = true, hasLabel = true)
            raw += RawBaeminLabel(place, "가상노을쉼터", "가상노을쉼터")
        }
        if (menu == ReplayMenu.UNCERTAIN_CARD_LABEL) {
            val secondLabel = PixelBox(20, top + 70, 240, top + 120)
            tree += BaeminNode(REPLAY_MENU_BUTTON, secondLabel, hasLabel = true)
            raw += RawBaeminLabel(secondLabel, "가상노을쉼터", "가상노을쉼터")
        }
        nodes = tree
        replayRaw = raw
    }

    private fun replayResult(stage: String, menu: ReplayMenu, before: Int) {
        val delta = next.size - before
        println("replay stage=$stage menu=$menu next=$delta notice=${notices.lastOrNull()}")
        if (menu.sends) {
            assertEquals(1, delta)
            val items = next.last().body.getValue("screen").jsonObject.getValue("elements").jsonArray
            val title = items.single { it.jsonObject["idx"]?.jsonPrimitive?.int == REPLAY_MENU_BUTTON + 1 }.jsonObject
            assertEquals(JsonPrimitive("커피콩빵"), title["text"])
            assertEquals(JsonPrimitive("커피콩빵"), title["desc"])
            if (menu == ReplayMenu.SAME_CARD_ACTION) {
                assertFalse(next.last().body.toString().contains("2,500원"))
            }
            next.last().tap(REPLAY_MENU_BUTTON, "커피콩빵")
            assertNotNull(visible?.target)
        } else {
            assertEquals(0, delta)
            assertEquals(BaeminNotice.UNREADABLE, notices.lastOrNull())
            assertNull(visible?.target)
        }
    }

    @Test fun replayPrivacyAtStoreEntryAndAfterScrolling() {
        for (menu in ReplayMenu.entries) {
            BaeminGuideTest().run {
                replayHome()
                replayShop(menu, 300)
                val before = next.size
                event(BaeminGuide.Event.CLICK)
                advance(5_000)
                replayResult("entry", menu, before)
            }
            BaeminGuideTest().run {
                replayHome()
                replayShop(ReplayMenu.PRICED, 300)
                event(BaeminGuide.Event.CLICK)
                advance(1_000)
                assertEquals(2, next.size)
                next.last().tap(REPLAY_MENU_BUTTON, "커피콩빵")
                assertNotNull(visible?.target)
                val before = next.size
                replayShop(menu, 800)
                event(BaeminGuide.Event.SCROLL)
                advance(5_000)
                replayResult("scroll", menu, before)
                if (!menu.sends) {
                    replayShop(ReplayMenu.SAME_CARD_ACTION, 1100)
                    event(BaeminGuide.Event.SCROLL)
                    advance(5_000)
                    replayResult("recovery", ReplayMenu.SAME_CARD_ACTION, before)
                }
            }
        }
    }

    @Test fun stableScreenIsSentOnceAndAnswerIsHighlighted() {
        begin()
        assertTrue("읽기 전에는 보내지 않는다", next.isEmpty())
        advance(5_000)
        val request = next.single()
        assertEquals(FOOD, request.body.getValue("app").jsonObject.getValue("package").jsonPrimitive.content)
        assertNull("답 전에는 강조하지 않는다", visible)
        request.tap(2, "주문하기")
        assertEquals(Box(0f, 2000f, 1080f, 2120f), visible?.target)
        assertEquals("주문하기 버튼을 눌러 주세요", visible?.message)
        assertEquals(listOf("익히는 중. 주문하기 버튼을 눌러 주세요"), spoken)
        advance(60_000)
        assertEquals("가만히 있으면 다시 묻지 않는다", 1, next.size)
    }

    @Test fun nothingIsSentOrShownBeforeConfirmation() {
        confirmed = false
        begin()
        repeat(20) { event(BaeminGuide.Event.CONTENT); advance(1_000) }
        assertTrue(next.isEmpty())
        assertTrue(shown.isEmpty())
    }

    @Test fun movingScreenIsNotSentUntilItSettles() {
        begin()
        advance(BaeminGuide.SETTLE_MS)
        nodes = page("주문하기" to 1800)
        advance(BaeminGuide.STABLE_MS)
        assertTrue(next.isEmpty())
        advance(5_000)
        assertEquals(1, next.size)
        next.single().tap(2, "주문하기")
        assertEquals(1800f, visible?.target?.top)
    }

    @Test fun changingAdKeepsHighlightWithoutNewRequestOrSpeech() {
        begin()
        advance(1_000)
        next.single().tap(2, "주문하기")
        repeat(20) {
            nodes = page("주문하기" to 2000, ad = "광고 $it")
            event(BaeminGuide.Event.CONTENT)
            event(BaeminGuide.Event.SCROLL)
            event(BaeminGuide.Event.WINDOW)
            advance(500)
            assertNotNull(visible)
        }
        assertEquals(1, next.size)
        assertEquals(1, spoken.size)
        assertEquals("같은 자리는 다시 그리지 않는다", 1, shown.size)
    }

    @Test fun changeCancelsPendingRequestAndLateAnswerIsDropped() {
        begin()
        advance(1_000)
        val old = next.single()
        nodes = page("담기" to 1500)
        event(BaeminGuide.Event.CONTENT)
        advance(BaeminGuide.CONTENT_MS)
        assertTrue(old.cancelled)
        old.tap(2, "주문하기")
        assertNull(visible)
        advance(2_000)
        assertEquals(2, next.size)
        next.last().tap(2, "담기")
        assertEquals(1500f, visible?.target?.top)
        assertEquals("버린 답은 읽지 않는다", listOf("익히는 중. 담기 버튼을 눌러 주세요"), spoken)
        event(BaeminGuide.Event.CLICK)
        advance(1_000)
        next.last().tap(2, "담기", say = "다음 안내")
        assertEquals("익히는 중은 한 번만", "다음 안내", spoken.last())
    }

    @Test fun answerForScreenChangedWithoutEventIsNotShown() {
        begin()
        advance(1_000)
        nodes = page("다른 메뉴" to 2000)
        next.single().tap(2, "주문하기")
        assertNull("자리는 같아도 글자가 바뀌었다", visible)
        advance(2_000)
        assertEquals(2, next.size)
    }

    @Test fun highlightLeavesWithScreenAndReturnsAfterNewRead() {
        cartTitle = true
        begin(page("주문하기" to 2000, "수량 늘리기" to 900))
        advance(1_000)
        next.single().tap(2, "주문하기")
        nodes = null
        front = false
        event(BaeminGuide.Event.WINDOW)
        advance(BaeminGuide.CONTENT_MS)
        assertNull(visible)
        advance(60_000)
        assertEquals("다른 앱에서는 묻지 않는다", 1, next.size)
        assertEquals(BaeminStatus.WAITING_SCREEN, statuses.last())
        assertTrue("기다리는 동안 타이머를 돌리지 않는다", timers.isEmpty())
        assertTrue("다른 앱 위에는 멈춤 알림을 띄우지 않는다", notices.isEmpty())
        front = true
        nodes = page("주문하기" to 2000, "수량 늘리기" to 900)
        event(BaeminGuide.Event.WINDOW)
        advance(1_000)
        assertEquals(2, next.size)
    }

    @Test fun tapAlwaysAsksAgainEvenWhenLayoutLooksTheSame() {
        cartTitle = true
        begin(page("주문하기" to 2000, "수량 늘리기" to 900))
        advance(1_000)
        next.single().tap(2, "주문하기", say = "눌러 주세요")
        event(BaeminGuide.Event.CLICK)
        assertNull(visible)
        advance(1_000)
        assertEquals(2, next.size)
        assertNotEquals(next[0].body["snapshotId"], next[1].body["snapshotId"])
        next.last().tap(2, "주문하기", say = "눌러 주세요")
        assertEquals("누른 뒤에는 같은 말도 새 단계다", 2, spoken.size)
    }

    @Test fun selfChangingLayoutStopsAskingUntilUserTaps() {
        begin()
        repeat(30) {
            nodes = page("주문하기" to 1000 + it * 10)
            event(BaeminGuide.Event.CONTENT)
            advance(3_000)
        }
        assertEquals(BaeminGuide.MAX_AUTOMATIC, next.size)
        assertEquals(BaeminStatus.UNSTABLE, statuses.last())
        event(BaeminGuide.Event.CLICK)
        advance(1_000)
        assertEquals(BaeminGuide.MAX_AUTOMATIC + 1, next.size)
    }

    @Test fun repeatedScrollGuidanceIsNotLimited() {
        begin()
        repeat(12) {
            advance(1_000)
            assertEquals(it + 1, next.size)
            next.last().reply("GUIDE") {
                put("source", "AI"); put("say", "아래로 밀어 주세요")
                putJsonObject("scroll") { put("dir", "NEXT"); put("mode", "AUTO") }
            }
            assertNull("강조 없이 말풍선만", visible!!.target)
            nodes = page("메뉴 $it" to 1000 + it * 10)
            event(BaeminGuide.Event.SCROLL)
            advance(BaeminGuide.SCROLL_MS)
        }
    }

    @Test fun menuHidesHintAndRestoresItWithoutAskingOrReadingAgain() {
        begin()
        advance(1_000)
        next.single().tap(2, "주문하기")
        menuClosed = false
        guide.menuOpened()
        assertNull(visible)
        advance(10_000)
        assertNull(visible)
        menuClosed = true
        advance(BaeminGuide.MENU_MS)
        assertNotNull(visible)
        assertEquals(1, next.size)
        assertEquals(1, spoken.size)
    }

    @Test fun answerDuringMenuWaitsForMenuToClose() {
        begin()
        advance(1_000)
        menuClosed = false
        guide.menuOpened()
        next.single().tap(2, "주문하기")
        assertNull(visible)
        assertTrue(spoken.isEmpty())
        menuClosed = true
        advance(BaeminGuide.MENU_MS)
        assertNotNull(visible)
    }

    @Test fun coveredTargetIsNotHighlightedUntilCoverLeaves() {
        covers = listOf(PixelBox(0, 1900, 1080, 2400))
        begin(page("가상 메뉴" to 2000))
        advance(1_000)
        next.single().tap(2, "가상 메뉴")
        assertNull(visible)
        covers = emptyList()
        event(BaeminGuide.Event.WINDOW)
        advance(2_000)
        assertEquals(1, next.size)
        assertEquals(Box(0f, 2000f, 1080f, 2120f), visible?.target)
    }

    @Test fun menuChangeWhileCoverLeavesRequiresNewRequest() {
        covers = listOf(PixelBox(0, 1900, 1080, 2400))
        begin(page("가상 메뉴" to 2000))
        advance(1_000)
        next.single().tap(2, "가상 메뉴")
        assertNull(visible)

        nodes = page("바뀐 메뉴" to 2000)
        covers = emptyList()
        event(BaeminGuide.Event.WINDOW)
        advance(2_000)
        assertNull(visible)
        assertEquals(2, next.size)
        assertNotEquals(next.first().body["snapshotId"], next.last().body["snapshotId"])
        next.last().tap(2, "바뀐 메뉴")
        assertEquals(Box(0f, 2000f, 1080f, 2120f), visible?.target)
    }

    @Test fun pickShowsBubbleAndFallsBackToVoiceOnce() {
        begin()
        advance(1_000)
        bubbleFits = false
        next.single().pick()
        repeat(5) { event(BaeminGuide.Event.CONTENT); advance(1_000) }
        assertNull(visible)
        assertEquals(listOf("익히는 중. 직접 골라 주세요"), spoken)
        bubbleFits = true
        event(BaeminGuide.Event.CONTENT)
        advance(1_000)
        assertNotNull(visible)
        assertNull(visible!!.target)
    }

    /** 강조를 받은 뒤 다음 화면에서 서버가 WAIT를 주면 테두리 없이 대기 말풍선만 남는다(3.4.2.2). */
    private fun guideThenWait() {
        // 「주문하기」 안내 뒤에는 결제 차단이 적용되므로 일반 메뉴 후보로 전환을 확인한다.
        begin(page("가상 메뉴" to 2000))
        advance(1_000)
        next.single().tap(2, "가상 메뉴")
        assertNotNull(visible?.target)
        event(BaeminGuide.Event.CLICK)
        advance(1_000)
        assertEquals(2, next.size)
        next.last().reply("WAIT") { put("reason", "AI_PENDING"); put("retryAfterMs", 300) }
    }

    @Test fun waitAfterGuideClearsBorderAndShowsWaitingOnce() {
        guideThenWait()
        assertNull("이전 테두리 0건", visible?.target)
        assertEquals(BaeminGuideFlow.WAITING, visible?.message)
        assertEquals(2, spoken.size)
        // 재조회도 WAIT면 같은 대기로 보아 더 읽지 않는다.
        advance(5_000)
        assertEquals(3, next.size)
        next.last().reply("WAIT") { put("reason", "AI_PENDING"); put("retryAfterMs", 300) }
        assertNull(visible?.target)
        assertEquals("같은 응답을 다시 받아도 추가 발화 0회", 2, spoken.size)
    }

    @Test fun waitAfterGuideIsSilentWhenSoundIsOff() {
        soundOn = false
        guideThenWait()
        assertNull(visible?.target)
        assertEquals(BaeminGuideFlow.WAITING, visible?.message)
        assertTrue("무음에서 발화 0회", spoken.isEmpty())
    }

    @Test fun pickAfterGuideClearsBorderAndShowsNoCandidate() {
        begin(page("가상 메뉴" to 2000))
        advance(1_000)
        next.single().tap(2, "가상 메뉴")
        assertNotNull(visible?.target)
        event(BaeminGuide.Event.CLICK)
        advance(1_000)
        next.last().pick()
        assertNull("402에는 후보 위치를 넘기지 않는다", visible?.target)
        assertEquals("직접 골라 주세요", visible?.message)
        assertEquals(2, spoken.size)
        // 같은 화면을 다시 확인해도 다시 읽지 않는다.
        event(BaeminGuide.Event.CONTENT)
        advance(1_000)
        assertNull(visible?.target)
        assertEquals("같은 응답 재확인에 추가 발화 0회", 2, spoken.size)
        // 다시 GUIDE를 받으면 지금 화면에서 확인한 대상만 강조한다.
        event(BaeminGuide.Event.CLICK)
        advance(1_000)
        next.last().tap(2, "가상 메뉴")
        assertEquals(Box(0f, 2000f, 1080f, 2120f), visible?.target)
    }

    @Test fun connectionLossDropsHighlightAndRetryAsksOnceWithNewScreen() {
        begin(page("담기" to 2000))
        advance(1_000)
        next.single().tap(2, "담기")
        assertNotNull(visible?.target)
        // 사용자가 다른 화면으로 옮긴 뒤 요청이 나간 사이 인터넷이 끊겼다(406).
        event(BaeminGuide.Event.CLICK)
        advance(1_000)
        val lost = next.last()
        guide.pause()
        assertNull("이전 대상의 강조 0건", visible)
        assertTrue("406이 알리므로 멈춤 알림은 띄우지 않는다", notices.isEmpty())
        val before = next.size
        nodes = page("다른메뉴" to 1500)
        repeat(3) { event(BaeminGuide.Event.CONTENT); advance(1_000) }
        event(BaeminGuide.Event.CLICK)
        advance(1_000)
        assertEquals("406에서 다시 해 보기를 고르기 전에는 메뉴를 눌러도 묻지 않는다", before, next.size)
        // 늦게 온 이전 응답은 보이지 않는다.
        lost.tap(2, "담기")
        assertNull(visible)
        // 「다시 해 보기」: 바뀐 화면을 새로 읽어 한 번 묻는다.
        guide.start()
        advance(1_000)
        assertEquals("새 요청 1건", before + 1, next.size)
        val retry = next.last()
        assertNotEquals(lost.body["snapshotId"], retry.body["snapshotId"])
        assertNotEquals(lost.body["requestId"], retry.body["requestId"])
        assertFalse("이전 화면을 보내지 않는다", retry.body.toString().contains("담기"))
        retry.tap(2, "다른메뉴")
        assertEquals(Box(0f, 1500f, 1080f, 1620f), visible?.target)
    }

    @Test fun soundOffShowsWithoutSpeech() {
        soundOn = false
        begin()
        advance(1_000)
        next.single().tap(2, "주문하기")
        assertNotNull(visible)
        assertTrue(spoken.isEmpty())
    }

    @Test fun highlightProtectsTheContainingButtonAndKeepsSpeech() {
        val target = PixelBox(100, 550, 400, 650)
        val containingButton = PixelBox(0, 500, 1080, 700)
        val nextMenu = PixelBox(0, 710, 1080, 900)
        assertTrue(display.show("menu", "커피콩빵을 눌러 주세요", target, listOf(containingButton, nextMenu)))
        assertEquals(Box(100f, 550f, 400f, 650f), visible?.target)
        assertEquals(setOf(Box(0f, 500f, 1080f, 700f), Box(0f, 710f, 1080f, 900f),
            Box(100f, 550f, 400f, 650f)), avoided.toSet())
        assertEquals(listOf("커피콩빵을 눌러 주세요"), spoken)
    }

    @Test fun blockedShopTellsReasonAndContinuesOnNextScreen() {
        for (reason in listOf("SOLD_OUT", "CLOSED", "CONDITION_UNMET")) BaeminGuideTest().run {
            begin()
            advance(1_000)
            next.single().reply("STOP") {
                put("reason", "SCREEN_BLOCKED")
                putJsonObject("blocked") { put("reason", reason); put("message", "지금은 주문할 수 없어요") }
            }
            assertNull("짚지 않는다", visible!!.target)
            assertEquals("지금은 주문할 수 없어요", visible!!.message)
            assertEquals(1, spoken.size)
            assertTrue(others.isEmpty())
            advance(60_000)
            assertEquals("같은 화면에서는 다시 묻지 않는다", 1, next.size)
            nodes = page("다른 가게" to 900)
            event(BaeminGuide.Event.CONTENT)
            advance(2_000)
            assertEquals(2, next.size)
            next.last().tap(2, "다른 가게")
            assertNotNull(visible!!.target)
        }
    }

    @Test fun stopAndDoneClearScreenAndNeverAskAgain() {
        for (status in listOf("STOP", "DONE")) BaeminGuideTest().run {
            begin(page("담기" to 2000)) // 주문 전 화면의 DONE은 따로 본다.
            advance(1_000)
            next.single().reply(status) { if (status == "STOP") put("reason", "AI_LIMIT") }
            assertEquals(1, others.size)
            assertNull(visible)
            event(BaeminGuide.Event.CLICK)
            advance(60_000)
            assertEquals(1, next.size)
        }
    }

    @Test fun sensitiveStopProtectsAndResumesOnlyInAnotherWindow() {
        begin()
        advance(1_000)
        next.single().reply("STOP") { put("reason", "SENSITIVE_SCREEN"); put("sensitiveKind", "PAYMENT") }
        assertTrue(session.isProtected)
        assertEquals("SENSITIVE_SCREEN", (results.last() as GuideAction.Stop).reason)
        assertEquals("PAYMENT", (results.last() as GuideAction.Stop).sensitiveKind)
        guide.stop()
        advance(60_000)
        assertEquals(1, next.size)
        assertFalse(session.recoverBookingProtection(window))
        window = 8
        assertTrue(session.recoverBookingProtection(window))
        guide.start()
        advance(1_000)
        assertEquals(2, next.size)
    }

    @Test fun failureHaltsUntilUserTaps() {
        begin()
        advance(1_000)
        next.single().callback(Result.failure(IOException()))
        repeat(20) { event(BaeminGuide.Event.CONTENT); advance(1_000) }
        assertEquals("실패를 되풀이해 보내지 않는다", 1, next.size)
        event(BaeminGuide.Event.CLICK)
        advance(1_000)
        assertEquals(2, next.size)
    }

    @Test fun movingToAnotherPageWithoutTapEventKeepsGuiding() {
        // 15:36 실기기 재현: 홈 2번, 검색 1번, 검색 결과 2번 뒤 가게 화면. 누름 알림은 한 번도 오지 않았다.
        begin()
        var top = 1000
        for ((page, asks) in listOf(1 to 2, 2 to 1, 3 to 2, 4 to 1)) {
            window = 10 + page
            repeat(asks) {
                top += 10
                nodes = page("주문하기" to top)
                event(BaeminGuide.Event.WINDOW)
                advance(3_000)
                next.last().pick()
            }
        }
        assertEquals("가게 화면에서도 묻는다", 6, next.size)
        assertEquals("직접 골라 주세요", visible?.message)
        assertTrue("멈춤 알림이 없다", notices.isEmpty())
    }

    @Test fun haltedGuideContinuesOnAnotherPageButNotOnTheSameOne() {
        begin()
        repeat(30) {
            nodes = page("주문하기" to 1000 + it * 10)
            event(BaeminGuide.Event.CONTENT)
            advance(3_000)
        }
        assertEquals(listOf(BaeminNotice.UNSTABLE), notices)
        repeat(5) { event(BaeminGuide.Event.WINDOW); advance(3_000) }
        assertEquals("같은 화면은 계속 멈춰 있다", BaeminGuide.MAX_AUTOMATIC, next.size)
        window = 8
        event(BaeminGuide.Event.WINDOW)
        assertNull("다음 화면에서는 알림을 지운다", visible)
        advance(1_000)
        assertEquals(BaeminGuide.MAX_AUTOMATIC + 1, next.size)
    }

    @Test fun bubbleAloneAvoidsButtonsAndTexts() {
        begin(page("담기" to 2000) + BaeminNode(2, PixelBox(40, 2010, 400, 2060), hasLabel = true, label = BaeminLabel("가상 가격", null)))
        advance(1_000)
        next.last().pick()
        assertTrue("버튼", avoided.contains(Box(0f, 2000f, 1080f, 2120f)))
        assertTrue("글자", avoided.contains(Box(40f, 2010f, 400f, 2060f)))
    }

    private fun list(first: Int) = page(*(0..9).map { "가상 메뉴 ${first + it}" to 700 + first % 13 * 5 + it * 130 }.toTypedArray())

    @Test fun scrollingTheMenuDoesNotUseUpAutomaticAsks() {
        begin(list(0))
        advance(1_000)
        next.last().pick()
        repeat(12) {
            nodes = list((it + 1) * 4)
            event(BaeminGuide.Event.SCROLL)
            advance(3_000)
            next.last().pick()
        }
        assertEquals(13, next.size)
        assertTrue(notices.isEmpty())
        repeat(60) {
            nodes = list(100 + it * 4)
            event(BaeminGuide.Event.SCROLL)
            advance(3_000)
        }
        assertEquals("끝없이 묻지는 않는다", listOf(BaeminNotice.UNSTABLE), notices)
        assertTrue("${next.size}", next.size <= 1 + BaeminGuide.MAX_SCROLLED + BaeminGuide.MAX_AUTOMATIC)
    }

    @Test fun slidingAdStillStopsEvenWithScrollEvents() {
        begin(list(0))
        repeat(20) {
            nodes = list(0).dropLast(1) + list(0).last().copy(bounds = PixelBox(0, 2000 + it, 1080, 2120 + it))
            event(BaeminGuide.Event.SCROLL)
            advance(3_000)
        }
        assertEquals(BaeminGuide.MAX_AUTOMATIC, next.size)
        assertEquals(listOf(BaeminNotice.UNSTABLE), notices)
        nodes = list(4)
        event(BaeminGuide.Event.SCROLL)
        advance(3_000)
        assertEquals("멈춘 뒤 직접 밀면 이어 간다", BaeminGuide.MAX_AUTOMATIC + 1, next.size)
    }

    @Test fun unreadableScreenTellsOnceAndClearsWhenGuideContinues() {
        begin(first = null)
        advance(60_000)
        assertEquals("같은 이유는 한 번만 띄운다", listOf(BaeminNotice.UNREADABLE), notices)
        assertNotNull(visible)
        assertTrue(next.isEmpty())
        repeat(5) { event(BaeminGuide.Event.CONTENT); advance(10_000) }
        assertEquals(1, notices.size)
        nodes = page("주문하기" to 2000)
        event(BaeminGuide.Event.CONTENT)
        advance(1_000)
        assertEquals(1, next.size)
        assertNull("다시 물으면 멈춤 알림을 지운다", visible)
        next.single().tap(2, "주문하기")
        assertEquals("주문하기 버튼을 눌러 주세요", visible?.message)
        advance(60_000)
        assertEquals("주문하기 버튼을 눌러 주세요", visible?.message)
        assertTrue(timers.isEmpty())
    }

    @Test fun failureNoticeLeavesWithBaeminAndReturns() {
        begin()
        advance(1_000)
        next.single().callback(Result.failure(IOException()))
        assertEquals(listOf(BaeminNotice.FAILED), notices)
        assertNotNull(visible)
        front = false
        event(BaeminGuide.Event.WINDOW)
        advance(BaeminGuide.NOTICE_MS)
        assertNull("다른 앱 위에 남기지 않는다", visible)
        assertTrue(timers.isEmpty())
        front = true
        event(BaeminGuide.Event.WINDOW)
        assertNotNull(visible)
        event(BaeminGuide.Event.CLICK)
        assertNull(visible)
        advance(1_000)
        assertEquals(2, next.size)
        guide.stop()
        assertTrue(timers.isEmpty())
    }

    @Test fun noticeHidesUnderMenuAndUnstableScreenTellsReason() {
        begin()
        repeat(30) {
            nodes = page("주문하기" to 1000 + it * 10)
            event(BaeminGuide.Event.CONTENT)
            advance(3_000)
        }
        assertEquals(listOf(BaeminNotice.UNSTABLE), notices)
        menuClosed = false
        advance(BaeminGuide.NOTICE_MS)
        assertNull(visible)
        menuClosed = true
        advance(BaeminGuide.NOTICE_MS)
        assertNotNull(visible)
        guide.stop()
        assertNull(visible)
        assertTrue(timers.isEmpty())
    }

    @Test fun trialLogHasCountsButNoScreenText() {
        fun item(idx: Int, box: PixelBox, desc: String?, parent: Int? = null) = MaplessElement(
            idx, MaplessElement.Role.BUTTON, box, desc = desc, clickable = parent == null, parentIdx = parent)
        // 배민 홈 실측 배치: 글자 없는 바깥 칸과 설명이 있는 안쪽 칸이 겹친다.
        fun home(hint: String) = MaplessScreen(FOOD, "s", 7, listOf(
            item(1, PixelBox(0, 0, 1080, 2300), null),
            item(2, PixelBox(0, 286, 1080, 468), null),
            item(3, PixelBox(51, 280, 1029, 442), "검색 버튼, $hint"),
            item(4, PixelBox(54, 480, 400, 700), "가상별빛아파트"),
        ))
        assertEquals("보냄 후보=4 버튼=4 가린칸=0 검색칸번호=[2, 3] 요청메뉴명=있음", BaeminTrialLog.screen(home("가상 콩빵? 회?"), listOf("가상콩빵", "1")))
        val line = BaeminTrialLog.screen(home("돈가스 1개?"), listOf("가상콩빵", "1"))
        assertEquals("보냄 후보=4 버튼=4 가린칸=0 검색칸번호=[2, 3] 요청메뉴명=없음", line)
        assertEquals("답 PickByUser 이유=AI_UNSURE", BaeminTrialLog.answer(GuideAction.PickByUser("AI_UNSURE", false, "가상 문장")))
        assertEquals("답 Stop 이유=형식다름", BaeminTrialLog.answer(GuideAction.Stop("가상로 12", null, null)))
        assertEquals("통신 next HTTP=200 추적번호=4c1477f9a60948c0", BaeminTrialLog.response("/v1/guide/next", 200, "4c1477f9a60948c0"))
        assertEquals("통신 next HTTP=응답없음 추적번호=없음", BaeminTrialLog.response("/v1/guide/next", null, null))
        assertEquals("통신 next HTTP=200 추적번호=형식다름", BaeminTrialLog.response("/v1/guide/next", 200, "a b"))
    }

    // 「주문하기」 앞뒤. 화면 글자와 서버 응답은 모두 가상 값이다. 실제 장바구니와 결제 화면은 확인하지 않았다.
    private fun change(vararg rows: Pair<String, Int>, kind: BaeminGuide.Event = BaeminGuide.Event.CONTENT) {
        nodes = page(*rows)
        event(kind)
        advance(2_000)
    }

    @Test fun orderIsNeverHighlightedWhenItCannotBePlaced() {
        for ((label, line) in listOf(
            "품절" to "품절된 메뉴가 있어", "영업 종료" to "가게 영업이 끝나",
            "7,800원 더 담으면 주문 가능" to "최소 주문 금액이 모자라", "최소 주문 금액 미달" to "최소 주문 금액이 모자라",
        )) BaeminGuideTest().run {
            begin(page(label to 900, "주문하기" to 2000))
            advance(1_000)
            next.last().tap(3, "주문하기")
            assertTrue(label, shown.none { it.target != null })
            assertTrue(label, visible!!.message.startsWith(line))
            assertTrue(label, spoken.none { "눌러" in it })
            repeat(3) { event(BaeminGuide.Event.CLICK); advance(5_000) }
            assertEquals("그대로면 다시 묻지 않는다", 1, next.size)
            change("주문하기" to 2000, kind = BaeminGuide.Event.CLICK)
            next.last().tap(2, "주문하기")
            assertNotNull("풀리면 안내한다", visible?.target)
        }
    }

    @Test fun soldOutOutsideButtonsBlocksTheOrderHint() {
        for (enabled in listOf(true, false)) BaeminGuideTest().run {
            begin(page("주문하기" to 2000) + BaeminNode(0, PixelBox(0, 900, 1080, 1000), hasLabel = true, enabled = enabled,
                label = BaeminLabel("품절", null), soldOutLabel = true))
            advance(1_000)
            assertTrue("품절" in next.last().body.toString())
            next.last().tap(2, "주문하기")
            assertTrue(shown.none { it.target != null })
            assertTrue(visible!!.message.startsWith("품절된 메뉴가 있어"))
        }
    }

    /** 가리기 전 글자부터 읽는 가상 장바구니. [inside]는 버튼 안, [outside]는 버튼 밖의 글자다. 주문 버튼은 2번이다. */
    private fun openCart(inside: List<String> = emptyList(), outside: List<String> = emptyList()) {
        val rows = listOf("장바구니" to false, "주문하기" to true, "수량 늘리기" to true) +
            inside.map { it to true } + outside.map { it to false }
        val boxes = rows.indices.map { PixelBox(0, 100 + it * 200, 1080, 220 + it * 200) }
        nodes = listOf(BaeminNode(null, PixelBox(0, 0, 1080, 2400))) + rows.mapIndexed { i, (text, button) ->
            BaeminNode(0, boxes[i], clickable = button, hasLabel = true, soldOutLabel = BaeminPlaces.isSoldOut(text))
        }
        replayRaw = listOf(null) + rows.mapIndexed { i, (text, _) -> RawBaeminLabel(boxes[i], text, null) }
        event(BaeminGuide.Event.CLICK)
        advance(2_000)
    }

    @Test fun cartWithOnlyMenuNamesHiddenKeepsGuiding() {
        // 「마요」, 「안 받기」처럼 안내 문장과 비슷한 글자도 정상 장바구니에 나온다.
        for (name in listOf("가상 콩빵", "참치마요", "치즈마요 덮밥", "족발 중", "쉼표 라떼", "수저 포크 안 받기", "메뉴 추가", "요청사항")) BaeminGuideTest().run {
            replayHome()
            openCart(inside = listOf(name, "12,000원"))
            val body = next.last().body.toString()
            assertTrue(name, "[가림]" in body)
            assertFalse(name, name in body)
            next.last().tap(2, "주문하기")
            assertEquals(name, 300f, visible?.target?.top)
        }
    }

    @Test fun cartStateIsJudgedBeforeHidingAndBlocksTheOrderHint() {
        for ((labels, sent, line) in listOf(
            Triple(listOf("오늘 장사 끝났어요", "영업이 끝났어요", "가게가 문을 닫았어요", "영업이 종료되었습니다.", "지금은 영업시간이 아니에요", "오늘 휴무입니다", "영업 준비 중"),
                "영업 종료", "가게 영업이 끝나"),
            Triple(listOf("품절", "가상 콩빵 품절"), "품절", "품절된 메뉴가 있어"),
            Triple(listOf("7,800원만 더 담으면 주문할 수 있습니다", "최소 주문 금액이 모자라요"), "최소 주문 금액 미달", "최소 주문 금액이 모자라"),
        )) for (label in labels) for (button in listOf(true, false)) BaeminGuideTest().run {
            replayHome()
            val hints = shown.count { it.target != null }
            openCart(listOf("가상 콩빵") + listOfNotNull(label.takeIf { button }), listOfNotNull(label.takeIf { !button }))
            val body = next.last().body.toString()
            assertTrue("$label 고정 문구", "\"$sent\"" in body)
            if (label != sent) assertFalse("$label 원문", label in body)
            next.last().tap(2, "주문하기")
            assertEquals("$label 강조", hints, shown.count { it.target != null })
            assertTrue(label, visible!!.message.startsWith(line))
        }
    }

    @Test fun unknownCartNoticeHoldsTheOrderHintWithoutLeaking() {
        for (label in listOf("가게 사정으로 잠시 쉬어 갑니다", "주문이 밀려 접수를 멈췄어요", "영업 종료 30분 전", "재료 소진", "일시품절",
            "배달 불가 지역이에요", "잠시 후 다시 주문해 주세요", "내일 문을 닫아요", "알 수 없는 안내"))
            for (button in listOf(true, false)) {
                // 상태를 알리는 말이 없는 글자는 버튼 안에 있으면 메뉴 이름과 구분할 수 없다.
                if (button && label == "알 수 없는 안내") continue
                BaeminGuideTest().run {
                    replayHome()
                    val hints = shown.count { it.target != null }
                    openCart(listOf("가상 콩빵") + listOfNotNull(label.takeIf { button }), listOfNotNull(label.takeIf { !button }))
                    assertFalse(label, label in next.last().body.toString())
                    next.last().tap(2, "주문하기")
                    assertEquals("$label 강조", hints, shown.count { it.target != null })
                    assertTrue(label, visible!!.message.startsWith("주문할 수 있는지 확인하지 못했어요"))
                }
            }
    }

    @Test fun cartNoticeAppearingAfterTheHintRemovesIt() {
        for (label in listOf("오늘 장사 끝났어요", "알 수 없는 안내")) BaeminGuideTest().run {
            replayHome()
            openCart(inside = listOf("가상 콩빵"))
            next.last().tap(2, "주문하기")
            assertNotNull(visible?.target)
            openCart(inside = listOf("가상 콩빵"), outside = listOf(label))
            assertNull(visible?.target)
            next.last().tap(2, "주문하기")
            assertNull("$label 강조", visible?.target)
        }
    }

    @Test fun directPickClearsHighlightAndAsksOnlyAfterRealChange() {
        begin(page("메뉴 보기" to 600))
        advance(1_000)
        next.last().tap(2, "메뉴 보기")
        assertNotNull(visible?.target)
        change("맵기 선택" to 600, "담기" to 2000, kind = BaeminGuide.Event.CLICK)
        assertNull("답을 기다리는 동안 이전 강조가 없다", visible)
        next.last().pick()
        assertNull("직접 고르기는 짚지 않는다", visible!!.target)
        assertEquals("직접 골라 주세요", visible!!.message)

        val before = next.size
        repeat(3) { event(BaeminGuide.Event.CLICK); advance(5_000) }
        event(BaeminGuide.Event.CONTENT)
        advance(5_000)
        assertEquals("눌러도 화면이 그대로면 묻지 않는다", before, next.size)
        assertNotNull("말풍선은 남아 있다", visible)
        assertEquals("같은 말을 다시 읽지 않는다", 1, spoken.count { it.endsWith("직접 골라 주세요") })

        change("담기" to 1500)
        assertEquals("늦게 바뀌어도 한 번 묻는다", before + 1, next.size)
        assertNotEquals(next[before - 1].body["snapshotId"], next.last().body["snapshotId"])
        assertTrue("새 화면을 보낸다", "맵기 선택" !in next.last().body.toString())
        next.last().tap(2, "담기")
        assertEquals(1500f, visible?.target?.top)
    }

    @Test fun directPickRecoveryWaitsForRetryAndIgnoresCoverOnlyChanges() {
        fun options(picked: Boolean, quantity: Int) =
            page("맵기 보통" to 600, "수량 ${quantity}개" to 900, "담기" to 2000).mapIndexed { i, node ->
                if (i == 2) node.copy(picked = picked) else node
            }

        begin(options(picked = false, quantity = 1))
        advance(1_000)
        next.single().pick()
        nodes = options(picked = true, quantity = 1)
        event(BaeminGuide.Event.CLICK)
        advance(2_000)
        assertEquals(2, next.size)
        val lost = next.last()
        guide.pause()
        assertTrue(lost.cancelled)
        assertNull(visible)

        nodes = options(picked = true, quantity = 2)
        event(BaeminGuide.Event.CLICK)
        event(BaeminGuide.Event.CONTENT)
        advance(1_000)
        lost.tap(4, "담기")
        assertEquals(2, next.size)
        assertNull(visible)

        covers = listOf(PixelBox(0, 550, 1080, 800))
        guide.start()
        advance(1_000)
        assertEquals(3, next.size)
        val retry = next.last()
        assertNotEquals(lost.body["snapshotId"], retry.body["snapshotId"])
        assertNotEquals(lost.body["requestId"], retry.body["requestId"])
        assertTrue("수량 2개" in retry.body.toString())
        assertFalse("checked" in retry.body.toString() || "picked" in retry.body.toString())
        retry.pick()
        covers = emptyList()
        event(BaeminGuide.Event.WINDOW)
        event(BaeminGuide.Event.CLICK)
        advance(1_000)
        assertEquals(3, next.size)
        assertNull(visible?.target)

        nodes = options(picked = false, quantity = 2)
        event(BaeminGuide.Event.CONTENT)
        advance(2_000)
        assertEquals(4, next.size)
        next.last().tap(4, "담기")
        assertEquals(2000f, visible?.target?.top)
    }

    @Test fun lateAnswerForOldScreenIsDroppedAfterDirectPick() {
        begin(page("옵션 가" to 600))
        advance(1_000)
        next.last().pick()
        change("옵션 나" to 700, kind = BaeminGuide.Event.CLICK)
        val old = next.last()
        change("담기" to 1500, kind = BaeminGuide.Event.CLICK)
        assertTrue(old.cancelled)
        old.tap(2, "옵션 나")
        assertNull(visible)
        next.last().tap(2, "담기")
        assertEquals(1500f, visible?.target?.top)
    }

    @Test fun requiredOptionAndQuantityWithSameLayoutAskAgain() {
        begin(page("필수 선택" to 600, "수량 1개" to 900, "담기 5,000원" to 2000))
        advance(1_000)
        next.last().pick()
        change("필수 선택" to 600, "수량 1개" to 900, "담기 5,500원" to 2000, kind = BaeminGuide.Event.CLICK)
        assertEquals("필수 옵션을 고르면 금액 글자만 바뀐다", 2, next.size)
        next.last().pick()
        change("필수 선택" to 600, "수량 2개" to 900, "담기 11,000원" to 2000, kind = BaeminGuide.Event.CLICK)
        assertEquals("수량을 바꾸면 글자만 바뀐다", 3, next.size)
        assertTrue("수량 2개" in next.last().body.toString())
        next.last().tap(4, "담기 11,000원")
        assertEquals(2000f, visible?.target?.top)
    }

    /** 추가 금액이 없는 옵션은 글자는 그대로이고 체크 표시만 바뀐다. */
    @Test fun checkMarkAloneAsksOnceAndIsNotSent() {
        for (childBox in listOf(false, true)) BaeminGuideTest().run {
            fun options(done: Boolean, ad: String = "광고 가") = page("맵기 보통" to 600, "담기" to 2000, ad = ad).let {
                // 체크 상자가 줄 자체일 때와, 글자 없는 자식 칸일 때
                if (childBox) it + BaeminNode(2, PixelBox(900, 620, 980, 700), picked = done)
                else it.mapIndexed { i, node -> if (i == 2) node.copy(picked = done) else node }
            }
            fun body() = next.last().body.toString().replace(next.last().body["snapshotId"].toString(), "")
            begin(options(false))
            advance(1_000)
            next.last().pick()
            val before = body()
            event(BaeminGuide.Event.CLICK)
            advance(5_000)
            assertEquals("고르지 않았으면 묻지 않는다", 1, next.size)
            nodes = options(true)
            event(BaeminGuide.Event.CLICK)
            advance(5_000)
            assertEquals("체크만 바뀌어도 한 번 묻는다", 2, next.size)
            assertFalse("체크 상태는 보내지 않는다", "checked" in body() || "picked" in body())
            assertEquals("보내는 화면 내용은 그대로다", Regex("\"elements\":\\[.*?]}]").find(before)!!.value,
                Regex("\"elements\":\\[.*?]}]").find(body())!!.value)
            next.last().tap(3, "담기")
            assertEquals(2000f, visible?.target?.top)
        }
    }

    @Test fun manyDirectPicksDoNotStopTheGuide() {
        begin(page("수량 0개" to 900))
        advance(1_000)
        next.last().pick()
        repeat(BaeminGuide.MAX_AUTOMATIC * 2) {
            change("수량 ${it + 1}개" to 900, kind = BaeminGuide.Event.CLICK)
            next.last().pick()
        }
        assertEquals(1 + BaeminGuide.MAX_AUTOMATIC * 2, next.size)
        assertTrue(notices.isEmpty())
    }

    @Test fun adTextAloneDoesNotAskWhileUserIsChoosing() {
        begin(page("옵션 가" to 600))
        advance(1_000)
        next.last().pick()
        repeat(20) {
            nodes = page("옵션 가" to 600, ad = "광고 $it")
            event(BaeminGuide.Event.CONTENT)
            advance(1_000)
        }
        assertEquals(1, next.size)
        assertNotNull(visible)
    }

    @Test fun optionToCartEndsAtOrderHintAndNeverAsksOnPayment() {
        begin(page("필수 선택" to 600, "담기" to 2000))
        advance(1_000)
        next.last().pick()
        change("필수 선택 완료" to 600, "담기" to 2000, kind = BaeminGuide.Event.CLICK)
        next.last().tap(3, "담기")
        change("장바구니 보기" to 2000, kind = BaeminGuide.Event.CLICK)
        next.last().tap(2, "장바구니 보기")
        window = 8
        cartTitle = true
        change("수량 늘리기" to 900, "한집배달 주문하기" to 2000, kind = BaeminGuide.Event.CLICK)
        next.last().tap(3, "한집배달 주문하기")
        assertEquals(2000f, visible?.target?.top)
        assertTrue(wrong.isEmpty())

        val asks = next.size
        window = 9
        cartTitle = false
        change("가상 결제 화면" to 500, kind = BaeminGuide.Event.CLICK)
        repeat(5) { event(BaeminGuide.Event.CLICK); event(BaeminGuide.Event.WINDOW); advance(5_000) }
        assertEquals("주문하기 뒤에는 묻지 않는다", asks, next.size)
        assertNull(visible)
        assertEquals(BaeminStatus.ORDER_GUIDED, statuses.last())
        assertTrue(notices.isEmpty())
        assertTrue(others.isEmpty())
        assertTrue(timers.isEmpty())

        window = 8
        cartTitle = true
        change("수량 늘리기" to 900, "한집배달 주문하기" to 2000, kind = BaeminGuide.Event.WINDOW)
        assertEquals("장바구니로 돌아오면 이어 간다", asks + 1, next.size)
    }

    @Test fun menuWithoutOptionsGoesStraightToOrderHint() {
        begin(page("수량 1개" to 900, "담기" to 2000))
        advance(1_000)
        next.last().tap(3, "담기")
        assertEquals("고를 것이 없으면 바로 짚는다", 2000f, visible?.target?.top)
        change("장바구니 보기" to 2000, kind = BaeminGuide.Event.CLICK)
        next.last().tap(2, "장바구니 보기")
        window = 8
        change("주문하기" to 2000, kind = BaeminGuide.Event.CLICK)
        next.last().tap(2, "주문하기")
        assertEquals(2000f, visible?.target?.top)
        assertTrue("직접 고르라고 하지 않는다", spoken.none { "직접 골라" in it })
        assertEquals("화면마다 한 번씩만 묻는다", 3, next.size)
        assertTrue(wrong.isEmpty())
        window = 9
        change("가상 결제 화면" to 500, kind = BaeminGuide.Event.CLICK)
        assertEquals(3, next.size)
        assertNull(visible)
    }

    @Test fun serverBlockedCartIsNotAskedAgainByTapping() {
        for (reason in listOf("SOLD_OUT", "CLOSED", "CONDITION_UNMET")) BaeminGuideTest().run {
            begin()
            advance(1_000)
            next.last().reply("STOP") {
                put("reason", "SCREEN_BLOCKED")
                putJsonObject("blocked") { put("reason", reason); put("message", "지금은 주문할 수 없어요") }
            }
            repeat(5) { event(BaeminGuide.Event.CLICK); advance(5_000) }
            assertEquals(1, next.size)
            assertTrue(shown.none { it.target != null })
            assertEquals("지금은 주문할 수 없어요", visible!!.message)
        }
    }

    /** 배민 글자는 가려도 체크 표시가 바뀐 것은 남는다. */
    @Test fun checkMarkSurvivesHiddenLabels() {
        val box = PixelBox(0, 800, 1080, 920)
        val home = PixelBox(20, 50, 400, 120)
        fun read(done: Boolean): MaplessScreen {
            val tree = listOf(BaeminNode(null, PixelBox(0, 0, 1080, 2400)), BaeminNode(0, box, clickable = true, hasLabel = true, picked = done))
            val raw = listOf(null, RawBaeminLabel(box, "담기", null))
            val places = BaeminPlaces().also { it.mask(listOf(RawBaeminLabel(home, null, "우리집, 현재 위치를 변경할 수 있습니다.", true))) }
            return places.forRequest(collectBaeminScreen("s", PixelBox(0, 0, 1080, 2400), tree)!!, tree, raw)!!.toMapless(FOOD, 7)
        }
        assertEquals(mapOf(1 to true), read(true).picks)
        assertEquals(mapOf(1 to false), read(false).picks)
        assertEquals(read(true).elements, read(false).elements)
    }

    @Test fun hiddenCartNoticeGoingAwayAsksAgainEvenWithSameVisibleText() {
        replayHome()
        openCart(inside = listOf("가게 사정으로 잠시 쉬어 갑니다"))
        next.last().tap(2, "주문하기")
        assertNull(visible?.target)
        val before = next.size
        event(BaeminGuide.Event.CLICK)
        advance(5_000)
        assertEquals("그대로면 묻지 않는다", before, next.size)
        // 두 글자 모두 가려서 보내는 내용은 같고, 앱 안의 주문 상태만 달라진다.
        openCart(inside = listOf("가상 콩빵"))
        assertEquals(before + 1, next.size)
        next.last().tap(2, "주문하기")
        assertNotNull("풀리면 안내한다", visible?.target)
    }

    @Test fun ordinaryLabelsDoNotBlockOrder() {
        for (label in listOf("최소주문금액 12,000원", "영업 종료 22:00", "품절 시 요청사항", "3,000원 더 담으면 무료배달")) {
            BaeminGuideTest().run {
                begin(page(label to 900, "주문하기" to 2000))
                advance(1_000)
                next.last().tap(3, "주문하기")
                assertNotNull(label, visible?.target)
            }
        }
    }

    @Test fun soldOutMenuDoesNotBlockOtherButtons() {
        begin(page("품절" to 900, "다른 메뉴" to 1200))
        advance(1_000)
        next.last().tap(3, "다른 메뉴")
        assertNotNull(visible?.target)
    }

    /** [payment]가 null이면 앱이 읽지 않는 화면이다. */
    private fun stopsAfterOrder(paymentWindow: Int, payment: List<BaeminNode>?, first: BaeminGuide.Event) {
        cartTitle = true
        begin(page("수량 늘리기" to 900, "한집배달 주문하기" to 2000))
        advance(1_000)
        next.last().tap(3, "한집배달 주문하기")
        assertEquals(2000f, visible?.target?.top)
        val asks = next.size
        val hints = shown.size
        window = paymentWindow
        nodes = payment
        cartTitle = false
        event(first)
        advance(10_000)
        repeat(5) { for (kind in BaeminGuide.Event.entries) { event(kind); advance(10_000) } }
        assertEquals("추가 요청", asks, next.size)
        assertEquals("추가 강조", hints, shown.size)
        assertNull(visible)
        assertEquals(BaeminStatus.ORDER_GUIDED, statuses.last())
        assertTrue(notices.isEmpty())
        assertTrue(others.isEmpty())
        window = 7
        cartTitle = true
        change("수량 늘리기" to 900, "한집배달 주문하기" to 2000)
        assertEquals("장바구니로 돌아오면 이어 간다", asks + 1, next.size)
        next.last().tap(3, "한집배달 주문하기")
        assertNotNull(visible?.target)
    }

    @Test fun paymentNeverAsksOrHighlightsAfterOrderHint() {
        for (window in listOf(7, 9)) for (first in BaeminGuide.Event.entries) {
            for (payment in listOf(page("가상 결제 화면" to 500), page("가상 결제 수단" to 900, "가상 다음 단계" to 2000), null))
                BaeminGuideTest().stopsAfterOrder(window, payment, first)
        }
    }

    @Test fun paymentThatAlsoHasAnOrderButtonStopsTheGuide() {
        for (first in BaeminGuide.Event.entries) for (top in listOf(2000, 1500)) BaeminGuideTest().run {
            cartTitle = true
            begin(page("수량 늘리기" to 900, "주문하기" to 2000))
            advance(1_000)
            next.last().tap(3, "주문하기")
            val asks = next.size
            val hints = shown.count { it.target != null }
            nodes = page("가상 결제 화면" to 900, "주문하기" to top)
            cartTitle = false
            event(first)
            advance(2_000)
            // 다시 물으면 모의 서버가 결제 화면의 「주문하기」를 가리킨다.
            if (next.size > asks) next.last().tap(3, "주문하기")
            advance(10_000)
            assertEquals("$first 추가 요청", asks, next.size)
            assertEquals("$first 추가 강조", hints, shown.count { it.target != null })
            if (first == BaeminGuide.Event.CLICK || top != 2000) assertNull("$first 기존 테두리", visible)
            cartTitle = true
            change("수량 늘리기" to 900, "주문하기" to 2000, kind = BaeminGuide.Event.CLICK)
            assertEquals("장바구니로 돌아오면 이어 간다", asks + 1, next.size)
        }
    }

    @Test fun paymentReadFromRawLabelsStopsTheGuideAndClearsTheBorder() {
        // 칸 배치까지 같고 글자만 결제로 바뀐 경우다. 누름 알림도 오지 않는다.
        for (kind in listOf(BaeminGuide.Event.CONTENT, BaeminGuide.Event.CLICK)) BaeminGuideTest().run {
            replayHome()
            openCart(inside = listOf("12,000원"))
            next.last().tap(2, "주문하기")
            assertNotNull(visible?.target)
            val asks = next.size
            val hints = shown.count { it.target != null }
            replayRaw = replayRaw!!.map { label ->
                val text = when (label?.text) { "장바구니" -> "가상 결제 화면"; "수량 늘리기" -> "확인"; else -> label?.text }
                label?.let { RawBaeminLabel(it.bounds, text, null) }
            }
            event(kind)
            advance(10_000)
            assertNull("$kind 기존 테두리", visible)
            assertEquals("$kind 추가 요청", asks, next.size)
            assertEquals("$kind 추가 강조", hints, shown.count { it.target != null })
        }
    }

    @Test fun paymentThatAlsoHasQuantityButtonsStopsTheGuide() {
        // 「장바구니」 제목만 사라지고 「수량 늘리기」와 「주문하기」가 남는 가상 결제 화면이다.
        for (kind in BaeminGuide.Event.entries) for (moved in listOf(0, 300)) BaeminGuideTest().run {
            replayHome()
            openCart(inside = listOf("12,000원"))
            next.last().tap(2, "주문하기")
            assertNotNull(visible?.target)
            val asks = next.size
            val hints = shown.count { it.target != null }
            val cart = nodes to replayRaw
            fun PixelBox.down() = PixelBox(left, top + moved, right, bottom + moved)
            nodes = nodes!!.mapIndexed { i, node -> if (i == 0) node else node.copy(bounds = node.bounds.down()) }
            replayRaw = replayRaw!!.map { label ->
                label?.let { RawBaeminLabel(it.bounds.down(), if (it.text == "장바구니") "가상 결제 화면" else it.text, null) }
            }
            event(kind)
            advance(2_000)
            // 다시 물으면 모의 서버가 결제 화면의 「주문하기」를 가리킨다.
            if (next.size > asks) next.last().tap(2, "주문하기")
            advance(10_000)
            assertEquals("$kind $moved 추가 요청", asks, next.size)
            assertEquals("$kind $moved 추가 강조", hints, shown.count { it.target != null })
            assertNull("$kind $moved 기존 테두리", visible)
            assertEquals(BaeminStatus.ORDER_GUIDED, statuses.last())
            nodes = cart.first
            replayRaw = cart.second
            event(BaeminGuide.Event.CLICK)
            advance(2_000)
            assertEquals("장바구니로 돌아오면 이어 간다", asks + 1, next.size)
        }
    }

    @Test fun paymentThatStillShowsTheCartTitleDoesNotSendOrHighlight() {
        for ((label, button) in listOf("주문/결제" to false, "15,000원 결제하기" to true))
            for (kind in BaeminGuide.Event.entries) stopsAtCheckoutWithCartTitle(label, button, kind)
    }

    private fun stopsAtCheckoutWithCartTitle(label: String, button: Boolean, kind: BaeminGuide.Event) {
        BaeminGuideTest().run {
            replayHome()
            openCart(inside = listOf("12,000원"), outside = listOf("총 결제 금액"))
            next.last().tap(2, "주문하기")
            assertNotNull(visible?.target)
            val asks = next.size
            val hints = shown.count { it.target != null }
            val cartNodes = requireNotNull(nodes)
            val cartLabels = requireNotNull(replayRaw)
            val paymentLabel = PixelBox(0, 1100, 1080, 1220)
            nodes = cartNodes + BaeminNode(0, paymentLabel, clickable = button, hasLabel = true, heading = !button)
            replayRaw = cartLabels + RawBaeminLabel(paymentLabel, label, null)

            event(kind)
            advance(2_000)
            if (next.size > asks) next.last().tap(2, "주문하기")
            advance(3_000)

            assertEquals("$kind $label 결제 화면 추가 요청", asks, next.size)
            assertEquals("$kind $label 결제 화면 추가 강조", hints, shown.count { it.target != null })
            assertNull("$kind $label 기존 테두리", visible)
            assertEquals(BaeminStatus.ORDER_GUIDED, statuses.last())

            nodes = cartNodes
            replayRaw = cartLabels
            event(BaeminGuide.Event.CONTENT)
            advance(2_000)
            assertEquals("$kind $label 장바구니로 돌아오면 다시 묻는다", asks + 1, next.size)
        }
    }

    @Test fun cartTitleWithCountKeepsGuidingAfterOrderHint() {
        for (title in listOf("장바구니 1", "장바구니(2)", "장바구니 3개", " 장바구니 ")) BaeminGuideTest().run {
            replayHome()
            fun cart(price: String) {
                openCart(inside = listOf(price))
                replayRaw = replayRaw!!.map { if (it?.text == "장바구니") RawBaeminLabel(it.bounds, title, null) else it }
                event(BaeminGuide.Event.CLICK)
                advance(2_000)
            }
            cart("12,000원")
            next.last().tap(2, "주문하기")
            assertNotNull("$title 첫 안내", visible?.target)
            val asks = next.size
            replayRaw = replayRaw!!.map { if (it?.text == "12,000원") RawBaeminLabel(it.bounds, "24,000원", null) else it }
            event(BaeminGuide.Event.CLICK)
            advance(2_000)
            assertEquals("$title 수량을 바꾼 뒤", asks + 1, next.size)
            next.last().tap(2, "주문하기")
            assertNotNull("$title 이어진 안내", visible?.target)
        }
    }

    @Test fun unknownSentenceInsideButtonsHoldsTheOrderHint() {
        for (label in listOf("지금은 받지 않아요", "오늘은 어렵습니다", "라이더가 없음", "브레이크타임", "임시 휴점", "주문 폭주", "시스템 점검 중", "포장만 됩니다",
            "주문을 받지 않는 시간", "주문 안 받음", "배달원 배정 지연", "오픈 전", "잠시 쉼", "주문하지 마요")) BaeminGuideTest().run {
            replayHome()
            val hints = shown.count { it.target != null }
            openCart(inside = listOf("가상 콩빵", label))
            val body = next.last().body.toString()
            assertFalse(label, label in body)
            assertFalse("콩빵" in body)
            next.last().tap(2, "주문하기")
            assertEquals("$label 강조", hints, shown.count { it.target != null })
            assertTrue(label, visible!!.message.startsWith("주문할 수 있는지 확인하지 못했어요"))
        }
    }

    @Test fun doneBeforeOrderingIsRecordedAsMisjudgedAndNeverAnnounced() {
        begin(page("수량 늘리기" to 900, "주문하기" to 2000))
        advance(1_000)
        next.single().reply("DONE") { put("say", "주문이 끝났어요") }
        assertEquals(listOf(BaeminMisjudge.DONE_BEFORE_ORDER), wrong)
        assertEquals(listOf(BaeminNotice.FAILED), notices)
        assertTrue("완료로 넘기지 않는다", others.isEmpty())
        assertTrue("완료라고 말하지 않는다", spoken.none { "끝났" in it })
        advance(60_000)
        assertEquals(1, next.size)
    }

    @Test fun userCancelBeforeOrderingStillEnds() {
        begin(page("수량 늘리기" to 900, "주문하기" to 2000))
        advance(1_000)
        next.last().reply("DONE") { put("reason", "USER_CANCELLED") }
        assertTrue(wrong.isEmpty())
        assertEquals(1, others.size)
        assertNull(visible)
    }

    @Test fun resumeKeepsStoppedOnPaymentButChangedRequestGuidesAgain() {
        for (paymentWindow in listOf(7, 9)) for (fresh in listOf(false, true)) BaeminGuideTest().run {
            begin()
            advance(1_000)
            next.last().tap(2, "주문하기")
            window = paymentWindow
            change("가상 다음 화면" to 500, kind = BaeminGuide.Event.CLICK)
            session.interrupt()
            guide.stop()
            assertTrue(session.resume())
            guide.start(fresh)
            advance(5_000)
            assertEquals("요청을 바꿨을 때만 다시 묻는다", if (fresh) 2 else 1, next.size)
        }
    }

    @Test fun quantityChangeInCartStillContinuesAfterOrderHint() {
        cartTitle = true
        begin(page("수량 1개" to 900, "주문하기" to 2000, "수량 늘리기" to 1200))
        advance(1_000)
        next.last().tap(3, "주문하기")
        change("수량 2개" to 900, "주문하기" to 2000, "수량 늘리기" to 1200, kind = BaeminGuide.Event.CLICK)
        assertEquals(2, next.size)
        next.last().tap(3, "주문하기")
        assertNotNull(visible?.target)
    }

    @Test fun stoppedGuideIgnoresEverything() {
        begin()
        advance(1_000)
        guide.stop()
        next.single().tap(2, "주문하기")
        for (kind in BaeminGuide.Event.entries) event(kind)
        guide.leave()
        guide.menuOpened()
        guide.halt()
        advance(60_000)
        assertNull(visible)
        assertTrue(shown.isEmpty())
        assertEquals(1, next.size)
    }

    @Test fun cancelledGuideNeverSpeaksOrShowsALateAnswer() {
        val answers = mapOf<String, Sent.() -> Unit>(
            "강조" to { tap(2, "주문하기") },
            "직접 고르기" to { pick() },
            "멈춤" to { reply("STOP") { put("reason", "AI_LIMIT"); put("say", "멈춤") } },
        )
        for ((name, answer) in answers) BaeminGuideTest().run {
            begin()
            advance(1_000)
            val late = next.single()
            closeLikeApp()
            assertTrue(name, late.cancelled)
            late.answer()
            advance(60_000)
            assertTrue("$name: 음성 0건", spoken.isEmpty())
            assertTrue("$name: 표시 0건", shown.isEmpty())
            assertTrue(name, others.isEmpty())
            assertTrue(name, results.none { it is GuideAction.Highlight })
            assertEquals(name, 1, next.size)
        }
    }

    @Test fun unsupportedStartKeepsNothingFromTheClosedGuide() {
        for (support in listOf("SUPPORTED", "EXCLUDED", "BLOCKED", "NOT_YET")) BaeminGuideTest().run {
            begin()
            advance(1_000)
            val old = next.single()
            old.tap(2, "주문하기")
            assertNotNull(support, visible?.target)
            val said = spoken.toList()
            closeLikeApp()
            assertNull("$support: 끝내면 옛 테두리가 없다", visible)

            val fresh = GuideSession(
                GuideTransport.Connection.create("https://example.test", "a.b.c")!!,
                { request, callback ->
                    Sent(request, callback).also { sent += it }.let { item -> Cancelable { item.cancelled = true } }
                },
                timer, { _, _ -> }, {}, {}, {},
            )
            assertTrue(fresh.guideIntent("다른 가상 요청", GuideInput.TEXT, supportedPackages))
            sent.last().reply("OPEN_APP") {
                putJsonObject("app") { put("package", FOOD) }
                putJsonObject("goal") { put("package", FOOD); put("task", "order_food") }
            }
            val decisions = mutableListOf<AppSupport>()
            assertTrue(fresh.checkSupport { decisions += it })
            sent.last().callback(Result.success(buildJsonObject {
                put("package", FOOD); put("category", JsonNull); put("support", support); put("reason", "이유")
            }.toString()))
            assertNotEquals(support, AppSupport.Learning, decisions.single())

            // 새 요청이 거절된 뒤에 옛 안내의 답과 화면 신호가 늦게 와도 되살아나지 않는다.
            nodes = page("담기" to 1500)
            old.tap(2, "주문하기")
            for (kind in BaeminGuide.Event.entries) event(kind)
            advance(60_000)
            val screen = requireNotNull(source.read("새 화면"))
            assertFalse(support, fresh.guideNextWithoutMap(screen, env) { fail("답을 받을 요청이 없어야 한다") })
            assertNull("$support: 옛 테두리", visible)
            assertEquals("$support: 옛 음성", said, spoken)
            assertEquals("$support: 다음 안내 요청", 1, next.size)
        }
    }

    /** 앱의 closeGuide와 같은 순서로 배민 안내를 끝낸다. */
    private fun closeLikeApp() {
        guide.stop()
        display.close()
        speech.cancel()
        session.guideEnd()
    }

    private companion object {
        const val FOOD = "com.sampleapp"
        const val REPLAY_MENU_BUTTON = 3
    }
}
