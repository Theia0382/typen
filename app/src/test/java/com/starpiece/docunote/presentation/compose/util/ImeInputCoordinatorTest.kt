package com.starpiece.docunote.presentation.compose.util

import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import com.starpiece.docunote.application.viewmodel.EditorViewModel
import com.starpiece.docunote.domain.document.model.Document
import com.starpiece.docunote.domain.document.model.PageId
import com.starpiece.docunote.domain.document.model.PermanentPage
import com.starpiece.docunote.domain.editor.Cursor
import com.starpiece.docunote.domain.editor.CursorPrecedingText
import com.starpiece.docunote.domain.editor.DefaultUndoStack
import com.starpiece.docunote.domain.editor.DocumentSnapshot
import com.starpiece.docunote.domain.editor.EditorCommand
import com.starpiece.docunote.domain.editor.EditorEngine
import com.starpiece.docunote.domain.editor.EditorEngineImpl
import com.starpiece.docunote.domain.editor.EditorResult
import com.starpiece.docunote.domain.editor.Selection
import com.starpiece.docunote.domain.editor.fixtures.EditorEngineFixtures
import com.starpiece.docunote.domain.editor.fixtures.StubLayoutEngine
import com.starpiece.docunote.domain.layout.LayoutEngine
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
 * [ImeInputCoordinator] 의 회귀 방지 하니스 — 실 [EditorViewModel] + 실 [EditorEngineImpl] +
 * [UnconfinedTestDispatcher] 로 구동한다.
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
 * RED-1/RED-2 는 `Handle` 라우팅 dispatch 직후 [ImeInputCoordinator.resetBuffer] 를 호출해
 * buffer 를 문서와 재정합하는 배선(EditorScreen 의 `Handle` 분기 결선을 그대로 반영)을 검증한다
 * — Backspace 로 문서가 줄어든 뒤 buffer 도 함께 비워져 skew 가 남지 않는다. RED-3/RED-4 는
 * [ImeInputCoordinator.finalizeComposingIfActive] / [ImeInputCoordinator.resetBuffer] 가
 * 내부적으로 `updateBuffer` 를 경유해 composition 전이 시 [EditorEngine.commitUndoGroup] 을
 * 발화시키는 동작을 검증한다. RED-6 은 방향키 finalize 가 매번 group 을 폐쇄하므로 여러 조합
 * 세션에 걸쳐 group 이 누적되지 않아, 단일 Undo 가 직전 세션만 되돌리는 동작을 검증한다. RED-5
 * 는 Enter(Handle) 직후 `resetBuffer` 가 세운 기대 에코 토큰이, 늦게 도착하는 IME 배치 flush
 * 값을 dispatch 없이 흡수해 문단 경계를 넘는 병합이 발생하지 않음을 검증한다.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class ImeInputCoordinatorTest {

    private lateinit var countingEngine: CountingUndoGroupEditorEngine
    private lateinit var viewModel: EditorViewModel
    private lateinit var coordinator: ImeInputCoordinator
    private val dispatched = mutableListOf<EditorCommand>()

    @Before
    fun setUp() {
        Dispatchers.setMain(UnconfinedTestDispatcher())
        dispatched.clear()

        val built = EditorEngineFixtures.singleParagraphDocument("")
        val stubLayoutEngine = StubLayoutEngine().apply {
            // 다른 명령 경로가 resolveCaretPosition 을 참조할 때 null-safe 로 통과하도록 고정
            // CaretPosition 을 반환한다 — 실 line layout 계산은 Editor 단위 테스트 영역 밖이라
            // stub 값이면 충분하다.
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
            dispatch = { command -> dispatched += command; viewModel.dispatch(command) },
            notifyComposing = viewModel::notifyComposingStateChanged,
            observeModel = {
                val ownerCursor = viewModel.cursor.value
                ImeModelObservation(
                    cursor = ownerCursor,
                    documentVersion = viewModel.documentVersion.value,
                    textBeforeCursor = CursorPrecedingText.textBefore(
                        document = viewModel.document.value,
                        cursor = ownerCursor,
                        maxChars = IME_PRECEDING_TEXT_WINDOW,
                    ),
                    windowChars = IME_PRECEDING_TEXT_WINDOW,
                )
            },
        )
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    // ========================================
    // RED-1 — H1 skew 해소 (bare Backspace 후 resetBuffer 로 buffer 재정합)
    // ========================================

    /**
     * 방향키 finalize(commit) 후 bare Backspace(Handle 분기, dispatch 직후 `resetBuffer`)를
     * 거치면, 문서와 buffer 가 모두 비워져 다음 IME 재편입의 baseline 에 skew(H1)가 남지 않는다.
     */
    @Test
    fun `RED-1 — Handle Backspace 후 resetBuffer 로 buffer 가 문서와 재동기화된다(H1 skew 해소)`() =
        runTest {
            // 조합 시작 — ㄱ → 가.
            coordinator.onImeValueChange(TextFieldValue(text = "ㄱ", composition = TextRange(0, 1)))
            coordinator.onImeValueChange(TextFieldValue(text = "가", composition = TextRange(0, 1)))
            assertEquals("가", documentText())

            // 방향키 — composing commit guard 가 finalize 를 선행 호출(mutator 경유 → commit 통지).
            coordinator.finalizeComposingIfActive()

            // bare Backspace — Handle 분기는 dispatch 직후 resetBuffer() 를 호출한다(EditorScreen 배선 반영).
            coordinator.finalizeComposingIfActive() // guard 재호출(no-op — composition 이미 null)
            viewModel.dispatch(EditorCommand.DeleteBackward)
            coordinator.resetBuffer()

            assertEquals("문서는 Backspace 로 비워진다", "", documentText())
            assertEquals(
                "Handle 분기 dispatch 직후 resetBuffer 로 buffer 가 문서와 재정합되어야 한다",
                "",
                coordinator.bufferValue.text
            )
        }

    // ========================================
    // RED-2 — H1 skew 누적 방지 + 확정 텍스트 비침범(H2 좌표 붕괴 방지)
    // ========================================

    /**
     * bare Backspace 3연타(Handle 분기, dispatch 마다 `resetBuffer`)로 buffer 가 매번 문서와
     * 재정합되므로, 뒤이은 T2 `setComposingRegion` 형 재편입(동일 fixture)의 `Replace` 가
     * 이미 확정된 문자를 침범하지 않는다.
     */
    @Test
    fun `RED-2 — 3연타 Backspace 후 buffer 좌표 Replace 가 확정 텍스트를 침범하지 않는다(H2 해소)`() =
        runTest {
            // buffer/문서를 "가강가나다"(5자) 로 동기화 — composition null 이라 통지 없음.
            coordinator.onImeValueChange(TextFieldValue(text = "가강가나다", composition = null))
            assertEquals("가강가나다", documentText())
            assertEquals("가강가나다", coordinator.bufferValue.text)

            // bare Backspace ×3(Handle 분기, dispatch 직후 resetBuffer) — 문서 2자("가강")로 축소,
            // buffer 는 매번 "" 로 재정합되어 skew 가 누적되지 않는다.
            repeat(3) {
                coordinator.finalizeComposingIfActive() // guard(no-op — composition 이미 null)
                viewModel.dispatch(EditorCommand.DeleteBackward)
                coordinator.resetBuffer()
            }
            assertEquals("가강", documentText())
            assertEquals(
                "3연타 Backspace 후 buffer 는 resetBuffer 로 재정합되어 빈 상태여야 한다(H1 skew 미누적)",
                "",
                coordinator.bufferValue.text
            )

            // setComposingRegion 형(동일 fixture) — buffer 가 재정합된 뒤이므로 old="" 대비 전체
            // 삽입으로 산출된다(no-op 텍스트 마킹이 아니라 실제 diff).
            coordinator.onImeValueChange(
                TextFieldValue(text = "가강가나다", composition = TextRange(1, 2))
            )

            // buffer 좌표(index 1)에서 "강"→"다" 로 보이는 이 값은 이제 (a) 규칙상 suffixLength=3
            // 인 MID_BUFFER_EDIT 이다 — 소유자가 바뀌었다: buffer 재정합의 "커서 근방 삭제" 가
            // 아니라, 판정 자체가 버퍼 끝이 아닌 편집을 거부해 확정 텍스트 비침범을 보증한다
            // (P14 — 그래도 사용자 관측 결과는 "확정 텍스트 무침범" 으로 동일하다).
            val dispatchedBeforeLastValue = dispatched.size
            coordinator.onImeValueChange(
                TextFieldValue(text = "가다가나다", composition = TextRange(1, 2))
            )

            assertEquals(
                "MID_BUFFER_EDIT 로 거부된 값은 dispatch 를 유발하지 않아야 한다 — 확정 텍스트 " +
                    "비침범의 소유자가 buffer 재정합에서 건전성 판정으로 이동했다",
                dispatchedBeforeLastValue,
                dispatched.size
            )
            assertEquals(
                "거부된 값은 문서를 바꾸지 않아야 한다(확정된 '강' 포함 전체 텍스트 불변)",
                "가강가강가나다",
                documentText()
            )
            assertEquals(
                "거부 뒤 buffer 는 재동기로 빈 상태여야 한다",
                "",
                coordinator.bufferValue.text
            )
        }

    // ========================================
    // RED-3 / RED-4 — H3 undo group 정상 폐쇄
    // ========================================

    /**
     * 조합 활성 중 방향키(composing commit guard)가 [ImeInputCoordinator.finalizeComposingIfActive]
     * 를 호출하면, 내부 `updateBuffer` 가 composition 전이를 감지해 통지하므로 undo group 이
     * 폐쇄된다.
     */
    @Test
    fun `RED-3 — 방향키 finalize 가 undo group 을 폐쇄한다(H3 해소)`() = runTest {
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
     * 조합 활성 중 tap 이 [ImeInputCoordinator.resetBuffer] 를 호출하면, 내부 `updateBuffer` 가
     * composition 전이를 감지해 통지하므로 undo group 이 폐쇄된다(H3 두 번째 발생 지점 해소).
     */
    @Test
    fun `RED-4 — tap reset 이 undo group 을 폐쇄한다(H3 해소)`() = runTest {
        coordinator.onImeValueChange(TextFieldValue(text = "ㄱ", composition = TextRange(0, 1)))
        coordinator.onImeValueChange(TextFieldValue(text = "가", composition = TextRange(0, 1)))
        assertTrue("조합 진입 시 group 이 열려야 한다", countingEngine.isUndoGroupActive)

        coordinator.resetBuffer()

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
    // RED-6 — T4 undo 과도 되돌림 방지 (메가 그룹 미형성)
    // ========================================

    /**
     * 방향키 finalize 가 매 조합 세션마다 group 을 폐쇄하므로, 두 번째 조합 세션은 새 group 으로
     * 시작하고 단일 Ctrl+Z 는 직전 세션("나")만 되돌린다(메가 그룹 미형성).
     */
    @Test
    fun `RED-6 — 세션별 group 폐쇄로 단일 Undo 가 직전 조합 세션만 되돌린다(메가 그룹 해소)`() =
        runTest {
            // 첫 세션 — "가".
            coordinator.onImeValueChange(TextFieldValue(text = "ㄱ", composition = TextRange(0, 1)))
            coordinator.onImeValueChange(TextFieldValue(text = "가", composition = TextRange(0, 1)))
            coordinator.finalizeComposingIfActive() // 전이 통지 → group 폐쇄(H3 해소)

            // 두 번째 세션 — "나" 이어 입력. 앞선 group 이 이미 닫혀 있어 새 group 으로 시작한다.
            coordinator.onImeValueChange(TextFieldValue(text = "가나", composition = TextRange(1, 2)))
            coordinator.finalizeComposingIfActive() // 전이 통지 → group 폐쇄

            assertEquals("가나", documentText())

            coordinator.finalizeComposingIfActive() // Undo 선행 guard(no-op — composition 이미 null)
            viewModel.undo()

            assertEquals(
                "단일 Undo 는 직전 세션('나')만 되돌려야 한다",
                "가",
                documentText()
            )
        }

    // ========================================
    // RED-5 — 문단 경계 재정합 + 늦은 배치 flush 에코 억제
    // ========================================

    /**
     * 문단 내 조합 중 Enter(Handle, 새 문단 생성) 직후 `finalizeComposingIfActive` 가 text 를
     * 보존한 채 조합을 닫아 staging 을 세우고, `resetBuffer` 가 그 staging 을 기대 에코로
     * 무장한다. IME 의 배치 flush 가 늦게 도착해 직전에 닫힌 텍스트 전량이 composition 없이
     * 그대로 재도착해도, 기대 에코 판정이 그 값을 dispatch·버퍼 대입 없이 흡수하므로 문단 병합이
     * 발생하지 않는다.
     */
    @Test
    fun `RED-5 — Enter 뒤 늦은 배치 flush 에코가 억제되어 문단 병합이 발생하지 않는다`() =
        runTest {
            coordinator.onImeValueChange(TextFieldValue(text = "XYZ", composition = TextRange(0, 3)))
            assertEquals("XYZ", documentText())

            // Enter — composing commit guard 가 finalize(text 보존 close → staging) 후 Handle 이
            // 문단을 분리하고 dispatch 직후 resetBuffer() 를 호출한다(무장: expectedEcho="XYZ").
            coordinator.finalizeComposingIfActive()
            viewModel.dispatch(EditorCommand.InsertParagraphBreak)
            coordinator.resetBuffer()

            assertEquals(2, paragraphTexts().size)
            assertEquals("XYZ", paragraphTexts()[0])
            assertEquals("", paragraphTexts()[1])
            val secondParagraphId = (viewModel.document.value.pages.first() as PermanentPage)
                .flow.paragraphs[1].id
            assertEquals(Cursor(secondParagraphId, 0), viewModel.cursor.value)

            // IME 배치 flush 가 늦게 도착 — 직전 finalize 가 닫은 텍스트 전량이 composition 없이
            // 첫 값으로 도착한다. 기대 에코 토큰이 무장돼 있으므로 흡수(SuppressEcho)된다.
            coordinator.onImeValueChange(TextFieldValue(text = "XYZ", composition = null))

            assertEquals(
                "늦은 에코는 억제되어 문단이 병합되지 않아야 한다",
                listOf("XYZ", ""),
                paragraphTexts()
            )
            assertEquals(Cursor(secondParagraphId, 0), viewModel.cursor.value)
            assertEquals(
                "억제된 값은 buffer 대입을 일으키지 않아 buffer 가 빈 상태를 유지해야 한다",
                "",
                coordinator.bufferValue.text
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

        override fun rebindLayoutEngine(layoutEngine: LayoutEngine) =
            delegate.rebindLayoutEngine(layoutEngine)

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
