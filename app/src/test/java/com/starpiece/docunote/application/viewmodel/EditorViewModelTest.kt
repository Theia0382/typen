package com.starpiece.docunote.application.viewmodel

import com.starpiece.docunote.application.autosave.AutoSaveDeps
import com.starpiece.docunote.domain.common.logging.Logger
import com.starpiece.docunote.domain.common.logging.NoOpLogger
import com.starpiece.docunote.domain.document.exception.DomainInvariantViolation
import com.starpiece.docunote.createPermanentPage
import com.starpiece.docunote.domain.document.model.Document
import com.starpiece.docunote.domain.document.model.DocumentId
import com.starpiece.docunote.domain.document.model.ElementId
import com.starpiece.docunote.domain.document.model.EphemeralPage
import com.starpiece.docunote.domain.document.model.FlowRange
import com.starpiece.docunote.domain.document.model.FontFamily
import com.starpiece.docunote.domain.document.model.PageId
import com.starpiece.docunote.domain.document.model.PageSettings
import com.starpiece.docunote.domain.document.model.Paragraph
import com.starpiece.docunote.domain.document.model.ParagraphFormat
import com.starpiece.docunote.domain.document.model.ParagraphId
import com.starpiece.docunote.domain.document.model.PermanentPage
import com.starpiece.docunote.domain.document.model.Run
import com.starpiece.docunote.domain.document.model.RunId
import com.starpiece.docunote.domain.document.model.ShapeElement
import com.starpiece.docunote.domain.document.model.TextFlow
import com.starpiece.docunote.domain.library.repository.LibraryRepository
import com.starpiece.docunote.domain.library.repository.NoOpRecoverySnapshotStore
import com.starpiece.docunote.domain.library.repository.NoOpSaveFailureStore
import com.starpiece.docunote.domain.layout.LayoutEngine
import com.starpiece.docunote.domain.layout.model.CursorAffinity
import com.starpiece.docunote.domain.layout.model.ElementTransform
import com.starpiece.docunote.domain.layout.model.PointEMU
import com.starpiece.docunote.domain.layout.model.RectEMU
import com.starpiece.docunote.domain.shape.model.ShapeGeometry
import com.starpiece.docunote.domain.shape.model.ShapeStyle
import com.starpiece.docunote.domain.shape.model.ShapeType
import com.starpiece.docunote.domain.editor.Cursor
import com.starpiece.docunote.domain.editor.DeletePageFailureException
import com.starpiece.docunote.domain.editor.EditorCommand
import com.starpiece.docunote.domain.editor.EditorEngine
import com.starpiece.docunote.domain.editor.EditorResult
import com.starpiece.docunote.domain.editor.ExecutionOutcome
import com.starpiece.docunote.domain.editor.MOVE_CURSOR_COORDINATE_UNRESOLVABLE_REASON
import com.starpiece.docunote.domain.editor.MOVE_CURSOR_TARGET_UNRESOLVABLE_REASON
import com.starpiece.docunote.domain.editor.MoveDirection
import com.starpiece.docunote.domain.editor.MoveGranularity
import com.starpiece.docunote.domain.editor.CursorTarget
import com.starpiece.docunote.domain.editor.OverlayAddResult
import com.starpiece.docunote.domain.editor.Selection
import com.starpiece.docunote.domain.editor.TextFormatPatch
import com.starpiece.docunote.domain.layout.exception.MergeFailureException
import com.starpiece.docunote.domain.layout.exception.PromotionFailureException
import com.starpiece.docunote.domain.layout.exception.SplitFailureException
import com.starpiece.docunote.domain.document.model.TextFormat
import com.starpiece.docunote.domain.editor.DocumentSnapshot
import io.mockk.coVerify
import io.mockk.every
import io.mockk.justRun
import io.mockk.mockk
import io.mockk.slot
import io.mockk.verify
import io.mockk.verifyOrder
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import com.starpiece.docunote.TestBodies
import com.starpiece.docunote.installDocument
import com.starpiece.docunote.installRecoveredDocument
import com.starpiece.docunote.saveDocument

/**
 * [EditorViewModel] 단위 테스트
 *
 * # 테스트 범위
 *
 * Editor spec §11.2 의 EditorViewModel 책임:
 * 1. [EditorCommand] dispatch → [EditorEngine.execute] 위임
 * 2. 5 [StateFlow] 갱신 (document / cursor / selection / documentVersion / lastOutcome)
 * 3. UDQ-6 = C: documentVersion 증가 정책 (Document 인스턴스 변경 시만)
 * 4. setDocument 외부 설정 (.dnote load)
 * 5. undo / redo helper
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
 private lateinit var layoutEngine: LayoutEngine
 private lateinit var initialDocument: Document
 private lateinit var initialCursor: Cursor
 private lateinit var initialSelection: Selection
 private lateinit var viewModel: EditorViewModel

 @Before
 fun setUp() {
 // viewModelScope 가 메인 디스패처를 사용 — 테스트 디스패처로 교체.
 Dispatchers.setMain(UnconfinedTestDispatcher())

 editorEngine = mockk(relaxed = false)
 // 가용 상태 sampling — applyResult / notifyComposingStateChanged / setDocument 가
 // editorEngine.canUndo / canRedo 를 재조회하므로 relaxed=false mock 에 기본 stub 을 둔다.
 // 진실한 boundary 천이 검증은 실 EditorEngineImpl + DefaultUndoStack 백킹의 별도 테스트
 // (EditorViewModelUndoAvailabilityTest) 소관 — 본 stub 은 정적 false 기본값일 뿐이다.
 every { editorEngine.canUndo } returns false
 every { editorEngine.canRedo } returns false
 // adoptRelayout(document, layoutEngine) 의 재바인딩 호출 — Unit 반환이라 relaxed=false
 // mock 도 무동작으로 받아들이지만, justRun 으로 명시해 verifyOrder(T-12d) 대상임을 드러낸다.
 justRun { editorEngine.rebindLayoutEngine(any()) }
 layoutEngine = mockk()
 // isCurrentPageContentEmpty(D1/D2 파생 상태) 초기화가 VM 생성 시점에 동기 호출 —
 // relaxed=false mock 에 기본 stub 을 둔다. resolveDisplayPageId 결과가 필요한
 // 개별 테스트(T23)는 이 stub 을 override 한다.
 every { editorEngine.resolveDisplayPageId(any(), any(), any()) } returns null
 initialDocument = Document.createEmpty()

 val firstPage = initialDocument.pages.first() as PermanentPage
 val firstParagraph = firstPage.flow.paragraphs.first()
 initialCursor = Cursor(
 paragraphId = firstParagraph.id,
 charOffset = 0
 )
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
 document = initialDocument, // 동일 인스턴스 — Document 변경 0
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
 // ReplaceOverlay → documentVersion (Document 인스턴스 변경 신호)
 // ========================================

 /**
 * element 본체 이동/리사이즈/회전 release 의 finishTransform 은 변환이 발생한 경우
 * ReplaceOverlay(ownerPageId, element) 를 단일 dispatch 한다. Document 인스턴스가 바뀔
 * 때만 documentVersion 이 1 오른다 — 자동 저장 dirty 판정 · IME 모델 관측이 이 증가를
 * 신호로 쓴다.
 *
 * 엔진은 mock 으로 격리하고 기대값은 독립 리터럴(0 → 1)로 둔다 — 산식 재유도 아님.
 */
 @Test
 fun `dispatch ReplaceOverlay — Document 인스턴스 변경 시 documentVersion 증가`() = runTest {
 val replaced = overlayShape()
 val movedDocument = Document.createEmpty()
 val command = EditorCommand.ReplaceOverlay(
 pageId = (initialDocument.pages.first() as PermanentPage).id,
 element = replaced
 )

 every {
 editorEngine.execute(any(), any(), any(), command)
 } returns EditorResult(
 document = movedDocument, // 변환 commit — 새 Document 인스턴스
 cursor = initialCursor,
 selection = initialSelection,
 outcome = ExecutionOutcome.Success
 )

 // release 직전 documentVersion = 0.
 assertEquals(0L, viewModel.documentVersion.value)

 viewModel.dispatch(command)

 // Document 인스턴스 변경 — documentVersion 0 → 1.
 assertSame(movedDocument, viewModel.document.value)
 assertEquals(1L, viewModel.documentVersion.value)
 verify(exactly = 1) { editorEngine.execute(any(), any(), any(), command) }
 }

 /**
 * finishTransform 의 owner-null no-op 경로(또는 내용 동일 ReplaceOverlay)는 Document
 * 인스턴스를 바꾸지 않는다(dispatch 0 또는 instance-identical 결과). Document 인스턴스가
 * 그대로이므로 documentVersion 은 증가하지 않는다.
 * 본 테스트는 instance-identical 결과에서 documentVersion 불변을 봉인한다(독립 리터럴 0).
 */
 @Test
 fun `dispatch ReplaceOverlay — Document 인스턴스 동일(no-op) 시 documentVersion 불변`() = runTest {
 val command = EditorCommand.ReplaceOverlay(
 pageId = (initialDocument.pages.first() as PermanentPage).id,
 element = overlayShape()
 )

 every {
 editorEngine.execute(any(), any(), any(), command)
 } returns EditorResult(
 document = initialDocument, // 동일 인스턴스 — Document 변경 0
 cursor = initialCursor,
 selection = initialSelection,
 outcome = ExecutionOutcome.Success
 )

 viewModel.dispatch(command)

 // Document 인스턴스 동일 → documentVersion 불변.
 assertSame(initialDocument, viewModel.document.value)
 assertEquals(0L, viewModel.documentVersion.value)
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
 Cursor(firstParagraph.id, 0)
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
 // T9 — installDocument 멱등 install 가드 (F6, Activity 재생성 되감기 차단)
 // ========================================

 @Test
 fun `T9 installDocument — 동일 sourceKey 재호출은 no-op — 문서·documentVersion 무변경`() = runTest {
 val diskDocument = Document.createEmpty()
 val diskCursor = run {
 val firstPage = diskDocument.pages.first() as PermanentPage
 val firstParagraph = firstPage.flow.paragraphs.first()
 Cursor(firstParagraph.id, 0)
 }
 val diskSelection = Selection.collapsed(diskCursor)

 // 최초 install — 정상 수행.
 val installed = viewModel.installDocument("source-A", diskDocument, diskCursor, diskSelection)
 assertTrue(installed)
 assertSame(diskDocument, viewModel.document.value)
 assertEquals(1L, viewModel.documentVersion.value)

 // 세션 중 사용자 편집 — VM 이 디스크와 갈라진다.
 val editedDocument = Document.createEmpty()
 every { editorEngine.execute(any(), any(), any(), any()) } returns
 EditorResult(editedDocument, diskCursor, diskSelection, ExecutionOutcome.Success)
 viewModel.dispatch(EditorCommand.InsertText("x"))
 assertSame(editedDocument, viewModel.document.value)
 assertEquals(2L, viewModel.documentVersion.value)

 // Activity 재생성 재로드 재현 — 같은 sourceKey 로 디스크 구 상태(installDocument 최초 인자와
 // 동일 diskDocument)를 재주입해도 no-op 이어야 한다 (구 상태 덮어쓰기 차단).
 val reinstalled = viewModel.installDocument("source-A", diskDocument, diskCursor, diskSelection)

 assertFalse(reinstalled)
 assertSame("no-op 은 편집된 문서를 보존해야 한다", editedDocument, viewModel.document.value)
 assertEquals("no-op 은 documentVersion 을 증가시키지 않아야 한다", 2L, viewModel.documentVersion.value)
 // P60 — installDocument 는 재바인딩하지 않는다(재바인딩은 adoptRelayout 전용). setUp 의
 // justRun 이 모든 호출을 무동작으로 받아들이므로 이 부정 계약은 verify(exactly=0) 없이는
 // 값으로 고정되지 않는다.
 verify(exactly = 0) { editorEngine.rebindLayoutEngine(any()) }
 }

 @Test
 fun `T9 installDocument — 상이 sourceKey 는 정상 설치됨`() = runTest {
 val docA = Document.createEmpty()
 val cursorA = run {
 val firstPage = docA.pages.first() as PermanentPage
 val firstParagraph = firstPage.flow.paragraphs.first()
 Cursor(firstParagraph.id, 0)
 }
 val selectionA = Selection.collapsed(cursorA)
 assertTrue(viewModel.installDocument("source-A", docA, cursorA, selectionA))
 assertEquals(1L, viewModel.documentVersion.value)

 val docB = Document.createEmpty()
 val cursorB = run {
 val firstPage = docB.pages.first() as PermanentPage
 val firstParagraph = firstPage.flow.paragraphs.first()
 Cursor(firstParagraph.id, 0)
 }
 val selectionB = Selection.collapsed(cursorB)
 val installedB = viewModel.installDocument("source-B", docB, cursorB, selectionB)

 assertTrue("다른 문서(sourceKey 상이)는 멱등 가드에 걸리지 않고 정상 설치돼야 한다", installedB)
 assertSame(docB, viewModel.document.value)
 assertEquals(2L, viewModel.documentVersion.value)
 }

 @Test
 fun `T9 installDocument — markInstalled 후 dirty=false — 로드 직후 불필요 저장 0`() = runTest {
 val libraryRepository = mockk<LibraryRepository>(relaxed = true)
 val vmWithAutoSave = EditorViewModel(
 editorEngine = editorEngine,
 initialDocument = initialDocument,
 autoSaveDeps = AutoSaveDeps(
 itemId = "item-with-autosave",
 libraryRepository = libraryRepository,
 saveFailureStore = NoOpSaveFailureStore,
 recoverySnapshotStore = NoOpRecoverySnapshotStore,
 logger = NoOpLogger,
 ),
 initialBodies = TestBodies.store,
 )

 val loadedDocument = Document.createEmpty()
 val loadedCursor = run {
 val firstPage = loadedDocument.pages.first() as PermanentPage
 val firstParagraph = firstPage.flow.paragraphs.first()
 Cursor(firstParagraph.id, 0)
 }
 val loadedSelection = Selection.collapsed(loadedCursor)

 vmWithAutoSave.installDocument("item-with-autosave", loadedDocument, loadedCursor, loadedSelection)

 // markInstalled 가 savedVersion 을 documentVersion 과 동기화했다면 dirty=false 이므로
 // flushNow (즉시 저장 시도)조차 saveDocument 를 호출하지 않아야 한다 — F10 이 겨냥한
 // "로드 직후 불필요 저장" 이 근본에서 발생하지 않음을 직접 검증한다.
 vmWithAutoSave.autoSave.flushNow()

 coVerify(exactly = 0) { libraryRepository.saveDocument(any(), any(), any()) }
 }

 // ========================================
 // installRecoveredDocument — 복구 스냅샷 주입 (dirty 유지 + installDocument 와 멱등 가드 공유)
 // ========================================

 @Test
 fun `installRecoveredDocument — 주입 후 dirty 유지 — flushNow 시 실제 저장 발생`() = runTest {
 val libraryRepository = mockk<LibraryRepository>(relaxed = true)
 val vmWithAutoSave = EditorViewModel(
 editorEngine = editorEngine,
 initialDocument = initialDocument,
 autoSaveDeps = AutoSaveDeps(
 itemId = "item-with-autosave",
 libraryRepository = libraryRepository,
 saveFailureStore = NoOpSaveFailureStore,
 recoverySnapshotStore = NoOpRecoverySnapshotStore,
 logger = NoOpLogger,
 ),
 initialBodies = TestBodies.store,
 )

 val recoveredDocument = Document.createEmpty()
 val recoveredCursor = run {
 val firstPage = recoveredDocument.pages.first() as PermanentPage
 val firstParagraph = firstPage.flow.paragraphs.first()
 Cursor(firstParagraph.id, 0)
 }
 val recoveredSelection = Selection.collapsed(recoveredCursor)

 val installed = vmWithAutoSave.installRecoveredDocument(
 "item-with-autosave", recoveredDocument, recoveredCursor, recoveredSelection
 )

 assertTrue(installed)
 assertSame(recoveredDocument, vmWithAutoSave.document.value)
 assertEquals(1L, vmWithAutoSave.documentVersion.value)

 // markInstalled() 미호출 — savedVersion 이 documentVersion 을 따라가지 않아 dirty 로 남는다.
 // `T9 installDocument — markInstalled 후 dirty=false — 로드 직후 불필요 저장 0` 과 대칭인
 // 반대편 축이다 — 이 상태에서 flushNow (즉시 저장 시도)는 실제 저장을 발생시켜야 한다.
 // 복구 주입이 clean 판정돼 자동 저장 대상에서 탈락하는 회귀(복구본 재유실)를 이 오라클이 잡는다.
 vmWithAutoSave.autoSave.flushNow()

 coVerify(exactly = 1) { libraryRepository.saveDocument(any(), any(), any()) }
 }

 @Test
 fun `installRecoveredDocument — 동일 sourceKey 재호출은 no-op — 문서·documentVersion 무변경`() = runTest {
 val recoveredDocument = Document.createEmpty()
 val recoveredCursor = run {
 val firstPage = recoveredDocument.pages.first() as PermanentPage
 val firstParagraph = firstPage.flow.paragraphs.first()
 Cursor(firstParagraph.id, 0)
 }
 val recoveredSelection = Selection.collapsed(recoveredCursor)

 val installed = viewModel.installRecoveredDocument(
 "source-A", recoveredDocument, recoveredCursor, recoveredSelection
 )
 assertTrue(installed)
 assertSame(recoveredDocument, viewModel.document.value)
 assertEquals(1L, viewModel.documentVersion.value)

 // Activity 재생성 재현 — 같은 sourceKey 로 재호출해도 세션 상태(문서·documentVersion)를
 // 되감지 않아야 한다 — installDocument 와 동일한 되감기 차단 축을 공유한다.
 val anotherRecoveredDocument = Document.createEmpty()
 val reinstalled = viewModel.installRecoveredDocument(
 "source-A", anotherRecoveredDocument, recoveredCursor, recoveredSelection
 )

 assertFalse(reinstalled)
 assertSame("no-op 은 기존 설치 문서를 보존해야 한다", recoveredDocument, viewModel.document.value)
 assertEquals("no-op 은 documentVersion 을 증가시키지 않아야 한다", 1L, viewModel.documentVersion.value)
 // P60 — installRecoveredDocument 도 재바인딩하지 않는다(재바인딩은 adoptRelayout 전용).
 // setUp 의 justRun 이 모든 호출을 무동작으로 받아들이므로 이 부정 계약은
 // verify(exactly=0) 없이는 값으로 고정되지 않는다.
 verify(exactly = 0) { editorEngine.rebindLayoutEngine(any()) }
 }

 @Test
 fun `installRecoveredDocument 후 installDocument 동일 sourceKey 는 no-op — 세션 복구본이 표준 로드로 덮이지 않는다`() = runTest {
 val recoveredDocument = Document.createEmpty()
 val recoveredCursor = run {
 val firstPage = recoveredDocument.pages.first() as PermanentPage
 val firstParagraph = firstPage.flow.paragraphs.first()
 Cursor(firstParagraph.id, 0)
 }
 val recoveredSelection = Selection.collapsed(recoveredCursor)

 val installed = viewModel.installRecoveredDocument(
 "item", recoveredDocument, recoveredCursor, recoveredSelection
 )
 assertTrue(installed)
 assertSame(recoveredDocument, viewModel.document.value)
 assertEquals(1L, viewModel.documentVersion.value)

 // Activity 재생성 재현 — host 가 표준 경로로 디스크 구 상태를 재주입한다. 두 진입로가
 // installedSourceKey 를 공유하지 않으면(전용 키 필드 회귀) 이 재주입이 통과해 세션 복구본이
 // 디스크본으로 덮인다(R7/R12 유실).
 val diskDocument = Document.createEmpty()
 val reinstalled = viewModel.installDocument("item", diskDocument, recoveredCursor, recoveredSelection)

 assertFalse("복구 진입로와 표준 진입로는 동일 멱등 가드를 공유해야 한다", reinstalled)
 assertSame("no-op 은 세션 복구본을 보존해야 한다", recoveredDocument, viewModel.document.value)
 assertEquals("no-op 은 documentVersion 을 증가시키지 않아야 한다", 1L, viewModel.documentVersion.value)
 }

 @Test
 fun `installDocument 후 installRecoveredDocument 동일 sourceKey 는 no-op — 역방향 교차 진입로`() = runTest {
 val docA = Document.createEmpty()
 val cursorA = run {
 val firstPage = docA.pages.first() as PermanentPage
 val firstParagraph = firstPage.flow.paragraphs.first()
 Cursor(firstParagraph.id, 0)
 }
 val selectionA = Selection.collapsed(cursorA)

 assertTrue(viewModel.installDocument("item", docA, cursorA, selectionA))
 assertSame(docA, viewModel.document.value)
 assertEquals(1L, viewModel.documentVersion.value)

 val recoveredDocument = Document.createEmpty()
 val reinstalled = viewModel.installRecoveredDocument("item", recoveredDocument, cursorA, selectionA)

 assertFalse("역방향도 동일 멱등 가드를 공유해야 한다", reinstalled)
 assertSame("no-op 은 기존 설치 문서를 보존해야 한다", docA, viewModel.document.value)
 assertEquals("no-op 은 documentVersion 을 증가시키지 않아야 한다", 1L, viewModel.documentVersion.value)
 }

 // ========================================
 // XL-1 — adoptRelayout (D2, Activity 재생성 재-layout 채택)
 // ========================================

 @Test
 fun `XL-1 adoptRelayout — chain 형상 불변 재-layout 에서 document·documentVersion 전이 + cursor·selection 불변`() = runTest {
 // cursor 가 가리키는 문단을 보유한 PermanentPage — 재-layout 후에도 id·flow 가 보존된다
 // (layoutDocument 는 PermanentPage id·flow 를 보존).
 val paragraph = Paragraph(
 id = ParagraphId.generate(),
 format = ParagraphFormat(),
 runs = listOf(Run(id = RunId.generate(), text = "Hello", format = TextFormat()))
 )
 val permanentPage = PermanentPage(
 id = PageId.generate(),
 pageSettings = PageSettings.DEFAULT,
 overlays = emptyList(),
 flow = TextFlow(paragraphs = listOf(paragraph)),
 ephemeralPageIds = emptyList()
 )
 val oldDocument = Document(id = DocumentId.generate(), pages = listOf(permanentPage), metadata = null)
 val oldCursor = Cursor(paragraphId = paragraph.id, charOffset = 3)
 viewModel.setDocument(oldDocument, oldCursor, Selection.collapsed(oldCursor))
 assertEquals(1L, viewModel.documentVersion.value)

 // 재-layout 산출 — 같은 PermanentPage id·paragraph id 를 보유한 신규 Document 인스턴스
 // (density 재생성이 chain 을 바꾸지 않는 규모).
 val relaidDocument = Document(id = oldDocument.id, pages = listOf(permanentPage), metadata = null)

 viewModel.adoptRelayout(relaidDocument, layoutEngine)

 // ⑴ document.value 교체 + documentVersion 증가 (dirty 전이)
 assertSame(relaidDocument, viewModel.document.value)
 assertEquals(2L, viewModel.documentVersion.value)
 // ⑵ cursor 는 (paragraphId, charOffset) 그대로 — 채택이 좌표를 건드리지 않는다
 assertEquals(Cursor(paragraphId = paragraph.id, charOffset = 3), viewModel.cursor.value)
 // ⑶ selection.cursor == 그 cursor — collapsed 유지
 assertEquals(Selection.collapsed(viewModel.cursor.value), viewModel.selection.value)
 }

 @Test
 fun `XL-1 adoptRelayout — chain 형상이 통째로 재구성돼도 cursor·selection 은 불변 — 재정착 부작용 0`() = runTest {
 // cursor 가 놓인 문단이 EphemeralPage(자식 chain)에 표시되던 상태에서, density 변경
 // 재생성으로 chain 형상이 바뀌어 그 EphemeralPage 자체가 신규 문서에서 소멸한 시나리오.
 // cursor 는 페이지 정체를 보유하지 않으므로(ADR-0037) 채택은 좌표를 건드릴 이유가 없다 —
 // 페이지 파생 재정착이 다시 끼어들면 이 오라클이 잡는다.
 val ownedParagraph = Paragraph(
 id = ParagraphId.generate(),
 format = ParagraphFormat(),
 runs = listOf(Run(id = RunId.generate(), text = "World", format = TextFormat()))
 )
 val vanishedEphemeralId = PageId.generate()
 val permanentPageWithChild = PermanentPage(
 id = PageId.generate(),
 pageSettings = PageSettings.DEFAULT,
 overlays = emptyList(),
 flow = TextFlow(paragraphs = listOf(ownedParagraph)),
 ephemeralPageIds = listOf(vanishedEphemeralId)
 )
 val oldEphemeralPage = EphemeralPage(
 id = vanishedEphemeralId,
 pageSettings = PageSettings.DEFAULT,
 overlays = emptyList(),
 flowRange = FlowRange(startParaIndex = 0, startCharInPara = 0, endParaIndex = 0, endCharInPara = 5)
 )
 val oldDocument = Document(
 id = DocumentId.generate(),
 pages = listOf(permanentPageWithChild, oldEphemeralPage),
 metadata = null
 )
 val oldCursor = Cursor(paragraphId = ownedParagraph.id, charOffset = 2)
 viewModel.setDocument(oldDocument, oldCursor, Selection.collapsed(oldCursor))

 // 재-layout 산출 — 같은 PermanentPage id·paragraph id 는 보존되나, 자식 chain 이 통째로
 // 재구성되어(이 케이스는 0개로 축소) vanishedEphemeralId 자체가 더 이상 존재하지 않는다.
 val relaidPermanentPage = PermanentPage(
 id = permanentPageWithChild.id,
 pageSettings = PageSettings.DEFAULT,
 overlays = emptyList(),
 flow = TextFlow(paragraphs = listOf(ownedParagraph)),
 ephemeralPageIds = emptyList()
 )
 val relaidDocument = Document(id = oldDocument.id, pages = listOf(relaidPermanentPage), metadata = null)

 viewModel.adoptRelayout(relaidDocument, layoutEngine)

 // ⑴ 신규 문서에 vanishedEphemeralId 가 실제로 없음을 먼저 봉인한다 — 이게 깨지면
 // 아래 불변 단언이 "형상이 안 바뀐" 케이스를 재확인하는 공허한 가드로 전락한다.
 assertTrue(relaidDocument.pages.none { it.id == vanishedEphemeralId })
 // ⑵ chain 소멸에도 cursor 는 paragraphId·charOffset 그대로
 assertEquals(Cursor(paragraphId = ownedParagraph.id, charOffset = 2), viewModel.cursor.value)
 // ⑶ selection.cursor == 그 cursor (collapsed 유지 — setDocument 위임 결선의 봉인)
 assertEquals(Selection.collapsed(viewModel.cursor.value), viewModel.selection.value)
 }

 @Test
 fun `XL-1 adoptRelayout — markInstalled 이후 채택은 documentVersion 을 dirty 로 민다 — flushNow 시 실제 저장 발생`() = runTest {
 val libraryRepository = mockk<LibraryRepository>(relaxed = true)
 val vmWithAutoSave = EditorViewModel(
 editorEngine = editorEngine,
 initialDocument = initialDocument,
 autoSaveDeps = AutoSaveDeps(
 itemId = "item-with-autosave",
 libraryRepository = libraryRepository,
 saveFailureStore = NoOpSaveFailureStore,
 recoverySnapshotStore = NoOpRecoverySnapshotStore,
 logger = NoOpLogger,
 ),
 initialBodies = TestBodies.store,
 )

 val loadedDocument = Document.createEmpty()
 val loadedCursor = run {
 val firstPage = loadedDocument.pages.first() as PermanentPage
 val firstParagraph = firstPage.flow.paragraphs.first()
 Cursor(firstParagraph.id, 0)
 }
 val loadedSelection = Selection.collapsed(loadedCursor)
 vmWithAutoSave.installDocument("item-with-autosave", loadedDocument, loadedCursor, loadedSelection)

 // installDocument 의 markInstalled() 로 dirty=false 인 상태에서 adoptRelayout 을 채택한다 —
 // T9(:491-520) 과 대칭인 반대편 축: markInstalled() 가 잘못 추가되는 회귀(정규화 chain 이
 // 영영 미영속되는 실패 모드)를 이 오라클이 잡는다.
 val relaidDocument = Document(id = loadedDocument.id, pages = loadedDocument.pages, metadata = null)
 vmWithAutoSave.adoptRelayout(relaidDocument, layoutEngine)

 vmWithAutoSave.autoSave.flushNow()

 coVerify(exactly = 1) { libraryRepository.saveDocument(any(), any(), any()) }
 }

 @Test
 fun `T-12d adoptRelayout — rebindLayoutEngine 이 setDocument 안 canUndo sampling 보다 먼저 호출된다`() = runTest {
 val paragraph = Paragraph(
 id = ParagraphId.generate(),
 format = ParagraphFormat(),
 runs = listOf(Run(id = RunId.generate(), text = "Order", format = TextFormat()))
 )
 val permanentPage = PermanentPage(
 id = PageId.generate(),
 pageSettings = PageSettings.DEFAULT,
 overlays = emptyList(),
 flow = TextFlow(paragraphs = listOf(paragraph)),
 ephemeralPageIds = emptyList()
 )
 val relaidDocument = Document(id = DocumentId.generate(), pages = listOf(permanentPage), metadata = null)

 viewModel.adoptRelayout(relaidDocument, layoutEngine)

 // 순서 구조(P46) — rebindLayoutEngine 호출이 setDocument 내부의 canUndo sampling 보다
 // 먼저 관측된다. rebindLayoutEngine 이 뒤로 밀리면 setDocument 가 촉발하는
 // isCurrentPageContentEmpty combine 재개(Main.immediate) 가 구세대 편집 엔진 ×
 // 신세대 각인 문서를 한 번 보는 창이 생긴다.
 // _document.value 대입과의 선후(combine 재개 트리거 자체와의 관계)는 이 값 오라클이 아니라
 // adoptRelayout 본문 배치(T-12e ⑵ 소스 게이트)가 소유한다.
 verifyOrder {
 editorEngine.rebindLayoutEngine(layoutEngine)
 editorEngine.canUndo
 }
 assertSame(relaidDocument, viewModel.document.value)
 assertEquals(1L, viewModel.documentVersion.value)
 assertEquals(initialCursor, viewModel.cursor.value)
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
 // pendingFormat — collapsed-selection 서식 토글 (T-V1 ~ T-V9)
 //
 // DOCUNOTE-171 Stage 2: Pending Format StateFlow + dispatch 로직.
 // ========================================

 /**
 * T-V1: collapsed ApplyTextFormat dispatch → pendingFormat 설정.
 *
 * EditorEngine 이 collapsed selection 에 대해 NoOp 반환 → ViewModel 이
 * pendingFormat 에 patch 저장.
 */
 @Test
 fun `T-V1 collapsed ApplyTextFormat — pendingFormat 설정`() = runTest {
 val patch = TextFormatPatch(bold = true)
 val command = EditorCommand.ApplyTextFormat(patch)

 every { editorEngine.execute(any(), any(), any(), command) } returns
 EditorResult(
 document = initialDocument,
 cursor = initialCursor,
 selection = initialSelection,
 outcome = ExecutionOutcome.NoOp("ApplyTextFormat with collapsed selection (cursor.format pending)")
 )

 viewModel.dispatch(command)

 assertEquals(patch, viewModel.pendingFormat.value)
 // Document 무변동
 assertSame(initialDocument, viewModel.document.value)
 assertEquals(0L, viewModel.documentVersion.value)
 }

 /**
 * T-V2: collapsed ApplyTextFormat 2회 연속 (Bold → Italic) → pending 누적.
 *
 * mergePendingFormat 정합: 첫 Bold patch + 두 번째 Italic patch → 누적
 * TextFormatPatch(bold=true, italic=true).
 */
 @Test
 fun `T-V2 collapsed ApplyTextFormat 2회 연속 — pending 누적`() = runTest {
 val boldPatch = TextFormatPatch(bold = true)
 val italicPatch = TextFormatPatch(italic = true)

 every { editorEngine.execute(any(), any(), any(), any()) } returns
 EditorResult(
 document = initialDocument,
 cursor = initialCursor,
 selection = initialSelection,
 outcome = ExecutionOutcome.NoOp("ApplyTextFormat with collapsed selection (cursor.format pending)")
 )

 viewModel.dispatch(EditorCommand.ApplyTextFormat(boldPatch))
 assertEquals(boldPatch, viewModel.pendingFormat.value)

 viewModel.dispatch(EditorCommand.ApplyTextFormat(italicPatch))
 assertEquals(
 TextFormatPatch(bold = true, italic = true),
 viewModel.pendingFormat.value
 )
 }

 /**
 * T-V3: collapsed ApplyTextFormat → InsertText dispatch → pending 소비.
 *
 * pending (bold=true) 설정 후 InsertText("a") dispatch 시:
 * 1. consumePendingFormat() 호출 → overrideFormat 생성
 * 2. EditorEngine.execute 에 변환된 InsertText(text="a", overrideFormat=TextFormat(bold=true)) 전달
 * 3. pendingFormat = null (소비 완료)
 */
 @Test
 fun `T-V3 collapsed ApplyTextFormat → InsertText — pending 소비`() = runTest {
 val patch = TextFormatPatch(bold = true)

 // 1단계: collapsed ApplyTextFormat → pendingFormat 설정
 every { editorEngine.execute(any(), any(), any(), any<EditorCommand.ApplyTextFormat>()) } returns
 EditorResult(
 document = initialDocument,
 cursor = initialCursor,
 selection = initialSelection,
 outcome = ExecutionOutcome.NoOp("ApplyTextFormat with collapsed selection (cursor.format pending)")
 )

 viewModel.dispatch(EditorCommand.ApplyTextFormat(patch))
 assertNotNull(viewModel.pendingFormat.value)

 // 2단계: InsertText → pending 소비
 val newDocument = Document.createEmpty()
 val commandSlot = slot<EditorCommand>()

 every { editorEngine.execute(any(), any(), any(), capture(commandSlot)) } returns
 EditorResult(
 document = newDocument,
 cursor = initialCursor.copy(charOffset = 1),
 selection = Selection.collapsed(initialCursor.copy(charOffset = 1)),
 outcome = ExecutionOutcome.Success
 )

 viewModel.dispatch(EditorCommand.InsertText("a"))

 // pending 소비됨
 assertNull(viewModel.pendingFormat.value)

 // EditorEngine 에 전달된 command 검증: overrideFormat 이 non-null
 val capturedCommand = commandSlot.captured
 assert(capturedCommand is EditorCommand.InsertText) {
 "Expected InsertText, got $capturedCommand"
 }
 val insertCommand = capturedCommand as EditorCommand.InsertText
 assertEquals("a", insertCommand.text)
 assertNotNull(insertCommand.overrideFormat)
 assertEquals(true, insertCommand.overrideFormat?.bold)
 }

 /**
 * T-V4: collapsed ApplyTextFormat → MoveCursor dispatch → pending 해제.
 *
 * shouldClearPendingFormat(MoveCursor) = true → pendingFormat null 해제.
 */
 @Test
 fun `T-V4 collapsed ApplyTextFormat → MoveCursor — pending 해제`() = runTest {
 val patch = TextFormatPatch(bold = true)

 // pendingFormat 설정
 every { editorEngine.execute(any(), any(), any(), any<EditorCommand.ApplyTextFormat>()) } returns
 EditorResult(
 document = initialDocument,
 cursor = initialCursor,
 selection = initialSelection,
 outcome = ExecutionOutcome.NoOp("ApplyTextFormat with collapsed selection (cursor.format pending)")
 )
 viewModel.dispatch(EditorCommand.ApplyTextFormat(patch))
 assertNotNull(viewModel.pendingFormat.value)

 // MoveCursor → pending 해제
 val moveCommand = EditorCommand.MoveCursor(
 CursorTarget.Direction(MoveDirection.Right, MoveGranularity.Character)
 )
 every { editorEngine.execute(any(), any(), any(), moveCommand) } returns
 EditorResult(
 document = initialDocument,
 cursor = initialCursor.copy(charOffset = 1),
 selection = Selection.collapsed(initialCursor.copy(charOffset = 1)),
 outcome = ExecutionOutcome.Success
 )

 viewModel.dispatch(moveCommand)

 assertNull(viewModel.pendingFormat.value)
 }

 /**
 * T-V5: collapsed ApplyTextFormat → DeleteBackward dispatch → pending 해제.
 */
 @Test
 fun `T-V5 collapsed ApplyTextFormat → DeleteBackward — pending 해제`() = runTest {
 val patch = TextFormatPatch(bold = true)

 // pendingFormat 설정
 every { editorEngine.execute(any(), any(), any(), any<EditorCommand.ApplyTextFormat>()) } returns
 EditorResult(
 document = initialDocument,
 cursor = initialCursor,
 selection = initialSelection,
 outcome = ExecutionOutcome.NoOp("ApplyTextFormat with collapsed selection (cursor.format pending)")
 )
 viewModel.dispatch(EditorCommand.ApplyTextFormat(patch))
 assertNotNull(viewModel.pendingFormat.value)

 // DeleteBackward → pending 해제
 every { editorEngine.execute(any(), any(), any(), EditorCommand.DeleteBackward) } returns
 EditorResult(
 document = initialDocument,
 cursor = initialCursor,
 selection = initialSelection,
 outcome = ExecutionOutcome.BackspaceNoOp("first-char-of-permanent-page")
 )

 viewModel.dispatch(EditorCommand.DeleteBackward)

 assertNull(viewModel.pendingFormat.value)
 }

 /**
 * T-V6: collapsed ApplyTextFormat → Undo dispatch → pending 해제.
 */
 @Test
 fun `T-V6 collapsed ApplyTextFormat → Undo — pending 해제`() = runTest {
 val patch = TextFormatPatch(bold = true)

 // pendingFormat 설정
 every { editorEngine.execute(any(), any(), any(), any<EditorCommand.ApplyTextFormat>()) } returns
 EditorResult(
 document = initialDocument,
 cursor = initialCursor,
 selection = initialSelection,
 outcome = ExecutionOutcome.NoOp("ApplyTextFormat with collapsed selection (cursor.format pending)")
 )
 viewModel.dispatch(EditorCommand.ApplyTextFormat(patch))
 assertNotNull(viewModel.pendingFormat.value)

 // Undo → pending 해제
 every { editorEngine.execute(any(), any(), any(), EditorCommand.Undo) } returns
 EditorResult(
 document = initialDocument,
 cursor = initialCursor,
 selection = initialSelection,
 outcome = ExecutionOutcome.NoOp("UndoStack empty")
 )

 viewModel.undo()

 assertNull(viewModel.pendingFormat.value)
 }

 /**
 * T-V7: collapsed ApplyTextFormat → setDocument() → pending 해제.
 */
 @Test
 fun `T-V7 collapsed ApplyTextFormat → setDocument — pending 해제`() = runTest {
 val patch = TextFormatPatch(bold = true)

 // pendingFormat 설정
 every { editorEngine.execute(any(), any(), any(), any<EditorCommand.ApplyTextFormat>()) } returns
 EditorResult(
 document = initialDocument,
 cursor = initialCursor,
 selection = initialSelection,
 outcome = ExecutionOutcome.NoOp("ApplyTextFormat with collapsed selection (cursor.format pending)")
 )
 viewModel.dispatch(EditorCommand.ApplyTextFormat(patch))
 assertNotNull(viewModel.pendingFormat.value)

 // setDocument → pending 해제
 val newDocument = Document.createEmpty()
 val newCursor = run {
 val firstPage = newDocument.pages.first() as PermanentPage
 val firstParagraph = firstPage.flow.paragraphs.first()
 Cursor(firstParagraph.id, 0)
 }
 viewModel.setDocument(newDocument, newCursor, Selection.collapsed(newCursor))

 assertNull(viewModel.pendingFormat.value)
 }

 /**
 * T-V8: range ApplyTextFormat (selection 활성) → pendingFormat 미설정.
 *
 * selection 이 range (isCollapsed == false) 이고 EditorEngine 이 Success 반환 시
 * pendingFormat 이 설정되지 않아야 합니다.
 */
 @Test
 fun `T-V8 range ApplyTextFormat — pendingFormat 미설정`() = runTest {
 // range selection 설정
 val rangeSelection = Selection(
 anchor = initialCursor,
 focus = initialCursor.copy(charOffset = 5)
 )
 // selection 을 range 로 설정하기 위해 setDocument 사용
 viewModel.setDocument(initialDocument, initialCursor, rangeSelection)

 val newDocument = Document.createEmpty()
 val patch = TextFormatPatch(bold = true)
 val command = EditorCommand.ApplyTextFormat(patch)

 every { editorEngine.execute(any(), any(), any(), command) } returns
 EditorResult(
 document = newDocument,
 cursor = initialCursor,
 selection = rangeSelection,
 outcome = ExecutionOutcome.Success
 )

 viewModel.dispatch(command)

 // range 적용 → pendingFormat 미설정
 assertNull(viewModel.pendingFormat.value)
 }

 /**
 * T-V9: Bold 토글 → Bold 다시 토글 → pending 갱신 (bold=false 덮어쓰기).
 *
 * mergePendingFormat 에서 incoming.bold = false 가 existing.bold = true 를 덮어씁니다.
 */
 @Test
 fun `T-V9 Bold 토글 → Bold 다시 토글 — pending 갱신`() = runTest {
 every { editorEngine.execute(any(), any(), any(), any()) } returns
 EditorResult(
 document = initialDocument,
 cursor = initialCursor,
 selection = initialSelection,
 outcome = ExecutionOutcome.NoOp("ApplyTextFormat with collapsed selection (cursor.format pending)")
 )

 // 첫 Bold 토글
 viewModel.dispatch(EditorCommand.ApplyTextFormat(TextFormatPatch(bold = true)))
 assertEquals(TextFormatPatch(bold = true), viewModel.pendingFormat.value)

 // Bold 다시 토글 (해제)
 viewModel.dispatch(EditorCommand.ApplyTextFormat(TextFormatPatch(bold = false)))
 assertEquals(TextFormatPatch(bold = false), viewModel.pendingFormat.value)
 }

 /**
 * T-V10: collapsed ApplyTextFormat → RollbackToSnapshot → pending 보존.
 *
 * IME composing 흐름에서 RollbackToSnapshot 이 dispatch 되어도 pendingFormat 이
 * 보존되어야 합니다 (§2.5 IME composing 정합).
 */
 @Test
 fun `T-V10 collapsed ApplyTextFormat → RollbackToSnapshot — pending 보존`() = runTest {
 val patch = TextFormatPatch(bold = true)

 // pendingFormat 설정
 every { editorEngine.execute(any(), any(), any(), any<EditorCommand.ApplyTextFormat>()) } returns
 EditorResult(
 document = initialDocument,
 cursor = initialCursor,
 selection = initialSelection,
 outcome = ExecutionOutcome.NoOp("ApplyTextFormat with collapsed selection (cursor.format pending)")
 )
 viewModel.dispatch(EditorCommand.ApplyTextFormat(patch))
 assertNotNull(viewModel.pendingFormat.value)

 // RollbackToSnapshot → pending 보존
 val snapshot = DocumentSnapshot(
 document = initialDocument,
 cursor = initialCursor,
 selection = initialSelection
 )
 val rollbackCommand = EditorCommand.RollbackToSnapshot(snapshot)
 every { editorEngine.execute(any(), any(), any(), rollbackCommand) } returns
 EditorResult(
 document = initialDocument,
 cursor = initialCursor,
 selection = initialSelection,
 outcome = ExecutionOutcome.Success
 )

 viewModel.dispatch(rollbackCommand)

 // pending 보존됨
 assertEquals(patch, viewModel.pendingFormat.value)
 }

 /**
 * T-V11: pendingFormat 초기값은 null.
 */
 @Test
 fun `T-V11 pendingFormat 초기값 — null`() = runTest {
 assertNull(viewModel.pendingFormat.value)
 }

 /**
 * T-V12: InsertText 에 이미 overrideFormat 이 설정된 경우 → pending 소비 건너뜀.
 *
 * 호출자가 직접 overrideFormat 을 설정한 InsertText 는 pendingFormat 소비를
 * 건너뛰어야 합니다 (Phase 2 조건: command.overrideFormat == null).
 */
 @Test
 fun `T-V12 InsertText 에 이미 overrideFormat 설정 — pending 소비 안 함`() = runTest {
 val patch = TextFormatPatch(italic = true)

 // pendingFormat 설정
 every { editorEngine.execute(any(), any(), any(), any<EditorCommand.ApplyTextFormat>()) } returns
 EditorResult(
 document = initialDocument,
 cursor = initialCursor,
 selection = initialSelection,
 outcome = ExecutionOutcome.NoOp("ApplyTextFormat with collapsed selection (cursor.format pending)")
 )
 viewModel.dispatch(EditorCommand.ApplyTextFormat(patch))
 assertNotNull(viewModel.pendingFormat.value)

 // InsertText 에 이미 overrideFormat 이 설정된 경우
 val explicitFormat = TextFormat(bold = true)
 val commandWithOverride = EditorCommand.InsertText("a", overrideFormat = explicitFormat)
 val newDocument = Document.createEmpty()

 every { editorEngine.execute(any(), any(), any(), commandWithOverride) } returns
 EditorResult(
 document = newDocument,
 cursor = initialCursor.copy(charOffset = 1),
 selection = Selection.collapsed(initialCursor.copy(charOffset = 1)),
 outcome = ExecutionOutcome.Success
 )

 viewModel.dispatch(commandWithOverride)

 // pending 소비되지 않음 (overrideFormat 이 이미 설정되어 있으므로 Phase 2 조건 불만족).
 // shouldClearPendingFormat(InsertText) = false 이므로 Phase 4 에서도 해제 안 됨.
 assertNotNull(viewModel.pendingFormat.value)

 verify(exactly = 1) {
 editorEngine.execute(any(), any(), any(), commandWithOverride)
 }
 }

 /**
 * T47(a): resumesEditing=true 인 [EditorCommand.MoveCursor] 는 pendingFormat 을 해제하지
 * 않는다 — caret 없는 상태의 tap 은 이동이 아니라 배치다(참고: Editor spec §4.3.3.3). 기본값
 * (`resumesEditing = false`)의 해제 대조는 T-V4(`MoveCursor(target)` → pending null)가 그대로
 * 담당한다 — 대조 leg 를 신설하지 않고 인용한다.
 */
 @Test
 fun `T47(a) resumesEditing이 true인 MoveCursor는 pendingFormat을 보존한다`() = runTest {
 val patch = TextFormatPatch(bold = true)

 every { editorEngine.execute(any(), any(), any(), any<EditorCommand.ApplyTextFormat>()) } returns
 EditorResult(
 document = initialDocument,
 cursor = initialCursor,
 selection = initialSelection,
 outcome = ExecutionOutcome.NoOp("ApplyTextFormat with collapsed selection (cursor.format pending)")
 )
 viewModel.dispatch(EditorCommand.ApplyTextFormat(patch))
 assertNotNull(viewModel.pendingFormat.value)

 val resumeCommand = EditorCommand.MoveCursor(
 CursorTarget.Direction(MoveDirection.Right, MoveGranularity.Character),
 resumesEditing = true
 )
 every { editorEngine.execute(any(), any(), any(), resumeCommand) } returns
 EditorResult(
 document = initialDocument,
 cursor = initialCursor.copy(charOffset = 1),
 selection = Selection.collapsed(initialCursor.copy(charOffset = 1)),
 outcome = ExecutionOutcome.Success
 )

 viewModel.dispatch(resumeCommand)

 assertNotNull(viewModel.pendingFormat.value)
 assertEquals(patch, viewModel.pendingFormat.value)
 }

 /**
 * T47(c): [injectGoalX] 는 `command.copy(target = …)` 형이라 [EditorCommand.MoveCursor] 의
 * `resumesEditing` 필드를 유실하지 않는다 — 재구성 형(`EditorCommand.MoveCursor(it.copy(…))`)은
 * 명령 필드가 늘 때마다 유실 경로를 만든다(순수 함수 단위 검증, mock 불요).
 */
 @Test
 fun `T47(c) injectGoalX는 MoveCursor의 resumesEditing 필드를 유실하지 않는다`() {
 val command = EditorCommand.MoveCursor(
 CursorTarget.Direction(MoveDirection.Up, MoveGranularity.Line),
 resumesEditing = true
 )

 val result = injectGoalX(command, 42L)

 assertTrue("Expected MoveCursor, got $result", result is EditorCommand.MoveCursor)
 val moveResult = result as EditorCommand.MoveCursor
 assertEquals(true, moveResult.resumesEditing)
 assertEquals(42L, (moveResult.target as CursorTarget.Direction).goalXInContent)
 }

 /** T47(c) — [EditorCommand.ExtendSelection] 동형. */
 @Test
 fun `T47(c) injectGoalX는 ExtendSelection에도 copy 형으로 동형 적용된다`() {
 val command = EditorCommand.ExtendSelection(
 CursorTarget.Direction(MoveDirection.Up, MoveGranularity.Line)
 )

 val result = injectGoalX(command, 42L)

 assertTrue("Expected ExtendSelection, got $result", result is EditorCommand.ExtendSelection)
 val extendResult = result as EditorCommand.ExtendSelection
 assertEquals(42L, (extendResult.target as CursorTarget.Direction).goalXInContent)
 }

 // ========================================
 // pendingFormat — Enter 생존 (T-V13 ~ T-V15)
 //
 // DOCUNOTE-230 D2=B: shouldClearPendingFormat 의 해제 목록에서 InsertParagraphBreak 을
 // 제외해, collapsed 토글 의도가 Enter(같은 flow 안의 문단 분할 — 문맥 이탈이 아님, ADR-0042)를
 // 넘어 overlay 로 생존한다. MoveCursor 등 문맥 이탈 command 의 해제는 그대로 유지한다.
 // ========================================

 /**
 * T-V13: collapsed ApplyTextFormat(bold) → InsertParagraphBreak → pendingFormat non-null 유지.
 */
 @Test
 fun `T-V13 collapsed ApplyTextFormat → InsertParagraphBreak — pendingFormat non-null 유지`() = runTest {
 val patch = TextFormatPatch(bold = true)

 every { editorEngine.execute(any(), any(), any(), any<EditorCommand.ApplyTextFormat>()) } returns
 EditorResult(
 document = initialDocument,
 cursor = initialCursor,
 selection = initialSelection,
 outcome = ExecutionOutcome.NoOp("ApplyTextFormat with collapsed selection (cursor.format pending)")
 )
 viewModel.dispatch(EditorCommand.ApplyTextFormat(patch))
 assertNotNull(viewModel.pendingFormat.value)

 val cursorAfterEnter = initialCursor.copy(charOffset = 0)
 every { editorEngine.execute(any(), any(), any(), EditorCommand.InsertParagraphBreak) } returns
 EditorResult(
 document = initialDocument,
 cursor = cursorAfterEnter,
 selection = Selection.collapsed(cursorAfterEnter),
 outcome = ExecutionOutcome.Success
 )

 viewModel.dispatch(EditorCommand.InsertParagraphBreak)

 assertEquals(
 "Enter 는 같은 flow 안의 문단 분할 — 문맥 이탈이 아니므로 pendingFormat 이 생존해야 한다 (D2=B)",
 patch,
 viewModel.pendingFormat.value
 )
 }

 /**
 * T-V14: 위 연장 — 이후 InsertText 시 dispatch 된 [EditorCommand.InsertText.overrideFormat] 을
 * capture 하여 전 필드 리터럴로 단정.
 *
 * "새 Run 이 bold" 만 단정하면 carrier 승계가 전혀 없어도 성립할 수 있으므로 (base 가
 * 폴백값이어도 patch 의 bold=true 는 overlay 된다), 초기 문서의 직전 Run 을 비기본값
 * (fontFamily=SERIF, fontSize=96 half-points, color 비검정)으로 두고 bold 만 토글해 patch
 * overlay 의 **base 승계**를 관측한다 — overrideFormat 전체가 "직전 Run 리터럴 + bold=true"
 * 와 정확히 일치해야 한다.
 */
 @Test
 fun `T-V14 collapsed ApplyTextFormat → InsertParagraphBreak → InsertText — overrideFormat base 승계 리터럴`() = runTest {
 val patch = TextFormatPatch(bold = true)
 val precedingFormat = TextFormat(
 fontFamily = FontFamily.SERIF,
 fontSize = 96,
 bold = false,
 italic = false,
 underline = false,
 strikethrough = false,
 color = 0xFF224466.toInt()
 )

 every { editorEngine.execute(any(), any(), any(), any<EditorCommand.ApplyTextFormat>()) } returns
 EditorResult(
 document = initialDocument,
 cursor = initialCursor,
 selection = initialSelection,
 outcome = ExecutionOutcome.NoOp("ApplyTextFormat with collapsed selection (cursor.format pending)")
 )
 viewModel.dispatch(EditorCommand.ApplyTextFormat(patch))
 assertNotNull(viewModel.pendingFormat.value)

 // Enter 이후 상태 — zero-length carrier Run 을 보유한 새 문단으로 착지 (실 Enter 직후의
 // 실제 형상 — D1 이 시드하는 carrier 는 항상 빈 Run 이고 커서는 그 문단 offset 0 에 있다.
 // 도메인 carrier 산출 자체의 검증은
 // [com.starpiece.docunote.domain.editor.EditorEngineImplFormatInheritanceTest] /
 // EditorViewModelRealEngineFormatInheritanceTest 소관 — 본 파일은 mockk 로 엔진을
 // 격리하므로 그 산출물 형상을 결과로 주입해 VM 의 consumePendingFormat base 승계
 // 로직만 관측한다).
 val paragraphId = ParagraphId("t-v14-carrier-paragraph")
 val runId = RunId("t-v14-carrier-run")
 val carrierParagraph = Paragraph(
 id = paragraphId,
 format = ParagraphFormat(),
 runs = listOf(Run(id = runId, text = "", format = precedingFormat))
 )
 val page = PermanentPage(
 id = PageId("t-v14-page"),
 pageSettings = PageSettings(),
 overlays = emptyList(),
 flow = TextFlow(paragraphs = listOf(carrierParagraph)),
 ephemeralPageIds = emptyList()
 )
 val documentAfterEnter = Document(
 id = DocumentId.generate(),
 pages = listOf(page),
 metadata = null
 )
 val cursorAfterEnter = Cursor(paragraphId, 0)

 every { editorEngine.execute(any(), any(), any(), EditorCommand.InsertParagraphBreak) } returns
 EditorResult(
 document = documentAfterEnter,
 cursor = cursorAfterEnter,
 selection = Selection.collapsed(cursorAfterEnter),
 outcome = ExecutionOutcome.Success
 )
 viewModel.dispatch(EditorCommand.InsertParagraphBreak)

 val commandSlot = slot<EditorCommand>()
 every { editorEngine.execute(any(), any(), any(), capture(commandSlot)) } returns
 EditorResult(
 document = documentAfterEnter,
 cursor = cursorAfterEnter.copy(charOffset = 1),
 selection = Selection.collapsed(cursorAfterEnter.copy(charOffset = 1)),
 outcome = ExecutionOutcome.Success
 )

 viewModel.dispatch(EditorCommand.InsertText("x"))

 val capturedCommand = commandSlot.captured
 assert(capturedCommand is EditorCommand.InsertText) {
 "Expected InsertText, got $capturedCommand"
 }
 val insertCommand = capturedCommand as EditorCommand.InsertText
 val expectedOverride = precedingFormat.copy(bold = true)
 assertEquals(
 "overrideFormat 은 직전 Run 서식 base 위에 bold patch 를 overlay 한 전체 리터럴과 일치해야 한다",
 expectedOverride,
 insertCommand.overrideFormat
 )
 }

 /**
 * T-V15: ApplyTextFormat → InsertParagraphBreak → MoveCursor → pendingFormat null.
 *
 * Enter 생존이 sticky 화하지 않음을 봉인 (D2 경계) — 문맥 이탈 command(MoveCursor)의 해제
 * 정책은 InsertParagraphBreak 제외와 무관하게 그대로 유지된다.
 */
 @Test
 fun `T-V15 ApplyTextFormat → InsertParagraphBreak → MoveCursor — pendingFormat null (D2 경계)`() = runTest {
 val patch = TextFormatPatch(bold = true)

 every { editorEngine.execute(any(), any(), any(), any<EditorCommand.ApplyTextFormat>()) } returns
 EditorResult(
 document = initialDocument,
 cursor = initialCursor,
 selection = initialSelection,
 outcome = ExecutionOutcome.NoOp("ApplyTextFormat with collapsed selection (cursor.format pending)")
 )
 viewModel.dispatch(EditorCommand.ApplyTextFormat(patch))
 assertNotNull(viewModel.pendingFormat.value)

 val cursorAfterEnter = initialCursor.copy(charOffset = 0)
 every { editorEngine.execute(any(), any(), any(), EditorCommand.InsertParagraphBreak) } returns
 EditorResult(
 document = initialDocument,
 cursor = cursorAfterEnter,
 selection = Selection.collapsed(cursorAfterEnter),
 outcome = ExecutionOutcome.Success
 )
 viewModel.dispatch(EditorCommand.InsertParagraphBreak)

 assertNotNull(
 "Enter 는 pendingFormat 을 해제하지 않는다 (D2=B)",
 viewModel.pendingFormat.value
 )

 val moveCommand = EditorCommand.MoveCursor(
 CursorTarget.Direction(MoveDirection.Right, MoveGranularity.Character)
 )
 every { editorEngine.execute(any(), any(), any(), moveCommand) } returns
 EditorResult(
 document = initialDocument,
 cursor = cursorAfterEnter.copy(charOffset = 1),
 selection = Selection.collapsed(cursorAfterEnter.copy(charOffset = 1)),
 outcome = ExecutionOutcome.Success
 )
 viewModel.dispatch(moveCommand)

 assertNull(
 "MoveCursor 는 문맥 이탈 — pendingFormat 해제 정책이 그대로 유지되어야 한다 (D2 경계)",
 viewModel.pendingFormat.value
 )
 }

 // ========================================
 // notifyComposingStateChanged — IME composing group 연동 (T-C1 ~ T-C4)
 // ========================================

 /**
 * T-C1: notifyComposingStateChanged(true) → beginUndoGroup 호출.
 *
 * composing 진입 시 EditorEngine.beginUndoGroup 이 정확히 1 회 호출되어야 합니다.
 */
 @Test
 fun `T-C1 notifyComposingStateChanged true — beginUndoGroup 호출`() = runTest {
 every { editorEngine.isUndoGroupActive } returns false
 every { editorEngine.beginUndoGroup() } returns Unit

 viewModel.notifyComposingStateChanged(true)

 verify(exactly = 1) { editorEngine.beginUndoGroup() }
 verify(exactly = 0) { editorEngine.commitUndoGroup() }
 }

 /**
 * T-C2: notifyComposingStateChanged(false) → commitUndoGroup 호출.
 *
 * composing 종료 시 (group active 상태에서) EditorEngine.commitUndoGroup 이
 * 정확히 1 회 호출되어야 합니다.
 */
 @Test
 fun `T-C2 notifyComposingStateChanged false — commitUndoGroup 호출`() = runTest {
 every { editorEngine.isUndoGroupActive } returns true
 every { editorEngine.commitUndoGroup() } returns Unit

 viewModel.notifyComposingStateChanged(false)

 verify(exactly = 1) { editorEngine.commitUndoGroup() }
 verify(exactly = 0) { editorEngine.beginUndoGroup() }
 }

 /**
 * T-C3: 이미 composing 중 (group active) → notifyComposingStateChanged(true) → 중복 beginGroup 무시.
 *
 * isUndoGroupActive 가 true 인 상태에서 isComposing = true 호출 → beginUndoGroup 0 회 호출
 * (방어적 설계 — 중복 group 시작 방지).
 */
 @Test
 fun `T-C3 이미 composing 중 — notifyComposingStateChanged true — 중복 beginGroup 무시`() = runTest {
 every { editorEngine.isUndoGroupActive } returns true

 viewModel.notifyComposingStateChanged(true)

 verify(exactly = 0) { editorEngine.beginUndoGroup() }
 verify(exactly = 0) { editorEngine.commitUndoGroup() }
 }

 /**
 * T-C4: composing 미활성 시 notifyComposingStateChanged(false) → commitGroup 무시.
 *
 * isUndoGroupActive 가 false 인 상태에서 isComposing = false 호출 → commitUndoGroup 0 회 호출
 * (방어적 설계 — 빈 group commit 방지).
 */
 @Test
 fun `T-C4 composing 미활성 — notifyComposingStateChanged false — commitGroup 무시`() = runTest {
 every { editorEngine.isUndoGroupActive } returns false

 viewModel.notifyComposingStateChanged(false)

 verify(exactly = 0) { editorEngine.beginUndoGroup() }
 verify(exactly = 0) { editorEngine.commitUndoGroup() }
 }

 // ========================================
 // cancelComposing — IME composing 취소 (T-C5 ~ T-C6)
 // ========================================

 /**
 * T-C5: cancelComposing() — snapshot 반환 시 RollbackToSnapshot dispatch.
 *
 * cancelUndoGroup() 이 composing 시작 직전 snapshot 을 반환하면, 해당 snapshot 으로
 * RollbackToSnapshot 이 정확히 1 회 dispatch 되어 EditorEngine.execute 에 전달되어야 합니다.
 */
 @Test
 fun `T-C5 cancelComposing — snapshot 반환 시 RollbackToSnapshot dispatch`() = runTest {
 val snapshot = DocumentSnapshot(
 document = initialDocument,
 cursor = initialCursor,
 selection = initialSelection
 )
 val rollbackCommand = EditorCommand.RollbackToSnapshot(snapshot)

 every { editorEngine.cancelUndoGroup() } returns snapshot
 every { editorEngine.execute(any(), any(), any(), rollbackCommand) } returns
 EditorResult(
 document = initialDocument,
 cursor = initialCursor,
 selection = initialSelection,
 outcome = ExecutionOutcome.Success
 )

 viewModel.cancelComposing()

 verify(exactly = 1) { editorEngine.cancelUndoGroup() }
 verify(exactly = 1) {
 editorEngine.execute(any(), any(), any(), rollbackCommand)
 }
 }

 /**
 * T-C6: cancelComposing() — group 비활성 (null 반환) 시 no-op.
 *
 * cancelUndoGroup() 이 null 을 반환하면 (composing group 비활성) RollbackToSnapshot 이
 * dispatch 되지 않아야 합니다 (EditorEngine.execute 호출 0 — 안전 no-op).
 */
 @Test
 fun `T-C6 cancelComposing — group 비활성 null 반환 시 no-op`() = runTest {
 every { editorEngine.cancelUndoGroup() } returns null

 viewModel.cancelComposing()

 verify(exactly = 1) { editorEngine.cancelUndoGroup() }
 verify(exactly = 0) { editorEngine.execute(any(), any(), any(), any()) }
 }

 // ========================================
 // 가용 상태 sampling 호출 검증 (R3 — group commit 우회 포함)
 //
 // applyResult / notifyComposingStateChanged(group commit) / setDocument 직후
 // editorEngine.canUndo / canRedo 가 정확히 재조회됨을 verify 로 입증한다. 진실한 boundary
 // 천이(false↔true)는 실 스택 백킹의 EditorViewModelUndoAvailabilityTest 소관 — 본 절은
 // sampling 도달성만 검증한다 (정적 stub false-green 차단).
 // ========================================

 /**
 * S2-1: dispatch 결과 적용 (applyResult) 직후 canUndo / canRedo 재조회.
 *
 * 일반 mutation dispatch 1 회 → applyResult 1 회 → sampleUndoAvailability 1 회 →
 * editorEngine.canUndo / canRedo 각 1 회 접근.
 */
 @Test
 fun `S2-1 applyResult — canUndo canRedo 재조회 (정확히 1회)`() = runTest {
 val newDocument = Document.createEmpty()
 val command = EditorCommand.InsertText("a")

 every { editorEngine.execute(any(), any(), any(), command) } returns
 EditorResult(newDocument, initialCursor, initialSelection, ExecutionOutcome.Success)

 viewModel.dispatch(command)

 verify(exactly = 1) { editorEngine.canUndo }
 verify(exactly = 1) { editorEngine.canRedo }
 }

 /**
 * S2-2 (R3 핵심): composing group commit 직후 canUndo / canRedo 재조회.
 *
 * notifyComposingStateChanged(false) 의 commitUndoGroup 은 dispatch / applyResult 를
 * 우회하면서 undoDeque 를 push 한다. 따라서 본 지점이 sampling 의 전용 지점이며,
 * commitUndoGroup 1 회 + canUndo / canRedo 각 1 회 접근을 검증한다.
 */
 @Test
 fun `S2-2 notifyComposingStateChanged group commit — canUndo canRedo 재조회 (R3)`() = runTest {
 every { editorEngine.isUndoGroupActive } returns true
 every { editorEngine.commitUndoGroup() } returns Unit

 viewModel.notifyComposingStateChanged(false)

 verify(exactly = 1) { editorEngine.commitUndoGroup() }
 verify(exactly = 1) { editorEngine.canUndo }
 verify(exactly = 1) { editorEngine.canRedo }
 }

 /**
 * S2-3: setDocument 외부 install 직후 canUndo / canRedo 재조회.
 *
 * setDocument 는 UndoStack 무변동이나 진입 직후 가용 상태 초기값을 engine 으로 확정해야
 * 하므로 sampling 지점이다.
 */
 @Test
 fun `S2-3 setDocument — canUndo canRedo 재조회 (정확히 1회)`() = runTest {
 val newDocument = Document.createEmpty()
 val newCursor = run {
 val firstPage = newDocument.pages.first() as PermanentPage
 val firstParagraph = firstPage.flow.paragraphs.first()
 Cursor(firstParagraph.id, 0)
 }

 viewModel.setDocument(newDocument, newCursor, Selection.collapsed(newCursor))

 verify(exactly = 1) { editorEngine.canUndo }
 verify(exactly = 1) { editorEngine.canRedo }
 }

 /**
 * S2-4: 초기 canUndo / canRedo 값은 false (빈 UndoStack — 진입 첫 컴포지션부터 disabled).
 *
 * 생성자에서 sampling 하지 않고 MutableStateFlow(false) 초기값을 그대로 노출하므로,
 * 구성 직후 양 StateFlow 가 false 임을 확인한다.
 */
 @Test
 fun `S2-4 초기 canUndo canRedo — false`() = runTest {
 assertEquals(false, viewModel.canUndo.value)
 assertEquals(false, viewModel.canRedo.value)
 }

 // ========================================
 // AC5 — 격상 실패 로깅 축 (D2)
 // ========================================

 /**
 * invariant 원인 격상 실패 — [logger] 채록 메시지에 invariantId ("I-PP4") 가 포함된다.
 *
 * false-green 차단: 두 예외의 message 는 invariantId 토큰(`I-` 로 시작하는 ID)을 포함하지
 * 않는 리터럴로 고정한다 — `invariantIdOrNull` 추출 경로가 파손돼도 message 재사용으로
 * 우연히 통과하지 않도록 한다.
 */
 @Test
 fun `AC5 로깅 — invariant 원인 격상 실패시 invariantId 채록`() = runTest {
 val loggerMock = mockk<Logger>(relaxed = true)
 val vm = EditorViewModel(
 editorEngine = editorEngine,
 initialDocument = initialDocument,
 logger = loggerMock,
 initialBodies = TestBodies.store
 )
 val violation = DomainInvariantViolation(
 message = "staged validation rejected the promoted page",
 invariantId = "I-PP4"
 )
 val wrapper = PromotionFailureException(
 message = "promotion aborted at stage 6",
 cause = violation
 )
 val outcome = ExecutionOutcome.OverlayAdded(OverlayAddResult.PromotionFailed(wrapper))
 val command = EditorCommand.InsertText("a")
 every {
 editorEngine.execute(any(), any(), any(), command)
 } returns EditorResult(
 document = initialDocument,
 cursor = initialCursor,
 selection = initialSelection,
 outcome = outcome
 )

 vm.dispatch(command)

 verify(exactly = 1) { loggerMock.error(any(), match { "I-PP4" in it }, wrapper) }
 assertEquals(outcome, vm.lastOutcome.value)
 }

 /**
 * 비-invariant 원인 격상 실패 (staged build 등) — [logger] 채록 메시지는 `"non-invariant"`
 * 를 담고, invariantId 토큰은 부재한다.
 *
 * 부재 단언이 `invariantIdOrNull` 추출 경로의 판별력을 마저 봉인한다 — 추출이 실수로
 * message 문자열 그대로를 반환해도(파손) 이 단언이 잡아낸다.
 */
 @Test
 fun `AC5 로깅 — 비invariant 원인 격상 실패시 non-invariant 채록 및 invariantId 부재`() = runTest {
 val loggerMock = mockk<Logger>(relaxed = true)
 val vm = EditorViewModel(
 editorEngine = editorEngine,
 initialDocument = initialDocument,
 logger = loggerMock,
 initialBodies = TestBodies.store
 )
 val wrapper = PromotionFailureException(
 message = "promotion aborted at staged build",
 cause = null
 )
 val outcome = ExecutionOutcome.OverlayAdded(OverlayAddResult.PromotionFailed(wrapper))
 val command = EditorCommand.InsertText("a")
 every {
 editorEngine.execute(any(), any(), any(), command)
 } returns EditorResult(
 document = initialDocument,
 cursor = initialCursor,
 selection = initialSelection,
 outcome = outcome
 )

 vm.dispatch(command)

 verify(exactly = 1) {
 loggerMock.error(
 any(),
 match { "non-invariant" in it && !Regex("I-[A-Za-z0-9]+").containsMatchIn(it) },
 wrapper
 )
 }
 assertEquals(outcome, vm.lastOutcome.value)
 }

 /**
 * 격상 **성공** outcome — 채록 0. 과잉 로깅 회귀(조기 return 판별 파손으로 모든 outcome 을
 * 채록하는 상태)를 봉인한다. 위 두 케이스만으로는 "실패에 채록한다" 만 보장되고 "실패에만
 * 채록한다" 는 보장되지 않는다.
 */
 @Test
 fun `AC5 로깅 — 격상 성공 outcome 은 채록 0`() = runTest {
 val loggerMock = mockk<Logger>(relaxed = true)
 val vm = EditorViewModel(
 editorEngine = editorEngine,
 initialDocument = initialDocument,
 logger = loggerMock,
 initialBodies = TestBodies.store
 )
 val outcome = ExecutionOutcome.OverlayAdded(OverlayAddResult.AddedToPermanent)
 val command = EditorCommand.InsertText("a")
 every {
 editorEngine.execute(any(), any(), any(), command)
 } returns EditorResult(
 document = initialDocument,
 cursor = initialCursor,
 selection = initialSelection,
 outcome = outcome
 )

 vm.dispatch(command)

 verify(exactly = 0) { loggerMock.error(any(), any(), any()) }
 assertEquals(outcome, vm.lastOutcome.value)
 }

 // ========================================
 // D3 — 격상 성공 로깅 축 (Planning §2.4)
 // ========================================

 /**
 * 격상 성공 ([OverlayAddResult.PromotedAndAdded]) — [logger] 채록 메시지에 promotedPageId /
 * slotBefore / slotAfter 3 필드가 모두 담긴다.
 *
 * false-green 차단: [previousDocument] 와 [resultDocument] 의 pages 순서를 서로 다르게
 * 구성해 slotBefore != slotAfter 가 되도록 한다 — 두 값이 같으면 리터럴 단언이 무판별이
 * 된다. slotBefore = 2 ([previousDocument] 안 pagePromoted 인덱스), slotAfter = 1
 * ([resultDocument] 안 인덱스) 를 리터럴로 고정한다.
 */
 @Test
 fun `D3 로깅 — 격상 성공시 promotedPageId slotBefore slotAfter 채록`() = runTest {
 val loggerMock = mockk<Logger>(relaxed = true)
 val pageParent = createPermanentPage("Parent")
 val pagePromoted = createPermanentPage("Promoted")
 val pageOther = createPermanentPage("Other")
 val previousDocument = Document(
 id = DocumentId.generate(),
 pages = listOf(pageParent, pageOther, pagePromoted)
 )
 val resultDocument = Document(
 id = DocumentId.generate(),
 pages = listOf(pageParent, pagePromoted, pageOther)
 )
 val vm = EditorViewModel(
 editorEngine = editorEngine,
 initialDocument = previousDocument,
 logger = loggerMock,
 initialBodies = TestBodies.store
 )
 val resultCursor = Cursor(
 paragraphId = pagePromoted.flow.paragraphs.first().id,
 charOffset = 0
 )
 val resultSelection = Selection.collapsed(resultCursor)
 val outcome = ExecutionOutcome.OverlayAdded(
 OverlayAddResult.PromotedAndAdded(pagePromoted.id)
 )
 val command = EditorCommand.InsertText("a")
 every {
 editorEngine.execute(any(), any(), any(), command)
 } returns EditorResult(
 document = resultDocument,
 cursor = resultCursor,
 selection = resultSelection,
 outcome = outcome
 )

 vm.dispatch(command)

 verify(exactly = 1) {
 loggerMock.info(
 any(),
 match {
 "promotedPageId=${pagePromoted.id}" in it &&
 "slotBefore=2" in it &&
 "slotAfter=1" in it
 }
 )
 }
 assertEquals(outcome, vm.lastOutcome.value)
 }

 /**
 * 격상 미발생 ([OverlayAddResult.AddedToPermanent]) — 성공 채록 문면 미발화.
 *
 * [logPromotionSuccessIfAny] 가 outcome 종류 판별 없이 항상 발화하는 회귀를 막는다.
 */
 @Test
 fun `D3 로깅 — AddedToPermanent 는 성공 채록 무발화`() = runTest {
 val loggerMock = mockk<Logger>(relaxed = true)
 val vm = EditorViewModel(
 editorEngine = editorEngine,
 initialDocument = initialDocument,
 logger = loggerMock,
 initialBodies = TestBodies.store
 )
 val outcome = ExecutionOutcome.OverlayAdded(OverlayAddResult.AddedToPermanent)
 val command = EditorCommand.InsertText("a")
 every {
 editorEngine.execute(any(), any(), any(), command)
 } returns EditorResult(
 document = initialDocument,
 cursor = initialCursor,
 selection = initialSelection,
 outcome = outcome
 )

 vm.dispatch(command)

 verify(exactly = 0) { loggerMock.info(any(), any()) }
 assertEquals(outcome, vm.lastOutcome.value)
 }

 /**
 * 격상 실패 ([OverlayAddResult.PromotionFailed]) — 성공 채록 문면 발화 0.
 *
 * [logPromotionFailureIfAny] 의 대칭 축: 실패 outcome 에서 성공 문면이 새는 회귀 (조기
 * return 판별 파손으로 모든 outcome 을 성공 채록하는 상태) 를 봉인한다. 위 두 케이스만으로는
 * "성공 시에 채록한다" 만 보장되고 "성공 시에만 채록한다" 는 보장되지 않는다.
 */
 @Test
 fun `D3 로깅 — PromotionFailed 는 성공 채록 무발화`() = runTest {
 val loggerMock = mockk<Logger>(relaxed = true)
 val vm = EditorViewModel(
 editorEngine = editorEngine,
 initialDocument = initialDocument,
 logger = loggerMock,
 initialBodies = TestBodies.store
 )
 val wrapper = PromotionFailureException(
 message = "promotion aborted at stage 6",
 cause = null
 )
 val outcome = ExecutionOutcome.OverlayAdded(OverlayAddResult.PromotionFailed(wrapper))
 val command = EditorCommand.InsertText("a")
 every {
 editorEngine.execute(any(), any(), any(), command)
 } returns EditorResult(
 document = initialDocument,
 cursor = initialCursor,
 selection = initialSelection,
 outcome = outcome
 )

 vm.dispatch(command)

 verify(exactly = 0) { loggerMock.info(any(), any()) }
 assertEquals(outcome, vm.lastOutcome.value)
 }

 // ========================================
 // T24 — 구조 명령 실패/전이 로깅 축 (Stage 8, D5=B)
 // ========================================

 /**
 * [logStructuralFailureIfAny] — [ExecutionOutcome.MergeFailed] / [ExecutionOutcome.SplitFailed] /
 * [ExecutionOutcome.DeletePageFailed] 3종 모두 invariantId 를 포함한 error 채록을 남긴다.
 *
 * [logPromotionFailureIfAny] 가 이미 다루는 [OverlayAddResult.PromotionFailed] 와는 별개
 * 착지점([applyResult] 안 다른 함수)이므로 3종 모두 명시 실측한다 — 하나만 검증하면 나머지
 * 두 arm 이 when 에서 빠지는 회귀를 놓친다.
 */
 @Test
 fun `T24 로깅 — MergeFailed SplitFailed DeletePageFailed 3종 모두 invariantId 포함 error 채록`() = runTest {
 val loggerMock = mockk<Logger>(relaxed = true)
 val vm = EditorViewModel(
 editorEngine = editorEngine,
 initialDocument = initialDocument,
 logger = loggerMock,
 initialBodies = TestBodies.store
 )

 val mergeCause = MergeFailureException(
 message = "merge aborted at stage 6",
 cause = DomainInvariantViolation("merge staged validation rejected", "I-PP3")
 )
 val mergeCommand = EditorCommand.MergeAdjacentPages(PageId.generate(), PageId.generate())
 every {
 editorEngine.execute(any(), any(), any(), mergeCommand)
 } returns EditorResult(
 document = initialDocument,
 cursor = initialCursor,
 selection = initialSelection,
 outcome = ExecutionOutcome.MergeFailed(mergeCause)
 )
 vm.dispatch(mergeCommand)
 verify(exactly = 1) { loggerMock.error(any(), match { "I-PP3" in it }, mergeCause) }

 val splitCause = SplitFailureException(
 message = "split aborted at boundary check",
 cause = DomainInvariantViolation("split staged validation rejected", "I-PP4")
 )
 every {
 editorEngine.execute(any(), any(), any(), EditorCommand.SplitPageAtCursor)
 } returns EditorResult(
 document = initialDocument,
 cursor = initialCursor,
 selection = initialSelection,
 outcome = ExecutionOutcome.SplitFailed(splitCause)
 )
 vm.dispatch(EditorCommand.SplitPageAtCursor)
 verify(exactly = 1) { loggerMock.error(any(), match { "I-PP4" in it }, splitCause) }

 val deleteCause = DeletePageFailureException(
 message = "delete aborted — promotion failed",
 cause = DomainInvariantViolation("delete staged validation rejected", "I-D7")
 )
 val deleteCommand = EditorCommand.DeletePage(initialDocument.pages.first().id)
 every {
 editorEngine.execute(any(), any(), any(), deleteCommand)
 } returns EditorResult(
 document = initialDocument,
 cursor = initialCursor,
 selection = initialSelection,
 outcome = ExecutionOutcome.DeletePageFailed(deleteCause)
 )
 vm.dispatch(deleteCommand)
 verify(exactly = 1) { loggerMock.error(any(), match { "I-D7" in it }, deleteCause) }
 }

 /**
 * [logPageCountChangeIfAny] — permanent/ephemeral 분해 카운트가 변하면 info 채록에 before/after
 * 총수 + 분해 카운트가 모두 담긴다.
 */
 @Test
 fun `T24 로깅 — 페이지 구조(permanent ephemeral) 변화시 분해 카운트 info 채록`() = runTest {
 val loggerMock = mockk<Logger>(relaxed = true)
 val pageA = buildPermanentPage("A")
 val pageB = buildPermanentPage("B")
 val previousDocument = Document(id = DocumentId.generate(), pages = listOf(pageA, pageB), metadata = null)
 val resultDocument = Document(id = DocumentId.generate(), pages = listOf(pageA), metadata = null)
 val vm = EditorViewModel(
 editorEngine = editorEngine,
 initialDocument = previousDocument,
 logger = loggerMock,
 initialBodies = TestBodies.store
 )
 val resultCursor = Cursor(pageA.flow.paragraphs.first().id, 0)
 val command = EditorCommand.DeletePage(pageB.id)
 every {
 editorEngine.execute(any(), any(), any(), command)
 } returns EditorResult(
 document = resultDocument,
 cursor = resultCursor,
 selection = Selection.collapsed(resultCursor),
 outcome = ExecutionOutcome.Success
 )

 vm.dispatch(command)

 verify(exactly = 1) {
 loggerMock.info(
 any(),
 match {
 "total 2 -> 1" in it && "permanent 2 -> 1" in it && "ephemeral 0 -> 0" in it
 }
 )
 }
 }

 /**
 * [logPageCountChangeIfAny] — permanent/ephemeral 분해 카운트가 둘 다 무변화면 채록 0.
 *
 * "변화 시 채록한다" 만으로는 "무변화면 채록 안 한다" 가 보장되지 않으므로(과잉 로깅 회귀)
 * 별도 대칭 가드를 둔다.
 */
 @Test
 fun `T24 로깅 — 페이지 구조 무변화시 미채록`() = runTest {
 val loggerMock = mockk<Logger>(relaxed = true)
 val pageA = buildPermanentPage("A")
 val pageB = buildPermanentPage("B")
 val previousDocument = Document(id = DocumentId.generate(), pages = listOf(pageA, pageB), metadata = null)
 // 같은 permanent/ephemeral 구성(순서만 다름) — reorder 는 페이지 구성 변화가 아니다.
 val resultDocument = Document(id = DocumentId.generate(), pages = listOf(pageB, pageA), metadata = null)
 val vm = EditorViewModel(
 editorEngine = editorEngine,
 initialDocument = previousDocument,
 logger = loggerMock,
 initialBodies = TestBodies.store
 )
 val command = EditorCommand.InsertText("a")
 every {
 editorEngine.execute(any(), any(), any(), command)
 } returns EditorResult(
 document = resultDocument,
 cursor = initialCursor,
 selection = initialSelection,
 outcome = ExecutionOutcome.Success
 )

 vm.dispatch(command)

 verify(exactly = 0) { loggerMock.info(any(), match { "Page structure changed" in it }) }
 }

 /**
 * P8 튜플 조건 봉인 — 포화 anchor 병합처럼 PermanentPage −1 ∧ EphemeralPage +1 로 **총수가
 * 불변**인 경계에서도 채록이 발화한다. 총수 비교 조건이었다면 이 경계에서 무채록이 되어
 * R5 완화·M1 판정 근거가 무근거가 된다 — 그 회귀를 직접 봉인한다.
 */
 @Test
 fun `T24 로깅 — Permanent -1 Ephemeral +1 총수 불변 케이스도 발화 (P8 튜플 조건)`() = runTest {
 val loggerMock = mockk<Logger>(relaxed = true)
 val ephemeralId = PageId.generate()
 val pageA = buildPermanentPage("A")
 val pageB = buildPermanentPage("B0", "B1", ephemeralPageIds = listOf(ephemeralId))
 val previousDocument = Document(id = DocumentId.generate(), pages = listOf(pageA, pageB), metadata = null)

 val ephemeralPage = EphemeralPage(
 id = ephemeralId,
 pageSettings = PageSettings.DEFAULT,
 overlays = emptyList(),
 flowRange = FlowRange(startParaIndex = 1, startCharInPara = 0, endParaIndex = 2, endCharInPara = 0)
 )
 val resultDocument = Document(id = DocumentId.generate(), pages = listOf(pageA, ephemeralPage), metadata = null)

 val vm = EditorViewModel(
 editorEngine = editorEngine,
 initialDocument = previousDocument,
 logger = loggerMock,
 initialBodies = TestBodies.store
 )
 val resultCursor = Cursor(pageA.flow.paragraphs.first().id, 0)
 val command = EditorCommand.MergeAdjacentPages(pageA.id, pageB.id)
 every {
 editorEngine.execute(any(), any(), any(), command)
 } returns EditorResult(
 document = resultDocument,
 cursor = resultCursor,
 selection = Selection.collapsed(resultCursor),
 outcome = ExecutionOutcome.Success
 )

 vm.dispatch(command)

 verify(exactly = 1) {
 loggerMock.info(
 any(),
 match {
 "total 2 -> 2" in it && "permanent 2 -> 1" in it && "ephemeral 0 -> 1" in it
 }
 )
 }
 }

 // ========================================
 // T25 — MoveCursor(Coordinate) unresolvable NoOp 채록
 // ========================================

 /**
 * [logMoveCursorCoordinateUnresolvableIfAny] — [MOVE_CURSOR_COORDINATE_UNRESOLVABLE_REASON] 과
 * 정확히 일치하는 [ExecutionOutcome.NoOp] 는 info 채록된다.
 */
 @Test
 fun `T25 로깅 — MoveCursor Coordinate unresolvable NoOp 채록`() = runTest {
 val loggerMock = mockk<Logger>(relaxed = true)
 val vm = EditorViewModel(
 editorEngine = editorEngine,
 initialDocument = initialDocument,
 logger = loggerMock,
 initialBodies = TestBodies.store
 )
 val command = EditorCommand.MoveCursor(
 target = CursorTarget.Coordinate(pageId = PageId.generate(), pointPageLocal = PointEMU(0L, 0L))
 )
 every {
 editorEngine.execute(any(), any(), any(), command)
 } returns EditorResult(
 document = initialDocument,
 cursor = initialCursor,
 selection = initialSelection,
 outcome = ExecutionOutcome.NoOp(MOVE_CURSOR_COORDINATE_UNRESOLVABLE_REASON)
 )

 vm.dispatch(command)

 verify(exactly = 1) {
 loggerMock.info(any(), match { "MoveCursor(Coordinate) unresolvable" in it })
 }
 }

 /**
 * 판별력 가드 — [MOVE_CURSOR_COORDINATE_UNRESOLVABLE_REASON] 과 다른 reason 의 NoOp(방향키
 * Direction 갈래의 target-unresolvable / 빈 UndoStack 등 고빈도 케이스)은 채록되지 않는다.
 * 판별 축은 조립하는 명령 자체가 아니라 `reason` 문자열이다 — 아래 조립하는 `Direction(Up,
 * Line)` 명령 자체는 지원되는 조합이고, mock 이 돌려주는 `reason` 을
 * [MOVE_CURSOR_TARGET_UNRESOLVABLE_REASON] 등으로 바꿔 넣어 "Coordinate 갈래가 아닌 reason 은
 * 채록되지 않는다" 만을 겨눈다. 이 가드가 없으면 "NoOp 이면 무조건 채록" 으로 조기 판별이
 * 무너져도 위 양성 테스트만으로는 드러나지 않는다 — [logMoveCursorCoordinateUnresolvableIfAny]
 * 가 Coordinate 한 갈래만으로 좁힌 이유(고빈도 노이즈 배제) 자체를 검증한다.
 */
 @Test
 fun `T25 로깅 — Coordinate 갈래가 아닌 다른 reason 의 NoOp 은 미채록`() = runTest {
 val loggerMock = mockk<Logger>(relaxed = true)
 val vm = EditorViewModel(
 editorEngine = editorEngine,
 initialDocument = initialDocument,
 logger = loggerMock,
 initialBodies = TestBodies.store
 )
 val otherReasons = listOf(
 // production 리터럴 참조 — 하드코딩하면 Direction 갈래 문자열이 바뀌었을 때 이 음성
 // 가드가 조용히 GREEN 을 유지해 판별력을 잃는다.
 MOVE_CURSOR_TARGET_UNRESOLVABLE_REASON,
 "UndoStack empty",
 "InsertText with empty text"
 )

 otherReasons.forEach { reason ->
 val command = EditorCommand.MoveCursor(
 target = CursorTarget.Direction(MoveDirection.Up, MoveGranularity.Line)
 )
 every {
 editorEngine.execute(any(), any(), any(), command)
 } returns EditorResult(
 document = initialDocument,
 cursor = initialCursor,
 selection = initialSelection,
 outcome = ExecutionOutcome.NoOp(reason)
 )
 vm.dispatch(command)
 }

 verify(exactly = 0) { loggerMock.info(any(), match { "MoveCursor(Coordinate) unresolvable" in it }) }
 }

 // ========================================
 // 페이지 관리 헬퍼 (Stage 7 — D1, T23)
 // ========================================

 /**
 * [EditorViewModel.canDeleteCurrentPage] — [Document.canDeletePage] (도메인 단일 정의) 로
 * 위임된 판정이 document 변화에 따라 천이함을 검증한다. 술어 리터럴을 VM 에 재복제하지
 * 않는다는 §2.1.2/§2.4.3 SSoT 계약의 관측 가능한 귀결이다.
 */
 @Test
 fun `canDeleteCurrentPage — document 의 page 수 변화에 따라 canDeletePage 위임 결과로 천이`() = runTest {
 assertFalse(
 "단일 page 문서(Document.createEmpty())는 삭제 불가",
 viewModel.canDeleteCurrentPage.value
 )

 val pageA = buildPermanentPage("A")
 val pageB = buildPermanentPage("B")
 val multiPageDoc = Document(id = DocumentId.generate(), pages = listOf(pageA, pageB), metadata = null)
 val newCursor = Cursor(
 paragraphId = pageA.flow.paragraphs.first().id,
 charOffset = 0
 )
 viewModel.setDocument(multiPageDoc, newCursor, Selection.collapsed(newCursor))

 assertTrue(
 "2개 page 문서는 Document.canDeletePage() 가 true 를 위임",
 viewModel.canDeleteCurrentPage.value
 )
 }

 /**
 * [EditorViewModel.isCurrentPageContentEmpty] — 페이지 삭제 확인 다이얼로그 게이팅 상태.
 *
 * VM 의 몫은 **선택 인지 표시 페이지 해상**([EditorEngine.resolveDisplayPageId])과 도메인 술어
 * [com.starpiece.docunote.domain.document.isPageContentEmpty] 위임뿐이므로, 본 가드는 그
 * 배선(해상 성공 → 도메인 판정 반영 / 해상 실패 → 보수적 false)을 봉인한다. 판정 규칙
 * 자체의 갈래(빈 PermanentPage / overlay 보유 / EphemeralPage / 미존재)는
 * `DocumentLookupsTest` 의 `isPageContentEmpty` 가드가 도메인 쪽에서 전수 봉인한다.
 */
 @Test
 fun `isCurrentPageContentEmpty — 표시 페이지 해상 결과에 도메인 술어를 위임한다`() = runTest {
 // 해상 실패(setUp 의 기본 stub — null) → 보수적 false.
 assertFalse(
 "표시 페이지 해상 실패 시 파괴 연산 안전망 기본값은 false",
 viewModel.isCurrentPageContentEmpty.value
 )

 val emptyPage = buildPermanentPage("")
 val textPage = buildPermanentPage("hello")
 val doc = Document(
 id = DocumentId.generate(),
 pages = listOf(emptyPage, textPage),
 metadata = null
 )
 val emptyPageCursor = Cursor(
 paragraphId = emptyPage.flow.paragraphs.first().id,
 charOffset = 0
 )

 // 표시 페이지 = 빈 PermanentPage → true (다이얼로그 없이 즉시 삭제).
 every { editorEngine.resolveDisplayPageId(any(), any(), any()) } returns emptyPage.id
 viewModel.setDocument(doc, emptyPageCursor, Selection.collapsed(emptyPageCursor))
 assertTrue(
 "빈 PermanentPage 가 표시 페이지면 파괴될 콘텐츠가 없다",
 viewModel.isCurrentPageContentEmpty.value
 )

 // 표시 페이지 = 텍스트 보유 PermanentPage → false (확인 다이얼로그 경유).
 val textPageCursor = Cursor(
 paragraphId = textPage.flow.paragraphs.first().id,
 charOffset = 0
 )
 every { editorEngine.resolveDisplayPageId(any(), any(), any()) } returns textPage.id
 viewModel.setDocument(doc, textPageCursor, Selection.collapsed(textPageCursor))
 assertFalse(
 "텍스트를 보유한 표시 페이지는 확인 다이얼로그 대상",
 viewModel.isCurrentPageContentEmpty.value
 )
 }

 /**
 * [EditorViewModel.isCurrentPageContentEmpty] — 비-collapsed 선택에서는 [selection] 이
 * [EditorEngine.resolveDisplayPageId] 의 실 인자로 전달됨을 검증한다(참고: editor Spec §11.2 — 게이팅이 커서
 * 단독이 아니라 selection 을 함께 합성한다).
 */
 @Test
 fun `isCurrentPageContentEmpty — 비-collapsed 선택이면 resolveDisplayPageId 에 selection 도 전달한다`() =
 runTest {
 val emptyPage = buildPermanentPage("")
 val textPage = buildPermanentPage("hello")
 val doc = Document(
 id = DocumentId.generate(),
 pages = listOf(emptyPage, textPage),
 metadata = null
 )
 val anchorCursor = Cursor(paragraphId = emptyPage.flow.paragraphs.first().id, charOffset = 0)
 val focusCursor = Cursor(paragraphId = textPage.flow.paragraphs.first().id, charOffset = 0)
 val nonCollapsedSelection = Selection(anchor = anchorCursor, focus = focusCursor)

 every {
 editorEngine.resolveDisplayPageId(doc, focusCursor, nonCollapsedSelection)
 } returns emptyPage.id

 viewModel.setDocument(doc, focusCursor, nonCollapsedSelection)

 assertTrue(
 "anchor(정렬 start) 표시 페이지가 빈 페이지면 focus 커서가 다른 페이지여도 콘텐츠 없음",
 viewModel.isCurrentPageContentEmpty.value
 )
 verify { editorEngine.resolveDisplayPageId(doc, focusCursor, nonCollapsedSelection) }
 }

 /**
 * [EditorViewModel.deleteTargetPageNumber] — [EditorEngine.resolveDisplayPageId] 가 산출한
 * PageId 가 Document 안에 있으면 1-based 평탄 번호로 사상됨을 검증한다.
 */
 @Test
 fun `deleteTargetPageNumber — 표시 페이지 id 를 1-based 평탄 번호로 사상한다`() = runTest {
 val firstPage = buildPermanentPage("first")
 val secondPage = buildPermanentPage("second")
 val doc = Document(
 id = DocumentId.generate(),
 pages = listOf(firstPage, secondPage),
 metadata = null
 )
 val cursor = Cursor(paragraphId = secondPage.flow.paragraphs.first().id, charOffset = 0)

 every { editorEngine.resolveDisplayPageId(any(), any(), any()) } returns secondPage.id
 viewModel.setDocument(doc, cursor, Selection.collapsed(cursor))

 assertEquals(2, viewModel.deleteTargetPageNumber.value)
 }

 /**
 * [EditorViewModel.deleteTargetPageNumber] — 해상된 PageId 가 Document 에 없으면 (전이 창
 * 등 이상 경로) `null` 로 낙하한다.
 */
 @Test
 fun `deleteTargetPageNumber — 해상된 PageId 가 Document 에 없으면 null`() = runTest {
 val page = buildPermanentPage("only")
 val doc = Document(id = DocumentId.generate(), pages = listOf(page), metadata = null)
 val cursor = Cursor(paragraphId = page.flow.paragraphs.first().id, charOffset = 0)

 every { editorEngine.resolveDisplayPageId(any(), any(), any()) } returns PageId.generate()
 viewModel.setDocument(doc, cursor, Selection.collapsed(cursor))

 assertNull(viewModel.deleteTargetPageNumber.value)
 }

 /**
 * [EditorViewModel.deleteTargetPageNumber] — [EditorEngine.resolveDisplayPageId] 해상 자체가
 * `null` 이면(orphan 등) 번호도 `null` — 화면은 번호 없는 문면으로 낙하한다.
 */
 @Test
 fun `deleteTargetPageNumber — resolveDisplayPageId 가 null 이면 null`() = runTest {
 val page = buildPermanentPage("solo")
 val doc = Document(id = DocumentId.generate(), pages = listOf(page), metadata = null)
 val cursor = Cursor(paragraphId = page.flow.paragraphs.first().id, charOffset = 0)

 every { editorEngine.resolveDisplayPageId(any(), any(), any()) } returns null
 viewModel.setDocument(doc, cursor, Selection.collapsed(cursor))

 assertNull(viewModel.deleteTargetPageNumber.value)
 }

 /**
 * [EditorViewModel.deleteTargetPageNumber] — [isCurrentPageContentEmpty] 와 같은 해상
 * 질의를 재사용함을, 비-collapsed selection 전달 인자로 검증한다([isCurrentPageContentEmpty]
 * 의 selection 전달 테스트와 동형).
 */
 @Test
 fun `deleteTargetPageNumber — 비-collapsed 선택이면 resolveDisplayPageId 에 selection 도 전달한다`() =
 runTest {
 val firstPage = buildPermanentPage("first")
 val secondPage = buildPermanentPage("second")
 val doc = Document(
 id = DocumentId.generate(),
 pages = listOf(firstPage, secondPage),
 metadata = null
 )
 val anchorCursor = Cursor(paragraphId = firstPage.flow.paragraphs.first().id, charOffset = 0)
 val focusCursor = Cursor(paragraphId = secondPage.flow.paragraphs.first().id, charOffset = 0)
 val nonCollapsedSelection = Selection(anchor = anchorCursor, focus = focusCursor)

 every {
 editorEngine.resolveDisplayPageId(doc, focusCursor, nonCollapsedSelection)
 } returns firstPage.id

 viewModel.setDocument(doc, focusCursor, nonCollapsedSelection)

 assertEquals(1, viewModel.deleteTargetPageNumber.value)
 verify { editorEngine.resolveDisplayPageId(doc, focusCursor, nonCollapsedSelection) }
 }

 /**
 * [EditorViewModel.deleteCurrentPage] — 선택 인지 표시 페이지를 실은 [EditorCommand.DeletePage] 를
 * [dispatch] 하는 것과 동치임을 검증한다.
 */
 @Test
 fun `deleteCurrentPage — EditorCommand DeletePage dispatch 와 동치`() = runTest {
 val displayPageId = initialDocument.pages.first().id
 every { editorEngine.resolveDisplayPageId(any(), any(), any()) } returns displayPageId
 every {
 editorEngine.execute(any(), any(), any(), EditorCommand.DeletePage(displayPageId))
 } returns EditorResult(
 document = initialDocument,
 cursor = initialCursor,
 selection = initialSelection,
 outcome = ExecutionOutcome.Success
 )

 viewModel.deleteCurrentPage()

 verify(exactly = 1) {
 editorEngine.execute(any(), any(), any(), EditorCommand.DeletePage(displayPageId))
 }
 }

 /**
 * [EditorViewModel.insertNewPageAfterCurrentPage] — 선택이 없을 때 커서 소유 [PermanentPage] 를
 * anchor 로 [EditorCommand.InsertNewPageAfter] 를 dispatch 하는 것과 동치임을 검증한다(선택 중
 * 대상은 선택 시작점 소유 페이지 — `EditorViewModelCurrentPageSettingsTest` T-3).
 */
 @Test
 fun `insertNewPageAfterCurrentPage — 커서 소유 PermanentPage 를 anchor 로 InsertNewPageAfter dispatch 와 동치`() =
 runTest {
 val ownerId = (initialDocument.pages.first() as PermanentPage).id
 every {
 editorEngine.execute(any(), any(), any(), EditorCommand.InsertNewPageAfter(ownerId))
 } returns EditorResult(
 document = initialDocument,
 cursor = initialCursor,
 selection = initialSelection,
 outcome = ExecutionOutcome.Success
 )

 viewModel.insertNewPageAfterCurrentPage()

 verify(exactly = 1) {
 editorEngine.execute(any(), any(), any(), EditorCommand.InsertNewPageAfter(ownerId))
 }
 }

 // ========================================
 // verticalGoal 슬롯 — affinity 만 바뀐 이동도 슬롯을 무효화한다
 // ========================================

 /**
 * `verticalGoal` 슬롯의 유효성 판정(`it.cursor == _cursor.value`)은 [Cursor] 의
 * data class 자동 `equals` 를 그대로 쓴다 — 코드 변경이 없다. [Cursor.affinity] 가 그
 * `equals` 의 비교 필드 중 하나이므로, offset·paragraphId 가 완전히 같아도 affinity 만
 * 달라지면 슬롯이 무효화되어야 한다. 이 원자적 사실 자체는 [CursorTest] 의 `equals` 순수
 * 단위 가드가, ViewModel 관통 시의 실제 착지 offset 변화는
 * [EditorViewModelVerticalGoalIntegrationTest] 의 Down·Down·Up·Up 라운드트립이 이미
 * 실측했다 — 본 테스트는 그 사실이 이 ViewModel 의 `verticalGoal` 슬롯 비교식을 통과하는
 * 지점을 mockk 로 화이트박스 대조하는 2-leg 로 좁힌다.
 *
 * - Leg 1(생존): 첫 Down 결과 cursor 의 affinity(Upstream)를 그대로 유지한 채 둘째 Down 을
 *   dispatch 하면(완전 동일 [Cursor]) 슬롯의 goal X 가 주입된다.
 * - Leg 2(무효화): offset·paragraphId 는 그대로이고 affinity 만 Downstream 으로 바뀐 결과
 *   (goalXInContent 없는 방향 dispatch — Phase 5 규약상 null 결과는 슬롯 자체를 건드리지
 *   않는다)가 끼어든 뒤의 셋째 Down 은 `_cursor.value` 가 슬롯의 cursor 와 affinity 만
 *   달라 값 불일치이므로 goalXInContent 가 미주입(null)으로 전달된다.
 */
 @Test
 fun `verticalGoal 슬롯 — affinity 만 다른 cursor 는 값 불일치로 무효화되고 완전 동일 cursor 는 생존한다`() =
 runTest {
 fun carriesGoalX(expected: Long?): (EditorCommand) -> Boolean = { command ->
 command is EditorCommand.MoveCursor &&
 command.target is CursorTarget.Direction &&
 (command.target as CursorTarget.Direction).goalXInContent == expected
 }

 val afterFirstDown = initialCursor.copy(charOffset = 5, affinity = CursorAffinity.Upstream)
 every {
 editorEngine.execute(initialDocument, initialCursor, initialSelection, match(carriesGoalX(null)))
 } returns EditorResult(
 document = initialDocument,
 cursor = afterFirstDown,
 selection = Selection.collapsed(afterFirstDown),
 outcome = ExecutionOutcome.Success,
 goalXInContent = 10_000L
 )
 viewModel.dispatch(
 EditorCommand.MoveCursor(CursorTarget.Direction(MoveDirection.Down, MoveGranularity.Line))
 )
 assertEquals(afterFirstDown, viewModel.cursor.value)

 // Leg 1(생존) — _cursor.value 가 슬롯의 cursor(afterFirstDown, affinity=Upstream) 와
 // 완전 동일하므로 다음 Down 은 저장된 goal X 10_000L 을 주입받는다.
 val afterSecondDown = afterFirstDown.copy(charOffset = 9, affinity = CursorAffinity.Upstream)
 every {
 editorEngine.execute(
 initialDocument,
 afterFirstDown,
 Selection.collapsed(afterFirstDown),
 match(carriesGoalX(10_000L))
 )
 } returns EditorResult(
 document = initialDocument,
 cursor = afterSecondDown,
 selection = Selection.collapsed(afterSecondDown),
 outcome = ExecutionOutcome.Success,
 goalXInContent = 20_000L
 )
 viewModel.dispatch(
 EditorCommand.MoveCursor(CursorTarget.Direction(MoveDirection.Down, MoveGranularity.Line))
 )
 verify(exactly = 1) {
 editorEngine.execute(
 initialDocument,
 afterFirstDown,
 Selection.collapsed(afterFirstDown),
 match(carriesGoalX(10_000L))
 )
 }
 assertEquals(afterSecondDown, viewModel.cursor.value)

 // Leg 2(무효화) — offset·paragraphId 는 afterSecondDown 과 동일하되 affinity 만
 // Downstream 으로 뒤집힌 cursor 를 돌리는 비수직 dispatch(Right — goalXInContent 기본
 // null 결과라 슬롯 자체는 그대로 남는다).
 val affinityFlippedCursor = afterSecondDown.copy(affinity = CursorAffinity.Downstream)
 val rightCommand = EditorCommand.MoveCursor(
 CursorTarget.Direction(MoveDirection.Right, MoveGranularity.Character)
 )
 every {
 editorEngine.execute(initialDocument, afterSecondDown, Selection.collapsed(afterSecondDown), rightCommand)
 } returns EditorResult(
 document = initialDocument,
 cursor = affinityFlippedCursor,
 selection = Selection.collapsed(affinityFlippedCursor),
 outcome = ExecutionOutcome.Success
 // goalXInContent 기본 null — Right 는 수직 이동이 아니다.
 )
 viewModel.dispatch(rightCommand)
 assertEquals(affinityFlippedCursor, viewModel.cursor.value)

 // 슬롯은 여전히 (initialDocument, afterSecondDown[affinity=Upstream], 20_000L) 인데
 // _cursor.value 는 affinityFlippedCursor[affinity=Downstream] — 값 불일치로 무효화되어
 // 다음 Down 은 goalXInContent null 로 전달된다.
 val afterThirdDown = affinityFlippedCursor.copy(charOffset = 13)
 every {
 editorEngine.execute(
 initialDocument,
 affinityFlippedCursor,
 Selection.collapsed(affinityFlippedCursor),
 match(carriesGoalX(null))
 )
 } returns EditorResult(
 document = initialDocument,
 cursor = afterThirdDown,
 selection = Selection.collapsed(afterThirdDown),
 outcome = ExecutionOutcome.Success,
 goalXInContent = 30_000L
 )
 viewModel.dispatch(
 EditorCommand.MoveCursor(CursorTarget.Direction(MoveDirection.Down, MoveGranularity.Line))
 )
 verify(exactly = 1) {
 editorEngine.execute(
 initialDocument,
 affinityFlippedCursor,
 Selection.collapsed(affinityFlippedCursor),
 match(carriesGoalX(null))
 )
 }
 assertEquals(afterThirdDown, viewModel.cursor.value)
 }

 /**
 * 단일 Paragraph 시퀀스(각 [text] 가 1 개 Run 인 Paragraph)를 보유한 [PermanentPage] fixture.
 * [ephemeralPageIds] 를 명시할 수 있어 owner-자식 관계를 갖는 페이지 구성에 재사용된다.
 */
 private fun buildPermanentPage(
 vararg texts: String,
 ephemeralPageIds: List<PageId> = emptyList()
 ): PermanentPage {
 val paragraphs = texts.map { text ->
 Paragraph(
 id = ParagraphId.generate(),
 format = ParagraphFormat(),
 runs = listOf(Run(id = RunId.generate(), text = text, format = TextFormat()))
 )
 }
 return PermanentPage(
 id = PageId.generate(),
 pageSettings = PageSettings.DEFAULT,
 overlays = emptyList(),
 flow = TextFlow(paragraphs = paragraphs),
 ephemeralPageIds = ephemeralPageIds
 )
 }

 // ========================================
 // Fixture helpers
 // ========================================

 /**
 * ReplaceOverlay 인자용 최소 ShapeElement fixture. 엔진이 mock 이라 element 자체는 결과에
 * 영향을 주지 않으나, EditorCommand.ReplaceOverlay 의 element: PageElement 계약을 만족하는
 * 실제 invariant fixture 를 둔다(replica 아님 — 단일 element 생성).
 */
 private fun overlayShape(): ShapeElement = ShapeElement(
 id = ElementId.generate(),
 bounds = RectEMU(0L, 0L, 1000L, 1000L),
 zOrder = 0,
 shapeType = ShapeType.RECTANGLE,
 geometry = ShapeGeometry(
 vertices = listOf(PointEMU(0L, 0L), PointEMU(1000L, 1000L))
 ),
 style = ShapeStyle.DEFAULT,
 transform = ElementTransform.IDENTITY
 )
}
