package com.starpiece.docunote.application.viewmodel

import com.starpiece.docunote.domain.document.model.Document
import com.starpiece.docunote.domain.document.model.PageId
import com.starpiece.docunote.domain.document.model.PermanentPage
import com.starpiece.docunote.domain.editor.Cursor
import com.starpiece.docunote.domain.editor.EditorCommand
import com.starpiece.docunote.domain.editor.EditorEngine
import com.starpiece.docunote.domain.editor.EditorResult
import com.starpiece.docunote.domain.editor.ExecutionOutcome
import com.starpiece.docunote.domain.editor.MoveDirection
import com.starpiece.docunote.domain.editor.MoveGranularity
import com.starpiece.docunote.domain.editor.CursorTarget
import com.starpiece.docunote.domain.editor.Selection
import com.starpiece.docunote.domain.editor.TextFormatPatch
import com.starpiece.docunote.domain.layout.exception.MergeFailureException
import com.starpiece.docunote.domain.layout.exception.SplitFailureException
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Before
import org.junit.Test

/**
 * [EditorViewModel] 단위 테스트 (DOCUNOTE-155 Stage 9).
 *
 * # 테스트 범위
 *
 * Editor v0.3 spec §11.2 의 EditorViewModel 책임:
 *   1. [EditorCommand] dispatch → [EditorEngine.execute] 위임
 *   2. 5 [StateFlow] 갱신 (document / cursor / selection / documentVersion / lastOutcome)
 *   3. UDQ-6 = C: documentVersion 증가 정책 (Document 인스턴스 변경 시만)
 *   4. setDocument 외부 설정 (.dnote load)
 *   5. undo / redo helper
 *
 * # 테스트 전략
 *
 * - [EditorEngine] mockk — Domain Layer 격리 (EditorEngineImpl 통합 테스트는 별도)
 * - [Document.createEmpty] 사용 (실제 invariant 만족 fixture)
 * - StateFlow value 직접 확인 (collectAsState 비동기 회피)
 */
@OptIn(ExperimentalCoroutinesApi::class)
class EditorViewModelTest {

    private lateinit var editorEngine: EditorEngine
    private lateinit var initialDocument: Document
    private lateinit var initialCursor: Cursor
    private lateinit var initialSelection: Selection
    private lateinit var viewModel: EditorViewModel

    @Before
    fun setUp() {
        // viewModelScope 가 메인 디스패처를 사용 — 테스트 디스패처로 교체.
        Dispatchers.setMain(UnconfinedTestDispatcher())

        editorEngine = mockk(relaxed = false)
        initialDocument = Document.createEmpty()

        val firstPage = initialDocument.pages.first() as PermanentPage
        val firstParagraph = firstPage.flow.paragraphs.first()
        initialCursor = Cursor(
            pageId = firstPage.id,
            paragraphId = firstParagraph.id,
            charOffset = 0
        )
        initialSelection = Selection.collapsed(initialCursor)

        viewModel = EditorViewModel(
            editorEngine = editorEngine,
            initialDocument = initialDocument
        )
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    // ========================================
    // 초기 상태
    // ========================================

    @Test
    fun `초기 상태 — 5 StateFlow 가 일관된 초기 값 보유`() = runTest {
        // initial document, cursor, selection
        assertSame(initialDocument, viewModel.document.value)
        assertEquals(initialCursor, viewModel.cursor.value)
        assertEquals(initialSelection, viewModel.selection.value)

        // documentVersion 0 — 초기 load 직후 (.drop(1) 정합)
        assertEquals(0L, viewModel.documentVersion.value)

        // lastOutcome — Success
        assertEquals(ExecutionOutcome.Success, viewModel.lastOutcome.value)
    }

    // ========================================
    // dispatch — Document 변경 시 documentVersion ++
    // ========================================

    @Test
    fun `dispatch InsertText — Document 인스턴스 변경 시 documentVersion 증가`() = runTest {
        val newDocument = Document.createEmpty()
        val command = EditorCommand.InsertText("a")

        every {
            editorEngine.execute(any(), any(), any(), command)
        } returns EditorResult(
            document = newDocument,
            cursor = initialCursor.copy(charOffset = 1),
            selection = initialSelection,
            outcome = ExecutionOutcome.Success
        )

        viewModel.dispatch(command)

        // Document 변경 → documentVersion 증가
        assertSame(newDocument, viewModel.document.value)
        assertEquals(1, viewModel.cursor.value.charOffset)
        assertEquals(1L, viewModel.documentVersion.value)
        assertEquals(ExecutionOutcome.Success, viewModel.lastOutcome.value)

        verify(exactly = 1) { editorEngine.execute(initialDocument, initialCursor, initialSelection, command) }
    }

    @Test
    fun `dispatch MoveCursor — Document 인스턴스 동일 시 documentVersion 증가 없음`() = runTest {
        val newCursor = initialCursor.copy(charOffset = 5)
        val command = EditorCommand.MoveCursor(
            CursorTarget.Direction(MoveDirection.Right, MoveGranularity.Character)
        )

        every {
            editorEngine.execute(any(), any(), any(), command)
        } returns EditorResult(
            document = initialDocument,  // 동일 인스턴스 — Document 변경 0
            cursor = newCursor,
            selection = Selection.collapsed(newCursor),
            outcome = ExecutionOutcome.Success
        )

        viewModel.dispatch(command)

        // cursor / selection 갱신
        assertEquals(newCursor, viewModel.cursor.value)
        assertEquals(Selection.collapsed(newCursor), viewModel.selection.value)

        // documentVersion 불변 (Document 인스턴스 동일)
        assertEquals(0L, viewModel.documentVersion.value)
        assertSame(initialDocument, viewModel.document.value)
    }


    // ========================================
    // documentVersion 정책 (UDQ-6 = C)
    // ========================================

    @Test
    fun `documentVersion — 연속 Document 변경 시 누적 증가`() = runTest {
        val doc1 = Document.createEmpty()
        val doc2 = Document.createEmpty()
        val doc3 = Document.createEmpty()

        every { editorEngine.execute(any(), any(), any(), any()) } returnsMany listOf(
            EditorResult(doc1, initialCursor, initialSelection, ExecutionOutcome.Success),
            EditorResult(doc2, initialCursor, initialSelection, ExecutionOutcome.Success),
            EditorResult(doc3, initialCursor, initialSelection, ExecutionOutcome.Success)
        )

        viewModel.dispatch(EditorCommand.InsertText("a"))
        assertEquals(1L, viewModel.documentVersion.value)

        viewModel.dispatch(EditorCommand.InsertText("b"))
        assertEquals(2L, viewModel.documentVersion.value)

        viewModel.dispatch(EditorCommand.InsertText("c"))
        assertEquals(3L, viewModel.documentVersion.value)

        assertSame(doc3, viewModel.document.value)
    }

    // ========================================
    // lastOutcome 갱신
    // ========================================

    @Test
    fun `lastOutcome — BackspaceNoOp outcome 반영`() = runTest {
        val outcome = ExecutionOutcome.BackspaceNoOp("first-char-of-permanent-page")

        every { editorEngine.execute(any(), any(), any(), EditorCommand.DeleteBackward) } returns
            EditorResult(initialDocument, initialCursor, initialSelection, outcome)

        viewModel.dispatch(EditorCommand.DeleteBackward)

        assertEquals(outcome, viewModel.lastOutcome.value)
        // Document 무변동 → documentVersion 불변
        assertEquals(0L, viewModel.documentVersion.value)
    }

    @Test
    fun `lastOutcome — NoOp outcome 반영 후 새 dispatch 로 갱신`() = runTest {
        val noOpOutcome = ExecutionOutcome.NoOp("empty text")
        val successOutcome = ExecutionOutcome.Success
        val newDocument = Document.createEmpty()

        every { editorEngine.execute(any(), any(), any(), any()) } returnsMany listOf(
            EditorResult(initialDocument, initialCursor, initialSelection, noOpOutcome),
            EditorResult(newDocument, initialCursor, initialSelection, successOutcome)
        )

        viewModel.dispatch(EditorCommand.InsertText(""))
        assertEquals(noOpOutcome, viewModel.lastOutcome.value)
        assertEquals(0L, viewModel.documentVersion.value)

        viewModel.dispatch(EditorCommand.InsertText("a"))
        assertEquals(successOutcome, viewModel.lastOutcome.value)
        assertEquals(1L, viewModel.documentVersion.value)
    }

    // ========================================
    // undo / redo helper
    // ========================================

    @Test
    fun `undo helper — EditorCommand_Undo dispatch 와 동치`() = runTest {
        val rolledBackDocument = Document.createEmpty()

        every { editorEngine.execute(any(), any(), any(), EditorCommand.Undo) } returns
            EditorResult(rolledBackDocument, initialCursor, initialSelection, ExecutionOutcome.Success)

        viewModel.undo()

        assertSame(rolledBackDocument, viewModel.document.value)
        assertEquals(1L, viewModel.documentVersion.value)
        verify(exactly = 1) { editorEngine.execute(any(), any(), any(), EditorCommand.Undo) }
    }

    @Test
    fun `redo helper — EditorCommand_Redo dispatch 와 동치`() = runTest {
        val forwardDocument = Document.createEmpty()

        every { editorEngine.execute(any(), any(), any(), EditorCommand.Redo) } returns
            EditorResult(forwardDocument, initialCursor, initialSelection, ExecutionOutcome.Success)

        viewModel.redo()

        assertSame(forwardDocument, viewModel.document.value)
        assertEquals(1L, viewModel.documentVersion.value)
        verify(exactly = 1) { editorEngine.execute(any(), any(), any(), EditorCommand.Redo) }
    }

    @Test
    fun `undo — UndoStack empty 시 NoOp outcome + documentVersion 불변`() = runTest {
        val noOpOutcome = ExecutionOutcome.NoOp("UndoStack empty")

        every { editorEngine.execute(any(), any(), any(), EditorCommand.Undo) } returns
            EditorResult(initialDocument, initialCursor, initialSelection, noOpOutcome)

        viewModel.undo()

        assertEquals(noOpOutcome, viewModel.lastOutcome.value)
        assertEquals(0L, viewModel.documentVersion.value)
    }

    // ========================================
    // setDocument 외부 설정
    // ========================================

    @Test
    fun `setDocument — 외부 Document 설정 + documentVersion 증가 + lastOutcome reset`() = runTest {
        val newDocument = Document.createEmpty()
        val newCursor = run {
            val firstPage = newDocument.pages.first() as PermanentPage
            val firstParagraph = firstPage.flow.paragraphs.first()
            Cursor(firstPage.id, firstParagraph.id, 0)
        }
        val newSelection = Selection.collapsed(newCursor)

        // 미리 lastOutcome 을 변경하여 reset 검증 가능 상태로 만든다.
        val priorOutcome = ExecutionOutcome.NoOp("test")
        every { editorEngine.execute(any(), any(), any(), any()) } returns
            EditorResult(initialDocument, initialCursor, initialSelection, priorOutcome)
        viewModel.dispatch(EditorCommand.InsertText(""))
        assertEquals(priorOutcome, viewModel.lastOutcome.value)

        viewModel.setDocument(newDocument, newCursor, newSelection)

        assertSame(newDocument, viewModel.document.value)
        assertEquals(newCursor, viewModel.cursor.value)
        assertEquals(newSelection, viewModel.selection.value)
        // documentVersion 증가 (priorOutcome dispatch 에서는 Document 동일 → 0, setDocument 에서 1)
        assertEquals(1L, viewModel.documentVersion.value)
        assertEquals(ExecutionOutcome.Success, viewModel.lastOutcome.value)
    }

    // ========================================
    // dispatch 인자 전달 검증
    // ========================================

    @Test
    fun `dispatch — EditorEngine 에 현재 document cursor selection 정확 전달`() = runTest {
        val newDocument = Document.createEmpty()
        val command = EditorCommand.InsertText("x")

        every { editorEngine.execute(any(), any(), any(), command) } returns
            EditorResult(newDocument, initialCursor, initialSelection, ExecutionOutcome.Success)

        viewModel.dispatch(command)

        verify(exactly = 1) {
            editorEngine.execute(
                document = initialDocument,
                cursor = initialCursor,
                selection = initialSelection,
                command = command
            )
        }
    }

    // ========================================
    // ApplyTextFormat / ApplyParagraphFormat
    // ========================================

    @Test
    fun `dispatch ApplyTextFormat — Document 변경 시 documentVersion 증가`() = runTest {
        val newDocument = Document.createEmpty()
        val patch = TextFormatPatch(bold = true)
        val command = EditorCommand.ApplyTextFormat(patch)

        every { editorEngine.execute(any(), any(), any(), command) } returns
            EditorResult(newDocument, initialCursor, initialSelection, ExecutionOutcome.Success)

        viewModel.dispatch(command)

        assertSame(newDocument, viewModel.document.value)
        assertEquals(1L, viewModel.documentVersion.value)
    }

    // ========================================
    // 다중 dispatch 시나리오
    // ========================================

    @Test
    fun `다중 dispatch — Document 변경 + cursor 이동 혼합 시 정확 누적`() = runTest {
        val doc1 = Document.createEmpty()
        val newCursor = initialCursor.copy(charOffset = 1)

        every { editorEngine.execute(any(), any(), any(), any()) } returnsMany listOf(
            // 1: Document 변경
            EditorResult(doc1, newCursor, Selection.collapsed(newCursor), ExecutionOutcome.Success),
            // 2: cursor 이동 (Document 동일)
            EditorResult(doc1, newCursor.copy(charOffset = 2), Selection.collapsed(newCursor.copy(charOffset = 2)), ExecutionOutcome.Success),
            // 3: Document 변경
            EditorResult(Document.createEmpty(), newCursor, Selection.collapsed(newCursor), ExecutionOutcome.Success)
        )

        viewModel.dispatch(EditorCommand.InsertText("a"))
        assertEquals(1L, viewModel.documentVersion.value)

        viewModel.dispatch(EditorCommand.MoveCursor(CursorTarget.Direction(MoveDirection.Right, MoveGranularity.Character)))
        // Document 동일 → documentVersion 불변
        assertEquals(1L, viewModel.documentVersion.value)
        assertEquals(2, viewModel.cursor.value.charOffset)

        viewModel.dispatch(EditorCommand.DeleteBackward)
        // Document 변경 → documentVersion 증가
        assertEquals(2L, viewModel.documentVersion.value)
    }

    // ========================================
    // splitPageAtCursor / mergeAdjacentPages helper (DOCUNOTE-156 Stage 4)
    //
    // Editor v0.4 spec §11.2 — EditorViewModel 의 Page Split / Merge dispatch helper.
    // V-1 ~ V-4: 4 신규 @Test (DOCUNOTE-155 산출 13 @Test 보존).
    // ========================================

    /**
     * V-1: splitPageAtCursor() 는 EditorCommand.SplitPageAtCursor dispatch 와 동치이며
     * EditorEngine.execute 에 정확히 한 번 위임된다.
     */
    @Test
    fun `V-1 splitPageAtCursor — EditorCommand_SplitPageAtCursor dispatch 와 동치`() = runTest {
        val newDocument = Document.createEmpty()

        every { editorEngine.execute(any(), any(), any(), EditorCommand.SplitPageAtCursor) } returns
            EditorResult(newDocument, initialCursor, initialSelection, ExecutionOutcome.Success)

        viewModel.splitPageAtCursor()

        verify(exactly = 1) {
            editorEngine.execute(
                document = initialDocument,
                cursor = initialCursor,
                selection = initialSelection,
                command = EditorCommand.SplitPageAtCursor
            )
        }
    }

    /**
     * V-2: splitPageAtCursor() 후 Document / cursor / selection / documentVersion 가 정확 갱신된다.
     *
     * Stub EditorEngine 결과로 새 PermanentPage 의 첫 paragraph charOffset 0 으로 cursor 가 이동
     * + selection 해제 (collapsed) + Document 인스턴스 변경 시나리오를 검증한다 (D2 = A 정합).
     */
    @Test
    fun `V-2 splitPageAtCursor — Document cursor selection documentVersion 정확 갱신`() = runTest {
        val newDocument = Document.createEmpty()
        val newCursor = run {
            // 분할 후 cursor — 새 PermanentPage 의 첫 paragraph charOffset 0 (D2 = A)
            val newPage = newDocument.pages.first() as PermanentPage
            val firstParagraph = newPage.flow.paragraphs.first()
            Cursor(newPage.id, firstParagraph.id, 0)
        }
        val newSelection = Selection.collapsed(newCursor)

        every { editorEngine.execute(any(), any(), any(), EditorCommand.SplitPageAtCursor) } returns
            EditorResult(newDocument, newCursor, newSelection, ExecutionOutcome.Success)

        viewModel.splitPageAtCursor()

        // Document 인스턴스 변경 → documentVersion 증가
        assertSame(newDocument, viewModel.document.value)
        assertEquals(1L, viewModel.documentVersion.value)

        // cursor / selection 갱신
        assertEquals(newCursor, viewModel.cursor.value)
        assertEquals(newSelection, viewModel.selection.value)

        // outcome
        assertEquals(ExecutionOutcome.Success, viewModel.lastOutcome.value)
    }

    /**
     * V-3: mergeAdjacentPages(anchorId, mergedId) 는 EditorCommand.MergeAdjacentPages 의 정확한
     * 인자 (anchorPermanentPageId / mergedPermanentPageId) 로 dispatch 위임된다.
     *
     * 도메인 명명 (anchorPermanentPageId / mergedPermanentPageId) 정합 검증 (D5 = A).
     */
    @Test
    fun `V-3 mergeAdjacentPages — EditorCommand_MergeAdjacentPages dispatch 와 동치`() = runTest {
        val anchorPermanentPageId = PageId.generate()
        val mergedPermanentPageId = PageId.generate()
        val expectedCommand = EditorCommand.MergeAdjacentPages(
            anchorPermanentPageId = anchorPermanentPageId,
            mergedPermanentPageId = mergedPermanentPageId
        )

        every { editorEngine.execute(any(), any(), any(), expectedCommand) } returns
            EditorResult(initialDocument, initialCursor, initialSelection, ExecutionOutcome.Success)

        viewModel.mergeAdjacentPages(
            anchorPermanentPageId = anchorPermanentPageId,
            mergedPermanentPageId = mergedPermanentPageId
        )

        verify(exactly = 1) {
            editorEngine.execute(
                document = initialDocument,
                cursor = initialCursor,
                selection = initialSelection,
                command = expectedCommand
            )
        }
    }

    /**
     * V-4: mergeAdjacentPages 의 lastOutcome 갱신 — Success / MergeFailed / NoOp 3 케이스 검증.
     *
     * - Success: Document 변경 + documentVersion 증가
     * - MergeFailed (cause = MergeFailureException): Document 무변동 + documentVersion 불변 +
     *   lastOutcome = MergeFailed
     * - NoOp: Document 무변동 + documentVersion 불변 + lastOutcome = NoOp
     */
    @Test
    fun `V-4 mergeAdjacentPages — lastOutcome 갱신 (Success MergeFailed NoOp)`() = runTest {
        val anchorPermanentPageId = PageId.generate()
        val mergedPermanentPageId = PageId.generate()
        val mergedDocument = Document.createEmpty()
        val failureCause = MergeFailureException("두 PageId 가 인접 PermanentPage 가 아님")
        val mergeFailedOutcome = ExecutionOutcome.MergeFailed(cause = failureCause)
        val noOpOutcome = ExecutionOutcome.NoOp("merge target absent")

        every { editorEngine.execute(any(), any(), any(), any()) } returnsMany listOf(
            // 1차: Success — Document 변경
            EditorResult(mergedDocument, initialCursor, initialSelection, ExecutionOutcome.Success),
            // 2차: MergeFailed — Document 무변동 (atomicity 보장)
            EditorResult(mergedDocument, initialCursor, initialSelection, mergeFailedOutcome),
            // 3차: NoOp — Document 무변동
            EditorResult(mergedDocument, initialCursor, initialSelection, noOpOutcome)
        )

        // 1차: Success
        viewModel.mergeAdjacentPages(anchorPermanentPageId, mergedPermanentPageId)
        assertSame(mergedDocument, viewModel.document.value)
        assertEquals(1L, viewModel.documentVersion.value)
        assertEquals(ExecutionOutcome.Success, viewModel.lastOutcome.value)

        // 2차: MergeFailed — Document 인스턴스 동일 (mergedDocument) → documentVersion 불변
        viewModel.mergeAdjacentPages(anchorPermanentPageId, mergedPermanentPageId)
        assertSame(mergedDocument, viewModel.document.value)
        assertEquals(1L, viewModel.documentVersion.value)
        assertEquals(mergeFailedOutcome, viewModel.lastOutcome.value)

        // 3차: NoOp — Document 인스턴스 동일 → documentVersion 불변
        viewModel.mergeAdjacentPages(anchorPermanentPageId, mergedPermanentPageId)
        assertEquals(1L, viewModel.documentVersion.value)
        assertEquals(noOpOutcome, viewModel.lastOutcome.value)

        // SplitFailed 도 동일 정책으로 처리됨을 KDoc 에서 명시 (V-2 가 SplitFailed 미커버 시
        // 보강 가능). 본 V-4 는 Merge 전용.
        @Suppress("UNUSED_VARIABLE")
        val splitFailedSentinel: ExecutionOutcome = ExecutionOutcome.SplitFailed(
            cause = SplitFailureException("test only — referenced for symmetric KDoc")
        )
    }
}
