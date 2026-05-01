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

    companion object {
        /**
         * Dummy viewport 너비 (EMU) — 10 inch placeholder
         *
         * `CoordinateSystem.EMU_PER_INCH * 10 = 914,400 * 10 = 9,144,000` 을 미러링.
         * compile-time const 제약상 직접 산술이 불가하여 literal 로 표현하되, KDoc 에
         * 산출 공식을 명시하여 SSoT 추적성을 확보한다.
         */
        private const val DUMMY_VIEWPORT_WIDTH_EMU: Float = 9_144_000f      // 10 inch
        /**
         * Dummy viewport 높이 (EMU) — 15 inch placeholder
         *
         * `CoordinateSystem.EMU_PER_INCH * 15 = 914,400 * 15 = 13,716,000` 을 미러링.
         */
        private const val DUMMY_VIEWPORT_HEIGHT_EMU: Float = 13_716_000f    // 15 inch

        /**
         * `hitTest()` 등 viewport rect 미사용 메서드 호출 시 placeholder ViewportState
         *
         * # 도입 배경 (DOCUNOTE-146 Stage 5, D6)
         *
         * 이전에는 `EditorCanvas.kt` 에서 `Rectangle2D(0f, 0f, 9144000f, 13716000f)` 를
         * 직접 생성하여 dummy ViewportState 를 만들었으나, 매직 넘버 (10 × 15 inch EMU)
         * 의 의도가 명확하지 않았다. 본 헬퍼는 의도를 명시 ("hitTest placeholder") 하고
         * 재사용 가능한 dummy ViewportState 를 제공한다.
         *
         * # 의미
         *
         * - viewport: 10 inch × 15 inch EMU placeholder
         *   ([com.starpiece.docunote.domain.layout.PositionCalculator.hitTest] 가 viewport rect 를 사용하지 않으므로
         *   비어있지 않은 임의 사각형이면 OK — `init` 검증 통과 목적)
         * - dpi: 호출자가 명시 (보통 `PositionCalculator.getDPI()` 결과)
         *
         * # 사용 예
         *
         * ```kotlin
         * val viewportState = ViewportState.dummy(positionCalculator.getDPI())
         * val result = positionCalculator.hitTest(touchX, touchY, viewportState)
         * ```
         *
         * # 정책 (단일 변경점)
         *
         * 본 헬퍼는 `hitTest` 의 viewport 인자가 의미적으로 미사용일 때만 사용한다.
         * 실제 viewport 가 필요한 경우 (예: 렌더링 / 가시 영역 판정) 정상 ViewportState 생성 필수.
         * placeholder 차원 변경은 본 companion 단일 위치만 수정하면 된다.
         *
         * @param dpi 화면 DPI (기본값: [DpiConstants.DEFAULT_DENSITY_DPI])
         * @return 10 × 15 inch EMU placeholder viewport + 명시된 DPI 의 ViewportState
         *
         * @see com.starpiece.docunote.domain.layout.DpiConstants.DEFAULT_DENSITY_DPI
         * @see com.starpiece.docunote.domain.layout.CoordinateSystem.EMU_PER_INCH
         */
        fun dummy(dpi: Float = DpiConstants.DEFAULT_DENSITY_DPI): ViewportState = ViewportState(
            viewport = Rectangle2D(
                left = 0f,
                top = 0f,
                right = DUMMY_VIEWPORT_WIDTH_EMU,
                bottom = DUMMY_VIEWPORT_HEIGHT_EMU
            ),
            dpi = dpi
        )
    }
}
