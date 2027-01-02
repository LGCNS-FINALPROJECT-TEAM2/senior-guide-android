package kr.co.lgcns.dotori.guide.wait

/** 연결이 끊긴 때. 406 버튼이 이 시점에 따라 달라진다. */
enum class ConnectionPhase {
    /** 요청을 말하거나 보내는 중(안내 시작 전). 「그만하기 / 다시 말하기」. */
    REQUESTING,

    /** 안내 중. 「끝내기 / 다시 해 보기」. */
    GUIDING,
}

/** 406에서 누른 버튼. */
enum class ConnectionChoice { STOP_REQUEST, SPEAK_AGAIN, END_GUIDE, TRY_AGAIN }

/** 연결 끊김 때 화면에 보일 것 · 할 일 하나. 그리는 일과 다시 묻는 일은 부르는 쪽이 한다. */
sealed interface ConnectionEffect {
    /** 이전 대상의 테두리 · 말풍선을 지우고, 그 좌표를 버린다. 복구 뒤에 다시 쓰지 않는다. */
    data object ForgetHighlight : ConnectionEffect

    /** 406 카드. [key]가 맞는 누름만 받는다. [body]가 없으면 제목 한 줄이다. 버튼은 [secondary] · [primary] 순서로 놓는다. */
    data class Card(
        val key: Int, val phase: ConnectionPhase, val title: String, val body: String?,
        val secondary: ConnectionChoice, val primary: ConnectionChoice,
    ) : ConnectionEffect

    /** 계속할 수 있는 끊김. 카드 대신 진척도 아래 배너 한 줄만 보인다. */
    data class Banner(val line: String) : ConnectionEffect

    /** 배너 · 카드를 지운다. */
    data object Hide : ConnectionEffect

    /** [line]을 읽는다. 소리 안내가 켜져 있을 때 끊김마다 한 번만 나온다. */
    data class Speak(val line: String) : ConnectionEffect

    /** 요청을 그만둔다(대기 화면으로). */
    data object StopRequest : ConnectionEffect

    /** 요청을 다시 말하게 한다(202 말하기). */
    data object SpeakAgain : ConnectionEffect

    /** 안내를 끝낸다. */
    data object EndGuide : ConnectionEffect

    /** 지금 화면을 새로 읽고 새 요청으로 다시 묻는다. 이전 좌표 · 화면 번호는 쓰지 않는다. */
    data object RereadAndAsk : ConnectionEffect
}

/**
 * 406 연결 끊김 화면(3.4.2.3, SFR-036 · APP-03-04 · APP-06-06 · APP-06-17 · APP-08-07).
 *
 * - 끊기면 먼저 이전 강조를 지우고 그 좌표를 버린다([ConnectionEffect.ForgetHighlight]). 복구 뒤에도 다시 쓰지 않는다.
 * - 요청 중이면 「그만하기 / 다시 말하기」, 안내 중이면 「끝내기 / 다시 해 보기」를 보인다.
 * - 계속할 수 있는 끊김([canContinue])이면 카드 없이 진척도 아래 배너 한 줄만 보인다. 연결이 돌아오면([restored]) 배너를 지우고 화면을 새로 읽는다.
 * - 「다시 해 보기」는 지금 화면을 새로 읽고 새 요청으로 묻는다(화면 설계 확정판 v1.2 S21).
 * - 카드마다 [ConnectionEffect.Card.key]를 붙여 지난 카드의 늦은 누름, 두 번째 누름은 무시한다.
 * - 같은 끊김이 이어져 다시 알려도 카드 · 소리를 되풀이하지 않는다. 무음이면 읽지 않는다.
 */
class ConnectionLossFlow(private val soundOn: () -> Boolean) {
    private var key = 0
    private var open: ConnectionEffect.Card? = null
    private var banner = false
    private var highlightShown = false

    /** 강조를 그렸다. 끊기면 이것을 지운다. */
    fun highlightShown() {
        highlightShown = true
    }

    /**
     * 연결이 끊겼다.
     * - 같은 끊김(같은 카드, 이미 배너)이면 아무것도 바꾸지 않는다(카드 · 소리를 되풀이하지 않음).
     * - 안내를 계속할 수 있게 되면 떠 있던 카드를 닫고 배너 한 줄만 보인다. 닫힌 카드의 버튼은 이후 받지 않는다.
     * - 배너 중에 계속할 수 없는 끊김이 오면 배너를 지우고 카드를 보인다.
     */
    fun lost(phase: ConnectionPhase, canContinue: Boolean): List<ConnectionEffect> {
        val bannerCase = canContinue && phase == ConnectionPhase.GUIDING
        if (bannerCase && banner || !bannerCase && open?.phase == phase) return emptyList()
        val effects = mutableListOf<ConnectionEffect>()
        if (highlightShown) {
            highlightShown = false
            effects += ConnectionEffect.ForgetHighlight
        }
        if (bannerCase) {
            if (open != null) {
                open = null
                effects += ConnectionEffect.Hide
            }
            banner = true
            effects += ConnectionEffect.Banner(BANNER)
            if (soundOn()) effects += ConnectionEffect.Speak(BANNER)
            return effects
        }
        if (banner) {
            banner = false
            effects += ConnectionEffect.Hide
        }
        val card = when (phase) {
            ConnectionPhase.REQUESTING -> ConnectionEffect.Card(
                ++key, phase, REQUEST_LOST, null, ConnectionChoice.STOP_REQUEST, ConnectionChoice.SPEAK_AGAIN,
            )
            ConnectionPhase.GUIDING -> ConnectionEffect.Card(
                ++key, phase, GUIDE_LOST, GUIDE_LOST_BODY, ConnectionChoice.END_GUIDE, ConnectionChoice.TRY_AGAIN,
            )
        }
        open = card
        effects += card
        if (soundOn()) effects += ConnectionEffect.Speak(listOfNotNull(card.title, card.body).joinToString(". "))
        return effects
    }

    /** 406 버튼. 지금 카드의 [cardKey]와 그 카드에 있는 버튼만 받는다. */
    fun choose(cardKey: Int, choice: ConnectionChoice): List<ConnectionEffect> {
        val card = open ?: return emptyList()
        if (card.key != cardKey || choice != card.primary && choice != card.secondary) return emptyList()
        open = null
        val action = when (choice) {
            ConnectionChoice.STOP_REQUEST -> ConnectionEffect.StopRequest
            ConnectionChoice.SPEAK_AGAIN -> ConnectionEffect.SpeakAgain
            ConnectionChoice.END_GUIDE -> ConnectionEffect.EndGuide
            ConnectionChoice.TRY_AGAIN -> ConnectionEffect.RereadAndAsk
        }
        return listOf(ConnectionEffect.Hide, action)
    }

    /** 계속할 수 있는 끊김에서 연결이 돌아왔다. 배너를 지우고 화면을 새로 읽는다. 카드가 떠 있으면 사용자의 선택을 기다린다. */
    fun restored(): List<ConnectionEffect> {
        if (!banner) return emptyList()
        banner = false
        return listOf(ConnectionEffect.Hide, ConnectionEffect.RereadAndAsk)
    }

    /** 안내가 끝났다. 남은 카드 · 배너의 늦은 누름은 받지 않는다. */
    fun close() {
        open = null
        banner = false
        highlightShown = false
    }

    /** PACE 화면 명세 406 문구(12/29 신해원님). */
    companion object {
        /** 요청 중 카드 제목(본문 없음). */
        const val REQUEST_LOST = "인터넷이 끊겨서 알아듣지 못했어요"

        /** 안내 중 카드 제목 · 본문. */
        const val GUIDE_LOST = "지금 연결이 안 돼요"
        const val GUIDE_LOST_BODY = "인터넷이 연결되면 이어서 도와드릴게요"

        /** 계속할 수 있는 끊김의 배너 한 줄. */
        const val BANNER = "인터넷이 끊겼어요. 안내는 계속돼요"
    }
}
