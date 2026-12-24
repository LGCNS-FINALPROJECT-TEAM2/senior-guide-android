package kr.co.lgcns.dotori

import com.google.gson.JsonObject
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test

class RailFrameTest {
    private val controls = mapOf(
        RailControl.FROM to listOf(101,496,472,631),
        RailControl.TO to listOf(602,496,979,631),
        RailControl.SEARCH to listOf(56,1004,1024,1139),
        RailControl.PEOPLE to listOf(101,830,528,965)
    )

    @Test fun neverSendSelectedStationOrPassengerDetails() {
        val station = RailControl.match("출발역 가상역 선택됨")
        assertEquals(RailControl.FROM, station)
        assertNull(RailControl.match("출발역과 도착역 바꾸기"))
        assertEquals(RailControl.PEOPLE, RailControl.match("인원, 어른 12명, 선택"))
        val payload = RailFrame(22,controls).payload("7.1.5",70100500).toString()
        for (s in listOf("가상역","12명","desc","image","rid","activity","password")) assertFalse(payload.contains(s))
        assertTrue(payload.contains("출발"))
    }

    @Test fun blockRiskSignals() {
        for (s in listOf("결제 수단","카드 번호","비밀번호","본인 인증","인증번호","로그인 상태 유지","회원가입"))
            assertTrue(protectedLabel(s))
        assertFalse(protectedLabel("열차 조회"))
    }

    @Test fun rejectMissingClippedAndOverlappingButtons() {
        assertTrue(RailFrame(1,controls).valid(1080,2340))
        assertFalse(RailFrame(1,controls).valid(800,2340))
        assertFalse(RailFrame(1,controls - RailControl.TO).valid(1080,2340))
        val overlap = controls + (RailControl.TO to controls.getValue(RailControl.FROM))
        assertFalse(RailFrame(1,overlap).valid(1080,2340))
        assertNotEquals(RailFrame(1,controls),RailFrame(2,controls))
    }

    private fun guide(idx: Int, label: String) = runBlocking {
        val flow = GuideFlow { _, req ->
            JsonObject().apply {
                addProperty("requestId",req.str("requestId"))
                addProperty("snapshotId",req.str("snapshotId"))
                addProperty("status","GUIDE")
                add("target",JsonObject().apply {
                    addProperty("idx",idx)
                    addProperty("text",label)
                })
            }
        }
        val request = flow.next("s",RailFrame(1,controls).payload("7.1.5",70100500))
        flow.run("next", request, RailAudit(RailFrame(1, controls), "7.1.5", 70100500) { true }) {}
    }

    @Test fun validateAgainstActualFrameOnly() {
        assertEquals(7,guide(7,"인원").highlight)
        assertThrows(IllegalArgumentException::class.java) { guide(1,"편도") }
        assertThrows(IllegalArgumentException::class.java) { guide(3,"도착") }
    }

    @Test fun sixPublicButtonsProduceOneDepartureMatchOnSameRequest() = runBlocking {
        val frame = RailFrame(1, controls + mapOf(
            RailControl.DATE to listOf(101,683,979,818),
            RailControl.SEAT to listOf(551,830,979,965)))
        val audit = RailAudit(frame, "7.1.5", 70100500) { true }
        val flow = GuideFlow { _, request ->
            assertEquals(0, forbiddenFields(request))
            assertEquals(RailCounts(6, 6, 0), screenCounts(request))
            val rows = request.getAsJsonObject("screen").getAsJsonArray("elements")
            assertEquals(listOf(3, 4, 5, 6, 7, 8), rows.map { it.asJsonObject["idx"].asInt }.sorted())
            JsonObject().apply {
                for (key in listOf("requestId", "snapshotId", "sessionId")) add(key, request[key])
                addProperty("status", "GUIDE")
                add("target", JsonObject().apply { addProperty("idx", 3); addProperty("text", "출발") })
            }
        }
        val reply = flow.run("next", flow.next("s", frame.payload("7.1.5", 70100500)), audit) {}
        assertEquals(3, reply.highlight)
        audit.evidence.onDrawn(RailControl.FROM)
        assertTrue(audit.evidence.summary().contains("출발 단일 강조 일치"))
    }

    @Test fun sharedExampleMatchesOutgoingRequest() = runBlocking {
        val input = checkNotNull(javaClass.getResourceAsStream("/korail-home-next.json"))
        val example = input.bufferedReader().use { com.google.gson.JsonParser.parseReader(it).asJsonObject }
        val measured = controls + mapOf(
            RailControl.DATE to listOf(101,683,979,818),
            RailControl.SEAT to listOf(551,830,979,965)
        )
        val flow = GuideFlow { route, sent ->
            assertEquals("next", route)
            for (key in listOf("requestId","snapshotId")) {
                assertNotEquals(example.str(key),sent.str(key))
                example.addProperty(key,sent.str(key))
            }
            assertEquals(example,sent)
            JsonObject().apply {
                addProperty("requestId",sent.str("requestId"))
                addProperty("snapshotId",sent.str("snapshotId"))
                addProperty("status","GUIDE")
                add("target",JsonObject().apply { addProperty("idx",3); addProperty("text","출발") })
            }
        }
        val body = flow.next("REPLACE_WITH_ACTIVE_SESSION_ID", RailFrame(1,measured).payload("7.1.5",70100500))
        val audit = RailAudit(RailFrame(1, measured), "7.1.5", 70100500) { true }
        assertEquals(3,flow.run("next", body, audit) {}.highlight)
    }
}
