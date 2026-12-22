package kr.co.lgcns.dotori.interaction.overlay

/**
 * 화면 위에 같은 오버레이를 하나만 둔다.
 * 표시를 두 번 불러도 창은 하나이고, 지운 뒤에는 남은 창이 없다.
 * 실제 창 추가와 제거는 [add], [remove]로 받아서 단위 테스트에서 WindowManager 없이 확인한다.
 *
 * 창 추가가 실패하면(예: 접근성 서비스 연결 직후 창 토큰이 아직 유효하지 않아 BadTokenException) 앱을 끄지 않고
 * false를 돌려주며 아무것도 띄우지 않은 상태로 남는다. 다시 [show]를 부르면 새로 시도한다.
 */
internal class SingleOverlay<V : Any>(
    private val add: (V) -> Unit,
    private val remove: (V) -> Unit,
) {
    var current: V? = null
        private set

    val isShowing: Boolean get() = current != null

    /** 마지막 [show]에서 창 추가가 실패했으면 그 오류. 성공하거나 이미 떠 있었으면 null. */
    var lastFailure: RuntimeException? = null
        private set

    /** 이미 떠 있으면 아무것도 하지 않고 false. 새로 띄웠으면 true. 창 추가에 실패하면 false이고 [lastFailure]에 남긴다. */
    fun show(create: () -> V): Boolean {
        lastFailure = null
        if (current != null) return false
        val view = create()
        try {
            add(view)
        } catch (error: RuntimeException) {
            lastFailure = error
            return false
        }
        current = view
        return true
    }

    /** 떠 있던 창을 지웠으면 true. 없으면 false. 창이 이미 시스템에서 사라져 제거가 실패해도 상태는 비운다. */
    fun hide(): Boolean {
        val view = current ?: return false
        current = null
        try {
            remove(view)
        } catch (_: RuntimeException) {
            // 서비스 해제와 겹쳐 창이 먼저 사라진 경우. 남은 창이 없으니 그대로 둔다.
        }
        return true
    }
}
