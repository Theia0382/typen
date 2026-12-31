package com.starpiece.typen.application.viewmodel

import com.starpiece.typen.core.document.model.Document
import com.starpiece.typen.core.document.model.DocumentId
import com.starpiece.typen.core.document.model.PageId
import com.starpiece.typen.core.document.model.Paragraph
import com.starpiece.typen.core.document.model.ParagraphFormat
import com.starpiece.typen.core.document.model.ParagraphId
import com.starpiece.typen.core.document.model.PermanentPage
import com.starpiece.typen.core.document.model.Run
import com.starpiece.typen.core.document.model.RunId
import com.starpiece.typen.core.document.model.TextFlow
import com.starpiece.typen.core.document.model.TextFormat
import com.starpiece.typen.domain.editor.Cursor
import com.starpiece.typen.domain.editor.DefaultUndoStack
import com.starpiece.typen.domain.editor.EditorCommand
import com.starpiece.typen.domain.editor.EditorEngineImpl
import com.starpiece.typen.domain.editor.Selection
import com.starpiece.typen.domain.editor.fixtures.EditorEngineFixtures
import com.starpiece.typen.domain.editor.fixtures.StubLayoutEngine
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import com.starpiece.typen.core.document.testing.TestBodies
import com.starpiece.typen.core.layout.DefaultElementPageTranslation

/**
 * [EditorViewModel] 의 [EditorViewModel.canUndo] / [EditorViewModel.canRedo] 진실한 boundary
 * 천이 단위 테스트 — 실 [EditorEngineImpl] + 실 [DefaultUndoStack] 백킹.
 *
 * # 검증 전략 (tautology 회피)
 *
 * 정적 mockk stub 은 "검증하려는 값을 곧 stub" 하는 tautology 이므로, 본 테스트는 실
 * [EditorEngineImpl] 에 실 [DefaultUndoStack](`bufferWindowMs = 0L`) 을 주입한 ViewModel 로
 * dispatch 를 수행하여, [EditorViewModel.canUndo] / [EditorViewModel.canRedo] StateFlow 가
 * 실제 UndoStack 상태를 반영하는 boundary 천이(false ↔ true)를 검증한다. sampling 의 도달성
 * (verify) 은 [EditorViewModelTest] 의 S2-1~S2-3 소관으로 분리한다.
 *
 * [StubLayoutEngine.layoutDocument] 는 입력 Document 를 그대로 반환하므로 mutation / undo /
 * redo / composing group commit 의 UndoStack 천이만 격리 검증된다.
 *
 * # 빈 스택 경계 4종 (AC4)
 *
 * ① 진입 직후 양 false(MutableStateFlow 초기값 — 생성자는 sampling 하지 않음), ② undo-to-empty
 * 후 canUndo 재-false, ③ undo 직후 canRedo true, ④ undo 후 신규 편집 → canRedo false.
 *
 * # composing group commit (R3)
 *
 * group 활성 중 push 는 undoDeque 를 우회(groupStartSnapshot 보존)하므로, commit 시점의
 * `sampleUndoAvailability` 만이 canUndo 를 false→true 로 천이시키는 유일 경로다.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class EditorViewModelUndoAvailabilityTest {

 private lateinit var initialDocument: Document
 private lateinit var viewModel: EditorViewModel

 @Before
 fun setUp() {
 Dispatchers.setMain(UnconfinedTestDispatcher())

 // 실 engine + 실 스택. bufferWindowMs = 0 — 연속 bufferable push 의 debounce 병합을 끄고
 // 각 편집을 독립 entry 로 만들어 천이를 결정적으로 검증한다 (프로덕션 무변경, 테스트 한정).
 val engine = EditorEngineImpl(
 layoutEngine = StubLayoutEngine(),
 undoStack = DefaultUndoStack(bufferWindowMs = 0L),
 pageTranslation = DefaultElementPageTranslation()
 )
 initialDocument = textDocument()

 viewModel = EditorViewModel(
 editorEngine = engine,
 initialDocument = initialDocument,
 initialBodies = TestBodies.store
 )
 }

 @After
 fun tearDown() {
 Dispatchers.resetMain()
 }

 /**
 * AC4 경계 ①: 진입 직후 빈 UndoStack → canUndo / canRedo 모두 false.
 */
 @Test
 fun `진입 직후 — canUndo canRedo 모두 false (경계1)`() = runTest {
 assertFalse("진입 직후 canUndo 는 false", viewModel.canUndo.value)
 assertFalse("진입 직후 canRedo 는 false", viewModel.canRedo.value)
 }

 /**
 * mutation 1 회 → canUndo true, canRedo false (redoDeque 비어 있음).
 */
 @Test
 fun `mutation 후 — canUndo true canRedo false`() = runTest {
 viewModel.dispatch(EditorCommand.InsertText(" World"))

 assertTrue("mutation 후 canUndo 는 true", viewModel.canUndo.value)
 assertFalse("mutation 후 canRedo 는 false", viewModel.canRedo.value)
 }

 /**
 * AC4 경계 ②③: mutation 후 undo-to-empty → canUndo 재-false, canRedo true.
 */
 @Test
 fun `undo-to-empty 후 — canUndo 재-false canRedo true (경계2 경계3)`() = runTest {
 viewModel.dispatch(EditorCommand.InsertText(" World"))
 assertTrue(viewModel.canUndo.value)

 viewModel.undo()

 assertFalse("undo-to-empty 후 canUndo 는 false (경계2)", viewModel.canUndo.value)
 assertTrue("undo 직후 canRedo 는 true (경계3)", viewModel.canRedo.value)
 }

 /**
 * AC4 경계 ④: undo 후 신규 편집 → redoDeque clear → canRedo false, canUndo true.
 */
 @Test
 fun `undo 후 신규 편집 — canRedo false canUndo true (경계4)`() = runTest {
 viewModel.dispatch(EditorCommand.InsertText(" World"))
 viewModel.undo()
 assertTrue("신규 편집 직전 canRedo 는 true (precondition)", viewModel.canRedo.value)

 viewModel.dispatch(EditorCommand.InsertText("!"))

 assertTrue("신규 편집 후 canUndo 는 true", viewModel.canUndo.value)
 assertFalse("신규 편집은 redoDeque 를 비워 canRedo false (경계4)", viewModel.canRedo.value)
 }

 /**
 * R3 — composing group commit 경로의 VM-레벨 진실 천이 (false → true).
 *
 * `commitUndoGroup` 의 undoDeque push 는 [EditorViewModel.dispatch] / `applyResult` 를 우회하므로,
 * [EditorViewModel.notifyComposingStateChanged] 말미의 `sampleUndoAvailability` 만이 가용 상태를
 * 갱신하는 유일 경로다. 그룹 활성 중(commit 전)에는 push 가 groupStartSnapshot 으로만 보존되어
 * canUndo 가 false 로 남고, commit(`notifyComposingStateChanged(false)`) 직후에야 undoDeque 로
 * push 되어 canUndo 가 true 로 천이한다. 본 테스트는 이 천이를 실 [EditorEngineImpl] +
 * 실 [DefaultUndoStack] 으로 직접 단언한다 — sampling 누락 시 commit 후 단언이 RED.
 */
 @Test
 fun `composing group commit — canUndo false→true 천이 (R3)`() = runTest {
 viewModel.notifyComposingStateChanged(true) // beginUndoGroup
 viewModel.dispatch(EditorCommand.InsertText("X")) // group 내 — undoDeque 미push

 // 그룹 활성 중: push 가 groupStartSnapshot 으로만 보존 → canUndo 아직 false.
 assertFalse("그룹 commit 전 canUndo 는 false", viewModel.canUndo.value)
 assertFalse("그룹 commit 전 canRedo 는 false", viewModel.canRedo.value)

 viewModel.notifyComposingStateChanged(false) // commitUndoGroup → undoDeque push

 // commit 직후: notifyComposingStateChanged 말미 sampling 이 canUndo 를 true 로 천이.
 assertTrue("그룹 commit 후 canUndo 는 true (R3)", viewModel.canUndo.value)
 assertFalse("commit 후 canRedo 는 false", viewModel.canRedo.value)
 }

 /**
 * setDocument 외부 install (빈 stack) → canUndo / canRedo 모두 false.
 *
 * 신규 engine 의 빈 UndoStack 을 sampling 하므로 false 초기값이 확정된다.
 */
 @Test
 fun `setDocument 빈 stack — canUndo canRedo 모두 false`() = runTest {
 val fresh = textDocument()
 val cursor = run {
 val page = fresh.pages.first() as PermanentPage
 val paragraph = page.flow.paragraphs.first()
 Cursor(paragraph.id, 0)
 }

 viewModel.setDocument(fresh, cursor, Selection.collapsed(cursor))

 assertFalse(viewModel.canUndo.value)
 assertFalse(viewModel.canRedo.value)
 }

 // ========================================
 // 헬퍼
 // ========================================

 /**
 * 단일 PermanentPage("Hello") 문서 — cursor offset 0 에서 [EditorCommand.InsertText] 가
 * 성공하는 최소 invariant fixture.
 */
 private fun textDocument(): Document {
 val pageId = PageId("page-vm-undo")
 val paragraphId = ParagraphId("para-vm-undo")
 val runId = RunId("run-vm-undo")
 val paragraph = Paragraph(
 id = paragraphId,
 format = ParagraphFormat(),
 runs = listOf(Run(id = runId, text = "Hello", format = TextFormat()))
 )
 val page = PermanentPage(
 id = pageId,
 pageSettings = EditorEngineFixtures.defaultPageSettings(),
 overlays = emptyList(),
 flow = TextFlow(paragraphs = listOf(paragraph)),
 ephemeralPageIds = emptyList()
 )
 return Document(
 id = DocumentId.generate(),
 pages = listOf(page),
 metadata = null
 )
 }
}
