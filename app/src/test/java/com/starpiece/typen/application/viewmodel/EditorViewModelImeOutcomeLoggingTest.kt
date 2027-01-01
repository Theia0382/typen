package com.starpiece.typen.application.viewmodel

import com.starpiece.typen.document.Emu
import com.starpiece.typen.document.TextHitResult
import com.starpiece.typen.domain.editor.Cursor
import com.starpiece.typen.domain.editor.CursorTarget
import com.starpiece.typen.domain.editor.DefaultUndoStack
import com.starpiece.typen.domain.editor.EditorCommand
import com.starpiece.typen.domain.editor.EditorEngineImpl
import com.starpiece.typen.domain.editor.ExecutionOutcome
import com.starpiece.typen.domain.editor.MOVE_CURSOR_COORDINATE_UNRESOLVABLE_REASON
import com.starpiece.typen.domain.editor.MoveDirection
import com.starpiece.typen.domain.editor.MoveGranularity
import com.starpiece.typen.domain.editor.fixtures.EditorEngineFixtures
import com.starpiece.typen.domain.editor.fixtures.StubLayoutEngine
import com.starpiece.typen.domain.editor.isMoveCursorCoordinateUnresolvable
import com.starpiece.typen.document.PointEMU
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
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import com.starpiece.typen.document.model.domain.testing.TestBodies
import com.starpiece.typen.platform.logging.api.Logger
import com.starpiece.typen.document.layout.domain.DefaultElementPageTranslation

/**
 * [EditorViewModel.applyResult] 의 IME 관련 dispatch outcome 관측성 채록(OL-1~3) 가드.
 *
 * 문단 병합([logPageCountChangeIfAny] 확장, 파생 신호 — 병합 성공은
 * [com.starpiece.typen.domain.editor.ExecutionOutcome.Success] 로만 보고되어 outcome
 * 갈래로는 식별 불가) 과 IME 조합 경로에서 유의미한 no-op([logImeRelevantOutcomeIfAny])
 * 채록을, 실 [EditorEngineImpl] 을 주입한 [EditorViewModel] 에 mockk relaxed [Logger] 를 물려
 * 행위 검증한다 — 소스 정규식이 아니라 실제 로거 호출을 오라클로 삼는다.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class EditorViewModelImeOutcomeLoggingTest {

 @Before
 fun setUp() {
 Dispatchers.setMain(UnconfinedTestDispatcher())
 }

 @After
 fun tearDown() {
 Dispatchers.resetMain()
 }

 /**
 * OL-1 — 조합 중 Backspace 가 문단 병합([BackspaceImpact.MergeWithPreviousParagraph])을
 * 일으키면, PermanentPage/EphemeralPage 수는 무변화라도 문단 수 합계 델타가
 * `logPageCountChangeIfAny` 의 info 채록에 실린다. [StubLayoutEngine.stubTextHitResult] 로
 * 둘째 문단(offset 0)을 hit 시뮬레이션해 [EditorCommand.MoveCursor] 로 커서를 옮긴 뒤 Backspace
 * 한다.
 */
 @Test
 fun `OL-1 문단 병합 시 paragraphs 델타가 info 채록에 실린다`() = runTest {
 val loggerMock = mockk<Logger>(relaxed = true)
 val fixture = EditorEngineFixtures.singlePagePhraseDocument(listOf("가", "", "나"))
 val layoutEngine = StubLayoutEngine()
 val engine = EditorEngineImpl(
 layoutEngine = layoutEngine,
 undoStack = DefaultUndoStack(bufferWindowMs = 0L),
 pageTranslation = DefaultElementPageTranslation()
 )
 val vm = EditorViewModel(
 editorEngine = engine,
 initialDocument = fixture.document,
 logger = loggerMock,
 initialBodies = TestBodies.store
 )
 layoutEngine.stubTextHitResult = TextHitResult(
 paragraphId = fixture.paragraphIds[1],
 paragraphIndex = 1,
 lineIndex = 0,
 segmentIndex = 0,
 charOffset = 0
 )

 vm.dispatch(
 EditorCommand.MoveCursor(
 CursorTarget.Coordinate(pageId = fixture.permanentPageIds[0], pointPageLocal = PointEMU(Emu(0L), Emu(0L)))
 )
 )
 vm.dispatch(EditorCommand.DeleteBackward)

 verify(exactly = 1) {
 loggerMock.info(any(), match { "paragraphs 3 -> 2" in it })
 }
 }

 /**
 * OL-2 — PermanentPage 첫 문단 첫 글자(초기 커서 위치)에서 Backspace 는 I-FP5 강제로
 * [ExecutionOutcome.BackspaceNoOp] 로 귀결되고, [logImeRelevantOutcomeIfAny] 가 debug 1건을
 * 채록한다.
 */
 @Test
 fun `OL-2 BackspaceNoOp 은 debug 1건 채록된다`() = runTest {
 val loggerMock = mockk<Logger>(relaxed = true)
 val fixture = EditorEngineFixtures.singlePagePhraseDocument(listOf("가", "", "나"))
 val engine = EditorEngineImpl(
 layoutEngine = StubLayoutEngine(),
 undoStack = DefaultUndoStack(bufferWindowMs = 0L),
 pageTranslation = DefaultElementPageTranslation()
 )
 val vm = EditorViewModel(
 editorEngine = engine,
 initialDocument = fixture.document,
 logger = loggerMock,
 initialBodies = TestBodies.store
 )

 vm.dispatch(EditorCommand.DeleteBackward)

 verify(exactly = 1) {
 loggerMock.debug(any(), match { "Model no-op" in it && "first-char-of-permanent-page" in it })
 }
 }

 /**
 * OL-3 — 판별력 가드. 빈 [EditorCommand.InsertText] 로 인한
 * `NoOp("InsertText with empty text")` 는 IME 조합 흐름에서 고빈도라 채록 대상에서
 * 제외된다 — [logImeRelevantOutcomeIfAny] 가 "NoOp 이면 무조건 채록" 으로 조기 판별이
 * 무너져도 OL-2 단독으로는 드러나지 않는 회귀를 봉인한다.
 */
 @Test
 fun `OL-3 빈 InsertText NoOp 은 채록되지 않는다`() = runTest {
 val loggerMock = mockk<Logger>(relaxed = true)
 val fixture = EditorEngineFixtures.singlePagePhraseDocument(listOf("가", "", "나"))
 val engine = EditorEngineImpl(
 layoutEngine = StubLayoutEngine(),
 undoStack = DefaultUndoStack(bufferWindowMs = 0L),
 pageTranslation = DefaultElementPageTranslation()
 )
 val vm = EditorViewModel(
 editorEngine = engine,
 initialDocument = fixture.document,
 logger = loggerMock,
 initialBodies = TestBodies.store
 )

 vm.dispatch(EditorCommand.InsertText(""))

 verify(exactly = 0) {
 loggerMock.debug(any(), match { "Model no-op" in it })
 }
 }

 /**
 * OL-4 — 판별력 가드. [EditorCommand.MoveCursor]`(CursorTarget.Coordinate(..))` 가
 * `hitTestText` 미해상으로 `NoOp(MOVE_CURSOR_COORDINATE_UNRESOLVABLE_REASON)` 을 내면
 * [logMoveCursorCoordinateUnresolvableIfAny] 가 info 로 채록하고, [logImeRelevantOutcomeIfAny]
 * 는 그 갈래를 제외 목록에 두어 debug 이중 채록을 하지 않는다. [StubLayoutEngine] 의
 * `stubTextHitResult` 를 설정하지 않으면(default null) `hitTestText` 가 항상 null 을
 * 반환해 이 NoOp 을 재현한다.
 */
 @Test
 fun `OL-4 MoveCursor Coordinate unresolvable NoOp 은 debug 로 이중 채록되지 않는다`() = runTest {
 val loggerMock = mockk<Logger>(relaxed = true)
 val fixture = EditorEngineFixtures.singlePagePhraseDocument(listOf("가", "", "나"))
 val engine = EditorEngineImpl(
 layoutEngine = StubLayoutEngine(),
 undoStack = DefaultUndoStack(bufferWindowMs = 0L),
 pageTranslation = DefaultElementPageTranslation()
 )
 val vm = EditorViewModel(
 editorEngine = engine,
 initialDocument = fixture.document,
 logger = loggerMock,
 initialBodies = TestBodies.store
 )

 vm.dispatch(
 EditorCommand.MoveCursor(
 CursorTarget.Coordinate(pageId = fixture.permanentPageIds[0], pointPageLocal = PointEMU(Emu(0L), Emu(0L)))
 )
 )

 verify(exactly = 0) {
 loggerMock.debug(any(), match { "Model no-op" in it })
 }
 }

 /**
 * OL-5 — 활성 selection 위에서 미해상 tap 이 발생하면 그 selection 을 Document 순서
 * 시작점으로 접는다. `hitTestText` 미해상은 OL-4 와 동형(default null)이지만, 여기서는
 * 그 직전에 비-collapsed selection 을 세워 접힘 갈래(`SelectionEditing.collapseSelection` 위임)를
 * 재현한다 — 관측 채록(info 1회, debug 0회)은 OL-4 와 동일하게 유지되어야 한다.
 */
 @Test
 fun `OL-5 MoveCursor Coordinate unresolvable NoOp 은 활성 selection 을 Document 순서 시작점으로 접는다`() = runTest {
 val loggerMock = mockk<Logger>(relaxed = true)
 val fixture = EditorEngineFixtures.singlePagePhraseDocument(listOf("가나다라"))
 val engine = EditorEngineImpl(
 layoutEngine = StubLayoutEngine(),
 undoStack = DefaultUndoStack(bufferWindowMs = 0L),
 pageTranslation = DefaultElementPageTranslation()
 )
 val vm = EditorViewModel(
 editorEngine = engine,
 initialDocument = fixture.document,
 logger = loggerMock,
 initialBodies = TestBodies.store
 )

 vm.dispatch(
 EditorCommand.MoveCursor(CursorTarget.Direction(MoveDirection.ParagraphStart, MoveGranularity.Character))
 )
 repeat(3) {
 vm.dispatch(
 EditorCommand.ExtendSelection(CursorTarget.Direction(MoveDirection.Right, MoveGranularity.Character))
 )
 }
 assertTrue("전제 — selection 이 성립해야 한다(비-collapsed)", !vm.selection.value.isCollapsed)

 vm.dispatch(
 EditorCommand.MoveCursor(
 CursorTarget.Coordinate(pageId = fixture.permanentPageIds[0], pointPageLocal = PointEMU(Emu(0L), Emu(0L)))
 )
 )

 val expectedLanding = Cursor(fixture.paragraphIds[0], 0)
 assertEquals(expectedLanding, vm.cursor.value)
 assertTrue(vm.selection.value.isCollapsed)
 assertNull(vm.textContextMenu.request.value)
 val outcome = vm.lastOutcome.value
 assertTrue(outcome is ExecutionOutcome.NoOp)
 assertEquals(
 MOVE_CURSOR_COORDINATE_UNRESOLVABLE_REASON,
 (outcome as ExecutionOutcome.NoOp).reason
 )
 assertTrue(outcome.isMoveCursorCoordinateUnresolvable())

 verify(exactly = 1) {
 loggerMock.info(any(), match { "MoveCursor(Coordinate) unresolvable" in it })
 }
 verify(exactly = 0) {
 loggerMock.debug(any(), match { "Model no-op" in it })
 }
 }
}
