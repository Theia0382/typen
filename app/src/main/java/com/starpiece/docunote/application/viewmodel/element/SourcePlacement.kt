package com.starpiece.docunote.application.viewmodel.element

import com.starpiece.docunote.domain.layout.Vec2
import kotlin.math.cos
import kotlin.math.round
import kotlin.math.sin

/**
 * source rect(이미지 원본 전체가 놓인 사각형)의 element 로컬 배치 — source 분율 (s, t) 를 element 로컬 page-local EMU
 * (element transform 적용 전)로 보내는 affine 사상 `P(s, t) = origin + s · xAxis + t · yAxis`.
 *
 * crop 이 source 축에 나란하면 축 정렬 사각형이고, source 가 crop rect 아래에서 돌았거나 그 뒤 crop rect 가 한 축으로
 * 늘어났으면 기운 사각형 · 평행사변형이다. 값은 산식 안에서만 Double 로 다루고, 경계(controller · renderer 가 받는 값)는
 * `RectEMU` · `PointEMU` · `ImageCrop` 로 내린다 — [ImageCropGeometry.sourcePlacement] 가 만들고 [ImageCropGeometry.cropFor]
 * 가 다시 분율로 바꾼다.
 *
 * @property origin source 분율 (0, 0) — 이미지 원본 왼쪽 위 — 의 element 로컬 위치(EMU).
 * @property xAxis source 분율 s 가 0 → 1 일 때의 변위(EMU) — 이미지 원본 위 변.
 * @property yAxis source 분율 t 가 0 → 1 일 때의 변위(EMU) — 이미지 원본 왼 변.
 */
data class SourcePlacement(val origin: Vec2, val xAxis: Vec2, val yAxis: Vec2) {

    /** 선형부 행렬식(xAxis × yAxis) — 0 이면 퇴화. */
    val determinant: Double get() = xAxis.x * yAxis.y - xAxis.y * yAxis.x

    /** source 분율 ([s], [t]) 의 element 로컬 위치(EMU). */
    fun map(s: Double, t: Double): Vec2 = origin + xAxis * s + yAxis * t

    /**
     * element 로컬 위치 [p](EMU)의 source 분율 — [map] 의 역. 퇴화([determinant] 0)면 결과가 유한하지 않다
     * (호출자가 퇴화 배치를 만들지 않는다 — [ImageCropGeometry.sourcePlacement] 가 기본 배치로 흡수).
     */
    fun inverse(p: Vec2): Vec2 = inverseLinear(p - origin)

    /** element 로컬 변위 [d](EMU)의 source 분율 변위 — 선형부의 역. */
    fun inverseLinear(d: Vec2): Vec2 {
        val det = determinant
        return Vec2(
            (d.x * yAxis.y - d.y * yAxis.x) / det,
            (xAxis.x * d.y - xAxis.y * d.x) / det
        )
    }

    /**
     * [center] 둘레로 [degrees] 만큼 돈 배치 — 화면 좌표(y 아래)에서 양수가 시계 방향(`transform.rotation` 과 같은 부호).
     *
     * [degrees] 가 90° 의 정수배이면 sin · cos 를 정확값(0 · ±1)으로 쓴다 — 스냅 목표가 정확히 그 각도라, 부동소수 잡음이
     * 덮는 배율(예: 4:3 의 90° 0.75)을 0.7499… 로 만들어 안쪽 반올림이 1 EMU 더 줄이는 것을 막는다.
     */
    fun rotatedAbout(center: Vec2, degrees: Double): SourcePlacement {
        val (c, s) = cosSin(degrees)
        fun rotate(v: Vec2) = Vec2(v.x * c - v.y * s, v.x * s + v.y * c)
        return SourcePlacement(
            origin = center + rotate(origin - center),
            xAxis = rotate(xAxis),
            yAxis = rotate(yAxis)
        )
    }

    /** source 네 꼭짓점 (0,0) · (1,0) · (1,1) · (0,1) 의 element 로컬 위치(EMU) — 이 순서로 한 바퀴. */
    fun corners(): List<Vec2> = listOf(map(0.0, 0.0), map(1.0, 0.0), map(1.0, 1.0), map(0.0, 1.0))

    private fun cosSin(degrees: Double): Pair<Double, Double> {
        val quarterTurns = degrees / 90.0
        val rounded = round(quarterTurns)
        if (quarterTurns == rounded) {
            return when (Math.floorMod(rounded.toLong(), 4L)) {
                0L -> 1.0 to 0.0
                1L -> 0.0 to 1.0
                2L -> -1.0 to 0.0
                else -> 0.0 to -1.0
            }
        }
        val radians = Math.toRadians(degrees)
        return cos(radians) to sin(radians)
    }
}
