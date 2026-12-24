package kr.co.lgcns.dotori.guide.wait

import kr.co.lgcns.dotori.guide.response.GuideAction
import kr.co.lgcns.dotori.guide.response.GuideResponseInterpreter
import kr.co.lgcns.dotori.guide.response.InterpretedResponse
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * WAIT 재조회 모의 시험. 진짜 시간과 서버 대신 가짜 타이머 · 가짜 보내기를 끼운다.
 * 응답은 C1 0.11.0 예시(fail01~03, fail09~11)와 같은 모양을 쓴다.
 */
class WaitRetryTest {

    // ---------- 가짜 부품 ----------

    /** 기다리지 않는 타이머. 시험 코드가 fire()로 「시간이 다 됐다」를 직접 넘긴다. */
    private class FakeTimer : RetryTimer {
        class Job(val delayMs: Long, val action: () -> Unit) : Cancelable {
            var cancelled = false
            override fun cancel() {
                cancelled = true
            }
        }

        val jobs = mutableListOf<Job>()

        override fun schedule(delayMs: Long, action: () -> Unit): Cancelable =
            Job(delayMs, action).also { jobs += it }

        /** 마지막 예약을 실행한다. 취소된 예약은 실행하지 않는다. */
        fun fire() {
            val job = jobs.last()
            if (!job.cancelled) job.action()
        }
    }

    /** 보낸 요청을 기록만 한다. 「요청 0건」을 셀 수 있다. */
    private class FakeSender : RetrySender {
        val sent = mutableListOf<RetryRequest>()
        override fun send(request: RetryRequest) {
            sent += request
        }
    }

    /** 받은 알림을 순서대로 기록한다. */
    private class RecordingListener : RetryListener {
        val events = mutableListOf<String>()
        val results = mutableListOf<GuideAction>()
        override fun onWaiting(say: String?) { events += "waiting" }
        override fun onResult(action: GuideAction) { events += "result"; results += action }
        override fun onProblem(detail: String) { events += "problem" }
        override fun onAskAgainOnNewScreen() { events += "askAgain" }
        override fun onStopped() { events += "stopped" }
    }

    private val timer = FakeTimer()
    private val sender = FakeSender()
    private val listener = RecordingListener()

    private fun retry(vararg ids: String): WaitRetry {
        val queue = ArrayDeque(ids.toList())
        return WaitRetry(timer, sender, listener, newRequestId = { queue.removeFirst() })
    }

    private fun example(name: String): String =
        requireNotNull(javaClass.classLoader?.getResource("c1/korail/$name.response.json")) { "예시 없음: $name" }
            .readText()

    private fun next(name: String) = GuideResponseInterpreter.next(example(name))
    private fun intent(name: String) = GuideResponseInterpreter.intent(example(name))

    private fun nextBody(requestId: String, status: String, extra: String = "") =
        GuideResponseInterpreter.next(
            """{"requestId":"$requestId","snapshotId":"snap_0008","status":"$status"$extra}""",
        )

    private fun firstWait(): GuideAction.Wait = next("fail01-next-ai-timeout").action as GuideAction.Wait

    // ---------- 간격과 다시 묻는 요청 ----------

    @Test
    fun waitsForRetryAfterBeforeAskingAgain() {
        val retry = retry("6f0d2c1e-0006")

        retry.begin(RetryKind.NEXT, "gs_8a1f", "snap_0008", firstWait())

        assertEquals(listOf("waiting"), listener.events)
        assertEquals(3000L, timer.jobs.single().delayMs)
        assertEquals(0, sender.sent.size)
        assertEquals(WaitRetry.State.COUNTING, retry.state)
    }

    @Test
    fun retryRequestKeepsIdsAndUsesNewRequestIdAndWaiting() {
        val retry = retry("6f0d2c1e-0006")
        retry.begin(RetryKind.NEXT, "gs_8a1f", "snap_0008", firstWait())

        timer.fire()

        val sent = sender.sent.single()
        assertEquals(RetryKind.NEXT, sent.kind)
        assertEquals("gs_8a1f", sent.sessionId)
        assertEquals("snap_0008", sent.key)
        assertEquals("6f0d2c1e-0006", sent.requestId)
        assertEquals("WAITING", sent.stuck)
        assertEquals(WaitRetry.State.AWAITING, retry.state)
    }

    @Test
    fun usesServerRetryAfterValue() {
        val retry = retry()
        retry.begin(RetryKind.NEXT, "gs_8a1f", "snap_0008", GuideAction.Wait(1500, "AI_TIMEOUT", null))

        assertEquals(1500L, timer.jobs.single().delayMs)
    }

    // ---------- 종료 조건 ----------

    @Test
    fun fail01ThenFail02EndsWithGuide() {
        val retry = retry("6f0d2c1e-0006")
        retry.begin(RetryKind.NEXT, "gs_8a1f", "snap_0008", firstWait())
        timer.fire()

        retry.onResponse("6f0d2c1e-0006", next("fail02-next-waiting"))

        assertEquals(listOf("waiting", "result"), listener.events)
        assertTrue(listener.results.single() is GuideAction.Highlight)
        assertEquals(1, sender.sent.size)
        assertEquals(WaitRetry.State.IDLE, retry.state)
    }

    @Test
    fun waitTwiceThenSuccessAsksTwice() {
        val retry = retry("r1", "r2")
        retry.begin(RetryKind.NEXT, "gs_8a1f", "snap_0008", firstWait())
        timer.fire()
        retry.onResponse("r1", nextBody("r1", "WAIT", ""","reason":"AI_TIMEOUT","retryAfterMs":3000"""))
        timer.fire()
        retry.onResponse("r2", nextBody("r2", "GUIDE", ""","source":"MAP","target":{"idx":3}"""))

        assertEquals(listOf("r1", "r2"), sender.sent.map { it.requestId })
        assertEquals(listOf("waiting", "waiting", "result"), listener.events)
    }

    @Test
    fun fail01ThenFail03EndsWithPickByUser() {
        val retry = retry("6f0d2c1e-0009")
        retry.begin(RetryKind.NEXT, "gs_8a1f", "snap_0008", firstWait())
        timer.fire()

        retry.onResponse("6f0d2c1e-0009", next("fail03-next-give-up"))

        val pick = listener.results.single() as GuideAction.PickByUser
        assertEquals("AI_RETRY_EXHAUSTED", pick.reason)
        assertEquals(WaitRetry.State.IDLE, retry.state)
    }

    @Test
    fun intentKeepsUtteranceId() {
        val retry = retry("6f0d2c1e-0003")
        val wait = intent("fail09-intent-wait").action as GuideAction.Wait
        retry.begin(RetryKind.INTENT, "gs_8a1f", "utt_0001", wait)
        timer.fire()

        val sent = sender.sent.single()
        assertEquals(RetryKind.INTENT, sent.kind)
        assertEquals("utt_0001", sent.key)

        retry.onResponse("6f0d2c1e-0003", intent("fail10-intent-waiting"))
        assertTrue(listener.results.single() is GuideAction.Ask)
    }

    @Test
    fun intentGiveUpEndsWithAsk() {
        val retry = retry("6f0d2c1e-0004")
        retry.begin(RetryKind.INTENT, "gs_8a1f", "utt_0001", intent("fail09-intent-wait").action as GuideAction.Wait)
        timer.fire()

        retry.onResponse("6f0d2c1e-0004", intent("fail11-intent-give-up"))

        assertEquals("AI_RETRY_EXHAUSTED", (listener.results.single() as GuideAction.Ask).reason)
    }

    @Test
    fun strangeAnswerStopsWithProblem() {
        val retry = retry("r1")
        retry.begin(RetryKind.NEXT, "gs_8a1f", "snap_0008", firstWait())
        timer.fire()

        retry.onResponse("r1", nextBody("r1", "JUMP"))

        assertEquals(listOf("waiting", "problem"), listener.events)
        assertEquals(WaitRetry.State.IDLE, retry.state)
    }

    @Test
    fun unreadableAnswerStopsWithProblem() {
        val retry = retry("r1")
        retry.begin(RetryKind.NEXT, "gs_8a1f", "snap_0008", firstWait())
        timer.fire()

        retry.onResponse("r1", GuideResponseInterpreter.next("{broken"))

        assertEquals(listOf("waiting", "problem"), listener.events)
    }

    @Test
    fun sendFailureStopsWithProblem() {
        val retry = retry("r1")
        retry.begin(RetryKind.NEXT, "gs_8a1f", "snap_0008", firstWait())
        timer.fire()

        retry.onSendFailed("r1", "10초 안에 답 없음")

        assertEquals(listOf("waiting", "problem"), listener.events)
        assertEquals(WaitRetry.State.IDLE, retry.state)
    }

    @Test
    fun lateFailureOfCancelledRequestKeepsNewRequest() {
        val retry = retry("a1", "b1")
        // A 요청: 재조회를 보내고 답을 기다리다 취소
        retry.begin(RetryKind.NEXT, "gs_8a1f", "snap_0008", firstWait())
        timer.fire()
        retry.cancel()
        // B 요청: 새로 재조회를 보내고 답을 기다림
        retry.begin(RetryKind.NEXT, "gs_8a1f", "snap_0008", firstWait())
        timer.fire()

        // 취소한 A의 실패 알림이 늦게 도착
        retry.onSendFailed("a1", "10초 안에 답 없음")

        assertEquals(WaitRetry.State.AWAITING, retry.state)
        assertEquals(listOf("waiting", "stopped", "waiting"), listener.events)

        // B의 정상 응답은 그대로 처리
        retry.onResponse("b1", nextBody("b1", "GUIDE", ""","source":"MAP","target":{"idx":3}"""))

        assertEquals(listOf("waiting", "stopped", "waiting", "result"), listener.events)
        assertTrue(listener.results.single() is GuideAction.Highlight)
        assertEquals(listOf("a1", "b1"), sender.sent.map { it.requestId })
        assertEquals(WaitRetry.State.IDLE, retry.state)
    }

    @Test
    fun failureWhileCountingIsIgnored() {
        val retry = retry("a1", "b1")
        retry.begin(RetryKind.NEXT, "gs_8a1f", "snap_0008", firstWait())
        timer.fire()
        retry.cancel()
        // B는 아직 시간을 세는 중(보내기 전)
        retry.begin(RetryKind.NEXT, "gs_8a1f", "snap_0008", firstWait())

        retry.onSendFailed("a1", "10초 안에 답 없음")
        timer.fire()

        assertEquals(listOf("waiting", "stopped", "waiting"), listener.events)
        assertEquals(listOf("a1", "b1"), sender.sent.map { it.requestId })
        assertEquals(WaitRetry.State.AWAITING, retry.state)
    }

    @Test
    fun lateUnreadableAnswerOfCancelledRequestKeepsNewRequest() {
        val retry = retry("a1", "b1")
        // A 요청: 재조회를 보내고 답을 기다리다 취소
        retry.begin(RetryKind.NEXT, "gs_8a1f", "snap_0008", firstWait())
        timer.fire()
        retry.cancel()
        // B 요청: 새로 재조회를 보내고 답을 기다림
        retry.begin(RetryKind.NEXT, "gs_8a1f", "snap_0008", firstWait())
        timer.fire()

        // 취소한 A의 응답이 늦게 왔는데 읽지 못함(응답 안에 번호표 없음)
        retry.onResponse("a1", GuideResponseInterpreter.next("{broken"))

        assertEquals(WaitRetry.State.AWAITING, retry.state)
        assertEquals(listOf("waiting", "stopped", "waiting"), listener.events)

        // B의 정상 응답은 그대로 처리
        retry.onResponse("b1", nextBody("b1", "GUIDE", ""","source":"MAP","target":{"idx":3}"""))

        assertEquals(listOf("waiting", "stopped", "waiting", "result"), listener.events)
        assertTrue(listener.results.single() is GuideAction.Highlight)
        assertEquals(WaitRetry.State.IDLE, retry.state)
    }

    @Test
    fun unreadableAnswerOfNewRequestStopsWithProblem() {
        val retry = retry("a1", "b1")
        retry.begin(RetryKind.NEXT, "gs_8a1f", "snap_0008", firstWait())
        timer.fire()
        retry.cancel()
        retry.begin(RetryKind.NEXT, "gs_8a1f", "snap_0008", firstWait())
        timer.fire()

        // 지금 기다리는 B의 응답을 읽지 못함
        retry.onResponse("b1", GuideResponseInterpreter.next("{broken"))

        assertEquals(listOf("waiting", "stopped", "waiting", "problem"), listener.events)
        assertEquals(WaitRetry.State.IDLE, retry.state)
    }

    // ---------- 취소 후 재호출 없음 ----------

    @Test
    fun cancelWhileCountingSendsNothing() {
        val retry = retry("r1")
        retry.begin(RetryKind.NEXT, "gs_8a1f", "snap_0008", firstWait())

        retry.cancel()
        timer.fire()

        assertEquals(0, sender.sent.size)
        assertTrue(timer.jobs.single().cancelled)
        assertEquals(listOf("waiting", "stopped"), listener.events)
    }

    @Test
    fun lateTimerAfterCancelSendsNothing() {
        val retry = retry("r1")
        retry.begin(RetryKind.NEXT, "gs_8a1f", "snap_0008", firstWait())
        retry.cancel()

        // 취소와 거의 동시에 울려 취소 표시를 못 본 타이머
        timer.jobs.single().action()

        assertEquals(0, sender.sent.size)
    }

    @Test
    fun cancelWhileAwaitingDropsLateAnswer() {
        val retry = retry("6f0d2c1e-0006")
        retry.begin(RetryKind.NEXT, "gs_8a1f", "snap_0008", firstWait())
        timer.fire()

        retry.cancel()
        retry.onResponse("6f0d2c1e-0006", next("fail02-next-waiting"))

        assertEquals(listOf("waiting", "stopped"), listener.events)
        assertEquals(1, sender.sent.size)
    }

    @Test
    fun cancelWhenIdleTwiceDoesNothing() {
        val retry = retry()

        retry.cancel()
        retry.cancel()

        assertTrue(listener.events.isEmpty())
        assertEquals(0, sender.sent.size)
    }

    // ---------- 화면이 바뀜 · 옛날 답 ----------

    @Test
    fun screenChangeWhileCountingAsksForNewScreen() {
        val retry = retry("r1")
        retry.begin(RetryKind.NEXT, "gs_8a1f", "snap_0008", firstWait())

        retry.onScreenChanged()
        timer.fire()

        assertEquals(0, sender.sent.size)
        assertEquals(listOf("waiting", "askAgain"), listener.events)
    }

    @Test
    fun screenChangeWhileAwaitingDropsLateAnswer() {
        val retry = retry("6f0d2c1e-0006")
        retry.begin(RetryKind.NEXT, "gs_8a1f", "snap_0008", firstWait())
        timer.fire()

        retry.onScreenChanged()
        retry.onResponse("6f0d2c1e-0006", next("fail02-next-waiting"))

        assertEquals(listOf("waiting", "askAgain"), listener.events)
    }

    @Test
    fun answerWithOtherRequestIdIsIgnored() {
        val retry = retry("r1")
        retry.begin(RetryKind.NEXT, "gs_8a1f", "snap_0008", firstWait())
        timer.fire()

        retry.onResponse("r1", nextBody("r0", "GUIDE", ""","source":"MAP","target":{"idx":3}"""))

        assertEquals(listOf("waiting"), listener.events)
        assertEquals(WaitRetry.State.AWAITING, retry.state)
    }

    @Test
    fun answerForOtherScreenIsIgnored() {
        val retry = retry("r1")
        retry.begin(RetryKind.NEXT, "gs_8a1f", "snap_0008", firstWait())
        timer.fire()

        retry.onResponse("r1", InterpretedResponse("r1", "snap_9999", GuideAction.Done(null, false)))

        assertEquals(listOf("waiting"), listener.events)
    }
}
