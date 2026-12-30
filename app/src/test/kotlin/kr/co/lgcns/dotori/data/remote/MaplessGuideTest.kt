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
import kr.co.lgcns.dotori.perception.privacy.BaeminMenuEvidence
import kr.co.lgcns.dotori.perception.privacy.BaeminPlaces
import kr.co.lgcns.dotori.perception.privacy.PrivacyGuard
import kr.co.lgcns.dotori.perception.privacy.RawBaeminLabel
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

    /** 3.3.2.1 가림표(12/29)의 다섯 항목. 화면 해석부터 실제로 보내는 요청 본문까지 거친 뒤 원문을 센다. */
    @Test fun noVirtualPersonalValueIsLeftInTheSentRequest() {
        val guide = ", 현재 위치를 변경할 수 있습니다."
        val samples = listOf("도로명 주소" to "가상로 12", "동·호수" to "101동 1203호", "전화번호" to "010-0000-0000",
            "아파트명 단독" to "가상아파트", "배달지 별명" to "우리집")
        val kept = listOf("우리집 떡볶이", "가상아파트상가점", "담기")
        val raws = samples.map { it.second } + samples.map { it.second + guide } + kept
        val nodes = listOf(BaeminNode(null, PixelBox(0, 0, 1080, 2400), clickable = false, hasLabel = false, enabled = true, visible = true)) +
            raws.mapIndexed { i, raw ->
                BaeminNode(0, PixelBox(0, 100 + i * 150, 1080, 200 + i * 150), clickable = true, hasLabel = true, enabled = true,
                    visible = true, label = if (i % 2 == 0) BaeminLabel(maskBaeminLabel(raw), null) else BaeminLabel(null, maskBaeminLabel(raw)))
            }
        val read = requireNotNull(collectBaeminScreen("snap-1", PixelBox(0, 0, 1080, 2400), nodes))
        learning()
        assertTrue(ask(read.toMapless(FOOD, 1)))
        val elements = sent.last().body.getValue("screen").jsonObject.getValue("elements").jsonArray.map { it.jsonObject }
        val labels = elements.mapNotNull { (it["text"] ?: it["desc"])?.jsonPrimitive?.content }
        assertEquals("모든 칸이 요청에 들어 있다", raws.size, labels.size)
        for ((name, raw) in samples) assertEquals("$name 원문 잔류", 0, labels.count { raw in it && it !in kept })
        assertEquals("메뉴와 가게 이름은 남는다", kept, labels.takeLast(kept.size))
        assertTrue("이미지는 보내지 않는다", "image" !in sent.last().body.toString().lowercase())
    }

    /** 홈을 읽은 뒤 다른 화면에서, 나뉜 이름과 별명이 실제로 보내는 요청 본문에 남는 건수를 센다. */
    @Test fun noPieceOfThePlaceIsLeftInTheSentRequest() {
        class Case(val name: String, val home: String, val pieces: List<String>, val secret: List<String>, val row: Boolean = false)
        val cases = listOf(
            Case("한 줄", "우리집", listOf("가상 별빛 아파트"), listOf("가상", "별빛")),
            Case("한 칸 두 줄", "우리집", listOf("가상\n별빛 아파트"), listOf("가상", "별빛")),
            Case("위아래 두 칸", "우리집", listOf("가상", "별빛 아파트"), listOf("가상", "별빛")),
            Case("옆 두 칸", "우리집", listOf("가상", "별빛 아파트"), listOf("가상", "별빛"), row = true),
            Case("옆 세 칸", "우리집", listOf("가상", "별빛", "아파트"), listOf("가상", "별빛"), row = true),
            Case("유형 없는 단지명", "가상별빛마을", listOf("가상별빛마을"), listOf("가상", "별빛")),
            Case("유형 없는 단지명 두 칸", "가상 별빛 3단지", listOf("가상", "별빛 3단지"), listOf("가상", "별빛"), row = true),
            Case("임의 별명", "나만의 아지트", listOf("나만의 아지트"), listOf("나만의", "아지트")),
            Case("동·호수 두 칸", "우리집", listOf("101동", "1203호"), listOf("101동", "1203호"), row = true),
            Case("도로명 두 칸", "우리집", listOf("가상로", "12"), listOf("가상로"), row = true),
        )
        learning()
        val whole = PixelBox(0, 0, 1080, 2400)
        fun box(top: Int, column: Int = 0, width: Int = 1080) = PixelBox(column * 300, top, column * 300 + width, top + 60)
        var before = 0
        var after = 0
        for (case in cases) for (desc in listOf(false, true)) {
            fun raw(value: String, box: PixelBox) =
                if (desc) RawBaeminLabel(box, null, value) else RawBaeminLabel(box, value, null)
            val places = BaeminPlaces()
            assertNotNull(places.mask(listOf(raw(case.home + ", 현재 위치를 변경할 수 있습니다.", box(0)))))
            val raws = listOf(null) + case.pieces.mapIndexed { i, piece ->
                raw(piece, if (case.row) box(300, i, 280) else box(300 + i * 70))
            } + raw("커피콩빵 담기", box(1500))
            fun left(labels: List<BaeminLabel?>): Int {
                val nodes = listOf(BaeminNode(null, whole)) + raws.drop(1).mapIndexed { i, item ->
                    BaeminNode(0, item!!.bounds, clickable = true, hasLabel = true, label = labels[i + 1])
                }
                val count = sent.size
                assertTrue(case.name, ask(requireNotNull(collectBaeminScreen("snap-1", whole, nodes)).toMapless(FOOD, 1)))
                assertEquals(count + 1, sent.size)
                val body = sent.last().body.toString()
                assertTrue("메뉴는 남는다", "커피콩빵 담기" in body)
                sent.last().guide(idx = nodes.lastIndex, text = "커피콩빵 담기")
                return if (case.secret.any { it in body }) 1 else 0
            }
            before += left(raws.map { it?.let { item -> BaeminLabel(maskBaeminLabel(item.text), maskBaeminLabel(item.desc)) } })
            val now = left(requireNotNull(places.mask(raws)))
            assertEquals("${case.name} 설명글=$desc", 0, now)
            after += now
        }
        println("배달지 누락: 시험 ${cases.size * 2}건, 글자 하나씩 볼 때 ${before}건, 화면을 함께 볼 때 ${after}건")
        assertTrue("시험이 누락을 잡아낼 수 있다", before > 0)
    }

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

    @Test fun ambiguousPlaceStopsNextAndAddressBesideMenuKeepsBothMenuFields() {
        data class Case(val labels: List<Pair<Int, String>>, val fragments: List<String>, val sends: Boolean)
        val cases = listOf(
            Case(listOf(140 to "가상 별빛\n아파트"), listOf("가상", "별빛", "아파트"), true),
            Case(listOf(140 to "가상", 210 to "별빛 아파트"), listOf("가상", "별빛", "아파트"), true),
            Case(listOf(140 to "가상", 540 to "별빛 아파트"), listOf("가상", "별빛", "아파트"), false),
            Case(listOf(140 to "가상푸른마루"), listOf("가상푸른마루"), false),
            Case(listOf(140 to "가상노을쉼터"), listOf("가상노을쉼터"), false),
            Case(listOf(140 to "가상 별빛 아파트"), listOf("가상", "별빛", "아파트"), true),
        )
        val viewport = PixelBox(0, 0, 1080, 2400)
        learning()
        for ((index, case) in cases.withIndex()) for (description in listOf(false, true)) {
            fun raw(top: Int, value: String, bottom: Int = top + 60) = PixelBox(20, top, 250, bottom).let {
                if (description) RawBaeminLabel(it, null, value) else RawBaeminLabel(it, value, null)
            }
            val places = BaeminPlaces()
            assertNotNull(places.mask(listOf(raw(20, "우리집, 현재 위치를 변경할 수 있습니다."))))
            val menuTop = if (index == cases.lastIndex) 210 else 1100
            val address = case.labels.map { (top, value) -> raw(top, value) }
            val menu = raw(menuTop, "커피콩빵")
            val price = raw(menuTop + 70, "2,500원")
            val section = address.size + 1
            val button = section + 2
            val heading = raw(menuTop - 60, "메뉴")
            val nodes = listOf(BaeminNode(null, viewport)) +
                address.map { BaeminNode(0, it.bounds, clickable = true, hasLabel = true) } +
                listOf(
                    BaeminNode(0, PixelBox(0, menuTop - 60, 270, menuTop + 140)),
                    BaeminNode(section, heading.bounds, hasLabel = true, heading = true),
                    BaeminNode(section, PixelBox(0, menuTop, 270, menuTop + 140), clickable = true),
                    BaeminNode(button, menu.bounds, hasLabel = true),
                    BaeminNode(button, price.bounds, hasLabel = true),
                )
            val raws = listOf(null) + address + listOf(null, heading, null, menu, price)
            val screen = requireNotNull(collectBaeminScreen("snap-1", viewport, nodes))
            val safe = places.forRequest(screen, nodes, raws)
            val count = nextCount()
            val context = "표본=$index 접근성 설명=$description"
            val requested = safe?.let { ask(it.toMapless(FOOD, 1)) } ?: false
            assertEquals(context, case.sends, requested)
            if (!case.sends) {
                assertNull(context, safe)
                assertEquals(context, count, nextCount())
                continue
            }
            assertEquals(context, count + 1, nextCount())
            val elements = sent.last().body.getValue("screen").jsonObject.getValue("elements").jsonArray
                .map { it.jsonObject }
            val fields = elements.flatMap { listOfNotNull(it["text"], it["desc"]) }.map { it.jsonPrimitive.content }
            val menuField = if (description) "desc" else "text"
            assertTrue(context, case.fragments.none { fragment -> fields.any { fragment in it } })
            assertEquals(context, "커피콩빵", elements.single { it["idx"]?.jsonPrimitive?.int == button + 1 }
                .getValue(menuField).jsonPrimitive.content)
            assertTrue(context, "2,500원" in fields)
            sent.last().guide(idx = button, text = "커피콩빵")
            if (index == 0) {
                val mixed = raws.toMutableList()
                mixed[button + 1] = RawBaeminLabel(menu.bounds, "커피콩빵", "가상노을쉼터")
                assertNull("메뉴 글자와 다른 설명을 메뉴로 승인하지 않는다", places.forRequest(screen, nodes, mixed))
            }
        }
    }

    @Test fun priceAndActionRequireAMenuSectionAndNeverOverrideAPlace() {
        val viewport = PixelBox(0, 0, 1080, 2400)
        val group = PixelBox(20, 330, 900, 760)
        val heading = PixelBox(40, 350, 250, 410)
        val card = PixelBox(20, 420, 900, 760)
        val name = PixelBox(40, 450, 400, 510)
        val proof = PixelBox(40, 540, 350, 610)
        val address = PixelBox(500, 350, 820, 410)
        for (price in listOf(true, false)) for (description in listOf(false, true)) {
            for (case in listOf("미확인 카드", "메뉴 영역의 배달지", "메뉴 영역의 주소 형제", "정상 메뉴")) MaplessGuideTest().run {
                fun label(bounds: PixelBox, value: String, place: Boolean = false) = if (description) {
                    RawBaeminLabel(bounds, null, value, place)
                } else {
                    RawBaeminLabel(bounds, value, null, place)
                }
                val trusted = case != "미확인 카드"
                val normal = case == "정상 메뉴"
                val addressSibling = case == "메뉴 영역의 주소 형제"
                val value = if (normal) "커피콩빵" else "가상노을쉼터"
                val context = "$case 가격=$price 접근성 설명=$description"
                learning()
                val places = BaeminPlaces()
                assertNotNull(places.mask(listOf(label(heading, "우리집, 현재 위치를 변경할 수 있습니다."))))
                val nodes = listOf(
                    BaeminNode(null, viewport),
                    BaeminNode(0, group),
                    BaeminNode(1, heading, hasLabel = trusted, heading = trusted),
                    BaeminNode(1, card, clickable = true),
                    BaeminNode(3, name, hasLabel = true),
                    BaeminNode(3, proof, clickable = !price, hasLabel = true),
                    BaeminNode(1, address, hasLabel = addressSibling),
                )
                val raws = listOf(null, null, if (trusted) label(heading, "메뉴") else null, null,
                    label(name, value, place = case == "메뉴 영역의 배달지"), label(proof, if (price) "2,500원" else "담기"),
                    if (addressSibling) label(address, "가상 별빛 아파트") else null)
                val screen = requireNotNull(collectBaeminScreen("snap-1", viewport, nodes))
                val before = nextCount()
                val requested = places.forRequest(screen, nodes, raws)?.let { ask(it.toMapless(FOOD, 1)) } ?: false
                assertEquals(context, trusted, requested)
                assertEquals(context, before + if (trusted) 1 else 0, nextCount())
                if (requested) {
                    val fields = sent.last().body.getValue("screen").jsonObject.getValue("elements").jsonArray
                        .map { it.jsonObject }.flatMap { listOfNotNull(it["text"], it["desc"]) }
                        .map { it.jsonPrimitive.content }
                    assertEquals(context, normal, fields.any { value in it })
                    if (!normal) assertTrue(context, "[가림]" in fields)
                }
            }
        }
    }

    @Test fun actualStyleMenuCollectionKeepsNamesAndMasksUnverifiedLabels() {
        val viewport = PixelBox(0, 0, 1080, 2400)
        val collection = PixelBox(0, 200, 1080, 1000)
        val category = PixelBox(20, 220, 250, 270)
        val rows = listOf(PixelBox(0, 350, 900, 500), PixelBox(0, 560, 900, 710))
        val unknown = PixelBox(0, 1150, 600, 1210)
        val nodes = mutableListOf(BaeminNode(null, viewport), BaeminNode(0, collection, scrollingCollection = true),
            BaeminNode(1, category, hasLabel = true, textView = true))
        val raw = mutableListOf(null, null, RawBaeminLabel(category, "추천메뉴", null))
        rows.forEachIndexed { offset, bounds ->
            val card = nodes.size
            val title = PixelBox(20, bounds.top + 10, 350, bounds.top + 60)
            val cart = PixelBox(500, bounds.top + 70, 750, bounds.top + 120)
            val mark = PixelBox(380, bounds.top + 10, 490, bounds.top + 50)
            nodes += BaeminNode(1, bounds, clickable = true)
            nodes += BaeminNode(card, bounds)
            nodes += BaeminNode(card + 1, PixelBox(0, bounds.top, 500, bounds.top + 70))
            nodes += BaeminNode(card + 2, mark)
            nodes += BaeminNode(card + 3, mark, hasLabel = true, textView = true)
            nodes += BaeminNode(card + 2, title, hasLabel = true, textView = true)
            nodes += BaeminNode(card + 1, cart, clickable = true, hasLabel = true)
            raw += listOf(null, null, null, null, RawBaeminLabel(mark, "가상 장식 문구", null),
                RawBaeminLabel(title, "가상 상품 $offset", null),
                RawBaeminLabel(cart, null, "장바구니 담기, 가상 버튼 설명"))
        }
        nodes += BaeminNode(0, unknown, clickable = true, hasLabel = true)
        raw += RawBaeminLabel(unknown, "가상노을쉼터", "가상푸른마루")
        val places = BaeminPlaces()
        assertNotNull(places.mask(listOf(RawBaeminLabel(category, "우리집, 현재 위치를 변경할 수 있습니다.", null))))
        val screen = requireNotNull(collectBaeminScreen("snap-1", viewport, nodes))
        val safe = requireNotNull(places.forRequest(screen, nodes, raw))
        learning()
        assertTrue(ask(safe.toMapless(FOOD, 1)))
        val json = sent.last().body.toString()
        assertTrue("가상 상품 0" in json && "가상 상품 1" in json)
        assertFalse("가상노을쉼터" in json || "가상푸른마루" in json)
        assertFalse("가상 버튼 설명" in json)
        assertFalse("가상 장식 문구" in json)
        val address = raw.toMutableList().apply { this[4] = RawBaeminLabel(rows.first(), "가상 별빛 아파트", "가상노을쉼터", true) }
        assertNull("배달지 단서가 있는 영역을 메뉴 목록으로 인정하지 않는다", places.forRequest(screen, nodes, address))
    }

    @Test fun actualStyleMenuDetailKeepsTitleAsNonClickableContext() {
        val viewport = PixelBox(0, 0, 1080, 2400)
        val collection = PixelBox(0, 100, 1080, 1800)
        val photo = PixelBox(0, 120, 1080, 510)
        val note = PixelBox(20, 520, 400, 570)
        val titleBlock = PixelBox(0, 580, 900, 680)
        val title = PixelBox(20, 590, 480, 650)
        val quantity = PixelBox(20, 700, 300, 750)
        val action = PixelBox(0, 1900, 1080, 2000)
        val nodes = listOf(BaeminNode(null, viewport), BaeminNode(0, collection, scrollingCollection = true),
            BaeminNode(1, photo, clickable = true), BaeminNode(2, photo, hasLabel = true),
            BaeminNode(1, note, hasLabel = true, textView = true), BaeminNode(1, titleBlock),
            BaeminNode(5, title, hasLabel = true, textView = true), BaeminNode(1, quantity, hasLabel = true),
            BaeminNode(0, action, clickable = true, hasLabel = true))
        val raw = listOf(null, null, null, RawBaeminLabel(photo, null, "메뉴 사진"), RawBaeminLabel(note, "가상 추가 정보", null),
            null, RawBaeminLabel(title, "가상 상품", null), RawBaeminLabel(quantity, "수량", null), RawBaeminLabel(action, "담기", null))
        val evidence = BaeminMenuEvidence.read(nodes, raw)
        assertEquals(6, evidence.detailTitle)
        val places = BaeminPlaces()
        assertNotNull(places.mask(listOf(RawBaeminLabel(note, "우리집, 현재 위치를 변경할 수 있습니다.", null))))
        val screen = requireNotNull(collectBaeminScreen("snap-1", viewport, nodes, menuTitle = evidence.detailTitle))
        val safe = requireNotNull(places.forRequest(screen, nodes, raw, evidence)).toMapless(FOOD, 1)
        val sentTitle = safe.elements.single { it.text == "가상 상품" }
        assertFalse(sentTitle.clickable)
        assertNull(sentTitle.parentIdx)
        learning()
        assertTrue(ask(safe))
        assertTrue("가상 상품" in sent.last().body.toString())
        assertFalse("가상 추가 정보" in sent.last().body.toString())
    }

    @Test fun homeSendsOnlySearchAndDropsItsHintAndAllDeliveryFields() {
        val viewport = PixelBox(0, 0, 1080, 2400)
        val place = PixelBox(30, 100, 490, 190)
        val search = PixelBox(35, 240, 1050, 370)
        val marker = PixelBox(60, 260, 720, 340)
        val other = PixelBox(40, 450, 900, 550)
        val address = "가상로 23"
        val alias = "가상노을쉼터"
        val nodes = listOf(
            BaeminNode(null, viewport), BaeminNode(0, place, clickable = true, hasLabel = true),
            BaeminNode(0, search, clickable = true), BaeminNode(2, search, clickable = true),
            BaeminNode(3, marker, hasLabel = true), BaeminNode(0, other, clickable = true, hasLabel = true),
        )
        val raw = listOf(null, RawBaeminLabel(place, address, "$alias, 현재 위치를 변경할 수 있습니다.", true),
            null, null, RawBaeminLabel(marker, null, "검색 버튼, $alias $address 추천어"),
            RawBaeminLabel(other, "$alias ${address}의 다른 후보", "검색"))
        val screen = requireNotNull(collectBaeminScreen("home-search", viewport, nodes))
        val places = BaeminPlaces()
        val safe = requireNotNull(places.forRequest(screen, nodes, raw)).toMapless(FOOD, 1)
        assertTrue(places.knowsPlace)
        assertEquals(listOf(3), safe.elements.map { it.idx })
        assertEquals("검색 버튼", safe.elements.single().text)
        assertTrue(place in requireNotNull(safe.localAvoid))
        learning()
        assertTrue(ask(safe))
        val json = sent.last().body.toString()
        assertFalse(alias in json || address in json || "추천어" in json)
        val uncertain = raw.toMutableList().apply { this[4] = null; this[5] = RawBaeminLabel(other, alias, null) }
        assertNull(places.forRequest(screen, nodes, uncertain))
        val ambiguous = raw.toMutableList().apply { this[5] = RawBaeminLabel(other, "검색 버튼", null) }
        assertNull(places.forRequest(screen, nodes, ambiguous))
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

    @Test fun clarifyChoiceAndMenuClickUseSeparateRecordsInTheSameSession() {
        val foodChoice = "배민 주문 확인"
        assertTrue(session.guideIntent("가상 주문", GuideInput.TEXT, supportedPackages))
        sent.last().reply("ASK") {
            put("reason", "CLARIFY_LIMIT")
            putJsonObject("ask") {
                put("type", "QUESTION")
                put("text", "눌러서 골라 주세요")
                putJsonArray("options") { add(foodChoice); add("배민 주문 취소") }
            }
        }
        assertEquals(listOf(foodChoice, "배민 주문 취소"), session.pickOptions)
        assertFalse(session.guideIntent(foodChoice, GuideInput.TEXT, supportedPackages))
        assertTrue(session.guideIntent(foodChoice, GuideInput.BUTTON, supportedPackages))
        assertFalse(session.guideIntent(foodChoice, GuideInput.BUTTON, supportedPackages))
        assertEquals(2, sent.size)
        assertTrue(clickLogs.isEmpty())
        sent.last().reply("OPEN_APP") {
            putJsonObject("app") { put("package", FOOD) }
            putJsonObject("goal") { put("package", FOOD); put("task", "order_food") }
        }
        assertTrue(check())
        sent.last().support("LEARNING")
        assertTrue(ask())
        val firstTrace = "0123456789abcdef"
        sent.last().reply("WAIT", firstTrace) { put("reason", "AI_PENDING"); put("retryAfterMs", 300) }
        tick!!()
        sent.last().guide(idx = 2, traceId = "1111222233334444")

        clicks.clicked(1, clickedAt, menu.elements[1].bounds, null)
        val recorded = Json.parseToJsonElement(clickLogs.single()).jsonObject
        assertEquals(JsonPrimitive(firstTrace), recorded["trace_id"])
        assertEquals(JsonPrimitive(1), recorded["tapped_idx"])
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

    @Test fun popupMembershipIsSentAsReadAndUnknownIsOmitted() {
        learning()
        assertTrue(ask(screen(
            button(1, "닫기", 200).copy(isPopup = true),
            button(2, "담기", 400).copy(isPopup = false),
            button(3, "모름", 600),
        )))
        val items = sent.last().body.getValue("screen").jsonObject.getValue("elements").jsonArray.map { it.jsonObject }
        assertEquals(listOf(JsonPrimitive(true), JsonPrimitive(false), null), items.map { it["isPopup"] })
    }

    @Test fun baeminPopupMembershipReachesRequestElements() {
        fun label(text: String) = BaeminLabel(text, null)
        val read = checkNotNull(collectBaeminScreen("snap-1", PixelBox(0, 0, 1080, 2400), listOf(
            BaeminNode(null, PixelBox(0, 0, 1080, 2400)),
            BaeminNode(0, PixelBox(0, 200, 1080, 400), clickable = true, hasLabel = true,
                requiredOptionLabel = true, label = label("필수 선택")),
        ), attachedBottomWindow = true))
        assertEquals(listOf<Boolean?>(true), read.toMapless(FOOD, 1).elements.map { it.isPopup })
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
