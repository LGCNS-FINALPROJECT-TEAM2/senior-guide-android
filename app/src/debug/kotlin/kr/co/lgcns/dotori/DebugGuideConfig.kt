package kr.co.lgcns.dotori

import android.content.pm.PackageManager
import kr.co.lgcns.dotori.guide.start.*
import kr.co.lgcns.dotori.guide.engine.GuideTurn
import kr.co.lgcns.dotori.perception.DotoriAccessibilityService
import kr.co.lgcns.dotori.perception.resolver.RailTargets
import kr.co.lgcns.dotori.interaction.overlay.Box
import android.os.Handler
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
import kr.co.lgcns.dotori.ui.component.CardValue
import kr.co.lgcns.dotori.ui.design.DotoriTokens

private const val READ_BACK_TRIES = 8
private const val READ_BACK_MS = 120L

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
    private var session: GuideSession? = null
    private var booking: BookingCoordinator? = null
    private var bookingOverlay: BookingOverlay? = null
    private val dotori get() = guideService as? DotoriAccessibilityService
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
        bookingOverlay = overlay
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
    private fun renderer(): RailDisplay? {
        val service = guideService as? DotoriAccessibilityService ?: return null
        return display ?: RailDisplay(service, speech, { menu }, { soundOn }).also {
            it.onCorrect = ::correctTap
            display = it
        }
    }

    /** 알려 준 곳을 맞게 눌렀다. 다음 화면이 금방 뜨지 않으면 강조를 걷고 「화면이 열리고 있어요」를 보인다(311.1). */
    private fun correctTap() {
        stopReadingBack()
        dotori?.correctTap()
        handler.removeCallbacks(opening)
        handler.postDelayed(opening, DotoriTokens.STATUS_OPENING_AFTER_MS)
    }

    private val opening = Runnable {
        display?.waitForNext()
        if (display?.waitingForNext != true) return@Runnable
        dotori?.opening()
        handler.postDelayed(notOpened, DotoriTokens.STATUS_OPENING_LONGEST_MS)
    }

    /** 오래 기다려도 그대로다. 지금 화면에서 다시 알려 준다. */
    private val notOpened = Runnable {
        stopOpening()
        stable(railReader?.readScreen())
    }

    private fun stopOpening() {
        handler.removeCallbacks(opening)
        handler.removeCallbacks(notOpened)
        display?.stopWaiting()
        dotori?.clearStatus()
    }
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
    private var openRail by mutableStateOf(false)
    private var cardValues by mutableStateOf(emptyList<CardValue>())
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
            timer,
            ::receive,
            scrollReportsEnabled = reportScroll && !useMap,
            onWait = {
                setGuideWaiting(true)
                display?.presenter?.waiting()
                dotori?.thinking()
                message = "서버 응답을 기다리고 있습니다."
            },
            failed = { error ->
                setGuideWaiting(false)
                dotori?.clearStatus()
                resetHome()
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
                if (ready) message = if (session?.needsFreshHome == true)
                    "화면이 바뀌었습니다. 다시 시도를 누르면 코레일톡 홈을 새로 확인합니다."
                else "같은 요청을 다시 보낼 수 있습니다."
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
        if (action is GuideAction.Stop && action.reason == "SENSITIVE_SCREEN") {
            val active = session ?: return
            active.protectScreen(frame?.window ?: bookingWindow ?: railReader?.currentWindow() ?: trackedRailWindow)
            if (active.isProtected) showProtection(railReader?.protectionKind() ?: Protected.LOGIN)
            return
        }
        resetHome()
        setGuideWaiting(false)
        dotori?.clearStatus()
        armed = null
        railReader?.localGuide = false
        display?.hide()
        menu?.invalidateHighlight()
        if (action !is GuideAction.Scroll) menu?.stopDirection()
        if (action is GuideAction.Notify) {
            openRail = false
            val owner = session ?: return
            message = action.messages.joinToString("\n")
            speech.read(message) {
                if (owner !== session || activeSource == null) return@read
                // Never launch the app again or send the frame from before the user's answer.
                val question = owner.pendingQuestion
                if (question != null) {
                    receive(question, null)
                } else if (owner.currentGoal == null && !cards.isConfirmed) {
                    accepting = true
                    message = "요청 내용을 다시 말씀해 주세요."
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
        if (action is GuideAction.OpenApp && action.packageName == PrivacyGuard.RAIL) {
            offerStart()
            return
        }
        if (action is GuideAction.OpenApp && checkOtherApp()) return
        message = when {
            action is GuideAction.Ask -> {
                if (frame != null) guideService?.let { MainActivity.openFromTori(it) }
                val prompt = kr.co.lgcns.dotori.guide.input.AnswerPrompt.from(action, null) ?: return
                options = prompt.options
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

    /** 커넥톰이 없는 앱은 지원 상태부터 묻는다. 화면을 읽어 보내는 일은 3.3.2.3 뒤에 잇는다. */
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
                AppSupport.Learning -> message = "안내할 수 있는 앱입니다. 화면 읽기는 아직 연결하지 않았습니다."
                AppSupport.Supported -> message = "커넥톰이 있는 앱입니다. 이 폰에는 아직 커넥톰이 없습니다."
                AppSupport.Hold -> message = "안내할 수 있는 앱인지 확인하지 못했습니다. 종료 후 다시 시작하세요."
            }
        }
        if (!asked) message = before
        return asked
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
        if (!super.requestMenu()) return false
        stopOpening()
        display?.hide()
        suspendBooking()
        return true
    }

    override fun onMenuEffect(effect: GuideEffect) {
        when (effect) {
            GuideEffect.Interrupted -> {
                stopOpening()
                session?.interrupt()
                resetHome()
                handler.removeCallbacks(reread)
                setGuideWaiting(false)
                armed = null
                display?.hide()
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
                stopReadingBack()
                backTries = READ_BACK_TRIES
                handler.postDelayed(readWhenBack, READ_BACK_MS)
            }
            else -> Unit
        }
    }

    /**
     * 카드의 버튼을 누르면 카드 창이 잠깐 활성 창이 됐다가 대상 앱으로 돌아온다. 그 이벤트가 다시 보인 안내를 거두고,
     * 거둔 뒤에는 새로 읽지 않는다. 그래서 1초 동안 지켜보며 안내가 보이지 않을 때만 다시 읽는다.
     */
    private var backTries = 0
    private val readWhenBack = object : Runnable {
        override fun run() {
            if (menu?.canGuide != true || railReader?.localGuide != true) return
            if (display?.presenter?.isShowing != true && railReader?.currentWindow() != null) reread.run()
            if (--backTries > 0) handler.postDelayed(this, READ_BACK_MS)
        }
    }

    private fun stopReadingBack() = handler.removeCallbacks(readWhenBack)

    private fun resumeAfterMenu() {
        val owner = session ?: return
        if (!owner.resume()) return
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
            if (railReader?.localGuide == true) {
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
        stopOpening()
        resetHome()
        handler.removeCallbacks(reread)
        handler.removeCallbacks(refreshBooking)
        setGuideWaiting(false)
        armed = null
        display?.hide()
        speech.cancel()
        booking?.close()
        menu?.protectedEntered(kind, notifiedBefore)
    }

    override val receivesGuideTaps = true
    override fun tap(bounds: android.graphics.Rect) {
        if (bookingOverlay?.takeTap(bounds) == true) correctTap() else display?.tap(bounds)
    }

    override fun stable(targets: RailTargets?) {
        if (railReader?.localGuide != true || menu?.canGuide == false) return
        if (targets == null) {
            display?.hide()
            menu?.invalidateHighlight()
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
                val service = dotori
                closeGuide()
                service?.showDone()
                if (soundOn) speech.read(getString(R.string.done_title)) {}
            }
            else -> Unit
        }
        // 다른 화면을 읽었다. 보일 안내가 없어도 「화면이 열리고 있어요」는 더 맞지 않는다.
        if (display?.waitingForNext != true) stopOpening()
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
            stopReadingBack()
            stopOpening()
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
        menu?.invalidateHighlight()
        firstHome.invalidate()
        if (booking == null) session?.screenChanged()
    }

    override fun onHomeReady(frame: RailFrame) = firstHome.ready(frame)

    private fun railEnvironment(): RailEnvironment? {
        val service = guideService ?: return null
        val info = installed(PrivacyGuard.RAIL) ?: return null
        val bounds = service.getSystemService(WindowManager::class.java).currentWindowMetrics.bounds
        return RailEnvironment(info.versionName.orEmpty(), info.longVersionCode,
            service.resources.configuration.fontScale, bounds.width(), bounds.height())
    }

    private fun retryGuide() {
        val owner = session ?: return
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
        GuidePanel(useMap, { useMap = it; reportScroll = false }, reportScroll, { reportScroll = it },
            message, accepting, options, cards.card.takeIf { openRail }, cardValues, request, session == null,
            edit = {
                cards.edit()
                openRail = false
                accepting = true
                message = "수정할 내용을 입력하세요."
            }, close = ::closeGuide,
            retry = if (canRetry) ::retryGuide else null,
            send = { base, token, text, type ->
                if (session != null || begin(base, token)) submitGoal(text, type)
            },
            launch = launch@{
                if (!openRail) return@launch
                val confirm = cards.card == StartCard.CONFIRM
                val intent = packageManager.getLaunchIntentForPackage(PrivacyGuard.RAIL)
                if (!confirm && intent == null) {
                    message = "코레일톡 설치 상태를 확인하세요."
                    return@launch
                }
                if (useMap && renderer()?.start(session?.currentGoal) != true) {
                    message = "내장 v6 또는 예매 목표와 도착역을 확인할 수 없습니다. 종료 후 다시 요청하세요."
                    return@launch
                }
                if (confirm) {
                    if (cards.confirm() != StartStep.FirstGuide) return@launch
                } else if (cards.openApp() != StartStep.Opening) return@launch
                openRail = false
                if (useMap) railReader?.localGuide = true else firstHome.start()
                if (!confirm) startActivity(requireNotNull(intent).addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK))
                handler.postDelayed(launchCheck, 300L)
            })
    }

    override fun closeGuide() {
        handler.removeCallbacks(refreshBooking)
        booking?.close()
        booking = null
        cards = StartCardFlow()
        cardValues = emptyList()
        bookingOverlay = null
        stopReadingBack()
        stopOpening()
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
