package com.starpiece.docunote.presentation.compose.screens

import android.graphics.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalDensity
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
 * 실 production [EditorCanvas] 를 Robolectric 에 호스팅한 뒤
 * [EditorCanvasTestTags.GRAPHICS_LAYER_BOX] 와 [EditorCanvasTestTags.CONTENT_ANCHOR] 의 root
 * 위치를 **분리 측정**하여, 진입 배치 fix 후 GRAPHICS_LAYER_BOX 의 **layout-placement 항**
 * (graphicsLayer translation 제외분) 이 viewport origin (0, 0) 에 고정됐는지 직접 봉인한다.
 *
 * # 봉인 명제 — layout-placement 항 = 0
 *
 * GRAPHICS_LAYER_BOX root offset 은 (inner Box layout placement) + (graphicsLayer translation)
 * 의 합이다. 버그(oversized `requiredSize` 자식의 부모 overflow-centering)에서는 layout
 * placement 항이 host-frame ≈(−2566, −2269) 로 변위하여 keystone transform 산식의 명시 전제
 * (layout origin = viewport (0, 0)) 가 깨졌다. fix(`wrapContentSize(TopStart, unbounded)`) 는
 * 이 placement 항을 viewport origin 에 못박는다.
 *
 * 이 placement 항을 합성 좌표에서 분리하기 위해 **semantics `positionInRoot`** 를 측정한다.
 * Robolectric 에서 semantics `positionInRoot` 는 graphicsLayer transform 합성을 포함하지 않는
 * **layout-only** 위치다([EditorCanvasRealHostingPlacementTest] 의 PROBE(
 * `PROBE_measure_real_content_anchor_bounds`, `[layout-only in Robolectric]` 출력)가 명시).
 * 따라서 GRAPHICS_LAYER_BOX 노드의
 * `positionInRoot` 를 EditorCanvas host frame 기준으로 환산한 값이 곧 layout-placement 항이며,
 * fix 후 이 값이 (0, 0)(`|Δ| < ε`) 이어야 한다.
 *
 * 이는 경화 oracle 2종([EditorCanvasRealHostingPlacementTest],
 * [EditorCanvasStagedMeasurePlacementTest]) 의 4-edge in-viewport + 양축 대칭 단언 위에
 * **보강** 하는 직접 봉인이다 — 그 oracle 들이 합성 화면 결과(placement + translation 합)를
 * 단언하는 반면, 본 테스트는 placement 항 단독을 분리해 fix 의 작용점(layout origin 복원)을
 * 못박는다.
 *
 * # padded cover 보존 (`unbounded=true`)
 *
 * 또한 GRAPHICS_LAYER_BOX 의 layout size 가 padded (paddedInnerWidthPx × paddedInnerHeightPx)
 * 로 유지됨을 확인한다. `wrapContentSize(unbounded = true)` 가 incoming max(viewport)를 무시하고
 * 자식이 desired size 로 측정되게 허용해야 2·visible underdraw cover 가 보존되는데, 만약
 * `unbounded = false` 로 회귀하면 측정 size 가 viewport 로 잘려 cover 가 깨진다.
 *
 * # 환경
 *
 * landscape viewport (폭 2000 > 높이 1400) + portrait A4 단일 문서. DEFAULT_DPI = 160.
 */
@RunWith(RobolectricTestRunner::class)
@Config(manifest = Config.NONE, sdk = [33])
class EditorCanvasLayoutPlacementSealTest : BaseTest() {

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

    /**
     * 호스팅된 GRAPHICS_LAYER_BOX 와 CONTENT_ANCHOR 의 분리 측정 결과.
     *
     * @param glLayoutPlacement GRAPHICS_LAYER_BOX 의 semantics `positionInRoot`(= layout-only,
     *   transform 미합성) 를 host frame 기준으로 환산한 layout-placement 항.
     * @param glComposedRoot GRAPHICS_LAYER_BOX 의 `localToRoot`(= layout placement + graphicsLayer
     *   translation 합성) 를 host frame 기준으로 환산한 합성 root 위치(교차 로그).
     * @param glSizePx GRAPHICS_LAYER_BOX 의 측정 layout size(px) — padded cover 보존 확인.
     * @param caComposedRoot CONTENT_ANCHOR 의 `localToRoot` host frame 기준 환산(교차 로그).
     */
    private data class SeparatedMeasurement(
        val glLayoutPlacement: Offset,
        val glComposedRoot: Offset,
        val glSizePx: Offset,
        val caComposedRoot: Offset
    )

    @Test
    fun graphics_layer_box_layout_placement_is_pinned_to_viewport_origin() {
        val document = buildSinglePagePortraitA4Document()
        val viewportManager = ViewportManagerImpl()
        val pipeline = NoOpRenderingPipeline()
        val positionCalculator = mockk<PositionCalculator>(relaxed = true)

        val m = hostAndMeasureSeparated(
            document = document,
            viewportManager = viewportManager,
            pipeline = pipeline,
            positionCalculator = positionCalculator
        )

        // 교차 로그 source — 페이지(=cumulative content) 치수. padded cover 는 이 위에 2·visible
        //   underdraw 밴드를 더하므로 측정 size 는 반드시 page·viewport 를 모두 초과해야 한다.
        val dpi = CoordinateSystem.DEFAULT_DPI
        val cumulativeContentWidthPx = viewportManager.computeCumulativeContentWidthPx(document, dpi)
        val cumulativeContentHeightPx =
            viewportManager.computeCumulativeContentHeightPx(document, dpi)

        println("=== Stage 24 분리 측정 봉인 — GRAPHICS_LAYER_BOX layout-placement 항 ===")
        println("viewport = ${viewportWidth}x$viewportHeight (landscape)")
        println("GRAPHICS_LAYER_BOX layout-placement(positionInRoot, layout-only) = " +
            "(${m.glLayoutPlacement.x}, ${m.glLayoutPlacement.y})")
        println("GRAPHICS_LAYER_BOX composed-root(localToRoot, +translation)       = " +
            "(${m.glComposedRoot.x}, ${m.glComposedRoot.y})")
        println("GRAPHICS_LAYER_BOX measured size = (${m.glSizePx.x}, ${m.glSizePx.y})  " +
            "cumulative content = ($cumulativeContentWidthPx, $cumulativeContentHeightPx)")
        println("CONTENT_ANCHOR composed-root(localToRoot)                         = " +
            "(${m.caComposedRoot.x}, ${m.caComposedRoot.y})")
        // graphicsLayer translation 기여분 = 합성 root − layout placement (교차 로그).
        println("graphicsLayer translation 기여분 = " +
            "(${m.glComposedRoot.x - m.glLayoutPlacement.x}, ${m.glComposedRoot.y - m.glLayoutPlacement.y})")

        // === 봉인 1 — layout-placement 항 = viewport origin (0, 0) ===
        //   fix 전: host-frame ≈(−2566, −2269). fix 후: TopStart 고정으로 (0, 0).
        assertThat(kotlin.math.abs(m.glLayoutPlacement.x)).isLessThan(1.0f)
        assertThat(kotlin.math.abs(m.glLayoutPlacement.y)).isLessThan(1.0f)

        // === 봉인 2 — padded cover 보존 (unbounded=true) ===
        //   `unbounded=false` 로 회귀하면 incoming max(viewport)가 재개입해 측정 size 가 viewport
        //   (2000×1400) 로 잘려 2·visible underdraw cover 가 파괴된다. padded cover 가 보존되면
        //   측정 size 는 viewport 와 page(cumulative content) 를 **양축 모두 초과**한다 — 이 초과를
        //   직접 단언해 clip 회귀를 차단한다(프로덕션 padding 산식 재유도 없이 cover 존재만 봉인).
        assertThat(m.glSizePx.x).isGreaterThan(viewportWidth.toFloat())
        assertThat(m.glSizePx.y).isGreaterThan(viewportHeight.toFloat())
        assertThat(m.glSizePx.x).isGreaterThan(cumulativeContentWidthPx)
        assertThat(m.glSizePx.y).isGreaterThan(cumulativeContentHeightPx)
    }

    /**
     * 실 [EditorCanvas] 를 호스팅하고 GRAPHICS_LAYER_BOX 의 layout-only `positionInRoot`(=
     * layout-placement 항)·`localToRoot`(= +translation 합성)·측정 size, CONTENT_ANCHOR 의
     * `localToRoot` 를 분리 측정해 host frame 기준으로 환산한다.
     */
    private fun hostAndMeasureSeparated(
        document: Document,
        viewportManager: ViewportManagerImpl,
        pipeline: RenderingPipeline,
        positionCalculator: PositionCalculator
    ): SeparatedMeasurement {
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

        val glNode = composeTestRule
            .onNodeWithTag(EditorCanvasTestTags.GRAPHICS_LAYER_BOX)
            .fetchSemanticsNode()
        // semantics positionInRoot = layout-only (graphicsLayer transform 미합성) → layout-placement 항.
        val glLayoutOnly = glNode.positionInRoot
        // localToRoot = layout placement + graphicsLayer translation 합성.
        val glCoords = glNode.layoutInfo.coordinates
        val glComposed = glCoords.localToRoot(Offset.Zero)

        val caNode = composeTestRule
            .onNodeWithTag(EditorCanvasTestTags.CONTENT_ANCHOR)
            .fetchSemanticsNode()
        val caCoords = caNode.layoutInfo.coordinates
        val caComposed = caCoords.localToRoot(Offset.Zero)

        return SeparatedMeasurement(
            glLayoutPlacement = Offset(glLayoutOnly.x - hostX, glLayoutOnly.y - hostY),
            glComposedRoot = Offset(glComposed.x - hostX, glComposed.y - hostY),
            glSizePx = Offset(glCoords.size.width.toFloat(), glCoords.size.height.toFloat()),
            caComposedRoot = Offset(caComposed.x - hostX, caComposed.y - hostY)
        )
    }

    // ==============================
    // Fixture (경화 oracle 2종과 동일 패턴)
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
