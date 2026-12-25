package kr.co.lgcns.dotori

import android.graphics.PixelFormat
import android.view.Gravity
import android.view.WindowManager
import android.view.WindowManager.LayoutParams
import android.widget.Toast
import androidx.compose.ui.platform.ComposeView
import androidx.lifecycle.*
import androidx.savedstate.SavedStateRegistry
import androidx.savedstate.SavedStateRegistryController
import androidx.savedstate.SavedStateRegistryOwner
import androidx.savedstate.setViewTreeSavedStateRegistryOwner
import kr.co.lgcns.dotori.data.remote.BookingDisplay
import kr.co.lgcns.dotori.guide.confirm.ReserveCard
import kr.co.lgcns.dotori.guide.highlight.HighlightPresenter
import kr.co.lgcns.dotori.interaction.overlay.HighlightOverlay
import kr.co.lgcns.dotori.perception.DotoriAccessibilityService
import kr.co.lgcns.dotori.perception.bounds.PixelBox
import kr.co.lgcns.dotori.ui.component.Choice
import kr.co.lgcns.dotori.ui.confirm.ReserveConfirmCard
import kr.co.lgcns.dotori.ui.theme.DotoriTheme

/** Only the card receives touch. It never clicks an underlying control. */
internal class BookingOverlay(private val service: DotoriAccessibilityService, speech: GuideSpeech) : BookingDisplay {
    private val windows = service.getSystemService(WindowManager::class.java)
    private val border = HighlightPresenter(HighlightOverlay(service, windows, service::avoid)) { _, line ->
        speech.readScreen(line)
    }
    private var dismiss: (() -> Unit)? = null

    private class Owner : SavedStateRegistryOwner {
        override val lifecycle = LifecycleRegistry(this)
        private val state = SavedStateRegistryController.create(this)
        override val savedStateRegistry: SavedStateRegistry get() = state.savedStateRegistry
        init {
            state.performRestore(null)
            lifecycle.currentState = Lifecycle.State.RESUMED
        }
    }

    override fun clear() {
        dismiss?.invoke()
        dismiss = null
        border.hide()
    }

    override fun card(card: ReserveCard, select: (Boolean) -> Unit) {
        clear()
        val owner = Owner()
        val view = ComposeView(service).apply {
            setViewTreeLifecycleOwner(owner)
            setViewTreeSavedStateRegistryOwner(owner)
            setContent {
                DotoriTheme { ReserveConfirmCard(card, { select(it == Choice.Primary) }) }
            }
        }
        val params = LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT,
            LayoutParams.TYPE_ACCESSIBILITY_OVERLAY, LayoutParams.FLAG_NOT_FOCUSABLE or
                LayoutParams.FLAG_NOT_TOUCH_MODAL or LayoutParams.FLAG_SECURE, PixelFormat.TRANSLUCENT).apply {
            title = "DotoriBooking"
            gravity = Gravity.TOP
        }
        dismiss = {
            if (view.parent != null) windows.removeViewImmediate(view)
            view.disposeComposition()
            owner.lifecycle.currentState = Lifecycle.State.DESTROYED
        }
        try {
            windows.addView(view, params)
        } catch (_: WindowManager.BadTokenException) {
            clear()
        } catch (_: SecurityException) {
            clear()
        }
    }

    override fun highlight(box: PixelBox) {
        val area = box.area()
        border.show("booking", area, "예매 버튼을 눌러 주세요.", emptyList(), listOf(area))
    }
    override fun edit() {
        Toast.makeText(service, "예매를 보류했어요. 내용을 수정해 주세요.", Toast.LENGTH_SHORT).show()
    }
}
