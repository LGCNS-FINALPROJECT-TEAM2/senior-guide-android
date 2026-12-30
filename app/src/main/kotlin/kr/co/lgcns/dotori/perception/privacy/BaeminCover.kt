package kr.co.lgcns.dotori.perception.privacy

import android.view.accessibility.AccessibilityWindowInfo
import kr.co.lgcns.dotori.perception.bounds.PixelBox

/** 배민보다 위에 떠 있는 창 하나. 화면 글자는 담지 않는다. */
internal data class BaeminCover(val type: Int, val owner: String?, val bounds: PixelBox) {
    /**
     * 삼성 엣지 패널을 여는 손잡이인지. 메뉴 줄 끝에 늘 얹혀 있지만 줄의 나머지는 보이고 눌린다.
     * 얇다는 것만으로 빼지 않는다. 주인 앱을 모르거나 패널이 열려 넓어지면 다른 창처럼 가린 것으로 본다.
     */
    fun isEdgeHandle(viewport: PixelBox, density: Float): Boolean =
        type == AccessibilityWindowInfo.TYPE_SYSTEM && owner == SAMSUNG_LAUNCHER && bounds.valid &&
            (bounds.left <= viewport.left || bounds.right >= viewport.right) &&
            bounds.right - bounds.left <= HANDLE_MAX_DP * density &&
            (bounds.bottom - bounds.top) * 2 <= viewport.bottom - viewport.top

    /** 시험 기록용. 다른 앱의 이름은 남기지 않는다. */
    fun note(viewport: PixelBox, density: Float): String {
        val kind = when {
            isEdgeHandle(viewport, density) -> "엣지손잡이"
            owner == null -> "주인모름"
            owner == SAMSUNG_LAUNCHER -> "삼성홈"
            type == AccessibilityWindowInfo.TYPE_SYSTEM -> "시스템"
            else -> "다른창"
        }
        return "$kind(종류=$type ${bounds.left},${bounds.top}-${bounds.right},${bounds.bottom})"
    }

    private companion object {
        const val SAMSUNG_LAUNCHER = "com.sec.android.app.launcher"
        // S24 울트라 실측 47px(14dp). 손잡이 크기를 키운 폰을 위해 조금 넉넉히 둔다.
        const val HANDLE_MAX_DP = 24
    }
}
