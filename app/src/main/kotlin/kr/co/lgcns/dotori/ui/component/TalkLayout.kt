package kr.co.lgcns.dotori.ui.component

import kotlin.math.roundToInt

/** 홈(109)과 듣기(202)의 자리 계산. Android에 기대지 않아 단위 시험으로 확인한다. 값은 모두 px다. */
internal object TalkLayout {
    /** 버튼 그룹의 두 칸. [stacked]면 위아래이고, 그때는 두 칸 모두 폭을 다 쓴다. */
    data class Cells(val left: Int, val right: Int, val stacked: Boolean)

    /**
     * 두 칸의 너비. [leftNeed]와 [rightNeed]에는 그 칸에 올 수 있는 글 가운데 가장 넓은 것이 한 줄로 들어가는 폭을 준다.
     * 지금 보이는 글로 정하지 않아서 상태가 바뀌어도 결과가 같다. 한 줄에 안 들어가면 처음부터 위아래로 놓는다.
     * 듣기 시작할 때 위아래로 바뀌면 방금 누른 자리에 다른 버튼이 오기 때문이다.
     */
    fun cells(full: Int, gap: Int, leftNeed: Int, rightNeed: Int, rightWish: Int): Cells {
        val widest = full - gap - leftNeed
        if (rightNeed > widest) return Cells(full, full, stacked = true)
        val right = rightWish.coerceIn(rightNeed, widest)
        return Cells(full - gap - right, right, stacked = false)
    }

    /** 세로로 쓸 값. [toriSeat]는 토리의 너비에 곱하는 높이, [tightBottom]은 토리를 뺐을 때 버튼 그룹 아래의 여백이다. */
    data class Spaces(
        val tori: Int, val toriLeast: Int, val toriSeat: Float, val overlap: Int,
        val wordsGap: Int, val bottom: Int, val tightBottom: Int,
    )

    /** 놓은 결과. [tori]가 0이면 토리를 뺀다. */
    data class Stage(val wordsTop: Int, val tori: Int, val groupTop: Int)

    /** 글이 가장 많이 쓸 수 있는 높이. 토리를 뺐을 때의 자리이고, 글이 이보다 길면 글만 스크롤한다. */
    fun wordsRoom(height: Int, top: Int, group: Int, spaces: Spaces): Int = with(spaces) {
        (height - tightBottom - group + overlap - wordsGap - top).coerceAtLeast(0)
    }

    /**
     * 버튼 그룹은 아래에 붙이고, 토리는 그 뒤에 [Spaces.overlap]만큼 가려 앉히고, 글은 토리 바로 위에 둔다. 빈 곳은 상단 바 아래에만 생긴다.
     * 자리가 모자라면 토리를 줄이고, [Spaces.toriLeast]보다 작아지면 토리를 빼고 버튼 그룹을 조금 내린다.
     *
     * @param top 상단 바(와 그 아래 배너)의 높이.
     * @param words 글의 높이. [wordsRoom]을 넘지 않는다.
     */
    fun stage(height: Int, top: Int, words: Int, group: Int, spaces: Spaces): Stage = with(spaces) {
        val groupTop = height - bottom - group
        val seat = groupTop + overlap - wordsGap - words - top
        val width = minOf(tori, (seat / toriSeat).toInt())
        if (width >= toriLeast) {
            Stage(groupTop + overlap - (width * toriSeat).roundToInt() - wordsGap - words, width, groupTop)
        } else {
            val low = height - tightBottom - group
            Stage(low + overlap - wordsGap - words, 0, low)
        }
    }

    /**
     * 잎의 배율. 잎은 글에 닿지 않게 [wordsTop](잎이 놓이는 기준에서 글까지)보다 [gap] 위에서 끝난다. [reach]는 배율이 1일 때 내려오는 높이다.
     * [most]보다 크면 왼쪽의 로고에 닿으므로 거기서 멈추고, [least]보다 작아지면 0(두지 않음)이다.
     */
    fun leaf(wordsTop: Int, gap: Int, reach: Int, least: Float, most: Float): Float =
        ((wordsTop - gap).toFloat() / reach).coerceAtMost(most).let { if (it < least) 0f else it }
}
