package com.starpiece.docunote.presentation.compose.screens

import android.graphics.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.junit4.ComposeContentTestRule
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.unit.IntSize
import com.google.common.truth.Truth.assertThat
import com.starpiece.docunote.BaseTest
import com.starpiece.docunote.domain.document.model.Document
import com.starpiece.docunote.domain.document.model.DocumentId
import com.starpiece.docunote.domain.document.model.Page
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
import com.starpiece.docunote.domain.editor.model.SimpleTextFormat
import com.starpiece.docunote.domain.layout.CoordinateSystem
import com.starpiece.docunote.domain.layout.PositionCalculator
import com.starpiece.docunote.domain.layout.TransformState
import com.starpiece.docunote.presentation.input.InputMode
import com.starpiece.docunote.presentation.layout.ViewportPivot
import com.starpiece.docunote.presentation.rendering.PageViewport
import com.starpiece.docunote.presentation.rendering.RenderMediaContext
import com.starpiece.docunote.presentation.rendering.RenderingPipeline
import com.starpiece.docunote.presentation.rendering.ViewportManagerImpl
import io.mockk.mockk
import java.util.concurrent.atomic.AtomicReference
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * 첫 페이지 [EditorCanvasTestTags.FIRST_PAGE_ANCHOR] 기반 AC2 매트릭스 봉인.
 *
 * 진입 배치 fix (host-frame layout-origin 복원) 이후, 첫 페이지가
 *  - **진입 시점**: viewport 정중앙 (가로 + 세로 양축, AC1)
 *  - **사용자 zoom (MIN_SCALE / MAX_SCALE)**: 화면에서 사라지지 않음 + 좌상단으로 "더 박히지" 않음 (AC2)
 * 임을 단일 A4 + 멀티페이지 × {MIN_SCALE, 진입, MAX_SCALE} 매트릭스로 단언한다.
 *
 * # 측정 source — 실 production [EditorCanvasTestTags.FIRST_PAGE_ANCHOR] 노드
 *
 * 첫 페이지 anchor 는 [EditorCanvasTestTags.CONTENT_ANCHOR] (content origin = 첫 페이지 좌상단)
 * 안 자식으로, span `(0,0)~(firstPageW, firstPageH)` 을 차지한다. 따라서 이 노드의 root-space rect
 * 가 곧 첫 페이지의 화면 rect 다 (좌표 변환 0). cumulative span (CONTENT_ANCHOR) 으로는 멀티페이지
 * 에서 첫 페이지 세로중앙을 직접 측정할 수 없으므로 (cumulative bottom 이 첫 페이지 bottom 이 아님),
 * 첫 페이지 전용 anchor 를 분리 부착해 측정한다.
 *
 * # 진입 행 — 실 노드 localToRoot (host-frame 회귀 직접 포착)
 *
 * 진입 (centered) 행은 production 이 진입 시 commit 하는 `centered` transform 을 그대로 들고 있는
 * 실 production 노드의 [androidx.compose.ui.layout.LayoutCoordinates.localToRoot] 를 측정한다.
 * 이 값은 graphicsLayer scale / translation / transformOrigin pivot **그리고** padded inner Box 의
 * layout placement 까지 모두 합성된 진짜 화면 좌표다 — host-frame layout-origin 변위가 되살아나면
 * 비대칭/off-screen 마진으로 그것을 포착한다 (경화 oracle 2종과 동일 측정 모델).
 *
 * # MIN/MAX 행 — production zoom cascade 의 화면 geometry
 *
 * MIN_SCALE / MAX_SCALE 는 사용자 pinch zoom 으로만 도달하는 상태다. JVM/Robolectric 의 Compose
 * touch injection 은 production 의 `awaitEachGesture` 2-finger zoom 펌프를 구동하지 못하므로 (실측
 * 확인), 실 노드를 그 scale 로 고착시킬 수 없다. 대신 production zoom cascade
 * ([com.starpiece.docunote.presentation.rendering.ViewportManagerImpl.computeInitialTransform] →
 * [TransformState.zoom] (viewport-center pivot = [ViewportPivot.center]) →
 * [com.starpiece.docunote.presentation.rendering.ViewportManagerImpl.constrainTransform]) 로 MIN/MAX
 * [TransformState] 를 산출하고, production graphicsLayer 의 forward 식
 * (`screen = (content − offset)·scale + pivot·(1 − scale)`, [TransformState] KDoc 명시) 으로 첫 페이지
 * rect 의 화면 좌표를 합성한다. 이때 **첫 페이지 content 치수 (anchor 의 local span)** 와 **pivot**
 * 은 진입 행이 들고 있는 실 production 노드에서 측정한 값을 그대로 쓴다 (anchor local size = 첫 페이지
 * span, pivot = [ViewportPivot.center] = production SSoT). host-frame layout-origin 봉인은 진입 행의
 * 실 노드 측정 + 진입 배치 경화 oracle 2종 + GRAPHICS_LAYER_BOX 분리 측정 봉인이 전담하며, 본
 * MIN/MAX 행은 그 위에 올라타는 zoom geometry (center-in-viewport) 만 추가 단언한다.
 *
 * # 판정 이원화
 *
 * - **진입 (centered)**:
 *     - 단일 페이지 (cumulative content 가 viewport 높이 band 안 — 첫 페이지 세로중앙 도달):
 *       첫 페이지 rect 정중앙 ±ε (양축) — AC1.
 *     - 멀티페이지 (cumulative content > viewport — production 이 스크롤 경계 clamp 로 첫 페이지를
 *       상단 고정): 가로 정중앙 ±ε + 첫 페이지가 viewport 안에 보임 (pageTop ≥ 0, 가로 in-viewport) +
 *       viewport 중심점이 첫 페이지 rect 안 (좌상단 박힘 차단) — AC1 의 "첫 페이지가 보인다" 정합.
 *       (긴 문서의 첫 페이지 세로 정중앙은 스크롤 경계와 양립 불가 — production 의 올바른 거동.)
 * - **MIN_SCALE / MAX_SCALE**: (첫 페이지 rect ∩ viewport 면적 > 0) **AND** (viewport 중심 X 가 첫
 *   페이지 rect 의 X 범위 안) — AC2. 단순 ∩>0 은 페이지가 좌상단으로 상당히 변위해도 1px 만 겹치면
 *   통과하므로, "viewport 중심 X 가 페이지 X 범위 안" bounded 가드로 "좌상단으로 더 박힘" 회귀 방향을
 *   직접 봉인한다. 가로 중앙 정합은 zoom-out (MIN, 페이지 < viewport) / zoom-in (MAX, 페이지 >
 *   viewport) / 페이지 수 (단일 / 멀티) 전 조합에서 production 의 올바른 거동 (가로 단일 컬럼 중앙
 *   정렬) 으로 성립하며, host-frame 회귀 (content 가 좌상단 ≈(−2566·scale, −2269·scale) 로 변위) 시
 *   페이지 X 범위가 통째로 음수로 빠져 viewport 중심 X 가 범위 밖으로 나가 FAIL 한다. 세로축은 production
 *   이 스크롤 상태 (top-pinned / centered / scrolled) 에 따라 첫 페이지를 정당하게 다른 위치에 두므로
 *   (예: 멀티페이지 MIN 은 첫 페이지가 상단), 세로 중심 가드 대신 ∩>0 (비-소실) 로 봉인한다. zoom 으로
 *   페이지 일부가 viewport 밖으로 나가는 정상 동작은 허용 (진입 ±ε 보다 약한 중간 게이트, AC2 원문 정합).
 *
 * # 환경
 *
 * landscape viewport (폭 2000 > 높이 1400). DEFAULT_DPI = 160.
 */
@RunWith(RobolectricTestRunner::class)
@Config(manifest = Config.NONE, sdk = [33])
class EditorCanvasFirstPageAnchorAc2MatrixTest : BaseTest() {

    @get:Rule
    val composeTestRule = createComposeRule()

    private class NoOpRenderingPipeline : RenderingPipeline {
        override fun renderPage(
            canvas: Canvas,
            document: Document,
            page: Page,
            mediaContext: RenderMediaContext
        ) { /* no-op */ }

        override fun renderDocument(
            document: Document,
            mediaContext: RenderMediaContext,
            onPageBegin: (page: Page, pageIndex: Int) -> Canvas,
            onPageEnd: (page: Page, pageIndex: Int) -> Unit
        ) { /* no-op */ }

        override fun renderViewport(
            canvas: Canvas,
            document: Document,
            viewportPages: List<PageViewport>,
            mediaContext: RenderMediaContext,
            skipElementIds: Set<com.starpiece.docunote.domain.document.model.ElementId>
        ) { /* no-op */ }

        override fun invalidateAllCaches() { /* no-op */ }
    }

    private val viewportWidth = 2000
    private val viewportHeight = 1400
    private val dpi = CoordinateSystem.DEFAULT_DPI
    private val epsilon = 1.0f

    // ======================================================================================
    // 단일 A4
    // ======================================================================================

    @Test
    fun singleA4_entry_first_page_centered_both_axes() {
        assertEntryCentered(buildPortraitA4Document(pageCount = 1), "단일 A4", expectVerticalCenter = true)
    }

    @Test
    fun singleA4_min_scale_first_page_not_disappeared() {
        assertZoomCenterInViewport(
            document = buildPortraitA4Document(pageCount = 1),
            label = "단일 A4 / MIN_SCALE",
            targetMin = true
        )
    }

    @Test
    fun singleA4_max_scale_first_page_not_disappeared() {
        assertZoomCenterInViewport(
            document = buildPortraitA4Document(pageCount = 1),
            label = "단일 A4 / MAX_SCALE",
            targetMin = false
        )
    }

    // ======================================================================================
    // 멀티페이지 (첫 페이지 대상)
    // ======================================================================================

    @Test
    fun multiPage_entry_first_page_horizontally_centered_and_visible() {
        // 긴 문서 — production 이 스크롤 경계 clamp 로 첫 페이지를 상단 고정 → 세로 정중앙 미보장.
        //   가로 정중앙 + 첫 페이지 visible(pageTop≥0) + viewport 중심점 in page 만 단언
        //   (세로 정중앙은 스크롤 경계와 양립 불가 — production 의 올바른 거동. AC1 "보인다" 정합).
        assertEntryCentered(
            buildPortraitA4Document(pageCount = 3),
            "멀티페이지(3) — 첫 페이지",
            expectVerticalCenter = false
        )
    }

    @Test
    fun multiPage_min_scale_first_page_not_disappeared() {
        assertZoomCenterInViewport(
            document = buildPortraitA4Document(pageCount = 3),
            label = "멀티페이지(3) / MIN_SCALE — 첫 페이지",
            targetMin = true
        )
    }

    @Test
    fun multiPage_max_scale_first_page_not_disappeared() {
        assertZoomCenterInViewport(
            document = buildPortraitA4Document(pageCount = 3),
            label = "멀티페이지(3) / MAX_SCALE — 첫 페이지",
            targetMin = false
        )
    }

    // ======================================================================================
    // 진입 (centered) — 실 production FIRST_PAGE_ANCHOR 노드 localToRoot 양축 정중앙
    // ======================================================================================

    private fun assertEntryCentered(document: Document, label: String, expectVerticalCenter: Boolean) {
        val viewportManager = ViewportManagerImpl()
        val measured = hostAndMeasureFirstPageAnchor(document, viewportManager)

        val entry = viewportManager.computeInitialTransform(
            document = document,
            viewportSize = IntSize(viewportWidth, viewportHeight),
            dpi = dpi
        )

        val leftMargin = measured.pageLeft
        val rightMargin = viewportWidth.toFloat() - measured.pageRight
        val topMargin = measured.pageTop
        val bottomMargin = viewportHeight.toFloat() - measured.pageBottom
        val viewportCenterX = viewportWidth.toFloat() / 2f
        val viewportCenterY = viewportHeight.toFloat() / 2f
        val viewportCenterInPage =
            viewportCenterX in measured.pageLeft..measured.pageRight &&
                viewportCenterY in measured.pageTop..measured.pageBottom

        println("=== AC2 매트릭스 — 진입(centered) 봉인: $label (expectVerticalCenter=$expectVerticalCenter) ===")
        println("viewport       = ${viewportWidth}x$viewportHeight")
        println("entry transform= scale=${entry.scale} offsetX=${entry.offsetX} offsetY=${entry.offsetY}")
        println("first-page rect X=[${measured.pageLeft}, ${measured.pageRight}] Y=[${measured.pageTop}, ${measured.pageBottom}]")
        println("margins L=$leftMargin R=$rightMargin T=$topMargin B=$bottomMargin ; viewportCenterInPage=$viewportCenterInPage")

        // fit-whole 진입 (scale < 1.0).
        assertThat(entry.scale).isLessThan(1.0f)
        // 가로 정중앙 (양 컬럼 공통, AC1 가로축).
        assertThat(measured.pageLeft).isGreaterThan(0f)
        assertThat(measured.pageRight).isLessThan(viewportWidth.toFloat())
        assertThat(kotlin.math.abs(leftMargin - rightMargin)).isLessThan(epsilon)
        // 첫 페이지가 화면에 보임 — 상단 off-screen / 좌상단 박힘 차단.
        assertThat(measured.pageTop).isAtLeast(0f)
        assertThat(viewportCenterInPage).isTrue()

        if (expectVerticalCenter) {
            // 단일 페이지 — 세로 정중앙 (AC1 세로축, 양축 정중앙).
            assertThat(measured.pageBottom).isLessThan(viewportHeight.toFloat())
            assertThat(kotlin.math.abs(topMargin - bottomMargin)).isLessThan(epsilon)
        }
    }

    // ======================================================================================
    // MIN/MAX — production zoom cascade geometry: center-in-viewport bounded 가드
    // ======================================================================================

    private fun assertZoomCenterInViewport(document: Document, label: String, targetMin: Boolean) {
        val viewportManager = ViewportManagerImpl()
        // 첫 페이지 anchor 의 local span (= 첫 페이지 content 치수) 을 실 production 노드에서 측정.
        //   anchor 는 content origin 에 anchored 되어 있어 local (0,0)~(w,h) = 첫 페이지 (content) rect.
        val measured = hostAndMeasureFirstPageAnchor(document, viewportManager)
        val firstPageContentWidthPx = measured.localWidth
        val firstPageContentHeightPx = measured.localHeight

        // production zoom cascade — 진입 transform 에서 viewport-center pivot 으로 zoom 후 constrain.
        //   factor 는 coerceIn(MIN_SCALE, MAX_SCALE) 로 clamp 되므로 극단값이면 정확히 bound 도달.
        val entry = viewportManager.computeInitialTransform(
            document = document,
            viewportSize = IntSize(viewportWidth, viewportHeight),
            dpi = dpi
        )
        val pivot = ViewportPivot.center(IntSize(viewportWidth, viewportHeight))
        val zoomFactor = if (targetMin) 0.0001f else 100000f
        val zoomed = entry.zoom(factor = zoomFactor, pivotX = pivot.x, pivotY = pivot.y)
        val target = viewportManager.constrainTransform(
            document = document,
            transformState = zoomed,
            viewportSize = IntSize(viewportWidth, viewportHeight),
            dpi = dpi
        )
        val expectedScale = if (targetMin) TransformState.MIN_SCALE else TransformState.MAX_SCALE
        // clamp 로 정확히 bound 도달 확인 (게이트 비-vacuity — 실제 MIN/MAX 상태를 단언).
        assertThat(target.scale).isWithin(1e-3f).of(expectedScale)

        // production graphicsLayer forward 식으로 첫 페이지 rect 화면 좌표 합성.
        //   screen = (content - offset)*scale + pivot*(1 - scale)   (TransformState KDoc 명시 식)
        //   pivot = ViewportPivot.center (production SSoT — forward/inverse 공유 pivot).
        val tl = forwardScreen(target, 0f, 0f, pivot)
        val br = forwardScreen(target, firstPageContentWidthPx, firstPageContentHeightPx, pivot)
        val pageLeft = tl.first
        val pageTop = tl.second
        val pageRight = br.first
        val pageBottom = br.second

        // viewport rect.
        val vpLeft = 0f
        val vpTop = 0f
        val vpRight = viewportWidth.toFloat()
        val vpBottom = viewportHeight.toFloat()

        // 조건 1 — 비-소실: 첫 페이지 rect ∩ viewport 면적 > 0.
        val interLeft = maxOf(pageLeft, vpLeft)
        val interTop = maxOf(pageTop, vpTop)
        val interRight = minOf(pageRight, vpRight)
        val interBottom = minOf(pageBottom, vpBottom)
        val interArea = maxOf(0f, interRight - interLeft) * maxOf(0f, interBottom - interTop)

        // 조건 2 — 방향성 봉인: viewport 중심 X 가 첫 페이지 rect 의 X 범위 안 (가로 중앙 정합).
        //   페이지가 좌상단 코너로 "더 박히면" 페이지 X 범위가 통째로 음수로 빠져 viewport 중심 X 가
        //   범위 밖으로 나가 FAIL. 세로축은 production 의 스크롤 상태에 따라 첫 페이지 위치가 정당하게
        //   달라지므로 (top-pinned / centered / scrolled) ∩>0 (비-소실) 로 봉인한다.
        val viewportCenterX = (vpLeft + vpRight) / 2f
        val viewportCenterXInPage = viewportCenterX in pageLeft..pageRight

        println("=== AC2 매트릭스 — zoom 비-소실 + viewport-center-X-in-page 봉인: $label ===")
        println("viewport            = ${viewportWidth}x$viewportHeight")
        println("entry transform     = scale=${entry.scale} offsetX=${entry.offsetX} offsetY=${entry.offsetY}")
        println("target transform    = scale=${target.scale} offsetX=${target.offsetX} offsetY=${target.offsetY} (expected $expectedScale)")
        println("first-page content  = ${firstPageContentWidthPx}x$firstPageContentHeightPx (실 anchor local span)")
        println("first-page rect     = X=[$pageLeft, $pageRight] Y=[$pageTop, $pageBottom]")
        println("∩viewport 면적       = $interArea ; viewportCenterX=$viewportCenterX inPageX=$viewportCenterXInPage")

        // 비-소실 + 방향성 봉인 (좌상단 "더 박힘" 회귀 차단).
        assertThat(interArea).isGreaterThan(0f)
        assertThat(viewportCenterXInPage).isTrue()
    }

    /**
     * production graphicsLayer forward 식 — `screen = (content − offset)·scale + pivot·(1 − scale)`.
     * [TransformState.screenToContent] KDoc 에 명시된 graphicsLayer forward 식이며 (inverse 의
     * 역산), pivot 은 [ViewportPivot.center] (production SSoT) 다.
     */
    private fun forwardScreen(
        t: TransformState,
        contentX: Float,
        contentY: Float,
        pivot: Offset
    ): Pair<Float, Float> {
        val screenX = (contentX - t.offsetX) * t.scale + pivot.x * (1f - t.scale)
        val screenY = (contentY - t.offsetY) * t.scale + pivot.y * (1f - t.scale)
        return screenX to screenY
    }

    /**
     * 첫 페이지 화면 4-edge (host frame 기준, localToRoot) + anchor local span.
     */
    private data class FirstPageMeasurement(
        val pageLeft: Float,
        val pageRight: Float,
        val pageTop: Float,
        val pageBottom: Float,
        val localWidth: Float,
        val localHeight: Float
    )

    /**
     * 실 [EditorCanvas] 호스팅 후 [EditorCanvasTestTags.FIRST_PAGE_ANCHOR] 노드의 transform-합성
     * 화면 위치 (`localToRoot`) 와 local span 을 측정해 첫 페이지 4-edge 를 host frame 기준으로 환산한다.
     */
    private fun hostAndMeasureFirstPageAnchor(
        document: Document,
        viewportManager: ViewportManagerImpl
    ): FirstPageMeasurement {
        val pipeline = NoOpRenderingPipeline()
        val positionCalculator = mockk<PositionCalculator>(relaxed = true)
        val hostPosition = AtomicReference<Offset>(Offset.Unspecified)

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
                    inputMode = InputMode.TextInput,
                    renderingPipeline = pipeline,
                    viewportCalculator = viewportManager,
                    inputCoordinateResolver = viewportManager,
                    positionCalculator = positionCalculator,
                    handwritingViewModel = null,
                    cursor = null,
                    editorViewModel = null,
                    layoutEngine = null,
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
                        .onGloballyPositioned { coords ->
                            hostPosition.set(coords.positionInRoot())
                        }
                )
            }
        }
        composeTestRule.waitForIdle()

        val hostX = hostPosition.get().x
        val hostY = hostPosition.get().y

        val node = composeTestRule
            .onNodeWithTag(EditorCanvasTestTags.FIRST_PAGE_ANCHOR)
            .fetchSemanticsNode()
        val coords = node.layoutInfo.coordinates
        val topLeft = coords.localToRoot(Offset.Zero)
        val bottomRight = coords.localToRoot(
            Offset(coords.size.width.toFloat(), coords.size.height.toFloat())
        )

        return FirstPageMeasurement(
            pageLeft = topLeft.x - hostX,
            pageRight = bottomRight.x - hostX,
            pageTop = topLeft.y - hostY,
            pageBottom = bottomRight.y - hostY,
            localWidth = coords.size.width.toFloat(),
            localHeight = coords.size.height.toFloat()
        )
    }

    // ==============================
    // Fixture
    // ==============================

    private fun buildPortraitA4Document(
        pageCount: Int,
        id: DocumentId = DocumentId.generate()
    ): Document {
        val pages = (0 until pageCount).map {
            val run = Run(
                id = RunId.generate(),
                text = "",
                format = SimpleTextFormat().toTextFormat()
            )
            val paragraph = Paragraph(
                id = ParagraphId.generate(),
                format = ParagraphFormat(),
                runs = listOf(run)
            )
            val flow = TextFlow(paragraphs = listOf(paragraph))
            PermanentPage(
                id = PageId.generate(),
                pageSettings = PageSettings(
                    pageSize = PageSize.A4,
                    margins = PageMargins.DEFAULT_40MM
                ),
                overlays = emptyList(),
                flow = flow,
                ephemeralPageIds = emptyList()
            )
        }
        return Document(
            id = id,
            pages = pages,
            metadata = null
        )
    }
}
