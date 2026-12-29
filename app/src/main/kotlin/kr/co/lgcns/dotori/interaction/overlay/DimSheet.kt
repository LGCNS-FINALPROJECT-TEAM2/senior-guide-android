package kr.co.lgcns.dotori.interaction.overlay

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import kr.co.lgcns.dotori.guide.menu.ScrollDirection
import kr.co.lgcns.dotori.ui.design.DotoriTokens
import kotlin.math.roundToInt

/** 강조 한 벌에 필요한 것. 좌표는 화면 기준 px다. 뜻은 [HighlightOverlay.apply]에 있다. */
internal data class HighlightScene(
    /** null이면 강조 없이 말풍선만 보인다. */
    val target: Box?,
    val message: String,
    val neighbors: List<Box> = emptyList(),
    val keepClear: List<Box> = emptyList(),
    val also: List<Box> = emptyList(),
    val look: List<Box> = emptyList(),
    val direction: ScrollDirection? = null,
    /** 역 목록에서 밀라는 말. 비어 있는 틈의 가운데에 둔다. */
    val stationHint: Boolean = false,
    /** 말풍선을 놓을 빈 자리가 없을 때만 덮어도 되는 버튼. */
    val yields: List<Box> = emptyList(),
    /** 열차 카드를 고르는 화면. 선을 카드의 가장자리부터 바깥으로 그려 글자에 닿지 않게 한다(3.4.1.5). */
    val trainCards: Boolean = false,
) {
    /** 누를 곳 모두. */
    val aims: List<Box> = listOfNotNull(target) + also

    /** 선이 들어가면 안 되는 카드. 일부만 보이는 옆 카드도 넣는다. 카드들을 담은 목록은 뺀다. */
    val lineFree: List<Box> =
        if (!trainCards) emptyList() else aims + neighbors.filterNot { n -> aims.any { it != n && it within n } }

    private infix fun Box.within(other: Box) =
        left >= other.left && top >= other.top && right <= other.right && bottom <= other.bottom

    /** 여러 곳이면 모양을 맞춘다. 하나라도 이웃과 붙어 있으면 모두 안쪽에 그린다. */
    fun side(density: Float): HighlightSide =
        if (trainCards) HighlightSide.EDGE
        else if (aims.any { HighlightFit.side(it, neighbors + aims, density) == HighlightSide.INSIDE }) HighlightSide.INSIDE else HighlightSide.OUTSIDE
}

/**
 * 딤 한 장. 누를 곳([brights])은 걷고 흰 선과 옅은 테를 두르며, 볼 곳([look])은 딤만 옅게 한다.
 * 강조 창과 카드 뒤의 딤([CardDim])이 같은 모양을 쓴다. 길은 한 번만 셈해 둔다. 좌표는 창 안의 px다.
 */
internal class DimSheet(context: Context, width: Float, height: Float, private val brights: List<Bright> = emptyList(), look: List<Box> = emptyList(), private val lineFree: List<Box> = emptyList()) {
    private val color = DotoriTokens.DIM_ARGB.toInt()
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG)
    private val stroke = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }

    private val pale: Path? = look.takeIf { it.isNotEmpty() }?.let { boxes ->
        val corner = DotoriTokens.HIGHLIGHT_LOOK_CORNER_DP * context.resources.displayMetrics.density
        val holes = Path().apply { brights.forEach { add(it.hole, it.corner) } }
        Path().apply {
            boxes.forEach { add(it, corner) }
            op(holes, Path.Op.DIFFERENCE)
        }
    }

    private val dim = Path().apply {
        // 구멍은 흰 선의 가운데까지 넓혀 딤의 가장자리가 선 밑에 숨게 한다.
        val holes = Path()
        brights.forEach { bright -> holes.op(Path().apply { add(bright.line, bright.corner + bright.lineWidth / 2) }, Path.Op.UNION) }
        if (pale != null) holes.op(pale, Path.Op.UNION)
        addRect(0f, 0f, width, height, Path.Direction.CW)
        op(holes, Path.Op.DIFFERENCE)
    }

    fun draw(canvas: Canvas) {
        fill.color = color
        canvas.drawPath(dim, fill)
        if (pale != null) {
            fill.alpha = ((color ushr 24) * DotoriTokens.HIGHLIGHT_LOOK_DIM_RATIO).roundToInt()
            canvas.drawPath(pale, fill)
        }
        val saved = canvas.save()
        lineFree.forEach { canvas.clipOutRect(it.toRectF()) }
        // 여러 곳이면 테를 두르지 않는다. 좌석처럼 붙어 있는 자리에서 테가 서로 겹친다.
        stroke.color = DotoriTokens.HIGHLIGHT_HALO_ARGB.toInt()
        brights.filter { it.haloWidth > 0f }.forEach { ring(canvas, it, it.halo, it.haloWidth) }
        stroke.color = DotoriTokens.HIGHLIGHT_LINE_ARGB.toInt()
        brights.forEach { ring(canvas, it, it.line, it.lineWidth) }
        canvas.restoreToCount(saved)
    }

    private fun ring(canvas: Canvas, bright: Bright, center: Box, width: Float) {
        stroke.strokeWidth = width
        val corner = bright.corner + (center.width - bright.hole.width) / 2
        canvas.drawRoundRect(center.left, center.top, center.right, center.bottom, corner, corner, stroke)
    }

    private fun Path.add(box: Box, corner: Float) = addRoundRect(box.toRectF(), corner, corner, Path.Direction.CW)
}
