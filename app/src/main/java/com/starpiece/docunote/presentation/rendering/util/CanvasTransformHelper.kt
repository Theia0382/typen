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
 * 원래 ShapeRenderer.withShapeTransform()에서 추출되었습니다.
 *
 * @see ElementTransform
 * @see com.starpiece.docunote.presentation.shape.rendering.ShapeRenderer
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
     *     boundsEMU = element.geometry.calculateBounds(),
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
            // DOCUNOTE-163 Phase 1 Stage 2 (D5=A) — emuToPixel(Long) 격상 후 RectEMU.centerX/Y(Long) 동형 호출 (변환 부재).
            val pivotX = CoordinateSystem.emuToPixel(boundsEMU.centerX, dpi)
            val pivotY = CoordinateSystem.emuToPixel(boundsEMU.centerY, dpi)
            // NOTE: transform.offsetX/Y(Int) → emuToPixel(Long) Int → Long 자동 widening (Stage 3 영역에서 offsetX/Y Long 격상 시 자연 해소).
            val offsetX = CoordinateSystem.emuToPixel(transform.offsetX.toLong(), dpi)
            val offsetY = CoordinateSystem.emuToPixel(transform.offsetY.toLong(), dpi)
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
     * [block]을 바로 실행하여 불필요한 오버헤드를 제거합니다.
     *
     * Transform 공식 (Content -> Screen):
     * ```
     * screenX = (contentX - offsetX) * scale
     * screenY = (contentY - offsetY) * scale
     * ```
     *
     * Canvas에서의 등가 연산:
     * ```
     * canvas.translate(-offsetX * scale, -offsetY * scale)
     * canvas.scale(scale, scale)
     * ```
     *
     * 사용 예시:
     * ```kotlin
     * CanvasTransformHelper.withViewportTransform(canvas, transformState) {
     *     shapeRenderer.renderLiveShape(canvas, type, start, end, style)
     * }
     * ```
     *
     * @param canvas Android Canvas (nativeCanvas)
     * @param transformState 줌/패닝 변환 상태
     * @param block Transform이 적용된 Canvas 위에서 실행할 렌더링 블록
     *
     * @see TransformState
     * @see withElementTransform
     */
    inline fun withViewportTransform(
        canvas: Canvas,
        transformState: TransformState,
        block: () -> Unit
    ) {
        val isIdentity = transformState.isIdentity()
        if (!isIdentity) {
            canvas.save()
            canvas.translate(
                -transformState.offsetX * transformState.scale,
                -transformState.offsetY * transformState.scale
            )
            canvas.scale(transformState.scale, transformState.scale)
        }
        block()
        if (!isIdentity) {
            canvas.restore()
        }
    }
}
