package kr.co.lgcns.dotori.perception.scroll

import java.util.UUID
import kr.co.lgcns.dotori.guide.wait.Cancelable
import kr.co.lgcns.dotori.guide.wait.RetryTimer

/** 좌표를 제외한 화면 정보. 목록은 노출 순서대로, 원문 대신 세션 안에서만 유효한 항목 키를 사용한다. */
internal class ScrollFrame(
    val windowId: Int,
    val frameSig: String,
    visibleKeys: List<Long>,
) {
    val keys = visibleKeys.toList()

    init {
        require(windowId >= 0 && frameSig.isNotBlank())
    }
}

internal enum class ScrollSource { LOCAL, SERVER }

/** 3.5.1.3에 전달할 판정. 새 요청 번호 생성과 실제 전송은 안내 엔진에서 처리한다. */
internal sealed interface ScrollOutcome {
    data object LocalOnly : ScrollOutcome
    data class ListChanged(val snapshotId: String) : ScrollOutcome
    data object NoMovement : ScrollOutcome
    data class ScreenChanged(val snapshotId: String) : ScrollOutcome
    data object Unavailable : ScrollOutcome
}

/** Only these two decisions may trigger next. The caller owns requestId and transport retries. */
internal data class ScrollReport(val snapshotId: String, val stuck: String)

internal fun ScrollOutcome.report(previousId: String): ScrollReport? = when (this) {
    is ScrollOutcome.ListChanged -> ScrollReport(snapshotId, "NONE")
    ScrollOutcome.NoMovement -> ScrollReport(previousId, "NO_MOVE")
    ScrollOutcome.LocalOnly, is ScrollOutcome.ScreenChanged, ScrollOutcome.Unavailable -> null
}

/** T는 한 번 읽은 좌표 판정 결과다. 필수 버튼이 없으면 null로 두고 표시를 복원하지 않는다. */
internal data class ScrollRead<T : Any>(val frame: ScrollFrame, val position: T?)

/**
 * 메인 스레드 전용. 시작 시 기존 80ms 예약과 표시를 함께 제거한다.
 * 정지 전에는 같은 화면의 일반 갱신을 막고, 종료·권한 해제·다른 앱 전환 시 cancel을 호출한다.
 * 서버 지시 실행 직후에도 시작해 이벤트가 없는 목록 끝을 확인할 수 있다.
 */
internal class ScrollTracker<T : Any>(
    private val timer: RetryTimer,
    private val hideAndCancelRefresh: () -> Unit,
    private val readOnce: () -> ScrollRead<T>?,
    private val onSettled: (snapshotId: String?, position: T?, outcome: ScrollOutcome) -> Unit,
    private val newId: () -> String = { UUID.randomUUID().toString() },
) {
    private class Start(val source: ScrollSource, val id: String, val frame: ScrollFrame)

    private var start: Start? = null
    private var pending: Cancelable? = null
    private var generation = 0L

    val scrolling: Boolean get() = start != null

    /** 첫 이벤트만 기준 화면을 저장한다. 연속·역방향 이벤트는 onScroll로 합친다. */
    fun begin(source: ScrollSource, snapshotId: String, before: ScrollFrame) {
        require(snapshotId.isNotBlank())
        cancel()
        start = Start(source, snapshotId, before)
        hideAndCancelRefresh()
        onScroll()
    }

    fun onScroll() {
        val initial = start ?: return
        val ticket = ++generation
        pending?.cancel()
        pending = timer.schedule(200L) {
            if (ticket != generation) return@schedule
            pending = null
            val result = readOnce()
            if (ticket != generation) return@schedule
            start = null
            generation++
            if (result == null) {
                onSettled(null, null, ScrollOutcome.Unavailable)
            } else {
                settle(initial, result)
            }
        }
    }

    fun cancel() {
        generation++
        start = null
        pending?.cancel()
        pending = null
    }

    private fun settle(initial: Start, result: ScrollRead<T>) {
        val before = initial.frame
        val after = result.frame
        when {
            before.windowId != after.windowId || before.frameSig != after.frameSig -> {
                // 다른 화면에 이전 강조나 서버 스크롤 지시를 적용하지 않는다.
                val id = newId()
                onSettled(id, null, ScrollOutcome.ScreenChanged(id))
            }
            initial.source == ScrollSource.LOCAL ->
                onSettled(initial.id, result.position, ScrollOutcome.LocalOnly)
            before.keys.isEmpty() || after.keys.isEmpty() ->
                onSettled(null, null, ScrollOutcome.Unavailable)
            before.keys == after.keys ->
                onSettled(initial.id, result.position, ScrollOutcome.NoMovement)
            else -> {
                val id = newId()
                onSettled(id, result.position, ScrollOutcome.ListChanged(id))
            }
        }
    }
}
