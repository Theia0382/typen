package com.starpiece.docunote.application.viewmodel

import com.starpiece.docunote.domain.document.model.Document
import com.starpiece.docunote.domain.document.model.PermanentPage
import com.starpiece.docunote.domain.editor.Cursor
import com.starpiece.docunote.domain.editor.EditorCommand
import com.starpiece.docunote.domain.editor.EditorEngine
import com.starpiece.docunote.domain.editor.EditorResult
import com.starpiece.docunote.domain.editor.ExecutionOutcome
import com.starpiece.docunote.domain.editor.Selection
import com.starpiece.docunote.domain.layout.model.PointEMU
import com.starpiece.docunote.application.viewmodel.text.TextContextMenuRequest
import io.mockk.every
import io.mockk.justRun
import io.mockk.mockk
import io.mockk.verify
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test

/**
 * [EditorViewModel] 의 텍스트 선택·메뉴 확장([EditorViewModel.textContextMenu] /
 * [EditorViewModel.selectedText] / [EditorViewModel.collapseSelectionIfActive]) 단위 테스트.
 *
 * T-A1: mock [EditorEngine] 이 반환하는 outcome 으로 [EditorViewModel.textContextMenu] 파생을
 * 관찰하고, [EditorViewModel.collapseSelectionIfActive] 의 dispatch 조건 분기·dismiss 위임을
 * 검증한다.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class EditorViewModelTextSelectionTest {

 private lateinit var editorEngine: EditorEngine
 private lateinit var initialDocument: Document
 private lateinit var initialCursor: Cursor
 private lateinit var initialSelection: Selection
 private lateinit var viewModel: EditorViewModel
 private lateinit var firstPage: PermanentPage
 private val firstPageId: com.starpiece.docunote.domain.document.model.PageId
 get() = firstPage.id

 @Before
 fun setUp() {
 Dispatchers.setMain(UnconfinedTestDispatcher())

 editorEngine = mockk(relaxed = false)
 every { editorEngine.canUndo } returns false
 every { editorEngine.canRedo } returns false
 justRun { editorEngine.rebindLayoutEngine(any()) }
 every { editorEngine.queryCaretScreenPosition(any(), any()) } returns null

 initialDocument = Document.createEmpty()
 firstPage = initialDocument.pages.first() as PermanentPage
 val firstParagraph = firstPage.flow.paragraphs.first()
 initialCursor = Cursor(paragraphId = firstParagraph.id, charOffset = 0)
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

 private fun stubExecute(outcome: ExecutionOutcome, resultSelection: Selection = initialSelection) {
 every {
 editorEngine.execute(any(), any(), any(), any())
 } returns EditorResult(
 document = initialDocument,
 cursor = initialCursor,
 selection = resultSelection,
 outcome = outcome
 )
 }

 @Test
 fun `SelectWordAt dispatch with WordSelected outcome surfaces Selection request`() {
 stubExecute(ExecutionOutcome.WordSelected)

 viewModel.dispatch(EditorCommand.SelectWordAt(pageId = firstPageId, pointPageLocal = PointEMU(0L, 0L)))

 assertEquals(TextContextMenuRequest.Selection, viewModel.textContextMenu.request.value)
 }

 @Test
 fun `next dispatch clears the text context menu request`() {
 stubExecute(ExecutionOutcome.WordSelected)
 viewModel.dispatch(EditorCommand.SelectWordAt(pageId = firstPageId, pointPageLocal = PointEMU(0L, 0L)))
 assertEquals(TextContextMenuRequest.Selection, viewModel.textContextMenu.request.value)

 stubExecute(ExecutionOutcome.Success)
 viewModel.dispatch(EditorCommand.InsertText(text = "a"))

 assertNull(viewModel.textContextMenu.request.value)
 }

 @Test
 fun `selectedText delegates to EditorEngine extractSelectedText`() {
 every { editorEngine.extractSelectedText(any(), any()) } returns "hello"

 val result = viewModel.selectedText()

 assertEquals("hello", result)
 verify(exactly = 1) { editorEngine.extractSelectedText(initialDocument, initialSelection) }
 }

 @Test
 fun `collapseSelectionIfActive dispatches CollapseSelection when selection non-collapsed`() {
 // 비-collapsed selection 을 만들기 위해 WordSelected outcome 으로 한 번 dispatch.
 val anchor = Cursor(paragraphId = initialCursor.paragraphId, charOffset = 0)
 val focus = Cursor(paragraphId = initialCursor.paragraphId, charOffset = 3)
 val nonCollapsed = Selection(anchor = anchor, focus = focus)
 stubExecute(ExecutionOutcome.WordSelected, resultSelection = nonCollapsed)
 viewModel.dispatch(EditorCommand.SelectWordAt(pageId = firstPageId, pointPageLocal = PointEMU(0L, 0L)))
 assertEquals(nonCollapsed, viewModel.selection.value)

 stubExecute(ExecutionOutcome.Success, resultSelection = Selection.collapsed(anchor))
 viewModel.collapseSelectionIfActive()

 verify(exactly = 1) { editorEngine.execute(any(), any(), any(), EditorCommand.CollapseSelection) }
 assertNull(viewModel.textContextMenu.request.value)
 }

 @Test
 fun `collapseSelectionIfActive is a no-op dispatch when selection already collapsed`() {
 viewModel.collapseSelectionIfActive()

 verify(exactly = 0) { editorEngine.execute(any(), any(), any(), EditorCommand.CollapseSelection) }
 }

 @Test
 fun `collapseSelectionIfActive dismisses the Caret request without dispatch when selection collapsed`() {
 // WordAbsentCaretPlaced 는 collapsed selection 을 반환한다(D2=C) — 이 축은 dismiss() 만으로
 // 소거되어야 하며 CollapseSelection dispatch 는 발생하면 안 된다.
 stubExecute(ExecutionOutcome.WordAbsentCaretPlaced, resultSelection = Selection.collapsed(initialCursor))
 viewModel.dispatch(EditorCommand.SelectWordAt(pageId = firstPageId, pointPageLocal = PointEMU(0L, 0L)))
 assertEquals(TextContextMenuRequest.Caret, viewModel.textContextMenu.request.value)

 viewModel.collapseSelectionIfActive()

 assertNull(viewModel.textContextMenu.request.value)
 verify(exactly = 0) { editorEngine.execute(any(), any(), any(), EditorCommand.CollapseSelection) }
 }

 @Test
 fun `setDocument clears the text context menu request`() {
 stubExecute(ExecutionOutcome.WordSelected)
 viewModel.dispatch(EditorCommand.SelectWordAt(pageId = firstPageId, pointPageLocal = PointEMU(0L, 0L)))
 assertEquals(TextContextMenuRequest.Selection, viewModel.textContextMenu.request.value)

 viewModel.setDocument(initialDocument, initialCursor, initialSelection)

 assertNull(viewModel.textContextMenu.request.value)
 }
}
