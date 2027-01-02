package kr.co.lgcns.dotori.perception.parser

import kr.co.lgcns.dotori.data.remote.toMapless
import kr.co.lgcns.dotori.data.remote.MaplessScreen
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.boolean
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.int
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.add
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.putJsonObject
import kr.co.lgcns.dotori.data.remote.GuideSender
import kr.co.lgcns.dotori.guide.wait.Cancelable
import kr.co.lgcns.dotori.guide.response.C1Target
import kr.co.lgcns.dotori.guide.response.GuideAction
import kr.co.lgcns.dotori.guide.response.GuideResponseInterpreter
import kr.co.lgcns.dotori.perception.bounds.PixelBox
import kr.co.lgcns.dotori.perception.bounds.Position
import kr.co.lgcns.dotori.perception.privacy.BaeminLabel
import kr.co.lgcns.dotori.perception.privacy.isBaeminOptionFooterAddLabel
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okio.Buffer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class BaeminScreenTest {
    private val viewport = PixelBox(0, 0, 1080, 2340)
    private val button = PixelBox(30, 100, 350, 180)
    private val label = PixelBox(40, 115, 300, 160)

    @Test fun redactedStoreAndMenuLabelsResolveToTheirOriginalClickableRows() {
        val stores = fixture("bQuery")
        val menus = fixture("bMenu")

        assertEquals(117, stores.candidates.single { it.idx == 121 }.parentIdx)
        assertEquals(Position.Highlight(PixelBox(0, 1177, 1080, 1681)), reply(stores, 121))
        assertEquals(25, menus.candidates.single { it.idx == 30 }.parentIdx)
        assertEquals(Position.Highlight(PixelBox(0, 721, 1080, 1289)), reply(menus, 30))
        assertEquals(Position.Highlight(PixelBox(906, 944, 1041, 1079)), reply(menus, 38))
        assertEquals(Position.Highlight(PixelBox(906, 1512, 1041, 1647)), reply(menus, 50))
    }

    @Test fun redactedOptionRowsStaySeparateAndDisabledQuantityIsExcluded() {
        val options = fixture("bOption")

        assertEquals(Position.Highlight(PixelBox(0, 1703, 1080, 1889)), reply(options, 53))
        assertEquals(Position.Highlight(PixelBox(0, 1889, 1080, 2020)), reply(options, 59))
        assertEquals(Position.Hold.MISSING, reply(options, 31))
        assertEquals(Position.Hold.MISSING, reply(options, 250))
    }

    @Test fun collectedIndicesAreUniqueAndTheInputSubtreeCannotSupplyTargets() {
        val live = listOf(
            BaeminNode(null, viewport),
            BaeminNode(0, button, clickable = true, editable = true),
            BaeminNode(1, label, clickable = true, hasLabel = true),
            BaeminNode(0, button, clickable = true),
            BaeminNode(3, button),
            BaeminNode(4, label, hasLabel = true),
        )
        val screen = screen("current", live)
        assertEquals(listOf(3, 5), screen.candidates.map { it.idx })
        assertEquals(3, screen.candidates.last().parentIdx)
        assertEquals(Position.Highlight(button), reply(screen, 5))
        assertEquals(Position.Hold.MISSING, reply(screen, 1))
        assertEquals(Position.Hold.MISSING, reply(screen, 2))
        assertFalse(screen.candidates.any { it.idx == 4 })
    }

    @Test fun anUnavailableClickableChildDoesNotPassItsLabelToAnOuterButton() {
        val live = listOf(
            BaeminNode(null, button, clickable = true),
            BaeminNode(0, label, clickable = true, visible = false),
            BaeminNode(1, label, hasLabel = true),
        )
        val screen = screen("current", live)
        assertEquals(listOf(0), screen.candidates.map { it.idx })
        assertEquals(Position.Hold.MISSING, reply(screen, 2))
    }

    @Test fun newlyCollectedScreenRejectsAnOldReplyEvenWhenTheIndexIsReused() {
        val before = screen("first", listOf(BaeminNode(null, button, clickable = true)))
        val moved = button.copy(top = 300, bottom = 380)
        val after = screen("second", listOf(BaeminNode(null, moved, clickable = true)))

        assertEquals(Position.Highlight(button), reply(before, 0))
        assertEquals(Position.Hold.STALE, reply(after, 0, responseSnapshot = before.snapshotId))
        assertEquals(Position.Highlight(moved), reply(after, 0))
    }

    @Test fun popupCloseAndBannerCloseKeepSeparateMembershipAndClickOwners() {
        val popup = fixture("bCurrent", "/device/baemin-popup-structure-1221.json")
        val dismissed = fixture("bNoPopup", "/device/baemin-popup-structure-1221.json")
        val candidates = popup.candidates.associateBy { it.idx }

        assertEquals(true, candidates.getValue(111).isPopup)
        assertEquals(true, candidates.getValue(107).isPopup)
        assertEquals(true, candidates.getValue(16).isPopup)
        assertFalse(candidates.getValue(16).clickable)
        assertNull(candidates.getValue(16).parentIdx)
        assertEquals(Position.Hold.MISSING, reply(popup, 16))
        assertEquals(true, candidates.getValue(112).isPopup)
        assertEquals(111, candidates.getValue(112).parentIdx)
        assertFalse(candidates.getValue(112).clickable)
        assertEquals(false, candidates.getValue(200).isPopup)
        assertEquals(false, candidates.getValue(201).isPopup)
        assertEquals(200, candidates.getValue(201).parentIdx)
        assertNull(candidates.getValue(7).isPopup)
        assertEquals(Position.Highlight(PixelBox(903, 260, 1038, 395)), reply(popup, 112))
        assertEquals(Position.Hold.COVERED, reply(popup, 200))
        assertEquals(Position.Hold.STALE, reply(dismissed, 111, popup.snapshotId))
        assertEquals(Position.Highlight(PixelBox(900, 2039, 1035, 2174)), reply(dismissed, 95))
    }

    @Test fun oneMockNextRequestIncludesBothCloseButtonsAndOmitsUnknownMembership() {
        val popup = fixture("bCurrent", "/device/baemin-popup-structure-1221.json")
        val selectedIds = setOf(7, 16, 107, 111, 112, 200, 201)
        val body = buildJsonObject {
            put("sessionId", "mock-session")
            put("requestId", "mock-next")
            put("snapshotId", popup.snapshotId)
            put("stuck", "NONE")
            putJsonObject("app") {
                put("package", "com.sampleapp")
                put("versionName", "16.36.1")
                put("versionCode", 1)
            }
            putJsonObject("screen") {
                putJsonArray("elements") {
                    for (candidate in popup.candidates.filter { it.idx in selectedIds }) {
                        add(buildJsonObject {
                            put("idx", candidate.idx)
                            put("role", if (candidate.clickable) "BUTTON" else "TEXT")
                            put("src", "A11Y")
                            put("clickable", candidate.clickable)
                            putJsonArray("bounds") { candidate.bounds.pixels().forEach { add(it) } }
                            candidate.parentIdx?.let { put("parentIdx", it) }
                            candidate.isPopup?.let { put("isPopup", it) }
                        })
                    }
                }
            }
        }
        val request = Request.Builder().url("https://example.invalid/v1/guide/next")
            .post(body.toString().toRequestBody("application/json".toMediaType())).build()
        var sent = 0
        val mock = GuideSender { actual, respond ->
            sent++
            assertEquals("/v1/guide/next", actual.url.encodedPath)
            val buffer = Buffer()
            requireNotNull(actual.body).writeTo(buffer)
            val parsed = Json.parseToJsonElement(buffer.readUtf8()).jsonObject
            val elements = parsed.getValue("screen").jsonObject.getValue("elements").jsonArray
                .map { it.jsonObject }
            val byId = elements.associateBy { it.getValue("idx").jsonPrimitive.int }
            assertEquals(selectedIds, byId.keys)
            assertEquals(selectedIds.size, elements.size)
            assertEquals(true, byId.getValue(111).getValue("isPopup").jsonPrimitive.boolean)
            assertEquals(false, byId.getValue(200).getValue("isPopup").jsonPrimitive.boolean)
            assertEquals(true, byId.getValue(16).getValue("isPopup").jsonPrimitive.boolean)
            assertFalse("parentIdx" in byId.getValue(16))
            assertFalse("isPopup" in byId.getValue(7))
            assertEquals(false, byId.getValue(112).getValue("clickable").jsonPrimitive.boolean)
            assertEquals(111, byId.getValue(112).getValue("parentIdx").jsonPrimitive.int)
            assertEquals(false, byId.getValue(201).getValue("isPopup").jsonPrimitive.boolean)
            assertEquals(200, byId.getValue(201).getValue("parentIdx").jsonPrimitive.int)
            respond(Result.success(
                """{"requestId":"mock-next","snapshotId":"bCurrent","status":"GUIDE","source":"MAP","target":{"idx":111}}"""
            ))
            Cancelable {}
        }

        mock.send(request) { result ->
            val response = GuideResponseInterpreter.next(result.getOrThrow())
            val action = response.action as GuideAction.Highlight
            assertEquals(Position.Highlight(PixelBox(903, 260, 1038, 395)),
                popup.guidePosition(action.target, requireNotNull(response.key)))
        }
        assertEquals(1, sent)
    }

    @Test fun measuredPopupMembershipSurvivesTheRealRequestPath() {
        val popup = fixture("bCurrent", "/device/baemin-popup-structure-1221.json")
        val screen = popup.toMapless("com.sampleapp", 1)
        // 표본에는 글자가 없다. 보낼 수 있는 화면이 되도록 가상 이름만 붙인다.
        val named = MaplessScreen(screen.packageName, screen.snapshotId, screen.window,
            screen.elements.map { it.copy(text = "가상") })
        val sent = requireNotNull(named.payload(1440, 3120)).getValue("elements").jsonArray.map { it.jsonObject }
            .associate { it.getValue("idx").jsonPrimitive.int to it["isPopup"]?.jsonPrimitive?.boolean }
        assertEquals(popup.candidates.associate { it.idx to it.isPopup }, sent)
        assertEquals(true, sent[111])
        assertEquals(false, sent[200])
        assertTrue(7 in sent)
        assertNull(sent[7])
    }

    @Test fun modalOptionSheetMarksItsTitleAndButtonsWithoutMarkingTheBackdrop() {
        val panel = PixelBox(0, 1200, 1080, 2340)
        val choice = PixelBox(30, 1550, 680, 1670)
        val nodes = listOf(
            BaeminNode(null, viewport),
            BaeminNode(0, PixelBox(0, 0, 1080, 1200), clickable = true, closeLabel = true),
            BaeminNode(0, panel),
            BaeminNode(2, PixelBox(30, 1260, 600, 1350), hasLabel = true, optionSheetTitle = true),
            BaeminNode(2, choice, clickable = true, requiredOptionLabel = true),
            BaeminNode(0, button, clickable = true),
        )
        val sheet = screen("modal-option", nodes)
        val candidates = sheet.candidates.associateBy { it.idx }
        assertEquals(true, candidates.getValue(3).isPopup)
        assertFalse(candidates.getValue(3).clickable)
        assertEquals(true, candidates.getValue(4).isPopup)
        assertEquals(false, candidates.getValue(5).isPopup)
        assertNull(candidates.getValue(1).isPopup)
        assertEquals(Position.Hold.MISSING, reply(sheet, 3))
        assertEquals(Position.Hold.COVERED, reply(sheet, 5))

        val attached = requireNotNull(collectBaeminScreen("attached", panel, listOf(
            BaeminNode(null, panel),
            nodes[3].copy(parentIndex = 0),
            nodes[4].copy(parentIndex = 0),
        ), attachedBottomWindow = true))
        assertEquals(listOf(true, true), attached.candidates.map { it.isPopup })
        assertFalse(attached.candidates.first().clickable)
    }

    @Test fun missingPopupTitleLeavesMembershipUnknownAndHoldsCoordinates() {
        val dismiss = PixelBox(0, 0, 1080, 100)
        val collected = screen("current", listOf(
            BaeminNode(null, viewport),
            BaeminNode(0, dismiss, clickable = true, closeLabel = true),
            BaeminNode(0, button, clickable = true),
        ))

        assertNull(collected.candidates.single { it.idx == 2 }.isPopup)
        assertEquals(Position.Hold.COVERED, reply(collected, 2))
    }

    @Test fun higherWindowCoverChangesTheCapturedScreenAndBlocksTheButton() {
        val nodes = listOf(BaeminNode(null, button, clickable = true))
        val original = screen("current", nodes)
        val covered = requireNotNull(collectBaeminScreen("current", viewport, nodes,
            covers = listOf(PixelBox(200, 100, 1080, 190))))

        assertFalse(original.matches(covered))
        assertEquals(Position.Hold.COVERED, reply(covered, 0))
    }

    @Test fun changedMenuNameInTheSameRowIsNoticedButAnotherRowIsIgnored() {
        fun menus(first: String, second: String) = screen("current", listOf(
            BaeminNode(null, viewport),
            BaeminNode(0, button, clickable = true),
            BaeminNode(1, label, hasLabel = true, label = BaeminLabel(first, null)),
            BaeminNode(0, PixelBox(30, 300, 350, 380), clickable = true, label = BaeminLabel(null, second)),
        ))
        val before = menus("커피", "광고 1")
        assertEquals(setOf(2, 3), before.labels.keys)
        for (idx in listOf(1, 2)) {
            assertFalse(before.sameLabel(idx, menus("빵", "광고 1")))
            assertTrue(before.sameLabel(idx, menus("커피", "광고 2")))
        }
        assertFalse(before.sameLabel(3, menus("커피", "광고 2")))
    }

    @Test fun fixedOptionFooterBlocksOverlappingRowsAndUnknownFooterHoldsCoordinates() {
        val clearRow = PixelBox(0, 1573, 1080, 1704)
        val coveredRow = PixelBox(0, 2016, 1080, 2147)
        val addButton = PixelBox(380, 2036, 1052, 2177)
        val options = listOf(
            BaeminNode(null, viewport),
            BaeminNode(0, viewport),
            BaeminNode(1, PixelBox(944, 1501, 1001, 1552), requiredOptionLabel = true),
            BaeminNode(1, clearRow, clickable = true),
            BaeminNode(1, coveredRow, clickable = true),
        )
        val footer = listOf(
            BaeminNode(0, PixelBox(0, 2007, 1080, 2205)),
            BaeminNode(5, PixelBox(45, 2056, 278, 2107), minimumOrderLabel = true),
            BaeminNode(5, addButton, clickable = true, addToCartLabel = true),
        )
        val visible = screen("footer-visible", options + footer)
        val unknown = screen("footer-unreadable", options)

        assertEquals(Position.Highlight(clearRow), reply(visible, 3))
        assertEquals(Position.Hold.COVERED, reply(visible, 4))
        assertEquals(Position.Highlight(addButton), reply(visible, 7))
        assertEquals(Position.Hold.COVERED, reply(unknown, 4))
        assertNull(unknown.candidates.single { it.idx == 4 }.isPopup)
    }

    @Test fun cartAddButtonInFixedFooterLeavesUncoveredRequiredOptionsSelectable() {
        val clearOption = PixelBox(0, 1500, 1080, 1650)
        val coveredOption = PixelBox(0, 2010, 1080, 2160)
        val addButton = PixelBox(380, 2040, 1052, 2170)
        val nodes = listOf(
            BaeminNode(null, viewport),
            BaeminNode(0, viewport),
            BaeminNode(1, PixelBox(944, 1420, 1001, 1470), requiredOptionLabel = true),
            BaeminNode(1, clearOption, clickable = true),
            BaeminNode(1, coveredOption, clickable = true),
            BaeminNode(0, PixelBox(0, 2000, 1080, 2205)),
            BaeminNode(5, PixelBox(45, 2056, 278, 2107), minimumOrderLabel = true),
        )
        val buttonWithLabel = BaeminNode(5, addButton, clickable = true,
            addToCartLabel = isBaeminOptionFooterAddLabel("장바구니 담기"))
        val visible = screen("cart-add-footer", nodes + buttonWithLabel)

        assertEquals(Position.Highlight(clearOption), reply(visible, 3))
        assertEquals(Position.Hold.COVERED, reply(visible, 4))
        assertFalse(isBaeminOptionFooterAddLabel("장바구니 보기"))
    }

    @Test fun malformedParentsAndCandidatesBeyondTheContractLimitNeverResolve() {
        assertNull(collectBaeminScreen("invalid", viewport, listOf(BaeminNode(0, button, clickable = true))))
        val manyButtons = List(301) { BaeminNode(null, button, clickable = true) }
        val screen = screen("current", manyButtons)

        assertEquals((0 until 300).toList(), screen.candidates.map { it.idx })
        assertEquals(Position.Hold.MISSING, reply(screen, 300))
    }

    private fun screen(id: String, nodes: List<BaeminNode>): BaeminScreen =
        requireNotNull(collectBaeminScreen(id, viewport, nodes))

    private fun fixture(name: String, resource: String = "/device/baemin-structure-1221.json"): BaeminScreen {
        // 12/21 가린 표본의 원래 순서와 좌표만 보존한다. 문구는 존재 여부로 바꿨다.
        val data = requireNotNull(javaClass.getResourceAsStream(resource))
            .bufferedReader(Charsets.UTF_8).use { Json.parseToJsonElement(it.readText()).jsonObject }
        val nodes = data.getValue(name).jsonArray.map { entry ->
            val row = entry.jsonArray
            val bounds = row[1].jsonArray.map { it.jsonPrimitive.int }
            BaeminNode(
                parentIndex = row[0].jsonPrimitive.intOrNull,
                bounds = PixelBox(bounds[0], bounds[1], bounds[2], bounds[3]),
                clickable = row[2].jsonPrimitive.boolean,
                hasLabel = row[3].jsonPrimitive.boolean,
                enabled = row[4].jsonPrimitive.boolean,
                visible = row[5].jsonPrimitive.boolean,
                editable = row[6].jsonPrimitive.boolean,
                closeLabel = row.getOrNull(7)?.jsonPrimitive?.boolean == true,
                timeSaleLabel = row.getOrNull(8)?.jsonPrimitive?.boolean == true,
            )
        }
        return screen(name, nodes)
    }

    private fun reply(screen: BaeminScreen, idx: Int, responseSnapshot: String = screen.snapshotId): Position {
        val response = GuideResponseInterpreter.next(
            """{"requestId":"local-test","snapshotId":"$responseSnapshot","status":"GUIDE","source":"MAP","target":{"idx":$idx}}""",
        )
        val action = response.action as GuideAction.Highlight
        return screen.guidePosition(action.target, requireNotNull(response.key))
    }
}
