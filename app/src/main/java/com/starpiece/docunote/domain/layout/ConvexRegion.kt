package com.starpiece.docunote.domain.layout

import kotlin.math.abs
import kotlin.math.hypot

/**
 * 2 차원 계산용 점 · 벡터 (Double).
 *
 * 단위 없는 산식 값이다 — 받는 함수의 KDoc 이 공간을 적는다(예: element 로컬 page-local EMU · source 분율 · 변위 공간).
 * 산식 밖 경계에서는 `RectEMU` · `PointEMU` 같은 단위 있는 타입으로 내린다.
 */
data class Vec2(val x: Double, val y: Double) {
    operator fun plus(other: Vec2): Vec2 = Vec2(x + other.x, y + other.y)
    operator fun minus(other: Vec2): Vec2 = Vec2(x - other.x, y - other.y)
    operator fun times(scale: Double): Vec2 = Vec2(x * scale, y * scale)

    /** 내적. */
    fun dot(other: Vec2): Double = x * other.x + y * other.y

    companion object {
        val ZERO = Vec2(0.0, 0.0)
    }
}

/**
 * 반평면 `a·x + b·y ≤ c`.
 *
 * @property a x 계수.
 * @property b y 계수.
 * @property c 우변.
 */
data class HalfPlane(val a: Double, val b: Double, val c: Double) {
    /** [p] 에서 경계까지 넘친 양 `a·x + b·y − c` (0 이하면 안). */
    fun excess(p: Vec2): Double = a * p.x + b * p.y - c
}

/**
 * 반평면들의 교집합 — 볼록 다각형(비거나 선분 · 점으로 퇴화할 수 있다).
 *
 * crop 산식이 "끄는 꼭짓점이 source 안 · 최소 크기 · 페이지 안" 같은 선형 제약을 모아 포인터 목표의 **가장 가까운 허용
 * 자리**를 찾는 데 쓴다 — 경로와 무관한 결정론 투영이다(같은 입력이면 같은 결과).
 *
 * 구현: 넉넉한 상자([BOX_HALF_EXTENT])를 반평면으로 차례로 잘라(Sutherland–Hodgman) 꼭짓점 목록을 만들고, 점이 안이면
 * 그대로, 밖이면 다각형 변(선분)마다 가장 가까운 점 중 거리가 가장 작은 것을 고른다(같으면 변 순서 앞쪽). 반평면은 법선을
 * 단위 길이로 정규화해 쓰므로 넘친 양이 좌표 거리와 같은 단위다 — 경계 판정은 그 거리의 허용 오차([TOLERANCE])로 해, 등식
 * 두 개로 만든 선분 · 점 영역도 비지 않는다. 계수가 둘 다 0 인 반평면은 `0 ≤ c` 판정만 남는다(거짓이면 영역이 빈다).
 *
 * @property halfPlanes 교집합을 이루는 반평면 목록(순서는 결과에 영향이 없다 — 동률 선택만 다각형 변 순서를 따른다).
 */
class ConvexRegion(val halfPlanes: List<HalfPlane>) {

    /** 법선을 단위 길이로 맞춘 반평면 — 넘친 양이 좌표 거리. 계수가 둘 다 0 이면 null(상수 판정). */
    private val normalized: List<HalfPlane?> = halfPlanes.map { plane ->
        val length = hypot(plane.a, plane.b)
        if (length == 0.0) null else HalfPlane(plane.a / length, plane.b / length, plane.c / length)
    }

    /** 계수가 둘 다 0 인 반평면 중 `0 ≤ c` 가 거짓인 것이 있으면 영역 전체가 빈다. */
    private val trivialEmpty: Boolean = halfPlanes.any { it.a == 0.0 && it.b == 0.0 && it.c < 0.0 }

    /** 교집합 다각형의 꼭짓점(반시계 · 시계 순서 무관, 상자 꼭짓점에서 시작). 비면 빈 목록. */
    private val vertices: List<Vec2> by lazy { clip() }

    /** [p] 가 영역 안(경계 포함)인가. */
    fun contains(p: Vec2): Boolean =
        !trivialEmpty && normalized.all { it == null || it.excess(p) <= tolerance(it) }

    /**
     * 영역 안에서 [p] 에 가장 가까운 점 — 안이면 [p] 그대로, 영역이 비면 null.
     */
    fun nearestPoint(p: Vec2): Vec2? {
        if (vertices.isEmpty()) return null
        if (contains(p)) return p
        if (vertices.size == 1) return vertices[0]
        var best: Vec2? = null
        var bestDistance = Double.POSITIVE_INFINITY
        val n = vertices.size
        for (i in 0 until n) {
            val candidate = closestOnSegment(p, vertices[i], vertices[(i + 1) % n])
            val d = (candidate - p).let { it.dot(it) }
            if (d < bestDistance) {
                bestDistance = d
                best = candidate
            }
        }
        return best
    }

    /** 두 영역의 교집합. */
    fun intersect(other: ConvexRegion): ConvexRegion = ConvexRegion(halfPlanes + other.halfPlanes)

    private fun clip(): List<Vec2> {
        var polygon = listOf(
            Vec2(-BOX_HALF_EXTENT, -BOX_HALF_EXTENT),
            Vec2(BOX_HALF_EXTENT, -BOX_HALF_EXTENT),
            Vec2(BOX_HALF_EXTENT, BOX_HALF_EXTENT),
            Vec2(-BOX_HALF_EXTENT, BOX_HALF_EXTENT)
        )
        if (trivialEmpty) return emptyList()
        for (plane in normalized) {
            if (plane == null) continue
            if (polygon.isEmpty()) return emptyList()
            polygon = clipBy(polygon, plane)
        }
        return polygon
    }

    private fun clipBy(polygon: List<Vec2>, plane: HalfPlane): List<Vec2> {
        val tol = tolerance(plane)
        val out = mutableListOf<Vec2>()
        val n = polygon.size
        for (i in 0 until n) {
            val current = polygon[i]
            val next = polygon[(i + 1) % n]
            val currentExcess = plane.excess(current)
            val nextExcess = plane.excess(next)
            val currentInside = currentExcess <= tol
            val nextInside = nextExcess <= tol
            if (currentInside) out.add(current)
            if (currentInside != nextInside) {
                // 경계와 만나는 점 — excess 가 선형이라 0 이 되는 비율로 보간한 뒤, 보간의 부동소수 오차(상자 크기 비례)를
                // 법선 방향으로 경계 위에 다시 붙인다(정규화한 반평면이라 excess 가 곧 경계까지의 거리).
                val ratio = currentExcess / (currentExcess - nextExcess)
                val interpolated = current + (next - current) * ratio
                out.add(interpolated - Vec2(plane.a, plane.b) * plane.excess(interpolated))
            }
        }
        return dedupe(out)
    }

    /** 연속으로 겹친 점을 지운다(퇴화 다각형에서 같은 점이 반복된다). */
    private fun dedupe(points: List<Vec2>): List<Vec2> {
        val out = mutableListOf<Vec2>()
        for (p in points) {
            if (out.isEmpty() || !samePoint(out.last(), p)) out.add(p)
        }
        while (out.size > 1 && samePoint(out.first(), out.last())) out.removeAt(out.lastIndex)
        return out
    }

    private fun samePoint(a: Vec2, b: Vec2): Boolean =
        abs(a.x - b.x) <= POINT_TOLERANCE && abs(a.y - b.y) <= POINT_TOLERANCE

    private fun closestOnSegment(p: Vec2, a: Vec2, b: Vec2): Vec2 {
        val ab = b - a
        val lengthSquared = ab.dot(ab)
        if (lengthSquared == 0.0) return a
        val t = ((p - a).dot(ab) / lengthSquared).coerceIn(0.0, 1.0)
        return a + ab * t
    }

    /** 정규화한 반평면의 경계 허용 오차 — 좌표 거리. 원점에서 먼 경계는 부동소수 상대 오차만큼 넓힌다. */
    private fun tolerance(plane: HalfPlane): Double = TOLERANCE + abs(plane.c) * RELATIVE_TOLERANCE

    companion object {
        /**
         * 시작 상자의 반폭 — EMU 변위(페이지 수백만 ~ 수천만 EMU)보다 충분히 크고, 상자 꼭짓점을 거친 교점 보간의 부동소수
         * 오차(상자 크기 × 1e-16)가 1 EMU 보다 훨씬 작게 남는 크기.
         */
        const val BOX_HALF_EXTENT: Double = 1e9

        /** 경계 판정 허용 오차(좌표 거리). EMU 변위에서 1 EMU 보다 훨씬 작다. */
        const val TOLERANCE: Double = 1e-6

        /** 원점에서 먼 경계의 상대 허용 오차. */
        private const val RELATIVE_TOLERANCE: Double = 1e-12

        /** 같은 점으로 볼 좌표 차. */
        private const val POINT_TOLERANCE: Double = 1e-6
    }
}
