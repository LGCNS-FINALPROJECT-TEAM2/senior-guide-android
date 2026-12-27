package kr.co.lgcns.dotori.interaction.overlay

import android.accessibilityservice.AccessibilityService
import android.graphics.PixelFormat
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.WindowInsets
import android.view.WindowManager
import android.widget.Toast
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleRegistry
import androidx.lifecycle.setViewTreeLifecycleOwner
import androidx.savedstate.SavedStateRegistryController
import androidx.savedstate.SavedStateRegistryOwner
import androidx.savedstate.setViewTreeSavedStateRegistryOwner
import kr.co.lgcns.dotori.R
import kr.co.lgcns.dotori.guide.menu.*
import kr.co.lgcns.dotori.interaction.voice.MenuVoice
import kr.co.lgcns.dotori.ui.menu.GuideCardView
import kr.co.lgcns.dotori.ui.menu.GuideNotice
import kr.co.lgcns.dotori.ui.menu.lineText
import kr.co.lgcns.dotori.ui.component.DotoriCard
import kr.co.lgcns.dotori.ui.component.SingleButton
import kr.co.lgcns.dotori.ui.design.DotoriTokens
import kr.co.lgcns.dotori.ui.theme.DotoriTheme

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
    private val voice = MenuVoice(service)
    private val wm = service.getSystemService(WindowManager::class.java)
    private val main = Handler(Looper.getMainLooper())
    private var owner: CardOwner? = null
    private val window = SingleOverlay<ComposeView>(
        add = { view ->
            val flags = WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or WindowManager.LayoutParams.FLAG_SECURE
            wm.addView(view, WindowManager.LayoutParams(
                WindowManager.LayoutParams.MATCH_PARENT, WindowManager.LayoutParams.WRAP_CONTENT,
                WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
                if (noticeOnly) flags or WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE else flags,
                PixelFormat.TRANSLUCENT,
            ).apply {
                gravity = Gravity.BOTTOM
                // 접근성 창은 내비게이션 바보다 위에 떠서 화면 끝까지 내려온다. 뒤로 가기 버튼을 가리지 않게 그 높이만큼 올린다.
                y = wm.currentWindowMetrics.windowInsets.getInsets(WindowInsets.Type.navigationBars()).bottom
                title = "DotoriMenu"
            })
        },
        remove = { wm.removeViewImmediate(it) },
    )
    private var noticeOnly = false
    private val margin = Modifier.padding(DotoriTokens.OVERLAY_SCREEN_MARGIN_DP.dp)

    override fun card(event: GuideEffect.ShowCard, title: String?, choose: (GuideChoice) -> Unit) =
        show(false) { GuideCardView(event.card, choose, margin, title, resetKey = event.key) }

    override fun notice(line: GuideLine) = show(true) { GuideNotice(line, margin) }

    override fun explain(text: String) {
        show(false) {
            val tree = owner
            DotoriCard(
                title = stringResource(R.string.menu_help_title),
                body = text,
                modifier = margin,
            ) {
                SingleButton(stringResource(R.string.start_close), onClick = { if (owner === tree) hide() })
            }
        }
    }

    private fun show(brief: Boolean, content: @Composable () -> Unit): Boolean {
        hide()
        noticeOnly = brief
        val tree = CardOwner()
        owner = tree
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
            main.postDelayed({ if (owner === tree) hide() }, 4000L)
        }
        return added
    }

    override fun hide() {
        main.removeCallbacksAndMessages(null)
        window.current?.disposeComposition()
        window.hide()
        owner?.lifecycle?.currentState = Lifecycle.State.DESTROYED
        owner = null
    }

    override fun speak(event: GuideEffect.Speak) {
        val text = event.line?.let { service.resources.lineText(it) } ?: event.text
        if (!text.isNullOrBlank()) voice.play(text)
    }

    override fun stop() = voice.stop()
    override fun release() = voice.release()
}
