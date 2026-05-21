package com.starpiece.docunote.presentation.rendering

import android.graphics.Rect
import android.graphics.RectF
import androidx.compose.ui.unit.IntSize
import com.starpiece.docunote.domain.document.model.Document
import com.starpiece.docunote.domain.document.model.Page
import com.starpiece.docunote.domain.document.model.PageId
import com.starpiece.docunote.domain.document.model.Paragraph
import com.starpiece.docunote.domain.document.model.PermanentPage
import com.starpiece.docunote.domain.layout.CoordinateSystem
import com.starpiece.docunote.domain.layout.TransformState
import com.starpiece.docunote.domain.layout.ViewportState
import com.starpiece.docunote.domain.layout.model.PointEMU
import com.starpiece.docunote.domain.layout.model.RectEMU
import com.starpiece.docunote.domain.layout.model.Rectangle2D
import com.starpiece.docunote.presentation.layout.toRectangle2D
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlin.math.max
import kotlin.math.min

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
 * # DOCUNOTE-158 Iteration 8 Stage 3 — page scroll SSoT 갱신 (KDoc only)
 *
 * Iteration 8 Stage 1 의 [androidx.compose.foundation.verticalScroll] 폐기
 * (Code `aff8059`) 로 page scroll 의 SSoT 가 변경되었다:
 *
 * - **이전 (Iteration 1 ~ 7)**: `scrollState.value.toFloat()` —
 *   [androidx.compose.foundation.rememberScrollState] 기반 verticalScroll modifier 가
 *   viewport content space top Y 의 source.
 * - **이후 (Iteration 8 Stage 1)**: [TransformState.offsetY] — TransformState 단일 path
 *   가 viewport content space top Y 의 SSoT (Pre-144 `dced842` 정합 회복).
 *
 * scrollable 경쟁 path 를 0 으로 줄여 Stylus event 의 verticalScroll 흡수 차단 (F2 + F7
 * root cause 차단 — Iteration 8 Investigation §4 + §5).
 *
 * Stage 1 변경 영역은 [com.starpiece.docunote.presentation.compose.screens.EditorCanvas]
 * 에 한정되며, 본 [ViewportManager] 본문 코드는 변경 0 — [getPageViewports] 의 시그니처는
 * 보존되고 결선 source 만 갱신 (`scrollOffsetY = transformState.offsetY`). Stage 3 영역
 * (본 KDoc 갱신) 은 호출자 결선 정합을 명시하는 정합 문서화에 한정된다.
 *
 * # Stage 2 정합 (KDoc only)
 *
 * Iteration 8 Stage 2 (Code `5324256`) 는 InkInputLayer 의 Initial pass 결선 폐기 +
 * default Main pass 원복 — 본 [ViewportManager] 본문 코드 변경 0. 본 클래스는 stylus
 * event path 와 무관하다 (input handler 책임은 InkInputLayer).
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
            viewportHeight = currentViewport.height().toFloat()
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
            viewport = currentViewport.toRectangle2D(),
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
        // NOTE: RectEMU.left/top/right/bottom(Long) → emuToPixel(Int) 호환을 위한 .toInt() 임시 변환 (Stage 2 영역에서 자연 해소).
        val contentLeft = CoordinateSystem.emuToPixel(bounds.left.toInt(), dpi)
        val contentTop = CoordinateSystem.emuToPixel(bounds.top.toInt(), dpi)
        val contentRight = CoordinateSystem.emuToPixel(bounds.right.toInt(), dpi)
        val contentBottom = CoordinateSystem.emuToPixel(bounds.bottom.toInt(), dpi)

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
        // NOTE: RectEMU.left/top/right/bottom(Long) → emuToPixel(Int) 호환을 위한 .toInt() 임시 변환 (Stage 2 영역에서 자연 해소).
        val left = CoordinateSystem.emuToPixel(bounds.left.toInt(), dpi)
        val top = CoordinateSystem.emuToPixel(bounds.top.toInt(), dpi)
        val right = CoordinateSystem.emuToPixel(bounds.right.toInt(), dpi)
        val bottom = CoordinateSystem.emuToPixel(bounds.bottom.toInt(), dpi)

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
        // DOCUNOTE-158 Stage 5 (UDQ-10 = A): v2 Page-First Domain Model 정합.
        //
        // # v1 → v2 변경
        //
        // | 항목 | v1 | v2 |
        // |------|----|----|
        // | Document 자식 | `document.sections` (Section 다형) | `document.pages` (PermanentPage / EphemeralPage sealed) |
        // | Paragraph owner | Section.paragraphs | PermanentPage.flow.paragraphs |
        // | EphemeralPage 처리 | (해당 없음) | viewport 페이지 — 자기 흐름 없음 (부모 PermanentPage flow 의 슬라이스), 본 순회는 *PermanentPage 만* 처리하여 paragraph 중복 방지 |
        //
        // # 본 순회 정책
        //
        // PermanentPage 만 순회하여 `flow.paragraphs` 의 paragraph 들을 visibility 검사
        // 합니다. EphemeralPage 는 부모 PermanentPage flow 의 일부 (FlowRange) 슬라이스를
        // 가리키는 *viewport-only* 표현이므로, 본 순회에서 paragraph 를 중복 방문하지
        // 않도록 의도적으로 skip 합니다 (Investigation §9.5 / spec v0.2 §3.2).
        val visibleParagraphs = mutableListOf<Paragraph>()

        // Traverse all PermanentPages (EphemeralPage 는 부모 PermanentPage flow slice 이므로 skip)
        for (page in document.pages) {
            if (page !is PermanentPage) continue

            // Traverse all Paragraphs in PermanentPage's TextFlow
            for (paragraph in page.flow.paragraphs) {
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
    // Page-First Viewport Resolution (DOCUNOTE-158 Iteration 2 Stage 2)
    // ==============================

    /**
     * 가시 영역 안 [Page] 들을 page-local clip rect 와 함께 산출한다 (UDQ-1 = B 결선).
     *
     * # 책임 (DOCUNOTE-158 Iteration 2 Stage 2 — UDQ-1 = B + V2-4 = A — sibling 보존)
     *
     * 본 메서드는 [Document.pages] 를 평탄 (flat) sequence 로 순회하며 cumulative top Y
     * (페이지 간 vertical advance) 를 누적한다. 각 [Page] 의 높이는
     * `pageSettings.pageSize.heightEmu / EMU_PER_INCH * dpi` 로 산출한다 (content pixel
     * 단위). [scrollOffsetY] 와 [viewportSize.height] 로 정의되는 viewport content range
     * 와 각 페이지의 cumulative content range 의 교차를 계산하여:
     *
     * 1. **viewport 외 page** → 결과 list 미포함 (page-level culling).
     * 2. **viewport 안 page** → [PageViewport] 생성 — page-local clip rect ([RectEMU]) 는
     *    viewport ∩ page 영역을 page-local origin (page 좌상단 = (0, 0)) 으로 평행 이동하여
     *    EMU 좌표계로 환산한다. clip rect 는 sub-renderer 의 element-level culling 정밀도
     *    위임 근거다.
     *
     * # 좌표 계약 (content space ↔ page-local space)
     *
     * - **viewport range (content space)**: `[scrollOffsetY, scrollOffsetY + viewportSize.height]`
     * - **page range (content space)**: `[pageTop, pageTop + pageHeight]` (cumulative)
     * - **intersection (content space)**: `[max(viewportTop, pageTop), min(viewportBottom, pageBottom)]`
     * - **page-local clip (page-local space)**: intersection 을 page top 만큼 평행 이동
     * - **EMU 변환**: page-local pixel 좌표 → [CoordinateSystem.pixelToEMU] (content DPI 기준)
     *
     * # X 축 정책 (UDQ_ITER2-1 = A 보조)
     *
     * 본 v0.x 구현에서 viewport 의 X 범위는 가용 페이지 너비 전체를 차지한다고 간주한다 —
     * page-local clip 의 left = 0, right = page width (EMU). 향후 zoom 적용 시 X 축 culling
     * 정밀화는 후속 Stage 영역.
     *
     * # zoom / pan 정책 (V2-7 = A 정합 + Iteration 8 Stage 3 — scrollOffsetY SSoT 갱신
     * + Iteration 20 Stage 1 — R3 + R4 zoom-aware culling fix)
     *
     * 본 메서드의 zoom 정책은 Iteration 20 Stage 1 (Code: 본 변경) 에서 갱신되었다:
     *
     * - **이전 (Iteration 1 ~ 19)**: viewport content range = `viewportSize.height` (scale
     *   미반영). graphicsLayer 가 post-transform 합성 담당 위임 정책. 그러나 culling 결과
     *   list 안 page 들에 대해서만 합성을 수행하므로 scale != 1 시점에 page 누락 발생.
     * - **이후 (Iteration 20 Stage 1)**: viewport content range = `viewportSize.height /
     *   clampedScale` (zoom-aware). scale > 1 시점에 viewport content range 작아짐 (확대된
     *   영역만 culling), scale < 1 시점에 viewport content range 커짐 (축소된 영역 모두
     *   culling). [TransformState.MIN_SCALE] ~ [TransformState.MAX_SCALE] clamp 보장
     *   (UDQ_ITER20-5 = A — idempotent).
     *
     * pan 은 [scrollOffsetY] 가 흡수한다. [transformState] 의 invariants 는 본 메서드 안
     * idempotent clamp 로 보장된다 (init 검증과 sibling 정합). 명시적 zoom/pan 영역 boundary
     * 는 [constrainTransform] 가 책임진다 (Iter 21 Stage 1 — Pre-144 viewport-padding 산식
     * 회복, D_ITER21-2 = C — Iter 19 Stage 3 산출 폐기).
     *
     * ## scrollOffsetY SSoT 갱신 (Iteration 8 Stage 1, Code `aff8059`)
     *
     * Iteration 1 ~ 7 의 호출자 결선은 [scrollOffsetY] 에 [androidx.compose.foundation.rememberScrollState]
     * 기반 `scrollState.value.toFloat()` 를 전달했으나, Iteration 8 Stage 1 의
     * [androidx.compose.foundation.verticalScroll] 폐기 후 호출자
     * ([com.starpiece.docunote.presentation.compose.screens.EditorCanvas]) 는
     * [TransformState.offsetY] 를 직접 전달한다 (page scroll = TransformState 단독 SSoT,
     * Pre-144 `dced842` 정합 회복).
     *
     * 본 메서드의 본문 코드 / 시그니처는 변경 0 — [scrollOffsetY] 는 호출자가 어떤 source
     * 에서 산출하든 viewport content space top Y (px) 만 표현하면 동일하게 동작한다 (UDQ_ITER2-2
     * 의 의미는 보존되며, source 만 `scrollState` → `transformState.offsetY` 로 갱신).
     *
     * # V2-4 = A — `getVisibleParagraphs` sibling 보존
     *
     * 본 메서드는 v1 단위 [getVisibleParagraphs] 와 sibling 으로 공존한다. 본 메서드가
     * Page 단위 culling, [getVisibleParagraphs] 가 Paragraph 단위 culling 으로 책임 분리.
     * Stage 폐기 0 — 두 메서드가 호출처에서 공존한다.
     *
     * @param document 렌더링 대상 [Document] (페이지 cumulative 누적 흐름의 owner).
     * @param scrollOffsetY viewport 의 content space top Y (pixel). Iteration 1 ~ 7 의 호출자
     *   결선은 [androidx.compose.foundation.rememberScrollState] 기반 `scrollState.value.toFloat()`
     *   였으며, Iteration 8 Stage 1 (Code `aff8059`) 이후 호출자는 [TransformState.offsetY] 를
     *   직접 전달한다 — page scroll 의 SSoT 가 verticalScroll 에서 TransformState 단독으로
     *   갱신되었다 (Pre-144 `dced842` 정합 회복, F2 + F7 root cause 차단). 본 메서드는 source
     *   에 무관하게 viewport content space top Y (px) 입력만 받는다 (UDQ_ITER2-2 의미 보존).
     * @param transformState 현재 transform 상태 ([TransformState.IDENTITY] / zoom / pan).
     *   본 메서드 시그니처에 포함되지만 viewport range 는 [scrollOffsetY] 가 SSoT.
     * @param viewportSize viewport 의 pixel 크기 (Compose [IntSize]) — 0 이면 빈 list 반환.
     * @return 가시 영역 안 [PageViewport] list. 각 [PageViewport.pageLocalClip] 은 page-local
     *   origin 의 EMU 좌표계 clip rect 다. viewport 외 페이지는 list 에 포함되지 않는다.
     *
     * @see PageViewport
     * @see RenderingPipeline.renderViewport
     */
    fun getPageViewports(
        document: Document,
        scrollOffsetY: Float,
        transformState: TransformState,
        viewportSize: IntSize
    ): List<PageViewport> {
        // viewport 0 — 산출 의미 없음 (Editor 진입 직후 onSizeChanged 전 상태).
        if (viewportSize.width <= 0 || viewportSize.height <= 0) {
            return emptyList()
        }

        // # DOCUNOTE-158 Iteration 20 Stage 1 — R3 + R4 zoom-aware culling fix
        //
        // ## R4 fix — viewport content range 에 scale 반영 (zoom-aware)
        //
        // Iter 8 Stage 1 산출은 `viewportBottomContent = scrollOffsetY + viewportSize.height`
        // 였으며 transformState.scale 을 culling 산출에 반영하지 않았다 — graphicsLayer 의
        // post-transform 합성 위임 정책 (Modifier.graphicsLayer 가 후속 합성 담당). 그러나
        // graphicsLayer 는 culling 결과 list 안 page 들에 대해서만 합성을 수행하므로, scale
        // 미반영 culling 은 다음 두 결함을 유발했다:
        //   - **R4 결함 (zoom-out)**: scale < 1 시점에 viewport 가 더 많은 content range 를
        //     실제로 표시 (graphicsLayer scale 적용 후), 그러나 culling 은 viewportSize.height
        //     단위로 list 산출 → viewport 안에 보여야 할 page 들이 list 에서 누락 → 빈 영역
        //     발생.
        //   - **R3 결함 (boundary)**: constrainTransform 의 viewport-padding boundary (Iter 21
        //     Stage 1 — Pre-144 정합 회복, Iter 19 Stage 3 산출 폐기) 와 결합 시, panning 으로
        //     page 가 viewport 위/아래로 partial visible 인 영역에서 culling 이 page 를 누락 →
        //     page 가 보이지 않는 시점이 발생.
        //
        // ## fix 본문 — viewport content range = viewportSize.height / scale
        //
        // graphicsLayer 가 content 를 scale 배 확대/축소하므로, scale 적용 후 viewport 안에
        // 들어오는 content range 는 `viewportSize.height / scale` 이다. clampedScale (MIN_SCALE
        // 0.25 ~ MAX_SCALE 4.0) 으로 제한된 범위 안 산출 — TransformState.init 가 이미 강제
        // 하지만 sibling 패턴 정합으로 idempotent clamp 추가 (UDQ_ITER20-5 = A 정합).
        //
        // ## UDQ_ITER20-1 = B 정합 — 추가 padding 산식 0
        //
        // viewport content range 산출에 추가 padding 을 도입하지 않는다 — constrainTransform
        // 의 viewport-padding boundary (Iter 21 Stage 1 — Pre-144 정합 회복) 와 zoom-aware
        // culling 의 결합 효과로 R3 + R4 시각 효과가 자연 정합 수학으로 회복됨 (Planning §7.1
        // 검증 위임).
        //
        // ## R_ITER20-2 정합 — 시그니처 보존
        //
        // 시그니처 (인자 list / 반환 타입) 변경 0 — 호출 site 영향 0.
        val clampedScale = transformState.scale.coerceIn(TransformState.MIN_SCALE, TransformState.MAX_SCALE)
        val viewportContentHeight = viewportSize.height.toFloat() / clampedScale

        // viewport content range (content space, pixel — zoom-aware)
        val viewportTopContent = scrollOffsetY
        val viewportBottomContent = scrollOffsetY + viewportContentHeight

        // 누적 top Y (각 page 의 content space top 위치, pixel)
        var cumulativeTop = 0f
        val result = mutableListOf<PageViewport>()

        for (page in document.pages) {
            val pageHeightEmu = page.pageSettings.pageSize.heightEmu
            val pageWidthEmu = page.pageSettings.pageSize.widthEmu
            val pageHeightPixel = emuLongToPixel(pageHeightEmu, dpi)
            val pageTop = cumulativeTop
            val pageBottom = cumulativeTop + pageHeightPixel

            // viewport ∩ page (content space, pixel)
            val intersectionTopPixel = max(viewportTopContent, pageTop)
            val intersectionBottomPixel = min(viewportBottomContent, pageBottom)

            // page-level culling — viewport 외 page 는 결과 list 미포함
            if (intersectionTopPixel < intersectionBottomPixel) {
                // page-local 좌표계로 평행 이동 (page top 을 (0, 0) 으로)
                val localTopPixel = intersectionTopPixel - pageTop
                val localBottomPixel = intersectionBottomPixel - pageTop

                // pixel → EMU 환산 (content DPI 기준, page-local space)
                val localTopEmu = CoordinateSystem.pixelToEMU(localTopPixel, dpi)
                val localBottomEmu = CoordinateSystem.pixelToEMU(localBottomPixel, dpi)

                // X 축 정책 (UDQ_ITER2-1 = A 보조) — full page width 사용 (EMU Long → Int).
                // pageWidthEmu 는 PageSize.heightEmu 와 동일하게 Long. 본 v0.x 의 widthEmu 는
                // A4 (7,560,000) / A5 (5,328,000) / Custom (이론상 < Int.MAX_VALUE) 범위로
                // Int 변환 안전 — coerceAtMost(Int.MAX_VALUE) 로 명시적 saturation.
                val pageWidthEmuInt = pageWidthEmu.coerceAtMost(Int.MAX_VALUE.toLong()).toInt()

                // RectEMU(Long) cascade — Int → Long 변환 (DOCUNOTE-163 Phase 1 Stage 1 정합).
                // NOTE: localTopEmu/localBottomEmu(Int) / pageWidthEmuInt(Int)는 Stage 2 영역에서 pixelToEMU(Long) 반환 격상 시 자연 해소.
                val pageLocalClip = RectEMU(
                    left = 0L,
                    top = localTopEmu.toLong(),
                    right = pageWidthEmuInt.toLong(),
                    bottom = localBottomEmu.toLong()
                )

                // DOCUNOTE-158 Iteration 3 Stage 1 (D_ITER3-2 = A) — pageTopContentPx 산출.
                //   본 page 의 좌상단이 cumulative content space 안에서 차지하는 top Y. 본
                //   필드는 [RenderingPipelineImpl.renderViewport] 의 page-by-page translate
                //   (canvas.save / translate / restore) 의 SSoT 다. R2 회귀 복구 — multi-page
                //   vertical advance 부재로 인한 첫 page 위에 둘째 page overdraw 방지.
                result.add(
                    PageViewport(
                        page = page,
                        pageLocalClip = pageLocalClip,
                        pageTopContentPx = pageTop
                    )
                )
            }

            cumulativeTop = pageBottom
        }

        return result
    }

    /**
     * Document 의 모든 [com.starpiece.docunote.domain.document.model.Page] 의 height 를 누적하여
     * cumulative content space 의 content height 를 산출한다 (DOCUNOTE-158 Iteration 3 Stage 1
     * — D_ITER3-2 = A + UDQ_ITER3-1 = A).
     *
     * # 책임 (R1 회귀 복구 — Canvas height 명시)
     *
     * Iteration 3 Stage 1 의 R1 회귀 (Canvas Spacer height 0 collapse) 복구의 핵심 SSoT 다.
     * [com.starpiece.docunote.presentation.compose.screens.EditorCanvas] 의 Box 안 Canvas 가
     * `.height(cumulativeContentHeightPx.toDp())` 로 본 산출 결과를 명시 — Box (viewport) 와
     * Canvas (content) 의 size 가 분리되어, Modifier.verticalScroll 이 자식 (Canvas) content 가
     * viewport 보다 큰 경우 자연스럽게 scroll 활성화한다.
     *
     * # 단위 / 좌표계
     *
     * 결과는 px ([Float], [dpi] 기준). EMU → px 환산은 [emuLongToPixel] 위임 — `getPageViewports`
     * 본문 안 cumulative top 산출과 동일 누적 정책 (DRY / SSoT 정합).
     *
     * # zoom (transform.scale) 무관 — Modifier.graphicsLayer 가 후속 합성 담당 (UDQ_ITER3-3 = C)
     *
     * 본 메서드는 [TransformState] 의 scale 을 입력으로 받지 않는다. zoom 적용은 후속 합성에서
     * `Modifier.graphicsLayer(scaleY = transformState.scale)` 가 담당 — 본 헬퍼 시그니처에는
     * transformState 미포함 (Iteration 2 산출 정합).
     *
     * # 빈 [Document.pages] 처리
     *
     * `document.pages` 가 빈 list 일 경우 결과는 0f. 호출자 ([EditorCanvas]) 는 빈 document 케이스
     * 에서도 본 헬퍼 호출 안전 (NPE / IllegalState 예외 0).
     *
     * # `getPageViewports` 와의 관계 (DRY / SSoT)
     *
     * `getPageViewports` 본문 안 cumulative top 산출과 본 헬퍼는 동일 누적 정책 (page 마다
     * `pageHeightEmu` 누적). 두 메서드의 산출 결과는 정합 — `getPageViewports` 의 마지막 page
     * 의 `pageBottom` 값과 본 헬퍼의 결과가 일치 (errors 0 정량 검증).
     *
     * @param document 누적 산출 대상 [com.starpiece.docunote.domain.document.model.Document].
     *   `document.pages` 의 모든 [com.starpiece.docunote.domain.document.model.Page] 의 height
     *   를 합산한다 (PermanentPage / EphemeralPage 모두 포함).
     * @param dpi 매체 dpi (기본값 [dpi] = [CoordinateSystem.DEFAULT_DPI] = 160f). EMU → px 환산
     *   의 단일 스칼라.
     * @return cumulative content space 의 content height (px, [Float]). 빈 `document.pages` 케이스
     *   는 0f.
     *
     * @see PageViewport.pageTopContentPx
     * @see com.starpiece.docunote.presentation.compose.screens.EditorCanvas
     */
    fun computeCumulativeContentHeightPx(document: Document, dpi: Float): Float {
        var accumulatedY = 0f
        for (page in document.pages) {
            val pageHeightEmu = page.pageSettings.pageSize.heightEmu
            accumulatedY += emuLongToPixel(pageHeightEmu, dpi)
        }
        return accumulatedY
    }

    /**
     * Document 의 모든 [com.starpiece.docunote.domain.document.model.Page] 의 max width 를
     * 산출하여 cumulative content space 의 content width 를 환산한다 (DOCUNOTE-158 Iteration 17
     * Stage 2 — UDQ_ITER17-2-1 = A 정합 SSoT).
     *
     * # 책임 (RC-ORIGIN-PIVOT-IGNORED 회복 — transformOriginFraction → pixel 환산 source)
     *
     * Iteration 17 Stage 2 의 [contentPixelToPageLocalEMU] 안 transformOriginFraction (0~1) →
     * pixel 환산 source 로 사용된다. EditorCanvas Line 481-487 의 `cumulativeContentWidthPx`
     * 산출 ([Document.pages].maxOfOrNull { widthEmu → emuToPixel }) 과 동일 누적 정책 — SSoT
     * 단일 위치 (DRY 정합). 호출자 (EditorCanvas) 의 inline 산출과 본 helper 의 산출 결과는
     * 정합 (errors 0 정량 검증).
     *
     * # 단위 / 좌표계
     *
     * 결과는 px ([Float], [dpi] 기준). EMU → px 환산은 [emuLongToPixel] 위임 — `getPageViewports`
     * / `computeCumulativeContentHeightPx` 와 동일 누적 정책 (sibling helper).
     *
     * # max 정책 (vs sum 정책)
     *
     * Page 의 width 는 cumulative 가 아니라 max 다 (vertical scrolling 모델에서 모든 페이지가
     * 동일한 X 영역을 공유, 가장 넓은 페이지가 canvas width 결정). 반면 height 는 sum (vertical
     * advance 누적). [computeCumulativeContentHeightPx] 와 정확히 sibling — 동일 helper 시그니처
     * 패턴 + 다른 누적 정책.
     *
     * # 빈 [Document.pages] 처리
     *
     * `document.pages` 가 빈 list 일 경우 결과는 0f. 호출자 ([contentPixelToPageLocalEMU])
     * 는 빈 document 케이스에서도 본 helper 호출 안전 (NPE / IllegalState 예외 0).
     *
     * # orientation 무시 정책 (Iteration 5 산출 정합)
     *
     * `pageSize.widthEmu` 직접 사용 (PageSettings.orientation 미적용, Portrait 가정). EditorCanvas
     * Line 468-474 의 동일 정책 — 후속 Stage 가 orientation-aware helper 도입 시 본 산출도 동일
     * helper 위임 예정.
     *
     * @param document 누적 산출 대상 [com.starpiece.docunote.domain.document.model.Document].
     *   `document.pages` 의 모든 page 의 [com.starpiece.docunote.domain.document.model.PageSize.widthEmu]
     *   중 max 를 산출한다 (PermanentPage / EphemeralPage 모두 포함).
     * @param dpi 매체 dpi (기본값 [dpi] = [CoordinateSystem.DEFAULT_DPI] = 160f). EMU → px 환산
     *   의 단일 스칼라.
     * @return cumulative content space 의 content width (px, [Float]). 빈 `document.pages` 케이스
     *   는 0f.
     *
     * @see computeCumulativeContentHeightPx
     * @see contentPixelToPageLocalEMU
     */
    fun computeCumulativeContentWidthPx(document: Document, dpi: Float): Float {
        return document.pages.maxOfOrNull { page ->
            emuLongToPixel(page.pageSettings.pageSize.widthEmu, dpi)
        } ?: 0f
    }

    /**
     * [Document] / [TransformState] / [IntSize] 기반 transform clamp (V2-7 = A 결선 + Iteration 8
     * Stage 3 — UDQ_ITER8-3 = A 결선 SSoT).
     *
     * # 책임 (V2-7 = A — pan boundary clamp + V2-6 = A — scale clamp)
     *
     * Document 영역 (cumulative pages content height) 와 [viewportSize] 를 토대로
     * [TransformState] 의 scale ([TransformState.MIN_SCALE] = 0.25 ~ [TransformState.MAX_SCALE]
     * = 4.0) 와 offset (pan boundary) 을 clamp 한다. 본 메서드는 사용자 gesture
     * (`detectTransformGestures` — UDQ_ITER2-1 = A) 의 매 step 직후 호출되어 transform
     * 의 invariants 를 보장한다.
     *
     * # DOCUNOTE-158 Iteration 8 Stage 3 — boundary clamp SSoT (UDQ_ITER8-3 = A, KDoc 갱신)
     *
     * Iteration 8 Stage 1 의 [androidx.compose.foundation.verticalScroll] 폐기 후 page scroll
     * 의 source 가 [TransformState.offsetY] 단독으로 갱신되었고, 따라서 page scroll 의
     * boundary clamp 도 본 메서드 ([constrainTransform]) 가 단일 SSoT 로 책임진다 — 호출자
     * ([com.starpiece.docunote.presentation.compose.screens.EditorCanvas]) 의 TransformState
     * 갱신 path (gesture step + pan delta) 는 본 메서드를 매 step 통과해야 invariants 가 보장
     * 된다 (DRY — 별도의 page-top / page-bottom clamp 추가 도입 0).
     *
     * # DOCUNOTE-158 Iteration 21 Stage 1 — Pre-144 viewport-padding 산식 회복 (D_ITER21-2 = C)
     *
     * 본 Stage 1 영역에서 사용자 결정 (D_ITER21-2 = C — Pre-144 정합 회복) 에 따라 **viewport-padding
     * 1 viewport-worth** 정책으로 산식이 회복되었다. Iter 19 Stage 3 산출의 page-padding 정책
     * (1 페이지 여유 — `firstPageHeightPx` / `lastPageHeightPx` / `pageWidthPx` 산출 path) 은
     * 본 Stage 1 영역에서 폐기되었다 (UDQ_ITER21-2 = B — 역사적 참조 보존 X).
     *
     * 사용자 의도 정정 — Iter 19 Stage 3 산출은 사용자 의도 mismatch 였음 (page-padding 의
     * 본질은 시각 자식 Layer 좌표 정합 누락 + inner Box underdraw 잠복 → Iter 21 Stage 1
     * 영역에서 inner Box size 갱신 + viewport-padding 으로 단일 통합).
     *
     * ## Pre-144 정합 산식 (단위: content pixel — Iter 16 Stage 1 정합 보존)
     *
     * Pre-144 (`dced842`) [TransformState.constrainToBounds] (line 235-263 영역) 100% 정합:
     *
     * - `clampedScale = scale.coerceIn(MIN_SCALE, MAX_SCALE)` — scale 안전망 (V2-6 = A 보존).
     * - `visibleWidthPx = viewportSize.width / clampedScale` — viewport content range (X).
     * - `visibleHeightPx = viewportSize.height / clampedScale` — viewport content range (Y).
     * - **offsetX 하한**: `-visibleWidthPx` — 좌측으로 1 viewport 여유.
     * - **offsetX 상한**: `max(-visibleWidthPx, contentWidthPixel)` — 우측으로 contentWidth +
     *   viewport 여유 (lower-bound 안전망 결합).
     * - **offsetY 하한**: `-visibleHeightPx` — 상단으로 1 viewport 여유.
     * - **offsetY 상한**: `max(-visibleHeightPx, contentHeightPixel)` — 하단으로 contentHeight +
     *   viewport 여유 (lower-bound 안전망 결합).
     *
     * Lower-bound 가 upper-bound 를 초과 (작은 문서 + 큰 viewport — `contentSize < 0` 등) 시
     * `coerceIn` 의 invariant (`min ≤ max`) 보장을 위해 `maxOf(minOffset, maxOffset)` 안전망
     * 적용 — minOffset 우선 (좌측/상단 viewport 여유 보장).
     *
     * # Document 영역 산출
     *
     * `document.pages.sumOf { (heightEmu / EMU_PER_INCH) * dpi }` 로 content space pixel
     * 의 cumulative height 를 산출한다. width 는 첫 페이지의 widthEmu 를 기준으로 한다 —
     * v0.x 의 single permanent flow 모델에서 모든 페이지가 같은 width 라고 가정 (혼합
     * width 페이지는 후속 Stage 영역).
     *
     * # 기존 [constrainTransform] private 메서드와의 관계
     *
     * 기존 `private fun constrainTransform(transform: TransformState): TransformState`
     * 는 [setContentBounds] / [currentViewport] state 를 참조하는 stateful path 다 (v1
     * 호환). 본 신규 overload 는 [Document] / [TransformState] / [IntSize] 만으로 동작
     * 하는 stateless path — Compose 의 unidirectional data flow 와 정합한다 (Compose
     * 는 매 frame state 가 입력 source 다).
     *
     * 두 path 는 sibling 으로 공존한다 (V2-4 = A 정합 — 폐기 0).
     *
     * @param document 렌더링 대상 [Document] (cumulative content height 산출 source).
     * @param transformState clamp 대상 [TransformState] — invariant `scale ∈ [MIN_SCALE,
     *   MAX_SCALE]` 는 init 에서 강제되므로 본 메서드는 추가 안전망 수준.
     * @param viewportSize viewport pixel 크기 (Compose [IntSize]) — 0 이면 [transformState]
     *   를 그대로 반환 (산출 의미 없음).
     * @return clamp 후의 [TransformState]. scale invariant 는 [TransformState.init] 가
     *   이미 강제하므로 본 메서드의 추가 clamp 는 idempotent.
     */
    fun constrainTransform(
        document: Document,
        transformState: TransformState,
        viewportSize: IntSize
    ): TransformState {
        // viewport 0 — 산출 의미 없음, identity 등 입력 그대로 반환.
        if (viewportSize.width <= 0 || viewportSize.height <= 0) {
            return transformState
        }

        // Document 영역 — cumulative pages content height (pixel) + max page width (pixel).
        // Iter 18 Stage 2 의 helper SSoT (max width / cumulative height) 위임 — DRY 정합.
        val contentHeightPixel = computeCumulativeContentHeightPx(document, dpi)
        val contentWidthPixel = computeCumulativeContentWidthPx(document, dpi)

        // scale 안전망 clamp (V2-6 = A) — TransformState.init 가 이미 강제하지만, 본 path
        // 는 stateless overload 로서 idempotent 보장.
        val clampedScale = transformState.scale.coerceIn(
            TransformState.MIN_SCALE,
            TransformState.MAX_SCALE
        )
        val rescaled = if (clampedScale != transformState.scale) {
            transformState.copy(scale = clampedScale)
        } else {
            transformState
        }

        // # DOCUNOTE-158 Iteration 21 Stage 1 — Pre-144 viewport-padding 산식 회복
        //   (D_ITER21-2 = C 정합 — UDQ_ITER21-2 = B 정합 — Iter 19 Stage 3 산출 폐기).
        //
        // viewport visible size (content pixel — Iter 16 Stage 1 정합 보존, scale 반영).
        val visibleWidthPx = viewportSize.width.toFloat() / clampedScale
        val visibleHeightPx = viewportSize.height.toFloat() / clampedScale

        // Pre-144 (`dced842`) [TransformState.constrainToBounds] line 235-263 영역 100% 정합:
        //   minOffset = -visibleSize → 1 viewport-worth 여유 (좌측/상단)
        //   maxOffset = max(-visibleSize, contentSize) → contentSize + 1 viewport-worth 여유 (우측/하단)
        //                                                + lower-bound 안전망 (작은 문서 + 큰 viewport).
        val minOffsetX = -visibleWidthPx
        val maxOffsetX = maxOf(-visibleWidthPx, contentWidthPixel)
        val minOffsetY = -visibleHeightPx
        val maxOffsetY = maxOf(-visibleHeightPx, contentHeightPixel)

        val constrainedOffsetX = rescaled.offsetX.coerceIn(minOffsetX, maxOffsetX)
        val constrainedOffsetY = rescaled.offsetY.coerceIn(minOffsetY, maxOffsetY)

        return if (
            constrainedOffsetX != rescaled.offsetX ||
            constrainedOffsetY != rescaled.offsetY
        ) {
            rescaled.copy(offsetX = constrainedOffsetX, offsetY = constrainedOffsetY)
        } else {
            rescaled
        }
    }

    // ==============================
    // Content-pixel ↔ Page-local EMU 변환 (DOCUNOTE-158 Iteration 4 Stage 3 — UDQ_ITER4-3 = A)
    // ==============================

    /**
     * Compose Canvas content-space pixel 좌표를 [PageLocalHit] (대상 [PageId] +
     * page-local [PointEMU]) 로 변환한다 (DOCUNOTE-158 Iteration 4 Stage 3 — UDQ_ITER4-3 = A,
     * SSoT — ViewportManager 단일 위치).
     *
     * # 책임 (Stage 3 — InkInputLayer 의 pointer event → page-local stroke point 변환)
     *
     * Compose pointer event 의 `change.position` 은 InkInputLayer 의 layout-local 좌표 (px)
     * 이며, 본 v0.x 구현에서 InkInputLayer 는 [com.starpiece.docunote.presentation.compose.screens.EditorCanvas]
     * 의 Box 안 (Canvas 와 sibling) 에 placement 되어 [androidx.compose.foundation.verticalScroll]
     * 의 자식 — 즉 layout-local = content space 가 정합한다 (scroll offset 은 자식 layout 좌표
     * 에 흡수됨, transformState 는 Stage 1 에서 visual graphicsLayer 합성 미적용).
     *
     * 본 메서드는 다음 단계로 [PageLocalHit] 을 산출한다:
     *
     * 1. **누적 page top 산출** (`getPageViewports` 와 SSoT 동일 누적 정책 — DRY 정합):
     *    `document.pages` 의 모든 page 의 `pageSettings.pageSize.heightEmu` 를 [emuLongToPixel]
     *    로 환산하여 cumulative content space 의 각 page 의 top Y (px) 를 산출.
     * 2. **hit page 검색**: [contentY] 가 속한 page 를 찾는다 (page top ≤ contentY < page bottom).
     *    어느 page 에도 속하지 않으면 (e.g., 마지막 page 이후 padding 영역) `null` 반환.
     * 3. **page-local pixel 좌표 산출**: `(contentX, contentY - pageTop)` 으로 평행 이동.
     * 4. **EMU 변환**: [CoordinateSystem.pixelToEMU] 로 page-local pixel → page-local EMU 환산.
     * 5. **clamp 정책**: page-local X 가 page width 를 초과하면 page width 안으로 clamp 하고,
     *    음수면 0 으로 clamp (사용자가 viewport 가장자리에서 stylus 를 올리는 경우 대비).
     *
     * # transformState 인자 결선 (Iteration 14 Stage 2 — D_ITER14-2 = A + D_ITER14-5 = B 정합)
     *
     * Iter 4 Stage 3 산출의 "Stage 5+ 후속 위임" 영역이 본 Iteration 14 영역에서 이행되었다.
     * Iter 5 Stage 1 + Iter 6 Stage 6 의 graphicsLayer 결선 후 outer Box pointer event 좌표
     * 가 screen space (zoomed) 가 되었으므로 본 메서드의 첫 step 에서 [TransformState.screenToContent]
     * inverse 를 적용하여 content space 로 환산 후 page hit + page-local 변환 수행. Pre-144 의
     * 3-단계 좌표 변환 흐름 (Screen → Content → EMU) 의 의미를 본 메서드 단일 위치에서 흡수
     * (UDQ_ITER4-3 = A SSoT 정합).
     *
     * # transformStateProvider lambda 전환 (Iteration 15 Stage 1 — D_ITER15-1 = B + UDQ_ITER15-1 = A)
     *
     * Iter 14 Stage 2 의 `transformState: TransformState` 인자는 호출자 (Compose Layer) 가
     * `transformState` State 변경 발생 시점 (예: pinch zoom 진행 중) 의 immutable copy 를 lambda
     * closure 에 frozen 하는 closure stale capture 문제를 일으켰다 — Compose recomposition 으로
     * lambda body 가 갱신 전 IDENTITY 가 capture 되어 매 호출 IDENTITY 로 영구 stale (screenToContent
     * 항등 변환 → "화면 좌표 ↔ Document 좌표 1대1 매핑" 회귀).
     *
     * 본 Iteration 15 Stage 1 에서 인자 타입을 `() -> TransformState` lambda 로 갱신하고 본문
     * 첫 줄에서 `transformStateProvider()` invoke 하여 매 호출 fresh read 보장 — Pre-144 정합 회복.
     * default `{ TransformState.IDENTITY }` 보존 (UDQ_ITER15-1 = A — KISS + Iter 14 Stage 2 sibling
     * 호환). 기존 호출자 (테스트 / PDF Export sibling) 의 backward compat 보존.
     *
     * # transformOriginFraction lambda cascading (Iteration 17 Stage 2 — D_ITER17-2 = α + UDQ_ITER17-2 = A + UDQ_ITER17-2-1 = A)
     *
     * Iteration 17 Stage 1 (Code `79fa4e0`) 에서 [TransformState.screenToContent] 시그니처에
     * `transformOriginX` / `transformOriginY` (screen pixel pivot) 인자가 추가되었다 (default 0f
     * — Pre-144 정합 backward compat). 본 Stage 2 는 그 cascading path — 호출자 (EditorInputLayer
     * 등) 가 graphicsLayer 의 [androidx.compose.ui.graphics.TransformOrigin] (0~1 fraction) 을
     * 본 메서드까지 lambda 로 전달하면, 본 메서드 본문 안에서 fraction → pixel 환산 후
     * [TransformState.screenToContent] 의 pivot 인자에 cascading 한다.
     *
     * ## RC-ORIGIN-PIVOT-IGNORED 회복
     *
     * Iter 6 Stage 5 (Code `f6c7050`) 에서 EditorCanvas 가 안 Canvas Modifier.graphicsLayer 의
     * [androidx.compose.ui.graphics.TransformOrigin] 을 동적 centroid (pinch pivot 의 fraction)
     * 으로 결선했으나, [TransformState.screenToContent] 의 inverse 는 origin = (0, 0) 가정 (Pre-144
     * 정합) 에 머물렀다 — graphicsLayer 의 visual transform 과 inverse path 의 pivot 이 mismatch
     * 되어 zoom 후 pointer event 의 page-local hit 좌표가 부정확. Stage 1 + Stage 2 의 cascading
     * 으로 본 mismatch 가 회복된다.
     *
     * ## fraction → pixel 환산 정책 (UDQ_ITER17-2-1 = A 정합)
     *
     * `transformOriginFractionXProvider()` * [computeCumulativeContentWidthPx] (Document max page
     * width, px) → screen pixel pivot X. Y 도 동일 — `transformOriginFractionYProvider()` *
     * [computeCumulativeContentHeightPx] (Document cumulative pages height, px) → screen pixel
     * pivot Y. EditorCanvas 의 안 Canvas Modifier.graphicsLayer 의 size 와 정합 (canvas size =
     * cumulativeContentWidthPx / cumulativeContentHeightPx). canvas size 기반 fraction → 동일
     * canvas size 곱 → 정확한 pivot pixel.
     *
     * ## default `{ 0f }` 보존 (UDQ_ITER17-2 = A — backward compat)
     *
     * 기존 호출자 (테스트 / PDF Export sibling — Iter 14 Stage 2 ~ Iter 16 산출) 는 본 신규 인자
     * 없이 호출 가능 — default `{ 0f }` 시 fraction 0 → pixel pivot 0 → [TransformState.screenToContent]
     * 의 default 0f path 와 동일 동작 (Pre-144 정합 회복). LSP 보존.
     *
     * # 빈 [Document.pages] 처리
     *
     * `document.pages` 가 빈 list 면 `null` 반환 (어느 page 에도 속하지 않음).
     *
     * # PointEMU bounds invariant
     *
     * 산출된 [PointEMU.x] / [PointEMU.y] 는 0 이상의 정수 (음수 clamp 적용). page width / height
     * EMU 의 [Int] saturation 은 [Int.MAX_VALUE] 이내 — A4 (7,560,000 EMU width) 등 v0.x 페이지
     * 크기는 모두 안전 범위.
     *
     * @param document 대상 [Document] (page 누적 + page width clamp 의 source).
     * @param contentX Compose pointer event 의 layout-local X 좌표 (px). Iter 14 Stage 2 이후
     *   outer Box (graphicsLayer 외부) 의 screen space (zoomed) 좌표를 받으며 본 메서드 내부에서
     *   [transformStateProvider] invoke 결과의 inverse 로 content space 환산.
     * @param contentY Compose pointer event 의 layout-local Y 좌표 (px). Iter 14 Stage 2 이후
     *   outer Box (graphicsLayer 외부) 의 screen space (zoomed) 좌표를 받으며 본 메서드 내부에서
     *   [transformStateProvider] invoke 결과의 inverse 로 content space 환산.
     * @param dpi 매체 dpi ([CoordinateSystem.DEFAULT_DPI] = 160f 권장 — Editor 는 [com.starpiece.docunote.presentation.compose.screens.EditorCanvas]
     *   의 LocalDensity-derived dpi 와 정합).
     * @param transformStateProvider content space 환산을 위한 [TransformState] 를 제공하는 lambda
     *   (Iter 15 Stage 1 — D_ITER15-1 = B). 본 메서드 본문 첫 줄에서 invoke 하여 매 호출 fresh
     *   read 보장 — closure stale capture 차단 (Pre-144 정합 회복). default
     *   `{ TransformState.IDENTITY }` — zoom = 1 + offset = 0 시점 자연 정합 (UDQ_ITER15-1 = A
     *   — backward compat 보존, Iter 14 Stage 2 sibling 호환).
     * @param transformOriginFractionXProvider graphicsLayer 의 [androidx.compose.ui.graphics.TransformOrigin]
     *   X (0~1 fraction) 을 제공하는 lambda (Iter 17 Stage 2 — UDQ_ITER17-2 = A). 본 메서드 본문
     *   안에서 [computeCumulativeContentWidthPx] 곱으로 screen pixel pivot 환산 후
     *   [TransformState.screenToContent] 의 `transformOriginX` 인자에 cascading. default `{ 0f }` —
     *   Pre-144 정합 backward compat (origin = 0 시 [TransformState.screenToContent] 의 default 0f
     *   path 와 동일 동작).
     * @param transformOriginFractionYProvider graphicsLayer 의 [androidx.compose.ui.graphics.TransformOrigin]
     *   Y (0~1 fraction) 을 제공하는 lambda (Iter 17 Stage 2 — UDQ_ITER17-2 = A). 본 메서드 본문
     *   안에서 [computeCumulativeContentHeightPx] 곱으로 screen pixel pivot 환산 후
     *   [TransformState.screenToContent] 의 `transformOriginY` 인자에 cascading. default `{ 0f }` —
     *   Pre-144 정합 backward compat (origin = 0 시 [TransformState.screenToContent] 의 default 0f
     *   path 와 동일 동작).
     * @return [PageLocalHit] (대상 [PageId] + page-local [PointEMU]). [contentY] 가 어느 page
     *   에도 속하지 않으면 (cumulative content 영역 밖) `null`.
     *
     * @see PageLocalHit
     * @see CoordinateSystem.pixelToEMU
     * @see TransformState.screenToContent
     * @see computeCumulativeContentWidthPx
     * @see computeCumulativeContentHeightPx
     * @see com.starpiece.docunote.presentation.compose.screens.EditorCanvas
     */
    fun contentPixelToPageLocalEMU(
        document: Document,
        contentX: Float,
        contentY: Float,
        dpi: Float,
        transformStateProvider: () -> TransformState = { TransformState.IDENTITY },
        transformOriginFractionXProvider: () -> Float = { 0f },
        transformOriginFractionYProvider: () -> Float = { 0f }
    ): PageLocalHit? {
        if (document.pages.isEmpty()) return null

        // DOCUNOTE-158 Iteration 15 Stage 1 — lambda invoke fresh read (D_ITER15-1 = B 정합).
        //
        // Iter 14 Stage 2 의 `transformState: TransformState` 인자는 Compose Layer 호출자 가
        // recomposition 진입 시점에 lambda closure 안 immutable copy 로 frozen 되어 매 호출 IDENTITY
        // 로 영구 stale 되는 closure stale capture 문제를 일으켰다. 본 Iteration 15 Stage 1 에서
        // `() -> TransformState` lambda 로 갱신하고 본문 첫 줄 `transformStateProvider()` invoke
        // 시점에 호출자 의 fresh State 를 매 호출 read 함으로써 closure stale capture 를 차단한다
        // (Pre-144 정합 회복).
        val transformState = transformStateProvider()

        // DOCUNOTE-158 Iteration 17 Stage 2 — transformOriginFraction → pixel 환산 (UDQ_ITER17-2-1 = A 정합).
        //
        // 호출자 (EditorInputLayer 등) 가 전달하는 [transformOriginFractionXProvider] /
        // [transformOriginFractionYProvider] 는 graphicsLayer 의 [androidx.compose.ui.graphics.TransformOrigin]
        // (0~1 fraction) 의 fresh read source. 본 메서드 본문 안에서 [computeCumulativeContentWidthPx]
        // / [computeCumulativeContentHeightPx] (Document max page width / cumulative pages height,
        // px — EditorCanvas 의 안 Canvas Modifier.graphicsLayer 의 size 와 정합) 곱으로 screen pixel
        // pivot 환산. 매 호출 fresh read 보장 — pinch zoom 진행 중 centroid 변경 시점에도 stale
        // capture 차단 (Iter 15 Stage 1 의 transformStateProvider lambda 와 동일 정책 sibling).
        //
        // # default `{ 0f }` 시 backward compat (UDQ_ITER17-2 = A 정합)
        //
        // 기존 호출자 (테스트 / PDF Export sibling — Iter 14 ~ Iter 16 산출) 는 본 신규 인자 없이
        // 호출 가능 — default `{ 0f }` 시 fraction 0 → pixel pivot 0 → [TransformState.screenToContent]
        // 의 `transformOriginX` / `transformOriginY` default 0f path 와 동일 동작 (Pre-144 정합 회복).
        val cumulativeContentWidthPx = computeCumulativeContentWidthPx(document, dpi)
        val cumulativeContentHeightPx = computeCumulativeContentHeightPx(document, dpi)
        val transformOriginX = transformOriginFractionXProvider() * cumulativeContentWidthPx
        val transformOriginY = transformOriginFractionYProvider() * cumulativeContentHeightPx

        // DOCUNOTE-158 Iteration 14 Stage 2 — inverse transform 첫 step 결선 (D_ITER14-2 = A +
        //   D_ITER14-5 = B 정합 — Pre-144 의 3-단계 좌표 변환 흐름 (Screen → Content → EMU) 의
        //   의미를 본 메서드 단일 위치에서 흡수).
        //
        // [contentX] / [contentY] 인자는 outer Box (graphicsLayer 외부) 의 pointer event 좌표 =
        // screen space (zoomed) 다 (Iter 6 Stage 6 graphicsLayer 결선 이후). 본 메서드 본문 cumulative
        // page hit 검색은 content space (unzoomed) 좌표를 요구하므로 [TransformState.screenToContent]
        // inverse (`contentCoord = (screenCoord - transformOrigin * (1 - scale)) / scale + offset`)
        // 를 적용한 (unzoomedX, unzoomedY) 를 사용한다. zoom = 1 + offset = 0 + origin = 0 시점은
        // 자연 항등 — 기존 호출자 (테스트 / PDF Export sibling) 의 default 들을 통한 backward compat
        // 보존.
        //
        // # Iteration 17 Stage 2 — RC-ORIGIN-PIVOT-IGNORED 회복 (D_ITER17-2 = α + Stage 1 cascading)
        //
        // Iter 17 Stage 1 (Code `79fa4e0`) 에서 [TransformState.screenToContent] 시그니처에
        // `transformOriginX` / `transformOriginY` (screen pixel pivot) 인자가 추가됨. 본 Stage 2 의
        // cascading 으로 graphicsLayer 의 visual transform 과 inverse path 의 pivot 이 정합 — zoom
        // 후 pointer event 의 page-local hit 좌표 정확성 회복.
        val (unzoomedX, unzoomedY) = transformState.screenToContent(
            contentX,
            contentY,
            transformOriginX,
            transformOriginY
        )

        var cumulativeTop = 0f
        for (page in document.pages) {
            val pageHeightPixel = emuLongToPixel(page.pageSettings.pageSize.heightEmu, dpi)
            val pageBottom = cumulativeTop + pageHeightPixel

            if (unzoomedY >= cumulativeTop && unzoomedY < pageBottom) {
                // hit page 발견 — page-local pixel 좌표 산출 (page top 을 (0, 0) 으로 평행 이동).
                val localPixelX = unzoomedX
                val localPixelY = unzoomedY - cumulativeTop

                // pixel → EMU 환산.
                val rawEmuX = CoordinateSystem.pixelToEMU(localPixelX, dpi)
                val rawEmuY = CoordinateSystem.pixelToEMU(localPixelY, dpi)

                // page width / height EMU clamp — 사용자가 viewport 가장자리 (페이지 외곽) 에서
                // stylus 를 올리는 경우 음수 / page 영역 초과 좌표 방지.
                val pageWidthEmuInt = page.pageSettings.pageSize.widthEmu
                    .coerceAtMost(Int.MAX_VALUE.toLong()).toInt()
                val pageHeightEmuInt = page.pageSettings.pageSize.heightEmu
                    .coerceAtMost(Int.MAX_VALUE.toLong()).toInt()

                val clampedX = rawEmuX.coerceIn(0, pageWidthEmuInt)
                val clampedY = rawEmuY.coerceIn(0, pageHeightEmuInt)

                // PointEMU(Long) cascade — Int → Long 변환 (Stage 2 영역에서 자연 해소).
                return PageLocalHit(
                    pageId = page.id,
                    point = PointEMU(clampedX.toLong(), clampedY.toLong())
                )
            }

            cumulativeTop = pageBottom
        }

        // unzoomedY 가 모든 page 누적 범위 밖 (cumulative content 의 마지막 page 이후 padding 영역).
        return null
    }

    /**
     * EMU [Long] → content space pixel 변환 helper (page height 산출 전용).
     *
     * [CoordinateSystem.emuToPixel] 은 [Int] 인자를 받지만, [com.starpiece.docunote.domain.document.model.PageSize.heightEmu]
     * 는 [Long] (Domain Model spec v0.2 §3.10 의 미래 매우 큰 페이지 표현 여유). 본 helper
     * 는 [Long] 을 안전하게 [Int] saturation 한 후 [CoordinateSystem.emuToPixel] 에 위임한다.
     *
     * v0.x 의 A4 (10,692,000) / A5 (7,560,000) / Custom 페이지 크기는 모두
     * [Int.MAX_VALUE] (2,147,483,647) 이내로 saturation 손실이 발생하지 않는다.
     */
    private fun emuLongToPixel(emuLong: Long, dpi: Float): Float {
        val emuInt = emuLong.coerceAtMost(Int.MAX_VALUE.toLong()).toInt()
        return CoordinateSystem.emuToPixel(emuInt, dpi)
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

/**
 * content-pixel → page-local EMU 변환 결과 (DOCUNOTE-158 Iteration 4 Stage 3 — UDQ_ITER4-3 = A).
 *
 * [ViewportManager.contentPixelToPageLocalEMU] 가 산출하는 hit 결과 — 어느 [PageId] 의 어느
 * page-local [PointEMU] 에 hit 했는지 표현한다. 호출자 ([com.starpiece.docunote.presentation.compose.screens.layers.InkInputLayer]
 * 등) 는 본 결과를 활용해 손글씨 stroke point 의 target page 를 결정 + page-local EMU 좌표로
 * stroke point 누적한다.
 *
 * @property pageId hit page 의 [PageId] (PermanentPage 또는 EphemeralPage).
 * @property point page-local [PointEMU] 좌표 (page 좌상단 = `(0, 0)` 기준, 0 이상의 [Int]).
 */
data class PageLocalHit(
    val pageId: PageId,
    val point: PointEMU
)
