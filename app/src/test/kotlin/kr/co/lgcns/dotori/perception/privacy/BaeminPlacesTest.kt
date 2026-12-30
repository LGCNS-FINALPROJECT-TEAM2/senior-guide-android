package kr.co.lgcns.dotori.perception.privacy

import kr.co.lgcns.dotori.perception.bounds.PixelBox
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** 배달지와 메뉴는 모두 가상 값이다. */
class BaeminPlacesTest {
    private val guide = ", 현재 위치를 변경할 수 있습니다."
    private fun cell(text: String, x: Int, y: Int, w: Int = 200, h: Int = 50, desc: Boolean = false, place: Boolean = false) =
        PixelBox(x, y, x + w, y + h).let { if (desc) RawBaeminLabel(it, null, text, place) else RawBaeminLabel(it, text, null, place) }
    private fun home(name: String) = BaeminPlaces().also { assertNotNull(it.mask(listOf(cell(name + guide, 0, 0)))) }
    private fun BaeminPlaces.read(vararg cells: RawBaeminLabel) = mask(cells.toList())!!.map { it?.text ?: it?.desc }

    @Test fun nothingIsReadUntilHomePlaceIsKnown() {
        val places = BaeminPlaces()
        val menu = listOf(cell("가상 메뉴", 0, 0))
        assertNull("홈을 보기 전", places.mask(menu))
        assertNull("이름이 다른 칸에 있으면 모른다",
            places.mask(listOf(cell("나만의 아지트", 0, 0), cell("현재 위치를 변경할 수 있습니다.", 210, 0))))
        assertNull("이름이 비었다", places.mask(listOf(cell(guide, 0, 0))))
        assertNotNull(places.mask(listOf(cell("나만의 아지트$guide", 0, 0))))
        assertNotNull("다음 화면", places.mask(menu))
        places.recheck()
        assertNull("배달지를 바꿨을 수 있다", places.mask(menu))
        assertNotNull(places.mask(listOf(cell("우리집$guide", 0, 0))))
        places.forget()
        assertNull("안내가 끝났다", places.mask(menu))
    }

    @Test fun splitAddressHidesEveryPieceButNotTheRestOfTheScreen() {
        val places = home("우리집")
        for (desc in listOf(false, true)) {
            for (pieces in listOf(listOf("가상", "별빛 아파트"), listOf("가상", "별빛", "아파트"), listOf("101동", "1203호"),
                listOf("가상로", "12"), listOf("별빛 아파트", "후문"))) {
                val row = pieces.mapIndexed { i, it -> cell(it, i * 210, 500, desc = desc) }
                val column = pieces.mapIndexed { i, it -> cell(it, 0, 500 + i * 60, desc = desc) }
                for (cells in listOf(row, column)) assertEquals("$pieces", pieces.map { HIDDEN } + "커피콩빵 2,500원",
                    places.read(*cells.toTypedArray(), cell("커피콩빵 2,500원", 0, 1000)))
            }
        }
        val both = places.mask(listOf(RawBaeminLabel(PixelBox(0, 0, 200, 50), "가상", "가상 별빛 아파트")))!!.single()!!
        assertEquals("글자와 설명을 함께 가린다", BaeminLabel(HIDDEN, HIDDEN), both)
        assertEquals("두 줄", listOf(HIDDEN), places.read(cell("가상\n별빛 아파트", 0, 0)))
    }

    @Test fun pageWideLabelDoesNotSpreadTheMask() {
        assertEquals(listOf(HIDDEN, HIDDEN, "담기"), home("우리집").read(
            cell("가상 화면", 0, 0, 1080, 2400), cell("가상 별빛 아파트", 0, 100), cell("담기", 0, 2000)))
    }

    @Test fun closelyStackedMenuIsNotHiddenAsAWhole() {
        val menu = List(20) { "가상 메뉴 $it" }
        fun shown(vararg top: String) = home("우리집").read(
            *(top.toList() + menu).mapIndexed { i, it -> cell(it, 0, i * 60) }.toTypedArray())
        assertEquals("도로명처럼 보이는 두 칸만", listOf(HIDDEN, HIDDEN) + menu, shown("빼빼로", "2"))
        assertEquals("주소 아래 세 칸까지만", List(4) { HIDDEN } + menu.drop(3), shown("가상 별빛 아파트"))
    }

    @Test fun placeNameFromHomeIsHiddenOnLaterScreens() {
        for (name in listOf("가상별빛마을", "가상 별빛 3단지", "나만의 아지트")) {
            val places = home(name)
            val first = name.substringBefore(' ')
            for (raw in listOf(name, "$name 앞", "배달지 $name", name.replace(" ", "\n"), name.replace(" ", ""), first)) {
                val shown = places.read(cell(raw, 0, 0), cell("아메리카노", 0, 900))
                val left = Regex("[가-힣]{2,}").findAll(name).map { it.value }.filter { it in shown[0]!! }.toList()
                assertTrue("$raw 잔류 $left", left.isEmpty())
                assertEquals("아메리카노", shown[1])
            }
        }
    }

    @Test fun ordinaryPlacesKeepShopsAndMenusReadable() {
        val labels = listOf("가상커피 가상동점", "우리집 떡볶이", "커피콩빵 2,500원", "빼빼로", "4.9(100+)", "담기", "검색 버튼, 샌드위치?")
        for (name in listOf("우리집", "가상동", "서울 가상구 가상동 123-4")) {
            val cells = labels.mapIndexed { i, it -> cell(it, 0, i * 60) }.toTypedArray()
            assertEquals(name, labels, home(name).read(*cells))
        }
    }
}
