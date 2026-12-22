package kr.co.lgcns.dotori.ui.component

/**
 * 나란히 놓인 버튼에 넣을 글을 단어(띄어쓰기) 단위로 두 줄 안에 나눈다(화면 명세 4-3).
 * 「코레일+ 열기」는 「코레일+ / 열기」로 나누고, 「열 / 기」처럼 단어 가운데에서 끊지 않는다.
 *
 * [fits]는 글 한 줄이 버튼 안 글자 폭에 들어가는지다. 한 줄에 들어가면 그대로, 두 줄로 나눌 수 있으면
 * 줄바꿈을 넣은 글을, 어느 쪽도 안 되면(단어 하나가 한 줄보다 길 때 등) null을 돌려준다. null이면 버튼을 위아래로 쌓는다.
 * 첫 줄에 단어를 최대한 많이 둔다.
 */
internal fun splitLabel(label: String, fits: (String) -> Boolean): String? {
    val text = label.trim()
    if (fits(text)) return text
    val words = text.split(' ').filter { it.isNotEmpty() }
    for (cut in words.size - 1 downTo 1) {
        val first = words.take(cut).joinToString(" ")
        val second = words.drop(cut).joinToString(" ")
        if (fits(first) && fits(second)) return "$first\n$second"
    }
    return null
}
