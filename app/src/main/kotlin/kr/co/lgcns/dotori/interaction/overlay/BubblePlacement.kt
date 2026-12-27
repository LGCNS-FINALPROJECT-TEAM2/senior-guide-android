package kr.co.lgcns.dotori.interaction.overlay

/**
 * 말풍선 꼬리가 가리키는 쪽. 말풍선이 강조 아래에 있으면 꼬리는 위(UP)를 가리킨다.
 * NONE은 강조 바로 위아래가 막혀 화면 맨 위나 맨 아래 빈 곳에 둔 경우다. 멀리 떨어져 있어 꼬리를 그리지 않는다.
 * LEFT · RIGHT는 누를 곳이 없어 토리 옆에 둔 경우다. 꼬리를 실제로 그리는 것은 이 둘뿐이다(누를 곳은 테두리가 알려 준다, 12/26 해원님).
 */
enum class TailDirection { UP, DOWN, LEFT, RIGHT, NONE }

/**
 * 말풍선 자리.
 * [box]는 말풍선 몸통(꼬리 제외), [tailX]는 꼬리 끝의 가로 위치, [clear]는 몸통과 꼬리가 비켜야 할 곳을 하나도 덮지 않았는지다.
 * [tailArea]는 꼬리를 감싸는 사각형(꼬리가 없으면 null). 가림 판정과 토리 버튼 비키기에 쓴다.
 */
data class BubbleSpot(
    val box: Box,
    val tail: TailDirection,
    val tailX: Float,
    val clear: Boolean,
    val tailArea: Box? = null,
)

/**
 * 302 · 303 · 305 말풍선 자리 계산(3.4.1.3). Android에 기대지 않아 단위 시험으로 확인한다. 값은 모두 px다.
 *
 * - 말풍선은 강조 테두리 바깥(위 또는 아래)에 두어 테두리 · 대상과 겹치지 않는다.
 * - [keepClear]에 넘긴 곳(예: 코레일+ 가는날 줄, 토리 버튼, 이웃 선택 항목)을 덮지 않는 자리를 먼저 고른다.
 *   덮는지는 몸통과 **꼬리까지** 합쳐 본다(12/24 석주님 리뷰: 몸통은 비켜도 꼬리가 가는날을 덮을 수 있음).
 *   꼬리는 삼각형이지만 감싸는 사각형으로 넉넉하게 본다.
 * - 순서는 화면 명세 확정본 5쪽: 누를 곳 바로 위 → 바로 아래 → 화면 맨 위(상태 표시줄 아래) → 화면 맨 아래.
 *   맨 아래는 맨 위까지 막혔을 때만 쓴다(12/23 해원님). 위아래 빈 곳에는 꼬리를 그리지 않는다.
 * - 모든 자리가 무언가를 덮으면 덮는 넓이가 가장 작은 쪽을 고르고 [BubbleSpot.clear]를 false로 돌려준다.
 *   부르는 쪽([HighlightView])은 이때 말풍선을 그리지 않고 보류한다(가는날 · 역 교환 아이콘 가림 0건).
 * - 상태 표시줄 · 내비게이션 바([safeTop], [safeBottom])는 덮지 않는다. 오버레이 창은 시스템 바 위까지 그려지기 때문이다.
 * - 가로는 대상 가운데에 맞추되 화면 여백 안에 둔다. 꼬리는 대상 가운데를 가리키되 말풍선 모서리 안에 머문다.
 * - 비켜야 할 곳에 걸리면 다음 순서로 넘어가기 전에 같은 줄에서 옆으로 밀어 본다([place]의 shift). 가운데에서 가까운 쪽부터 본다.
 */
object BubblePlacement {
    fun place(
        highlight: Box,
        bubbleWidth: Float,
        bubbleHeight: Float,
        screenWidth: Float,
        screenHeight: Float,
        margin: Float,
        gap: Float,
        tailHeight: Float,
        tailHalfWidth: Float,
        corner: Float,
        keepClear: List<Box> = emptyList(),
        safeTop: Float = 0f,
        safeBottom: Float = 0f,
        /** 위아래에 [gap]만큼 띄울 자리가 없을 때 쓰는 좁은 간격. */
        tightGap: Float = gap,
        /** 같은 줄에서 옆으로 미는 한 걸음. 0이면 밀지 않는다. */
        shift: Float = 0f,
    ): BubbleSpot {
        val top = safeTop + margin
        val bottom = screenHeight - safeBottom - margin
        val width = bubbleWidth.coerceAtMost(screenWidth - 2 * margin)
        val center = (highlight.left + highlight.right) / 2
        val last = (screenWidth - margin - width).coerceAtLeast(margin)
        val left = (center - width / 2).coerceIn(margin, last)
        fun below(space: Float) = highlight.bottom + space + tailHeight
        fun above(space: Float) = highlight.top - space - tailHeight - bubbleHeight

        fun fits(b: Box) = b.top >= top && b.bottom <= bottom
        fun covered(b: Box) = keepClear.sumOf { it.overlapArea(b).toDouble() }.toFloat()

        val bottomBand = Box(left, bottom - bubbleHeight, left + width, bottom)
        fun tailX(b: Box): Float {
            val min = b.left + corner + tailHalfWidth
            val max = b.right - corner - tailHalfWidth
            return if (min <= max) center.coerceIn(min, max) else (b.left + b.right) / 2
        }
        fun tailArea(b: Box, tail: TailDirection): Box? {
            val x = tailX(b)
            return when (tail) {
                TailDirection.DOWN -> Box(x - tailHalfWidth, b.bottom, x + tailHalfWidth, b.bottom + tailHeight)
                TailDirection.UP -> Box(x - tailHalfWidth, b.top - tailHeight, x + tailHalfWidth, b.top)
                else -> null
            }
        }
        // 몸통과 꼬리가 덮는 넓이의 합.
        fun coveredWithTail(b: Box, tail: TailDirection) = covered(b) + (tailArea(b, tail)?.let(::covered) ?: 0f)

        val rows = listOf(gap, tightGap).distinct().flatMap { listOf(above(it) to TailDirection.DOWN, below(it) to TailDirection.UP) } +
            listOf(top to TailDirection.NONE, bottom - bubbleHeight to TailDirection.NONE)
        val lefts = slides(left, margin, last, shift)
        // 맨 위와 맨 아래의 띠도 누를 곳의 테두리에 닿지 않게 좁은 간격만큼은 띄운다.
        val around = highlight.expand(tightGap)
        val options = rows.flatMap { (y, tail) -> lefts.map { Box(it, y, it + width, y + bubbleHeight) to tail } }
            .filter { (box, tail) -> fits(box) && !box.overlaps(if (tail == TailDirection.NONE) around else highlight) }
        val chosen = options.firstOrNull { coveredWithTail(it.first, it.second) == 0f }
            ?: options.minByOrNull { coveredWithTail(it.first, it.second) }
            // 위아래 모두 화면을 넘으면(대상이 아주 클 때) 화면 아래쪽 안에 붙인다.
            ?: (bottomBand to TailDirection.NONE)
        val (box, tail) = chosen
        // 큰 글자 · 작은 창으로 말풍선이 표시 가능한 영역보다 크면 어디에 둬도 넘치므로 보류한다.
        val clear = fits(box) && coveredWithTail(box, tail) == 0f && !box.overlaps(highlight)
        return BubbleSpot(box, tail, tailX(box), clear, tailArea(box, tail))
    }

    /** [from]에서 시작해 양옆으로 [step]씩 벌어지며 [least] ~ [most] 안의 자리를 가까운 것부터 늘어놓는다. */
    private fun slides(from: Float, least: Float, most: Float, step: Float): List<Float> {
        if (step <= 0f) return listOf(from)
        val far = maxOf(from - least, most - from)
        return listOf(from) + generateSequence(step) { it + step }.takeWhile { it < far + step }
            .flatMap { sequenceOf((from - it).coerceAtLeast(least), (from + it).coerceAtMost(most)) }.distinct().filter { it != from }
    }

    /**
     * 여러 줄을 함께 밝힌 목록(303)의 말풍선. [find]는 밝힌 줄을 받아 자리를 찾는다.
     * 자리가 없으면 맨 아래 줄을 강조에서 빼고 다시 찾는다. 그 줄은 덮어도 밀어서 볼 수 있지만, 말풍선이 없으면 무엇을 할지 알 수 없다.
     * 남는 것이 [LEAST_ROWS]개보다 적어지면 빼지 않는다.
     *
     * @return 밝힐 줄과 말풍선 자리.
     */
    fun amongRows(rows: List<Box>, find: (List<Box>) -> BubbleSpot): Pair<List<Box>, BubbleSpot> {
        val all = find(rows)
        if (all.clear || rows.isEmpty()) return rows to all
        val lowest = rows.maxBy { it.top }
        val fewer = rows.filterNot { it.top < lowest.bottom && lowest.top < it.bottom }
        if (fewer.size < LEAST_ROWS) return rows to all
        val spot = find(fewer)
        return if (spot.clear) fewer to spot else rows to all
    }

    private const val LEAST_ROWS = 3

    /**
     * 누를 곳이 없는 말풍선(305 · 311 · 315)과 상태의 자리: 토리 옆 [gap]. 토리가 화면 오른쪽에 있으면 왼쪽에 두고, 꼬리는 토리를 향한다.
     * [keepClear]를 덮거나 화면을 넘으면 clear=false다. 그때는 부르는 쪽이 [alone]으로 화면 맨 위부터 찾는다.
     */
    fun besideTori(
        tori: Box,
        bubbleWidth: Float,
        bubbleHeight: Float,
        screenWidth: Float,
        screenHeight: Float,
        margin: Float,
        gap: Float,
        tailWidth: Float,
        tailHeight: Float,
        keepClear: List<Box> = emptyList(),
        safeTop: Float = 0f,
        safeBottom: Float = 0f,
    ): BubbleSpot {
        val onRight = tori.left + tori.right > screenWidth
        val left = if (onRight) tori.left - gap - bubbleWidth else tori.right + gap
        val middle = (tori.top + tori.bottom) / 2
        val top = safeTop + margin
        val bottom = screenHeight - safeBottom - margin
        val y = (middle - bubbleHeight / 2).coerceIn(top, maxOf(top, bottom - bubbleHeight))
        val box = Box(left, y, left + bubbleWidth, y + bubbleHeight)
        val tail = if (onRight) {
            Box(box.right, middle - tailHeight / 2, box.right + tailWidth, middle + tailHeight / 2)
        } else {
            Box(box.left - tailWidth, middle - tailHeight / 2, box.left, middle + tailHeight / 2)
        }
        val fits = box.left >= margin && box.right <= screenWidth - margin && bubbleHeight <= bottom - top &&
            tail.top >= box.top && tail.bottom <= box.bottom
        val clear = fits && keepClear.none { it.overlaps(box) || it.overlaps(tail) }
        return BubbleSpot(box, if (onRight) TailDirection.RIGHT else TailDirection.LEFT, (tail.left + tail.right) / 2, clear, tail)
    }

    /**
     * 강조 없이 말풍선만 보일 때의 자리(확정본 401 「말로 안내」). 가리키는 곳이 없어 꼬리는 그리지 않는다.
     * 화면 맨 위(상태 표시줄 아래)를 먼저, 막히면 맨 아래(내비게이션 바 위)를 본다. 「오른쪽 아래 담기」처럼 아래 버튼을
     * 말하는 화면에서 말풍선이 그 버튼을 덮지 않게 하기 위해서다(12/23 해원님). 둘 다 [keepClear]를 덮으면 clear=false.
     */
    fun alone(
        bubbleWidth: Float,
        bubbleHeight: Float,
        screenWidth: Float,
        screenHeight: Float,
        margin: Float,
        keepClear: List<Box> = emptyList(),
        safeTop: Float = 0f,
        safeBottom: Float = 0f,
        allowInteriorGap: Boolean = false,
    ): BubbleSpot {
        val width = bubbleWidth.coerceAtMost(screenWidth - 2 * margin)
        val left = ((screenWidth - width) / 2).coerceAtLeast(margin)
        val bottom = screenHeight - safeBottom - margin
        val top = safeTop + margin
        val edges = listOf(
            Box(left, top, left + width, top + bubbleHeight),
            Box(left, bottom - bubbleHeight, left + width, bottom),
        )
        // For scroll directions, try the gaps between controls when both screen edges are occupied.
        val gaps = if (allowInteriorGap) keepClear.asSequence().map { it.bottom }.distinct().sorted()
            .filter { it > top && it + bubbleHeight < bottom }
            .map { Box(left, it, left + width, it + bubbleHeight) }.toList() else emptyList()
        val options = edges + gaps
        fun covered(b: Box) = keepClear.sumOf { it.overlapArea(b).toDouble() }.toFloat()
        // 말풍선이 표시 가능한 높이(상태 표시줄 아래 ~ 내비게이션 바 위)보다 크면 보류한다.
        val fits = bubbleHeight <= bottom - top
        val centered = options.firstOrNull { covered(it) == 0f }
        // Only the scroll direction overlay opts in. Keep every control in the avoidance list.
        val shifted = if (fits && centered == null && allowInteriorGap) {
            options.firstNotNullOfOrNull { band ->
                val blockers = keepClear.filter { it.top < band.bottom && band.top < it.bottom }
                blockers.asSequence()
                    .flatMap { sequenceOf(it.left - width, it.right) }
                    .filter { it >= margin && it + width <= screenWidth - margin }
                    .distinct()
                    .sortedBy { kotlin.math.abs(it - left) }
                    .map { Box(it, band.top, it + width, band.bottom) }
                    .firstOrNull { covered(it) == 0f }
            }
        } else null
        val box = centered ?: shifted ?: options.minBy { covered(it) }
        return BubbleSpot(box, TailDirection.NONE, (box.left + box.right) / 2, fits && covered(box) == 0f)
    }

    /** Balance a centered station hint inside its current safe gap at the default font scale. */
    internal fun balanceStationHint(
        box: Box, screenWidth: Float, safeTop: Float, fontScale: Float, keepClear: List<Box>,
    ): Box {
        if (fontScale != 1f || box.top != safeTop ||
            kotlin.math.abs(box.left + box.right - screenWidth) > 0.5f) return box
        val nextControl = keepClear.asSequence()
            .filter { it.left < box.right && box.left < it.right && it.top >= box.bottom }
            .minOfOrNull { it.top } ?: return box
        val shift = (nextControl - box.bottom) / 2f
        return box.copy(top = box.top + shift, bottom = box.bottom + shift)
    }
}
