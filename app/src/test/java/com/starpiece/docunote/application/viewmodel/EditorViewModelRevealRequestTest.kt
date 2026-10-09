package com.starpiece.docunote.application.viewmodel

import app.cash.turbine.test
import com.starpiece.docunote.domain.document.model.Document
import com.starpiece.docunote.domain.document.model.ElementId
import com.starpiece.docunote.domain.document.model.PageId
import com.starpiece.docunote.domain.document.model.PermanentPage
import com.starpiece.docunote.domain.document.model.StrokeElement
import com.starpiece.docunote.domain.editor.Cursor
import com.starpiece.docunote.domain.editor.EditorCommand
import com.starpiece.docunote.domain.editor.EditorEngine
import com.starpiece.docunote.domain.editor.EditorResult
import com.starpiece.docunote.domain.editor.ExecutionOutcome
import com.starpiece.docunote.domain.editor.RevealArea
import com.starpiece.docunote.domain.editor.RevealTarget
import com.starpiece.docunote.domain.editor.Selection
import com.starpiece.docunote.domain.handwriting.model.PenType
import com.starpiece.docunote.domain.layout.model.RectEMU
import io.mockk.every
import io.mockk.justRun
import io.mockk.mockk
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
import com.starpiece.docunote.testStroke
import com.starpiece.docunote.TestBodies

/**
 * [EditorViewModel.revealRequest] 요청 채널 — 연속 번호 부여([RevealRequest.sequence]) ·
 * 소진([EditorViewModel.onRevealHandled]) · 문서 전환 리셋([EditorViewModel.setDocument])
 * 단위 테스트.
 *
 * [EditorEngine] mockk — Domain Layer 격리.
 * [EditorEngineImpl][com.starpiece.docunote.domain.editor.EditorEngineImpl] 이 실제로 [RevealTarget] 을
 * 어떻게 산출하는지는 `RevealTargetScannerTest` · `EditorEngineImplUndoRevealTargetTest` 가
 * 전담하고, 본 파일은 그 산출 결과를 [EditorViewModel] 이 정확히 채널로 하향하는지만 검증한다.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class EditorViewModelRevealRequestTest {

 private lateinit var editorEngine: EditorEngine
 private lateinit var initialDocument: Document
 private lateinit var initialCursor: Cursor
 private lateinit var initialSelection: Selection
 private lateinit var viewModel: EditorViewModel

 private val fixedTarget = RevealTarget(
 ownerPageId = PageId("page-reveal-req"),
 area = RevealArea.Overlays(
 listOf(
 testStroke(
 id = ElementId.generate(),
 bounds = RectEMU(0L, 0L, 100L, 100L),
 zOrder = 0,
 penType = PenType.PEN,
 color = 0xFF000000.toInt(),
 baseWidth = 1f,
 points = emptyList()
 )
 )
 )
 )

 @Before
 fun setUp() {
 Dispatchers.setMain(UnconfinedTestDispatcher())

 editorEngine = mockk(relaxed = false)
 every { editorEngine.canUndo } returns false
 every { editorEngine.canRedo } returns false
 justRun { editorEngine.rebindLayoutEngine(any()) }
 every { editorEngine.resolveDisplayPageId(any(), any(), any()) } returns null

 initialDocument = Document.createEmpty()
 val firstPage = initialDocument.pages.first() as PermanentPage
 val firstParagraph = firstPage.flow.paragraphs.first()
 initialCursor = Cursor(paragraphId = firstParagraph.id, charOffset = 0)
 initialSelection = Selection.collapsed(initialCursor)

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

 /**
 * G6 — 같은 [RevealTarget] 값을 내는 Undo 2 연속이, [RevealRequest.sequence] 덕에
 * **서로 다른 값으로 2회** 방출된다 (`StateFlow` conflation 회피).
 *
 * `sequence` 가 없다면 두 [RevealRequest] 는 값 동치가 되어 두 번째가 `StateFlow` 에
 * 삼켜진다 — 본 테스트는 [EditorViewModel.revealRequest] 를 [app.cash.turbine.test] 로
 * 직접 collect 해 두 방출이 실제로 관측됨을 증인으로 삼는다(`.value` 최종값만 읽으면 중간
 * 삼킴이 관측 불가하다).
 */
 @Test
 fun `G6 같은 대상값 Undo 2연속 — 서로 다른 sequence 로 2회 방출`() = runTest {
 every { editorEngine.execute(any(), any(), any(), EditorCommand.Undo) } returns
 EditorResult(
 document = initialDocument,
 cursor = initialCursor,
 selection = initialSelection,
 outcome = ExecutionOutcome.Success,
 revealTarget = fixedTarget
 )

 viewModel.revealRequest.test {
 assertEquals("초기값은 null", null, awaitItem())

 viewModel.undo()
 val first = awaitItem()
 assertEquals(1L, first?.sequence)
 assertEquals(fixedTarget, first?.target)

 viewModel.undo()
 val second = awaitItem()
 assertEquals("두 번째 방출의 sequence 는 1 증가", 2L, second?.sequence)
 assertEquals("대상값은 첫 번째와 동일", fixedTarget, second?.target)

 cancelAndIgnoreRemainingEvents()
 }
 }

 /**
 * [EditorViewModel.onRevealHandled] 소진 — 요청을 null 로 되돌린다.
 */
 @Test
 fun `onRevealHandled — revealRequest 를 null 로 소진`() = runTest {
 every { editorEngine.execute(any(), any(), any(), EditorCommand.Undo) } returns
 EditorResult(
 document = initialDocument,
 cursor = initialCursor,
 selection = initialSelection,
 outcome = ExecutionOutcome.Success,
 revealTarget = fixedTarget
 )

 viewModel.undo()
 assertEquals(fixedTarget, viewModel.revealRequest.value?.target)

 viewModel.onRevealHandled()

 assertNull("소진 후 revealRequest 는 null", viewModel.revealRequest.value)
 }

 /**
 * [EditorViewModel.setDocument] — 미소진 요청이 남아 있어도 문서 전환 시 null 로 리셋된다.
 *
 * 옛 문서를 겨냥한 [RevealTarget] 이 새 문서로 새어 들어가지 않는다는 것을 보장한다.
 */
 @Test
 fun `setDocument — 미소진 revealRequest 를 null 로 리셋`() = runTest {
 every { editorEngine.execute(any(), any(), any(), EditorCommand.Undo) } returns
 EditorResult(
 document = initialDocument,
 cursor = initialCursor,
 selection = initialSelection,
 outcome = ExecutionOutcome.Success,
 revealTarget = fixedTarget
 )

 viewModel.undo()
 assertEquals(fixedTarget, viewModel.revealRequest.value?.target)

 val newDocument = Document.createEmpty()
 val newFirstPage = newDocument.pages.first() as PermanentPage
 val newCursor = Cursor(paragraphId = newFirstPage.flow.paragraphs.first().id, charOffset = 0)
 viewModel.setDocument(newDocument, newCursor, Selection.collapsed(newCursor))

 assertNull("문서 전환 후 revealRequest 는 null", viewModel.revealRequest.value)
 }
}
