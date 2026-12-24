package kr.co.lgcns.dotori.data.route

/**
 * 지금 화면이 커넥톰에서 어떤 화면인지(3.5.1.2, 석주님 12/22 답변 2번).
 * 미등록 화면, 등록됐지만 다음 행동이 없는 화면, 완료 화면을 나눈다. 길을 고르는 일은 하지 않는다.
 */
internal enum class ScreenKind {
    /** 커넥톰 screens 목록에 없다. 짐작하지 않고 서버 판단으로 넘긴다. */
    UNREGISTERED,

    /** 등록 화면이고, 이 일에 쓸 수 있는 길(공통 길 포함)이 있다. */
    HAS_NEXT,

    /** 등록 화면이지만 이 일에 쓸 수 있는 길이 없다. 완료로 보지 않는다. */
    NO_NEXT,

    /** 그 일의 done 조건을 채웠다. 완료 화면에 왔고, 그 전에 done.after 화면을 지났다. */
    DONE,
}

internal object ScreenStatus {

    /**
     * @param screen 화면 판별이 정한 화면 키. 정하지 못했으면 null.
     * @param seen 이번 안내 세션에서 지나온 화면 키. done.after 확인에만 쓴다.
     */
    fun classify(map: Connectome, feature: String, screen: String?, seen: Collection<String> = emptyList()): ScreenKind {
        if (screen.isNullOrBlank() || screen !in map.screenKeys) return ScreenKind.UNREGISTERED
        val done = map.feature(feature)?.done
        if (done != null && done.screen == screen && (done.after == null || done.after in seen)) return ScreenKind.DONE
        return if (map.usableEdges(screen, feature).isEmpty()) ScreenKind.NO_NEXT else ScreenKind.HAS_NEXT
    }
}
