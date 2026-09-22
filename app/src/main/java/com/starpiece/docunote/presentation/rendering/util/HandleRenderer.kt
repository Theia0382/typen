package com.starpiece.docunote.presentation.rendering.util

import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import com.starpiece.docunote.domain.layout.CoordinateSystem
import com.starpiece.docunote.domain.layout.model.ElementTransform
import com.starpiece.docunote.domain.layout.model.HandlePosition
import com.starpiece.docunote.domain.layout.model.RectEMU
import com.starpiece.docunote.presentation.rendering.ResolvedHandleChrome

/**
 * 선택된 요소의 편집 핸들 렌더링 공유 유틸리티
 *
 * ShapeElement, ImageElement 등 선택/변환 가능한 모든 요소의
 * 편집 핸들을 동일한 스타일로 렌더링합니다.
 *
 * ShapeRenderer와 ImageRenderer에 동일한 renderHandles() 로직과 handle Paint 풀링이
 * 중복되어 있었으므로 DRY 원칙에 따라 공유 유틸리티로 추출하여
 * 핸들 렌더링 일관성을 보장하고 코드 중복을 제거합니다.
 *
 * 핸들 시각적 표현:
 * - 선택 영역 테두리: bounds 4변 파란색 실선 ([boundsBorderPaint])
 * - 흰색 채우기 원 ([handleFillPaint]) + 파란색 테두리 원 ([handlePaint])
 * - 반경: [HANDLE_RADIUS_PX] (8px)
 * - 테두리 두께: [HANDLE_STROKE_WIDTH_PX] (2px)
 *
 * 렌더링 흐름:
 * 1. [CanvasTransformHelper.withElementTransform]으로 요소의 transform 적용
 * 2. bounds 4변 테두리(선택 영역 시각화)를 EMU -> Pixel 변환 후 렌더링
 * 3. [HandlePosition.boundsHandlePositions]에서 핸들 좌표 계산 (EMU)
 * 4. EMU -> Pixel 변환 후 흰색 원 + 파란색 원 순서로 렌더링
 *
 * 테두리와 핸들 모두 [CanvasTransformHelper.withElementTransform] 블록 안에서 그려지므로
 * 회전된 요소의 테두리 사각형도 핸들과 함께 자동으로 회전 정합됩니다.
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
 * fun renderHandles(canvas: Canvas, element: ShapeElement, chrome: ResolvedHandleChrome) {
 *     handleRenderer.renderHandles(canvas, element.bounds, element.transform, dpi, chrome)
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

        /**
         * 선택 영역 테두리 선 두께 (픽셀)
         *
         * 핸들 테두리보다 얇게 하여 핸들 원이 시각적으로 강조되도록 합니다.
         */
        private const val BOUNDS_BORDER_STROKE_WIDTH_PX = 1.5f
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

    /**
     * 선택 영역 테두리 Paint (파란색 실선 사각형)
     *
     * 선택된 요소의 bounds 4변을 파란색 실선으로 렌더링하여
     * 어떤 영역이 선택되었는지(조작 대상)를 시각적으로 표시합니다.
     */
    private val boundsBorderPaint = Paint().apply {
        isAntiAlias = true
        color = Color.BLUE
        style = Paint.Style.STROKE
        strokeWidth = BOUNDS_BORDER_STROKE_WIDTH_PX
    }

    // ========== 공개 API ==========

    /**
     * 편집 핸들 렌더링 (bounds + transform 직접 path)
     *
     * [com.starpiece.docunote.domain.document.model.ShapeElement] /
     * [com.starpiece.docunote.domain.document.model.ImageElement] 의 `bounds` /
     * `transform` 필드를 직접 인자로 받아 편집 핸들을 렌더링합니다.
     *
     * element 의 `bounds` / `transform` 필드만 사용하여
     * (8 ResizeHandle + 1 RotationHandle) 의 SSoT DRY 위임 path 를 제공합니다.
     *
     * [HandlePosition.boundsHandlePositions] 가 반환하는 9 핸들 (8 ResizeHandle + 1 RotationHandle)
     * 을 동일 시각 (흰색 채우기 + 파란색 테두리 원) 으로 렌더링합니다.
     *
     * # 알고리즘
     *
     * 1. [CanvasTransformHelper.withElementTransform] 으로 element transform 적용
     * 2. bounds 4변 테두리 (선택 영역 시각화) 를 EMU → Pixel 변환 후 파란색 실선으로 렌더링
     * 3. [HandlePosition.boundsHandlePositions] 로 9 핸들 좌표 (EMU) 계산
     * 4. 각 핸들 좌표를 EMU → Pixel 변환 후 흰색 원 + 파란색 원 순서로 렌더링
     *
     * 테두리와 핸들이 동일 [CanvasTransformHelper.withElementTransform] 블록 안에서 그려지므로
     * 회전된 element 의 테두리 사각형도 핸들과 함께 자동 회전 정합됩니다.
     *
     * # Shape / Image 통합 SSoT
     *
     * Shape + Image 의 핸들 시각 동등성을 본 메서드 1 곳에서 보장합니다.
     * Linear shape (LINE / ARROW) 의 LINE_START / LINE_END 핸들은 [boundsHandlePositions]
     * 가 다루지 않으므로, linear shape 의 핸들 path 가 별도 필요한 경우 본 메서드와 분리된
     * 후속 path 가 도입됩니다.
     *
     * # Transform pivot
     *
     * transform(회전/스케일)의 pivot 은 [bounds]의 중심이며, 선택 테두리·9 핸들 위치도 모두
     * [bounds] 기준이다. Image 의 경우 [bounds]는 가시 crop-window 이므로 committed 본체 렌더와
     * 동일 pivot(bounds.center)으로 정합하고, crop 이 없으면 [bounds]가 곧 full frame 이다.
     *
     * @param canvas Android [Canvas] (nativeCanvas)
     * @param bounds 요소 바운딩 박스 (EMU 좌표) — element 의 `bounds` 필드 직접 전달. 선택 테두리·
     *   9 핸들 위치·transform pivot 의 단일 기준.
     * @param transform 요소 transform — element 의 `transform` 필드 직접 전달
     * @param dpi 화면 DPI (EMU → Pixel 변환용)
     * @param chrome 호출부가 화면 dp 규격을 표시 시점 배율로 역보정해 넘기는 시각 규격.
     *
     * @see HandlePosition.boundsHandlePositions
     * @see com.starpiece.docunote.domain.document.model.ShapeElement
     * @see com.starpiece.docunote.domain.document.model.ImageElement
     */
    fun renderHandles(
        canvas: Canvas,
        bounds: RectEMU,
        transform: ElementTransform,
        dpi: Float,
        chrome: ResolvedHandleChrome
    ) {
        CanvasTransformHelper.withElementTransform(
            canvas = canvas,
            transform = transform,
            boundsEMU = bounds,
            dpi = dpi
        ) {
            // 선택 영역 테두리 (bounds 4변 파란색 실선) — 핸들보다 먼저 그려 핸들이 위에 오도록.
            // transform 이 이미 블록에 적용되어 회전 element 의 테두리도 자동 회전 정합.
            val borderLeft = CoordinateSystem.emuToPixel(bounds.left, dpi)
            val borderTop = CoordinateSystem.emuToPixel(bounds.top, dpi)
            val borderRight = CoordinateSystem.emuToPixel(bounds.right, dpi)
            val borderBottom = CoordinateSystem.emuToPixel(bounds.bottom, dpi)
            canvas.drawRect(borderLeft, borderTop, borderRight, borderBottom, boundsBorderPaint)

            // 8 ResizeHandle + 1 RotationHandle
            val handles = HandlePosition.boundsHandlePositions(bounds, HandlePosition.ROTATION_HANDLE_OFFSET.toLong())
            for ((_, point) in handles) {
                // emuToPixel(Long) 시그니처와 PointEMU(Long) 동형 호출.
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
        boundsBorderPaint.reset()
    }
}
