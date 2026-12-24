package kr.co.lgcns.dotori

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import kr.co.lgcns.dotori.guide.confirm.ReserveCard
import kr.co.lgcns.dotori.guide.confirm.ReserveChoice
import kr.co.lgcns.dotori.guide.confirm.ReserveConfirmFlow
import kr.co.lgcns.dotori.guide.confirm.ReserveJourney
import kr.co.lgcns.dotori.ui.component.Choice
import kr.co.lgcns.dotori.ui.confirm.ReserveConfirmCard
import kr.co.lgcns.dotori.ui.theme.DotoriTheme

/**
 * debug 빌드 전용 「313 시험」 화면(3.5.3.3). 수경님 3.5.3.2와 붙여 보기 전에 313 카드 상태와 두 선택의 전달을 확인한다.
 * 위 버튼으로 여정 상태를 바꾸고, 카드의 「수정하기」 · 「네, 맞아요」 · 「확인했어요」를 누르면 아래 기록에
 * 전달된 선택과 횟수, 예매 버튼 강조 가능 여부를 남긴다. 실제 앱 · 서버와는 연결하지 않는다.
 */
class ReserveLabActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            DotoriTheme {
                var log by remember { mutableStateOf("준비됨 · 위 버튼으로 313을 띄우세요") }
                var approveCount by remember { mutableIntStateOf(0) }
                var editCount by remember { mutableIntStateOf(0) }
                var nextId by remember { mutableIntStateOf(0) }
                val flow = remember {
                    ReserveConfirmFlow { confirmId, choice ->
                        if (choice == ReserveChoice.EDIT) editCount++ else approveCount++
                        log = "전달: onChoice($confirmId, $choice)"
                    }
                }
                var card by remember { mutableStateOf<ReserveCard?>(null) }
                var shown by remember { mutableIntStateOf(0) }
                val full = ReserveJourney("서울 → 대전", "12월 24일(목) 15:45", "18호차 6C, 어른 1명")
                fun open(next: ReserveCard) {
                    card = next
                    shown++
                    log = "313 표시: ${next::class.simpleName} (${flow.confirmId ?: "번호 없음"})"
                }
                Surface(Modifier.fillMaxSize()) {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedButton(onClick = { open(flow.show(full, "c-${++nextId}")) }) { Text("여정 다 읽음") }
                            OutlinedButton(onClick = { open(flow.show(full.copy(seat = null), "c-${++nextId}")) }) { Text("자리 못 읽음") }
                            OutlinedButton(onClick = { open(flow.show(ReserveJourney(), "c-${++nextId}")) }) { Text("못 읽음") }
                            OutlinedButton(onClick = { open(flow.show(full.copy(date = null), "c-${++nextId}")) }) { Text("날짜 못 읽음") }
                            OutlinedButton(onClick = {
                                // 204에서 「네, 맞아요」를 받은 뒤 313이 뜬 경우. 313은 204 승인과 따로 세므로 버튼을 누르기 전에는 전달이 없다.
                                open(flow.show(full, "c-${++nextId}"))
                                log = "204만 승인 → 313 표시(${flow.confirmId}), 아직 전달 없음"
                            }) { Text("204만 승인") }
                            OutlinedButton(onClick = { open(flow.checking()) }) { Text("확인 중") }
                            OutlinedButton(onClick = { open(flow.show(full.copy(date = "12월 24일(목) 16:15"), "c-${++nextId}")) }) { Text("날짜 바꿈") }
                            OutlinedButton(onClick = {
                                flow.close()
                                card = null
                                log = "화면 바뀜 → 313 지움"
                            }) { Text("화면 바뀜") }
                        }
                        Spacer(Modifier.weight(1f))
                        card?.let { current ->
                            ReserveConfirmCard(
                                card = current,
                                onChoice = { choice ->
                                    val delivered = if (choice == Choice.Primary) flow.approve() else flow.edit()
                                    if (!delivered) log = "무시(이미 골랐거나 확인 중)"
                                },
                                resetKey = shown,
                            )
                        }
                        Text(
                            "$log\n승인 ${approveCount}회 · 수정 ${editCount}회 · 예매 버튼 강조 ${if (flow.isApproved) "가능" else "불가"}",
                        )
                    }
                }
            }
        }
    }
}
