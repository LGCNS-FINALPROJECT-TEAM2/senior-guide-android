package kr.co.lgcns.dotori.ui.component

/** 목록 한 줄에서 이름과 오른쪽 값을 놓는 법. Android에 기대지 않아 단위 시험으로 확인한다. */
internal enum class RowFit {
    /** 한 줄에 나란히. */
    ONE_LINE,

    /** 값이 접히고 이름은 한 줄. 이름이 먼저 읽혀야 해서 값부터 접는다. */
    VALUE_WRAPS,

    /** 이름이 접히고 값은 한 줄. */
    NAME_WRAPS,

    /** 값을 이름 아래로. */
    BELOW;

    companion object {
        /**
         * 낱말 가운데에서 줄이 바뀌지 않는 첫 번째를 고른다. 값은 모두 px다.
         *
         * @param name 이름을 한 줄로 쓴 너비. [nameWord]는 이름에서 가장 긴 낱말의 너비다. 오른쪽 값([value] · [valueWord])도 같다.
         * @param gap 둘 사이.
         * @param width 둘이 함께 쓸 수 있는 폭.
         */
        fun of(name: Int, nameWord: Int, value: Int, valueWord: Int, gap: Int, width: Int): RowFit = when {
            name + gap + value <= width -> ONE_LINE
            name + gap + valueWord <= width -> VALUE_WRAPS
            nameWord + gap + value <= width -> NAME_WRAPS
            else -> BELOW
        }
    }
}
