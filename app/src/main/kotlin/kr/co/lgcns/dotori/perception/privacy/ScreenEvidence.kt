package kr.co.lgcns.dotori.perception.privacy

/** 한 창을 읽는 동안만 사용한다. 글자나 입력값을 보관하지 않는다. */
internal class ScreenEvidence {
    private var amount = false
    private var consent = false
    private var transfer = false
    private var recipient = false

    fun blocked(label: String, button: Boolean): Boolean {
        val s = label.filterNot(Char::isWhitespace)
        if ("보안키패드" in s || "보안키보드" in s) return true
        if (!button && paymentFields.any { s == it || s == it + "선택" || s == it + "입력" || s.startsWith(it + ":") }) {
            return true
        }
        if ("보낼금액" in s || "결제금액" in s || won.containsMatchIn(s)) amount = true
        if ("결제동의" in s || "결제에동의" in s) consent = true
        if ("송금하기" in s) transfer = true
        if ("받는분" in s || "받는사람" in s) recipient = true
        return amount && (consent || transfer && recipient)
    }

    private companion object {
        val won = Regex("[0-9]원")
        val paymentFields = listOf("카드번호", "결제수단", "결제비밀번호", "카카오페이결제")
    }
}
