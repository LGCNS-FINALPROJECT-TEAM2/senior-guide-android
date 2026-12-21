package kr.co.lgcns.dotori

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kr.co.lgcns.dotori.ui.theme.DotoriTheme

class ProbeActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val prefs = getPreferences(MODE_PRIVATE)
        setContent {
            DotoriTheme {
                Surface(Modifier.fillMaxSize()) {
                    var base by remember { mutableStateOf(prefs.getString("base", intent.getStringExtra("host")).orEmpty()) }
                    var path by remember { mutableStateOf(restoredPath(prefs.getString("path", null))) }
                    var result by remember { mutableStateOf("") }
                    var active by remember { mutableStateOf<okhttp3.Call?>(null) }
                    val focus = LocalFocusManager.current
                    val idle = active == null
                    val url = endpoint(base, path)
                    active?.let { call ->
                        DisposableEffect(call) { onDispose { call.cancel() } }
                        LaunchedEffect(call) {
                            result = withContext(Dispatchers.IO) { Probe.execute(call) }
                            active = null
                        }
                    }
                    Column(
                        Modifier.safeDrawingPadding().imePadding().verticalScroll(rememberScrollState())
                            .padding(22.dp),
                        verticalArrangement = Arrangement.spacedBy(14.dp)
                    ) {
                        Text("도토리  /  통합 시험", color = MaterialTheme.colorScheme.primary)
                        Text("홈서버 연결", style = MaterialTheme.typography.headlineMedium)
                        Text("서버 상태는 /v1/health로 확인합니다. 토큰 없이 요청하며 주소와 경로만 저장합니다.")
                        OutlinedTextField(base, { base = it; result = "" }, Modifier.fillMaxWidth(),
                            enabled = idle, singleLine = true, label = { Text("HTTPS 기본 주소") },
                            placeholder = { Text("https://example.org/guide") })
                        OutlinedTextField(path, { path = it; result = "" }, Modifier.fillMaxWidth(),
                            enabled = idle, singleLine = true, label = { Text("GET 요청 경로") })
                        Text(url?.let { "GET  $it" } ?: "HTTPS 기본 주소와 외부 공개 경로를 확인하세요.")
                        Button(
                            onClick = {
                                if (url != null) {
                                    focus.clearFocus()
                                    prefs.edit().putString("base", base.trim()).putString("path", path.trim()).apply()
                                    result = ""
                                    active = Probe.call(url)
                                }
                            },
                            enabled = idle && url != null, modifier = Modifier.fillMaxWidth()
                        ) { Text(if (idle) "저장하고 연결 시험" else "응답 대기 중…") }
                        if (result.isNotEmpty()) {
                            Card(Modifier.fillMaxWidth()) {
                                SelectionContainer { Text(result, Modifier.padding(16.dp)) }
                            }
                        }
                        TextButton(enabled = idle, onClick = {
                            prefs.edit().clear().apply()
                            base = ""
                            path = HEALTH_PATH
                            result = ""
                        }) { Text("저장한 주소와 결과 지우기") }
                    }
                }
            }
        }
    }
}
