package com.starpiece.docunote.presentation.compose.screens

import android.graphics.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.unit.Dp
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
 * DOCUNOTE-205 Iteration 3 — 경로 B′. 실 production [EditorCanvas] 를 Robolectric 에 호스팅한
 * 채로 **device-현실적 다단계(staged) 측정/재measure 시퀀스**를 구동하여, 단일-shot 측정에서는
 * 정상 중앙이던([EditorCanvasRealHostingPlacementTest]) 페이지 배치가 어느 staged 시퀀스에서
 * 좌상단(page left X ≈ 0 또는 음수/화면밖) 으로 고착되는지를 deviceless 로 재현 시도한다.
 *
 * # 단일-shot 정상 → staged 재현 시도 동기
 *
 * 직전 진단(commit 7a6c3fd7)은 첫 컴포지션 + 단일 [androidx.compose.ui.test.junit4.ComposeContentTestRule.waitForIdle]
 * 으로 측정한 결과 페이지가 정상 중앙(page left X ≈ (viewportW - contentW)/2 > 0)에 놓였다 —
 * 즉 좌상단 고착은 단일-shot 으로는 미재현(device-only 유력). 유력 가설은 **실 device 의 다단계
 * measure/recomposition 시퀀스**(단일-shot waitForIdle 이 흡수하지 못한 중간 프레임):
 *
 * - width-first → height-later: onSizeChanged 가 (W, 0)/(W, 작은h) 먼저 발화 후 (W, H) 완료.
 * - zero → partial → full IntSize 다단계 전이(중간 프레임 다수).
 * - 초기 center 후 재measure(split-view 모사) — userHasTransformed 가드 분기.
 * - document async load(produceState swap) 재center + 이전 transform 누출 부재.
 * - snapshotFlow 첫 방출이 가드 차단(viewport=0) 후 full 전이 시 distinct 재방출/center commit.
 *
 * # 구동 방법
 *
 * host 의 outer 컨테이너 크기를 [mutableStateOf] 의 [Dp] 로 보유하고, 각 단계에서 그 값을 set →
 * recomposition → 실 [EditorCanvas] 의 `Box.onSizeChanged` 가 새 [androidx.compose.ui.unit.IntSize]
 * 로 다회 발화한다. 각 단계 직후 [androidx.compose.ui.test.junit4.ComposeContentTestRule.waitForIdle]
 * 로 snapshotFlow 방출 + collect + (가드 통과 시) center commit + 재layout 을 모두 소화시킨다.
 * 그 후 [EditorCanvasTestTags.GRAPHICS_LAYER_BOX] 노드의 artifact-free root left X 로부터 페이지
 * left X 를 산출하여 단언한다.
 *
 * # 계측 기준점 (artifact-free, 직전 진단과 동일 산식)
 *
 * graphicsLayer 를 소유한 inner Box([EditorCanvasTestTags.GRAPHICS_LAYER_BOX]) 의 root 기준
 * left X 는 (host frame offset + inner Box layout placement + graphicsLayer translationX) 를
 * 반영한다. oversized requiredSize(paddedW ≈ contentW + 2*viewportW) inner Box 때문에
 * Robolectric 의 root 측정에서 EditorCanvas 의 outer Box 자체가 root origin 이 아닌 음수
 * 오프셋(예: -840px)에 placement 되므로, 반드시 EditorCanvas root X(host frame offset)를
 * `onGloballyPositioned { positionInRoot }` 로 캡처해 차감해야 artifact-free 가 된다(직전
 * 단일-shot 진단 [EditorCanvasRealHostingPlacementTest] 의 `glBoxRelEC` 와 동일 산식). 페이지
 * (content origin) 는 graphicsLayer local (visibleW, *) 에 위치하므로:
 *
 *   glBoxRelEC = glBoxLeftPx - editorCanvasRootX
 *   pageLeftPx = glBoxRelEC + visibleW   (scale=1)
 *
 * 정상 center 면 pageLeftPx ≈ (viewportW - contentW)/2 > 0, 좌상단 고착이면 pageLeftPx ≈ 0,
 * 화면밖이면 음수.
 *
 * # 환경
 *
 * landscape full viewport (폭 2000 > 높이 1400) + portrait A4 단일 문서 (contentW ≈ 1322px
 * @160dpi < viewportW). DEFAULT_DPI = 160.
 */
@RunWith(RobolectricTestRunner::class)
@Config(manifest = Config.NONE, sdk = [33])
class EditorCanvasStagedMeasurePlacementTest : BaseTest() {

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
            mediaContext: RenderMediaContext
        ) { /* no-op */ }

        override fun invalidateAllCaches() { /* no-op */ }
    }

    private val fullW = 2000
    private val fullH = 1400

    /**
     * 단계별 측정 후 페이지 left X(px) 를 artifact-free 로 산출한다. EditorCanvas root X(host
     * frame offset)를 차감한 뒤 visibleW 를 더해 페이지(content origin) 의 EditorCanvas-relative
     * left X 를 산출한다.
     *
     * @param editorCanvasRootX EditorCanvas outer Box 의 root 기준 left X (host frame offset).
     * @param viewportWidthForVisible 현재 단계의 viewport 가로 px (visibleW = viewportW / scale,
     *   scale=1 이므로 = viewportW). center 전/측정 중 단계에서도 glBoxRelEC + visibleW 합으로
     *   페이지 원점 left X 를 일관 산출하기 위해 명시 전달.
     * @return 페이지(content origin) 의 EditorCanvas-relative left X (px).
     */
    private fun measurePageLeftPx(
        density: Float,
        editorCanvasRootX: Float,
        viewportWidthForVisible: Int
    ): Float {
        val glBoxLeftPx = composeTestRule
            .onNodeWithTag(EditorCanvasTestTags.GRAPHICS_LAYER_BOX)
            .getUnclippedBoundsInRoot().left.value * density
        val glBoxRelEC = glBoxLeftPx - editorCanvasRootX
        return glBoxRelEC + viewportWidthForVisible.toFloat()
    }

    private fun expectedCenterLeftPx(document: Document, viewportWidth: Int): Float {
        val dpi = CoordinateSystem.DEFAULT_DPI
        val contentWidthPx = ViewportManagerImpl().computeCumulativeContentWidthPx(document, dpi)
        return (viewportWidth.toFloat() - contentWidthPx) / 2f
    }

    // =====================================================================================
    // 시퀀스 1 — width-first → height-later.
    //   onSizeChanged 가 (W, 작은h) 먼저 발화한 뒤 (W, H) 로 완료. computeInitialTransform 의
    //   IDENTITY early-return 게이트(height>0)가 작은h(>0)에서는 통과하므로, 작은h 에서 이미
    //   center 가 commit 될 수 있고, 그 뒤 H 완료가 distinct 재방출로 재center 한다. 어느
    //   중간 단계라도 좌상단(≈0)이 잔존하면 재현.
    // =====================================================================================
    @Test
    fun seq1_width_first_then_height_later() {
        runStagedSequence(
            label = "seq1 width-first→height-later",
            stages = listOf(
                fullW to 1,      // (W, 1px) — height>0 게이트 통과(퇴화 직전), center 시도
                fullW to 200,    // (W, 200) — 부분 높이
                fullW to fullH   // (W, H) — 완료
            )
        )
    }

    // =====================================================================================
    // 시퀀스 2 — zero → partial → full IntSize 다단계 전이.
    //   (0,0) → (작은w, 작은h) → (W, H). zero/퇴화 프레임에서 가드 차단(width>0&&height>0
    //   실패) 후 full 에서 통과. 중간 차단 프레임이 distinct 를 소진해 full 미발화하는지.
    // =====================================================================================
    @Test
    fun seq2_zero_partial_full() {
        runStagedSequence(
            label = "seq2 zero→partial→full",
            stages = listOf(
                1 to 1,          // 퇴화에 근접 (Robolectric 은 (0,0) 컨테이너를 layout 0 으로 접을 수 있어 1px 사용)
                400 to 300,      // partial — contentW(≈1322) > 400 이므로 이 단계 center 는 음수 offset(좌측), 그래도 가드 통과
                fullW to fullH   // full — 정상 center 기대
            )
        )
    }

    // =====================================================================================
    // 시퀀스 3 — 초기 center 후 재measure (split-view 모사).
    //   full → 좁은 split → full. userHasTransformed=false 유지(사용자 미조작) 이므로 매 viewport
    //   변경에서 재center 되어야 함(좌상단 잔존 부재). 가드가 어딘가에서 소진/억제되면 재현.
    // =====================================================================================
    @Test
    fun seq3_initial_center_then_remeasure_splitview() {
        runStagedSequence(
            label = "seq3 center→split→full",
            stages = listOf(
                fullW to fullH,  // 초기 full center
                1100 to fullH,   // split-view 로 좁아짐 (contentW < 1100 이므로 여전히 양수 center)
                fullW to fullH   // 다시 full — 재center 기대
            )
        )
    }

    // =====================================================================================
    // 시퀀스 5 — snapshotFlow 첫 방출 타이밍.
    //   첫 방출이 viewportSize=(W,0)(height==0 가드 차단) → 이후 (W,H) full 로 변경 시 distinct
    //   재방출/collect 가 center 를 실제 commit 하는지. height==0 중간 차단 프레임이 distinct 를
    //   소진해 후속 미발화하면 좌상단 재현.
    // =====================================================================================
    @Test
    fun seq5_snapshotflow_first_emit_blocked_then_full() {
        runStagedSequence(
            label = "seq5 (W,0)blocked→(W,H)",
            stages = listOf(
                fullW to 0,      // height==0 — 가드 차단 (center 미발화), distinct 에는 기록됨
                fullW to fullH   // full — distinct 재방출 → center commit 기대
            )
        )
    }

    // =====================================================================================
    // 시퀀스 4 — document async load 모사 (produceState swap).
    //   초기에 빈 문서(contentW=0 → 가드 차단)로 컴포지션 → full viewport 측정 완료 → 이후
    //   document 를 실 A4 문서로 swap. document.id 변경 시 LaunchedEffect(document.id) 가
    //   userHasTransformed=false 로 reset + snapshotFlow 의 documentId 필드 변경으로 distinct
    //   재방출 → 새 문서 기준 center commit 기대. 이전(빈 문서) transform 누출 / 좌상단 잔존이면 재현.
    // =====================================================================================
    @Test
    fun seq4_document_async_load_swap() {
        val emptyDocument = buildEmptyDocument()
        val loadedDocument = buildSinglePagePortraitA4Document()
        val viewportManager = ViewportManagerImpl()
        val pipeline = NoOpRenderingPipeline()
        val positionCalculator = mockk<PositionCalculator>(relaxed = true)

        var densityCaptured = Float.NaN
        val editorCanvasRootX = AtomicReference<Float>(Float.NaN)
        var currentDoc by mutableStateOf(emptyDocument)

        composeTestRule.setContent {
            val density = LocalDensity.current
            densityCaptured = density.density
            val wDp: Dp = with(density) { fullW.toDp() }
            val hDp: Dp = with(density) { fullH.toDp() }
            Box(modifier = Modifier.requiredSize(width = wDp, height = hDp)) {
                EditorCanvas(
                    document = currentDoc,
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
                        .requiredSize(width = wDp, height = hDp)
                        .onGloballyPositioned { coords ->
                            editorCanvasRootX.set(coords.positionInRoot().x)
                        }
                )
            }
        }

        // 1단계 — 빈 문서로 full viewport 측정 완료 (가드 contentW>0 실패 → center 미발화, IDENTITY).
        composeTestRule.waitForIdle()

        val expectedCenter = expectedCenterLeftPx(loadedDocument, fullW)
        println("=== DOCUNOTE-205 Iter3 B′ staged 재현 — seq4 document async swap ===")
        println("expected loaded-doc center page left X ≈ $expectedCenter (양수)")
        println("  stage[0] 빈 문서 measured (center 미발화 기대 — contentW=0 가드)")

        // 2단계 — 실 A4 문서로 swap (document.id 변경).
        currentDoc = loadedDocument
        composeTestRule.waitForIdle()

        val pageLeftPx = measurePageLeftPx(densityCaptured, editorCanvasRootX.get(), fullW)
        println("  stage[1] 문서 swap 후 → pageLeftPx=$pageLeftPx")
        if (pageLeftPx <= 1f) {
            println(
                "  >>> 재현! 문서 swap 후 좌상단/화면밖 (pageLeftPx=$pageLeftPx, " +
                    "기대 center=$expectedCenter)"
            )
        }
        assertThat(pageLeftPx).isGreaterThan(1f)
        assertThat(pageLeftPx).isWithin(2f).of(expectedCenter)
    }

    /**
     * 공통 staged 구동기 — host outer Box 크기를 stages 순서로 전이시키며 각 단계 직후 페이지
     * left X 를 측정/단언한다. 마지막 단계(= full viewport)는 반드시 정상 center(양수 ≈
     * (viewportW-contentW)/2) 여야 한다. 어느 단계든 full viewport 인데 좌상단(≈0)/화면밖(음수)
     * 이면 좌상단 고착이 JVM 재현된 것 — 단언이 FAIL 하며 측정 로그로 트리거 단계가 드러난다.
     */
    private fun runStagedSequence(label: String, stages: List<Pair<Int, Int>>) {
        val document = buildSinglePagePortraitA4Document()
        val viewportManager = ViewportManagerImpl()
        val pipeline = NoOpRenderingPipeline()
        val positionCalculator = mockk<PositionCalculator>(relaxed = true)

        var densityCaptured = Float.NaN
        val editorCanvasRootX = AtomicReference<Float>(Float.NaN)

        // host outer Box 크기 — 단계 전이 mutableState (px → dp 변환은 setContent 안에서).
        var stageWidthPx by mutableStateOf(stages.first().first)
        var stageHeightPx by mutableStateOf(stages.first().second)

        composeTestRule.setContent {
            val density = LocalDensity.current
            densityCaptured = density.density
            val wDp: Dp = with(density) { stageWidthPx.toDp() }
            val hDp: Dp = with(density) { stageHeightPx.toDp() }
            // host outer Box 를 stage 크기로 강제 → 실 EditorCanvas 의 onSizeChanged 가 그 크기로 발화.
            Box(modifier = Modifier.requiredSize(width = wDp, height = hDp)) {
                EditorCanvas(
                    document = document,
                    inputMode = InputMode.TextInput,
                    renderingPipeline = pipeline,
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
                    // EditorCanvas 의 onSizeChanged 가 outer Box(자기 자신) 크기를 측정하도록
                    //   modifier 로 동일 stage 크기 강제 (fillMaxSize 대신 명시 size — Robolectric
                    //   에서 0-constraint 접힘 방지). onGloballyPositioned 로 EditorCanvas root X
                    //   (host frame offset) 를 캡처 — measurePageLeftPx 의 artifact 차감 source.
                    modifier = Modifier
                        .requiredSize(width = wDp, height = hDp)
                        .onGloballyPositioned { coords ->
                            editorCanvasRootX.set(coords.positionInRoot().x)
                        }
                )
            }
        }

        composeTestRule.waitForIdle()

        val expectedCenter = expectedCenterLeftPx(document, fullW)

        println("=== DOCUNOTE-205 Iter3 B′ staged 재현 — $label ===")
        println("expected full-viewport center page left X ≈ $expectedCenter (양수)")

        stages.forEachIndexed { index, (w, h) ->
            // 단계 전이 — recomposition + onSizeChanged 다회 발화 유도.
            stageWidthPx = w
            stageHeightPx = h
            composeTestRule.waitForIdle()

            val density = densityCaptured
            val pageLeftPx = measurePageLeftPx(density, editorCanvasRootX.get(), w)
            val isFullViewport = (w == fullW && h == fullH)
            println(
                "  stage[$index] viewport=(${w}x$h) fullViewport=$isFullViewport " +
                    "→ pageLeftPx=$pageLeftPx"
            )

            if (isFullViewport) {
                // full viewport 단계는 반드시 정상 center.
                //   좌상단(≈0) / 화면밖(음수) 이면 좌상단 고착 JVM 재현 → 단언 FAIL.
                if (pageLeftPx <= 1f) {
                    println(
                        "  >>> 재현! stage[$index] full viewport 에서 좌상단/화면밖 " +
                            "(pageLeftPx=$pageLeftPx, 기대 center=$expectedCenter)"
                    )
                }
                assertThat(pageLeftPx).isGreaterThan(1f)
                assertThat(pageLeftPx).isWithin(2f).of(expectedCenter)
            }
        }
    }

    // ==============================
    // Fixture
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

    /**
     * page 없는 빈 [Document] — [ViewportManagerImpl.computeCumulativeContentWidthPx] 가 0f 를
     * 반환하여 center 가드(contentWidthPx > 0)가 차단된다. document async load 의 "로드 전" 상태 모사.
     */
    private fun buildEmptyDocument(
        id: DocumentId = DocumentId.generate()
    ): Document {
        return Document(
            id = id,
            pages = emptyList(),
            metadata = null
        )
    }
}
