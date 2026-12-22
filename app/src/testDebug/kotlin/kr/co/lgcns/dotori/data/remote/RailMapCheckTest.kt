package kr.co.lgcns.dotori.data.remote

import java.io.IOException
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Request
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.*
import org.junit.Test

class RailMapCheckTest {
    private val requests = mutableListOf<Request>()
    private val index = """{"apps":[{"package":"com.korail.talk","category":"TRAVEL_AND_LOCAL","map_version":6}]}"""
    private val file = """{
      "package":"com.korail.talk","schema_version":"c3/0.4.0","map_version":6,
      "published_at":"2026-12-21T10:00:00Z","app_version_range":{"from":"7.1.5","to":"7.1.10"},
      "match_defaults":{"min_overlap":0.5,"min_margin":null},
      "features":[{"key":"book","name":"예매","route":["HOME"],"done":{"screen":"HOME"}}],
      "screens":[{"key":"HOME","name":"홈","match":{"title":"예매"},"risk":"NONE"}],
      "edges":[]
    }"""

    private fun runCheck(
        body: String = file, version: String? = "7.1.10", list: String = index,
        listCode: Int = 200, fileCode: Int = 200, headers: Boolean = true,
        base: String = "https://example.org", cancel: Boolean = false, tag: Boolean = true,
    ): MapResult {
        requests.clear()
        val client = OkHttpClient.Builder().addInterceptor { chain ->
            val request = chain.request()
            requests += request
            val first = requests.size == 1
            val code = if (first) listCode else fileCode
            if (code == 0) throw IOException()
            Response.Builder().request(request).protocol(Protocol.HTTP_1_1)
                .apply {
                    if (headers) {
                        header("X-Trace-Id", "test")
                        if (!first && tag) header("ETag", "\"fixture\"")
                    }
                }
                .code(code).message("fixture").body((if (first) list else body).toResponseBody()).build()
        }.build()
        val check = RailMapCheck(base, "a.b.c", client)
        if (cancel) check.cancel()
        return check.run(version)
    }

    @Test fun fetchesOnlyTheIndexAndMatchingRailFile() {
        assertEquals(MapResult.Match(RAIL_PACKAGE, "7.1.10", 6, 1, 0), runCheck())
        assertTrue(requests.all { it.header("X-App-Version") == kr.co.lgcns.dotori.BuildConfig.VERSION_CODE.toString() })
        assertEquals(listOf("/v1/maps", "/v1/maps/com.korail.talk"), requests.map { it.url.encodedPath })
        assertNull(requests.first().url.query)
        assertEquals("appVersion=7.1.10", requests.last().url.query)
        assertTrue(requests.all { it.method == "GET" && it.header("Authorization") != null &&
            it.header("If-None-Match") == null && it.header("Cache-Control") == "no-store" })
        assertEquals(2, requests.mapNotNull { it.header("X-Trace-Id") }.distinct().size)
    }

    @Test fun missingOrUnknownVersionSendsNothing() {
        for (bad in listOf(null, "", "7.x", "7..5", "version7", "7.1.5.0.0.0.0.0.0", "1234567890")) {
            assertFalse(runCheck(version = bad) is MapResult.Match)
            assertTrue(requests.isEmpty())
        }
    }

    @Test fun enforcesServerVersionQueryLimitsBeforeAnyRequest() {
        val atLimit = "7.1.5-" + "a".repeat(114)
        assertTrue(runCheck(version = atLimit) is MapResult.Match)
        for (invalid in listOf(atLimit + "a", "7.1.5\tbeta", "7.1.5-beta\u007f")) {
            assertEquals(MapResult.Failure.UNSUPPORTED, runCheck(version = invalid))
            assertTrue(requests.isEmpty())
        }
    }

    @Test fun stopsOnIndexErrorsOrAmbiguity() {
        assertEquals(MapResult.HttpError(401, false), runCheck(listCode = 401))
        assertEquals(1, requests.size)
        val entry = index.substringAfter('[').substringBefore(']')
        for (list in listOf("{}", """{"apps":[]}""", """{"apps":[$entry,$entry]}""",
            index.replace(":6", ":null"), index.replace(":6", ":0"), index.replace(":6", ":6.1"),
            index.replace(":6", """:6,"app_version_range":{"from":"8.0"}"""))) {
            assertFalse(runCheck(list = list) is MapResult.Match)
            assertEquals(1, requests.size)
        }
    }

    @Test fun noFallbackSuccessOnHttpErrorsOrNetworkFailure() {
        for (code in listOf(302, 304, 401, 404, 503)) {
            assertEquals(MapResult.HttpError(code, true), runCheck(fileCode = code))
            assertEquals(2, requests.size)
        }
        assertEquals(MapResult.Failure.NETWORK, runCheck(fileCode = 0))
    }

    @Test fun checksRevisionPackageSchemaAndContents() {
        assertEquals(MapResult.Failure.WRONG_REVISION, runCheck(list = index.replace(":6", ":7")))
        for (bad in listOf("{", "[]", file.replace("com.korail.talk", "other"),
            file.replace("0.4.0", "0.3.0"), file.replace("2026-12-21", "invalid"),
            file.replace("0.5", "2"), file.replace("NONE", "WAIT"),
            file.replace("[\"HOME\"]", "[\"UNKNOWN\"]"), file.replace("[]", "[{}]"))) {
            assertEquals(MapResult.Failure.INVALID, runCheck(bad))
        }
    }

    @Test fun comparesNumberSegmentsAndInclusiveBounds() {
        assertTrue(runCheck(version = "7.1.5") is MapResult.Match)
        assertTrue(runCheck(version = "7.1.9") is MapResult.Match)
        assertTrue(runCheck(file.replace("\"7.1.10\"", "null"), "8.0") is MapResult.Match)
        assertEquals(MapResult.Failure.UNSUPPORTED, runCheck(version = "7.1.4"))
        assertEquals(MapResult.Failure.UNSUPPORTED, runCheck(version = "7.1.11"))
    }

    @Test fun keepsRawVersionAndSelectsRailOnly() {
        val mixed = index.replace("[{", """[{"package":"org.example","category":"COMMUNICATION","map_version":1},{"name":"기차",""")
        val raw = "7.1.5-beta +a%20"
        assertTrue(runCheck(version = raw, list = mixed) is MapResult.Match)
        assertEquals(raw, requests.last().url.queryParameter("appVersion"))
        assertTrue(runCheck(version = "7.1.5.0") is MapResult.Match)
    }

    @Test fun rejectsConflictingMetadataAndMissingHeaders() {
        val different = index.replace(":6", """:6,"app_version_range":{"from":"7.0"}""")
        assertEquals(MapResult.Failure.INVALID, runCheck(list = different))
        assertEquals(MapResult.Failure.HEADERS, runCheck(headers = false))
        assertEquals(1, requests.size)
        assertEquals(MapResult.Failure.HEADERS, runCheck(tag = false))
        assertEquals(2, requests.size)
    }

    @Test fun cancelledAndUnsafeOriginsNeverReachTransport() {
        assertEquals(MapResult.Failure.CANCELLED, runCheck(cancel = true))
        assertTrue(requests.isEmpty())
        for (base in listOf("http://example.org", "https://example.org/path", "https://user@example.org")) {
            assertEquals(MapResult.Failure.INVALID, runCheck(base = base))
            assertTrue(requests.isEmpty())
        }
    }
}
