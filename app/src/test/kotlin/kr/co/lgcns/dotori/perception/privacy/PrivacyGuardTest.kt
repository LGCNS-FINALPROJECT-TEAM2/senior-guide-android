package kr.co.lgcns.dotori.perception.privacy

import kr.co.lgcns.dotori.data.remote.GuideTransport
import kr.co.lgcns.dotori.guide.session.GuideCloseGate
import kotlinx.serialization.json.*
import okhttp3.RequestBody.Companion.toRequestBody
import org.junit.Assert.*
import org.junit.Test

class PrivacyGuardTest {
    private val frame = RailFrame(12, mapOf(
        RailControl.FROM to listOf(0,0,100,80),
        RailControl.TO to listOf(110,0,200,80),
        RailControl.SEARCH to listOf(0,90,200,160),
    ), mapOf(RailControl.FROM to listOf(5,5,56,30)))

    @Test fun refuseExcludedLockedAndSensitiveWindows() {
        val rail = PrivacyGuard.RAIL
        assertTrue(PrivacyGuard.allows(rail, true, false, true, false))
        assertFalse(PrivacyGuard.allows("example.other", true, false, true, false))
        assertFalse(PrivacyGuard.allows(null, true, false, true, false))
        assertFalse(PrivacyGuard.allows(rail, false, false, true, false))
        assertFalse(PrivacyGuard.allows(rail, true, true, true, false))
        assertFalse(PrivacyGuard.allows(rail, true, false, false, false))
        assertFalse(PrivacyGuard.allows(rail, true, false, true, true))
        assertTrue(PrivacyGuard.sensitive(false, true, false))
        assertTrue(PrivacyGuard.sensitive(false, false, true))
        assertTrue(PrivacyGuard.sensitive(true, false, false))
    }

    @Test fun parentOnlyOnVerifiedNonClickableTextForSupportedContracts() {
        val legacy = PayloadValidator.screen(frame, PayloadValidator.Contract.BUTTONS_ONLY)
        assertFalse(legacy.toString().contains("parentIdx"))
        val extended = PayloadValidator.screen(frame, PayloadValidator.Contract.A11Y_PARENT)
        val rows = extended.getValue("elements").jsonArray.map { it.jsonObject }
        val child = rows.single { "parentIdx" in it }
        assertEquals(JsonPrimitive(false), child["clickable"])
        val parent = rows.single { it["idx"] == child["parentIdx"] }
        assertEquals(JsonPrimitive(true), parent["clickable"])
        assertEquals(JsonPrimitive("출발"), parent["text"])
        assertNotEquals(parent["bounds"], child["bounds"])
        assertFalse(frame.copy(childBounds = mapOf(RailControl.FROM to listOf(0,0,150,60))).valid(300,300))
    }

    @Test fun rejectArbitraryNextEvenWithAConfiguredServer() {
        val transport = GuideTransport { GuideTransport.Connection.create("https://example.org", "a.b.c") }
        assertNull(transport.newCall("next", "{}".toRequestBody()))
    }

    @Test fun enteringInterruptionDoesNotCloseAndDoubleCloseOnlyClaimsOnce() {
        val gate = GuideCloseGate()
        assertFalse(gate.claim(GuideCloseGate.Event.INTERRUPTED, "example"))
        assertFalse(gate.claim(GuideCloseGate.Event.CLOSE, " "))
        assertTrue(gate.claim(GuideCloseGate.Event.CLOSE, "example"))
        assertFalse(gate.claim(GuideCloseGate.Event.CLOSE, "example"))
    }
}
