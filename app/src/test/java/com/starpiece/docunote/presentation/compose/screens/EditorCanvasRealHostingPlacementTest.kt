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
 * 정중앙 (가로 + 세로) 에 fit-whole 로 배치됨을 양축 대칭 마진 oracle 로 봉인한다.
 *
 * # 왜 실 EditorCanvas 인가 (false-green 제거)
 *
 * 복제본 (빈 Box) 의 graphicsLayer 람다 대입값만 캡처하면 "값이 변수에 들어간다"만 증명하고
 * "페이지가 화면 정중앙에 실제로 놓인다"는 미증명이다. 본 테스트는 **실제 EditorCanvas
 * Composable 을 호출**하여 그 안의 graphicsLayer (scale / translation / center pivot
 * transformOrigin) 가 실 프로덕션 코드로 구동되게 한다.
 *
 * # 양축 대칭 마진 oracle (fit-whole 정중앙)
 *
 * 진입 transformState 는 [ViewportManagerImpl.computeInitialTransform] 의 fit-whole scale +
 * 양축 중앙이다. viewport 중앙 screen pivot forward 모델
 * (`screen = (c − offset)·scale + P·(1 − scale)`) 로 첫 페이지의 화면 left/right/top/bottom
 * edge 를 산출해 **좌우 마진 대칭 (`|leftMargin − rightMargin| < ε`) AND 상하 마진 대칭
 * (`|topMargin − bottomMargin| < ε`)** 을 단언한다 (단측 검사 아님 — 비대칭 collapse 차단).
 * scale 무관 정중앙성이 양축 모두 성립함을 봉인한다.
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
 * - relaxed mock [PositionCalculator] — cursor/layoutEngine 이 null 이라 CursorLayer /
 *   InkPreviewLayer 진입 0 → 호출되지 않음(구조 인자로만 전달).
 *
 * # 측정 (glBox 기준점 — layer-owning node)
 *
 * graphicsLayer 를 소유한 [EditorCanvasTestTags.GRAPHICS_LAYER_BOX] 노드의 root left X 를
 * EditorCanvas root (hostChild) 기준으로 측정하여, 실 graphicsLayer 가 fit-whole translationX
 * 를 실제 반영함 (IDENTITY 잔존이 아님) 을 교차 확인한다.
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
            mediaContext: RenderMediaContext
        ) { /* no-op */ }

        override fun invalidateAllCaches() { /* no-op */ }
    }

    /**
     * 핵심 봉인 — 실 EditorCanvas 호스팅 후 fit-whole 진입 transformState 로 첫 페이지 화면
     * edge 를 forward 모델 산출하여 양축 (가로 + 세로) 대칭 마진을 단언한다 (T7). glBox 측정으로
     * 실 graphicsLayer 가 fit-whole translationX 를 반영함 (IDENTITY 아님) 을 교차 확인한다.
     */
    @Test
    fun real_editor_canvas_page_horizontal_placement() {
        val document = buildSinglePagePortraitA4Document()
        val viewportManager = ViewportManagerImpl()
        val pipeline = NoOpRenderingPipeline()
        val positionCalculator = mockk<PositionCalculator>(relaxed = true)

        val viewportWidth = 2000
        val viewportHeight = 1400

        // 실 EditorCanvas 를 감싼 호스트 outer Box 의 직접 자식(= EditorCanvas 의 outer Box) 의
        //   root placement 를 관측 (Fork A — layout placement offset).
        val hostChildPosition = AtomicReference<Offset>(Offset.Unspecified)
        // density 캡처 — dp <-> px 변환 (CONTENT_ANCHOR bounds 는 dp 로 반환됨).
        val densityRef = AtomicReference<Float>(Float.NaN)

        composeTestRule.setContent {
            val density = LocalDensity.current
            densityRef.set(density.density)
            // 외곽을 명시 size 로 강제하여 onSizeChanged 가 비-Zero landscape 로 발화하도록 한다.
            Box(
                modifier = Modifier.requiredSize(
                    width = with(density) { viewportWidth.toDp() },
                    height = with(density) { viewportHeight.toDp() }
                )
            ) {
                // 실 production EditorCanvas — 복제본 아님.
                EditorCanvas(
                    document = document,
                    inputMode = InputMode.TextInput,
                    renderingPipeline = pipeline,
                    // ViewportManagerImpl 단일 인스턴스가 ViewportCalculator + InputCoordinateResolver
                    //   두 인터페이스를 모두 구현 — 두 인자에 동일 인스턴스 전달.
                    viewportCalculator = viewportManager,
                    inputCoordinateResolver = viewportManager,
                    positionCalculator = positionCalculator,
                    // 모든 ViewModel/Renderer = null → 시각 Layer / EditorInputLayer 진입 0 (DI 불요).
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
                            // EditorCanvas 의 outer Box root 위치 (Fork A 관측 — host 좌표계 기준).
                            hostChildPosition.set(coords.positionInRoot())
                        }
                )
            }
        }

        composeTestRule.waitForIdle()

        // === 진입 transformState (실 프로덕션 산식) ===
        val dpi = CoordinateSystem.DEFAULT_DPI
        val contentWidthPx = viewportManager.computeCumulativeContentWidthPx(document, dpi)
        val firstPageHeightPx = viewportManager.computeFirstPageContentHeightPx(document, dpi)
        // EditorCanvas 가 진입 시 commit 하는 fit-whole + 양축 중앙 transform (실 프로덕션 경로).
        val entry = viewportManager.computeInitialTransform(
            document = document,
            viewportSize = androidx.compose.ui.unit.IntSize(viewportWidth, viewportHeight),
            dpi = dpi
        )
        val scale = entry.scale
        val px = viewportWidth.toFloat() / 2f
        val py = viewportHeight.toFloat() / 2f

        // viewport 중앙 screen pivot forward 모델로 첫 페이지 화면 edge 산출:
        //   screen = (contentEdge − offset)·scale + P·(1 − scale).
        // 첫 페이지 content X 범위 [0, contentWidthPx], content Y 범위 [0, firstPageHeightPx].
        fun forwardX(contentX: Float) = (contentX - entry.offsetX) * scale + px * (1f - scale)
        fun forwardY(contentY: Float) = (contentY - entry.offsetY) * scale + py * (1f - scale)

        val pageLeftScreenX = forwardX(0f)
        val pageRightScreenX = forwardX(contentWidthPx)
        val pageTopScreenY = forwardY(0f)
        val pageBottomScreenY = forwardY(firstPageHeightPx)

        val leftMargin = pageLeftScreenX
        val rightMargin = viewportWidth.toFloat() - pageRightScreenX
        val topMargin = pageTopScreenY
        val bottomMargin = viewportHeight.toFloat() - pageBottomScreenY

        val density = densityRef.get()

        // === glBox 측정 (실 graphicsLayer 가 fit-whole 변환 반영함 교차 확인) ===
        // hostChild = EditorCanvas outer Box root 위치 (EditorCanvas 좌표 원점).
        val hostChildX = hostChildPosition.get().x
        // glBox = graphicsLayer 를 소유한 노드. 그 boundsInRoot 가 IDENTITY (scale 1·translationX
        //   = −viewportW) 와 유의하게 다름 → fit-whole transform 이 실제 layer 에 반영됨.
        val glBoxLeftXPx = composeTestRule
            .onNodeWithTag(EditorCanvasTestTags.GRAPHICS_LAYER_BOX)
            .getUnclippedBoundsInRoot().left.value * density
        val glBoxRelEC = glBoxLeftXPx - hostChildX
        // IDENTITY 시 glBox 의 layer-local 좌변 visual X = Px·(1−1) + (−viewportW) = −viewportW.
        val identityGlBoxRelEC = -viewportWidth.toFloat()

        println("=== 실 EditorCanvas 양축 대칭 마진 봉인 ===")
        println("contentWidthPx       = $contentWidthPx  firstPageHeightPx = $firstPageHeightPx")
        println("viewport             = ${viewportWidth}x$viewportHeight (landscape)")
        println("entry transform      = scale=$scale offsetX=${entry.offsetX} offsetY=${entry.offsetY}")
        println("--- 페이지 화면 edge (forward 모델) ---")
        println("page screen X range  = [$pageLeftScreenX, $pageRightScreenX]")
        println("page screen Y range  = [$pageTopScreenY, $pageBottomScreenY]")
        println("--- 양축 마진 ---")
        println("left=$leftMargin right=$rightMargin  (|Δ|=${kotlin.math.abs(leftMargin - rightMargin)})")
        println("top=$topMargin bottom=$bottomMargin  (|Δ|=${kotlin.math.abs(topMargin - bottomMargin)})")
        println("--- glBox 교차 확인 ---")
        println("glBoxRelEC=$glBoxRelEC  identityGlBoxRelEC=$identityGlBoxRelEC")

        // === 단언 1 — fit-whole 진입 (scale < 1.0, 양축 중앙 offset) ===
        assertThat(scale).isLessThan(1.0f)
        assertThat(entry.offsetX).isLessThan(0f) // 가로 중앙 (폭 넓은 viewport).
        assertThat(entry.offsetY).isGreaterThan(0f) // 세로 중앙 (첫 페이지가 viewport 보다 큼).

        // === 단언 2 — 좌우 마진 대칭 (가로 정중앙, 비대칭 collapse 차단) ===
        assertThat(leftMargin).isGreaterThan(1f) // 좌상단 박힘 (margin≈0) 차단.
        assertThat(kotlin.math.abs(leftMargin - rightMargin)).isLessThan(0.5f)

        // === 단언 3 — 상하 마진 대칭 (세로 정중앙, 비대칭 collapse 차단) ===
        assertThat(topMargin).isGreaterThan(1f) // 상단 박힘 차단.
        assertThat(kotlin.math.abs(topMargin - bottomMargin)).isLessThan(0.5f)

        // === 단언 4 — 첫 페이지 전체가 viewport 안 (fit-whole) ===
        assertThat(pageLeftScreenX).isGreaterThan(0f)
        assertThat(pageRightScreenX).isLessThan(viewportWidth.toFloat())
        assertThat(pageTopScreenY).isGreaterThan(0f)
        assertThat(pageBottomScreenY).isLessThan(viewportHeight.toFloat())

        // === 단언 5 — 실 graphicsLayer 가 fit-whole transform 을 반영 (IDENTITY 잔존 아님) ===
        assertThat(kotlin.math.abs(glBoxRelEC - identityGlBoxRelEC)).isGreaterThan(50f)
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
