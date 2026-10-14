package com.starpiece.docunote.presentation.rendering.util

import android.graphics.Canvas
import com.starpiece.docunote.domain.layout.CoordinateSystem
import com.starpiece.docunote.domain.layout.TransformState
import com.starpiece.docunote.domain.layout.model.ElementTransform
import com.starpiece.docunote.domain.layout.model.RectEMU

/**
 * Canvas에 [ElementTransform]을 적용하는 공유 유틸리티
 *
 * Shape, Image 등 [ElementTransform]을 가지는 모든 요소의 Canvas 렌더링에서
 * 동일한 transform 적용 로직을 재사용할 수 있도록 추출한 헬퍼입니다.
 *
 * Canvas transform 적용 순서: translate -> rotate -> scale
 * (포인트에는 역순 적용: scale -> rotate(원본 중심) -> translate)
 *
 * 항등 변환([ElementTransform.isIdentity])인 경우 [Canvas.save]/[Canvas.restore] 없이
 * [block]을 바로 실행하여 불필요한 오버헤드를 제거합니다.
 *
 * 원래 ShapeRendererImpl.withShapeTransform()에서 추출되었습니다.
 *
 * @see ElementTransform
 * @see com.starpiece.docunote.presentation.shape.rendering.ShapeRendererImpl
 */
object CanvasTransformHelper {

    /**
     * [ElementTransform]을 Canvas에 적용한 뒤 [block]을 실행합니다.
     *
     * Transform이 identity(기본값)이면 save/restore 없이 바로 실행합니다.
     * 회전과 스케일의 pivot은 [boundsEMU]의 중심점을 사용합니다.
     *
     * 사용 예시:
     * ```kotlin
     * CanvasTransformHelper.withElementTransform(
     *     canvas = nativeCanvas,
     *     transform = element.transform,
     *     boundsEMU = element.bounds,
     *     dpi = dpi
     * ) {
     *     // transform이 적용된 Canvas 위에서 렌더링
     *     canvas.drawPath(path, paint)
     * }
     * ```
     *
     * @param canvas Android Canvas (nativeCanvas)
     * @param transform 적용할 아핀 변환
     * @param boundsEMU 요소의 바운딩 박스 (EMU). 회전/스케일의 pivot 계산에 사용
     * @param dpi 화면 DPI (EMU -> Pixel 변환용)
     * @param block Transform이 적용된 Canvas 위에서 실행할 렌더링 블록
     */
    inline fun withElementTransform(
        canvas: Canvas,
        transform: ElementTransform,
        boundsEMU: RectEMU,
        dpi: Float,
        block: () -> Unit
    ) {
        val hasTransform = !transform.isIdentity()
        if (hasTransform) {
            canvas.save()
            // emuToPixel(Long) 시그니처와 RectEMU.centerX/Y(Long) 동형 호출.
            val pivotX = CoordinateSystem.emuToPixel(boundsEMU.centerX, dpi)
            val pivotY = CoordinateSystem.emuToPixel(boundsEMU.centerY, dpi)
            // ElementTransform.offsetX/Y(Long) 동형 호출.
            val offsetX = CoordinateSystem.emuToPixel(transform.offsetX, dpi)
            val offsetY = CoordinateSystem.emuToPixel(transform.offsetY, dpi)
            canvas.translate(offsetX, offsetY)
            if (transform.rotation != 0f) {
                canvas.rotate(transform.rotation, pivotX, pivotY)
            }
            if (transform.scaleX != 1f || transform.scaleY != 1f) {
                canvas.scale(transform.scaleX, transform.scaleY, pivotX, pivotY)
            }
        }
        block()
        if (hasTransform) {
            canvas.restore()
        }
    }

    /**
     * [TransformState]의 줌/패닝 변환을 Canvas에 적용한 뒤 [block]을 실행합니다.
     *
     * Content -> Screen 좌표 변환을 위한 Canvas Transform 패턴입니다.
     * ShapeLayer, ImageLayer 등에서 반복되던 동일한 save/translate/scale/restore
     * 패턴을 공통화합니다.
     *
     * 항등 변환([TransformState.isIdentity])인 경우 save/restore 없이
     * [block]을 바로 실행하여 불필요한 오버헤드를 제거합니다 (120Hz short-circuit).
     *
     * ## Forward 산식 단일 권위 ([TransformState.contentToScreen] 소비)
     *
     * Canvas 합성은 점변환 [TransformState.contentToScreen] (4-arg, center-pivot) 과 동일한
     * forward 모델을 인코딩한다. pivot `(pivotScreenX, pivotScreenY)` 가 scale-불변 고정점을
     * 정의하며, default `0f` 는 origin=0 (pivot-naive) forward 와 동치다.
     *
     * Transform 공식 (Content -> Screen, center-pivot):
     * ```
     * screenX = (contentX - offsetX) * scale + pivotScreenX * (1 - scale)
     * screenY = (contentY - offsetY) * scale + pivotScreenY * (1 - scale)
     * ```
     *
     * Canvas에서의 등가 연산:
     * ```
     * canvas.translate(-offsetX * scale + pivotScreenX * (1 - scale),
     *                  -offsetY * scale + pivotScreenY * (1 - scale))
     * canvas.scale(scale, scale)
     * ```
     *
     * (`translate` 후 `scale` 순서이므로 임의의 content 점 `c` 에 대해
     * `screen = translate + scale * c = (c - offset) * scale + pivot * (1 - scale)` 로
     * 점변환 산식과 일치한다.)
     *
     * 사용 예시:
     * ```kotlin
     * CanvasTransformHelper.withViewportTransform(canvas, transformState) {
     *     shapeRenderer.renderLiveShape(canvas, type, start, end, style, mediaContext)
     * }
     * ```
     *
     * @param canvas Android Canvas (nativeCanvas)
     * @param transformState 줌/패닝 변환 상태
     * @param pivotScreenX center-pivot screen-px X (기본 `0f` — origin=0 forward 와 동치).
     * @param pivotScreenY center-pivot screen-px Y (기본 `0f`).
     * @param block Transform이 적용된 Canvas 위에서 실행할 렌더링 블록
     *
     * @see TransformState
     * @see TransformState.contentToScreen
     * @see withElementTransform
     */
    inline fun withViewportTransform(
        canvas: Canvas,
        transformState: TransformState,
        pivotScreenX: Float = 0f,
        pivotScreenY: Float = 0f,
        block: () -> Unit
    ) {
        val isIdentity = transformState.isIdentity()
        if (!isIdentity) {
            canvas.save()
            val scale = transformState.scale
            canvas.translate(
                -transformState.offsetX * scale + pivotScreenX * (1f - scale),
                -transformState.offsetY * scale + pivotScreenY * (1f - scale)
            )
            canvas.scale(scale, scale)
        }
        block()
        if (!isIdentity) {
            canvas.restore()
        }
    }
}
