package com.starpiece.typen.document.layout.domain.crop

import com.starpiece.typen.document.Emu
import com.starpiece.typen.document.ElementTransform
import com.starpiece.typen.document.RectEMU
import com.starpiece.typen.document.Vec2
import com.starpiece.typen.document.ImageCrop
import com.starpiece.typen.document.ConvexRegion
import com.starpiece.typen.document.HalfPlane
import com.starpiece.typen.document.HandlePosition
import com.starpiece.typen.document.ImageCropGeometry
import com.starpiece.typen.document.SourcePlacement

/**
 * [ImageCropGeometry] 의 산식 구현 — 이미지 자르기의 source 배치 · crop 산출 · 접기 · 맞춤의 정본.
 *
 * 상태가 없다. 편집 화면의 요소 변형 제어와 렌더 조립(이미지 렌더러)이 DI 로 받는다.
 */
class DefaultImageCropGeometry : ImageCropGeometry {

    override fun sourcePlacement(bounds: RectEMU, crop: ImageCrop?): SourcePlacement {
        val w = bounds.width.value.toDouble()
        val h = bounds.height.value.toDouble()
        val cropOrigin = Vec2(bounds.left.value.toDouble(), bounds.top.value.toDouble())
        val identity = SourcePlacement(cropOrigin, Vec2(w, 0.0), Vec2(0.0, h))
        if (crop == null) return identity
        // crop rect 두 변의 source 분율 벡터 — es = TR − TL, fs = BL − TL.
        val esX = (crop.right - crop.left).toDouble()
        val esY = crop.topRightDy.toDouble()
        val fsX = crop.bottomLeftDx.toDouble()
        val fsY = (crop.bottom - crop.top).toDouble()
        val det = esX * fsY - esY * fsX
        if (det == 0.0 || !det.isFinite() || !crop.left.isFinite() || !crop.top.isFinite()) return identity
        // 선형부 L: L·es = (w, 0), L·fs = (0, h) → L = diag(w, h) · [es fs]⁻¹.
        val xAxis = Vec2(w * fsY / det, -h * esY / det)
        val yAxis = Vec2(-w * fsX / det, h * esX / det)
        // origin = P(0, 0) = crop rect TL − L · TL분율.
        val tlS = crop.left.toDouble()
        val tlT = crop.top.toDouble()
        val origin = Vec2(
            cropOrigin.x - (xAxis.x * tlS + yAxis.x * tlT),
            cropOrigin.y - (xAxis.y * tlS + yAxis.y * tlT)
        )
        return SourcePlacement(origin, xAxis, yAxis)
    }

    override fun cropFor(cropRect: RectEMU, source: SourcePlacement): ImageCrop? {
        val tl = snapUnit(source.inverse(Vec2(cropRect.left.value.toDouble(), cropRect.top.value.toDouble())))
        val tr = snapUnit(source.inverse(Vec2(cropRect.right.value.toDouble(), cropRect.top.value.toDouble())))
        val bl = snapUnit(source.inverse(Vec2(cropRect.left.value.toDouble(), cropRect.bottom.value.toDouble())))
        return cropOf(tl, tr, bl)
    }

    override fun cropForImageAxis(cropRect: RectEMU, source: SourcePlacement): ImageCrop? {
        val tl = snapUnit(source.inverse(Vec2(cropRect.left.value.toDouble(), cropRect.top.value.toDouble())))
        val tr = foldedOntoAxis(tl, snapUnit(source.inverse(Vec2(cropRect.right.value.toDouble(), cropRect.top.value.toDouble()))))
        val bl = foldedOntoAxis(tl, snapUnit(source.inverse(Vec2(cropRect.left.value.toDouble(), cropRect.bottom.value.toDouble()))))
        return cropOf(tl, tr, bl)
    }

    /** [from] → [to] 변 벡터의 작은 성분이 큰 성분의 [AXIS_ALIGN_FOLD] 배 이하이면 [to] 의 그 성분을 [from] 과 같게 둔다. */
    private fun foldedOntoAxis(from: Vec2, to: Vec2): Vec2 {
        val dx = kotlin.math.abs(to.x - from.x)
        val dy = kotlin.math.abs(to.y - from.y)
        return when {
            dy <= AXIS_ALIGN_FOLD * dx -> Vec2(to.x, from.y)
            dx <= AXIS_ALIGN_FOLD * dy -> Vec2(from.x, to.y)
            else -> to
        }
    }

    /** 분율 꼭짓점 셋을 crop 평행사변형으로 — 항등이면 null([cropFor] 의 fold). */
    private fun cropOf(tl: Vec2, tr: Vec2, bl: Vec2): ImageCrop? {
        val isIdentity = near(tl.x, 0.0) && near(tl.y, 0.0) &&
            near(tr.x, 1.0) && near(tr.y, 0.0) &&
            near(bl.x, 0.0) && near(bl.y, 1.0)
        if (isIdentity) return null
        return ImageCrop(
            left = tl.x.toFloat(),
            top = tl.y.toFloat(),
            right = tr.x.toFloat(),
            bottom = bl.y.toFloat(),
            topRightDy = (tr.y - tl.y).toFloat(),
            bottomLeftDx = (bl.x - tl.x).toFloat()
        )
    }

    override fun adjustCropRect(
        base: RectEMU,
        handle: HandlePosition,
        totalDx: Emu,
        totalDy: Emu,
        source: SourcePlacement
    ): RectEMU {
        val sx = handle.deltaXSign
        val sy = handle.deltaYSign
        val planes = mutableListOf<HalfPlane>()
        for (corner in cropCorners(base)) {
            val movesX = sx != 0 && corner.isRight == (sx > 0)
            val movesY = sy != 0 && corner.isBottom == (sy > 0)
            if (movesX || movesY) {
                planes += insideSourcePlanes(source, corner.point, if (movesX) 1.0 else 0.0, if (movesY) 1.0 else 0.0)
            }
        }
        val w = base.width.value.toDouble()
        val h = base.height.value.toDouble()
        when (sx) {
            -1 -> planes += HalfPlane(1.0, 0.0, w - minWidth(source))
            1 -> planes += HalfPlane(-1.0, 0.0, w - minWidth(source))
            else -> planes += pinned(axisX = true)
        }
        when (sy) {
            -1 -> planes += HalfPlane(0.0, 1.0, h - minHeight(source))
            1 -> planes += HalfPlane(0.0, -1.0, h - minHeight(source))
            else -> planes += pinned(axisX = false)
        }
        val target = Vec2(if (sx != 0) totalDx.value.toDouble() else 0.0, if (sy != 0) totalDy.value.toDouble() else 0.0)
        val d = ConvexRegion(planes).nearestPoint(target) ?: return base
        val dx = Emu(Math.round(d.x))
        val dy = Emu(Math.round(d.y))
        return RectEMU(
            left = if (sx == -1) base.left + dx else base.left,
            top = if (sy == -1) base.top + dy else base.top,
            right = if (sx == 1) base.right + dx else base.right,
            bottom = if (sy == 1) base.bottom + dy else base.bottom
        )
    }

    override fun translateCropRect(
        base: RectEMU,
        totalDx: Emu,
        totalDy: Emu,
        source: SourcePlacement,
        extra: ConvexRegion?
    ): RectEMU {
        val insideSource = ConvexRegion(cropCorners(base).flatMap { insideSourcePlanes(source, it.point, 1.0, 1.0) })
        val target = Vec2(totalDx.value.toDouble(), totalDy.value.toDouble())
        val d = extra?.let { insideSource.intersect(it).nearestPoint(target) }
            ?: insideSource.nearestPoint(target)
            ?: Vec2.ZERO
        val dx = Emu(Math.round(d.x))
        val dy = Emu(Math.round(d.y))
        return base.offset(dx, dy)
    }

    override fun fitScale(cropRect: RectEMU, source: SourcePlacement): Double {
        val det = source.determinant
        if (det == 0.0 || !det.isFinite()) return 0.0
        val sign = if (det > 0.0) 1.0 else -1.0
        val scaledUnit = det * sign
        val toCenter = Vec2(
            (cropRect.left + cropRect.right).value / 2.0,
            (cropRect.top + cropRect.bottom).value / 2.0
        ) - source.origin
        val a = cropRect.width.value / 2.0
        val b = cropRect.height.value / 2.0
        val centerS = sign * cross(toCenter, source.yAxis)
        val centerT = sign * cross(source.xAxis, toCenter)
        var k = Double.POSITIVE_INFINITY
        for (signX in intArrayOf(-1, 1)) {
            for (signY in intArrayOf(-1, 1)) {
                val d = Vec2(signX * a, signY * b)
                k = minOf(
                    k,
                    scaleBound(centerS, sign * cross(d, source.yAxis), scaledUnit),
                    scaleBound(centerT, sign * cross(source.xAxis, d), scaledUnit)
                )
            }
        }
        return k.coerceAtLeast(0.0)
    }

    override fun sourceScreenAngleDegrees(source: SourcePlacement, transform: ElementTransform): Double {
        val axis = transform.linear(source.xAxis)
        return Math.toDegrees(kotlin.math.atan2(axis.y, axis.x))
    }

    override fun sourceForCropRectRotation(
        source: SourcePlacement,
        center: Vec2,
        transform: ElementTransform,
        appliedDegrees: Double
    ): SourcePlacement {
        val (c, s) = exactCosSin(-appliedDegrees)
        val sx = transform.scaleX.toDouble()
        val sy = transform.scaleY.toDouble()
        // S⁻¹ · R(−δ) · S, R(α) = [c −s; s c] (화면 y 아래 — 양수 시계 방향)
        return source.linearAbout(center, c, -s * sy / sx, s * sx / sy, c)
    }

    /** sin · cos — [degrees] 가 90° 의 정수배이면 정확값. */
    private fun exactCosSin(degrees: Double): Pair<Double, Double> {
        val quarterTurns = degrees / 90.0
        val rounded = kotlin.math.round(quarterTurns)
        if (quarterTurns == rounded) {
            return when (Math.floorMod(rounded.toLong(), 4L)) {
                0L -> 1.0 to 0.0
                1L -> 0.0 to 1.0
                2L -> -1.0 to 0.0
                else -> 0.0 to -1.0
            }
        }
        val radians = Math.toRadians(degrees)
        return kotlin.math.cos(radians) to kotlin.math.sin(radians)
    }

    override fun fitCropRect(cropRect: RectEMU, source: SourcePlacement): RectEMU {
        val k = fitScale(cropRect, source)
        if (k >= 1.0) return cropRect
        val w = cropRect.width.value.toDouble()
        val h = cropRect.height.value.toDouble()
        val minScale = maxOf(minWidth(source) / w, minHeight(source) / h)
        val scale = maxOf(k, minScale).coerceAtMost(1.0)
        val insetX = Emu(kotlin.math.ceil(w * (1.0 - scale) / 2.0).toLong())
        val insetY = Emu(kotlin.math.ceil(h * (1.0 - scale) / 2.0).toLong())
        val shrunk = RectEMU(cropRect.left + insetX, cropRect.top + insetY, cropRect.right - insetX, cropRect.bottom - insetY)
        return if (scale > k) translateCropRect(shrunk, Emu.ZERO, Emu.ZERO, source, null) else shrunk
    }

    // ==================== source 배치 산식 private helpers ====================

    private class CropCorner(val point: Vec2, val isRight: Boolean, val isBottom: Boolean)

    private fun cropCorners(rect: RectEMU): List<CropCorner> = listOf(
        CropCorner(Vec2(rect.left.value.toDouble(), rect.top.value.toDouble()), isRight = false, isBottom = false),
        CropCorner(Vec2(rect.right.value.toDouble(), rect.top.value.toDouble()), isRight = true, isBottom = false),
        CropCorner(Vec2(rect.left.value.toDouble(), rect.bottom.value.toDouble()), isRight = false, isBottom = true),
        CropCorner(Vec2(rect.right.value.toDouble(), rect.bottom.value.toDouble()), isRight = true, isBottom = true)
    )

    /**
     * [corner] 가 변위 (dx · [weightX], dy · [weightY]) 만큼 움직여도 [source] 안(분율 `[0, 1]²`)에 남는 변위 반평면들.
     * 분율은 `u0 + weightX·dx·gx + weightY·dy·gy` (gx · gy = 선형부 역의 열) 로 변위에 선형이다.
     *
     * 변위와 무관한 성분(계수가 둘 다 0 — 축 정렬 source 에서 움직이지 않는 축)은 반평면 대신 지금 값으로 판정한다:
     * `[0, 1]` 밖으로 [ImageCropGeometry.FOLD_EPSILON] 이내(부동소수 잡음 — source 끝에 붙은 crop rect)는 안으로 보고 빼고, 그보다 밖이면(계약
     * 밖으로 저장된 crop) 영역 전체를 비우는 반평면 하나를 낸다 — 잡음 때문에 한 프레임만 영역이 비어 crop rect 가 멈추는 것을
     * 막는다.
     */
    private fun insideSourcePlanes(source: SourcePlacement, corner: Vec2, weightX: Double, weightY: Double): List<HalfPlane> {
        val u0 = source.inverse(corner)
        val gx = source.inverseLinear(Vec2(1.0, 0.0))
        val gy = source.inverseLinear(Vec2(0.0, 1.0))
        val planes = mutableListOf<HalfPlane>()
        fun bound(a: Double, b: Double, value: Double) {
            if (a == 0.0 && b == 0.0) {
                if (value < -ImageCropGeometry.FOLD_EPSILON || value > 1.0 + ImageCropGeometry.FOLD_EPSILON) planes += HalfPlane(0.0, 0.0, -1.0)
            } else {
                planes += HalfPlane(a, b, 1.0 - value)
                planes += HalfPlane(-a, -b, value)
            }
        }
        bound(weightX * gx.x, weightY * gy.x, u0.x)
        bound(weightX * gx.y, weightY * gy.y, u0.y)
        return planes
    }

    /** 고정한 축의 변위를 0 으로 묶는 반평면 둘. */
    private fun pinned(axisX: Boolean): List<HalfPlane> =
        if (axisX) listOf(HalfPlane(1.0, 0.0, 0.0), HalfPlane(-1.0, 0.0, 0.0))
        else listOf(HalfPlane(0.0, 1.0, 0.0), HalfPlane(0.0, -1.0, 0.0))

    /** crop rect 가로 변의 최소 길이(EMU) — 변 벡터의 분율 길이가 [ImageCropGeometry.MIN_CROP_FRACTION] 인 길이. 축 정렬이면 `0.05 × source 폭`. */
    private fun minWidth(source: SourcePlacement): Double =
        ImageCropGeometry.MIN_CROP_FRACTION / length(source.inverseLinear(Vec2(1.0, 0.0)))

    /** crop rect 세로 변의 최소 길이(EMU) — [minWidth] 의 세로판. */
    private fun minHeight(source: SourcePlacement): Double =
        ImageCropGeometry.MIN_CROP_FRACTION / length(source.inverseLinear(Vec2(0.0, 1.0)))

    private fun length(v: Vec2): Double = kotlin.math.hypot(v.x, v.y)

    /** `0 ≤ u + k·v ≤ unit` 이 k 에 주는 상한(v = 0 이면 무제한). */
    private fun scaleBound(u: Double, v: Double, unit: Double): Double = when {
        v > 0.0 -> (unit - u) / v
        v < 0.0 -> u / -v
        else -> Double.POSITIVE_INFINITY
    }

    /** 2 차원 외적 `p.x · q.y − p.y · q.x`. */
    private fun cross(p: Vec2, q: Vec2): Double = p.x * q.y - p.y * q.x

    /** `[0, 1]` 밖으로 [ImageCropGeometry.FOLD_EPSILON] 이내만큼 나간 성분을 경계값으로 붙인다. */
    private fun snapUnit(p: Vec2): Vec2 = Vec2(snapUnit(p.x), snapUnit(p.y))

    private fun snapUnit(v: Double): Double = when {
        v < 0.0 && v >= -ImageCropGeometry.FOLD_EPSILON -> 0.0
        v > 1.0 && v <= 1.0 + ImageCropGeometry.FOLD_EPSILON -> 1.0
        else -> v
    }

    private fun near(v: Double, target: Double): Boolean = kotlin.math.abs(v - target) <= ImageCropGeometry.FOLD_EPSILON

    private companion object {
        /**
         * [cropForImageAxis] 가 변 벡터를 source 축에 나란하게 접는 비율 상한(작은 성분 / 큰 성분 — 각도로 약 0.0006°).
         * 이미지 축 잡음(Float crop 분율의 ulp 가 crop 폭으로 증폭된 것 — 5% 폭에서 약 1e-6)보다 크고, 스냅 허용각 밖의 실제
         * 회전(5° 초과)과는 겹치지 않는다.
         */
        const val AXIS_ALIGN_FOLD: Double = 1e-5
    }
}
