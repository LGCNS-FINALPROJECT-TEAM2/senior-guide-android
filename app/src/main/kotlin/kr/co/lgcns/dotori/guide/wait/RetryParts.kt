package kr.co.lgcns.dotori.guide.wait

import kr.co.lgcns.dotori.guide.response.GuideAction

/*
 * WaitRetry가 쓰는 바꿔 끼울 수 있는 부품의 모양.
 * 실제 앱에서는 안드로이드 타이머와 통신 모듈을, 시험에서는 가짜를 끼운다.
 */

/** 예약해 둔 일을 취소하는 손잡이. 여러 번 불러도 안전해야 한다. */
fun interface Cancelable {
    fun cancel()
}

/** 타이머 부품: [delayMs] 뒤에 [action]을 한 번 실행한다. 돌려받은 손잡이로 취소한다. */
fun interface RetryTimer {
    fun schedule(delayMs: Long, action: () -> Unit): Cancelable
}

/**
 * 보내기 부품: 직전 요청을 [RetryRequest]의 값으로 바꿔 서버에 다시 보낸다.
 * 서버 답은 기다리지 않고 돌아오며, 답이 오면 보내는 쪽이 보낸 번호표와 함께 [WaitRetry.onResponse]로 넘겨준다.
 */
fun interface RetrySender {
    fun send(request: RetryRequest)
}

/** 결과 알림: 재조회가 바깥(안내 엔진)에 알리는 5가지. */
interface RetryListener {

    /** WAIT를 받아 기다리기 시작했다. 「잠깐만요」 표시용. */
    fun onWaiting(say: String?)

    /** WAIT가 아닌 답이 왔다. 최종 실패(AI_RETRY_EXHAUSTED)도 여기로 온다. */
    fun onResult(action: GuideAction)

    /** 이상한 답이 와서 멈췄다. 「잠시 문제가 있어요」 표시용. */
    fun onProblem(detail: String)

    /** 기다리는 중 화면이 바뀌어 멈췄다. 새 화면으로 새로 물어야 한다(stuck NONE). */
    fun onAskAgainOnNewScreen()

    /** 어르신이 취소해서 멈췄다. */
    fun onStopped()
}
