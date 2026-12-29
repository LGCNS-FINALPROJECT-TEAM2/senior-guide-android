package kr.co.lgcns.dotori.interaction.overlay

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class HighlightGeometryTest {
    private val density = 2f

    @Test
    fun innerEdgeStaysTenDpOutsideTheTarget() {
        val target = Box(100f, 200f, 300f, 300f)

        val shape = HighlightGeometry.shape(target, density, 1080f, 2000f)

        assertEquals(12f, shape.strokeWidth)
        assertEquals(Box(74f, 174f, 326f, 326f), shape.stroke)
        assertEquals(target.left - 20f, shape.stroke.left + shape.strokeWidth / 2)
        assertEquals(target.bottom + 20f, shape.stroke.bottom - shape.strokeWidth / 2)
    }

    @Test
    fun whiteLineSitsJustOutsideTheStroke() {
        val shape = HighlightGeometry.shape(Box(100f, 200f, 300f, 300f), density, 1080f, 2000f)

        assertEquals(2f, shape.outerWidth)
        assertEquals(Box(67f, 167f, 333f, 333f), shape.outer)
        assertEquals(shape.stroke.left - shape.strokeWidth / 2, shape.outer.left + shape.outerWidth / 2)
    }

    @Test
    fun trainStrokeStartsAtCardEdgeAndExtendsOutward() {
        val target = Box(100f, 200f, 980f, 350f)

        val shape = HighlightGeometry.shape(target, density, 1080f, 2000f, insetDp = 0f)

        assertEquals(target, shape.stroke.expand(-shape.strokeWidth / 2))
        assertEquals(target.expand(14f), shape.outer.expand(shape.outerWidth / 2))
    }

    @Test
    fun targetAtTheScreenEdgeKeepsTheWholeBorderOnScreen() {
        val shape = HighlightGeometry.shape(Box(0f, 0f, 1080f, 100f), density, 1080f, 2000f)

        assertTrue(shape.outer.left - shape.outerWidth / 2 >= 0f)
        assertTrue(shape.outer.top - shape.outerWidth / 2 >= 0f)
        assertTrue(shape.outer.right + shape.outerWidth / 2 <= 1080f)
    }
}
