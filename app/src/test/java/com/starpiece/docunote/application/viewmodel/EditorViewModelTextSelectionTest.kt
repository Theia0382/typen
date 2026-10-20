package com.starpiece.docunote.application.viewmodel

import com.starpiece.docunote.domain.document.model.Document
import com.starpiece.docunote.domain.document.model.PermanentPage
import com.starpiece.docunote.domain.editor.Cursor
import com.starpiece.docunote.domain.editor.EditorCommand
import com.starpiece.docunote.domain.editor.EditorEngine
import com.starpiece.docunote.domain.editor.EditorResult
import com.starpiece.docunote.domain.editor.ExecutionOutcome
import com.starpiece.docunote.domain.editor.OverlayAddResult
import com.starpiece.docunote.domain.editor.Selection
import com.starpiece.docunote.domain.editor.TextFormatPatch
import com.starpiece.docunote.domain.editor.fragment.FlowFragment
import com.starpiece.docunote.domain.editor.fragment.FragmentParagraph
import com.starpiece.docunote.domain.editor.fragment.FragmentPiece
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
import org.junit.Assert.assertSame
import org.junit.Before
import org.junit.Test
import com.starpiece.docunote.TestBodies

/**
 * [EditorViewModel] 의 텍스트 선택·메뉴 확장([EditorViewModel.textContextMenu] /
 * [EditorViewModel.selectedFragment] / [EditorViewModel.collapseSelectionIfActive]) 단위 테스트.
 *
 * T-A1: mock [EditorEngine] 이 반환하는 selection·outcome 으로 [EditorViewModel.textContextMenu]
 * 파생을 관찰하고, [EditorViewModel.collapseSelectionIfActive] 의 dispatch 조건 분기·
 * `dismissCaret` 위임을 검증한다.
 *
 * G4-e 는 guard-first 불변식 가드다 — [applyResult] 가 `outcome` 만으로 신호를 판정하던 중간
 * 상태에서는 비-collapsed selection 위의 `Success`/`NoOp`/`OverlayAdded` outcome 이 `null` 로
 * 그르쳐 RED 로 관측된다.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class EditorViewModelTextSelectionTest {

 private lateinit var editorEngine: EditorEngine
 private lateinit var initialDocument: Document
 private lateinit var initialCursor: Cursor
 private lateinit var initialSelection: Selection
 private lateinit var nonCollapsedSelection: Selection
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

 initialDocument = Document.createEmpty()
 firstPage = initialDocument.pages.first() as PermanentPage
 val firstParagraph = firstPage.flow.paragraphs.first()
 initialCursor = Cursor(paragraphId = firstParagraph.id, charOffset = 0)
 initialSelection = Selection.collapsed(initialCursor)
 nonCollapsedSelection = Selection(
 anchor = Cursor(paragraphId = firstParagraph.id, charOffset = 0),
 focus = Cursor(paragraphId = firstParagraph.id, charOffset = 3)
 )

 viewModel = EditorViewModel(
 editorEngine = editorEngine,
 initialDocument = initialDocument,
 initialBodies = TestBodies.store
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
 stubExecute(ExecutionOutcome.WordSelected, resultSelection = nonCollapsedSelection)

 viewModel.dispatch(EditorCommand.SelectWordAt(pageId = firstPageId, pointPageLocal = PointEMU(0L, 0L)))

 assertEquals(TextContextMenuRequest.Selection, viewModel.textContextMenu.request.value)
 }

 @Test
 fun `next dispatch clears the text context menu request`() {
 stubExecute(ExecutionOutcome.WordSelected, resultSelection = nonCollapsedSelection)
 viewModel.dispatch(EditorCommand.SelectWordAt(pageId = firstPageId, pointPageLocal = PointEMU(0L, 0L)))
 assertEquals(TextContextMenuRequest.Selection, viewModel.textContextMenu.request.value)

 stubExecute(ExecutionOutcome.Success, resultSelection = initialSelection)
 viewModel.dispatch(EditorCommand.InsertText(text = "a"))

 assertNull(viewModel.textContextMenu.request.value)
 }

 @Test
 fun `selectedFragment delegates to EditorEngine extractSelectedFragment`() {
 val fragment = FlowFragment(listOf(FragmentParagraph.Inline(listOf(FragmentPiece.Text("hello")))))
 every { editorEngine.extractSelectedFragment(any(), any()) } returns fragment

 val result = viewModel.selectedFragment()

 assertSame(fragment, result)
 verify(exactly = 1) { editorEngine.extractSelectedFragment(initialDocument, initialSelection) }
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
 // WordAbsentCaretPlaced 는 collapsed selection 을 반환한다(D2=C) — 이 축은 dismissCaret() 만으로
 // 소거되어야 하며 CollapseSelection dispatch 는 발생하면 안 된다.
 stubExecute(ExecutionOutcome.WordAbsentCaretPlaced, resultSelection = Selection.collapsed(initialCursor))
 viewModel.dispatch(EditorCommand.SelectWordAt(pageId = firstPageId, pointPageLocal = PointEMU(0L, 0L)))
 assertEquals(TextContextMenuRequest.Caret, viewModel.textContextMenu.request.value)

 viewModel.collapseSelectionIfActive()

 assertNull(viewModel.textContextMenu.request.value)
 verify(exactly = 0) { editorEngine.execute(any(), any(), any(), EditorCommand.CollapseSelection) }
 }

 @Test
 fun `G4-b(VM) Selection request survives a subsequent format dispatch that keeps selection`() {
 stubExecute(ExecutionOutcome.WordSelected, resultSelection = nonCollapsedSelection)
 viewModel.dispatch(EditorCommand.SelectWordAt(pageId = firstPageId, pointPageLocal = PointEMU(0L, 0L)))
 assertEquals(TextContextMenuRequest.Selection, viewModel.textContextMenu.request.value)

 // 서식 적용은 selection 을 collapse 하지 않는다 — stub 이 같은 non-collapsed selection 을
 // 그대로 돌려준다.
 stubExecute(ExecutionOutcome.Success, resultSelection = nonCollapsedSelection)
 viewModel.dispatch(EditorCommand.ApplyTextFormat(TextFormatPatch(bold = true)))

 assertEquals(TextContextMenuRequest.Selection, viewModel.textContextMenu.request.value)
 }

 @Test
 fun `G4-e invariant -- request is null iff selection is collapsed for non-Caret outcomes`() {
 val outcomes = listOf(
 ExecutionOutcome.Success,
 ExecutionOutcome.NoOp("unrelated"),
 ExecutionOutcome.OverlayAdded(OverlayAddResult.AddedToPermanent),
 ExecutionOutcome.WordSelected
 )
 for (outcome in outcomes) {
 stubExecute(outcome, resultSelection = initialSelection)
 viewModel.dispatch(EditorCommand.InsertText(text = "x"))
 assertNull(
 "outcome=$outcome collapsed=true 일 때 request 는 null 이어야 한다",
 viewModel.textContextMenu.request.value
 )

 stubExecute(outcome, resultSelection = nonCollapsedSelection)
 viewModel.dispatch(EditorCommand.InsertText(text = "x"))
 assertEquals(
 "outcome=$outcome collapsed=false 일 때 request 는 Selection 이어야 한다",
 TextContextMenuRequest.Selection,
 viewModel.textContextMenu.request.value
 )
 }
 }

 @Test
 fun `G4-f setDocument re-derives request from injected selection`() {
 stubExecute(ExecutionOutcome.WordSelected, resultSelection = nonCollapsedSelection)
 viewModel.dispatch(EditorCommand.SelectWordAt(pageId = firstPageId, pointPageLocal = PointEMU(0L, 0L)))
 assertEquals(TextContextMenuRequest.Selection, viewModel.textContextMenu.request.value)

 viewModel.setDocument(initialDocument, initialCursor, initialSelection)
 assertNull(viewModel.textContextMenu.request.value)

 viewModel.setDocument(initialDocument, initialCursor, nonCollapsedSelection)
 assertEquals(TextContextMenuRequest.Selection, viewModel.textContextMenu.request.value)
 }

 // =================================================================================
 // T29 — canSelectPageText() pull 질의 위임 + SelectPageText 의 pending 해제(T22 ② 확장)
 // =================================================================================

 @Test
 fun `canSelectPageText delegates to EditorEngine canSelectPageText with current values`() {
 // 생성 시점 값을 캡처해 그대로 넘기는 축퇴 구현을 배제하기 위해, 위임 호출 전 VM 상태를
 // 갱신한 뒤 그 갱신된 (document, cursor, selection) 3값이 그대로 전달되는지 확인한다.
 val otherDocument = Document.createEmpty()
 val otherPage = otherDocument.pages.first() as PermanentPage
 val otherParagraph = otherPage.flow.paragraphs.first()
 val otherCursor = Cursor(paragraphId = otherParagraph.id, charOffset = 2)
 val otherSelection = Selection(
 anchor = Cursor(paragraphId = otherParagraph.id, charOffset = 0),
 focus = otherCursor
 )
 viewModel.setDocument(otherDocument, otherCursor, otherSelection)
 every { editorEngine.canSelectPageText(otherDocument, otherCursor, otherSelection) } returns true

 val result = viewModel.canSelectPageText()

 assertEquals(true, result)
 verify(exactly = 1) { editorEngine.canSelectPageText(otherDocument, otherCursor, otherSelection) }
 }

 @Test
 fun `canSelectPageText returns false when EditorEngine reports the page is already fully selected`() {
 every {
 editorEngine.canSelectPageText(initialDocument, initialCursor, initialSelection)
 } returns false

 val result = viewModel.canSelectPageText()

 assertEquals(false, result)
 verify(exactly = 1) { editorEngine.canSelectPageText(initialDocument, initialCursor, initialSelection) }
 }

 @Test
 fun `pending format set on collapsed selection is cleared by SelectPageText dispatch`() {
 stubExecute(ExecutionOutcome.NoOp("collapsed format toggle"), resultSelection = initialSelection)
 viewModel.dispatch(EditorCommand.ApplyTextFormat(TextFormatPatch(bold = true)))
 assertEquals(TextFormatPatch(bold = true), viewModel.pendingFormat.value)

 stubExecute(ExecutionOutcome.Success, resultSelection = nonCollapsedSelection)
 viewModel.dispatch(EditorCommand.SelectPageText)

 assertNull("SelectPageText(선택 생산자) 는 pending 을 해제한다", viewModel.pendingFormat.value)
 }
}
