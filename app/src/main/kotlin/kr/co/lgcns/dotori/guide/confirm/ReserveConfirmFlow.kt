package kr.co.lgcns.dotori.guide.confirm

/** 313에 보일 여정. 화면에서 읽은 값만 담는다. 읽지 못한 값은 null. */
data class ReserveJourney(
    /** 「서울 → 대전」 */
    val route: String? = null,
    /** 「12월 24일(목) 09:00」 */
    val date: String? = null,
    /** 「5호차 12A」 */
    val seat: String? = null,
) {
    /** 카드 본문 한 줄. 읽은 값만 「 · 」로 잇는다. */
    fun line(): String = listOfNotNull(route, date, seat).joinToString(" · ")
}

/** 313 카드 상태(화면 명세 313: 기본 · 내용을 확인하는 중 · 값을 읽지 못함). */
sealed interface ReserveCard {
    /** 여정을 읽는 중. 버튼 없이 「내용을 확인하고 있어요」. */
    data object Checking : ReserveCard

    /** 기본: 「이대로 예매할까요?」 + 여정, 「수정하기」 · 「네, 맞아요」. */
    data class Journey(val journey: ReserveJourney) : ReserveCard

    /**
     * 값을 읽지 못함: 「내용을 직접 봐 주세요」(자리만 못 읽었으면 「고른 자리가 맞는지 봐 주세요」),
     * 「수정하기」 · 「확인했어요」. [journey]는 읽은 값(본문에 함께 보인다).
     */
    data class Unreadable(val journey: ReserveJourney, val seatOnly: Boolean) : ReserveCard
}

/** 313에서 사용자가 고른 것. 수경님 상태 처리기(3.5.3.2)로 한 번씩 전달한다. */
enum class ReserveChoice {
    /** 「네, 맞아요」 또는 「확인했어요」: 이때부터 예매 버튼을 강조해도 된다. */
    APPROVE,

    /** 「수정하기」: 무엇을 바꿀지 다시 받는다. 예매 버튼은 강조하지 않는다. */
    EDIT,
}

/**
 * 313 되돌릴 수 없는 버튼 전 확인(3.5.3.3, APP-06-13, SFR-053).
 *
 * - 예매 버튼을 강조하기 바로 앞에 띄운다. 맞다고 한 뒤에만 예매 버튼을 강조한다([isApproved]). 버튼을 대신 누르지 않는다.
 * - 204의 승인과 따로 센다. 204에서 「네, 맞아요」를 눌렀어도 313은 새로 받는다.
 * - 여정을 다 읽으면 「네, 맞아요 / 수정하기」, 하나라도 못 읽으면 「내용을 직접 봐 주세요」와 「수정하기 / 확인했어요」.
 * - 한 카드에서 선택은 한 번만 전달한다(빠른 두 번 누름, 두 버튼 동시 누름은 첫 번째만). 새 여정으로 [show]하면 다시 받는다.
 *
 * Android에 기대지 않아 단위 시험으로 확인한다. 선택은 [deliver]로 넘긴다(수경님 3.5.3.2 상태 처리기).
 */
class ReserveConfirmFlow(private val deliver: (ReserveChoice) -> Unit) {
    var card: ReserveCard? = null
        private set
    private var answered = false
    private var approved = false

    /** 예매 버튼을 강조해도 되는지. 313에서 승인을 받은 뒤에만 true. */
    val isApproved: Boolean get() = approved

    /** 여정을 읽는 중. */
    fun checking(): ReserveCard = open(ReserveCard.Checking)

    /** 읽은 여정으로 313을 띄운다. 경로 · 날짜 · 자리 중 하나라도 없으면 「직접 봐 주세요」 카드가 된다. */
    fun show(journey: ReserveJourney): ReserveCard {
        val missing = listOf(journey.route, journey.date, journey.seat).count { it.isNullOrBlank() }
        val next = when {
            missing == 0 -> ReserveCard.Journey(journey)
            missing == 1 && journey.seat.isNullOrBlank() -> ReserveCard.Unreadable(journey, seatOnly = true)
            else -> ReserveCard.Unreadable(journey, seatOnly = false)
        }
        return open(next)
    }

    /** 「네, 맞아요」 · 「확인했어요」. 카드가 떠 있고 아직 고르지 않았을 때만 전달한다. */
    fun approve(): Boolean = choose(ReserveChoice.APPROVE)

    /** 「수정하기」. */
    fun edit(): Boolean = choose(ReserveChoice.EDIT)

    /** 화면이 바뀌거나 안내가 끝났다. 카드를 지우고 승인도 거둔다. */
    fun close() {
        card = null
        answered = false
        approved = false
    }

    private fun open(next: ReserveCard): ReserveCard {
        card = next
        answered = false
        approved = false
        return next
    }

    private fun choose(choice: ReserveChoice): Boolean {
        val current = card
        if (answered || current == null || current == ReserveCard.Checking) return false
        answered = true
        approved = choice == ReserveChoice.APPROVE
        deliver(choice)
        return true
    }
}
