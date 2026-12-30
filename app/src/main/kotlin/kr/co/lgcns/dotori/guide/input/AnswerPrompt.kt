package kr.co.lgcns.dotori.guide.input

import kr.co.lgcns.dotori.guide.response.GuideAction

/**
 * 되묻기 화면을 어떻게 보일지(12/22 안건 2-01).
 * 되묻기 횟수는 서버가 센다. 앱은 한도에 닿았다는 표시만 받아 화면을 고른다(2회 같은 숫자를 앱에 두지 않는다).
 * 음성 인식 2회 실패 → 203 전환([InputFlow])은 이것과 별개다.
 */
enum class AnswerView {
    /** 일반 질문: 후보 버튼(있으면) + 「직접 말하기」, 후보가 없으면 「글자로 쓰기」도. */
    NORMAL,

    /** 한도 도달 · 후보 있음: 후보 버튼만 보인다. 더 말하거나 쓰게 하지 않는다. */
    PICK_ONLY,

    /** 한도 도달 · 후보 없음: 「잘 알아듣지 못했어요」를 알리고 안내를 끝낸다. */
    END,
}

/**
 * 서버가 되물은 질문 하나(07 앱 후보 · 08 할 일 후보 · 09 추가 답변).
 * [options]가 있으면 후보 버튼으로, 없으면 다시 말하기 · 글자로 답하게 한다.
 * 후보는 짐작해서 고르지 않는다. 사용자가 누른 것만 한 번 보낸다(화면 명세 204 「한 번만」).
 * [key]는 응답의 utteranceId · snapshotId다. 다음 질문으로 바뀌면 key가 바뀌어 다시 한 번 고를 수 있다.
 * [limitReached]는 서버가 되묻기 한도에 닿았다고 알린 질문이다([GuideAction.Ask.limitReached]).
 */
data class AnswerPrompt(
    val key: String,
    val question: String,
    val options: List<String>,
    val limitReached: Boolean = false,
) {
    val hasOptions: Boolean get() = options.isNotEmpty()

    /** 이 질문을 보일 화면. */
    val view: AnswerView
        get() = when {
            !limitReached -> AnswerView.NORMAL
            hasOptions -> AnswerView.PICK_ONLY
            else -> AnswerView.END
        }

    companion object {
        /** 화면에 둘 수 있는 후보 수. 넘으면 앞에서부터 이만큼만 버튼으로 보인다. */
        const val MAX_OPTIONS = 4

        /**
         * 되묻기 한도에 닿은 뒤 보일 후보 수(WBS 3.2.1.2, APP-03-06 버튼 선택 기준, 12/23 석주님 리뷰).
         * 빈 값 · 중복을 뺀 뒤 서버가 보낸 순서대로 앞에서 둘까지만 버튼으로 보인다.
         */
        const val MAX_LIMIT_OPTIONS = 2

        fun from(action: GuideAction.Ask, key: String?, limitReached: Boolean = action.limitReached): AnswerPrompt? {
            val question = GoalText.clean(action.ask.text) ?: return null
            val max = if (limitReached) MAX_LIMIT_OPTIONS else MAX_OPTIONS
            val options = usable(action.ask.options).take(max)
            return AnswerPrompt(key ?: question, question, options, limitReached)
        }

        /**
         * 되묻기 한도에 닿았는데 고를 후보가 없어 이번 요청을 끝내야 하는지.
         * 서버는 이때 STOP을 보낸다. 후보가 빈 한도 질문은 계약 위반이지만, 누를 버튼이 없으므로 같이 끝낸다.
         */
        fun endsRequest(action: GuideAction): Boolean = when (action) {
            is GuideAction.Stop -> action.limitReached
            is GuideAction.Ask -> action.limitReached && limitOptions(action.ask.options).isEmpty()
            else -> false
        }

        /** 한도에 닿은 질문에서 고를 수 있는 답. 화면에 보인 버튼과 같다. */
        fun limitOptions(options: List<String>): List<String> = usable(options).take(MAX_LIMIT_OPTIONS)

        private fun usable(options: List<String>) = options.mapNotNull { GoalText.clean(it) }.distinct()
    }
}

/**
 * 질문 하나에 답을 한 번만 보내는 문. 후보 버튼을 빠르게 두 번 눌러도, 후보를 누른 뒤 말로 답해도 첫 답만 보낸다.
 * 다른 [AnswerPrompt.key]가 오면 새 질문으로 보고 다시 받는다.
 */
class AnswerGate {
    private var answeredKey: String? = null

    /** 보낼 답이면 정리한 문장, 아니면 null. */
    fun answer(prompt: AnswerPrompt, raw: String?): String? {
        if (answeredKey == prompt.key) return null
        val text = GoalText.clean(raw) ?: return null
        answeredKey = prompt.key
        return text
    }
}
