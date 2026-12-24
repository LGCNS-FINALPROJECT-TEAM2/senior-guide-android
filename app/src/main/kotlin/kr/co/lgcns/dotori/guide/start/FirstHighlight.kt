package kr.co.lgcns.dotori.guide.start

import kr.co.lgcns.dotori.interaction.overlay.Box

/** 첫 강조를 하지 않은 이유. 화면에는 강조 없이 말풍선 · 소리만 남는다. */
enum class HoldReason {
    /** 204 · 206에서 아직 확인받지 않았거나 대상 앱을 여는 중이다. */
    NOT_CONFIRMED,

    /** 누를 곳의 위치를 모른다. */
    NO_POSITION,

    /** AI가 고른 버튼인데 신뢰도가 기준(0.9) 미만이거나 점수가 없다. 강조 대신 사용자가 직접 고른다(PICK_BY_USER · AI_UNSURE). */
    LOW_CONFIDENCE,

    /** 누를 곳이 화면 밖이거나, 화면 안에 보이는 부분이 너무 작아 강조해도 누르기 어렵다. */
    OFF_SCREEN,
}

/** 누를 곳을 누가 정했는지. 신뢰도 기준은 AI가 고른 버튼에만 쓴다(12/22 안건 2-02 · Q7). */
enum class TargetSource {
    /** AI가 화면을 보고 고른 버튼. 신뢰도 [FirstHighlight.MIN_CONFIDENCE] 이상에서만 강조한다. */
    AI,

    /** 커넥톰(미리 익힌 경로)에서 정한 버튼. 신뢰도 검사를 하지 않는다. */
    CONNECTOME,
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
 * - AI가 고른 버튼은 신뢰도 [MIN_CONFIDENCE] 이상일 때만 강조한다. 미만이거나 점수가 없으면 보류하고 직접 고르게 한다.
 *   커넥톰에서 정한 버튼은 신뢰도를 보지 않는다. 두 후보를 같이 강조하지 않는다.
 * - 화면 경계에 걸린 대상은 화면 안에 보이는 부분이 가로 · 세로 모두 [minVisiblePx] 이상일 때만 강조한다.
 *   이 값은 고정하지 않고 부르는 쪽이 넘긴다(12/23 석주님 좌표 판정 작업과 함께 정함).
 * - 첫 단계는 important=false여도 말풍선을 보인다. 말풍선 표시는 이 판단과 따로 한다.
 * - 말풍선 · 토리 버튼과 겹칠 때의 재배치와 가림 해소는 3.4.1.3에서 한다.
 */
object FirstHighlight {
    const val MIN_CONFIDENCE = 0.9

    fun decide(
        confirmed: Boolean,
        target: Box?,
        source: TargetSource,
        confidence: Double?,
        screenWidth: Float,
        screenHeight: Float,
        minVisiblePx: Float,
    ): HighlightDecision {
        if (!confirmed) return HighlightDecision.Hold(HoldReason.NOT_CONFIRMED)
        if (target == null) return HighlightDecision.Hold(HoldReason.NO_POSITION)
        if (source == TargetSource.AI && (confidence == null || confidence < MIN_CONFIDENCE)) {
            return HighlightDecision.Hold(HoldReason.LOW_CONFIDENCE)
        }
        if (target.width <= 0f || target.height <= 0f) return HighlightDecision.Hold(HoldReason.OFF_SCREEN)
        // 화면 안에 실제로 보이는 부분(대상을 화면 크기로 잘라 낸 것).
        val shownWidth = minOf(target.right, screenWidth) - maxOf(target.left, 0f)
        val shownHeight = minOf(target.bottom, screenHeight) - maxOf(target.top, 0f)
        val need = minVisiblePx.coerceAtLeast(1f)
        if (shownWidth < need || shownHeight < need) return HighlightDecision.Hold(HoldReason.OFF_SCREEN)
        return HighlightDecision.Show(target)
    }
}

/**
 * 카드 높이 상한(화면 명세 공통 규칙 14). 기본 글자 크기에서 화면 높이의 1/3, 폰 글자 200%에서 1/2.
 * 넘으면 제목과 버튼은 두고 본문만 카드 안에서 스크롤한다.
 * 100%와 200% 사이는 명세에 정한 값이 없어 글자 배율에 맞춰 1/3에서 1/2까지 비례로 늘린다(12/22 해원님: 그대로 두어도 됨).
 */
object CardHeightCap {
    fun ratio(fontScale: Float): Float {
        val t = ((fontScale - 1f) / 1f).coerceIn(0f, 1f)
        return 1f / 3f + (1f / 2f - 1f / 3f) * t
    }

    fun maxHeight(screenHeight: Float, fontScale: Float): Float = screenHeight * ratio(fontScale)
}
