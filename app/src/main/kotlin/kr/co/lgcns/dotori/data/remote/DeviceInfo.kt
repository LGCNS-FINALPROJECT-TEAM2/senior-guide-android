package kr.co.lgcns.dotori.data.remote

import android.content.Context
import android.view.WindowManager
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

/**
 * 요청의 `device` 칸에 넣을 기기 정보(3.5.1.2).
 *
 * 서버로 보내는 키는 [KEYS] 세 개뿐이다. 제조사, 모델, Android 버전, 탐색 방식(제스처 · 버튼)은
 * 받아도 버리고 보내지 않는다. 화면 크기는 축소하기 전 실제 픽셀이고, 접근성 좌표와 같은 기준이다.
 *
 * 이 클래스는 값만 만든다. 요청에 붙여 보내는 일은 전송 쪽(3.5.2.3)이 한다.
 */
internal class DeviceInfo private constructor(
    val fontScale: Float,
    val screenW: Int,
    val screenH: Int,
) {
    fun toJson(): JsonObject = buildJsonObject {
        put("fontScale", fontScale)
        put("screenW", screenW)
        put("screenH", screenH)
    }

    override fun equals(other: Any?) = other is DeviceInfo &&
        other.fontScale == fontScale && other.screenW == screenW && other.screenH == screenH

    override fun hashCode() = (fontScale.hashCode() * 31 + screenW) * 31 + screenH

    override fun toString() = "DeviceInfo(fontScale=$fontScale, screenW=$screenW, screenH=$screenH)"

    companion object {
        val KEYS = listOf("fontScale", "screenW", "screenH")

        /** 값이 하나라도 이상하면(0 이하, 숫자가 아님) 보내지 않도록 null을 돌려준다. */
        fun of(fontScale: Float, screenW: Int, screenH: Int): DeviceInfo? =
            if (fontScale.isFinite() && fontScale > 0f && screenW > 0 && screenH > 0) {
                DeviceInfo(fontScale, screenW, screenH)
            } else null

        /**
         * 이름표가 붙은 값 묶음에서 세 키만 골라 만든다. 나머지 키(제조사, 탐색 방식 등)는 버린다.
         * 세 키 중 하나라도 없거나 숫자가 아니면 null.
         */
        fun from(values: Map<String, Any?>): DeviceInfo? {
            val scale = (values["fontScale"] as? Number)?.toFloat() ?: return null
            val w = (values["screenW"] as? Number)?.wholeOrNull() ?: return null
            val h = (values["screenH"] as? Number)?.wholeOrNull() ?: return null
            return of(scale, w, h)
        }

        /** 지금 기기에서 읽는다. 글자 배율은 설정값, 화면 크기는 창 최대 크기(픽셀)다. */
        fun read(context: Context): DeviceInfo? {
            val bounds = context.getSystemService(WindowManager::class.java)
                ?.maximumWindowMetrics?.bounds ?: return null
            return of(context.resources.configuration.fontScale, bounds.width(), bounds.height())
        }

        private fun Number.wholeOrNull(): Int? {
            val d = toDouble()
            return if (d.isFinite() && d == Math.rint(d) && d in 1.0..Int.MAX_VALUE.toDouble()) d.toInt() else null
        }
    }
}
