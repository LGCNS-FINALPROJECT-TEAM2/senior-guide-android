package kr.co.lgcns.dotori.guide.response

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** 3.5.2.1 인계용 시험 표본 5개(`c1/sample`)를 앱이 맞게 읽는지 본다. 실제 서버에서 받은 답이 아니다. */
class SampleResponsesTest {

    private fun sample(name: String): String =
        requireNotNull(javaClass.classLoader?.getResource("c1/sample/$name.response.json")) { "표본 없음: $name" }
            .readText()

    private fun assertQuestion(action: GuideAction, text: String, options: List<String>) {
        assertTrue("기대 Ask, 실제 $action", action is GuideAction.Ask)
        val ask = (action as GuideAction.Ask).ask
        assertEquals("QUESTION", ask.type)
        assertEquals(text, ask.text)
        assertEquals(options, ask.options)
    }

    @Test
    fun askAppShowsAppChoices() = assertQuestion(
        GuideResponseInterpreter.intent(sample("sample01-intent-ask-app")).action,
        "어떤 앱을 도와드릴까요?",
        listOf("코레일톡", "카카오톡", "배달의민족"),
    )

    @Test
    fun askTaskShowsTaskChoices() = assertQuestion(
        GuideResponseInterpreter.intent(sample("sample02-intent-ask-task")).action,
        "카카오톡에서 무엇을 도와드릴까요?",
        listOf("메시지 보내기", "사진 보내기"),
    )

    @Test
    fun askMoreShowsSauceChoices() = assertQuestion(
        GuideResponseInterpreter.next(sample("sample03-next-ask-more")).action,
        "소스를 골라야 해요. 어떤 소스로 할까요? 많이 팔린 건 랜치예요",
        listOf("랜치", "마요네즈"),
    )

    @Test
    fun askDateShowsDateChoices() = assertQuestion(
        GuideResponseInterpreter.intent(sample("sample05-intent-ask-date")).action,
        "며칠에 가세요?",
        listOf("오늘", "내일"),
    )

    @Test
    fun waitCarriesThreeSeconds() {
        val result = GuideResponseInterpreter.intent(sample("sample04-intent-wait"))

        assertEquals(GuideAction.Wait(3000, "AI_TIMEOUT", "잠깐만요, 알아보고 있어요"), result.action)
        assertEquals("sample-utt-04", result.key)
    }
}
