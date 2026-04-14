package com.starpiece.docunote.domain.layout

/**
 * Zoom/Pan Transform State (Immutable)
 *
 * Single Source of Truth (SSoT) for all coordinate transformations.
 * This class manages the zoom level and pan offset for document viewing.
 *
 * Design Principles:
 * - Immutable: All state changes return new instances
 * - Validated: Scale is constrained to [MIN_SCALE, MAX_SCALE]
 * - Testable: Pure functions for transform calculations
 *
 * Coordinate System (from HLD v1.1):
 * ```
 * Screen Space (screen coordinates)
 *     |
 *     | Reverse Transform: screenX/scale + offsetX
 *     v
 * Content Space (content coordinates)
 *     |
 *     | DPI conversion: pixel * (EMU_PER_INCH / dpi)
 *     v
 * Document Space (EMU coordinates)
 * ```
 *
 * Transform Formulas:
 * - Content -> Screen: screenX = (contentX - offsetX) * scale
 * - Screen -> Content: contentX = screenX / scale + offsetX
 *
 * Usage Example:
 * ```kotlin
 * // Create initial state
 * var transform = TransformState.IDENTITY
 *
 * // Apply zoom (pinch gesture)
 * transform = transform.zoom(factor = 1.5f, pivotX = 500f, pivotY = 300f)
 *
 * // Apply pan (drag gesture)
 * transform = transform.pan(deltaX = 100f, deltaY = 50f)
 *
 * // Reset to default
 * transform = transform.reset()
 * ```
 *
 * @property scale Zoom level (0.25 = 25%, 1.0 = 100%, 4.0 = 400%)
 * @property offsetX Content offset X (pixels, pan position)
 * @property offsetY Content offset Y (pixels, pan position)
 * @property pivotX Last zoom pivot point X (screen coordinates)
 * @property pivotY Last zoom pivot point Y (screen coordinates)
 *
 * @see ViewportState
 * @see com.starpiece.docunote.domain.layout.PositionCalculator
 */
data class TransformState(
    val scale: Float = DEFAULT_SCALE,
    val offsetX: Float = 0f,
    val offsetY: Float = 0f,
    val pivotX: Float = 0f,
    val pivotY: Float = 0f
) {
    companion object {
        /**
         * Identity transform (no zoom, no pan)
         *
         * Use this as the initial state or to reset transforms.
         */
        val IDENTITY = TransformState()

        /**
         * Minimum allowed scale (25% zoom)
         *
         * Prevents content from becoming too small to read.
         */
        const val MIN_SCALE = 0.25f

        /**
         * Maximum allowed scale (400% zoom)
         *
         * Prevents excessive zoom that degrades performance.
         */
        const val MAX_SCALE = 4.0f

        /**
         * Default scale (100% zoom, no magnification)
         */
        const val DEFAULT_SCALE = 1.0f
    }

    init {
        require(scale in MIN_SCALE..MAX_SCALE) {
            "Scale must be between $MIN_SCALE and $MAX_SCALE, but was: $scale"
        }
    }

    /**
     * Apply zoom transformation
     *
     * Zooms around a pivot point (usually the center of the pinch gesture).
     * The pivot point remains stationary on screen during the zoom.
     *
     * Algorithm:
     * 1. Calculate new scale (clamped to [MIN_SCALE, MAX_SCALE])
     * 2. Find the content point currently visible at the pivot
     * 3. Adjust offset so that content point still appears at the pivot after zoom
     *
     * Mathematical derivation:
     * - Content at pivot before zoom: C = pivot / oldScale + oldOffset
     * - For C to appear at pivot after zoom: pivot = (C - newOffset) * newScale
     * - Solving for newOffset: newOffset = oldOffset + pivot * (1/oldScale - 1/newScale)
     *
     * @param factor Zoom factor (e.g., 1.5 = 150% of current zoom)
     * @param pivotX Zoom center X coordinate (screen pixels)
     * @param pivotY Zoom center Y coordinate (screen pixels)
     * @return New TransformState with updated zoom
     *
     * Usage:
     * ```kotlin
     * // Double the zoom, centered at (500, 300)
     * val zoomed = state.zoom(factor = 2.0f, pivotX = 500f, pivotY = 300f)
     * ```
     */
    fun zoom(factor: Float, pivotX: Float, pivotY: Float): TransformState {
        // Calculate new scale, clamped to valid range
        val newScale = (scale * factor).coerceIn(MIN_SCALE, MAX_SCALE)

        // If scale didn't change (at limit), return unchanged state
        if (newScale == scale) {
            return this
        }

        // Adjust offset to keep pivot point fixed on screen
        // Formula: newOffset = oldOffset + pivot * (newScale - oldScale) / (oldScale * newScale)
        // This ensures the content point at the pivot stays at the same screen position
        val deltaScale = newScale - scale
        val scaleFactor = deltaScale / (scale * newScale)
        val newOffsetX = offsetX + pivotX * scaleFactor
        val newOffsetY = offsetY + pivotY * scaleFactor

        return copy(
            scale = newScale,
            offsetX = newOffsetX,
            offsetY = newOffsetY,
            pivotX = pivotX,
            pivotY = pivotY
        )
    }

    /**
     * Apply pan transformation
     *
     * Moves the content offset by the specified delta.
     * Positive delta moves the viewport (shows content that was to the left/top).
     *
     * @param deltaX X direction movement (content pixels)
     * @param deltaY Y direction movement (content pixels)
     * @return New TransformState with updated offset
     *
     * Usage:
     * ```kotlin
     * // Pan right by 100 pixels, down by 50 pixels
     * val panned = state.pan(deltaX = 100f, deltaY = 50f)
     * ```
     */
    fun pan(deltaX: Float, deltaY: Float): TransformState {
        return copy(
            offsetX = offsetX + deltaX,
            offsetY = offsetY + deltaY
        )
    }

    /**
     * Reset to identity transform
     *
     * Returns the default state (100% zoom, no offset).
     *
     * @return TransformState.IDENTITY
     */
    fun reset(): TransformState = IDENTITY

    /**
     * Check if this is the identity transform
     *
     * @return true if scale is 1.0 and both offsets are 0
     */
    fun isIdentity(): Boolean {
        return scale == DEFAULT_SCALE && offsetX == 0f && offsetY == 0f
    }

    /**
     * Apply transform to content coordinates -> screen coordinates
     *
     * Formula: screenCoord = (contentCoord - offset) * scale
     *
     * @param contentX Content X coordinate (pixels)
     * @param contentY Content Y coordinate (pixels)
     * @return Pair of screen coordinates (screenX, screenY)
     */
    fun contentToScreen(contentX: Float, contentY: Float): Pair<Float, Float> {
        val screenX = (contentX - offsetX) * scale
        val screenY = (contentY - offsetY) * scale
        return Pair(screenX, screenY)
    }

    /**
     * Reverse transform: screen coordinates -> content coordinates
     *
     * Formula: contentCoord = screenCoord / scale + offset
     *
     * @param screenX Screen X coordinate (pixels)
     * @param screenY Screen Y coordinate (pixels)
     * @return Pair of content coordinates (contentX, contentY)
     */
    fun screenToContent(screenX: Float, screenY: Float): Pair<Float, Float> {
        val contentX = screenX / scale + offsetX
        val contentY = screenY / scale + offsetY
        return Pair(contentX, contentY)
    }

    /**
     * Constrain offset to keep content within bounds
     *
     * Prevents panning beyond the document boundaries.
     * Padding allows extra scrollable space beyond the content area.
     *
     * DOCUNOTE-118: Added padding parameters to allow scrolling beyond document edges.
     * This provides extra space (e.g., 1 page width/height) around the document
     * for a more comfortable editing experience.
     *
     * @param contentWidth Total content width (pixels)
     * @param contentHeight Total content height (pixels)
     * @param viewportWidth Viewport width (pixels)
     * @param viewportHeight Viewport height (pixels)
     * @param paddingLeft Extra scrollable space to the left of content (pixels, default 0)
     * @param paddingTop Extra scrollable space above content (pixels, default 0)
     * @param paddingRight Extra scrollable space to the right of content (pixels, default 0)
     * @param paddingBottom Extra scrollable space below content (pixels, default 0)
     * @return New TransformState with constrained offset
     */
    fun constrainToBounds(
        contentWidth: Float,
        contentHeight: Float,
        viewportWidth: Float,
        viewportHeight: Float,
        paddingLeft: Float = 0f,
        paddingTop: Float = 0f,
        paddingRight: Float = 0f,
        paddingBottom: Float = 0f
    ): TransformState {
        // Calculate visible content size at current scale
        val visibleWidth = viewportWidth / scale
        val visibleHeight = viewportHeight / scale

        // Calculate valid offset ranges with padding
        // Negative padding allows scrolling before the content origin
        val minOffsetX = -paddingLeft
        val maxOffsetX = maxOf(-paddingLeft, contentWidth + paddingRight - visibleWidth)
        val minOffsetY = -paddingTop
        val maxOffsetY = maxOf(-paddingTop, contentHeight + paddingBottom - visibleHeight)

        // Constrain offsets
        val constrainedOffsetX = offsetX.coerceIn(minOffsetX, maxOffsetX)
        val constrainedOffsetY = offsetY.coerceIn(minOffsetY, maxOffsetY)

        // Return new state if changed
        return if (constrainedOffsetX != offsetX || constrainedOffsetY != offsetY) {
            copy(offsetX = constrainedOffsetX, offsetY = constrainedOffsetY)
        } else {
            this
        }
    }
}
