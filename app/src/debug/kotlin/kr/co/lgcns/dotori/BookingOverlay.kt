package kr.co.lgcns.dotori

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import android.view.WindowManager
import android.widget.Toast
import androidx.annotation.StringRes
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.*
import androidx.savedstate.SavedStateRegistry
import androidx.savedstate.SavedStateRegistryController
import androidx.savedstate.SavedStateRegistryOwner
import androidx.savedstate.setViewTreeSavedStateRegistryOwner
import kr.co.lgcns.dotori.data.remote.BookingDisplay
import kr.co.lgcns.dotori.guide.confirm.ReserveCard
import kr.co.lgcns.dotori.guide.highlight.HighlightPresenter
import kr.co.lgcns.dotori.interaction.overlay.CardDim
import kr.co.lgcns.dotori.interaction.overlay.CardStage
import kr.co.lgcns.dotori.interaction.overlay.HighlightOverlay
import kr.co.lgcns.dotori.interaction.overlay.OverlayStage
import kr.co.lgcns.dotori.interaction.overlay.cardWindow
import kr.co.lgcns.dotori.interaction.voice.SpeechEvent
import kr.co.lgcns.dotori.interaction.voice.SpeechInput
import kr.co.lgcns.dotori.perception.DotoriAccessibilityService
import kr.co.lgcns.dotori.perception.bounds.PixelBox
import kr.co.lgcns.dotori.ui.component.BodyText
import kr.co.lgcns.dotori.ui.component.Choice
import kr.co.lgcns.dotori.ui.confirm.ReserveConfirmCard
import kr.co.lgcns.dotori.ui.theme.DotoriTheme

/** Only the card receives touch. It never clicks an underlying control. */
internal class BookingOverlay(
    private val service: DotoriAccessibilityService,
    private val speech: GuideSpeech,
    private val canSpeak: () -> Boolean,
) : BookingDisplay {
    private val windows = service.getSystemService(WindowManager::class.java)
    private val microphone = SpeechInput(service.applicationContext)
    private var paymentEntryStarted: (() -> Unit)? = null
    private val border = HighlightPresenter(HighlightOverlay(service, windows, service::avoid)) { step, line ->
        if (canSpeak()) speech.readScreen(line) {
            if (step == "payment-entry") paymentEntryStarted?.invoke()
        }
    }
    private val dim = CardDim(service)
    private var dismiss: (() -> Unit)? = null
    private var cardView: ComposeView? = null

    fun currentWindowId(): Int? {
        val view = cardView?.takeIf { it.isAttachedToWindow } ?: return null
        val node = view.createAccessibilityNodeInfo() ?: return null
        return try {
            node.windowId.takeIf { it >= 0 }
        } finally {
            @Suppress("DEPRECATION")
            if (Build.VERSION.SDK_INT < 33) node.recycle()
        }
    }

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
        if (paymentEntryStarted != null) speech.cancelScreen()
        paymentEntryStarted = null
        microphone.cancel()
        cardView = null
        dismiss?.invoke()
        dismiss = null
        button = null
        border.hide()
    }

    override fun card(card: ReserveCard, select: (Boolean) -> Unit, beginVoice: () -> ((String) -> Unit)?) {
        clear()
        val owner = Owner()
        var listening by mutableStateOf(false)
        var notice by mutableStateOf<Int?>(null)
        fun stopListening(@StringRes message: Int? = null) {
            listening = false
            notice = message
        }
        fun listen() {
            val heard = beginVoice() ?: return
            if (service.checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
                stopListening(R.string.reserve_mic_permission)
                return
            }
            speech.cancel()
            listening = true
            notice = null
            microphone.listen { event ->
                when (event) {
                    is SpeechEvent.Heard -> {
                        stopListening(R.string.reserve_mic_retry)
                        heard(event.text)
                    }
                    SpeechEvent.Missed -> stopListening(R.string.reserve_mic_retry)
                    SpeechEvent.NoPermission -> stopListening(R.string.reserve_mic_permission)
                    SpeechEvent.Unavailable -> stopListening(R.string.reserve_mic_unavailable)
                    SpeechEvent.Ready, SpeechEvent.Speaking, SpeechEvent.Thinking -> Unit
                }
            }
        }
        // 자리를 직접 봐 달라는 카드(313.3)는 고른 자리를 가리지 않게 화면 위에 딤 없이, 나머지는 아래에 둔다.
        val top = card is ReserveCard.Unreadable
        val view = ComposeView(service).apply {
            setViewTreeLifecycleOwner(owner)
            setViewTreeSavedStateRegistryOwner(owner)
            setContent {
                DotoriTheme {
                    CardStage(top) { margin ->
                        ReserveConfirmCard(card, onChoice = { select(it == Choice.Primary) }, modifier = margin, voiceAction = {
                            TextButton(onClick = ::listen, enabled = !listening) {
                                Text(stringResource(if (listening) R.string.voice_listening else R.string.answer_by_voice))
                            }
                            notice?.let { BodyText(stringResource(it), Modifier.fillMaxWidth()) }
                        })
                    }
                }
            }
        }
        dismiss = {
            dim.hide()
            OverlayStage.cardGone(this)
            if (view.parent != null) windows.removeViewImmediate(view)
            view.disposeComposition()
            owner.lifecycle.currentState = Lifecycle.State.DESTROYED
        }
        if (!top) dim.show()
        try {
            windows.addView(view, cardWindow(service, "DotoriBooking", top))
            cardView = view
            OverlayStage.cardShown(this)
        } catch (_: WindowManager.BadTokenException) {
            clear()
        } catch (_: SecurityException) {
            clear()
        }
    }

    private var button: PixelBox? = null

    /** 알려 준 「예매」를 눌렀으면 true. 한 번만 알린다. */
    fun takeTap(bounds: android.graphics.Rect): Boolean {
        val target = button ?: return false
        if (!target.overlaps(PixelBox(bounds.left, bounds.top, bounds.right, bounds.bottom))) return false
        button = null
        return true
    }

    override fun highlight(box: PixelBox, step: String) {
        val area = box.area()
        button = box.takeIf { border.show(step, area, "예매 버튼을 눌러 주세요.", emptyList(), listOf(area)) }
    }
    override fun edit() {
        Toast.makeText(service, "예매를 보류했어요. 내용을 수정해 주세요.", Toast.LENGTH_SHORT).show()
    }

    override fun paymentEntry(line: String, button: PixelBox, started: () -> Unit) {
        paymentEntryStarted = started
        border.showBubble("payment-entry", line, listOf(button.area()))
    }
}
