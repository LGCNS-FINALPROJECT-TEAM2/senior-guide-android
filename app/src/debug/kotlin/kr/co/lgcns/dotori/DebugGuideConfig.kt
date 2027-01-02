package kr.co.lgcns.dotori

import android.content.pm.PackageManager
import android.net.ConnectivityManager
import android.net.Network
import kr.co.lgcns.dotori.guide.start.*
import kr.co.lgcns.dotori.guide.baemin.BaeminGuideFlow
import kr.co.lgcns.dotori.guide.engine.GuideTurn
import kr.co.lgcns.dotori.guide.input.InputMode
import kr.co.lgcns.dotori.perception.DotoriAccessibilityService
import kr.co.lgcns.dotori.perception.bounds.PixelBox
import kr.co.lgcns.dotori.perception.resolver.RailTargets
import kr.co.lgcns.dotori.interaction.overlay.Box
import kr.co.lgcns.dotori.interaction.overlay.HighlightOverlay
import kr.co.lgcns.dotori.perception.privacy.SafeBaeminReader
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import android.os.Handler
import android.os.SystemClock
import android.os.Looper
import android.view.WindowManager
import androidx.compose.runtime.*
import kr.co.lgcns.dotori.data.remote.*
import kr.co.lgcns.dotori.data.route.AppSupport
import kr.co.lgcns.dotori.data.route.ConnectomeLoad
import kr.co.lgcns.dotori.data.route.ConnectomeLoader
import kr.co.lgcns.dotori.guide.menu.GuideEffect
import kr.co.lgcns.dotori.guide.menu.Protected
import kr.co.lgcns.dotori.guide.menu.ScrollDirection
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
    private val timer = RetryTimer { ms, callback ->
        val task = Runnable { callback() }
        handler.postDelayed(task, ms)
        Cancelable { handler.removeCallbacks(task) }
    }
    private val speech = DebugGuideSpeech(this, handler).let { GuideSpeech(it::read, it::cancel) }
    private var speakingAgain = false
    private val connectivity by lazy { getSystemService(ConnectivityManager::class.java) }
    private var localNetworkCallback: ConnectivityManager.NetworkCallback? = null
    private var offlineBanner: OfflineGuideBanner? = null
    private var offlineAnnounced = false

    private fun watchLocalNetwork() {
        if (localNetworkCallback != null) return
        val manager = connectivity ?: return
        val callback = object : ConnectivityManager.NetworkCallback() {
            override fun onAvailable(network: Network) = refresh()
            override fun onLost(network: Network) = refresh()
            private fun refresh() {
                handler.post { if (localNetworkCallback === this) updateOfflineBanner() }
            }
        }
        manager.registerDefaultNetworkCallback(callback)
        localNetworkCallback = callback
    }

    private fun updateOfflineBanner() {
        val service = guideService as? DotoriAccessibilityService
        val areas = display?.offlineGuideAreas
        val offline = connectivity?.let { it.activeNetwork == null } == true
        if (!offline) offlineAnnounced = false
        if (service == null || areas == null || !offline || !canReadScreen || protecting ||
            railReader?.localGuide != true || menu?.canGuide == false || lossCard != null ||
            session?.isProtected == true || railReader?.currentWindow() == null
        ) {
            offlineBanner?.hide()
            return
        }
        val banner = offlineBanner ?: OfflineGuideBanner(service).also { offlineBanner = it }
        if (banner.show(areas) && !offlineAnnounced && soundOn) {
            offlineAnnounced = true
            speech.read(ConnectionLossFlow.BANNER) {}
        }
    }
    private var session: GuideSession? = null
    override var baeminTestClicks: BaeminTestClicks? = null
        private set
    private var booking: BookingCoordinator? = null
    private val refreshBooking = Runnable { booking?.refresh() }
    override val bookingWindow: Int? get() = booking?.window

    private fun startBooking() {
        if (booking != null) return
        val active = session ?: return
        val slots = active.bookingSlots ?: return
        val service = guideService as? DotoriAccessibilityService ?: return
        val reader = railReader ?: return
        val map = ConnectomeLoader.loadInstalled(this, "connectome/ok01-korail-map_v6.json",
            PrivacyGuard.RAIL) as? ConnectomeLoad.Ready ?: return
        val info = installed(PrivacyGuard.RAIL) ?: return
        val overlay = BookingOverlay(service, speech) { soundOn && menu?.canGuide == true }
        val coordinator = BookingCoordinator(map.map, { reader.readBooking(overlay.currentWindowId()) }, {
            val bounds = service.getSystemService(WindowManager::class.java).currentWindowMetrics.bounds
            RailEnvironment(info.versionName.orEmpty(), info.longVersionCode,
                service.resources.configuration.fontScale, bounds.width(), bounds.height())
        }, overlay, settleCardWindow = true)
        if (!coordinator.attach(active, slots)) return
        booking = coordinator
        coordinator.refresh()
    }

    override fun suspendBooking() {
        handler.removeCallbacks(refreshBooking)
        booking?.invalidate()
    }

    override fun bookingEvent(owner: CharSequence?, window: Int) {
        val current = booking ?: return
        if (menu?.canGuide == false) return
        // A card can trigger a window event without changing the active rail screen.
        val activeWindow = railReader?.currentWindow() ?: return suspendBooking()
        handler.removeCallbacks(refreshBooking)
        if (current.window != activeWindow) current.invalidate()
        handler.postDelayed(refreshBooking, 80L)
    }
    private var cards = StartCardFlow()
    private var display: RailDisplay? = null
    private var baeminLab: BaeminTrial? = null
    private var baeminLabService: DotoriAccessibilityService? = null

    /** 시험기를 새로 만든 횟수. 접근성 서비스가 다시 연결될 때만 늘어야 한다(진단용). */
    var baeminLabGeneration = 0
        private set

    /** 시험기에 붙인 접근성 서비스 객체 번호(진단용). 바뀌면 서비스 객체가 새로 만들어진 것이다. */
    val baeminLabServiceId: Int? get() = baeminLabService?.let(System::identityHashCode)

    /** 접근성 서비스 연결 · 해제 기록(최근 40건). 「배민 시험」 adb 명령 service_log로 읽는다. */
    private val lifecycle = ArrayDeque<String>()

    override fun serviceLifecycle(event: String, service: Any) {
        val time = java.text.SimpleDateFormat("HH:mm:ss.SSS", java.util.Locale.ROOT).format(java.util.Date())
        lifecycle.addLast("$time $event 서비스 ${System.identityHashCode(service)}")
        while (lifecycle.size > 40) lifecycle.removeFirst()
    }

    fun serviceLog(): String = lifecycle.joinToString(" | ").ifEmpty { "기록 없음" }

    fun clearServiceLog() = lifecycle.clear()

    /** 406 시험 상태. 시험기를 새로 만들어도 이어 간다. */
    private val baeminConnection = kr.co.lgcns.dotori.guide.wait.ConnectionLossFlow(soundOn = { false })

    /** debug 「배민 시험」(3.4.2.1)이 쓰는 강조 시험기. 접근성 서비스가 없으면 null. */
    fun baeminTrial(): BaeminTrial? {
        val service = guideService as? DotoriAccessibilityService
        // 접근성을 껐다 켜면 서비스 객체가 바뀐다. 예전 서비스로 만든 시험 객체는 화면을 읽지도 그리지도 못하니 새로 만든다.
        if (baeminLabService === service) return baeminLab
        runCatching { baeminLab?.hide() }
        baeminLabService = service
        baeminLab = service?.let { BaeminTrial(it, baeminConnection) }
        if (baeminLab != null) baeminLabGeneration++
        return baeminLab
    }
    private fun renderer(): RailDisplay? {
        val service = guideService as? DotoriAccessibilityService ?: return null
        return display ?: RailDisplay(service, speech, { menu }, { soundOn }).also { display = it }
    }
    private var baemin: BaeminGuide? = null
    private var baeminDisplay: BaeminDisplay? = null
    private val baeminGoal: Boolean
        get() = (session?.currentGoal?.get("package") as? JsonPrimitive)?.contentOrNull == SafeBaeminReader.BAEMIN
    private var useMap by mutableStateOf(false)
    private var reportScroll by mutableStateOf(false)
    private var armed: RailFrame? = null
    private val launchCheck = Runnable {
        if (useMap) stable(railReader?.readScreen()) else firstHome.checkCurrent()
    }
    private val firstHome: FirstHomeRequest = FirstHomeRequest(::readCurrentHome, ::railEnvironment, timer) { frame, env ->
        cards.targetAppShown()
        if (!cards.isConfirmed) return@FirstHomeRequest false
        val sent = session?.guideNext(frame, env) == true
        if (sent) openRail = false
        message = if (sent) "첫 화면 응답 대기 중" else "화면 정보 확인 실패"
        sent
    }
    private var message by mutableStateOf("")
    private var options by mutableStateOf(emptyList<String>())
    private var accepting by mutableStateOf(true)
    private var buttonsOnly by mutableStateOf(false)
    private var ending = false
    private var openRail by mutableStateOf(false)
    private var cardValues by mutableStateOf<String?>(null)
    private var canRetry by mutableStateOf(false)

    /** 서버 시험 경로의 406(3.4.2.3). 실제 인터넷 단절로 요청이 실패했을 때만 연다. */
    private val serverLoss = kr.co.lgcns.dotori.guide.wait.ConnectionLossFlow { soundOn }
    private var lossCard by mutableStateOf<kr.co.lgcns.dotori.guide.wait.ConnectionEffect.Card?>(null)

    @Suppress("DEPRECATION")
    private fun installed(name: String) = try {
        packageManager.getPackageInfo(name, 0).takeIf { it.applicationInfo?.enabled == true }
    } catch (_: PackageManager.NameNotFoundException) { null }

    private fun begin(base: String, token: String, recordTestClicks: Boolean): Boolean {
        if (!configure(base, token)) {
            message = "HTTPS 주소와 시험 인증을 확인하세요."
            return false
        }
        baeminTestClicks = baeminTestClickRecorder(token, recordTestClicks) { android.util.Log.i("BaeminTestClick", it) }
        session = GuideSession(
            requireNotNull(connection()),
            httpSender({ path, status, trace -> trial(BaeminTrialLog.response(path, status, trace)) }) { handler.post(it) },
            timer,
            ::receive,
            scrollReportsEnabled = reportScroll && !useMap,
            onWait = {
                setGuideWaiting(true)
                // 배민 안내 요청이면 이전 테두리를 지우고 대기 안내를 보인다. 코레일톡 대기 처리는 그대로 둔다.
                val guide = baemin
                if (guide != null) guide.waiting() else display?.presenter?.waiting()
                message = "서버 응답을 기다리고 있습니다."
            },
            failed = { error ->
                setGuideWaiting(false)
                resetHome()
                baemin?.halt()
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
            defaultNetworkUnavailable = {
                connectivity?.let { it.activeNetwork == null } == true
            },
            connectionLost = ::onConnectionLost,
            retryAvailable = { ready ->
                canRetry = ready
                if (ready) message = if (baemin != null) "다시 시도를 누르고 배민으로 돌아가면 안내를 계속합니다."
                else if (session?.needsFreshHome == true)
                    "화면이 바뀌었습니다. 다시 시도를 누르면 코레일톡 홈을 새로 확인합니다."
                else "같은 요청을 다시 보낼 수 있습니다."
            },
            testClicks = baeminTestClicks,
        )
        return true
    }

    override fun submitGoal(text: String, mode: InputMode): Boolean {
        if (!super.submitGoal(text, mode)) return false
        if (speakingAgain) {
            speakingAgain = false
            submitGoal(text, GuideInput.valueOf(mode.name))
        }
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
        if (action is GuideAction.Stop && action.reason == "SENSITIVE_SCREEN") {
            val active = session ?: return
            active.protectScreen(frame?.window ?: bookingWindow ?: railReader?.currentWindow() ?: trackedRailWindow)
            if (active.isProtected) showProtection(railReader?.protectionKind() ?: when (action.sensitiveKind) {
                "PAYMENT", "TRANSFER" -> Protected.PAYMENT
                else -> Protected.LOGIN
            })
            return
        }
        resetHome()
        buttonsOnly = false
        setGuideWaiting(false)
        armed = null
        railReader?.localGuide = false
        offlineBanner?.hide()
        display?.hide()
        baemin?.stop()
        menu?.invalidateHighlight()
        if (action !is GuideAction.Scroll) menu?.stopDirection()
        if (action is GuideAction.Notify) {
            openRail = false
            val owner = session ?: return
            message = action.messages.joinToString("\n")
            speech.read(message) {
                if (owner !== session || activeSource == null) return@read
                // 이미 고른 한도 질문은 버튼을 다시 열지 않는다. 알림과 「안내 종료」만 남는다.
                if (owner.pickOptions?.isEmpty() == true) return@read
                // Never launch the app again or send the frame from before the user's answer.
                val question = owner.pendingQuestion
                if (question != null) {
                    receive(question, null)
                } else if (owner.currentGoal == null && !cards.isConfirmed) {
                    accepting = true
                    message = "요청 내용을 다시 말씀해 주세요."
                } else if (baeminGoal) {
                    val guide = baemin
                    if (cards.isConfirmed && guide != null) {
                        message = "배민으로 돌아가면 안내를 계속합니다."
                        guide.start(fresh = true)
                    } else checkOtherApp()
                } else if (cards.isConfirmed && !useMap) {
                    message = "코레일톡으로 돌아가면 안내를 계속합니다."
                    firstHome.start()
                } else offerStart()
            }
            return
        }
        if (GuideResponseInterpreter.consentRevoked(action)) {
            closeGuide()
            android.widget.Toast.makeText(this, "외부 AI 동의가 철회되어 안내를 종료했습니다.", android.widget.Toast.LENGTH_SHORT).show()
            return
        }
        if (kr.co.lgcns.dotori.guide.input.AnswerPrompt.endsRequest(action)) {
            endUnclear((action as? GuideAction.Stop)?.say)
            return
        }
        if (action is GuideAction.OpenApp && action.packageName == PrivacyGuard.RAIL) {
            closeBaemin()
            offerStart()
            return
        }
        if (action is GuideAction.OpenApp && checkOtherApp()) return
        message = when {
            action is GuideAction.Ask -> {
                if (frame != null) guideService?.let { MainActivity.openFromTori(it) }
                val prompt = kr.co.lgcns.dotori.guide.input.AnswerPrompt.from(action, null) ?: return
                options = prompt.options
                buttonsOnly = prompt.limitReached
                accepting = true
                prompt.question.also { speech.read(it) {} }
            }
            action is GuideAction.Highlight && action.tapPolicy == TapPolicy.GUIDE && frame != null -> {
                val view = renderer() ?: return
                val presenter = view.presenter
                val line = action.say ?: action.sub ?: "표시된 버튼을 눌러 주세요."
                var visible = false
                showCurrentHighlight(action.target, frame, {
                    val swap = currentSwapBounds.map { box -> box.area() }
                    val boxes = latestHome?.buttons.orEmpty().values.map { (l, t, r, b) ->
                        Box(l.toFloat(), t.toFloat(), r.toFloat(), b.toFloat())
                    }
                    val area = it.bounds.area()
                    val step = "home-" + action.target.idx
                    if (menu?.canGuide != false) {
                        visible = presenter.show(step, area, line, (boxes - area) + swap, boxes + swap)
                        if (visible) menu?.stepChanged(step, line)
                    }
                }, view::hide)
                if (visible) startBooking()
                if (visible) "첫 안내 위치를 확인했습니다." else "현재 화면에서 위치를 확인할 수 없습니다."
            }
            action is GuideAction.PickByUser && frame != null -> {
                val line = action.say ?: "직접 골라 주세요."
                val view = renderer() ?: return
                val boxes = frame.buttons.values.map { (l, t, r, b) ->
                    Box(l.toFloat(), t.toFloat(), r.toFloat(), b.toFloat())
                }
                showCurrentBubble(frame, {
                    if (menu?.canGuide != false && view.presenter.showBubble("direct", line, boxes)) {
                        menu?.stepChanged("direct", line)
                    }
                }, view::hide)
                line
            }
            action is GuideAction.Scroll && frame != null -> {
                val line = action.say ?: if (action.forward) "아래로 스크롤해 주세요." else "위로 스크롤해 주세요."
                val activeMenu = menu ?: return
                val boxes = frame.buttons.values.map { (l, t, r, b) -> Box(l.toFloat(), t.toFloat(), r.toFloat(), b.toFloat()) }
                var shown = false
                showCurrentBubble(frame, {
                    val direction = if (action.forward) ScrollDirection.DOWN else ScrollDirection.UP
                    shown = activeMenu.scroll("scroll-${frame.window}", line, direction,
                        boxes + currentSwapBounds.map { it.area() })
                }, activeMenu::invalidateHighlight)
                session?.let { active ->
                    active.scrollTurn?.let { turn ->
                        if (shown) armed = frame else active.cancelScroll(turn)
                    }
                }
                line
            }
            action is GuideAction.Stop -> (action.say ?: "안내를 멈췄습니다.").also { speech.read(it) {} }
            action is GuideAction.Done -> {
                session?.guideEnd(!action.userCancelled)
                (action.say ?: "안내가 끝났습니다.").also { speech.read(it) {} }
            }
            else -> "이 응답에서는 강조하지 않습니다. 안내를 종료하세요."
        }
    }

    /** 후보도 없이 되묻기 한도에 닿았다. 알린 뒤 입력을 다시 열지 않고 처음 화면으로 돌아간다. */
    private fun endUnclear(say: String?) {
        val owner = session ?: return
        ending = true
        accepting = false
        options = emptyList()
        openRail = false
        message = say ?: getString(R.string.answer_limit_end)
        // 이미 열려 있던 메뉴도 닫는다.
        menu?.stepChanged("limit-end", message)
        val shownAt = android.os.SystemClock.uptimeMillis()
        speech.read(message) {
            // 음성이 없는 폰에서도 문장을 읽을 시간은 남긴다.
            val left = (END_NOTICE_MS - (android.os.SystemClock.uptimeMillis() - shownAt)).coerceAtLeast(0)
            handler.postDelayed({ if (owner === session) closeGuide() }, left)
        }
    }

    /** 커넥톰이 없는 앱은 지원 상태부터 묻는다. 안내할 수 있는 배민이면 시작 카드를 띄운다. */
    private fun checkOtherApp(): Boolean {
        val owner = session ?: return false
        val before = message
        message = "확인해 볼게요."
        val asked = owner.checkSupport { support ->
            if (owner !== session || activeSource == null) return@checkSupport
            when (support) {
                is AppSupport.Refused -> {
                    message = support.say
                    speech.read(support.say) { if (owner === session && activeSource != null) closeGuide() }
                }
                AppSupport.Learning -> if (baeminGoal) offerBaemin()
                    else message = "안내할 수 있는 앱입니다. 화면 읽기는 아직 연결하지 않았습니다."
                AppSupport.Supported -> message = "커넥톰이 있는 앱입니다. 이 폰에는 아직 커넥톰이 없습니다."
                AppSupport.Hold -> message = "안내할 수 있는 앱인지 확인하지 못했습니다. 종료 후 다시 시작하세요."
            }
        }
        if (!asked) message = before
        return asked
    }

    private fun offerBaemin() {
        cardValues = null
        val service = guideService as? DotoriAccessibilityService
        // 「익히는 중」은 첫 안내에서 한 번 알리므로 카드에는 다시 보이지 않는다.
        cards.begin(service?.currentBaeminWindow() != null, false,
            if (installed(SafeBaeminReader.BAEMIN) == null) AppInstall.NOT_INSTALLED else AppInstall.INSTALLED)
        openRail = true
        message = "요청 내용을 확인해 주세요."
    }

    private fun trial(line: String) {
        android.util.Log.i(BaeminTrialLog.TAG, line)
    }

    /** 목표의 값들. 시험 기록에서 추천어에 들어 있는지만 견주고 남기지 않는다. */
    private fun wantedNames(): List<String> {
        fun texts(value: JsonElement?): List<String> = when (value) {
            is JsonObject -> value.values.flatMap(::texts)
            is JsonArray -> value.flatMap(::texts)
            is JsonPrimitive -> listOfNotNull(value.contentOrNull)
            null -> emptyList()
        }
        return texts(session?.currentGoal?.get("slots"))
    }

    private fun createBaemin(): BaeminGuide? {
        val service = guideService as? DotoriAccessibilityService ?: return null
        val view = BaeminDisplay(
            HighlightOverlay(service, service.getSystemService(WindowManager::class.java), service::avoid,
                allowInteriorGap = true, measureNavigationBar = true),
            speech, getString(R.string.start_learning),
        ) { soundOn && menu?.canGuide == true }
        service.forgetBaeminPlaces()
        val source = object : BaeminSource {
            override fun read(snapshotId: String): MaplessScreen? {
                val screen = service.readBaeminScreen(snapshotId)
                if (screen == null) {
                    trial("못읽음 ${service.baeminReadResult}")
                    return null
                }
                val window = service.baeminWindow ?: return null
                return screen.toMapless(SafeBaeminReader.BAEMIN, window)
            }
            override fun window() = service.currentBaeminWindow()
            override fun unchanged(snapshotId: String, compareCovers: Boolean) =
                service.baeminUnchanged(snapshotId, compareCovers).also {
                    if (!it) trial("배치바뀜 ${service.baeminReadResult}")
                }
            override fun locate(target: C1Target, snapshotId: String) = service.resolveBaeminTarget(target, snapshotId).also {
                trial("${BaeminTrialLog.position(it)} 위에있는창=${service.baeminCovers}")
            }
        }
        val output = object : BaeminOutput {
            private var notices = 0
            override val ready get() = menu?.canGuide != false
            override fun ask(screen: MaplessScreen, answer: (MaplessAnswer) -> Unit): Boolean {
                cards.targetAppShown()
                if (!cards.isConfirmed) return false
                val env = environment(SafeBaeminReader.BAEMIN) ?: return false
                val sent = session?.guideNextWithoutMap(screen, env) {
                    setGuideWaiting(false)
                    trial(BaeminTrialLog.answer(it.action))
                    answer(it)
                } == true
                trial(if (sent) BaeminTrialLog.screen(screen, wantedNames())
                    else "보내지못함 화면=${if (screen.payload(env.screenW, env.screenH) == null) "형식안맞음" else "정상"}")
                return sent
            }
            override fun cancelRequest() {
                setGuideWaiting(false)
                session?.screenChanged()
            }
            override fun show(step: String, line: String, target: PixelBox?, avoid: List<PixelBox>) {
                view.show(step, line, target, avoid)
                menu?.stepChanged(step, line)
                message = line
            }
            override fun firstLearning() = view.announceLearning()
            override fun hide() = view.hide()
            override fun other(action: GuideAction) = finishBaemin(action)
            override val canNotify get() = cards.isConfirmed && service.currentBaeminWindow() != null
            override fun notice(value: BaeminNotice) {
                trial("멈춤 $value")
                // 뒤로 가기와 검색칸이 있는 위쪽을 비켜 아래에 둔다.
                val screen = service.getSystemService(WindowManager::class.java).currentWindowMetrics.bounds
                val upper = PixelBox(0, 0, screen.width(), screen.height() / 2)
                view.show("baemin-notice-${++notices}", when (value) {
                    BaeminNotice.UNREADABLE -> if (service.baeminNeedsHome) "배민 첫 화면을 먼저 열어 주세요."
                        else "이 화면은 안내할 수 없어요."
                    BaeminNotice.UNSTABLE -> "화면이 계속 바뀌고 있어요. 하던 대로 누르시면 다시 볼게요."
                    BaeminNotice.FAILED -> "안내가 멈췄어요. 도토리 앱에서 확인해 주세요."
                }, null, listOf(upper))
            }
            override fun misjudged(value: BaeminMisjudge) {
                trial("오판 $value")
                if (value == BaeminMisjudge.DONE_BEFORE_ORDER) message = "주문 전 화면인데 완료 답이 와서 안내를 멈췄습니다."
            }
            override fun status(value: BaeminStatus) {
                trial("상태 $value")
                if (canRetry) return
                message = when (value) {
                    BaeminStatus.ASKING -> "화면을 보고 있어요."
                    BaeminStatus.GUIDING -> "안내 위치를 확인하고 있습니다."
                    BaeminStatus.WAITING_SCREEN -> "배민 화면으로 돌아가면 안내를 이어 갈게요."
                    BaeminStatus.ORDER_GUIDED -> "주문하기까지 안내했어요. 주문은 직접 확인하고 정해 주세요."
                    BaeminStatus.UNSTABLE -> "화면이 계속 바뀌고 있어요. 하던 대로 누르시면 다시 볼게요."
                }
            }
        }
        baeminDisplay?.close()
        baeminDisplay = view
        // 시작 카드 확인(cards)은 ask에서 이미 거른다. 흐름은 대기 · 402 표시와 같은 안내 중복만 맡는다.
        val flow = BaeminGuideFlow { soundOn }.apply {
            begin(inTargetApp = true, learning = false)
            confirm()
        }
        return BaeminGuide(source, output, timer, flow = flow).also { baemin = it }
    }

    private fun finishBaemin(action: GuideAction) {
        if (action is GuideAction.Ask) guideService?.let { MainActivity.openFromTori(it) }
        receive(action, null)
    }

    private fun closeBaemin() {
        (guideService as? DotoriAccessibilityService)?.forgetBaeminPlaces()
        baemin?.stop()
        baemin = null
        baeminDisplay?.close()
        baeminDisplay = null
    }

    override val guidesBaemin get() = baemin != null
    override fun baeminWindowChanged() = baeminEvent(BaeminGuide.Event.WINDOW)
    override fun baeminChanged() = baeminEvent(BaeminGuide.Event.CONTENT)
    override fun baeminScrolled() = baeminEvent(BaeminGuide.Event.SCROLL)
    override fun baeminClicked() = baeminEvent(BaeminGuide.Event.CLICK)

    private fun baeminEvent(kind: BaeminGuide.Event) {
        if (session?.isProtected == true) recoverBaemin() else baemin?.event(kind)
    }

    /** 멈춘 화면과 다른 배민 창이 앞에 왔을 때만 이어 간다. */
    private fun recoverBaemin() {
        val owner = session ?: return
        val window = (guideService as? DotoriAccessibilityService)?.currentBaeminWindow() ?: return
        if (!owner.recoverBookingProtection(window)) return
        menu?.protectedLeft()
        baemin?.start()
    }

    private fun offerStart() {
        cardValues = railCardValues(session?.currentGoal)
        val inRail = railReader?.currentWindow() != null
        cards.begin(inRail, false, if (installed(PrivacyGuard.RAIL) == null)
            AppInstall.NOT_INSTALLED else AppInstall.INSTALLED)
        openRail = true
        message = "요청 내용을 확인해 주세요."
    }

    override fun requestMenu(): Boolean {
        // 끝난다고 알리는 중에는 메뉴의 「수정하기」로 입력을 다시 열지 않는다.
        if (ending || !super.requestMenu()) return false
        display?.hide()
        updateOfflineBanner()
        baemin?.menuOpened()
        suspendBooking()
        return true
    }

    override val canEditRequest get() = !ending && session?.pickOptions == null

    override fun onMenuEffect(effect: GuideEffect) {
        when (effect) {
            GuideEffect.Interrupted -> {
                session?.interrupt()
                baemin?.stop()
                resetHome()
                handler.removeCallbacks(reread)
                setGuideWaiting(false)
                armed = null
                display?.hide()
                updateOfflineBanner()
                speech.cancel()
                handler.removeCallbacks(refreshBooking)
                booking?.close()
                if (session?.isProtected != true) booking = null
            }
            GuideEffect.Resumed -> resumeAfterMenu()
            GuideEffect.ProtectedDone -> railProtectionEvent()
            GuideEffect.Continued -> if (railReader?.localGuide == true) {
                display?.continueFromHere()
                handler.removeCallbacks(reread)
                handler.post(reread)
            }
            else -> Unit
        }
    }

    private fun resumeAfterMenu() {
        val owner = session ?: return
        if (!owner.resume()) return
        val choices = owner.pickOptions
        if (choices != null && !owner.isProtected) {
            // 메뉴에서 돌아와도 후보 버튼만 다시 보인다. 이미 고른 답은 다시 보내지 않는다.
            if (choices.isNotEmpty()) receive(requireNotNull(owner.pendingQuestion), null)
            else message = "고른 답의 결과를 확인하지 못했습니다. 안내를 종료하고 다시 시작해 주세요."
            return
        }
        if (!cards.isConfirmed) {
            if (owner.currentGoal == null) accepting = true
            return
        }
        if (owner.isProtected) handler.post { if (session === owner) railProtectionEvent() }
        else scheduleContinuation(owner)
    }

    private fun scheduleContinuation(owner: GuideSession) {
        val guide = guideIdentity
        handler.postDelayed({
            if (owner !== session || guide !== guideIdentity || menu?.canGuide != true) return@postDelayed
            val food = baemin
            if (food != null) {
                message = "배민 화면을 다시 확인합니다."
                food.start()
            } else if (railReader?.localGuide == true) {
                // Rebind after the 503 overlay is gone so its removal cannot invalidate the restored hint.
                railReader?.currentWindow()?.let { window ->
                    screenChanged(PrivacyGuard.RAIL, window)?.let(::scheduleRefresh)
                }
            } else {
                message = "코레일톡 홈 화면을 다시 확인합니다."
                firstHome.start()
            }
        }, 120L)
    }

    override fun railProtectionEvent(): Boolean {
        val owner = session ?: return false
        if (baemin != null) {
            if (owner.isProtected) recoverBaemin()
            return owner.isProtected
        }
        val reader = railReader ?: return owner.isProtected
        if (!cards.isConfirmed && !owner.isProtected) return false
        val coordinator = booking
        val map = coordinator?.map?.takeIf { !owner.isProtected && menu?.canGuide == true }
        val check = reader.protectionCheck(map)
        if (check != null) {
            val notice = check.notice
            if (coordinator != null && map != null && notice != null) {
                handler.removeCallbacks(refreshBooking)
                if (coordinator.inspectPaymentNotice(owner, notice, { reader.readPaymentNotice(map) }, {
                        display?.hide()
                        speech.cancelScreen()
                    }) { action ->
                        if (action is GuideAction.Ask || action is GuideAction.PickByUser) {
                            renderer()?.presenter?.showBubble("payment-notice", "화면을 직접 확인해 주세요.",
                                listOf(notice.bounds.area()))
                        }
                    }) return true
            }
            val wasProtected = owner.isProtected
            owner.protectScreen(deviceDetected = true)
            if (!wasProtected && owner.isProtected) showProtection(check.kind)
            return owner.isProtected
        }
        if (!owner.isProtected) return false
        val slots = owner.bookingSlots
        if (coordinator != null && slots != null && coordinator.recoverProtection(owner, slots)) {
            menu?.protectedLeft()
            handler.postDelayed(refreshBooking, 80L)
            return true
        }
        val fresh = reader.readHome() ?: return true
        if (owner.recoverProtection(fresh)) {
            booking = null
            menu?.protectedLeft()
            scheduleContinuation(owner)
        }
        return true
    }

    private fun showProtection(kind: Protected) {
        val notifiedBefore = kind == Protected.PAYMENT && booking?.paymentEntrySpoken == true
        resetHome()
        handler.removeCallbacks(reread)
        handler.removeCallbacks(refreshBooking)
        setGuideWaiting(false)
        armed = null
        display?.hide()
        offlineBanner?.hide()
        baemin?.stop()
        speech.cancel()
        booking?.close()
        menu?.protectedEntered(kind, notifiedBefore)
    }

    override val receivesGuideTaps = true
    override fun tap(bounds: android.graphics.Rect) {
        val window = trackedRailWindow ?: return
        val hit = PixelBox(bounds.left, bounds.top, bounds.right, bounds.bottom)
        val renderer = display ?: return
        if (!renderer.tap(hit)) return
        watchTrainSearch()
        screenChanged(PrivacyGuard.RAIL, window)?.let(::scheduleRefresh)
    }

    private var trainSearchDeadline = 0L
    // The list can replace the home contents without a usable click or window event.
    private val refreshTrainList = Runnable {
        val renderer = display?.takeIf { it.watchingTrainSearch } ?: return@Runnable
        if (!canReadScreen || protecting || railReader?.localGuide != true || menu?.canGuide == false) {
            renderer.finishTrainSearch()
            trainSearchDeadline = 0L
            return@Runnable
        }
        if (trainSearchDeadline != 0L && SystemClock.uptimeMillis() >= trainSearchDeadline) {
            renderer.finishTrainSearch()
        }
        stable(railReader?.readScreen())
    }

    private fun watchTrainSearch() {
        val renderer = display
        if (renderer?.watchingTrainSearch != true) {
            trainSearchDeadline = 0L
            handler.removeCallbacks(refreshTrainList)
            return
        }
        if (!renderer.awaitingTrainList) trainSearchDeadline = 0L
        else if (trainSearchDeadline == 0L) trainSearchDeadline = SystemClock.uptimeMillis() + 8_000
        if (!handler.hasCallbacks(refreshTrainList)) handler.postDelayed(refreshTrainList, 250)
    }

    override fun stable(targets: RailTargets?) {
        if (railReader?.localGuide != true || menu?.canGuide == false) return
        if (targets == null) {
            display?.render(null)
            updateOfflineBanner()
            menu?.invalidateHighlight()
            watchTrainSearch()
            return
        }
        cards.targetAppShown()
        if (!cards.isConfirmed) return
        startBooking()
        when (display?.render(targets)) {
            GuideTurn.ReadAgain -> {
                handler.removeCallbacks(reread)
                handler.postDelayed(reread, 250)
            }
            is GuideTurn.Done -> {
                session?.guideEnd(completed = true)
                closeGuide()
            }
            else -> Unit
        }
        updateOfflineBanner()
        watchTrainSearch()
    }

    private val reread = Runnable { stable(railReader?.readScreen()) }

    override fun localHomeContent(owner: CharSequence?, window: Int, activeWindow: Int?): Boolean {
        val tracked = trackedRailWindow ?: return false
        if (activeWindow != tracked || display?.showsArrivalIn(tracked) != true) return false
        if (window != tracked) return true
        return owner?.toString() == PrivacyGuard.RAIL && refreshHomeContent(tracked)
    }

    override fun localHomeBounds(window: Int, activeWindow: Int?): Boolean {
        if (window != trackedRailWindow || window != activeWindow || display?.showsHomeIn(window) != true) return false
        return refreshHomeContent(window)
    }

    override fun moving(value: Boolean) {
        if (value) {
            display?.discardChoices()
            display?.clearTap()
            handler.removeCallbacks(reread)
            handler.removeCallbacks(launchCheck)
            speech.cancelScreen()
            menu?.invalidateHighlight()
            display?.presenter?.scrollStarted()
        } else display?.presenter?.scrollSettled()
    }

    override fun routeScrollEvent(owner: CharSequence?, window: Int, scrolled: Boolean, content: Boolean): Boolean {
        val frame = armed
        val active = session
        val turn = active?.scrollTurn
        if (scrolled && owner?.toString() == PrivacyGuard.RAIL && frame != null && turn != null) {
            armed = null
            if (frame.window == window && observeServerScroll(frame, turn.snapshotId) { outcome ->
                    if (session === active) active.finishScroll(turn, outcome, latestHome, railEnvironment())
                }) return true
            active.cancelScroll(turn)
        }
        return super.routeScrollEvent(owner, window, scrolled, content)
    }

    private fun resetHome() {
        handler.removeCallbacks(launchCheck)
        firstHome.reset()
    }

    override fun samePendingHome(window: Int) = firstHome.unchanged(window)

    override fun onScreenInvalidated() {
        armed = null
        setGuideWaiting(false)
        handler.removeCallbacks(reread)
        display?.hide()
        // A window event from the banner itself can arrive while the same rail window is active.
        if (railReader?.currentWindow()?.let { it == trackedRailWindow } != true) offlineBanner?.hide()
        baemin?.leave()
        menu?.invalidateHighlight()
        firstHome.invalidate()
        if (booking == null) session?.screenChanged()
    }

    override fun onHomeReady(frame: RailFrame) = firstHome.ready(frame)

    private fun railEnvironment() = environment(PrivacyGuard.RAIL)

    private fun environment(packageName: String): RailEnvironment? {
        val service = guideService ?: return null
        val info = installed(packageName) ?: return null
        val bounds = service.getSystemService(WindowManager::class.java).currentWindowMetrics.bounds
        return RailEnvironment(info.versionName.orEmpty(), info.longVersionCode,
            service.resources.configuration.fontScale, bounds.width(), bounds.height())
    }

    /** [GuideSession]이 인터넷 단절을 알렸다. 요청 중 · 안내 중을 나눠 406으로 넘긴다. */
    private fun onConnectionLost(requesting: Boolean): Boolean {
        setGuideWaiting(false)
        resetHome()
        // 안내 중이면 떠 있던 강조의 좌표를 버린다. 복구 뒤에도 다시 쓰지 않는다.
        if (!requesting) serverLoss.highlightShown()
        val phase = if (requesting) kr.co.lgcns.dotori.guide.wait.ConnectionPhase.REQUESTING
        else kr.co.lgcns.dotori.guide.wait.ConnectionPhase.GUIDING
        applyLoss(serverLoss.lost(phase, canContinue = false))
        return true
    }

    private fun chooseLoss(key: Int, choice: kr.co.lgcns.dotori.guide.wait.ConnectionChoice) =
        applyLoss(serverLoss.choose(key, choice))

    private fun applyLoss(effects: List<kr.co.lgcns.dotori.guide.wait.ConnectionEffect>) {
        for (effect in effects) when (effect) {
            kr.co.lgcns.dotori.guide.wait.ConnectionEffect.ForgetHighlight -> {
                display?.hide()
                // 배민 안내 중이면 읽어 둔 화면 · 좌표 · 보낸 요청을 버리고 「다시 해 보기」까지 묻지 않는다.
                baemin?.pause()
                menu?.invalidateHighlight()
            }
            is kr.co.lgcns.dotori.guide.wait.ConnectionEffect.Card -> {
                offlineBanner?.hide()
                lossCard = effect
                message = listOfNotNull(effect.title, effect.body).joinToString("\n")
            }
            is kr.co.lgcns.dotori.guide.wait.ConnectionEffect.Banner -> message = effect.line
            kr.co.lgcns.dotori.guide.wait.ConnectionEffect.Hide -> lossCard = null
            is kr.co.lgcns.dotori.guide.wait.ConnectionEffect.Speak -> speech.read(effect.line) {}
            kr.co.lgcns.dotori.guide.wait.ConnectionEffect.StopRequest -> {
                accepting = true
                message = "요청을 그만했어요."
            }
            kr.co.lgcns.dotori.guide.wait.ConnectionEffect.SpeakAgain -> {
                accepting = true
                speakingAgain = true
                speech.cancel()
                reopenVoiceInput()
            }
            kr.co.lgcns.dotori.guide.wait.ConnectionEffect.EndGuide -> closeGuide()
            // 「다시 해 보기」: 세션은 이어 가고, 지금 화면을 새로 읽어 새 snapshotId · requestId로 묻는다.
            kr.co.lgcns.dotori.guide.wait.ConnectionEffect.RereadAndAsk -> {
                session?.screenChanged()
                resetHome()
                message = "지금 화면으로 다시 물어볼게요."
                // 배민 안내 중이면 #86의 배민 화면 읽기 · 요청 경로로 잇는다. 아니면 코레일톡 홈을 다시 읽는다.
                val food = baemin
                if (food != null) food.start() else firstHome.start()
            }
        }
    }

    private fun retryGuide() {
        val owner = session ?: return
        val food = baemin
        if (food != null) {
            owner.screenChanged()
            if (owner.takeFreshHomeRetry()) {
                message = "배민으로 돌아가면 안내를 계속합니다."
                food.start()
            } else if (owner.retryBusy()) message = "응답을 기다리고 있습니다."
            return
        }
        // The controls can become visible before the accessibility window event.
        if (railReader?.currentWindow() == null) owner.screenChanged()
        if (cards.isConfirmed && !useMap && owner.takeFreshHomeRetry()) {
            message = "코레일톡 홈으로 돌아가면 안내를 계속합니다."
            firstHome.start()
        } else if (owner.retryBusy()) {
            message = "응답을 기다리고 있습니다."
        }
    }

    @Composable
    override fun GuideControls() {
        val request = goal ?: return
        lossCard?.let { card ->
            androidx.compose.ui.window.Dialog(onDismissRequest = {}) {
                kr.co.lgcns.dotori.ui.connection.ConnectionLossCardView(card, onChoice = ::chooseLoss)
            }
            return
        }
        GuidePanel(useMap, { useMap = it; reportScroll = false }, reportScroll, { reportScroll = it },
            message, accepting, options, buttonsOnly, cards.card.takeIf { openRail },
            if (baeminGoal) "음식 주문" else "기차표 예매", if (baeminGoal) "배민" else "코레일톡", cardValues, request, session == null,
            edit = {
                cards.edit()
                openRail = false
                accepting = true
                message = "수정할 내용을 입력하세요."
            }, close = ::closeGuide,
            retry = if (canRetry) ::retryGuide else null,
            send = { base, token, text, type, recordTestClicks ->
                if (session != null || begin(base, token, recordTestClicks)) submitGoal(text, type)
            },
            launch = launch@{
                if (!openRail) return@launch
                val confirm = cards.card == StartCard.CONFIRM
                val food = baeminGoal
                val intent = packageManager.getLaunchIntentForPackage(
                    if (food) SafeBaeminReader.BAEMIN else PrivacyGuard.RAIL)
                if (!confirm && intent == null) {
                    message = if (food) "배민 설치 상태를 확인하세요." else "코레일톡 설치 상태를 확인하세요."
                    return@launch
                }
                val foodGuide = if (food) createBaemin() ?: return@launch else null
                if (!food && useMap && renderer()?.start(session?.currentGoal) != true) {
                    message = "내장 v6 또는 예매 목표와 도착역을 확인할 수 없습니다. 종료 후 다시 요청하세요."
                    return@launch
                }
                if (confirm) {
                    if (cards.confirm() != StartStep.FirstGuide) return@launch
                } else if (cards.openApp() != StartStep.Opening) return@launch
                openRail = false
                if (foodGuide != null) foodGuide.start()
                else if (useMap) {
                    railReader?.localGuide = true
                    watchLocalNetwork()
                } else firstHome.start()
                if (!confirm) startActivity(requireNotNull(intent).addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK))
                if (!food) handler.postDelayed(launchCheck, 300L)
            })
    }

    override fun closeGuide() {
        handler.removeCallbacks(refreshTrainList)
        trainSearchDeadline = 0L
        handler.removeCallbacks(refreshBooking)
        booking?.close()
        booking = null
        closeBaemin()
        cards = StartCardFlow()
        cardValues = null
        handler.removeCallbacks(reread)
        railReader?.localGuide = false
        display?.presenter?.close()
        display = null
        useMap = false
        reportScroll = false
        armed = null
        speech.cancel()
        resetHome()
        canRetry = false
        serverLoss.close()
        lossCard = null
        speakingAgain = false
        localNetworkCallback?.let { connectivity?.unregisterNetworkCallback(it) }
        localNetworkCallback = null
        offlineBanner?.hide()
        offlineBanner = null
        offlineAnnounced = false
        session?.guideEnd()
        session = null
        baeminTestClicks = null
        clear()
        message = ""
        options = emptyList()
        buttonsOnly = false
        ending = false
        accepting = true
        openRail = false
        super.closeGuide()
    }

    private companion object {
        const val END_NOTICE_MS = 3_000L
    }
}
