package kr.co.lgcns.dotori.interaction.overlay

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** 1080 x 2340, density 3. 토리의 그림은 60 x 70dp = 180 x 210px, 여백 8dp = 24px. */
class ToriPictureTest {
    private val home = ToriSpot(1080 - 180 - 24, 936)

    private fun decide(vararg areas: Box) = ToriPicture.decide(home, 1080, 2340, 3f, areas.toList())

    private fun box(spot: ToriSpot) = ToriPicture.box(spot, 3f)

    @Test fun thePictureIsTenDpTallerThanTheButton() {
        assertEquals(30, ToriPicture.extraPx(3f))
        assertEquals(Box(876f, 936f, 1056f, 1146f), box(home))
    }

    /** 정사각형만 보면 겹치지 않지만 그림의 아래쪽이 걸리는 자리에서도 비킨다. */
    @Test fun movesWhenOnlyTheLowerPartOfThePictureIsCovered() {
        val area = Box(40f, 1130f, 1040f, 1300f)
        assertEquals("정사각형으로는 안 겹침", ToriMove.Home, ToriAvoidance.decide(home, 1080, 2340, 3f, listOf(area)))
        val move = decide(area) as ToriMove.Aside
        assertEquals(ToriWay.UP, move.way)
        assertEquals("강조와 8dp", area.top - 24f, box(move.spot).bottom, 0.01f)
    }

    @Test fun whereverItGoesNothingIsCovered() {
        val cases = listOf(
            listOf(Box(40f, 1000f, 1040f, 1160f)),
            listOf(Box(700f, 1000f, 1040f, 1160f), Box(700f, 700f, 1080f, 930f)),
            listOf(Box(0f, 900f, 1080f, 1160f), Box(0f, 500f, 1080f, 890f)),
        )
        cases.forEach { areas ->
            val move = decide(*areas.toTypedArray()) as ToriMove.Aside
            areas.forEach { assertFalse("${move.way}", box(move.spot).overlaps(it)) }
            assertTrue("화면 안", box(move.spot).bottom <= 2340f - 24f)
        }
    }
}
