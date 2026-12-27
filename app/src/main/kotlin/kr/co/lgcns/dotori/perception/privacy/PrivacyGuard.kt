package kr.co.lgcns.dotori.perception.privacy

internal object PrivacyGuard {
    const val TICKET = "결제할 티켓"

    inline fun <T : Any> readLabels(blocked: Boolean, read: () -> T): T? =
        if (blocked) null else read()

    const val RAIL = "com.korail.talk"

    fun allows(packageName: CharSequence?, connected: Boolean, locked: Boolean,
               interactive: Boolean, protectedWindow: Boolean): Boolean =
        connected && !locked && interactive && !protectedWindow && packageName?.toString() == RAIL

    fun sensitive(editable: Boolean, password: Boolean, markedSensitive: Boolean) =
        editable || password || markedSensitive
}

// Stable semantic IDs. Only controls actually located on the device are emitted.
internal enum class RailControl(val idx: Int, val label: String) {
    FROM(3, "출발"), TO(4, "도착"), SEARCH(5, "열차 조회"),
    DATE(6, "가는날"), PEOPLE(7, "인원"), SEAT(8, "좌석");

    companion object {
        fun match(raw: String): RailControl? {
            val s = raw.trim()
            return when {
                s == "출발역" || s.startsWith("출발역 ") && s.contains("선택") -> FROM
                s == "도착역" || s.startsWith("도착역 ") && s.contains("선택") -> TO
                s in setOf("열차 조회", "열차조회", "조회하기", "열차 조회하기") -> SEARCH
                s.startsWith("가는날,") || s == "가는날" -> DATE
                s.startsWith("인원,") -> PEOPLE
                s.startsWith("좌석,") -> SEAT
                else -> null
            }
        }
    }
}

internal fun isStationTitle(label: String) = when (label.trim()) {
    "출발역 선택", "도착역 선택" -> true
    else -> false
}

internal fun protectedLabel(s: String): Boolean {
    val compact = s.filterNot(Char::isWhitespace)
    return listOf("비밀번호","카드번호","결제수단","결제할티켓","본인인증","인증번호","휴대폰인증",
        "로그인상태유지","아이디입력","약관전체동의","계좌번호","송금하기","회원가입").any { it in compact }
}

internal data class RailFrame(
    val window: Int,
    val buttons: Map<RailControl, List<Int>>,
    val childBounds: Map<RailControl, List<Int>> = emptyMap(),
) {
    fun valid(width: Int, height: Int): Boolean {
        if (!buttons.keys.containsAll(listOf(RailControl.FROM, RailControl.TO, RailControl.SEARCH))) return false
        val boxes = buttons.values.toList()
        if (boxes.any { it.size != 4 }) return false
        for ((control, child) in childBounds) {
            val parent = buttons[control] ?: return false
            if (child.size != 4 || child[0] < parent[0] || child[1] < parent[1] ||
                child[2] > parent[2] || child[3] > parent[3] ||
                child[0] >= child[2] || child[1] >= child[3]) return false
        }
        return boxes.all { (l,t,r,b) -> l >= 0 && t >= 0 && l < r && t < b && r <= width && b <= height } &&
            boxes.indices.all { i ->
                val (l,t,r,b) = boxes[i]
                boxes.drop(i + 1).none { (x,y,u,v) -> x < r && u > l && y < b && v > t }
            }
    }

}
