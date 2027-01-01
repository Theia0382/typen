package com.starpiece.typen.presentation.compose.screens

import com.starpiece.typen.document.Emu
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import com.starpiece.typen.application.viewmodel.text.TextContextMenuRequest
import com.starpiece.typen.document.RectEMU
import com.starpiece.typen.document.model.Document
import com.starpiece.typen.document.DocumentId
import com.starpiece.typen.document.PageId
import com.starpiece.typen.document.PageMargins
import com.starpiece.typen.document.PageSettings
import com.starpiece.typen.document.PageSize
import com.starpiece.typen.document.model.Paragraph
import com.starpiece.typen.document.ParagraphFormat
import com.starpiece.typen.document.ParagraphId
import com.starpiece.typen.document.model.PermanentPage
import com.starpiece.typen.document.model.Run
import com.starpiece.typen.document.RunId
import com.starpiece.typen.document.model.TextFlow
import com.starpiece.typen.viewport.PageFlowAxis
import com.starpiece.typen.document.CaretPosition
import com.starpiece.typen.document.SelectionFragment
import com.starpiece.typen.core.rendering.ViewportManagerImpl
import com.starpiece.typen.core.rendering.testing.NoOpRenderingPipeline
import com.starpiece.typen.core.testing.BaseTest
import com.starpiece.typen.domain.editor.Cursor
import com.starpiece.typen.domain.editor.Selection
import com.starpiece.typen.domain.editor.fixtures.StubLayoutEngine
import com.starpiece.typen.domain.editor.model.SimpleTextFormat
import com.starpiece.typen.presentation.compose.screens.components.TextContextMenuTestTags
import com.starpiece.typen.presentation.compose.screens.model.TextContextMenuAction
import com.starpiece.typen.presentation.input.InputMode
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * T-P5 — [EditorCanvas] 안 텍스트 context menu Popup 게이트 검증. `Selection`/`Caret` 두 anchor
 * 경로 수렴([com.starpiece.typen.presentation.compose.screens.model.textContextMenuAnchors]),
 * 비-TextInput 모드(ShapeDrawing) 게이팅, 빈 액션 목록 미표시를 실 [EditorCanvas] 호스팅으로
 * 확인한다.
 *
 * @see EditorCanvas
 * @see com.starpiece.typen.presentation.compose.screens.components.TextContextMenu
 */
@RunWith(RobolectricTestRunner::class)
@Config(manifest = Config.NONE)
class EditorCanvasTextContextMenuGateTest : BaseTest() {

    @get:Rule
    val composeTestRule = createComposeRule()

    private val viewportWidth = 2000
    private val viewportHeight = 1400

    /**
     * 이 축은 항목 집합과 무관(선택 rect → anchor 산출 축)이라 최소 목록(Copy/Paste)을 주입한다.
     */
    @Test
    fun selectionRequest_nonCollapsedSelection_showsCopy() {
        val document = buildDocument()
        val page = document.pages.first() as PermanentPage
        val paragraphId = page.flow.paragraphs.first().id

        val layoutEngine = StubLayoutEngine()
        layoutEngine.stubSelectionBounds = listOf(
            SelectionFragment(
                pageId = page.id,
                rects = listOf(RectEMU(left = Emu(100_000L), top = Emu(200_000L), right = Emu(300_000L), bottom = Emu(400_000L)))
            )
        )

        host(
            document = document,
            inputMode = InputMode.TextInput,
            layoutEngine = layoutEngine,
            cursor = Cursor(paragraphId, 3),
            selection = Selection(anchor = Cursor(paragraphId, 0), focus = Cursor(paragraphId, 3)),
            textContextMenuRequest = TextContextMenuRequest.Selection,
            textContextMenuActions = listOf(TextContextMenuAction.Copy, TextContextMenuAction.Paste)
        )

        composeTestRule.onNodeWithTag(TextContextMenuTestTags.COPY_ITEM).assertIsDisplayed()
    }

    /**
     * 입력으로 전달한 4항목(잘라내기·복사·붙여넣기·삭제)이 [EditorCanvas] 실 호스팅 경로로
     * 렌더된다(Selection 갈래 현행 항목 집합은 editor Spec §24.4).
     * [selectionRequest_nonCollapsedSelection_showsCopy] 는 2항목만 확인하므로,
     * 이 케이스가 나머지 두 항목(Cut/Delete)의 실 렌더 도달을 별도로 봉인한다. 이 축은 항목
     * 집합 전수(전체 선택 포함)와 무관(뷰포트/우선순위 축이 아니라 개별 항목 렌더 도달 축)이라
     * 전체 선택을 제외한 4항목만 주입한다.
     */
    @Test
    fun selectionRequest_allFourActions_showsCutCopyPasteDelete() {
        val document = buildDocument()
        val page = document.pages.first() as PermanentPage
        val paragraphId = page.flow.paragraphs.first().id

        val layoutEngine = StubLayoutEngine()
        layoutEngine.stubSelectionBounds = listOf(
            SelectionFragment(
                pageId = page.id,
                rects = listOf(RectEMU(left = Emu(100_000L), top = Emu(200_000L), right = Emu(300_000L), bottom = Emu(400_000L)))
            )
        )

        host(
            document = document,
            inputMode = InputMode.TextInput,
            layoutEngine = layoutEngine,
            cursor = Cursor(paragraphId, 3),
            selection = Selection(anchor = Cursor(paragraphId, 0), focus = Cursor(paragraphId, 3)),
            textContextMenuRequest = TextContextMenuRequest.Selection,
            textContextMenuActions = listOf(
                TextContextMenuAction.Cut,
                TextContextMenuAction.Copy,
                TextContextMenuAction.Paste,
                TextContextMenuAction.Delete
            )
        )

        composeTestRule.onNodeWithTag(TextContextMenuTestTags.CUT_ITEM).assertIsDisplayed()
        composeTestRule.onNodeWithTag(TextContextMenuTestTags.COPY_ITEM).assertIsDisplayed()
        composeTestRule.onNodeWithTag(TextContextMenuTestTags.PASTE_ITEM).assertIsDisplayed()
        composeTestRule.onNodeWithTag(TextContextMenuTestTags.DELETE_ITEM).assertIsDisplayed()
    }

    /**
     * G-gate7 "밖" 케이스 — [selectionRequest_nonCollapsedSelection_showsCopy] 와 setup 이 동일하고
     * 선택 rect 만 뷰포트 밖(문서 세로 누적 좌표 기준 A4 page 높이의 약 5배 아래, 10,692,000 EMU 인
     * page 높이 대비 어떤 auto-fit scale 에서도 viewport 2000x1400 px 밖)으로 옮긴 쌍 케이스다 —
     * anchor 산출 성공 여부 등 다른 변인을 통제한다(editor Spec §24.4 게이트 7항). 이 축은 항목
     * 집합과 무관(뷰포트 축)이라 최소 목록(Copy/Paste)을 주입한다.
     */
    @Test
    fun selectionRequest_rectOutsideViewport_hidesMenu() {
        val document = buildDocument()
        val page = document.pages.first() as PermanentPage
        val paragraphId = page.flow.paragraphs.first().id

        val layoutEngine = StubLayoutEngine()
        layoutEngine.stubSelectionBounds = listOf(
            SelectionFragment(
                pageId = page.id,
                rects = listOf(RectEMU(left = Emu(100_000L), top = Emu(50_000_000L), right = Emu(300_000L), bottom = Emu(50_200_000L)))
            )
        )

        host(
            document = document,
            inputMode = InputMode.TextInput,
            layoutEngine = layoutEngine,
            cursor = Cursor(paragraphId, 3),
            selection = Selection(anchor = Cursor(paragraphId, 0), focus = Cursor(paragraphId, 3)),
            textContextMenuRequest = TextContextMenuRequest.Selection,
            textContextMenuActions = listOf(TextContextMenuAction.Copy, TextContextMenuAction.Paste)
        )

        composeTestRule.onNodeWithTag(TextContextMenuTestTags.COPY_ITEM).assertDoesNotExist()
        composeTestRule.onNodeWithTag(TextContextMenuTestTags.PASTE_ITEM).assertDoesNotExist()
    }

    @Test
    fun caretRequest_pasteOnlyActions_showsPasteNotCopy() {
        val document = buildDocument()
        val page = document.pages.first() as PermanentPage
        val paragraphId = page.flow.paragraphs.first().id
        val cursor = Cursor(paragraphId, 0)

        val layoutEngine = StubLayoutEngine()
        layoutEngine.stubCaretPosition = CaretPosition(
            pageId = page.id,
            rect = RectEMU(left = Emu(0L), top = Emu(0L), right = Emu(10_000L), bottom = Emu(100_000L)),
            baselineOffsetEmu = Emu(0L)
        )

        host(
            document = document,
            inputMode = InputMode.TextInput,
            layoutEngine = layoutEngine,
            cursor = cursor,
            selection = Selection(anchor = cursor, focus = cursor),
            textContextMenuRequest = TextContextMenuRequest.Caret,
            textContextMenuActions = listOf(TextContextMenuAction.Paste)
        )

        composeTestRule.onNodeWithTag(TextContextMenuTestTags.PASTE_ITEM).assertIsDisplayed()
        composeTestRule.onNodeWithTag(TextContextMenuTestTags.COPY_ITEM).assertDoesNotExist()
    }

    /**
     * 이 축은 항목 집합과 무관(InputMode 우선순위 축 — ShapeDrawing 이면 메뉴 자체가
     * 렌더되지 않는다)이라 최소 목록(Copy/Paste)을 주입한다.
     */
    @Test
    fun shapeDrawing_selectionRequest_showsNothing() {
        val document = buildDocument()
        val page = document.pages.first() as PermanentPage
        val paragraphId = page.flow.paragraphs.first().id

        val layoutEngine = StubLayoutEngine()
        layoutEngine.stubSelectionBounds = listOf(
            SelectionFragment(
                pageId = page.id,
                rects = listOf(RectEMU(left = Emu(0L), top = Emu(0L), right = Emu(100_000L), bottom = Emu(100_000L)))
            )
        )

        host(
            document = document,
            inputMode = InputMode.ShapeDrawing,
            layoutEngine = layoutEngine,
            cursor = null,
            selection = Selection(anchor = Cursor(paragraphId, 0), focus = Cursor(paragraphId, 3)),
            textContextMenuRequest = TextContextMenuRequest.Selection,
            textContextMenuActions = listOf(TextContextMenuAction.Copy, TextContextMenuAction.Paste)
        )

        composeTestRule.onNodeWithTag(TextContextMenuTestTags.COPY_ITEM).assertDoesNotExist()
        composeTestRule.onNodeWithTag(TextContextMenuTestTags.PASTE_ITEM).assertDoesNotExist()
    }

    @Test
    fun caretRequest_disabledPastePredicate_rendersPasteDisabled() {
        val document = buildDocument()
        val page = document.pages.first() as PermanentPage
        val paragraphId = page.flow.paragraphs.first().id
        val cursor = Cursor(paragraphId, 0)

        val layoutEngine = StubLayoutEngine()
        layoutEngine.stubCaretPosition = CaretPosition(
            pageId = page.id,
            rect = RectEMU(left = Emu(0L), top = Emu(0L), right = Emu(10_000L), bottom = Emu(100_000L)),
            baselineOffsetEmu = Emu(0L)
        )

        host(
            document = document,
            inputMode = InputMode.TextInput,
            layoutEngine = layoutEngine,
            cursor = cursor,
            selection = Selection(anchor = cursor, focus = cursor),
            textContextMenuRequest = TextContextMenuRequest.Caret,
            textContextMenuActions = listOf(TextContextMenuAction.Paste),
            // 붙여넣기 항목은 술어가 false 를 돌려줘도 제거되지 않고 비활성으로 렌더된다.
            // isTextContextMenuActionEnabled 전달이 삭제되면 어댑터 기본값 { true } 로 축퇴해 이 단언이
            // 실패한다(술어가 캔버스의 메뉴 항목 활성에 닿는다는 대조).
            isTextContextMenuActionEnabled = { it != TextContextMenuAction.Paste }
        )

        composeTestRule.onNodeWithTag(TextContextMenuTestTags.PASTE_ITEM).assertIsNotEnabled()
    }

    @Test
    fun emptyActions_selectionRequest_showsNothing() {
        val document = buildDocument()
        val page = document.pages.first() as PermanentPage
        val paragraphId = page.flow.paragraphs.first().id

        val layoutEngine = StubLayoutEngine()
        layoutEngine.stubSelectionBounds = listOf(
            SelectionFragment(
                pageId = page.id,
                rects = listOf(RectEMU(left = Emu(0L), top = Emu(0L), right = Emu(100_000L), bottom = Emu(100_000L)))
            )
        )

        host(
            document = document,
            inputMode = InputMode.TextInput,
            layoutEngine = layoutEngine,
            cursor = Cursor(paragraphId, 3),
            selection = Selection(anchor = Cursor(paragraphId, 0), focus = Cursor(paragraphId, 3)),
            textContextMenuRequest = TextContextMenuRequest.Selection,
            textContextMenuActions = emptyList()
        )

        composeTestRule.onNodeWithTag(TextContextMenuTestTags.COPY_ITEM).assertDoesNotExist()
        composeTestRule.onNodeWithTag(TextContextMenuTestTags.PASTE_ITEM).assertDoesNotExist()
    }

    // ==============================
    // Harness
    // ==============================

    private fun host(
        document: Document,
        inputMode: InputMode,
        layoutEngine: StubLayoutEngine,
        cursor: Cursor?,
        selection: Selection?,
        textContextMenuRequest: TextContextMenuRequest?,
        textContextMenuActions: List<TextContextMenuAction>,
        isTextContextMenuActionEnabled: (TextContextMenuAction) -> Boolean = { true }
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
                TestEditorCanvas(
                    document = document,
                    inputMode = inputMode,
                    renderingPipeline = pipeline,
                    viewportCalculatorFor = { viewportManager },
                    inputCoordinateResolverFor = { viewportManager },
                    cursor = cursor,
                    layoutEngine = layoutEngine,
                    selection = selection,
                    textContextMenuRequest = textContextMenuRequest,
                    textContextMenuActions = textContextMenuActions,
                    isTextContextMenuActionEnabled = isTextContextMenuActionEnabled,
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
