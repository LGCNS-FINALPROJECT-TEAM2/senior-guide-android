package kr.co.lgcns.dotori.data.remote

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class DeviceInfoTest {

    private fun resource(path: String): JsonObject {
        val text = requireNotNull(javaClass.classLoader?.getResource(path)) { "없음: $path" }.readText()
        return Json.parseToJsonElement(text).jsonObject
    }

    /** 석주님 12/22 실측(SM-S948N, 코레일톡 홈) 01 파일과 키 · 값이 같다. */
    @Test
    fun sameAsMeasuredSample() {
        val device = requireNotNull(DeviceInfo.of(1.0f, 1080, 2340))
        assertEquals(resource("device/korail-home-1222.json"), device.toJson())
    }

    @Test
    fun onlyThreeKeysAreSent() {
        val json = requireNotNull(DeviceInfo.of(1.3f, 1080, 2400)).toJson()
        assertEquals(DeviceInfo.KEYS.toSet(), json.keys)
        assertEquals(Json.parseToJsonElement("""{"fontScale":1.3,"screenW":1080,"screenH":2400}"""), json)
    }

    @Test
    fun manufacturerAndNavigationModeAreDropped() {
        val device = DeviceInfo.from(
            mapOf(
                "fontScale" to 1.0,
                "screenW" to 1080,
                "screenH" to 2340,
                "manufacturer" to "samsung",
                "model" to "SM-S948N",
                "androidVersion" to 17,
                "navigationMode" to "GESTURE",
            ),
        )
        val json = requireNotNull(device).toJson()
        val text = json.toString()
        assertEquals(DeviceInfo.KEYS.toSet(), json.keys)
        listOf("samsung", "SM-S948N", "GESTURE", "manufacturer", "navigationMode", "androidVersion", "model")
            .forEach { assertFalse("보내면 안 되는 값: $it", it in text) }
        assertEquals(resource("device/korail-home-1222.json"), json)
    }

    @Test
    fun badValuesAreNotSent() {
        assertNull(DeviceInfo.of(0f, 1080, 2340))
        assertNull(DeviceInfo.of(-1f, 1080, 2340))
        assertNull(DeviceInfo.of(Float.NaN, 1080, 2340))
        assertNull(DeviceInfo.of(Float.POSITIVE_INFINITY, 1080, 2340))
        assertNull(DeviceInfo.of(1f, 0, 2340))
        assertNull(DeviceInfo.of(1f, 1080, -1))
    }

    @Test
    fun missingOrWrongTypedKeysAreNotSent() {
        val ok = mapOf("fontScale" to 1.0, "screenW" to 1080, "screenH" to 2340)
        assertNotNull(DeviceInfo.from(ok))
        DeviceInfo.KEYS.forEach { assertNull("빠진 키: $it", DeviceInfo.from(ok - it)) }
        assertNull(DeviceInfo.from(ok + ("fontScale" to "1.0")))
        assertNull(DeviceInfo.from(ok + ("screenW" to 1080.5)))
        assertNull(DeviceInfo.from(ok + ("screenH" to null)))
    }
}
