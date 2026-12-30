package kr.co.lgcns.dotori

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
import kr.co.lgcns.dotori.guide.start.StartDate
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.intOrNull
import java.time.LocalDate

/** Only confirmed slots belong on a start card. The original request can predate an edit. */
internal fun railCardValues(goal: JsonObject?, today: LocalDate = LocalDate.now()): String? {
    val slots = goal?.get("slots") as? JsonObject ?: return null
    fun text(key: String) = (slots[key] as? JsonPrimitive)?.takeIf { it.isString }
        ?.content?.trim()?.takeIf { it.isNotEmpty() }
    val date = text("date")
    val day = date?.let { runCatching { LocalDate.parse(it) }.getOrNull() }
    val count = (slots["passengers"] as? JsonPrimitive)?.intOrNull?.takeIf { it > 0 }
    return StartDate.values(listOf(
        text("departure")?.let { "$it 출발" },
        text("arrival")?.let { "$it 도착" },
        date.takeIf { day == null },
        text("time"),
        count?.let { "${it}명" },
    ), day, today)
}

@Composable
internal fun GuidePanel(
    useMap: Boolean, chooseMap: (Boolean) -> Unit,
    reportScroll: Boolean, chooseReport: (Boolean) -> Unit,
    message: String, accepting: Boolean, options: List<String>, buttonsOnly: Boolean, card: kr.co.lgcns.dotori.guide.start.StartCard?,
    cardGoal: String, cardApp: String, cardValues: String?, goal: DotoriApplication.Goal, setup: Boolean, edit: () -> Unit,
    close: () -> Unit, retry: (() -> Unit)?, send: (String, String, String, GuideInput, Boolean) -> Unit, launch: () -> Unit,
) {
    var base by remember { mutableStateOf("") }
    var token by remember { mutableStateOf("") }
    var input by remember { mutableStateOf("") }
    var recordTestClicks by remember { mutableStateOf(false) }

    Dialog(close, DialogProperties(securePolicy = SecureFlagPolicy.SecureOn, dismissOnClickOutside = false)) {
        Surface {
            Column(Modifier.verticalScroll(rememberScrollState()).padding(16.dp)) {
                Text("일반 Debug · 첫 화면 안내")
                Text(message)
                if (accepting) {
                    if (setup) {
                        OutlinedTextField(base, { base = it }, singleLine = true, label = { Text("HTTPS 주소") })
                        OutlinedTextField(token, { token = it }, singleLine = true,
                            visualTransformation = PasswordVisualTransformation(), label = { Text("시험 인증") })
                        Text(goal.text)
                        Row { Checkbox(useMap, chooseMap); Text("내장 v6으로 좌석까지 안내") }
                        if (!useMap) Row {
                            Checkbox(reportScroll, chooseReport)
                            Text("스크롤 결과 전송 (지원 서버 시험용)")
                        }
                        Row {
                            Checkbox(recordTestClicks, { recordTestClicks = it })
                            Text("시험 계정에서만 배민 클릭 기록")
                        }
                        Button({
                            send(base, token, goal.text, GuideInput.valueOf(goal.mode.name), recordTestClicks)
                            token = ""
                            recordTestClicks = false
                        }) { Text("요청 전송") }
                    } else {
                        for (option in options) {
                            Button({ send("", "", option, GuideInput.BUTTON, false) }) {
                                Text(when (option) {
                                    "YES" -> "네"
                                    "NO" -> "아니요"
                                    else -> option
                                })
                            }
                        }
                        if (!buttonsOnly) {
                            OutlinedTextField(input, { input = it }, label = { Text("요청 또는 추가 답변") })
                            Button({
                                send("", "", input.trim(), GuideInput.TEXT, false)
                                input = ""
                            }, enabled = input.isNotBlank() && input.trim().length <= 500) { Text("전송") }
                        }
                    }
                }
                if (card != null) kr.co.lgcns.dotori.ui.start.StartCardView(
                    card, cardGoal, cardApp, cardValues, false,
                    onChoice = { if (it == kr.co.lgcns.dotori.ui.component.Choice.Primary) launch() else edit() },
                    onClose = close,
                )
                if (retry != null) Button(retry) { Text("다시 시도") }
                TextButton(close) { Text("안내 종료") }
            }
        }
    }
}
