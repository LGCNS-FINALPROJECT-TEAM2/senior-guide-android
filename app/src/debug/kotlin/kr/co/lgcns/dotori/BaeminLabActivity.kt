package kr.co.lgcns.dotori

import android.app.Activity
import android.content.Intent
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import kr.co.lgcns.dotori.perception.privacy.SafeBaeminReader

/**
 * debug 전용 「배민 시험」 화면(3.4.2.1). 버튼을 누르면 배민을 앞으로 불러오고,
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
            text = "배민을 열어 둔 뒤 버튼을 누르세요. 2초 뒤 배민 화면의 후보 하나를 강조합니다."
        }
        root.addView(log)
        root.addView(button("다음 후보 강조") { highlightLater(wideRowsOnly = false) })
        root.addView(button("다음 가게 · 메뉴 줄 강조") { highlightLater(wideRowsOnly = true) })
        root.addView(button("대기로 바꾸기 (3.4.2.2)") { switchLater(direct = false) })
        root.addView(button("직접 선택(402)으로 바꾸기 (3.4.2.2)") { switchLater(direct = true) })
        root.addView(button("강조 지우기") {
            // 예약된 강조 재시도까지 지운다. 대기 시간이 지나도 다시 그리지 않는다.
            handler.removeCallbacksAndMessages(null)
            trial()?.hide()
            log.text = "지웠어요. 예약된 재시도도 취소했어요."
        })
        setContentView(root)
    }

    private fun button(label: String, onClick: () -> Unit) = Button(this).apply {
        text = label
        textSize = 18f
        setOnClickListener { onClick() }
    }

    private fun trial(): BaeminTrial? = (application as? DebugGuideConfig)?.baeminTrial()

    private fun highlightLater(wideRowsOnly: Boolean) {
        handler.removeCallbacksAndMessages(null)
        if (trial() == null) {
            log.text = "접근성 서비스가 꺼져 있어요. 도토리 접근성을 켜고 다시 해 주세요."
            return
        }
        // 이 화면을 뒤로 보내면 런처가 앞에 온다. 배민을 직접 앞으로 불러온다(하던 화면 그대로 돌아간다).
        val baemin = packageManager.getLaunchIntentForPackage(SafeBaeminReader.BAEMIN) ?: run {
            log.text = "배민이 설치돼 있지 않아요."
            return
        }
        startActivity(baemin.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        handler.postDelayed({ attempt(wideRowsOnly, RETRIES) }, DELAY_MS)
    }

    /** 지금 강조를 둔 채 배민을 앞으로 불러오고, 2초 뒤 대기 · 402로 바꾼다. */
    private fun switchLater(direct: Boolean) {
        handler.removeCallbacksAndMessages(null)
        if (trial() == null) {
            log.text = "접근성 서비스가 꺼져 있어요. 도토리 접근성을 켜고 다시 해 주세요."
            return
        }
        val baemin = packageManager.getLaunchIntentForPackage(SafeBaeminReader.BAEMIN) ?: return
        startActivity(baemin.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        handler.postDelayed({
            val trial = trial() ?: run {
                log.text = "접근성 서비스가 꺼져 있어요. 도토리 접근성을 켜고 다시 해 주세요."
                return@postDelayed
            }
            val result = trial.switchTo(direct)
            log.text = result
            Toast.makeText(applicationContext, result, Toast.LENGTH_SHORT).show()
        }, DELAY_MS)
    }

    /** 배민을 연 직후에는 접근성 창 정보가 늦게 바뀔 수 있어 읽기 실패면 1초 간격으로 다시 읽는다. */
    private fun attempt(wideRowsOnly: Boolean, left: Int) {
        val trial = trial() ?: run {
            log.text = "접근성 서비스가 꺼져 있어요. 도토리 접근성을 켜고 다시 해 주세요."
            return
        }
        val result = trial.highlightNext(wideRowsOnly)
        if (result.startsWith(UNREAD) && left > 0) {
            handler.postDelayed({ attempt(wideRowsOnly, left - 1) }, RETRY_MS)
            return
        }
        log.text = result
        Toast.makeText(applicationContext, result, Toast.LENGTH_SHORT).show()
    }

    override fun onDestroy() {
        handler.removeCallbacksAndMessages(null)
        super.onDestroy()
    }

    private companion object {
        const val DELAY_MS = 2000L
        const val RETRY_MS = 1000L
        const val RETRIES = 5
        const val UNREAD = "배민 화면을 읽지 못했어요"
    }
}
