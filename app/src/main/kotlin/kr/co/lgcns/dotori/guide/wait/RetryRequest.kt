package kr.co.lgcns.dotori.guide.wait

/** 어느 질문을 다시 묻는지. next는 화면 판단, intent는 어르신 말 해석이다. */
enum class RetryKind { NEXT, INTENT }

/**
 * WAIT 뒤 다시 물을 때 보낼 정보. 직전 요청에서 바뀌거나 꼭 맞춰야 하는 칸만 담는다.
 * app · screen 같은 나머지 칸은 직전 요청을 만든 쪽(통신 모듈)이 그대로 다시 쓴다.
 *
 * @property sessionId 그대로
 * @property key 그대로. next면 snapshotId, intent면 utteranceId
 * @property requestId 새로 만든 번호표
 */
data class RetryRequest(
    val kind: RetryKind,
    val sessionId: String,
    val key: String,
    val requestId: String,
) {
    /** 다시 묻는 요청은 늘 WAITING이다. 서버는 이 값을 보고 AI를 새로 부르지 않는다. */
    val stuck: String get() = STUCK_WAITING

    companion object {
        const val STUCK_WAITING = "WAITING"
    }
}
