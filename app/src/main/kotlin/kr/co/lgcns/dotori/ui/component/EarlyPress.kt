package kr.co.lgcns.dotori.ui.component

import android.os.SystemClock
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.PointerEvent
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.node.ModifierNodeElement
import androidx.compose.ui.node.PointerInputModifierNode
import androidx.compose.ui.unit.IntSize
import kr.co.lgcns.dotori.ui.design.DotoriTokens

/**
 * 새로 뜬 카드 · 다이얼로그 · 화면의 맨 바깥에 붙인다. 뜬 뒤 [DotoriTokens.PRESS_GUARD_MS] 동안 안의 버튼이 손가락을 받지 않는다.
 * 앞 화면에서 두 번 누른 것이 다음 화면의 같은 자리를 누르지 않게 하려는 것이다. 버튼의 모습은 그대로다.
 * TalkBack의 두 번 탭은 막지 않는다. 버튼을 골라서 누른 것이라 잘못 눌릴 일이 없다.
 */
fun Modifier.ignoreEarlyPress(): Modifier = this then EarlyPressElement

/** 손가락을 댄 때([pressedAt])가 화면이 뜬 때([shownAt])에서 너무 가까운지. 둘 다 부팅 뒤 흐른 ms다. */
internal fun tooEarly(shownAt: Long, pressedAt: Long): Boolean = pressedAt - shownAt < DotoriTokens.PRESS_GUARD_MS

/**
 * 빠르게 두 번 누른 것만 거르는 문. [SingleFire]와 달리 [DotoriTokens.PRESS_GUARD_MS] 뒤에는 다시 통과시킨다.
 * 눌러도 같은 화면에 남을 수 있는 버튼(「다시 보내기」)과, 누르면 다음 줄이 손가락 밑으로 올라오는 목록(「지우기」)에 쓴다.
 */
internal class PressGap {
    private var last = 0L

    /** [now]는 부팅 뒤 흐른 ms다. */
    fun tryPass(now: Long = SystemClock.uptimeMillis()): Boolean {
        if (tooEarly(last, now)) return false
        last = now
        return true
    }
}

private data object EarlyPressElement : ModifierNodeElement<EarlyPressNode>() {
    override fun create() = EarlyPressNode()
    override fun update(node: EarlyPressNode) = Unit
}

private class EarlyPressNode : Modifier.Node(), PointerInputModifierNode {
    private var shownAt = 0L

    override fun onAttach() {
        shownAt = SystemClock.uptimeMillis()
    }

    /** 안쪽보다 먼저 보고 써 버린다. 댄 것을 놓친 버튼은 뗄 때도 반응하지 않는다. */
    override fun onPointerEvent(pointerEvent: PointerEvent, pass: PointerEventPass, bounds: IntSize) {
        if (pass != PointerEventPass.Initial) return
        pointerEvent.changes.forEach { if (tooEarly(shownAt, it.uptimeMillis)) it.consume() }
    }

    override fun onCancelPointerInput() = Unit
}
