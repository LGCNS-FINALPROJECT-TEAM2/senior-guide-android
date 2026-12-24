package kr.co.lgcns.dotori

import com.google.gson.JsonObject
import com.google.gson.JsonParser
import kotlinx.coroutines.*
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.*
import org.junit.Assert.*
import org.junit.Test

class GuideApiTest {
    private val token = "test.only.fake"

    @Test fun voiceSendsTranscriptOnlyAndPreservesButtonAndTextInputs() {
        val flow = GuideFlow { _, _ -> error("unexpected network") }
        val sentence = "서울에서 대전 가는 기차표 두 장"
        val speech = flow.intent("", sentence, voice = true).getAsJsonObject("input")
        assertEquals(setOf("type", "text"), speech.keySet())
        assertEquals("VOICE", speech.str("type"))
        assertEquals(sentence, speech.str("text"))
        assertEquals("TEXT", flow.intent("", sentence).getAsJsonObject("input").str("type"))
        val confirmation = flow.intent("s", "YES", button = true).getAsJsonObject("input")
        assertEquals("BUTTON", confirmation.str("type"))
        assertEquals("YES", confirmation.str("value"))
        assertThrows(IllegalArgumentException::class.java) { flow.intent("", " ", voice = true) }
        assertThrows(IllegalArgumentException::class.java) { flow.intent("", "가".repeat(501), voice = true) }
    }

    @Test fun voiceWaitDoesNotResendSpeech() = runBlocking {
        val sent = mutableListOf<JsonObject>()
        val flow = GuideFlow { _, req ->
            sent.add(req)
            echo(req).apply {
                addProperty("status", if (sent.size == 1) "WAIT" else "ASK")
                addProperty("retryAfterMs", 250)
            }
        }
        flow.run("intent",flow.intent("", "기차표", voice = true, installed = GUIDE_APPS)) {}
        assertEquals(2, sent.size)
        assertEquals("WAITING", sent.last().str("stuck"))
        assertFalse(sent.last().has("input"))
        assertEquals(sent.first()["installedApps"], sent.last()["installedApps"])
        assertEquals(sent.first().str("utteranceId"), sent.last().str("utteranceId"))
        assertNotEquals(sent.first().str("requestId"), sent.last().str("requestId"))
    }

    @Test fun sendsInstalledAppsWithEveryUtterance() {
        val flow = GuideFlow { _, req -> req }
        fun apps(session: String, installed: List<String>?) =
            flow.intent(session, "배달의민족", button = true, installed = installed).getAsJsonArray("installedApps")?.map { it.asString }
        assertEquals(listOf("com.korail.talk", "com.sampleapp"), apps("", GUIDE_APPS))
        assertEquals(listOf("com.sampleapp"), apps("s", listOf("com.sampleapp")))
        assertEquals(emptyList<String>(), apps("s", emptyList()))
        assertNull(apps("s", null))
    }

    @Test fun sendsOnlySupportedAppsForEachInstallState() {
        val rail = "com.korail.talk"
        val baemin = "com.sampleapp"
        val others = setOf("com.example.shopping", "com.example.chat")
        val flow = GuideFlow { _, req -> req }
        for (expected in listOf(listOf(rail), listOf(baemin), listOf(rail, baemin), emptyList())) {
            val phone = others + expected
            val body = flow.intent("", "주문 취소", installed = installedGuideApps { it in phone })
            assertEquals(expected, body.getAsJsonArray("installedApps").map { it.asString })
        }
    }

    @Test fun failedInstallCheckIsUnknownNotEmpty() {
        assertEquals(listOf(RAIL), installedGuideApps { it == RAIL })
        assertEquals(emptyList<String>(), installedGuideApps { false })
        assertNull(installedGuideApps { throw RuntimeException("PackageManager") })
    }

    @Test fun protectCredentials() {
        assertNull(bearer("bad"))
        assertNull(bearer("a.b.c\nX: bad"))
        val api = GuideApi("http://example.org", token)
        assertThrows(IllegalArgumentException::class.java) { api.request("intent", JsonObject()) }
        val secure = GuideApi("https://example.org/gw/", "Bearer $token")
        val req = secure.request("intent", JsonObject())
        assertEquals("https://example.org/gw/v1/guide/intent", req.url.toString())
        assertEquals("Bearer $token", req.header("Authorization"))
    }

    @Test fun roundTripAndWait() = runBlocking {
        MockWebServer().use { server ->
            server.dispatcher = object : Dispatcher() {
                override fun dispatch(request: RecordedRequest): MockResponse {
                    val q = JsonParser.parseString(request.body.clone().readUtf8()).asJsonObject
                    val response = echo(q)
                    when {
                        request.path!!.endsWith("end") -> response.addProperty("status", "DONE")
                        q.has("snapshotId") && q.str("stuck") == "WAITING" -> {
                            response.remove("sessionId")
                            response.addProperty("status", "GUIDE")
                            response.add("target", JsonObject().apply { addProperty("idx", 3) })
                        }
                        q.has("snapshotId") || q["sessionId"].isJsonNull -> {
                            response.addProperty("status", "WAIT")
                            response.addProperty("retryAfterMs", 250)
                        }
                        q.str("stuck") == "WAITING" -> {
                            response.addProperty("status", "ASK")
                            response.add("ask", JsonParser.parseString("""{"text":"맞나요?","options":["YES","NO"]}"""))
                        }
                        else -> response.addProperty("status", "OPEN_APP")
                    }
                    return MockResponse().setBody(response.toString())
                }
            }
            server.start()
            val client = OkHttpClient.Builder().addInterceptor {
                val req = it.request()
                it.proceed(req.newBuilder().url(server.url(req.url.encodedPath)).build())
            }.build()
            val flow = GuideFlow(GuideApi("https://example.org", token, client)::post)
            val sent = mutableListOf<JsonObject>()
            val waits = mutableListOf<String>()
            val run: suspend (String, JsonObject) -> Reply = { route, body ->
                flow.run(route, body) { waits.add(it.status) }
            }
            val ask = run("intent", flow.intent("", "대전"))
            assertEquals(listOf("YES","NO"), ask.options)
            val open = run("intent", flow.intent(ask.session, "YES", true))
            assertEquals("OPEN_APP", open.status)
            val guide = run("next", flow.next(open.session))
            assertEquals(3, guide.highlight)
            assertEquals("", run("end", flow.end(guide)).session)
            assertEquals(listOf("WAIT", "WAIT"), waits)
            assertEquals(6, server.requestCount)
            for (route in listOf("intent","intent","intent","next","next","end")) {
                val req = server.takeRequest()
                assertEquals("POST", req.method)
                assertEquals("/v1/guide/$route", req.path)
                assertEquals("Bearer $token", req.getHeader("Authorization"))
                sent.add(JsonParser.parseString(req.body.readUtf8()).asJsonObject)
            }
            assertEquals(6, sent.map { it.str("requestId") }.distinct().size)
            assertTrue(sent.first()["sessionId"].isJsonNull)
            assertTrue(sent.drop(1).all { it.str("sessionId") == "s" })
            assertFalse(sent[1].has("input"))
            assertEquals(sent[0].str("utteranceId"), sent[1].str("utteranceId"))
            assertNotEquals(sent[1].str("utteranceId"), sent[2].str("utteranceId"))
            assertEquals(sent[3].str("snapshotId"), sent[4].str("snapshotId"))
            assertEquals("USER_STOP", sent.last().str("endType"))
        }
    }

    @Test fun directGoalUsesNewSessionForWaitAndEnd() = runBlocking {
        val routes = mutableListOf<String>()
        val sent = mutableListOf<JsonObject>()
        val flow = GuideFlow { route, q ->
            routes.add(route)
            sent.add(q)
            echo(q).apply {
                when (sent.size) {
                    1 -> {
                        addProperty("status", "WAIT")
                        addProperty("retryAfterMs", 250)
                    }
                    2 -> {
                        remove("sessionId")
                        addProperty("status", "GUIDE")
                        add("target", JsonObject().apply { addProperty("idx", 3) })
                    }
                    else -> addProperty("status", "DONE")
                }
            }
        }
        val first = flow.startRailGoal(sample)
        assertNotEquals(first.str("sessionId"), flow.startRailGoal(sample).str("sessionId"))
        val result = flow.run("next", first) { assertEquals("s", it.session) }
        assertEquals("s", result.session)
        assertEquals(3, result.highlight)
        flow.run("end", flow.end(result)) {}
        assertEquals(listOf("next", "next", "end"), routes)
        assertEquals(JsonParser.parseString("""{"task":"book_ticket","slots":{"arrival":"부산"}}"""), sent[0]["goal"])
        assertFalse(sent[0].has("input"))
        assertEquals("WAITING", sent[1].str("stuck"))
        assertEquals(sent[0].str("snapshotId"), sent[1].str("snapshotId"))
        assertNotEquals(sent[0].str("requestId"), sent[1].str("requestId"))
        assertTrue(sent.drop(1).all { it.str("sessionId") == "s" && !it.has("goal") })
        assertFalse(flow.next("s").has("goal"))
    }

    @Test fun directGoalRequiresServerSession() {
        for (response in listOf("new", "missing", "same", " ")) {
            val flow = GuideFlow { _, q -> echo(q).apply {
                addProperty("status", "GUIDE")
                when (response) {
                    "missing" -> remove("sessionId")
                    "same" -> add("sessionId", q["sessionId"])
                    else -> addProperty("sessionId", response)
                }
            }}
            val run = { runBlocking { flow.run("next", flow.startRailGoal(sample)) {} } }
            if (response == "new") assertEquals("new", run().session)
            else assertThrows(IllegalArgumentException::class.java) { run() }
        }
    }

    private fun echo(q: JsonObject) = JsonObject().apply {
        addProperty("sessionId", "s")
        for (key in listOf("requestId","snapshotId","utteranceId")) if (q.has(key)) add(key,q[key])
    }

    @Test fun rejectStaleOrUnknownTargets() {
        for ((key,value) in listOf("requestId" to "old","snapshotId" to "old","sessionId" to "other",
            "status" to "UNKNOWN","idx" to "70","idx" to "0")) {
            val flow = GuideFlow { _, q -> echo(q).apply {
                addProperty("status","GUIDE")
                if (key == "idx") add("target", JsonObject().apply { addProperty("idx",value.toInt()) })
                else addProperty(key,value)
            }}
            assertThrows(IllegalArgumentException::class.java) { runBlocking { flow.run("next",flow.next("s")) {} } }
        }
    }

    @Test fun cancelDuringWait() = runBlocking {
        var count = 0
        val flow = GuideFlow { _, q -> count++; echo(q).apply { addProperty("status","WAIT") } }
        val job = launch(start = CoroutineStart.UNDISPATCHED) { flow.run("intent",flow.intent("", "시험")) {} }
        job.cancelAndJoin()
        assertEquals(1,count)
    }

    @Test fun cancelDuringWaitStopsScheduledRetry() = runBlocking {
        var count = 0
        var result: Reply? = null
        val flow = GuideFlow { _, q ->
            count++
            echo(q).apply {
                addProperty("status", if (count == 1) "WAIT" else "GUIDE")
                addProperty("retryAfterMs", 250)
            }
        }
        val waits = mutableListOf<Reply>()
        val job = launch(start = CoroutineStart.UNDISPATCHED) { result = flow.run("next", flow.next("s"), progress = waits::add) }
        assertEquals(1, waits.size)
        job.cancel()
        delay(600) // 예약 시간(250ms)이 지나도 다시 묻지 않아야 한다.
        assertEquals(1, count)
        assertNull(result)
    }

    @Test fun lateAnswerAfterCancelIsIgnored() = runBlocking {
        for (late in listOf("WAIT", "GUIDE")) {
            val answer = CompletableDeferred<Unit>()
            var count = 0
            var result: Reply? = null
            val waits = mutableListOf<Reply>()
            // 취소를 무시하고 끝까지 답을 돌려주는 통신을 흉내 낸다.
            val flow = GuideFlow { _, q ->
                count++
                withContext(NonCancellable) { answer.await() }
                echo(q).apply { addProperty("status", late); addProperty("retryAfterMs", 250) }
            }
            val job = launch(start = CoroutineStart.UNDISPATCHED) { result = flow.run("next", flow.next("s"), progress = waits::add) }
            job.cancel()
            answer.complete(Unit)
            job.join()
            assertEquals(1, count)
            assertTrue(waits.isEmpty())
            assertNull(result)
        }
    }

    @Test fun neverEchoErrorsOrFollowRedirect() {
        MockWebServer().use { server ->
            server.start()
            val client = OkHttpClient.Builder().followRedirects(false).addInterceptor {
                it.proceed(it.request().newBuilder().url(server.url("/")).build())
            }.build()
            val api = GuideApi("https://example.org",token,client)
            for (code in listOf(401,302,503)) {
                server.enqueue(MockResponse().setResponseCode(code).setHeader("Location","/other").setBody(token))
                val error = assertThrows(GuideFailure::class.java) { runBlocking { api.post("intent",JsonObject()) } }
                assertTrue(error.detail.contains(code.toString()))
                assertFalse(error.detail.contains(token))
            }
            assertEquals(3,server.requestCount)
        }
    }
}
