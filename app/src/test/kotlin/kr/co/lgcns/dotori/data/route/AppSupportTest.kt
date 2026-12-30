package kr.co.lgcns.dotori.data.route

import org.junit.Assert.assertEquals
import org.junit.Test

/** 응답 예시는 백엔드 `contracts/examples/apps`(C3 0.6.5)를 그대로 옮긴 것이다. */
class AppSupportTest {
    private fun example(name: String) =
        requireNotNull(javaClass.getResource("/c3/$name.response.json")).readText()

    @Test fun contractExamplesSeparateStartAndRefusal() {
        assertEquals(AppSupport.Supported, AppSupport.read("com.korail.talk", example("ok01-supported")))
        assertEquals(AppSupport.Learning, AppSupport.read("com.example.bus", example("ok02-learning")))
        assertEquals(AppSupport.Refused("이 앱은 지금 안내를 잠시 멈췄어요. 직접 해 주세요"),
            AppSupport.read("com.example.shop", example("ok03-blocked")))
        assertEquals(AppSupport.Refused("은행 앱은 안전을 위해 안내하지 않아요"),
            AppSupport.read("com.example.bank", example("ok04-excluded")))
    }

    @Test fun unagreedOrUnreadableAnswerIsHeld() {
        fun support(value: String) = """{"package":"a.b","category":null,"support":$value}"""
        for (raw in listOf(support("\"NOT_YET\""), support("\"CHECKING\""), support("\"learning\""), support("null"),
            support("1"), """{"package":"a.b"}""", "[]", "not json", "")) {
            assertEquals(raw, AppSupport.Hold, AppSupport.read("a.b", raw))
        }
        assertEquals("다른 앱의 답", AppSupport.Hold, AppSupport.read("a.c", support("\"LEARNING\"")))
    }

    @Test fun refusalWithoutReasonStillRefuses() {
        for (reason in listOf("", ""","reason":null""", ""","reason":" """")) {
            assertEquals(AppSupport.Refused(AppSupport.DEFAULT_REFUSAL),
                AppSupport.read("a.b", """{"package":"a.b","support":"BLOCKED"$reason}"""))
        }
    }
}
