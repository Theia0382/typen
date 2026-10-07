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
import com.starpiece.docunote.domain.layout.PositionCalculator
import com.starpiece.docunote.domain.layout.PositionCalculatorImpl
import com.starpiece.docunote.domain.layout.model.CaretPosition
import com.starpiece.docunote.domain.layout.model.PointPx
import com.starpiece.docunote.domain.layout.model.RectEMU
import com.starpiece.docunote.domain.layout.model.RectPx
import com.starpiece.docunote.domain.layout.model.SelectionFragment
import com.starpiece.docunote.presentation.compose.screens.layers.CursorLayerTestTags
import com.starpiece.docunote.presentation.compose.screens.layers.SelectionHandleLayerTestTags
import com.starpiece.docunote.presentation.compose.screens.layers.SelectionLayerTestTags
import com.starpiece.docunote.presentation.input.InputMode
import com.starpiece.docunote.presentation.rendering.ViewportManagerImpl
import com.starpiece.docunote.presentation.rendering.fixtures.NoOpRenderingPipeline
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * 실 production [EditorCanvas] 를 Robolectric 에 호스팅해 [SelectionLayer][com.starpiece.docunote.presentation.compose.screens.layers.SelectionLayer]
 * 배치·[CursorLayer][com.starpiece.docunote.presentation.compose.screens.layers.CursorLayer] 숨김(P20)·
 * 비-TextInput 모드(ShapeDrawing) 게이팅을 봉인하는 guard-first 테스트.
 *
 * `resolveSelectionBounds` stub 이 반환하는 rect 가 [RecordingPositionCalculator] 로 실제 흘러
 * `documentToScreenRect` 인자로 기록됨을 단언해, 하이라이트가 EditorCanvas 가 hoist 한 fragment 를
 * 공유 좌표 경로([SelectionLayer.computeSelectionScreenRects])로 실제 소비했음을 확인한다.
 *
 * **pre-fix RED**: EditorCanvas 시그니처(파라미터)만 선반영되고 `SelectionLayer` 배치·caret 숨김
 * 게이트가 아직 결선되지 않은 상태에서는 [SelectionLayerTestTags.SELECTION_CANVAS] 노드가
 * 존재하지 않아 첫 테스트가 실패한다.
 */
@RunWith(RobolectricTestRunner::class)
@Config(manifest = Config.NONE, sdk = [33])
class EditorCanvasSelectionHighlightGuardTest : BaseTest() {

    @get:Rule
    val composeTestRule = createComposeRule()

    private val viewportWidth = 2000
    private val viewportHeight = 1400

    @Test
    fun textInput_nonCollapsedSelection_showsHighlight_hidesCaret_flowsSharedRect() {
        val document = buildDocument()
        val page = document.pages.first() as PermanentPage
        val paragraphId = page.flow.paragraphs.first().id
        val stubRect = RectEMU(left = 100_000L, top = 200_000L, right = 300_000L, bottom = 400_000L)

        val layoutEngine = StubLayoutEngine()
        layoutEngine.stubSelectionBounds =
            listOf(SelectionFragment(pageId = page.id, rects = listOf(stubRect)))
        // caret 게이트(P20) 판별력 확보 — non-null 로 설정해두지 않으면 CursorLayer 가
        // resolveCaretPosition null 조기 반환으로 애초에 CARET_CANVAS 를 방출하지 않아,
        // 아래 assertDoesNotExist 가 게이트 유무와 무관하게 항상 참이 된다.
        layoutEngine.stubCaretPosition = CaretPosition(
            pageId = page.id,
            rect = RectEMU(left = 0L, top = 0L, right = 10_000L, bottom = 100_000L),
            baselineOffsetEmu = 0L
        )

        val recordingCalculator = RecordingPositionCalculator(density = 1.0f)

        host(
            document = document,
            inputMode = InputMode.TextInput,
            layoutEngine = layoutEngine,
            positionCalculator = recordingCalculator,
            cursor = Cursor(paragraphId, 3),
            selection = Selection(anchor = Cursor(paragraphId, 0), focus = Cursor(paragraphId, 3))
        )

        composeTestRule.onNodeWithTag(SelectionLayerTestTags.SELECTION_CANVAS).assertExists()
        composeTestRule.onNodeWithTag(CursorLayerTestTags.CARET_CANVAS).assertDoesNotExist()
        // G29 — 비-collapsed 선택이면 핸들 Layer 도 함께 마운트된다(SelectionLayer 와 동형 게이트).
        composeTestRule.onNodeWithTag(SelectionHandleLayerTestTags.HANDLE_CANVAS).assertExists()
        // 기록된 rect == stub fragment rect 전량 — 레이어가 fragment 를 공유 좌표 경로로 실제 흘렸음.
        assertThat(recordingCalculator.documentToScreenRectCalls).containsExactly(stubRect)
    }

    @Test
    fun textInput_reversedSelection_sortsBeforeResolvingBounds() {
        val document = buildDocument()
        val page = document.pages.first() as PermanentPage
        val paragraphId = page.flow.paragraphs.first().id
        val stubRect = RectEMU(left = 100_000L, top = 200_000L, right = 300_000L, bottom = 400_000L)

        val layoutEngine = StubLayoutEngine()
        layoutEngine.stubSelectionBounds =
            listOf(SelectionFragment(pageId = page.id, rects = listOf(stubRect)))

        host(
            document = document,
            inputMode = InputMode.TextInput,
            layoutEngine = layoutEngine,
            positionCalculator = RecordingPositionCalculator(density = 1.0f),
            cursor = Cursor(paragraphId, 3),
            // 역순 selection — anchor(3) 가 focus(0) 보다 뒤. Planning §2.2.6: resolveSelectionBounds
            // 는 역순 입력에 빈 결과를 돌려주므로 호출 전 정렬(orderSelectionByDocumentPosition)이
            // 필수다.
            selection = Selection(anchor = Cursor(paragraphId, 3), focus = Cursor(paragraphId, 0))
        )

        composeTestRule.onNodeWithTag(SelectionLayerTestTags.SELECTION_CANVAS).assertExists()
        assertThat(layoutEngine.resolveSelectionBoundsCalls).hasSize(1)
        val call = layoutEngine.resolveSelectionBoundsCalls.single()
        assertThat(call.startCharOffset).isEqualTo(0)
        assertThat(call.endCharOffset).isEqualTo(3)
    }

    @Test
    fun textInput_collapsedSelection_showsCaret_hidesHighlight() {
        val document = buildDocument()
        val page = document.pages.first() as PermanentPage
        val paragraphId = page.flow.paragraphs.first().id
        val cursor = Cursor(paragraphId, 0)

        val layoutEngine = StubLayoutEngine()
        layoutEngine.stubCaretPosition = CaretPosition(
            pageId = page.id,
            rect = RectEMU(left = 0L, top = 0L, right = 10_000L, bottom = 100_000L),
            baselineOffsetEmu = 0L
        )

        host(
            document = document,
            inputMode = InputMode.TextInput,
            layoutEngine = layoutEngine,
            positionCalculator = RecordingPositionCalculator(density = 1.0f),
            cursor = cursor,
            selection = Selection(anchor = cursor, focus = cursor)
        )

        composeTestRule.onNodeWithTag(SelectionLayerTestTags.SELECTION_CANVAS).assertDoesNotExist()
        composeTestRule.onNodeWithTag(CursorLayerTestTags.CARET_CANVAS).assertExists()
        // G29 — collapsed 선택이면 핸들 Layer 도 마운트되지 않는다.
        composeTestRule.onNodeWithTag(SelectionHandleLayerTestTags.HANDLE_CANVAS).assertDoesNotExist()
    }

    /**
     * caret 세션 게이트(editor Spec §18.8) — collapsed selection(caret 자격 fixture)이라도 IME 세션 비활성이면 caret 이
     * 마운트되지 않는다. collapsed fixture 는 애초 [SelectionLayerTestTags.SELECTION_CANVAS] 를
     * 방출하지 않으므로 그 단언은 게이트 유무와 무관하게 항상 참(vacuous)이라 여기서는 세우지
     * 않는다 — 비-collapsed fixture 로 그 축은 [textInput_selected_sessionInactive_keepsSelectionHidesCaret]
     * 가 담당한다.
     */
    @Test
    fun textInput_collapsed_sessionInactive_hidesCaret() {
        val document = buildDocument()
        val page = document.pages.first() as PermanentPage
        val paragraphId = page.flow.paragraphs.first().id
        val cursor = Cursor(paragraphId, 0)

        val layoutEngine = StubLayoutEngine()
        layoutEngine.stubCaretPosition = CaretPosition(
            pageId = page.id,
            rect = RectEMU(left = 0L, top = 0L, right = 10_000L, bottom = 100_000L),
            baselineOffsetEmu = 0L
        )

        host(
            document = document,
            inputMode = InputMode.TextInput,
            layoutEngine = layoutEngine,
            positionCalculator = RecordingPositionCalculator(density = 1.0f),
            cursor = cursor,
            selection = Selection(anchor = cursor, focus = cursor),
            imeSessionActive = false
        )

        composeTestRule.onNodeWithTag(CursorLayerTestTags.CARET_CANVAS).assertDoesNotExist()
    }

    /**
     * 양성 대조 — 세션 비활성 게이트가 caret 에만 걸리고 [SelectionLayer] 배치로 새지
     * 않았음을 봉인한다. 세션 게이트를 `SelectionLayer` 조건에 잘못 걸면 이 테스트가 RED 가 된다.
     */
    @Test
    fun textInput_selected_sessionInactive_keepsSelectionHidesCaret() {
        val document = buildDocument()
        val page = document.pages.first() as PermanentPage
        val paragraphId = page.flow.paragraphs.first().id
        val stubRect = RectEMU(left = 100_000L, top = 200_000L, right = 300_000L, bottom = 400_000L)

        val layoutEngine = StubLayoutEngine()
        layoutEngine.stubSelectionBounds =
            listOf(SelectionFragment(pageId = page.id, rects = listOf(stubRect)))
        layoutEngine.stubCaretPosition = CaretPosition(
            pageId = page.id,
            rect = RectEMU(left = 0L, top = 0L, right = 10_000L, bottom = 100_000L),
            baselineOffsetEmu = 0L
        )

        host(
            document = document,
            inputMode = InputMode.TextInput,
            layoutEngine = layoutEngine,
            positionCalculator = RecordingPositionCalculator(density = 1.0f),
            cursor = Cursor(paragraphId, 3),
            selection = Selection(anchor = Cursor(paragraphId, 0), focus = Cursor(paragraphId, 3)),
            imeSessionActive = false
        )

        composeTestRule.onNodeWithTag(SelectionLayerTestTags.SELECTION_CANVAS).assertExists()
        composeTestRule.onNodeWithTag(CursorLayerTestTags.CARET_CANVAS).assertDoesNotExist()
        // G29 — IME 세션 비활성이어도 핸들은 계속 표시된다(SelectionLayer 와 같은 축 무관).
        composeTestRule.onNodeWithTag(SelectionHandleLayerTestTags.HANDLE_CANVAS).assertExists()
    }

    @Test
    fun shapeDrawing_nonCollapsedSelection_showsNeitherHighlightNorCaret() {
        val document = buildDocument()
        val page = document.pages.first() as PermanentPage
        val paragraphId = page.flow.paragraphs.first().id

        val layoutEngine = StubLayoutEngine()
        layoutEngine.stubSelectionBounds = listOf(
            SelectionFragment(
                pageId = page.id,
                rects = listOf(RectEMU(left = 0L, top = 0L, right = 100_000L, bottom = 100_000L))
            )
        )

        host(
            document = document,
            inputMode = InputMode.ShapeDrawing,
            layoutEngine = layoutEngine,
            positionCalculator = RecordingPositionCalculator(density = 1.0f),
            cursor = null,
            selection = Selection(anchor = Cursor(paragraphId, 0), focus = Cursor(paragraphId, 3))
        )

        composeTestRule.onNodeWithTag(SelectionLayerTestTags.SELECTION_CANVAS).assertDoesNotExist()
        composeTestRule.onNodeWithTag(CursorLayerTestTags.CARET_CANVAS).assertDoesNotExist()
        // G29 — ShapeDrawing 모드에서는 핸들도 표시되지 않는다(TextInput 한정).
        composeTestRule.onNodeWithTag(SelectionHandleLayerTestTags.HANDLE_CANVAS).assertDoesNotExist()
    }

    // ==============================
    // Harness
    // ==============================

    /** 실 [PositionCalculatorImpl] 위임 + [documentToScreenRect] 호출 인자 기록. */
    private class RecordingPositionCalculator(density: Float) : PositionCalculator {
        private val delegate = PositionCalculatorImpl(density)
        val documentToScreenRectCalls = mutableListOf<RectEMU>()

        override fun getDPI(): Float = delegate.getDPI()

        override fun documentToScreenPixel(emuX: Long, emuY: Long): PointPx =
            delegate.documentToScreenPixel(emuX, emuY)

        override fun documentToScreenRect(rect: RectEMU): RectPx {
            documentToScreenRectCalls.add(rect)
            return delegate.documentToScreenRect(rect)
        }
    }

    private fun host(
        document: Document,
        inputMode: InputMode,
        layoutEngine: StubLayoutEngine,
        positionCalculator: PositionCalculator,
        cursor: Cursor?,
        selection: Selection?,
        imeSessionActive: Boolean = true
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
                    imeSessionActive = imeSessionActive,
                    renderingPipeline = pipeline,
                    viewportCalculatorFor = { viewportManager },
                    inputCoordinateResolverFor = { viewportManager },
                    positionCalculator = positionCalculator,
                    handwritingViewModel = null,
                    cursor = cursor,
                    editorViewModel = null,
                    layoutEngine = layoutEngine,
                    selection = selection,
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
