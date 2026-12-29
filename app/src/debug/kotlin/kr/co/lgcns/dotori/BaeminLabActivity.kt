package kr.co.lgcns.dotori

import android.app.Activity
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast

/**
 * debug 전용 「배민 시험」 화면(3.4.2.1). 버튼을 누르면 이 화면을 뒤로 보내고, 배민이 앞에 오면
 * [BaeminTrial]이 시험 후보 하나를 강조한다. 결과는 짧은 알림으로 보인다. 접근성 서비스가 켜져 있어야 한다.
 */
class BaeminLabActivity : Activity() {
    private val handler = Handler(Looper.getMainLooper())
    private lateinit var log: TextView

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(48, 48, 48, 48)
        }
        log = TextView(this).apply {
            textSize = 18f
            text = "배민을 열어 둔 뒤 버튼을 누르세요. 1.5초 뒤 배민 화면의 후보 하나를 강조합니다."
        }
        root.addView(log)
        root.addView(button("다음 후보 강조") { highlightLater() })
        root.addView(button("강조 지우기") { trial()?.hide(); log.text = "지웠어요." })
        setContentView(root)
    }

    private fun button(label: String, onClick: () -> Unit) = Button(this).apply {
        text = label
        textSize = 18f
        setOnClickListener { onClick() }
    }

    private fun trial(): BaeminTrial? = (application as? DebugGuideConfig)?.baeminTrial()

    private fun highlightLater() {
        val trial = trial() ?: run {
            log.text = "접근성 서비스가 꺼져 있어요. 도토리 접근성을 켜고 다시 해 주세요."
            return
        }
        moveTaskToBack(true)
        handler.postDelayed({
            val result = trial.highlightNext()
            log.text = result
            Toast.makeText(applicationContext, result, Toast.LENGTH_SHORT).show()
        }, DELAY_MS)
    }

    override fun onDestroy() {
        handler.removeCallbacksAndMessages(null)
        super.onDestroy()
    }

    private companion object {
        const val DELAY_MS = 1500L
    }
}
