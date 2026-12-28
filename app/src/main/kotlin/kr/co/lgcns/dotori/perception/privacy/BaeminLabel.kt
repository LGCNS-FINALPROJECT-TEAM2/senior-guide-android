package kr.co.lgcns.dotori.perception.privacy

/** 화면 후보 하나의 글자. 개인정보를 이미 가린 값만 담는다. */
internal data class BaeminLabel(val text: String?, val desc: String?)

private const val HIDDEN = "[가림]"
private const val LONG_TEXT = 60 // C4 long_text_cap.over_chars
private const val KEPT_TEXT = 20 // C4 long_text_cap.keep_chars

private val phone = Regex("""(?<!\d)0\d{1,3}[-.\s)]{0,2}\d{3,4}[-.\s]?\d{4}(?!\d)""")
private val longNumber = Regex("""(?<![\d*])[\d*]{4}[-.\s]?[\d*]{2,4}[-.\s]?[\d*]{4}(?:[-.\s]?[\d*]{3,4})?(?![\d*])""")
private val date = Regex("""\d{4}[-.\s]\d{1,2}[-.\s]\d{1,2}""")
private val balance = Regex("""(잔액\s*)[\d,]+\s*원""")
// 숫자 바로 뒤에 「마리」, 「개」, 「가점」 같은 글자가 오면 주소가 아니라 메뉴나 가게 이름으로 본다.
private val road = Regex("""[가-힣A-Za-z0-9]+(?:대로|로|길)\s?\d+(?:-\d+)?(?:번?길(?:\s?\d+(?:-\d+)?)?)?(?!\d|,\d|[+%가-힣])""")
private val lot = Regex("""[가-힣]+\d*(?:동|리|가)\s\d+(?:-\d+(?:번지)?|번지)(?!\d)""")
private val unit = Regex("""\d+동\s?\d+호|(?<!\d)\d{2,4}호(?![가-힣])""")
private val person = Regex("""[가-힣]{2,4}(?=\s?님)""")
private val commonNames = setOf("고객", "회원", "사장", "손님", "기사", "라이더", "여러분", "점주")

/**
 * 배민 화면 글자를 서버로 보내기 전에 가린다. 전화, 긴 번호, 잔액, 리뷰, 긴 글은 C4 `sensitive` 규칙이다.
 * 주소와 「○○님」은 배민에 배달지와 이름이 보여서 더했다. 메뉴 이름, 금액, 수량은 그대로 둔다.
 */
internal fun maskBaeminLabel(raw: CharSequence?): String? {
    val label = raw?.filterNot { it.isISOControl() && it != '\n' && it != '\t' }?.toString()?.trim()
    if (label.isNullOrEmpty()) return null
    if (label.startsWith("별점 ")) return "[리뷰 ${label.length}자]"
    // 긴 번호를 먼저 가린다. 전화부터 찾으면 카드 번호의 앞부분만 가려진다.
    var masked = longNumber.replace(label) { if (date.matches(it.value)) it.value else HIDDEN }
    masked = phone.replace(masked, HIDDEN)
    masked = balance.replace(masked) { it.groupValues[1] + "[잔액]" }
    for (address in listOf(road, lot, unit)) masked = address.replace(masked, HIDDEN)
    masked = person.replace(masked) { if (it.value in commonNames) it.value else "[이름]" }
    return if (masked.length > LONG_TEXT) "${masked.take(KEPT_TEXT)}…(${masked.length}자)" else masked
}
