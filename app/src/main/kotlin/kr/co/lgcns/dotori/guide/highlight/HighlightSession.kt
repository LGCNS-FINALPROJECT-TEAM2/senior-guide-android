package kr.co.lgcns.dotori.guide.highlight

import kr.co.lgcns.dotori.guide.menu.ScrollDirection
import kr.co.lgcns.dotori.interaction.overlay.Box

/** 강조를 지운 이유. 기록과 시험에 쓴다. */
enum class HideReason {
    /** 사용자가 목록을 움직이기 시작했다. 멈추고 새 좌표가 오면 다시 보인다. */
    SCROLLING,

    /** 안내가 예상하지 않은 화면으로 바뀌었다. 옛 표시는 바로 지운다. */
    UNEXPECTED_SCREEN,

    /** 서버 WAIT(대기). 대기 표시만 남기고 강조는 지운다. */
    WAITING,

    /** 안내 취소 · 종료. 이 뒤로는 표시 · 음성이 0건이다. */
    CANCELLED,
}

/** [HighlightSession]이 그리는 쪽(오버레이)에 시키는 일. */
sealed interface HighlightCommand {
    /**
     * [target]에 강조와 말풍선을 보인다. [target]이 null이면 강조 없이 말풍선만 보인다([HighlightSession.bubble]).
     * [speak]가 true면 **표시가 성공한 뒤에만** 안내를 읽는다
     * (성공하면 [HighlightSession.displayed]를 부른다). 같은 단계를 다시 보이는 단순 복구는 speak=false다.
     *
     * [look]은 누르지 않고 볼 곳, [direction]은 밀어야 할 때 누를 곳이 있는 방향이다. [yields]는 말풍선을 놓을 빈 자리가 없을 때만
     * 덮어도 되는 버튼(지금 단계와 관계없는 것)이다. 비워 두면 전처럼 어떤 버튼도 덮지 않는다.
     */
    data class Show(
        val step: String, val target: Box?, val message: String, val speak: Boolean,
        val choices: List<Box> = emptyList(),
        val look: List<Box> = emptyList(),
        val direction: ScrollDirection? = null,
        val yields: List<Box> = emptyList(),
    ) : HighlightCommand

    data class Hide(val reason: HideReason) : HighlightCommand

    /** 할 일 없음(이미 같은 것을 보이는 중이거나, 받으면 안 되는 좌표). */
    data object Keep : HighlightCommand
}

/**
 * 한 안내의 강조 상태(3.4.1.3). Android에 기대지 않아 단위 시험으로 302 → 305 → 303 순서를 재생한다.
 *
 * 규칙(TEAM-837 완료 기준)
 * - 새 좌표가 확정된 경우에만 보인다. 좌표에는 보낸 순서 [seq]를 붙이고, 이미 받은 것보다 늦은 응답은 버린다.
 * - 스크롤이 시작되면 강조 · 말풍선 · 화살표를 숨긴다. 스크롤 전에 계산한 좌표는 멈춘 뒤에도 쓰지 않는다.
 * - 예상 밖 화면이면 옛 표시를 바로 지우고, 그 화면에서 새 좌표가 오기 전에는 다시 보이지 않는다.
 * - WAIT이면 강조를 지운다.
 * - 취소 · 종료 뒤에는 무엇이 와도 표시 · 음성 0건이다.
 * - 안내는 단계마다 한 번만 읽는다. 표시에 실패하면 읽지 않는다. 같은 단계를 다시 보이는 복구에서는 읽지 · 떨지 않는다.
 */
class HighlightSession {
    private var closed = false
    private var moving = false
    private var lastSeq = Long.MIN_VALUE
    private var staleUpTo = Long.MIN_VALUE
    private var showing: HighlightCommand.Show? = null
    private val spoken = mutableSetOf<String>()

    val isShowing: Boolean get() = showing != null

    /** 마지막으로 받아들인 좌표 요청 번호. 같은 좌표라 [HighlightCommand.Keep]이 나왔어도 받아들였으면 이 값이 그 번호다. */
    val acceptedSeq: Long get() = lastSeq
    val isClosed: Boolean get() = closed

    /** 접근성 서비스가 확정한 단계 [step]의 누를 곳 [target]. [seq]는 요청 순서(클수록 최신). */
    fun confirmed(
        step: String, target: Box, message: String, seq: Long, look: List<Box> = emptyList(), yields: List<Box> = emptyList(),
    ): HighlightCommand = accept(HighlightCommand.Show(step, target, message, speak = true, look = look, yields = yields), seq)

    /**
     * 강조는 보류하고 말풍선만 보인다(누를 곳 좌표가 없거나 아직 확정되지 않은 화면). 규칙은 [confirmed]와 같다:
     * 늦은 응답 · 스크롤 중 · 종료 뒤에는 보이지 않고, 같은 단계는 한 번만 읽는다.
     */
    fun bubble(
        step: String, message: String, seq: Long, choices: List<Box> = emptyList(),
        direction: ScrollDirection? = null, yields: List<Box> = emptyList(),
    ): HighlightCommand =
        accept(HighlightCommand.Show(step, null, message, speak = true, choices = choices, direction = direction, yields = yields), seq)

    private fun accept(next: HighlightCommand.Show, seq: Long): HighlightCommand {
        if (closed || moving) return HighlightCommand.Keep
        if (seq <= lastSeq || seq <= staleUpTo) return HighlightCommand.Keep
        lastSeq = seq
        val current = showing
        // 단계 · 위치 · 문구가 모두 같을 때만 그대로 둔다. 같은 단계 · 위치에서 문구만 바뀌면(「아래로」 → 「위로 스크롤해 주세요」)
        // 새 글로 다시 그린다. 단계는 이미 읽었으므로 speak=false(방향이 바뀐 때 읽기는 3.2.1.3, 12/24 석주님 리뷰 ①).
        if (current != null && current.copy(speak = true) == next) return HighlightCommand.Keep
        val show = next.copy(speak = next.step !in spoken)
        showing = show
        return show
    }

    /** [step]의 읽기를 확정한다. 이때부터 그 단계는 다시 읽지 않는다. */
    fun displayed(step: String) {
        if (!closed) spoken += step
    }

    /** 오버레이 표시에 실패했다. 보이는 것이 없으니 다음 좌표에서 다시 시도한다. */
    fun displayFailed() {
        showing = null
    }

    /**
     * 스크롤이 시작됐다. [issuedSeq]는 지금까지 보낸 좌표 요청 중 가장 큰 번호다.
     * 그 번호 이하의 응답은 스크롤 전 화면을 본 것이라 멈춘 뒤에 도착해도 쓰지 않는다.
     */
    fun scrollStarted(issuedSeq: Long): HighlightCommand {
        if (closed) return HighlightCommand.Keep
        moving = true
        staleUpTo = maxOf(staleUpTo, lastSeq, issuedSeq)
        return hide(HideReason.SCROLLING)
    }

    /** 스크롤이 멈췄다. 강조는 새 좌표([confirmed])가 와야 다시 보인다. */
    fun scrollSettled() {
        moving = false
    }

    /** 예상 밖 화면. [issuedSeq] 이하의 응답(옛 화면 기준)은 버린다. */
    fun unexpectedScreen(issuedSeq: Long): HighlightCommand {
        if (closed) return HighlightCommand.Keep
        staleUpTo = maxOf(staleUpTo, lastSeq, issuedSeq)
        return hide(HideReason.UNEXPECTED_SCREEN)
    }

    fun waiting(): HighlightCommand {
        if (closed) return HighlightCommand.Keep
        return hide(HideReason.WAITING)
    }

    fun cancel(): HighlightCommand {
        if (closed) return HighlightCommand.Keep
        closed = true
        val wasShowing = showing != null
        showing = null
        return if (wasShowing) HighlightCommand.Hide(HideReason.CANCELLED) else HighlightCommand.Keep
    }

    private fun hide(reason: HideReason): HighlightCommand {
        if (showing == null) return HighlightCommand.Keep
        showing = null
        return HighlightCommand.Hide(reason)
    }
}
