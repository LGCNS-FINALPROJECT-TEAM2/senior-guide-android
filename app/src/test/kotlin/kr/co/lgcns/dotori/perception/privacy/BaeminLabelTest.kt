package kr.co.lgcns.dotori.perception.privacy

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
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
            "가상아파트" to "[가림]",
            "가상 아파트 101동 1203호" to "[가림] [가림]",
            "서울 가상구 가상오피스텔" to "[가림]",
            "가상별빛아파트" to "[가림]",
            "가상 별빛 아파트" to "[가림]",
            "가상\u00A0별빛\u00A0아파트" to "[가림]",
            "가상 별빛 1단지 (2차) 아파트" to "[가림]",
            "가상 별빛 아파트 101동 1203호" to "[가림] [가림]",
            "배달지: 가상 별빛 아파트, 후문" to "배달지: [가림], 후문",
            "아메리카노\n가상 별빛 아파트" to "아메리카노\n[가림]",
            "우리집" to "[가림]",
            "우리 집" to "[가림]",
            "회사" to "[가림]",
            "홍길동님, 무엇을 드실래요?" to "[이름]님, 무엇을 드실래요?",
        )) assertEquals(raw, masked, maskBaeminLabel(raw))
    }

    @Test fun homePlaceIsHiddenWhateverItIsCalled() {
        val guide = ", 현재 위치를 변경할 수 있습니다."
        for (place in listOf("우리집", "회사", "엄마네", "가상아파트", "가상아파트, 후문 쪽", "치킨집", "가상동 123-4", "가".repeat(80))) {
            assertTrue(place, isBaeminPlace(place + guide))
            assertEquals(place, "[가림]$guide", maskBaeminLabel(place + guide))
        }
        assertEquals("칸 안에 따로 나온 글자", "[가림]", maskBaeminLabel("우리집", place = true))
        assertNull(maskBaeminLabel(" ", place = true))
    }

    @Test fun onlyThePlaceButtonIsTreatedAsAPlace() {
        for (label in listOf("우리집 떡볶이", "회사 앞 치킨", "가상아파트상가점", "가상 별빛 아파트상가점", "배달주소가 멀어요", "주소 설정하고 할인받기", "음식배달", "장바구니",
            "검색 버튼, 샌드위치? 샐러드?", "한집배달 주문하기", "커피콩빵")) {
            assertFalse(label, isBaeminPlace(label))
            assertFalse(label, isBaeminAddressScreen(label))
            assertEquals(label, maskBaeminLabel(label))
        }
        assertFalse(isBaeminPlace(null))
        assertFalse(isBaeminAddressScreen(null))
    }

    @Test fun screensWithSavedAddressesAreNotRead() {
        for (title in listOf("배달주소", "배달 주소", "라이더 요청사항", " 라이더 요청사항 ",
            "주소 설정", "현재 설정된 주소", "우리집, 현재 설정된 주소, 가상로 12", "현재 위치로 찾기", "도로명, 건물명, 지번으로 검색")) assertTrue(title, isBaeminAddressScreen(title))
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
