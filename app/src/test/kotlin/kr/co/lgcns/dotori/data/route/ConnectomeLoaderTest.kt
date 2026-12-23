package kr.co.lgcns.dotori.data.route

import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * 3.5.1.2 내장 커넥톰 읽기와 버전 확인.
 *
 * 「v6」가 붙은 시험은 앱에 넣은 실제 커넥톰 파일(ok01-korail-map_v6.json)을 그대로 읽는다.
 * 「모의」 시험은 그 파일을 한 군데 바꾼 사본이다. 둘 다 실제 기기 결과가 아니다.
 */
class ConnectomeLoaderTest {

    private val korail = "com.korail.talk"

    @Test
    fun v6LoadsForKorail715() {
        val load = ConnectomeLoader.load(KorailV6.text, korail, "7.1.5")
        assertTrue(load is ConnectomeLoad.Ready)
        val map = (load as ConnectomeLoad.Ready).map
        assertEquals(6, map.mapVersion)
        assertEquals("c3/0.4.0", map.schemaVersion)
        assertEquals(13, map.screens.size)
        assertEquals(24, map.edges.size)
        assertEquals("7.1.5", load.appVersion.toString())
    }

    @Test
    fun v6HasNoProblemsEvenThoughPaidScreenHasNoEdge() {
        // K7_PAID는 나가는 길이 없지만 screens에 있으니 정상 화면이다(석주님 12/22 답변 2번).
        assertEquals(emptyList<String>(), ConnectomeLoader.problems(KorailV6.map))
        assertTrue(KorailV6.map.edges.none { it.from == "K7_PAID" })
    }

    @Test
    fun v6UsesVersionNumbersNotText() {
        listOf("7.1.5", "7.1.6", "7.2.0", "7.10.0", "8", "7.1.5.0").forEach {
            assertTrue(it, ConnectomeLoader.load(KorailV6.text, korail, it) is ConnectomeLoad.Ready)
        }
        listOf("7.1.4", "7.0.9", "6.3.0", "7.1").forEach {
            assertEquals(it, ConnectomeLoad.Reason.VERSION_OUT_OF_RANGE, reasonOf(KorailV6.text, it))
        }
    }

    @Test
    fun unknownVersionIsNotUsed() {
        listOf(null, "", " ", "7.1.5-beta", "v7.1.5", "7..1", "7.1.x").forEach {
            assertEquals("$it", ConnectomeLoad.Reason.VERSION_UNKNOWN, reasonOf(KorailV6.text, it))
        }
    }

    @Test
    fun otherAppIsNotUsed() {
        val load = ConnectomeLoader.load(KorailV6.text, "com.sampleapp", "7.1.5")
        assertEquals(ConnectomeLoad.Reason.WRONG_APP, (load as ConnectomeLoad.Unusable).reason)
    }

    @Test
    fun mockUpperBoundIsIncluded() {
        val text = KorailV6.copy { it.copy(appVersionRange = Connectome.VersionRange("7.1.5", "7.2")) }
        assertTrue(ConnectomeLoader.load(text, korail, "7.2.0") is ConnectomeLoad.Ready)
        assertEquals(ConnectomeLoad.Reason.VERSION_OUT_OF_RANGE, reasonOf(text, "7.2.1"))
    }

    @Test
    fun mockDamagedMapsAreNeverUsed() {
        val v6 = KorailV6.map
        val damaged = mapOf(
            "읽을 수 없음" to "{\"schema_version\":",
            "빈 글" to "",
            "범위 없음" to KorailV6.copy { it.copy(appVersionRange = null) },
            "범위 숫자 아님" to KorailV6.copy { it.copy(appVersionRange = Connectome.VersionRange("7.x", null)) },
            "범위 거꾸로" to KorailV6.copy { it.copy(appVersionRange = Connectome.VersionRange("7.2", "7.1")) },
            "판 번호 0" to KorailV6.copy { it.copy(mapVersion = 0) },
            "C3 아님" to KorailV6.copy { it.copy(schemaVersion = "c2/1.0") },
            "다음 화면 미등록" to KorailV6.copy { m -> m.copy(edges = m.edges.map { if (it.id == "e02-departure") it.copy(to = "K9_NONE") else it }) },
            "출발 화면 미등록" to KorailV6.copy { m -> m.copy(edges = m.edges.map { if (it.id == "e02-departure") it.copy(from = "K9_NONE") else it }) },
            "같은 길 번호" to KorailV6.copy { m -> m.copy(edges = m.edges + m.edges.first()) },
            "같은 화면 키" to KorailV6.copy { m -> m.copy(screens = m.screens + m.screens.first()) },
            "모르는 행동" to KorailV6.copy { m -> m.copy(edges = m.edges.map { if (it.id == "e01-wait-loading") it.copy(action = "PAY") else it }) },
            "없는 일의 길" to KorailV6.copy { m -> m.copy(edges = m.edges.map { if (it.id == "e02-departure") it.copy(feature = "cancel_ticket") else it }) },
            "완료 화면 미등록" to KorailV6.copy { m -> m.copy(screens = m.screens.filter { it.key != "K7_PAID" }, edges = m.edges.filter { it.to != "K7_PAID" }) },
            "화면 없음" to KorailV6.copy { it.copy(screens = emptyList()) },
            // 석주님 #41 리뷰 ②: say는 필수 칸이다. 예매 단계 문구만 지운 사본.
            "안내 문구 없음" to KorailV6.copy { m -> m.copy(edges = m.edges.map { if (it.id == "e10-reserve") it.copy(say = null) else it }) },
        )
        damaged.forEach { (name, text) ->
            assertEquals(name, ConnectomeLoad.Reason.DAMAGED, reasonOf(text, "7.1.5"))
        }
        // 원본은 그대로 쓸 수 있다.
        assertEquals(emptyList<String>(), ConnectomeLoader.problems(v6))
    }

    @Test
    fun versionCompareIsNumeric() {
        fun v(s: String) = requireNotNull(AppVersion.parse(s))
        assertTrue(v("7.10.0") > v("7.9.9"))
        assertEquals(v("7.1"), v("7.1.0"))
        assertEquals(0, v("7.01.5").compareTo(v("7.1.5")))
        assertNull(AppVersion.parse("7.1.5 beta"))
    }

    private fun reasonOf(text: String, version: String?): ConnectomeLoad.Reason? =
        (ConnectomeLoader.load(text, korail, version) as? ConnectomeLoad.Unusable)?.reason
}

/** 앱에 넣은 코레일톡 커넥톰 v6 원본. 단위 시험은 app 폴더에서 돈다. */
internal object KorailV6 {
    private val json = Json { ignoreUnknownKeys = true }

    val text: String by lazy {
        listOf(File("src/main/assets/${ConnectomeLoader.KORAIL_ASSET}"), File("app/src/main/assets/${ConnectomeLoader.KORAIL_ASSET}"))
            .first { it.exists() }
            .readText(Charsets.UTF_8)
    }

    val map: Connectome by lazy { requireNotNull(ConnectomeLoader.parse(text)) }

    /** 원본을 한 군데 바꾼 모의 사본. */
    fun copy(change: (Connectome) -> Connectome): String = json.encodeToString(Connectome.serializer(), change(map))
}
