package com.starpiece.docunote.domain.editor

import com.starpiece.docunote.domain.document.findOwnerPageId
import com.starpiece.docunote.domain.document.findPage
import com.starpiece.docunote.domain.document.model.Document
import com.starpiece.docunote.domain.document.model.DocumentId
import com.starpiece.docunote.domain.document.model.ElementId
import com.starpiece.docunote.domain.document.model.EphemeralPage
import com.starpiece.docunote.domain.document.model.FlowRange
import com.starpiece.docunote.domain.document.model.Page
import com.starpiece.docunote.domain.document.model.PageElement
import com.starpiece.docunote.domain.document.model.PageId
import com.starpiece.docunote.domain.document.model.Paragraph
import com.starpiece.docunote.domain.document.model.ParagraphFormat
import com.starpiece.docunote.domain.document.model.ParagraphId
import com.starpiece.docunote.domain.document.model.PermanentPage
import com.starpiece.docunote.domain.document.model.Run
import com.starpiece.docunote.domain.document.model.RunId
import com.starpiece.docunote.domain.document.model.ShapeElement
import com.starpiece.docunote.domain.document.model.TextFlow
import com.starpiece.docunote.domain.document.model.TextFormat
import com.starpiece.docunote.domain.editor.fixtures.EditorEngineFixtures
import com.starpiece.docunote.domain.editor.fixtures.StubLayoutEngine
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/**
 * 단위 테스트 — [EditorEngineImpl] 의 [EditorCommand.RelocateOverlay] 본문 (cross-page 원자 이동).
 *
 * # 검증 영역 (D5-B relocate commit)
 *
 * [RelocateOverlay] 는 source [PermanentPage] 에서 element 를 제거하고 target page 에 추가하는
 * 단일 [EditorEngineImpl.execute] transaction 이다 (element 부재 중간상태 노출 0, single Undo entry).
 * 통합 가드([ElementCrossPageRelocateTest])가 PermanentPage→PermanentPage happy-path 를 end-to-end
 * 로 봉인하므로, 본 단위 테스트는 나머지 세 결과 분기를 독립 리터럴로 봉인한다:
 *
 * 1. **PermanentPage→PermanentPage** ([ExecutionOutcome.Success]) — source 제거 + target append,
 *    id/인스턴스 보존.
 * 2. **NoOp — source 미소유** (fromPage 가 element 를 소유한 PermanentPage 아님) — Document 무변동.
 * 3. **NoOp — target not found** — remove 미수행(source 무훼손) + Document 무변동.
 * 4. **EphemeralPage-target** ([ExecutionOutcome.OverlayAdded] / [OverlayAddResult.PromotedAndAdded])
 *    — 격상 트리거 발동 ([AddOverlay] 대칭, R6 analog). 격상이 실패하면 source 제거까지 버려 Document 무변동
 *    ([OverlayAddResult.PromotionFailed]).
 *
 * # oracle 원칙
 *
 * outcome 타입 + Document referential 동일성([assertSame]) + overlay 멤버십을 fixture 로부터 직접
 * 얻은 값으로 대조한다 (산식 재유도 없음). NoOp 분기는 Document 무변동을 referential identity 로
 * 봉인한다.
 */
class EditorEngineImplRelocateOverlayTest {

    private lateinit var stubLayoutEngine: StubLayoutEngine
    private lateinit var engine: EditorEngineImpl

    @Before
    fun setUp() {
        stubLayoutEngine = StubLayoutEngine()
        engine = EditorEngineImpl(layoutEngine = stubLayoutEngine)
    }

    // =================================================================================
    // 1. PermanentPage → PermanentPage (Success)
    // =================================================================================

    /**
     * source PermanentPage 에서 target PermanentPage 로 relocate — Success + source 제거 + target
     * append (id/인스턴스 보존, 단일 transaction).
     */
    @Test
    fun `relocate PermanentPage to PermanentPage removes from source and appends to target with Success`() {
        val elementId = ElementId("element-relocate")
        val element = EditorEngineFixtures.newShapeOverlay(elementId = elementId)
        val scenario = relocateScenario(sourceOverlays = listOf(element))

        val result = engine.execute(
            document = scenario.document,
            cursor = scenario.cursor,
            selection = scenario.selection,
            command = EditorCommand.RelocateOverlay(
                fromPageId = scenario.sourcePageId,
                toPageId = scenario.targetPermanentPageId,
                element = element
            )
        )

        assertEquals(ExecutionOutcome.Success, result.outcome)

        // source 에서 제거됨.
        val sourceOverlays = (result.document.findPage(scenario.sourcePageId) as PermanentPage).overlays
        assertTrue("source 에서 element 제거", sourceOverlays.none { it.id == elementId })

        // target 에 정확히 그 인스턴스가 추가됨 (id 보존 + 좌표 무해석).
        val targetOverlays = (result.document.findPage(scenario.targetPermanentPageId) as PermanentPage).overlays
        assertEquals("target overlays 1", 1, targetOverlays.size)
        assertSame("target 에 원본 element 인스턴스 append", element, targetOverlays.single())
        assertEquals("owner == target", scenario.targetPermanentPageId, result.document.findOwnerPageId(elementId))
    }

    // =================================================================================
    // 2. NoOp — source 미소유
    // =================================================================================

    /**
     * fromPageId 가 element 를 소유하지 않는 경우 (id 부재) NoOp + Document referential 무변동.
     */
    @Test
    fun `relocate with source not owning element yields NoOp and preserves Document`() {
        val ownedId = ElementId("element-owned")
        val owned = EditorEngineFixtures.newShapeOverlay(elementId = ownedId)
        val scenario = relocateScenario(sourceOverlays = listOf(owned))

        // source 에 존재하지 않는 id 의 element.
        val orphan = EditorEngineFixtures.newShapeOverlay(elementId = ElementId("element-orphan"))

        val result = engine.execute(
            document = scenario.document,
            cursor = scenario.cursor,
            selection = scenario.selection,
            command = EditorCommand.RelocateOverlay(
                fromPageId = scenario.sourcePageId,
                toPageId = scenario.targetPermanentPageId,
                element = orphan
            )
        )

        val outcome = result.outcome
        assertTrue("Outcome must be NoOp for source not owning element", outcome is ExecutionOutcome.NoOp)
        assertTrue(
            "NoOp reason must indicate source invalid",
            (outcome as ExecutionOutcome.NoOp).reason.contains("source invalid")
        )
        assertSame("Document must be unchanged on NoOp", scenario.document, result.document)
    }

    // =================================================================================
    // 3. NoOp — target not found (remove 미수행 = source 무훼손)
    // =================================================================================

    /**
     * toPageId 가 존재하지 않으면 NoOp + Document 무변동 — target 검증을 remove 전에 수행하므로
     * source 에서 element 가 제거되지 않는다(부분 손상 방지, load-bearing 안전 계약).
     */
    @Test
    fun `relocate with target not found yields NoOp without touching source`() {
        val elementId = ElementId("element-relocate")
        val element = EditorEngineFixtures.newShapeOverlay(elementId = elementId)
        val scenario = relocateScenario(sourceOverlays = listOf(element))

        val result = engine.execute(
            document = scenario.document,
            cursor = scenario.cursor,
            selection = scenario.selection,
            command = EditorCommand.RelocateOverlay(
                fromPageId = scenario.sourcePageId,
                toPageId = PageId("non-existent-page"),
                element = element
            )
        )

        val outcome = result.outcome
        assertTrue("Outcome must be NoOp for unknown target page", outcome is ExecutionOutcome.NoOp)
        assertTrue(
            "NoOp reason must indicate target page not found",
            (outcome as ExecutionOutcome.NoOp).reason.contains("target page not found")
        )
        // Document referential 무변동 → source 에서 remove 가 수행되지 않았음(부분 손상 0)이 봉인된다.
        assertSame("Document must be unchanged on NoOp (source untouched)", scenario.document, result.document)
        assertEquals("source 가 여전히 element 를 소유", scenario.sourcePageId, result.document.findOwnerPageId(elementId))
    }

    // =================================================================================
    // 4. EphemeralPage-target (격상 — R6 analog)
    // =================================================================================

    /**
     * target 이 EphemeralPage 이면 [promoteEphemeralPageAndAddOverlay] 격상 트리거로 이동한다 —
     * [ExecutionOutcome.OverlayAdded] / [OverlayAddResult.PromotedAndAdded]. relocate 종착 owner 가
     * EphemeralPage band 일 수 있는 R6 analog 를 봉인한다.
     */
    @Test
    fun `relocate to EphemeralPage target promotes and adds overlay`() {
        val elementId = ElementId("element-relocate")
        val element = EditorEngineFixtures.newShapeOverlay(elementId = elementId)
        val scenario = relocateScenario(sourceOverlays = listOf(element))

        val result = engine.execute(
            document = scenario.document,
            cursor = scenario.cursor,
            selection = scenario.selection,
            command = EditorCommand.RelocateOverlay(
                fromPageId = scenario.sourcePageId,
                toPageId = scenario.ephemeralPageId,
                element = element
            )
        )

        val outcome = result.outcome
        assertTrue("Outcome must be OverlayAdded for EphemeralPage target", outcome is ExecutionOutcome.OverlayAdded)
        val addResult = (outcome as ExecutionOutcome.OverlayAdded).result
        assertTrue("OverlayAddResult must be PromotedAndAdded", addResult is OverlayAddResult.PromotedAndAdded)
        assertEquals(
            "promotedPageId == 대상 EphemeralPage id (PageId 승계)",
            scenario.ephemeralPageId,
            (addResult as OverlayAddResult.PromotedAndAdded).promotedPageId
        )
        // 격상 트리거가 실제로 발동했다.
        assertEquals("promote 정확히 1회 호출", 1, stubLayoutEngine.promoteCalls.size)
        assertEquals(scenario.ephemeralPageId, stubLayoutEngine.promoteCalls.single().ephemeralPageId)
        // source 에서 element 제거됨 (remove → 격상 add 의 원자 transaction).
        val sourceOverlays = (result.document.findPage(scenario.sourcePageId) as PermanentPage).overlays
        assertTrue("source 에서 element 제거", sourceOverlays.none { it.id == elementId })
    }

    /**
     * EphemeralPage-target 격상 실패 — [OverlayAddResult.PromotionFailed] 이고 Document 는 입력 인스턴스 그대로다
     * (source 에서 빼지도 않는다 — 원자 transaction).
     */
    @Test
    fun `relocate to EphemeralPage target with promotion failure keeps the element on its source`() {
        val element = EditorEngineFixtures.newShapeOverlay(elementId = ElementId("element-relocate"))
        val scenario = relocateScenario(sourceOverlays = listOf(element))
        stubLayoutEngine.shouldFailPromotion = true

        val result = engine.execute(
            document = scenario.document,
            cursor = scenario.cursor,
            selection = scenario.selection,
            command = EditorCommand.RelocateOverlay(
                fromPageId = scenario.sourcePageId,
                toPageId = scenario.ephemeralPageId,
                element = element
            )
        )

        val outcome = result.outcome
        assertTrue(outcome is ExecutionOutcome.OverlayAdded)
        assertTrue((outcome as ExecutionOutcome.OverlayAdded).result is OverlayAddResult.PromotionFailed)
        assertSame("격상 실패 — source 제거까지 버린 입력 Document", scenario.document, result.document)
    }

    // =================================================================================
    // fixture — source PermanentPage(overlays 보유) + target PermanentPage + EphemeralPage(source 자식)
    // =================================================================================

    /**
     * relocate 시나리오 Document — source PermanentPage(overlays 보유, EphemeralPage 부모) +
     * target PermanentPage(빈 overlays) + EphemeralPage(source 자식, 격상 대상).
     *
     * EphemeralPage 는 source PermanentPage 의 [PermanentPage.ephemeralPageIds] 에 포함되어
     * [StubLayoutEngine.promote] 의 부모 요구를 충족한다(remove 는 overlays 만 변경하므로 부모 관계
     * 보존).
     */
    private fun relocateScenario(sourceOverlays: List<PageElement>): RelocateScenario {
        val sourcePageId = PageId("page-source")
        val targetPermanentPageId = PageId("page-target")
        val ephemeralPageId = PageId("page-ephemeral")
        val paragraphId = ParagraphId("paragraph-001")
        val runId = RunId("run-001")

        val paragraph = Paragraph(
            id = paragraphId,
            format = ParagraphFormat(),
            runs = listOf(Run(id = runId, text = "Hello", format = TextFormat()))
        )
        val sourcePage = PermanentPage(
            id = sourcePageId,
            pageSettings = EditorEngineFixtures.defaultPageSettings(),
            overlays = sourceOverlays,
            flow = TextFlow(paragraphs = listOf(paragraph)),
            ephemeralPageIds = listOf(ephemeralPageId)
        )
        val targetPage = PermanentPage(
            id = targetPermanentPageId,
            pageSettings = EditorEngineFixtures.defaultPageSettings(),
            overlays = emptyList(),
            flow = TextFlow(paragraphs = listOf(Paragraph(
                id = ParagraphId("paragraph-002"),
                format = ParagraphFormat(),
                runs = listOf(Run(id = RunId("run-002"), text = "World", format = TextFormat()))
            ))),
            ephemeralPageIds = emptyList()
        )
        val ephemeralPage = EphemeralPage(
            id = ephemeralPageId,
            pageSettings = EditorEngineFixtures.defaultPageSettings(),
            overlays = emptyList(),
            flowRange = FlowRange(
                startParaIndex = 0, startCharInPara = 0,
                endParaIndex = 1, endCharInPara = 0
            )
        )
        val document = Document(
            id = DocumentId.generate(),
            pages = listOf<Page>(sourcePage, targetPage, ephemeralPage),
            metadata = null
        )
        val cursor = Cursor(paragraphId = paragraphId, charOffset = 2)
        return RelocateScenario(
            document = document,
            sourcePageId = sourcePageId,
            targetPermanentPageId = targetPermanentPageId,
            ephemeralPageId = ephemeralPageId,
            cursor = cursor,
            selection = Selection.collapsed(cursor)
        )
    }

    private data class RelocateScenario(
        val document: Document,
        val sourcePageId: PageId,
        val targetPermanentPageId: PageId,
        val ephemeralPageId: PageId,
        val cursor: Cursor,
        val selection: Selection
    )
}
