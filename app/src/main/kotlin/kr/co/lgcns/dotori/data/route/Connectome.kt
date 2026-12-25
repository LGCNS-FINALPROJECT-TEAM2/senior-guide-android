package kr.co.lgcns.dotori.data.route

import android.content.Context
import android.content.pm.PackageManager
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject

/**
 * 앱에 내장한 커넥톰 한 판(C3 `c3/0.4.0`). 3.5.1.2에서 쓰는 칸만 읽고 나머지는 버린다.
 *
 * 화면 판별 조건(match)과 짚을 곳(selector)은 아직 해석하지 않고 원문 그대로 둔다.
 * 해석은 화면 판별 · 홈 칸 연결 작업에서 한다.
 */
@Serializable
internal data class Connectome(
    @SerialName("schema_version") val schemaVersion: String = "",
    @SerialName("package") val packageName: String = "",
    @SerialName("map_version") val mapVersion: Int = 0,
    @SerialName("app_version_range") val appVersionRange: VersionRange? = null,
    @SerialName("match_defaults") val matchDefaults: MatchDefaults = MatchDefaults(),
    @SerialName("risk_rules") val riskRules: List<RiskRule> = emptyList(),
    val features: List<Feature> = emptyList(),
    val screens: List<Screen> = emptyList(),
    val edges: List<Edge> = emptyList(),
) {
    @Serializable
    data class VersionRange(val from: String? = null, val to: String? = null)

    /** 화면 판별 기준. 토큰이 [minOverlap] 이상 맞고, 1등이 2등보다 [minMargin] 이상 앞서야 한다. */
    @Serializable
    data class MatchDefaults(
        @SerialName("min_overlap") val minOverlap: Double = 0.5,
        @SerialName("min_margin") val minMargin: Double = 0.2,
    )

    /** 이 글자가 든 버튼은 말하고 확인 뒤에 짚는다(예매 · 결제 · 구매). */
    @Serializable
    data class RiskRule(@SerialName("text_has") val textHas: List<String> = emptyList())

    @Serializable
    data class Feature(
        val key: String = "",
        val slots: List<String> = emptyList(),
        val route: List<String> = emptyList(),
        val done: Done? = null,
    )

    /** [screen]에 왔고, 그 전에 [after]를 지났으면 완료다. */
    @Serializable
    data class Done(val screen: String = "", val after: String? = null)

    @Serializable
    data class Screen(
        val key: String = "",
        val name: String = "",
        val match: JsonObject? = null,
        val risk: String = "NONE",
        @SerialName("sensitive_kind") val sensitiveKind: String? = null,
    )

    /** 길 하나. [feature]가 없으면 어느 일에나 쓰는 공통 길이다(석주님 12/22 답변 4번). */
    @Serializable
    data class Edge(
        val id: String = "",
        val feature: String? = null,
        val from: String = "",
        val to: String = "",
        val action: String = "",
        val selector: JsonObject? = null,
        /** 이 조건(예: {arrival})이 화면에 보일 때까지 되풀이하는 길이다. */
        @SerialName("repeat_until") val repeatUntil: String? = null,
        val say: String? = null,
        val important: Boolean? = null,
        val confirm: Boolean = false,
        val status: String = "",
        @SerialName("scroll") val scrollDirection: String? = null,
    ) {
        val isActive: Boolean get() = status == ACTIVE
    }

    /** 등록 화면 키. 나가는 길이 없는 화면(K7_PAID 등)도 등록 화면이다(석주님 12/22 답변 2번). */
    val screenKeys: Set<String> by lazy { screens.mapTo(linkedSetOf()) { it.key } }

    fun feature(key: String): Feature? = features.firstOrNull { it.key == key }

    fun screen(key: String): Screen? = screens.firstOrNull { it.key == key }

    /** 그 일의 정상 경로에서 [screen] 다음 화면. 경로에 없으면 null. */
    fun nextOnRoute(feature: String, screen: String): String? {
        val route = feature(feature)?.route ?: return null
        val at = route.indexOf(screen)
        return if (at < 0) null else route.getOrNull(at + 1)
    }

    /** [screen]에서 [feature]를 할 때 쓸 수 있는 길. ACTIVE이고, 그 일의 길이거나 공통 길이다. */
    fun usableEdges(screen: String, feature: String): List<Edge> =
        edges.filter { it.from == screen && it.isActive && (it.feature == null || it.feature == feature) }

    companion object {
        const val ACTIVE = "ACTIVE"

        /** 커넥톰 명세의 행동. WAIT는 로딩 · 결제처럼 기다리는 단계다(석주님 12/22 답변 3번). */
        val ACTIONS = setOf("TAP", "PICK_BY_USER", "SCROLL", "INPUT", "WAIT")
    }
}

/** 내장 커넥톰을 쓸 수 있는지 본 결과. [Unusable]이면 그 커넥톰을 하나도 쓰지 않는다. */
internal sealed interface ConnectomeLoad {

    data class Ready(val map: Connectome, val appVersion: AppVersion) : ConnectomeLoad

    data class Unusable(val reason: Reason, val problems: List<String> = emptyList()) : ConnectomeLoad

    enum class Reason {
        /** 읽을 수 없거나 손상된 커넥톰이다. */
        DAMAGED,

        /** 다른 앱의 커넥톰이다. */
        WRONG_APP,

        /** 대상 앱의 버전을 모른다(설치 안 됨, 숫자가 아닌 버전 등). */
        VERSION_UNKNOWN,

        /** 대상 앱 버전이 app_version_range 밖이다. */
        VERSION_OUT_OF_RANGE,
    }
}

/**
 * 내장 커넥톰을 읽고, 대상 앱 버전과 맞을 때만 쓰게 한다(3.5.1.2 「비호환 커넥톰 사용 0건 · 손상본 사용 0건」).
 * 순서: 읽기 → 손상 검사 → 앱 이름 → 버전. 하나라도 걸리면 [ConnectomeLoad.Unusable]이다.
 */
internal object ConnectomeLoader {

    /** 앱에 넣은 코레일톡 커넥톰. 서버 다운로드는 1월에 한다. */
    const val KORAIL_ASSET = "connectome/ok01-korail-map_v6.json"

    private val json = Json { ignoreUnknownKeys = true }

    fun load(text: String?, packageName: String, versionName: String?): ConnectomeLoad {
        val map = parse(text) ?: return unusable(ConnectomeLoad.Reason.DAMAGED, listOf("읽을 수 없음"))
        val problems = problems(map)
        if (problems.isNotEmpty()) return unusable(ConnectomeLoad.Reason.DAMAGED, problems)
        if (map.packageName != packageName) {
            return unusable(ConnectomeLoad.Reason.WRONG_APP, listOf("${map.packageName} ≠ $packageName"))
        }
        val version = AppVersion.parse(versionName)
            ?: return unusable(ConnectomeLoad.Reason.VERSION_UNKNOWN, listOf("versionName: ${versionName ?: "없음"}"))
        val range = requireNotNull(rangeOf(map)) // problems()가 비었으면 범위는 읽힌다.
        if (version !in range) {
            return unusable(ConnectomeLoad.Reason.VERSION_OUT_OF_RANGE, listOf("$version ∉ ${map.appVersionRange}"))
        }
        return ConnectomeLoad.Ready(map, version)
    }

    /** 기기에서 읽는다. 대상 앱이 없거나 보이지 않으면 버전을 모르는 것으로 본다. */
    fun loadInstalled(context: Context, asset: String, packageName: String): ConnectomeLoad {
        val text = runCatching { context.assets.open(asset).bufferedReader(Charsets.UTF_8).use { it.readText() } }.getOrNull()
        return load(text, packageName, installedVersionName(context, packageName))
    }

    fun installedVersionName(context: Context, packageName: String): String? = try {
        context.packageManager.getPackageInfo(packageName, 0).versionName
    } catch (_: PackageManager.NameNotFoundException) {
        null
    }

    fun parse(text: String?): Connectome? =
        text?.let { runCatching { json.decodeFromString(Connectome.serializer(), it) }.getOrNull() }

    fun rangeOf(map: Connectome): AppVersionRange? {
        val range = map.appVersionRange ?: return null
        val from = AppVersion.parse(range.from) ?: return null
        val to = range.to?.let { AppVersion.parse(it) ?: return null }
        if (to != null && to < from) return null
        return AppVersionRange(from, to)
    }

    /** 손상된 이유. 비어 있으면 쓸 수 있다. 등록 화면 검사는 screens 목록 기준이다(석주님 12/22 답변 2번). */
    fun problems(map: Connectome): List<String> {
        val found = mutableListOf<String>()
        if (!map.schemaVersion.startsWith("c3/")) found += "C3 판이 아님: ${map.schemaVersion}"
        if (map.packageName.isBlank()) found += "앱 이름 없음"
        if (map.mapVersion < 1) found += "지도 판 번호 이상"
        if (rangeOf(map) == null) found += "호환 버전 범위를 읽을 수 없음: ${map.appVersionRange}"

        if (map.screens.isEmpty()) found += "화면 없음"
        map.screens.filter { it.key.isBlank() }.forEach { _ -> found += "이름 없는 화면" }
        map.screens.groupBy { it.key }.filterValues { it.size > 1 }.keys.forEach { found += "같은 화면 키: $it" }
        val screens = map.screenKeys

        if (map.edges.isEmpty()) found += "길 없음"
        map.edges.groupBy { it.id }.filterValues { it.size > 1 }.keys.forEach { found += "같은 길 번호: $it" }
        val features = map.features.mapTo(mutableSetOf()) { it.key }
        map.edges.forEach { edge ->
            if (edge.id.isBlank()) found += "번호 없는 길"
            if (edge.from !in screens) found += "등록 안 된 출발 화면: ${edge.id} ${edge.from}"
            if (edge.to !in screens) found += "등록 안 된 다음 화면: ${edge.id} → ${edge.to}"
            if (edge.action !in Connectome.ACTIONS) found += "모르는 행동: ${edge.id} ${edge.action}"
            if (edge.feature != null && edge.feature !in features) found += "없는 일의 길: ${edge.id} ${edge.feature}"
            if (edge.status.isBlank()) found += "상태 없는 길: ${edge.id}"
            // say는 커넥톰 명세 v1.12의 필수 칸이다(석주님 #41 리뷰 ②). 공백뿐인 문구는 확인 단계에서 짚지 않는 것으로 막는다.
            if (edge.say == null) found += "안내 문구 없는 길: ${edge.id}"
        }

        map.features.groupBy { it.key }.filterValues { it.size > 1 }.keys.forEach { found += "같은 일: $it" }
        map.features.forEach { feature ->
            if (feature.key.isBlank()) found += "이름 없는 일"
            feature.route.filter { it !in screens }.forEach { found += "경로에 등록 안 된 화면: ${feature.key} $it" }
            feature.done?.let { done ->
                if (done.screen !in screens) found += "완료 화면이 등록 안 됨: ${feature.key} ${done.screen}"
                if (done.after != null && done.after !in screens) found += "완료 전 화면이 등록 안 됨: ${feature.key} ${done.after}"
            }
        }
        return found
    }

    private fun unusable(reason: ConnectomeLoad.Reason, problems: List<String>) = ConnectomeLoad.Unusable(reason, problems)
}
