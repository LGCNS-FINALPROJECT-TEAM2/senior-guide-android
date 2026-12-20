package kr.co.lgcns.dotori.perception.privacy

import kotlinx.serialization.json.*

/** Only canonical labels and measured rectangles can cross the screen boundary. */
internal object PayloadValidator {
    enum class Contract { BUTTONS_ONLY, A11Y_PARENT }
    fun screen(frame: RailFrame, contract: Contract): JsonObject {
        require(frame.valid(Int.MAX_VALUE, Int.MAX_VALUE))
        return buildJsonObject {
            putJsonArray("elements") {
                for ((control, box) in frame.buttons.toSortedMap()) {
                    add(element(control, box, null))
                    val child = frame.childBounds[control]
                    if (contract == Contract.A11Y_PARENT && child != null) {
                        add(element(control, child, control.idx))
                    }
                }
            }
        }
    }

    private fun element(control: RailControl, box: List<Int>, parent: Int?) = buildJsonObject {
        put("idx", if (parent == null) control.idx else control.idx + 100)
        put("text", control.label)
        put("role", if (parent == null) "BUTTON" else "TEXT")
        put("src", "A11Y")
        put("clickable", parent == null)
        putJsonArray("bounds") { box.forEach { add(it) } }
        if (parent != null) put("parentIdx", parent)
    }

    fun matches(frame: RailFrame, app: JsonElement?, body: JsonElement?, version: String, code: Long,
                contract: Contract = Contract.BUTTONS_ONLY): Boolean {
        val expected = buildJsonObject {
            put("package", PrivacyGuard.RAIL)
            put("versionName", version)
            put("versionCode", code)
        }
        return app == expected && frame.valid(Int.MAX_VALUE, Int.MAX_VALUE) &&
            body == screen(frame, contract)
    }
}
