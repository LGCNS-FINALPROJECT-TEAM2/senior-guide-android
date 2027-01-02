package kr.co.lgcns.dotori

import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.view.WindowManager
import kr.co.lgcns.dotori.guide.baemin.BaeminEffect
import kr.co.lgcns.dotori.guide.baemin.BaeminGuideFlow
import android.widget.Toast
import kr.co.lgcns.dotori.interaction.overlay.Box
import kr.co.lgcns.dotori.guide.highlight.BaeminHighlight
import kr.co.lgcns.dotori.guide.highlight.HighlightPresenter
import kr.co.lgcns.dotori.guide.highlight.planBaeminHighlight
import kr.co.lgcns.dotori.guide.response.C1Target
import kr.co.lgcns.dotori.guide.wait.ConnectionChoice
import kr.co.lgcns.dotori.guide.wait.ConnectionEffect
import kr.co.lgcns.dotori.guide.wait.ConnectionLossFlow
import kr.co.lgcns.dotori.guide.wait.ConnectionPhase
import kr.co.lgcns.dotori.interaction.overlay.HighlightOverlay
import kr.co.lgcns.dotori.perception.DotoriAccessibilityService
import kr.co.lgcns.dotori.perception.privacy.SafeBaeminReader
import kr.co.lgcns.dotori.perception.resolver.BaeminCandidate

/**
 * debug 전용 「배민 강조 시험」(3.4.2.1). 서버 연동 전에 지금 배민 화면에서 시험용 후보 하나를 골라
 * #84 좌표 계산([planBaeminHighlight])으로 실제 강조를 띄운다. 강조된 메뉴 · 옵션 버튼을 직접 눌러 터치가 전달되는지 본다.
 *
 * 후보는 이름 글자(가게명 · 메뉴명 · 옵션명처럼 클릭 버튼 안에 있는 글자)를 먼저 쓰고, 없으면 클릭 버튼을 쓴다.
 * 부를 때마다 다음 후보로 넘어간다. 화면은 부를 때마다 새로 읽는다(snapshotId도 새로 만든다).
 *
 * 강조한 동안에는 [WATCH_MS]마다 화면을 다시 읽어, 가게에 들어가 화면이 바뀌거나 스크롤로 대상이 움직이거나 가려지면
 * 테두리를 바로 지운다(12/29 석주님 리뷰). 2분 감시가 끝날 때도 지운다. 지운 뒤에는 엉뚱한 곳을 강조하지 않도록 스스로 다시 그리지 않는다.
 */
/**
 * [connection]은 시험기 밖(앱)에서 받는다. 시험기를 새로 만들어도(서비스 재연결) 열린 406 카드 · 배너 기억이 남게 한다.
 */
internal class BaeminTrial(
    private val service: DotoriAccessibilityService,
    private val connection: ConnectionLossFlow,
) {
    private val reader = SafeBaeminReader(service, toriWindowId = { null }) { true }
    private val presenter = HighlightPresenter(
        HighlightOverlay(service, service.getSystemService(WindowManager::class.java), service::avoid),
    )
    private var turn = 0
    /** 마지막으로 그린 것이 시험 강조(테두리)인지. 대기 · 402 말풍선만 남아 있으면 false. */
    private var highlighted = false
    private var next = 0
    private val handler = Handler(Looper.getMainLooper())
    private var watch: Watch? = null

    /**
     * 강조한 대상과 그때의 화면. 다시 읽은 화면의 후보 전체(번호 · 좌표 · 목록 · 가림)가 그대로이고
     * 같은 번호가 같은 자리에 있을 때만 유지한다. 후보 수 · 번호 · 좌표만 같고 다른 화면이면 지운다(12/29 석주님 2차 리뷰).
     */
    private class Watch(
        val idx: Int, val target: Box, val candidates: List<BaeminCandidate>, val window: Int?, val until: Long,
    )

    /** 다음 시험 후보를 강조한다. 결과 한 줄을 돌려준다. 메인 스레드에서만 부른다. */
    fun highlightNext(wideRowsOnly: Boolean = false): String {
        stopWatch()
        val snapshot = "baemin-lab-" + (++turn)
        val screen = reader.readScreen(snapshot) ?: run {
            presenter.hide()
            highlighted = false
            return "배민 화면을 읽지 못했어요. " + whyUnread()
        }
        val labels = screen.candidates.filter { !it.clickable && it.parentIdx != null }
        val pool = if (wideRowsOnly) {
            // 가게 · 메뉴 · 옵션 줄: 이름 글자를 감싼 버튼이 화면 너비의 80% 이상인 후보만.
            val buttons = screen.candidates.filter { it.clickable }.associateBy { it.idx }
            val widest = buttons.values.maxOfOrNull { it.bounds.right - it.bounds.left } ?: 0
            labels.filter { label ->
                val row = buttons[label.parentIdx] ?: return@filter false
                row.bounds.right - row.bounds.left >= widest * 4 / 5
            }.distinctBy { it.parentIdx }
        } else {
            labels.ifEmpty { screen.candidates.filter { it.clickable } }
        }
        if (pool.isEmpty()) {
            presenter.hide()
            highlighted = false
            return "이 화면에는 시험할 후보가 없어요."
        }
        // 가려진(COVERED) 줄은 보류하고 다음 줄로 넘어가 그릴 수 있는 줄을 찾는다(한 바퀴까지).
        val held = mutableListOf<String>()
        repeat(pool.size) {
            val pick = pool[next % pool.size]
            next++
            val position = (next - 1) % pool.size + 1
            when (val plan = planBaeminHighlight(screen, C1Target(pick.idx), snapshot)) {
                is BaeminHighlight.Show -> {
                    val shown = presenter.show(plan.step, plan.target, "여기를 눌러 보세요", plan.neighbors, plan.keepClear)
                    highlighted = shown
                    if (!shown) return "후보 ${pick.idx}: 강조를 그리지 못했어요"
                    startWatch(Watch(pick.idx, plan.target, screen.candidates, reader.lastWindowId(), SystemClock.uptimeMillis() + WATCH_LIMIT_MS))
                    connection.highlightShown()
                    val skipped = if (held.isEmpty()) "" else " · 보류 ${held.joinToString()}"
                    return "후보 ${pick.idx} 강조 ($position/${pool.size}) 위치 ${plan.target.left.toInt()},${plan.target.top.toInt()},${plan.target.right.toInt()},${plan.target.bottom.toInt()}$skipped"
                }
                is BaeminHighlight.Hold -> held += "${pick.idx} ${plan.reason}"
            }
        }
        presenter.hide()
        highlighted = false
        return "모든 후보 보류: ${held.joinToString()}"
    }

    /** 3.4.2.2 대기 · 402로 바꿔 본다. 이전 강조가 지워지고 말풍선 한 줄만 남는지 본다(읽기는 하지 않는다). */
    private val flow = BaeminGuideFlow(soundOn = { false }).also {
        it.begin(inTargetApp = true, learning = false)
        it.confirm()
    }

    fun switchTo(direct: Boolean): String {
        stopWatch()
        if (highlighted && presenter.isShowing) flow.highlight("lab-$turn", turn, "여기를 눌러 보세요")
        highlighted = false
        val effects = if (direct) flow.directPick(null, canRetry = true) else flow.waiting(null)
        if (effects.isEmpty()) return "같은 화면을 다시 받아 바꾼 것이 없어요(다시 읽지 않음)."
        val notes = mutableListOf<String>()
        for (effect in effects) when (effect) {
            BaeminEffect.ClearHighlight -> { presenter.hide(); notes += "이전 강조 지움" }
            is BaeminEffect.DirectPick -> { presenter.showBubble("baemin-direct", effect.line); notes += "402 「${effect.line}」" }
            is BaeminEffect.Waiting -> { presenter.showBubble("baemin-wait", effect.line); notes += "대기 「${effect.line}」" }
            else -> Unit
        }
        return notes.joinToString(" → ")
    }

    /** 3.4.2.3 406 시험. 이전 강조는 끊길 때 지우고 복구 뒤에도 다시 쓰지 않는다(읽기는 하지 않는다). */

    /** 결과 한 줄과, 카드가 떴으면 그 카드. */
    /** [card]는 새로 띄울 카드, [closed]는 떠 있던 카드 · 배너를 닫았는지. 둘 다 아니면 시험 화면의 카드를 그대로 둔다. */
    class ConnectionResult(
        val note: String, val card: ConnectionEffect.Card?, val reread: Boolean = false, val closed: Boolean = false,
    )

    fun loseConnection(phase: ConnectionPhase, canContinue: Boolean): ConnectionResult =
        applyConnection(connection.lost(phase, canContinue))

    fun chooseConnection(key: Int, choice: ConnectionChoice): ConnectionResult = applyConnection(connection.choose(key, choice))

    fun restoreConnection(): ConnectionResult = applyConnection(connection.restored())

    private fun applyConnection(effects: List<ConnectionEffect>): ConnectionResult {
        if (effects.isEmpty()) return ConnectionResult("바뀐 것이 없어요(같은 끊김 · 지난 카드 누름은 무시).", null)
        val notes = mutableListOf<String>()
        var card: ConnectionEffect.Card? = null
        var reread = false
        var closed = false
        for (effect in effects) when (effect) {
            ConnectionEffect.ForgetHighlight -> { hide(); notes += "이전 강조 지움 · 좌표 버림" }
            is ConnectionEffect.Card -> { card = effect; notes += "406 카드 「${effect.title}」" }
            is ConnectionEffect.Banner -> {
                val drawn = presenter.showBubble("baemin-banner", effect.line)
                notes += "배너 「${effect.line}」" + if (drawn) " 그림" else " 못 그림"
            }
            ConnectionEffect.Hide -> { presenter.hide(); closed = true; notes += "카드 · 배너 지움" }
            ConnectionEffect.StopRequest -> notes += "요청 그만하기"
            ConnectionEffect.SpeakAgain -> notes += "다시 말하기"
            ConnectionEffect.EndGuide -> notes += "안내 끝내기"
            ConnectionEffect.RereadAndAsk -> { reread = true; notes += "지금 화면 새로 읽기" }
            is ConnectionEffect.Speak -> Unit
        }
        return ConnectionResult(notes.joinToString(" → "), card, reread, closed)
    }

    /** 테두리를 지우고 화면 감시도 멈춘다. 이 뒤에는 저절로 다시 그리지 않는다. */
    fun hide() {
        stopWatch()
        presenter.hide()
        highlighted = false
        // 화면 표시 기록만 비운다. 같은 대기 · 402를 다시 누르면 다시 그리고, 같은 문장은 다시 읽지 않는다.
        flow.cleared()
    }

    private fun startWatch(target: Watch) {
        stopWatch()
        watch = target
        handler.postDelayed(::tick, WATCH_MS)
    }

    private fun stopWatch() {
        watch = null
        handler.removeCallbacksAndMessages(null)
    }

    private fun tick() {
        val current = watch ?: return
        if (SystemClock.uptimeMillis() > current.until) return clear("감시 시간(2분)이 지나")
        val snapshot = "baemin-lab-watch-" + (++turn)
        val screen = reader.readScreen(snapshot)
        val reason = when {
            screen == null -> "배민 화면이 바뀌어"
            reader.lastWindowId() != current.window -> "배민 창이 바뀌어"
            screen.candidates != current.candidates -> "화면 내용이 바뀌어"
            else -> when (val plan = planBaeminHighlight(screen, C1Target(current.idx), snapshot)) {
                is BaeminHighlight.Show -> if (plan.target == current.target) null else "대상이 움직여"
                is BaeminHighlight.Hold -> "대상이 ${plan.reason} 상태라"
            }
        }
        if (reason == null) {
            handler.postDelayed(::tick, WATCH_MS)
            return
        }
        clear(reason)
    }

    /** 감시를 멈추고 테두리를 지운다. 감시가 끝날 때도 테두리를 남기지 않는다. */
    private fun clear(reason: String) {
        stopWatch()
        presenter.hide()
        highlighted = false
        Toast.makeText(service, "$reason 테두리를 지웠어요", Toast.LENGTH_SHORT).show()
    }

    /** 읽기 실패 진단(debug 전용). 앞 창의 앱 이름 · 창 종류 · 활성 여부만 적는다. 화면 글자는 적지 않는다. */
    private fun whyUnread(): String {
        val root = service.rootInActiveWindow ?: return "앞 창을 가져오지 못했어요(rootInActiveWindow 없음)."
        val window = root.window
        val app = root.packageName?.toString() ?: "?"
        if (app != SafeBaeminReader.BAEMIN) return "앞 창이 배민이 아니에요: $app"
        if (window == null) return "배민 창 정보가 없어요."
        return "배민 창 종류 ${window.type}(일반 앱=1) · 활성 ${window.isActive} · 창 번호 일치 ${window.id == root.windowId}"
    }

    private companion object {
        const val WATCH_MS = 300L
        const val WATCH_LIMIT_MS = 120_000L
    }
}
