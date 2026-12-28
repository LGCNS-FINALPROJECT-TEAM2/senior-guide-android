package kr.co.lgcns.dotori.guide.menu

/** 305 스크롤 안내의 방향(서버가 보낸 방향, #36 통합에서 석주님이 전달). */
enum class ScrollDirection { UP, DOWN, UNKNOWN }

/**
 * 305 스크롤 안내를 읽을지 정한다(3.2.1.3, APP-06-07 처리 ⑨, 12/24 석주님 #60 리뷰).
 *
 * - 소리 안내가 켜져 있을 때만 읽는다.
 * - 한 단계에서 첫 방향일 때, 그리고 방향이 바뀐 시점에만 한 번씩 읽는다.
 * - 같은 방향으로 스크롤한 뒤 표시만 복구할 때(같은 방향이 다시 옴)는 읽지 않는다.
 * - 단계가 바뀌거나 [reset](안내 종료 · 새 안내)하면 처음부터 센다.
 *
 * 표시(강조 · 말풍선 갱신)는 [kr.co.lgcns.dotori.guide.highlight.HighlightPresenter]가 따로 한다. 이 클래스는 읽을지만 답한다.
 * 보호 대기 · 중단 중에는 부르는 쪽이 [GuideMenuFlow.allowsGuideSpeech]도 함께 본다.
 */
class ScrollDirectionSpeech(private val soundOn: () -> Boolean) {
    private var step: String? = null
    private var last: ScrollDirection? = null

    /** 단계 [step]에서 방향 [direction]의 305 안내가 표시됐다. 지금 읽어야 하면 true. */
    fun shouldSpeak(step: String, direction: ScrollDirection): Boolean {
        if (step != this.step) {
            this.step = step
            last = null
        }
        val changed = direction != last
        last = direction
        return changed && soundOn()
    }

    /** 안내 종료 · 새 안내. 방향 기록을 지운다. */
    fun reset() {
        step = null
        last = null
    }
}
