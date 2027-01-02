package kr.co.lgcns.dotori.guide.start

/**
 * 앱 이름 뒤 조사(을/를 · 이/가)를 받침에 맞춰 고른다(3.4.2.1).
 * 「코레일+를 열까요?」 · 「배민을 열까요?」, 「코레일+가 폰에 없어요」 · 「배민이 폰에 없어요」.
 *
 * 받침은 소리 나는 대로 본다. 「+」는 「플러스」, 숫자는 한국어 읽기, 영문 대문자 약어는 글자 이름으로 읽는다.
 * 판단할 수 없는 글자로 끝나면 「을(를)」 · 「이(가)」로 둘 다 보인다.
 */
object AppNameParticle {

    /** 「을」 또는 「를」을 붙인 이름. */
    fun object_(name: String): String = name + pick(name, "을", "를", "을(를)")

    /** 「이」 또는 「가」를 붙인 이름. */
    fun subject(name: String): String = name + pick(name, "이", "가", "이(가)")

    private fun pick(name: String, withFinal: String, withoutFinal: String, unknown: String): String =
        when (hasFinal(name.trimEnd())) {
            true -> withFinal
            false -> withoutFinal
            null -> unknown
        }

    /** 마지막 소리에 받침이 있으면 true, 없으면 false, 모르면 null. */
    internal fun hasFinal(name: String): Boolean? {
        val last = name.lastOrNull() ?: return null
        return when {
            last in '가'..'힣' -> (last - '가') % 28 != 0
            last == '+' -> false // 플러스
            last in '0'..'9' -> last in DIGITS_WITH_FINAL
            last.uppercaseChar() in 'A'..'Z' -> last.uppercaseChar() in LETTERS_WITH_FINAL
            else -> null
        }
    }

    /** 영, 일, 삼, 육, 칠, 팔은 받침이 있다. 이, 사, 오, 구는 없다. */
    private const val DIGITS_WITH_FINAL = "013678"

    /** 엘(L), 엠(M), 엔(N), 알(R)만 받침이 있다. */
    private const val LETTERS_WITH_FINAL = "LMNR"
}
