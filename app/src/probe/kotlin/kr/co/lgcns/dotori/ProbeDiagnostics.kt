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
    var lastApps by mutableStateOf<String?>(null)
        private set

    fun recordApps(apps: List<String>?) {
        lastApps = installedSummary(apps)
    }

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
internal fun installedSummary(apps: List<String>?): String {
    if (apps == null) return "조회 실패 · 설치 목록 생략"
    if (apps.isEmpty()) return "설치된 지원 앱 없음 · 빈 목록"
    val names = buildList {
        if (RAIL in apps) add("코레일톡")
        if (BAEMIN in apps) add("배달의민족")
    }
    return if (names.size == apps.size) names.joinToString(", ") else "지원 앱 목록 확인 필요"
}

internal fun candidateSummary(simulatePair: Boolean, lastApps: String?, preview: () -> List<String>?) = when {
    simulatePair -> "07 · 모의 후보 ${mockCandidates.size}개 · ${mockCandidates.joinToString()} · 요청에 반영 안 함"
    lastApps != null -> "07 · 마지막 발화 요청 · $lastApps"
    else -> "07 · 요청 전 설치 확인 · ${installedSummary(preview())}"
}
