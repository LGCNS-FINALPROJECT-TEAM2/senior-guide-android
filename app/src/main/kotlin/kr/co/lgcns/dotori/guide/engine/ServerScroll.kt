package kr.co.lgcns.dotori.guide.engine

/** 서버 지시로 넘긴 뒤 화면 수집기(3.3.1.5)가 알려 준 결과. */
internal sealed interface ScrollResult {
    /** 보이는 목록이 바뀌었다. [snapshotId]는 새로 만든 화면 번호다. */
    data class ListChanged(val snapshotId: String) : ScrollResult

    /** 같은 화면이고 목록도 그대로다. */
    data object NoMove : ScrollResult

    /** 다른 화면이 됐거나, 사용자가 멈췄거나, 비교하지 못했다. 스크롤 결과로는 아무것도 보내지 않는다. */
    data object Unusable : ScrollResult
}

/** 스크롤 뒤 보낼 `next`의 번호와 stuck. 통신이 끊겨 다시 보낼 때는 이 값을 그대로 쓴다(같은 requestId). */
internal data class ScrollRequest(val snapshotId: String, val requestId: String, val stuck: String)

/**
 * 서버 지시 스크롤 하나마다 `next`를 한 번만 만든다(12/22 합의 2-04, 12/24 전송 방식 확정).
 *
 * - 목록이 바뀌면 새 snapshotId와 새 requestId로 NONE, 그대로면 지시받은 snapshotId와 새 requestId로 NO_MOVE.
 * - 지시가 없는 스크롤(앱 자체 스크롤), 두 번째 결과, 지난 지시의 결과에는 만들지 않는다.
 * - 목록 끝과 최대 5회는 서버가 판단한다. 여기서 횟수를 세거나 스스로 다시 넘기지 않는다.
 */
internal class ServerScroll(private val newRequestId: () -> String) {
    private data class Order(val snapshotId: String, val requestId: String)

    private var waiting: Order? = null
    private var last: Order? = null

    /** NO_MOVE를 보낸 화면. 같은 화면에 또 온 스크롤 지시는 따르지 않는다. */
    private var ended: String? = null

    val isWaiting: Boolean get() = waiting != null

    /** 스크롤 지시([snapshotId] 화면, [requestId] 요청의 답)가 왔다. 넘겨도 되면 true, 이미 받은 지시거나 목록 끝을 알린 화면이면 false다. */
    fun order(snapshotId: String, requestId: String): Boolean {
        val order = Order(snapshotId, requestId)
        if (order == last || snapshotId == ended) return false
        last = order
        waiting = order
        return true
    }

    /** [orderedSnapshotId]는 지시받은 화면 번호다. 보낼 것이 없으면 null이다. */
    fun result(orderedSnapshotId: String, result: ScrollResult): ScrollRequest? {
        val order = waiting ?: return null
        if (order.snapshotId != orderedSnapshotId) return null
        waiting = null
        return when (result) {
            is ScrollResult.ListChanged ->
                // 번호가 그대로면 새 화면이라고 볼 수 없다. 옛 번호에 NONE을 보내지 않는다.
                if (result.snapshotId == order.snapshotId) null else ScrollRequest(result.snapshotId, newRequestId(), "NONE")
            ScrollResult.NoMove -> {
                ended = order.snapshotId
                ScrollRequest(order.snapshotId, newRequestId(), "NO_MOVE")
            }
            ScrollResult.Unusable -> null
        }
    }

    /** 화면이 바뀌었거나 사용자가 멈췄다. 뒤에 온 결과로는 보내지 않는다. */
    fun cancel() {
        waiting = null
    }

    /** 안내가 끝났다. */
    fun clear() {
        waiting = null
        last = null
        ended = null
    }
}
