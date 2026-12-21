package kr.co.lgcns.dotori.data.route

import java.io.File
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.boolean
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

/**
 * 석주가 준비한 코레일톡 표본(docs/development/rail-route-cases.json, 예시 지도 4판)을 읽는다.
 * 모의 입력이라 서버 요청에는 쓰지 않는다. 12/22 실제 지도와 대조하기 전까지 실측으로 세지 않는다.
 */
internal object RailRouteCases {

    data class RouteCase(val scenario: String, val screen: String, val edge: String?, val action: String, val next: String?) {
        /** 「arrival_visible」 → 목표 arrival, 화면에 보임 */
        val goal: String get() = scenario.substringBefore('_')
        val targetVisible: Boolean?
            get() = when (scenario.substringAfter('_', "")) {
                "visible" -> true
                "offscreen" -> false
                else -> null
            }
    }

    data class LoginCase(val required: Boolean, val state: String, val expected: String)

    private val root: JsonObject by lazy {
        // 단위 시험은 app 폴더에서 실행된다.
        val file = listOf(File("../docs/development/rail-route-cases.json"), File("docs/development/rail-route-cases.json"))
            .first { it.exists() }
        Json.parseToJsonElement(file.readText()).jsonObject
    }

    val mapVersion: Int get() = root.getValue("source").jsonObject.getValue("map_version").jsonPrimitive.int

    val routes: List<RouteCase> by lazy {
        root.getValue("routes").jsonArray.map { item ->
            val o = item.jsonObject
            val expected = o.getValue("expected").jsonObject
            RouteCase(
                scenario = o.getValue("scenario").jsonPrimitive.content,
                screen = o.getValue("screen").jsonPrimitive.content,
                edge = expected["edge"]?.jsonPrimitive?.contentOrNull,
                action = expected.getValue("action").jsonPrimitive.content,
                next = expected["next"]?.jsonPrimitive?.contentOrNull,
            )
        }
    }

    val loginCases: List<LoginCase> by lazy {
        root.getValue("loginCases").jsonArray.map { item ->
            val o = item.jsonObject
            LoginCase(
                required = o.getValue("loginRequired").jsonPrimitive.boolean,
                state = o.getValue("loginState").jsonPrimitive.content,
                expected = o.getValue("expected").jsonPrimitive.content,
            )
        }
    }

    /**
     * 표본의 길로 만든 시험용 지도. 도착역 진입(e03b)은 important false로 둔다(rail-screen-check.md 3번).
     * 나머지는 important를 비워 둔다(없으면 true).
     */
    fun map(): RouteMap = requireNotNull(RouteMap.of("korail", mapVersion, edges())) { "표본 지도가 손상됨" }

    fun edges(): List<RouteEdge> = routes.filter { it.edge != null }.map { case ->
        RouteEdge(
            id = case.edge!!,
            from = case.screen,
            goal = case.goal,
            action = RouteAction.valueOf(case.action),
            next = case.next,
            important = if (case.edge == "e03b-arrival") false else null,
            targetVisible = case.targetVisible,
        )
    }
}
