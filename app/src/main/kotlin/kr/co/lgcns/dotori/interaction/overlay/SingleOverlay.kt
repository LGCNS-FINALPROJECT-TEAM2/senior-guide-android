package kr.co.lgcns.dotori.interaction.overlay

/**
 * 화면 위에 같은 오버레이를 하나만 둔다.
 * 표시를 두 번 불러도 창은 하나이고, 지운 뒤에는 남은 창이 없다.
 * 실제 창 추가와 제거는 [add], [remove]로 받아서 단위 테스트에서 WindowManager 없이 확인한다.
 */
internal class SingleOverlay<V : Any>(
    private val add: (V) -> Unit,
    private val remove: (V) -> Unit,
) {
    var current: V? = null
        private set

    val isShowing: Boolean get() = current != null

    /** 이미 떠 있으면 아무것도 하지 않고 false. 새로 띄웠으면 true. */
    fun show(create: () -> V): Boolean {
        if (current != null) return false
        val view = create()
        add(view)
        current = view
        return true
    }

    /** 떠 있던 창을 지웠으면 true. 없으면 false. */
    fun hide(): Boolean {
        val view = current ?: return false
        current = null
        remove(view)
        return true
    }
}
