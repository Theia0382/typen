package com.starpiece.typen.domain.editor

import com.starpiece.typen.document.Emu
import com.starpiece.typen.document.PointEMU
import com.starpiece.typen.document.RectEMU
import com.starpiece.typen.document.CaretPosition
import com.starpiece.typen.document.SelectionFragment
import com.starpiece.typen.document.TextHitResult
import com.starpiece.typen.domain.editor.fixtures.EditorEngineFixtures
import com.starpiece.typen.domain.editor.fixtures.StubLayoutEngine
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import com.starpiece.typen.document.layout.domain.DefaultElementPageTranslation

/**
 * 단위 테스트 — [EditorEngineImpl] 의 Undo / Redo 본문.
 *
 * # 검증 영역
 *
 * - **Undo / Redo 본문** — UndoStack 의 직전 / forward snapshot 으로 rollback.
 * - **execute 의 UndoStack push 통합** — mutation 발생 시 직전 snapshot 자동 push.
 * - **Undo 기록 정책(명령 속성 `traits().recordsUndo`)** — MoveCursor / ExtendSelection / Undo / Redo / RollbackToSnapshot
 *   는 push 0.
 * - **LayoutEngine.layoutDocument 호출** — Undo / Redo 시 전체 재계산 위임.
 * - **분기 stack 정책** — Undo 후 새 mutation 발생 시 RedoStack 자동 비움.
 *
 * debounce 를 비활성화 (bufferWindowMs = 0) 하여 매 mutation command 마다 별도 entry 가
 * push 되는 LIFO 순서 검증에 집중합니다. debounce buffering 동작은
 * [DefaultUndoStackTest] 에서 별도 검증합니다.
 */
class EditorEngineImplUndoRedoTest {

    private lateinit var stubLayoutEngine: StubLayoutEngine
    private lateinit var undoStack: DefaultUndoStack
    private lateinit var engine: EditorEngineImpl

    @Before
    fun setUp() {
        stubLayoutEngine = StubLayoutEngine()
        // debounce 비활성화 (bufferWindowMs = 0) — 본 테스트는 LIFO 순서 및 push 정책 검증 전용.
        // debounce buffering 자체의 동작은 DefaultUndoStackTest 에서 별도 검증.
        undoStack = DefaultUndoStack(bufferWindowMs = 0L)
        engine = EditorEngineImpl(
            layoutEngine = stubLayoutEngine,
            undoStack = undoStack,
            pageTranslation = DefaultElementPageTranslation()
        )
    }

    // =================================================================================
    // §10 Undo — 직전 snapshot 으로 rollback
    // =================================================================================

    @Test
    fun `InsertText then Undo should restore previous document and cursor`() {
        val builder = EditorEngineFixtures.singleParagraphDocument("Hello")
        val initialCursor = EditorEngineFixtures.cursorAt(builder, paragraphIndex = 0, charOffset = 5)
        val initialSelection = Selection.collapsed(initialCursor)
        val initialDocument = builder.document

        // InsertText : "Hello" + " World" = "Hello World" + cursor charOffset 11.
        val afterInsert = engine.execute(
            document = initialDocument,
            cursor = initialCursor,
            selection = initialSelection,
            command = EditorCommand.InsertText(" World")
        )
        assertEquals(ExecutionOutcome.Success, afterInsert.outcome)
        assertTrue("UndoStack should record InsertText mutation", undoStack.canUndo)

        // Undo : "Hello" 로 복원.
        val afterUndo = engine.execute(
            document = afterInsert.document,
            cursor = afterInsert.cursor,
            selection = afterInsert.selection,
            command = EditorCommand.Undo
        )

        assertEquals(ExecutionOutcome.Success, afterUndo.outcome)
        // Document 는 InsertText 직전의 인스턴스 (StubLayoutEngine.layoutDocument 는 입력 그대로 반환).
        assertSame("Undo should restore previous document instance", initialDocument, afterUndo.document)
        assertEquals("Undo should restore previous cursor", initialCursor, afterUndo.cursor)
        assertEquals("Undo should collapse selection at restored cursor", initialSelection, afterUndo.selection)
    }

    @Test
    fun `multiple InsertText then multiple Undo should LIFO restore each previous state`() {
        // 시나리오: Document 0 → InsertText A → Document 1 → InsertText B → Document 2 →
        //           Undo (→ Document 1) → Undo (→ Document 0).
        val builder = EditorEngineFixtures.singleParagraphDocument("X")
        val cursor0 = EditorEngineFixtures.cursorAt(builder, paragraphIndex = 0, charOffset = 1)
        val selection0 = Selection.collapsed(cursor0)
        val document0 = builder.document

        val afterA = engine.execute(document0, cursor0, selection0, EditorCommand.InsertText("A"))
        val document1 = afterA.document
        val cursor1 = afterA.cursor

        val afterB = engine.execute(document1, cursor1, Selection.collapsed(cursor1), EditorCommand.InsertText("B"))
        val document2 = afterB.document
        val cursor2 = afterB.cursor

        // Undo 1 : Document 1 + cursor 1 로 복원.
        val undo1 = engine.execute(document2, cursor2, Selection.collapsed(cursor2), EditorCommand.Undo)
        assertSame("First Undo should restore document1", document1, undo1.document)
        assertEquals(cursor1, undo1.cursor)

        // Undo 2 : Document 0 + cursor 0 으로 복원.
        val undo2 = engine.execute(undo1.document, undo1.cursor, undo1.selection, EditorCommand.Undo)
        assertSame("Second Undo should restore document0", document0, undo2.document)
        assertEquals(cursor0, undo2.cursor)
    }

    // =================================================================================
    // §10 Redo — RedoStack 의 forward snapshot 으로 forward
    // =================================================================================

    /**
     * Editor spec §10.3 — 외부 state 주입 정합 후 Redo round-trip 검증.
     *
     * 외부 state 주입 path (Editor spec §10.3 — currentSnapshot 주입):
     *  - InsertText("Y") → undoStack.push(snapshot("X")) — mutation 직전 state
     *  - Undo → undoStack.pop(= snapshot("X")) + redoStack.push(currentSnapshot("XY")) — mutation 직후 state
     *  - Redo → redoStack.pop(= snapshot("XY")) + undoStack.push(currentSnapshot("X"))
     *
     * 본 test 의 reference equality (`assertSame`) 는 [StubLayoutEngine.layoutDocument] 가
     * 입력 Document 를 그대로 반환 (identity passthrough) 하므로 외부 state 주입 path 에서도 유효.
     * [com.starpiece.typen.domain.editor.engine.UndoHistory.redo] 는 `layoutEngine.layoutDocument(snapshot.document)` 호출 후
     * 결과를 [EditorResult.document] 로 반환하며, snapshot.document 는 Undo 시점에 redoStack
     * 으로 push 된 currentSnapshot 의 document (= [documentAfterInsert]) 와 동일 reference.
     *
     * Editor spec §10.3 의 "Redo 정합 검증" 표 (a)~(d) 의 round-trip 항등성을 단위 test
     * 차원에서 확인.
     */
    @Test
    fun `Undo then Redo should restore forward snapshot`() {
        val builder = EditorEngineFixtures.singleParagraphDocument("X")
        val cursor0 = EditorEngineFixtures.cursorAt(builder, paragraphIndex = 0, charOffset = 1)
        val selection0 = Selection.collapsed(cursor0)

        val afterInsert = engine.execute(builder.document, cursor0, selection0, EditorCommand.InsertText("Y"))
        val cursorAfterInsert = afterInsert.cursor
        val documentAfterInsert = afterInsert.document

        val afterUndo = engine.execute(
            documentAfterInsert, cursorAfterInsert, afterInsert.selection, EditorCommand.Undo
        )
        assertTrue("RedoStack should be populated after Undo", undoStack.canRedo)

        val afterRedo = engine.execute(
            afterUndo.document, afterUndo.cursor, afterUndo.selection, EditorCommand.Redo
        )

        assertEquals(ExecutionOutcome.Success, afterRedo.outcome)
        // Redo 는 Undo 가 redoStack 으로 push 한 currentSnapshot (= InsertText 직후 state) 으로 forward.
        assertSame("Redo should restore document after Insert", documentAfterInsert, afterRedo.document)
        assertEquals("Redo should restore cursor after Insert", cursorAfterInsert, afterRedo.cursor)
    }

    @Test
    fun `Redo after new InsertText should be NoOp (branch policy)`() {
        // 시나리오: InsertText A → Undo → InsertText B (RedoStack 자동 비움) → Redo (NoOp).
        val builder = EditorEngineFixtures.singleParagraphDocument("X")
        val cursor0 = EditorEngineFixtures.cursorAt(builder, paragraphIndex = 0, charOffset = 1)
        val selection0 = Selection.collapsed(cursor0)

        val afterA = engine.execute(builder.document, cursor0, selection0, EditorCommand.InsertText("A"))
        engine.execute(afterA.document, afterA.cursor, afterA.selection, EditorCommand.Undo)
        assertTrue(undoStack.canRedo)

        // 새 InsertText 발생 → RedoStack 자동 비움.
        val afterB = engine.execute(builder.document, cursor0, selection0, EditorCommand.InsertText("B"))
        assertFalse("RedoStack should be cleared after new mutation", undoStack.canRedo)

        // Redo → NoOp (RedoStack empty).
        val afterRedo = engine.execute(
            afterB.document, afterB.cursor, afterB.selection, EditorCommand.Redo
        )
        assertTrue(
            "Redo on empty RedoStack should produce NoOp outcome",
            afterRedo.outcome is ExecutionOutcome.NoOp
        )
    }

    // =================================================================================
    // §10 — Undo / Redo 가 push 0
    // =================================================================================

    @Test
    fun `Undo command should not push to UndoStack`() {
        val builder = EditorEngineFixtures.singleParagraphDocument("X")
        val cursor0 = EditorEngineFixtures.cursorAt(builder, paragraphIndex = 0, charOffset = 1)
        val selection0 = Selection.collapsed(cursor0)

        val afterInsert = engine.execute(builder.document, cursor0, selection0, EditorCommand.InsertText("A"))
        // UndoStack size = 1 (InsertText push).
        engine.execute(afterInsert.document, afterInsert.cursor, afterInsert.selection, EditorCommand.Undo)
        // Undo 후 — UndoStack 은 비고, RedoStack 에 1 개. Undo 명령 자체는 push 0.
        assertFalse("UndoStack should be empty after single Insert + Undo", undoStack.canUndo)
        assertTrue("RedoStack should have single entry from Undo", undoStack.canRedo)
    }

    @Test
    fun `Redo command should not push to UndoStack`() {
        val builder = EditorEngineFixtures.singleParagraphDocument("X")
        val cursor0 = EditorEngineFixtures.cursorAt(builder, paragraphIndex = 0, charOffset = 1)
        val selection0 = Selection.collapsed(cursor0)

        val afterInsert = engine.execute(builder.document, cursor0, selection0, EditorCommand.InsertText("A"))
        val afterUndo = engine.execute(
            afterInsert.document, afterInsert.cursor, afterInsert.selection, EditorCommand.Undo
        )
        // Redo 호출 — Redo 명령 자체는 push 0 이지만, UndoStack 에는 redo() 가 자체적으로 push 함.
        engine.execute(afterUndo.document, afterUndo.cursor, afterUndo.selection, EditorCommand.Redo)

        // Redo 후 — UndoStack 1 개 (UndoStack.redo() 가 redoStack 에서 undoStack 으로 이동).
        // UndoStack.redo() 의 내부 push 는 본 mutation push 정책과 무관 (stack 자체 동작).
        assertTrue("After Redo, UndoStack should have entry from internal redo()", undoStack.canUndo)
        // RedoStack 은 empty (단일 entry 가 undo() 로 이동).
        assertFalse("RedoStack should be empty after single Redo", undoStack.canRedo)
    }

    // =================================================================================
    // §10 — MoveCursor / ExtendSelection 은 push 0 (mutation 0)
    // =================================================================================

    @Test
    fun `MoveCursor should not push to UndoStack (no mutation)`() {
        val builder = EditorEngineFixtures.singlePagePhraseDocument(
            paragraphTexts = listOf("Hello", "World")
        )
        val cursor0 = EditorEngineFixtures.cursorAt(builder, paragraphIndex = 0, charOffset = 5)
        val selection0 = Selection.collapsed(cursor0)

        engine.execute(
            builder.document, cursor0, selection0,
            EditorCommand.MoveCursor(
                CursorTarget.Direction(MoveDirection.Right, MoveGranularity.Character)
            )
        )

        assertFalse("MoveCursor should not push to UndoStack", undoStack.canUndo)
    }

    /**
     * 명령 속성 `traits()` 의 Undo 기록 제외(`recordsUndo = false`)(참고: editor Spec §10.1) — 성공해도 push 0. Document 무변동인데 undo
     * entry 가 생기는 결함(참고: editor Spec §10.2.2 — 선택 소거가 되돌리기 entry 를 만드는 결함)을 봉인한다.
     */
    @Test
    fun `SelectPageText should not push to UndoStack even on Success`() {
        val builder = EditorEngineFixtures.singlePagePhraseDocument(
            paragraphTexts = listOf("Hello", "World")
        )
        stubLayoutEngine.stubCaretPosition = CaretPosition(
            pageId = builder.permanentPageIds.first(),
            rect = RectEMU(Emu(0), Emu(0), Emu(0), Emu(0)),
            baselineOffsetEmu = Emu(0L)
        )
        val cursor0 = EditorEngineFixtures.cursorAt(builder, paragraphIndex = 0, charOffset = 2)
        val selection0 = Selection.collapsed(cursor0)

        val result = engine.execute(builder.document, cursor0, selection0, EditorCommand.SelectPageText)

        assertEquals(ExecutionOutcome.Success, result.outcome)
        assertFalse("SelectPageText should not push to UndoStack", undoStack.canUndo)
    }

    @Test
    fun `ExtendSelection should not push to UndoStack (no mutation)`() {
        val builder = EditorEngineFixtures.singlePagePhraseDocument(
            paragraphTexts = listOf("Hello", "World")
        )
        val cursor0 = EditorEngineFixtures.cursorAt(builder, paragraphIndex = 0, charOffset = 0)
        val selection0 = Selection.collapsed(cursor0)

        engine.execute(
            builder.document, cursor0, selection0,
            EditorCommand.ExtendSelection(
                CursorTarget.Direction(MoveDirection.Right, MoveGranularity.Character)
            )
        )

        assertFalse("ExtendSelection should not push to UndoStack", undoStack.canUndo)
    }

    // =================================================================================
    // §10 — RollbackToSnapshot 은 push 0
    // =================================================================================

    @Test
    fun `RollbackToSnapshot should not push to UndoStack`() {
        val builder = EditorEngineFixtures.singleParagraphDocument("Hello")
        val cursor0 = EditorEngineFixtures.cursorAt(builder, paragraphIndex = 0, charOffset = 0)
        val selection0 = Selection.collapsed(cursor0)
        val snapshot = DocumentSnapshot(
            document = builder.document,
            cursor = cursor0,
            selection = selection0
        )

        engine.execute(
            builder.document, cursor0, selection0,
            EditorCommand.RollbackToSnapshot(snapshot)
        )

        assertFalse("RollbackToSnapshot should not push to UndoStack", undoStack.canUndo)
    }

    // =================================================================================
    // §10 — Undo / Redo 의 LayoutEngine.layoutDocument 호출 검증 (전체 재계산)
    // =================================================================================

    @Test
    fun `Undo should call layoutDocument exactly once for full recalculation`() {
        val builder = EditorEngineFixtures.singleParagraphDocument("X")
        val cursor0 = EditorEngineFixtures.cursorAt(builder, paragraphIndex = 0, charOffset = 1)
        val selection0 = Selection.collapsed(cursor0)

        val afterInsert = engine.execute(builder.document, cursor0, selection0, EditorCommand.InsertText("A"))
        val baselineLayoutDocumentCalls = stubLayoutEngine.layoutDocumentCalls.size

        engine.execute(afterInsert.document, afterInsert.cursor, afterInsert.selection, EditorCommand.Undo)

        // Undo 가 layoutDocument 를 정확히 1 회 호출 — 전체 재계산 위임.
        assertEquals(
            "Undo should add exactly 1 layoutDocument call",
            baselineLayoutDocumentCalls + 1,
            stubLayoutEngine.layoutDocumentCalls.size
        )
        // 호출 인자는 snapshot 의 Document (= 직전 InsertText 의 input document = builder.document).
        assertSame(
            "layoutDocument should receive snapshot's document",
            builder.document,
            stubLayoutEngine.layoutDocumentCalls.last()
        )
    }

    @Test
    fun `Redo should call layoutDocument exactly once for full recalculation`() {
        val builder = EditorEngineFixtures.singleParagraphDocument("X")
        val cursor0 = EditorEngineFixtures.cursorAt(builder, paragraphIndex = 0, charOffset = 1)
        val selection0 = Selection.collapsed(cursor0)

        val afterInsert = engine.execute(builder.document, cursor0, selection0, EditorCommand.InsertText("A"))
        val afterUndo = engine.execute(
            afterInsert.document, afterInsert.cursor, afterInsert.selection, EditorCommand.Undo
        )
        val baselineLayoutDocumentCalls = stubLayoutEngine.layoutDocumentCalls.size

        engine.execute(afterUndo.document, afterUndo.cursor, afterUndo.selection, EditorCommand.Redo)

        // Redo 가 layoutDocument 를 정확히 1 회 호출.
        assertEquals(
            "Redo should add exactly 1 layoutDocument call",
            baselineLayoutDocumentCalls + 1,
            stubLayoutEngine.layoutDocumentCalls.size
        )
    }

    // =================================================================================
    // §10 — Undo / Redo empty 케이스
    // =================================================================================

    @Test
    fun `Undo on empty UndoStack should return NoOp outcome`() {
        val builder = EditorEngineFixtures.singleParagraphDocument("Hello")
        val cursor0 = EditorEngineFixtures.cursorAt(builder, paragraphIndex = 0, charOffset = 0)
        val selection0 = Selection.collapsed(cursor0)

        val result = engine.execute(builder.document, cursor0, selection0, EditorCommand.Undo)

        assertTrue(
            "Undo on empty UndoStack should produce NoOp outcome",
            result.outcome is ExecutionOutcome.NoOp
        )
        // Document / cursor / selection 은 입력 그대로.
        assertSame(builder.document, result.document)
        assertEquals(cursor0, result.cursor)
        assertEquals(selection0, result.selection)
    }

    @Test
    fun `Redo on empty RedoStack should return NoOp outcome`() {
        val builder = EditorEngineFixtures.singleParagraphDocument("Hello")
        val cursor0 = EditorEngineFixtures.cursorAt(builder, paragraphIndex = 0, charOffset = 0)
        val selection0 = Selection.collapsed(cursor0)

        val result = engine.execute(builder.document, cursor0, selection0, EditorCommand.Redo)

        assertTrue(
            "Redo on empty RedoStack should produce NoOp outcome",
            result.outcome is ExecutionOutcome.NoOp
        )
        assertSame(builder.document, result.document)
        assertEquals(cursor0, result.cursor)
        assertEquals(selection0, result.selection)
    }

    // =================================================================================
    // §10 — Insert mutation 이 실제로 발생했는지 검증 (sanity check + UndoStack push 정책)
    // =================================================================================

    @Test
    fun `InsertText mutation should be undone (round-trip text content)`() {
        // 시나리오: "Hello" → InsertText("ABC") at offset 5 → "HelloABC" → Undo → "Hello".
        val builder = EditorEngineFixtures.singleParagraphDocument("Hello")
        val cursor0 = EditorEngineFixtures.cursorAt(builder, paragraphIndex = 0, charOffset = 5)
        val selection0 = Selection.collapsed(cursor0)

        val afterInsert = engine.execute(builder.document, cursor0, selection0, EditorCommand.InsertText("ABC"))
        // 변경 후 paragraph 텍스트 검증.
        val insertedParagraph = afterInsert.document.findOwningPermanentPage(builder.paragraphIds[0])
            ?.first?.flow?.paragraphs?.first { it.id == builder.paragraphIds[0] }!!
        assertEquals("HelloABC", insertedParagraph.runs.joinToString("") { it.text })
        // Document instance 는 다른 인스턴스 (mutation 발생 — referential equality 不).
        assertNotEquals(builder.document, afterInsert.document)

        // Undo 후 복원 검증.
        val afterUndo = engine.execute(
            afterInsert.document, afterInsert.cursor, afterInsert.selection, EditorCommand.Undo
        )
        val undoneParagraph = afterUndo.document.findOwningPermanentPage(builder.paragraphIds[0])
            ?.first?.flow?.paragraphs?.first { it.id == builder.paragraphIds[0] }!!
        assertEquals("Hello", undoneParagraph.runs.joinToString("") { it.text })
    }

    // =================================================================================
    // AlignSelectionFocus 는 push 0 (selection 만 변경, Document 무변동 — 참고: editor Spec §10)
    // =================================================================================

    @Test
    fun `AlignSelectionFocus should not push to UndoStack (no mutation)`() {
        val builder = EditorEngineFixtures.singlePagePhraseDocument(
            paragraphTexts = listOf("Hello", "World")
        )
        val anchor = EditorEngineFixtures.cursorAt(builder, paragraphIndex = 0, charOffset = 1)
        val focus = EditorEngineFixtures.cursorAt(builder, paragraphIndex = 1, charOffset = 3)
        val selection = Selection(anchor = anchor, focus = focus)

        engine.execute(
            builder.document, focus, selection,
            EditorCommand.AlignSelectionFocus(SelectionEdge.Start)
        )

        assertFalse("AlignSelectionFocus should not push to UndoStack", undoStack.canUndo)
    }

    // =================================================================================
    // SelectTextUnitAt 은 push 0 (selection 만 변경, Document 무변동 — 참고: editor Spec §10) — G10
    // =================================================================================

    @Test
    fun `SelectTextUnitAt should not push to UndoStack (no mutation)`() {
        val builder = EditorEngineFixtures.singleParagraphDocument("Hello World")
        val pageId = builder.permanentPageIds[0]
        val paragraphId = builder.paragraphIds[0]
        val cursor0 = EditorEngineFixtures.cursorAt(builder, paragraphIndex = 0, charOffset = 0)
        val selection0 = Selection.collapsed(cursor0)
        stubLayoutEngine.stubTextHitResult = TextHitResult(
            paragraphId = paragraphId,
            paragraphIndex = 0,
            lineIndex = 0,
            segmentIndex = 0,
            charOffset = 0
        )
        val glyphRect = RectEMU(left = Emu(0), top = Emu(0), right = Emu(100), bottom = Emu(100))
        stubLayoutEngine.stubSelectionBounds = listOf(SelectionFragment(pageId, listOf(glyphRect)))

        val result = engine.execute(
            builder.document, cursor0, selection0,
            EditorCommand.SelectTextUnitAt(pageId, PointEMU(Emu(0), Emu(0)), TextSelectionUnit.Sentence)
        )

        assertEquals(ExecutionOutcome.TextUnitSelected(TextSelectionUnit.Sentence), result.outcome)
        assertFalse("SelectTextUnitAt should not push to UndoStack", undoStack.canUndo)
    }
}
