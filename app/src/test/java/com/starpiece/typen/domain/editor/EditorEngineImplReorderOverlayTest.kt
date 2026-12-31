package com.starpiece.typen.domain.editor

import com.starpiece.typen.core.document.OverlayReorder
import com.starpiece.typen.core.document.model.Document
import com.starpiece.typen.core.document.model.DocumentId
import com.starpiece.typen.core.document.model.ElementId
import com.starpiece.typen.core.document.model.EphemeralPage
import com.starpiece.typen.core.document.model.FlowRange
import com.starpiece.typen.core.document.model.Page
import com.starpiece.typen.core.document.model.PageElement
import com.starpiece.typen.core.document.model.PageId
import com.starpiece.typen.core.document.model.PageSettings
import com.starpiece.typen.core.document.model.Paragraph
import com.starpiece.typen.core.document.model.ParagraphFormat
import com.starpiece.typen.core.document.model.ParagraphId
import com.starpiece.typen.core.document.model.PermanentPage
import com.starpiece.typen.core.document.model.Run
import com.starpiece.typen.core.document.model.RunId
import com.starpiece.typen.core.document.model.TextFlow
import com.starpiece.typen.core.document.model.TextFormat
import com.starpiece.typen.domain.editor.fixtures.EditorEngineFixtures
import com.starpiece.typen.domain.editor.fixtures.StubLayoutEngine
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import com.starpiece.typen.core.layout.DefaultElementPageTranslation

/**
 * 단위 테스트 — EditorEngineImpl 의 [EditorCommand.ReorderOverlay] 본문.
 *
 * # 검증 영역
 *
 * - Success — `PageElement.reordered(...)` 결과 리스트 리터럴 + `flow` / `pageSettings` /
 *   cursor / selection 인스턴스 보존.
 * - NoOp 3종 — Page not found / EphemeralPage 입력 / 이웃 부분열 끝 원소(더 옮길 곳 없음).
 *   NoOp 은 `result.document` 가 입력과 같은 인스턴스이고 `canUndo` 가 바뀌지 않는다.
 * - Undo → 원 리스트로 원복, Redo → 재적용.
 * - 연속 두 번의 ReorderOverlay 는 각각 별도 Undo entry (명령 속성 `traits().bufferable` = false — buffer
 *   대상이 아님). buffer window 가 열린 스택에서 판정하고, 같은 조건의 InsertText 두 번이
 *   entry 1 로 흡수되는 대조 leg 를 함께 둔다.
 *
 * revealTarget(되돌림 노출 대상)은 이 클래스가 단언하지 않는다 — 순서만 바뀐 overlay 의
 * 되돌림 대상은 되돌림 대조 쪽 테스트가 소유한다.
 */
class EditorEngineImplReorderOverlayTest {

    private lateinit var stubLayoutEngine: StubLayoutEngine
    private lateinit var undoStack: DefaultUndoStack
    private lateinit var engine: EditorEngineImpl

    @Before
    fun setUp() {
        stubLayoutEngine = StubLayoutEngine()
        undoStack = DefaultUndoStack(bufferWindowMs = 0L)
        engine = EditorEngineImpl(layoutEngine = stubLayoutEngine, undoStack = undoStack, pageTranslation = DefaultElementPageTranslation())
    }

    // =================================================================================
    // Success — 결과 리스트 리터럴 + 인스턴스 보존
    // =================================================================================

    @Test
    fun `reorderOverlay FORWARD moves the target past its next same-tier neighbor`() {
        val s1Id = ElementId("S1")
        val i1Id = ElementId("I1")
        val s2Id = ElementId("S2")
        val s1 = EditorEngineFixtures.newShapeOverlay(elementId = s1Id)
        val i1 = EditorEngineFixtures.newImageOverlay(elementId = i1Id)
        val s2 = EditorEngineFixtures.newShapeOverlay(elementId = s2Id)
        val scenario = overlayScenario(overlays = listOf(s1, i1, s2))

        val result = engine.execute(
            document = scenario.document,
            cursor = scenario.cursor,
            selection = scenario.selection,
            command = EditorCommand.ReorderOverlay(scenario.pageId, s1Id, OverlayReorder.FORWARD)
        )

        assertEquals(ExecutionOutcome.Success, result.outcome)

        val updatedPermanentPage = result.document.pages
            .filterIsInstance<PermanentPage>()
            .first { it.id == scenario.pageId }
        assertEquals(listOf(i1Id, s1Id, s2Id), updatedPermanentPage.overlays.map { it.id })
        assertSame("flow 인스턴스가 보존돼야 함", scenario.flow, updatedPermanentPage.flow)
        assertSame("pageSettings 인스턴스가 보존돼야 함", scenario.pageSettings, updatedPermanentPage.pageSettings)
        assertSame("cursor 인스턴스가 보존돼야 함", scenario.cursor, result.cursor)
        assertSame("selection 인스턴스가 보존돼야 함", scenario.selection, result.selection)
    }

    // =================================================================================
    // NoOp 3종
    // =================================================================================

    @Test
    fun `reorderOverlay with unknown pageId yields NoOp and preserves Document instance`() {
        val s1Id = ElementId("S1")
        val s1 = EditorEngineFixtures.newShapeOverlay(elementId = s1Id)
        val scenario = overlayScenario(overlays = listOf(s1))

        val result = engine.execute(
            document = scenario.document,
            cursor = scenario.cursor,
            selection = scenario.selection,
            command = EditorCommand.ReorderOverlay(
                PageId("non-existent-page"),
                s1Id,
                OverlayReorder.FORWARD
            )
        )

        val outcome = result.outcome
        assertTrue("Outcome must be NoOp for unknown pageId", outcome is ExecutionOutcome.NoOp)
        assertTrue(
            "NoOp reason must indicate Page not found",
            (outcome as ExecutionOutcome.NoOp).reason.contains("Page not found")
        )
        assertSame("Document must be unchanged on NoOp", scenario.document, result.document)
        assertFalse("canUndo must remain unchanged (no push on NoOp)", engine.canUndo)
    }

    @Test
    fun `reorderOverlay on EphemeralPage yields NoOp and preserves Document instance`() {
        val s1Id = ElementId("S1")
        val s1 = EditorEngineFixtures.newShapeOverlay(elementId = s1Id)
        val scenario = overlayScenario(overlays = listOf(s1))

        val result = engine.execute(
            document = scenario.document,
            cursor = scenario.cursor,
            selection = scenario.selection,
            command = EditorCommand.ReorderOverlay(
                scenario.ephemeralPageId,
                s1Id,
                OverlayReorder.FORWARD
            )
        )

        val outcome = result.outcome
        assertTrue("Outcome must be NoOp for EphemeralPage input", outcome is ExecutionOutcome.NoOp)
        assertTrue(
            "NoOp reason must indicate EphemeralPage (I-EP1)",
            (outcome as ExecutionOutcome.NoOp).reason.contains("EphemeralPage")
        )
        assertSame("Document must be unchanged on NoOp", scenario.document, result.document)
        assertFalse("canUndo must remain unchanged (no push on NoOp)", engine.canUndo)
    }

    @Test
    fun `reorderOverlay on the last element of its tier subsequence yields NoOp`() {
        val s1Id = ElementId("S1")
        val s2Id = ElementId("S2")
        val s1 = EditorEngineFixtures.newShapeOverlay(elementId = s1Id)
        val s2 = EditorEngineFixtures.newShapeOverlay(elementId = s2Id)
        val scenario = overlayScenario(overlays = listOf(s1, s2))

        // S2 는 같은 겹침 층 부분열 [S1, S2] 의 마지막 — 더 앞으로 갈 곳이 없다.
        val result = engine.execute(
            document = scenario.document,
            cursor = scenario.cursor,
            selection = scenario.selection,
            command = EditorCommand.ReorderOverlay(scenario.pageId, s2Id, OverlayReorder.FORWARD)
        )

        val outcome = result.outcome
        assertTrue("Outcome must be NoOp at the end of the tier subsequence", outcome is ExecutionOutcome.NoOp)
        assertTrue(
            "NoOp reason must indicate the element is not reorderable",
            (outcome as ExecutionOutcome.NoOp).reason.contains("not reorderable")
        )
        assertSame("Document must be unchanged on NoOp", scenario.document, result.document)
        assertFalse("canUndo must remain unchanged (no push on NoOp)", engine.canUndo)
    }

    // =================================================================================
    // T-S4-7 — Undo → 원 리스트, Redo → 재적용
    // =================================================================================

    @Test
    fun `reorderOverlay then Undo restores the original overlay list, then Redo reapplies it`() {
        val s1Id = ElementId("S1")
        val s2Id = ElementId("S2")
        val s1 = EditorEngineFixtures.newShapeOverlay(elementId = s1Id)
        val s2 = EditorEngineFixtures.newShapeOverlay(elementId = s2Id)
        val scenario = overlayScenario(overlays = listOf(s1, s2))

        val afterReorder = engine.execute(
            document = scenario.document,
            cursor = scenario.cursor,
            selection = scenario.selection,
            command = EditorCommand.ReorderOverlay(scenario.pageId, s1Id, OverlayReorder.FORWARD)
        )
        assertEquals(ExecutionOutcome.Success, afterReorder.outcome)
        assertTrue("mutation 이후 canUndo 는 true", engine.canUndo)

        val afterUndo = engine.execute(
            document = afterReorder.document,
            cursor = afterReorder.cursor,
            selection = afterReorder.selection,
            command = EditorCommand.Undo
        )
        assertEquals(ExecutionOutcome.Success, afterUndo.outcome)
        assertSame(
            "Undo should restore the document instance prior to ReorderOverlay",
            scenario.document,
            afterUndo.document
        )

        val afterRedo = engine.execute(
            document = afterUndo.document,
            cursor = afterUndo.cursor,
            selection = afterUndo.selection,
            command = EditorCommand.Redo
        )
        assertEquals(ExecutionOutcome.Success, afterRedo.outcome)
        assertSame(
            "Redo should restore the document instance produced by ReorderOverlay",
            afterReorder.document,
            afterRedo.document
        )
    }

    // =================================================================================
    // T-S4-8 — 연속 두 번의 ReorderOverlay → 별도 Undo entry 2 (buffer 비대상)
    //
    // buffer window 가 열린 스택(800ms · 두 dispatch 간격 100ms)에서 돌린다 — window 0 스택에서는
    // bufferable 명령도 흡수되지 않아 `traits().bufferable` 이 true 여도 entry 2 가 되므로 이 판정의
    // 판별력이 없다. 대조 leg(같은 스택 조건의 InsertText 두 번 → entry 1)가 창이 실제로 흡수함을
    // 같은 자리에서 보인다.
    // =================================================================================

    @Test
    fun `control - two InsertText within the same open buffer window collapse into one Undo entry`() {
        var nowMs = 1_000L
        val bufferedEngine = EditorEngineImpl(
            layoutEngine = stubLayoutEngine,
            undoStack = DefaultUndoStack(bufferWindowMs = 800L, timeProvider = { nowMs }),
            pageTranslation = DefaultElementPageTranslation()
        )
        val builder = EditorEngineFixtures.singleParagraphDocument("Hello")
        val cursor0 = EditorEngineFixtures.cursorAt(builder, paragraphIndex = 0, charOffset = 5)

        val afterFirst = bufferedEngine.execute(
            builder.document, cursor0, Selection.collapsed(cursor0), EditorCommand.InsertText("A")
        )
        nowMs = 1_100L
        val afterSecond = bufferedEngine.execute(
            afterFirst.document, afterFirst.cursor, afterFirst.selection, EditorCommand.InsertText("B")
        )

        val afterUndo = bufferedEngine.execute(
            afterSecond.document, afterSecond.cursor, afterSecond.selection, EditorCommand.Undo
        )
        assertSame("열린 창에서 bufferable 두 번은 entry 1 — 한 번의 Undo 로 원 문서", builder.document, afterUndo.document)
        assertFalse("entry 가 1 개였으므로 더 되돌릴 것이 없어야 함", bufferedEngine.canUndo)
    }

    @Test
    fun `two consecutive ReorderOverlay dispatches create two separate Undo entries`() {
        var nowMs = 1_000L
        val engine = EditorEngineImpl(
            layoutEngine = stubLayoutEngine,
            undoStack = DefaultUndoStack(bufferWindowMs = 800L, timeProvider = { nowMs }),
            pageTranslation = DefaultElementPageTranslation()
        )
        val s1Id = ElementId("S1")
        val i1Id = ElementId("I1")
        val s2Id = ElementId("S2")
        val s1 = EditorEngineFixtures.newShapeOverlay(elementId = s1Id)
        val i1 = EditorEngineFixtures.newImageOverlay(elementId = i1Id)
        val s2 = EditorEngineFixtures.newShapeOverlay(elementId = s2Id)
        val scenario = overlayScenario(overlays = listOf(s1, i1, s2))

        val afterFirst = engine.execute(
            document = scenario.document,
            cursor = scenario.cursor,
            selection = scenario.selection,
            command = EditorCommand.ReorderOverlay(scenario.pageId, s1Id, OverlayReorder.FORWARD)
        )
        assertEquals(ExecutionOutcome.Success, afterFirst.outcome)

        nowMs = 1_100L // 800ms 창 안 — bufferable 이었다면 첫 entry 에 흡수됐을 간격.
        val afterSecond = engine.execute(
            document = afterFirst.document,
            cursor = afterFirst.cursor,
            selection = afterFirst.selection,
            command = EditorCommand.ReorderOverlay(scenario.pageId, s1Id, OverlayReorder.FORWARD)
        )
        assertEquals(ExecutionOutcome.Success, afterSecond.outcome)

        // 첫 Undo — 두 번째 push 만 되돌아감 (첫 push 는 그대로 남아 있어야 함).
        val afterFirstUndo = engine.execute(
            document = afterSecond.document,
            cursor = afterSecond.cursor,
            selection = afterSecond.selection,
            command = EditorCommand.Undo
        )
        assertEquals(ExecutionOutcome.Success, afterFirstUndo.outcome)
        assertSame(
            "First Undo should restore the state right after the first reorder",
            afterFirst.document,
            afterFirstUndo.document
        )
        assertTrue("두 번째 entry 를 되돌린 뒤에도 첫 entry 가 남아 있어야 함", engine.canUndo)

        // 두 번째 Undo — 원 문서로 복귀, 이후 stack 비어야 함(entry 정확히 2개였음의 증거).
        val afterSecondUndo = engine.execute(
            document = afterFirstUndo.document,
            cursor = afterFirstUndo.cursor,
            selection = afterFirstUndo.selection,
            command = EditorCommand.Undo
        )
        assertEquals(ExecutionOutcome.Success, afterSecondUndo.outcome)
        assertSame(
            "Second Undo should restore the original document",
            scenario.document,
            afterSecondUndo.document
        )
        assertFalse("두 entry 를 모두 되돌린 뒤에는 canUndo 가 false 여야 함", engine.canUndo)
    }

    // =================================================================================
    // fixture — PermanentPage (overlays 보유) + EphemeralPage 1 개.
    // =================================================================================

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
        val flow = TextFlow(paragraphs = listOf(paragraph))
        val pageSettings = EditorEngineFixtures.defaultPageSettings()
        val permanentPage = PermanentPage(
            id = permanentPageId,
            pageSettings = pageSettings,
            overlays = overlays,
            flow = flow,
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
        val cursor = Cursor(paragraphId = paragraphId, charOffset = 2)
        return OverlayScenario(
            document = document,
            pageId = permanentPageId,
            ephemeralPageId = ephemeralPageId,
            flow = flow,
            pageSettings = pageSettings,
            cursor = cursor,
            selection = Selection.collapsed(cursor)
        )
    }

    private data class OverlayScenario(
        val document: Document,
        val pageId: PageId,
        val ephemeralPageId: PageId,
        val flow: TextFlow,
        val pageSettings: PageSettings,
        val cursor: Cursor,
        val selection: Selection
    )
}
