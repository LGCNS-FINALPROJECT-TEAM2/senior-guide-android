package kr.co.lgcns.dotori.guide.confirm

/**
 * 313에 보일 여정. 수경님 3.5.3.2가 세 줄로 준다(12/23 합의). 한 줄에 들어갈 값이 하나라도 없으면 그 줄은 null.
 */
data class ReserveJourney(
    /** 「서울 → 대전」 */
    val route: String? = null,
    /** 「12월 24일(목) 15:45」 */
    val date: String? = null,
    /** 「18호차 6C, 어른 1명」 */
    val seat: String? = null,
) {
    /** 카드 본문. 읽은 줄만 한 줄에 하나씩 둔다(값 중간에서 줄이 바뀌지 않게). */
    fun lines(): String = listOfNotNull(route, date, seat).filter { it.isNotBlank() }.joinToString("\n")
}

/** 313 카드 상태(화면 명세 313: 기본 · 내용을 확인하는 중 · 값을 읽지 못함). */
sealed interface ReserveCard {
    /** 여정을 읽는 중. 버튼 없이 「내용을 확인하고 있어요」. */
    data object Checking : ReserveCard

    /** 기본: 「이대로 예매할까요?」 + 여정, 「수정하기」 · 「네, 맞아요」. */
    data class Journey(val journey: ReserveJourney) : ReserveCard

    /**
     * 값을 읽지 못함(APP-06-13): 제목 「내용을 직접 봐 주세요」, 본문 「고른 자리가 맞는지 봐 주세요」와 읽은 줄,
     * 「수정하기」 · 「확인했어요」.
     */
    data class Unreadable(val journey: ReserveJourney) : ReserveCard
}

/** 313에서 사용자가 고른 것. 수경님 상태 처리기(3.5.3.2, PR #67 `onChoice(confirmId, choice)`)로 한 번씩 전달한다. */
enum class ReserveChoice {
    /** 기본 카드 「네, 맞아요」: 이때부터 예매 버튼을 강조해도 된다(서버가 허락하면). */
    APPROVE,

    /** 직접 확인 카드 「확인했어요」: 여정을 읽지 못해 사용자가 직접 본 뒤 승인했다. */
    CHECKED,

    /** 「수정하기」: 무엇을 바꿀지 다시 받는다. 예매 버튼은 강조하지 않는다. */
    EDIT,
}

/**
 * 313 되돌릴 수 없는 버튼 전 확인(3.5.3.3, APP-06-13, SFR-053).
 *
 * - 예매 버튼을 강조하기 바로 앞에 띄운다. 버튼을 대신 누르지 않는다.
 * - 예매 버튼 강조는 이 카드의 승인이 아니라 3.5.3.2가 Highlight를 낼 때만 한다(서버가 허락해야 함, 12/23 합의).
 *   [isApproved]는 기록 · 시험용이다. 3.5.3.2가 Clear를 내면(버튼을 누른 직후 포함) [close]를 부른다.
 * - 204의 승인과 따로 센다. 204에서 「네, 맞아요」를 눌렀어도 313은 새로 받는다.
 * - 여정을 다 읽으면 「네, 맞아요 / 수정하기」, 하나라도 못 읽으면 「내용을 직접 봐 주세요」와 「수정하기 / 확인했어요」.
 * - 한 카드에서 선택은 한 번만 전달한다(빠른 두 번 누름, 두 버튼 동시 누름은 첫 번째만). 새 여정으로 [show]하면 다시 받는다.
 *
 * Android에 기대지 않아 단위 시험으로 확인한다. 선택은 [deliver]로 카드를 띄울 때 받은 confirmId와 함께 넘긴다
 * (수경님 3.5.3.2 `ConfirmingGuide`의 `onChoice(confirmId, choice)`). 옛 카드의 버튼은 confirmId로 그쪽에서도 버린다.
 *
 * 음성(12/24 석주님 요청): 3.2.1.2에서 알아들은 문장은 [heard]로 받아 [deliverVoice]로 넘긴다
 * (수경님 #67 `ConfirmingGuide.onVoice(confirmId, text)`). 「네」 · 「아니요」 판정과 버튼과의 중복 처리는 그쪽이 한다.
 * - 듣기를 시작할 때 [listeningFor]로 지금 카드의 confirmId를 받아 두고, 결과와 함께 돌려준다.
 * - 카드가 닫히거나 다른 카드로 바뀐 뒤 도착한 이전 음성은 버린다. 버튼을 이미 누른 카드의 음성도 버린다.
 * - 음성으로 결정이 나면 #67이 Clear를 내고 부르는 쪽이 [close]를 부르므로, 그 뒤 버튼은 무시된다(선택은 한 번).
 * - 직접 확인 카드에서 「네」는 승인이 아니다(#67이 거름). 「확인했어요」 버튼으로만 승인한다.
 */
class ReserveConfirmFlow(
    private val deliverVoice: (confirmId: String, text: String) -> Unit = { _, _ -> },
    private val deliver: (confirmId: String?, choice: ReserveChoice) -> Unit,
) {
    var card: ReserveCard? = null
        private set
    /** 지금 카드를 띄울 때 받은 confirmId. */
    var confirmId: String? = null
        private set
    private var answered = false
    private var approved = false

    /** 예매 버튼을 강조해도 되는지. 313에서 승인을 받은 뒤에만 true. */
    val isApproved: Boolean get() = approved

    /** 여정을 읽는 중. */
    fun checking(): ReserveCard = open(ReserveCard.Checking)

    /**
     * 읽은 여정으로 313을 띄운다. 경로 · 날짜 · 자리 중 하나라도 없으면 「직접 봐 주세요」 카드가 된다.
     * [confirmId]는 서버 CONFIRM 응답의 번호(선택과 함께 그대로 돌려준다).
     */
    fun show(journey: ReserveJourney, confirmId: String? = null): ReserveCard {
        this.confirmId = confirmId
        val complete = listOf(journey.route, journey.date, journey.seat).none { it.isNullOrBlank() }
        val next = if (complete) ReserveCard.Journey(journey) else ReserveCard.Unreadable(journey)
        return open(next)
    }

    /** 「네, 맞아요」(기본 카드) · 「확인했어요」(직접 확인 카드). 카드가 떠 있고 아직 고르지 않았을 때만 전달한다. */
    fun approve(): Boolean =
        choose(if (card is ReserveCard.Unreadable) ReserveChoice.CHECKED else ReserveChoice.APPROVE)

    /** 「수정하기」. */
    fun edit(): Boolean = choose(ReserveChoice.EDIT)

    /** 듣기를 시작할 때 부른다. 음성을 받을 카드의 confirmId. 받을 카드가 없거나(확인 중 · 닫힘) 이미 골랐으면 null. */
    fun listeningFor(): String? {
        val current = card
        if (answered || current == null || current == ReserveCard.Checking) return null
        return confirmId
    }

    /**
     * 3.2.1.2에서 알아들은 문장 [text]. [forConfirmId]는 듣기를 시작할 때 [listeningFor]로 받은 값이다.
     * 지금 카드와 같고 아직 고르지 않았을 때만 [deliverVoice]로 넘긴다. 넘겼으면 true.
     */
    fun heard(forConfirmId: String?, text: String): Boolean {
        val id = listeningFor() ?: return false
        if (forConfirmId != id) return false
        val sentence = text.trim()
        if (sentence.isEmpty()) return false
        deliverVoice(id, sentence)
        return true
    }

    /** 화면이 바뀌거나 안내가 끝났다. 카드를 지우고 승인도 거둔다. */
    fun close() {
        card = null
        confirmId = null
        answered = false
        approved = false
    }

    private fun open(next: ReserveCard): ReserveCard {
        if (next == ReserveCard.Checking) confirmId = null
        card = next
        answered = false
        approved = false
        return next
    }

    private fun choose(choice: ReserveChoice): Boolean {
        val current = card
        if (answered || current == null || current == ReserveCard.Checking) return false
        answered = true
        approved = choice != ReserveChoice.EDIT
        deliver(confirmId, choice)
        return true
    }
}
