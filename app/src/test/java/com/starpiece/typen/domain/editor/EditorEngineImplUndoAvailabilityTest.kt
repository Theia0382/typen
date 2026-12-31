package com.starpiece.typen.domain.editor

import com.starpiece.typen.core.document.geometry.RectEMU
import com.starpiece.typen.core.document.model.Document
import com.starpiece.typen.core.document.model.DocumentId
import com.starpiece.typen.core.document.model.ElementId
import com.starpiece.typen.core.document.model.PageId
import com.starpiece.typen.core.document.model.Paragraph
import com.starpiece.typen.core.document.model.ParagraphFormat
import com.starpiece.typen.core.document.model.ParagraphId
import com.starpiece.typen.core.document.model.PermanentPage
import com.starpiece.typen.core.document.model.Run
import com.starpiece.typen.core.document.model.RunId
import com.starpiece.typen.core.document.model.StrokeElement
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
 * 단위 테스트 — EditorEngineImpl 의 [EditorEngine.canUndo] / [EditorEngine.canRedo] UI-가용
 * 표면 (도메인 plain Boolean 위임).
 *
 * # 검증 영역
 *
 * - **빈 스택 경계**: 진입 시 [canUndo] / [canRedo] 모두 false.
 * - **stack-mutating 천이**: 1 mutation → canUndo true; undo-to-empty → canUndo false +
 *   canRedo true; undo 후 신규 push → canRedo false (redoDeque clear).
 * - **composing group commit**: group 확정으로 undoDeque 에 단일 entry push → canUndo true.
 * - **단일 스택 LIFO (AC3)**: 텍스트 [EditorCommand.InsertText] + 손글씨
 *   [EditorCommand.AddOverlay]([StrokeElement]) + element [EditorCommand.ReplaceOverlay] 를
 *   교차 push 후 [EditorCommand.Undo] 반복이 엄격 LIFO 로 각 편집을 직전 Document 인스턴스로
 *   원복 — 세 종류가 단일 Undo 스택을 공유함을 실 [DefaultUndoStack] 으로 입증.
 *
 * 가용 상태가 곧 검증 대상이므로 정적 stub 이 아닌 실 [EditorEngineImpl] + 실
 * [DefaultUndoStack] 통합으로 검증한다 (tautology 회피). [StubLayoutEngine.layoutDocument] 는
 * 입력 Document 를 그대로 반환하므로 Undo 원복은 [assertSame] 인스턴스 동등성으로 LIFO 를
 * 구조적으로 입증한다.
 */
class EditorEngineImplUndoAvailabilityTest {

    private lateinit var stubLayoutEngine: StubLayoutEngine
    private lateinit var engine: EditorEngineImpl

    @Before
    fun setUp() {
        stubLayoutEngine = StubLayoutEngine()
        // bufferWindowMs = 0 — 연속 bufferable push 의 debounce 병합을 끄고 각 편집을 독립
        // entry 로 만들어 LIFO 천이를 결정적으로 검증한다.
        engine = EditorEngineImpl(
            layoutEngine = stubLayoutEngine,
            undoStack = DefaultUndoStack(bufferWindowMs = 0L),
            pageTranslation = DefaultElementPageTranslation()
        )
    }

    // =================================================================================
    // 빈 스택 경계
    // =================================================================================

    @Test
    fun `empty stack reports no undo and no redo`() {
        assertFalse("진입 시 canUndo 는 false 여야 함", engine.canUndo)
        assertFalse("진입 시 canRedo 는 false 여야 함", engine.canRedo)
    }

    // =================================================================================
    // stack-mutating 천이
    // =================================================================================

    @Test
    fun `single mutation enables undo and keeps redo disabled`() {
        val scenario = textScenario()

        val result = engine.execute(
            document = scenario.document,
            cursor = scenario.cursor,
            selection = scenario.selection,
            command = EditorCommand.InsertText(" World")
        )

        assertEquals(ExecutionOutcome.Success, result.outcome)
        assertTrue("mutation 후 canUndo 는 true", engine.canUndo)
        assertFalse("mutation 후 canRedo 는 false", engine.canRedo)
    }

    @Test
    fun `undo to empty disables undo and enables redo`() {
        val scenario = textScenario()
        val afterInsert = engine.execute(
            document = scenario.document,
            cursor = scenario.cursor,
            selection = scenario.selection,
            command = EditorCommand.InsertText(" World")
        )

        val afterUndo = engine.execute(
            document = afterInsert.document,
            cursor = afterInsert.cursor,
            selection = afterInsert.selection,
            command = EditorCommand.Undo
        )

        assertEquals(ExecutionOutcome.Success, afterUndo.outcome)
        assertFalse("undo-to-empty 후 canUndo 는 false", engine.canUndo)
        assertTrue("undo 후 canRedo 는 true", engine.canRedo)
    }

    @Test
    fun `new mutation after undo clears redo`() {
        val scenario = textScenario()
        val afterInsert = engine.execute(
            document = scenario.document,
            cursor = scenario.cursor,
            selection = scenario.selection,
            command = EditorCommand.InsertText(" World")
        )
        val afterUndo = engine.execute(
            document = afterInsert.document,
            cursor = afterInsert.cursor,
            selection = afterInsert.selection,
            command = EditorCommand.Undo
        )
        assertTrue("undo 후 canRedo 는 true (precondition)", engine.canRedo)

        val afterNewEdit = engine.execute(
            document = afterUndo.document,
            cursor = afterUndo.cursor,
            selection = afterUndo.selection,
            command = EditorCommand.InsertText("!")
        )

        assertEquals(ExecutionOutcome.Success, afterNewEdit.outcome)
        assertTrue("신규 편집 후 canUndo 는 true", engine.canUndo)
        assertFalse("신규 편집은 redoDeque 를 비워 canRedo false", engine.canRedo)
    }

    // =================================================================================
    // composing group commit
    // =================================================================================

    @Test
    fun `composing group commit enables undo`() {
        val scenario = textScenario()
        engine.beginUndoGroup()
        // group 진행 중 push 는 undoDeque 에 들어가지 않아 canUndo 는 아직 false.
        engine.execute(
            document = scenario.document,
            cursor = scenario.cursor,
            selection = scenario.selection,
            command = EditorCommand.InsertText("가")
        )
        assertFalse("group 진행 중 canUndo 는 false (undoDeque empty)", engine.canUndo)

        engine.commitUndoGroup()

        assertTrue("group commit 후 canUndo 는 true (단일 entry push)", engine.canUndo)
        assertFalse("group commit 후 canRedo 는 false", engine.canRedo)
    }

    // =================================================================================
    // 단일 스택 LIFO (AC3) — 텍스트 + 손글씨 + element 혼합
    // =================================================================================

    @Test
    fun `mixed text handwriting and element edits share one LIFO undo stack`() {
        val pageId = PageId("page-mixed")
        val existingStrokeId = ElementId("stroke-existing")
        val scenario = textScenario(pageId = pageId, overlays = listOf(
            EditorEngineFixtures.newStrokeOverlay(elementId = existingStrokeId)
        ))
        val doc0 = scenario.document

        // 1) 텍스트 편집 — InsertText.
        val r1 = engine.execute(
            document = doc0,
            cursor = scenario.cursor,
            selection = scenario.selection,
            command = EditorCommand.InsertText(" World")
        )
        assertEquals(ExecutionOutcome.Success, r1.outcome)
        val doc1 = r1.document

        // 2) 손글씨 편집 — AddOverlay(StrokeElement).
        val addedStrokeId = ElementId("stroke-added")
        val r2 = engine.execute(
            document = doc1,
            cursor = r1.cursor,
            selection = r1.selection,
            command = EditorCommand.AddOverlay(
                target = EditorCommand.AddOverlay.Target.Page(pageId),
                element = EditorEngineFixtures.newStrokeOverlay(elementId = addedStrokeId)
            )
        )
        // AddOverlay 는 OverlayAdded(AddedToPermanent) 로 mutation 성공 — Undo 기록 판정(mutatesForUndo)이
        // 단일 스택에 push 한다.
        assertEquals(
            ExecutionOutcome.OverlayAdded(OverlayAddResult.AddedToPermanent),
            r2.outcome
        )
        val doc2 = r2.document

        // 3) element 편집 — ReplaceOverlay(기존 stroke 를 새 bounds 로 swap).
        val r3 = engine.execute(
            document = doc2,
            cursor = r2.cursor,
            selection = r2.selection,
            command = EditorCommand.ReplaceOverlay(
                pageId = pageId,
                element = EditorEngineFixtures.newStrokeOverlay(
                    elementId = existingStrokeId,
                    bounds = RectEMU(left = 500, top = 500, right = 700, bottom = 700)
                )
            )
        )
        assertEquals(ExecutionOutcome.Success, r3.outcome)
        val doc3 = r3.document

        // 세 편집이 모두 단일 스택에 누적 — canUndo true.
        assertTrue("3 mixed 편집 후 canUndo 는 true", engine.canUndo)

        // content 정합 — doc3 는 2 overlay (기존 swap + added) + 교체된 bounds 반영.
        assertEquals(2, overlaysOf(doc3, pageId).size)
        assertEquals(
            RectEMU(left = 500, top = 500, right = 700, bottom = 700),
            overlaysOf(doc3, pageId).first { it.id == existingStrokeId }.bounds
        )

        // LIFO Undo #1 — element 편집(ReplaceOverlay) 원복 → doc2 인스턴스.
        val u1 = engine.execute(
            document = doc3, cursor = r3.cursor, selection = r3.selection,
            command = EditorCommand.Undo
        )
        assertSame("Undo #1 은 ReplaceOverlay 직전 Document(doc2) 로 원복", doc2, u1.document)
        assertTrue(engine.canUndo)
        assertTrue(engine.canRedo)

        // LIFO Undo #2 — 손글씨 편집(AddOverlay) 원복 → doc1 인스턴스.
        val u2 = engine.execute(
            document = u1.document, cursor = u1.cursor, selection = u1.selection,
            command = EditorCommand.Undo
        )
        assertSame("Undo #2 는 AddOverlay 직전 Document(doc1) 로 원복", doc1, u2.document)
        assertEquals("doc1 은 손글씨 추가 전 — 기존 1 overlay 만", 1, overlaysOf(u2.document, pageId).size)

        // LIFO Undo #3 — 텍스트 편집(InsertText) 원복 → doc0 인스턴스.
        val u3 = engine.execute(
            document = u2.document, cursor = u2.cursor, selection = u2.selection,
            command = EditorCommand.Undo
        )
        assertSame("Undo #3 은 InsertText 직전 Document(doc0) 로 원복", doc0, u3.document)
        assertFalse("전부 원복 후 canUndo 는 false", engine.canUndo)
        assertTrue("전부 원복 후 canRedo 는 true", engine.canRedo)
    }

    // =================================================================================
    // 헬퍼
    // =================================================================================

    private fun overlaysOf(document: Document, pageId: PageId) =
        document.pages.filterIsInstance<PermanentPage>().first { it.id == pageId }.overlays

    /**
     * 단일 PermanentPage("Hello") + 지정 overlays 시나리오. cursor 는 paragraph 끝(offset 5).
     */
    private fun textScenario(
        pageId: PageId = PageId("page-undo"),
        overlays: List<StrokeElement> = emptyList()
    ): UndoScenario {
        val paragraphId = ParagraphId("para-undo")
        val runId = RunId("run-undo")
        val paragraph = Paragraph(
            id = paragraphId,
            format = ParagraphFormat(),
            runs = listOf(Run(id = runId, text = "Hello", format = TextFormat()))
        )
        val page = PermanentPage(
            id = pageId,
            pageSettings = EditorEngineFixtures.defaultPageSettings(),
            overlays = overlays,
            flow = TextFlow(paragraphs = listOf(paragraph)),
            ephemeralPageIds = emptyList()
        )
        val document = Document(
            id = DocumentId.generate(),
            pages = listOf(page),
            metadata = null
        )
        val cursor = Cursor(paragraphId = paragraphId, charOffset = 5)
        return UndoScenario(document, cursor, Selection.collapsed(cursor))
    }

    private data class UndoScenario(
        val document: Document,
        val cursor: Cursor,
        val selection: Selection
    )
}
