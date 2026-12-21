package kr.co.lgcns.dotori

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.google.gson.JsonElement
import com.google.gson.JsonObject

// Count unexpected keys at each P1 boundary, never copy their names or values.
// A forbidden subtree counts once at its first forbidden key.
internal fun forbiddenFields(body: JsonObject): Int {
    fun JsonElement?.extra(vararg allowed: String): Int =
        if (this != null && isJsonObject) asJsonObject.keySet().count { it !in allowed } else 0

    fun JsonElement?.field(name: String) =
        if (this != null && isJsonObject) asJsonObject[name] else null

    val screen = body["screen"]
    val rows = screen.field("elements")
    val goal = body["goal"]
    return body.keySet().count { it !in nextFields } +
        body["app"].extra("package", "versionName", "versionCode") +
        goal.extra("task", "slots") + goal.field("slots").extra("arrival") +
        screen.extra("elements") +
        if (rows != null && rows.isJsonArray) rows.asJsonArray.sumOf {
            it.extra("idx", "text", "role", "src", "clickable", "bounds")
        } else 0
}

// One instance per live capture. Only fixed labels, public control numbers and verdicts survive.
internal class RailEvidence {
    private var inspection by mutableStateOf("")
    private var response by mutableStateOf("")
    private var target by mutableStateOf("")
    private var drawn by mutableStateOf<RailControl?>(null)
    private var marks by mutableIntStateOf(0)
    private var from: Int? = null
    private var matched = false
    private var attempt = 0

    fun check(outgoing: JsonObject, audit: RailAudit) {
        attempt++
        response = ""
        target = ""
        drawn = null
        marks = 0
        matched = false
        from = null
        val forbidden = forbiddenFields(outgoing)
        val prefix = "21 · 금지 필드 ${forbidden}개"
        inspection = "$prefix · 전송 전 검사 미통과"
        verifyNext(outgoing, audit)
        // verifyNext requires an exact match to the canonical BUTTONS_ONLY payload.
        val rows = outgoing.getAsJsonObject("screen").getAsJsonArray("elements")
        val controls = rows.map { row ->
            RailControl.entries.single { it.idx == row.asJsonObject["idx"].asInt }
        }
        from = controls.singleOrNull { it == RailControl.FROM }?.idx
        val labels = controls.joinToString(" · ") { "${it.idx} ${it.label}" }
        inspection = "$prefix · 허용 필드와 고정값 검사 통과\n화면 전송 범위 · 공개 버튼과 위치만\n" +
            "20 · 요소 ${rows.size()}개 · 클릭 가능 BUTTON ${controls.size}개 · 출발 idx ${from ?: "없음"}\n$labels"
        response = "응답 미확인"
    }

    fun compare(request: JsonObject, reply: JsonObject) {
        val requestOk = request.str("requestId") == reply.str("requestId")
        val screenOk = request.str("snapshotId") == reply.str("snapshotId")
        fun verdict(ok: Boolean) = if (ok) "일치" else "불일치"
        response = "요청 번호 ${verdict(requestOk)} · 화면 번호 ${verdict(screenOk)}"
        if (!requestOk || !screenOk) return
        if (reply.str("status") == "WAIT") {
            target = "WAIT · 재조회 대기"
            return
        }
        val item = reply["target"]?.takeIf { it.isJsonObject }?.asJsonObject
        if (reply.str("status") != "GUIDE" || item == null) {
            target = "GUIDE 대상 없음"
            return
        }
        val idx = item.str("idx")?.toIntOrNull()
        val control = RailControl.entries.firstOrNull { it.idx == idx }
        val text = item.str("text")
        val label = when {
            text.isNullOrBlank() -> "없음"
            control != null && text == control.label -> "일치"
            else -> "불일치"
        }
        matched = from != null && idx == from && label != "불일치"
        target = "target.idx ${control?.idx ?: "목록 밖 또는 없음"} · 출발 번호 ${verdict(from != null && from == idx)} · target.text $label"
    }

    fun onDrawn(control: RailControl) {
        marks++
        drawn = control
    }

    fun summary(): String = buildString {
        appendLine("화면 대조 · 이번 전송 시도 ${attempt}회차")
        appendLine(inspection)
        appendLine(response)
        appendLine("23 · " + target.ifBlank { "대상 확인 전" })
        appendLine(drawn?.let { "강조 그리기 ${marks}개 · ${it.label}" } ?: "강조 그리기 미확인")
        append(if (matched && marks == 1 && drawn == RailControl.FROM) "출발 단일 강조 일치" else "출발 단일 강조 미확인")
    }
}
