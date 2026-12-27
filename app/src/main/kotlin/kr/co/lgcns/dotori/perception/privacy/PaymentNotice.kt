package kr.co.lgcns.dotori.perception.privacy

import kr.co.lgcns.dotori.data.route.*
import kr.co.lgcns.dotori.perception.bounds.PixelBox

/** One traversal. Discard all text except two fixed markers. Never infer a tie from a title alone. */
internal class PaymentNotice private constructor(val window: Int, val bounds: PixelBox) {
    class Collector {
        private var ticket = false
        private var blocked = false
        private val close = mutableMapOf<Int, PixelBox>()
        private val guard = StationGuard(false)

        fun accept(label: String, owner: Int?, bounds: PixelBox?, visible: Boolean = true): Boolean {
            if (blocked) return false
            if (!guard.acceptLabel(label, owner == null, visible, paymentNotice = true)) {
                blocked = true
                return false
            }
            if (!visible) return true
            when (label.trim()) {
                PrivacyGuard.TICKET -> ticket = true
                "닫기" -> if (owner != null && bounds != null) close[owner] = bounds
                "예매", "바로 예매" -> blocked = true
            }
            return !blocked
        }

        fun finish(map: Connectome, window: Int, viewport: PixelBox, covers: List<PixelBox>): PaymentNotice? {
            if (blocked || !ticket || window < 0 || !viewport.valid) return null
            val box = close.values.singleOrNull() ?: return null
            if (!box.valid || !viewport.contains(box) || covers.any { it.overlaps(box) }) return null
            val markers = listOf(UiText("TEXT", PrivacyGuard.TICKET), UiText("BUTTON", "닫기"))
            val match = ScreenMatcher.identify(map, markers) as? ScreenMatch.Ambiguous ?: return null
            if ("K6P_PAYMENT" !in match.keys || "K0N_NOTICE" !in match.keys ||
                SensitiveScreen.classify(markers) != Protection.CONFIRM_LIKE) return null
            return PaymentNotice(window, box)
        }
    }
}
