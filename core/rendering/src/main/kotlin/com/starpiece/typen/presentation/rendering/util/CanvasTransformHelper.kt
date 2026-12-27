package com.starpiece.typen.presentation.rendering.util

import android.graphics.Canvas
import android.graphics.Matrix
import com.starpiece.typen.core.document.geometry.CoordinateSystem
import com.starpiece.typen.core.document.geometry.ElementTransform
import com.starpiece.typen.core.document.geometry.RectEMU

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
 * @see com.starpiece.typen.presentation.shape.rendering.ShapeRendererImpl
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
     * [withElementTransform] 이 Canvas 에 거는 변환과 같은 행렬 — element 로컬 px 를 호출 Canvas 좌표(page-local px)로
     * 보낸다. 변환 블록 밖에서 element 로컬 점을 사상해야 하는 그리기(예: crop 미리보기의 source rect 밖 dim)가 쓴다.
     *
     * [withElementTransform] 의 순서(translate → rotate(pivot) → scale(pivot))를 그대로 앞에 곱한다 — 점에는 scale →
     * rotate → translate 순서로 걸린다.
     *
     * @param transform 적용할 아핀 변환.
     * @param boundsEMU 요소의 바운딩 박스 (EMU) — 회전 · 스케일 pivot.
     * @param dpi EMU → Pixel 환산 DPI.
     * @param out 결과를 담을 행렬(덮어쓴다).
     * @return [out].
     */
    fun elementMatrix(transform: ElementTransform, boundsEMU: RectEMU, dpi: Float, out: Matrix): Matrix {
        out.reset()
        if (transform.isIdentity()) return out
        val pivotX = CoordinateSystem.emuToPixel(boundsEMU.centerX, dpi)
        val pivotY = CoordinateSystem.emuToPixel(boundsEMU.centerY, dpi)
        out.setTranslate(
            CoordinateSystem.emuToPixel(transform.offsetX, dpi),
            CoordinateSystem.emuToPixel(transform.offsetY, dpi)
        )
        if (transform.rotation != 0f) out.preRotate(transform.rotation, pivotX, pivotY)
        if (transform.scaleX != 1f || transform.scaleY != 1f) {
            out.preScale(transform.scaleX, transform.scaleY, pivotX, pivotY)
        }
        return out
    }
}
