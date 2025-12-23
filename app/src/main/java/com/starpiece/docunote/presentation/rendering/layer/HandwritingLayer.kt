package com.starpiece.docunote.presentation.rendering.layer

import android.graphics.Canvas
import android.graphics.Rect
import android.util.Log
import com.starpiece.docunote.domain.document.model.Document
import com.starpiece.docunote.domain.document.model.DrawingElement
import com.starpiece.docunote.domain.handwriting.model.Stroke
import com.starpiece.docunote.domain.layout.CoordinateSystem
import com.starpiece.docunote.domain.layout.PositionCalculator
import com.starpiece.docunote.domain.layout.TransformState
import com.starpiece.docunote.presentation.handwriting.rendering.HandwritingRenderer

/**
 * 손글씨 렌더링 레이어
 *
 * 책임:
 * - Document의 DrawingElement 렌더링
 * - HandwritingRenderer 사용
 * - 실시간 스트로크 렌더링 (getCurrentStroke)
 *
 * Phase 2 구현:
 * - RenderingPipeline.renderHandwritingLayer() 로직 래핑
 * - MainEditorView.renderLiveStroke() 로직 이전
 * - ViewportManager와 통합 (화면 밖 DrawingElement 스킵)
 *
 * v1.1 Update (DOCUNOTE-101 Stage 6):
 * - Added Transform support via render(canvas, viewport, dpi, transformState)
 * - Canvas.save/scale/translate/restore pattern for zoom/pan
 * - Backward compatible: render(canvas, viewport, dpi) delegates with IDENTITY
 *
 * 최적화:
 * - DrawingElement.bounds와 viewport 교차 검사
 * - 실시간 스트로크 캐싱 안 함 (동적 변화)
 *
 * 사용 예:
 * ```kotlin
 * val handwritingLayer = HandwritingLayer(
 *     document = document,
 *     handwritingRenderer = handwritingRenderer,
 *     positionCalculator = positionCalculator,
 *     getCurrentStroke = { strokeEngine.getCurrentStroke() }
 * )
 * layerManager.addLayer(handwritingLayer)
 *
 * // With transform (v1.1)
 * handwritingLayer.render(canvas, viewport, dpi, transformState)
 * ```
 *
 * @property document 렌더링할 Document
 * @property handwritingRenderer 손글씨 렌더러
 * @property positionCalculator 좌표 변환기
 * @property getCurrentStroke 실시간 스트로크 조회 함수
 */
class HandwritingLayer(
    private val document: Document,
    private val handwritingRenderer: HandwritingRenderer,
    private val positionCalculator: PositionCalculator,
    private val getCurrentStroke: () -> Stroke?
) : Layer {

    companion object {
        private const val TAG = "HandwritingLayer"
    }

    override val id: String = "handwriting_layer"
    override val zOrder: Int = 200  // 손글씨는 텍스트 위
    override var isVisible: Boolean = true

    private var isDirty: Boolean = true

    /**
     * 레이어 렌더링 (Legacy - without Transform)
     *
     * RenderingPipeline.renderHandwritingLayer()와
     * MainEditorView.renderLiveStroke()에서 로직 이전.
     * Delegates to render(canvas, viewport, dpi, TransformState.IDENTITY).
     *
     * @param canvas Android Canvas 객체
     * @param viewport 가시 영역 (픽셀 좌표)
     * @param dpi 화면 DPI (EMU → Pixel 변환용)
     */
    override fun render(canvas: Canvas, viewport: Rect, dpi: Float) {
        render(canvas, viewport, dpi, TransformState.IDENTITY)
    }

    /**
     * 레이어 렌더링 (with Transform support)
     *
     * v1.1 Update (DOCUNOTE-101 Stage 6):
     * - Added TransformState parameter for zoom/pan support
     * - Applies Canvas.save/scale/translate/restore pattern
     *
     * @param canvas Android Canvas 객체
     * @param viewport 가시 영역 (픽셀 좌표)
     * @param dpi 화면 DPI (EMU → Pixel 변환용)
     * @param transformState Transform state for zoom/pan
     *
     * Transform 적용 순서:
     * 1. canvas.save()
     * 2. canvas.scale(transformState.scale, transformState.scale)
     * 3. canvas.translate(-transformState.offsetX, -transformState.offsetY)
     * 4. 콘텐츠 렌더링 (Content 좌표계)
     * 5. canvas.restore()
     */
    override fun render(canvas: Canvas, viewport: Rect, dpi: Float, transformState: TransformState) {
        if (!isVisible) {
            Log.d(TAG, "render() - layer not visible, skipping")
            return
        }

        try {
            // Apply transform if not identity
            val hasTransform = !transformState.isIdentity()
            if (hasTransform) {
                canvas.save()
                canvas.scale(transformState.scale, transformState.scale)
                canvas.translate(-transformState.offsetX, -transformState.offsetY)
                Log.d(TAG, "render() - applied transform: scale=${transformState.scale}, offset=(${transformState.offsetX}, ${transformState.offsetY})")
            }

            // 1. 완성된 DrawingElement 렌더링
            renderCompletedDrawings(canvas, viewport, dpi)

            // 2. 실시간 스트로크 렌더링 (그리는 중)
            renderLiveStroke(canvas)

            // Restore canvas if transform was applied
            if (hasTransform) {
                canvas.restore()
            }

            // 3. Dirty 플래그 초기화
            isDirty = false

            Log.d(TAG, "render() - completed successfully")
        } catch (e: Exception) {
            Log.e(TAG, "Failed to render handwriting layer", e)
        }
    }

    /**
     * 레이어 무효화
     *
     * 손글씨 변경 시 호출됩니다.
     */
    override fun invalidate() {
        isDirty = true
        Log.d(TAG, "invalidate() - layer marked as dirty")
    }

    /**
     * 레이어 정리
     *
     * HandwritingRenderer 캐시 정리 등
     */
    override fun cleanup() {
        // HandwritingRenderer 정리 (필요 시)
        // handwritingRenderer.cleanup()
        Log.d(TAG, "cleanup() - layer cleaned up")
    }

    /**
     * 완성된 DrawingElement 렌더링
     *
     * RenderingPipeline.renderHandwritingLayer() 로직 개선:
     * - ViewportManager와 통합 (Paragraph bounds 기반 스킵)
     * - DrawingElement.bounds와 viewport 교차 검사
     *
     * 책임:
     * - Document의 모든 Section, Paragraph를 순회
     * - DrawingElement를 찾아서 HandwritingRenderer에 위임
     * - Viewport 밖 요소는 스킵 (최적화)
     *
     * @param canvas Android Canvas 객체
     * @param viewport 가시 영역 (픽셀 좌표)
     * @param dpi 화면 DPI (EMU → Pixel 변환용)
     */
    private fun renderCompletedDrawings(canvas: Canvas, viewport: Rect, dpi: Float) {
        var drawingElementCount = 0

        Log.d(TAG, "renderCompletedDrawings() - start")

        // 모든 Section, Paragraph를 순회
        document.sections.forEach { section ->
            section.paragraphs.forEach { paragraph ->
                // Paragraph의 모든 요소 검사
                paragraph.elements.forEach { element ->
                    // DrawingElement만 처리
                    if (element is DrawingElement) {
                        // 빈 DrawingElement 스킵
                        if (element.isEmpty()) {
                            return@forEach
                        }

                        // Viewport 교차 검사 (최적화)
                        if (!isInViewport(element, viewport, dpi)) {
                            Log.d(TAG, "renderCompletedDrawings() - skipping DrawingElement ${element.id} (outside viewport)")
                            return@forEach
                        }

                        // DrawingElement 렌더링
                        try {
                            handwritingRenderer.renderDrawingElement(canvas, element)
                            drawingElementCount++

                            Log.d(TAG, "renderCompletedDrawings() - rendered DrawingElement: id=${element.id}, strokes=${element.getStrokeCount()}")
                        } catch (e: Exception) {
                            Log.e(TAG, "renderCompletedDrawings() - failed to render DrawingElement: ${element.id}", e)
                        }
                    }
                }
            }
        }

        Log.d(TAG, "renderCompletedDrawings() - completed, drawingElements=$drawingElementCount")
    }

    /**
     * 실시간 스트로크 렌더링
     *
     * MainEditorView.renderLiveStroke() 로직 이전:
     * - getCurrentStroke() 조회
     * - HandwritingRenderer.renderLiveStroke() 호출
     * - 캐싱하지 않음 (동적 변화)
     *
     * 책임:
     * - 그리는 중인 스트로크 실시간 렌더링
     * - 빈 스트로크 스킵
     * - 60fps 목표 (16ms per frame)
     *
     * @param canvas Android Canvas 객체
     */
    private fun renderLiveStroke(canvas: Canvas) {
        // 현재 그리는 중인 스트로크 조회
        val currentStroke = getCurrentStroke() ?: return

        // 빈 스트로크 스킵
        if (currentStroke.isEmpty()) {
            return
        }

        try {
            handwritingRenderer.renderLiveStroke(canvas, currentStroke)

            Log.d(TAG, "renderLiveStroke() - rendered live stroke, points=${currentStroke.getPointCount()}")
        } catch (e: Exception) {
            Log.e(TAG, "renderLiveStroke() - failed to render live stroke", e)
        }
    }

    /**
     * DrawingElement가 Viewport 내에 있는지 검사
     *
     * 최적화: 화면 밖 DrawingElement 스킵
     *
     * @param element DrawingElement
     * @param viewport 가시 영역 (픽셀 좌표)
     * @param dpi 화면 DPI (EMU → Pixel 변환용)
     * @return true면 viewport 내에 있음
     */
    private fun isInViewport(element: DrawingElement, viewport: Rect, dpi: Float): Boolean {
        val bounds = element.bounds
        if (bounds.isEmpty()) {
            return false
        }

        // EMU → Pixel 변환
        val left = CoordinateSystem.emuToPixel(bounds.left, dpi)
        val top = CoordinateSystem.emuToPixel(bounds.top, dpi)
        val right = CoordinateSystem.emuToPixel(bounds.right, dpi)
        val bottom = CoordinateSystem.emuToPixel(bounds.bottom, dpi)

        // 교차 검사 (Rect.intersects)
        val intersects = left < viewport.right &&
                right > viewport.left &&
                top < viewport.bottom &&
                bottom > viewport.top

        Log.d(TAG, "isInViewport() - element=${element.id}, bounds=(left=$left, top=$top, right=$right, bottom=$bottom), viewport=$viewport, intersects=$intersects")

        return intersects
    }
}
