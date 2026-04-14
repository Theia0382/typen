package com.starpiece.docunote.domain.layout

import com.starpiece.docunote.BaseTest
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/**
 * TransformState Unit Tests
 *
 * Tests zoom/pan transformation calculations and validation.
 */
@RunWith(RobolectricTestRunner::class)
class TransformStateTest : BaseTest() {

    // ========================================================================
    // Creation and Validation Tests
    // ========================================================================

    @Test
    fun `IDENTITY is default state with no transform`() {
        // Given & When
        val state = TransformState.IDENTITY

        // Then
        assertEquals(1.0f, state.scale, 0.001f)
        assertEquals(0f, state.offsetX, 0.001f)
        assertEquals(0f, state.offsetY, 0.001f)
        assertTrue(state.isIdentity())
    }

    @Test
    fun `default constructor creates identity state`() {
        // Given & When
        val state = TransformState()

        // Then
        assertEquals(TransformState.IDENTITY, state)
        assertTrue(state.isIdentity())
    }

    @Test
    fun `valid scale within range is accepted`() {
        // Given
        val validScales = listOf(0.25f, 0.5f, 1.0f, 2.0f, 4.0f)

        // When & Then
        validScales.forEach { scale ->
            val state = TransformState(scale = scale)
            assertEquals(scale, state.scale, 0.001f)
        }
    }

    @Test(expected = IllegalArgumentException::class)
    fun `scale below MIN_SCALE throws exception`() {
        // Given & When
        TransformState(scale = 0.24f) // Below MIN_SCALE (0.25)
    }

    @Test(expected = IllegalArgumentException::class)
    fun `scale above MAX_SCALE throws exception`() {
        // Given & When
        TransformState(scale = 4.01f) // Above MAX_SCALE (4.0)
    }

    @Test
    fun `boundary scale values are valid`() {
        // Given & When
        val minState = TransformState(scale = TransformState.MIN_SCALE)
        val maxState = TransformState(scale = TransformState.MAX_SCALE)

        // Then
        assertEquals(0.25f, minState.scale, 0.001f)
        assertEquals(4.0f, maxState.scale, 0.001f)
    }

    // ========================================================================
    // Zoom Tests
    // ========================================================================

    @Test
    fun `zoom doubles scale with factor 2`() {
        // Given
        val state = TransformState(scale = 1.0f)

        // When
        val zoomed = state.zoom(factor = 2.0f, pivotX = 0f, pivotY = 0f)

        // Then
        assertEquals(2.0f, zoomed.scale, 0.001f)
    }

    @Test
    fun `zoom halves scale with factor 0_5`() {
        // Given
        val state = TransformState(scale = 2.0f)

        // When
        val zoomed = state.zoom(factor = 0.5f, pivotX = 0f, pivotY = 0f)

        // Then
        assertEquals(1.0f, zoomed.scale, 0.001f)
    }

    @Test
    fun `zoom clamps to MAX_SCALE`() {
        // Given
        val state = TransformState(scale = 3.0f)

        // When - try to zoom beyond max
        val zoomed = state.zoom(factor = 2.0f, pivotX = 0f, pivotY = 0f)

        // Then
        assertEquals(TransformState.MAX_SCALE, zoomed.scale, 0.001f)
    }

    @Test
    fun `zoom clamps to MIN_SCALE`() {
        // Given
        val state = TransformState(scale = 0.5f)

        // When - try to zoom below min
        val zoomed = state.zoom(factor = 0.1f, pivotX = 0f, pivotY = 0f)

        // Then
        assertEquals(TransformState.MIN_SCALE, zoomed.scale, 0.001f)
    }

    @Test
    fun `zoom at limit returns same instance`() {
        // Given
        val state = TransformState(scale = TransformState.MAX_SCALE)

        // When - zoom at max
        val zoomed = state.zoom(factor = 2.0f, pivotX = 100f, pivotY = 100f)

        // Then - should return same instance (no change)
        assertSame(state, zoomed)
    }

    @Test
    fun `zoom preserves pivot point position`() {
        // Given
        val state = TransformState(scale = 1.0f, offsetX = 0f, offsetY = 0f)
        val pivotX = 500f  // Screen coordinates
        val pivotY = 300f

        // Find the content point that is visible at the pivot before zoom
        val (contentXBefore, contentYBefore) = state.screenToContent(pivotX, pivotY)

        // When - zoom 2x around pivot
        val zoomed = state.zoom(factor = 2.0f, pivotX = pivotX, pivotY = pivotY)

        // Then - the same content point should still appear at the pivot position
        // The content that was at the pivot should still be at the pivot after zoom
        val (screenX, screenY) = zoomed.contentToScreen(contentXBefore, contentYBefore)
        assertEquals(pivotX, screenX, 0.01f)
        assertEquals(pivotY, screenY, 0.01f)
    }

    @Test
    fun `zoom updates pivot coordinates`() {
        // Given
        val state = TransformState()
        val pivotX = 400f
        val pivotY = 200f

        // When
        val zoomed = state.zoom(factor = 1.5f, pivotX = pivotX, pivotY = pivotY)

        // Then
        assertEquals(pivotX, zoomed.pivotX, 0.001f)
        assertEquals(pivotY, zoomed.pivotY, 0.001f)
    }

    // ========================================================================
    // Pan Tests
    // ========================================================================

    @Test
    fun `pan adds delta to offset`() {
        // Given
        val state = TransformState(offsetX = 100f, offsetY = 50f)

        // When
        val panned = state.pan(deltaX = 25f, deltaY = 75f)

        // Then
        assertEquals(125f, panned.offsetX, 0.001f)
        assertEquals(125f, panned.offsetY, 0.001f)
    }

    @Test
    fun `pan with negative delta subtracts from offset`() {
        // Given
        val state = TransformState(offsetX = 100f, offsetY = 100f)

        // When
        val panned = state.pan(deltaX = -50f, deltaY = -30f)

        // Then
        assertEquals(50f, panned.offsetX, 0.001f)
        assertEquals(70f, panned.offsetY, 0.001f)
    }

    @Test
    fun `pan preserves scale`() {
        // Given
        val state = TransformState(scale = 2.5f)

        // When
        val panned = state.pan(deltaX = 100f, deltaY = 100f)

        // Then
        assertEquals(2.5f, panned.scale, 0.001f)
    }

    @Test
    fun `pan with zero delta returns equivalent state`() {
        // Given
        val state = TransformState(offsetX = 100f, offsetY = 50f)

        // When
        val panned = state.pan(deltaX = 0f, deltaY = 0f)

        // Then
        assertEquals(state.offsetX, panned.offsetX, 0.001f)
        assertEquals(state.offsetY, panned.offsetY, 0.001f)
    }

    // ========================================================================
    // Reset Tests
    // ========================================================================

    @Test
    fun `reset returns IDENTITY`() {
        // Given
        val state = TransformState(scale = 2.5f, offsetX = 500f, offsetY = 300f)

        // When
        val reset = state.reset()

        // Then
        assertEquals(TransformState.IDENTITY, reset)
    }

    // ========================================================================
    // Coordinate Transformation Tests
    // ========================================================================

    @Test
    fun `contentToScreen with identity returns same coordinates`() {
        // Given
        val state = TransformState.IDENTITY
        val contentX = 100f
        val contentY = 200f

        // When
        val (screenX, screenY) = state.contentToScreen(contentX, contentY)

        // Then
        assertEquals(contentX, screenX, 0.001f)
        assertEquals(contentY, screenY, 0.001f)
    }

    @Test
    fun `contentToScreen with zoom 2x scales coordinates`() {
        // Given
        val state = TransformState(scale = 2.0f, offsetX = 0f, offsetY = 0f)
        val contentX = 100f
        val contentY = 50f

        // When
        val (screenX, screenY) = state.contentToScreen(contentX, contentY)

        // Then - screen = (content - offset) * scale
        assertEquals(200f, screenX, 0.001f) // 100 * 2
        assertEquals(100f, screenY, 0.001f) // 50 * 2
    }

    @Test
    fun `contentToScreen with offset shifts coordinates`() {
        // Given
        val state = TransformState(scale = 1.0f, offsetX = 50f, offsetY = 25f)
        val contentX = 100f
        val contentY = 100f

        // When
        val (screenX, screenY) = state.contentToScreen(contentX, contentY)

        // Then - screen = (content - offset) * scale
        assertEquals(50f, screenX, 0.001f)  // (100 - 50) * 1
        assertEquals(75f, screenY, 0.001f)  // (100 - 25) * 1
    }

    @Test
    fun `contentToScreen with zoom and offset combined`() {
        // Given
        val state = TransformState(scale = 2.0f, offsetX = 50f, offsetY = 25f)
        val contentX = 100f
        val contentY = 100f

        // When
        val (screenX, screenY) = state.contentToScreen(contentX, contentY)

        // Then - screen = (content - offset) * scale
        assertEquals(100f, screenX, 0.001f) // (100 - 50) * 2
        assertEquals(150f, screenY, 0.001f) // (100 - 25) * 2
    }

    @Test
    fun `screenToContent with identity returns same coordinates`() {
        // Given
        val state = TransformState.IDENTITY
        val screenX = 100f
        val screenY = 200f

        // When
        val (contentX, contentY) = state.screenToContent(screenX, screenY)

        // Then
        assertEquals(screenX, contentX, 0.001f)
        assertEquals(screenY, contentY, 0.001f)
    }

    @Test
    fun `screenToContent with zoom 2x divides coordinates`() {
        // Given
        val state = TransformState(scale = 2.0f, offsetX = 0f, offsetY = 0f)
        val screenX = 200f
        val screenY = 100f

        // When
        val (contentX, contentY) = state.screenToContent(screenX, screenY)

        // Then - content = screen / scale + offset
        assertEquals(100f, contentX, 0.001f) // 200 / 2
        assertEquals(50f, contentY, 0.001f)  // 100 / 2
    }

    @Test
    fun `screenToContent is inverse of contentToScreen`() {
        // Given
        val state = TransformState(scale = 1.5f, offsetX = 100f, offsetY = 75f)
        val originalContentX = 250f
        val originalContentY = 180f

        // When - round-trip conversion
        val (screenX, screenY) = state.contentToScreen(originalContentX, originalContentY)
        val (resultContentX, resultContentY) = state.screenToContent(screenX, screenY)

        // Then
        assertEquals(originalContentX, resultContentX, 0.01f)
        assertEquals(originalContentY, resultContentY, 0.01f)
    }

    // ========================================================================
    // Constrain to Bounds Tests
    // ========================================================================

    @Test
    fun `constrainToBounds returns same state when within bounds`() {
        // Given
        val state = TransformState(scale = 1.0f, offsetX = 100f, offsetY = 50f)
        val contentWidth = 1000f
        val contentHeight = 800f
        val viewportWidth = 500f
        val viewportHeight = 400f

        // When
        val constrained = state.constrainToBounds(contentWidth, contentHeight, viewportWidth, viewportHeight)

        // Then - offsets within valid range (0 to content - visible)
        // visible = viewport / scale = 500, 400
        // max offset = content - visible = 500, 400
        // current offset (100, 50) is within range
        assertEquals(100f, constrained.offsetX, 0.001f)
        assertEquals(50f, constrained.offsetY, 0.001f)
    }

    @Test
    fun `constrainToBounds clamps negative offset to negative visibleSize`() {
        // Given
        val state = TransformState(scale = 1.0f, offsetX = -600f, offsetY = -500f)
        // visibleWidth = 500/1.0 = 500, visibleHeight = 400/1.0 = 400
        // minOffsetX = -500, minOffsetY = -400

        // When
        val constrained = state.constrainToBounds(1000f, 800f, 500f, 400f)

        // Then - clamped to -visibleSize (padding allows scrolling beyond content start)
        assertEquals(-500f, constrained.offsetX, 0.001f)
        assertEquals(-400f, constrained.offsetY, 0.001f)
    }

    @Test
    fun `constrainToBounds allows moderate negative offset within padding`() {
        // Given - offset within [-visibleSize, contentSize] range
        val state = TransformState(scale = 1.0f, offsetX = -100f, offsetY = -50f)
        // visibleWidth = 500/1.0 = 500, visibleHeight = 400/1.0 = 400
        // minOffsetX = -500, minOffsetY = -400
        // -100 and -50 are within allowed range

        // When
        val constrained = state.constrainToBounds(1000f, 800f, 500f, 400f)

        // Then - offset is within bounds, no clamping needed
        assertEquals(-100f, constrained.offsetX, 0.001f)
        assertEquals(-50f, constrained.offsetY, 0.001f)
    }

    @Test
    fun `constrainToBounds clamps excessive offset to contentSize`() {
        // Given
        val state = TransformState(scale = 1.0f, offsetX = 1200f, offsetY = 1000f)
        val contentWidth = 1000f
        val contentHeight = 800f
        val viewportWidth = 500f
        val viewportHeight = 400f
        // maxOffsetX = max(-visibleWidth, contentWidth) = max(-500, 1000) = 1000
        // maxOffsetY = max(-visibleHeight, contentHeight) = max(-400, 800) = 800

        // When
        val constrained = state.constrainToBounds(contentWidth, contentHeight, viewportWidth, viewportHeight)

        // Then - max offset = contentSize (padding allows scrolling content fully off-screen)
        assertEquals(1000f, constrained.offsetX, 0.001f) // contentWidth
        assertEquals(800f, constrained.offsetY, 0.001f)  // contentHeight
    }

    @Test
    fun `constrainToBounds with zoom adjusts for visible area`() {
        // Given - at 2x zoom, visible area is half of viewport
        val state = TransformState(scale = 2.0f, offsetX = 1100f, offsetY = 900f)
        val contentWidth = 1000f
        val contentHeight = 800f
        val viewportWidth = 500f
        val viewportHeight = 400f
        // visibleWidth = 500/2.0 = 250, visibleHeight = 400/2.0 = 200
        // minOffsetX = -250, maxOffsetX = max(-250, 1000) = 1000
        // minOffsetY = -200, maxOffsetY = max(-200, 800) = 800

        // When
        val constrained = state.constrainToBounds(contentWidth, contentHeight, viewportWidth, viewportHeight)

        // Then - max offset = contentSize (zoom affects visible area but not max offset limit)
        assertEquals(1000f, constrained.offsetX, 0.001f) // contentWidth
        assertEquals(800f, constrained.offsetY, 0.001f)   // contentHeight
    }

    // ========================================================================
    // isIdentity Tests
    // ========================================================================

    @Test
    fun `isIdentity returns true for default state`() {
        assertTrue(TransformState().isIdentity())
    }

    @Test
    fun `isIdentity returns false when scale is not 1`() {
        assertFalse(TransformState(scale = 2.0f).isIdentity())
    }

    @Test
    fun `isIdentity returns false when offsetX is not 0`() {
        assertFalse(TransformState(offsetX = 10f).isIdentity())
    }

    @Test
    fun `isIdentity returns false when offsetY is not 0`() {
        assertFalse(TransformState(offsetY = 10f).isIdentity())
    }

    // ========================================================================
    // Constants Tests
    // ========================================================================

    @Test
    fun `MIN_SCALE is 0_25`() {
        assertEquals(0.25f, TransformState.MIN_SCALE, 0.001f)
    }

    @Test
    fun `MAX_SCALE is 4_0`() {
        assertEquals(4.0f, TransformState.MAX_SCALE, 0.001f)
    }

    @Test
    fun `DEFAULT_SCALE is 1_0`() {
        assertEquals(1.0f, TransformState.DEFAULT_SCALE, 0.001f)
    }

    // ========================================================================
    // Data Class Tests
    // ========================================================================

    @Test
    fun `copy creates new instance with updated values`() {
        // Given
        val original = TransformState(scale = 1.5f, offsetX = 100f, offsetY = 50f)

        // When
        val copied = original.copy(scale = 2.0f)

        // Then
        assertEquals(2.0f, copied.scale, 0.001f)
        assertEquals(100f, copied.offsetX, 0.001f)
        assertEquals(50f, copied.offsetY, 0.001f)
        assertNotSame(original, copied)
    }

    @Test
    fun `equals returns true for same values`() {
        // Given
        val state1 = TransformState(scale = 1.5f, offsetX = 100f, offsetY = 50f)
        val state2 = TransformState(scale = 1.5f, offsetX = 100f, offsetY = 50f)

        // Then
        assertEquals(state1, state2)
    }

    @Test
    fun `hashCode is consistent for equal objects`() {
        // Given
        val state1 = TransformState(scale = 1.5f, offsetX = 100f, offsetY = 50f)
        val state2 = TransformState(scale = 1.5f, offsetX = 100f, offsetY = 50f)

        // Then
        assertEquals(state1.hashCode(), state2.hashCode())
    }
}
