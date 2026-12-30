package kr.co.lgcns.dotori

import java.time.Instant
import java.util.Base64
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonObject
import kr.co.lgcns.dotori.data.remote.BaeminTestClicks
import kr.co.lgcns.dotori.data.remote.MaplessElement
import kr.co.lgcns.dotori.data.remote.MaplessScreen
import kr.co.lgcns.dotori.perception.bounds.PixelBox
import kr.co.lgcns.dotori.perception.privacy.SafeBaeminReader
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class BaeminTestClickRecorderTest {
    private val logs = mutableListOf<String>()
    private val target = PixelBox(20, 120, 300, 200)
    private val traceId = "0123456789abcdef"
    private val screen = MaplessScreen(
        SafeBaeminReader.BAEMIN, "test-screen", 12,
        listOf(MaplessElement(7, MaplessElement.Role.BUTTON, target, "가상 메뉴", clickable = true)),
    )

    @Test fun ordinaryAccountCannotRecordEvenWithOptIn() {
        val recorder = baeminTestClickRecorder(credential("""{"sub":"acc_regular"}"""), true, logs::add)
        playScreenAndClick(recorder)
        assertNull(recorder)
        assertEquals(0, logs.size)
    }

    @Test fun testAccountWithoutOptInCannotRecord() {
        val recorder = baeminTestClickRecorder(credential("""{"sub":"acc_dev_1"}"""), false, logs::add)
        playScreenAndClick(recorder)
        assertNull(recorder)
        assertEquals(0, logs.size)
    }

    @Test fun missingOrMalformedSubjectCannotRecord() {
        for (payload in listOf("{}", """{"sub":1}""", """{"sub":"acc_dev_10"}""", "{")) {
            assertNull(baeminTestClickRecorder(credential(payload), true, logs::add))
        }
        assertNull(baeminTestClickRecorder("invalid-credential", true, logs::add))
        assertEquals(0, logs.size)
    }

    @Test fun optedInTestAccountRecordsTheObservedButtonAndFirstTrace() {
        val recorder = baeminTestClickRecorder(credential("""{"sub":"acc_dev_1"}"""), true, logs::add)
        playScreenAndClick(recorder)
        val entry = Json.parseToJsonElement(logs.single()).jsonObject
        assertEquals(setOf("time", "trace_id", "app", "tapped_idx"), entry.keys)
        assertEquals(JsonPrimitive(traceId), entry["trace_id"])
        assertEquals(JsonPrimitive(7), entry["tapped_idx"])
    }

    private fun playScreenAndClick(recorder: BaeminTestClicks?) {
        val submitted = recorder?.submitted(screen)
        recorder?.response(submitted, traceId)
        recorder?.response(submitted, "fedcba9876543210")
        recorder?.clicked(screen.window, Instant.parse("2026-12-29T01:00:00Z"), target, target)
    }

    // Synthetic credential. These tests never contact a server.
    private fun credential(payload: String): String {
        val encoded = Base64.getUrlEncoder().withoutPadding().encodeToString(payload.toByteArray())
        return "Bearer test-header.$encoded.test-signature"
    }
}
