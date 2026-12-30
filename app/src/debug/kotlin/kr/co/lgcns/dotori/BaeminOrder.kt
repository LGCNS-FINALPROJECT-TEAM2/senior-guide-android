package kr.co.lgcns.dotori

import kr.co.lgcns.dotori.data.remote.MaplessElement
import kr.co.lgcns.dotori.data.remote.MaplessScreen
import kr.co.lgcns.dotori.guide.response.C1Blocked
import kr.co.lgcns.dotori.guide.response.GuideAction

/** 서버 답이 장바구니 화면과 맞지 않는 경우. 시험 기록에 남긴다. */
internal enum class BaeminMisjudge { DONE_IN_CART, ORDER_WHEN_BLOCKED }

/**
 * 「주문하기」 앞에서 지킬 규칙(3.5.4.4). 안내는 「주문하기」를 짚는 데서 멈추고, 주문은 사용자가 정한다.
 *
 * - 「주문하기」가 보이는 화면은 주문 전이다. 이때 온 완료(DONE)는 오판이다.
 * - 품절, 영업 종료, 최소 금액 미달이 보이면 서버가 골라도 「주문하기」를 짚지 않는다.
 */
internal object BaeminOrder {
    fun misjudge(action: GuideAction, screen: MaplessScreen): BaeminMisjudge? = when {
        action is GuideAction.Done && !action.userCancelled && screen.elements.any { it.isOrder() } ->
            BaeminMisjudge.DONE_IN_CART
        pointsAtOrder(action, screen) && blocked(screen) != null -> BaeminMisjudge.ORDER_WHEN_BLOCKED
        else -> null
    }

    /** 「주문하기」 버튼이나 그 안의 글자를 짚는 답인지. */
    fun pointsAtOrder(action: GuideAction, screen: MaplessScreen): Boolean {
        val idx = (action as? GuideAction.Highlight)?.target?.idx ?: return false
        val item = screen.elements.singleOrNull { it.idx == idx } ?: return false
        val button = if (item.canTap) item.idx else item.parentIdx ?: item.idx
        return screen.elements.any { (it.idx == button || it.parentIdx == button) && it.isOrder() }
    }

    /** 화면 글자로 알 수 있는 주문할 수 없는 이유. 「최소주문금액 12,000원」만으로는 모자란지 알 수 없어 넣지 않는다. */
    fun blocked(screen: MaplessScreen): C1Blocked? {
        val labels = screen.elements.flatMap { it.labels() }
        return when {
            labels.any { "품절" in it && "품절시" !in it } -> C1Blocked("SOLD_OUT", "품절된 메뉴가 있어 지금은 주문할 수 없어요.")
            // 「영업 종료 22:00」은 문 닫는 시각을 알리는 말이다.
            labels.any { "영업종료" in it && ':' !in it } -> C1Blocked("CLOSED", "가게 영업이 끝나 지금은 주문할 수 없어요.")
            labels.any(SHORT::containsMatchIn) -> C1Blocked("CONDITION_UNMET", "최소 주문 금액이 모자라 지금은 주문할 수 없어요.")
            else -> null
        }
    }

    private val SHORT = Regex("""더담(?:으면|아야).*주문|최소주문금액.*(?:미달|부족|모자)""")
    private fun MaplessElement.isOrder() = labels().any { it.endsWith("주문하기") }
    private fun MaplessElement.labels() = listOfNotNull(text, desc).map { it.filterNot(Char::isWhitespace) }
}
