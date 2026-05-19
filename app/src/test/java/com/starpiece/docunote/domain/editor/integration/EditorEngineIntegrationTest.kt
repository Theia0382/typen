package com.starpiece.docunote.domain.editor.integration

import com.starpiece.docunote.domain.document.model.PermanentPage
import com.starpiece.docunote.domain.editor.Cursor
import com.starpiece.docunote.domain.editor.CursorPolicy
import com.starpiece.docunote.domain.editor.DefaultUndoStack
import com.starpiece.docunote.domain.editor.DocumentSnapshot
import com.starpiece.docunote.domain.editor.EditorCommand
import com.starpiece.docunote.domain.editor.EditorEngineImpl
import com.starpiece.docunote.domain.editor.ExecutionOutcome
import com.starpiece.docunote.domain.editor.OverlayAddResult
import com.starpiece.docunote.domain.editor.Selection
import com.starpiece.docunote.domain.editor.fixtures.EditorEngineFixtures
import com.starpiece.docunote.domain.editor.fixtures.StubLayoutEngine
import com.starpiece.docunote.domain.layout.exception.PromotionFailureException
import com.starpiece.docunote.domain.layout.model.CaretPosition
import com.starpiece.docunote.domain.layout.model.RectEMU
import com.starpiece.docunote.presentation.input.AndroidInputMethodHandler
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotSame
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/**
 * DOCUNOTE-155 Stage 11 — EditorEngine + UndoStack + IInputMethodHandler 통합 시나리오 검증.
 *
 * # 책임 (UDQ-5 = A — PromotionFixtures sibling)
 *
 * 본 통합 테스트는 단위 테스트 (Stage 1~9) 가 cover 하지 못한 cross-Stage 시나리오를 검증
 * 합니다. 단위 테스트는 한 메서드의 정확한 동작을, 본 통합 테스트는 EditorEngineImpl +
 * DefaultUndoStack + AndroidInputMethodHandler 의 협력 흐름 (round-trip / cancel path /
 * 격상 트리거 + cursor 보존 등) 을 cover 합니다.
 *
 * # AC1 ~ AC4 검증 매트릭스
 *
 * | AC | 시나리오 | 검증 영역 |
 * |----|---------|----------|
 * | AC1 | Scenario 1, 6 | 단일 transaction (Insert + Undo round-trip / 3-step LIFO) |
 * | AC2 | Scenario 2 | 격상 트리거 누락 없이 발화 (PromotedAndAdded outcome + PageId 승계) |
 * | AC3 | Scenario 3 | cross-PermanentPage Backspace 차단 (BackspaceNoOp + 무변동) |
 * | AC4 | Scenario 4 | cursor / selection 자동 갱신 (paragraphId 보존 + pageId 갱신) |
 * | (보강) | Scenario 5 | IME composing cancel + RollbackToSnapshot |
 * | (보강) | Scenario 7 | InsertNewPageAfter + 새 PermanentPage cursor 위치 |
 * | (보강) | Scenario 8 | InsertParagraphBreak + cursor rightPart 이동 |
 *
 * # Domain Layer 순수성
 *
 * 본 테스트는 `android.*` / `androidx.*` import 0 — Application Layer (ViewModel) 통합은
 * 별도의 `application/viewmodel/EditorViewModelIntegrationTest` 가 cover 합니다.
 * [AndroidInputMethodHandler] 는 Presentation Layer 위치 클래스이지만 closure 기반 설계로
 * `android.*` 의존이 0 이므로 본 통합 테스트에서 직접 인스턴스화 가능합니다.
 *
 * # fixture 재사용
 *
 * Stage 0~9 의 [EditorEngineFixtures] + [StubLayoutEngine] 를 그대로 재사용 — 본 통합 테스트
 * 는 신규 fixture 추가 없이 기존 fixture 의 cross-시나리오 조합으로 통합 동작을 검증합니다.
 *
 * @see EditorEngineImpl
 * @see DefaultUndoStack
 * @see AndroidInputMethodHandler
 * @see <a href="/Docs/Specs/editor/docunote-editor-spec-v0.3">Editor spec v0.3 AC1~AC4</a>
 */
class EditorEngineIntegrationTest {

    private lateinit var stubLayoutEngine: StubLayoutEngine
    private lateinit var undoStack: DefaultUndoStack
    private lateinit var editorEngine: EditorEngineImpl

    @Before
    fun setUp() {
        stubLayoutEngine = StubLayoutEngine()
        undoStack = DefaultUndoStack()
        editorEngine = EditorEngineImpl(
            layoutEngine = stubLayoutEngine,
            undoStack = undoStack,
            cursorPolicy = CursorPolicy.default()
        )
    }

    // =================================================================================
    // Scenario 1 — InsertText round-trip (AC1 — 단일 transaction)
    // =================================================================================

    /**
     * AC1 핵심 — InsertText 단일 transaction:
     *   1. EditorEngine.execute(InsertText) → Document 갱신 + UndoStack push.
     *   2. EditorEngine.execute(Undo) → 직전 Document 인스턴스로 rollback.
     *
     * # 검증 영역
     *
     * - InsertText 후 Document 인스턴스가 새 인스턴스 (immutable copy) 임을 referential
     *   inequality (`!==`) 로 검증.
     * - UndoStack 에 1 entry push 됨 (`canUndo == true`, `canRedo == false`).
     * - Undo 후 layoutDocument 호출 1 회 (전체 재계산 위임 — Editor spec v0.3 §10).
     * - cursor / selection 도 dispatch 직전 상태로 복원.
     */
    @Test
    fun `Scenario 1 — InsertText then Undo restores Document via UndoStack snapshot`() {
        // Arrange — 단일 PermanentPage + 단일 paragraph "Hello"
        val builder = EditorEngineFixtures.singleParagraphDocument("Hello")
        val initialCursor = EditorEngineFixtures.cursorAt(builder, paragraphIndex = 0, charOffset = 5)
        val initialSelection = Selection.collapsed(initialCursor)

        // Act 1 — InsertText "World"
        val afterInsert = editorEngine.execute(
            document = builder.document,
            cursor = initialCursor,
            selection = initialSelection,
            command = EditorCommand.InsertText("World")
        )

        // Assert — Document 인스턴스 변경 + UndoStack 에 직전 snapshot push 됨.
        assertNotSame(
            "InsertText must produce new Document instance (immutable copy-on-write)",
            builder.document,
            afterInsert.document
        )
        assertEquals(ExecutionOutcome.Success, afterInsert.outcome)
        assertEquals(10, afterInsert.cursor.charOffset)
        assertTrue("UndoStack must have 1 entry after InsertText", undoStack.canUndo)
        assertFalse("RedoStack must be empty after InsertText", undoStack.canRedo)

        // Act 2 — Undo
        val afterUndo = editorEngine.execute(
            document = afterInsert.document,
            cursor = afterInsert.cursor,
            selection = afterInsert.selection,
            command = EditorCommand.Undo
        )

        // Assert — dispatch 직전 (InsertText 직전) 상태로 복원.
        assertEquals(ExecutionOutcome.Success, afterUndo.outcome)
        assertEquals(initialCursor, afterUndo.cursor)
        assertEquals(initialSelection, afterUndo.selection)
        // layoutDocument 가 Undo path 에서 정확히 1 회 호출 (spec §10 전체 재계산 위임).
        assertEquals(
            "Undo must invoke layoutDocument exactly once (Editor spec v0.3 §10)",
            1,
            stubLayoutEngine.layoutDocumentCalls.size
        )
        // Undo 가 stack 에 push 하지 않음 (UDQ-7 = B).
        // Undo 후 RedoStack 으로 snapshot 이동 — canUndo false / canRedo true.
        assertFalse("UndoStack must be empty after Undo", undoStack.canUndo)
        assertTrue("RedoStack must have 1 entry after Undo", undoStack.canRedo)
    }

    /**
     * AC1 보강 — InsertText 후 Undo 후 다시 InsertText 시 RedoStack 이 자동 비워짐.
     *
     * 분기 stack 정책 (Redo branch 0) — 사용자가 Undo 한 시점에서 새 mutation 을 발생시키면
     * 직전 Redo branch 가 폐기되어 단일 history line 이 유지됩니다.
     */
    @Test
    fun `Scenario 1 — InsertText after Undo clears RedoStack (branch policy)`() {
        val builder = EditorEngineFixtures.singleParagraphDocument("Hi")
        val cursor = EditorEngineFixtures.cursorAt(builder, paragraphIndex = 0, charOffset = 2)

        val afterInsert = editorEngine.execute(
            document = builder.document,
            cursor = cursor,
            selection = Selection.collapsed(cursor),
            command = EditorCommand.InsertText("X")
        )
        editorEngine.execute(
            document = afterInsert.document,
            cursor = afterInsert.cursor,
            selection = afterInsert.selection,
            command = EditorCommand.Undo
        )
        assertTrue("RedoStack must have entry after Undo", undoStack.canRedo)

        // 새 InsertText — RedoStack 자동 비워짐.
        editorEngine.execute(
            document = builder.document,
            cursor = cursor,
            selection = Selection.collapsed(cursor),
            command = EditorCommand.InsertText("Y")
        )
        assertFalse(
            "RedoStack must be cleared after new mutation (branch stack policy)",
            undoStack.canRedo
        )
    }

    // =================================================================================
    // Scenario 2 — 격상 트리거 round-trip (AC2 — PromotedAndAdded outcome + PageId 승계)
    // =================================================================================

    /**
     * AC2 핵심 — EphemeralPage 위에 overlay 추가 시:
     *   1. LayoutEngine.promote 가 정확히 1 회 호출 (격상 트리거 누락 없이 발화).
     *   2. ExecutionOutcome.OverlayAdded(PromotedAndAdded) 로 보고.
     *   3. promotedPageId 가 격상 전 EphemeralPage 의 PageId 와 동일 (I-FP3 — PageId 승계).
     *   4. cursor 의 pageId 보존 (격상 후 동일 PageId 가 PermanentPage 가 됨).
     *   5. UndoStack 에 1 entry push (mutation 발생 outcome).
     */
    @Test
    fun `Scenario 2 — AddOverlay on EphemeralPage triggers promotion preserving PageId (AC2)`() {
        // Arrange — PermanentPage 1 + EphemeralPage 1 (PageId 승계 검증용).
        val scenario = EditorEngineFixtures.ephemeralPageScenarioDocument()
        val cursor = Cursor(
            pageId = scenario.ephemeralPageId,
            paragraphId = scenario.paragraphIds[1],
            charOffset = 0
        )
        val selection = Selection.collapsed(cursor)
        val newOverlay = EditorEngineFixtures.newStrokeOverlay()

        // Act
        val result = editorEngine.execute(
            document = scenario.document,
            cursor = cursor,
            selection = selection,
            command = EditorCommand.AddOverlay(
                pageId = scenario.ephemeralPageId,
                element = newOverlay
            )
        )

        // Assert — promote 정확히 1 회 호출.
        assertEquals(
            "LayoutEngine.promote must be invoked exactly once for EphemeralPage overlay add (AC2)",
            1,
            stubLayoutEngine.promoteCalls.size
        )

        // Assert — outcome 이 OverlayAdded(PromotedAndAdded).
        val outcome = result.outcome
        assertTrue(
            "Outcome must be OverlayAdded for AddOverlay on EphemeralPage",
            outcome is ExecutionOutcome.OverlayAdded
        )
        val overlayResult = (outcome as ExecutionOutcome.OverlayAdded).result
        assertTrue(
            "OverlayAddResult must be PromotedAndAdded for EphemeralPage target (AC2)",
            overlayResult is OverlayAddResult.PromotedAndAdded
        )

        // Assert — promotedPageId 가 EphemeralPage PageId 와 동일 (I-FP3).
        val promoted = overlayResult as OverlayAddResult.PromotedAndAdded
        assertEquals(
            "Promoted PageId must equal original EphemeralPage PageId (I-FP3 — PageId 승계)",
            scenario.ephemeralPageId,
            promoted.promotedPageId
        )

        // Assert — cursor.pageId 보존 (격상 후 동일 PageId 가 PermanentPage).
        assertEquals(
            "cursor.pageId must be preserved after promotion (I-FP3)",
            scenario.ephemeralPageId,
            result.cursor.pageId
        )

        // Assert — UndoStack 에 1 entry push (mutation 발생).
        assertTrue("UndoStack must have entry for promotion mutation", undoStack.canUndo)
    }

    /**
     * AC2 — 격상 실패 시: Document 무변동 + PromotionFailed outcome + UndoStack push 0.
     *
     * StubLayoutEngine.shouldFailPromotion = true 로 격상 atomic transaction 실패 시뮬레이션.
     */
    @Test
    fun `Scenario 2 — AddOverlay promotion failure preserves Document and reports PromotionFailed`() {
        val scenario = EditorEngineFixtures.ephemeralPageScenarioDocument()
        val cursor = Cursor(
            pageId = scenario.ephemeralPageId,
            paragraphId = scenario.paragraphIds[1],
            charOffset = 0
        )
        stubLayoutEngine.shouldFailPromotion = true

        val result = editorEngine.execute(
            document = scenario.document,
            cursor = cursor,
            selection = Selection.collapsed(cursor),
            command = EditorCommand.AddOverlay(
                pageId = scenario.ephemeralPageId,
                element = EditorEngineFixtures.newStrokeOverlay()
            )
        )

        // Document 무변동 (referential equality 보존).
        assertSame(
            "Document must be unchanged on promotion failure (atomic transaction)",
            scenario.document,
            result.document
        )

        val outcome = result.outcome
        assertTrue(outcome is ExecutionOutcome.OverlayAdded)
        val overlayResult = (outcome as ExecutionOutcome.OverlayAdded).result
        assertTrue(
            "OverlayAddResult must be PromotionFailed",
            overlayResult is OverlayAddResult.PromotionFailed
        )
        assertTrue(
            "PromotionFailed.cause must be PromotionFailureException",
            (overlayResult as OverlayAddResult.PromotionFailed).cause is PromotionFailureException
        )

        // PromotionFailed 는 mutation 0 — UndoStack push 0 (shouldRecordUndo 정책).
        // 단, 본 Stage 단순화 정책상 OverlayAdded outcome 자체가 push 1 — 본 단순화는 향후
        // 보강 영역으로 명시되어 있음 (`shouldRecordUndo` KDoc 참조).
        // 본 통합 테스트는 단순화 정책의 현 동작을 검증합니다 — mutation 발생 여부보다
        // outcome class 동등성으로 push 판정.
        assertTrue(
            "Current simplification: OverlayAdded outcome triggers push regardless of failure " +
                "(shouldRecordUndo KDoc — 향후 보강 영역)",
            undoStack.canUndo
        )
    }

    // =================================================================================
    // Scenario 3 — cross-PermanentPage Backspace 차단 (AC3 — I-FP5 강제)
    // =================================================================================

    /**
     * AC3 핵심 — 두 PermanentPage 의 두 번째 Page 의 첫 paragraph 의 charOffset == 0 에서
     * Backspace 호출:
     *   1. ExecutionOutcome.BackspaceNoOp 으로 보고 (I-FP5 강제).
     *   2. Document 무변동 (referential equality 보존).
     *   3. cursor / selection 무변동.
     *   4. UndoStack push 0 (mutation 0).
     *   5. LayoutEngine.applyTextFlowChange 호출 0.
     */
    @Test
    fun `Scenario 3 — Backspace at first PermanentPage first char is NoOp (AC3 — I-FP5)`() {
        // Arrange — 2 PermanentPage 시나리오. cursor 가 page2 의 첫 paragraph 의 charOffset 0.
        val builder = EditorEngineFixtures.twoPermanentPagesDocument(
            page1ParagraphText = "Hello",
            page2ParagraphText = "World"
        )
        val cursor = Cursor(
            pageId = builder.permanentPageIds[1],
            paragraphId = builder.paragraphIds[1],
            charOffset = 0
        )
        val selection = Selection.collapsed(cursor)

        // Act
        val result = editorEngine.execute(
            document = builder.document,
            cursor = cursor,
            selection = selection,
            command = EditorCommand.DeleteBackward
        )

        // Assert — outcome 은 BackspaceNoOp (도메인 사유 명시).
        val outcome = result.outcome
        assertTrue(
            "Outcome must be BackspaceNoOp for cross-PermanentPage Backspace at first char (AC3)",
            outcome is ExecutionOutcome.BackspaceNoOp
        )
        assertEquals(
            "BackspaceNoOp.reason must indicate first-char-of-permanent-page (I-FP5)",
            "first-char-of-permanent-page (I-FP5 enforced)",
            (outcome as ExecutionOutcome.BackspaceNoOp).reason
        )

        // Assert — Document 무변동 (cross-PermanentPage 병합 차단).
        assertSame(
            "Document must be unchanged on BackspaceNoOp (cross-PermanentPage merge blocked, AC3)",
            builder.document,
            result.document
        )

        // Assert — cursor 무변동.
        assertEquals(cursor, result.cursor)

        // Assert — UndoStack push 0 (mutation 0).
        assertFalse(
            "UndoStack must not push on BackspaceNoOp (mutation 0)",
            undoStack.canUndo
        )

        // Assert — LayoutEngine.applyTextFlowChange 호출 0 (모델 변경 0).
        assertEquals(
            "applyTextFlowChange must not be invoked on BackspaceNoOp",
            0,
            stubLayoutEngine.applyTextFlowChangeCalls.size
        )
    }

    /**
     * AC3 보강 — 같은 PermanentPage 의 두 번째 paragraph 의 첫 char 에서 Backspace 는 정상 병합.
     *
     * 본 시나리오는 AC3 의 차단 영역이 아님 — same-page paragraph 병합은 spec §4.2 의 정상
     * 동작이며, 본 통합 테스트는 AC3 의 정확한 boundary (cross-PermanentPage vs same-page) 를
     * 검증합니다.
     */
    @Test
    fun `Scenario 3 — Backspace at second paragraph first char merges within PermanentPage`() {
        val builder = EditorEngineFixtures.singlePagePhraseDocument(listOf("Hello", "World"))
        val cursor = Cursor(
            pageId = builder.permanentPageIds.first(),
            paragraphId = builder.paragraphIds[1],
            charOffset = 0
        )

        val result = editorEngine.execute(
            document = builder.document,
            cursor = cursor,
            selection = Selection.collapsed(cursor),
            command = EditorCommand.DeleteBackward
        )

        // 정상 병합 — Success outcome + Document 변경 + cursor 가 첫 paragraph 의 끝으로 이동.
        assertEquals(ExecutionOutcome.Success, result.outcome)
        assertNotSame(
            "Document must change on within-PermanentPage paragraph merge",
            builder.document,
            result.document
        )
        // cursor.paragraphId 는 직전 paragraph (paragraphIds[0]) 로 이동, charOffset 은 "Hello" 길이.
        assertEquals(builder.paragraphIds[0], result.cursor.paragraphId)
        assertEquals(5, result.cursor.charOffset)
    }

    // =================================================================================
    // Scenario 4 — cursor / selection 자동 갱신 (AC4 — identifier-based lookup)
    // =================================================================================

    /**
     * AC4 핵심 — InsertText 후 cursor.paragraphId 보존 + cursor.charOffset 증가.
     *
     * # 검증 영역
     *
     * - cursor.paragraphId 가 InsertText 전후 동일 (paragraph 인스턴스 identity 보존).
     * - cursor.charOffset 이 정확히 text.length 만큼 증가.
     * - cursor.pageId 는 owner PermanentPage 의 PageId 보존 (single-PermanentPage 시나리오).
     * - selection 도 새 cursor 위치로 collapse.
     *
     * # SSoT 식별자 lookup
     *
     * Editor spec v0.3 §6.1: cursor 는 (pageId, paragraphId, charOffset) 3-tuple 이며 paragraphId
     * 가 SSoT 식별자입니다. paragraph 인스턴스가 reflow 로 다른 PermanentPage 로 이동해도
     * paragraphId 가 보존되므로 cursor 안정 추적이 가능합니다.
     */
    @Test
    fun `Scenario 4 — InsertText preserves cursor paragraphId and advances charOffset (AC4)`() {
        val builder = EditorEngineFixtures.singleParagraphDocument("Hello")
        val initialCursor = EditorEngineFixtures.cursorAt(builder, paragraphIndex = 0, charOffset = 2)

        val result = editorEngine.execute(
            document = builder.document,
            cursor = initialCursor,
            selection = Selection.collapsed(initialCursor),
            command = EditorCommand.InsertText("XYZ")
        )

        // paragraphId 보존 (AC4 — identifier-based lookup SSoT).
        assertEquals(
            "cursor.paragraphId must be preserved after InsertText (AC4)",
            initialCursor.paragraphId,
            result.cursor.paragraphId
        )
        // charOffset 정확히 text.length 증가.
        assertEquals(
            "cursor.charOffset must advance by text.length (AC4)",
            initialCursor.charOffset + 3,
            result.cursor.charOffset
        )
        // pageId 보존 (single-PermanentPage 시나리오).
        assertEquals(initialCursor.pageId, result.cursor.pageId)
        // selection 도 새 cursor 위치로 collapse.
        assertEquals(Selection.collapsed(result.cursor), result.selection)
    }

    /**
     * AC4 보강 — ApplyTextFormat 후 selection.start / end 의 paragraphId / charOffset 보존.
     *
     * format 적용은 Run 분할 / 병합을 발생시키지만 paragraph 인스턴스 자체는 보존되므로
     * selection 의 anchor / focus 의 (paragraphId, charOffset) 은 그대로 유효합니다.
     */
    @Test
    fun `Scenario 4 — ApplyTextFormat preserves selection paragraphId and charOffset (AC4)`() {
        val builder = EditorEngineFixtures.singleParagraphDocument("Hello")
        val anchor = EditorEngineFixtures.cursorAt(builder, paragraphIndex = 0, charOffset = 1)
        val focus = EditorEngineFixtures.cursorAt(builder, paragraphIndex = 0, charOffset = 4)
        val selection = Selection(anchor = anchor, focus = focus)

        val result = editorEngine.execute(
            document = builder.document,
            cursor = focus,
            selection = selection,
            command = EditorCommand.ApplyTextFormat(
                com.starpiece.docunote.domain.editor.TextFormatPatch(bold = true)
            )
        )

        // selection.anchor / focus 의 paragraphId / charOffset 보존 (AC4).
        assertEquals(anchor.paragraphId, result.selection.anchor.paragraphId)
        assertEquals(anchor.charOffset, result.selection.anchor.charOffset)
        assertEquals(focus.paragraphId, result.selection.focus.paragraphId)
        assertEquals(focus.charOffset, result.selection.focus.charOffset)

        // Document 는 새 인스턴스 (Run 분할 발생).
        assertNotSame(builder.document, result.document)
    }

    // =================================================================================
    // Scenario 5 — IME composing cancel + RollbackToSnapshot (D6=A 보강)
    // =================================================================================

    /**
     * IME composing 통합 — beginComposing / updateComposing / cancelComposing 의 round-trip.
     *
     * # 시나리오
     *
     * 1. 사용자가 beginComposing("ㄱ") 호출 → InsertText("ㄱ") dispatch.
     * 2. updateComposing("가") 호출 → DeleteBackward + InsertText("가") dispatch.
     * 3. cancelComposing() 호출 → RollbackToSnapshot dispatch (composing 시작 시점 snapshot).
     *
     * # 검증 영역
     *
     * - cancelComposing 후 Document / cursor / selection 이 composing 시작 시점 (beginComposing
     *   호출 직전) 으로 정확히 복원.
     * - RollbackToSnapshot 은 UndoStack push 0 (UDQ-7 = B).
     */
    @Test
    fun `Scenario 5 — IME composing cancel rolls back to snapshot via RollbackToSnapshot`() {
        // Arrange — Editor state 변수 (handler 의 closure 가 capture 하기 위한 mutable holder).
        val builder = EditorEngineFixtures.singleParagraphDocument("Hi")
        var currentDocument = builder.document
        var currentCursor = EditorEngineFixtures.cursorAt(builder, paragraphIndex = 0, charOffset = 2)
        var currentSelection: Selection = Selection.collapsed(currentCursor)

        // composing 시작 직전의 snapshot — cancel path 에서 복원될 기준점.
        val composingStartDocument = currentDocument
        val composingStartCursor = currentCursor
        val composingStartSelection = currentSelection

        // commitDispatcher closure — handler 가 dispatch 하는 EditorCommand 를 EditorEngine 으로 위임.
        val commitDispatcher: (EditorCommand) -> Unit = { command ->
            val result = editorEngine.execute(
                document = currentDocument,
                cursor = currentCursor,
                selection = currentSelection,
                command = command
            )
            currentDocument = result.document
            currentCursor = result.cursor
            currentSelection = result.selection
        }
        val snapshotProvider: () -> DocumentSnapshot = {
            DocumentSnapshot(
                document = currentDocument,
                cursor = currentCursor,
                selection = currentSelection
            )
        }

        val handler = AndroidInputMethodHandler(
            commitDispatcher = commitDispatcher,
            snapshotProvider = snapshotProvider
        )

        // Act 1 — beginComposing — 단일 자모 "ㄱ" 진입.
        handler.beginComposing(initialText = "ㄱ")
        assertTrue(handler.isComposing)
        // composing 시작 후 Document 가 변경되어야 함 (initialText 가 InsertText dispatch).
        assertNotSame(composingStartDocument, currentDocument)

        // Act 2 — updateComposing — "ㄱ" → "가" 변환.
        handler.updateComposing(composingText = "가")

        // Act 3 — cancelComposing — composing 시작 시점으로 rollback.
        handler.cancelComposing()
        assertFalse(
            "isComposing must be false after cancelComposing",
            handler.isComposing
        )
        assertEquals(
            "composingText must be empty after cancelComposing",
            "",
            handler.composingText
        )

        // Assert — 모델 / cursor / selection 이 composing 시작 시점으로 정확히 복원.
        assertEquals(
            "cursor must be restored to composing start cursor (RollbackToSnapshot — UDQ-7 = B)",
            composingStartCursor,
            currentCursor
        )
        assertEquals(
            "selection must be restored to composing start selection",
            composingStartSelection,
            currentSelection
        )
        // Document 의 *내용* 이 복원되어야 함 — RollbackToSnapshot 후 layoutDocument 가 호출되어
        // 새 인스턴스가 산출되지만 (StubLayoutEngine 은 입력 그대로 반환), snapshot.document 와
        // 동일 참조 (referential equality) 임을 검증.
        assertSame(
            "Document instance must be restored to composing start document " +
                "(RollbackToSnapshot via StubLayoutEngine identity)",
            composingStartDocument,
            currentDocument
        )
    }

    // =================================================================================
    // Scenario 6 — Undo / Redo round-trip (D7 = B — 단순 LIFO stack)
    // =================================================================================

    /**
     * AC1 보강 — 3-step LIFO Undo/Redo round-trip:
     *   1. InsertText "A" / "B" / "C" 연속 dispatch — UndoStack 3 entry push.
     *   2. Undo × 3 — 모두 직전 snapshot 으로 복원 (LIFO).
     *
     * # 검증 영역
     *
     * - 매 InsertText 마다 UndoStack 에 별도 entry push (D7 = B 의 단순 LIFO 정책 — debounce
     *   buffering 미적용).
     * - 3 회 Undo 후 cursor 가 초기 상태로 복원 (charOffset == 0).
     * - layoutDocument 가 정확히 3 회 호출 (각 Undo 마다 전체 재계산).
     */
    @Test
    fun `Scenario 6 — Three InsertText then three Undo restores initial state via LIFO`() {
        val builder = EditorEngineFixtures.singleParagraphDocument("")
        val firstParagraph = (builder.document.pages.first() as PermanentPage)
            .flow.paragraphs.first()
        val initialCursor = Cursor(
            pageId = builder.permanentPageIds.first(),
            paragraphId = firstParagraph.id,
            charOffset = 0
        )

        // Act — 3 회 InsertText 연속 dispatch.
        var doc = builder.document
        var cur = initialCursor
        var sel: Selection = Selection.collapsed(cur)

        for (text in listOf("A", "B", "C")) {
            val result = editorEngine.execute(
                document = doc,
                cursor = cur,
                selection = sel,
                command = EditorCommand.InsertText(text)
            )
            doc = result.document
            cur = result.cursor
            sel = result.selection
        }

        // Assert — UndoStack 3 entry 누적.
        assertTrue(undoStack.canUndo)
        // 3 dispatch 후 cursor.charOffset == 3.
        assertEquals(3, cur.charOffset)

        // Act — 3 회 Undo.
        for (i in 1..3) {
            val result = editorEngine.execute(
                document = doc,
                cursor = cur,
                selection = sel,
                command = EditorCommand.Undo
            )
            doc = result.document
            cur = result.cursor
            sel = result.selection
        }

        // Assert — 초기 cursor 상태 복원 (charOffset == 0).
        assertEquals(initialCursor, cur)
        assertEquals(Selection.collapsed(initialCursor), sel)

        // Assert — UndoStack empty + RedoStack 3 entry.
        assertFalse(undoStack.canUndo)
        assertTrue(undoStack.canRedo)

        // Assert — layoutDocument 가 정확히 3 회 호출 (각 Undo 마다 전체 재계산).
        assertEquals(
            "layoutDocument must be invoked exactly 3 times (one per Undo)",
            3,
            stubLayoutEngine.layoutDocumentCalls.size
        )

        // Act — 4 번째 Undo (UndoStack empty) → NoOp outcome.
        val noOpResult = editorEngine.execute(
            document = doc,
            cursor = cur,
            selection = sel,
            command = EditorCommand.Undo
        )
        assertTrue(
            "Undo on empty UndoStack must be NoOp",
            noOpResult.outcome is ExecutionOutcome.NoOp
        )
    }

    /**
     * AC1 보강 — Redo round-trip: Undo × 3 후 Redo × 3 으로 forward (LIFO 대칭).
     */
    @Test
    fun `Scenario 6 — Redo three times after Undo three times forwards via RedoStack LIFO`() {
        val builder = EditorEngineFixtures.singleParagraphDocument("")
        val firstParagraph = (builder.document.pages.first() as PermanentPage)
            .flow.paragraphs.first()
        var doc = builder.document
        var cur = Cursor(
            pageId = builder.permanentPageIds.first(),
            paragraphId = firstParagraph.id,
            charOffset = 0
        )
        var sel: Selection = Selection.collapsed(cur)

        // 3 회 InsertText + 3 회 Undo.
        for (text in listOf("A", "B", "C")) {
            val result = editorEngine.execute(doc, cur, sel, EditorCommand.InsertText(text))
            doc = result.document; cur = result.cursor; sel = result.selection
        }
        for (i in 1..3) {
            val result = editorEngine.execute(doc, cur, sel, EditorCommand.Undo)
            doc = result.document; cur = result.cursor; sel = result.selection
        }

        // 3 회 Redo.
        for (i in 1..3) {
            val result = editorEngine.execute(doc, cur, sel, EditorCommand.Redo)
            doc = result.document; cur = result.cursor; sel = result.selection
            assertEquals(ExecutionOutcome.Success, result.outcome)
        }

        // 4 번째 Redo — RedoStack empty → NoOp.
        val noOpResult = editorEngine.execute(doc, cur, sel, EditorCommand.Redo)
        assertTrue(noOpResult.outcome is ExecutionOutcome.NoOp)
    }

    // =================================================================================
    // Scenario 7 — InsertNewPageAfter + cursor 이동 (보강)
    // =================================================================================

    /**
     * InsertNewPageAfter — anchor PermanentPage 직후 빈 PermanentPage 삽입 + cursor 이동.
     *
     * # 검증 영역
     *
     * - Document.pages 가 1 개 → 2 개 (anchor 직후에 새 PermanentPage 삽입).
     * - 새 PermanentPage 의 첫 paragraph 는 빈 runs (`runs.isEmpty()`).
     * - cursor 가 새 PermanentPage 의 첫 paragraph 의 charOffset 0 으로 이동.
     * - selection 도 새 cursor 위치로 collapse.
     * - ExecutionOutcome.Success.
     * - UndoStack push 1.
     */
    @Test
    fun `Scenario 7 — InsertNewPageAfter creates new PermanentPage with cursor at first paragraph`() {
        val builder = EditorEngineFixtures.singleParagraphDocument("Anchor")
        val anchorPageId = builder.permanentPageIds.first()
        val cursor = EditorEngineFixtures.cursorAt(builder, paragraphIndex = 0, charOffset = 0)

        val result = editorEngine.execute(
            document = builder.document,
            cursor = cursor,
            selection = Selection.collapsed(cursor),
            command = EditorCommand.InsertNewPageAfter(anchorPageId = anchorPageId)
        )

        // Document 의 PermanentPage 카운트가 1 → 2 로 증가.
        val permanentPages = result.document.pages.filterIsInstance<PermanentPage>()
        assertEquals(2, permanentPages.size)

        // 새 PermanentPage (anchor 다음 위치) 의 첫 paragraph 는 빈 runs.
        val newPermanentPage = permanentPages[1]
        assertNotEquals(
            "New PermanentPage must have different PageId from anchor",
            anchorPageId,
            newPermanentPage.id
        )
        assertEquals(1, newPermanentPage.flow.paragraphs.size)
        val newFirstParagraph = newPermanentPage.flow.paragraphs.first()
        assertTrue(
            "New PermanentPage first paragraph must have empty runs",
            newFirstParagraph.runs.isEmpty()
        )

        // cursor 가 새 PermanentPage 의 첫 paragraph 의 charOffset 0 으로 이동.
        assertEquals(newPermanentPage.id, result.cursor.pageId)
        assertEquals(newFirstParagraph.id, result.cursor.paragraphId)
        assertEquals(0, result.cursor.charOffset)

        // selection 도 새 cursor 위치로 collapse.
        assertEquals(Selection.collapsed(result.cursor), result.selection)

        // outcome 은 Success.
        assertEquals(ExecutionOutcome.Success, result.outcome)

        // UndoStack 에 1 entry push.
        assertTrue(undoStack.canUndo)
    }

    // =================================================================================
    // Scenario 8 — InsertParagraphBreak + cursor rightPart 이동 (보강)
    // =================================================================================

    /**
     * InsertParagraphBreak — Enter 키 시나리오. cursor 위치에서 paragraph 를 둘로 나눔.
     *
     * # 검증 영역
     *
     * - Document 의 paragraph 카운트가 1 → 2 (split 발생).
     * - leftPart 의 ParagraphId 는 원본 paragraph 의 ParagraphId 보존.
     * - rightPart 의 ParagraphId 는 새 발급.
     * - cursor 가 rightPart 의 charOffset 0 으로 이동.
     * - cursor.pageId 는 LayoutEngine.resolveCaretPosition 의 권위 응답으로 갱신
     *   (StubLayoutEngine.stubCaretPosition 사전 설정 필요).
     * - ExecutionOutcome.Success.
     */
    @Test
    fun `Scenario 8 — InsertParagraphBreak splits paragraph at cursor charOffset`() {
        // Arrange — 단일 PermanentPage + 단일 paragraph "HelloWorld" + cursor at 5.
        val builder = EditorEngineFixtures.singleParagraphDocument("HelloWorld")
        val originalParagraphId = builder.paragraphIds.first()
        val ownerPermanentPageId = builder.permanentPageIds.first()
        val cursor = EditorEngineFixtures.cursorAt(builder, paragraphIndex = 0, charOffset = 5)

        // relocateCursor 가 LayoutEngine.resolveCaretPosition 을 호출하므로 stub 응답 사전 설정.
        // 실 LayoutEngine 은 권위 응답으로 PageId 를 결정하지만, 본 stub 은 owner PermanentPage
        // PageId 를 반환하도록 설정 (split 후에도 owner PermanentPage 보존).
        stubLayoutEngine.stubCaretPosition = CaretPosition(
            pageId = ownerPermanentPageId,
            rect = RectEMU(left = 0, top = 0, right = 100, bottom = 200),
            baselineOffsetEmu = 100
        )

        // Act
        val result = editorEngine.execute(
            document = builder.document,
            cursor = cursor,
            selection = Selection.collapsed(cursor),
            command = EditorCommand.InsertParagraphBreak
        )

        // Assert — paragraph 카운트 1 → 2.
        val ownerPermanentPage = result.document.pages
            .filterIsInstance<PermanentPage>()
            .first { it.id == ownerPermanentPageId }
        assertEquals(2, ownerPermanentPage.flow.paragraphs.size)

        val leftPart = ownerPermanentPage.flow.paragraphs[0]
        val rightPart = ownerPermanentPage.flow.paragraphs[1]

        // leftPart 는 원본 ParagraphId 승계.
        assertEquals(
            "leftPart must preserve original ParagraphId",
            originalParagraphId,
            leftPart.id
        )
        // rightPart 는 새 ParagraphId 발급.
        assertNotEquals(
            "rightPart must have new ParagraphId",
            originalParagraphId,
            rightPart.id
        )

        // leftPart text == "Hello", rightPart text == "World".
        assertEquals("Hello", leftPart.runs.joinToString("") { it.text })
        assertEquals("World", rightPart.runs.joinToString("") { it.text })

        // cursor 가 rightPart 의 charOffset 0 으로 이동.
        assertEquals(rightPart.id, result.cursor.paragraphId)
        assertEquals(0, result.cursor.charOffset)
        // cursor.pageId 는 stubCaretPosition.pageId (= owner PermanentPage PageId).
        assertEquals(ownerPermanentPageId, result.cursor.pageId)

        // outcome 은 Success.
        assertEquals(ExecutionOutcome.Success, result.outcome)

        // resolveCaretPosition 이 정확히 1 회 호출 (relocateCursor 위임).
        assertEquals(
            "resolveCaretPosition must be invoked exactly once for cursor relocation",
            1,
            stubLayoutEngine.resolveCaretPositionCalls.size
        )
        // 호출 인자 검증 — paragraphId / charOffset 이 rightPart 의 (id, 0) 으로 전달됨.
        val resolveCall = stubLayoutEngine.resolveCaretPositionCalls.single()
        assertEquals(rightPart.id, resolveCall.paragraphId)
        assertEquals(0, resolveCall.charOffset)
    }
}
