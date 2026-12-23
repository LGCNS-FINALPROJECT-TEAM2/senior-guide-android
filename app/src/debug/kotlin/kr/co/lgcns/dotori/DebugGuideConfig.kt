package kr.co.lgcns.dotori

import android.content.pm.PackageManager
import android.os.Handler
import android.os.Looper
import android.view.WindowManager
import androidx.compose.runtime.*
import kr.co.lgcns.dotori.data.remote.*
import kr.co.lgcns.dotori.guide.response.*
import kr.co.lgcns.dotori.guide.wait.*
import kr.co.lgcns.dotori.perception.privacy.PrivacyGuard
import kr.co.lgcns.dotori.perception.privacy.RailFrame

/** The developer supplies a matching HTTPS origin and credential together, for this process only. */
internal class DebugGuideConfig : DotoriApplication() {
    @Volatile private var current: GuideTransport.Connection? = null

    fun configure(base: String, token: String): Boolean {
        current = GuideTransport.Connection.create(base, token)
        return current != null
    }

    fun clear() { current = null }
    override fun connection() = current

    private val handler = Handler(Looper.getMainLooper())
    private val speech = DebugGuideSpeech(this, handler)
    private var session: GuideSession? = null
    private var awaitingHome = false
    private var message by mutableStateOf("")
    private var options by mutableStateOf(emptyList<String>())
    private var accepting by mutableStateOf(true)
    private var openRail by mutableStateOf(false)
    private var canRetry by mutableStateOf(false)

    @Suppress("DEPRECATION")
    private fun installed(name: String) = try {
        packageManager.getPackageInfo(name, 0).takeIf { it.applicationInfo?.enabled == true }
    } catch (_: PackageManager.NameNotFoundException) { null }

    private fun begin(base: String, token: String): Boolean {
        if (!configure(base, token)) {
            message = "HTTPS 주소와 시험 인증을 확인하세요."
            return false
        }
        session = GuideSession(
            requireNotNull(connection()), httpSender { handler.post(it) },
            RetryTimer { ms, callback ->
                val task = Runnable { callback() }
                handler.postDelayed(task, ms)
                Cancelable { handler.removeCallbacks(task) }
            },
            ::receive,
            failed = { error ->
                awaitingHome = false
                message = when {
                    error?.serverBusy == true ->
                        "서버가 바쁩니다. ${error.retryAfterSeconds ?: 10}초 뒤 다시 시도해 주세요."
                    error?.status == 401 || error?.status == 403 -> "인증이 거절됐습니다. 종료 후 새 인증으로 시작하세요."
                    else -> "통신 또는 응답 번호 확인 실패. 종료 후 다시 시작하세요."
                }
            },
            ended = { ok -> if (!ok && activeSource == null) {
                android.widget.Toast.makeText(this, "서버 종료 미확인", android.widget.Toast.LENGTH_SHORT).show()
            } },
            retryAvailable = { ready ->
                canRetry = ready
                if (ready) message = "같은 요청을 다시 보낼 수 있습니다."
            },
        )
        return true
    }

    fun submitGoal(text: String, type: GuideInput) {
        if (!accepting || activeSource == null) return
        val packages = supportedPackages.filterTo(mutableSetOf()) { installed(it) != null }
        if (session?.guideIntent(text, type, packages) == true) {
            accepting = false
            options = emptyList()
            message = "응답을 기다리고 있습니다."
        }
    }

    private fun receive(action: GuideAction, frame: RailFrame?) {
        awaitingHome = false
        if (action is GuideAction.Notify) {
            openRail = false
            val owner = session ?: return
            message = action.messages.joinToString("\n")
            speech.read(message) {
                if (owner !== session || activeSource == null) return@read
                // Never launch the app again or send the frame from before the user's answer.
                awaitingHome = true
                readCurrentHome()?.let(::onHomeReady)
            }
            return
        }
        if (GuideResponseInterpreter.consentRevoked(action)) {
            closeGuide()
            android.widget.Toast.makeText(this, "외부 AI 동의가 철회되어 안내를 종료했습니다.", android.widget.Toast.LENGTH_SHORT).show()
            return
        }
        message = when {
            action is GuideAction.Ask -> {
                options = action.ask.options
                accepting = true
                action.ask.text
            }
            action is GuideAction.OpenApp && action.packageName == PrivacyGuard.RAIL -> {
                openRail = true
                "코레일톡을 열어 첫 화면을 확인하세요."
            }
            action is GuideAction.Highlight && action.tapPolicy == TapPolicy.GUIDE && frame != null -> {
                val service = guideService ?: return
                val border = DebugBorder(service)
                var visible = false
                showCurrentHighlight(action.target, frame, {
                    visible = border.show(it.bounds)
                }, border::hide)
                if (visible) "첫 안내 위치를 확인했습니다." else "현재 화면에서 위치를 확인할 수 없습니다."
            }
            action is GuideAction.Done -> {
                session?.guideEnd(!action.userCancelled)
                "안내가 끝났습니다."
            }
            else -> "이 응답에서는 강조하지 않습니다. 안내를 종료하세요."
        }
    }

    override fun onScreenInvalidated() {
        session?.screenChanged()
    }

    override fun onHomeReady(frame: RailFrame) {
        if (!awaitingHome) return
        val service = guideService ?: return
        val info = installed(PrivacyGuard.RAIL) ?: return
        val bounds = service.getSystemService(WindowManager::class.java).currentWindowMetrics.bounds
        val env = RailEnvironment(info.versionName.orEmpty(), info.longVersionCode,
            service.resources.configuration.fontScale, bounds.width(), bounds.height())
        message = if (session?.guideNext(frame, env) == true) "첫 화면 응답 대기 중" else "화면 정보 확인 실패"
    }

    @Composable
    override fun GuideControls() {
        GuidePanel(message, accepting, options, openRail, ::closeGuide,
            retry = if (canRetry) ({
                if (session?.retryBusy() == true) message = "응답을 기다리고 있습니다."
            }) else null,
            send = { base, token, text, type ->
                if (session != null || begin(base, token)) submitGoal(text, type)
            },
            launch = {
                val intent = packageManager.getLaunchIntentForPackage(PrivacyGuard.RAIL)
                if (intent == null) message = "코레일톡 설치 상태를 확인하세요."
                else {
                    openRail = false
                    awaitingHome = true
                    startActivity(intent.addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK))
                }
            })
    }

    override fun closeGuide() {
        speech.cancel()
        awaitingHome = false
        canRetry = false
        session?.guideEnd()
        session = null
        clear()
        message = ""
        options = emptyList()
        accepting = true
        openRail = false
        super.closeGuide()
    }
}
