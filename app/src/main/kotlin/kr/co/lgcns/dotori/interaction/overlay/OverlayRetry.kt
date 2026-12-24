package kr.co.lgcns.dotori.interaction.overlay

/**
 * 창 추가에 실패했을 때 다시 시도할지 정한다. [start]부터 [stop]까지만 원하고, 최대 [max]번까지 다시 시도한다.
 * 실제 시간 지연은 호출하는 쪽이 맡아서 단위 테스트에서 시계 없이 확인한다.
 */
internal class OverlayRetry(private val max: Int) {
    var wanted: Boolean = false
        private set
    private var used = 0

    fun start() {
        wanted = true
        used = 0
    }

    fun stop() {
        wanted = false
    }

    /** 한 번 더 시도해도 되면 true. 원하지 않거나 횟수를 다 쓰면 false. */
    fun next(): Boolean {
        if (!wanted || used >= max) return false
        used++
        return true
    }
}
