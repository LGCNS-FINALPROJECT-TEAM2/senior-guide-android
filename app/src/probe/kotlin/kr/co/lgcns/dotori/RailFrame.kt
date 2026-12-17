package kr.co.lgcns.dotori

import com.google.gson.JsonArray
import com.google.gson.JsonObject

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

internal fun protectedLabel(s: String): Boolean {
    val compact = s.filterNot(Char::isWhitespace)
    return listOf("비밀번호","카드번호","결제수단","결제할티켓","본인인증","인증번호","휴대폰인증",
        "로그인상태유지","아이디입력","약관전체동의","계좌번호","송금하기","회원가입").any { it in compact }
}

internal data class RailFrame(val window: Int, val buttons: Map<RailControl, List<Int>>) {
    fun valid(width: Int, height: Int): Boolean {
        if (!buttons.keys.containsAll(listOf(RailControl.FROM, RailControl.TO, RailControl.SEARCH))) return false
        val boxes = buttons.values.toList()
        return boxes.all { (l,t,r,b) -> l >= 0 && t >= 0 && l < r && t < b && r <= width && b <= height } &&
            boxes.indices.all { i ->
                val (l,t,r,b) = boxes[i]
                boxes.drop(i + 1).none { (x,y,u,v) -> x < r && u > l && y < b && v > t }
            }
    }

    // Never serialize raw text, content descriptions, editable values, view IDs or the view tree.
    fun payload(version: String, code: Long) = JsonObject().apply {
        add("app", JsonObject().apply {
            addProperty("package", RAIL)
            addProperty("versionName", version)
            addProperty("versionCode", code)
        })
        add("screen", JsonObject().apply {
            add("elements", JsonArray().apply {
                for ((control, box) in buttons.toSortedMap()) add(JsonObject().apply {
                    addProperty("idx", control.idx)
                    addProperty("text", control.label)
                    addProperty("role", "BUTTON")
                    addProperty("src", "A11Y")
                    addProperty("clickable", true)
                    add("bounds", JsonArray().apply { box.forEach { add(it) } })
                })
            })
        })
    }
}
