package kr.co.lgcns.dotori.perception.privacy

/**
 * 「주문하기」가 있는 화면에서 글자를 가리기 전에 판정한 주문 상태. 원문은 담지 않는다.
 * [label]은 원문 대신 보내는 고정 문구다. [UNKNOWN]은 뜻을 알 수 없는 안내라 보내지 않고 주문 강조만 막는다.
 * 앞에 있는 것이 먼저다. 문구는 가상으로 정한 것이고 실제 장바구니의 문구는 확인하지 않았다.
 */
internal enum class BaeminOrderNotice(val label: String?) {
    SOLD_OUT("품절"), CLOSED("영업 종료"), SHORT_AMOUNT("최소 주문 금액 미달"), UNKNOWN(null);

    companion object {
        private const val END = """(?:났|되었|됐|했|하였)?(?:습니다|어요|입니다|이에요|음)?[.!~]*$"""
        private val CLOSED_TEXT = Regex(
            """(?:영업[이은을]?(?:끝|종료|마감)|문을?닫았|장사[가를]?(?:끝|종료|마감))$END|""" +
                """영업시간이?(?:아니에요|아닙니다|지났어요|지났습니다|끝났어요|끝났습니다)[.!~]*$|""" +
                """^(?:오늘은?|금일은?|지금은?)?(?:휴무일?|(?:영업)?준비중)(?:입니다|이에요|예요)?[.!~]*$"""
        )
        /** 앞으로의 일이나 시각이 들어 있으면 지금 끝났는지 알 수 없다. */
        private val NOT_NOW = Regex("""\d|곧|내일|매주|매월""")
        private val SHORT_TEXT = Regex("""더담(?:으면|아야)주문이?(?:가능|할수있|돼|됩)|최소주문금액[이을에]?(?:미달|부족|모자)(?!시)""")
        private val STATE = Regex(
            """종료|마감|끝나|끝났|휴무|휴업|휴일|영업(?!소)|준비중|소진|중단|중지|멈[췄추]|밀려|쉬어|쉽니다|쉬는|""" +
                """불가(?!리)|문을?닫|다시주문|수없|안돼|안됩|어려[워운]|접수|모자|부족|미달|더담(?:으면|아야)|품절(?!시)"""
        )
        /** 메뉴 이름은 문장으로 끝나지 않는다. 뜻을 모르는 문장은 상태 안내일 수 있다. 「참치마요」는 문장이 아니다. */
        private val SENTENCE = Regex(
            """(?:(?:[아어여해에예네세셔게까지죠와워려돼되봐나가데서고]|지마)요|니다|(?:았|었|했|됐|없|있|않|는|한|된)다|없음|있음|않음|안됨|못함)[.!?~]*$|""" +
                """받지않|안받(?:음|아)|오픈전|쉼$|지연(?:$|중|되|됩|될)|브레이크|휴점|휴게|폭주|(?:점검|정비|공사|휴식|외출)중"""
        )
        private val ORDINARY = Regex(
            """영업(?:종료|시간)[^가-힣]*\d{1,2}:\d{2}|품절시[가-힣]*|[\d,]+원만?더담으면(?:무료배달|배달비무료|할인|쿠폰)[가-힣]*|""" +
                """(?:최소주문금액|총?주문금액|총?결제(?:예정)?금액|배달[팁비]|할인금액|합계|총)(?:[\d,]+[원개])?"""
        )

        /** 글자만 보고 아는 상태. 상태와 관계없는 글자면 null이다. */
        fun of(text: String): BaeminOrderNotice? {
            val value = text.compact()
            return when {
                BaeminPlaces.isSoldOut(text) -> SOLD_OUT
                ORDINARY.matches(value) -> null
                CLOSED_TEXT.containsMatchIn(value) && !NOT_NOW.containsMatchIn(value) -> CLOSED
                SHORT_TEXT.containsMatchIn(value) -> SHORT_AMOUNT
                STATE.containsMatchIn(value) || SENTENCE.containsMatchIn(value) -> UNKNOWN
                else -> null
            }
        }

        /** 주문 상태와 관계없다고 아는 문구인지. */
        fun isOrdinary(text: String) = ORDINARY.matches(text.compact())

        private fun String.compact() = filterNot { it.isWhitespace() || it == '\u00A0' }
    }
}
