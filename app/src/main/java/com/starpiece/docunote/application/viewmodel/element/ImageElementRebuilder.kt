package com.starpiece.docunote.application.viewmodel.element

import com.starpiece.docunote.domain.document.model.ImageElement
import com.starpiece.docunote.domain.layout.model.ElementTransform
import com.starpiece.docunote.domain.layout.model.HandlePosition
import com.starpiece.docunote.domain.layout.model.PointEMU
import kotlin.math.cos
import kotlin.math.sin

/**
 * [ImageElement] 변환 산술 전략 — scale 기반.
 *
 * 이동/회전은 [ElementTransform.combine] 으로 transform 을 결합하고(bounds 불변), 크기 조절은
 * 종횡비 유지 스케일을 산출하여 `scaleX` / `scaleY` 를 결합합니다(bounds 불변). resize 는 grab
 * 시점 스냅샷을 base 로 누적 total-delta 를 적용합니다 — [calculateAspectRatioScale] 가 fixed
 * bounds 기준으로 스케일을 산출하고 [ElementTransform.combine] 이 scale 을 곱산하므로,
 * frame-증분 스케일을 매 프레임 곱하면 누적 drift 가 발생합니다. grab-base total-delta 가
 * 이를 차단합니다.
 *
 * @see ImageElement
 * @see ElementTransform
 */
class ImageElementRebuilder : ElementRebuilder<ImageElement> {

    override fun rebuildMoved(element: ImageElement, deltaX: Long, deltaY: Long): ImageElement {
        val moveTransform = ElementTransform(offsetX = deltaX, offsetY = deltaY)
        val combined = element.transform.combine(moveTransform)
        return ImageElement(
            id = element.id,
            bounds = element.bounds,
            zOrder = element.zOrder,
            referenceKey = element.referenceKey,
            mimeType = element.mimeType,
            transform = combined
        )
    }

    override fun rebuildResized(
        grabSnapshot: ImageElement,
        handle: HandlePosition,
        totalDeltaX: Long,
        totalDeltaY: Long
    ): ImageElement {
        // 1. 회전된 이미지의 경우, 화면 공간 delta 를 로컬 geometry 공간으로 역회전.
        val rotation = grabSnapshot.transform.rotation
        val localDeltaX: Long
        val localDeltaY: Long
        if (rotation != 0f) {
            val rad = -Math.toRadians(rotation.toDouble())
            localDeltaX = (totalDeltaX * cos(rad) - totalDeltaY * sin(rad)).toLong()
            localDeltaY = (totalDeltaX * sin(rad) + totalDeltaY * cos(rad)).toLong()
        } else {
            localDeltaX = totalDeltaX
            localDeltaY = totalDeltaY
        }

        // 2. delta 방향 보정 (deltaXSign / deltaYSign 으로 핸들 방향 통일).
        val effectiveDx: Long = localDeltaX * handle.deltaXSign
        val effectiveDy: Long = localDeltaY * handle.deltaYSign

        // 3. 종횡비 유지 스케일 계산 (grab 스냅샷 fixed bounds 기준).
        val (scaleX, scaleY) = calculateAspectRatioScale(handle, effectiveDx, effectiveDy, grabSnapshot)

        val scaleTransform = ElementTransform(scaleX = scaleX, scaleY = scaleY)
        val combined = grabSnapshot.transform.combine(scaleTransform)
        return ImageElement(
            id = grabSnapshot.id,
            bounds = grabSnapshot.bounds,
            zOrder = grabSnapshot.zOrder,
            referenceKey = grabSnapshot.referenceKey,
            mimeType = grabSnapshot.mimeType,
            transform = combined
        )
    }

    override fun rebuildRotated(element: ImageElement, angleDelta: Float): ImageElement {
        val rotateTransform = ElementTransform(rotation = angleDelta)
        val combined = element.transform.combine(rotateTransform)
        return ImageElement(
            id = element.id,
            bounds = element.bounds,
            zOrder = element.zOrder,
            referenceKey = element.referenceKey,
            mimeType = element.mimeType,
            transform = combined
        )
    }

    override fun rotationCenter(element: ImageElement): PointEMU {
        val bounds = element.bounds
        return PointEMU(bounds.centerX, bounds.centerY)
    }

    override fun inverseTransformPoint(element: ImageElement, point: PointEMU): PointEMU =
        element.transform.inverseApplyWithBounds(point, element.bounds)

    // ==================== Private helpers (종횡비 스케일) ====================

    /**
     * 종횡비 유지 스케일 계산.
     *
     * corner 핸들은 X/Y 스케일 중 큰 쪽으로 uniform scale, edge 핸들은 해당 축 스케일을
     * 양축에 동일 적용(종횡비 유지). 모든 스케일은 grab 스냅샷의 fixed bounds 기준입니다.
     */
    private fun calculateAspectRatioScale(
        handle: HandlePosition,
        effectiveDx: Long,
        effectiveDy: Long,
        image: ImageElement
    ): Pair<Float, Float> {
        val boundsWidth = (image.bounds.right - image.bounds.left).toFloat()
        val boundsHeight = (image.bounds.bottom - image.bounds.top).toFloat()
        if (boundsWidth == 0f || boundsHeight == 0f) return Pair(1f, 1f)

        return when (handle) {
            HandlePosition.TOP_LEFT, HandlePosition.TOP_RIGHT,
            HandlePosition.BOTTOM_LEFT, HandlePosition.BOTTOM_RIGHT -> {
                val scaleByX = (boundsWidth + effectiveDx) / boundsWidth
                val scaleByY = (boundsHeight + effectiveDy) / boundsHeight
                val uniformScale = maxOf(scaleByX, scaleByY, 0.1f)
                Pair(uniformScale, uniformScale)
            }
            HandlePosition.TOP_CENTER, HandlePosition.BOTTOM_CENTER -> {
                val scaleY = ((boundsHeight + effectiveDy) / boundsHeight).coerceAtLeast(0.1f)
                Pair(scaleY, scaleY)
            }
            HandlePosition.MIDDLE_LEFT, HandlePosition.MIDDLE_RIGHT -> {
                val scaleX = ((boundsWidth + effectiveDx) / boundsWidth).coerceAtLeast(0.1f)
                Pair(scaleX, scaleX)
            }
            else -> Pair(1f, 1f)
        }
    }
}
