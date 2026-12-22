package kr.co.lgcns.dotori.ui.component

/**
 * 한 번만 통과시키는 문. 빠르게 두 번 눌러도 선택 이벤트는 한 번만 보낸다.
 * 다음 질문으로 바뀌면 [reset]하거나 새 인스턴스를 만든다.
 */
class SingleFire {
    private var fired = false

    fun tryFire(): Boolean {
        if (fired) return false
        fired = true
        return true
    }

    fun reset() {
        fired = false
    }
}
