package com.starpiece.typen.presentation.formula.panel

import com.starpiece.typen.document.Emu
import android.graphics.Canvas
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performImeAction
import androidx.compose.ui.test.withKeyDown
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.style.TextDecoration
import com.google.common.truth.Truth.assertThat
import com.starpiece.typen.application.formula.FormulaPanelAnchor
import com.starpiece.typen.application.formula.FormulaPanelFailure
import com.starpiece.typen.application.formula.FormulaPanelMode
import com.starpiece.typen.application.formula.FormulaPanelState
import com.starpiece.typen.document.FormulaDiagnostic
import com.starpiece.typen.document.FormulaDisplay
import com.starpiece.typen.document.FormulaFailureKind
import com.starpiece.typen.document.FormulaLayout
import com.starpiece.typen.document.FormulaLayoutKey
import com.starpiece.typen.document.ParagraphId
import com.starpiece.typen.document.Px
import com.starpiece.typen.document.model.domain.testing.TestBodies
import com.starpiece.typen.core.rendering.FormulaRenderer
import com.starpiece.typen.core.rendering.RenderMediaContext
import com.starpiece.typen.core.testing.BaseTest
import com.starpiece.typen.core.ui.theme.TypenTheme
import com.starpiece.typen.domain.editor.Cursor
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * 수식 편집 패널 카드 — 미리보기는 같은 수식 렌더러를 패널 고정 dpi 로 부르고, 진단은 종류 문구 · 원문 · 소스 범위 표시, Enter ·
 * 닫기 버튼은 닫기, 닫는 중에는 입력을 받지 않는다(ADR-0289).
 *
 * mdpi(밀도 1)라 미리보기 dpi = 160 × 1.5 = 240 이다.
 */
@RunWith(RobolectricTestRunner::class)
@Config(manifest = Config.NONE, qualifiers = "w1280dp-h800dp-land-mdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class FormulaPanelCardTest : BaseTest() {

    @get:Rule
    val composeTestRule = createComposeRule()

    /** render 호출을 기록하는 가짜 렌더러. */
    private class RecordingRenderer : FormulaRenderer {
        data class Call(val layout: FormulaLayout, val originX: Float, val baselineY: Float, val runColor: Int, val context: RenderMediaContext)

        val calls = mutableListOf<Call>()
        override fun render(canvas: Canvas, layout: FormulaLayout, originX: Px, baselineY: Px, runColor: Int, mediaContext: RenderMediaContext) {
            calls += Call(layout, originX.value, baselineY.value, runColor, mediaContext)
        }
    }

    private val layout = FormulaLayout(
        advance = Emu(457_200), // 0.5 inch
        ascent = Emu(182_880),
        descent = Emu(45_720),
        items = emptyList(),
        key = FormulaLayoutKey("d", FormulaDisplay.INLINE, 22, "f", "typst 0.15.1"),
    )

    private fun state(
        source: String = "x^2",
        preview: FormulaLayout? = layout,
        failure: FormulaPanelFailure? = null,
        closing: Boolean = false,
    ) = FormulaPanelState(
        mode = FormulaPanelMode.NEW,
        source = source,
        display = FormulaDisplay.INLINE,
        fontSizeHalfPoints = 22,
        runColor = 0xFF000000.toInt(),
        preview = preview,
        previewCurrent = failure == null,
        failure = failure,
        anchor = FormulaPanelAnchor.Caret(Cursor(ParagraphId("p"), 0)),
        closing = closing,
    )

    private val sourceSet = mutableListOf<String>()
    private val displaySet = mutableListOf<FormulaDisplay>()
    private var dismissCount = 0

    private fun setCard(state: FormulaPanelState, renderer: FormulaRenderer = RecordingRenderer()) {
        composeTestRule.setContent {
            TypenTheme {
                FormulaPanelCard(
                    state = state,
                    formulaRenderer = renderer,
                    bodies = TestBodies.store,
                    onSourceChanged = { sourceSet += it },
                    onDisplayChanged = { displaySet += it },
                    onDismiss = { dismissCount++ },
                )
            }
        }
        composeTestRule.waitForIdle()
    }

    /**
     * 이 저장소의 Robolectric Compose 구성에서는 `Canvas` 의 그리기 람다가 실행되지 않는다(`CursorLayerBlinkRecompositionGuardTest`
     * 실측) — 그래서 그림 함수 [drawFormulaPreview] 를 실 Bitmap 캔버스에 직접 부르고, 카드는 그림 노드의 유무로 본다.
     * ascent 182,880 EMU = 0.2 inch → 240 dpi 에서 48 px, 여백 12 → baseline 60.
     */
    @Test
    fun `미리보기 그림은 같은 렌더러를 패널 dpi 240 으로 부르고 baseline 을 여백 + ascent 에 둔다`() {
        val renderer = RecordingRenderer()
        val canvas = Canvas(android.graphics.Bitmap.createBitmap(200, 100, android.graphics.Bitmap.Config.ARGB_8888))

        drawFormulaPreview(canvas, layout, 0xFF112233.toInt(), previewDpi(1f), Px(12f), renderer, TestBodies.store)

        val call = renderer.calls.single()
        assertThat(call.layout).isSameInstanceAs(layout)
        assertThat(call.context.dpi).isEqualTo(240f)
        assertThat(call.originX).isEqualTo(12f)
        assertThat(call.baselineY).isEqualTo(60f)
        assertThat(call.runColor).isEqualTo(0xFF112233.toInt())
    }

    @Test
    fun `성공한 결과가 있으면 미리보기 그림을 둔다`() {
        setCard(state())
        composeTestRule.onNodeWithTag(FormulaPanelTestTags.PREVIEW_IMAGE).assertExists()
    }

    @Test
    fun `대조 — 성공한 결과가 없으면 미리보기 그림이 없다`() {
        setCard(state(preview = null))
        composeTestRule.onNodeWithTag(FormulaPanelTestTags.PREVIEW_IMAGE).assertDoesNotExist()
        composeTestRule.onNodeWithTag(FormulaPanelTestTags.PREVIEW).assertExists()
    }

    @Test
    fun `소스 오류는 종류 문구와 엔진 원문 메시지를 보인다`() {
        setCard(state(failure = FormulaPanelFailure(FormulaFailureKind.SOURCE_ERROR, listOf(FormulaDiagnostic("unclosed delimiter", 1..1)))))

        composeTestRule.onNodeWithText("수식 오류").assertExists()
        composeTestRule.onNodeWithText("unclosed delimiter").assertExists()
    }

    @Test
    fun `시간 초과는 소스 탓이 아닐 수 있다고 알린다`() {
        setCard(state(failure = FormulaPanelFailure(FormulaFailureKind.TIMEOUT, listOf(FormulaDiagnostic("timed out", null)))))

        composeTestRule.onNodeWithText("조판 시간 초과 — 소스 문제가 아닐 수 있습니다").assertExists()
    }

    @Test
    fun `소스 칸 입력 · 블록 선택 · 닫기 버튼이 콜백으로 간다`() {
        setCard(state(source = ""))

        composeTestRule.onNodeWithTag(FormulaPanelTestTags.SOURCE).performTextInput("x")
        composeTestRule.onNodeWithTag(FormulaPanelTestTags.BLOCK).performClick()
        composeTestRule.onNodeWithTag(FormulaPanelTestTags.CLOSE).performClick()

        assertThat(sourceSet).containsExactly("x")
        assertThat(displaySet).containsExactly(FormulaDisplay.BLOCK)
        assertThat(dismissCount).isEqualTo(1)
    }

    @OptIn(ExperimentalTestApi::class)
    @Test
    fun `하드웨어 Enter 는 닫기다`() {
        setCard(state())

        composeTestRule.onNodeWithTag(FormulaPanelTestTags.SOURCE).performKeyInput { pressKey(Key.Enter) }

        assertThat(dismissCount).isEqualTo(1)
        assertThat(sourceSet).isEmpty()
    }

    @OptIn(ExperimentalTestApi::class)
    @Test
    fun `대조 — Shift+Enter 는 닫지 않는다`() {
        setCard(state())

        composeTestRule.onNodeWithTag(FormulaPanelTestTags.SOURCE).performKeyInput { withKeyDown(Key.ShiftLeft) { pressKey(Key.Enter) } }

        assertThat(dismissCount).isEqualTo(0)
    }

    @Test
    fun `IME 완료 액션은 닫기다`() {
        setCard(state())

        composeTestRule.onNodeWithTag(FormulaPanelTestTags.SOURCE).performImeAction()

        assertThat(dismissCount).isEqualTo(1)
    }

    @Test
    fun `닫는 중에는 소스 칸과 닫기 버튼이 입력을 받지 않는다`() {
        setCard(state(closing = true))

        composeTestRule.onNodeWithTag(FormulaPanelTestTags.SOURCE).assertIsNotEnabled()
        composeTestRule.onNodeWithTag(FormulaPanelTestTags.CLOSE).assertIsNotEnabled()
        composeTestRule.onNodeWithTag(FormulaPanelTestTags.INLINE).assertIsNotEnabled()
        composeTestRule.onNodeWithTag(FormulaPanelTestTags.BLOCK).assertIsNotEnabled()
    }

    @Test
    fun `엔진 사정의 실패는 엔진을 쓸 수 없다고 알린다`() {
        assertThat(failureLabel(FormulaFailureKind.ENGINE_PANIC)).isEqualTo("수식 엔진을 쓸 수 없습니다")
        assertThat(failureLabel(FormulaFailureKind.ENGINE_UNAVAILABLE)).isEqualTo("수식 엔진을 쓸 수 없습니다")
    }

    // ── 진단 범위 표시 ────────────────────────────────────────────────────────────────────────

    @Test
    fun `진단 범위는 그 글자에 오류 색 밑줄을 입히고 칸 밖 범위는 자른다`() {
        val red = Color.Red
        val highlight = DiagnosticHighlight(listOf(FormulaDiagnostic("e", 2..3), FormulaDiagnostic("f", 4..9)), red)

        val transformed = highlight.filter(AnnotatedString("frac(a")).text

        assertThat(transformed.text).isEqualTo("frac(a")
        assertThat(transformed.spanStyles.map { it.start to it.end }).containsExactly(2 to 4, 4 to 6).inOrder()
        assertThat(transformed.spanStyles.all { it.item.textDecoration == TextDecoration.Underline && it.item.color == red }).isTrue()
    }

    @Test
    fun `위치 없는 진단은 소스 칸을 꾸미지 않는다`() {
        val transformed = DiagnosticHighlight(listOf(FormulaDiagnostic("e", null)), Color.Red).filter(AnnotatedString("x")).text

        assertThat(transformed.spanStyles).isEmpty()
    }
}
