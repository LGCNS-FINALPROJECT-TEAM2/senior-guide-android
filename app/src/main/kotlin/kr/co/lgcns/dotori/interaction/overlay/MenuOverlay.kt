package kr.co.lgcns.dotori.interaction.overlay

import android.accessibilityservice.AccessibilityService
import android.os.Handler
import android.os.Looper
import android.view.WindowManager
import android.widget.Toast
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleRegistry
import androidx.lifecycle.setViewTreeLifecycleOwner
import androidx.savedstate.SavedStateRegistryController
import androidx.savedstate.SavedStateRegistryOwner
import androidx.savedstate.setViewTreeSavedStateRegistryOwner
import kr.co.lgcns.dotori.R
import kr.co.lgcns.dotori.guide.menu.*
import kr.co.lgcns.dotori.interaction.haptic.DotoriHaptic
import kr.co.lgcns.dotori.interaction.haptic.DotoriHaptics
import kr.co.lgcns.dotori.interaction.voice.MenuVoice
import kr.co.lgcns.dotori.ui.menu.DoneCard
import kr.co.lgcns.dotori.ui.menu.GuideCardView
import kr.co.lgcns.dotori.ui.menu.GuideNotice
import kr.co.lgcns.dotori.ui.menu.lineText
import kr.co.lgcns.dotori.ui.component.DotoriCard
import kr.co.lgcns.dotori.ui.component.SingleButton
import kr.co.lgcns.dotori.ui.design.DotoriTokens
import kr.co.lgcns.dotori.ui.theme.DotoriTheme
import kr.co.lgcns.dotori.ui.tori.ToriPose

/** 접근성 서비스에는 Activity의 뷰 트리가 없다. 각 창에 독립적인 Compose 생명주기를 둔다. */
private class CardOwner : SavedStateRegistryOwner {
    override val lifecycle = LifecycleRegistry(this)
    private val registry = SavedStateRegistryController.create(this)
    override val savedStateRegistry get() = registry.savedStateRegistry
    init {
        registry.performRestore(null)
        lifecycle.currentState = Lifecycle.State.RESUMED
    }
}

internal class MenuOverlay(private val service: AccessibilityService) : MenuOutput {
    private val voice by lazy { MenuVoice(service) }
    private val wm = service.getSystemService(WindowManager::class.java)
    private val main = Handler(Looper.getMainLooper())
    private var owner: CardOwner? = null
    private val window = SingleOverlay<ComposeView>(
        add = { view ->
            wm.addView(view, cardWindow(service, "DotoriMenu").apply {
                if (noticeOnly) flags = flags or WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE
            })
        },
        remove = { wm.removeViewImmediate(it) },
    )
    private var noticeOnly = false
    private val dim = CardDim(service)

    override fun card(event: GuideEffect.ShowCard, title: String?, choose: (GuideChoice) -> Unit) =
        show(false) { CardStage { margin -> GuideCardView(event.card, choose, margin, title, resetKey = event.key) } }

    /** 토리 옆의 말로 잠깐 보인다. 토리 버튼이 없거나 옆에 자리가 없으면 화면 아래의 띠로 보인다. */
    override fun notice(line: GuideLine): Boolean {
        hide()
        // 직접 하는 화면에서는 토리가 눈을 감는다. 그 화면을 보지 않는다는 뜻이다.
        val pose = if (line == GuideLine.PAY_YOURSELF || line == GuideLine.LOGIN_YOURSELF) ToriPose.Nap else ToriPose.Calm
        if (OverlayStage.tori?.say(service.resources.lineText(line), pose) == true) {
            main.postDelayed({ hide() }, NOTICE_MS)
            return true
        }
        return show(true) { GuideNotice(line, Modifier.padding(DotoriTokens.OVERLAY_SCREEN_MARGIN_DP.dp)) }
    }

    override fun explain(text: String) {
        show(false) {
            val tree = owner
            CardStage { margin ->
                DotoriCard(
                    title = stringResource(R.string.menu_help_title),
                    body = text,
                    modifier = margin,
                ) {
                    SingleButton(stringResource(R.string.start_close), onClick = { if (owner === tree) hide() })
                }
            }
        }
    }

    /** 떠 있는 카드가 있으면 거둔다. */
    fun dismiss() = hide()

    /** 501 목표 완료. 나온 표를 직접 볼 수 있게 뒤를 흐리지도 어둡게 하지도 않는다. 「닫기」를 누를 때까지 남는다. */
    fun done(): Boolean = show(brief = false, clear = true) {
        val tree = owner
        CardStage(glass = false) { margin ->
            val view = LocalView.current
            LaunchedEffect(Unit) { DotoriHaptics(view).play(DotoriHaptic.DONE) }
            DoneCard(onClose = { if (owner === tree) hide() }, margin)
        }
    }

    private fun show(brief: Boolean, clear: Boolean = false, content: @Composable () -> Unit): Boolean {
        hide()
        noticeOnly = brief
        val tree = CardOwner()
        owner = tree
        if (!brief && !clear) dim.show()
        val added = window.show {
            ComposeView(service).apply {
                setViewTreeLifecycleOwner(tree)
                setViewTreeSavedStateRegistryOwner(tree)
                setContent { DotoriTheme { content() } }
            }
        }
        if (!added) {
            hide()
            Toast.makeText(service, R.string.menu_window_missing, Toast.LENGTH_SHORT).show()
        } else if (brief) {
            main.postDelayed({ if (owner === tree) hide() }, NOTICE_MS)
        } else {
            OverlayStage.cardShown(this)
        }
        return added
    }

    override fun hide() {
        main.removeCallbacksAndMessages(null)
        window.current?.disposeComposition()
        window.hide()
        dim.hide()
        owner?.lifecycle?.currentState = Lifecycle.State.DESTROYED
        owner = null
        OverlayStage.tori?.say(null)
        OverlayStage.cardGone(this)
    }

    override fun speak(event: GuideEffect.Speak) {
        val text = event.line?.let { service.resources.lineText(it) } ?: event.text
        if (!text.isNullOrBlank()) voice.play(text)
    }

    override fun stop() = voice.stop()
    override fun release() = voice.release()

    private companion object {
        const val NOTICE_MS = 4000L
    }
}
