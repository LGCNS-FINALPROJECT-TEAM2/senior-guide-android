package kr.co.lgcns.dotori.perception.privacy

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** 전화, 주소, 이름은 모두 가상 값이다. */
class BaeminLabelTest {
    @Test fun storeMenuAndOptionNamesStayReadable() {
        for (label in listOf(
            "메가엠지씨커피 청구신당점", "을지로3가점", "가상치킨 12호점", "커피콩빵 2,500원", "아메리카노 6잔 세트",
            "오리 1마리", "냉동 3팩", "소스 추가 1", "치즈 추가로 500원", "기본으로 1+1", "바로 2개", "HOT", "필수 6개 선택",
            "7,800원 더 담으면 주문 가능", "한집배달 주문하기", "25~40분", "2026.12.30", "영업시간 09:00 - 22:00",
            "고객님을 위한 추천", "사장님 추천",
        )) assertEquals(label, maskBaeminLabel(label))
    }

    @Test fun personalValuesAreHidden() {
        for ((raw, masked) in listOf(
            "010-0000-0000" to "[가림]",
            "문의 02.000.0000" to "문의 [가림]",
            "01000000000 으로 연락" to "[가림] 으로 연락",
            "0000-0000-0000-0000" to "[가림]",
            "0000-****-****-000" to "[가림]",
            "잔액 21,600원" to "잔액 [잔액]",
            "가상로 12" to "[가림]",
            "서울 가상구 가상대로12길 3-4, 101동 1203호" to "서울 가상구 [가림], [가림]",
            "가상동 123-4" to "[가림]",
            "홍길동님, 무엇을 드실래요?" to "[이름]님, 무엇을 드실래요?",
        )) assertEquals(raw, masked, maskBaeminLabel(raw))
    }

    @Test fun reviewsAndLongTextFollowTheContract() {
        val review = "별점 5점, 맛있어요"
        assertEquals("[리뷰 ${review.length}자]", maskBaeminLabel(review))
        assertEquals("가".repeat(60), maskBaeminLabel("가".repeat(60)))
        assertEquals("가".repeat(20) + "…(61자)", maskBaeminLabel("가".repeat(61)))
        assertEquals("자르기 전에 먼저 가린다", "가".repeat(12) + " [가림] 나나…(68자)",
            maskBaeminLabel("가".repeat(12) + " 010-0000-0000 " + "나".repeat(50)))
        for (empty in listOf(null, "", "  ", "\u0000")) assertNull(maskBaeminLabel(empty))
        assertEquals("커피", maskBaeminLabel("커\u0000피"))
    }
}
