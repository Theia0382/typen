package com.starpiece.docunote.domain.layout

import com.starpiece.docunote.domain.layout.model.Rectangle2D

/**
 * Viewport State Snapshot (Immutable)
 *
 * Introduced for stateless transformation in PositionCalculator.
 * Captures the exact viewport state at call time for consistent calculations.
 *
 * v1.1 Update (DOCUNOTE-101):
 * - Added scale, offsetX, offsetY for zoom/pan support
 * - Added getContentViewport() for calculating visible content area
 * - Added toTransformState() for integration with TransformState
 *
 * Clean Architecture Principles:
 * - Uses Rectangle2D instead of android.graphics.Rect
 * - Domain Layer is platform-independent
 * - Rectangle2D is immutable (no defensive copying needed)
 *
 * Coordinate Spaces:
 * ```
 * Screen Space (viewport coordinates)
 *     |
 *     | scale, offset applied
 *     v
 * Content Space (document pixels before EMU conversion)
 * ```
 *
 * Backward Compatibility:
 * - New parameters have default values matching pre-v1.1 behavior
 * - scale = 1.0f (no zoom)
 * - offsetX/offsetY = 0f (no pan)
 *
 * @property viewport Visible area (pixel coordinates, Float-based)
 * @property dpi Screen DPI
 * @property scale Zoom level (0.25 ~ 4.0, default 1.0) - v1.1
 * @property offsetX Content offset X (pixels) - v1.1
 * @property offsetY Content offset Y (pixels) - v1.1
 * @property capturedAt Capture timestamp (for debugging)
 *
 * @see TransformState
 * @see com.starpiece.docunote.domain.layout.PositionCalculator
 */
data class ViewportState(
    val viewport: Rectangle2D,
    val dpi: Float,
    val scale: Float = TransformState.DEFAULT_SCALE,
    val offsetX: Float = 0f,
    val offsetY: Float = 0f,
    val capturedAt: Long = System.currentTimeMillis()
) {
    init {
        require(dpi > 0) { "DPI must be positive: $dpi" }
        require(!viewport.isEmpty()) { "Viewport must not be empty" }
        require(scale in TransformState.MIN_SCALE..TransformState.MAX_SCALE) {
            "Scale must be between ${TransformState.MIN_SCALE} and ${TransformState.MAX_SCALE}: $scale"
        }
    }

    /**
     * Get the visible content area in content space
     *
     * Calculates the content area visible through the viewport,
     * taking zoom and pan into account.
     *
     * Formula:
     * - contentWidth = viewportWidth / scale
     * - contentHeight = viewportHeight / scale
     * - content area starts at (offsetX, offsetY)
     *
     * @return Rectangle2D representing visible content area
     *
     * Usage:
     * ```kotlin
     * val viewportState = ViewportState(viewport, dpi, scale = 2.0f, offsetX = 100f, offsetY = 50f)
     * val contentArea = viewportState.getContentViewport()
     * // contentArea shows the area in content space that is visible on screen
     * ```
     */
    fun getContentViewport(): Rectangle2D {
        val contentWidth = viewport.width / scale
        val contentHeight = viewport.height / scale
        return Rectangle2D(
            left = offsetX,
            top = offsetY,
            right = offsetX + contentWidth,
            bottom = offsetY + contentHeight
        )
    }

    /**
     * Convert to TransformState
     *
     * Creates a TransformState instance from the viewport's transform properties.
     * Useful for passing transform data to PositionCalculator methods.
     *
     * @return TransformState with matching scale and offset values
     *
     * Usage:
     * ```kotlin
     * val transformState = viewportState.toTransformState()
     * val screenCoord = positionCalculator.documentToScreenPixel(emuX, emuY, transformState)
     * ```
     */
    fun toTransformState(): TransformState {
        return TransformState(
            scale = scale,
            offsetX = offsetX,
            offsetY = offsetY
        )
    }

    /**
     * Create a new ViewportState with updated transform
     *
     * Convenience method for applying transform changes from user gestures.
     *
     * @param transformState New transform state to apply
     * @return New ViewportState with updated transform values
     */
    fun withTransform(transformState: TransformState): ViewportState {
        return copy(
            scale = transformState.scale,
            offsetX = transformState.offsetX,
            offsetY = transformState.offsetY,
            capturedAt = System.currentTimeMillis()
        )
    }

    /**
     * Check if this viewport has any zoom or pan applied
     *
     * @return true if scale != 1.0 or any offset != 0
     */
    fun hasTransform(): Boolean {
        return scale != TransformState.DEFAULT_SCALE || offsetX != 0f || offsetY != 0f
    }
}
