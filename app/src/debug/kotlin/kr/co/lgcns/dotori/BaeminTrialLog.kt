package kr.co.lgcns.dotori

import kr.co.lgcns.dotori.data.remote.MaplessElement
import kr.co.lgcns.dotori.data.remote.MaplessScreen
import kr.co.lgcns.dotori.guide.response.GuideAction
import kr.co.lgcns.dotori.perception.bounds.PixelBox
import kr.co.lgcns.dotori.perception.bounds.Position

/**
 * 배민 실기기 시험 기록에 쓸 말(Debug 전용). 개수, 후보 번호, 종류, 있음·없음, 추적번호만 만든다.
 * 화면 글자, 추천어, 메뉴 이름, 주소, 인증값은 넣지 않는다.
 */
internal object BaeminTrialLog {
    const val TAG = "DotoriTrial"

    /** [wanted]는 요청한 메뉴 이름 등 목표 값이다. 기록에는 들어 있는지만 남긴다. */
    fun screen(screen: MaplessScreen, wanted: List<String>): String {
        val buttons = screen.elements.filter { it.canTap }
        val search = buttons.firstOrNull { item -> item.labels().any { it.startsWith("검색 버튼") } }
        val boxes = search?.let { box -> buttons.filter { it.bounds.sameSpot(box.bounds) } }.orEmpty().map { it.idx }
        val label = search?.labels().orEmpty().joinToString("").compact()
        val hasMenu = wanted.map { it.compact() }.any { it.length >= 2 && it in label }
        return "보냄 후보=${screen.elements.size} 버튼=${buttons.size} 가린칸=${screen.elements.count { item -> item.labels().any { "[가림]" in it } }} 검색칸번호=$boxes 요청메뉴명=${if (hasMenu) "있음" else "없음"}"
    }

    fun answer(action: GuideAction): String {
        val reason = when (action) {
            is GuideAction.PickByUser -> action.reason
            is GuideAction.Stop -> action.reason
            is GuideAction.Wait -> action.reason
            is GuideAction.Reject -> action.cause.name
            else -> null
        }
        return "답 ${action.javaClass.simpleName}" + (reason?.let { " 이유=${it.code()}" } ?: "")
    }

    fun position(value: Position) = when (value) {
        is Position.Highlight -> "위치 강조 ${value.bounds.pixels()}"
        else -> "위치 보류=$value"
    }

    fun response(path: String, status: Int?, trace: String?) =
        "통신 ${path.substringAfterLast('/')} HTTP=${status ?: "응답없음"} 추적번호=${trace?.code() ?: "없음"}"

    /** 서버가 준 값은 코드 모양일 때만 남긴다. */
    private fun String.code() = takeIf { it.length <= 64 && it.matches(Regex("[A-Za-z0-9_-]+")) } ?: "형식다름"

    private fun String.compact() = filterNot(Char::isWhitespace)
    private fun MaplessElement.labels() = listOfNotNull(text, desc)

    /** 겹친 넓이가 작은 칸의 절반을 넘고, 두 칸의 크기가 비슷한지. 화면 전체를 감싼 칸은 뺀다. */
    private fun PixelBox.sameSpot(other: PixelBox): Boolean {
        val width = minOf(right, other.right) - maxOf(left, other.left)
        val height = minOf(bottom, other.bottom) - maxOf(top, other.top)
        if (width <= 0 || height <= 0) return false
        val small = minOf(area(this), area(other))
        return width.toLong() * height * 2 > small && maxOf(area(this), area(other)) <= small * 3
    }

    private fun area(box: PixelBox) = (box.right - box.left).toLong() * (box.bottom - box.top)
}
