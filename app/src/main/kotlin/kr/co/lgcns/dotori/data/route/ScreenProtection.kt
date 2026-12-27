package kr.co.lgcns.dotori.data.route

internal enum class Protection(val blocked: Boolean) {
    NONE(false), CONFIRM_LIKE(false), SELF_INPUT(true), SECURE(true),
}

internal fun Connectome.Screen.protection(): Protection = when {
    risk == "STOP" -> Protection.SECURE
    risk == "WAIT" || sensitiveKind != null -> Protection.SELF_INPUT
    risk == "CONFIRM" -> Protection.CONFIRM_LIKE
    else -> Protection.NONE
}

/** 한 창을 읽는 동안만 사용한다. 글자나 입력값을 보관하지 않는다. */
internal class ScreenEvidence {
    private var amount = false
    private var consent = false
    private var transfer = false
    private var recipient = false
    private var account = false
    private var payment = false
    private var confirmation = false
    private var secure = false

    fun observe(label: String, button: Boolean = false) {
        val s = label.filterNot(Char::isWhitespace)
        if (s.isEmpty()) return
        if ("보안키패드" in s || "보안키보드" in s) secure = true
        if (credentials.any { it in s }) account = true
        if (!button && paymentFields.any { s == it || s == it + "선택" || s == it + "입력" || s.startsWith(it + ":") }) {
            payment = true
        }
        if ("보낼금액" in s || "결제금액" in s || won.containsMatchIn(s)) amount = true
        if ("결제동의" in s || "결제에동의" in s) consent = true
        if ("송금하기" in s) transfer = true
        if ("받는분" in s || "받는사람" in s) recipient = true
        if (actions.any { it in s }) confirmation = true
    }

    fun classify(hasInput: Boolean = false): Protection = when {
        secure -> Protection.SECURE
        payment || (account && hasInput) || (amount && (consent || transfer && recipient)) -> Protection.SELF_INPUT
        confirmation || account || hasInput -> Protection.CONFIRM_LIKE
        else -> Protection.NONE
    }

    private companion object {
        val won = Regex("[0-9]원")
        val credentials = listOf("로그인", "회원가입", "아이디", "회원번호", "본인인증", "본인확인",
            "휴대폰인증", "약관전체동의", "인증번호", "비밀번호")
        val paymentFields = listOf("카드번호", "결제수단", "결제비밀번호", "카카오페이결제")
        val actions = listOf("예약확정", "예매", "결제", "전송", "삭제", "탈퇴", "송금")
    }
}

internal object SensitiveScreen {
    fun classify(
        elements: List<UiText>,
        packageName: String? = null,
        password: Boolean = false,
        secure: Boolean = false,
    ): Protection {
        if (secure) return Protection.SECURE
        if (password || packageName == "com.kakaopay.app" ||
            packageName == "com.samsung.android.biometrics.app.setting") return Protection.SELF_INPUT
        val evidence = ScreenEvidence()
        var readable = false
        var input = false
        for (element in elements) {
            if (element.editable) {
                if (element.role != "SEARCH") input = true
                continue
            }
            if (element.text.isBlank()) continue
            readable = true
            if (packageName == "com.kakao.talk" && "카카오페이" in element.text) return Protection.SELF_INPUT
            evidence.observe(element.text, element.role == "BUTTON")
        }
        return if (readable) evidence.classify(input) else Protection.SECURE
    }

    fun isSensitive(elements: List<UiText>) = classify(elements).blocked
}
