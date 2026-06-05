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
 * 실 production [EditorCanvas] 를 Robolectric 에 호스팅한 채로 **device-현실적 다단계(staged)
 * 측정/재measure 시퀀스**를 구동하여, 단일-shot 측정에서 정상 fit-whole 정중앙이던
 * ([EditorCanvasRealHostingPlacementTest]) 페이지 배치가 어느 staged 시퀀스에서도 좌상단/상단으로
 * 고착되지 않고 양축 대칭 마진 정중앙을 유지함을 deviceless 로 봉인한다.
 *
 * # staged 시퀀스
 *
 * 실 device 의 다단계 measure/recomposition 시퀀스(단일-shot waitForIdle 이 흡수하지 못한 중간
 * 프레임)를 재현한다:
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
 *
 * # 양축 대칭 마진 oracle (실 노드 localToRoot, fit-whole 정중앙)
 *
 * 각 full-viewport 단계에서 첫 페이지 [EditorCanvasTestTags.CONTENT_ANCHOR] 노드의
 * transform-합성 화면 위치(`LayoutCoordinates.localToRoot`)를 host frame (EditorCanvas root) 기준
 * 으로 환산해 첫 페이지 4-edge 를 직접 측정한다. 이 값은 graphicsLayer 의 scale / translation /
 * transformOrigin pivot **그리고** padded inner Box 의 layout placement 까지 모두 합성된 진짜
 * 화면 좌표다. **4-edge 모두 viewport 안 + 좌우 마진 대칭 AND 상하 마진 대칭** 을 단언한다 —
 * production 이 첫 페이지를 화면 밖으로 보내면 음수 마진으로 그것을 포착한다 (forward 모델
 * 재유도가 못 잡던 결함). graphicsLayer 노드의 root left X(`getUnclippedBoundsInRoot`)는
 * 진입 transform 반영 여부의 보조 로그로만 출력한다.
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
            mediaContext: RenderMediaContext,
            skipElementIds: Set<com.starpiece.docunote.domain.document.model.ElementId>
        ) { /* no-op */ }

        override fun invalidateAllCaches() { /* no-op */ }
    }

    private val fullW = 2000
    private val fullH = 1400

    /**
     * 첫 페이지의 화면 4 edge 마진(left/right/top/bottom px) 을 실 프로덕션
     * [ViewportManagerImpl.computeInitialTransform] (EditorCanvas 진입 commit transform) + viewport
     * 중앙 screen pivot forward 모델로 산출한다.
     *
     * @return [PageMarginsPx] (좌/우/상/하 마진 + 진입 transform).
     */
    private fun computePageMargins(
        document: Document,
        viewportWidth: Int,
        viewportHeight: Int
    ): PageMarginsPx {
        val dpi = CoordinateSystem.DEFAULT_DPI
        val viewportManager = ViewportManagerImpl()
        val contentWidthPx = viewportManager.computeCumulativeContentWidthPx(document, dpi)
        val firstPageHeightPx = viewportManager.computeFirstPageContentHeightPx(document, dpi)
        val entry = viewportManager.computeInitialTransform(
            document = document,
            viewportSize = androidx.compose.ui.unit.IntSize(viewportWidth, viewportHeight),
            dpi = dpi
        )
        val scale = entry.scale
        val px = viewportWidth.toFloat() / 2f
        val py = viewportHeight.toFloat() / 2f
        val pageLeft = (0f - entry.offsetX) * scale + px * (1f - scale)
        val pageRight = (contentWidthPx - entry.offsetX) * scale + px * (1f - scale)
        val pageTop = (0f - entry.offsetY) * scale + py * (1f - scale)
        val pageBottom = (firstPageHeightPx - entry.offsetY) * scale + py * (1f - scale)
        return PageMarginsPx(
            left = pageLeft,
            right = viewportWidth.toFloat() - pageRight,
            top = pageTop,
            bottom = viewportHeight.toFloat() - pageBottom,
            scale = scale,
            offsetX = entry.offsetX,
            offsetY = entry.offsetY
        )
    }

    /**
     * graphicsLayer 를 소유한 노드의 root left X (EditorCanvas root 차감) 를 측정한다. IDENTITY
     * (scale 1·offsetX 0) 시 layer-local 좌변 visual X = −viewportW 이므로, 측정값이 그와 유의하게
     * 다름 → 실 layer 가 fit-whole transform 을 반영함 (좌상단 고착 부재) 의 교차 확인용.
     */
    private fun measureGlBoxRelEC(density: Float, editorCanvasRootX: Float): Float {
        val glBoxLeftPx = composeTestRule
            .onNodeWithTag(EditorCanvasTestTags.GRAPHICS_LAYER_BOX)
            .getUnclippedBoundsInRoot().left.value * density
        return glBoxLeftPx - editorCanvasRootX
    }

    /**
     * 첫 페이지 [EditorCanvasTestTags.CONTENT_ANCHOR] 노드의 **transform-합성 화면 위치**
     * (`LayoutCoordinates.localToRoot`) 를 host frame (EditorCanvas root) 기준으로 환산해 첫 페이지
     * 4-edge 화면 좌표를 반환한다.
     *
     * forward 모델 재유도가 아닌 실 노드 측정이므로, graphicsLayer transform + padded inner Box
     * layout placement 가 모두 합성된 진짜 화면 사각형이다. 첫 페이지가 화면 밖으로 밀려나면 음수
     * 좌표로 그것을 포착한다.
     */
    private fun measureRealPagePlacement(
        editorCanvasRootX: Float,
        editorCanvasRootY: Float
    ): RealPagePlacement {
        val caNode = composeTestRule
            .onNodeWithTag(EditorCanvasTestTags.CONTENT_ANCHOR)
            .fetchSemanticsNode()
        val caCoords = caNode.layoutInfo.coordinates
        val topLeft = caCoords.localToRoot(Offset.Zero)
        val bottomRight = caCoords.localToRoot(
            Offset(caCoords.size.width.toFloat(), caCoords.size.height.toFloat())
        )
        return RealPagePlacement(
            pageLeft = topLeft.x - editorCanvasRootX,
            pageRight = bottomRight.x - editorCanvasRootX,
            pageTop = topLeft.y - editorCanvasRootY,
            pageBottom = bottomRight.y - editorCanvasRootY
        )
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
     * 첫 페이지 화면 마진 (px) + 진입 transform 산출 결과.
     */
    private data class PageMarginsPx(
        val left: Float,
        val right: Float,
        val top: Float,
        val bottom: Float,
        val scale: Float,
        val offsetX: Float,
        val offsetY: Float
    )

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

        val editorCanvasRootX = AtomicReference<Float>(Float.NaN)
        val editorCanvasRootY = AtomicReference<Float>(Float.NaN)
        var currentDoc by mutableStateOf(emptyDocument)

        composeTestRule.setContent {
            val density = LocalDensity.current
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
                            editorCanvasRootY.set(coords.positionInRoot().y)
                        }
                )
            }
        }

        // 1단계 — 빈 문서로 full viewport 측정 완료 (가드 contentW>0 실패 → center 미발화, IDENTITY).
        composeTestRule.waitForIdle()

        val entry = viewportManager.computeInitialTransform(
            document = loadedDocument,
            viewportSize = androidx.compose.ui.unit.IntSize(fullW, fullH),
            dpi = CoordinateSystem.DEFAULT_DPI
        )
        println("=== staged 봉인 — seq4 document async swap ===")
        println("loaded-doc 진입 transform: scale=${entry.scale} offsetX=${entry.offsetX} offsetY=${entry.offsetY}")
        println("  stage[0] 빈 문서 measured (center 미발화 기대 — contentW=0 가드)")

        // 2단계 — 실 A4 문서로 swap (document.id 변경).
        currentDoc = loadedDocument
        composeTestRule.waitForIdle()

        // 실 노드 localToRoot 측정 — graphicsLayer transform + padded inner Box layout placement
        //   합성한 진짜 화면 사각형. 이전(빈 문서) transform 누출·off-screen·좌상단 고착이면
        //   음수/비대칭 마진으로 단언 FAIL.
        val placement = measureRealPagePlacement(
            editorCanvasRootX.get(),
            editorCanvasRootY.get()
        )
        val realLeft = placement.pageLeft
        val realRight = fullW.toFloat() - placement.pageRight
        val realTop = placement.pageTop
        val realBottom = fullH.toFloat() - placement.pageBottom
        println(
            "  stage[1] 문서 swap 후 실측(localToRoot) page X=[${placement.pageLeft},${placement.pageRight}] " +
                "Y=[${placement.pageTop},${placement.pageBottom}]; 마진 L=$realLeft R=$realRight T=$realTop B=$realBottom"
        )

        assertThat(entry.scale).isLessThan(1.0f)
        // 첫 페이지 전체가 viewport 안 (off-screen / 안보임 차단).
        assertThat(placement.pageLeft).isGreaterThan(0f)
        assertThat(placement.pageRight).isLessThan(fullW.toFloat())
        assertThat(placement.pageTop).isGreaterThan(0f)
        assertThat(placement.pageBottom).isLessThan(fullH.toFloat())
        // 양축 대칭 (가로 + 세로 정중앙).
        assertThat(kotlin.math.abs(realLeft - realRight)).isLessThan(1.0f)
        assertThat(kotlin.math.abs(realTop - realBottom)).isLessThan(1.0f)
    }

    /**
     * 공통 staged 구동기 — host outer Box 크기를 stages 순서로 전이시키며 각 full-viewport 단계
     * 직후 양축 대칭 마진 + 실 layer fit-whole 반영을 단언한다. 어느 full-viewport 단계든 좌우/상하
     * 마진이 비대칭이거나 (좌상단·상단 박힘) 실 layer 가 IDENTITY 좌상단으로 잔존하면 단언 FAIL 하며
     * 측정 로그로 트리거 단계가 드러난다.
     */
    private fun runStagedSequence(label: String, stages: List<Pair<Int, Int>>) {
        val document = buildSinglePagePortraitA4Document()
        val viewportManager = ViewportManagerImpl()
        val pipeline = NoOpRenderingPipeline()
        val positionCalculator = mockk<PositionCalculator>(relaxed = true)

        var densityCaptured = Float.NaN
        val editorCanvasRootX = AtomicReference<Float>(Float.NaN)
        val editorCanvasRootY = AtomicReference<Float>(Float.NaN)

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
                            editorCanvasRootY.set(coords.positionInRoot().y)
                        }
                )
            }
        }

        composeTestRule.waitForIdle()

        val fullMargins = computePageMargins(document, fullW, fullH)

        println("=== staged 봉인 — $label ===")
        println(
            "full-viewport 진입 transform: scale=${fullMargins.scale} " +
                "offsetX=${fullMargins.offsetX} offsetY=${fullMargins.offsetY}"
        )
        println(
            "full-viewport 양축 마진: L=${fullMargins.left} R=${fullMargins.right} " +
                "T=${fullMargins.top} B=${fullMargins.bottom}"
        )

        stages.forEachIndexed { index, (w, h) ->
            // 단계 전이 — recomposition + onSizeChanged 다회 발화 유도.
            stageWidthPx = w
            stageHeightPx = h
            composeTestRule.waitForIdle()

            val density = densityCaptured
            val isFullViewport = (w == fullW && h == fullH)
            val glBoxRelEC = measureGlBoxRelEC(density, editorCanvasRootX.get())
            println(
                "  stage[$index] viewport=(${w}x$h) fullViewport=$isFullViewport " +
                    "→ glBoxRelEC=$glBoxRelEC"
            )

            if (isFullViewport) {
                // full viewport 단계는 반드시 fit-whole 양축 대칭 마진 정중앙.
                //   실 노드 localToRoot 측정 — graphicsLayer transform + padded inner Box layout
                //   placement 합성한 진짜 화면 사각형. 첫 페이지가 화면 밖으로 밀려나거나 비대칭
                //   collapse 면 음수/비대칭 마진으로 단언 FAIL (off-screen·좌상단 고착 JVM 재현).
                val placement = measureRealPagePlacement(
                    editorCanvasRootX.get(),
                    editorCanvasRootY.get()
                )
                val realLeft = placement.pageLeft
                val realRight = fullW.toFloat() - placement.pageRight
                val realTop = placement.pageTop
                val realBottom = fullH.toFloat() - placement.pageBottom
                println(
                    "  stage[$index] 실측(localToRoot) page X=[${placement.pageLeft},${placement.pageRight}] " +
                        "Y=[${placement.pageTop},${placement.pageBottom}]; 마진 L=$realLeft R=$realRight T=$realTop B=$realBottom"
                )

                assertThat(fullMargins.scale).isLessThan(1.0f)
                // 첫 페이지 전체가 viewport 안 (off-screen / 안보임 차단).
                assertThat(placement.pageLeft).isGreaterThan(0f)
                assertThat(placement.pageRight).isLessThan(fullW.toFloat())
                assertThat(placement.pageTop).isGreaterThan(0f)
                assertThat(placement.pageBottom).isLessThan(fullH.toFloat())
                // 양축 대칭 (가로 + 세로 정중앙).
                assertThat(kotlin.math.abs(realLeft - realRight)).isLessThan(1.0f)
                assertThat(kotlin.math.abs(realTop - realBottom)).isLessThan(1.0f)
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
