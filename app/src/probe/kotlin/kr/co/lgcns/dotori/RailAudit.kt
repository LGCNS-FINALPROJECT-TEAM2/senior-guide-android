package kr.co.lgcns.dotori

import com.google.gson.JsonObject
import com.google.gson.JsonPrimitive

// Count full tree reads after stabilization separately from window identity checks.
internal class RailWatch(private val expected: RailFrame, private val read: () -> RailFrame?) {
    var reads = 0
        private set

    fun current(full: Boolean, changed: Boolean): Boolean {
        if (!full && !changed) return true
        reads++
        return read() == expected
    }
}

private val nextFields = setOf("app", "screen", "requestId", "snapshotId", "sessionId", "stuck", "goal")
internal fun fixedRailGoal() = JsonObject().apply {
    addProperty("task", "book_ticket")
    add("slots", JsonObject().apply { addProperty("arrival", "부산") })
}

internal fun verifyNext(body: JsonObject, audit: RailAudit?) {
    val allowed = if (audit == null) nextFields + "device" else nextFields
    val ids = listOf("requestId", "snapshotId", "sessionId")
    val validIds = ids.all { key ->
        val value = body[key]
        value != null && value.isJsonPrimitive && value.asJsonPrimitive.isString && value.asString.isNotBlank()
    }
    if (!validIds || !allowed.containsAll(body.keySet()) ||
        body["stuck"] !in setOf(JsonPrimitive("NONE"), JsonPrimitive("WAITING")) ||
        (body.has("goal") && body["goal"] != fixedRailGoal()))
        throw GuideFailure("전송 중단 · 차단 1건")
    if (audit != null) {
        audit.verify(body)
    } else {
        // P0 is a bundled synthetic screen, never a fallback for a live capture.
        if (listOf("app", "screen", "device").any { body[it] != sample[it] })
            throw GuideFailure("합성 화면 전송 중단 · 차단 1건")
    }
}

// Only these counters may be copied to the diagnostic panel.
internal data class RailCounts(val elements: Int, val buttons: Int, val rejected: Int) {
    fun summary() = "전체 요소 ${elements}개 · 버튼 ${buttons}개 · 차단 ${rejected}건"
}

internal fun screenCounts(body: JsonObject): RailCounts {
    val screen = body["screen"]?.takeIf { it.isJsonObject }?.asJsonObject
    val items = screen?.get("elements")?.takeIf { it.isJsonArray }?.asJsonArray
        ?: return RailCounts(0, 0, 1)
    val buttons = items.count {
        it.isJsonObject && it.asJsonObject["role"] == JsonPrimitive("BUTTON") &&
            it.asJsonObject["clickable"] == JsonPrimitive(true)
    }
    return RailCounts(items.size(), buttons, 0)
}

// Independent allowlist at the transport boundary. Never include rejected values in errors.
internal class RailAudit(
    private val frame: RailFrame,
    private val version: String,
    private val code: Long,
    private val current: () -> Boolean,
) {
    private val fields = setOf("idx", "role", "text", "src", "clickable", "bounds")

    fun verify(body: JsonObject) {
        if (!matches(body)) {
            throw GuideFailure("전송 중단 · " + screenCounts(body).copy(rejected = 1).summary())
        }
        if (!current()) throw GuideFailure("화면이 변경되어 전송을 중단했습니다.")
    }

    private fun matches(body: JsonObject): Boolean {
        val app = body["app"]?.takeIf { it.isJsonObject }?.asJsonObject ?: return false
        if (app.keySet() != setOf("package", "versionName", "versionCode") ||
            app["package"] != JsonPrimitive(RAIL) ||
            app["versionName"] != JsonPrimitive(version) ||
            app["versionCode"].toString() != code.toString()) return false
        val screen = body["screen"]?.takeIf { it.isJsonObject }?.asJsonObject ?: return false
        if (screen.keySet() != setOf("elements")) return false
        val items = screen["elements"].takeIf { it.isJsonArray }?.asJsonArray ?: return false
        if (items.size() != frame.buttons.size || items.size() == 0) return false
        return frame.buttons.toSortedMap().entries.withIndex().all { (i, entry) ->
            val row = items[i].takeIf { it.isJsonObject }?.asJsonObject ?: return@all false
            val control = entry.key
            row.keySet() == fields &&
                row["idx"].toString() == control.idx.toString() &&
                row["role"] == JsonPrimitive("BUTTON") &&
                row["text"] == JsonPrimitive(control.label) &&
                row["src"] == JsonPrimitive("A11Y") &&
                row["clickable"] == JsonPrimitive(true) &&
                row["bounds"].toString() == entry.value.joinToString(",", "[", "]")
        }
    }
}
