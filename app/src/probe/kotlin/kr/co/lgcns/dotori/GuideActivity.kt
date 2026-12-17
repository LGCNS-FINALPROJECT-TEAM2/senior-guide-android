package kr.co.lgcns.dotori

import android.content.Intent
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
import java.io.IOException

class GuideActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        val prefs = getPreferences(MODE_PRIVATE)
        setContent {
            DotoriTheme {
                Surface(Modifier.fillMaxSize()) {
                    GuidePanel(prefs.getString("host", "").orEmpty(),
                        { prefs.edit().putString("host", it).apply() },
                        { startActivity(Intent(this, ProbeActivity::class.java).putExtra("host", it)) })
                }
            }
        }
    }
}

@Composable
private fun GuidePanel(saved: String, save: (String) -> Unit, getTest: (String) -> Unit) {
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    val connected by RailLink.connected
    val focus = LocalFocusManager.current
    val scroll = rememberScrollState()
    var base by remember { mutableStateOf(saved) }
    var token by remember { mutableStateOf("") }
    var input by remember { mutableStateOf("모레 서울에서 대전 가는 기차표 두 장") }
    var demo by remember { mutableStateOf(false) }
    var reply by remember { mutableStateOf(Reply()) }
    var job by remember { mutableStateOf<Job?>(null) }
    var info by remember { mutableStateOf("") }
    val sid = reply.session
    val busy = job != null
    val unlocked = !busy && sid.isEmpty()
    val url = endpoint(base, "/v1/guide/intent")
    val ready = demo || (url != null && bearer(token) != null)
    val flow = remember(base, token, demo) {
        when {
            demo -> GuideFlow(::localExample)
            ready -> GuideFlow(GuideApi(base, token)::post)
            else -> null
        }
    }
    fun send(route: String, build: GuideFlow.() -> JsonObject) {
        val api = flow ?: return
        if (busy) return
        focus.clearFocus()
        val start = System.nanoTime()
        info = "$route · 요청 중"
        reply = reply.copy(highlight = null, message = "")
        job = scope.launch(start = CoroutineStart.LAZY) {
            try {
                val result = api.run(route, api.build()) {
                    reply = it
                    info = "$route · WAIT"
                }
                ensureActive()
                reply = result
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
                reply = Reply(session = reply.session, status = "ERROR")
            } finally {
                if (isActive) job = null
            }
        }
        job?.start()
    }
    fun clear() {
        job?.cancel()
        job = null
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
        if (unlocked) {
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
        if (info.isNotBlank()) {
            Card(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(14.dp)) {
                    Text(info, style = MaterialTheme.typography.titleMedium)
                    listOfNotNull(reply.reason, reply.packageName, reply.message).filter { it.isNotBlank() }.forEach { Text(it) }
                }
            }
        }
        if (busy) LinearProgressIndicator(Modifier.fillMaxWidth())
        if (!busy && (unlocked || reply.status == "ASK")) {
            if (reply.options.isNotEmpty()) {
                reply.options.forEach { choice ->
                    FilledTonalButton(onClick = { send("intent") { intent(sid, choice, true) } }, Modifier.fillMaxWidth()) {
                        Text(when (choice) { "YES" -> "네"; "NO" -> "아니요"; else -> choice })
                    }
                }
            }
            if (!reply.options.contains("YES")) {
                OutlinedTextField(input, { input = it.take(500) }, Modifier.fillMaxWidth(),
                    label = { Text(if (unlocked) "시험 발화" else "추가 답변") })
                Button(onClick = {
                    if (!demo) save(base.trim())
                    send("intent") { intent(sid, input.trim()) }
                }, enabled = ready && input.isNotBlank(), modifier = Modifier.fillMaxWidth()) {
                    Text("발화 전송 · intent")
                }
            }
        }
        if (!busy && sid.isNotEmpty() && reply.status in listOf("OPEN_APP", "GUIDE", "PICK_BY_USER")
            && (reply.packageName == null || reply.packageName == RAIL)) {
            Text("코레일톡 예매 홈에서 공개 버튼 이름과 위치만 읽습니다. 입력값과 사진은 제외합니다. 시험 후 이 앱으로 돌아오세요.")
            Button(onClick = {
                val service = RailLink.service.get() ?: return@Button
                val api = flow ?: return@Button
                val launch = context.packageManager.getLaunchIntentForPackage(RAIL)
                if (launch == null) {
                    info = "코레일톡 설치를 확인하세요."
                    return@Button
                }
                focus.clearFocus()
                reply = reply.copy(highlight = null, message = "")
                info = "예매 홈 대기 중 · 팝업은 직접 닫아 주세요."
                job = scope.launch(start = CoroutineStart.LAZY) {
                    try {
                        context.startActivity(launch)
                        service.guide(api, sid) { info = it }
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        info = (e as? GuideFailure)?.detail ?: "실제 화면 안내 실패 · 연결과 화면을 확인하세요."
                    } finally {
                        if (isActive) job = null
                    }
                }
                job?.start()
            }, enabled = connected && ready, modifier = Modifier.fillMaxWidth()) {
                Text(if (demo) "실제 코레일톡 · 기기 안에서만 시험" else "실제 코레일톡 열고 1회 전송")
            }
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
        if (sid.isNotEmpty()) {
            OutlinedButton(onClick = {
                job?.cancel()
                job = null
                send("end") { end(reply) }
            }, modifier = Modifier.fillMaxWidth()) { Text("세션 종료 · end") }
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
                addProperty("retryAfterMs", 1000)
            }
        }
        "end" -> addProperty("status", "DONE")
    }
}
