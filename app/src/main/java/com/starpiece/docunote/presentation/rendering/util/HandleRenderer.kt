package com.starpiece.docunote.presentation.rendering.util

import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import com.starpiece.docunote.domain.layout.CoordinateSystem
import com.starpiece.docunote.domain.layout.model.ElementTransform
import com.starpiece.docunote.domain.layout.model.HandlePosition
import com.starpiece.docunote.domain.layout.model.RectEMU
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
                // NOTE: PointEMU.x/y(Long) → emuToPixel(Int) 호환을 위한 .toInt() 임시 변환 (Stage 2 영역에서 자연 해소).
                val px = CoordinateSystem.emuToPixel(point.x.toInt(), dpi)
                val py = CoordinateSystem.emuToPixel(point.y.toInt(), dpi)

                // 흰색 채우기 원 (배경)
                canvas.drawCircle(px, py, HANDLE_RADIUS_PX, handleFillPaint)
                // 파란색 테두리 원 (전경)
                canvas.drawCircle(px, py, HANDLE_RADIUS_PX, handlePaint)
            }
        }
    }

    /**
     * v2-호환 편집 핸들 렌더링 (bounds + transform 직접 path)
     *
     * Page-First Domain Model v2 의 [com.starpiece.docunote.domain.document.model.ShapeElement] /
     * [com.starpiece.docunote.domain.document.model.ImageElement] 는 [SelectableElement]
     * 인터페이스 구현을 폐기 (Stage 6 commit 04aa5b4) 하였으므로, v2 element 의 `bounds` /
     * `transform` 필드를 직접 인자로 받는 신규 오버로드를 제공합니다.
     *
     * # 도입 배경 (DOCUNOTE-158 Iteration 13 Stage 4 — RC-SHAPE-5 + RC-IMAGE-6)
     *
     * Stage 7 영역에서 v1 cascading 보존을 위해 [SelectableElement] 시그니처는 유지한 채
     * v2 element 위임 path 만 `NotImplementedError` stub 으로 보존되어 있었습니다 (RC-SHAPE-5 /
     * RC-IMAGE-6). 본 Iteration 13 Stage 4 에서 v2 element 의 `bounds` / `transform` 필드만
     * 사용하는 신규 오버로드를 추가하여 Pre-144 정합 (8 ResizeHandle + 1 RotationHandle) 의
     * SSoT DRY 위임 path 를 회복합니다.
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
                // NOTE: PointEMU.x/y(Long) → emuToPixel(Int) 호환을 위한 .toInt() 임시 변환 (Stage 2 영역에서 자연 해소).
                val px = CoordinateSystem.emuToPixel(point.x.toInt(), dpi)
                val py = CoordinateSystem.emuToPixel(point.y.toInt(), dpi)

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
