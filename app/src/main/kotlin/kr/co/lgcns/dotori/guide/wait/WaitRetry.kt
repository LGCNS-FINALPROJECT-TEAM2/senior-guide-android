package kr.co.lgcns.dotori.guide.wait

import java.util.UUID
import kr.co.lgcns.dotori.guide.response.GuideAction
import kr.co.lgcns.dotori.guide.response.InterpretedResponse

/**
 * WAIT 재조회. 서버가 WAIT를 주면 retryAfterMs 뒤 같은 질문을 stuck WAITING으로 다시 묻는다.
 *
 * 규칙(김우진 12/17 답변, C1 0.11.0)
 * - sessionId와 snapshotId(intent는 utteranceId)는 그대로, requestId만 새로 만든다
 * - WAIT가 또 오면 같은 방법으로 다시 묻는다. 횟수는 세지 않는다. 15초 마감은 서버가 재고 최종 실패를 보낸다
 * - 취소하면 예약한 재조회까지 지워 요청을 더 보내지 않는다
 * - 화면이 바뀌면 멈추고 새 화면으로 새로 물으라고 알린다
 * - 지금 기다리는 번호표와 다른 답은 버린다
 *
 * 모든 함수는 같은 스레드(메인)에서 부른다고 가정한다.
 */
class WaitRetry(
    private val timer: RetryTimer,
    private val sender: RetrySender,
    private val listener: RetryListener,
    private val newRequestId: () -> String = { UUID.randomUUID().toString() },
) {

    /** 설계 표의 상태 3개 */
    enum class State { IDLE, COUNTING, AWAITING }

    var state: State = State.IDLE
        private set

    private var kind: RetryKind? = null
    private var sessionId: String? = null
    private var key: String? = null

    /** 지금 답을 기다리는 요청의 번호표. 이것과 다른 답은 버린다. */
    private var awaitedRequestId: String? = null

    private var pending: Cancelable? = null

    /** 타이머를 새로 예약할 때마다 바뀐다. 지운 타이머가 뒤늦게 울려도 무시하기 위한 표시다. */
    private var round = 0

    /**
     * 처음 WAIT를 받았을 때 안내 엔진이 부른다(쉼 → 시간 세는 중).
     * 이미 재조회 중이면 이전 것은 지우고 새로 시작한다.
     */
    fun begin(kind: RetryKind, sessionId: String, key: String, wait: GuideAction.Wait) {
        clear()
        this.kind = kind
        this.sessionId = sessionId
        this.key = key
        listener.onWaiting(wait.say)
        schedule(wait.retryAfterMs)
    }

    /**
     * 다시 물은 요청의 답이 오면 보내는 쪽이 부른다.
     * [requestId]는 보낼 때 쓴 번호표다([RetryRequest.requestId]). 응답을 읽지 못하면 응답 안의 번호표가 없으므로
     * 이 번호로 어느 요청의 답인지 구분한다. 지금 기다리는 번호표와 다르면 옛날 요청의 답이라서 무시한다.
     * (A 취소 → B 대기 중 A의 읽지 못한 답이 늦게 와도 B는 계속 기다린다)
     */
    fun onResponse(requestId: String, response: InterpretedResponse) {
        // 다시 묻고 답을 기다리는 중이 아니거나 지금 기다리는 요청이 아니면 늦게 온 답이다.
        if (state != State.AWAITING || requestId != awaitedRequestId) return
        // 지금 요청의 답인데 읽지 못했다. 응답 안에 번호표가 없으니 멈추고 알린다.
        val unreadable = response.action as? GuideAction.Reject
        if (unreadable != null && response.requestId == null) {
            clear()
            listener.onProblem(unreadable.detail)
            return
        }
        // 응답에 적힌 번호표나 화면 번호가 다르면 버린다.
        if (response.requestId != requestId || response.key != key) return

        when (val action = response.action) {
            is GuideAction.Wait -> {
                listener.onWaiting(action.say)
                schedule(action.retryAfterMs)
            }
            is GuideAction.Reject -> {
                clear()
                listener.onProblem(action.detail)
            }
            else -> {
                clear()
                listener.onResult(action)
            }
        }
    }

    /**
     * 다시 보낸 요청이 통신 오류나 시간 초과로 실패했을 때 보내는 쪽이 부른다.
     * [requestId]는 실패한 요청의 번호표다. 지금 기다리는 번호표와 다르면 옛날 요청의 실패라서 무시한다.
     * (A 취소 → B 대기 중 A 실패가 늦게 와도 B는 계속 기다린다)
     */
    fun onSendFailed(requestId: String, detail: String) {
        if (state != State.AWAITING || requestId != awaitedRequestId) return
        clear()
        listener.onProblem(detail)
    }

    /** 어르신이 취소했다. 쉼이면 아무것도 하지 않는다. */
    fun cancel() {
        if (state == State.IDLE) return
        clear()
        listener.onStopped()
    }

    /** 기다리는 중 화면이 바뀌었다. 쉼이면 아무것도 하지 않는다. */
    fun onScreenChanged() {
        if (state == State.IDLE) return
        clear()
        listener.onAskAgainOnNewScreen()
    }

    private fun schedule(delayMs: Long) {
        pending?.cancel()
        val myRound = ++round
        state = State.COUNTING
        awaitedRequestId = null
        pending = timer.schedule(delayMs) { onTimeUp(myRound) }
    }

    private fun onTimeUp(firedRound: Int) {
        // 지운 타이머나 이전 타이머가 뒤늦게 울리면 무시한다(취소 후 재호출 없음).
        if (state != State.COUNTING || firedRound != round) return
        val request = RetryRequest(
            kind = requireNotNull(kind),
            sessionId = requireNotNull(sessionId),
            key = requireNotNull(key),
            requestId = newRequestId(),
        )
        pending = null
        awaitedRequestId = request.requestId
        state = State.AWAITING
        sender.send(request)
    }

    /** 무엇을 하던 중이든 멈추고 쉼으로 돌아간다. */
    private fun clear() {
        pending?.cancel()
        pending = null
        round++
        awaitedRequestId = null
        kind = null
        sessionId = null
        key = null
        state = State.IDLE
    }
}
