package com.starpiece.docunote.domain.document.model

import com.starpiece.docunote.domain.document.body.LodFactory
import com.starpiece.docunote.domain.handwriting.brush.StrokeCurveGeometry
import com.starpiece.docunote.domain.handwriting.brush.StrokeInkExtent
import com.starpiece.docunote.domain.handwriting.model.PenType
import com.starpiece.docunote.domain.layout.CoordinateSystem
import com.starpiece.docunote.domain.layout.CoordinateValidator
import com.starpiece.docunote.domain.layout.model.RectEMU
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.max

/**
 * 획의 **잉크 경계**(page-local EMU) — LOD 로 그린 렌더 곡선 · 끝 캡 · 반폭이 넘지 않는 상한. element 만으로(점 범위 · LOD ·
 * 펜 종류 · 굵기) 산출해 원본 상주 여부와 무관하다(같은 element → 같은 경계). 결과는 점 범위를 반폭 상한만큼 넓힌 사각형을
 * 언제나 포함한다.
 *
 * 렌더는 점을 Catmull-Rom 곡선으로 잇고(점 범위 밖으로 휠 수 있다), 그 전에 가까운 점을 걸러내며, 필압 펜은 외곽선과 반폭보다
 * 둥근 끝 캡을 그린다([StrokeCurveGeometry]). 산식:
 *
 * - 반폭 상한 `h`([StrokeInkExtent.maxHalfWidthEmu]), 장력 계수 `c = TENSION / 3`
 * - 펜 종류 배수 `W` — 펜 · 형광펜 1(중심선 둥근 끝 · 최대 굵기), 필압 펜 `max(1 + 2c, 1 + 2 × CAP_CONTROL_RATIO)`(외곽선 · 끝 캡).
 *   지우개는 그리지 않으므로 점 범위 + `h` 그대로
 * - 걸러내기 거리 상한 `δ` — 렌더 dpi 가 [CoordinateValidator.MIN_DPI] 이상일 때 px 최소 거리의 EMU 와 반폭 비례분 중 큰 값(1 %
 *   여유 — 렌더의 `Float` px 거리 반올림)
 * - 점 `i` 의 앞 이웃 집합 `F(i)` = `i` 다음 점부터 `i` 에서 `δ` 이상 떨어진 첫 점까지, 뒤 이웃 집합 `B(i)` = `i ∈ F(p)` 인 `p` —
 *   렌더가 점을 걸러내도 남은 점의 앞 · 뒤 이웃은 이 집합 안이다
 * - 곡선 상자 = 모든 LOD 점과, 내부 점마다 축별 `[Q_i − c·D(i), Q_i + c·D(i)]`(`D(i)` = F · B 의 점 짝이 그 축에서 벌어지는 최대) —
 *   Catmull-Rom 제어점이 그 구간 안이고, 곡선은 제어점 껍질 안이다
 * - 경계 = `bounds.expand(W·h)` ∪ 곡선 상자`.expand(W·h + T)` — `T` = LOD 허용 오차([LodFactory.STROKE_TOLERANCE_EMU])
 *
 * 원본으로 그린 곡선은 산식 보장 밖이다 — LOD 는 원본 점을 직선까지의 거리로 솎아 버린 점이 만드는 돌출을 모른다. `T` 는 그
 * 몫의 여유이고, 원본 점이 촘촘해 돌출이 대개 더 작다.
 *
 * @return 잉크 경계 (Page-local EMU).
 */
internal fun StrokeElement.strokeInkBoundsEmu(): RectEMU {
    val h = StrokeInkExtent.maxHalfWidthEmu(penType, baseWidth)
    val c = StrokeCurveGeometry.TENSION.toDouble() / 3.0
    val widthFactor = when (penType) {
        PenType.PEN, PenType.HIGHLIGHTER -> 1.0
        PenType.PRESSURE_PEN -> max(1.0 + 2.0 * c, 1.0 + 2.0 * StrokeCurveGeometry.CAP_CONTROL_RATIO)
        PenType.ERASER -> return bounds.expand(h)
    }
    val inkMargin = ceil(widthFactor * h).toLong()
    val pointBounds = bounds.expand(inkMargin)
    val n = lod.size
    if (n == 0) return pointBounds

    val xs = LongArray(n) { origin.x + lod.x(it) }
    val ys = LongArray(n) { origin.y + lod.y(it) }
    val delta = ceil(
        1.01 * max(
            CoordinateSystem.pixelToEMU(StrokeCurveGeometry.MIN_SEGMENT_DISTANCE_PX, CoordinateValidator.MIN_DPI).toDouble(),
            StrokeCurveGeometry.HALF_WIDTH_DISTANCE_RATIO.toDouble() * h
        )
    )
    val deltaSquared = delta * delta

    // 앞 이웃 집합 F(i) = {i+1, …, forwardEnd[i]} — i 에서 δ 이상 떨어진 첫 점까지(없으면 마지막 점).
    val forwardEnd = IntArray(n) { i ->
        var j = i + 1
        while (j < n - 1) {
            val dx = (xs[j] - xs[i]).toDouble()
            val dy = (ys[j] - ys[i]).toDouble()
            if (dx * dx + dy * dy >= deltaSquared) break
            j++
        }
        minOf(j, n - 1)
    }
    // 뒤 이웃 집합 B(i) = {p < i : i ∈ F(p)} 의 축별 최소 · 최대.
    val backMinX = LongArray(n) { Long.MAX_VALUE }
    val backMaxX = LongArray(n) { Long.MIN_VALUE }
    val backMinY = LongArray(n) { Long.MAX_VALUE }
    val backMaxY = LongArray(n) { Long.MIN_VALUE }
    for (p in 0 until n - 1) {
        for (q in p + 1..forwardEnd[p]) {
            backMinX[q] = minOf(backMinX[q], xs[p])
            backMaxX[q] = maxOf(backMaxX[q], xs[p])
            backMinY[q] = minOf(backMinY[q], ys[p])
            backMaxY[q] = maxOf(backMaxY[q], ys[p])
        }
    }

    var left = xs.min()
    var top = ys.min()
    var right = xs.max()
    var bottom = ys.max()
    for (i in 1 until n - 1) {
        var forwardMinX = Long.MAX_VALUE
        var forwardMaxX = Long.MIN_VALUE
        var forwardMinY = Long.MAX_VALUE
        var forwardMaxY = Long.MIN_VALUE
        for (q in i + 1..forwardEnd[i]) {
            forwardMinX = minOf(forwardMinX, xs[q])
            forwardMaxX = maxOf(forwardMaxX, xs[q])
            forwardMinY = minOf(forwardMinY, ys[q])
            forwardMaxY = maxOf(forwardMaxY, ys[q])
        }
        val spreadX = max((forwardMaxX - backMinX[i]).toDouble(), (backMaxX[i] - forwardMinX).toDouble())
        val spreadY = max((forwardMaxY - backMinY[i]).toDouble(), (backMaxY[i] - forwardMinY).toDouble())
        left = minOf(left, floor(xs[i] - c * spreadX).toLong())
        right = maxOf(right, ceil(xs[i] + c * spreadX).toLong())
        top = minOf(top, floor(ys[i] - c * spreadY).toLong())
        bottom = maxOf(bottom, ceil(ys[i] + c * spreadY).toLong())
    }
    val curveBox = RectEMU(left, top, right, bottom)
    return pointBounds.union(curveBox.expand(inkMargin + LodFactory.STROKE_TOLERANCE_EMU))
}
