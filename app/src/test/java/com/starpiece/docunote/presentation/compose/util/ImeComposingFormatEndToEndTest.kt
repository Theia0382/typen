package com.starpiece.docunote.presentation.compose.util

import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import com.starpiece.docunote.application.viewmodel.EditorViewModel
import com.starpiece.docunote.domain.document.model.PermanentPage
import com.starpiece.docunote.domain.editor.Cursor
import com.starpiece.docunote.domain.editor.DefaultUndoStack
import com.starpiece.docunote.domain.editor.EditorEngineImpl
import com.starpiece.docunote.domain.editor.Selection
import com.starpiece.docunote.domain.editor.TextFormatPatch
import com.starpiece.docunote.domain.editor.fixtures.EditorEngineFixtures
import com.starpiece.docunote.domain.editor.fixtures.StubLayoutEngine
import com.starpiece.docunote.domain.layout.model.CaretPosition
import com.starpiece.docunote.domain.layout.model.RectEMU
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
import com.starpiece.docunote.TestBodies

/**
 * 한글 IME 조합 입력과 커서 서식(대기 서식 · 조합 중 서식 변경)의 종단 가드.
 *
 * # 결선
 *
 * [ImeInputCoordinatorTest] 와 같다 — `dispatch` = 실 [EditorViewModel.dispatch], `notifyComposing` =
 * 실 [EditorViewModel.notifyComposingStateChanged], `observeModel` = 실 `imeModelObserver()`, 실
 * [EditorEngineImpl] + [StubLayoutEngine], [UnconfinedTestDispatcher](프로덕션 `Main.immediate` 동기
 * 완주 재현). IME 값은 [ImeInputCoordinator.onImeValueChange] 에 `TextFieldValue(text, 끝 선택,
 * composition)` 으로 넣는다. 툴바 서식 변경은 화면과 같은 진입점 [applyToolbarTextFormat] 을 부른다
 * (`EditorScreen` 이 `editorViewModel::dispatch` 를 넘기는 것과 같이 `viewModel::dispatch` 를 넘긴다).
 *
 * # 오라클
 *
 * 결과 문단의 Run 목록 (text, bold) — 글자 크기 다리는 (text, fontSize) — 수기 리터럴이다.
 *
 * # 다리
 *
 * - **G1** (조합 전 · 확정 뒤에 켬, 조합 밖 대체): 조합 갱신이 대체된 글자의 서식을 이어야 한다.
 * - **G2** (조합 중에 켬): 누르는 즉시 조합 중인 글자에 서식이 입혀지고, 이후 조합 갱신 · 확정에서
 *   유지돼야 한다(조합 중인 글자를 선택된 텍스트처럼 다룬다).
 * - **G3**: 조합 중 서식 변경 직후의 조합 갱신이 거부되지 않아 조합이 이어진다.
 * - **L** (대조): 결함 조건(문단에 다른 글자가 있음 · 조합 중에 켬)만 비켜 간 이웃 입력.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class ImeComposingFormatEndToEndTest {

    private lateinit var viewModel: EditorViewModel
    private lateinit var coordinator: ImeInputCoordinator

    @Before
    fun setUp() {
        Dispatchers.setMain(UnconfinedTestDispatcher())
        val built = EditorEngineFixtures.singleParagraphDocument("")
        val stubLayoutEngine = StubLayoutEngine().apply {
            stubCaretPosition = CaretPosition(
                pageId = built.permanentPageIds.first(),
                rect = RectEMU(left = 0L, top = 0L, right = 0L, bottom = 0L),
                baselineOffsetEmu = 0L
            )
        }
        viewModel = EditorViewModel(
            editorEngine = EditorEngineImpl(stubLayoutEngine, DefaultUndoStack(bufferWindowMs = 0L)),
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

    /** 툴바 서식 변경 — 화면과 같은 라우팅 진입점. */
    private fun toolbar(patch: TextFormatPatch) {
        applyToolbarTextFormat(patch, coordinator, viewModel::dispatch)
    }

    private val bold = TextFormatPatch(bold = true)

    /** 커서를 첫 문단 [offset] 에 두고 IME 버퍼를 비운다(tap 배치와 같은 재정합). */
    private fun placeCursor(offset: Int) {
        val cursor = Cursor(viewModel.cursor.value.paragraphId, offset)
        viewModel.setDocument(viewModel.document.value, cursor, Selection.collapsed(cursor))
        coordinator.resetBuffer()
    }

    private fun paragraph() = (viewModel.document.value.pages.first() as PermanentPage).flow.paragraphs.first()

    private fun boldRuns(): List<Pair<String, Boolean>> =
        paragraph().runs.filter { it.text.isNotEmpty() }.map { it.text to it.format.bold }

    private fun sizeRuns(): List<Pair<String, Int>> =
        paragraph().runs.filter { it.text.isNotEmpty() }.map { it.text to it.format.fontSize }

    private fun paragraphText(): String = paragraph().runs.joinToString("") { it.text }

    // ---------------------------------------------------------------- G1 조합 전 · 확정 뒤

    @Test
    fun `G1-a 앞 글자 뒤 굵게 후 조합하면 완성 음절이 굵게다`() {
        ime("abc", null)
        toolbar(bold)
        ime("abcㄱ", TextRange(3, 4))
        ime("abc가", TextRange(3, 4))
        ime("abc가", null)

        assertEquals(listOf("abc" to false, "가" to true), boldRuns())
    }

    @Test
    fun `G1-b 문단 중간에서 굵게 후 조합하면 완성 음절만 굵게다`() {
        ime("ac", null)
        placeCursor(1)
        toolbar(bold)
        ime("ㄱ", TextRange(0, 1))
        ime("가", TextRange(0, 1))
        ime("가", null)

        assertEquals(listOf("a" to false, "가" to true, "c" to false), boldRuns())
    }

    @Test
    fun `G1-c 문단 선두에서 굵게 후 조합하면 완성 음절이 굵게다`() {
        ime("xyz", null)
        placeCursor(0)
        toolbar(bold)
        ime("ㄱ", TextRange(0, 1))
        ime("가", TextRange(0, 1))
        ime("가", null)

        assertEquals(listOf("가" to true, "xyz" to false), boldRuns())
    }

    @Test
    fun `G1-d 음절 확정 뒤 굵게 후 다음 음절이 굵게다`() {
        ime("ㄱ", TextRange(0, 1))
        ime("가", TextRange(0, 1))
        ime("가", null)
        toolbar(bold)
        ime("가ㄴ", TextRange(1, 2))
        ime("가나", TextRange(1, 2))
        ime("가나", null)

        assertEquals(listOf("가" to false, "나" to true), boldRuns())
    }

    @Test
    fun `G1-e 앞 글자 뒤 글자 크기 변경 후 조합하면 완성 음절이 그 크기다`() {
        ime("abc", null)
        toolbar(TextFormatPatch(fontSize = 48))
        ime("abcㄱ", TextRange(3, 4))
        ime("abc가", TextRange(3, 4))
        ime("abc가", null)

        assertEquals(listOf("abc" to 22, "가" to 48), sizeRuns())
    }

    @Test
    fun `G1-f 조합 없는 대체가 대기 서식을 소비해 대체 글자가 굵게다`() {
        ime("abc", null)
        toolbar(bold)
        ime("abX", null)

        assertEquals(listOf("ab" to false, "X" to true), boldRuns())
        assertNull("대체가 대기 서식을 소비해야 한다", viewModel.pendingFormat.value)
    }

    // ---------------------------------------------------------------- G2 조합 중에 켬

    @Test
    fun `G2-a 조합 중 굵게를 누르면 즉시 조합 중인 글자가 굵게다`() {
        ime("abc", null)
        ime("abcㄱ", TextRange(3, 4))
        toolbar(bold)

        assertEquals(listOf("abc" to false, "ㄱ" to true), boldRuns())
    }

    @Test
    fun `G2-b 조합 중 굵게 후 조합 갱신과 확정에서 굵게가 유지된다`() {
        ime("abc", null)
        ime("abcㄱ", TextRange(3, 4))
        toolbar(bold)
        ime("abc가", TextRange(3, 4))
        ime("abc가", null)

        assertEquals(listOf("abc" to false, "가" to true), boldRuns())
    }

    @Test
    fun `G2-c 조합 중 굵게 후 갱신 없이 스페이스로 확정해도 그 음절과 스페이스가 굵게다`() {
        ime("abc", null)
        ime("abc가", TextRange(3, 4))
        toolbar(bold)
        ime("abc가 ", null)

        assertEquals(listOf("abc" to false, "가 " to true), boldRuns())
    }

    @Test
    fun `G2-d 조합 중 굵게 후 받침과 다음 음절까지 굵게다`() {
        ime("abc", null)
        ime("abc가", TextRange(3, 4))
        toolbar(bold)
        ime("abc간", TextRange(3, 4))
        ime("abc가나", TextRange(4, 5))
        ime("abc가나", null)

        assertEquals(listOf("abc" to false, "가나" to true), boldRuns())
    }

    @Test
    fun `G2-e 영문 단어 조합 중 굵게를 누르면 즉시 그때까지 친 단어가 굵게다`() {
        ime("hel", TextRange(0, 3))
        toolbar(bold)

        assertEquals(listOf("hel" to true), boldRuns())
    }

    // ---------------------------------------------------------------- G3 조합 유지

    @Test
    fun `G3 조합 중 서식 변경 직후의 조합 갱신이 거부되지 않는다`() {
        ime("abc", null)
        ime("abcㄱ", TextRange(3, 4))
        toolbar(bold)
        ime("abc가", TextRange(3, 4))

        assertEquals("조합 갱신이 문서에 반영돼야 한다", "abc가", paragraphText())
        assertEquals("버퍼가 재동기로 비워지지 않아야 한다", "abc가", coordinator.bufferValue.text)
    }

    // ---------------------------------------------------------------- L 대조

    @Test
    fun `L1 빈 문단에서 굵게 후 조합하면 굵게다`() {
        toolbar(bold)
        ime("ㄱ", TextRange(0, 1))
        ime("가", TextRange(0, 1))
        ime("가", null)

        assertEquals(listOf("가" to true), boldRuns())
    }

    @Test
    fun `L2 빈 문단에서 굵게 후 조합 없는 영문은 굵게다`() {
        toolbar(bold)
        ime("a", null)
        ime("ab", null)

        assertEquals(listOf("ab" to true), boldRuns())
    }

    @Test
    fun `L3 빈 문단에서 굵게 후 조합하는 영문은 굵게다`() {
        toolbar(bold)
        ime("a", TextRange(0, 1))
        ime("ab", TextRange(0, 2))
        ime("ab", null)

        assertEquals(listOf("ab" to true), boldRuns())
    }

    @Test
    fun `L4 조합 없는 상태에서 굵게 후 다음 글자만 굵게다`() {
        ime("abc", null)
        toolbar(bold)
        ime("abcd", null)

        assertEquals(listOf("abc" to false, "d" to true), boldRuns())
    }

    @Test
    fun `L5 빈 문단에서 굵게 후 두 음절 조합은 굵게다`() {
        toolbar(bold)
        ime("ㄱ", TextRange(0, 1))
        ime("가", TextRange(0, 1))
        ime("간", TextRange(0, 1))
        ime("가나", TextRange(1, 2))
        ime("가나", null)

        assertEquals(listOf("가나" to true), boldRuns())
    }
}
