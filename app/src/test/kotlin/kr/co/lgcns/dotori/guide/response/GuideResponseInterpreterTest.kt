package kr.co.lgcns.dotori.guide.response

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 예시 파일은 senior-guide-backend `contracts/examples/korail`의 C1 0.11.0본(커밋 070979c)을 그대로 옮겼다.
 * 플랫폼(김우진) 12/17 답변: 18일 통합은 0.11.0 기준이고, 아래 10개는 0.14.0과 내용이 같다.
 * ok04와 fail02의 confidence만 0.17.5본(0.92 · 0.91)으로 맞췄다.
 */
class GuideResponseInterpreterTest {

    private fun example(name: String): String =
        requireNotNull(javaClass.classLoader?.getResource("c1/korail/$name.response.json")) { "예시 없음: $name" }
            .readText()

    private inline fun <reified T : GuideAction> GuideAction.expect(): T {
        assertTrue("기대 ${T::class.simpleName}, 실제 $this", this is T)
        return this as T
    }

    // ---------- 합의한 예시 10개 ----------

    @Test
    fun ok04NextGuideHighlightsTarget() {
        val result = GuideResponseInterpreter.next(example("ok04-next-ai"))

        val action = result.action.expect<GuideAction.Highlight>()
        assertEquals(3, action.target.idx)
        assertEquals(TapPolicy.GUIDE, action.tapPolicy)
        assertEquals("'출발'을 누르세요", action.say)
        assertEquals("6f0d2c1e-0003", result.requestId)
        assertEquals("snap_0001", result.key)
    }

    @Test
    fun ok02IntentAskShowsConfirmQuestion() {
        val result = GuideResponseInterpreter.intent(example("ok02-intent-voice"))

        val action = result.action.expect<GuideAction.Ask>()
        assertEquals("CONFIRM", action.ask.type)
        assertEquals(listOf("YES", "NO"), action.ask.options)
        assertEquals("utt_0001", result.key)
    }

    @Test
    fun ok03IntentOpensApp() {
        val action = GuideResponseInterpreter.intent(example("ok03-intent-yes")).action

        val open = action.expect<GuideAction.OpenApp>()
        assertEquals("com.korail.talk", open.packageName)
        assertNull(open.deeplink)
    }

    @Test
    fun ok09EndIsDone() {
        val action = GuideResponseInterpreter.end(example("ok09-end")).action

        assertFalse(action.expect<GuideAction.Done>().userCancelled)
    }

    @Test
    fun fail01NextWaitCarriesRetryAfter() {
        val result = GuideResponseInterpreter.next(example("fail01-next-ai-timeout"))

        val wait = result.action.expect<GuideAction.Wait>()
        assertEquals(3000L, wait.retryAfterMs)
        assertEquals("AI_TIMEOUT", wait.reason)
        assertEquals("snap_0008", result.key)
    }

    @Test
    fun fail02NextRetryReturnsGuide() {
        val result = GuideResponseInterpreter.next(example("fail02-next-waiting"))

        result.action.expect<GuideAction.Highlight>()
        assertEquals("snap_0008", result.key)
    }

    @Test
    fun fail03NextGiveUpIsPickByUserWithRetryButton() {
        val pick = GuideResponseInterpreter.next(example("fail03-next-give-up")).action
            .expect<GuideAction.PickByUser>()

        assertEquals("AI_RETRY_EXHAUSTED", pick.reason)
        assertTrue(pick.canRetry)
    }

    @Test
    fun fail09IntentWaitCarriesRetryAfter() {
        val result = GuideResponseInterpreter.intent(example("fail09-intent-wait"))

        assertEquals(3000L, result.action.expect<GuideAction.Wait>().retryAfterMs)
        assertEquals("utt_0001", result.key)
    }

    @Test
    fun fail10IntentRetryReturnsAsk() {
        val result = GuideResponseInterpreter.intent(example("fail10-intent-waiting"))

        result.action.expect<GuideAction.Ask>()
        assertEquals("utt_0001", result.key)
    }

    @Test
    fun fail11IntentGiveUpIsAskWithReason() {
        val ask = GuideResponseInterpreter.intent(example("fail11-intent-give-up")).action
            .expect<GuideAction.Ask>()

        assertEquals("AI_RETRY_EXHAUSTED", ask.reason)
        assertEquals("QUESTION", ask.ask.type)
    }

    // ---------- 모르는 값 · 빠진 칸 ----------

    @Test
    fun unknownStatusIsRejected() {
        val body = """{"requestId":"r","snapshotId":"s","status":"JUMP","target":{"idx":1}}"""

        val reject = GuideResponseInterpreter.next(body).action.expect<GuideAction.Reject>()
        assertEquals(RejectCause.UNKNOWN_VALUE, reject.cause)
    }

    @Test
    fun unknownTapPolicyIsRejectedInsteadOfHighlighting() {
        val body = """{"requestId":"r","snapshotId":"s","status":"GUIDE","target":{"idx":1},"tapPolicy":"AUTO_TAP"}"""

        assertEquals(
            RejectCause.UNKNOWN_VALUE,
            GuideResponseInterpreter.next(body).action.expect<GuideAction.Reject>().cause,
        )
    }

    @Test
    fun optionalFieldsMayBeOmitted() {
        // 실제 서버는 값이 없는 target · confidence · source 등을 빼고 보낼 수 있다(김우진 12/17).
        val body = """{"requestId":"r","snapshotId":"s","status":"PICK_BY_USER","reason":"AI_UNSURE"}"""

        val pick = GuideResponseInterpreter.next(body).action.expect<GuideAction.PickByUser>()
        assertFalse(pick.canRetry)
    }

    @Test
    fun unknownExtraFieldsAreIgnored() {
        val body = """{"requestId":"r","snapshotId":"s","status":"GUIDE","source":"MAP","target":{"idx":2},"newField":{"a":1}}"""

        GuideResponseInterpreter.next(body).action.expect<GuideAction.Highlight>()
    }

    @Test
    fun brokenJsonIsUnreadable() {
        val result = GuideResponseInterpreter.next("""{"requestId":"r","status":""")

        assertEquals(RejectCause.UNREADABLE, result.action.expect<GuideAction.Reject>().cause)
        assertNull(result.requestId)
    }

    @Test
    fun missingRequiredIdIsUnreadable() {
        val body = """{"snapshotId":"s","status":"GUIDE","target":{"idx":1}}"""

        assertEquals(
            RejectCause.UNREADABLE,
            GuideResponseInterpreter.next(body).action.expect<GuideAction.Reject>().cause,
        )
    }

    // ---------- status에 필요한 칸 ----------

    @Test
    fun waitWithoutRetryAfterIsRejected() {
        val body = """{"requestId":"r","snapshotId":"s","status":"WAIT","reason":"AI_TIMEOUT"}"""

        assertEquals(
            RejectCause.CONTRACT_MISMATCH,
            GuideResponseInterpreter.next(body).action.expect<GuideAction.Reject>().cause,
        )
    }

    @Test
    fun guideWithBothTargetAndScrollIsRejected() {
        val body = """{"requestId":"r","snapshotId":"s","status":"GUIDE","target":{"idx":1},"scroll":{"dir":"NEXT"}}"""

        GuideResponseInterpreter.next(body).action.expect<GuideAction.Reject>()
    }

    @Test
    fun guideWithNeitherTargetNorScrollIsRejected() {
        val body = """{"requestId":"r","snapshotId":"s","status":"GUIDE","target":null}"""

        GuideResponseInterpreter.next(body).action.expect<GuideAction.Reject>()
    }

    @Test
    fun guideScrollWithoutModeDefaultsToAuto() {
        val body = """{"requestId":"r","snapshotId":"s","status":"GUIDE","scroll":{"dir":"NEXT"}}"""

        val scroll = GuideResponseInterpreter.next(body).action.expect<GuideAction.Scroll>()
        assertTrue(scroll.forward)
        assertTrue(scroll.auto)
    }

    @Test
    fun confirmThenGuideNeedsConfirmedId() {
        val body = """{"requestId":"r","snapshotId":"s","status":"GUIDE","target":{"idx":1},"tapPolicy":"CONFIRM_THEN_GUIDE"}"""

        GuideResponseInterpreter.next(body).action.expect<GuideAction.Reject>()
    }

    @Test
    fun confirmDoesNotHighlightYet() {
        val body = """{"requestId":"r","snapshotId":"s","status":"CONFIRM","source":"MAP","target":{"idx":7},
            "confirm":{"confirmId":"c1","say":"28,600원 예매 버튼이에요. 누를까요?","kind":"BOOK"}}"""

        val confirm = GuideResponseInterpreter.next(body).action.expect<GuideAction.ConfirmBeforeTap>()
        assertEquals("c1", confirm.confirm.confirmId)
    }

    @Test
    fun stopScreenBlockedNeedsBlocked() {
        val missing = """{"requestId":"r","snapshotId":"s","status":"STOP","reason":"SCREEN_BLOCKED"}"""
        val ok = """{"requestId":"r","snapshotId":"s","status":"STOP","reason":"SCREEN_BLOCKED",
            "blocked":{"reason":"SOLD_OUT","message":"이 열차는 매진이에요"}}"""

        GuideResponseInterpreter.next(missing).action.expect<GuideAction.Reject>()
        assertEquals("SOLD_OUT", GuideResponseInterpreter.next(ok).action.expect<GuideAction.Stop>().blocked?.reason)
    }

    @Test
    fun pickByUserIgnoresChoicesOfAnyCount() {
        for (choices in listOf("", ""","choices":[]""", ""","choices":[{"idx":1}]""", ""","choices":[{"idx":1},{"idx":2},{"idx":3}]""")) {
            val body = """{"requestId":"r","snapshotId":"s","status":"PICK_BY_USER","reason":"AI_UNSURE","say":"직접 골라 주세요"$choices}"""
            assertEquals(GuideAction.PickByUser("AI_UNSURE", canRetry = false, say = "직접 골라 주세요"), GuideResponseInterpreter.next(body).action)
        }
    }

    // ---------- 확신도 0.9(C1 0.17.0) ----------

    private fun pointed(status: String, extra: String): GuideAction {
        val confirm = if (status == "CONFIRM") ""","confirm":{"confirmId":"c1","say":"누를까요?","kind":"BOOK"}""" else ""
        return GuideResponseInterpreter.next(
            """{"requestId":"r","snapshotId":"s","status":"$status","target":{"idx":7},"say":"'예매'를 누르세요"$confirm$extra}""",
        ).action
    }

    @Test
    fun unsureAiNeverPointsAndTurnsIntoDirectPick() {
        val unsure = GuideAction.PickByUser("AI_UNSURE", canRetry = false, say = null)
        for (status in listOf("GUIDE", "CONFIRM")) {
            for (source in listOf(""","source":"AI"""", ""","source":"LEARN"""", "")) {
                for (score in listOf("", ""","confidence":null""", ""","confidence":0""", ""","confidence":0.89""", ""","confidence":0.8999""")) {
                    assertEquals("$status$source$score", unsure, pointed(status, source + score))
                }
                assertFalse(pointed(status, """$source,"confidence":0.9""") is GuideAction.PickByUser)
            }
        }
    }

    @Test
    fun mapAndRuleDoNotUseTheScore() {
        for (source in listOf("MAP", "RULE")) {
            pointed("GUIDE", ""","source":"$source"""").expect<GuideAction.Highlight>()
            pointed("CONFIRM", ""","source":"$source","confidence":0.1""").expect<GuideAction.ConfirmBeforeTap>()
        }
    }

    @Test
    fun scoreIsOnlyForPointingAtATarget() {
        val scroll = """{"requestId":"r","snapshotId":"s","status":"GUIDE","source":"AI","confidence":0.5,"scroll":{"dir":"NEXT"}}"""
        GuideResponseInterpreter.next(scroll).action.expect<GuideAction.Scroll>()
    }

    @Test
    fun intentNeverAcceptsConfirm() {
        val body = """{"sessionId":"g","requestId":"r","utteranceId":"u","status":"CONFIRM"}"""

        GuideResponseInterpreter.intent(body).action.expect<GuideAction.Reject>()
    }

    @Test
    fun intentGuideWithNoticesContinues() {
        val body = """{"sessionId":"g","requestId":"r","utteranceId":"u","status":"GUIDE",
            "notices":[{"reason":"DEVICE_SETTING","text":"글자 크기는 휴대폰 설정에서 바꿔 주세요"}]}"""

        assertEquals(1, GuideResponseInterpreter.intent(body).action.expect<GuideAction.Notify>().notices.size)
    }

    @Test
    fun doneWithUserCancelledIsMarked() {
        val body = """{"sessionId":"g","requestId":"r","utteranceId":"u","status":"DONE","reason":"USER_CANCELLED"}"""

        assertTrue(GuideResponseInterpreter.intent(body).action.expect<GuideAction.Done>().userCancelled)
    }
}
