package kr.co.lgcns.dotori.data.remote

import kr.co.lgcns.dotori.guide.engine.GuideProgress
import kr.co.lgcns.dotori.guide.response.C1Target
import kr.co.lgcns.dotori.guide.response.GuideAction
import kr.co.lgcns.dotori.perception.bounds.PixelBox
import kr.co.lgcns.dotori.perception.privacy.protectedLabel
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.add
import kotlinx.serialization.json.addJsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray

/** C1 `Element` 하나. 글자는 화면을 읽는 쪽이 개인정보를 이미 가린 값이다. */
internal data class MaplessElement(
    val idx: Int,
    val role: Role,
    val bounds: PixelBox,
    val text: String? = null,
    val desc: String? = null,
    val clickable: Boolean = false,
    /** 이 글자가 든 버튼의 번호. 버튼 이름이 자식 글자로 따로 잡히는 앱이 있다. */
    val parentIdx: Int? = null,
    val enabled: Boolean = true,
    val checked: Boolean? = null,
) {
    enum class Role { BUTTON, TEXT, INPUT, TAB, IMAGE, OTHER }

    val canTap get() = clickable && enabled
}

/**
 * 커넥톰이 없는 앱에서 한 번 읽은 화면. 새로 읽으면 새로 만든다.
 * [snapshotId]는 화면을 읽은 쪽이 붙인 번호다. 응답을 좌표로 바꿀 때 같은 번호인지 보므로 그대로 보낸다.
 */
internal class MaplessScreen(
    val packageName: String, val snapshotId: String, val window: Int, val elements: List<MaplessElement>,
) {
    /** 누를 수 있는 버튼. 글자 번호면 그 글자가 든 버튼을 찾는다. */
    private fun button(item: MaplessElement): MaplessElement? = when {
        item.canTap -> item
        item.clickable || item.parentIdx == null -> null
        else -> elements.singleOrNull { it.idx == item.parentIdx }
            ?.takeIf { it.canTap && it.bounds.contains(item.bounds) }
    }

    /** 보낼 수 없는 화면이면 null이다. 이름 있는 버튼이 하나도 없으면 분석할 수 없는 화면으로 본다. */
    fun payload(width: Int, height: Int): JsonObject? {
        val screen = PixelBox(0, 0, width, height)
        if (snapshotId.isBlank() || snapshotId.length > 64 || window < 0) return null
        if (elements.size !in 1..300 || elements.distinctBy { it.idx }.size != elements.size) return null
        if (elements.none { (!it.text.isNullOrBlank() || !it.desc.isNullOrBlank()) && button(it) != null }) return null
        for (item in elements) {
            if (item.idx < 0 || !item.bounds.valid || !screen.contains(item.bounds)) return null
            if (item.parentIdx != null && button(item) == null) return null
            // 입력 칸의 값은 가렸더라도 받지 않는다.
            if (item.role == MaplessElement.Role.INPUT && item.text != null) return null
            if (listOfNotNull(item.text, item.desc).any { it.length > 300 || protectedLabel(it) }) return null
        }
        return buildJsonObject {
            putJsonArray("elements") {
                for (item in elements) addJsonObject {
                    put("idx", item.idx)
                    put("role", item.role.name)
                    item.text?.let { put("text", it) }
                    item.desc?.let { put("desc", it) }
                    put("src", "A11Y")
                    put("clickable", item.clickable)
                    if (!item.enabled) put("enabled", false)
                    item.parentIdx?.let { put("parentIdx", it) }
                    item.checked?.let { put("checked", it) }
                    putJsonArray("bounds") { item.bounds.pixels().forEach { add(it) } }
                }
            }
        }
    }

    /** 서버가 고른 칸이 이 화면에서 누를 수 있는 그 칸인지 본다. */
    fun accepts(target: C1Target): Boolean {
        val item = elements.singleOrNull { it.idx == target.idx } ?: return false
        if (button(item) == null) return false
        return target.text.isNullOrBlank() || target.text == item.text || target.text == item.desc
    }
}

/** [screen]을 보고 받은 답. [firstLearning]은 이 안내에서 「익히는 중」을 알릴 첫 답에만 true다. */
internal class MaplessAnswer(val action: GuideAction, val screen: MaplessScreen, val firstLearning: Boolean) {
    /** 전체 단계 수를 모르므로 진척도를 숨긴다(APP-06-25). */
    val progress: GuideProgress? get() = null
}
