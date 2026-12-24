package kr.co.lgcns.dotori

import android.content.Intent
import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import android.os.Bundle
import android.provider.Settings
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import com.google.gson.JsonObject
import kotlinx.coroutines.*
import kr.co.lgcns.dotori.ui.theme.DotoriTheme
import kr.co.lgcns.dotori.guide.session.GuideCloseGate
import java.io.IOException

// Keep the close attempt tied to this guide, even if the user resets the screen.
internal class ProbeClose {
    private var gate = GuideCloseGate()
    var ending by mutableStateOf(false)
        private set

    fun interrupt(session: String) = gate.claim(GuideCloseGate.Event.INTERRUPTED, session)

    fun claim(last: Reply): Boolean {
        if (last.clarificationEnded || !gate.claim(GuideCloseGate.Event.CLOSE, last.session)) return false
        ending = true
        return true
    }

    // Preserve the end type without restoring old input choices or guidance.
    fun retryReply(last: Reply) = Reply(
        session = last.session,
        status = if (last.status == "DONE") "DONE" else "ERROR",
        reason = last.reason,
    )

    suspend fun request(send: suspend () -> Reply): Reply = try {
        // GuideFlow only returns after validating DONE for this session.
        send()
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        // Reopen for an explicit tap only. Never retry an end automatically.
        gate = GuideCloseGate()
        ending = false
        throw e
    }
}

class GuideActivity : ComponentActivity() {
    private val voice by lazy { GuideVoice(applicationContext) }

    override fun onStop() {
        if (voice.listening) voice.cancelInput()
        super.onStop()
    }

    override fun onDestroy() {
        voice.close()
        super.onDestroy()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        val prefs = getPreferences(MODE_PRIVATE)
        voice.prepare()
        setContent {
            DotoriTheme {
                Surface(Modifier.fillMaxSize()) {
                    GuidePanel(voice, prefs.getString("host", "").orEmpty(),
                        { prefs.edit().putString("host", it).apply() },
                        { startActivity(Intent(this, ProbeActivity::class.java).putExtra("host", it)) })
                }
            }
        }
    }
}

@Composable
private fun GuidePanel(voice: GuideVoice, saved: String, save: (String) -> Unit, getTest: (String) -> Unit) {
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    val runtime = (context.applicationContext as DotoriApplication).runtime
    val connected by RailLink.connected
    val focus = LocalFocusManager.current
    val scroll = rememberScrollState()
    var base by remember { mutableStateOf(saved) }
    var token by remember { mutableStateOf("") }
    var input by remember { mutableStateOf("모레 서울에서 대전 가는 기차표 두 장") }
    var fromVoice by remember { mutableStateOf(false) }
    var reply by remember { mutableStateOf(Reply()) }
    var job by remember { mutableStateOf<Job?>(null) }
    fun listen() {
        if (job != null || !reply.acceptsInput()) return
        focus.clearFocus()
        input = ""
        fromVoice = false
        voice.listen {
            if (job == null && reply.acceptsInput()) {
                input = it
                fromVoice = true
            }
        }
    }
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
        if (it) listen() else voice.cancelInput("마이크 권한이 없습니다. 직접 입력하거나 설정에서 허용하세요.")
    }
    var direct by remember { mutableStateOf(false) }
    var demo by remember { mutableStateOf(false) }
    var info by remember { mutableStateOf("") }
    val sid = reply.session
    var diagnostics by remember { mutableStateOf(ProbeDiagnostics()) }
    var close by remember { mutableStateOf(ProbeClose()) }
    var interrupted by remember { mutableStateOf(false) }
    var mockPair by remember(demo) { mutableStateOf(false) }
    fun newGuide() {
        close = ProbeClose()
        diagnostics = ProbeDiagnostics()
        interrupted = false
    }
    val busy = job != null
    val unlocked = !busy && sid.isEmpty()
    val url = endpoint(base, if (direct) "/v1/guide/next" else "/v1/guide/intent")
    val ready = demo || (url != null && bearer(token) != null)
    val flow = remember(base, token, demo) {
        when {
            demo -> GuideFlow(::localExample)
            ready -> GuideFlow(GuideApi(base, token)::post)
            else -> null
        }
    }
    fun installedApps() = installedGuideApps { context.packageManager.getLaunchIntentForPackage(it) != null }
    fun startRequest(task: Job) {
        // Continuing an existing session (including end) is not a second start.
        if (sid.isNotEmpty()) {
            job = task
            task.start()
            return
        }
        val accepted = runtime.dispatch(GuideSource.PROBE) { _, finish ->
            job = task
            task.invokeOnCompletion { finish() }
            task.start()
        }
        if (!accepted) task.cancel()
    }
    fun send(route: String, choice: String? = null, build: GuideFlow.() -> JsonObject) {
        val api = flow ?: return
        if (job != null) return
        if (route == "intent" && (sid != reply.session || !reply.acceptsInput(choice))) return
        if (route == "intent" && sid.isEmpty()) newGuide()
        if (route != "end") diagnostics.rail = null
        voice.cancelInput()
        voice.silence()
        focus.clearFocus()
        val start = System.nanoTime()
        val attempt = close
        info = "$route · 요청 중"
        reply = reply.copy(highlight = null, message = "")
        val task = scope.launch(start = CoroutineStart.LAZY) {
            try {
                val result = if (route == "end") attempt.request {
                    api.run(route, api.build(), diagnostics = diagnostics) {}
                } else api.run(route, api.build(), diagnostics = diagnostics) {
                    reply = it
                    info = "$route · WAIT"
                }
                ensureActive()
                reply = result
                voice.speak(result.message)
                fromVoice = false
                if (route == "intent" && result.status == "ASK") input = ""
                if (route == "end") token = ""
                info = "$route · ${result.status} · ${(System.nanoTime()-start)/1_000_000} ms"
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                info = when (e) {
                    is GuideFailure -> e.detail
                    is IOException -> "연결 실패 · 주소, 인증서, 네트워크와 응답 시간을 확인하세요."
                    else -> "응답 형식 또는 요청·세션·대상 번호 불일치"
                }
                reply = if (route == "end" && !attempt.ending) {
                    info += "\n종료를 확인하지 못했습니다. 세션 종료를 다시 눌러 주세요."
                    attempt.retryReply(reply)
                } else Reply(session = reply.session, status = "ERROR")
            } finally {
                if (isActive) job = null
            }
        }
        startRequest(task)
    }
    // 예약한 재조회와 진행 중인 요청을 멈춘다. 주소, 토큰, 세션은 남겨 세션 종료를 보낼 수 있게 한다.
    fun cancelGuide() {
        val running = job ?: return
        if (close.ending || !running.isActive) return
        diagnostics.cancelled()
        running.cancel()
        job = null
        voice.cancelInput()
        voice.silence()
        reply = Reply(session = reply.session, status = "CANCELLED")
        info = "안내를 취소했습니다. 서버에 다시 묻지 않습니다."
    }
    fun interruptGuide() {
        if (close.ending || interrupted || reply.session.isBlank() || reply.clarificationEnded) return
        close.interrupt(reply.session)
        job?.cancel()
        job = null
        voice.cancelInput()
        voice.silence()
        interrupted = true
        reply = Reply(session = reply.session, status = "INTERRUPTED")
        info = "503 · 안내를 멈췄습니다. 닫기 전에는 종료하지 않습니다."
    }
    fun closeSession() {
        val last = reply
        if (flow == null || !close.claim(last)) return
        job?.cancel()
        job = null
        interrupted = false
        send("end") { end(last) }
    }
    fun clear() {
        voice.cancelInput()
        voice.silence()
        fromVoice = false
        job?.cancel()
        job = null
        newGuide()
        token = ""
        reply = Reply()
        info = "기기에서 초기화했습니다. 서버에는 종료를 전송하지 않습니다."
        input = ""
    }
    Column(Modifier.safeDrawingPadding().imePadding().verticalScroll(scroll).padding(18.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text("도토리 P1   /   안내 API 시험", style = MaterialTheme.typography.titleLarge)
        Text(if (demo) "모의 실행 · 네트워크 사용 안 함" else "홈서버 · C1 0.11.0  /  PR #24",
            color = MaterialTheme.colorScheme.primary)
        Row {
            TextButton(onClick = voice::toggle) { Text(if (voice.enabled) "읽기 끄기" else "읽기 켜기") }
            TextButton(enabled = voice.enabled && !voice.listening, onClick = {
                voice.speak(reply.message.ifBlank { "도토리 음성 안내입니다. 말씀하신 내용을 확인해 주세요." })
            }) { Text(if (reply.message.isBlank()) "소리 시험" else "다시 듣기") }
            Text(voice.output, Modifier.weight(1f).padding(top = 12.dp))
        }
        Text(if (direct) "화면 안내 테스트 · 부산행 기차표 예매" else "일반 안내 · 음성 또는 문자")
        if (unlocked) {
            OutlinedButton(onClick = {
                voice.cancelInput()
                voice.silence()
                focus.clearFocus()
                direct = !direct
                reply = Reply()
                info = ""
            }) { Text(if (direct) "일반 안내로 전환" else "화면 안내 테스트로 전환") }
            TextButton(onClick = { context.startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)) }) {
                Text(if (connected) "코레일 접근성 연결됨 · 설정" else "접근성 설정 · 도토리 P1 코레일 안내")
            }
            Row {
                TextButton(onClick = { clear(); demo = !demo; info = ""; input = "모레 서울에서 대전 가는 기차표 두 장" }) {
                    Text(if (demo) "홈서버로 전환" else "모의 실행으로 전환")
                }
                TextButton(onClick = { token = ""; getTest(if (url != null) base.trim() else "") }) { Text("GET 연결 시험") }
            }
            if (!demo) {
                OutlinedTextField(base, { base = it; token = ""; info = "" }, Modifier.fillMaxWidth(),
                    singleLine = true, label = { Text("HTTPS 기본 주소") })
                Text(url?.let { "POST  $it" } ?: "플랫폼이 제공한 HTTPS 주소만 입력하세요.")
                OutlinedTextField(token, { token = it; info = "" }, Modifier.fillMaxWidth(),
                    singleLine = true, visualTransformation = PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                    label = { Text("시험 JWT · Bearer 생략 가능") })
                Text(if (token.isNotBlank() && bearer(token) == null) "JWT 형식을 확인하세요."
                    else "주소만 저장합니다. 시험 계정과 가상 발화를 사용하세요.")
            }
        }
        Text(diagnostics.summary())
        diagnostics.rail?.let { evidence ->
            Card(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(14.dp)) {
                    Text(if (demo) "기기 내 모의 응답 · 서버 전송 없음" else "P1 · 홈서버 요청 대조")
                    Text(evidence.summary())
                }
            }
        }
        if (demo && unlocked) {
            TextButton(onClick = { mockPair = !mockPair }) {
                Text(if (mockPair) "실제 설치 조건 보기" else "07 · 모의 두 앱 후보 보기")
            }
        }
        val lastApps = diagnostics.lastApps
        Text(remember(demo, mockPair, diagnostics, lastApps) {
            candidateSummary(demo && mockPair, lastApps, ::installedApps)
        })
        if (info.isNotBlank()) {
            Card(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(14.dp)) {
                    Text(info, style = MaterialTheme.typography.titleMedium)
                }
            }
            // User-facing guidance is separate from the count-only diagnostic card.
            if (reply.message.isNotBlank()) Text(reply.message)
        }
        if (busy) LinearProgressIndicator(Modifier.fillMaxWidth())
        if (busy && !close.ending) {
            Button(onClick = { cancelGuide() }, Modifier.fillMaxWidth()) { Text("안내 취소") }
        }
        if (!direct && !busy && (unlocked || reply.status == "ASK")) {
            if (reply.options.isNotEmpty()) {
                reply.options.forEach { choice ->
                    FilledTonalButton(onClick = { send("intent", choice) { intent(sid, choice, true, installed = installedApps()) } }, Modifier.fillMaxWidth()) {
                        Text(when (choice) { "YES" -> "네"; "NO" -> "아니요"; else -> choice })
                    }
                }
            }
            if (reply.acceptsInput()) {
                OutlinedTextField(input, {
                    input = it.take(500)
                    fromVoice = false
                    voice.cancelInput()
                }, Modifier.fillMaxWidth(), enabled = !voice.listening,
                    label = { Text(if (unlocked) "시험 발화" else "추가 답변") })
                OutlinedButton(onClick = {
                    when {
                        voice.listening -> voice.cancelInput("음성 입력 취소")
                        context.checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED -> listen()
                        else -> permission.launch(Manifest.permission.RECORD_AUDIO)
                    }
                }, modifier = Modifier.fillMaxWidth()) {
                    Text(if (voice.listening) "듣기 취소" else "말하기 · 한국어")
                }
                Text(voice.recognition.ifBlank { "기기에서 인식하고 전송 버튼을 눌러야 문장이 전달됩니다." })
                if (fromVoice) {
                    if (input.contains("올해")) {
                        Text("‘올해’로 들었습니다. ‘모레’를 말씀하셨다면 날짜를 고쳐 주세요.",
                            color = MaterialTheme.colorScheme.error)
                    }
                    voice.alternatives.forEach { option ->
                        FilledTonalButton(onClick = {
                            input = option
                            voice.cancelInput("선택한 문장을 확인한 뒤 전송하세요.")
                        }) { Text("다른 후보 · $option") }
                    }
                    TextButton(enabled = voice.enabled, onClick = { voice.speak(input) }) {
                        Text("인식 문장 듣기")
                    }
                }
                Button(onClick = {
                    if (!demo) save(base.trim())
                    send("intent") { intent(sid, input.trim(), voice = fromVoice, installed = installedApps()) }
                }, enabled = ready && !voice.listening && input.isNotBlank(), modifier = Modifier.fillMaxWidth()) {
                    Text("발화 전송 · intent")
                }
            }
        }
        val resumeRail = sid.isNotEmpty() && reply.status in listOf("OPEN_APP", "GUIDE", "PICK_BY_USER")
            && (reply.packageName == null || reply.packageName == RAIL)
        if (!busy && ((direct && unlocked) || resumeRail)) {
            if (direct && unlocked) {
                Text("음성 입력 없이 부산행 예매 목표와 화면 정보를 next로 보냅니다. 실제 예매는 진행하지 않습니다.")
                if (!connected) Text("접근성 설정에서 도토리 P1 코레일 안내를 켜 주세요.")
            }
            Text("코레일톡 예매 홈에서 공개 버튼 이름과 위치만 읽습니다. 입력값과 사진은 제외합니다. 시험 후 이 앱으로 돌아오세요.")
            Button(onClick = {
                if (job != null) return@Button
                val service = RailLink.service.get() ?: return@Button
                val api = flow ?: return@Button
                diagnostics.rail = null
                val launch = context.packageManager.getLaunchIntentForPackage(RAIL)
                if (launch == null) {
                    info = "코레일톡 설치를 확인하세요."
                    return@Button
                }
                focus.clearFocus()
                if (sid.isEmpty()) newGuide()
                reply = reply.copy(highlight = null, message = "")
                info = "예매 홈 대기 중 · 팝업은 직접 닫아 주세요."
                val task = scope.launch(start = CoroutineStart.LAZY) {
                    try {
                        if (!demo && direct) save(base.trim())
                        context.startActivity(launch)
                        service.guide(api, if (direct && sid.isEmpty()) null else sid, diagnostics, ::cancelGuide, { result ->
                            if (direct) reply = result.copy(highlight = null, message = "")
                        }, voice::speak) { info = it }
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        info = (e as? GuideFailure)?.detail ?: "실제 화면 안내 실패 · 연결과 화면을 확인하세요."
                    } finally {
                        if (isActive) job = null
                    }
                }
                startRequest(task)
            }, enabled = connected && ready, modifier = Modifier.fillMaxWidth()) {
                Text(when {
                    demo -> "실제 코레일톡 · 기기 안에서만 시험"
                    direct && unlocked -> "코레일톡 열고 목표 전송 · next"
                    else -> "실제 코레일톡 열고 1회 전송"
                })
            }
        }
        if (!direct && !busy && resumeRail) {
            Button(onClick = { send("next") { next(sid) } }, Modifier.fillMaxWidth()) {
                Text("코레일 합성 화면 전송 · next")
            }
            Text("합성 화면 · 실제 앱을 조작하지 않습니다.")
            elements.filter { it["clickable"].asBoolean }.forEach {
                val selected = it["idx"].asInt == reply.highlight
                val label = it["text"].asString
                Surface(Modifier.fillMaxWidth(), shape = MaterialTheme.shapes.medium,
                    color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceVariant) {
                    Text(if (selected) "안내 대상  ·  $label" else label, Modifier.padding(12.dp))
                }
            }
        }
        if (reply.clarificationEnded) {
            // The server already ended this session. Restart without sending end.
            Button(onClick = {
                voice.silence()
                reply = Reply()
                input = ""
                info = ""
            }, enabled = !busy, modifier = Modifier.fillMaxWidth()) { Text("새 안내 시작") }
        } else if (sid.isNotEmpty()) {
            if (!interrupted && !close.ending) {
                TextButton(onClick = ::interruptGuide) { Text("503 · 중단 진입") }
            }
            OutlinedButton(onClick = ::closeSession, enabled = !close.ending,
                modifier = Modifier.fillMaxWidth()) {
                Text(if (interrupted) "닫기" else "세션 종료 · end")
            }
        }
        TextButton(onClick = { clear(); base = ""; save("") }) { Text("요청 중단 및 기기 초기화") }
    }
}

// Deterministic offline smoke test. No token and no network transport.
private suspend fun localExample(route: String, body: JsonObject): JsonObject = JsonObject().apply {
    addProperty("sessionId", "local")
    addProperty("requestId", body.str("requestId"))
    if (route == "intent") addProperty("utteranceId", body.str("utteranceId"))
    when (route) {
        "intent" -> if (body.getAsJsonObject("input").str("value") == "YES") {
            addProperty("status", "OPEN_APP")
            add("app", JsonObject().apply { addProperty("package", RAIL) })
        } else {
            addProperty("status", "ASK")
            add("ask", JsonObject().apply {
                addProperty("text", "모의 코레일 안내를 시작할까요?")
                add("options", com.google.gson.JsonArray().apply { add("YES"); add("NO") })
            })
        }
        "next" -> {
            addProperty("snapshotId", body.str("snapshotId"))
            if (body.str("stuck") == "WAITING") {
                addProperty("status", "GUIDE")
                addProperty("say", "출발을 누르세요.")
                add("target", JsonObject().apply { addProperty("idx", 3) })
            } else {
                addProperty("status", "WAIT")
                addProperty("retryAfterMs", 3000)
            }
        }
        "end" -> addProperty("status", "DONE")
    }
}
