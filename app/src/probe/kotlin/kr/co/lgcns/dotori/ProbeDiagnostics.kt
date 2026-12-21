package kr.co.lgcns.dotori

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

/** No raw identifiers, payloads, authorization or speech in the diagnostic state. */
internal class ProbeDiagnostics {
    var rail by mutableStateOf<RailEvidence?>(null)

    var retries by mutableIntStateOf(0)
        private set
    var consistent by mutableStateOf(true)
        private set
    var ends by mutableIntStateOf(0)
        private set
    var cancellations by mutableIntStateOf(0)
        private set

    fun retry(matches: Boolean) {
        retries++
        consistent = consistent && matches
    }

    fun sentEnd() { ends++ }
    fun cancelled() { cancellations++ }

    fun summary(): String {
        val comparison = when {
            retries == 0 -> "미발생"
            consistent -> "일치"
            else -> "불일치"
        }
        return "재조회 ${retries}회 · 번호 규칙 $comparison · 직접 취소 ${cancellations}회 · 종료 호출 ${ends}회"
    }
}

// 07 exercises the multiple-candidate branch without inventing installed packages.
private val mockCandidates = listOf("모의 앱 A", "모의 앱 B")
internal fun candidateSummary(simulatePair: Boolean, railInstalled: Boolean) = when {
    simulatePair -> "07 · 모의 후보 ${mockCandidates.size}개 · ${mockCandidates.joinToString()} · 설치 여부와 무관"
    railInstalled -> "07 · 실제 코레일톡 설치 확인"
    else -> "07 · 실제 코레일톡 설치 미확인"
}
