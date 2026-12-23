package kr.co.lgcns.dotori

import kr.co.lgcns.dotori.data.remote.GuideTransport
import okhttp3.RequestBody.Companion.toRequestBody
import org.junit.Assert.*
import org.junit.Test

class GuideRuntimeTest {
    @Test fun duplicateFromAnotherEntryDoesNotStartTwice() {
        val runtime = GuideRuntime()
        val events = mutableListOf<GuideSource>()
        assertTrue(runtime.dispatch(GuideSource.HOME) { source, _ -> events += source })
        assertFalse(runtime.dispatch(GuideSource.TORI) { source, _ -> events += source })
        assertEquals(listOf(GuideSource.HOME), events)
    }

    @Test fun lateCompletionCannotReleaseNewInvocation() {
        val runtime = GuideRuntime()
        lateinit var old: () -> Unit
        runtime.dispatch(GuideSource.PROBE) { _, done -> old = done }
        old()
        assertTrue(runtime.dispatch(GuideSource.HOME) { _, _ -> })
        old()
        assertFalse(runtime.dispatch(GuideSource.HOME) { _, _ -> fail() })
    }

    @Test fun failedDeliveryAllowsRetry() {
        val runtime = GuideRuntime()
        val result = runCatching { runtime.dispatch(GuideSource.HOME) { _, _ -> error("closed") } }
        assertTrue(result.exceptionOrNull() is IllegalStateException)
        assertTrue(runtime.dispatch(GuideSource.TORI) { _, done -> done() })
    }

    @Test fun transportRefusesMissingSettingsAndInvalidInput() {
        assertNull(GuideTransport { null }.newCall("next", "{}".toRequestBody()))
        assertNull(GuideTransport.Connection.create("http://example.org", "a.b.c"))
        assertNull(GuideTransport.Connection.create("https://example.org", "invalid"))
    }

    @Test fun configuredTransportBlocksRawScreenButStillAllowsEnd() {
        val config = requireNotNull(GuideTransport.Connection.create("https://example.org", "a.b.c"))
        val transport = GuideTransport { config }
        val raw = "{}".toRequestBody()
        assertNull(transport.newCall("next", raw))
        val end = requireNotNull(transport.newCall("end", raw))
        assertEquals("/v1/guide/end", end.request().url.encodedPath)
        assertFalse(end.isExecuted())
    }

    @Test fun transportOnlyPreparesAllowedCallsWithoutSending() {
        val config = GuideTransport.Connection.create("https://example.org", "a.b.c")
        val transport = GuideTransport { config }
        val call = requireNotNull(transport.newCall("intent", "{}".toRequestBody()))
        assertFalse(call.isExecuted())
        assertEquals("/v1/guide/intent", call.request().url.encodedPath)
        assertEquals("no-store", call.request().header("Cache-Control"))
        assertTrue(runCatching { transport.newCall("../other", "{}".toRequestBody()) }.isFailure)
    }
}
