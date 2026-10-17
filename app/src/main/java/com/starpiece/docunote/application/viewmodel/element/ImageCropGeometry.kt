package com.starpiece.docunote.application.viewmodel.element

import com.starpiece.docunote.domain.image.model.ImageCrop
import com.starpiece.docunote.domain.layout.ConvexRegion
import com.starpiece.docunote.domain.layout.HalfPlane
import com.starpiece.docunote.domain.layout.Vec2
import com.starpiece.docunote.domain.layout.model.HandlePosition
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
 * **경계**: crop 판정은 presentation/gesture, crop **산식은 application** — 본 object 가 그 산식.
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
     * ε 을 둡니다. [normalizeAndFold] 가 (0,0,1,1)±ε 를 무-crop(null)으로 fold 합니다.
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
     * 하한으로 방어 흡수하여 예외 없이 유한 F 를 산출합니다.
     *
     * @param bounds committed page-local EMU 경계 (crop window).
     * @param crop image-local 정규화 분율. null = 무-crop.
     * @return full-source frame F (EMU). 계약 만족 crop 에는 clamp 가 no-op 이라 정상 F.
     */
    fun uncrop(bounds: RectEMU, crop: ImageCrop?): RectEMU {
        if (crop == null) return bounds
        // 방어 정규화: loose-decode malformed crop(음수 / >1 / 역순 / 과소 폭)도 non-throw 로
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
     * - **clamp**: 각 성분 [0..1], 순서 보정(left<right, top<bottom), 최소 분율
     *   [MIN_CROP_FRACTION] 보장.
     * - **fold**: (0,0,1,1)±[FOLD_EPSILON] → null. 무-crop 표현을 null 로 단일화하여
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

        // (0,0,1,1)±ε → null fold.
        if (l <= FOLD_EPSILON && t <= FOLD_EPSILON &&
            r >= 1f - FOLD_EPSILON && b >= 1f - FOLD_EPSILON
        ) {
            return null
        }
        return ImageCrop(l, t, r, b)
    }

    // ==================== source 배치 산식 (crop 평행사변형 — ImageCrop 의 4.0 표현) ====================
    //
    // crop rect = element 로컬(element transform 적용 전) 축 정렬 사각형 `bounds`. source rect = 이미지 원본 전체가 놓인
    // 사각형 — [SourcePlacement] 의 affine 이 source 분율을 element 로컬 EMU 로 보낸다. [ImageCrop] 은 crop rect 의
    // TL · TR · BL 꼭짓점이 놓인 source 분율이다. crop 모드의 조작(crop 마크 · crop rect 이동 · source 회전)은 모두
    // "source 를 element 로컬에 둔 채 crop rect 를 바꾼다" 이므로 [sourcePlacement] → crop rect 조정 → [cropFor] 왕복 하나로 푼다.

    /**
     * crop rect [bounds] 와 [crop] 으로부터 source rect 의 element 로컬 배치를 구한다.
     *
     * crop rect 의 TL · TR · BL 이 [crop] 의 TL · TR · BL 분율에 대응하는 affine 의 역에서 얻는다. `crop == null` 이면
     * source 가 crop rect 그대로(축 정렬 배치)다. 두 오프셋이 0 이면 [uncrop] 의 사각형과 같은 배치다.
     *
     * [crop] 의 두 변이 퇴화(넓이 0)이거나 값이 유한하지 않으면 non-throw 로 crop 없는 배치를 돌려준다 — 계약 밖 값이 로드돼
     * 들어와도 산식이 무한값을 퍼뜨리지 않게.
     *
     * @param bounds crop rect (element 로컬 page-local EMU).
     * @param crop crop 평행사변형(source 분율). null = crop 없음.
     * @return source rect 배치(element 로컬 EMU).
     */
    fun sourcePlacement(bounds: RectEMU, crop: ImageCrop?): SourcePlacement {
        val w = bounds.width.toDouble()
        val h = bounds.height.toDouble()
        val cropOrigin = Vec2(bounds.left.toDouble(), bounds.top.toDouble())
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

    /**
     * crop rect [cropRect] 를 [source] 위의 crop 평행사변형(source 분율)으로 바꾼다 — [sourcePlacement] 의 역.
     *
     * crop rect 의 TL · TR · BL 을 [SourcePlacement.inverse] 로 분율화한다. 이 세 꼭짓점의 성분이 `[0, 1]` 밖으로
     * [FOLD_EPSILON] 이내만큼 나간 값(부동소수 잡음 — 90° 배수 회전 · source 끝에 붙은 crop rect)은 경계값으로 붙인다. BR 은
     * 저장하지 않고 `TR + BL − TL` 로 파생되므로 이 붙임을 받지 않는다. 순서를 바로잡지 않는다 — 꼭짓점이 방향을 담는다
     * (source 가 180° 돌면 `left = 1 · right = 0`).
     *
     * **fold**: 세 꼭짓점이 항등 (0,0) · (1,0) · (0,1) 에서 [FOLD_EPSILON] 이내일 때만 null(crop 없음)로 접는다 — 방향만 다른
     * 전체 crop(예: 180°)은 접지 않는다.
     *
     * @param cropRect crop rect (element 로컬 EMU).
     * @param source source rect 배치.
     * @return crop 평행사변형. 항등이면 null.
     */
    fun cropFor(cropRect: RectEMU, source: SourcePlacement): ImageCrop? {
        val tl = snapUnit(source.inverse(Vec2(cropRect.left.toDouble(), cropRect.top.toDouble())))
        val tr = snapUnit(source.inverse(Vec2(cropRect.right.toDouble(), cropRect.top.toDouble())))
        val bl = snapUnit(source.inverse(Vec2(cropRect.left.toDouble(), cropRect.bottom.toDouble())))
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

    /**
     * crop 마크 drag — grab 시점 crop rect [base] 에서 [handle] 쪽 꼭짓점 · 변을 grab-base total-delta 만큼 옮기되, 허용
     * 영역의 가장 가까운 자리에 둔다.
     *
     * 허용 영역(변위 공간): 움직이는 꼭짓점이 모두 [source] 안(분율 `[0, 1]²`) + crop rect 변 길이가 최소 크기 이상(변
     * 벡터의 분율 길이 ≥ [MIN_CROP_FRACTION]). 변 중점 핸들은 그 축 변위만, 꼭짓점 핸들은 두 축 변위를 함께 푼다. source 가
     * 축 정렬이면 영역이 축 정렬 상자라 결과가 [adjustCropRect] (frame 판)의 축별 clamp 와 같은 자리다(최소 크기의 EMU 소수부를
     * 그 판은 버리고 이 판은 반올림하므로 1 EMU 차가 날 수 있다). 기울었으면 움직이는 꼭짓점이
     * 기운 source 변에 닿는 자리에서 멈추고(source rect 끝 포화의 일반화 — ADR-0171 · ADR-0277), 닿은 변을 따라 다른 성분은
     * 포인터를 따른다.
     *
     * 허용 영역이 비면(계약 밖으로 저장된 crop — 움직이는 꼭짓점이 이미 source 밖이고 들어올 수 없음) [base] 를 그대로 돌려준다.
     *
     * @param base grab 시점 crop rect (element 로컬 EMU).
     * @param handle drag 중인 crop 핸들 (부호로 움직이는 변 결정).
     * @param totalDx grab 이후 누적 X 변위 (element 로컬 EMU).
     * @param totalDy grab 이후 누적 Y 변위 (element 로컬 EMU).
     * @param source source rect 배치 — 움직이는 꼭짓점의 한계.
     * @return 조정된 crop rect (element 로컬 EMU).
     */
    fun adjustCropRect(
        base: RectEMU,
        handle: HandlePosition,
        totalDx: Long,
        totalDy: Long,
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
        val w = base.width.toDouble()
        val h = base.height.toDouble()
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
        val target = Vec2(if (sx != 0) totalDx.toDouble() else 0.0, if (sy != 0) totalDy.toDouble() else 0.0)
        val d = ConvexRegion(planes).nearestPoint(target) ?: return base
        val dx = Math.round(d.x)
        val dy = Math.round(d.y)
        return RectEMU(
            left = if (sx == -1) base.left + dx else base.left,
            top = if (sy == -1) base.top + dy else base.top,
            right = if (sx == 1) base.right + dx else base.right,
            bottom = if (sy == 1) base.bottom + dy else base.bottom
        )
    }

    /**
     * crop rect 이동 — grab 시점 crop rect [base] 를 크기 그대로 grab-base total-delta 만큼 옮기되, 허용 영역의 가장
     * 가까운 자리에 둔다.
     *
     * 허용 영역(변위 공간): 네 꼭짓점이 모두 [source] 안 ∩ [extra](호출자가 주는 추가 제약 — 페이지 안). 교집합이 비면
     * source 제약만 쓰고(페이지 안은 세션 커밋의 평행 이동이 들인다), 그것도 비면 움직이지 않는다. 가장 가까운 자리라
     * 경로와 무관하고, 닿은 변(source 변 · 페이지 변)을 따라 다른 성분은 포인터를 따른다.
     *
     * @param base grab 시점 crop rect (element 로컬 EMU).
     * @param totalDx grab 이후 누적 X 변위 (element 로컬 EMU).
     * @param totalDy grab 이후 누적 Y 변위 (element 로컬 EMU).
     * @param source source rect 배치.
     * @param extra 변위 공간의 추가 허용 영역(element 로컬 EMU 변위). null 이면 없음.
     * @return 옮긴 crop rect (element 로컬 EMU, 크기 불변).
     */
    fun translateCropRect(
        base: RectEMU,
        totalDx: Long,
        totalDy: Long,
        source: SourcePlacement,
        extra: ConvexRegion?
    ): RectEMU {
        val insideSource = ConvexRegion(cropCorners(base).flatMap { insideSourcePlanes(source, it.point, 1.0, 1.0) })
        val target = Vec2(totalDx.toDouble(), totalDy.toDouble())
        val d = extra?.let { insideSource.intersect(it).nearestPoint(target) }
            ?: insideSource.nearestPoint(target)
            ?: Vec2.ZERO
        val dx = Math.round(d.x)
        val dy = Math.round(d.y)
        return RectEMU(base.left + dx, base.top + dy, base.right + dx, base.bottom + dy)
    }

    /**
     * crop rect [cropRect] 를 중심 · 종횡비 그대로 배율 k 로 바꿀 때 네 꼭짓점이 [source] 안에 드는 최대 k.
     *
     * 꼭짓점 `c + k·(±a, ±b)` 의 분율 좌표는 k 에 선형이라, 꼭짓점 · 성분마다 `0 ≤ 분율 ≤ 1` 이 주는 상한 중 최소다.
     * 분율에 행렬식을 곱한 외적 꼴(`s·|det| = ±(p − origin) × yAxis`, `t·|det| = ±xAxis × (p − origin)`)로 풀어 행렬식으로
     * 나누지 않는다 — 90° 배수 회전에서 배율이 정확값(예: 4:3 의 0.75)으로 나와, 안쪽 반올림이 1 EMU 를 더 깎지 않는다.
     * 중심이 source 안이면 0 보다 크다. 1 이상이면 지금 크기로 이미 덮인다. 크기가 0 인 crop rect 는 제약이 없어
     * [Double.POSITIVE_INFINITY], source 가 퇴화(행렬식 0)면 0.
     *
     * @param cropRect crop rect (element 로컬 EMU).
     * @param source source rect 배치.
     * @return 최대 배율 k (0 이상).
     */
    fun fitScale(cropRect: RectEMU, source: SourcePlacement): Double {
        val det = source.determinant
        if (det == 0.0 || !det.isFinite()) return 0.0
        val sign = if (det > 0.0) 1.0 else -1.0
        val scaledUnit = det * sign
        val toCenter = Vec2(
            (cropRect.left + cropRect.right) / 2.0,
            (cropRect.top + cropRect.bottom) / 2.0
        ) - source.origin
        val a = cropRect.width / 2.0
        val b = cropRect.height / 2.0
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

    /**
     * source x축(이미지 원본 위 변 방향)의 element 로컬 각도(도) — 화면 y 아래 좌표에서 시계 방향 양수.
     * source 가 crop rect 에 나란하면 0 이다.
     */
    fun sourceAngleDegrees(source: SourcePlacement): Double =
        Math.toDegrees(kotlin.math.atan2(source.xAxis.y, source.xAxis.x))

    // ==================== source 배치 산식 private helpers ====================

    private class CropCorner(val point: Vec2, val isRight: Boolean, val isBottom: Boolean)

    private fun cropCorners(rect: RectEMU): List<CropCorner> = listOf(
        CropCorner(Vec2(rect.left.toDouble(), rect.top.toDouble()), isRight = false, isBottom = false),
        CropCorner(Vec2(rect.right.toDouble(), rect.top.toDouble()), isRight = true, isBottom = false),
        CropCorner(Vec2(rect.left.toDouble(), rect.bottom.toDouble()), isRight = false, isBottom = true),
        CropCorner(Vec2(rect.right.toDouble(), rect.bottom.toDouble()), isRight = true, isBottom = true)
    )

    /**
     * [corner] 가 변위 (dx · [weightX], dy · [weightY]) 만큼 움직여도 [source] 안(분율 `[0, 1]²`)에 남는 변위 반평면 4개.
     * 분율은 `u0 + weightX·dx·gx + weightY·dy·gy` (gx · gy = 선형부 역의 열) 로 변위에 선형이다.
     */
    private fun insideSourcePlanes(source: SourcePlacement, corner: Vec2, weightX: Double, weightY: Double): List<HalfPlane> {
        val u0 = source.inverse(corner)
        val gx = source.inverseLinear(Vec2(1.0, 0.0))
        val gy = source.inverseLinear(Vec2(0.0, 1.0))
        val ax = weightX * gx.x
        val bx = weightY * gy.x
        val ay = weightX * gx.y
        val by = weightY * gy.y
        return listOf(
            HalfPlane(ax, bx, 1.0 - u0.x),
            HalfPlane(-ax, -bx, u0.x),
            HalfPlane(ay, by, 1.0 - u0.y),
            HalfPlane(-ay, -by, u0.y)
        )
    }

    /** 고정한 축의 변위를 0 으로 묶는 반평면 둘. */
    private fun pinned(axisX: Boolean): List<HalfPlane> =
        if (axisX) listOf(HalfPlane(1.0, 0.0, 0.0), HalfPlane(-1.0, 0.0, 0.0))
        else listOf(HalfPlane(0.0, 1.0, 0.0), HalfPlane(0.0, -1.0, 0.0))

    /** crop rect 가로 변의 최소 길이(EMU) — 변 벡터의 분율 길이가 [MIN_CROP_FRACTION] 인 길이. 축 정렬이면 `0.05 × source 폭`. */
    private fun minWidth(source: SourcePlacement): Double =
        MIN_CROP_FRACTION / length(source.inverseLinear(Vec2(1.0, 0.0)))

    /** crop rect 세로 변의 최소 길이(EMU) — [minWidth] 의 세로판. */
    private fun minHeight(source: SourcePlacement): Double =
        MIN_CROP_FRACTION / length(source.inverseLinear(Vec2(0.0, 1.0)))

    private fun length(v: Vec2): Double = kotlin.math.hypot(v.x, v.y)

    /** `0 ≤ u + k·v ≤ unit` 이 k 에 주는 상한(v = 0 이면 무제한). */
    private fun scaleBound(u: Double, v: Double, unit: Double): Double = when {
        v > 0.0 -> (unit - u) / v
        v < 0.0 -> u / -v
        else -> Double.POSITIVE_INFINITY
    }

    /** 2 차원 외적 `p.x · q.y − p.y · q.x`. */
    private fun cross(p: Vec2, q: Vec2): Double = p.x * q.y - p.y * q.x

    /** `[0, 1]` 밖으로 [FOLD_EPSILON] 이내만큼 나간 성분을 경계값으로 붙인다. */
    private fun snapUnit(p: Vec2): Vec2 = Vec2(snapUnit(p.x), snapUnit(p.y))

    private fun snapUnit(v: Double): Double = when {
        v < 0.0 && v >= -FOLD_EPSILON -> 0.0
        v > 1.0 && v <= 1.0 + FOLD_EPSILON -> 1.0
        else -> v
    }

    private fun near(v: Double, target: Double): Boolean = kotlin.math.abs(v - target) <= FOLD_EPSILON
}
