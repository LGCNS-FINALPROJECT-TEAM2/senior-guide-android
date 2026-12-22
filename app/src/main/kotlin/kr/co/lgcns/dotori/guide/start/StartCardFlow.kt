package kr.co.lgcns.dotori.guide.start

/** 목표를 알아들은 뒤 첫 안내 전까지 보일 시작 카드(화면 명세 204 · 206, 12/22 확정 순서). */
enum class StartCard {
    /** 204 알아들은 내용 확인: 대상 앱을 보고 있을 때. 「수정하기」 · 「네, 맞아요」. */
    CONFIRM,

    /** 204 「무엇을 바꿀까요?」: 수정하기를 눌렀을 때. 말한 값만 바뀐다. */
    EDIT,

    /** 206 대상 앱 열기: 홈이나 다른 앱을 보고 있을 때. 「수정하기」 · 「코레일+ 열기」. */
    OPEN_APP,
}

/** 시작 카드 단계에서 화면에 보일 것 하나. */
sealed interface StartStep {
    /** 카드를 띄운다. [learningNotice]면 확인받기 전에 「이건 아직 익히는 중이에요. 같이 찾아볼게요」를 한 번 알린다. */
    data class Card(val card: StartCard, val learningNotice: Boolean) : StartStep

    /** 「코레일+를 열고 있어요」 한 줄(TalkBack도 같은 문장). 대상 앱 첫 화면이 뜨면 지운다. */
    data object Opening : StartStep

    /** 사용자가 확인했다. 302 첫 안내로 간다. 이 뒤로 204를 다시 묻지 않는다. */
    data object FirstGuide : StartStep

    /** 아무것도 바꾸지 않는다(이미 확인한 뒤의 중복 누름 등). */
    data object Ignored : StartStep
}

/**
 * 204 · 206 확인 카드 흐름(3.4.1.2). 사용자의 목표 확인은 **한 번만** 받는다.
 *
 * - 대상 앱을 보고 있음: 204 → 「네, 맞아요」 → 첫 안내.
 * - 홈이나 다른 앱: 206 → 「코레일+ 열기」 → 대상 앱 실행(Opening) → 첫 화면이 뜨면 첫 안내. 204를 다시 띄우지 않는다.
 * - 학습 중인 앱: 처음 띄우는 카드에서 확인받기 전에 한 번만 알린다. 수정하기로 카드가 바뀌어도 다시 알리지 않는다.
 * - 확인 전 · 앱을 여는 중에는 강조하지 않는다([FirstHighlight]가 [isConfirmed]를 본다).
 *
 * 앱을 여는 일은 사용자가 「열기」를 눌렀을 때만 한다(핵심 원칙). 이 클래스는 무엇을 보일지만 정하고 앱을 열지 않는다.
 *
 * 순서를 벗어난 누름은 무시한다(12/22 석주님 리뷰): 「네, 맞아요」는 204에서만, 「수정하기」는 204 · 206에서만,
 * 수정 완료는 「무엇을 바꿀까요?」에서만 받는다. 수정이 끝나면 204나 206으로 돌아가 다시 확인받는다.
 */
class StartCardFlow {
    private var confirmed = false
    private var noticeShown = false
    private var opening = false
    private var current: StartCard? = null

    /** 지금 첫 강조를 해도 되는지. 확인을 받았고 앱을 여는 중이 아닐 때만 true. */
    val isConfirmed: Boolean get() = confirmed && !opening

    /** 목표를 알아들었다. [inTargetApp]은 대상 앱 화면을 보고 있는지, [learning]은 학습 중인(커넥톰을 익히는 중인) 앱인지. */
    fun begin(inTargetApp: Boolean, learning: Boolean): StartStep {
        confirmed = false
        opening = false
        noticeShown = false
        return show(if (inTargetApp) StartCard.CONFIRM else StartCard.OPEN_APP, learning)
    }

    /** 204 「네, 맞아요」. 204가 떠 있을 때만 받는다(수정 중이거나 206이면 무시). */
    fun confirm(): StartStep {
        if (confirmed || current != StartCard.CONFIRM) return StartStep.Ignored
        confirmed = true
        return StartStep.FirstGuide
    }

    /** 206 「코레일+ 열기」. 이 누름이 목표 확인이다. */
    fun openApp(): StartStep {
        if (confirmed || current != StartCard.OPEN_APP) return StartStep.Ignored
        confirmed = true
        opening = true
        return StartStep.Opening
    }

    /** 대상 앱 첫 화면이 떴다. 앱을 여는 중이었으면 첫 안내로 간다. */
    fun targetAppShown(): StartStep {
        if (!opening) return StartStep.Ignored
        opening = false
        return StartStep.FirstGuide
    }

    /** 「수정하기」. 204 · 206에서만 받는다. 확인한 뒤에는 306 메뉴의 수정하기로만 바꾼다(3.2.1.3). */
    fun edit(): StartStep {
        if (confirmed || current != StartCard.CONFIRM && current != StartCard.OPEN_APP) return StartStep.Ignored
        return show(StartCard.EDIT, learning = false)
    }

    /** 수정이 끝났다. 대상 앱을 보고 있으면 204로, 아니면 206으로 돌아가 다시 한 번 확인받는다. */
    fun edited(inTargetApp: Boolean): StartStep {
        if (confirmed || current != StartCard.EDIT) return StartStep.Ignored
        return show(if (inTargetApp) StartCard.CONFIRM else StartCard.OPEN_APP, learning = false)
    }

    private fun show(card: StartCard, learning: Boolean): StartStep {
        current = card
        val notice = learning && !noticeShown
        if (notice) noticeShown = true
        return StartStep.Card(card, notice)
    }
}
