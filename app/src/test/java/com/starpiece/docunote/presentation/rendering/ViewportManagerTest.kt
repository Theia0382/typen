package com.starpiece.docunote.presentation.rendering

import android.graphics.Rect
import com.google.common.truth.Truth.assertThat
import com.starpiece.docunote.BaseTest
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
        val boundsInEmu = RectEMU(
            left = (600 * CoordinateSystem.EMU_PER_INCH / 160).toInt(),
            top = 0,
            right = (700 * CoordinateSystem.EMU_PER_INCH / 160).toInt(),
            bottom = (100 * CoordinateSystem.EMU_PER_INCH / 160).toInt()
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
    // Helper Methods
    // ==============================

    private fun createBoundsInViewport(): RectEMU {
        // Create bounds that are definitely in the viewport
        // Viewport is 1000x800 pixels at 160 DPI
        // Create bounds at (100, 100) to (200, 200) in pixels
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
        val dpi = CoordinateSystem.DEFAULT_DPI
        return RectEMU(
            left = CoordinateSystem.pixelToEMU(1500f, dpi),
            top = CoordinateSystem.pixelToEMU(1000f, dpi),
            right = CoordinateSystem.pixelToEMU(1600f, dpi),
            bottom = CoordinateSystem.pixelToEMU(1100f, dpi)
        )
    }
}
