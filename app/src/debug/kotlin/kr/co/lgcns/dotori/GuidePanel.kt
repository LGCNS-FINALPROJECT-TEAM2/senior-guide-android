package kr.co.lgcns.dotori

import android.accessibilityservice.AccessibilityService
import android.graphics.PixelFormat
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import android.view.WindowManager.LayoutParams
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.*
import kr.co.lgcns.dotori.data.remote.GuideInput
import kr.co.lgcns.dotori.perception.bounds.PixelBox

@Composable
internal fun GuidePanel(
    message: String, accepting: Boolean, options: List<String>, openRail: Boolean,
    close: () -> Unit, retry: (() -> Unit)?, send: (String, String, String, GuideInput) -> Unit, launch: () -> Unit,
) {
    var base by remember { mutableStateOf("") }
    var token by remember { mutableStateOf("") }
    var input by remember { mutableStateOf("") }
    var started by remember { mutableStateOf(false) }
    Dialog(close, DialogProperties(securePolicy = SecureFlagPolicy.SecureOn, dismissOnClickOutside = false)) {
        Surface {
            Column(Modifier.verticalScroll(rememberScrollState()).padding(16.dp)) {
                Text("일반 Debug · 첫 화면 안내")
                Text(message)
                if (accepting) {
                    if (!started) {
                        OutlinedTextField(base, { base = it }, singleLine = true, label = { Text("HTTPS 주소") })
                        OutlinedTextField(token, { token = it }, singleLine = true,
                            visualTransformation = PasswordVisualTransformation(), label = { Text("시험 인증") })
                    }
                    for (option in options) {
                        Button({ send("", "", option, GuideInput.BUTTON) }) { Text(option) }
                    }
                    OutlinedTextField(input, { input = it }, label = { Text("요청 또는 추가 답변") })
                    Button({
                        send(base, token, input.trim(), GuideInput.TEXT)
                        token = ""
                        input = ""
                    }, enabled = input.isNotBlank() && input.trim().length <= 500) { Text("전송") }
                } else {
                    LaunchedEffect(Unit) { started = true }
                }
                if (openRail) Button(launch) { Text("코레일톡 열기") }
                if (retry != null) Button(retry) { Text("다시 시도") }
                TextButton(close) { Text("안내 종료") }
            }
        }
    }
}

/** Debug-only renderer until the shared overlay is integrated. Never handles taps. */
internal class DebugBorder(private val service: AccessibilityService) {
    private val manager = service.getSystemService(WindowManager::class.java)
    private val view = View(service).apply {
        importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
        background = GradientDrawable().apply {
            setStroke((3 * resources.displayMetrics.density).toInt(), 0xff00735e.toInt())
        }
    }

    // Read only this overlay's own node, never an event source or another app's tree.
    val windowId: Int?
        get() = if (view.isAttachedToWindow) view.createAccessibilityNodeInfo()?.windowId else null

    // Accessibility bounds are physical pixels from the left edge, even in RTL locales.
    @android.annotation.SuppressLint("RtlHardcoded")
    fun show(box: PixelBox): Boolean {
        val params = LayoutParams(box.right - box.left, box.bottom - box.top,
            LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            LayoutParams.FLAG_NOT_TOUCHABLE or LayoutParams.FLAG_NOT_FOCUSABLE or
                LayoutParams.FLAG_LAYOUT_IN_SCREEN, PixelFormat.TRANSLUCENT).apply {
            gravity = Gravity.TOP or Gravity.LEFT
            x = box.left
            y = box.top
            fitInsetsTypes = 0
        }
        return try {
            manager.addView(view, params)
            true
        } catch (_: WindowManager.BadTokenException) { false }
    }

    fun hide() {
        if (view.parent != null) manager.removeViewImmediate(view)
    }
}
