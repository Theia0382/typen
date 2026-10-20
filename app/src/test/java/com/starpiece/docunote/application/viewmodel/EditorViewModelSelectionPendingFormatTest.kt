package com.starpiece.docunote.application.viewmodel

import com.starpiece.docunote.domain.document.model.Document
import com.starpiece.docunote.domain.document.model.DocumentId
import com.starpiece.docunote.domain.document.model.FormulaPiece
import com.starpiece.docunote.domain.document.model.PageId
import com.starpiece.docunote.domain.document.model.PageSettings
import com.starpiece.docunote.domain.document.model.Paragraph
import com.starpiece.docunote.domain.document.model.ParagraphFormat
import com.starpiece.docunote.domain.document.model.ParagraphId
import com.starpiece.docunote.domain.document.model.PermanentPage
import com.starpiece.docunote.domain.document.model.Run
import com.starpiece.docunote.domain.document.model.RunId
import com.starpiece.docunote.domain.document.model.TextFlow
import com.starpiece.docunote.domain.document.model.TextFormat
import com.starpiece.docunote.domain.editor.Cursor
import com.starpiece.docunote.domain.editor.CursorTarget
import com.starpiece.docunote.domain.editor.EditorCommand
import com.starpiece.docunote.domain.editor.EditorEngine
import com.starpiece.docunote.domain.editor.EditorResult
import com.starpiece.docunote.domain.editor.ExecutionOutcome
import com.starpiece.docunote.domain.editor.MoveDirection
import com.starpiece.docunote.domain.editor.MoveGranularity
import com.starpiece.docunote.domain.editor.Selection
import com.starpiece.docunote.domain.editor.TextFormatPatch
import com.starpiece.docunote.domain.formula.FormulaDisplay
import com.starpiece.docunote.domain.layout.model.PointEMU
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
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test
import com.starpiece.docunote.TestBodies

/**
 * [EditorViewModel.consumePendingFormat] 의 base 산출 위임([com.starpiece.docunote.domain.editor.SelectionFormat.insertionBase],
 * editor Spec §4.1.4)과 `pendingFormat` 해제 계약(같은 절)을 mockk [EditorEngine] 위에서 격리 검증한다(T22).
 *
 * # 시나리오 3 종
 *
 * ① collapsed pending + 타이핑 — `InsertText.overrideFormat` 이 `insertionBase` 위임 base 로
 * 구성되는지(Run 경계 포함)의 **회귀 대조군**(등가 봉인 — VM 자체 `findRunAtOffset` 재도출을
 * 제거한 뒤에도 값이 같음을 고정한다).
 *
 * ②③ pending 은 선택 **생산자**([EditorCommand.SelectWordAt] / [EditorCommand.ExtendSelection])
 * 와 [EditorCommand.DeleteSelection] dispatch 에서 해제된다 — `shouldClearPendingFormat` 의
 * `else` 낙하가 이미 포섭하는 **현행 계약 봉인**이다(분기 추가 0 이 이 가드의 존재 이유).
 */
@OptIn(ExperimentalCoroutinesApi::class)
class EditorViewModelSelectionPendingFormatTest {

    private lateinit var editorEngine: EditorEngine
    private lateinit var document: Document
    private var firstPageId: PageId = PageId.generate()
    private lateinit var cursorAtBoundary: Cursor
    private lateinit var selectionAtBoundary: Selection
    private lateinit var viewModel: EditorViewModel

    @Before
    fun setUp() {
        Dispatchers.setMain(UnconfinedTestDispatcher())

        // "Bold"(bold=true, offset 0~4) + "Plain"(bold=false, offset 4~9) — charOffset 4 는
        // 두 Run 의 경계다(SelectionFormatTest 와 동일 형상 — 경계는 직전 Run 의 서식을 낸다).
        val runBold = Run(id = RunId.generate(), text = "Bold", format = TextFormat(bold = true))
        val runPlain = Run(id = RunId.generate(), text = "Plain", format = TextFormat(bold = false))
        val paragraphId = ParagraphId.generate()
        val paragraph = Paragraph(id = paragraphId, format = ParagraphFormat(), runs = listOf(runBold, runPlain))
        firstPageId = PageId.generate()
        val page = PermanentPage(
            id = firstPageId,
            pageSettings = PageSettings(),
            overlays = emptyList(),
            flow = TextFlow(paragraphs = listOf(paragraph)),
            ephemeralPageIds = emptyList()
        )
        document = Document(id = DocumentId.generate(), pages = listOf(page), metadata = null)

        cursorAtBoundary = Cursor(paragraphId = paragraphId, charOffset = 4)
        selectionAtBoundary = Selection.collapsed(cursorAtBoundary)

        editorEngine = mockk(relaxed = false)
        every { editorEngine.canUndo } returns false
        every { editorEngine.canRedo } returns false

        viewModel = EditorViewModel(editorEngine = editorEngine, initialDocument = document, initialBodies = TestBodies.store)
        // EditorViewModel 초기 cursor 는 document 첫 paragraph 시작(offset 0) — Run 경계로
        // 재설치한다.
        viewModel.setDocument(document, cursorAtBoundary, selectionAtBoundary)
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    /**
     * `ApplyTextFormat(patch)` dispatch 를 NoOp 로 응답시켜 [EditorViewModel.pendingFormat] 을
     * [patch] 로 설정한다(dispatch Phase 4 의 collapsed 갈래).
     */
    private fun setPendingFormat(patch: TextFormatPatch) {
        every {
            editorEngine.execute(any(), any(), any(), any())
        } returns EditorResult(
            document = document,
            cursor = cursorAtBoundary,
            selection = selectionAtBoundary,
            outcome = ExecutionOutcome.NoOp("collapsed format toggle")
        )
        viewModel.dispatch(EditorCommand.ApplyTextFormat(patch))
    }

    // =================================================================================
    // ① base 위임 등가 — 회귀 대조군(등가 봉인)
    // =================================================================================

    @Test
    fun `① collapsed pending 은 insertionBase 위임 base 위에 overrideFormat 을 구성한다 (Run 경계)`() = runTest {
        setPendingFormat(TextFormatPatch(italic = true))
        assertEquals(TextFormatPatch(italic = true), viewModel.pendingFormat.value)

        every {
            editorEngine.execute(any(), any(), any(), any())
        } returns EditorResult(
            document = document,
            cursor = cursorAtBoundary.copy(charOffset = 5),
            selection = Selection.collapsed(cursorAtBoundary.copy(charOffset = 5)),
            outcome = ExecutionOutcome.Success
        )

        viewModel.dispatch(EditorCommand.InsertText(text = "X"))

        // charOffset 4 는 "Bold"(bold=true)/"Plain"(bold=false) 경계 — insertionBase 의
        // collapsed 갈래(findRunAtOffset 의 "직전 Run" 규약)에 따라 base 는 bold=true 이고,
        // pending patch(italic=true) 가 그 위에 overlay 된다.
        verify(exactly = 1) {
            editorEngine.execute(
                document,
                cursorAtBoundary,
                selectionAtBoundary,
                EditorCommand.InsertText(text = "X", overrideFormat = TextFormat(bold = true, italic = true))
            )
        }
        assertNull(viewModel.pendingFormat.value)
    }

    // =================================================================================
    // ②③ pending 은 선택 생산자·DeleteSelection dispatch 에서 해제된다(editor Spec §4.1.4)
    // =================================================================================

    @Test
    fun `② pending 은 SelectWordAt ExtendSelection dispatch 에서 해제된다`() = runTest {
        setPendingFormat(TextFormatPatch(bold = true))
        assertEquals(TextFormatPatch(bold = true), viewModel.pendingFormat.value)

        every {
            editorEngine.execute(any(), any(), any(), any())
        } returns EditorResult(
            document = document,
            cursor = cursorAtBoundary,
            selection = Selection(anchor = cursorAtBoundary, focus = cursorAtBoundary.copy(charOffset = 6)),
            outcome = ExecutionOutcome.WordSelected
        )
        viewModel.dispatch(EditorCommand.SelectWordAt(pageId = firstPageId, pointPageLocal = PointEMU(0L, 0L)))

        assertNull("SelectWordAt(선택 생산자) 는 pending 을 해제한다", viewModel.pendingFormat.value)

        // pending 재설정은 collapsed selection 위에서만 성립(dispatch Phase 4) — SelectWordAt
        // 이 남긴 non-collapsed selection 을 되돌린다.
        viewModel.setDocument(document, cursorAtBoundary, selectionAtBoundary)
        setPendingFormat(TextFormatPatch(bold = true))
        assertEquals(TextFormatPatch(bold = true), viewModel.pendingFormat.value)

        every {
            editorEngine.execute(any(), any(), any(), any())
        } returns EditorResult(
            document = document,
            cursor = cursorAtBoundary.copy(charOffset = 6),
            selection = Selection(anchor = cursorAtBoundary, focus = cursorAtBoundary.copy(charOffset = 6)),
            outcome = ExecutionOutcome.Success
        )
        viewModel.dispatch(
            EditorCommand.ExtendSelection(
                CursorTarget.Direction(direction = MoveDirection.Right, granularity = MoveGranularity.Character)
            )
        )

        assertNull("ExtendSelection(선택 생산자) 는 pending 을 해제한다", viewModel.pendingFormat.value)
    }

    @Test
    fun `③ pending 은 DeleteSelection dispatch 에서 해제된다`() = runTest {
        setPendingFormat(TextFormatPatch(bold = true))
        assertEquals(TextFormatPatch(bold = true), viewModel.pendingFormat.value)

        every {
            editorEngine.execute(any(), any(), any(), any())
        } returns EditorResult(
            document = document,
            cursor = cursorAtBoundary,
            selection = Selection.collapsed(cursorAtBoundary),
            outcome = ExecutionOutcome.Success
        )
        viewModel.dispatch(EditorCommand.DeleteSelection)

        assertNull(viewModel.pendingFormat.value)
    }

    @Test
    fun `④ pending 은 InsertFormula · ReplaceFormula dispatch 에서 해제된다`() = runTest {
        val piece = FormulaPiece("x", FormulaDisplay.INLINE, null)

        setPendingFormat(TextFormatPatch(bold = true))
        assertEquals(TextFormatPatch(bold = true), viewModel.pendingFormat.value)
        every {
            editorEngine.execute(any(), any(), any(), any())
        } returns EditorResult(document, cursorAtBoundary, Selection.collapsed(cursorAtBoundary), ExecutionOutcome.Success)
        viewModel.dispatch(EditorCommand.InsertFormula(piece, TextFormat()))
        assertNull("InsertFormula 는 서식을 명시로 받으므로 pending 을 소비하지 않고 해제한다", viewModel.pendingFormat.value)

        setPendingFormat(TextFormatPatch(italic = true))
        assertEquals(TextFormatPatch(italic = true), viewModel.pendingFormat.value)
        every {
            editorEngine.execute(any(), any(), any(), any())
        } returns EditorResult(document, cursorAtBoundary, Selection.collapsed(cursorAtBoundary), ExecutionOutcome.Success)
        viewModel.dispatch(EditorCommand.ReplaceFormula(cursorAtBoundary.paragraphId, 0, piece))
        assertNull(viewModel.pendingFormat.value)

        // InsertFormula 의 서식은 그대로 엔진에 간다 — pending patch 가 덧입혀지지 않는다
        verify { editorEngine.execute(any(), any(), any(), EditorCommand.InsertFormula(piece, TextFormat())) }
    }
}
