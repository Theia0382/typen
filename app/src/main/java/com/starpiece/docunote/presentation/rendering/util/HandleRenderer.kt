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
 * - 반지름·테두리 두께는 화면 dp 규격이다 — 호출부가 표시 시점 배율로 역보정해 [renderHandles]
 *   의 `chrome` 인자로 매 호출 주입한다(zoom 무관 화면 상수 크기).
 *
 * 렌더링 흐름:
 * 1. [CanvasTransformHelper.withElementTransform]으로 요소의 transform 적용
 * 2. bounds 4변 테두리(선택 영역 시각화)를 EMU -> Pixel 변환 후 렌더링
 * 3. [HandlePosition.boundsHandlePositions]에서 핸들 좌표 계산 (EMU — 변 중점 포함 여부는 호출자가 정한다)
 * 4. EMU -> Pixel 변환 후 흰색 원 + 파란색 원 순서로 렌더링
 *
 * 테두리와 핸들 모두 [CanvasTransformHelper.withElementTransform] 블록 안에서 그려지므로
 * 회전된 요소의 테두리 사각형도 핸들과 함께 자동으로 회전 정합됩니다.
 *
 * Paint 풀링:
 * - [handlePaint], [handleFillPaint], [boundsBorderPaint] 를 인스턴스 필드로 유지하여 GC 압력을
 *   제거합니다.
 * - 색·style 은 고정이라 매 호출마다 재설정할 필요가 없지만, 두께는 화면 상수라 [renderHandles]
 *   호출마다 주입된 `chrome` 값으로 재설정합니다(zoom 무관 화면 크기 유지).
 *
 * 사용 예시:
 * ```kotlin
 * // ShapeRenderer 또는 ImageRenderer에서
 * private val handleRenderer = HandleRenderer()
 *
 * fun renderHandles(canvas: Canvas, element: ShapeElement, chrome: ResolvedHandleChrome) {
 *     handleRenderer.renderHandles(canvas, element.bounds, element.transform, dpi, chrome, includeEdgeMidpoints = true)
 * }
 * ```
 *
 * @see CanvasTransformHelper
 * @see com.starpiece.docunote.domain.layout.model.HandlePosition
 */
class HandleRenderer {

    // ========== Paint 풀링 (색·style 고정, 두께는 매 호출 주입값으로 재설정, GC 압력 제거) ==========

    /**
     * 편집 핸들 테두리 Paint (파란색 원)
     *
     * 선택된 요소의 핸들 테두리를 파란색 원으로 렌더링합니다.
     */
    private val handlePaint = Paint().apply {
        isAntiAlias = true
        color = ElementChromeColors.CHROME_ARGB
        style = Paint.Style.STROKE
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
        color = ElementChromeColors.CHROME_ARGB
        style = Paint.Style.STROKE
    }

    // ========== 공개 API ==========

    /**
     * 편집 핸들 렌더링 (bounds + transform 직접 path)
     *
     * [com.starpiece.docunote.domain.document.model.ShapeElement] /
     * [com.starpiece.docunote.domain.document.model.ImageElement] 의 `bounds` /
     * `transform` 필드를 직접 인자로 받아 편집 핸들을 렌더링합니다.
     *
     * element 의 `bounds` / `transform` 필드만 사용하여 선택 핸들(꼭짓점 4 · 변 중점 4 · 회전 1, 변 중점은
     * [includeEdgeMidpoints] 일 때)의 SSoT DRY 위임 path 를 제공합니다.
     *
     * [HandlePosition.boundsHandlePositions] 가 반환하는 핸들(도형 · 이미지 축에 나란한 crop 의 이미지는 9, 기운 crop 의
     * 이미지는 꼭짓점 4 + 회전 5)을 동일 시각 (흰색 채우기 + 파란색 테두리 원) 으로 렌더링합니다.
     *
     * # 알고리즘
     *
     * 1. [CanvasTransformHelper.withElementTransform] 으로 element transform 적용
     * 2. bounds 4변 테두리 (선택 영역 시각화) 를 EMU → Pixel 변환 후 파란색 실선으로 렌더링
     * 3. [HandlePosition.boundsHandlePositions] 로 핸들 좌표 (EMU) 계산 — [includeEdgeMidpoints] 를 그대로 넘겨 판정과 같은 집합
     * 4. 각 핸들 좌표를 EMU → Pixel 변환 후 흰색 원 + 파란색 원 순서로 렌더링
     *
     * 테두리와 핸들이 동일 [CanvasTransformHelper.withElementTransform] 블록 안에서 그려지므로
     * 회전된 element 의 테두리 사각형도 핸들과 함께 자동 회전 정합됩니다.
     *
     * # Shape / Image 통합 SSoT
     *
     * Shape + Image 의 핸들 시각 동등성을 본 메서드 1 곳에서 보장합니다. 선 · 화살표도 같은 9 핸들을 그립니다 —
     * [HandlePosition.LINE_START] / [HandlePosition.LINE_END] 는 [HandlePosition.boundsHandlePositions] 집합에 없고
     * 선택 핸들로 그리지 않습니다.
     *
     * # Transform pivot
     *
     * transform(회전/스케일)의 pivot 은 [bounds]의 중심이며, 선택 테두리·핸들 위치도 모두
     * [bounds] 기준이다. Image 의 경우 [bounds]는 crop rect 이므로 committed 본체 렌더와
     * 동일 pivot(bounds.center)으로 정합하고, crop 이 없으면 [bounds]가 곧 source rect 다.
     *
     * @param canvas Android [Canvas] (nativeCanvas)
     * @param bounds 요소 바운딩 박스 (EMU 좌표) — element 의 `bounds` 필드 직접 전달. 선택 테두리·
     *   핸들 위치·transform pivot 의 단일 기준.
     * @param transform 요소 transform — element 의 `transform` 필드 직접 전달
     * @param dpi 화면 DPI (EMU → Pixel 변환용)
     * @param chrome 호출부가 화면 dp 규격을 표시 시점 배율로 역보정해 넘기는 시각 규격.
     * @param includeEdgeMidpoints 변 중점 4 핸들을 그리는가 — 도형은 참, 이미지는 `ImageCrop?.isAlignedToImageAxes`
     *   (판정 쪽 `ElementTransformController.findHandleAt` 과 같은 술어). 기본값을 두지 않는다 — 판정과 그림의 집합이 갈라지지
     *   않게 호출자가 정한다.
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
        chrome: ResolvedHandleChrome,
        includeEdgeMidpoints: Boolean
    ) {
        // 두께는 화면 상수라 호출마다 주입값으로 재설정한다(색·style 은 필드 초기화 시점 고정).
        handlePaint.strokeWidth = chrome.handleStrokeWidthPx
        boundsBorderPaint.strokeWidth = chrome.boundsBorderStrokeWidthPx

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

            // 꼭짓점 · 변 중점(includeEdgeMidpoints) · 회전 핸들 — 회전 오프셋도 화면 상수(chrome) 를 그대로 쓴다.
            val handles = HandlePosition.boundsHandlePositions(bounds, chrome.rotationHandleOffsetEmu, includeEdgeMidpoints)
            for ((_, point) in handles) {
                // emuToPixel(Long) 시그니처와 PointEMU(Long) 동형 호출.
                renderHandleCircle(
                    canvas,
                    CoordinateSystem.emuToPixel(point.x, dpi),
                    CoordinateSystem.emuToPixel(point.y, dpi),
                    chrome
                )
            }
        }
    }

    /**
     * 핸들 원 하나 — 흰색 채우기 원 위에 파란색 테두리 원. 좌표는 [canvas] 의 현재 좌표계(px).
     *
     * [renderHandles] 의 선택 핸들과 crop 미리보기의 회전 핸들이 함께 쓴다 — 두 화면의 핸들 원 모양 · 크기가 같다.
     *
     * @param canvas Android [Canvas].
     * @param centerX 원 중심 x(px).
     * @param centerY 원 중심 y(px).
     * @param chrome 표시 시점 배율로 역보정된 반지름 · 테두리 두께.
     */
    fun renderHandleCircle(canvas: Canvas, centerX: Float, centerY: Float, chrome: ResolvedHandleChrome) {
        handlePaint.strokeWidth = chrome.handleStrokeWidthPx
        // 흰색 채우기 원 (배경)
        canvas.drawCircle(centerX, centerY, chrome.handleRadiusPx, handleFillPaint)
        // 파란색 테두리 원 (전경)
        canvas.drawCircle(centerX, centerY, chrome.handleRadiusPx, handlePaint)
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
