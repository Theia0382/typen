package com.starpiece.docunote.presentation.rendering

import android.graphics.Rect
import android.graphics.RectF
import com.starpiece.docunote.domain.document.model.Document
import com.starpiece.docunote.domain.document.model.Paragraph
import com.starpiece.docunote.domain.layout.CoordinateSystem
import com.starpiece.docunote.domain.layout.TransformState
import com.starpiece.docunote.domain.layout.ViewportState
import com.starpiece.docunote.domain.layout.model.RectEMU
import com.starpiece.docunote.domain.layout.model.Rectangle2D
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Viewport Manager
 *
 * Responsibilities:
 * - Manage current viewport (screen area)
 * - Manage zoom/pan transform state (v1.1)
 * - Determine Paragraph visibility
 * - Query visible Paragraph list
 *
 * v1.1 Update (DOCUNOTE-101):
 * - Added TransformState management via StateFlow
 * - Added zoom(), pan(), resetTransform() methods
 * - Added boundary constraints (MIN_SCALE ~ MAX_SCALE, content bounds)
 * - Added captureViewportState() for ViewportState snapshot
 * - Updated isVisible() to consider transform
 *
 * MVP Phase 1:
 * - Simple Rect intersection check
 * - Sequential traversal (no spatial indexing)
 * - Fixed DPI (160)
 *
 * Phase 2+:
 * - Zoom level consideration
 * - Margin addition (render some area outside viewport)
 *
 * Phase 3 Optimization:
 * - R-Tree spatial indexing
 * - Binary search
 * - Real-time DPI change support
 *
 * Usage Example:
 * ```kotlin
 * val viewportManager = ViewportManager()
 * viewportManager.setViewport(Rect(0, 0, screenWidth, screenHeight))
 *
 * // Apply zoom (pinch gesture)
 * viewportManager.zoom(1.5f, pivotX = 500f, pivotY = 300f)
 *
 * // Apply pan (drag gesture)
 * viewportManager.pan(deltaX = 100f, deltaY = 50f)
 *
 * // Get visible paragraphs (considers transform)
 * val visibleParagraphs = viewportManager.getVisibleParagraphs(document, layoutEngine)
 *
 * // Capture viewport state for PositionCalculator
 * val viewportState = viewportManager.captureViewportState()
 * ```
 *
 * @see RenderingPipeline
 * @see TextRenderer
 * @see TransformState
 */
class ViewportManager {

    // Current screen area (pixel coordinates)
    private var currentViewport: Rect = Rect(0, 0, 0, 0)

    // Screen DPI (MVP: fixed, Phase 3: dynamic)
    private val dpi: Float = CoordinateSystem.DEFAULT_DPI

    // Transform state (v1.1: zoom/pan support)
    private val _transformState = MutableStateFlow(TransformState.IDENTITY)

    /**
     * Transform state as observable StateFlow
     *
     * Observe this to react to zoom/pan changes in the UI layer.
     *
     * Usage:
     * ```kotlin
     * viewportManager.transformState.collect { transform ->
     *     // Update canvas rendering with new transform
     *     canvas.scale(transform.scale, transform.scale)
     *     canvas.translate(-transform.offsetX, -transform.offsetY)
     * }
     * ```
     */
    val transformState: StateFlow<TransformState> = _transformState.asStateFlow()

    // Content bounds for boundary constraints (set by LayoutEngine)
    private var contentWidth: Float = 0f
    private var contentHeight: Float = 0f

    // DOCUNOTE-118: Scroll padding (extra scrollable space beyond content bounds)
    // Allows scrolling beyond the document edges for a more comfortable editing experience
    private var scrollPaddingLeft: Float = 0f
    private var scrollPaddingTop: Float = 0f
    private var scrollPaddingRight: Float = 0f
    private var scrollPaddingBottom: Float = 0f

    // ==============================
    // Viewport Management
    // ==============================

    /**
     * Set viewport
     *
     * Updates the screen area.
     * Typically called on scroll.
     *
     * @param viewport Screen area (pixel coordinates)
     */
    fun setViewport(viewport: Rect) {
        currentViewport = viewport
    }

    /**
     * Get current viewport
     *
     * @return Current screen area (pixel coordinates)
     */
    fun getViewport(): Rect = currentViewport

    /**
     * Set content bounds for boundary constraints
     *
     * Should be called when document layout changes.
     * Used by constrainTransform() to prevent panning beyond content.
     *
     * @param width Content width in pixels
     * @param height Content height in pixels
     */
    fun setContentBounds(width: Float, height: Float) {
        contentWidth = width
        contentHeight = height
    }

    /**
     * Get content bounds
     *
     * @return Pair of (width, height) in pixels
     */
    fun getContentBounds(): Pair<Float, Float> = Pair(contentWidth, contentHeight)

    /**
     * Set scroll padding (extra scrollable space beyond content bounds)
     *
     * DOCUNOTE-118: Allows scrolling beyond the document edges.
     * Typical usage: set padding to 1 page width/height for comfortable editing.
     *
     * @param left Extra scrollable space to the left of content (pixels)
     * @param top Extra scrollable space above content (pixels)
     * @param right Extra scrollable space to the right of content (pixels)
     * @param bottom Extra scrollable space below content (pixels)
     */
    fun setScrollPadding(left: Float, top: Float, right: Float, bottom: Float) {
        scrollPaddingLeft = left
        scrollPaddingTop = top
        scrollPaddingRight = right
        scrollPaddingBottom = bottom
    }

    // ==============================
    // Transform Management (v1.1)
    // ==============================

    /**
     * Update transform state directly
     *
     * Use this for batch updates or restoring saved state.
     * For user gestures, prefer zoom() and pan() methods.
     *
     * @param transform New transform state
     */
    fun updateTransform(transform: TransformState) {
        _transformState.value = constrainTransform(transform)
    }

    /**
     * Get current transform state (snapshot)
     *
     * @return Current TransformState
     */
    fun getCurrentTransform(): TransformState = _transformState.value

    /**
     * Apply zoom transformation
     *
     * Zooms around a pivot point (usually the center of the pinch gesture).
     * The pivot point remains stationary on screen during the zoom.
     *
     * Scale is constrained to [MIN_SCALE, MAX_SCALE] (0.25x ~ 4.0x).
     * Offset is constrained to keep content within bounds.
     *
     * @param factor Zoom factor (e.g., 1.5 = 150% of current zoom)
     * @param pivotX Zoom center X coordinate (screen pixels)
     * @param pivotY Zoom center Y coordinate (screen pixels)
     *
     * Usage:
     * ```kotlin
     * // Double the zoom, centered at (500, 300)
     * viewportManager.zoom(factor = 2.0f, pivotX = 500f, pivotY = 300f)
     * ```
     */
    fun zoom(factor: Float, pivotX: Float, pivotY: Float) {
        val current = _transformState.value
        val newTransform = current.zoom(factor, pivotX, pivotY)
        _transformState.value = constrainTransform(newTransform)
    }

    /**
     * Apply pan transformation
     *
     * Moves the content offset by the specified delta.
     * Positive delta moves the viewport (shows content that was to the left/top).
     *
     * Offset is constrained to keep content within bounds.
     *
     * @param deltaX X direction movement (content pixels)
     * @param deltaY Y direction movement (content pixels)
     *
     * Usage:
     * ```kotlin
     * // Pan right by 100 pixels, down by 50 pixels
     * viewportManager.pan(deltaX = 100f, deltaY = 50f)
     * ```
     */
    fun pan(deltaX: Float, deltaY: Float) {
        val current = _transformState.value
        val newTransform = current.pan(deltaX, deltaY)
        _transformState.value = constrainTransform(newTransform)
    }

    /**
     * Reset to identity transform
     *
     * Returns to default state (100% zoom, no offset).
     *
     * Usage:
     * ```kotlin
     * // Reset after user double-taps
     * viewportManager.resetTransform()
     * ```
     */
    fun resetTransform() {
        _transformState.value = TransformState.IDENTITY
    }

    /**
     * Constrain transform to valid bounds
     *
     * Ensures:
     * - Scale is within [MIN_SCALE, MAX_SCALE]
     * - Offset keeps content visible (doesn't pan beyond bounds)
     *
     * @param transform Transform to constrain
     * @return Constrained transform
     */
    private fun constrainTransform(transform: TransformState): TransformState {
        // Scale is already constrained by TransformState.zoom()
        // Here we constrain the offset to keep content within bounds

        if (contentWidth <= 0f || contentHeight <= 0f) {
            // No content bounds set, return as-is
            return transform
        }

        if (currentViewport.isEmpty) {
            // No viewport set, return as-is
            return transform
        }

        return transform.constrainToBounds(
            contentWidth = contentWidth,
            contentHeight = contentHeight,
            viewportWidth = currentViewport.width().toFloat(),
            viewportHeight = currentViewport.height().toFloat(),
            paddingLeft = scrollPaddingLeft,
            paddingTop = scrollPaddingTop,
            paddingRight = scrollPaddingRight,
            paddingBottom = scrollPaddingBottom
        )
    }

    // ==============================
    // ViewportState Capture (v1.1)
    // ==============================

    /**
     * Capture current viewport state
     *
     * Creates an immutable snapshot of the current viewport and transform.
     * Use this for passing to PositionCalculator methods.
     *
     * @return ViewportState snapshot
     * @throws IllegalStateException if viewport is empty
     *
     * Usage:
     * ```kotlin
     * val viewportState = viewportManager.captureViewportState()
     * val screenCoord = positionCalculator.documentToScreenPixelWithTransform(
     *     emuX, emuY, viewportState.toTransformState()
     * )
     * ```
     */
    fun captureViewportState(): ViewportState {
        check(!currentViewport.isEmpty) {
            "Cannot capture viewport state: viewport is empty"
        }

        val transform = _transformState.value
        return ViewportState(
            viewport = Rectangle2D.from(currentViewport),
            dpi = dpi,
            scale = transform.scale,
            offsetX = transform.offsetX,
            offsetY = transform.offsetY
        )
    }

    /**
     * Get the content area visible through the viewport
     *
     * Takes zoom and pan into account.
     * Returns the area in content space that is visible on screen.
     *
     * @return Rectangle2D representing visible content area
     *
     * Usage:
     * ```kotlin
     * val contentArea = viewportManager.getContentViewport()
     * // contentArea.left/top is the content offset
     * // contentArea.width/height is the visible size at current zoom
     * ```
     */
    fun getContentViewport(): Rectangle2D {
        val transform = _transformState.value
        val viewportWidth = currentViewport.width().toFloat()
        val viewportHeight = currentViewport.height().toFloat()

        val contentWidth = viewportWidth / transform.scale
        val contentHeight = viewportHeight / transform.scale

        return Rectangle2D(
            left = transform.offsetX,
            top = transform.offsetY,
            right = transform.offsetX + contentWidth,
            bottom = transform.offsetY + contentHeight
        )
    }

    /**
     * Get transformed viewport as RectF
     *
     * Returns the viewport in screen coordinates (same as currentViewport).
     * This is useful for Canvas clipping.
     *
     * @return RectF representing screen viewport
     */
    fun getTransformedViewport(): RectF {
        return RectF(
            currentViewport.left.toFloat(),
            currentViewport.top.toFloat(),
            currentViewport.right.toFloat(),
            currentViewport.bottom.toFloat()
        )
    }

    // ==============================
    // Visibility Check
    // ==============================

    /**
     * Check if a given area is visible on screen
     *
     * Determines if the given EMU coordinate area intersects with the current viewport.
     * Transform (zoom/pan) is taken into account.
     *
     * v1.1 Update:
     * - Added transform consideration (zoom/pan)
     * - Converts EMU -> Content Space -> Screen Space
     *
     * Algorithm:
     * 1. Convert EMU bounds to content pixels
     * 2. Apply transform to get screen coordinates
     * 3. Check intersection with viewport
     *
     * @param bounds EMU coordinate bounds
     * @return true if visible, false if outside viewport
     */
    fun isVisible(bounds: RectEMU): Boolean {
        // Empty bounds are invisible
        if (bounds.isEmpty()) {
            return false
        }

        // EMU -> Content pixel conversion
        val contentLeft = CoordinateSystem.emuToPixel(bounds.left, dpi)
        val contentTop = CoordinateSystem.emuToPixel(bounds.top, dpi)
        val contentRight = CoordinateSystem.emuToPixel(bounds.right, dpi)
        val contentBottom = CoordinateSystem.emuToPixel(bounds.bottom, dpi)

        // Apply transform (Content -> Screen)
        val transform = _transformState.value
        val (screenLeft, screenTop) = transform.contentToScreen(contentLeft, contentTop)
        val (screenRight, screenBottom) = transform.contentToScreen(contentRight, contentBottom)

        // Check intersection with viewport
        return currentViewport.intersects(
            screenLeft.toInt(),
            screenTop.toInt(),
            screenRight.toInt(),
            screenBottom.toInt()
        )
    }

    /**
     * Check if a given area is visible (without transform)
     *
     * Legacy method for backward compatibility.
     * Does not consider zoom/pan transform.
     *
     * @param bounds EMU coordinate bounds
     * @return true if visible without transform, false otherwise
     */
    fun isVisibleWithoutTransform(bounds: RectEMU): Boolean {
        // Empty bounds are invisible
        if (bounds.isEmpty()) {
            return false
        }

        // EMU -> Pixel conversion (no transform)
        val left = CoordinateSystem.emuToPixel(bounds.left, dpi)
        val top = CoordinateSystem.emuToPixel(bounds.top, dpi)
        val right = CoordinateSystem.emuToPixel(bounds.right, dpi)
        val bottom = CoordinateSystem.emuToPixel(bounds.bottom, dpi)

        val boundsPixel = RectF(left, top, right, bottom)

        // Check intersection with viewport
        return currentViewport.intersects(
            boundsPixel.left.toInt(),
            boundsPixel.top.toInt(),
            boundsPixel.right.toInt(),
            boundsPixel.bottom.toInt()
        )
    }

    // ==============================
    // Paragraph Visibility
    // ==============================

    /**
     * Get list of visible Paragraphs
     *
     * Finds all Paragraphs visible on screen (considering transform).
     * Used by RenderingPipeline to determine which Paragraphs to render.
     *
     * v1.1 Update:
     * - Uses isVisible() which now considers transform
     *
     * @param document Target document
     * @param getParagraphBounds Function to get Paragraph bounds (LayoutEngine)
     * @return List of visible Paragraphs
     *
     * Note:
     * - Paragraphs with empty bounds are skipped
     * - Return order matches document order (Section -> Paragraph)
     */
    fun getVisibleParagraphs(
        document: Document,
        getParagraphBounds: (Paragraph) -> RectEMU
    ): List<Paragraph> {
        val visibleParagraphs = mutableListOf<Paragraph>()

        // Traverse all Sections
        for (section in document.sections) {
            // Traverse all Paragraphs in Section
            for (paragraph in section.paragraphs) {
                // Get Paragraph bounds
                val bounds = getParagraphBounds(paragraph)

                // Skip if layout not calculated
                if (bounds.isEmpty()) {
                    continue
                }

                // Check visibility (considers transform)
                if (isVisible(bounds)) {
                    visibleParagraphs.add(paragraph)
                }
            }
        }

        return visibleParagraphs
    }

    // ==============================
    // Utility Methods
    // ==============================

    /**
     * Get viewport size
     *
     * @return Pair of (width, height) in pixels
     */
    fun getViewportSize(): Pair<Int, Int> {
        return Pair(currentViewport.width(), currentViewport.height())
    }

    /**
     * Get current DPI
     *
     * @return DPI value
     */
    fun getDpi(): Float = dpi

    /**
     * Check if viewport is empty
     *
     * @return true if empty, false otherwise
     */
    fun isEmpty(): Boolean {
        return currentViewport.isEmpty
    }

    /**
     * Check if any transform is applied
     *
     * @return true if scale != 1.0 or any offset != 0
     */
    fun hasTransform(): Boolean {
        return !_transformState.value.isIdentity()
    }

    /**
     * Reset viewport and transform
     *
     * Resets viewport to (0, 0, 0, 0) and transform to identity.
     *
     * Use cases:
     * - Activity pause
     * - Document close
     */
    fun reset() {
        currentViewport = Rect(0, 0, 0, 0)
        _transformState.value = TransformState.IDENTITY
        contentWidth = 0f
        contentHeight = 0f
        scrollPaddingLeft = 0f
        scrollPaddingTop = 0f
        scrollPaddingRight = 0f
        scrollPaddingBottom = 0f
    }

    /**
     * Reset viewport only (keep transform)
     *
     * Legacy method for backward compatibility.
     */
    fun resetViewport() {
        currentViewport = Rect(0, 0, 0, 0)
    }
}

/**
 * Viewport 확장 함수 (Phase 2+)
 *
 * Viewport에 마진을 추가하여 확장합니다.
 * 스크롤 시 미리 주변 영역을 렌더링하여 부드러운 UX 제공합니다.
 *
 * @param margin 마진 크기 (픽셀)
 * @return 확장된 Viewport
 */
fun Rect.expand(margin: Int): Rect {
    return Rect(
        left - margin,
        top - margin,
        right + margin,
        bottom + margin
    )
}
