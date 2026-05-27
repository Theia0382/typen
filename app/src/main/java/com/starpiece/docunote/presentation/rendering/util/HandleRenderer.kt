package com.starpiece.docunote.presentation.rendering.util

import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import com.starpiece.docunote.domain.layout.CoordinateSystem
import com.starpiece.docunote.domain.layout.model.ElementTransform
import com.starpiece.docunote.domain.layout.model.HandlePosition
import com.starpiece.docunote.domain.layout.model.RectEMU

/**
 * 선택된 요소의 편집 핸들 렌더링 공유 유틸리티
 *
 * ShapeElement, ImageElement 등 선택/변환 가능한 모든 요소의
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
 * 2. [HandlePosition.boundsHandlePositions]에서 핸들 좌표 계산 (EMU)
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
 * fun renderHandles(canvas: Canvas, element: ShapeElement) {
 *     handleRenderer.renderHandles(canvas, element.bounds, element.transform, dpi)
 * }
 * ```
 *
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
     * 편집 핸들 렌더링 (bounds + transform 직접 path)
     *
     * [com.starpiece.docunote.domain.document.model.ShapeElement] /
     * [com.starpiece.docunote.domain.document.model.ImageElement] 의 `bounds` /
     * `transform` 필드를 직접 인자로 받아 편집 핸들을 렌더링합니다.
     *
     * # 도입 배경 (DOCUNOTE-158 Iteration 13 Stage 4 — RC-SHAPE-5 + RC-IMAGE-6)
     *
     * v2 element 의 `bounds` / `transform` 필드만 사용하여
     * Pre-144 정합 (8 ResizeHandle + 1 RotationHandle) 의 SSoT DRY 위임 path 를 제공합니다.
     *
     * # Pre-144 정합 (UDQ_ITER13-6 = A)
     *
     * [HandlePosition.boundsHandlePositions] 가 반환하는 9 핸들 (8 ResizeHandle + 1 RotationHandle)
     * 을 동일 시각 (흰색 채우기 + 파란색 테두리 원) 으로 렌더링합니다.
     *
     * # 알고리즘
     *
     * 1. [CanvasTransformHelper.withElementTransform] 으로 element transform 적용
     * 2. [HandlePosition.boundsHandlePositions] 로 9 핸들 좌표 (EMU) 계산
     * 3. 각 핸들 좌표를 EMU → Pixel 변환 후 흰색 원 + 파란색 원 순서로 렌더링
     *
     * # Shape / Image 통합 SSoT (D_ITER13-3 = α)
     *
     * Shape + Image sibling 영역의 핸들 시각 동등성을 본 메서드 1 곳에서 보장합니다.
     * Linear shape (LINE / ARROW) 의 LINE_START / LINE_END 핸들은 [boundsHandlePositions]
     * 가 다루지 않으므로, linear shape 의 핸들 path 가 별도 필요한 경우 본 메서드와 분리된
     * 후속 path 가 도입됩니다 (Iteration 13 Stage 4 의 영역 외).
     *
     * @param canvas Android [Canvas] (nativeCanvas)
     * @param bounds 요소 바운딩 박스 (EMU 좌표) — v2 element 의 `bounds` 필드 직접 전달
     * @param transform 요소 transform — v2 element 의 `transform` 필드 직접 전달
     * @param dpi 화면 DPI (EMU → Pixel 변환용)
     *
     * @see HandlePosition.boundsHandlePositions
     * @see com.starpiece.docunote.domain.document.model.ShapeElement
     * @see com.starpiece.docunote.domain.document.model.ImageElement
     */
    fun renderHandles(
        canvas: Canvas,
        bounds: RectEMU,
        transform: ElementTransform,
        dpi: Float
    ) {
        CanvasTransformHelper.withElementTransform(
            canvas = canvas,
            transform = transform,
            boundsEMU = bounds,
            dpi = dpi
        ) {
            // Pre-144 정합 (UDQ_ITER13-6 = A): 8 ResizeHandle + 1 RotationHandle
            val handles = HandlePosition.boundsHandlePositions(bounds)
            for ((_, point) in handles) {
                // DOCUNOTE-163 Phase 1 Stage 2 (D5=A) — emuToPixel(Long) 격상 후 PointEMU(Long) 동형 호출 (변환 부재).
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
