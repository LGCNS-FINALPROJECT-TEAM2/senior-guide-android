package kr.co.lgcns.dotori.guide.start

/** 목표를 알아들은 뒤 첫 안내 전까지 보일 시작 카드(화면 명세 204 · 206 · 404, 12/22 확정 순서). */
enum class StartCard {
    /** 204 알아들은 내용 확인: 대상 앱을 보고 있을 때. 「수정하기」 · 「네, 맞아요」. */
    CONFIRM,

    /** 204 「무엇을 바꿀까요?」: 수정하기를 눌렀을 때. 말한 값만 바뀐다. */
    EDIT,

    /** 206 대상 앱 열기: 홈이나 다른 앱을 보고 있을 때. 「수정하기」 · 「코레일+ 열기」. */
    OPEN_APP,

    /** 404 미설치 안내(APP-07-10): 「코레일+가 폰에 없어요」 · 「설치하고 다시 불러 주세요」, 「닫기」 하나. */
    NOT_INSTALLED,
}

/** 대상 앱이 폰에 있는지. 기기 조회는 후속 통합 작업이라 지금은 부르는 쪽(모의 상태)이 넘긴다. */
enum class AppInstall {
    INSTALLED,

    /** 없다고 확정됐다. 이때만 404를 띄운다. */
    NOT_INSTALLED,

    /** 확인하지 못했다(권한 · 조회 실패 등). 없다고 단정하지 않고 204 · 206을 그대로 띄운다. */
    UNKNOWN,
}

/** 시작 카드 단계에서 화면에 보일 것 하나. */
sealed interface StartStep {
    /** 카드를 띄운다. [learningNotice]면 확인받기 전에 「이건 아직 익히는 중이에요. 같이 찾아볼게요」를 한 번 알린다. */
    data class Card(val card: StartCard, val learningNotice: Boolean) : StartStep

    /** 「코레일+를 열고 있어요」 한 줄(TalkBack도 같은 문장). 대상 앱 첫 화면이 뜨면 지운다. */
    data object Opening : StartStep

    /** 사용자가 확인했다. 302 첫 안내로 간다. 이 뒤로 204를 다시 묻지 않는다. */
    data object FirstGuide : StartStep

    /** 404를 닫았다. 카드를 지우고 토리 버튼만 남긴다. 앱 · 스토어 열기, 첫 안내, 강조는 하지 않는다. */
    data object Closed : StartStep

    /** 아무것도 바꾸지 않는다(이미 확인한 뒤의 중복 누름 등). */
    data object Ignored : StartStep
}

/**
 * 204 · 206 · 404 시작 카드 흐름(3.4.1.2). 사용자의 목표 확인은 **한 번만** 받는다.
 *
 * - 대상 앱을 보고 있음: 204 → 「네, 맞아요」 → 첫 안내.
 * - 홈이나 다른 앱: 206 → 「코레일+ 열기」 → 대상 앱 실행(Opening) → 첫 화면이 뜨면 첫 안내. 204를 다시 띄우지 않는다.
 * - 대상 앱이 없다고 확정됨: 404 → 「닫기」 → 카드만 지운다(Closed). 확인할 수 없으면 404가 아니라 204 · 206이다.
 * - 학습 중인 앱: 처음 띄우는 카드에서 확인받기 전에 한 번만 알린다. 수정하기로 카드가 바뀌어도 다시 알리지 않는다.
 * - 확인 전 · 앱을 여는 중에는 강조하지 않는다([FirstHighlight]가 [isConfirmed]를 본다).
 * - 206 열기를 쓸 수 없으면([blockOpen]) 이유를 버튼 위에 보이고, 눌러도 열지 않는다. 풀리면([unblockOpen]) 한 번 누르면 한 번 연다.
 *
 * 앱을 여는 일은 사용자가 「열기」를 눌렀을 때만 한다(핵심 원칙). 이 클래스는 무엇을 보일지만 정하고 앱을 열지 않는다.
 *
 * 순서를 벗어난 누름은 무시한다(12/22 석주님 리뷰): 「네, 맞아요」는 204에서만, 「수정하기」는 204 · 206에서만,
 * 수정 완료는 「무엇을 바꿀까요?」에서만, 「닫기」는 404에서만 받는다. 수정이 끝나면 204나 206으로 돌아가 다시 확인받는다.
 */
class StartCardFlow {
    private var confirmed = false
    private var noticeShown = false
    private var opening = false
    private var current: StartCard? = null

    /** 206 열기를 쓸 수 없는 이유. null이면 쓸 수 있다. 화면은 이 글을 열기 버튼 바로 위에 보인다. */
    var openBlockedReason: String? = null
        private set

    /** 지금 첫 강조를 해도 되는지. 확인을 받았고 앱을 여는 중이 아닐 때만 true. */
    val isConfirmed: Boolean get() = confirmed && !opening

    /** 지금 띄운 카드. 지웠으면 null. */
    val card: StartCard? get() = current

    /**
     * 목표를 알아들었다. [inTargetApp]은 대상 앱 화면을 보고 있는지, [learning]은 학습 중인(커넥톰을 익히는 중인) 앱인지,
     * [install]은 대상 앱이 폰에 있는지다.
     */
    fun begin(inTargetApp: Boolean, learning: Boolean, install: AppInstall = AppInstall.INSTALLED): StartStep {
        confirmed = false
        opening = false
        noticeShown = false
        openBlockedReason = null
        if (install == AppInstall.NOT_INSTALLED) return show(StartCard.NOT_INSTALLED, learning = false)
        return show(if (inTargetApp) StartCard.CONFIRM else StartCard.OPEN_APP, learning)
    }

    /** 204 「네, 맞아요」. 204가 떠 있을 때만 받는다(수정 중이거나 206 · 404면 무시). */
    fun confirm(): StartStep {
        if (confirmed || current != StartCard.CONFIRM) return StartStep.Ignored
        confirmed = true
        return StartStep.FirstGuide
    }

    /** 206 「코레일+ 열기」. 이 누름이 목표 확인이다. 열기를 쓸 수 없는 동안에는 받지 않는다. */
    fun openApp(): StartStep {
        if (confirmed || current != StartCard.OPEN_APP || openBlockedReason != null) return StartStep.Ignored
        confirmed = true
        opening = true
        return StartStep.Opening
    }

    /** 206 열기를 쓸 수 없게 됐다. [reason]은 버튼 위에 보일 문장. */
    fun blockOpen(reason: String) {
        openBlockedReason = reason
    }

    /** 206 열기를 다시 쓸 수 있다. 보이던 이유는 지운다. */
    fun unblockOpen() {
        openBlockedReason = null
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

    /** 404 「닫기」. 카드만 지운다. 이 뒤의 누름 · 첫 화면 알림은 모두 무시한다. */
    fun close(): StartStep {
        if (current != StartCard.NOT_INSTALLED) return StartStep.Ignored
        current = null
        return StartStep.Closed
    }

    private fun show(card: StartCard, learning: Boolean): StartStep {
        current = card
        val notice = learning && !noticeShown
        if (notice) noticeShown = true
        return StartStep.Card(card, notice)
    }
}
