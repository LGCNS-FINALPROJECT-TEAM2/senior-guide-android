package kr.co.lgcns.dotori

import android.annotation.SuppressLint
import androidx.activity.ComponentActivity
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.ComposeView
import kr.co.lgcns.dotori.ui.connection.ConnectionLossCardView
import kr.co.lgcns.dotori.ui.theme.DotoriTheme
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import kr.co.lgcns.dotori.guide.wait.ConnectionChoice
import kr.co.lgcns.dotori.guide.wait.ConnectionEffect
import kr.co.lgcns.dotori.guide.wait.ConnectionPhase
import kr.co.lgcns.dotori.perception.privacy.SafeBaeminReader

/**
 * debug 전용 「배민 시험」 화면(3.4.2.1). 버튼을 누르면 배민을 앞으로 불러오고,
 * [BaeminTrial]이 시험 후보 하나를 강조한다. 결과는 짧은 알림으로 보인다. 접근성 서비스가 켜져 있어야 한다.
 */
class BaeminLabActivity : ComponentActivity() {
    private val handler = Handler(Looper.getMainLooper())
    private lateinit var log: TextView
    private lateinit var cardTitle: TextView
    private lateinit var cardButtons: LinearLayout
    private lateinit var remoteLog: TextView
    private var openCard: ConnectionEffect.Card? = null
    /** 실제 406 카드 화면(ConnectionLossCardView)으로 그릴 카드. 글자 크기별 캡처용(3.9.1.5). */
    private var composeCard by mutableStateOf<ConnectionEffect.Card?>(null)
    private var remoteCount = 0
    private var lastNote = ""

    /**
     * adb 시험용(debug 전용). 이 화면을 앞으로 부르지 않고 배민을 띄운 채로 강조 · 끊김 · 다시 해 보기를 낸다.
     * 화면을 오가면 강조 감시가 테두리를 지우기 때문에, 「강조가 떠 있을 때 끊김」은 이렇게만 볼 수 있다.
     * 예: adb shell am broadcast -a kr.co.lgcns.dotori.lab.BAEMIN -p kr.co.lgcns.dotori.debug --es do highlight
     */
    private val remote = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            val trial = trial() ?: return note("접근성 서비스가 꺼져 있어요.")
            when (val action = intent.getStringExtra("do")) {
                "highlight" -> note(trial.highlightNext(wideRowsOnly = true))
                "lose_guiding" -> applyRemote(trial.loseConnection(ConnectionPhase.GUIDING, canContinue = false))
                "lose_requesting" -> applyRemote(trial.loseConnection(ConnectionPhase.REQUESTING, canContinue = false))
                "lose_continue" -> applyRemote(trial.loseConnection(ConnectionPhase.GUIDING, canContinue = true))
                "restore" -> applyRemote(trial.restoreConnection())
                "try_again" -> {
                    val card = openCard ?: return note("열린 406 카드가 없어요.")
                    applyRemote(trial.chooseConnection(card.key, ConnectionChoice.TRY_AGAIN))
                }
                "hide" -> { trial.hide(); note("지움") }
                "clear_log" -> { remoteLog.text = ""; remoteCount = 0 }
                // 서비스 재생성 진단: 연결 · 해제 시각과 서비스 번호.
                "service_log" -> note((application as DebugGuideConfig).serviceLog())
                "clear_service_log" -> { (application as DebugGuideConfig).clearServiceLog(); note("서비스 기록 지움") }
                else -> note("모르는 명령: $action")
            }
            // am broadcast가 결과로 받아 적는다(배민 시험을 앞으로 부르지 않아도 결과를 본다).
            if (isOrderedBroadcast) resultData = lastNote
        }
    }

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
        // 3.4.2.3 406 시험: 배민에서 강조한 뒤 끊김을 만들고, 다른 메뉴를 연 뒤 「다시 해 보기」로 복구를 본다.
        root.addView(button("연결 끊김 · 요청 중 (3.4.2.3)") { loseLater(ConnectionPhase.REQUESTING, false) })
        root.addView(button("연결 끊김 · 안내 중 (3.4.2.3)") { loseLater(ConnectionPhase.GUIDING, false) })
        root.addView(button("끊김 · 계속 가능 (배너)") { loseLater(ConnectionPhase.GUIDING, true) })
        root.addView(button("연결 돌아옴 (배너일 때)") { restoreLater() })
        cardTitle = TextView(this).apply { textSize = 18f; setPadding(0, 32, 0, 8) }
        cardButtons = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        root.addView(cardTitle)
        root.addView(cardButtons)
        // 실제 406 카드 화면. 시험 화면의 단순 버튼과 같은 카드를 그린다.
        root.addView(ComposeView(this).apply {
            setContent {
                DotoriTheme {
                    composeCard?.let { card -> ConnectionLossCardView(card, onChoice = { key, choice -> chooseLater(key, choice) }) }
                }
            }
        })
        remoteLog = TextView(this).apply { textSize = 14f; setPadding(0, 32, 0, 0) }
        root.addView(remoteLog)
        setContentView(ScrollView(this).apply { addView(root) })
        registerRemote()
    }

    @SuppressLint("UnspecifiedRegisterReceiverFlag")
    private fun registerRemote() {
        val filter = IntentFilter(REMOTE_ACTION)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            registerReceiver(remote, filter, Context.RECEIVER_EXPORTED)
        } else {
            registerReceiver(remote, filter)
        }
    }

    private fun applyRemote(result: BaeminTrial.ConnectionResult) {
        updateCard(result)
        note(result.note)
        if (result.reread) note(requireNotNull(trial()).highlightNext(wideRowsOnly = true))
    }

    /** adb 명령 결과를 줄마다 남긴다(배민 시험을 나중에 앞으로 불러 한 번에 읽는다). */
    private fun note(text: String) {
        lastNote = stamp(text)
        remoteLog.append("원격 ${++remoteCount}: $lastNote\n")
    }

    private fun button(label: String, onClick: () -> Unit) = Button(this).apply {
        text = label
        textSize = 18f
        setOnClickListener { onClick() }
    }

    private fun trial(): BaeminTrial? = (application as? DebugGuideConfig)?.baeminTrial()

    /** 기록 끝에 시험기 번호를 붙인다. 번호가 바뀌면 그 사이 접근성 서비스가 다시 연결된 것이다. */
    private fun stamp(text: String): String {
        val app = application as? DebugGuideConfig
        return "$text [시험기 #${app?.baeminLabGeneration} · 서비스 ${app?.baeminLabServiceId}]"
    }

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
            log.text = stamp(result)
            Toast.makeText(applicationContext, result, Toast.LENGTH_SHORT).show()
        }, DELAY_MS)
    }

    private fun bringBaemin(): Boolean {
        val baemin = packageManager.getLaunchIntentForPackage(SafeBaeminReader.BAEMIN) ?: return false
        startActivity(baemin.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        return true
    }

    /** 배민을 앞으로 불러오고 2초 뒤 연결이 끊긴 것으로 친다. 카드는 이 화면에 보인다. */
    private fun loseLater(phase: ConnectionPhase, canContinue: Boolean) {
        handler.removeCallbacksAndMessages(null)
        val trial = trial() ?: run { log.text = "접근성 서비스가 꺼져 있어요."; return }
        if (!bringBaemin()) return
        handler.postDelayed({ show(trial.loseConnection(phase, canContinue)) }, DELAY_MS)
    }

    private fun restoreLater() {
        handler.removeCallbacksAndMessages(null)
        val trial = trial() ?: return
        if (!bringBaemin()) return
        handler.postDelayed({ show(trial.restoreConnection()) }, DELAY_MS)
    }

    private fun show(result: BaeminTrial.ConnectionResult) {
        log.text = stamp(result.note)
        Toast.makeText(applicationContext, result.note, Toast.LENGTH_SHORT).show()
        updateCard(result)
        if (result.reread) attempt(wideRowsOnly = true, left = RETRIES)
    }

    /**
     * 바뀐 것이 있을 때만 카드를 바꾼다. 같은 끊김 · 지난 카드 누름처럼 아무것도 바뀌지 않았으면
     * 떠 있던 카드와 버튼을 그대로 둔다(12/30 석주님 #105 리뷰).
     */
    private fun updateCard(result: BaeminTrial.ConnectionResult) {
        when {
            result.card != null -> showCard(result.card)
            result.closed -> showCard(null)
        }
    }

    private fun showCard(card: ConnectionEffect.Card?) {
        openCard = card
        composeCard = card
        cardButtons.removeAllViews()
        if (card == null) {
            cardTitle.text = ""
            return
        }
        cardTitle.text = listOfNotNull("406 · " + card.title, card.body).joinToString("\n")
        for (choice in listOf(card.secondary, card.primary)) {
            cardButtons.addView(button(label(choice)) { chooseLater(card.key, choice) })
        }
    }

    /** 「다시 해 보기」면 배민을 앞으로 불러와 지금 화면을 새로 읽고 다시 강조한다(이전 좌표는 쓰지 않는다). */
    private fun chooseLater(key: Int, choice: ConnectionChoice) {
        handler.removeCallbacksAndMessages(null)
        val trial = trial() ?: return
        // 카드는 결과를 보고 닫는다. 지난 카드 누름이 무시되면 지금 카드는 남는다.
        if (choice == ConnectionChoice.TRY_AGAIN && !bringBaemin()) return
        handler.postDelayed({ show(trial.chooseConnection(key, choice)) }, if (choice == ConnectionChoice.TRY_AGAIN) DELAY_MS else 0L)
    }

    private fun label(choice: ConnectionChoice) = when (choice) {
        ConnectionChoice.STOP_REQUEST -> "그만하기"
        ConnectionChoice.SPEAK_AGAIN -> "다시 말하기"
        ConnectionChoice.END_GUIDE -> "끝내기"
        ConnectionChoice.TRY_AGAIN -> "다시 해 보기"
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
        log.text = stamp(result)
        Toast.makeText(applicationContext, result, Toast.LENGTH_SHORT).show()
    }

    override fun onDestroy() {
        handler.removeCallbacksAndMessages(null)
        unregisterReceiver(remote)
        super.onDestroy()
    }

    private companion object {
        const val DELAY_MS = 2000L
        const val RETRY_MS = 1000L
        const val RETRIES = 5
        const val UNREAD = "배민 화면을 읽지 못했어요"
        const val REMOTE_ACTION = "kr.co.lgcns.dotori.lab.BAEMIN"
    }
}
