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
 * Coordinate System (from HLD v1.1, Iter 17 transformOrigin pivot 정합):
 * ```
 * Screen Space (screen coordinates)
 *     |
 *     | Reverse Transform:
 *     |   contentX = (screenX - transformOriginX * (1 - scale)) / scale + offsetX
 *     v
 * Content Space (content coordinates)
 *     |
 *     | DPI conversion: pixel * (EMU_PER_INCH / dpi)
 *     v
 * Document Space (EMU coordinates)
 * ```
 *
 * Transform Formulas (Iter 17 정합 — graphicsLayer transformOrigin pivot 반영):
 * - Content -> Screen: screenX = (contentX - offsetX) * scale
 * - Screen -> Content: contentX = (screenX - transformOriginX * (1 - scale)) / scale + offsetX
 *   (transformOriginX = 0 default → Pre-144 정합 자연 흡수)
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
     * **Iteration 17 Stage 1** (DOCUNOTE-158): transformOrigin pivot inverse 정합.
     *
     * ## Root Cause: RC-ORIGIN-PIVOT-IGNORED
     *
     * 기존 본문 (`screenX / scale + offsetX`)은 Compose `graphicsLayer`의
     * `transformOrigin` pivot 영향을 inverse에서 미반영했음. graphicsLayer는
     * forward transform을 다음과 같이 적용:
     *
     * ```
     * screen = (content - offset) * scale + transformOrigin * (1 - scale)
     * ```
     *
     * 정확한 inverse는:
     * ```
     * content = (screen - transformOrigin * (1 - scale)) / scale + offset
     * ```
     *
     * ## 수학 검증 (Round-trip)
     *
     * `content -> screen -> content` 항상 동일 값 산출:
     * ```
     * content
     *   -> screen = (content - offset) * scale + transformOrigin * (1 - scale)
     *   -> ((screen - transformOrigin * (1 - scale)) / scale) + offset
     *   = (((content - offset) * scale + transformOrigin * (1 - scale)) - transformOrigin * (1 - scale)) / scale + offset
     *   = ((content - offset) * scale) / scale + offset
     *   = (content - offset) + offset
     *   = content  ✅
     * ```
     *
     * ## Pre-144 정합 (Backward Compatibility)
     *
     * `transformOriginX = 0f`, `transformOriginY = 0f` default 값 사용 시:
     * ```
     * content = (screen - 0 * (1 - scale)) / scale + offset
     *         = screen / scale + offset    (Pre-144 본문과 동일)
     * ```
     *
     * → DOCUNOTE-144 이전 호출 site는 자연 흡수 (LSP 보장).
     *
     * @param screenX Screen X coordinate (pixels)
     * @param screenY Screen Y coordinate (pixels)
     * @param transformOriginX graphicsLayer transformOrigin X pivot in screen pixels
     *                         (기본 0f — Pre-144 정합 backward compat).
     * @param transformOriginY graphicsLayer transformOrigin Y pivot in screen pixels
     *                         (기본 0f — Pre-144 정합 backward compat).
     * @return Pair of content coordinates (contentX, contentY)
     */
    fun screenToContent(
        screenX: Float,
        screenY: Float,
        transformOriginX: Float = 0f,
        transformOriginY: Float = 0f
    ): Pair<Float, Float> {
        // RC-ORIGIN-PIVOT-IGNORED 정확한 inverse:
        // content = (screen - transformOrigin * (1 - scale)) / scale + offset
        val contentX = (screenX - transformOriginX * (1 - scale)) / scale + offsetX
        val contentY = (screenY - transformOriginY * (1 - scale)) / scale + offsetY
        return Pair(contentX, contentY)
    }

    /**
     * Constrain offset to keep content within bounds
     *
     * Prevents panning beyond the document boundaries.
     * Padding allows extra scrollable space beyond the content area.
     *
     * DOCUNOTE-118: 뷰포트 크기만큼의 패딩을 자동 적용하여 문서를 캔버스 끝까지 스크롤 가능.
     * 페이지를 화면 어느 쪽 끝으로든 밀어낼 수 있도록 visibleWidth/visibleHeight를 패딩으로 사용.
     *
     * @param contentWidth Total content width (pixels)
     * @param contentHeight Total content height (pixels)
     * @param viewportWidth Viewport width (pixels)
     * @param viewportHeight Viewport height (pixels)
     * @return New TransformState with constrained offset
     */
    fun constrainToBounds(
        contentWidth: Float,
        contentHeight: Float,
        viewportWidth: Float,
        viewportHeight: Float
    ): TransformState {
        // Calculate visible content size at current scale
        val visibleWidth = viewportWidth / scale
        val visibleHeight = viewportHeight / scale

        // 뷰포트 크기를 패딩으로 사용: 페이지를 캔버스 끝까지 밀 수 있음
        val minOffsetX = -visibleWidth
        val maxOffsetX = maxOf(-visibleWidth, contentWidth)
        val minOffsetY = -visibleHeight
        val maxOffsetY = maxOf(-visibleHeight, contentHeight)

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
