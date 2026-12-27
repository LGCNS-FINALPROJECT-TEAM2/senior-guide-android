package kr.co.lgcns.dotori.ui.component

/** 버튼 둘을 놓는 법. */
internal enum class ButtonPair {
    /** 왼쪽은 늘 같은 폭, 오른쪽이 나머지. */
    FIXED,

    /** 반씩. */
    HALF,

    /** 위아래. 오른쪽 것이 위로 온다. */
    STACKED,
}

/** 버튼 그룹과 카드의 자리 계산. Android에 기대지 않아 단위 시험으로 확인한다. 값은 모두 px다. */
internal object CardLayout {
    /**
     * 버튼 둘을 어떻게 놓을지. 글이 버튼 안에서 접히지 않는 첫 번째를 고른다. 다 접히면 위아래로 놓는다.
     *
     * @param left 왼쪽 버튼의 글이 한 줄로 들어가는 가장 좁은 폭.
     * @param right 오른쪽 버튼이 안쪽 여백까지 다 둔 폭. [rightLeast]는 여백을 줄였을 때의 가장 좁은 폭.
     * @param fixed 왼쪽의 고정 폭.
     * @param equal 무게가 같은 두 버튼이면 true. 고정 폭을 쓰지 않고 반씩부터 본다.
     */
    fun pair(left: Int, right: Int, rightLeast: Int, fixed: Int, gap: Int, width: Int, equal: Boolean): ButtonPair = when {
        !equal && left <= fixed && right <= width - gap - fixed -> ButtonPair.FIXED
        maxOf(left, rightLeast) <= (width - gap) / 2 -> ButtonPair.HALF
        else -> ButtonPair.STACKED
    }

    /**
     * 카드 윗선에 앉을 토리의 높이. [sizes]를 앞에서부터 보고 카드 위에 앉혔을 때 [room]을 넘지 않는 첫 번째를 고른다.
     * 다 넘으면 0이고, 그때는 토리를 뺀다. 토리의 바닥은 카드 뒤로 [overlap]만큼 들어간다.
     */
    fun seat(card: Int, room: Int, overlap: Int, sizes: List<Int>): Int =
        sizes.firstOrNull { card + it - overlap <= room } ?: 0
}
