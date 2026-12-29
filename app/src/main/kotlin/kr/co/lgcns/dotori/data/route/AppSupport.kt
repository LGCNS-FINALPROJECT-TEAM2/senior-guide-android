package kr.co.lgcns.dotori.data.route

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull

/** 커넥톰이 폰에 없는 앱을 안내해도 되는지(C3 0.5.0 `getAppSupport`, APP-11-04). */
internal sealed interface AppSupport {
    /** 발행된 커넥톰이 있다. 커넥톰 없는 안내로 보내지 않는다. */
    data object Supported : AppSupport

    /** 커넥톰이 없다. 화면을 분석할 수 있을 때만 서버에 묻는다. */
    data object Learning : AppSupport

    /** 영구 제외(EXCLUDED)이거나 운영이 막았다(BLOCKED). [say]를 읽고 시작하지 않는다. */
    data class Refused(val say: String) : AppSupport

    /** 합의하지 않은 값이거나 답을 읽지 못했다. 시작하지 않고, 다시 물을 수 있다. */
    data object Hold : AppSupport

    companion object {
        const val DEFAULT_REFUSAL = "이 앱은 아직 안내해 드릴 수 없어요"

        /** 물어본 앱의 답이 아니면 쓰지 않는다. */
        fun read(packageName: String, raw: String): AppSupport {
            val body = runCatching { Json.parseToJsonElement(raw) }.getOrNull() as? JsonObject ?: return Hold
            if (body.text("package") != packageName) return Hold
            return when (body.text("support")) {
                "SUPPORTED" -> Supported
                "LEARNING" -> Learning
                // 이유가 빠져도 차단은 지킨다.
                "EXCLUDED", "BLOCKED" -> Refused(body.text("reason")?.takeIf { it.isNotBlank() && it.length <= 200 }
                    ?: DEFAULT_REFUSAL)
                else -> Hold
            }
        }

        private fun JsonObject.text(key: String) =
            (get(key) as? JsonPrimitive)?.takeIf { it.isString }?.contentOrNull
    }
}
