package com.starpiece.typen.application.viewmodel

import com.starpiece.typen.document.model.PermanentPage
import com.starpiece.typen.document.TextFormat
import com.starpiece.typen.domain.editor.Cursor
import com.starpiece.typen.domain.editor.DefaultUndoStack
import com.starpiece.typen.domain.editor.EditorCommand
import com.starpiece.typen.domain.editor.EditorEngineImpl
import com.starpiece.typen.domain.editor.Selection
import com.starpiece.typen.domain.editor.TextFormatPatch
import com.starpiece.typen.domain.editor.fixtures.EditorEngineFixtures
import com.starpiece.typen.domain.editor.fixtures.StubLayoutEngine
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
import com.starpiece.typen.document.model.domain.testing.TestBodies
import com.starpiece.typen.document.layout.domain.DefaultElementPageTranslation

/**
 * [EditorViewModel] 의 대기 서식(pendingFormat) 처리와 커서 앞 N자 명령 —
 * [EditorCommand.ReplaceTextBeforeCursor] · [EditorCommand.ApplyTextFormatToPrecedingText] — 의 결합.
 *
 * 실 [EditorEngineImpl] + [StubLayoutEngine] 을 백킹해 결과 문서의 Run 서식을 직접 관측한다(엔진을
 * mock 하면 주입한 문서를 다시 확인하는 오라클이 된다). 서식 리터럴은 테스트가 독립적으로 정한 값이다.
 *
 * - V1: 대체 명령의 대기 서식 소비 base 는 대체 범위의 **첫** 글자 서식이다 — 첫 글자(ITALIC)와
 *   마지막 글자(PLAIN) 서식을 갈라 두어, 마지막 글자 base 로 계산하면 다른 값이 나오게 한다.
 * - V2: 대기 서식이 없으면 대체는 엔진이 잇는 서식(대체 범위 첫 글자) 그대로다.
 * - V3: 조합 중 서식 변경은 대기 서식을 지우지 않는다.
 * - V4 (대조): 사용자 삭제(`DeleteBackward`)는 여전히 대기 서식을 지운다.
 * - V5: 대체 범위가 커서 문단 밖이면(엔진 사전조건 위반 — `NoOp`) 대체 명령은 대기 서식을 소비하지도
 *   지우지도 않는다 — 소비가 일어나지 않는 갈래라 해제 판정의 대체 명령 `false` 갈래가 관측된다(소비가
 *   일어나면 대기 서식은 해제 판정과 무관하게 비워져 그 갈래가 결과에 드러나지 않는다).
 */
@OptIn(ExperimentalCoroutinesApi::class)
class EditorViewModelPrecedingTextCommandsTest {

    @Before
    fun setUp() {
        Dispatchers.setMain(UnconfinedTestDispatcher())
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    /** `x`(ITALIC) `y`(PLAIN) 한 문단, 커서는 문단 끝(offset 2). */
    private fun viewModelAtEndOfXy(): EditorViewModel {
        val built = EditorEngineFixtures.singleParagraphMultiRunDocument(listOf("x" to ITALIC, "y" to PLAIN))
        val viewModel = EditorViewModel(
            editorEngine = EditorEngineImpl(
                layoutEngine = StubLayoutEngine(),
                undoStack = DefaultUndoStack(bufferWindowMs = 0L),
                pageTranslation = DefaultElementPageTranslation()
            ),
            initialDocument = built.document,
            initialBodies = TestBodies.store
        )
        val cursor = Cursor(built.paragraphIds.first(), 2)
        viewModel.setDocument(built.document, cursor, Selection.collapsed(cursor))
        return viewModel
    }

    private fun EditorViewModel.runs(): List<Pair<String, TextFormat>> =
        (document.value.pages.first() as PermanentPage).flow.paragraphs.first().runs
            .filter { it.text.isNotEmpty() }
            .map { it.text to it.format }

    @Test
    fun `V1 대체 명령은 대체 범위 첫 글자 서식 위에 대기 서식을 얹어 소비한다`() {
        val viewModel = viewModelAtEndOfXy()
        viewModel.dispatch(EditorCommand.ApplyTextFormat(TextFormatPatch(bold = true)))

        viewModel.dispatch(EditorCommand.ReplaceTextBeforeCursor(removedCount = 2, text = "zz", overrideFormat = null))

        assertEquals(listOf("zz" to ITALIC_BOLD), viewModel.runs())
        assertNull("대체가 대기 서식을 소비해야 한다", viewModel.pendingFormat.value)
    }

    @Test
    fun `V2 대기 서식이 없으면 대체는 대체 범위 첫 글자 서식을 잇는다`() {
        val viewModel = viewModelAtEndOfXy()

        viewModel.dispatch(EditorCommand.ReplaceTextBeforeCursor(removedCount = 1, text = "z", overrideFormat = null))

        assertEquals(listOf("x" to ITALIC, "z" to PLAIN), viewModel.runs())
        assertNull(viewModel.pendingFormat.value)
    }

    @Test
    fun `V3 조합 중 서식 변경은 대기 서식을 지우지 않는다`() {
        val viewModel = viewModelAtEndOfXy()
        viewModel.dispatch(EditorCommand.ApplyTextFormat(TextFormatPatch(bold = true)))

        viewModel.dispatch(
            EditorCommand.ApplyTextFormatToPrecedingText(length = 1, patch = TextFormatPatch(underline = true))
        )

        assertEquals(listOf("x" to ITALIC, "y" to PLAIN_UNDERLINE), viewModel.runs())
        assertEquals(TextFormatPatch(bold = true), viewModel.pendingFormat.value)
    }

    @Test
    fun `V4 사용자 DeleteBackward 는 대기 서식을 지운다`() {
        val viewModel = viewModelAtEndOfXy()
        viewModel.dispatch(EditorCommand.ApplyTextFormat(TextFormatPatch(bold = true)))

        viewModel.dispatch(EditorCommand.DeleteBackward)

        assertEquals(listOf("x" to ITALIC), viewModel.runs())
        assertNull(viewModel.pendingFormat.value)
    }

    @Test
    fun `V5 대체 범위가 커서 문단 밖이면 대체 명령은 대기 서식을 그대로 둔다`() {
        val viewModel = viewModelAtEndOfXy()
        viewModel.dispatch(EditorCommand.ApplyTextFormat(TextFormatPatch(bold = true)))

        viewModel.dispatch(EditorCommand.ReplaceTextBeforeCursor(removedCount = 3, text = "z", overrideFormat = null))

        assertEquals(listOf("x" to ITALIC, "y" to PLAIN), viewModel.runs())
        assertEquals(TextFormatPatch(bold = true), viewModel.pendingFormat.value)
    }

    private companion object {
        private val ITALIC = TextFormat(italic = true, fontSize = 88, color = 0xFF224466.toInt())
        private val ITALIC_BOLD = TextFormat(italic = true, bold = true, fontSize = 88, color = 0xFF224466.toInt())
        private val PLAIN = TextFormat(fontSize = 60)
        private val PLAIN_UNDERLINE = TextFormat(fontSize = 60, underline = true)
    }
}
