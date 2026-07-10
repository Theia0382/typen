package com.starpiece.docunote.application.viewmodel.element

import com.starpiece.docunote.domain.image.model.ImageCrop
import com.starpiece.docunote.domain.layout.model.HandlePosition
import com.starpiece.docunote.domain.layout.model.PointEMU
import com.starpiece.docunote.domain.layout.model.RectEMU
import kotlin.math.roundToLong

/**
 * 이미지 crop geometry 산식의 단일 권위(SSoT) — 순수 Kotlin (Android 무의존).
 *
 * crop 편집은 **세 좌표공간**을 동시에 다룹니다:
 * - ① crop 정규화 분율 (0..1, 소스-bitmap-local) — [ImageCrop] (도메인 값).
 * - ② page-local 절대 EMU — `bounds` / `F`(full-source frame) / `cropRect` — [RectEMU].
 * - ③ bitmap 소스 픽셀 — `drawBitmap` src `Rect` — presentation (본 클래스 미관여).
 *
 * 본 object 는 ①↔② 브릿지와 crop 편집 커밋 정규화를 전담합니다 (③ 은 presentation renderer 담당).
 * crop 편집 mode 의 산식(핸들 drag → cropRect 조정, cropRect → 분율, uncrop 역산, clamp/fold)이
 * 여기 한 곳에 모여 있어(SRP) EMU↔분율 이중 정의를 제거합니다(DRY/SSoT).
 *
 * **E3 경계**: crop 판정은 presentation/gesture, crop **산식은 application** — 본 object 가 그 산식.
 *
 * **좌표 순수성**: crop 산식은 [com.starpiece.docunote.domain.layout.CoordinateSystem](EMU↔pixel DPI
 * 변환)을 우회하는 순수 Float/Long 연산이므로 도메인/애플리케이션 순수성을 보존합니다.
 */
object ImageCropGeometry {

    /**
     * 최소 crop window 크기 (full-source frame 대비 분율) — 단일 상수 SSoT.
     *
     * [normalizeAndFold] 의 분율 최소 clamp 와 [adjustCropRect] 의 EMU floor 가 **모두 이 상수에서
     * 유도**됩니다 (`MIN_CROP_FRACTION × frame.width/height`). EMU↔분율 이중 정의를 제거하여, 큰
     * frame 에서 EMU floor 를 통과한 rect 가 분율 변환 후 재-clamp 되어 값이 튀는 drift 를 차단합니다.
     */
    const val MIN_CROP_FRACTION: Float = 0.05f

    /**
     * '전체 crop' 판정 및 분율 경계 비교 허용 오차.
     *
     * 핸들을 frame 경계까지 확장하면 분율이 정확히 (0,0,1,1) 이 되나, Float 반올림 여유를 위해
     * ε 을 둡니다. [normalizeAndFold] 가 (0,0,1,1)±ε 를 무-crop(null)으로 fold 합니다 (D6=B).
     */
    const val FOLD_EPSILON: Float = 1e-4f

    /**
     * full-source frame(F) 역산(uncrop) — committed `bounds` 와 crop 분율로부터 소스 전체가 놓일
     * 가상 프레임을 도출합니다.
     *
     * crop 이 적용된 element 를 재편집할 때 committed `bounds` 는 이미 잘린 부분영역(더 작음)이므로,
     * 프리뷰가 full source 를 표시하려면 소스 전체 프레임 F 를 역산해야 합니다.
     *
     * `crop == null`(무-crop)이면 bounds 자체가 full frame 이므로 그대로 반환합니다.
     *
     * malformed crop(음수 / >1 / 역순 / 과소 폭)도 [0,1] clamp + 순서 보정 + [MIN_CROP_FRACTION]
     * 하한으로 방어 흡수하여 예외 없이(R7/D7=C) 유한 F 를 산출합니다.
     *
     * @param bounds committed page-local EMU 경계 (crop window).
     * @param crop image-local 정규화 분율. null = 무-crop.
     * @return full-source frame F (EMU). 계약 만족 crop 에는 clamp 가 no-op 이라 정상 F.
     */
    fun uncrop(bounds: RectEMU, crop: ImageCrop?): RectEMU {
        if (crop == null) return bounds
        // 방어 정규화(R7/D7=C): loose-decode malformed crop(음수 / >1 / 역순 / 과소 폭)도 non-throw 로
        // 흡수한다. 편집 진입 시 committed crop 이 계약 범위 밖일 수 있으므로 [0,1] clamp + 순서 보정
        // 후 소스 폭/높이를 [MIN_CROP_FRACTION] 하한으로 clamp 한다. 이로써 F.width 는 항상
        // bounds.width / MIN_CROP_FRACTION 이하 → adjustCropRect 의 minW <= base.width 불변식이
        // 성립해 coerceIn(min>max) 크래시를 원천 차단한다. 계약을 만족하는 정상 crop 에는 모든 clamp
        // 가 no-op 이라 F 산출이 불변이다(정상 경로 무회귀).
        val l = crop.left.coerceIn(0f, 1f)
        val t = crop.top.coerceIn(0f, 1f)
        val r = crop.right.coerceIn(0f, 1f)
        val b = crop.bottom.coerceIn(0f, 1f)
        val nl = minOf(l, r)
        val nt = minOf(t, b)
        val cw = (maxOf(l, r) - nl).coerceAtLeast(MIN_CROP_FRACTION)
        val ch = (maxOf(t, b) - nt).coerceAtLeast(MIN_CROP_FRACTION)
        val fullW = (bounds.width.toDouble() / cw).roundToLong()
        val fullH = (bounds.height.toDouble() / ch).roundToLong()
        val fullLeft = bounds.left - (nl.toDouble() * fullW).roundToLong()
        val fullTop = bounds.top - (nt.toDouble() * fullH).roundToLong()
        return RectEMU(fullLeft, fullTop, fullLeft + fullW, fullTop + fullH)
    }

    /**
     * 이미지 transform(회전/스케일)의 pivot(EMU) — full-source frame F 의 중심(SSoT).
     *
     * crop 된 이미지는 transform 이 **소스 전체(F)** 에 적용된 것이므로, pivot 도 F 중심이어야
     * 편집(프리뷰)·committed·hit·rotation 이 세션/재로드 무관하게 정합합니다. crop 편집-중 프리뷰가
     * F 중심 pivot 으로 full source 를 그리는 것과 hit 역변환([ImageElementRebuilder.inverseTransformPoint],
     * mode 무관 F 중심)의 pivot 을 **단일 유도점** [uncrop]`(bounds, crop).center` 로 강결합해, 핸들
     * 마커와 hit 판정이 어긋나지 않게 합니다.
     *
     * `crop == null`(무-crop)이면 F == bounds → bounds 중심(기존 값)과 동일하여 비-crop 이미지는
     * 완전 무회귀입니다.
     *
     * @param bounds committed page-local EMU 경계 (crop window).
     * @param crop image-local 정규화 분율. null = 무-crop.
     * @return transform pivot(EMU) = full-source frame F 의 중심.
     */
    fun effectiveTransformPivot(bounds: RectEMU, crop: ImageCrop?): PointEMU {
        val f = uncrop(bounds, crop)
        return PointEMU(f.centerX, f.centerY)
    }

    /**
     * crop rect(EMU) → image-local 정규화 분율 — [frame](F) 기준으로 crop window 를 분율화합니다.
     *
     * @param cropRect page-local EMU crop 영역 (frame 안).
     * @param frame full-source frame F (EMU).
     * @return image-local 정규화 분율. degenerate frame(폭/높이 <= 0)은 방어적으로 전체(0,0,1,1) 반환.
     */
    fun cropRectToFraction(cropRect: RectEMU, frame: RectEMU): ImageCrop {
        val fw = frame.width
        val fh = frame.height
        if (fw <= 0L || fh <= 0L) return ImageCrop()
        return ImageCrop(
            left = ((cropRect.left - frame.left).toDouble() / fw).toFloat(),
            top = ((cropRect.top - frame.top).toDouble() / fh).toFloat(),
            right = ((cropRect.right - frame.left).toDouble() / fw).toFloat(),
            bottom = ((cropRect.bottom - frame.top).toDouble() / fh).toFloat()
        )
    }

    /**
     * crop 핸들 drag — grab 시점 crop rect [base] 에서 [handle] 방향 경계를 grab-base total-delta
     * 만큼 이동한 새 crop rect 를 산출합니다.
     *
     * **grab-base total-delta**(증분 누적 아님): resize `rebuildResized` 와 동일 패턴으로, 매 프레임
     * grab 스냅샷 [base] 에 누적 total-delta 를 재적용해 drift 를 차단합니다.
     *
     * 각 경계는 [handle] 의 `deltaXSign` / `deltaYSign` 으로 선택됩니다 (resize 부호와 동형):
     * - `deltaXSign == -1` → 좌측 경계 이동, `+1` → 우측 경계 이동, `0` → X 불변.
     * - `deltaYSign == -1` → 상단 경계 이동, `+1` → 하단 경계 이동, `0` → Y 불변.
     *
     * 이동 경계는 [frame] 안으로 clamp 되고, 반대편 고정 경계와 최소 crop window
     * (`MIN_CROP_FRACTION × frame` — [MIN_CROP_FRACTION] 단일 상수 유도) 이상을 유지합니다.
     *
     * @param base grab 시점 crop rect (EMU, frame 안).
     * @param handle drag 중인 핸들 (부호로 이동 경계 결정).
     * @param totalDx grab 이후 누적 X 변위 (EMU).
     * @param totalDy grab 이후 누적 Y 변위 (EMU).
     * @param frame full-source frame F (EMU) — 이동 경계의 clamp 한계.
     * @return 조정된 crop rect (EMU, frame 안, 최소 window 보장).
     */
    fun adjustCropRect(
        base: RectEMU,
        handle: HandlePosition,
        totalDx: Long,
        totalDy: Long,
        frame: RectEMU
    ): RectEMU {
        // 최소 crop window(EMU) 는 분율 상수에서 유도 — EMU↔분율 이중 정의 제거(SSoT).
        val minW = (MIN_CROP_FRACTION * frame.width).toLong().coerceAtLeast(1L)
        val minH = (MIN_CROP_FRACTION * frame.height).toLong().coerceAtLeast(1L)

        var left = base.left
        var top = base.top
        var right = base.right
        var bottom = base.bottom

        // coerceIn 경계는 항상 lower <= upper 로 방어한다(uncrop/cropRectToFraction 과 동일한 non-throw
        // 자세). 정상 흐름(base.width >= minW)에서는 coerceAtLeast/coerceAtMost 가 no-op 이라 산출값
        // 불변이며, 계약 위반 (base, frame) 쌍(예: sub-minimum committed crop)이 유입돼도 crash 없이
        // 최소 window 로 흡수한다.
        when (handle.deltaXSign) {
            -1 -> left = (base.left + totalDx)
                .coerceIn(frame.left, (base.right - minW).coerceAtLeast(frame.left))
            1 -> right = (base.right + totalDx)
                .coerceIn((base.left + minW).coerceAtMost(frame.right), frame.right)
            // 0 -> X 불변
        }
        when (handle.deltaYSign) {
            -1 -> top = (base.top + totalDy)
                .coerceIn(frame.top, (base.bottom - minH).coerceAtLeast(frame.top))
            1 -> bottom = (base.bottom + totalDy)
                .coerceIn((base.top + minH).coerceAtMost(frame.bottom), frame.bottom)
            // 0 -> Y 불변
        }

        return RectEMU(left, top, right, bottom)
    }

    /**
     * crop 분율 정규화 + fold — 편집 커밋(생산자) 시 [ImageCrop] 을 계약 범위로 clamp 하고,
     * '전체 crop' 은 무-crop(null)으로 fold 합니다.
     *
     * - **clamp (D7=C)**: 각 성분 [0..1], 순서 보정(left<right, top<bottom), 최소 분율
     *   [MIN_CROP_FRACTION] 보장.
     * - **fold (D6=B)**: (0,0,1,1)±[FOLD_EPSILON] → null. 무-crop 표현을 null 로 단일화하여
     *   dirty-guard(`style ==`)·wire 최소성을 일관시킵니다.
     *
     * @param crop 정규화 대상 분율 (편집 산출값 — 계약 위반 값도 허용, 여기서 흡수).
     * @return 정규화된 분율. 전체 crop 이면 null.
     */
    fun normalizeAndFold(crop: ImageCrop): ImageCrop? {
        var l = crop.left.coerceIn(0f, 1f)
        var t = crop.top.coerceIn(0f, 1f)
        var r = crop.right.coerceIn(0f, 1f)
        var b = crop.bottom.coerceIn(0f, 1f)

        // 순서 보정 (left <= right, top <= bottom).
        if (r < l) { val tmp = l; l = r; r = tmp }
        if (b < t) { val tmp = t; t = b; b = tmp }

        // 최소 분율 보장 — 우/하 경계를 밀되 1.0 초과 시 좌/상 경계를 당김.
        if (r - l < MIN_CROP_FRACTION) {
            r = (l + MIN_CROP_FRACTION).coerceAtMost(1f)
            l = (r - MIN_CROP_FRACTION).coerceAtLeast(0f)
        }
        if (b - t < MIN_CROP_FRACTION) {
            b = (t + MIN_CROP_FRACTION).coerceAtMost(1f)
            t = (b - MIN_CROP_FRACTION).coerceAtLeast(0f)
        }

        // (0,0,1,1)±ε → null fold (D6=B).
        if (l <= FOLD_EPSILON && t <= FOLD_EPSILON &&
            r >= 1f - FOLD_EPSILON && b >= 1f - FOLD_EPSILON
        ) {
            return null
        }
        return ImageCrop(l, t, r, b)
    }
}
