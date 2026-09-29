package com.starpiece.docunote.domain.layout

import com.starpiece.docunote.domain.layout.model.PointEMU
import com.starpiece.docunote.domain.layout.model.RectEMU
import kotlin.math.abs
import kotlin.math.roundToLong
import kotlin.math.sqrt

/**
 * 도형·이미지 배치 경계의 페이지 사각형 배치 산식 SSoT.
 *
 * 도형·이미지는 잉크 경계(회전·이동이 반영된 축 정렬 경계 상자를 선 잉크 돌출만큼 넓힌 경계 —
 * [com.starpiece.docunote.domain.document.model.inkBoundsEmu])가 owner 페이지 사각형
 * (`pageSettings.pageSize.toRectEMU()` — committed 렌더의 element clip 과 같은 사각형) 안에
 * 머문다 — 벽에 닿은 선이 잘리지 않는다. 이 object 는 사각형(과 사각형을 내는 함수)만 받으며, 어떤 경계를
 * 넘길지는 호출측이 정한다(배치 경로는 모두 잉크 경계를 넘긴다).
 *
 * 이동·리사이즈·crop·회전 커밋·스타일 변경 커밋·도형 그리기 확정·용지 변경이 모두 이 object 의 세 함수로만
 * 그 규칙을 판정·집행한다 — 평행 이동([translationInto]), 초과량 비악화 판정([overflowNotIncreased]),
 * 리사이즈·crop 의 벽 따라 미끄러짐([nearestAllowedDelta]). 산식은 이 한 곳에 있으며, 다른 배치 경로도 경계
 * 산식을 따로 두지 않고 이 함수들을 쓴다.
 *
 * # 페이지보다 큰 축
 *
 * 한 축의 폭(높이)이 페이지보다 크면 그 축은 페이지 안에 들 수 없다. 그 축에서는 element 가
 * **페이지를 덮는** 범위, 즉 페이지의 두 변이 모두 element 안에 드는 위치만 허용한다 — 가장자리
 * 안쪽으로 빈틈이 생기는 위치로는 옮기지 않는다.
 *
 * # 좌표
 *
 * 받는 사각형(경계 함수가 내는 사각형 포함)은 모두 같은 owner 페이지 기준 page-local EMU 이고, 변위는
 * EMU 다. 페이지 밖 좌표(음수 포함)를 그대로 받는다 — [RectEMU.validate] 를 호출하지 않는다.
 *
 * # Domain Layer 순수성
 *
 * `android.*` / `androidx.*` 의존 0. 입출력은 정수(EMU)다 — [nearestAllowedDelta] 의 모형 풀이만 내부에서
 * 부동소수 산술을 쓰고, 결과 변위는 정수로 반올림한 뒤 실제 경계로 판정한다.
 */
object ElementPagePlacement {

    /**
     * [visible] 을 [page] 안으로 넣는 최소 평행 이동을 축별로 산출한다.
     *
     * 축마다 독립이다 — 넘친 축만 움직이고, 이미 들어 있는 축은 0 이다. 두 축 모두 들어 있으면
     * `(0, 0)` 이다(항등).
     *
     * - 폭이 페이지 이하: 왼쪽으로 넘쳤으면 왼쪽 변에, 오른쪽으로 넘쳤으면 오른쪽 변에 맞춘다.
     * - 폭이 페이지 초과: `visible.left ∈ [page.right − visible.width, page.left]` 로 맞춘다
     *   (페이지를 덮는 범위 — 클래스 KDoc).
     *
     * 세로 축도 같은 규칙이다.
     *
     * @param visible 옮길 element 의 판정 경계 — 잉크 경계 (page-local EMU).
     * @param page owner 페이지 사각형 (page-local EMU).
     * @return [visible] 에 더할 평행 이동 `(dx, dy)` (EMU).
     */
    fun translationInto(visible: RectEMU, page: RectEMU): PointEMU = PointEMU(
        x = axisTranslation(visible.left, visible.right, page.left, page.right),
        y = axisTranslation(visible.top, visible.bottom, page.top, page.bottom)
    )

    /**
     * [candidate] 의 페이지 초과량이 [reference] 보다 어느 변에서도 늘지 않았는지 판정한다.
     *
     * 네 변 각각 "그 변 밖으로 넘어간 양"(넘지 않았으면 0)을 구해, 네 변 모두
     * `candidate ≤ reference` 이면 true 다. [reference] 가 페이지 안이면 "candidate 가 페이지
     * 안" 과 같다. [reference] 가 이미 페이지 밖이면 더 넘치지만 않으면 허용한다 — 이미 넘친
     * element 를 줄이는 조작을 막지 않기 위해서다.
     *
     * @param candidate 조작 결과 후보의 판정 경계 — 잉크 경계 (page-local EMU).
     * @param reference 조작 시작 시점의 판정 경계 — 잉크 경계 (page-local EMU).
     * @param page owner 페이지 사각형 (page-local EMU).
     * @return 네 변 모두 초과량이 늘지 않았으면 true.
     */
    fun overflowNotIncreased(candidate: RectEMU, reference: RectEMU, page: RectEMU): Boolean =
        overflowLeft(candidate, page) <= overflowLeft(reference, page) &&
            overflowTop(candidate, page) <= overflowTop(reference, page) &&
            overflowRight(candidate, page) <= overflowRight(reference, page) &&
            overflowBottom(candidate, page) <= overflowBottom(reference, page)

    /**
     * 변위 [dx]·[dy] 로 만든 후보가 페이지 밖으로 더 넘치면, 허용되는 변위 가운데 포인터 변위에 가장 가까운
     * 변위를 찾는다 — 리사이즈·crop 이 벽에 닿은 뒤 벽을 따라 미끄러지는 규칙(2D 투영).
     *
     * 허용 = [overflowNotIncreased]`(boundsAt(x, y), reference, page)`. 네 변마다 "그 변이 `max(벽, grab 시점
     * 값)` 을 넘지 않는다" 는 반평면 조건과 같다. 회전 사각형 · 이미지 꼭짓점처럼 후보 경계의 각 변이 변위의
     * 1차식이면 허용 영역은 볼록 다각형이고, 결과는 그 위로의 투영이다 — 회전 없는 도형처럼 허용 영역이 축
     * 정렬 상자면 축별 clamp(닿은 축만 멈춤)와 같다.
     *
     * # 절차
     *
     * 1. **항등** — `(dx, dy)` 가 허용이면 그대로.
     * 2. **1차 모형** — 기준점 q 에서 변위 성분별 할선(폭 = 포인터까지의 거리, 최소 [MIN_SECANT])으로 네 변의
     *    기울기를 얻는다.
     * 3. **2D 볼록 2차 문제** — 모형 반평면 안에서 포인터에 가장 가까운 점을 닫힌 식으로 푼다(포인터 자신 ·
     *    경계선별 수직 투영 · 경계선 쌍의 교점 중 실현 가능한 최근접). 등호로 걸린 반평면이 활성 변(벽에 걸린
     *    변)이다.
     * 4. **재수립** — 실제 경계가 모형과 [MODEL_TOLERANCE] 넘게 어긋나면(조각별 1차 · 뒤집힘 · crop 프레임 한계)
     *    그 점을 기준으로 모형을 다시 세운다(최대 [MAX_RELINEARIZE] 회).
     * 5. **엄격 마무리** — 회전 산술의 절사로 활성 변이 몇 EMU 넘쳤으면 활성 변의 안쪽 법선 방향으로 1, 2, 4, …,
     *    [NUDGE_MAX] EMU 물러난다. 법선은 벽을 가로지르는 방향이라 벽과 나란한 방향의 절사 조각을 밟지 않는다 —
     *    벽을 따라가는 위치는 모형(연속 산식)이 정하고 판정 탐색을 하지 않으므로 프레임마다 튀지 않는다.
     * 6. **접촉 마무리** — 모형이 벽을 빗나가 어느 활성 변도 실제로 벽에 닿지 않았으면 그 점에서 포인터로 가는
     *    선분 위의 가장 먼 허용점으로 옮긴다 — 변 앞에서 멈추지 않는다.
     * 7. **안전 폴백** — 위에서 허용점을 얻지 못하면 원점에서 포인터로 가는 선분 위의 가장 먼 허용점. 원점도
     *    허용이 아니면(grab 시점 기하를 원점에서 재현하지 못하는 후보) 원점.
     *
     * 결과는 (reference, 포인터 변위) 만의 함수다 — 드래그 경로와 무관하다. 1차 구간에서는 투영이 비확장이라
     * 포인터가 조금 움직이면 결과도 조금만 움직인다. 1차가 아닌 구간(다각형 정점 전환 · 뒤집힘 · crop 프레임
     * 한계)은 허용과 벽 접촉만 보장하고 최근접은 보장하지 않는다.
     *
     * @param dx 포인터 누적 변위 X (EMU).
     * @param dy 포인터 누적 변위 Y (EMU).
     * @param reference 조작 시작 시점의 판정 경계 — 잉크 경계 (page-local EMU).
     * @param page owner 페이지 사각형 (page-local EMU).
     * @param boundsAt 변위 → 후보의 판정 경계(잉크 경계). 원점은 grab 시점 기하다.
     * @return 허용되는 변위 (EMU).
     */
    fun nearestAllowedDelta(
        dx: Long,
        dy: Long,
        reference: RectEMU,
        page: RectEMU,
        boundsAt: (Long, Long) -> RectEMU
    ): PointEMU {
        fun allowed(x: Long, y: Long): Boolean = overflowNotIncreased(boundsAt(x, y), reference, page)
        if (allowed(dx, dy)) return PointEMU(dx, dy)

        val limits = SideLimits(
            left = minOf(page.left, reference.left),
            top = minOf(page.top, reference.top),
            right = maxOf(page.right, reference.right),
            bottom = maxOf(page.bottom, reference.bottom)
        )

        var q = PointEMU(0L, 0L)
        var solution: ModelSolution? = null
        for (attempt in 0..MAX_RELINEARIZE) {
            val model = linearModel(q, dx, dy, limits, boundsAt)
            val solved = model.nearestFeasible(dx.toDouble(), dy.toDouble()) ?: break
            solution = solved
            if (attempt == MAX_RELINEARIZE || model.agrees(solved, boundsAt(solved.point.x, solved.point.y))) break
            q = solved.point
        }

        val finished = solution?.let { strictlyFinished(it, ::allowed) }
        if (finished != null) {
            return if (touchesActiveWall(finished, solution, boundsAt)) {
                finished
            } else {
                farthestAllowedOnSegment(finished, PointEMU(dx, dy), ::allowed)
            }
        }
        if (!allowed(0L, 0L)) return PointEMU(0L, 0L)
        return farthestAllowedOnSegment(PointEMU(0L, 0L), PointEMU(dx, dy), ::allowed)
    }

    /** 네 변의 허용 한계 — left · top 은 이 값 이상, right · bottom 은 이 값 이하. */
    private class SideLimits(val left: Long, val top: Long, val right: Long, val bottom: Long) {
        fun limitOf(side: Int): Long = when (side) {
            SIDE_LEFT -> left
            SIDE_TOP -> top
            SIDE_RIGHT -> right
            else -> bottom
        }
    }

    /**
     * 변 하나의 모형 반평면 `n · p ≤ e` (p = 변위). left · top 은 부호([sign] = −1)를 뒤집어 "넘침 방향이 +" 가
     * 되게 둔다.
     */
    private class HalfPlane(
        val side: Int,
        val sign: Double,
        val limit: Long,
        val nx: Double,
        val ny: Double,
        val e: Double
    ) {
        fun value(x: Double, y: Double): Double = nx * x + ny * y - e
        val normSquared: Double get() = nx * nx + ny * ny

        /** 실제 경계 [actual] 의 이 변이 한계를 넘은 양 (넘치면 +, 안쪽이면 −). */
        fun excessOf(actual: RectEMU): Double = sign * (sideOf(actual, side) - limit)
    }

    /** 2D 2차 문제의 해 — 정수로 반올림한 변위와 등호로 걸린 활성 변(들). */
    private class ModelSolution(val point: PointEMU, val active: List<HalfPlane>)

    private class LinearModel(val planes: List<HalfPlane>) {

        /** 모형 반평면 안에서 (tx, ty) 에 가장 가까운 점 — 볼록 2차 문제의 KKT 후보 열거. 실현 가능한 후보가 없으면 null. */
        fun nearestFeasible(tx: Double, ty: Double): ModelSolution? {
            val candidates = ArrayList<Pair<DoubleArray, List<HalfPlane>>>()
            candidates += doubleArrayOf(tx, ty) to emptyList()
            for (plane in planes) {
                if (plane.normSquared <= 0.0) continue
                val excess = plane.value(tx, ty)
                if (excess <= 0.0) continue
                val k = excess / plane.normSquared
                candidates += doubleArrayOf(tx - k * plane.nx, ty - k * plane.ny) to listOf(plane)
            }
            for (i in planes.indices) {
                for (j in i + 1 until planes.size) {
                    val a = planes[i]
                    val b = planes[j]
                    val det = a.nx * b.ny - a.ny * b.nx
                    if (abs(det) < DETERMINANT_EPSILON) continue
                    val x = (a.e * b.ny - a.ny * b.e) / det
                    val y = (a.nx * b.e - a.e * b.nx) / det
                    candidates += doubleArrayOf(x, y) to listOf(a, b)
                }
            }
            val best = candidates
                .filter { (p, _) -> planes.all { it.value(p[0], p[1]) <= FEASIBILITY_EPSILON } }
                .minByOrNull { (p, _) -> (p[0] - tx) * (p[0] - tx) + (p[1] - ty) * (p[1] - ty) }
                ?: return null
            return ModelSolution(PointEMU(best.first[0].roundToLong(), best.first[1].roundToLong()), best.second)
        }

        /** 실제 경계 [actual] 가 해 [solution] 에서 모형과 맞는가 — 활성 변은 한계에, 비활성 변은 한계 안에. */
        fun agrees(solution: ModelSolution, actual: RectEMU): Boolean = planes.all { plane ->
            val excess = plane.excessOf(actual)
            if (plane in solution.active) abs(excess) <= MODEL_TOLERANCE else excess <= MODEL_TOLERANCE
        }
    }

    /** 기준점 [q] 에서 네 변의 할선 모형을 세운다. */
    private fun linearModel(
        q: PointEMU,
        dx: Long,
        dy: Long,
        limits: SideLimits,
        boundsAt: (Long, Long) -> RectEMU
    ): LinearModel {
        val sigmaX = secant(dx - q.x)
        val sigmaY = secant(dy - q.y)
        val base = boundsAt(q.x, q.y)
        val alongX = boundsAt(q.x + sigmaX, q.y)
        val alongY = boundsAt(q.x, q.y + sigmaY)
        val planes = ArrayList<HalfPlane>(4)
        for (side in SIDES) {
            val sign = if (side == SIDE_LEFT || side == SIDE_TOP) -1.0 else 1.0
            val c = sideOf(base, side).toDouble()
            val a = (sideOf(alongX, side) - sideOf(base, side)).toDouble() / sigmaX
            val b = (sideOf(alongY, side) - sideOf(base, side)).toDouble() / sigmaY
            val limit = limits.limitOf(side)
            // sign·(c + a(px − qx) + b(py − qy)) ≤ sign·limit
            val nx = sign * a
            val ny = sign * b
            val e = sign * limit - sign * c + nx * q.x + ny * q.y
            planes += HalfPlane(side, sign, limit, nx, ny, e)
        }
        return LinearModel(planes)
    }

    /**
     * 모형 해를 엄격 허용으로 마무리한다 — 이미 허용이면 그대로, 활성 변이 절사로 넘쳤으면 안쪽 법선 방향으로
     * 1, 2, 4, …, [NUDGE_MAX] EMU 물러난다. 찾지 못하면 null.
     */
    private fun strictlyFinished(solution: ModelSolution, allowed: (Long, Long) -> Boolean): PointEMU? {
        val p = solution.point
        if (allowed(p.x, p.y)) return p
        var inwardX = 0.0
        var inwardY = 0.0
        for (plane in solution.active) {
            val norm = sqrt(plane.normSquared)
            if (norm <= 0.0) continue
            inwardX -= plane.nx / norm
            inwardY -= plane.ny / norm
        }
        val length = sqrt(inwardX * inwardX + inwardY * inwardY)
        if (length <= 0.0) return null
        var step = 1L
        while (step <= NUDGE_MAX) {
            val x = p.x + (inwardX / length * step).roundToLong()
            val y = p.y + (inwardY / length * step).roundToLong()
            if (allowed(x, y)) return PointEMU(x, y)
            step *= 2L
        }
        return null
    }

    /** [point] 에서 모형 활성 변 가운데 실제로 한계에서 [NUDGE_MAX] 이내에 닿은 변이 있는가. */
    private fun touchesActiveWall(
        point: PointEMU,
        solution: ModelSolution,
        boundsAt: (Long, Long) -> RectEMU
    ): Boolean {
        if (solution.active.isEmpty()) return false
        val actual = boundsAt(point.x, point.y)
        return solution.active.any { plane -> abs(plane.excessOf(actual)) <= NUDGE_MAX }
    }

    /**
     * [from](허용)에서 [to](비허용)로 가는 선분 위의 가장 먼 허용점 — 선분 매개변수를 정수 단계로 이분 탐색한다.
     */
    private fun farthestAllowedOnSegment(
        from: PointEMU,
        to: PointEMU,
        allowed: (Long, Long) -> Boolean
    ): PointEMU {
        val spanX = to.x - from.x
        val spanY = to.y - from.y
        val steps = maxOf(abs(spanX), abs(spanY))
        if (steps == 0L) return from
        fun at(i: Long) = PointEMU(
            from.x + (spanX.toDouble() * i / steps).roundToLong(),
            from.y + (spanY.toDouble() * i / steps).roundToLong()
        )
        var good = 0L
        var bad = steps
        if (allowed(to.x, to.y)) return to
        while (bad - good > 1L) {
            val mid = good + (bad - good) / 2L
            val p = at(mid)
            if (allowed(p.x, p.y)) good = mid else bad = mid
        }
        return at(good)
    }

    /** 할선 폭 — 포인터까지의 거리(부호 유지), 최소 [MIN_SECANT]. 거리가 0 이면 + 방향. */
    private fun secant(distance: Long): Long = when {
        distance >= MIN_SECANT -> distance
        distance <= -MIN_SECANT -> distance
        distance < 0L -> -MIN_SECANT
        else -> MIN_SECANT
    }

    private fun sideOf(rect: RectEMU, side: Int): Long = when (side) {
        SIDE_LEFT -> rect.left
        SIDE_TOP -> rect.top
        SIDE_RIGHT -> rect.right
        else -> rect.bottom
    }

    private const val SIDE_LEFT = 0
    private const val SIDE_TOP = 1
    private const val SIDE_RIGHT = 2
    private const val SIDE_BOTTOM = 3
    private val SIDES = intArrayOf(SIDE_LEFT, SIDE_TOP, SIDE_RIGHT, SIDE_BOTTOM)

    /**
     * 할선 최소 폭 (EMU) — 회전 산술 절사 잡음(±수 EMU)이 기울기에 주는 오차를 잡음/폭으로 누른다. 100,000 EMU
     * (≈ 17.5px) 이면 잡음 2 EMU 의 기울기 오차가 2 × 10⁻⁵ 이다.
     */
    private const val MIN_SECANT = 100_000L

    /** 모형과 실제 경계의 허용 불일치 (EMU) — 절사 · 반올림 잡음보다 크고 1px(5,715 EMU)보다 충분히 작다. */
    private const val MODEL_TOLERANCE = 64.0

    /** 모형 재수립 최대 횟수. */
    private const val MAX_RELINEARIZE = 2

    /** 엄격 마무리의 법선 후퇴 상한 (EMU) — 1px 의 약 1/22. */
    private const val NUDGE_MAX = 256L

    private const val DETERMINANT_EPSILON = 1e-12
    private const val FEASIBILITY_EPSILON = 1e-3

    /** 한 축의 평행 이동 — [translationInto] 의 축별 규칙. */
    private fun axisTranslation(start: Long, end: Long, pageStart: Long, pageEnd: Long): Long {
        val fitsInside = end - start <= pageEnd - pageStart
        return if (fitsInside) {
            when {
                start < pageStart -> pageStart - start
                end > pageEnd -> pageEnd - end
                else -> 0L
            }
        } else {
            // 페이지보다 큰 축 — 페이지를 덮는 범위로 (두 변이 모두 element 안).
            when {
                start > pageStart -> pageStart - start
                end < pageEnd -> pageEnd - end
                else -> 0L
            }
        }
    }

    private fun overflowLeft(rect: RectEMU, page: RectEMU): Long = maxOf(0L, page.left - rect.left)
    private fun overflowTop(rect: RectEMU, page: RectEMU): Long = maxOf(0L, page.top - rect.top)
    private fun overflowRight(rect: RectEMU, page: RectEMU): Long = maxOf(0L, rect.right - page.right)
    private fun overflowBottom(rect: RectEMU, page: RectEMU): Long = maxOf(0L, rect.bottom - page.bottom)
}
