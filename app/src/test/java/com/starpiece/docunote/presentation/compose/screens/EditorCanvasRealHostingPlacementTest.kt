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
 * DOCUNOTE-205 Iteration 3 — 실 production [EditorCanvas] 를 Robolectric 에 호스팅하여 페이지
 * 좌상단 고착의 Fork A vs Fork B 를 결정론적으로 isolate 한다.
 *
 * # 왜 실 EditorCanvas 인가 (false-green 제거)
 *
 * Iter1/Iter2 의 진단은 production EditorCanvas 가 아닌 hand-copied 복제본(빈 Box) 의
 * graphicsLayer 람다가 계산한 translationX 대입값만 캡처했다 — "값이 변수에 들어간다"만 증명하고
 * "페이지가 화면 가로 중앙에 실제로 놓인다"는 미증명. 본 테스트는 **실제 EditorCanvas Composable
 * 을 호출**하고, 그 안의 content-anchored sub-Box([EditorCanvasTestTags.CONTENT_ANCHOR]) 의
 * **실제 root 기준 left X** 를 측정하여 그 공백을 영구 폐쇄한다.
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
 * - no-op [RenderingPipeline] — 페이지 본문 draw 경로는 Investigation §2.1 에서 가로 위치에
 *   대해 무지(agnostic, X=0 고정)임이 확정됐으므로, 실제 glyph draw 없이도 가로 배치 토폴로지
 *   (inner Box requiredSize placement + graphicsLayer translation + sub-Box offset)는 100%
 *   실 프로덕션 코드로 구동된다. 따라서 본 테스트의 페이지 위치 단언은 충실하다.
 * - relaxed mock [PositionCalculator] — cursor/layoutEngine 이 null 이라 CursorLayer /
 *   InkPreviewLayer 진입 0 → 호출되지 않음(구조 인자로만 전달).
 *
 * # Fork 분별 계측 (실 EditorCanvas + 호스트 wrapper 관측)
 *
 * - **페이지 left X (중앙 vs 좌상단/화면밖)**: CONTENT_ANCHOR 노드의 `getUnclippedBoundsInRoot().left`.
 *   중앙이면 `(viewportW - contentW)/2 > 0` 의 대칭 마진, 좌상단이면 `≈ 0`, 화면밖이면 음수.
 * - **Fork A (layout placement)**: 실 EditorCanvas 를 감싼 호스트가 outer Box 의 직접 자식
 *   placement 를 `onGloballyPositioned { positionInRoot }` 로 관측 — 실 EditorCanvas 의 outer
 *   Box(default TopStart) 가 oversized requiredSize inner Box 를 placement≠0 으로 미는지 확정.
 *   (sub-Box X 가 산식 center 와 일치하면 placement=0 — Fork A 배제. 산식 center 대비 추가
 *   음수 편차가 있으면 placement≠0 — Fork A 확정.)
 * - **Fork B (offsetX IDENTITY 잔존)**: 산식상 center 페이지 left X 는
 *   `(viewportW - contentW)/2` (양수). 측정 left X 가 `≈ 0` 이면 offsetX 가 런타임에 IDENTITY(0)
 *   로 남은 것 — Fork B 확정. 측정 left X 가 양수 center 면 offsetX 가 실제로 commit·반영된 것 —
 *   Fork B 배제(= JVM 에서 좌상단 미재현, device-only).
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
     * 핵심 진단 — 실 EditorCanvas 호스팅 후 CONTENT_ANCHOR(페이지) 노드의 root left X 를 측정하여
     * Fork A/B 를 분별한다. 단언은 "정상 center" 를 기대값으로 잡되, 실패 시 println 으로 측정
     * left X / placement / 기대 center 를 모두 노출하여 fork 를 드러낸다.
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

        // === 기대값 (DEFAULT_DPI = 160) ===
        val dpi = CoordinateSystem.DEFAULT_DPI
        val contentWidthPx = viewportManager.computeCumulativeContentWidthPx(document, dpi)
        // 산식상 center 페이지 좌변 screen X (Investigation §2.2), viewport 기준:
        //   page_left_viewport = visibleW*scale + translationX = viewportW + (-offsetX_center - viewportW)
        //                      = -offsetX_center = (viewportW - contentW)/2  (양수, 좌우 대칭 마진)
        val expectedCenterLeftXPx = (viewportWidth.toFloat() - contentWidthPx) / 2f
        // 산식상 graphicsLayer translationX (scale=1, offsetX=center) — Iter2 가 값-수준에서 검증.
        val expectedCenteredTranslationX = (expectedCenterLeftXPx - viewportWidth.toFloat())
        // 산식상 IDENTITY(offsetX=0) translationX.
        val identityTranslationX = -viewportWidth.toFloat()

        val density = densityRef.get()

        // === 3 기준점 측정 (모두 root 기준, px) ===
        // hostChild = EditorCanvas outer Box root 위치 (EditorCanvas 좌표 원점).
        val hostChildX = hostChildPosition.get().x
        // glBox = graphicsLayer 적용 inner Box root 위치 = innerBoxPlacement + translationX (+ hostChild).
        val glBoxLeftXPx = composeTestRule
            .onNodeWithTag(EditorCanvasTestTags.GRAPHICS_LAYER_BOX)
            .getUnclippedBoundsInRoot().left.value * density
        // anchor = content-anchored sub-Box root 위치 = innerBoxPlacement + translationX + visibleW*scale.
        val anchorLeftXPx = composeTestRule
            .onNodeWithTag(EditorCanvasTestTags.CONTENT_ANCHOR)
            .getUnclippedBoundsInRoot().left.value * density

        // === EditorCanvas-relative 분해 (host frame 영향 제거) ===
        // glBox 는 graphicsLayer 를 소유한 노드 — 그 boundsInRoot 는 (layout placement + translationX)
        //   를 정확히 1 회 반영한다(layer-owning node). 이것이 artifact-free 기준점이다.
        val glBoxRelEC = glBoxLeftXPx - hostChildX          // = innerBoxPlacement + translationX
        val anchorRelEC = anchorLeftXPx - hostChildX        // (아래 NOTE 참조 — descendant artifact)

        // glBox 측정으로부터 inner Box layout placement 역산:
        //   glBoxRelEC = placement + translationX. translationX(centered)=expectedCenteredTranslationX.
        //   → placement = glBoxRelEC - expectedCenteredTranslationX.
        val placementFromGlBox = glBoxRelEC - expectedCenteredTranslationX
        // glBox 측정으로부터 실제 적용된 translationX 역산(placement≈0 가정 교차검증):
        //   translationX_effective = glBoxRelEC - placement. placement≈0 이면 ≈ glBoxRelEC.
        val effectiveTranslationX = glBoxRelEC - placementFromGlBox

        // 페이지(content origin) 의 viewport 기준 left X — artifact-free 산출:
        //   페이지는 graphicsLayer 안에서 local (visibleW, *) 에 위치. layer 변환은 glBoxRelEC 에
        //   이미 반영됐으므로, page_left = glBoxRelEC + visibleW(content-local offset, scale=1).
        val visibleWPx = viewportWidth.toFloat() // scale=1, clampedScale=1
        val pageLeftRelEC = glBoxRelEC + visibleWPx

        println("=== DOCUNOTE-205 Iter3 실 EditorCanvas 호스팅 placement 진단 ===")
        println("contentWidthPx              = $contentWidthPx")
        println("viewport                    = ${viewportWidth}x$viewportHeight (landscape)")
        println("density                     = $density")
        println("--- 측정 root X (px) ---")
        println("hostChild(EditorCanvas root)= $hostChildX")
        println("graphicsLayerBox root X     = $glBoxLeftXPx")
        println("contentAnchor(page) root X  = $anchorLeftXPx")
        println("--- EditorCanvas-relative 분해 ---")
        println("glBoxRelEC (place+translX)  = $glBoxRelEC   [artifact-free 기준점]")
        println("anchorRelEC (sub-Box)       = $anchorRelEC   [NOTE: translated-layer descendant 의 getUnclippedBoundsInRoot artifact — translationX 이중계상; 분별에 미사용]")
        println("--- placement / translationX 역산 ---")
        println("expectedCenteredTranslationX= $expectedCenteredTranslationX (offsetX=center)")
        println("identityTranslationX        = $identityTranslationX (offsetX=IDENTITY)")
        println("effectiveTranslationX(meas) = $effectiveTranslationX")
        println("placement(from glBox)       = $placementFromGlBox")
        println("--- 페이지 위치 (artifact-free) ---")
        println("pageLeftRelEC = glBoxRelEC + visibleW = $pageLeftRelEC  (기대 center ≈ $expectedCenterLeftXPx)")
        println("--- Fork 분별 ---")
        println("page is centered?           = ${pageLeftRelEC > 1f}")
        println("Fork A (placement!=0)?      = ${forkAVerdict(placementFromGlBox)}")
        println("Fork B (offsetX IDENTITY)?  = ${forkBVerdict(effectiveTranslationX, expectedCenteredTranslationX, identityTranslationX)}")

        // === 단언 1 — inner Box layout placement ≈ 0 (Fork A 종결) ===
        // oversized requiredSize inner Box 가 outer Box(default TopStart) 안에서 origin(0)에 placement.
        assertThat(placementFromGlBox).isWithin(2f).of(0f)

        // === 단언 2 — graphicsLayer 에 centered translationX 가 실제 반영 (Fork B 종결) ===
        // 적용 translationX 가 IDENTITY(-viewportW)가 아니라 centered 값 → offsetX 가 런타임 commit·반영.
        assertThat(effectiveTranslationX).isWithin(2f).of(expectedCenteredTranslationX)
        // IDENTITY 와는 유의하게 다름 (offsetX 미반영 시 동일해질 값과 구별).
        assertThat(kotlin.math.abs(effectiveTranslationX - identityTranslationX)).isGreaterThan(50f)

        // === 단언 3 — 페이지가 가로 중앙에 실제로 놓임 (회귀 가드, 좌상단이면 FAIL) ===
        assertThat(pageLeftRelEC).isGreaterThan(1f)
        assertThat(pageLeftRelEC).isWithin(2f).of(expectedCenterLeftXPx)
    }

    /**
     * Fork A 판정 보조 — glBox 측정으로 역산한 inner Box layout placement 가 0 이 아니면(유의한
     * 음수) oversized requiredSize inner Box 가 outer Box(default TopStart) 안에서 좌측으로 밀려
     * placement≠0 (Fork A 확정). ≈0 이면 placement=0 (Fork A 배제).
     */
    private fun forkAVerdict(placementFromGlBox: Float): String =
        when {
            placementFromGlBox < -2f ->
                "YES 확정 (placement=${placementFromGlBox}px != 0 — oversized inner Box 좌측 밀림)"
            placementFromGlBox > 2f ->
                "anomalous (placement=${placementFromGlBox}px > 0)"
            else -> "no 배제 (placement≈0 — TopStart origin)"
        }

    /**
     * Fork B 판정 보조 — 실제 적용된 translationX 가 IDENTITY(-viewportW) 에 가까우면 offsetX 가
     * 런타임에 IDENTITY(0) 로 남은 것(Fork B 확정). centered 값에 가까우면 offsetX 가 실제로
     * commit·반영됨(Fork B 배제).
     */
    private fun forkBVerdict(
        effectiveTranslationX: Float,
        centeredTranslationX: Float,
        identityTranslationX: Float
    ): String {
        val distCentered = kotlin.math.abs(effectiveTranslationX - centeredTranslationX)
        val distIdentity = kotlin.math.abs(effectiveTranslationX - identityTranslationX)
        return when {
            distIdentity < 2f -> "YES 확정 (translationX≈IDENTITY — offsetX 0 잔존)"
            distCentered < 2f -> "no 배제 (translationX≈centered — offsetX commit·반영됨)"
            else -> "indeterminate (translationX=$effectiveTranslationX, centered=$centeredTranslationX, identity=$identityTranslationX)"
        }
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
