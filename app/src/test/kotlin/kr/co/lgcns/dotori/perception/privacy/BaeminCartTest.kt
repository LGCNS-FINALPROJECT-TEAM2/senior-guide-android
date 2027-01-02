package kr.co.lgcns.dotori.perception.privacy

import kr.co.lgcns.dotori.data.remote.MaplessScreen
import kr.co.lgcns.dotori.data.remote.toMapless
import kr.co.lgcns.dotori.perception.bounds.PixelBox
import kr.co.lgcns.dotori.perception.parser.BaeminNode
import kr.co.lgcns.dotori.perception.parser.collectBaeminScreen
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** 장바구니 화면의 전송 여부와 가림. 구조와 글자는 모두 가상이고 실제 장바구니는 확인하지 않았다. */
class BaeminCartTest {
    private val whole = PixelBox(0, 0, 1080, 2400)

    /** [button]이 false면 버튼 밖에 혼자 있는 글자다. [inside]는 바로 앞 버튼 안의 글자다. */
    private class Row(val text: String?, val desc: String? = null, val button: Boolean = true, val enabled: Boolean = true, val inside: Boolean = false)
    private fun outside(text: String) = Row(text, button = false)
    private val cart = arrayOf(outside("장바구니"), Row("수량 늘리기"), Row("12,000원"))

    private fun send(vararg rows: Row, home: String? = "나만의 아지트"): MaplessScreen? {
        val places = BaeminPlaces()
        if (home != null) places.mask(listOf(RawBaeminLabel(PixelBox(0, 0, 400, 50), null, "$home, 현재 위치를 변경할 수 있습니다.", true)))
        val boxes = rows.indices.map { (if (rows[it].inside) it - 1 else it).let { row -> PixelBox(0, 100 + row * 200, 1080, 180 + row * 200) } }
        val nodes = listOf(BaeminNode(null, whole)) + rows.mapIndexed { i, row ->
            BaeminNode(if (row.inside) i else 0, boxes[i], clickable = row.button, hasLabel = true, enabled = row.enabled,
                soldOutLabel = listOfNotNull(row.text, row.desc).any(BaeminPlaces::isSoldOut))
        }
        val raw = listOf(null) + rows.mapIndexed { i, row -> RawBaeminLabel(boxes[i], row.text, row.desc) }
        val read = collectBaeminScreen("cart", whole, nodes) ?: return null
        return places.forRequest(read, nodes, raw)?.toMapless("com.sampleapp", 1)
    }

    private fun MaplessScreen.words() = elements.flatMap { listOfNotNull(it.text, it.desc) }
    private fun MaplessScreen.json() = requireNotNull(payload(1080, 2400)).toString()

    @Test fun cartIsSentWithoutTheMenuName() {
        for (order in listOf("주문하기", "한집배달 주문하기", "알뜰배달 주문하기", "가게배달 주문하기", "포장 주문하기")) {
            val sent = requireNotNull(send(*cart, Row("가상 콩빵"), Row(order))) { order }
            assertEquals(listOf("수량 늘리기", "12,000원", HIDDEN, order), sent.words())
            assertFalse("콩빵" in sent.json())
        }
    }

    @Test fun shortOrderAmountStaysReadable() {
        for (label in listOf("7,800원 더 담으면 주문 가능", "7,800원 더 담으면 주문할 수 있어요", "최소 주문 금액 미달"))
            assertTrue(label, label in requireNotNull(send(*cart, Row(label), Row("주문하기"))) { label }.words())
    }

    @Test fun addressAndPlaceNameNeverLeaveTheCart() {
        val secrets = listOf("나만의 아지트", "아지트", "처음 보는 별명", "가상로 12", "가상 별빛 아파트", "101동 1203호",
            "가상 별빛", "나만의 아지트로 배달", "처음 보는 별명 품절", "처음 보는 별명 주문하기", "처음 보는 별명 7,800원 더 담으면 주문 가능")
        for (secret in secrets) for (row in listOf(Row(secret), Row(null, secret), Row("12,000원", secret), outside(secret))) {
            val json = requireNotNull(send(*cart, row, Row("주문하기"))) { secret }.json()
            for (part in listOf("아지트", "별명", "가상", "별빛", "101", "1203", "처음"))
                assertFalse("$secret 에서 $part 잔류", part in json)
        }
    }

    @Test fun screensWithoutCartEvidenceAreStillHeld() {
        assertNull("장바구니라는 근거가 없다", send(Row("가상 콩빵"), Row("12,000원"), Row("주문하기")))
        assertNull("다른 버튼 안의 「장바구니」는 제목이 아니다", send(Row(null), Row("장바구니", button = false, inside = true),
            Row("가상 콩빵"), Row("주문하기")))
        assertNull("주문 버튼이 없다", send(*cart, Row("가상 콩빵")))
        assertNull("주문 버튼이 둘이다", send(*cart, Row("가상 콩빵"), Row("주문하기"), Row("포장 주문하기")))
        assertNull("주문하기가 버튼이 아니다", send(*cart, Row("가상 콩빵"), outside("주문하기")))
        assertNull("홈의 배달지를 아직 모른다", send(*cart, Row("주문하기"), home = null))
    }

    @Test fun soldOutOutsideButtonsIsReadButCannotBeTapped() {
        for (label in listOf("품절", "품절된 메뉴가 있어요", "가상 콩빵 품절")) {
            val sent = requireNotNull(send(*cart, outside(label), Row("주문하기"))) { label }
            val item = sent.elements.single { it.text == "품절" }
            assertFalse(item.canTap)
            assertNull(item.parentIdx)
            assertNotNull(sent.payload(1080, 2400))
        }
    }

    @Test fun soldOutDoesNotOpenOtherScreens() {
        val sent = requireNotNull(send(outside("처음 보는 별명 품절"), Row("담기")))
        assertEquals(listOf("품절", "담기"), sent.words())
        assertNull("버튼 안의 모르는 이름은 품절이 붙어도 보류", send(Row("처음 보는 별명 품절"), Row("담기")))
        assertNull("품절과 상관없는 모르는 이름도 보류", send(outside("품절"), Row("처음 보는 별명"), Row("담기")))
    }

    @Test fun soldOutInsideCartButtonsStaysReadable() {
        for (row in listOf(Row("가상 콩빵, 품절"), Row(null, "가상 콩빵 품절"), Row("품절", enabled = false))) {
            val sent = requireNotNull(send(*cart, row, Row("주문하기")))
            assertTrue("품절" in sent.words())
            assertFalse("콩빵" in sent.json())
        }
    }

    @Test fun ordinaryCartTextIsNotAnOrderNotice() {
        for (label in listOf("최소주문금액 12,000원", "영업 종료 22:00", "품절 시 요청사항", "3,000원 더 담으면 무료배달", "총 주문금액",
            "배달팁 3,000원", "가상로 12", "나만의 아지트로 배달")) for (row in listOf(Row(label), outside(label)))
            assertNull(label, requireNotNull(send(*cart, Row("가상 콩빵"), row, Row("주문하기"))) { label }.orderNotice)
        for (menu in listOf("쉬림프 피자", "불가리안 샐러드", "가상 콩빵", "체리소다", "족발 중", "요구르트", "바나나맛 라떼 2잔", "옵션 변경"))
            assertNull(menu, requireNotNull(send(*cart, Row(menu), Row("주문하기"))) { menu }.orderNotice)
    }

    @Test fun menuNameNextToQuantityButtonIsNotANotice() {
        // 메뉴 이름이 버튼 밖에 있어도 수량 버튼과 한 묶음이면 메뉴로 본다.
        for ((label, expected) in listOf("가상 콩빵" to null, "재료 소진" to BaeminOrderNotice.UNKNOWN, "품절" to BaeminOrderNotice.SOLD_OUT)) {
            val places = BaeminPlaces()
            places.mask(listOf(RawBaeminLabel(PixelBox(0, 0, 400, 50), null, "나만의 아지트, 현재 위치를 변경할 수 있습니다.", true)))
            val boxes = listOf(PixelBox(0, 100, 1080, 500), PixelBox(0, 100, 600, 200), PixelBox(0, 300, 300, 400), PixelBox(0, 2000, 1080, 2100))
            val nodes = listOf(BaeminNode(null, whole), BaeminNode(0, boxes[0]), BaeminNode(1, boxes[1], hasLabel = true),
                BaeminNode(1, boxes[2], clickable = true, hasLabel = true), BaeminNode(0, boxes[3], clickable = true, hasLabel = true))
            val raw = listOf(null, null, RawBaeminLabel(boxes[1], label, null), RawBaeminLabel(boxes[2], "수량 늘리기", null),
                RawBaeminLabel(boxes[3], "주문하기", null))
            val sent = requireNotNull(places.forRequest(requireNotNull(collectBaeminScreen("cart", whole, nodes)), nodes, raw)) { label }
            assertEquals(label, expected, sent.orderNotice)
        }
    }

    @Test fun orderButtonKeepsItsNameWhenItAlsoCarriesANotice() {
        val sent = requireNotNull(send(*cart, Row("주문하기", "오늘 장사 끝났어요")))
        assertTrue("주문하기" in sent.words())
        assertFalse("장사" in sent.json())
        assertEquals(BaeminOrderNotice.CLOSED, sent.orderNotice)
        val soldOut = requireNotNull(send(*cart, Row("주문하기", "가상 콩빵 품절")))
        assertTrue("주문하기" in soldOut.words())
        assertFalse("콩빵" in soldOut.json())
        assertEquals(BaeminOrderNotice.SOLD_OUT, soldOut.orderNotice)
    }

    @Test fun unknownTextInsideTheOrderButtonIsANotice() {
        // 메뉴 이름처럼 보여도 주문 버튼 안에 있으면 메뉴가 아니다.
        for (label in listOf("알 수 없는 안내", "가상 콩빵")) {
            val child = requireNotNull(send(*cart, Row("주문하기"), Row(label, button = false, inside = true))) { label }
            assertEquals(label, BaeminOrderNotice.UNKNOWN, child.orderNotice)
            assertFalse(label in child.json())
            assertEquals(label, BaeminOrderNotice.UNKNOWN, requireNotNull(send(*cart, Row("주문하기", label))) { label }.orderNotice)
        }
        assertNull(requireNotNull(send(*cart, Row("주문하기"), Row("12,000원", button = false, inside = true))).orderNotice)
    }

    @Test fun cartTitleIsReadOnlyOutsideButtons() {
        assertTrue(requireNotNull(send(*cart, Row("주문하기"))).cartTitle)
        assertFalse(requireNotNull(send(Row("12,000원"), Row("주문하기"))).cartTitle)
        // 수량 버튼은 결제 화면에도 있을 수 있어 제목을 대신하지 못한다. 전송과 가림은 그대로다.
        val quantity = requireNotNull(send(Row("수량 늘리기"), Row("장바구니"), Row("가상 콩빵"), Row("주문하기")))
        assertFalse(quantity.cartTitle)
        for (title in listOf("장바구니 1", "장바구니(2)", "장바구니 3개"))
            assertTrue(title, requireNotNull(send(outside(title), Row("12,000원"), Row("주문하기"))).cartTitle)
        for (other in listOf("장바구니로 돌아가기", "장바구니 보기", "장바구니 담기", "장바구니 쿠폰 1"))
            assertFalse(other, requireNotNull(send(outside(other), Row("수량 늘리기"), Row("주문하기"))).cartTitle)
        assertFalse("콩빵" in quantity.json())
    }

    @Test fun ordinaryTextOutsideButtonsIsNotCollected() {
        val sent = requireNotNull(send(*cart, outside("품절 시 요청사항"), outside("처음 보는 별명"), Row("주문하기")))
        assertEquals(listOf("수량 늘리기", "12,000원", "주문하기"), sent.words())
    }
}
