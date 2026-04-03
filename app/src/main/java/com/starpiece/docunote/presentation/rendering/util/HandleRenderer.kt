package com.starpiece.docunote.presentation.rendering.util

import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import com.starpiece.docunote.domain.layout.CoordinateSystem
import com.starpiece.docunote.domain.layout.model.SelectableElement

/**
 * 선택된 요소의 편집 핸들 렌더링 공유 유틸리티
 *
 * [SelectableElement]를 구현하는 모든 요소(ShapeElement, ImageElement 등)의
 * 편집 핸들을 동일한 스타일로 렌더링합니다.
 *
 * 추출 배경 (DOCUNOTE-114 Stage 3):
 * ShapeRenderer와 ImageRenderer에 동일한 renderHandles() 로직과 handle Paint 풀링이
 * 중복되어 있었습니다. DRY 원칙에 따라 공유 유틸리티로 추출하여
 * 핸들 렌더링 일관성을 보장하고 코드 중복을 제거합니다.
 *
 * 핸들 시각적 표현:
 * - 흰색 채우기 원 ([handleFillPaint]) + 파란색 테두리 원 ([handlePaint])
 * - 반경: [HANDLE_RADIUS_PX] (8px)
 * - 테두리 두께: [HANDLE_STROKE_WIDTH_PX] (2px)
 *
 * 렌더링 흐름:
 * 1. [CanvasTransformHelper.withElementTransform]으로 요소의 transform 적용
 * 2. [SelectableElement.getHandlePositions]에서 핸들 좌표 조회 (EMU)
 * 3. EMU -> Pixel 변환 후 흰색 원 + 파란색 원 순서로 렌더링
 *
 * Paint 풀링:
 * - [handlePaint], [handleFillPaint]를 인스턴스 필드로 유지하여 GC 압력을 제거합니다.
 * - 고정 스타일이므로 매 호출마다 재설정할 필요가 없습니다.
 *
 * 사용 예시:
 * ```kotlin
 * // ShapeRenderer 또는 ImageRenderer에서
 * private val handleRenderer = HandleRenderer()
 *
 * fun renderHandles(canvas: Canvas, element: SelectableElement) {
 *     handleRenderer.renderHandles(canvas, element, dpi)
 * }
 * ```
 *
 * @see SelectableElement
 * @see CanvasTransformHelper
 * @see com.starpiece.docunote.domain.layout.model.HandlePosition
 */
class HandleRenderer {

    companion object {
        /**
         * 편집 핸들 반경 (픽셀)
         *
         * 선택된 요소의 크기 조절 핸들 시각적 크기입니다.
         */
        const val HANDLE_RADIUS_PX = 8f

        /**
         * 편집 핸들 테두리 두께 (픽셀)
         */
        private const val HANDLE_STROKE_WIDTH_PX = 2f
    }

    // ========== Paint 풀링 (고정 스타일, GC 압력 제거) ==========

    /**
     * 편집 핸들 테두리 Paint (파란색 원)
     *
     * 선택된 요소의 핸들 테두리를 파란색 원으로 렌더링합니다.
     */
    private val handlePaint = Paint().apply {
        isAntiAlias = true
        color = Color.BLUE
        style = Paint.Style.STROKE
        strokeWidth = HANDLE_STROKE_WIDTH_PX
    }

    /**
     * 편집 핸들 채우기 Paint (흰색 원)
     *
     * 선택된 요소의 핸들 내부를 흰색으로 채웁니다.
     */
    private val handleFillPaint = Paint().apply {
        isAntiAlias = true
        color = Color.WHITE
        style = Paint.Style.FILL
    }

    // ========== 공개 API ==========

    /**
     * 선택된 요소의 편집 핸들 렌더링
     *
     * [SelectableElement.getHandlePositions]에서 반환된 모든 핸들 위치에
     * 흰색 채우기 + 파란색 테두리의 원을 그립니다.
     *
     * [CanvasTransformHelper.withElementTransform]을 사용하여
     * 요소의 이동/회전/스케일 변환을 자동 적용합니다.
     *
     * @param canvas Android Canvas (nativeCanvas)
     * @param element 선택된 요소 ([SelectableElement] 구현체: ShapeElement, ImageElement 등)
     * @param dpi 화면 DPI (EMU -> Pixel 변환용)
     */
    fun renderHandles(canvas: Canvas, element: SelectableElement, dpi: Float) {
        CanvasTransformHelper.withElementTransform(
            canvas = canvas,
            transform = element.transform,
            boundsEMU = element.bounds,
            dpi = dpi
        ) {
            val handles = element.getHandlePositions()
            for ((_, point) in handles) {
                val px = CoordinateSystem.emuToPixel(point.x, dpi)
                val py = CoordinateSystem.emuToPixel(point.y, dpi)

                // 흰색 채우기 원 (배경)
                canvas.drawCircle(px, py, HANDLE_RADIUS_PX, handleFillPaint)
                // 파란색 테두리 원 (전경)
                canvas.drawCircle(px, py, HANDLE_RADIUS_PX, handlePaint)
            }
        }
    }

    /**
     * Paint 리소스 정리
     *
     * Renderer 수명 종료 시 호출합니다.
     * Paint 객체의 내부 리소스를 해제합니다.
     */
    fun cleanup() {
        handlePaint.reset()
        handleFillPaint.reset()
    }
}
