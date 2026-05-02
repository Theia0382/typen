package com.starpiece.docunote.domain.layout

import com.starpiece.docunote.domain.document.model.Document
import com.starpiece.docunote.domain.document.model.Paragraph
import com.starpiece.docunote.domain.layout.model.PageInfo
import com.starpiece.docunote.domain.layout.model.ParagraphLineLayout
import com.starpiece.docunote.domain.layout.model.RectEMU
import com.starpiece.docunote.domain.layout.model.Rectangle2D

/**
 * 레이아웃 엔진 인터페이스
 *
 * Document의 모든 요소(Paragraph, Drawing 등)의 화면 배치를 계산합니다.
 *
 * MVP Phase 1: 기본 텍스트 레이아웃만 지원
 * - Paragraph 단위 레이아웃
 * - 줄 바꿈 계산
 * - 경계 사각형 계산
 *
 * Phase 2 추가:
 * - 손글씨 레이아웃
 * - 도형 레이아웃
 * - 이미지, 수식 레이아웃
 *
 * @see LayoutEngineImpl (구현체는 Layout Module에서 제공)
 */
interface LayoutEngine {
    /**
     * 전체 문서 레이아웃 계산
     *
     * Document의 모든 Section, Paragraph를 순회하며 레이아웃을 계산합니다.
     *
     * @param document 레이아웃을 계산할 문서
     * @throws IllegalArgumentException document가 비어있거나 유효하지 않은 경우
     * @throws IllegalStateException LayoutEngine이 초기화되지 않은 경우
     *
     * 사용 예:
     * ```kotlin
     * try {
     *     layoutEngine.calculateLayout(document)
     * } catch (e: IllegalArgumentException) {
     *     Log.e(TAG, "Invalid document: ${e.message}")
     * }
     * ```
     */
    @Throws(IllegalArgumentException::class, IllegalStateException::class)
    fun calculateLayout(document: Document)

    /**
     * 특정 Paragraph 레이아웃 무효화
     *
     * 텍스트가 변경되었을 때 해당 Paragraph의 레이아웃을 다시 계산하도록 표시합니다.
     *
     * @param paragraph 무효화할 Paragraph
     * @throws IllegalArgumentException paragraph가 문서에 속하지 않는 경우
     *
     * 사용 예:
     * ```kotlin
     * try {
     *     layoutEngine.invalidate(paragraph)
     *     layoutEngine.calculateLayout(document)
     * } catch (e: IllegalArgumentException) {
     *     Log.e(TAG, "Paragraph not found in document: ${e.message}")
     * }
     * ```
     */
    @Throws(IllegalArgumentException::class)
    fun invalidate(paragraph: Paragraph)

    /**
     * Paragraph의 경계 사각형 가져오기
     *
     * 레이아웃 계산 결과에서 Paragraph의 화면 위치와 크기를 반환합니다.
     *
     * MVP: 간소화된 경계 반환
     * Phase 2: 정확한 텍스트 경계 계산
     *
     * @param paragraph 경계를 가져올 Paragraph
     * @return EMU 좌표계 기반 사각형
     * @throws IllegalArgumentException paragraph가 문서에 속하지 않는 경우
     * @throws IllegalStateException 레이아웃이 계산되지 않은 경우 (isLayoutValid() == false)
     *
     * 사용 예:
     * ```kotlin
     * if (!layoutEngine.isLayoutValid()) {
     *     layoutEngine.calculateLayout(document)
     * }
     * try {
     *     val bounds = layoutEngine.getParagraphBounds(paragraph)
     *     canvas.drawRect(bounds.toRectF(), paint)
     * } catch (e: IllegalStateException) {
     *     Log.e(TAG, "Layout not calculated: ${e.message}")
     * }
     * ```
     */
    @Throws(IllegalArgumentException::class, IllegalStateException::class)
    fun getParagraphBounds(paragraph: Paragraph): RectEMU

    /**
     * 레이아웃이 유효한지 확인
     *
     * @return 모든 요소의 레이아웃이 계산되었으면 true
     */
    fun isLayoutValid(): Boolean

    /**
     * 문서 전체 높이 가져오기
     *
     * 모든 Paragraph의 bounds를 합산하여 문서의 실제 높이를 반환합니다.
     * 이 값은 스크롤 최대값 계산에 사용됩니다.
     *
     * 계산 방식:
     * - 모든 Paragraph의 bounds.bottom 값 중 최댓값
     * - FIRST_PARAGRAPH_OFFSET_PT 포함
     *
     * MVP Phase 1: calculateLayout() 호출 후에만 정확한 값 반환
     * Phase 2+: 동적으로 갱신 (Paragraph 추가/삭제 시 자동 계산)
     *
     * @return 문서 전체 높이 (EMU 단위), 레이아웃 미계산 시 0
     */
    fun getDocumentHeight(): Int

    /**
     * 선택 영역의 정밀한 bounds를 계산합니다.
     *
     * Run 레벨에서 실제 텍스트 폭을 측정하여 정확한 selection bounds를 반환합니다.
     * Paragraph 전체 폭이 아닌, 선택된 텍스트의 실제 폭만 계산합니다.
     *
     * @param paragraph 선택 영역이 속한 Paragraph
     * @param startOffset Paragraph 내에서의 선택 시작 offset (inclusive)
     * @param endOffset Paragraph 내에서의 선택 종료 offset (exclusive)
     * @return 선택 영역의 정밀한 bounds (EMU 단위), 유효하지 않은 경우 null
     *
     * 반환값 null 조건:
     * - startOffset < 0 또는 endOffset < startOffset인 경우
     * - Paragraph가 비어있는 경우
     * - 레이아웃이 계산되지 않은 경우
     *
     * @since Phase 1.5 - Run-level precise bounds calculation
     *
     * 사용 예:
     * ```kotlin
     * val bounds = layoutEngine.getSelectionBounds(paragraph, startOffset, endOffset)
     * if (bounds != null) {
     *     val screenBounds = positionCalculator.documentToScreenRect(bounds)
     *     canvas.drawRect(screenBounds, selectionPaint)
     * } else {
     *     Log.w(TAG, "Invalid selection range or layout not calculated")
     * }
     * ```
     */
    fun getSelectionBounds(
        paragraph: Paragraph,
        startOffset: Int,
        endOffset: Int
    ): RectEMU?

    // ========================================================================
    // Line Layout Methods (DOCUNOTE-115)
    // ========================================================================

    /**
     * 특정 Paragraph의 줄 바꿈 레이아웃 결과 조회
     *
     * calculateLayout() 호출 후 캐싱된 줄 바꿈 결과를 반환한다.
     * PositionCalculatorImpl, RenderingPipeline에서 사용.
     *
     * DOCUNOTE-115 Stage 1: 기본 구현은 null 반환 (하위 호환성).
     * LayoutEngineImpl에서 lineLayoutCache 기반 구현 제공.
     *
     * @param paragraphId Paragraph UUID
     * @return ParagraphLineLayout 또는 null (레이아웃 미계산 시)
     *
     * @see com.starpiece.docunote.domain.layout.model.ParagraphLineLayout
     */
    fun getLineLayout(paragraphId: String): ParagraphLineLayout? = null

    // ========================================================================
    // Page Model Methods (v1.1 - DOCUNOTE-101)
    // ========================================================================

    /**
     * Get all pages in the document
     *
     * Returns a list of PageInfo objects representing each page in the document.
     * Pages are calculated based on PageSettings (pageHeight, margins) from each Section.
     *
     * v1.1 (DOCUNOTE-101): New method for multi-page document support.
     *
     * @return List of PageInfo objects, empty if layout not calculated
     *
     * Usage:
     * ```kotlin
     * val pages = layoutEngine.getPages()
     * for (page in pages) {
     *     println("Page ${page.pageNumber}: ${page.paragraphs.size} paragraphs")
     * }
     * ```
     *
     * @see PageInfo
     */
    fun getPages(): List<PageInfo> = emptyList()

    /**
     * Get the page containing a specific Y coordinate
     *
     * Finds which page contains the given document Y coordinate (EMU).
     *
     * v1.1 (DOCUNOTE-101): New method for page navigation.
     *
     * @param y Document Y coordinate (EMU)
     * @return PageInfo for the page containing y, or null if y is out of bounds
     *
     * Usage:
     * ```kotlin
     * val cursorY = 5_000_000 // EMU
     * val page = layoutEngine.getPageForY(cursorY)
     * if (page != null) {
     *     println("Cursor is on page ${page.pageNumber}")
     * }
     * ```
     */
    fun getPageForY(y: Int): PageInfo? = null

    /**
     * Get pages visible within the current viewport
     *
     * Returns a list of PageInfo objects that intersect with the given viewport.
     * Used for efficient rendering (only render visible pages).
     *
     * v1.1 (DOCUNOTE-101): New method for viewport-based page culling.
     * DOCUNOTE-149 Stage 1 (D7): RectF → Rectangle2D (Domain Layer 순수성 회복).
     *
     * @param viewport Visible area in content pixels (after reverse transform)
     *                 — Rectangle2D (Platform-agnostic, Domain Layer 타입)
     * @return List of PageInfo objects visible in the viewport
     *
     * Usage:
     * ```kotlin
     * val viewportState = viewportManager.captureViewportState()
     * val contentViewport = viewportState.getContentViewport()
     * val visiblePages = layoutEngine.getVisiblePages(Rectangle2D(
     *     contentViewport.left,
     *     contentViewport.top,
     *     contentViewport.right,
     *     contentViewport.bottom
     * ))
     * for (page in visiblePages) {
     *     renderPage(page)
     * }
     * ```
     */
    fun getVisiblePages(viewport: Rectangle2D): List<PageInfo> = emptyList()

    /**
     * Get total number of pages in the document
     *
     * v1.1 (DOCUNOTE-101): New method for page count display.
     *
     * @return Total page count, 0 if layout not calculated
     */
    fun getPageCount(): Int = 0
}
