package kr.co.lgcns.dotori.guide.highlight

import kr.co.lgcns.dotori.guide.response.C1Target
import kr.co.lgcns.dotori.interaction.overlay.Box
import kr.co.lgcns.dotori.perception.bounds.PixelBox
import kr.co.lgcns.dotori.perception.bounds.Position
import kr.co.lgcns.dotori.perception.parser.BaeminScreen

/**
 * 배민 메뉴 강조(3.4.2.1). #84 [BaeminScreen.guidePosition]이 고른 실제 클릭 버튼 좌표를
 * [HighlightPresenter.show]에 넘길 값으로 바꾼다. 화면에 그리는 일은 하지 않는다.
 *
 * - 강조 대상은 응답 번호의 클릭 버튼(이름 글자면 그 글자를 감싼 버튼)이다.
 * - [Show.neighbors]는 강조 대상을 뺀 나머지 누를 수 있는 버튼이다. 말풍선이 다른 메뉴 · 옵션 버튼을 가리지 않게 한다.
 * - [Show.keepClear]는 강조 대상까지 넣은 누를 수 있는 버튼 전체다. 긴 가게명 · 옵션명 줄도 버튼 경계로 들어간다.
 * - 팝업이 열려 있으면 팝업 밖 버튼은 [BaeminScreen]이 가림으로 표시하므로 비켜 둘 대상에서도 뺀다.
 * - 화면 번호가 다르거나 스크롤 중 · 가림 · 판별 불가면 [Hold]로 그 이유만 돌려주고 강조하지 않는다.
 */
internal sealed interface BaeminHighlight {
    data class Show(val step: String, val target: Box, val neighbors: List<Box>, val keepClear: List<Box>) : BaeminHighlight
    data class Hold(val reason: Position) : BaeminHighlight
}

internal fun planBaeminHighlight(screen: BaeminScreen, target: C1Target, responseSnapshotId: String): BaeminHighlight {
    val position = screen.guidePosition(target, responseSnapshotId)
    if (position !is Position.Highlight) return BaeminHighlight.Hold(position)
    val buttons = screen.candidates
        .filter { it.clickable && it.enabled && it.visible && !it.coveredOnScreen && it.bounds.valid }
        .map { it.bounds }
        .distinct()
    val others = buttons.filter { it != position.bounds }
    return BaeminHighlight.Show(
        step = "baemin-${screen.snapshotId}-${target.idx}",
        target = position.bounds.toBox(),
        neighbors = others.map { it.toBox() },
        keepClear = (others + position.bounds).map { it.toBox() },
    )
}

private fun PixelBox.toBox() = Box(left.toFloat(), top.toFloat(), right.toFloat(), bottom.toFloat())
