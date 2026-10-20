package com.starpiece.docunote.presentation.compose.screens.editor

import android.content.Context
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.test.core.app.ApplicationProvider
import com.google.common.truth.Truth.assertWithMessage
import com.starpiece.docunote.BaseTest
import com.starpiece.docunote.application.viewmodel.EditorViewModel
import com.starpiece.docunote.application.viewmodel.PreparedPaste
import com.starpiece.docunote.data.serializer.clipboard.JsonFlowFragmentCodec
import com.starpiece.docunote.domain.document.findParagraph
import com.starpiece.docunote.domain.document.model.FormulaPiece
import com.starpiece.docunote.domain.document.model.Paragraph
import com.starpiece.docunote.domain.document.model.ParagraphId
import com.starpiece.docunote.domain.document.model.Run
import com.starpiece.docunote.domain.document.model.TextFormat
import com.starpiece.docunote.domain.document.plainText
import com.starpiece.docunote.domain.editor.Cursor
import com.starpiece.docunote.domain.editor.EditorCommand
import com.starpiece.docunote.domain.editor.Selection
import com.starpiece.docunote.domain.formula.FormulaDisplay
import com.starpiece.docunote.presentation.compose.util.ImeInputCoordinator
import io.mockk.mockk
import io.mockk.verifyOrder
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * 수식 클립보드 종단 왕복 — 실 [EditorScreenHost] · 실 [EditorViewModel] · 실 [SystemTextClipboardHost] · 실
 * [JsonFlowFragmentCodec] 로 복사 → 붙여넣기 준비(작업 스레드) → 편집 화면 수집 → hub 적용까지 지나 문서에 수식이 되돌아오는지
 * 본다(ADR-0295). host 단위 테스트는 mock ViewModel 이라 `pasteFragment` 호출까지만 관측한다 — 문서에 수식이 생기는 것은 이 층이
 * 관측한다.
 *
 * 함께 hub 의 적용 순서(조합 확정 → 적용 → IME 버퍼 초기화)를 기록 순서로 단언한다.
 */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w1280dp-h1280dp-land-mdpi")
class FormulaClipboardRoundTripTest : BaseTest() {

    @get:Rule
    val composeTestRule = createComposeRule()

    private val big = TextFormat(fontSize = 40)
    private val alpha = FormulaPiece("x^2", FormulaDisplay.INLINE, null)

    private fun EditorViewModel.paragraph(id: ParagraphId): Paragraph = document.value.findParagraph(id)!!

    /**
     * [condition] 이 설 때까지 실제 시간으로 기다린다 — 붙여넣기 준비는 실제 작업 스레드(`Dispatchers.Default`)에서 돌아,
     * `waitUntil` 의 가상 시계(`mainClock`)는 그 스레드를 기다리지 않고 제한 시간을 다 써 버린다. 짧게 잠들고 메인 루퍼를 비우기를
     * 되풀이한다.
     */
    private fun awaitRealTime(what: String, timeoutMillis: Long = 5_000, condition: () -> Boolean) {
        val deadline = System.nanoTime() + timeoutMillis * 1_000_000
        while (true) {
            composeTestRule.waitForIdle()
            if (composeTestRule.runOnIdle(condition)) return
            check(System.nanoTime() < deadline) { "$what — ${timeoutMillis}ms 안에 서지 않았다" }
            Thread.sleep(20)
        }
    }

    @Test
    fun `수식을 복사해 붙이면 준비 · 수집 · 적용을 거쳐 문서에 같은 수식이 하나 더 생긴다`() {
        PageNavigationGuardHarness.startTestKoin(PageNavigationGuardHarness.buildStaticDocument(1))
        val host = SystemTextClipboardHost(ApplicationProvider.getApplicationContext<Context>(), JsonFlowFragmentCodec())
        val store = PageNavigationGuardHarness.hostEditor(composeTestRule, clipboardHost = host)
        val viewModel = PageNavigationGuardHarness.resolveEditorViewModel(store)

        val id: ParagraphId = composeTestRule.runOnIdle { viewModel.cursor.value.paragraphId }
        composeTestRule.runOnIdle {
            val end = Cursor(id, viewModel.paragraph(id).plainText().length)
            viewModel.setDocument(viewModel.document.value, end, Selection.collapsed(end))
            viewModel.dispatch(EditorCommand.InsertFormula(alpha, big))
            // 문단 `page1` + 수식 — 수식 글자 하나를 고른다
            val formulaStart = Cursor(id, 5)
            val formulaEnd = Cursor(id, 6)
            viewModel.setDocument(viewModel.document.value, formulaEnd, Selection(formulaStart, formulaEnd))
            host.copy(viewModel)
            val head = Cursor(id, 0)
            viewModel.setDocument(viewModel.document.value, head, Selection.collapsed(head))
            host.paste(viewModel)
        }
        awaitRealTime("붙인 수식이 적용됨") { viewModel.paragraph(id).runs.count { it.isFormula } == 2 }

        val runs = viewModel.paragraph(id).runs
        assertWithMessage("붙인 뒤 문단 — ${runs.map { it.text }}").that(viewModel.paragraph(id).plainText()).isEqualTo("${FC}page1$FC")
        val pasted = runs.first()
        assertWithMessage("붙인 수식의 소스").that(pasted.formula?.source).isEqualTo("x^2")
        assertWithMessage("붙인 수식의 표시 형식").that(pasted.formula?.display).isEqualTo(FormulaDisplay.INLINE)
        assertWithMessage("붙인 수식의 서식 = 복사한 수식 Run 서식").that(pasted.format).isEqualTo(runs.last().format)
        assertWithMessage("복사한 수식 Run 서식 = 넣은 서식").that(runs.last().format).isEqualTo(big)
    }

    @Test
    fun `hub 는 준비된 붙여넣기를 조합 확정 → 적용 → IME 버퍼 초기화 순서로 감싼다`() {
        val editorViewModel = mockk<EditorViewModel>(relaxed = true)
        val imeCoordinator = mockk<ImeInputCoordinator>(relaxed = true)
        val hub = EditorCommandHub(
            editorViewModel = editorViewModel,
            shapeViewModel = mockk(relaxed = true),
            imageViewModel = mockk(relaxed = true),
            toolState = mockk(relaxed = true),
            imeSession = mockk(relaxed = true),
            imeCoordinator = imeCoordinator,
            clipboard = { mockk(relaxed = true) },
            diagnostics = { "" },
        )
        val prepared = mockk<PreparedPaste>()

        hub.onPreparedPaste(prepared)

        verifyOrder {
            imeCoordinator.finalizeComposingIfActive()
            editorViewModel.applyPreparedPaste(prepared)
            imeCoordinator.resetBuffer()
        }
    }

    private companion object {
        val FC: String = Run.FORMULA_CHAR.toString()
    }
}
