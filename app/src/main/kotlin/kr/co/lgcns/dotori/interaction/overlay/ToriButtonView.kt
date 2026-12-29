package kr.co.lgcns.dotori.interaction.overlay

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Rect
import android.graphics.Region
import android.os.Build
import android.view.MotionEvent
import android.view.ViewConfiguration
import android.widget.Button
import android.widget.ImageView
import kr.co.lgcns.dotori.R
import kr.co.lgcns.dotori.ui.design.DotoriTokens
import kr.co.lgcns.dotori.ui.tori.ToriDrawable
import kr.co.lgcns.dotori.ui.tori.ToriPose
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * 201 토리 버튼 화면. 바탕 원과 글자 없이 토리와 옅은 그림자만 두고, TalkBack은 「도토리 부르기」로 읽는다.
 *
 * - 눌렀다 떼면 [onTap]을 한 번 부른다. TalkBack 두 번 탭도 같은 경로로 들어온다.
 * - 손가락이 터치 허용 거리보다 많이 움직이면 끌기로 바꾸고 누름으로 세지 않는다.
 *   끌기를 시작할 때 [onGrab], 움직이는 동안 [onMove](누른 자리부터 움직인 총거리 px), 손을 떼면 [onDrop].
 *
 * 다른 앱 위 화면이라 확정본 규칙대로 Compose가 아닌 View로 만든다.
 * 이 버튼 크기의 창만 터치를 받는다. 창 설정은 [ToriButtonOverlay]에 있다.
 */
// This accessibility overlay is created in code and does not use AppCompat theming.
@SuppressLint("ViewConstructor", "AppCompatCustomView")
internal class ToriButtonView(
    context: Context,
    private val onTap: () -> Unit,
    private val onGrab: () -> Unit,
    private val onMove: (dx: Int, dy: Int) -> Unit,
    private val onDrop: () -> Unit,
) : ImageView(context) {
    private val slop = ViewConfiguration.get(context).scaledTouchSlop
    private val tori = ToriDrawable(resources.displayMetrics.density)
    private var downX = 0f
    private var downY = 0f
    private var dragging = false

    /** 토리의 자세. 저절로 움직이거나 되풀이하지 않는다. */
    var pose: ToriPose by tori::pose

    /**
     * 카드가 떠 있는 동안 보이지 않고 눌리지 않는다. 창은 그대로 둔다. 창을 숨기면 「창이 사라짐」 이벤트가 나가
     * 화면을 읽는 쪽이 대상 앱의 화면이 바뀐 것으로 보고 지금 안내를 거둘 수 있다.
     *
     * 그 자리를 누르면 대상 앱이 눌린다(안드로이드 13부터). 터치를 하나도 받지 않는 창은 사라진 것으로 치므로, 위쪽 두 모서리의 한 점씩만 받는다.
     */
    var hiddenForCard = false
        set(value) {
            if (field == value) return
            field = value
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                val corners = Region(0, 0, 1, 1).apply { union(Rect(width - 1, 0, width, 1)) }
                rootSurfaceControl?.setTouchableRegion(if (value) corners else null)
            }
            importantForAccessibility = if (value) IMPORTANT_FOR_ACCESSIBILITY_NO else IMPORTANT_FOR_ACCESSIBILITY_YES
            animate().alpha(if (value) 0f else 1f).setDuration(DotoriTokens.CARD_EXIT_MS.toLong()).start()
        }

    init {
        val space = (DotoriTokens.TORI_SHADOW_SPACE_DP * resources.displayMetrics.density).roundToInt()
        setImageDrawable(tori)
        scaleType = ScaleType.FIT_XY
        setPadding(space, space, space, space)
        contentDescription = context.getString(R.string.tori_button_name)
        isClickable = true
        isFocusable = true
        // 창이 키 입력을 받지 않아 포커스 표시가 필요 없다. 그대로 두면 키보드를 연결한 안드로이드 11에서 토리 뒤에 네모가 비친다.
        defaultFocusHighlightEnabled = false
        setOnClickListener { onTap() }
    }

    /** TalkBack이 「버튼」으로 읽도록 한다. */
    override fun getAccessibilityClassName(): CharSequence = Button::class.java.name

    override fun onTouchEvent(event: MotionEvent): Boolean {
        if (hiddenForCard && !dragging) return false
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                downX = event.rawX
                downY = event.rawY
                dragging = false
                isPressed = true
            }
            MotionEvent.ACTION_MOVE -> {
                val dx = event.rawX - downX
                val dy = event.rawY - downY
                if (!dragging && (abs(dx) > slop || abs(dy) > slop)) {
                    dragging = true
                    isPressed = false
                    onGrab()
                }
                if (dragging) onMove(dx.roundToInt(), dy.roundToInt())
            }
            MotionEvent.ACTION_UP -> {
                isPressed = false
                if (dragging) onDrop() else performClick()
                dragging = false
            }
            MotionEvent.ACTION_CANCEL -> {
                isPressed = false
                if (dragging) onDrop()
                dragging = false
            }
        }
        return true
    }

    override fun performClick(): Boolean = super.performClick()
}
