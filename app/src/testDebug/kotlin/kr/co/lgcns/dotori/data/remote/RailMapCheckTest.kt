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
    private val index = """{"apps":[{"package":"com.korail.talk","name":"코레일톡","category":"TRAVEL_AND_LOCAL","map_version":8}]}"""
    private val file = """{
      "package":"com.korail.talk","category":"TRAVEL_AND_LOCAL","schema_version":"c3/0.5.0","map_version":7,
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
        fileTag: String? = null,
        cache: RailMapCheckCache = RailMapCheckCache(),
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
                        if (!first && tag) {
                            val encoded = java.net.URLEncoder.encode(version.orEmpty(), "UTF-8")
                                .replace("+", "%20").replace("*", "%2A").replace("%7E", "~")
                            header("ETag", fileTag ?: "\"com.korail.talk-v7-$encoded\"")
                        }
                    }
                }
                .code(code).message("fixture").body((if (first) list else body).toResponseBody()).build()
        }.build()
        val check = RailMapCheck(base, "a.b.c", client, cache)
        if (cancel) check.cancel()
        return check.run(version)
    }

    private val category = """"category":"TRAVEL_AND_LOCAL","""
    private val unknown = """"category":null,"""
    private val missing = ""

    private fun checkCategories(inList: String, inFile: String, accepted: Boolean) {
        val result = runCheck(list = index.replace(category, inList), body = file.replace(category, inFile))
        val expected = if (accepted) MapResult.Match(RAIL_PACKAGE, "7.1.10", 7, 1, 0) else MapResult.Failure.INVALID
        assertEquals(expected, result)
        assertEquals(if (inList == missing) 1 else 2, requests.size)
    }

    @Test fun categoryValueValue() = checkCategories(category, category, true)
    @Test fun categoryValueNull() = checkCategories(category, unknown, true)
    @Test fun categoryValueMissing() = checkCategories(category, missing, false)
    @Test fun categoryNullValue() = checkCategories(unknown, category, true)
    @Test fun categoryNullNull() = checkCategories(unknown, unknown, true)
    @Test fun categoryNullMissing() = checkCategories(unknown, missing, false)
    @Test fun categoryMissingValue() = checkCategories(missing, category, false)
    @Test fun categoryMissingNull() = checkCategories(missing, unknown, false)
    @Test fun categoryMissingMissing() = checkCategories(missing, missing, false)

    @Test fun categoryRejectsInvalidValuesButAllowsNullForAnotherApp() {
        for (bad in listOf("123", "\"null\"", "\"UNKNOWN\"", "false")) {
            val field = "\"category\":$bad,"
            assertEquals(MapResult.Failure.INVALID, runCheck(list = index.replace(category, field)))
            assertEquals(1, requests.size)
            assertEquals(MapResult.Failure.INVALID, runCheck(body = file.replace(category, field)))
            assertEquals(2, requests.size)
        }
        val mixed = index.replace("[{", """[{"package":"org.example","name":"시험 앱","category":null,"map_version":null},{""")
        assertTrue(runCheck(list = mixed) is MapResult.Match)
    }

    @Test fun fetchesOnlyTheIndexAndMatchingRailFile() {
        assertEquals(MapResult.Match(RAIL_PACKAGE, "7.1.10", 7, 1, 0), runCheck())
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
        val atLimit = "7.1.5-" + "a".repeat(94)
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
        for (list in listOf("{}", """{"apps":[$entry,$entry]}""",
            index.replace(":8", ":0"), index.replace(":8", ":8.1"))) {
            assertFalse(runCheck(list = list) is MapResult.Match)
            assertEquals(1, requests.size)
        }
    }

    @Test fun noFallbackSuccessOnHttpErrorsOrNetworkFailure() {
        for (code in listOf(302, 304, 401, 503)) {
            assertEquals(MapResult.HttpError(code, true), runCheck(fileCode = code))
            assertEquals(2, requests.size)
        }
        assertEquals(MapResult.Failure.NO_MAP, runCheck(fileCode = 404))
        assertEquals(MapResult.Failure.NETWORK, runCheck(fileCode = 0))
    }

    @Test fun checksPackageSchemaAndContents() {
        for (bad in listOf("{", "[]", file.replace("com.korail.talk", "other"),
            file.replace("0.5.0", "0.4.0"), file.replace("2026-12-21", "invalid"),
            file.replace("0.5", "2"), file.replace("NONE", "WAIT"),
            file.replace("[\"HOME\"]", "[\"UNKNOWN\"]"), file.replace("[]", "[{}]"))) {
            assertEquals(MapResult.Failure.INVALID, runCheck(bad))
        }
    }

    @Test fun comparesNumberSegmentsAndInclusiveBounds() {
        assertTrue(runCheck(version = "7.1.5") is MapResult.Match)
        assertTrue(runCheck(version = "7.1.9") is MapResult.Match)
        assertEquals(MapResult.Failure.INVALID, runCheck(file.replace("\"7.1.10\"", "null"), "8.0"))
        assertEquals(MapResult.Failure.INVALID, runCheck(file.replace(",\"to\":\"7.1.10\"", "")))
        assertEquals(MapResult.Failure.INVALID, runCheck(file.replace("\"7.1.10\"", "\"7.1.4\"")))
        assertEquals(MapResult.Failure.UNSUPPORTED, runCheck(version = "7.1.4"))
        assertEquals(MapResult.Failure.UNSUPPORTED, runCheck(version = "7.1.11"))
    }

    @Test fun acceptsTheCompatibleV7EvenWhenTheIndexAdvertisesV8ForAnotherVersion() {
        val latest = index.replace(":8", """:8,"app_version_range":{"from":"7.1.6","to":"7.1.6"}""")
        val v7 = file.replace("7.1.10", "7.1.5")
        assertEquals(MapResult.Match(RAIL_PACKAGE, "7.1.5", 7, 1, 0), runCheck(v7, "7.1.5", latest))
        assertEquals("7.1.5", requests.last().url.queryParameter("appVersion"))
        assertEquals(MapResult.Failure.UNSUPPORTED, runCheck(v7, "7.1.6", latest))
    }

    @Test fun indexWithoutAReleaseStillAsksTheInstalledVersionEndpoint() {
        for (empty in listOf(index.replace(":8", ":null"), """{"apps":[]}""")) {
            assertEquals(MapResult.Failure.NO_MAP, runCheck(list = empty, fileCode = 404))
            assertEquals(2, requests.size)
        }
    }

    @Test fun unchangedIndexRevalidatesAnd404PreventsAnyReuse() {
        val cache = RailMapCheckCache()
        val verified = MapResult.Match(RAIL_PACKAGE, "7.1.10", 7, 1, 0)
        assertEquals(verified, runCheck(cache = cache))
        assertEquals(verified.copy(revalidated = true), runCheck(fileCode = 304, tag = false, cache = cache))
        val knownTag = "\"com.korail.talk-v7-7.1.10\""
        assertEquals(knownTag, requests.last().header("If-None-Match"))
        assertNull(requests.first().header("If-None-Match"))

        assertEquals(MapResult.Failure.HEADERS, runCheck(fileCode = 304, fileTag = "\"different\"", cache = cache))
        assertEquals(MapResult.Failure.NO_MAP, runCheck(fileCode = 404, cache = cache))
        assertEquals(knownTag, requests.last().header("If-None-Match"))
        assertEquals(MapResult.HttpError(503, true), runCheck(fileCode = 503, cache = cache))
        assertNull(requests.last().header("If-None-Match"))
        assertEquals(MapResult.Failure.NETWORK, runCheck(fileCode = 0, cache = cache))
        assertNull(requests.last().header("If-None-Match"))
        assertEquals(MapResult.HttpError(304, true), runCheck(fileCode = 304, cache = cache))
        assertNull(requests.last().header("If-None-Match"))
    }

    @Test fun acceptsAReplacementAfterWithdrawalAndUsesItsTagOnTheNextCheck() {
        val cache = RailMapCheckCache()
        assertTrue(runCheck(cache = cache) is MapResult.Match)
        assertEquals(MapResult.Failure.NO_MAP, runCheck(fileCode = 404, cache = cache))
        val replacement = file.replace("\"map_version\":7", "\"map_version\":8")
        val tag = "\"com.korail.talk-v8-7.1.10\""
        val verified = MapResult.Match(RAIL_PACKAGE, "7.1.10", 8, 1, 0)
        assertEquals(verified, runCheck(replacement, fileTag = tag, cache = cache))
        assertNull(requests.last().header("If-None-Match"))
        assertEquals(verified.copy(revalidated = true), runCheck(fileCode = 304, tag = false, cache = cache))
        assertEquals(tag, requests.last().header("If-None-Match"))
    }

    @Test fun neverSendsThePreviousTagAfterAnInstalledVersionOrServerChange() {
        val cache = RailMapCheckCache()
        assertTrue(runCheck(cache = cache) is MapResult.Match)
        // Raw version names go in the ETag, even when their numeric parts compare equal.
        assertTrue(runCheck(version = "7.1.10.0", cache = cache) is MapResult.Match)
        assertNull(requests.last().header("If-None-Match"))
        assertTrue(runCheck(version = "7.1.10.0", base = "https://other.example.org", cache = cache) is MapResult.Match)
        assertNull(requests.last().header("If-None-Match"))
    }

    @Test fun keepsRawVersionAndSelectsRailOnly() {
        val mixed = index.replace("[{", """[{"package":"org.example","name":"시험 앱","category":"COMMUNICATION","map_version":1},{""")
        val raw = "7.1.5-beta +a%20"
        assertTrue(runCheck(version = raw, list = mixed) is MapResult.Match)
        assertEquals(raw, requests.last().url.queryParameter("appVersion"))
        assertTrue(runCheck(version = "7.1.5.0") is MapResult.Match)
    }

    @Test fun rejectsMissingHeaders() {
        assertEquals(MapResult.Failure.HEADERS, runCheck(headers = false))
        assertEquals(1, requests.size)
        assertEquals(MapResult.Failure.HEADERS, runCheck(tag = false))
        assertEquals(2, requests.size)
    }

    private val journey = file
        .replace("\"route\":[\"HOME\"]", """"slots":["arrival"],"route":["HOME","PAY"]""")
        .replace("\"screen\":\"HOME\"", """"screen":"PAY","after":"HOME"""")
        .replace("\"risk\":\"NONE\"}", """
            "risk":"CONFIRM","valid":{"from":"7.1.5"}},
            {"key":"PAY","name":"결제","match":{"tokens":["TEXT:결제"],"title":null,
             "required_text":["결제"],"min_elements":0,"max_elements":5,"activity":null},
             "risk":"WAIT","sensitive_kind":"PAYMENT"}
        """)
        .replace("\"edges\":[]", """
            "edges":[{"id":"e-1","feature":"book","from":"HOME","to":"PAY","action":"TAP",
            "selector":{"role":"BUTTON","pick":"only","text_has":"예매","region":"main","screen_has":["홈"]},
            "confirm":true,"important":true,"say":"예매","status":"ACTIVE","source":"manual"}],
            "risk_rules":[{"text_has":["예매"],"note":"확인"}]
        """)

    private fun rejectChanges(original: String, vararg changes: Pair<String, String>) {
        for ((before, after) in changes) {
            val bad = original.replace(before, after)
            assertNotEquals(before, original, bad)
            assertFalse(after, runCheck(bad) is MapResult.Match)
        }
    }

    @Test fun acceptsConnectedScreensAndValidActions() {
        assertEquals(MapResult.Match(RAIL_PACKAGE, "7.1.10", 7, 2, 1), runCheck(journey))
        for (action in listOf(""""SCROLL","scroll":"NEXT"""", "\"WAIT\"", "\"PICK_BY_USER\"")) {
            assertTrue(runCheck(journey.replace("\"TAP\"", action)) is MapResult.Match)
        }
    }

    @Test fun acceptsV7EdgeHelpAndTargetSlotAndRejectsBrokenValues() {
        val v7 = journey.replace("\"confirm\":true", "\"target_slot\":\"arrival\",\"help\":\"도착역을 고르세요\",\"confirm\":true")
        assertTrue(runCheck(v7) is MapResult.Match)
        assertTrue(runCheck(v7.replace("\"target_slot\":\"arrival\"", "\"target_slot\":null")) is MapResult.Match)
        rejectChanges(v7, "\"target_slot\":\"arrival\"" to "\"target_slot\":\"departure\"",
            "도착역을 고르세요" to " ", "도착역을 고르세요" to "가".repeat(121), "e-1" to "e".repeat(65))
    }

    @Test fun rejectsMalformedMatchValues() {
        for (invalid in listOf(""""title":123""", """"max_elements":-1""", """"tokens":false""",
            """"required_text":42""", """"max_elements":0.5""", """"tokens":["button:조회"]""",
            """"tokens":["BUTTON:"]""", """"required_text":[null]""")) {
            rejectChanges(file, "\"title\":\"예매\"" to invalid)
        }
        rejectChanges(journey, "\"activity\":null" to "\"activity\":false", "min_elements\":0" to "min_elements\":6")
    }

    @Test fun rejectsInvalidSelectorsAndOptionalEdgeFields() {
        rejectChanges(journey, "\"BUTTON\"" to "\"UNKNOWN\"", "\"only\"" to "\"last\"",
            "\"main\"" to "\"left\"", "\"예매\",\"region\"" to "false,\"region\"",
            "[\"홈\"]" to "[1]", "\"important\":true" to "\"important\":\"true\"",
            "\"confirm\":true" to "\"confirm\":1", "\"e-1\"" to "\"E 1\"",
            "\"TAP\"" to "\"SCROLL\"", "\"TAP\"" to "\"SCROLL\",\"scroll\":\"UP\"")
    }

    @Test fun rejectsMissingConfirmationAndHiddenConfirmations() {
        rejectChanges(journey, "\"confirm\":true," to "", "\"confirm\":true" to "\"confirm\":false",
            "\"important\":true" to "\"important\":false")
        rejectChanges(journey.replace("CONFIRM", "NONE"), "\"confirm\":true," to "")
    }

    @Test fun rejectsInvalidKeysRangesAndRiskRules() {
        rejectChanges(journey, "HOME" to "home", "arrival" to "Arrival", "book" to "Book",
            "\"feature\":\"book\"" to "\"feature\":\"other\"", "\"valid\":{\"from\":\"7.1.5\"}" to "\"valid\":{}",
            "\"valid\":{\"from\":\"7.1.5\"}" to "\"valid\":{\"from\":\"8\"}",
            "[\"예매\"]" to "[]", "\"note\":\"확인\"" to "\"note\":null",
            "\"schema_version\"" to "\"unexpected\":1,\"schema_version\"")
    }

    @Test fun checksIndexMetadataAndPartialRanges() {
        for (bad in listOf(index.replace("\"코레일톡\"", "false"),
            index.replace(":8", """:8,"app_version_range":{"from":"7.1.5","to":5}"""))) {
            assertFalse(runCheck(list = bad) is MapResult.Match)
            assertEquals(1, requests.size)
        }
        val partial = index.replace(":8", """:8,"app_version_range":{"to":"7.1.10"}""")
        assertTrue(runCheck(list = partial) is MapResult.Match)
    }

    @Test fun verifiesQuotedFileTagAgainstRequestedVersionAndRevision() {
        for (wrong in listOf("\"com.korail.talk-v5-7.1.10\"", "\"com.korail.talk-v7-7.1.9\"", "\"other-v7-7.1.10\"")) {
            assertFalse(runCheck(fileTag = wrong) is MapResult.Match)
        }
        assertTrue(runCheck(version = "7.1.5-한글 *~%+",
            fileTag = "\"com.korail.talk-v7-7.1.5-%ED%95%9C%EA%B8%80%20%2A~%25%2B\"") is MapResult.Match)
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
