package com.starpiece.docunote.domain.editor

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
import com.starpiece.docunote.domain.layout.model.RectEMU
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotSame
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/**
 * 단위 테스트 — EditorEngineImpl 의 §5.5 ReplaceOverlay 본문 (격상 트리거 0).
 *
 * # 검증 영역 (Editor spec v0.11 §5.5)
 *
 * - PermanentPage 의 overlays 안 id 일치 element copy-on-write swap (Success outcome) —
 *   id 보존 + 교체 element 반영 + 다른 overlay 불변.
 * - reflow 0 — overlays 교체는 텍스트 흐름과 무관 (applyTextFlowChange 호출 0).
 * - cursor / selection 보존 (전달값 그대로 반환).
 * - NoOp 3종 (Page not found / EphemeralPage 입력 / Element not found) — Document referential
 *   무변동 + NoOp(reason).
 *
 * # RemoveOverlay 대칭
 *
 * RemoveOverlay (§5.4) 가 식별자로 제거하는 것과 대칭으로, ReplaceOverlay 는 완성 element 로
 * 교체합니다. 유일한 차이는 overlays 의 `filter` 제거 대신 `map` id-swap 입니다. PageElement 는
 * referential identity 를 사용하므로 swap 검증은 [assertSame] 인스턴스 동등성으로 수행합니다.
 */
class EditorEngineImplReplaceOverlayTest {

    private lateinit var stubLayoutEngine: StubLayoutEngine
    private lateinit var engine: EditorEngineImpl

    @Before
    fun setUp() {
        stubLayoutEngine = StubLayoutEngine()
        engine = EditorEngineImpl(layoutEngine = stubLayoutEngine)
    }

    // =================================================================================
    // §5.5 — PermanentPage 의 id 일치 element copy-on-write swap (Success)
    // =================================================================================

    /**
     * id 일치 element 를 새 element 로 swap — Success outcome + id 보존 + 다른 overlay 불변.
     */
    @Test
    fun `replaceOverlay on PermanentPage swaps element by id with Success outcome`() {
        val targetElementId = ElementId("element-target")
        val otherElementId = ElementId("element-other")
        val originalTarget = EditorEngineFixtures.newStrokeOverlay(elementId = targetElementId)
        val other = EditorEngineFixtures.newShapeOverlay(elementId = otherElementId)
        val scenario = overlayScenario(overlays = listOf(originalTarget, other))

        // 동일 id 의 새 element 인스턴스 (속성만 변경된 완성 element 시뮬레이션).
        val updatedTarget = EditorEngineFixtures.newStrokeOverlay(
            elementId = targetElementId,
            bounds = RectEMU(left = 500, top = 500, right = 700, bottom = 700)
        )

        val result = engine.execute(
            document = scenario.document,
            cursor = scenario.cursor,
            selection = scenario.selection,
            command = EditorCommand.ReplaceOverlay(
                pageId = scenario.pageId,
                element = updatedTarget
            )
        )

        assertEquals(ExecutionOutcome.Success, result.outcome)

        val updatedOverlays = result.document.pages
            .filterIsInstance<PermanentPage>()
            .first { it.id == scenario.pageId }
            .overlays
        assertEquals("overlays 개수 보존", 2, updatedOverlays.size)

        // id 일치 element 가 새 인스턴스로 교체됨.
        val swapped = updatedOverlays.first { it.id == targetElementId }
        assertSame("id 일치 element 가 새 element 인스턴스로 교체되어야 함", updatedTarget, swapped)

        // 다른 overlay 는 referential 불변.
        val untouched = updatedOverlays.first { it.id == otherElementId }
        assertSame("id 불일치 overlay 는 그대로 보존되어야 함", other, untouched)
    }

    /**
     * overlays 교체는 텍스트 흐름과 무관 — applyTextFlowChange 호출 0 (reflow 0).
     */
    @Test
    fun `replaceOverlay should NOT invoke applyTextFlowChange`() {
        val targetElementId = ElementId("element-target")
        val originalTarget = EditorEngineFixtures.newStrokeOverlay(elementId = targetElementId)
        val scenario = overlayScenario(overlays = listOf(originalTarget))
        val updatedTarget = EditorEngineFixtures.newStrokeOverlay(elementId = targetElementId)

        engine.execute(
            document = scenario.document,
            cursor = scenario.cursor,
            selection = scenario.selection,
            command = EditorCommand.ReplaceOverlay(
                pageId = scenario.pageId,
                element = updatedTarget
            )
        )

        assertEquals(
            "applyTextFlowChange must not be invoked for overlay replace (reflow 0)",
            0,
            stubLayoutEngine.applyTextFlowChangeCalls.size
        )
        assertEquals(
            "promote must not be invoked for overlay replace (격상 트리거 0)",
            0,
            stubLayoutEngine.promoteCalls.size
        )
        // overlay 교체는 LayoutEngine 의 어떤 구조 변경 path 도 트리거하지 않음 (전면 봉인).
        assertEquals(
            "split must not be invoked for overlay replace (page 구조 변경 0)",
            0,
            stubLayoutEngine.splitCalls.size
        )
        assertEquals(
            "merge must not be invoked for overlay replace (page 구조 변경 0)",
            0,
            stubLayoutEngine.mergeCalls.size
        )
        assertEquals(
            "layoutDocument must not be invoked for overlay replace (전체 재계산 0)",
            0,
            stubLayoutEngine.layoutDocumentCalls.size
        )
    }

    /**
     * overlay 교체 시 cursor / selection 은 전달값 그대로 보존.
     */
    @Test
    fun `replaceOverlay preserves cursor and selection`() {
        val targetElementId = ElementId("element-target")
        val originalTarget = EditorEngineFixtures.newStrokeOverlay(elementId = targetElementId)
        val scenario = overlayScenario(overlays = listOf(originalTarget))
        val updatedTarget = EditorEngineFixtures.newStrokeOverlay(elementId = targetElementId)

        val result = engine.execute(
            document = scenario.document,
            cursor = scenario.cursor,
            selection = scenario.selection,
            command = EditorCommand.ReplaceOverlay(
                pageId = scenario.pageId,
                element = updatedTarget
            )
        )

        assertEquals(scenario.cursor, result.cursor)
        assertEquals(scenario.selection, result.selection)
    }

    // =================================================================================
    // §5.5 — NoOp 3종 (Page not found / EphemeralPage 입력 / Element not found)
    // =================================================================================

    /**
     * Page not found — 존재하지 않는 PageId 입력 시 NoOp + Document referential 무변동.
     */
    @Test
    fun `replaceOverlay with unknown pageId yields NoOp and preserves Document`() {
        val targetElementId = ElementId("element-target")
        val originalTarget = EditorEngineFixtures.newStrokeOverlay(elementId = targetElementId)
        val scenario = overlayScenario(overlays = listOf(originalTarget))
        val updatedTarget = EditorEngineFixtures.newStrokeOverlay(elementId = targetElementId)

        val result = engine.execute(
            document = scenario.document,
            cursor = scenario.cursor,
            selection = scenario.selection,
            command = EditorCommand.ReplaceOverlay(
                pageId = PageId("non-existent-page"),
                element = updatedTarget
            )
        )

        val outcome = result.outcome
        assertTrue("Outcome must be NoOp for unknown pageId", outcome is ExecutionOutcome.NoOp)
        assertTrue(
            "NoOp reason must indicate Page not found",
            (outcome as ExecutionOutcome.NoOp).reason.contains("Page not found")
        )
        assertSame("Document must be unchanged on NoOp", scenario.document, result.document)
    }

    /**
     * EphemeralPage 입력 — overlays.isEmpty (I-EP1) 자명 만족 NoOp + Document 무변동.
     */
    @Test
    fun `replaceOverlay on EphemeralPage yields NoOp and preserves Document`() {
        val targetElementId = ElementId("element-target")
        val originalTarget = EditorEngineFixtures.newStrokeOverlay(elementId = targetElementId)
        val scenario = overlayScenario(overlays = listOf(originalTarget))
        val updatedTarget = EditorEngineFixtures.newStrokeOverlay(elementId = targetElementId)

        val result = engine.execute(
            document = scenario.document,
            cursor = scenario.cursor,
            selection = scenario.selection,
            command = EditorCommand.ReplaceOverlay(
                pageId = scenario.ephemeralPageId,
                element = updatedTarget
            )
        )

        val outcome = result.outcome
        assertTrue("Outcome must be NoOp for EphemeralPage input", outcome is ExecutionOutcome.NoOp)
        assertTrue(
            "NoOp reason must indicate EphemeralPage (I-EP1)",
            (outcome as ExecutionOutcome.NoOp).reason.contains("EphemeralPage")
        )
        assertSame("Document must be unchanged on NoOp", scenario.document, result.document)
    }

    /**
     * Element not found — overlays 안에 일치하는 id 가 없으면 NoOp + Document 무변동.
     */
    @Test
    fun `replaceOverlay with non-matching element id yields NoOp and preserves Document`() {
        val existingElementId = ElementId("element-existing")
        val existing = EditorEngineFixtures.newStrokeOverlay(elementId = existingElementId)
        val scenario = overlayScenario(overlays = listOf(existing))

        // overlays 에 존재하지 않는 id 의 element.
        val orphanElement = EditorEngineFixtures.newStrokeOverlay(
            elementId = ElementId("element-orphan")
        )

        val result = engine.execute(
            document = scenario.document,
            cursor = scenario.cursor,
            selection = scenario.selection,
            command = EditorCommand.ReplaceOverlay(
                pageId = scenario.pageId,
                element = orphanElement
            )
        )

        val outcome = result.outcome
        assertTrue("Outcome must be NoOp for unmatched element id", outcome is ExecutionOutcome.NoOp)
        assertTrue(
            "NoOp reason must indicate Element not found",
            (outcome as ExecutionOutcome.NoOp).reason.contains("Element not found")
        )
        assertSame("Document must be unchanged on NoOp", scenario.document, result.document)
    }

    // =================================================================================
    // §5.5 — version 거동 (Success 시 새 Document 인스턴스)
    // =================================================================================

    /**
     * Success 시 새 Document 인스턴스 반환 (immutable copy-on-write) — documentVersion 증가 정합.
     */
    @Test
    fun `replaceOverlay Success returns new Document instance`() {
        val targetElementId = ElementId("element-target")
        val originalTarget = EditorEngineFixtures.newStrokeOverlay(elementId = targetElementId)
        val scenario = overlayScenario(overlays = listOf(originalTarget))
        val updatedTarget = EditorEngineFixtures.newStrokeOverlay(elementId = targetElementId)

        val result = engine.execute(
            document = scenario.document,
            cursor = scenario.cursor,
            selection = scenario.selection,
            command = EditorCommand.ReplaceOverlay(
                pageId = scenario.pageId,
                element = updatedTarget
            )
        )

        assertNotSame(
            "Success must return a new Document instance (copy-on-write)",
            scenario.document,
            result.document
        )
    }

    // =================================================================================
    // §5.5 — 도메인 순수성 (engine type-agnostic id swap)
    // =================================================================================

    /**
     * 도메인 순수성 회귀 가드 — 다른 타입의 element 를 동일 id 로 replace 시 Success + 타입 swap.
     *
     * Editor (Domain Layer) 는 element 의 타입을 해석하지 않고 id 매칭으로 그대로 swap 합니다
     * (§5.5 도메인 순수성). 기존 [StrokeElement] (id=X) 자리에 [ShapeElement] (id=X) 를
     * replace 하면 Success + overlay 가 새 타입으로 교체되어야 합니다. 향후 engine 에 type-동등
     * 검증이 추가되면 본 테스트가 실패하여 §5.5 도메인 순수성 계약 침해를 잡습니다.
     */
    @Test
    fun `replaceOverlay swaps element with mismatched type by id (domain purity)`() {
        val targetElementId = ElementId("element-target")
        // 기존 overlay 는 StrokeElement.
        val originalStroke = EditorEngineFixtures.newStrokeOverlay(elementId = targetElementId)
        val scenario = overlayScenario(overlays = listOf(originalStroke))

        // 동일 id 의 ShapeElement — 다른 타입으로 swap.
        val replacementShape = EditorEngineFixtures.newShapeOverlay(elementId = targetElementId)

        val result = engine.execute(
            document = scenario.document,
            cursor = scenario.cursor,
            selection = scenario.selection,
            command = EditorCommand.ReplaceOverlay(
                pageId = scenario.pageId,
                element = replacementShape
            )
        )

        assertEquals(ExecutionOutcome.Success, result.outcome)

        val updatedOverlays = result.document.pages
            .filterIsInstance<PermanentPage>()
            .first { it.id == scenario.pageId }
            .overlays
        assertEquals("overlays 개수 보존", 1, updatedOverlays.size)

        val swapped = updatedOverlays.first { it.id == targetElementId }
        assertSame("id 일치 element 가 새 타입 element 인스턴스로 교체되어야 함", replacementShape, swapped)
        assertTrue(
            "engine 은 타입을 해석하지 않고 ShapeElement 로 swap 해야 함 (도메인 순수성)",
            swapped is ShapeElement
        )
    }

    // =================================================================================
    // §5.5 / §10 — ReplaceOverlay Undo round-trip (원본 element 원복)
    // =================================================================================

    /**
     * ReplaceOverlay dispatch 후 Undo 시 원본 element 로 원복 — overlay family undo 통합 보증.
     *
     * ReplaceOverlay Success 는 mutation 이므로 [shouldRecordUndo] 가 직전 snapshot 을 UndoStack
     * 에 push 합니다. 이어진 Undo 는 교체 직전 Document 인스턴스 (원본 overlay 보유) 로 원복해야
     * 합니다 ([StubLayoutEngine.layoutDocument] 는 입력을 그대로 반환하므로 referential 동일성으로
     * 검증 가능).
     */
    @Test
    fun `replaceOverlay then Undo restores original element`() {
        val targetElementId = ElementId("element-target")
        val originalTarget = EditorEngineFixtures.newStrokeOverlay(elementId = targetElementId)
        val scenario = overlayScenario(overlays = listOf(originalTarget))
        val updatedTarget = EditorEngineFixtures.newStrokeOverlay(
            elementId = targetElementId,
            bounds = RectEMU(left = 500, top = 500, right = 700, bottom = 700)
        )

        val afterReplace = engine.execute(
            document = scenario.document,
            cursor = scenario.cursor,
            selection = scenario.selection,
            command = EditorCommand.ReplaceOverlay(
                pageId = scenario.pageId,
                element = updatedTarget
            )
        )
        assertEquals(ExecutionOutcome.Success, afterReplace.outcome)

        // Undo — 교체 직전 Document 로 원복.
        val afterUndo = engine.execute(
            document = afterReplace.document,
            cursor = afterReplace.cursor,
            selection = afterReplace.selection,
            command = EditorCommand.Undo
        )

        assertEquals(ExecutionOutcome.Success, afterUndo.outcome)
        assertSame(
            "Undo should restore the document instance prior to ReplaceOverlay",
            scenario.document,
            afterUndo.document
        )
        // 원복된 overlay 가 원본 element 인스턴스인지 확인.
        val restored = afterUndo.document.pages
            .filterIsInstance<PermanentPage>()
            .first { it.id == scenario.pageId }
            .overlays
            .first { it.id == targetElementId }
        assertSame("Undo should restore the original overlay element instance", originalTarget, restored)
    }

    // =================================================================================
    // fixture — PermanentPage (overlays 보유) + EphemeralPage 1 개.
    // =================================================================================

    /**
     * overlays 보유 PermanentPage 1 + EphemeralPage 1 의 Document fixture.
     *
     * EphemeralPage 는 I-EP1 (overlays 항상 empty) 정합으로 NoOp 분기 검증에 사용됩니다.
     */
    private fun overlayScenario(overlays: List<PageElement>): OverlayScenario {
        val permanentPageId = PageId("page-permanent")
        val ephemeralPageId = PageId("page-ephemeral")
        val paragraphId = ParagraphId("paragraph-001")
        val runId = RunId("run-001")

        val paragraph = Paragraph(
            id = paragraphId,
            format = ParagraphFormat(),
            runs = listOf(Run(id = runId, text = "Hello", format = TextFormat()))
        )
        val permanentPage = PermanentPage(
            id = permanentPageId,
            pageSettings = EditorEngineFixtures.defaultPageSettings(),
            overlays = overlays,
            flow = TextFlow(paragraphs = listOf(paragraph)),
            ephemeralPageIds = listOf(ephemeralPageId)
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
            pages = listOf<Page>(permanentPage, ephemeralPage),
            metadata = null
        )
        val cursor = Cursor(
            pageId = permanentPageId,
            paragraphId = paragraphId,
            charOffset = 2
        )
        return OverlayScenario(
            document = document,
            pageId = permanentPageId,
            ephemeralPageId = ephemeralPageId,
            cursor = cursor,
            selection = Selection.collapsed(cursor)
        )
    }

    private data class OverlayScenario(
        val document: Document,
        val pageId: PageId,
        val ephemeralPageId: PageId,
        val cursor: Cursor,
        val selection: Selection
    )
}
