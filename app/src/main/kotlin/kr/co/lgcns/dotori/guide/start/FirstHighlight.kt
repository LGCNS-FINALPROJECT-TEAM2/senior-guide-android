package kr.co.lgcns.dotori.guide.start

import kr.co.lgcns.dotori.interaction.overlay.Box

/** 첫 강조를 하지 않은 이유. 화면에는 강조 없이 말풍선 · 소리만 남는다. */
enum class HoldReason {
    /** 204 · 206에서 아직 확인받지 않았거나 대상 앱을 여는 중이다. */
    NOT_CONFIRMED,

    /** 누를 곳의 위치를 모른다. */
    NO_POSITION,

    /** AI가 고른 버튼인데 신뢰도가 기준(0.9) 미만이다. */
    LOW_CONFIDENCE,

    /** 누를 곳이 화면 밖이거나 크기가 없다. */
    OFF_SCREEN,
}

/** 첫 강조 판단 결과. */
sealed interface HighlightDecision {
    data class Show(val target: Box) : HighlightDecision
    data class Hold(val reason: HoldReason) : HighlightDecision
}

/**
 * 302 첫 강조를 할지 정한다(3.4.1.2, 12/22 확정).
 *
 * - 확인 전 · 로딩 중 · 위치 불명이면 보류한다.
 * - AI가 고른 버튼은 신뢰도 [MIN_CONFIDENCE] 이상에서만 강조한다. 두 후보를 같이 강조하지 않는다.
 *   신뢰도가 없는 응답(커넥톰에서 정한 버튼 등)은 이 기준을 적용하지 않는다. 적용 범위는 12/22 회의에서 확정한다.
 * - 첫 단계는 important=false여도 말풍선을 보인다. 말풍선 표시는 이 판단과 따로 한다.
 * - 말풍선 · 토리 버튼과 겹칠 때의 재배치와 가림 해소는 3.4.1.3에서 한다.
 */
object FirstHighlight {
    const val MIN_CONFIDENCE = 0.9

    fun decide(
        confirmed: Boolean,
        target: Box?,
        confidence: Double?,
        screenWidth: Float,
        screenHeight: Float,
    ): HighlightDecision {
        if (!confirmed) return HighlightDecision.Hold(HoldReason.NOT_CONFIRMED)
        if (target == null) return HighlightDecision.Hold(HoldReason.NO_POSITION)
        if (confidence != null && confidence < MIN_CONFIDENCE) return HighlightDecision.Hold(HoldReason.LOW_CONFIDENCE)
        val visible = target.width > 0f && target.height > 0f &&
            target.right > 0f && target.bottom > 0f && target.left < screenWidth && target.top < screenHeight
        if (!visible) return HighlightDecision.Hold(HoldReason.OFF_SCREEN)
        return HighlightDecision.Show(target)
    }
}

/**
 * 카드 높이 상한(화면 명세 공통 규칙 14). 기본 글자 크기에서 화면 높이의 1/3, 폰 글자 200%에서 1/2.
 * 넘으면 제목과 버튼은 두고 본문만 카드 안에서 스크롤한다.
 * 100%와 200% 사이는 명세에 없어 글자 배율에 맞춰 1/3에서 1/2까지 비례로 늘린다(임시, 디자인 확인 필요).
 */
object CardHeightCap {
    fun ratio(fontScale: Float): Float {
        val t = ((fontScale - 1f) / 1f).coerceIn(0f, 1f)
        return 1f / 3f + (1f / 2f - 1f / 3f) * t
    }

    fun maxHeight(screenHeight: Float, fontScale: Float): Float = screenHeight * ratio(fontScale)
}
