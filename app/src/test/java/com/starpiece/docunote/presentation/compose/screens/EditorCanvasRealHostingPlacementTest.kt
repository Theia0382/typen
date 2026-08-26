package com.starpiece.docunote.presentation.compose.screens

import android.graphics.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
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
import com.starpiece.docunote.presentation.input.InputMode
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
 * 실 production [EditorCanvas] 를 Robolectric 에 호스팅하여 진입 시 첫 페이지가 viewport
 * 정중앙 (가로 + 세로) 에 fit-whole 로 배치됨을, **호스팅된 실 노드의 transform-합성 화면
 * 위치** 로 직접 측정해 봉인한다.
 *
 * # 왜 실 노드 [androidx.compose.ui.layout.LayoutCoordinates.localToRoot] 측정인가 (false-green 제거)
 *
 * 진입 transformState 를 test-local forward 모델
 * (`screen = (c − offset)·scale + P·(1 − scale)`) 로 다시 계산해 마진 대칭을 단언하면,
 * 그 forward 식이 graphicsLayer 의 **layout placement** (= 거대 padded inner Box 의 부모 Box
 * 안 정렬 위치) 를 0 으로 가정하므로, 실제로 페이지가 화면 밖으로 밀려나도 식 위에서는 항상
 * 대칭 정중앙(|Δ|=0)이 나온다. 즉 production 산식을 test 가 재유도해 자기 자신과 비교하는
 * 항등식 false-green 이다.
 *
 * 본 테스트는 그 대신 **호스팅된 실 [EditorCanvasTestTags.CONTENT_ANCHOR] 노드** (= 첫 페이지
 * content origin 에 anchored 된 Box) 의 transform-aware 화면 위치를
 * `LayoutCoordinates.localToRoot(Offset.Zero)` / `localToRoot(size)` 로 측정한다. 이 값은
 * graphicsLayer 의 scale / translation / transformOrigin pivot **그리고** padded inner Box 의
 * layout placement 까지 모두 합성된 진짜 화면 좌표다. 따라서 production 이 페이지를 화면 밖으로
 * 보내면 이 측정이 음수 마진으로 그것을 포착한다 (forward 모델이 못 잡던 결함).
 *
 * # 양축 대칭 마진 oracle (실 노드 4-edge)
 *
 * CONTENT_ANCHOR 의 root top-left / bottom-right 를 EditorCanvas host frame (hostChild 의
 * `positionInRoot`) 기준으로 환산해 첫 페이지 화면 left/right/top/bottom edge 를 얻는다.
 * **좌우 마진 대칭 (`|leftMargin − rightMargin| < ε`) AND 상하 마진 대칭
 * (`|topMargin − bottomMargin| < ε`)** + 4-edge 모두 viewport 안 을 단언한다 (단측 검사 아님 —
 * 비대칭 collapse / off-screen 둘 다 차단).
 *
 * # DI 없이 실 EditorCanvas 호스팅이 가능한 이유
 *
 * EditorCanvas 의 ViewModel 의존(handwritingViewModel / cursor / editorViewModel / layoutEngine /
 * shapeViewModel / imageViewModel / shapeRenderer / imageRenderer)은 모두 nullable + default null
 * 이며, 각 시각 Layer / [com.starpiece.docunote.presentation.compose.screens.layers.EditorInputLayer]
 * 진입은 non-null guard 로 보호된다. 따라서 이들을 모두 null 로 두면 Koin/DI 결합 없이도 다음
 * 비-null 필수 의존만으로 실 EditorCanvas 가 호스팅된다:
 *
 * - [ViewportManagerImpl] — `viewportCalculator` 와 `inputCoordinateResolver` 를 **동시 구현**
 *   (단일 인스턴스가 두 인터페이스를 충족). computeCumulativeContentWidthPx / getPageViewports /
 *   computeInitialTransform 등 실 프로덕션 산식이 그대로 구동된다.
 * - no-op [RenderingPipeline] — 페이지 본문 draw 경로는 가로/세로 위치에 무관 (X/Y agnostic)
 *   하므로, 실제 glyph draw 없이도 배치 토폴로지 (graphicsLayer scale/translation/pivot) 는 100%
 *   실 프로덕션 코드로 구동된다. 따라서 본 테스트의 페이지 위치 단언은 충실하다.
 * - relaxed mock [PositionCalculator] — cursor/layoutEngine 이 null 이라 CursorLayer 진입 0,
 *   handwritingViewModel 이 null 이라 InkPreviewLayer 진입 0 → 호출되지 않음(구조 인자로만 전달).
 *
 * # 측정 기준점 (CONTENT_ANCHOR = 첫 페이지 content origin)
 *
 * CONTENT_ANCHOR 노드는 graphicsLayer 안에서 `.offset(visibleW, visibleH)` 로 padded inner Box
 * 의 content origin 위치에 놓이고 `.size(cumulativeW, cumulativeH)` 로 content 영역 크기를
 * 가진다. 즉 그 노드의 root top-left = 첫 페이지 (content (0,0)) 의 화면 위치, bottom-right =
 * (content (cumW, cumH)) 의 화면 위치다. `localToRoot` 가 graphicsLayer transform 까지 합성하므로
 * 이 측정은 실제 화면에 칠해지는 첫 페이지 사각형과 동일하다.
 *
 * # 환경
 *
 * landscape viewport (폭 2000 > 높이 1400) + portrait A4 단일 문서 (contentW ≈ 1322px @160dpi <
 * viewportW). 첫 컴포지션 + onSizeChanged 측정을 [createComposeRule] 로 구동.
 */
@RunWith(RobolectricTestRunner::class)
@Config(manifest = Config.NONE, sdk = [33])
class EditorCanvasRealHostingPlacementTest : BaseTest() {

    @get:Rule
    val composeTestRule = createComposeRule()

    /**
     * 페이지 본문 draw 를 수행하지 않는 no-op [RenderingPipeline]. Investigation §2.1 이 확정한
     * 대로, 가로 배치는 graphicsLayer + layout placement 가 단독 결정하며 본 메서드는 가로 위치에
     * 무관(X=0 agnostic) 하므로 draw 생략이 위치 단언의 충실성을 해치지 않는다.
     */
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

    /**
     * 핵심 봉인 — 실 EditorCanvas 호스팅 후 첫 페이지 [EditorCanvasTestTags.CONTENT_ANCHOR] 노드의
     * **transform-합성 화면 위치** 를 `localToRoot` 로 직접 측정하여, 첫 페이지 4-edge 가 viewport
     * 안 양축 대칭 정중앙에 배치됨을 단언한다.
     *
     * forward 모델 재유도(항등식 false-green)·거친 glBox 단측 게이트는 제거했다. 측정은 실
     * graphicsLayer transform + padded inner Box layout placement 가 모두 합성된 진짜 화면 좌표다.
     */
    @Test
    fun real_editor_canvas_page_centered_by_real_node_position() {
        val document = buildSinglePagePortraitA4Document()
        val viewportManager = ViewportManagerImpl()
        val pipeline = NoOpRenderingPipeline()
        val positionCalculator = mockk<PositionCalculator>(relaxed = true)

        val viewportWidth = 2000
        val viewportHeight = 1400

        val placement = hostAndMeasureContentAnchor(
            document = document,
            viewportManager = viewportManager,
            pipeline = pipeline,
            positionCalculator = positionCalculator,
            viewportWidth = viewportWidth,
            viewportHeight = viewportHeight
        )

        val entry = viewportManager.computeInitialTransform(
            document = document,
            viewportSize = androidx.compose.ui.unit.IntSize(viewportWidth, viewportHeight),
            dpi = CoordinateSystem.DEFAULT_DPI
        )

        // === 실 노드 4-edge → host frame 기준 마진 ===
        val leftMargin = placement.pageLeft
        val rightMargin = viewportWidth.toFloat() - placement.pageRight
        val topMargin = placement.pageTop
        val bottomMargin = viewportHeight.toFloat() - placement.pageBottom

        println("=== 실 EditorCanvas CONTENT_ANCHOR 실측 (localToRoot) 봉인 ===")
        println("viewport             = ${viewportWidth}x$viewportHeight (landscape)")
        println("entry transform      = scale=${entry.scale} offsetX=${entry.offsetX} offsetY=${entry.offsetY}")
        println("--- 첫 페이지 실 화면 edge (host frame 기준, localToRoot) ---")
        println("page screen X range  = [${placement.pageLeft}, ${placement.pageRight}]")
        println("page screen Y range  = [${placement.pageTop}, ${placement.pageBottom}]")
        println("--- 양축 마진 (실측) ---")
        println("left=$leftMargin right=$rightMargin  (|Δ|=${kotlin.math.abs(leftMargin - rightMargin)})")
        println("top=$topMargin bottom=$bottomMargin  (|Δ|=${kotlin.math.abs(topMargin - bottomMargin)})")

        // === 단언 1 — fit-whole 진입 (scale < 1.0) ===
        assertThat(entry.scale).isLessThan(1.0f)

        // === 단언 2 — 첫 페이지 전체가 viewport 안 (off-screen / 안보임 차단) ===
        assertThat(placement.pageLeft).isGreaterThan(0f)
        assertThat(placement.pageRight).isLessThan(viewportWidth.toFloat())
        assertThat(placement.pageTop).isGreaterThan(0f)
        assertThat(placement.pageBottom).isLessThan(viewportHeight.toFloat())

        // === 단언 3 — 좌우 마진 대칭 (가로 정중앙) ===
        assertThat(kotlin.math.abs(leftMargin - rightMargin)).isLessThan(1.0f)

        // === 단언 4 — 상하 마진 대칭 (세로 정중앙) ===
        assertThat(kotlin.math.abs(topMargin - bottomMargin)).isLessThan(1.0f)
    }

    /**
     * 첫 페이지 화면 4-edge 의 host frame 기준 좌표 (실측, localToRoot).
     */
    private data class RealPagePlacement(
        val pageLeft: Float,
        val pageRight: Float,
        val pageTop: Float,
        val pageBottom: Float
    )

    /**
     * 실 [EditorCanvas] 를 호스팅하고 [EditorCanvasTestTags.CONTENT_ANCHOR] 노드의 transform-합성
     * 화면 위치(`LayoutCoordinates.localToRoot`)를 측정해 첫 페이지 4-edge 를 EditorCanvas host
     * frame (hostChild `positionInRoot`) 기준으로 환산한다.
     */
    private fun hostAndMeasureContentAnchor(
        document: Document,
        viewportManager: ViewportManagerImpl,
        pipeline: RenderingPipeline,
        positionCalculator: PositionCalculator,
        viewportWidth: Int,
        viewportHeight: Int
    ): RealPagePlacement {
        val hostChildPosition = AtomicReference<Offset>(Offset.Unspecified)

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
                            hostChildPosition.set(coords.positionInRoot())
                        }
                )
            }
        }
        composeTestRule.waitForIdle()

        val hostX = hostChildPosition.get().x
        val hostY = hostChildPosition.get().y

        // CONTENT_ANCHOR = 첫 페이지 content origin 에 anchored 된 노드. 그 localToRoot 가
        //   graphicsLayer transform + padded inner Box layout placement 까지 합성한 진짜 화면 위치.
        val caNode = composeTestRule
            .onNodeWithTag(EditorCanvasTestTags.CONTENT_ANCHOR)
            .fetchSemanticsNode()
        val caCoords = caNode.layoutInfo.coordinates
        val topLeft = caCoords.localToRoot(Offset.Zero)
        val bottomRight = caCoords.localToRoot(
            Offset(caCoords.size.width.toFloat(), caCoords.size.height.toFloat())
        )

        return RealPagePlacement(
            pageLeft = topLeft.x - hostX,
            pageRight = bottomRight.x - hostX,
            pageTop = topLeft.y - hostY,
            pageBottom = bottomRight.y - hostY
        )
    }

    @Test
    fun PROBE_measure_real_content_anchor_bounds() {
        val document = buildSinglePagePortraitA4Document()
        val viewportManager = ViewportManagerImpl()
        val pipeline = NoOpRenderingPipeline()
        val positionCalculator = mockk<PositionCalculator>(relaxed = true)
        val viewportWidth = 2000
        val viewportHeight = 1400
        val hostChildPosition = AtomicReference<Offset>(Offset.Unspecified)
        val densityRef = AtomicReference<Float>(Float.NaN)

        composeTestRule.setContent {
            val density = LocalDensity.current
            densityRef.set(density.density)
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
                            hostChildPosition.set(coords.positionInRoot())
                        }
                )
            }
        }
        composeTestRule.waitForIdle()
        val density = densityRef.get()
        val hostX = hostChildPosition.get().x
        val hostY = hostChildPosition.get().y

        val caBounds = composeTestRule
            .onNodeWithTag(EditorCanvasTestTags.CONTENT_ANCHOR)
            .getUnclippedBoundsInRoot()
        val glBounds = composeTestRule
            .onNodeWithTag(EditorCanvasTestTags.GRAPHICS_LAYER_BOX)
            .getUnclippedBoundsInRoot()

        println("=== PROBE: real hosted node bounds (px) ===")
        println("density=$density hostX=$hostX hostY=$hostY viewport=${viewportWidth}x$viewportHeight")
        println("CONTENT_ANCHOR  left=${caBounds.left.value * density} top=${caBounds.top.value * density} " +
            "right=${caBounds.right.value * density} bottom=${caBounds.bottom.value * density} " +
            "w=${(caBounds.right.value - caBounds.left.value) * density} h=${(caBounds.bottom.value - caBounds.top.value) * density}")
        println("GRAPHICS_LAYER  left=${glBounds.left.value * density} top=${glBounds.top.value * density} " +
            "right=${glBounds.right.value * density} bottom=${glBounds.bottom.value * density} " +
            "w=${(glBounds.right.value - glBounds.left.value) * density} h=${(glBounds.bottom.value - glBounds.top.value) * density}")
        // page edge margins from real CONTENT_ANCHOR vs host frame
        val left = caBounds.left.value * density - hostX
        val top = caBounds.top.value * density - hostY
        val right = caBounds.right.value * density - hostX
        val bottom = caBounds.bottom.value * density - hostY
        println("CONTENT_ANCHOR rel-host (semantics bounds): left=$left top=$top right=$right bottom=$bottom")
        println("margins (semantics): L=$left R=${viewportWidth - right} T=$top B=${viewportHeight - bottom}")

        // === transform-aware positionInRoot of the hosted CONTENT_ANCHOR (true composited screen pos) ===
        val caNode = composeTestRule
            .onNodeWithTag(EditorCanvasTestTags.CONTENT_ANCHOR)
            .fetchSemanticsNode()
        val caPirX = caNode.positionInRoot.x
        val caPirY = caNode.positionInRoot.y
        val glNode = composeTestRule
            .onNodeWithTag(EditorCanvasTestTags.GRAPHICS_LAYER_BOX)
            .fetchSemanticsNode()
        println("CONTENT_ANCHOR semantics.positionInRoot = ($caPirX, $caPirY)  [layout-only in Robolectric]")

        // === LayoutCoordinates.localToRoot — TRUE transform-composed screen position ===
        val caCoords = caNode.layoutInfo.coordinates
        val caRootTopLeft = caCoords.localToRoot(androidx.compose.ui.geometry.Offset.Zero)
        val caRootBottomRight = caCoords.localToRoot(
            androidx.compose.ui.geometry.Offset(caCoords.size.width.toFloat(), caCoords.size.height.toFloat())
        )
        val glCoords = glNode.layoutInfo.coordinates
        val glRootTopLeft = glCoords.localToRoot(androidx.compose.ui.geometry.Offset.Zero)
        println("=== LayoutCoordinates.localToRoot (transform-aware, true composited) ===")
        println("CONTENT_ANCHOR root top-left = (${caRootTopLeft.x}, ${caRootTopLeft.y})")
        println("CONTENT_ANCHOR root bot-right = (${caRootBottomRight.x}, ${caRootBottomRight.y})  size=${caCoords.size}")
        println("CONTENT_ANCHOR rel-host: left=${caRootTopLeft.x - hostX} top=${caRootTopLeft.y - hostY} " +
            "right=${caRootBottomRight.x - hostX} bottom=${caRootBottomRight.y - hostY}")
        val rcLeft = caRootTopLeft.x - hostX
        val rcTop = caRootTopLeft.y - hostY
        val rcRight = caRootBottomRight.x - hostX
        val rcBottom = caRootBottomRight.y - hostY
        println("margins (transform-aware): L=$rcLeft R=${viewportWidth - rcRight} T=$rcTop B=${viewportHeight - rcBottom}")
        println("GRAPHICS_LAYER root top-left = (${glRootTopLeft.x}, ${glRootTopLeft.y}) rel-host=${glRootTopLeft.x - hostX}")
    }

    // ==============================
    // Fixture (EditorCanvasCenterWiringDiagnosticTest 와 동일 패턴)
    // ==============================

    private fun buildSinglePagePortraitA4Document(
        id: DocumentId = DocumentId.generate()
    ): Document {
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
        val page = PermanentPage(
            id = PageId.generate(),
            pageSettings = PageSettings(
                pageSize = PageSize.A4,
                margins = PageMargins.DEFAULT_40MM
            ),
            overlays = emptyList(),
            flow = flow,
            ephemeralPageIds = emptyList()
        )
        return Document(
            id = id,
            pages = listOf(page),
            metadata = null
        )
    }
}
