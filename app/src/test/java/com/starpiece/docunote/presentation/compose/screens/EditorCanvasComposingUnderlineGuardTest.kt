package com.starpiece.docunote.presentation.compose.screens

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import com.google.common.truth.Truth.assertThat
import com.starpiece.docunote.BaseTest
import com.starpiece.docunote.domain.document.model.Document
import com.starpiece.docunote.domain.document.model.DocumentId
import com.starpiece.docunote.domain.document.model.PageId
import com.starpiece.docunote.domain.document.model.PageMargins
import com.starpiece.docunote.domain.document.model.PageSettings
import com.starpiece.docunote.domain.document.model.PageSize
import com.starpiece.docunote.domain.document.model.Paragraph
import com.starpiece.docunote.domain.document.model.ParagraphFormat
import com.starpiece.docunote.domain.document.model.ParagraphId
import com.starpiece.docunote.domain.document.model.PermanentPage
import com.starpiece.docunote.domain.document.model.Run
import com.starpiece.docunote.domain.document.model.RunId
import com.starpiece.docunote.domain.document.model.TextFlow
import com.starpiece.docunote.domain.editor.Cursor
import com.starpiece.docunote.domain.editor.Selection
import com.starpiece.docunote.domain.editor.fixtures.StubLayoutEngine
import com.starpiece.docunote.domain.editor.model.SimpleTextFormat
import com.starpiece.docunote.domain.layout.PageFlowAxis
import com.starpiece.docunote.domain.layout.model.CaretPosition
import com.starpiece.docunote.domain.layout.model.PointPx
import com.starpiece.docunote.domain.layout.model.RectEMU
import com.starpiece.docunote.domain.layout.model.RectPx
import com.starpiece.docunote.domain.layout.model.SelectionFragment
import com.starpiece.docunote.presentation.compose.screens.layers.ComposingUnderlineLayerTestTags
import com.starpiece.docunote.presentation.compose.screens.layers.CursorLayerTestTags
import com.starpiece.docunote.presentation.input.InputMode
import com.starpiece.docunote.presentation.rendering.ViewportManagerImpl
import com.starpiece.docunote.presentation.rendering.fixtures.NoOpRenderingPipeline
import com.starpiece.docunote.presentation.compose.screens.fixtures.CompositionCountTracer
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * 실 production [EditorCanvas] 를 Robolectric 에 호스팅해 조합 구간 표지 레이어
 * ([ComposingUnderlineLayer][com.starpiece.docunote.presentation.compose.screens.layers.ComposingUnderlineLayer])
 * 의 결선을 봉인하는 guard-first 테스트.
 *
 * 조합 범위가 주어지면 [EditorCanvas] 가 화면 `LayoutEngine` 의 `resolveSelectionBounds` 로 그 범위의
 * 줄 사각형을 질의하고, 레이어가 그 사각형을 선택 하이라이트와 같은 위치 계산으로 content px 에 놓아
 * 밑줄을 긋는다. caret 은 함께 그려진다.
 *
 * # 오라클
 *
 * 레이어 노드 태그의 존재/부재, `resolveSelectionBounds` 호출 인자(시작 · 끝 offset) 리터럴,
 * [ComposingUnderlineLayer][com.starpiece.docunote.presentation.compose.screens.layers.ComposingUnderlineLayer]
 * 본문 실행 수([CompositionCountTracer] — Compose 추적 후크, 프로덕션 후크 없음). 레이어는 조합 구간이
 * 비어 있지 않을 때만 붙으므로 노드 존재가 곧 구간이 흘러왔다는 증거다. 질의된 줄 사각형이 content px 로
 * 어떻게 환산되는지(값)는 그 순수 함수의 단위 테스트(`PageLocalContentRectsTest` · `SelectionLayerContentRectTest`)가
 * 리터럴로 덮는다.
 *
 * # 다리
 *
 * - **C-1**: TextInput · 조합 범위 `(p,2)~(p,3)` — 레이어 존재 · 질의 1건(2, 3) · 레이어 본문 실행 ·
 *   caret 존재.
 * - **C-2** (대조): 조합 범위 없음 — 레이어 부재 · 질의 0건 · 레이어 본문 미실행 · caret 존재.
 * - **C-3** (대조): ShapeDrawing 모드 — 레이어 부재.
 *
 * **pre-fix RED**: [EditorCanvas] 에 `composingRange` 매개변수만 선반영되고 레이어 배치 · 기하 질의가
 * 아직 결선되지 않은 상태에서는 [ComposingUnderlineLayerTestTags.UNDERLINE_CANVAS] 노드가 없어 C-1 이
 * 실패한다.
 */
@RunWith(RobolectricTestRunner::class)
@Config(manifest = Config.NONE)
class EditorCanvasComposingUnderlineGuardTest : BaseTest() {

    @get:Rule
    val composeTestRule = createComposeRule()

    private val viewportWidth = 2000
    private val viewportHeight = 1400

    private val tracer = CompositionCountTracer(listOf(COMPOSING_UNDERLINE_LAYER_FQN))

    @Before
    fun installTracer() = tracer.install()

    @After
    fun uninstallTracer() = tracer.uninstall()

    private val stubRect = RectEMU(left = 100_000L, top = 200_000L, right = 300_000L, bottom = 400_000L)
    private val caretRect = RectEMU(left = 0L, top = 0L, right = 10_000L, bottom = 100_000L)

    private fun layoutEngineFor(page: PermanentPage): StubLayoutEngine = StubLayoutEngine().apply {
        stubSelectionBounds = listOf(SelectionFragment(pageId = page.id, rects = listOf(stubRect)))
        // caret 다리 판별력 — non-null 이어야 CursorLayer 가 마운트된다.
        stubCaretPosition = CaretPosition(pageId = page.id, rect = caretRect, baselineOffsetEmu = 0L)
    }

    @Test
    fun c1_textInput_composingRange_showsUnderline_queriesRange_keepsCaret() {
        val document = buildDocument()
        val page = document.pages.first() as PermanentPage
        val paragraphId = page.flow.paragraphs.first().id
        val layoutEngine = layoutEngineFor(page)

        host(
            document = document,
            inputMode = InputMode.TextInput,
            layoutEngine = layoutEngine,
            cursor = Cursor(paragraphId, 3),
            composingRange = Selection(anchor = Cursor(paragraphId, 2), focus = Cursor(paragraphId, 3))
        )

        composeTestRule.onNodeWithTag(ComposingUnderlineLayerTestTags.UNDERLINE_CANVAS).assertExists()
        assertThat(layoutEngine.resolveSelectionBoundsCalls).hasSize(1)
        val call = layoutEngine.resolveSelectionBoundsCalls.single()
        assertThat(call.startParagraphId).isEqualTo(paragraphId)
        assertThat(call.startCharOffset).isEqualTo(2)
        assertThat(call.endParagraphId).isEqualTo(paragraphId)
        assertThat(call.endCharOffset).isEqualTo(3)
        assertThat(tracer.count(COMPOSING_UNDERLINE_LAYER_FQN)).isAtLeast(1)
        composeTestRule.onNodeWithTag(CursorLayerTestTags.CARET_CANVAS).assertExists()
    }

    @Test
    fun c2_textInput_noComposingRange_hidesUnderline_noQuery_keepsCaret() {
        val document = buildDocument()
        val page = document.pages.first() as PermanentPage
        val paragraphId = page.flow.paragraphs.first().id
        val layoutEngine = layoutEngineFor(page)

        host(
            document = document,
            inputMode = InputMode.TextInput,
            layoutEngine = layoutEngine,
            cursor = Cursor(paragraphId, 3),
            composingRange = null
        )

        composeTestRule.onNodeWithTag(ComposingUnderlineLayerTestTags.UNDERLINE_CANVAS).assertDoesNotExist()
        assertThat(layoutEngine.resolveSelectionBoundsCalls).isEmpty()
        assertThat(tracer.count(COMPOSING_UNDERLINE_LAYER_FQN)).isEqualTo(0)
        composeTestRule.onNodeWithTag(CursorLayerTestTags.CARET_CANVAS).assertExists()
    }

    @Test
    fun c3_shapeDrawing_composingRange_hidesUnderline() {
        val document = buildDocument()
        val page = document.pages.first() as PermanentPage
        val paragraphId = page.flow.paragraphs.first().id

        host(
            document = document,
            inputMode = InputMode.ShapeDrawing,
            layoutEngine = layoutEngineFor(page),
            cursor = Cursor(paragraphId, 3),
            composingRange = Selection(anchor = Cursor(paragraphId, 2), focus = Cursor(paragraphId, 3))
        )

        composeTestRule.onNodeWithTag(ComposingUnderlineLayerTestTags.UNDERLINE_CANVAS).assertDoesNotExist()
    }

    private fun host(
        document: Document,
        inputMode: InputMode,
        layoutEngine: StubLayoutEngine,
        cursor: Cursor?,
        composingRange: Selection?
    ) {
        val viewportManager = ViewportManagerImpl(PageFlowAxis.VERTICAL)
        val pipeline = NoOpRenderingPipeline()

        composeTestRule.setContent {
            val density = LocalDensity.current
            Box(
                modifier = Modifier.requiredSize(
                    width = with(density) { viewportWidth.toDp() },
                    height = with(density) { viewportHeight.toDp() }
                )
            ) {
                EditorCanvas(
                    document = document,
                    inputMode = inputMode,
                    imeSessionActive = true,
                    renderingPipeline = pipeline,
                    viewportCalculatorFor = { viewportManager },
                    inputCoordinateResolverFor = { viewportManager },
                    handwritingViewModel = null,
                    cursor = cursor,
                    editorViewModel = null,
                    layoutEngine = layoutEngine,
                    selection = null,
                    composingRange = composingRange,
                    shapeViewModel = null,
                    imageViewModel = null,
                    elementControllers = null,
                    shapeRenderer = null,
                    imageRenderer = null,
                    modifier = Modifier
                        .requiredSize(
                            width = with(density) { viewportWidth.toDp() },
                            height = with(density) { viewportHeight.toDp() }
                        )
                )
            }
        }
        composeTestRule.waitForIdle()
    }

    private fun buildDocument(id: DocumentId = DocumentId.generate()): Document {
        val run = Run(id = RunId.generate(), text = "Hello", format = SimpleTextFormat().toTextFormat())
        val paragraph = Paragraph(id = ParagraphId.generate(), format = ParagraphFormat(), runs = listOf(run))
        val flow = TextFlow(paragraphs = listOf(paragraph))
        val page = PermanentPage(
            id = PageId.generate(),
            pageSettings = PageSettings(pageSize = PageSize.A4, margins = PageMargins.DEFAULT_40MM),
            overlays = emptyList(),
            flow = flow,
            ephemeralPageIds = emptyList()
        )
        return Document(id = id, pages = listOf(page), metadata = null)
    }
}

private const val COMPOSING_UNDERLINE_LAYER_FQN = "com.starpiece.docunote.presentation.compose.screens.layers.ComposingUnderlineLayer"
