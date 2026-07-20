package com.starpiece.docunote.presentation.compose.util

import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import com.starpiece.docunote.application.viewmodel.EditorViewModel
import com.starpiece.docunote.domain.document.model.Document
import com.starpiece.docunote.domain.document.model.PageId
import com.starpiece.docunote.domain.document.model.PermanentPage
import com.starpiece.docunote.domain.editor.Cursor
import com.starpiece.docunote.domain.editor.DefaultUndoStack
import com.starpiece.docunote.domain.editor.DocumentSnapshot
import com.starpiece.docunote.domain.editor.EditorCommand
import com.starpiece.docunote.domain.editor.EditorEngine
import com.starpiece.docunote.domain.editor.EditorEngineImpl
import com.starpiece.docunote.domain.editor.EditorResult
import com.starpiece.docunote.domain.editor.Selection
import com.starpiece.docunote.domain.editor.fixtures.EditorEngineFixtures
import com.starpiece.docunote.domain.editor.fixtures.StubLayoutEngine
import com.starpiece.docunote.domain.layout.model.CaretPosition
import com.starpiece.docunote.domain.layout.model.PointEMU
import com.starpiece.docunote.domain.layout.model.RectEMU
import com.starpiece.docunote.domain.layout.model.SelectionFragment
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/**
 * [ImeInputCoordinator] 의 pre-fix guard-first RED 하니스 — 실 [EditorViewModel] + 실
 * [EditorEngineImpl] + [UnconfinedTestDispatcher] 로 구동한다.
 *
 * # 검증 전략 (replica 회피)
 *
 * 본 테스트는 [ImeInputCoordinator] 의 `dispatch`/`notifyComposing` 콜백을 순수 fake 로 채우지
 * 않는다. `dispatch` = 실 [EditorViewModel.dispatch](5-phase 파이프라인), `notifyComposing` = 실
 * [EditorViewModel.notifyComposingStateChanged]([EditorEngine.isUndoGroupActive] idempotent
 * 가드 포함)로 결선하여, coordinator 가 실 프로덕션 경로를 그대로 구동한다.
 * [Dispatchers.setMain]\([UnconfinedTestDispatcher]\)로 `viewModelScope.launch{}` 가 즉시
 * (eager) 완료되어, 프로덕션의 `Main.immediate` 동기 완료(coordinator 의 통지가 후속 dispatch 에
 * 선행하는 순서)를 재현한다.
 *
 * `beginUndoGroup`/`commitUndoGroup` 발화 횟수는 [CountingUndoGroupEditorEngine](실
 * [EditorEngineImpl] 을 감싸는 delegating counting decorator — 모든 호출을 실 impl 로 위임하고
 * 두 메서드만 카운트)로 관측한다. 위임 spy 이므로 실 산출 경로이며 카운터 재구현(replica)이
 * 아니다.
 *
 * # 시나리오 근거
 *
 * RED-1/RED-2 는 [ImeInputCoordinator] 가 Handle 라우팅 dispatch 후 buffer 를 갱신하지 않는
 * 현재 동작(H1 baseline skew)을 검증한다 — Backspace 로 문서가 줄어들어도 buffer 의 composing
 * text 는 남아 있다. RED-3/RED-4 는 [ImeInputCoordinator.finalizeComposingIfActive] /
 * [ImeInputCoordinator.resetBufferSilently] 가 [EditorEngine.commitUndoGroup] 을 발화시키지
 * 않는 현재 동작(H3 undo group 미폐쇄)을 검증한다. RED-6 은 H3 로 인해 composing group 이
 * 여러 세션에 걸쳐 폐쇄되지 않고 누적되어, 단일 Undo 가 여러 편집 단위를 한 번에 되돌리는
 * 현재 동작을 검증한다. RED-5 는 문단 경계를 넘는 composing 재정합의 가설적 결함을 다룬다.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class ImeInputCoordinatorTest {

    private lateinit var countingEngine: CountingUndoGroupEditorEngine
    private lateinit var viewModel: EditorViewModel
    private lateinit var coordinator: ImeInputCoordinator

    @Before
    fun setUp() {
        Dispatchers.setMain(UnconfinedTestDispatcher())

        val built = EditorEngineFixtures.singleParagraphDocument("")
        val stubLayoutEngine = StubLayoutEngine().apply {
            // relocateCursor(paragraph split 등)가 resolveCaretPosition 을 null-safe 로
            // 통과하도록 고정 CaretPosition 을 반환한다 — 실 line layout 계산은 Editor
            // 단위 테스트 영역 밖이라 stub 값이면 충분하다.
            stubCaretPosition = CaretPosition(
                pageId = built.permanentPageIds.first(),
                rect = RectEMU(left = 0L, top = 0L, right = 0L, bottom = 0L),
                baselineOffsetEmu = 0L
            )
        }
        val realEngine = EditorEngineImpl(
            layoutEngine = stubLayoutEngine,
            undoStack = DefaultUndoStack(bufferWindowMs = 0L)
        )
        countingEngine = CountingUndoGroupEditorEngine(realEngine)

        viewModel = EditorViewModel(editorEngine = countingEngine, initialDocument = built.document)

        coordinator = ImeInputCoordinator(
            dispatch = viewModel::dispatch,
            notifyComposing = viewModel::notifyComposingStateChanged,
        )
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    // ========================================
    // RED-1 — H1 skew (bare Backspace 후 buffer 미갱신)
    // ========================================

    /**
     * 방향키 finalize(무음) 후 bare Backspace(Handle 분기, buffer 미접촉)를 거치면, 문서는
     * 삭제되지만 buffer 는 삭제 전 composing text 를 그대로 유지한다 — 다음 IME 재편입의
     * baseline 이 문서보다 길어지는 skew(H1) 다.
     */
    @Test
    fun `RED-1 — Handle Backspace 후 buffer 가 문서와 동기화되지 않는다(H1 skew)`() = runTest {
        // 조합 시작 — ㄱ → 가.
        coordinator.onImeValueChange(TextFieldValue(text = "ㄱ", composition = TextRange(0, 1)))
        coordinator.onImeValueChange(TextFieldValue(text = "가", composition = TextRange(0, 1)))
        assertEquals("가", documentText())

        // 방향키 — composing commit guard 가 finalize 를 선행 호출(무음, H3).
        coordinator.finalizeComposingIfActive()

        // bare Backspace — Handle 분기는 dispatch 만 수행하고 buffer 를 접촉하지 않는다.
        coordinator.finalizeComposingIfActive() // guard 재호출(no-op — composition 이미 null)
        viewModel.dispatch(EditorCommand.DeleteBackward)

        assertEquals("문서는 Backspace 로 비워진다", "", documentText())
        assertEquals(
            "Handle 분기 dispatch 후 buffer 는 삭제 전 composing text 를 남기지 않아야 한다 — " +
                "실제로는 Handle 분기가 buffer 를 접촉하지 않아 '가' 가 남는다(H1 skew)",
            "",
            coordinator.bufferValue.text
        )
    }

    // ========================================
    // RED-2 — H1 skew 누적 + 확정 텍스트 침범(H2 좌표 붕괴)
    // ========================================

    /**
     * bare Backspace 3연타(Handle 분기, buffer 미접촉)로 skew 가 누적된 상태에서, IME 가 buffer
     * 좌표(index 1) 기준으로 산출한 `Replace` 가 실제로는 문서 커서(끝) 기준으로 dispatch 되어
     * 이미 확정된 문자를 침범한다(T2 `setComposingRegion` 형).
     */
    @Test
    fun `RED-2 — 3연타 Backspace 후 buffer 좌표 Replace 가 확정 텍스트를 침범한다(H2)`() = runTest {
        // buffer/문서를 "가강가나다"(5자) 로 동기화 — composition null 이라 통지 없음.
        coordinator.onImeValueChange(TextFieldValue(text = "가강가나다", composition = null))
        assertEquals("가강가나다", documentText())
        assertEquals("가강가나다", coordinator.bufferValue.text)

        // bare Backspace ×3(Handle 분기, buffer 미접촉) — 문서 5자 → 2자("가강"), buffer 는 5자 유지.
        repeat(3) {
            coordinator.finalizeComposingIfActive() // guard(no-op — composition 이미 null)
            viewModel.dispatch(EditorCommand.DeleteBackward)
        }
        assertEquals("가강", documentText())
        assertEquals(
            "3연타 Backspace 후에도 buffer 는 삭제 전 5자를 유지한다(H1 skew 누적)",
            "가강가나다",
            coordinator.bufferValue.text
        )

        // setComposingRegion 형 — text 불변, comp 만 buffer index 1 에 설정.
        coordinator.onImeValueChange(
            TextFieldValue(text = "가강가나다", composition = TextRange(1, 2))
        )

        // buffer 좌표(index 1)에서 "강"→"다" Replace 산출 — 문서 커서(끝) 기준으로 dispatch.
        coordinator.onImeValueChange(
            TextFieldValue(text = "가다가나다", composition = TextRange(1, 2))
        )

        assertTrue(
            "확정된 '강' 은 침범(삭제)되지 않아야 한다 — 실제로는 buffer 좌표 Replace 가 " +
                "문서 커서 기준으로 적용되어 삭제된다",
            documentText().contains("강")
        )
    }

    // ========================================
    // RED-3 / RED-4 — H3 undo group 미폐쇄
    // ========================================

    /**
     * 조합 활성 중 방향키(composing commit guard)가 [ImeInputCoordinator.finalizeComposingIfActive]
     * 를 호출하지만, 통지가 없어 undo group 이 폐쇄되지 않는다.
     */
    @Test
    fun `RED-3 — 방향키 finalize 가 undo group 을 폐쇄하지 않는다(H3)`() = runTest {
        coordinator.onImeValueChange(TextFieldValue(text = "ㄱ", composition = TextRange(0, 1)))
        coordinator.onImeValueChange(TextFieldValue(text = "가", composition = TextRange(0, 1)))
        assertTrue("조합 진입 시 group 이 열려야 한다", countingEngine.isUndoGroupActive)

        coordinator.finalizeComposingIfActive()

        assertFalse(
            "방향키 finalize 후 group 이 닫혀야 한다(commit == begin)",
            countingEngine.isUndoGroupActive
        )
        assertEquals(
            "begin/commit 발화 횟수가 균형이어야 한다",
            countingEngine.beginCount,
            countingEngine.commitCount
        )
    }

    /**
     * 조합 활성 중 tap 이 [ImeInputCoordinator.resetBufferSilently] 를 호출하지만, 통지가 없어
     * undo group 이 폐쇄되지 않는다(H3 두 번째 발생 지점).
     */
    @Test
    fun `RED-4 — tap reset 이 undo group 을 폐쇄하지 않는다(H3)`() = runTest {
        coordinator.onImeValueChange(TextFieldValue(text = "ㄱ", composition = TextRange(0, 1)))
        coordinator.onImeValueChange(TextFieldValue(text = "가", composition = TextRange(0, 1)))
        assertTrue("조합 진입 시 group 이 열려야 한다", countingEngine.isUndoGroupActive)

        coordinator.resetBufferSilently()

        assertFalse(
            "tap reset 후 group 이 닫혀야 한다(commit == begin)",
            countingEngine.isUndoGroupActive
        )
        assertEquals(
            "begin/commit 발화 횟수가 균형이어야 한다",
            countingEngine.beginCount,
            countingEngine.commitCount
        )
    }

    // ========================================
    // RED-6 — T4 undo 과도 되돌림 (H3 메가 그룹)
    // ========================================

    /**
     * H3 로 인해 방향키 finalize 가 group 을 폐쇄하지 않으므로, 뒤이은 두 번째 조합 세션이 같은
     * group 에 흡수되어 단일 Ctrl+Z 가 두 세션(가/나)을 모두 되돌린다.
     */
    @Test
    fun `RED-6 — 미폐쇄 group 누적으로 단일 Undo 가 두 조합 세션을 모두 되돌린다(H3 메가 그룹)`() =
        runTest {
            // 첫 세션 — "가".
            coordinator.onImeValueChange(TextFieldValue(text = "ㄱ", composition = TextRange(0, 1)))
            coordinator.onImeValueChange(TextFieldValue(text = "가", composition = TextRange(0, 1)))
            coordinator.finalizeComposingIfActive() // 무음 — group 미폐쇄(H3)

            // 두 번째 세션 — "나" 이어 입력. group 이 여전히 열려 있어 재-begin 되지 않는다.
            coordinator.onImeValueChange(TextFieldValue(text = "가나", composition = TextRange(1, 2)))
            coordinator.finalizeComposingIfActive() // 무음 — group 미폐쇄(H3)

            assertEquals("가나", documentText())

            coordinator.finalizeComposingIfActive() // Undo 선행 guard(no-op)
            viewModel.undo()

            assertEquals(
                "단일 Undo 는 직전 세션('나')만 되돌려야 한다 — 실제로는 미폐쇄 " +
                    "메가 그룹 전체가 되돌려진다",
                "가",
                documentText()
            )
        }

    // ========================================
    // RED-5 — 문단 경계 (미확증 가설, S3)
    // ========================================

    /**
     * 문단 내 조합 중 Enter(Handle, 새 문단 생성) 후, 이전 문단 전체를 여전히 참조하는 buffer(H1)
     * 위에서 산출된 `Replace` 가 새 문단의 paragraph break 를 삭제하고 이전 문단과 병합시키는지
     * 관측한다. Investigation 은 이 시퀀스를 실기기로 확증하지 않았다(미확증 가설, S3) — RED
     * 미관측은 그 자체로 가설 반증이며, 최종 판정은 실기기 manual 로 확정한다.
     */
    @Test
    fun `RED-5 (가설) — Enter 후 buffer 잔재 Replace 가 문단 경계를 넘어 병합을 유발하는지 관측한다`() =
        runTest {
            coordinator.onImeValueChange(TextFieldValue(text = "XY", composition = null))
            coordinator.onImeValueChange(TextFieldValue(text = "XYZ", composition = TextRange(2, 3)))
            assertEquals("XYZ", documentText())

            // Enter — composing commit guard 가 finalize(무음) 후 Handle 이 문단을 분리한다.
            coordinator.finalizeComposingIfActive()
            viewModel.dispatch(EditorCommand.InsertParagraphBreak)

            assertEquals(2, paragraphTexts().size)
            assertEquals("XYZ", paragraphTexts()[0])
            assertEquals("", paragraphTexts()[1])

            // buffer 는 Handle 분기가 접촉하지 않아 이전 문단 전체("XYZ")를 여전히 참조한다.
            coordinator.onImeValueChange(TextFieldValue(text = "XYW", composition = TextRange(2, 3)))

            val paragraphs = paragraphTexts()
            val merged = paragraphs.size == 1
            assertFalse(
                "새 문단이 이전 문단과 병합되지 않아야 한다 — merged=$merged, " +
                    "paragraphs=$paragraphs",
                merged
            )
        }

    // ========================================
    // 헬퍼
    // ========================================

    private fun documentText(): String =
        (viewModel.document.value.pages.first() as PermanentPage)
            .flow.paragraphs.first()
            .runs.joinToString("") { it.text }

    private fun paragraphTexts(): List<String> =
        (viewModel.document.value.pages.first() as PermanentPage)
            .flow.paragraphs
            .map { paragraph -> paragraph.runs.joinToString("") { it.text } }

    /**
     * 실 [EditorEngineImpl] 을 감싸는 delegating counting decorator — 모든 호출을 실 impl 로
     * 위임하고 [beginUndoGroup]/[commitUndoGroup] 발화 횟수만 관측한다. begin/commit 계측을
     * 재구현(replica)하지 않고 실 산출 경로를 그대로 통과시킨다.
     */
    private class CountingUndoGroupEditorEngine(private val delegate: EditorEngine) : EditorEngine {

        var beginCount: Int = 0
            private set

        var commitCount: Int = 0
            private set

        override fun execute(
            document: Document,
            cursor: Cursor,
            selection: Selection,
            command: EditorCommand
        ): EditorResult = delegate.execute(document, cursor, selection, command)

        override fun undo(
            currentDocument: Document,
            currentCursor: Cursor,
            currentSelection: Selection
        ): EditorResult = delegate.undo(currentDocument, currentCursor, currentSelection)

        override fun redo(
            currentDocument: Document,
            currentCursor: Cursor,
            currentSelection: Selection
        ): EditorResult = delegate.redo(currentDocument, currentCursor, currentSelection)

        override fun queryCaretScreenPosition(document: Document, cursor: Cursor): CaretPosition? =
            delegate.queryCaretScreenPosition(document, cursor)

        override fun querySelectionBounds(
            document: Document,
            selection: Selection
        ): List<SelectionFragment> = delegate.querySelectionBounds(document, selection)

        override fun resolveCursorAtPoint(
            document: Document,
            pageId: PageId,
            pointPageLocal: PointEMU
        ): Cursor? = delegate.resolveCursorAtPoint(document, pageId, pointPageLocal)

        override fun beginUndoGroup() {
            beginCount++
            delegate.beginUndoGroup()
        }

        override fun commitUndoGroup() {
            commitCount++
            delegate.commitUndoGroup()
        }

        override fun cancelUndoGroup(): DocumentSnapshot? = delegate.cancelUndoGroup()

        override val isUndoGroupActive: Boolean get() = delegate.isUndoGroupActive

        override val canUndo: Boolean get() = delegate.canUndo

        override val canRedo: Boolean get() = delegate.canRedo
    }
}
