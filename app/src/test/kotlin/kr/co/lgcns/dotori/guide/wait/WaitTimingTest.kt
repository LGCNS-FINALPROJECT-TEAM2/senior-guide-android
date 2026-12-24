package kr.co.lgcns.dotori.guide.wait

import kr.co.lgcns.dotori.guide.response.GuideAction
import kr.co.lgcns.dotori.guide.response.GuideResponseInterpreter
import kr.co.lgcns.dotori.guide.response.InterpretedResponse
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 3.5.1.3 대기 시험. AI가 걸린 시간별로 언제 무엇이 나오는지 본다.
 *
 * 시계와 서버는 모의다. 서버는 C1 「AI 응답 시간」 규칙만 흉내 낸다. 실제 [WaitRetry]와 [GuideResponseInterpreter]를 쓴다.
 * 실기기와 실서버 결과가 아니다.
 */
class WaitTimingTest {

    /** 진짜로 기다리지 않는 시계. 예약한 일을 시각 순서대로 한다. */
    private class Clock : RetryTimer {
        private class Job(val at: Long, val action: () -> Unit)

        private val jobs = mutableListOf<Job>()
        var now = 0L
            private set

        fun at(time: Long, action: () -> Unit): Cancelable {
            val job = Job(time, action).also { jobs += it }
            return Cancelable { jobs -= job }
        }

        override fun schedule(delayMs: Long, action: () -> Unit) = at(now + delayMs, action)

        fun runUntil(end: Long) {
            while (true) {
                val job = jobs.filter { it.at <= end }.minByOrNull { it.at } ?: break
                jobs -= job
                now = job.at
                job.action()
            }
            now = end
        }
    }

    /**
     * 모의 안내 서버. 작업은 하나이고 AI는 [aiMs] 뒤에 끝난다.
     * - 요청마다 [budgetMs]까지 기다렸다가 답이 없으면 WAIT
     * - 작업을 처음 받은 때부터 15초가 마감. 마감 전에 끝난 결과는 마감 뒤에 물어도 준다
     */
    private class Server(private val clock: Clock, private val aiMs: Long, private val budgetMs: Long, private val retryAfterMs: Long) {
        var aiCalls = 0
            private set
        private var startedAt = -1L

        fun ask(requestId: String, stuck: String, reply: (InterpretedResponse) -> Unit) {
            if (startedAt < 0) {
                startedAt = clock.now
                aiCalls++
            } else {
                assertEquals("WAITING", stuck)
            }
            val doneAt = startedAt + aiMs
            val closedAt = startedAt + DEADLINE
            val body = if (doneAt < closedAt) GUIDE to doneAt else GIVE_UP to closedAt
            val waitAt = clock.now + budgetMs
            val (text, at) = if (body.second <= waitAt) body.first to maxOf(body.second, clock.now) else wait() to waitAt
            clock.at(at) { reply(GuideResponseInterpreter.next("""{"requestId":"$requestId","snapshotId":"$SNAPSHOT",$text}""")) }
        }

        private fun wait() = """"status":"WAIT","reason":"AI_TIMEOUT","retryAfterMs":$retryAfterMs"""
    }

    /** 안내 한 번. 첫 요청과 [WaitRetry]가 다시 묻는 요청을 [server]에 보내고 나온 것을 시각과 함께 적는다. */
    private inner class Run(aiMs: Long, budgetMs: Long = 8_000, retryAfterMs: Long = 3_000, private val silentAfterFirst: Boolean = false) {
        val clock = Clock()
        val server = Server(clock, aiMs, budgetMs, retryAfterMs)
        val asked = mutableListOf<Pair<Long, RetryRequest>>()
        val results = mutableListOf<Pair<Long, GuideAction>>()
        val events = mutableListOf<String>()
        private var ids = 0

        private val listener = object : RetryListener {
            override fun onWaiting(say: String?) { events += "wait@${clock.now}" }
            override fun onResult(action: GuideAction) { results += clock.now to action }
            override fun onProblem(detail: String) { events += "problem@${clock.now}" }
            override fun onAskAgainOnNewScreen() { events += "newScreen@${clock.now}" }
            override fun onStopped() { events += "stopped@${clock.now}" }
        }

        val retry: WaitRetry = WaitRetry(clock, ::send, listener, newRequestId = { "r${++ids}" })

        init {
            server.ask("r0", "NONE") { first ->
                val wait = first.action as? GuideAction.Wait
                if (wait != null) retry.begin(RetryKind.NEXT, SESSION, SNAPSHOT, wait) else results += clock.now to first.action
            }
        }

        private fun send(request: RetryRequest) {
            asked += clock.now to request
            // 통신 무응답: 연결은 됐는데 서버 답이 오지 않아 통신 쪽의 읽기 제한(11초)이 먼저 끝난다.
            if (silentAfterFirst) clock.at(clock.now + 11_000) { retry.onSendFailed(request.requestId, "응답 없음") }
            else server.ask(request.requestId, request.stuck) { retry.onResponse(request.requestId, it) }
        }

        fun finish() = apply { clock.runUntil(60_000) }

        /** 다시 물은 요청이 지킬 것. 어느 경우에나 같다. */
        fun checkRequests() {
            assertTrue(asked.all { it.second.sessionId == SESSION && it.second.key == SNAPSHOT && it.second.stuck == "WAITING" })
            assertEquals(asked.size, asked.map { it.second.requestId }.toSet().size)
            assertTrue(asked.none { it.second.requestId == "r0" })
            assertEquals(1, server.aiCalls)
        }
    }

    private fun Run.assertGuided(at: Long, vararg askedAt: Long) {
        assertEquals(askedAt.toList(), asked.map { it.first })
        assertEquals(at, results.single().first)
        assertTrue("${results.single().second}", results.single().second is GuideAction.Highlight)
        checkRequests()
    }

    private fun Run.assertPickByUser(at: Long, vararg askedAt: Long) {
        assertEquals(askedAt.toList(), asked.map { it.first })
        val pick = results.single()
        assertEquals(at, pick.first)
        assertEquals("AI_RETRY_EXHAUSTED", (pick.second as GuideAction.PickByUser).reason)
        assertTrue(events.none { it.startsWith("problem") })
        checkRequests()
    }

    @Test
    fun under8SecondsIsGuidedWithoutWaiting() {
        val run = Run(aiMs = 7_900).finish()
        run.assertGuided(at = 7_900)
        assertTrue(run.events.isEmpty())
    }

    @Test
    fun between8And15SecondsWaitsThenGuides() {
        Run(aiMs = 8_100).finish().assertGuided(at = 11_000, 11_000)
        // 12/23 A7 기본 조건(지연 12초)과 같은 순서다.
        Run(aiMs = 12_000).finish().assertGuided(at = 12_000, 11_000)
        Run(aiMs = 14_900).finish().assertGuided(at = 14_900, 11_000)
        // 12/23 A7 보조 조건(대기 1초, 지연 7초). 다시 물은 횟수 2회가 같다.
        Run(aiMs = 7_000, budgetMs = 1_000).finish().assertGuided(at = 8_000, 4_000, 8_000)
    }

    @Test
    fun doneAt14AndAskedAt17IsGuided() {
        // 서버가 9초 뒤 다시 물으라고 하면 17초에 묻는다. 15초가 지났어도 14초에 끝난 결과를 받는다.
        val run = Run(aiMs = 14_000, retryAfterMs = 9_000).finish()
        run.assertGuided(at = 17_000, 17_000)
        assertEquals(listOf("wait@8000"), run.events)
    }

    @Test
    fun doneAt14WithShortBudgetIsGuidedAfterTheDeadline() {
        // 12/23 A2 추가 조건(대기 1초)에서 지연만 14초로 바꾼 것. 마지막으로 묻는 때가 마감 뒤다.
        Run(aiMs = 14_000, budgetMs = 1_000).finish().assertGuided(at = 16_000, 4_000, 8_000, 12_000, 16_000)
    }

    @Test
    fun over15SecondsLetsTheUserPickAndStopsAsking() {
        // 12/23 A2 기본과 추가(지연 18초)에서 다시 물은 횟수와 같다. 18초에 끝난 결과는 쓰지 않는다.
        Run(aiMs = 18_000).finish().assertPickByUser(at = 15_000, 11_000)
        Run(aiMs = 18_000, budgetMs = 1_000).finish().assertPickByUser(at = 16_000, 4_000, 8_000, 12_000, 16_000)
        // 다시 묻는 때가 늦어도 마감까지 못 끝낸 작업은 직접 고르기다.
        Run(aiMs = 16_000, retryAfterMs = 9_000).finish().assertPickByUser(at = 17_000, 17_000)
    }

    @Test
    fun noHttpAnswerIsAProblemNotAnAiDelay() {
        val run = Run(aiMs = 14_000, silentAfterFirst = true).finish()
        assertEquals(listOf("wait@8000", "problem@22000"), run.events)
        assertTrue(run.results.isEmpty())
        assertEquals(1, run.asked.size)
    }

    @Test
    fun stoppingRightAfterWaitAsksNothing() {
        val run = Run(aiMs = 14_000)
        run.clock.runUntil(8_000)
        run.retry.cancel()
        run.finish()
        assertTrue(run.asked.isEmpty())
        assertTrue(run.results.isEmpty())
    }

    @Test
    fun stoppingRightAfterAskingDropsTheLateAnswer() {
        val run = Run(aiMs = 14_000)
        run.clock.runUntil(11_000)
        assertEquals(1, run.asked.size)
        run.retry.cancel()
        run.finish()
        assertEquals(1, run.asked.size)
        assertTrue(run.results.isEmpty()) // 강조와 음성은 결과가 나와야 시작한다.
        assertEquals(listOf("wait@8000", "stopped@11000"), run.events)
    }

    private companion object {
        const val SESSION = "gs_1"
        const val SNAPSHOT = "snap_1"
        const val DEADLINE = 15_000L
        const val GUIDE = """"status":"GUIDE","source":"AI","confidence":0.95,"target":{"idx":7}"""
        const val GIVE_UP = """"status":"PICK_BY_USER","reason":"AI_RETRY_EXHAUSTED""""
    }
}
