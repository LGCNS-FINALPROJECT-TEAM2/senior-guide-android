package kr.co.lgcns.dotori.interaction.overlay

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.drawable.GradientDrawable
import android.view.MotionEvent
import android.view.ViewConfiguration
import android.widget.Button
import android.widget.ImageView
import kr.co.lgcns.dotori.R
import kr.co.lgcns.dotori.ui.design.DotoriTokens
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * 201 토리 버튼 화면. 글자 없이 도토리 그림만 두고, TalkBack은 「도토리 부르기」로 읽는다.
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
    private var downX = 0f
    private var downY = 0f
    private var dragging = false

    init {
        val density = resources.displayMetrics.density
        val padding = (DotoriTokens.TORI_ICON_PADDING_DP * density).roundToInt()
        setImageResource(R.drawable.acorn)
        scaleType = ScaleType.FIT_CENTER
        setPadding(padding, padding, padding, padding)
        background = GradientDrawable().apply {
            shape = GradientDrawable.OVAL
            setColor(DotoriTokens.TORI_FILL_ARGB.toInt())
            setStroke((DotoriTokens.TORI_RING_DP * density).roundToInt(), DotoriTokens.TORI_RING_ARGB.toInt())
        }
        contentDescription = context.getString(R.string.tori_button_name)
        isClickable = true
        isFocusable = true
        setOnClickListener { onTap() }
    }

    /** TalkBack이 「버튼」으로 읽도록 한다. */
    override fun getAccessibilityClassName(): CharSequence = Button::class.java.name

    override fun onTouchEvent(event: MotionEvent): Boolean {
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
