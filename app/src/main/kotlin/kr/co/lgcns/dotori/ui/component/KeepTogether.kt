package kr.co.lgcns.dotori.ui.component

/**
 * 떨어지면 어색한 낱말을 같은 줄에 둔다(「~ 수 있어요」 「~ 주세요」 「누를 곳」). 글자는 그대로이고 줄이 바뀌는 자리만 달라진다.
 * 폰은 낱말 사이면 어디서든 줄을 바꿔서, 글자를 키우면 「주세요」만 다음 줄로 넘어간다.
 */
internal fun String.keepTogether(): String = Pairs.fold(this) { text, pair -> pair.replace(text) { it.value.replace(' ', NO_BREAK_SPACE) } }

private const val NO_BREAK_SPACE = '\u00A0'

private val Pairs = listOf(
    Regex("[가-힣] 수 [있없]"),
    Regex("[누고]를 (곳|차례)"),
    Regex("토리 버튼|뒤로 가기|첫 화면|잘 모르겠어요"),
    Regex("[가-힣] (주세요|주시면|드려요|드릴게요|드릴|보세요|보시겠어요|있어요|없어요|돼요|동안|줘)(?=$|[ .,?」])"),
)
