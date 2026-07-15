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
 * [ImageElement] 변환 산술 전략 — bounds 기반.
 *
 * 이동/회전은 [ElementTransform.combine] 으로 transform 을 결합하고(bounds 불변), 크기 조절은
 * 잡은 핸들 정점을 이동시켜 **bounds 모서리를 재산출**하고(반대편 정점 고정), `transform.scale` 은
 * identity 로 유지합니다(bounds 가 크기 SSoT). 변 중점 핸들은 해당 1축만 자유(직교 축 불변)라
 * 종횡비를 강제하지 않고, 꼭짓점 핸들은 드래그 성장량을 대각선에 투영한 균일 스케일로 원본 bounds
 * 종횡비(W:H)를 유지합니다(표준 이미지 편집 corner UX). 회전 이미지는 화면 delta 를 로컬 geometry
 * 공간으로 역회전한 뒤 정점을 이동하고(종횡비 유지도 이미지 로컬 좌표계에서 성립), bounds 중심
 * 이동에 의한 시각적 밀림을 [ElementTransform.compensatedForCenterShift] `(M − I)·중심차` 로
 * 보정해 잡은 반대편 정점의 화면 좌표를 고정합니다. resize 는 grab 시점 스냅샷을 base 로 누적
 * total-delta 를 적용하므로 frame-증분 누적 drift 가 없습니다.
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
        val oldBounds = grabSnapshot.bounds
        val rotation = grabSnapshot.transform.rotation

        // 1. 잡은 핸들 정점만 이동시켜 bounds 모서리 재산출 (회전 이미지는 로컬 역회전 후 적용).
        val newBounds = calculateResizedBounds(oldBounds, rotation, handle, totalDeltaX, totalDeltaY)

        // 2. 회전 이미지: bounds 중심 이동에 의한 시각적 밀림 보정을 공유 orchestration
        //    [ElementTransform.compensatedForCenterShift] 에 위임한다(resize·crop·Shape 공유 SSoT).
        //    비-회전 이미지는 scale 을 identity 로 리셋하므로(3단계) legacy scale≠1 의 1회 크기 변화는
        //    수용 latent 이며 별도 중심-이동 보상을 하지 않는다 — 회전 이미지만 보상 대상이다.
        val compensated = if (rotation != 0f) {
            grabSnapshot.transform.compensatedForCenterShift(
                PointEMU(oldBounds.centerX, oldBounds.centerY),
                PointEMU(newBounds.centerX, newBounds.centerY)
            )
        } else {
            grabSnapshot.transform
        }

        // 3. scale identity 유지 — bounds 가 크기 SSoT (legacy scale≠1 은 첫 resize 시 identity 로 리셋).
        val identityScaleTransform = compensated.copy(scaleX = 1f, scaleY = 1f)

        return ImageElement(
            id = grabSnapshot.id,
            bounds = newBounds,
            zOrder = grabSnapshot.zOrder,
            referenceKey = grabSnapshot.referenceKey,
            mimeType = grabSnapshot.mimeType,
            transform = identityScaleTransform,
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
        // (bounds.center)이므로, crop 창 중심이 새 중심 − 옛 중심만큼 이동하면 δ = (M − I)·중심차 를
        // offset 에 더해 가시 본체를 화면상 정지시킨다(M = base 선형부 R_θ·S). resize 회전보정과 동일
        // 공유 orchestration [ElementTransform.compensatedForCenterShift] 를 재사용한다(SSoT). 이로써
        // ephemeral 이 자기완결(pivot=bounds.center, offset=baked)이 되어 편집-중 본체 정지·커밋 무점프가
        // 구조적으로 성립한다. 중심 불변(bounds 불변)이면 δ=0 이라 offset 무변(무회귀).
        val bakedTransform = base.transform.compensatedForCenterShift(
            PointEMU(base.bounds.centerX, base.bounds.centerY),
            PointEMU(newBounds.centerX, newBounds.centerY)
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

    // ==================== Private helpers (bounds 모서리 재산출) ====================

    /**
     * 핸들 기반 크기 조절 bounds 계산 — 회전 역회전 후 모서리 재산출.
     *
     * bounds 를 topLeft(left, top)/bottomRight(right, bottom) 두 정점으로 보고, 잡은 핸들 정점을
     * 이동시켜(반대편 정점 고정) 새 bounds 를 산출합니다. 변 중점 핸들은 해당 1축만 이동해 종횡비를
     * 강제하지 않고, 꼭짓점 핸들은 드래그 성장량을 대각선 (W, H) 에 투영한 균일 스케일 s 로
     * (`s = 1 + (gw·W + gh·H)/(W²+H²)`) 새 폭/높이 `W·s / H·s` 를 재구성해 원본 종횡비를 유지합니다
     * (대각 정점 고정). 회전 이미지는 화면 delta 를 로컬 geometry 공간으로 역회전한 뒤 적용하므로
     * 종횡비 유지가 이미지 로컬(비회전) 좌표계에서 성립합니다. 크기/좌우 반전을 방지하기 위해 결과를
     * [RectEMU.ensurePositive] 로 정규화합니다. crop / line / rotation 핸들은 resize 대상이 아니므로
     * bounds 를 그대로 반환합니다.
     */
    private fun calculateResizedBounds(
        oldBounds: RectEMU,
        rotation: Float,
        handle: HandlePosition,
        deltaX: Long,
        deltaY: Long
    ): RectEMU {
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

        var newLeft = oldBounds.left
        var newTop = oldBounds.top
        var newRight = oldBounds.right
        var newBottom = oldBounds.bottom

        // 꼭짓점(corner) 핸들의 원본 종횡비 유지용 균일 스케일.
        //
        // 잡은 정점의 (부호화된) 폭·높이 성장량 (gw, gh) 를 대각선 방향 (W, H) 에 투영해 원본 종횡비
        // (W:H) 를 유지하는 스케일 s = 1 + (gw·W + gh·H)/(W²+H²) 를 얻는다(대각선 투영 = 표준 이미지
        // 편집 corner 종횡비 lock). 새 폭/높이 = W·s / H·s 이므로 종횡비가 정확히 보존된다. denom==0
        // (퇴화 bounds)이면 스케일 무변(1.0)로 둔다. 회전 이미지는 이미 로컬 역회전된 delta 를 쓰므로
        // 종횡비 유지는 이미지 로컬(비회전) 좌표계에서 성립한다.
        val w = oldBounds.width.toDouble()
        val h = oldBounds.height.toDouble()
        fun aspectScale(growthW: Long, growthH: Long): Double {
            val denom = w * w + h * h
            return if (denom == 0.0) 1.0 else 1.0 + (growthW * w + growthH * h) / denom
        }

        when (handle) {
            // 변 중점(edge) 핸들 — 해당 1축만 이동(반대 변 고정), 직교 축 불변 → 종횡비 비강제.
            HandlePosition.TOP_CENTER -> { newTop += localDeltaY }
            HandlePosition.MIDDLE_LEFT -> { newLeft += localDeltaX }
            HandlePosition.MIDDLE_RIGHT -> { newRight += localDeltaX }
            HandlePosition.BOTTOM_CENTER -> { newBottom += localDeltaY }

            // 꼭짓점(corner) 핸들 — 원본 종횡비 유지, 대각 정점 고정. 성장 부호는 정점별로 폭/높이가
            // 어느 방향으로 커지는지에 따른다(예: TOP_LEFT 은 Δ 가 음수일 때 폭이 커지므로 −Δ).
            HandlePosition.BOTTOM_RIGHT -> {
                val s = aspectScale(localDeltaX, localDeltaY) // 고정 = topLeft.
                newRight = oldBounds.left + (w * s).toLong()
                newBottom = oldBounds.top + (h * s).toLong()
            }
            HandlePosition.TOP_LEFT -> {
                val s = aspectScale(-localDeltaX, -localDeltaY) // 고정 = bottomRight.
                newLeft = oldBounds.right - (w * s).toLong()
                newTop = oldBounds.bottom - (h * s).toLong()
            }
            HandlePosition.TOP_RIGHT -> {
                val s = aspectScale(localDeltaX, -localDeltaY) // 고정 = bottomLeft.
                newRight = oldBounds.left + (w * s).toLong()
                newTop = oldBounds.bottom - (h * s).toLong()
            }
            HandlePosition.BOTTOM_LEFT -> {
                val s = aspectScale(-localDeltaX, localDeltaY) // 고정 = topRight.
                newLeft = oldBounds.right - (w * s).toLong()
                newBottom = oldBounds.top + (h * s).toLong()
            }
            HandlePosition.LINE_START,
            HandlePosition.LINE_END,
            HandlePosition.ROTATION,
            HandlePosition.CROP_TOP_LEFT,
            HandlePosition.CROP_TOP_CENTER,
            HandlePosition.CROP_TOP_RIGHT,
            HandlePosition.CROP_MIDDLE_LEFT,
            HandlePosition.CROP_MIDDLE_RIGHT,
            HandlePosition.CROP_BOTTOM_LEFT,
            HandlePosition.CROP_BOTTOM_CENTER,
            HandlePosition.CROP_BOTTOM_RIGHT -> return oldBounds
        }

        return RectEMU(newLeft, newTop, newRight, newBottom).ensurePositive()
    }
}
