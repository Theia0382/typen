package com.starpiece.typen.presentation.compose.util

import com.starpiece.typen.document.Emu
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import com.starpiece.typen.application.viewmodel.EditorViewModel
import com.starpiece.typen.document.ParagraphId
import com.starpiece.typen.document.model.PermanentPage
import com.starpiece.typen.document.CaretPosition
import com.starpiece.typen.domain.editor.Cursor
import com.starpiece.typen.domain.editor.CursorTarget
import com.starpiece.typen.domain.editor.DefaultUndoStack
import com.starpiece.typen.domain.editor.EditorCommand
import com.starpiece.typen.domain.editor.EditorEngineImpl
import com.starpiece.typen.domain.editor.MoveDirection
import com.starpiece.typen.domain.editor.MoveGranularity
import com.starpiece.typen.domain.editor.Selection
import com.starpiece.typen.domain.editor.TextFormatPatch
import com.starpiece.typen.domain.editor.fixtures.EditorEngineFixtures
import com.starpiece.typen.domain.editor.fixtures.StubLayoutEngine
import com.starpiece.typen.document.RectEMU
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import com.starpiece.typen.document.model.domain.testing.TestBodies
import com.starpiece.typen.document.layout.domain.DefaultElementPageTranslation

/**
 * [ImeInputCoordinator.composingRange] 의 종단 가드 — 조합 중인 글자의 모델 범위.
 *
 * 화면은 이 범위 아래에 조합 구간 표지(밑줄)를 긋는다. 범위는 조합 중 서식 즉시 적용과 같은 판정
 * ([compositionFormatLength] — 조합 구간이 버퍼 끝에 붙어 있고 · 직전 재기준선이 지금 관측과 같고 ·
 * 모델 커서 직전 텍스트가 버퍼로 끝날 때만 성립)으로 정하고, 커서는 그 판정에 쓴 관측의 커서다.
 * 판정이 성립하지 않으면 `null` 이다 — 표지를 그리지 않는다.
 *
 * # 결선
 *
 * [ImeComposingFormatEndToEndTest] 와 같다 — `dispatch` = 실 [EditorViewModel.dispatch],
 * `notifyComposing` = 실 [EditorViewModel.notifyComposingStateChanged], `observeModel` = 실
 * `imeModelObserver()`, 실 [EditorEngineImpl] + [StubLayoutEngine], [UnconfinedTestDispatcher]
 * (프로덕션 `Main.immediate` 동기 완주 재현). IME 값은 `TextFieldValue(text, 끝 선택, composition)`.
 *
 * # 오라클
 *
 * 범위의 (문단, 시작 offset, 끝 offset) 세 값 — 수기 리터럴. [Selection] 전체 `equals` 로 비교하지
 * 않는다: [Cursor] 는 affinity 를 성분으로 가진 값이고 끝 커서는 엔진이 정한 관측 커서라, 전체
 * 비교는 affinity 차이만으로 실패할 수 있다.
 *
 * # 다리
 *
 * - **G1~G7**: 조합 중 — 음절(HoneyBoard 형상) · 다음 음절 · 앞 글자 뒤 · 단어(Gboard 형상) ·
 *   조합 중 서식 적용 직후(재기준선을 다시 잡은 뒤에도 같은 범위) · 영문 조합 형상.
 * - **L1~L4** (대조 — 판정 불성립): 조합 확정 뒤 · 조합 구간이 버퍼 끝이 아님 · 조합 없음 ·
 *   coordinator 를 거치지 않고 커서가 밖에서 옮겨짐(판정 조건 3 단독 — 옮긴 자리의 직전 텍스트는
 *   우연히 버퍼로 끝난다).
 */
@OptIn(ExperimentalCoroutinesApi::class)
class ImeInputCoordinatorComposingRangeTest {

    private lateinit var viewModel: EditorViewModel
    private lateinit var coordinator: ImeInputCoordinator

    @Before
    fun setUp() {
        Dispatchers.setMain(UnconfinedTestDispatcher())
        val built = EditorEngineFixtures.singleParagraphDocument("")
        val stubLayoutEngine = StubLayoutEngine().apply {
            stubCaretPosition = CaretPosition(
                pageId = built.permanentPageIds.first(),
                rect = RectEMU(left = Emu(0L), top = Emu(0L), right = Emu(0L), bottom = Emu(0L)),
                baselineOffsetEmu = Emu(0L)
            )
        }
        viewModel = EditorViewModel(
            editorEngine = EditorEngineImpl(stubLayoutEngine, DefaultUndoStack(bufferWindowMs = 0L), pageTranslation = DefaultElementPageTranslation()),
            initialDocument = built.document,
            initialBodies = TestBodies.store
        )
        coordinator = ImeInputCoordinator(
            dispatch = viewModel::dispatch,
            notifyComposing = viewModel::notifyComposingStateChanged,
            observeModel = viewModel.imeModelObserver(),
        )
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    // ---------------------------------------------------------------- helpers

    /** IME 가 보낸 값 — 선택은 text 끝, [composition] 이 null 이면 조합 없음. */
    private fun ime(text: String, composition: TextRange?) {
        coordinator.onImeValueChange(
            TextFieldValue(text = text, selection = TextRange(text.length), composition = composition)
        )
    }

    /** 커서를 첫 문단 [offset] 에 두고 IME 버퍼를 비운다(tap 배치와 같은 재정합). */
    private fun placeCursor(offset: Int) {
        val cursor = Cursor(viewModel.cursor.value.paragraphId, offset)
        viewModel.setDocument(viewModel.document.value, cursor, Selection.collapsed(cursor))
        coordinator.resetBuffer()
    }

    private fun paragraphId(): ParagraphId =
        (viewModel.document.value.pages.first() as PermanentPage).flow.paragraphs.first().id

    /** 범위가 있고 그 (문단, 시작, 끝) 이 [start]·[end] 인지 단언한다. */
    private fun assertRange(start: Int, end: Int) {
        val range = coordinator.composingRange()
        assertNotNull("조합 중이면 범위가 있어야 한다", range)
        range!!
        assertEquals("시작 문단", paragraphId(), range.anchor.paragraphId)
        assertEquals("끝 문단", paragraphId(), range.focus.paragraphId)
        assertEquals("시작 offset", start, range.anchor.charOffset)
        assertEquals("끝 offset", end, range.focus.charOffset)
    }

    // ---------------------------------------------------------------- G 조합 중

    @Test
    fun `G1 빈 문단의 첫 자모 조합은 그 한 글자다`() {
        ime("ㄱ", TextRange(0, 1))

        assertRange(start = 0, end = 1)
    }

    @Test
    fun `G2 자모가 음절로 바뀌어도 그 한 글자다`() {
        ime("ㄱ", TextRange(0, 1))
        ime("가", TextRange(0, 1))

        assertRange(start = 0, end = 1)
    }

    @Test
    fun `G3 다음 음절로 넘어가면 범위가 새 음절로 옮겨 간다`() {
        ime("ㄱ", TextRange(0, 1))
        ime("가", TextRange(0, 1))
        ime("가ㄴ", TextRange(1, 2))
        ime("가나", TextRange(1, 2))

        assertRange(start = 1, end = 2)
    }

    @Test
    fun `G4 앞 글자 뒤 조합은 그 뒤 한 글자다`() {
        ime("abc", null)
        ime("abcㄱ", TextRange(3, 4))

        assertRange(start = 3, end = 4)
    }

    @Test
    fun `G5 단어 단위 조합은 단어 전체다`() {
        ime("안", TextRange(0, 1))
        ime("안녕", TextRange(0, 2))

        assertRange(start = 0, end = 2)
    }

    @Test
    fun `G6 조합 중 서식 적용 직후에도 같은 범위다`() {
        ime("가", TextRange(0, 1))
        // 전제 — 서식이 조합 구간에 실제로 입혀져 재기준선이 다시 잡혀야 이 다리가 그 뒤의 범위를 잰다.
        assertTrue(
            "조합 중 서식이 조합 구간에 적용돼야 한다",
            coordinator.applyFormatToComposition(TextFormatPatch(bold = true))
        )

        assertRange(start = 0, end = 1)
    }

    @Test
    fun `G7 영문 조합 형상도 조합 구간 전체다`() {
        ime("h", TextRange(0, 1))
        ime("he", TextRange(0, 2))

        assertRange(start = 0, end = 2)
    }

    // ---------------------------------------------------------------- L 대조 — 판정 불성립

    @Test
    fun `L1 조합을 확정하면 범위가 없다`() {
        ime("가", TextRange(0, 1))
        coordinator.finalizeComposingIfActive()

        assertNull(coordinator.composingRange())
    }

    @Test
    fun `L2 조합 구간이 버퍼 끝이 아니면 범위가 없다`() {
        ime("가나", TextRange(0, 1))

        assertNull(coordinator.composingRange())
    }

    @Test
    fun `L3 조합 없는 입력은 범위가 없다`() {
        ime("a", null)

        assertNull(coordinator.composingRange())
    }

    @Test
    fun `L4 커서가 밖에서 옮겨지면 범위가 없다`() {
        ime("가", null)
        placeCursor(1)
        ime("가", TextRange(0, 1))
        viewModel.dispatch(
            EditorCommand.MoveCursor(CursorTarget.Direction(MoveDirection.Left, MoveGranularity.Character))
        )

        assertEquals("밖 이동 뒤 커서", 1, viewModel.cursor.value.charOffset)
        assertNull(coordinator.composingRange())
    }
}
