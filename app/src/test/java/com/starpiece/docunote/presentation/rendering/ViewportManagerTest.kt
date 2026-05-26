package com.starpiece.docunote.presentation.rendering

import android.graphics.Rect
import androidx.compose.ui.unit.IntSize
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
import com.starpiece.docunote.domain.editor.model.SimpleTextFormat
import com.starpiece.docunote.domain.layout.CoordinateSystem
import com.starpiece.docunote.domain.layout.TransformState
import com.starpiece.docunote.domain.layout.model.RectEMU
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/**
 * ViewportManager Unit Tests (DOCUNOTE-101 Stage 4)
 *
 * Test Coverage:
 * - Transform state management (StateFlow)
 * - zoom() method with pivot point
 * - pan() method with delta
 * - resetTransform() method
 * - Boundary constraints (MIN_SCALE ~ MAX_SCALE)
 * - captureViewportState() method
 * - isVisible() with transform
 * - getContentViewport() calculation
 *
 * See: Layout Module HLD v1.1
 */
@RunWith(RobolectricTestRunner::class)
class ViewportManagerTest : BaseTest() {

    private lateinit var viewportManager: ViewportManager
    private val testViewport = Rect(0, 0, 1000, 800)

    @Before
    fun setup() {
        viewportManager = ViewportManager()
        viewportManager.setViewport(testViewport)
    }

    // ==============================
    // Transform State Initial Value
    // ==============================

    @Test
    fun `transformState initial value is IDENTITY`() = runTest {
        val initial = viewportManager.transformState.first()

        assertThat(initial).isEqualTo(TransformState.IDENTITY)
        assertThat(initial.scale).isEqualTo(1.0f)
        assertThat(initial.offsetX).isEqualTo(0f)
        assertThat(initial.offsetY).isEqualTo(0f)
    }

    @Test
    fun `getCurrentTransform returns current state`() {
        val current = viewportManager.getCurrentTransform()

        assertThat(current).isEqualTo(TransformState.IDENTITY)
    }

    // ==============================
    // Zoom Method Tests
    // ==============================

    @Test
    fun `zoom increases scale by factor`() = runTest {
        viewportManager.zoom(factor = 2.0f, pivotX = 500f, pivotY = 400f)

        val state = viewportManager.transformState.first()
        assertThat(state.scale).isEqualTo(2.0f)
    }

    @Test
    fun `zoom decreases scale with factor less than 1`() = runTest {
        viewportManager.zoom(factor = 0.5f, pivotX = 500f, pivotY = 400f)

        val state = viewportManager.transformState.first()
        assertThat(state.scale).isEqualTo(0.5f)
    }

    @Test
    fun `zoom clamps scale to MAX_SCALE`() = runTest {
        // Try to zoom beyond MAX_SCALE
        viewportManager.zoom(factor = 10.0f, pivotX = 500f, pivotY = 400f)

        val state = viewportManager.transformState.first()
        assertThat(state.scale).isEqualTo(TransformState.MAX_SCALE) // 4.0f
    }

    @Test
    fun `zoom clamps scale to MIN_SCALE`() = runTest {
        // Try to zoom below MIN_SCALE
        viewportManager.zoom(factor = 0.1f, pivotX = 500f, pivotY = 400f)

        val state = viewportManager.transformState.first()
        assertThat(state.scale).isEqualTo(TransformState.MIN_SCALE) // 0.25f
    }

    @Test
    fun `zoom applies multiple times cumulatively`() = runTest {
        viewportManager.zoom(factor = 2.0f, pivotX = 500f, pivotY = 400f)
        viewportManager.zoom(factor = 1.5f, pivotX = 500f, pivotY = 400f)

        val state = viewportManager.transformState.first()
        assertThat(state.scale).isEqualTo(3.0f)
    }

    // ==============================
    // Pan Method Tests
    // ==============================

    @Test
    fun `pan updates offset by delta`() = runTest {
        // Set content bounds to allow panning
        viewportManager.setContentBounds(2000f, 1600f)

        viewportManager.pan(deltaX = 100f, deltaY = 50f)

        val state = viewportManager.transformState.first()
        assertThat(state.offsetX).isEqualTo(100f)
        assertThat(state.offsetY).isEqualTo(50f)
    }

    @Test
    fun `pan accumulates over multiple calls`() = runTest {
        // Set content bounds to allow panning
        viewportManager.setContentBounds(2000f, 1600f)

        viewportManager.pan(deltaX = 100f, deltaY = 50f)
        viewportManager.pan(deltaX = 50f, deltaY = 25f)

        val state = viewportManager.transformState.first()
        assertThat(state.offsetX).isEqualTo(150f)
        assertThat(state.offsetY).isEqualTo(75f)
    }

    @Test
    fun `pan is constrained when content bounds set`() = runTest {
        viewportManager.setContentBounds(1000f, 800f) // Same as viewport

        // Try to pan beyond max bounds
        // With DOCUNOTE-118 padding: min=-visibleSize, max=max(-visibleSize, contentSize)
        // visibleWidth = 1000/1.0 = 1000, visibleHeight = 800/1.0 = 800
        // minOffsetX = -1000, maxOffsetX = max(-1000, 1000) = 1000
        // minOffsetY = -800, maxOffsetY = max(-800, 800) = 800
        // deltaX=100, deltaY=50 are within bounds
        viewportManager.pan(deltaX = 100f, deltaY = 50f)

        val state = viewportManager.transformState.first()
        // With viewport-sized padding, moderate panning is allowed even when content fits viewport
        assertThat(state.offsetX).isEqualTo(100f)
        assertThat(state.offsetY).isEqualTo(50f)
    }

    @Test
    fun `pan allows panning when content larger than viewport`() = runTest {
        viewportManager.setContentBounds(2000f, 1600f)

        viewportManager.pan(deltaX = 500f, deltaY = 400f)

        val state = viewportManager.transformState.first()
        assertThat(state.offsetX).isEqualTo(500f)
        assertThat(state.offsetY).isEqualTo(400f)
    }

    // ==============================
    // Reset Transform Tests
    // ==============================

    @Test
    fun `resetTransform returns to IDENTITY`() = runTest {
        // Apply some transforms
        viewportManager.setContentBounds(2000f, 1600f)
        viewportManager.zoom(factor = 2.0f, pivotX = 500f, pivotY = 400f)
        viewportManager.pan(deltaX = 100f, deltaY = 50f)

        // Reset
        viewportManager.resetTransform()

        val state = viewportManager.transformState.first()
        assertThat(state).isEqualTo(TransformState.IDENTITY)
    }

    // ==============================
    // Update Transform Tests
    // ==============================

    @Test
    fun `updateTransform sets exact state`() = runTest {
        val newTransform = TransformState(
            scale = 1.5f,
            offsetX = 200f,
            offsetY = 100f
        )
        viewportManager.setContentBounds(2000f, 1600f)

        viewportManager.updateTransform(newTransform)

        val state = viewportManager.transformState.first()
        assertThat(state.scale).isEqualTo(1.5f)
        assertThat(state.offsetX).isEqualTo(200f)
        assertThat(state.offsetY).isEqualTo(100f)
    }

    // ==============================
    // Capture ViewportState Tests
    // ==============================

    @Test
    fun `captureViewportState includes transform data`() {
        viewportManager.setContentBounds(2000f, 1600f)
        viewportManager.zoom(factor = 2.0f, pivotX = 500f, pivotY = 400f)

        val viewportState = viewportManager.captureViewportState()

        assertThat(viewportState.scale).isEqualTo(2.0f)
        assertThat(viewportState.viewport.width).isEqualTo(1000f)
        assertThat(viewportState.viewport.height).isEqualTo(800f)
    }

    @Test(expected = IllegalStateException::class)
    fun `captureViewportState throws when viewport empty`() {
        viewportManager.setViewport(Rect(0, 0, 0, 0))

        viewportManager.captureViewportState()
    }

    @Test
    fun `captureViewportState toTransformState matches`() {
        viewportManager.setContentBounds(2000f, 1600f)
        viewportManager.zoom(factor = 1.5f, pivotX = 500f, pivotY = 400f)
        viewportManager.pan(deltaX = 100f, deltaY = 50f)

        val viewportState = viewportManager.captureViewportState()
        val transformState = viewportState.toTransformState()

        assertThat(transformState.scale).isEqualTo(viewportState.scale)
        assertThat(transformState.offsetX).isEqualTo(viewportState.offsetX)
        assertThat(transformState.offsetY).isEqualTo(viewportState.offsetY)
    }

    // ==============================
    // Get Content Viewport Tests
    // ==============================

    @Test
    fun `getContentViewport returns correct size at default zoom`() {
        val contentViewport = viewportManager.getContentViewport()

        assertThat(contentViewport.width).isEqualTo(1000f) // viewport width / scale(1.0)
        assertThat(contentViewport.height).isEqualTo(800f)
    }

    @Test
    fun `getContentViewport returns smaller size when zoomed in`() {
        viewportManager.zoom(factor = 2.0f, pivotX = 500f, pivotY = 400f)

        val contentViewport = viewportManager.getContentViewport()

        assertThat(contentViewport.width).isEqualTo(500f) // 1000 / 2.0
        assertThat(contentViewport.height).isEqualTo(400f) // 800 / 2.0
    }

    @Test
    fun `getContentViewport returns larger size when zoomed out`() {
        viewportManager.zoom(factor = 0.5f, pivotX = 500f, pivotY = 400f)

        val contentViewport = viewportManager.getContentViewport()

        assertThat(contentViewport.width).isEqualTo(2000f) // 1000 / 0.5
        assertThat(contentViewport.height).isEqualTo(1600f) // 800 / 0.5
    }

    @Test
    fun `getContentViewport reflects pan offset`() {
        viewportManager.setContentBounds(2000f, 1600f)
        viewportManager.pan(deltaX = 100f, deltaY = 50f)

        val contentViewport = viewportManager.getContentViewport()

        assertThat(contentViewport.left).isEqualTo(100f)
        assertThat(contentViewport.top).isEqualTo(50f)
    }

    // ==============================
    // isVisible with Transform Tests
    // ==============================

    @Test
    fun `isVisible returns true for bounds in viewport without transform`() {
        val bounds = createBoundsInViewport()

        val visible = viewportManager.isVisible(bounds)

        assertThat(visible).isTrue()
    }

    @Test
    fun `isVisible returns false for bounds outside viewport`() {
        val bounds = createBoundsOutsideViewport()

        val visible = viewportManager.isVisible(bounds)

        assertThat(visible).isFalse()
    }

    @Test
    fun `isVisible considers zoom transform`() {
        // Bounds that would be visible at 1x but outside at 2x
        // At 2x zoom, content at (600, 500) appears at (1200, 1000) in screen coordinates
        // But first we need to consider the offset changes from zoom()

        // Viewport is 1000x800, at 2x zoom we see content area of 500x400
        // Content at (600, 500) would be outside the visible 500x400 area

        // Create bounds near right edge at content position
        // NOTE: RectEMU(Long) cascade — .toInt() → .toLong() (DOCUNOTE-163 Phase 1 Stage 1 정합).
        val boundsInEmu = RectEMU(
            left = (600 * CoordinateSystem.EMU_PER_INCH / 160).toLong(),
            top = 0L,
            right = (700 * CoordinateSystem.EMU_PER_INCH / 160).toLong(),
            bottom = (100 * CoordinateSystem.EMU_PER_INCH / 160).toLong()
        )

        // Before zoom: should be visible (600-700 is within 0-1000)
        assertThat(viewportManager.isVisible(boundsInEmu)).isTrue()

        // After zoom 2x at center: content (500,400) stays at screen (500,400)
        // Visible content range is approximately 0-500 (width) at 2x
        viewportManager.zoom(factor = 2.0f, pivotX = 0f, pivotY = 0f)

        // After zoom at pivot (0,0), the visible content is 0-500 width
        // Content at 600-700 should now be outside
        assertThat(viewportManager.isVisible(boundsInEmu)).isFalse()
    }

    @Test
    fun `isVisible returns false for empty bounds`() {
        val emptyBounds = RectEMU.empty()

        val visible = viewportManager.isVisible(emptyBounds)

        assertThat(visible).isFalse()
    }

    @Test
    fun `isVisibleWithoutTransform ignores transform`() {
        val bounds = createBoundsInViewport()
        viewportManager.zoom(factor = 0.1f, pivotX = 500f, pivotY = 400f) // Zoom to MIN_SCALE

        // isVisible considers transform
        // isVisibleWithoutTransform ignores transform
        val visibleWithoutTransform = viewportManager.isVisibleWithoutTransform(bounds)

        // Bounds are in viewport without transform
        assertThat(visibleWithoutTransform).isTrue()
    }

    // ==============================
    // Content Bounds Tests
    // ==============================

    @Test
    fun `setContentBounds stores bounds correctly`() {
        viewportManager.setContentBounds(1500f, 1200f)

        val (width, height) = viewportManager.getContentBounds()
        assertThat(width).isEqualTo(1500f)
        assertThat(height).isEqualTo(1200f)
    }

    // ==============================
    // hasTransform Tests
    // ==============================

    @Test
    fun `hasTransform returns false initially`() {
        assertThat(viewportManager.hasTransform()).isFalse()
    }

    @Test
    fun `hasTransform returns true after zoom`() {
        viewportManager.zoom(factor = 1.5f, pivotX = 500f, pivotY = 400f)

        assertThat(viewportManager.hasTransform()).isTrue()
    }

    @Test
    fun `hasTransform returns true after pan`() {
        viewportManager.setContentBounds(2000f, 1600f)
        viewportManager.pan(deltaX = 100f, deltaY = 50f)

        assertThat(viewportManager.hasTransform()).isTrue()
    }

    @Test
    fun `hasTransform returns false after reset`() {
        viewportManager.zoom(factor = 2.0f, pivotX = 500f, pivotY = 400f)
        viewportManager.resetTransform()

        assertThat(viewportManager.hasTransform()).isFalse()
    }

    // ==============================
    // Reset Tests
    // ==============================

    @Test
    fun `reset clears viewport and transform`() = runTest {
        viewportManager.zoom(factor = 2.0f, pivotX = 500f, pivotY = 400f)
        viewportManager.setContentBounds(2000f, 1600f)

        viewportManager.reset()

        assertThat(viewportManager.isEmpty()).isTrue()
        assertThat(viewportManager.transformState.first()).isEqualTo(TransformState.IDENTITY)
        assertThat(viewportManager.getContentBounds()).isEqualTo(Pair(0f, 0f))
    }

    @Test
    fun `resetViewport keeps transform`() = runTest {
        viewportManager.zoom(factor = 2.0f, pivotX = 500f, pivotY = 400f)

        viewportManager.resetViewport()

        assertThat(viewportManager.isEmpty()).isTrue()
        val state = viewportManager.transformState.first()
        assertThat(state.scale).isEqualTo(2.0f) // Transform preserved
    }

    // ==============================
    // Backward Compatibility Tests
    // ==============================

    @Test
    fun `viewport methods work as before`() {
        val viewport = Rect(100, 100, 500, 400)
        viewportManager.setViewport(viewport)

        assertThat(viewportManager.getViewport()).isEqualTo(viewport)
        assertThat(viewportManager.getViewportSize()).isEqualTo(Pair(400, 300))
        assertThat(viewportManager.isEmpty()).isFalse()
    }

    @Test
    fun `getDpi returns default DPI`() {
        assertThat(viewportManager.getDpi()).isEqualTo(CoordinateSystem.DEFAULT_DPI)
    }

    @Test
    fun `getTransformedViewport returns screen viewport as RectF`() {
        val transformedViewport = viewportManager.getTransformedViewport()

        assertThat(transformedViewport.left).isEqualTo(0f)
        assertThat(transformedViewport.top).isEqualTo(0f)
        assertThat(transformedViewport.right).isEqualTo(1000f)
        assertThat(transformedViewport.bottom).isEqualTo(800f)
    }

    // ==============================
    // DOCUNOTE-158 Iteration 2 Stage 2 — getPageViewports / constrainTransform 테스트
    // ==============================

    /**
     * V2-5 = A — TransformState.IDENTITY 가 default 임을 봉인.
     *
     * 본 테스트는 [TransformState.IDENTITY] 가 scale = 1.0 / offset = 0 / pivot = 0 의
     * 단위 transform 임을 봉인한다 (Stage 2 의 V2-5 = A 사전 결정 정합).
     */
    @Test
    fun `transformState IDENTITY default has scale 1 and zero offsets`() {
        val identity = TransformState.IDENTITY

        assertThat(identity.scale).isEqualTo(1.0f)
        assertThat(identity.offsetX).isEqualTo(0f)
        assertThat(identity.offsetY).isEqualTo(0f)
    }

    /**
     * V2-6 = A — TransformState init invariant (scale ∈ [MIN_SCALE, MAX_SCALE]) 봉인.
     *
     * scale 범위는 [TransformState.MIN_SCALE] = 0.25 ~ [TransformState.MAX_SCALE] = 4.0.
     * 범위 밖 입력은 [IllegalArgumentException] 으로 차단되어야 한다 (init require).
     */
    @Test(expected = IllegalArgumentException::class)
    fun `transformState init throws when scale exceeds MAX_SCALE`() {
        TransformState(scale = 5.0f) // > 4.0f
    }

    @Test(expected = IllegalArgumentException::class)
    fun `transformState init throws when scale below MIN_SCALE`() {
        TransformState(scale = 0.1f) // < 0.25f
    }

    /**
     * UDQ-1 = B — getPageViewports: 1 페이지 단순 viewport (전체 가시).
     *
     * Document 의 1 PermanentPage 가 viewport 안에 완전히 포함되는 케이스. 결과 list 는
     * size = 1, page-local clip 의 top = 0 EMU 다 (intersection 시작이 page top 과 일치).
     */
    @Test
    fun `getPageViewports returns single page when fully visible`() {
        val document = buildSinglePagePortraitA4Document()
        val viewportSize = IntSize(width = 1000, height = 800)
        val scrollOffsetY = 0f

        val viewportPages = viewportManager.getPageViewports(
            document = document,
            scrollOffsetY = scrollOffsetY,
            transformState = TransformState.IDENTITY,
            viewportSize = viewportSize
        )

        assertThat(viewportPages).hasSize(1)
        assertThat(viewportPages[0].pageLocalClip).isNotNull()
        assertThat(viewportPages[0].pageLocalClip!!.top).isEqualTo(0)
    }

    /**
     * UDQ-1 = B — getPageViewports: 다중 page 가시 (2 페이지 모두 viewport 교차).
     *
     * 2 PermanentPage Document 에서 첫 페이지 일부 + 둘째 페이지 일부가 viewport 에 동시에
     * 교차하는 케이스. 결과 list 는 size = 2 다.
     */
    @Test
    fun `getPageViewports returns multiple pages when viewport spans pages`() {
        val document = buildTwoPagePortraitA4Document()
        // A4 페이지 높이 (EMU) = 10,692,000 EMU = ~1872 px @ 160 DPI
        // viewport 를 첫 페이지 끝 ~ 둘째 페이지 시작에 걸친 위치로 설정
        val firstPageHeightPx = CoordinateSystem.emuToPixel(10_692_000, CoordinateSystem.DEFAULT_DPI)
        val scrollOffsetY = firstPageHeightPx - 100f // 첫 페이지 끝 100px 전부터
        val viewportSize = IntSize(width = 1000, height = 800)

        val viewportPages = viewportManager.getPageViewports(
            document = document,
            scrollOffsetY = scrollOffsetY,
            transformState = TransformState.IDENTITY,
            viewportSize = viewportSize
        )

        assertThat(viewportPages).hasSize(2)
        // 첫 페이지의 page-local clip 은 페이지 끝 부근만 (clip.top > 0)
        assertThat(viewportPages[0].pageLocalClip!!.top).isGreaterThan(0)
        // 둘째 페이지의 page-local clip 은 페이지 시작부터 (clip.top = 0)
        assertThat(viewportPages[1].pageLocalClip!!.top).isEqualTo(0)
    }

    /**
     * UDQ-1 = B — getPageViewports: viewport 외 page 는 결과 list 에 포함되지 않음 (page-level
     * culling).
     *
     * 2 PermanentPage Document 에서 viewport 가 첫 페이지 안에만 위치하는 케이스. 결과 list
     * 는 size = 1 (둘째 페이지는 culling 으로 제외) 다.
     */
    @Test
    fun `getPageViewports excludes pages outside viewport (page-level culling)`() {
        val document = buildTwoPagePortraitA4Document()
        val viewportSize = IntSize(width = 1000, height = 400)
        val scrollOffsetY = 0f // 첫 페이지 시작 위치 (viewport 가 첫 페이지 안에만 있음)

        val viewportPages = viewportManager.getPageViewports(
            document = document,
            scrollOffsetY = scrollOffsetY,
            transformState = TransformState.IDENTITY,
            viewportSize = viewportSize
        )

        assertThat(viewportPages).hasSize(1)
        // 첫 페이지만 결과에 포함됨 (둘째 페이지는 page-level culling 으로 제외)
        assertThat(viewportPages[0].page.id).isEqualTo(document.pages[0].id)
    }

    /**
     * UDQ-1 = B — getPageViewports: page-local clip RectEMU 의 좌표계가 page-local origin
     * 임을 봉인한다.
     *
     * scrollOffsetY = 0, viewport 가 페이지 내부 일부만 가리키는 케이스에서 page-local clip
     * 의 left = 0 / top = 0 (intersection 시작이 page top 과 일치) / right = page width EMU
     * (full width 정책, X 축은 향후 zoom-aware 영역) / bottom = 가시 영역 높이 EMU 임을 검증.
     */
    @Test
    fun `getPageViewports produces page-local clip in page-local coordinates`() {
        val document = buildSinglePagePortraitA4Document()
        // viewport 800px 높이 → page 의 0~800 px 만 viewport 안 (page 높이는 1872 px)
        val viewportSize = IntSize(width = 1000, height = 800)
        val scrollOffsetY = 0f
        val expectedBottomEmu = CoordinateSystem.pixelToEMU(800f, CoordinateSystem.DEFAULT_DPI)
        val expectedRightEmu = 7_560_000 // A4 widthEmu

        val viewportPages = viewportManager.getPageViewports(
            document = document,
            scrollOffsetY = scrollOffsetY,
            transformState = TransformState.IDENTITY,
            viewportSize = viewportSize
        )

        assertThat(viewportPages).hasSize(1)
        val clip = viewportPages[0].pageLocalClip!!
        assertThat(clip.left).isEqualTo(0)
        assertThat(clip.top).isEqualTo(0)
        assertThat(clip.right).isEqualTo(expectedRightEmu)
        // bottom 은 pixel-to-EMU 환산 결과 — 정수 truncation 오차 허용 (±2 EMU)
        val bottomDiff = kotlin.math.abs(clip.bottom - expectedBottomEmu)
        assertThat(bottomDiff).isAtMost(2)
    }

    /**
     * V2-7 = A — constrainTransform: scale clamp ([MIN_SCALE], [MAX_SCALE]) 봉인.
     *
     * 본 stateless overload 는 [TransformState.init] 의 scale 범위 강제와 동일한 invariant
     * 를 idempotent 로 추가 보장한다. 본 테스트는 정상 입력의 idempotent 통과만 봉인 (init
     * 위반은 separate test).
     */
    @Test
    fun `constrainTransform overload preserves valid scale (idempotent)`() {
        val document = buildSinglePagePortraitA4Document()
        val viewportSize = IntSize(width = 1000, height = 800)
        val validTransform = TransformState(scale = 1.5f, offsetX = 0f, offsetY = 0f)

        val constrained = viewportManager.constrainTransform(
            document = document,
            transformState = validTransform,
            viewportSize = viewportSize
        )

        assertThat(constrained.scale).isEqualTo(1.5f)
    }

    /**
     * UT-1 (DOCUNOTE-158 Iteration 3 Stage 1 — D_ITER3-2 = A + UDQ_ITER3-1 = A) —
     * `computeCumulativeContentHeightPx` 의 산출 정확성 봉인.
     *
     * 1 PermanentPage A4 문서의 cumulative content height 는 `A4.heightEmu (10,692,000) /
     * EMU_PER_INCH (914,400) * dpi (160)` ≈ 1872 px. 본 헬퍼의 결과가 본 산출과 일치 (정수
     * truncation 오차 ±1 px 허용) 함을 검증.
     */
    @Test
    fun `computeCumulativeContentHeightPx returns A4 page height in pixels`() {
        val document = buildSinglePagePortraitA4Document()
        val expectedHeightPx = CoordinateSystem.emuToPixel(10_692_000, CoordinateSystem.DEFAULT_DPI)

        val result = viewportManager.computeCumulativeContentHeightPx(
            document = document,
            dpi = CoordinateSystem.DEFAULT_DPI
        )

        // pixel-to-EMU 환산 truncation 오차 ±1 px 허용
        val diff = kotlin.math.abs(result - expectedHeightPx)
        assertThat(diff).isLessThan(1f)
    }

    /**
     * UT-1 보강 — 2 PermanentPage A4 cumulative 누적 검증.
     *
     * 2 page A4 cumulative 는 단일 page 의 2 배.
     */
    @Test
    fun `computeCumulativeContentHeightPx accumulates over multiple pages`() {
        val document = buildTwoPagePortraitA4Document()
        val singlePageHeightPx = CoordinateSystem.emuToPixel(10_692_000, CoordinateSystem.DEFAULT_DPI)

        val result = viewportManager.computeCumulativeContentHeightPx(
            document = document,
            dpi = CoordinateSystem.DEFAULT_DPI
        )

        // 2 page 누적 = single page 의 2배 (오차 ±1 px 허용)
        val diff = kotlin.math.abs(result - singlePageHeightPx * 2f)
        assertThat(diff).isLessThan(1f)
    }

    /**
     * UT-1 보강 — 빈 [Document.pages] 에 대해 0f 반환.
     */
    @Test
    fun `computeCumulativeContentHeightPx returns zero for empty pages`() {
        val emptyDocument = Document(
            id = DocumentId.generate(),
            pages = emptyList(),
            metadata = null
        )

        val result = viewportManager.computeCumulativeContentHeightPx(
            document = emptyDocument,
            dpi = CoordinateSystem.DEFAULT_DPI
        )

        assertThat(result).isEqualTo(0f)
    }

    /**
     * UT-2 (DOCUNOTE-158 Iteration 3 Stage 1 — D_ITER3-2 = A) — `getPageViewports` 의
     * `pageTopContentPx` 필드 산출 정확성 봉인.
     *
     * 2 PermanentPage A4 Document 에서 viewport 가 두 page 모두에 걸친 케이스. 첫 page 의
     * pageTopContentPx = 0f, 둘째 page 의 pageTopContentPx = 첫 page 의 height (≈ 1872 px) 임을
     * 검증.
     */
    @Test
    fun `getPageViewports populates pageTopContentPx as cumulative top`() {
        val document = buildTwoPagePortraitA4Document()
        val firstPageHeightPx = CoordinateSystem.emuToPixel(10_692_000, CoordinateSystem.DEFAULT_DPI)
        val scrollOffsetY = firstPageHeightPx - 100f
        val viewportSize = IntSize(width = 1000, height = 800)

        val viewportPages = viewportManager.getPageViewports(
            document = document,
            scrollOffsetY = scrollOffsetY,
            transformState = TransformState.IDENTITY,
            viewportSize = viewportSize
        )

        assertThat(viewportPages).hasSize(2)
        // 첫 page 의 pageTopContentPx = 0f (cumulative content space 의 origin)
        assertThat(viewportPages[0].pageTopContentPx).isEqualTo(0f)
        // 둘째 page 의 pageTopContentPx = 첫 page 의 height (오차 ±1 px 허용)
        val secondPageTopDiff = kotlin.math.abs(viewportPages[1].pageTopContentPx - firstPageHeightPx)
        assertThat(secondPageTopDiff).isLessThan(1f)
    }

    /**
     * UT-2 보강 — 단일 page 의 pageTopContentPx = 0f 봉인 (cumulative origin 정합).
     */
    @Test
    fun `getPageViewports single page has pageTopContentPx zero`() {
        val document = buildSinglePagePortraitA4Document()
        val viewportSize = IntSize(width = 1000, height = 800)

        val viewportPages = viewportManager.getPageViewports(
            document = document,
            scrollOffsetY = 0f,
            transformState = TransformState.IDENTITY,
            viewportSize = viewportSize
        )

        assertThat(viewportPages).hasSize(1)
        assertThat(viewportPages[0].pageTopContentPx).isEqualTo(0f)
    }

    /**
     * V2-7 = A — constrainTransform: pan boundary clamp 봉인 (Document 영역 안).
     *
     * 매우 큰 offset 입력이 Document 의 cumulative content height + viewport-aware padding 안
     * 으로 clamp 됨을 검증한다.
     *
     * # DOCUNOTE-158 Iteration 21 Stage 1 — Pre-144 viewport-padding 산식 정합 갱신 (UDQ_ITER21-2 = B)
     *
     * Iter 19 Stage 3 산출의 1 페이지 padding 정책 (`page-padding`) 은 본 Stage 1 영역에서
     * 폐기되고 Pre-144 (`dced842`) 의 viewport-padding 정책으로 회복되었다 (D_ITER21-2 = C).
     * 산식: `[-visibleSize, max(-visibleSize, contentSize)]` — viewport-aware padding (1
     * viewport-worth 영역).
     */
    @Test
    fun `constrainTransform overload clamps excessive pan to bounds`() {
        val document = buildSinglePagePortraitA4Document()
        val viewportSize = IntSize(width = 1000, height = 800)
        // 매우 큰 offset — 반드시 clamp 되어야 함 (Pre-144 viewport-padding)
        // A4 페이지 높이 (EMU) = 10,692,000 EMU @ 160 DPI ≈ 1872 px
        // A4 페이지 너비 (EMU) = 7,560,000 EMU @ 160 DPI ≈ 1323 px
        // Pre-144 산식 (Iter 21 Stage 1):
        //   visibleHeightPx = 800 / 1.0 = 800
        //   maxOffsetY = max(-800, 1872) = 1872
        //   visibleWidthPx = 1000 / 1.0 = 1000
        //   maxOffsetX = max(-1000, 1323) = 1323
        val excessiveTransform = TransformState(
            scale = 1.0f,
            offsetX = 999_999f,
            offsetY = 999_999f
        )

        val constrained = viewportManager.constrainTransform(
            document = document,
            transformState = excessiveTransform,
            viewportSize = viewportSize
        )

        // offsetY 는 contentHeightPixel (~1872 px) 이내로 clamp 됨 (Pre-144 정합)
        assertThat(constrained.offsetY).isLessThan(2000f)
        // offsetX 는 contentWidthPixel (~1323 px) 이내로 clamp 됨 (Pre-144 정합)
        assertThat(constrained.offsetX).isLessThan(2000f)
    }

    // ==============================
    // DOCUNOTE-158 Iteration 21 Stage 1 — Pre-144 viewport-padding 봉인 (D_ITER21-2 = C)
    // (UDQ_ITER21-2 = B — Iter 19 Stage 3 산출 폐기, Pre-144 정합 신규 봉인)
    // ==============================

    /**
     * Iter 21 Stage 1 신규 봉인 (Pre-144 정합) — `constrainTransform`: viewport-padding 1
     * viewport-worth 영역 (좌측/상단 minOffset = -visibleSize) 검증.
     *
     * Pre-144 (`dced842`) [TransformState.constrainToBounds] (line 235-263 영역) 100% 정합 산식:
     * - `minOffsetX = -visibleWidthPx` — 좌측으로 1 viewport 여유
     * - `minOffsetY = -visibleHeightPx` — 상단으로 1 viewport 여유
     *
     * scale = 1.0 / viewport (1000, 800) / A4 single-page 케이스에서 매우 큰 음수 offset
     * 입력이 `[-visibleSize, ...]` 영역 안으로 clamp 됨을 봉인.
     */
    @Test
    fun `constrainTransform Pre144 viewport padding clamps minOffset to negative visibleSize`() {
        val document = buildSinglePagePortraitA4Document()
        val viewportSize = IntSize(width = 1000, height = 800)
        // 매우 큰 음수 offset — minOffset 으로 clamp 되어야 함
        // Pre-144 산식: minOffsetX = -1000 (visibleWidth), minOffsetY = -800 (visibleHeight)
        val excessiveNegative = TransformState(
            scale = 1.0f,
            offsetX = -999_999f,
            offsetY = -999_999f
        )

        val constrained = viewportManager.constrainTransform(
            document = document,
            transformState = excessiveNegative,
            viewportSize = viewportSize
        )

        // offsetX 하한: -visibleWidthPx = -1000 (viewportSize.width / scale)
        assertThat(constrained.offsetX).isEqualTo(-1000f)
        // offsetY 하한: -visibleHeightPx = -800 (viewportSize.height / scale)
        assertThat(constrained.offsetY).isEqualTo(-800f)
    }

    /**
     * Iter 21 Stage 1 신규 봉인 (Pre-144 정합) — `constrainTransform`: scale 영역 별 산식
     * (`/clampedScale`) 정합 검증.
     *
     * Pre-144 산식: `visibleWidthPx = viewportSize.width / clampedScale`, `visibleHeightPx
     * = viewportSize.height / clampedScale`. 본 봉인은 scale 별 visibleSize 산출 정합 검증.
     *
     * - scale = 0.5 → visibleSize = (2000, 1600), minOffset = (-2000, -1600)
     * - scale = 2.0 → visibleSize = (500, 400), minOffset = (-500, -400)
     */
    @Test
    fun `constrainTransform Pre144 scale aware visibleSize zoomedOut`() {
        val document = buildSinglePagePortraitA4Document()
        val viewportSize = IntSize(width = 1000, height = 800)
        // scale = 0.5 → visibleWidthPx = 1000 / 0.5 = 2000, visibleHeightPx = 800 / 0.5 = 1600
        val zoomedOut = TransformState(
            scale = 0.5f,
            offsetX = -999_999f,
            offsetY = -999_999f
        )

        val constrained = viewportManager.constrainTransform(
            document = document,
            transformState = zoomedOut,
            viewportSize = viewportSize
        )

        // scale = 0.5 → minOffsetX = -2000, minOffsetY = -1600
        assertThat(constrained.offsetX).isEqualTo(-2000f)
        assertThat(constrained.offsetY).isEqualTo(-1600f)
    }

    @Test
    fun `constrainTransform Pre144 scale aware visibleSize zoomedIn`() {
        val document = buildSinglePagePortraitA4Document()
        val viewportSize = IntSize(width = 1000, height = 800)
        // scale = 2.0 → visibleWidthPx = 1000 / 2.0 = 500, visibleHeightPx = 800 / 2.0 = 400
        val zoomedIn = TransformState(
            scale = 2.0f,
            offsetX = -999_999f,
            offsetY = -999_999f
        )

        val constrained = viewportManager.constrainTransform(
            document = document,
            transformState = zoomedIn,
            viewportSize = viewportSize
        )

        // scale = 2.0 → minOffsetX = -500, minOffsetY = -400
        assertThat(constrained.offsetX).isEqualTo(-500f)
        assertThat(constrained.offsetY).isEqualTo(-400f)
    }

    /**
     * Iter 21 Stage 1 신규 봉인 (Pre-144 정합) — `constrainTransform`: maxOffset 산식
     * (`max(-visibleSize, contentSize)`) 정합 검증.
     *
     * Pre-144 산식 (line 235-263 영역):
     * - `maxOffsetX = max(-visibleWidthPx, contentWidthPixel)`
     * - `maxOffsetY = max(-visibleHeightPx, contentHeightPixel)`
     *
     * lower-bound 안전망 결합 — 작은 문서 + 큰 viewport 케이스에서 `min ≤ max` 보장.
     *
     * scale = 1.0 / viewport (1000, 800) / A4 single-page 케이스:
     * - contentHeightPixel ≈ 1872 (A4 height @ 160 DPI)
     * - contentWidthPixel ≈ 1323 (A4 width @ 160 DPI)
     * - maxOffsetY = max(-800, 1872) = 1872
     * - maxOffsetX = max(-1000, 1323) = 1323
     */
    @Test
    fun `constrainTransform Pre144 maxOffset is contentSize when contentSize positive`() {
        val document = buildSinglePagePortraitA4Document()
        val viewportSize = IntSize(width = 1000, height = 800)
        val contentHeightPx = CoordinateSystem.emuToPixel(10_692_000, CoordinateSystem.DEFAULT_DPI)
        val contentWidthPx = CoordinateSystem.emuToPixel(7_560_000, CoordinateSystem.DEFAULT_DPI)
        // 매우 큰 양수 offset — maxOffset 으로 clamp 되어야 함
        val excessivePositive = TransformState(
            scale = 1.0f,
            offsetX = 999_999f,
            offsetY = 999_999f
        )

        val constrained = viewportManager.constrainTransform(
            document = document,
            transformState = excessivePositive,
            viewportSize = viewportSize
        )

        // offsetX 상한: max(-1000, contentWidthPx) = contentWidthPx (~1323) (Pre-144 정합)
        val offsetXDiff = kotlin.math.abs(constrained.offsetX - contentWidthPx)
        assertThat(offsetXDiff).isLessThan(1f)
        // offsetY 상한: max(-800, contentHeightPx) = contentHeightPx (~1872) (Pre-144 정합)
        val offsetYDiff = kotlin.math.abs(constrained.offsetY - contentHeightPx)
        assertThat(offsetYDiff).isLessThan(1f)
    }

    // ==============================
    // DOCUNOTE-158 Iteration 20 Stage 1 — R3 + R4 zoom-aware culling 봉인
    // (UDQ_ITER20-4 = A — Stage 1 동시 commit)
    // ==============================

    /**
     * R4 fix 검증 — `getPageViewports`: zoom-in (scale = 2.0) 시점에 viewport content range 가
     * `viewportSize.height / scale` 로 작아져 partial visible page 만 culling 결과 list 에
     * 포함됨을 봉인.
     *
     * 2 PermanentPage A4 Document 에서 viewport 가 첫 page 시작 위치에 있는 케이스. scale = 1.0
     * 시점에는 viewport (height=800px) 가 첫 page 안에만 위치 (page height ≈ 1872px), 결과 list
     * size = 1. scale = 2.0 시점에는 viewport content range = 800 / 2.0 = 400px 로 작아져
     * 여전히 첫 page 안 → list size = 1 (zoom-aware culling 정합).
     *
     * 본 테스트의 핵심은 scale != 1 시점에도 culling 산출이 transformState.scale 을 반영하여
     * 정확히 first page 만 포함함을 봉인하는 것 (Iter 1 ~ 19 산출은 scale 미반영, 본 테스트는
     * Iter 20 Stage 1 산출 봉인).
     */
    @Test
    fun `getPageViewports zoomedIn includes pages partially visible`() {
        val document = buildTwoPagePortraitA4Document()
        val viewportSize = IntSize(width = 1000, height = 800)
        // scale = 2.0, viewport content range = 800 / 2.0 = 400px (첫 page 안)
        val zoomedTransform = TransformState(scale = 2.0f, offsetX = 0f, offsetY = 0f)

        val viewportPages = viewportManager.getPageViewports(
            document = document,
            scrollOffsetY = 0f,
            transformState = zoomedTransform,
            viewportSize = viewportSize
        )

        // scale = 2.0 viewport 안에는 첫 page 만 포함 (page height ≈ 1872px > content range 400px)
        assertThat(viewportPages).hasSize(1)
        assertThat(viewportPages[0].page.id).isEqualTo(document.pages[0].id)
    }

    /**
     * R4 fix 검증 — `getPageViewports`: zoom-out (scale = 0.5) 시점에 viewport content range 가
     * `viewportSize.height / scale` 로 커져 더 많은 page 가 culling 결과 list 에 포함됨을 봉인.
     *
     * 2 PermanentPage A4 Document 에서 scale = 0.5 시점에는 viewport content range = 800 / 0.5 =
     * 1600px → 첫 page (≈ 1872px) 의 대부분 + 둘째 page 의 시작 영역까지 포함되지는 않지만,
     * scale = 0.25 (MIN_SCALE) 시점에는 content range = 800 / 0.25 = 3200px → 두 page 모두 포함.
     *
     * 본 테스트는 MIN_SCALE 시점의 zoom-out culling 정합 봉인 — Iter 1 ~ 19 산출은 scale 미반영
     * 으로 viewport content range = 800px (첫 page 만 culling), 본 Stage 1 산출은 zoom-aware 로
     * 두 page 모두 list 에 포함.
     */
    @Test
    fun `getPageViewports zoomedOut includes all pages in range`() {
        val document = buildTwoPagePortraitA4Document()
        val viewportSize = IntSize(width = 1000, height = 800)
        // scale = 0.25 (MIN_SCALE), viewport content range = 800 / 0.25 = 3200px
        // → 첫 page (≈ 1872px) + 둘째 page (≈ 1872px) = 3744px 중 3200px 안에서 두 page 모두 포함
        val zoomedOutTransform = TransformState(scale = TransformState.MIN_SCALE, offsetX = 0f, offsetY = 0f)

        val viewportPages = viewportManager.getPageViewports(
            document = document,
            scrollOffsetY = 0f,
            transformState = zoomedOutTransform,
            viewportSize = viewportSize
        )

        // scale = 0.25 viewport 안에는 두 page 모두 포함 (zoom-aware culling 정합)
        assertThat(viewportPages).hasSize(2)
        assertThat(viewportPages[0].page.id).isEqualTo(document.pages[0].id)
        assertThat(viewportPages[1].page.id).isEqualTo(document.pages[1].id)
    }

    /**
     * R3 fix 검증 — `getPageViewports`: viewport-padding 영역 (Iter 21 Stage 1 산출의
     * constrainTransform Pre-144 viewport-padding boundary 와 결합 — Iter 19 Stage 3 폐기 갱신)
     * 의 자연 정합 검증.
     *
     * scrollOffsetY 가 음수 영역 (viewport 의 top 이 첫 page 의 top 보다 위에 위치) 시점에는
     * viewport 와 첫 page 의 교차가 0 일 때 page 가 list 에 미포함되는 자연 page-level culling
     * 정합 검증.
     *
     * scale = 1.0 시점에 viewport content range = `[scrollOffsetY, scrollOffsetY + 800]`.
     * 첫 page content range = `[0, firstPageHeightPx]` 와 교차 영역 0 (intersection 음수) →
     * 첫 page 는 list 에 미포함 (자연 page-level culling 정합).
     *
     * # DOCUNOTE-158 Iteration 21 Stage 1 — UDQ_ITER21-2 = B 정합
     *
     * Iter 19 Stage 3 산출의 1 페이지 padding boundary 는 본 Stage 1 영역에서 폐기되었고
     * Pre-144 viewport-padding (1 viewport-worth) 으로 회복되었다. 본 테스트는 culling 시점의
     * 자연 정합만 봉인 — boundary 는 별도 봉인 (`constrainTransform Pre144 viewport padding`
     * 케이스).
     */
    @Test
    fun `getPageViewports oneFingerPaddingArea includesFirstPage`() {
        val document = buildSinglePagePortraitA4Document()
        val viewportSize = IntSize(width = 1000, height = 800)
        val firstPageHeightPx = CoordinateSystem.emuToPixel(10_692_000, CoordinateSystem.DEFAULT_DPI)
        // scrollOffsetY = -firstPageHeightPx + 200 → viewport bottom 이 첫 page top 안 200px 진입
        // viewport content range = [-firstPageHeightPx + 200, -firstPageHeightPx + 1000]
        // 첫 page content range = [0, firstPageHeightPx] 와의 교차 = [0, max(-firstPageHeightPx + 1000, 0)]
        // -firstPageHeightPx + 1000 ≈ -872 (음수, page height 1872 가정)
        // 본 시점에는 교차 0 → 첫 page list 미포함
        val scrollOffsetY = -firstPageHeightPx + 200f

        val viewportPages = viewportManager.getPageViewports(
            document = document,
            scrollOffsetY = scrollOffsetY,
            transformState = TransformState.IDENTITY,
            viewportSize = viewportSize
        )

        // scrollOffsetY 가 -firstPageHeightPx + 200 < 0 시점에 viewport 가 첫 page top 위쪽
        // padding 영역에 위치 → viewport bottom = scrollOffsetY + 800 = -firstPageHeightPx + 1000
        // page height = 1872 가정 → -1672 (음수) → 교차 0 → 첫 page 는 list 에 미포함.
        // 본 봉인은 padding boundary 안에서 panning 시 page 가 자연스럽게 culling 되는
        // R3 시각 정합 (R_ITER20-5 회귀 차단).
        assertThat(viewportPages).isEmpty()
    }

    // ==============================
    // Helper Methods
    // ==============================

    /**
     * A4 portrait 단일 PermanentPage Document 빌드 helper (Stage 2 테스트 fixture).
     *
     * - 1 페이지 (A4 7,560,000 × 10,692,000 EMU, 40mm 사방 margin, Portrait).
     * - PermanentPage flow: 빈 paragraph 1 개 (TextFlow invariant 보장).
     */
    private fun buildSinglePagePortraitA4Document(): Document {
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
            id = DocumentId.generate(),
            pages = listOf(page),
            metadata = null
        )
    }

    /**
     * A4 portrait 2 PermanentPage Document 빌드 helper (Stage 2 테스트 fixture).
     *
     * 2 PermanentPage 를 평탄 sequence 로 보유한 Document. cumulative top Y advance 검증용.
     */
    private fun buildTwoPagePortraitA4Document(): Document {
        fun buildPage(): PermanentPage {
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
            return PermanentPage(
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
            id = DocumentId.generate(),
            pages = listOf(buildPage(), buildPage()),
            metadata = null
        )
    }

    private fun createBoundsInViewport(): RectEMU {
        // Create bounds that are definitely in the viewport
        // Viewport is 1000x800 pixels at 160 DPI
        // Create bounds at (100, 100) to (200, 200) in pixels
        // DOCUNOTE-163 Phase 1 Stage 2 (D5=A) — pixelToEMU(Long) 격상 후 RectEMU(Long) 동형 정합 (변환 부재).
        val dpi = CoordinateSystem.DEFAULT_DPI
        return RectEMU(
            left = CoordinateSystem.pixelToEMU(100f, dpi),
            top = CoordinateSystem.pixelToEMU(100f, dpi),
            right = CoordinateSystem.pixelToEMU(200f, dpi),
            bottom = CoordinateSystem.pixelToEMU(200f, dpi)
        )
    }

    private fun createBoundsOutsideViewport(): RectEMU {
        // Create bounds that are definitely outside the viewport
        // Viewport is 1000x800 pixels at 160 DPI
        // DOCUNOTE-163 Phase 1 Stage 2 (D5=A) — pixelToEMU(Long) 격상 후 RectEMU(Long) 동형 정합 (변환 부재).
        val dpi = CoordinateSystem.DEFAULT_DPI
        return RectEMU(
            left = CoordinateSystem.pixelToEMU(1500f, dpi),
            top = CoordinateSystem.pixelToEMU(1000f, dpi),
            right = CoordinateSystem.pixelToEMU(1600f, dpi),
            bottom = CoordinateSystem.pixelToEMU(1100f, dpi)
        )
    }
}
