package kr.co.lgcns.dotori.perception.privacy

/** 화면 후보 하나의 글자. 개인정보를 이미 가린 값만 담는다. */
internal data class BaeminLabel(val text: String?, val desc: String?)

internal const val HIDDEN = "[가림]"
private const val LONG_TEXT = 60 // C4 long_text_cap.over_chars
private const val KEPT_TEXT = 20 // C4 long_text_cap.keep_chars

private val phone = Regex("""(?<!\d)0\d{1,3}[-.\s)]{0,2}\d{3,4}[-.\s]?\d{4}(?!\d)""")
private val longNumber = Regex("""(?<![\d*])[\d*]{4}[-.\s]?[\d*]{2,4}[-.\s]?[\d*]{4}(?:[-.\s]?[\d*]{3,4})?(?![\d*])""")
private val date = Regex("""\d{4}[-.\s]\d{1,2}[-.\s]\d{1,2}""")
private val balance = Regex("""(잔액\s*)[\d,]+\s*원""")
// 숫자 바로 뒤에 「마리」, 「개」, 「가점」 같은 글자가 오면 주소가 아니라 메뉴나 가게 이름으로 본다.
private val road = Regex("""[가-힣A-Za-z0-9]+(?:대로|로|길)\s?\d+(?:-\d+)?(?:번?길(?:\s?\d+(?:-\d+)?)?)?(?!\d|[.,]\d|[+%가-힣])""")
private val lot = Regex("""[가-힣]+\d*(?:동|리|가)\s\d+(?:-\d+(?:번지)?|번지)(?!\d)""")
private val unit = Regex("""\d+동\s?\d+호|(?<!\d)\d{2,4}호(?![가-힣])""")
// 「가상아파트상가점」처럼 뒤에 글자가 붙으면 가게 이름으로 본다. 「아파트」가 없는 단지 이름은 주소 칸([pickedPlace])에서만 가려진다.
// 「가상 별빛 아파트」처럼 띄어 쓴 이름은 어디까지가 이름인지 알 수 없어 같은 줄에서 이어진 앞 단어를 모두 가린다.
private val building = Regex(
    """(?<![가-힣A-Za-z0-9()-])(?:[가-힣A-Za-z0-9()-]+[ \t\u00A0]+)*[가-힣A-Za-z0-9()-]+[\s\u00A0]?(?:아파트|오피스텔|빌라|맨션)(?![가-힣])"""
)
// 주소 칸 밖에 별명만 따로 나온 경우다. 가게 이름의 일부일 수 있어 글자 전체가 같을 때만 가린다.
internal val placeNames = setOf("집", "우리집", "내집", "회사", "우리회사", "학교", "엄마네", "부모님댁", "부모님집", "할머니댁")
private val person = Regex("""[가-힣]{2,4}(?=\s?님)""")
// 배민 홈의 주소 칸은 「우리집, 현재 위치를 변경할 수 있습니다.」로 읽힌다(16.36.1 실측). 별명은 아무 말이나 될 수 있어 앞부분을 모두 가린다.
private val pickedPlace = Regex("""^[\s\S]*(?=,\s*현재\s*위치를\s*변경)""")
private val commonNames = setOf("고객", "회원", "사장", "손님", "기사", "라이더", "여러분", "점주")

/** 도로명, 지번, 동·호수, 건물 이름이 들어 있는지. */
internal fun hasBaeminAddress(raw: CharSequence): Boolean = listOf(road, lot, unit, building).any { it.containsMatchIn(raw) }

/** 동·호수나 건물 이름이 들어 있는지. 도로명보다 메뉴 글자와 헷갈릴 일이 적다. */
internal fun hasBaeminBuilding(raw: CharSequence): Boolean = listOf(unit, building).any { it.containsMatchIn(raw) }

/** 배달지를 고르는 칸인지. 그 안의 글자도 배달지이므로 함께 가린다. */
internal fun isBaeminPlace(raw: CharSequence?): Boolean = raw != null && pickedPlace.containsMatchIn(raw)

/**
 * 저장한 배달지, 상세 주소, 공동현관 비밀번호가 나오는 화면(「주소 설정」, 주문서)의 글자인지.
 * 별명과 요청사항은 글자만으로 가릴 수 없어 이 화면은 읽거나 보내지 않는다.
 */
internal fun isBaeminAddressScreen(raw: CharSequence?): Boolean {
    val label = raw?.filterNot(Char::isWhitespace)?.toString() ?: return false
    return label in setOf("주소설정", "배달주소", "라이더요청사항") ||
        listOf("현재설정된주소", "현재위치로찾기", "지번으로검색").any { it in label }
}

/**
 * 배민 화면 글자를 서버로 보내기 전에 가린다. 전화, 긴 번호, 잔액, 리뷰, 긴 글은 C4 `sensitive` 규칙이다.
 * 주소와 「○○님」은 배민에 배달지와 이름이 보여서 더했다. 메뉴 이름, 금액, 수량은 그대로 둔다.
 * [place]는 배달지를 고르는 칸 안의 글자다. 별명일 수 있어 내용과 상관없이 가린다.
 */
internal fun maskBaeminLabel(raw: CharSequence?, place: Boolean = false): String? {
    val label = raw?.filterNot { it.isISOControl() && it != '\n' && it != '\t' }?.toString()?.trim()
    if (label.isNullOrEmpty()) return null
    if (isBaeminPlace(label)) return pickedPlace.replaceFirst(label, HIDDEN)
    if (place || label.filterNot(Char::isWhitespace) in placeNames) return HIDDEN
    if (label.startsWith("별점 ")) return "[리뷰 ${label.length}자]"
    // 긴 번호를 먼저 가린다. 전화부터 찾으면 카드 번호의 앞부분만 가려진다.
    var masked = longNumber.replace(label) { if (date.matches(it.value)) it.value else HIDDEN }
    masked = phone.replace(masked, HIDDEN)
    masked = balance.replace(masked) { it.groupValues[1] + "[잔액]" }
    for (address in listOf(road, lot, unit, building)) masked = address.replace(masked, HIDDEN)
    masked = person.replace(masked) { if (it.value in commonNames) it.value else "[이름]" }
    return if (masked.length > LONG_TEXT) "${masked.take(KEPT_TEXT)}…(${masked.length}자)" else masked
}
