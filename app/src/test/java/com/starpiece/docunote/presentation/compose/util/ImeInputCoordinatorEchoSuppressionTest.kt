package com.starpiece.docunote.presentation.compose.util

import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import com.starpiece.docunote.application.viewmodel.EditorViewModel
import com.starpiece.docunote.domain.document.model.PermanentPage
import com.starpiece.docunote.domain.editor.Cursor
import com.starpiece.docunote.domain.editor.CursorPrecedingText
import com.starpiece.docunote.domain.editor.CursorTarget
import com.starpiece.docunote.domain.editor.DefaultUndoStack
import com.starpiece.docunote.domain.editor.EditorCommand
import com.starpiece.docunote.domain.editor.EditorEngineImpl
import com.starpiece.docunote.domain.editor.MoveDirection
import com.starpiece.docunote.domain.editor.MoveGranularity
import com.starpiece.docunote.domain.editor.fixtures.CountingUndoGroupEditorEngine
import com.starpiece.docunote.domain.editor.fixtures.EditorEngineFixtures
import com.starpiece.docunote.domain.editor.fixtures.StubLayoutEngine
import com.starpiece.docunote.domain.layout.model.CaretPosition
import com.starpiece.docunote.domain.layout.model.RectEMU
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/**
 * 기대 에코 억제([ImeInputCoordinator.onImeValueChange] 의 [isExpectedEcho] 분기) 회귀 방지
 * 하니스 — 실 [EditorViewModel] + 실 [EditorEngineImpl] + [UnconfinedTestDispatcher] 로 구동한다.
 *
 * [ImeInputCoordinatorTest] 와 같은 검증 전략(콜백을 fake 로 채우지 않고 실 프로덕션 경로를
 * 그대로 구동)을 공유하되, 본 파일은 IME 배치 경계 뒤 늦게 도착하는 배치 flush 값이 앱 발
 * 프로그래밍적 버퍼 비움을 그대로 되돌려보낸 "기대 에코" 로 식별돼 dispatch 없이 흡수되는
 * 시나리오(A/D/E 형 + 무장 전제의 호출자 독립성 + 비무장 경로의 대조)를 전담한다.
 *
 * `dispatch` 는 실 [EditorViewModel.dispatch] 로 위임하면서 동시에 호출 목록에 기록하는
 * spy 람다다 — 억제 시 이 목록의 크기 변화(델타)가 0 임을 직접 관측 근거로 쓴다.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class ImeInputCoordinatorEchoSuppressionTest {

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
            dispatch = { command ->
                dispatched += command
                viewModel.dispatch(command)
            },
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
    // EC-1 — A 형(문단 끝 조합 중 Enter) + 후속 조합·Backspace 무침식
    // ========================================

    /**
     * 조합 "안녕하세요" 중 Enter(finalize → IPB → reset) 뒤 늦게 도착하는 배치 flush 에코가
     * 억제되고(①), 새 문단에서의 후속 조합이 정상 착지하며(②), 소프트 Backspace 상당 반복이
     * 이전 문단을 침식하지 않는다(③).
     */
    @Test
    fun `EC-1 — A 형 에코 억제 뒤 후속 조합·Backspace 가 이전 문단을 침식하지 않는다`() = runTest {
        coordinator.onImeValueChange(TextFieldValue(text = "안녕하세요", composition = TextRange(0, 5)))
        coordinator.finalizeComposingIfActive()
        viewModel.dispatch(EditorCommand.InsertParagraphBreak)
        coordinator.resetBuffer()

        // ① 에코 직후 — 억제(dispatch 델타 0), 버퍼 빈 상태.
        val dispatchedBeforeEcho = dispatched.size
        coordinator.onImeValueChange(TextFieldValue(text = "안녕하세요", composition = null))
        assertEquals(listOf("안녕하세요", ""), paragraphTexts())
        assertEquals(
            "억제된 에코는 dispatch 를 유발하지 않아야 한다",
            dispatchedBeforeEcho,
            dispatched.size
        )
        assertEquals("", coordinator.bufferValue.text)

        // ② 후속 조합 착지 — 새 문단 안에서의 순수 삽입.
        coordinator.onImeValueChange(TextFieldValue(text = "가", composition = TextRange(0, 1)))
        assertEquals(listOf("안녕하세요", "가"), paragraphTexts())

        // ③ 소프트 Backspace 상당 2연타 — 첫 타는 "가" 를 지우고, 둘째 타는 이미 빈 버퍼라
        //   IME 자기 필드에 지울 것이 없어 항등(NoChange, dispatch 0)이다. 이전 문단은 불변.
        coordinator.onImeValueChange(TextFieldValue(text = "", composition = null))
        coordinator.onImeValueChange(TextFieldValue(text = "", composition = null))
        assertEquals(
            "소프트 Backspace 반복이 이전 문단을 침식하지 않아야 한다",
            listOf("안녕하세요", ""),
            paragraphTexts()
        )
    }

    // ========================================
    // EC-1b — 무장된 토큰이 살아 있는 동안 정상 조합 연쇄가 오억제되지 않는다
    // ========================================

    /**
     * Enter(finalize → IPB → reset)로 [expectedEcho] 가 "안녕하세요" 로 무장된 직후, 그 값과
     * 전혀 다른 정상 한글 조합 연쇄(ㄱ→가→각→가나)가 도착한다. 매 값이 [isExpectedEcho] 상
     * 거짓이어야 하므로(무장된 토큰과 텍스트가 다르다) 값마다 buffer 에 그대로 반영돼야 한다 —
     * 무장 상태 자체가 뒤이은 정상 조합을 오억제하지 않음을 봉인한다.
     */
    @Test
    fun `EC-1b — 무장된 토큰이 살아 있는 동안 정상 조합 연쇄가 오억제되지 않는다`() = runTest {
        coordinator.onImeValueChange(TextFieldValue(text = "안녕하세요", composition = TextRange(0, 5)))
        coordinator.finalizeComposingIfActive()
        viewModel.dispatch(EditorCommand.InsertParagraphBreak)
        coordinator.resetBuffer()

        val chain = listOf("ㄱ", "가", "각", "가나")
        for (value in chain) {
            val dispatchedBeforeStep = dispatched.size
            coordinator.onImeValueChange(TextFieldValue(text = value, composition = TextRange(0, value.length)))
            assertEquals(
                "정상 조합 값 \"$value\" 이 억제되지 않고 buffer 에 반영돼야 한다",
                value,
                coordinator.bufferValue.text
            )
            assertTrue(
                "정상 조합 값 \"$value\" 이 dispatch 를 유발해야 한다(억제되면 0)",
                dispatched.size > dispatchedBeforeStep
            )
        }

        assertEquals(listOf("안녕하세요", "가나"), paragraphTexts())
    }

    // ========================================
    // EC-2 — D 형(문단 중간 조합 중 Enter)
    // ========================================

    /** 확정 문단 중간에서 조합 중 Enter — 억제 뒤 문단이 조합 위치에서 정확히 분리된다. */
    @Test
    fun `EC-2 — D 형 문단 중간 조합 중 Enter 뒤 에코가 억제된다`() = runTest {
        viewModel.dispatch(EditorCommand.InsertText("가나다라"))
        val moveLeft = EditorCommand.MoveCursor(
            CursorTarget.Direction(MoveDirection.Left, MoveGranularity.Character)
        )
        viewModel.dispatch(moveLeft)
        viewModel.dispatch(moveLeft)

        coordinator.onImeValueChange(TextFieldValue(text = "마", composition = TextRange(0, 1)))
        assertEquals("가나마다라", documentText())

        coordinator.finalizeComposingIfActive()
        viewModel.dispatch(EditorCommand.InsertParagraphBreak)
        coordinator.resetBuffer()

        val dispatchedBeforeEcho = dispatched.size
        coordinator.onImeValueChange(TextFieldValue(text = "마", composition = null))

        assertEquals(listOf("가나마", "다라"), paragraphTexts())
        assertEquals(dispatchedBeforeEcho, dispatched.size)
    }

    // ========================================
    // EC-3 — E 형(이중 finish — 같은 값 2회 도착)
    // ========================================

    /** 무장된 토큰은 소비 횟수 제한이 없어, 같은 에코가 두 번 도착해도 둘 다 억제된다. */
    @Test
    fun `EC-3 — 같은 값이 두 번 도착해도(이중 finish) 둘 다 억제된다`() = runTest {
        coordinator.onImeValueChange(TextFieldValue(text = "안녕하세요", composition = TextRange(0, 5)))
        coordinator.finalizeComposingIfActive()
        viewModel.dispatch(EditorCommand.InsertParagraphBreak)
        coordinator.resetBuffer()

        val dispatchedBeforeEcho = dispatched.size
        coordinator.onImeValueChange(TextFieldValue(text = "안녕하세요", composition = null))
        coordinator.onImeValueChange(TextFieldValue(text = "안녕하세요", composition = null))

        assertEquals(
            "이중 finish 양쪽 모두 억제돼 문단이 무변경이어야 한다",
            listOf("안녕하세요", ""),
            paragraphTexts()
        )
        assertEquals(
            "이중 finish 양쪽 모두 dispatch 를 유발하지 않아야 한다",
            dispatchedBeforeEcho,
            dispatched.size
        )
        assertEquals("", coordinator.bufferValue.text)
    }

    // ========================================
    // EC-4 / EC-4b — N21 순서(flush 가 키 메시지를 앞선다) 단독 · 이중 finish 결합
    // ========================================

    /**
     * flush 가 키보다 먼저 도착하면 finalize(text 보존 close)가 아니라 flush 자체가 staging 을
     * 세운다 — 이어지는 Enter 의 guard finalize 는 이미 닫힌 조합에 대해 no-op 이라 staging 을
     * 지우지 않고, reset 이 그 staging 을 그대로 무장한다.
     */
    @Test
    fun `EC-4 — flush 선행 도착(N21) 뒤 Enter 가 여전히 정상적으로 문단을 분리한다`() = runTest {
        coordinator.onImeValueChange(TextFieldValue(text = "안녕하세요", composition = TextRange(0, 5)))

        val beginBefore = countingEngine.beginCount
        val commitBefore = countingEngine.commitCount

        // flush 선행 도착 — text 동일, composition 만 null. NoChange(dispatch 0)이지만 전이
        // 통지(commitUndoGroup)와 staging 은 updateBuffer 가 그대로 수행한다.
        coordinator.onImeValueChange(TextFieldValue(text = "안녕하세요", composition = null))
        assertEquals(
            "flush 의 set→null 전이가 group 을 정확히 1회 commit 해야 한다",
            commitBefore + 1,
            countingEngine.commitCount
        )
        assertEquals("begin 발화는 늘지 않아야 한다", beginBefore, countingEngine.beginCount)

        // Enter — guard finalize 는 이미 닫힌 조합에 대해 no-op(staging 보존).
        coordinator.finalizeComposingIfActive()
        viewModel.dispatch(EditorCommand.InsertParagraphBreak)
        coordinator.resetBuffer()

        assertEquals(listOf("안녕하세요", ""), paragraphTexts())
        val secondParagraphId = secondParagraphId()
        assertEquals(Cursor(secondParagraphId, 0), viewModel.cursor.value)
        assertEquals("", coordinator.bufferValue.text)
    }

    /**
     * flush 선행 도착 뒤 Enter, 그리고 같은 flush 값이 한 번 더 도착(이중 finish) — 무장 전제가
     * "직전 버퍼 대입이 조합을 닫음"(finalize 든 flush 든)으로 넓어져 있어야, 재도착분이
     * dispatch 없이 흡수된다.
     */
    @Test
    fun `EC-4b — N21 뒤 이중 finish 의 재도착분이 삽입되지 않는다`() = runTest {
        coordinator.onImeValueChange(TextFieldValue(text = "안녕하세요", composition = TextRange(0, 5)))
        coordinator.onImeValueChange(TextFieldValue(text = "안녕하세요", composition = null)) // flush#1 선행

        coordinator.finalizeComposingIfActive() // no-op(staging 보존)
        viewModel.dispatch(EditorCommand.InsertParagraphBreak)
        coordinator.resetBuffer() // flush#1 이 세운 staging 을 무장

        val dispatchedBeforeEcho = dispatched.size
        coordinator.onImeValueChange(TextFieldValue(text = "안녕하세요", composition = null)) // flush#2 재도착

        assertEquals(
            "재도착분(flush#2)이 삽입되지 않아야 한다",
            listOf("안녕하세요", ""),
            paragraphTexts()
        )
        assertEquals("", coordinator.bufferValue.text)
        assertEquals(dispatchedBeforeEcho, dispatched.size)
    }

    // ========================================
    // EC-5 — N13 순서(recomposition 이 flush 를 앞선다 — 빈 값 선행 도착)
    // ========================================

    /** reset 뒤 빈 값이 먼저 도착하면 토큰이 텍스트 불일치로 자연 무효화되고, 이후 새 입력은 정상 착지한다. */
    @Test
    fun `EC-5 — reset 뒤 빈 값 선행 도착이 토큰을 자연 무효화한다`() = runTest {
        coordinator.onImeValueChange(TextFieldValue(text = "안녕하세요", composition = TextRange(0, 5)))
        coordinator.finalizeComposingIfActive()
        viewModel.dispatch(EditorCommand.InsertParagraphBreak)
        coordinator.resetBuffer()

        coordinator.onImeValueChange(TextFieldValue(text = "", composition = null)) // 빈 값 선행 — 토큰 무효화
        coordinator.onImeValueChange(TextFieldValue(text = "ㄱ", composition = TextRange(0, 1)))

        assertEquals(listOf("안녕하세요", "ㄱ"), paragraphTexts())
    }

    // ========================================
    // EC-6 — 비무장 경로 대조군
    // ========================================

    /** tap reset(직전 finalize 없음) · Backspace Handle(finalize no-op) 은 무장하지 않는다. */
    @Test
    fun `EC-6 — 무장되지 않은 경로 뒤 도착한 값은 억제되지 않는다`() = runTest {
        // (a) tap reset — 직전 조합·finalize 없이 reset 만 호출되면 staging 이 없어 무장되지 않는다.
        coordinator.resetBuffer()
        coordinator.onImeValueChange(TextFieldValue(text = "가", composition = null))
        assertEquals("tap reset 뒤 무장되지 않아 정상 삽입돼야 한다", "가", documentText())

        // (b) Backspace Handle — finalize 가 no-op(비조합 중)인 채 dispatch 후 reset 되면
        //   여전히 무장되지 않는다.
        coordinator.finalizeComposingIfActive() // composition 이미 null — no-op
        viewModel.dispatch(EditorCommand.DeleteBackward)
        coordinator.resetBuffer()
        coordinator.onImeValueChange(TextFieldValue(text = "가", composition = null))
        assertEquals(
            "Backspace Handle 뒤에도 무장되지 않아 같은 텍스트가 정상 삽입돼야 한다",
            "가",
            documentText()
        )
    }

    // ========================================
    // EC-7 — I-EE6 프로그래밍적 쓰기 범위 + 억제 시 인스턴스 동일성
    // ========================================

    /**
     * 억제된 값은 buffer 대입 자체가 없어 인스턴스가 그대로 유지되고, 빈 버퍼 재-reset 은 값만
     * 동등하다. finalize 직후의 프로그래밍적 쓰기 값도 `I-EE6` 두 종류(text 보존 close 또는
     * 빈 값) 중 하나임을 함께 단언한다 — 여기서는 조합 텍스트를 보존한 채 composition 만 null
     * 이 되는 전자다.
     */
    @Test
    fun `EC-7 — 억제 시 buffer 인스턴스가 바뀌지 않고, 빈 버퍼 재-reset 은 값만 동등하다`() = runTest {
        coordinator.onImeValueChange(TextFieldValue(text = "안녕하세요", composition = TextRange(0, 5)))
        coordinator.finalizeComposingIfActive()

        assertEquals(
            "finalize 직후 프로그래밍적 쓰기는 조합 텍스트를 보존해야 한다(I-EE6)",
            "안녕하세요",
            coordinator.bufferValue.text
        )
        assertEquals(
            "finalize 직후 composition 은 null 로 닫혀야 한다",
            null,
            coordinator.bufferValue.composition
        )

        viewModel.dispatch(EditorCommand.InsertParagraphBreak)
        coordinator.resetBuffer()

        val bufferBeforeEcho = coordinator.bufferValue
        coordinator.onImeValueChange(TextFieldValue(text = "안녕하세요", composition = null))

        assertTrue(
            "억제된 값은 buffer 대입을 일으키지 않아 인스턴스가 그대로여야 한다",
            coordinator.bufferValue === bufferBeforeEcho
        )

        val emptyBefore = coordinator.bufferValue
        coordinator.resetBuffer()
        assertEquals("빈 버퍼 재-reset 은 값이 동등해야 한다", emptyBefore, coordinator.bufferValue)
    }

    // ========================================
    // EC-8 — Undo 1회로 문단 분리 취소
    // ========================================

    /** 에코 억제 뒤 재편입 entry 가 생기지 않아, 단일 Undo 로 문단 분리가 취소된다. */
    @Test
    fun `EC-8 — 에코 억제 뒤 Undo 1회로 문단 분리가 취소된다`() = runTest {
        coordinator.onImeValueChange(TextFieldValue(text = "안녕하세요", composition = TextRange(0, 5)))
        coordinator.finalizeComposingIfActive()
        viewModel.dispatch(EditorCommand.InsertParagraphBreak)
        coordinator.resetBuffer()
        coordinator.onImeValueChange(TextFieldValue(text = "안녕하세요", composition = null)) // 억제

        viewModel.undo()

        assertEquals(
            "억제로 재편입 entry 가 생기지 않아 Undo 1회로 문단 분리가 취소돼야 한다",
            listOf("안녕하세요"),
            paragraphTexts()
        )
    }

    // ========================================
    // EC-9 — 비-Enter 무장 (호출자 독립성)
    // ========================================

    /** 방향키(Handle 경로: finalize → MoveCursor → reset) 뒤에도 기대 에코가 무장된다. */
    @Test
    fun `EC-9 — 방향키 뒤에도 기대 에코가 무장된다(호출자 독립)`() = runTest {
        coordinator.onImeValueChange(TextFieldValue(text = "안녕하세요", composition = TextRange(0, 5)))

        coordinator.finalizeComposingIfActive()
        viewModel.dispatch(
            EditorCommand.MoveCursor(CursorTarget.Direction(MoveDirection.Left, MoveGranularity.Character))
        )
        coordinator.resetBuffer()

        val dispatchedBeforeEcho = dispatched.size
        coordinator.onImeValueChange(TextFieldValue(text = "안녕하세요", composition = null))

        assertEquals("에코는 억제돼 모델이 바뀌지 않아야 한다", "안녕하세요", documentText())
        assertEquals(
            "억제된 값은 dispatch 를 유발하지 않아야 한다",
            dispatchedBeforeEcho,
            dispatched.size
        )
        assertEquals("", coordinator.bufferValue.text)
    }

    // ========================================
    // EC-10 — 이중 reset(무장 해제) 뒤 재도착 배치 flush 값의 처리
    // ========================================

    /**
     * Enter 뒤 [resetBuffer] 가 [expectedEcho] 를 무장한 직후, 버퍼가 이미 빈 상태에서 다시
     * [resetBuffer] 를 호출하면(예: tap reset 이 Enter 처리 직후 끼어드는 실기기 조합) staging
     * ([closedComposingText])이 이미 소거돼 있어 무장이 갱신되지 않고 풀린다 — 무장 여부는
     * 항상 직전 [resetBuffer] 호출 하나가 소유하며, 그 사이 다른 호출이 끼어들면 이전 무장은
     * 유지되지 않는다. 그 뒤 늦게 도착하는 배치 flush 값은 더 이상 기대 에코로 식별되지 않아
     * 새 입력으로 dispatch 된다 — 데이터 손상(문단 병합·침식)이 아니라 배치 잔존물의 중복
     * 삽입이며, 현재 설계가 수용하는 잔여 창이다.
     */
    @Test
    fun `EC-10 — 이중 reset 뒤 무장이 풀려 재도착한 배치 flush 값이 새 입력으로 삽입된다`() = runTest {
        coordinator.onImeValueChange(TextFieldValue(text = "안녕하세요", composition = TextRange(0, 5)))
        coordinator.finalizeComposingIfActive()
        viewModel.dispatch(EditorCommand.InsertParagraphBreak)
        coordinator.resetBuffer()
        coordinator.resetBuffer() // 이중 reset — 무장 해제.

        coordinator.onImeValueChange(TextFieldValue(text = "안녕하세요", composition = null))

        assertEquals(
            "이중 reset 뒤에는 무장이 풀려 재도착한 배치 flush 값이 새 입력으로 삽입돼야 한다" +
                "(중복 삽입 — 데이터 손상은 아니다)",
            listOf("안녕하세요", "안녕하세요"),
            paragraphTexts()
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

    private fun secondParagraphId() =
        (viewModel.document.value.pages.first() as PermanentPage).flow.paragraphs[1].id

}
