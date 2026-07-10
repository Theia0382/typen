package com.starpiece.docunote.application.viewmodel.element

import com.starpiece.docunote.domain.document.model.ShapeElement
import com.starpiece.docunote.domain.image.model.ImageCrop
import com.starpiece.docunote.domain.layout.model.ElementTransform
import com.starpiece.docunote.domain.layout.model.HandlePosition
import com.starpiece.docunote.domain.layout.model.PointEMU
import com.starpiece.docunote.domain.layout.model.RectEMU
import com.starpiece.docunote.domain.shape.model.ShapeGeometry
import com.starpiece.docunote.domain.shape.model.ShapeType
import kotlin.math.cos
import kotlin.math.sin

/**
 * [ShapeElement] 변환 산술 전략 — geometry 기반.
 *
 * 이동/회전은 [ElementTransform.combine] 으로 transform 을 결합하고(geometry / bounds 불변),
 * 크기 조절은 geometry 정점을 재산출 + bounds 재파생 + 회전 보정합니다. resize 는 grab 시점
 * 스냅샷 geometry 를 base 로 누적 total-delta 를 적용합니다(geometry additive 이므로 결과는
 * 증분 누적과 동치이나, [ImageElementRebuilder] 와 시그니처 규약을 통일하기 위해 grab-base).
 *
 * @see ShapeElement
 * @see ElementTransform
 */
class ShapeElementRebuilder : ElementRebuilder<ShapeElement> {

    override fun rebuildMoved(element: ShapeElement, deltaX: Long, deltaY: Long): ShapeElement {
        val moveTransform = ElementTransform(offsetX = deltaX, offsetY = deltaY)
        val combined = element.transform.combine(moveTransform)
        return ShapeElement(
            id = element.id,
            bounds = element.bounds,
            zOrder = element.zOrder,
            shapeType = element.shapeType,
            geometry = element.geometry,
            style = element.style,
            transform = combined
        )
    }

    override fun rebuildResized(
        grabSnapshot: ShapeElement,
        handle: HandlePosition,
        totalDeltaX: Long,
        totalDeltaY: Long
    ): ShapeElement {
        val oldBounds = grabSnapshot.geometry.calculateBounds()
        val newGeometry = calculateResizedGeometry(grabSnapshot, handle, totalDeltaX, totalDeltaY)
        val newBounds = newGeometry.calculateBounds().ensurePositive()

        // 회전된 도형: geometry 중심 이동에 의한 시각적 밀림 보정.
        // compensation = dc * (R(θ) - I) → θ=0 이면 보정 없음.
        val rotation = grabSnapshot.transform.rotation
        val transformAfterCompensation = if (rotation != 0f) {
            val dcx = (newBounds.centerX - oldBounds.centerX).toDouble()
            val dcy = (newBounds.centerY - oldBounds.centerY).toDouble()
            val rad = Math.toRadians(rotation.toDouble())
            val cosR = cos(rad)
            val sinR = sin(rad)
            val compX: Long = (dcx * (cosR - 1.0) - dcy * sinR).toLong()
            val compY: Long = (dcx * sinR + dcy * (cosR - 1.0)).toLong()
            if (compX != 0L || compY != 0L) {
                grabSnapshot.transform.combine(ElementTransform(offsetX = compX, offsetY = compY))
            } else {
                grabSnapshot.transform
            }
        } else {
            grabSnapshot.transform
        }

        return ShapeElement(
            id = grabSnapshot.id,
            bounds = newBounds,
            zOrder = grabSnapshot.zOrder,
            shapeType = grabSnapshot.shapeType,
            geometry = newGeometry,
            style = grabSnapshot.style,
            transform = transformAfterCompensation
        )
    }

    override fun rebuildRotated(element: ShapeElement, angleDelta: Float): ShapeElement {
        val rotateTransform = ElementTransform(rotation = angleDelta)
        val combined = element.transform.combine(rotateTransform)
        return ShapeElement(
            id = element.id,
            bounds = element.bounds,
            zOrder = element.zOrder,
            shapeType = element.shapeType,
            geometry = element.geometry,
            style = element.style,
            transform = combined
        )
    }

    override fun rotationCenter(element: ShapeElement): PointEMU {
        // 가시(applied) 중심 = geometry bounds 중심 + transform.offset.
        // ElementTransform.apply 순서가 Scale -> Rotate(pivot=bounds 중심) -> Translate(offset) 이므로,
        // 회전 핸들이 실제로 그려지는 가시 중심은 bounds 중심에 offset 을 더한 좌표다. scale 은
        // 중심을 불변으로 두므로 offset 만 가산하면 충분하다. offset 을 누락하면 한 번이라도 이동된
        // (offset != 0) element 의 회전 각도 산출 pivot 이 가시 중심과 어긋나 회전이 흔들린다.
        val bounds = element.geometry.calculateBounds()
        return PointEMU(
            bounds.centerX + element.transform.offsetX,
            bounds.centerY + element.transform.offsetY
        )
    }

    override fun inverseTransformPoint(
        element: ShapeElement,
        point: PointEMU,
        cropping: Boolean
    ): PointEMU =
        // 도형은 crop 을 지원하지 않으므로 pivot 은 항상 geometry bounds 중심이다. [cropping] 은
        // 이미지 F 중심 pivot 분기를 위한 인자라 도형에서는 무의미하며 무시한다(도형은 CROPPING
        // 으로 전이하지 않음).
        element.transform.inverseApplyWithBounds(point, element.geometry.calculateBounds())

    /** 도형은 crop 을 지원하지 않으므로 항상 무-crop(null). */
    override fun currentCrop(element: ShapeElement): ImageCrop? = null

    /**
     * 도형은 crop 편집 대상이 아니므로 호출되어서는 안 되며, 오사용 시 조용히 흡수하지 않고
     * 크게 실패시킵니다 (crop 입력 라우팅은 이미지 element 의 crop 핸들에서만 유발됩니다).
     */
    override fun rebuildCropped(
        base: ShapeElement,
        newBounds: RectEMU,
        newCrop: ImageCrop?
    ): ShapeElement =
        throw UnsupportedOperationException(
            "crop 편집은 이미지 전용 기능입니다 — ShapeElement 는 crop 을 지원하지 않습니다."
        )

    // ==================== Private helpers (geometry 재산출) ====================

    /**
     * 핸들 기반 크기 조절 geometry 계산 — 회전 역회전 후 정점 재산출.
     */
    private fun calculateResizedGeometry(
        shape: ShapeElement,
        handle: HandlePosition,
        deltaX: Long,
        deltaY: Long
    ): ShapeGeometry {
        val rotation = shape.transform.rotation
        val localDeltaX: Long
        val localDeltaY: Long
        if (rotation != 0f) {
            val rad = -Math.toRadians(rotation.toDouble())
            localDeltaX = (deltaX * cos(rad) - deltaY * sin(rad)).toLong()
            localDeltaY = (deltaX * sin(rad) + deltaY * cos(rad)).toLong()
        } else {
            localDeltaX = deltaX
            localDeltaY = deltaY
        }

        if (shape.shapeType == ShapeType.POLYGON && shape.geometry.vertices.size > 2) {
            return resizePolygonGeometry(shape, handle, localDeltaX, localDeltaY)
        }

        val nv = shape.geometry.normalizedVertices()
        if (nv.size < 2) return shape.geometry

        val topLeft = nv[0]
        val bottomRight = nv[1]

        val newTopLeft: PointEMU
        val newBottomRight: PointEMU

        when (handle) {
            HandlePosition.TOP_LEFT -> {
                newTopLeft = PointEMU(topLeft.x + localDeltaX, topLeft.y + localDeltaY)
                newBottomRight = bottomRight
            }
            HandlePosition.TOP_CENTER -> {
                newTopLeft = PointEMU(topLeft.x, topLeft.y + localDeltaY)
                newBottomRight = bottomRight
            }
            HandlePosition.TOP_RIGHT -> {
                newTopLeft = PointEMU(topLeft.x, topLeft.y + localDeltaY)
                newBottomRight = PointEMU(bottomRight.x + localDeltaX, bottomRight.y)
            }
            HandlePosition.MIDDLE_LEFT -> {
                newTopLeft = PointEMU(topLeft.x + localDeltaX, topLeft.y)
                newBottomRight = bottomRight
            }
            HandlePosition.MIDDLE_RIGHT -> {
                newTopLeft = topLeft
                newBottomRight = PointEMU(bottomRight.x + localDeltaX, bottomRight.y)
            }
            HandlePosition.BOTTOM_LEFT -> {
                newTopLeft = PointEMU(topLeft.x + localDeltaX, topLeft.y)
                newBottomRight = PointEMU(bottomRight.x, bottomRight.y + localDeltaY)
            }
            HandlePosition.BOTTOM_CENTER -> {
                newTopLeft = topLeft
                newBottomRight = PointEMU(bottomRight.x, bottomRight.y + localDeltaY)
            }
            HandlePosition.BOTTOM_RIGHT -> {
                newTopLeft = topLeft
                newBottomRight = PointEMU(bottomRight.x + localDeltaX, bottomRight.y + localDeltaY)
            }
            HandlePosition.LINE_START -> {
                return shape.geometry.copy(
                    vertices = listOf(
                        shape.geometry.vertices[0].offset(localDeltaX, localDeltaY),
                        shape.geometry.vertices[1]
                    )
                )
            }
            HandlePosition.LINE_END -> {
                return shape.geometry.copy(
                    vertices = listOf(
                        shape.geometry.vertices[0],
                        shape.geometry.vertices[1].offset(localDeltaX, localDeltaY)
                    )
                )
            }
            HandlePosition.ROTATION -> {
                return shape.geometry
            }
            HandlePosition.CROP_TOP_LEFT,
            HandlePosition.CROP_TOP_CENTER,
            HandlePosition.CROP_TOP_RIGHT,
            HandlePosition.CROP_MIDDLE_LEFT,
            HandlePosition.CROP_MIDDLE_RIGHT,
            HandlePosition.CROP_BOTTOM_LEFT,
            HandlePosition.CROP_BOTTOM_CENTER,
            HandlePosition.CROP_BOTTOM_RIGHT -> {
                // crop 핸들은 이미지 crop 창 조정 전용으로 도형 리사이즈에 적용되지 않습니다.
                return shape.geometry
            }
        }

        return shape.geometry.copy(vertices = listOf(newTopLeft, newBottomRight))
    }

    /**
     * POLYGON 전용 리사이즈 — bounds 비율 기반 정점 재배치.
     */
    private fun resizePolygonGeometry(
        shape: ShapeElement,
        handle: HandlePosition,
        deltaX: Long,
        deltaY: Long
    ): ShapeGeometry {
        val oldBounds = shape.geometry.calculateBounds()
        val oldW = oldBounds.width.toDouble()
        val oldH = oldBounds.height.toDouble()
        if (oldW == 0.0 || oldH == 0.0) return shape.geometry

        var newLeft = oldBounds.left
        var newTop = oldBounds.top
        var newRight = oldBounds.right
        var newBottom = oldBounds.bottom

        when (handle) {
            HandlePosition.TOP_LEFT -> { newLeft += deltaX; newTop += deltaY }
            HandlePosition.TOP_CENTER -> { newTop += deltaY }
            HandlePosition.TOP_RIGHT -> { newRight += deltaX; newTop += deltaY }
            HandlePosition.MIDDLE_LEFT -> { newLeft += deltaX }
            HandlePosition.MIDDLE_RIGHT -> { newRight += deltaX }
            HandlePosition.BOTTOM_LEFT -> { newLeft += deltaX; newBottom += deltaY }
            HandlePosition.BOTTOM_CENTER -> { newBottom += deltaY }
            HandlePosition.BOTTOM_RIGHT -> { newRight += deltaX; newBottom += deltaY }
            else -> return shape.geometry
        }

        val newW = (newRight - newLeft).toDouble()
        val newH = (newBottom - newTop).toDouble()
        if (newW <= 0 || newH <= 0) return shape.geometry

        val newVertices = shape.geometry.vertices.map { v ->
            val ratioX = (v.x - oldBounds.left).toDouble() / oldW
            val ratioY = (v.y - oldBounds.top).toDouble() / oldH
            PointEMU(
                (newLeft + ratioX * newW).toLong(),
                (newTop + ratioY * newH).toLong()
            )
        }

        return shape.geometry.copy(vertices = newVertices)
    }
}
