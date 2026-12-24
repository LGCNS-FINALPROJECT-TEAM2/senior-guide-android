package kr.co.lgcns.dotori.guide.engine

/**
 * 진척도(APP-06-25, 화면 319). 그리는 일은 표시 쪽이 한다.
 * [total]은 안내를 시작할 때 정한 경로 길이이고 안내 중에 바뀌지 않는다. [reached]는 지금까지 간 가장 먼 순번(1부터)이다.
 */
internal data class GuideProgress(val total: Int, val reached: Int = 0, val done: Boolean = false) {

    /** 남은 단계 수. 지금 하는 단계를 넣어 센다. 다 마쳤으면 0이다. */
    val remaining: Int get() = if (done) 0 else total - maxOf(reached, 1) + 1

    /** 뒤로 가거나 경로에 없는 화면이면 그대로 두고, 건너뛰면 도착한 곳까지 올린다. */
    fun at(route: List<String>, screen: String): GuideProgress =
        copy(reached = maxOf(reached, route.indexOf(screen) + 1))
}
