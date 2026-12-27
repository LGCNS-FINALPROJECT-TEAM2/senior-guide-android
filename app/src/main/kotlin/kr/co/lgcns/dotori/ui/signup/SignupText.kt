package kr.co.lgcns.dotori.ui.signup

/** 숫자만 고른다. 붙여 넣은 글(「인증번호 482913 입니다」)도 여기를 지난다. */
private fun String.digits(): String = filter { it in '0'..'9' }

/** 휴대폰 번호. 들고 있는 값은 숫자뿐이고, 줄(-)은 보일 때만 넣는다. Android에 기대지 않아 단위 시험으로 확인한다. */
internal object PhoneNumber {
    const val LENGTH = 11
    private const val COUNTRY = "+82"

    /** 줄이 들어가는 자리. 010-1234-5678 */
    private val dashAfter = listOf(3, 7)

    /** 쓰거나 붙여 넣은 글에서 번호만 고른다. 폰이 채워 준 「+82 10-…」은 010으로 바꾼다. 몇 자리를 쓰다가 붙여 넣었으면 쓰던 것을 버린다. */
    fun clean(typed: String): String {
        val abroad = typed.lastIndexOf(COUNTRY)
        val local = if (abroad < 0) typed.digits() else "0" + typed.substring(abroad + COUNTRY.length).digits().removePrefix("0")
        return local.take(LENGTH)
    }

    /** 숫자 사이에 줄을 넣는다. 다음 숫자가 있을 때만 넣어 끝에 줄이 남지 않는다. */
    fun dashed(digits: String): String = buildString {
        digits.forEachIndexed { i, c ->
            if (i in dashAfter) append('-')
            append(c)
        }
    }

    /** 숫자 [offset]개 뒤의 커서가 줄을 넣은 글에서는 어디인지. */
    fun toDashed(offset: Int): Int = offset + dashAfter.count { offset > it }

    /** 줄을 넣은 글의 [offset] 자리가 숫자로는 몇 개 뒤인지. */
    fun fromDashed(offset: Int): Int = offset - dashAfter.withIndex().count { (i, at) -> offset > at + i }
}

/** 문자로 받은 번호 여섯 자리. */
internal object SmsCode {
    const val LENGTH = 6
    private val whole = Regex("(?<!\\d)\\d{$LENGTH}(?!\\d)")

    /**
     * 쓰던 번호([before])가 [typed]로 바뀐 뒤의 번호. 숫자만 여섯 자리까지 남긴다.
     * 문자를 통째로 붙여 넣었으면 「3분 안에」 같은 다른 숫자가 섞이지 않게, 이어진 숫자가 꼭 여섯 자리인 것을 먼저 찾는다.
     * 몇 자리를 쓰다가 문자로 받은 여섯 자리를 붙여 넣으면, 쓰던 것을 버리고 붙여 넣은 번호를 쓴다.
     */
    fun next(before: String, typed: String): String {
        whole.find(typed.removePrefix(before))?.let { return it.value }
        val digits = typed.digits()
        val added = digits.removePrefix(before)
        return (if (added.length >= LENGTH) added else digits).take(LENGTH)
    }

    /** 칸마다 한 자리씩. 아직 쓰지 않은 칸은 빈 글이다. */
    fun cells(code: String): List<String> = List(LENGTH) { code.getOrNull(it)?.toString().orEmpty() }

    /** 지금 쓸 칸. 여섯 자리가 다 찼으면 없다. */
    fun current(code: String): Int? = code.length.takeIf { it < LENGTH }
}

/**
 * 인증번호 칸이 부르는 쪽에 알린 번호를 기억한다. 키보드가 여섯 자리를 한 번에 넣고 확정을 따로 보내면
 * 화면이 다시 그려지기 전에 같은 번호가 한 번 더 온다. 그대로 알리면 확인이 두 번 간다.
 */
internal class CodeTyping(private var told: String) {
    /** 칸의 글이 [typed]로 바뀌었다. 알릴 번호를 돌려주고, 이미 알린 번호면 null이다. */
    fun next(typed: String): String? {
        val next = SmsCode.next(told, typed)
        if (next == told) return null
        told = next
        return next
    }
}

/** 남은 시간. 521초는 「8:41」, 다 지나면 「0:00」. */
internal fun timeLeft(seconds: Int): String {
    val left = seconds.coerceAtLeast(0)
    return "${left / 60}:${(left % 60).toString().padStart(2, '0')}"
}
