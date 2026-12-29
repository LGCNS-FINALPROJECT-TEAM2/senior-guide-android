package kr.co.lgcns.dotori

import android.view.WindowManager
import kr.co.lgcns.dotori.guide.highlight.BaeminHighlight
import kr.co.lgcns.dotori.guide.highlight.HighlightPresenter
import kr.co.lgcns.dotori.guide.highlight.planBaeminHighlight
import kr.co.lgcns.dotori.guide.response.C1Target
import kr.co.lgcns.dotori.interaction.overlay.HighlightOverlay
import kr.co.lgcns.dotori.perception.DotoriAccessibilityService
import kr.co.lgcns.dotori.perception.privacy.SafeBaeminReader

/**
 * debug 전용 「배민 강조 시험」(3.4.2.1). 서버 연동 전에 지금 배민 화면에서 시험용 후보 하나를 골라
 * #84 좌표 계산([planBaeminHighlight])으로 실제 강조를 띄운다. 강조된 메뉴 · 옵션 버튼을 직접 눌러 터치가 전달되는지 본다.
 *
 * 후보는 이름 글자(가게명 · 메뉴명 · 옵션명처럼 클릭 버튼 안에 있는 글자)를 먼저 쓰고, 없으면 클릭 버튼을 쓴다.
 * 부를 때마다 다음 후보로 넘어간다. 화면은 부를 때마다 새로 읽는다(snapshotId도 새로 만든다).
 */
internal class BaeminTrial(private val service: DotoriAccessibilityService) {
    private val reader = SafeBaeminReader(service, toriWindowId = { null }) { true }
    private val presenter = HighlightPresenter(
        HighlightOverlay(service, service.getSystemService(WindowManager::class.java), service::avoid),
    )
    private var turn = 0
    private var next = 0

    /** 다음 시험 후보를 강조한다. 결과 한 줄을 돌려준다. 메인 스레드에서만 부른다. */
    fun highlightNext(wideRowsOnly: Boolean = false): String {
        val snapshot = "baemin-lab-" + (++turn)
        val screen = reader.readScreen(snapshot) ?: run {
            presenter.hide()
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
            return "이 화면에는 시험할 후보가 없어요."
        }
        val pick = pool[next % pool.size]
        next++
        val position = (next - 1) % pool.size + 1
        return when (val plan = planBaeminHighlight(screen, C1Target(pick.idx), snapshot)) {
            is BaeminHighlight.Show -> {
                val shown = presenter.show(plan.step, plan.target, "여기를 눌러 보세요", plan.neighbors, plan.keepClear)
                if (shown) "후보 ${pick.idx} 강조 ($position/${pool.size})" else "후보 ${pick.idx}: 강조를 그리지 못했어요"
            }
            is BaeminHighlight.Hold -> {
                presenter.hide()
                "후보 ${pick.idx} 보류: ${plan.reason} ($position/${pool.size})"
            }
        }
    }

    fun hide() = presenter.hide()

    /** 읽기 실패 진단(debug 전용). 앞 창의 앱 이름 · 창 종류 · 활성 여부만 적는다. 화면 글자는 적지 않는다. */
    private fun whyUnread(): String {
        val root = service.rootInActiveWindow ?: return "앞 창을 가져오지 못했어요(rootInActiveWindow 없음)."
        val window = root.window
        val app = root.packageName?.toString() ?: "?"
        if (app != SafeBaeminReader.BAEMIN) return "앞 창이 배민이 아니에요: $app"
        if (window == null) return "배민 창 정보가 없어요."
        return "배민 창 종류 ${window.type}(일반 앱=1) · 활성 ${window.isActive} · 창 번호 일치 ${window.id == root.windowId}"
    }
}
