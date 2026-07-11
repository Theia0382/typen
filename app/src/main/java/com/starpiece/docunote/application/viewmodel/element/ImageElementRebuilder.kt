package com.starpiece.docunote.application.viewmodel.element

import com.starpiece.docunote.domain.document.model.ImageElement
import com.starpiece.docunote.domain.image.model.ImageCrop
import com.starpiece.docunote.domain.layout.model.ElementTransform
import com.starpiece.docunote.domain.layout.model.HandlePosition
import com.starpiece.docunote.domain.layout.model.PointEMU
import com.starpiece.docunote.domain.layout.model.RectEMU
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
 * # 보존 계약
 *
 * 각 rebuild 메서드는 transform 산술 외 inline 필드(referenceKey / mimeType / style) 를 전부
 * 보존합니다 — [ImageElement] 는 plain class 라 명시 재생성 시 필드를 누락해도 컴파일이
 * 통과하므로(기본값으로 silent reset), 보존은 단위 테스트가 회귀 방어선입니다.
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
            transform = combined,
            style = element.style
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
            transform = combined,
            style = grabSnapshot.style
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
            transform = combined,
            style = element.style
        )
    }

    override fun rotationCenter(element: ImageElement): PointEMU {
        // 가시(applied) 중심 = 가시 crop-window 중심(bounds.center) + transform.offset.
        // crop 이미지의 회전 pivot 을 가시 crop-window 중심(bounds.center)으로 통일해 편집 프리뷰·
        // committed 본체·핸들 렌더·hit 와 정합시킨다(무-crop 이면 bounds 가 곧 full frame 이라 동일).
        // ElementTransform.apply 순서가 Scale -> Rotate(pivot=bounds 중심) -> Translate(offset) 이므로,
        // 회전 핸들이 실제로 그려지는 가시 중심은 bounds 중심에 offset 을 더한 좌표다. scale 은 중심을
        // 불변으로 두므로 offset 만 가산하면 충분하며, offset 을 누락하면 한 번이라도 이동된
        // (offset != 0) element 의 회전 각도 산출 pivot 이 가시 중심과 어긋나 회전이 흔들린다.
        return PointEMU(
            element.bounds.centerX + element.transform.offsetX,
            element.bounds.centerY + element.transform.offsetY
        )
    }

    override fun inverseTransformPoint(element: ImageElement, point: PointEMU): PointEMU {
        // hit 역변환 pivot 을 가시 crop-window 중심(bounds.center)으로 통일한다 — 편집 프리뷰·committed
        // 본체·핸들 렌더가 모두 bounds 중심 pivot 으로 그려지므로, hit 판정도 동일 bounds 중심이어야
        // 핸들 마커·본체·hit 가 세션/재로드 무관하게 정합한다. Shape 와 동일한 공용 경로
        // inverseApplyWithBounds(bounds 중심)를 재사용한다(DRY, mode 무관 단일 pivot). crop==null 이면
        // bounds 가 곧 full frame 이라 무-crop 경로와 동일 pivot 이다.
        return element.transform.inverseApplyWithBounds(point, element.bounds)
    }

    override fun currentCrop(element: ImageElement): ImageCrop? = element.style.crop

    override fun rebuildCropped(
        base: ImageElement,
        newBounds: RectEMU,
        newCrop: ImageCrop?
    ): ImageElement {
        // committed-form crop 반영 — bounds 는 crop window 로, style.crop 은 소스 분율로 재산출하고
        // crop 외 필드(id / zOrder / referenceKey / mimeType / border)는 전부 보존한다 (ImageElement 는
        // plain class 라 필드 누락이 silent reset 으로 컴파일 통과 — 보존은 단위 테스트가 회귀 방어선).
        // style.withCrop 은 copy() 로 border 를 보존한다.
        //
        // transform 은 연속 보상 병진 δ 를 offset 에 baking 한다. pivot 이 가시 crop-window 중심
        // (bounds.center)이므로, crop 창 중심이 dc(= 새 중심 − 옛 중심)만큼 이동하면 δ = (M − I)·dc 를
        // offset 에 더해 가시 본체를 화면상 정지시킨다(M = base 선형부 R_θ·S). 이로써 ephemeral 이
        // 자기완결(pivot=bounds.center, offset=baked)이 되어 편집-중 본체 정지·커밋 무점프가 구조적으로
        // 성립한다. dc=0(bounds 불변)이면 δ=0 이라 offset 무변(무회귀).
        val dc = PointEMU(
            newBounds.centerX - base.bounds.centerX,
            newBounds.centerY - base.bounds.centerY
        )
        val delta = base.transform.linearDelta(dc)
        val bakedTransform = base.transform.copy(
            offsetX = base.transform.offsetX + delta.x,
            offsetY = base.transform.offsetY + delta.y
        )
        return ImageElement(
            id = base.id,
            bounds = newBounds,
            zOrder = base.zOrder,
            referenceKey = base.referenceKey,
            mimeType = base.mimeType,
            transform = bakedTransform,
            style = base.style.withCrop(newCrop)
        )
    }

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
