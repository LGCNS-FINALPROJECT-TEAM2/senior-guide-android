package kr.co.lgcns.dotori.data.route

/** 기기 안 커넥톰으로 판단한 결과. 서버에 물을지는 안내 엔진(guide.engine)이 정한다. */
internal sealed interface RouteDecision {

    /** 지도에 맞는 길이 하나 있다. */
    data class Step(val edge: RouteEdge) : RouteDecision

    /** 기기에서 정하지 못했다. 짐작하지 않고 이유만 돌려준다. */
    data class Unresolved(val reason: Reason) : RouteDecision

    enum class Reason {
        /** 지도가 없거나 손상돼 쓰지 않았다. */
        NO_MAP,

        /** 지도에 없는 화면이다. 예전 좌표를 다시 쓰지 않는다. */
        UNKNOWN_SCREEN,

        /** 등록된 화면이지만 이 목표로 가는 길이 없다. */
        NO_EDGE,

        /** 목표가 화면에 보이는지 몰라서 길을 하나로 정할 수 없다. */
        NEED_VISIBILITY,
    }
}

/**
 * 현재 화면 키와 목표로 다음 길을 찾는다. 통신하지 않고 상태를 갖지 않는다.
 * 같은 입력이면 늘 같은 결과를 돌려준다.
 */
internal object RouteDecider {

    fun decide(map: RouteMap?, goal: String, screen: String, targetVisible: Boolean? = null): RouteDecision {
        if (map == null) return RouteDecision.Unresolved(RouteDecision.Reason.NO_MAP)
        if (screen !in map.screens) return RouteDecision.Unresolved(RouteDecision.Reason.UNKNOWN_SCREEN)

        val candidates = map.edges.filter { it.from == screen && it.goal == goal }
        if (candidates.isEmpty()) return RouteDecision.Unresolved(RouteDecision.Reason.NO_EDGE)

        // RouteMap.of가 겹치는 길을 막았으니 조건 없는 길은 많아야 하나다.
        candidates.singleOrNull { it.targetVisible == null }?.let { return RouteDecision.Step(it) }
        if (targetVisible == null) return RouteDecision.Unresolved(RouteDecision.Reason.NEED_VISIBILITY)
        return candidates.singleOrNull { it.targetVisible == targetVisible }
            ?.let { RouteDecision.Step(it) }
            ?: RouteDecision.Unresolved(RouteDecision.Reason.NO_EDGE)
    }
}
