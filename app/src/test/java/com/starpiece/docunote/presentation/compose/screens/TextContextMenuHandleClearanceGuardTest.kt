package com.starpiece.docunote.presentation.compose.screens

import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.layout.findRootCoordinates
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import com.google.common.truth.Truth.assertWithMessage
import com.starpiece.docunote.BaseTest
import com.starpiece.docunote.application.viewmodel.text.TextContextMenuRequest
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
import com.starpiece.docunote.domain.layout.PositionCalculatorImpl
import com.starpiece.docunote.domain.layout.model.CaretPosition
import com.starpiece.docunote.domain.layout.model.RectEMU
import com.starpiece.docunote.domain.layout.model.SelectionFragment
import com.starpiece.docunote.presentation.compose.screens.components.POPUP_LAYOUT_VIEW_SIMPLE_NAME
import com.starpiece.docunote.presentation.compose.screens.components.TextContextMenuTestTags
import com.starpiece.docunote.presentation.compose.screens.model.TextContextMenuAction
import com.starpiece.docunote.presentation.input.InputMode
import com.starpiece.docunote.presentation.rendering.ViewportManagerImpl
import com.starpiece.docunote.presentation.rendering.fixtures.NoOpRenderingPipeline
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowWindowManagerImpl

/**
 * 텍스트 컨텍스트 메뉴가 선택 아래로 뒤집혀(flip) 놓일 때 Popup window 가 선택 핸들을 덮지
 * 않는다는 실노드 가드 — editor Spec §24.4 의 하단 anchor 핸들 여유 조항.
 *
 * # 무엇을 재는가
 *
 * 핸들은 마지막 선택 rect 의 하단 모서리에서 화면 dp 로 드리운다(시각 지름 25 dp, 배율 무관 —
 * editor Spec §24.9). 메뉴가 뒤집혀 놓이면 Popup 상단 = 하단 anchor 인데, 하단 anchor 가 rect
 * 하단에서 zoom 비례 gap(약 2 mm)만큼만 떨어져 있으면 Popup window 가 핸들 위를 덮어 핸들 위 첫
 * down 이 Popup 에 소비된다(어댑터에 닿지 않는다). 이 가드는 실 [EditorCanvas] 호스팅에서 Popup
 * window 의 `WindowManager.LayoutParams.y`(측정 경로는 [components.SelectedElementContextMenuOriginGuardTest]
 * 와 동일 — 경로 B 직독)를 읽어 다음 셋을 단언한다.
 *
 * 1. **핸들 여유 리터럴** — 같은 rect 에 대해 `Selection` 메뉴의 Popup 상단이 `Caret` 메뉴(핸들 없음,
 *    여유 0)의 Popup 상단보다 정확히 **29 px** 아래다(density 1 — 핸들 시각 지름 25 dp + 여백 4 dp,
 *    수기 리터럴. `TEXT_CONTEXT_MENU_HANDLE_CLEARANCE_DP` 심볼로 산출하지 않는다). 두 메뉴는 같은
 *    항목 목록을 주입해 Popup 높이가 같으므로 사다리 분기도 같다 — 차이는 하단 anchor 여유뿐이다.
 * 2. **핸들 시각 하단 이하 금지** — `Selection` 메뉴의 Popup 상단 ≥ 마지막 rect 하단의 화면 y +
 *    **25 px**(핸들 시각 지름, 수기 리터럴). rect 하단의 화면 y 는 첫 페이지 anchor 노드
 *    ([EditorCanvasTestTags.FIRST_PAGE_ANCHOR])의 `localToRoot` 로 잰 페이지 상단·배율에서
 *    `EMU ÷ 5,715(mdpi 1 px)` 로 환산한다 — anchor 산식이 아니라 노드 기하에서 나온 값이다.
 * 3. **flip 성립 증거** — `Caret` 메뉴의 Popup 상단이 rect 하단의 화면 y 이상이다(위쪽 배치나
 *    fallback 이었다면 rect 위에 놓인다).
 *
 * 대조 leg 는 rect 를 페이지 아래쪽에 두어 위쪽 1순위 배치를 만들고, 같은 두 메뉴의 Popup 상단이
 * **동일**(Δ = 0)하며 Popup 하단이 rect 상단 위에 있음을 단언한다 — 상단 anchor 는 핸들 여유와
 * 무관하다(위쪽 배치 회귀 없음).
 *
 * # pre-fix RED 실측
 *
 * 하단 anchor 여유가 없던 코드(`textContextMenuAnchors(rects)` 단일 인자, gap 72,000 EMU 뿐)에서
 * 이 클래스를 실행하면 flip leg 의 단언 1 이 `Δ = 0`(기대 29), 단언 2 가 `Popup 상단 = rect 하단 +
 * 약 7 px`(기대 ≥ 25) 로 실패한다 — 실기기에서 관측된 "Popup window 가 두 핸들을 완전히 덮는다"
 * 와 같은 기하다. 대조 leg 는 pre-fix 에서도 GREEN 이다(위쪽 배치는 원래 무관).
 *
 * # 하네스
 *
 * root `1280dp × 1280dp` density 1(mdpi), 캔버스 rect `(130, 104)`~`(1020, 1250) dp` 를 부모
 * offset + `requiredSize` 로 재현한다([components.SelectedElementContextMenuOriginGuardTest] 와
 * 같은 좌표 — 인셋 가드 선례 캔버스 rect). 문서는 A4 1 페이지, 선택 rect 와 caret rect 는
 * [StubLayoutEngine] 고정값으로 같은 rect 를 공급한다. 메뉴 종류는 `mutableStateOf` 로 한
 * `setContent` 안에서 전환한다(테스트당 `setContent` 1 회 제약).
 *
 * @see com.starpiece.docunote.presentation.compose.screens.model.textContextMenuAnchors
 * @see com.starpiece.docunote.presentation.layout.screenLengthToPageLocalEmu
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], qualifiers = "w1280dp-h1280dp-land-mdpi")
class TextContextMenuHandleClearanceGuardTest : BaseTest() {

    @get:Rule
    val composeTestRule = createAndroidComposeRule<ComponentActivity>()

    /**
     * flip 배치 — 선택 rect 를 페이지 최상단(page-local top = 0)에 두어 메뉴가 위로 놓일 자리가
     * 없게 만든다. `Selection` → `Caret` 전환으로 같은 rect 의 두 Popup 상단을 잰다.
     */
    @Test
    fun `flip 배치 — Selection 메뉴 상단이 핸들 시각 하단 아래이고 Caret 메뉴보다 29px 아래다`() {
        val rect = RectEMU(left = 100_000L, top = 0L, right = 1_000_000L, bottom = 200_000L)
        val measured = measureBothMenus(rect)

        // 3. flip 성립 증거 — Caret 메뉴(여유 0)가 rect 아래에 놓였다.
        assertWithMessage(
            "flip 전제 불성립 — Caret 메뉴 Popup 상단(${measured.caretPopupY})이 rect 하단 화면 y" +
                "(${measured.rectBottomRootY}) 위에 있다(위쪽 배치 또는 fallback)"
        ).that(measured.caretPopupY.toDouble()).isAtLeast(measured.rectBottomRootY - TOLERANCE_PX)

        // 1. 핸들 여유 리터럴 — 29 px(25 dp 핸들 + 4 dp 여백, density 1).
        val delta = measured.selectionPopupY - measured.caretPopupY
        assertWithMessage(
            "Selection 메뉴 Popup 상단이 Caret 메뉴보다 정확히 29 px 아래여야 한다 — 실측 Δ=$delta" +
                " (selection=${measured.selectionPopupY}, caret=${measured.caretPopupY})"
        ).that(delta).isEqualTo(HANDLE_CLEARANCE_PX)

        // 2. Popup 상단 ≥ 핸들 시각 하단(rect 하단 + 25 px).
        val handleBottomRootY = measured.rectBottomRootY + HANDLE_VISUAL_SIZE_PX
        assertWithMessage(
            "Selection 메뉴 Popup 상단(${measured.selectionPopupY})이 핸들 시각 하단" +
                "(rect 하단 ${measured.rectBottomRootY} + 25 = $handleBottomRootY) 위에 있다 — Popup 이 핸들을 덮는다"
        ).that(measured.selectionPopupY.toDouble()).isAtLeast(handleBottomRootY - TOLERANCE_PX)
    }

    /**
     * 대조 leg — 선택 rect 를 페이지 아래쪽(page-local top = 5,000,000 EMU)에 두어 위쪽 1순위 배치를
     * 만든다. 핸들 여유는 하단 anchor 에만 작용하므로 두 메뉴의 Popup 상단은 같아야 한다.
     */
    @Test
    fun `위쪽 배치 — 핸들 여유가 상단 anchor 배치에 영향을 주지 않는다`() {
        val rect = RectEMU(left = 100_000L, top = 5_000_000L, right = 1_000_000L, bottom = 5_200_000L)
        val measured = measureBothMenus(rect)

        // 위쪽 배치 증거 — Popup 하단이 rect 상단 위.
        assertWithMessage(
            "위쪽 배치 전제 불성립 — Selection 메뉴 Popup 하단(${measured.selectionPopupY + measured.popupHeightPx})이" +
                " rect 상단 화면 y(${measured.rectTopRootY}) 아래다"
        ).that((measured.selectionPopupY + measured.popupHeightPx).toDouble())
            .isAtMost(measured.rectTopRootY + TOLERANCE_PX)

        assertWithMessage(
            "위쪽 배치에서는 Selection/Caret 메뉴의 Popup 상단이 같아야 한다 — selection=${measured.selectionPopupY}," +
                " caret=${measured.caretPopupY}"
        ).that(measured.selectionPopupY).isEqualTo(measured.caretPopupY)
    }

    // ==========================================================================================
    // 측정
    // ==========================================================================================

    private data class Measurement(
        val selectionPopupY: Int,
        val caretPopupY: Int,
        val popupHeightPx: Int,
        val rectTopRootY: Double,
        val rectBottomRootY: Double
    )

    private fun measureBothMenus(rect: RectEMU): Measurement {
        val document = buildDocument()
        val page = document.pages.first() as PermanentPage
        val paragraphId = page.flow.paragraphs.first().id

        val layoutEngine = StubLayoutEngine()
        layoutEngine.stubSelectionBounds = listOf(SelectionFragment(pageId = page.id, rects = listOf(rect)))
        layoutEngine.stubCaretPosition = CaretPosition(pageId = page.id, rect = rect, baselineOffsetEmu = 0L)

        var request by mutableStateOf<TextContextMenuRequest>(TextContextMenuRequest.Selection)

        val viewportManager = ViewportManagerImpl(PageFlowAxis.VERTICAL)
        val pipeline = NoOpRenderingPipeline()
        val positionCalculator = PositionCalculatorImpl(screenDensity = 1.0f)
        // 두 메뉴에 같은 항목 목록을 주입한다 — Popup 높이가 같아야 사다리 분기가 같고, 차이가
        //   하단 anchor 여유 하나로 귀속된다.
        val actions = listOf(TextContextMenuAction.Copy, TextContextMenuAction.Paste)

        composeTestRule.setContent {
            Box(
                Modifier
                    .offset(x = CANVAS_START_DP, y = CANVAS_TOP_DP)
                    .requiredSize(width = CANVAS_WIDTH_DP, height = CANVAS_HEIGHT_DP)
            ) {
                EditorCanvas(
                    document = document,
                    inputMode = InputMode.TextInput,
                    renderingPipeline = pipeline,
                    viewportCalculatorFor = { viewportManager },
                    inputCoordinateResolverFor = { viewportManager },
                    positionCalculator = positionCalculator,
                    handwritingViewModel = null,
                    cursor = Cursor(paragraphId, 3),
                    editorViewModel = null,
                    layoutEngine = layoutEngine,
                    selection = Selection(anchor = Cursor(paragraphId, 0), focus = Cursor(paragraphId, 3)),
                    textContextMenuRequest = request,
                    textContextMenuActions = actions,
                    shapeViewModel = null,
                    imageViewModel = null,
                    elementControllers = null,
                    shapeRenderer = null,
                    imageRenderer = null,
                    modifier = Modifier.fillMaxSize()
                )
            }
        }
        settle()

        val selectionPopupY = requirePopupWindowOffset("Selection").y
        val popupHeightPx = popupContentHeightPx()
        val (rectTopRootY, rectBottomRootY) = rectRootY(rect)

        request = TextContextMenuRequest.Caret
        settle()
        val caretPopupY = requirePopupWindowOffset("Caret").y
        assertWithMessage("Caret 메뉴 Popup 높이가 Selection 메뉴와 달라 사다리 분기가 갈릴 수 있다")
            .that(popupContentHeightPx()).isEqualTo(popupHeightPx)

        return Measurement(
            selectionPopupY = selectionPopupY,
            caretPopupY = caretPopupY,
            popupHeightPx = popupHeightPx,
            rectTopRootY = rectTopRootY,
            rectBottomRootY = rectBottomRootY
        )
    }

    private fun settle() {
        composeTestRule.waitForIdle()
        composeTestRule.mainClock.advanceTimeBy(FRAME_ADVANCE_MS)
        composeTestRule.waitForIdle()
    }

    /**
     * 첫 페이지 anchor 노드의 `localToRoot` 로 페이지 상단 화면 y 와 세로 배율을 재고, page-local
     * EMU rect 의 상·하단을 root px 로 환산한다(EMU → mdpi px 는 5,715 EMU/px 수기 상수).
     */
    private fun rectRootY(rect: RectEMU): Pair<Double, Double> {
        val node = composeTestRule.onNodeWithTag(EditorCanvasTestTags.FIRST_PAGE_ANCHOR).fetchSemanticsNode()
        val coordinates = node.layoutInfo.coordinates
        val topLeftRoot = coordinates.localToRoot(Offset.Zero)
        val bottomLeftRoot = coordinates.localToRoot(Offset(0f, node.size.height.toFloat()))
        val scale = (bottomLeftRoot.y - topLeftRoot.y).toDouble() / node.size.height.toDouble()
        assertWithMessage("첫 페이지 anchor 노드에서 유효한 배율을 얻지 못했다(scale=$scale)")
            .that(scale).isGreaterThan(0.0)
        val top = topLeftRoot.y + rect.top / EMU_PER_MDPI_PX * scale
        val bottom = topLeftRoot.y + rect.bottom / EMU_PER_MDPI_PX * scale
        return top to bottom
    }

    private fun requirePopupWindowOffset(label: String): IntOffset {
        val offset = popupWindowOffset()
        assertWithMessage("$label 메뉴 Popup 이 렌더되지 않았다").that(offset).isNotNull()
        return offset!!
    }

    private fun popupWindowOffset(): IntOffset? {
        val shadowWm = Shadows.shadowOf(composeTestRule.activity.windowManager) as ShadowWindowManagerImpl
        val view = shadowWm.views.firstOrNull { it.javaClass.simpleName == POPUP_LAYOUT_VIEW_SIMPLE_NAME }
            ?: return null
        val params = view.layoutParams as? WindowManager.LayoutParams ?: return null
        return IntOffset(params.x, params.y)
    }

    /** Popup 창 layout root 의 높이 — provider 가 소비하는 `popupContentSize.height` 와 같은 노드. */
    private fun popupContentHeightPx(): Int {
        val node = composeTestRule.onNodeWithTag(TextContextMenuTestTags.COPY_ITEM).fetchSemanticsNode()
        return node.layoutInfo.coordinates.findRootCoordinates().size.height
    }

    private fun buildDocument(): Document {
        val run = Run(id = RunId.generate(), text = "Hello", format = SimpleTextFormat().toTextFormat())
        val paragraph = Paragraph(id = ParagraphId.generate(), format = ParagraphFormat(), runs = listOf(run))
        val page = PermanentPage(
            id = PageId.generate(),
            pageSettings = PageSettings(pageSize = PageSize.A4, margins = PageMargins.DEFAULT_40MM),
            overlays = emptyList(),
            flow = TextFlow(paragraphs = listOf(paragraph)),
            ephemeralPageIds = emptyList()
        )
        return Document(id = DocumentId.generate(), pages = listOf(page), metadata = null)
    }

    private companion object {
        /** 캔버스 rect — 인셋 가드 선례 `(130, 104)`~`(1020, 1250) dp`. */
        private val CANVAS_START_DP = 130.dp
        private val CANVAS_TOP_DP = 104.dp
        private val CANVAS_WIDTH_DP = 890.dp
        private val CANVAS_HEIGHT_DP = 1146.dp

        /** 핸들 시각 지름 25 dp + 여백 4 dp — density 1 에서 29 px(수기 리터럴). */
        private const val HANDLE_CLEARANCE_PX = 29

        /** 핸들 시각 지름 25 dp — density 1 에서 25 px(수기 리터럴). */
        private const val HANDLE_VISUAL_SIZE_PX = 25

        /** mdpi(160 dpi) 1 px = 914,400 / 160 = 5,715 EMU. */
        private const val EMU_PER_MDPI_PX = 5715.0

        /** localToRoot·EMU 환산의 반올림 오차 허용. */
        private const val TOLERANCE_PX = 1.5

        private const val FRAME_ADVANCE_MS = 32L
    }
}
