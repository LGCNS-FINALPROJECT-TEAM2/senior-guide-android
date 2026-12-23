package kr.co.lgcns.dotori.data.route

/** 커넥톰 한 칸에서 사용자가 할 일. 앱이 대신 누르지 않는다. */
internal enum class RouteAction {
    /** 테두리를 그린 곳을 사용자가 누른다. */
    TAP,

    /** 여러 항목 중 사용자가 직접 고른다. 대신 골라 주지 않는다. */
    PICK_BY_USER,

    /** 목표가 화면 밖에 있어 사용자가 화면을 민다. */
    SCROLL,

    /** 사용자가 글자를 직접 쓴다. */
    INPUT,
}

/**
 * 커넥톰의 길 하나. [from] 화면에서 [goal]을 하려면 [action]을 하고, 하고 나면 [next] 화면이 나온다.
 *
 * - [important]가 없으면 true로 본다. false면 말풍선 없이 테두리만 그린다(화면 명세 1219 「안내와 피드백」).
 * - [needsApproval]은 예매처럼 확인을 받는 단계다. important와 상관없이 말풍선을 유지한다.
 * - [targetVisible]이 있으면 목표가 화면에 보일 때(true)와 안 보일 때(false)를 나눈 길이다.
 */
internal data class RouteEdge(
    val id: String,
    val from: String,
    val goal: String,
    val action: RouteAction,
    val next: String?,
    val important: Boolean? = null,
    val needsApproval: Boolean = false,
    val targetVisible: Boolean? = null,
) {
    val isImportant: Boolean get() = important ?: true
}

/**
 * 기기에 저장한 앱 하나의 커넥톰. [of]로만 만든다. 손상된 지도는 만들지 않고 null을 돌려준다.
 * 손상된 지도를 일부라도 쓰지 않는 것이 3.5.1.1 완료 기준(「손상 커넥톰 사용 0건」)이다.
 */
internal class RouteMap private constructor(
    val app: String,
    val version: Int,
    val edges: List<RouteEdge>,
) {
    /** 지도에 등록된 화면 키. 길이 출발하는 화면만 등록 화면으로 본다. */
    val screens: Set<String> = edges.mapTo(mutableSetOf()) { it.from }

    companion object {
        /**
         * 받은 목록을 먼저 복사하고, 복사본으로 검사하고 보관한다.
         * 만든 뒤에 밖에서 원본 목록을 바꿔도 검사를 통과한 지도는 바뀌지 않는다(「손상 커넥톰 사용 0건」).
         */
        fun of(app: String, version: Int, edges: List<RouteEdge>): RouteMap? {
            val copy = edges.toList()
            return if (problems(app, version, copy).isEmpty()) RouteMap(app, version, copy) else null
        }

        /** 지도가 손상된 이유. 비어 있으면 쓸 수 있는 지도다. */
        fun problems(app: String, version: Int, edges: List<RouteEdge>): List<String> {
            val found = mutableListOf<String>()
            if (app.isBlank()) found += "앱 이름 없음"
            if (version < 1) found += "지도 판 번호 이상"
            if (edges.isEmpty()) found += "길 없음"
            edges.forEach { edge ->
                if (edge.id.isBlank() || edge.from.isBlank() || edge.goal.isBlank()) found += "빈 칸이 있는 길: ${edge.id}"
                if (edge.next != null && edge.next.isBlank()) found += "다음 화면이 빈 칸: ${edge.id}"
            }
            edges.groupBy { it.id }.filterValues { it.size > 1 }.keys.forEach { found += "같은 길 번호: $it" }
            val screens = edges.mapTo(mutableSetOf()) { it.from }
            edges.filter { it.next != null && it.next !in screens }.forEach { found += "지도에 없는 다음 화면: ${it.id} → ${it.next}" }
            // 같은 화면 · 같은 목표 · 같은 조건에 길이 둘이면 어느 쪽인지 정할 수 없다.
            edges.groupBy { Triple(it.from, it.goal, it.targetVisible) }
                .filterValues { it.size > 1 }
                .forEach { (key, _) -> found += "겹치는 길: ${key.first} ${key.second}" }
            // 보일 때와 안 보일 때로 나눈 길과 조건 없는 길이 섞이면 판단이 모호하다.
            edges.groupBy { it.from to it.goal }
                .filterValues { same -> same.any { it.targetVisible == null } && same.any { it.targetVisible != null } }
                .forEach { (key, _) -> found += "조건이 섞인 길: ${key.first} ${key.second}" }
            return found
        }
    }
}
