package com.starpiece.typen.document.layout.domain

import com.starpiece.typen.document.PointEMU
import com.starpiece.typen.document.RectEMU
import com.starpiece.typen.document.Vec2
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.roundToLong
import kotlin.math.sign
import kotlin.math.sqrt
import com.starpiece.typen.document.ConvexRegion
import com.starpiece.typen.document.ElementPagePlacement
import com.starpiece.typen.document.ElementPagePlacement.BundleMove
import com.starpiece.typen.document.ElementPagePlacement.DrawingEndpoint
import com.starpiece.typen.document.ElementPagePlacement.Overflow
import com.starpiece.typen.document.HalfPlane
import com.starpiece.typen.document.PageSides
import com.starpiece.typen.document.WallSlide
import com.starpiece.typen.document.WallSlideAxis
import com.starpiece.typen.document.WallSlideMode

/**
 * [ElementPagePlacement] 의 산식 구현 — 도형 · 이미지의 페이지 안 배치 · 벽 규칙 · 끌기 한도의 정본.
 *
 * 상태가 없다. 편집 화면의 요소 변형 제어 · 올가미 · 클립보드와 이미지 배치가 DI 로 받고, 레이아웃 안에서는 요소를 페이지
 * 안으로 옮기는 산식([ElementPageTranslation])이 안에서 만든다.
 */
class DefaultElementPagePlacement : ElementPagePlacement {

    override fun translationInto(visible: RectEMU, page: RectEMU): PointEMU {
        val x = axisRange(visible.left, visible.right, page.left, page.right)
        val y = axisRange(visible.top, visible.bottom, page.top, page.bottom)
        // 허용 구간 [lo, hi] 에서 0 에 가장 가까운 변위 — 이미 들어 있으면 0, 넘쳤으면 넘친 쪽 끝.
        return PointEMU(x = 0L.coerceIn(x.lo, x.hi), y = 0L.coerceIn(y.lo, y.hi))
    }

    override fun blockedSides(candidate: RectEMU, page: RectEMU): PageSides = blockedBy(
        x = axisRange(candidate.left, candidate.right, page.left, page.right),
        y = axisRange(candidate.top, candidate.bottom, page.top, page.bottom),
        dx = 0L,
        dy = 0L
    )

    override fun translationRegion(visible: RectEMU, page: RectEMU, xAxis: Vec2, yAxis: Vec2): ConvexRegion {
        val x = axisRange(visible.left, visible.right, page.left, page.right)
        val y = axisRange(visible.top, visible.bottom, page.top, page.bottom)
        return ConvexRegion(
            listOf(
                // page x 변위 = xAxis.x · d.x + yAxis.x · d.y ∈ [x.lo, x.hi]
                HalfPlane(xAxis.x, yAxis.x, x.hi.toDouble()),
                HalfPlane(-xAxis.x, -yAxis.x, -x.lo.toDouble()),
                // page y 변위 = xAxis.y · d.x + yAxis.y · d.y ∈ [y.lo, y.hi]
                HalfPlane(xAxis.y, yAxis.y, y.hi.toDouble()),
                HalfPlane(-xAxis.y, -yAxis.y, -y.lo.toDouble())
            )
        )
    }

    override fun bundleMoveDelta(grabVisible: RectEMU, page: RectEMU, intent: PointEMU, allowance: Overflow): BundleMove {
        val x = axisRange(grabVisible.left, grabVisible.right, page.left - allowance.left, page.right + allowance.right)
        val y = axisRange(grabVisible.top, grabVisible.bottom, page.top - allowance.top, page.bottom + allowance.bottom)
        val delta = PointEMU(x = intent.x.coerceIn(x.lo, x.hi), y = intent.y.coerceIn(y.lo, y.hi))
        val shown = Overflow.of(grabVisible.offset(delta.x, delta.y), page)
        return BundleMove(
            delta = delta,
            allowance = Overflow(
                left = minOf(allowance.left, shown.left),
                top = minOf(allowance.top, shown.top),
                right = minOf(allowance.right, shown.right),
                bottom = minOf(allowance.bottom, shown.bottom)
            ),
            // 갱신 전 허용 초과량으로 넓힌 벽 — 이 프레임에 변위를 자른 바로 그 벽이다.
            blocked = blockedBy(x, y, intent.x, intent.y)
        )
    }

    override fun drawingEndpoint(pointer: PointEMU, page: RectEMU, outsetAt: (PointEMU) -> Long): DrawingEndpoint {
        val onPage = pointer.clampTo(page)
        val outset = outsetAt(onPage)
        // 돌출량 안쪽 사각형 — 퇴화하면 시작 쪽 변에서 돌출량 안쪽 한 자리로 접는다.
        val minX = page.left + outset
        val minY = page.top + outset
        val inner = RectEMU(
            left = minX,
            top = minY,
            right = maxOf(minX, page.right - outset),
            bottom = maxOf(minY, page.bottom - outset)
        )
        return DrawingEndpoint(
            point = onPage.clampTo(inner),
            blocked = PageSides(
                left = pointer.x < inner.left,
                top = pointer.y < inner.top,
                right = pointer.x > inner.right,
                bottom = pointer.y > inner.bottom
            )
        )
    }

    /**
     * 한 축의 허용 구간 — [axisRange] 가 낸다.
     *
     * @property lo 허용 변위 하한 (EMU).
     * @property hi 허용 변위 상한 (EMU). 두 갈래 모두 `lo ≤ hi`.
     * @property inside 축이 페이지 이하인가 — 거짓이면 페이지보다 큰 축(덮는 범위).
     */
    private class AxisRange(val lo: Long, val hi: Long, val inside: Boolean) {
        /** 변위 [delta] 가 시작 변(왼쪽 · 위)에 막히는가 — 이하 축은 시작 쪽으로 넘을 때, 큰 축은 시작 쪽에 빈틈이 생길 때. */
        fun blocksStart(delta: Long): Boolean = if (inside) delta < lo else delta > hi

        /** 변위 [delta] 가 끝 변(오른쪽 · 아래)에 막히는가 — 이하 축은 끝 쪽으로 넘을 때, 큰 축은 끝 쪽에 빈틈이 생길 때. */
        fun blocksEnd(delta: Long): Boolean = if (inside) delta > hi else delta < lo
    }

    /**
     * 한 축에서 [visibleStart] ~ [visibleEnd] 를 [pageStart] ~ [pageEnd] 안에 두는 변위의 허용 구간 [lo, hi] — 축이
     * 페이지 이하면 안에 들고, 페이지보다 크면 페이지를 덮는 범위(두 변이 모두 element 안). 두 갈래 모두 `lo ≤ hi` 다.
     * [translationInto] · [translationRegion] · [bundleMoveDelta] · [blockedSides] 가 함께 쓰는 축 규칙의 한 곳이다.
     */
    private fun axisRange(visibleStart: Long, visibleEnd: Long, pageStart: Long, pageEnd: Long): AxisRange {
        val inside = visibleEnd - visibleStart <= pageEnd - pageStart
        val lo = if (inside) pageStart - visibleStart else pageEnd - visibleEnd
        val hi = if (inside) pageEnd - visibleEnd else pageStart - visibleStart
        return AxisRange(lo, hi, inside)
    }

    /** 두 축의 허용 구간에서 변위 ([dx], [dy]) 가 막히는 변. */
    private fun blockedBy(x: AxisRange, y: AxisRange, dx: Long, dy: Long): PageSides = PageSides(
        left = x.blocksStart(dx),
        top = y.blocksStart(dy),
        right = x.blocksEnd(dx),
        bottom = y.blocksEnd(dy)
    )

    override fun overflowNotIncreased(candidate: RectEMU, reference: RectEMU, page: RectEMU): Boolean {
        val after = Overflow.of(candidate, page)
        val before = Overflow.of(reference, page)
        return after.left <= before.left && after.top <= before.top &&
            after.right <= before.right && after.bottom <= before.bottom
    }

    override fun wallSlideDelta(
        dx: Long,
        dy: Long,
        reference: RectEMU,
        page: RectEMU,
        boundsAt: (Long, Long) -> RectEMU,
        previous: WallSlide?): WallSlide {
        val constraints = Constraints(reference, page, boundsAt)
        val rule = ruleResult(dx, dy, constraints, previous)
        return limitMove(previous, rule, constraints::allowed)
    }

    /**
     * [wallSlideDelta] 의 절차 1~6 결과 — 이동 한도(절차 7)를 걸기 전의 규칙 결과. 이동 한도가 만든 뒤처짐(표시 결과와
     * 규칙 결과의 차)을 재는 가드만 쓴다.
     */
    internal fun wallSlideRule(
        dx: Long,
        dy: Long,
        reference: RectEMU,
        page: RectEMU,
        boundsAt: (Long, Long) -> RectEMU,
        previous: WallSlide? = null
    ): WallSlide = ruleResult(dx, dy, Constraints(reference, page, boundsAt), previous)

    override fun solveAxisLine(target: Long, hint: Long?, excessAt: (Long) -> Long): Long? {
        val found = hint?.takeIf { excessAt(it) <= 0L } ?: goldenFeasible(target, excessAt) ?: return null
        if (excessAt(target) <= 0L) return target
        var good = found
        var bad = target
        while (abs(bad - good) > 1L) {
            val mid = good + (bad - good) / 2L
            if (excessAt(mid) <= 0L) good = mid else bad = mid
        }
        return good
    }

    override fun limitMove(previous: WallSlide?, rule: WallSlide, allowed: (Long, Long) -> Boolean): WallSlide {
        if (previous == null) return rule
        val limit = MOVE_LIMIT_RATIO *
            hypot((rule.pointer.x - previous.pointer.x).toDouble(), (rule.pointer.y - previous.pointer.y).toDouble())
        val moveX = (rule.delta.x - previous.delta.x).toDouble()
        val moveY = (rule.delta.y - previous.delta.y).toDouble()
        val length = hypot(moveX, moveY)
        if (length <= limit) return rule
        val reach = PointEMU(
            previous.delta.x + (moveX * limit / length).roundToLong(),
            previous.delta.y + (moveY * limit / length).roundToLong()
        )
        val delta = if (allowed(previous.delta.x, previous.delta.y)) {
            farthestAllowedOnSegment(previous.delta, reach, allowed)
        } else {
            reach
        }
        return rule.copy(delta = delta)
    }

    /** 페이지 변 네 개(0 왼쪽 · 1 위 · 2 오른쪽 · 3 아래)의 초과량. */
    private class Constraints(
        reference: RectEMU,
        page: RectEMU,
        private val boundsAt: (Long, Long) -> RectEMU
    ) {
        private val left = minOf(page.left, reference.left)
        private val top = minOf(page.top, reference.top)
        private val right = maxOf(page.right, reference.right)
        private val bottom = maxOf(page.bottom, reference.bottom)

        fun excess(x: Long, y: Long): LongArray {
            val b = boundsAt(x, y)
            val out = LongArray(SIDE_COUNT)
            out[SIDE_LEFT] = left - b.left
            out[SIDE_TOP] = top - b.top
            out[SIDE_RIGHT] = b.right - right
            out[SIDE_BOTTOM] = b.bottom - bottom
            return out
        }

        fun maxExcess(x: Long, y: Long): Long = excess(x, y).max()

        fun allowed(x: Long, y: Long): Boolean = maxExcess(x, y) <= 0L
    }

    /** 선 풀이 결과 — [point] 는 선 위 가장 가까운 허용점(없으면 null), [valid] 는 그 끝점을 주 제약이 막았는가. */
    private class Line(val point: PointEMU?, val valid: Boolean)

    /** 절차 1~6 (이동 한도 전). */
    private fun ruleResult(dx: Long, dy: Long, constraints: Constraints, previous: WallSlide?): WallSlide {
        val pointer = PointEMU(dx, dy)
        val atPointer = constraints.excess(dx, dy)
        if (atPointer.all { it <= 0L }) return WallSlide(pointer, WallSlideMode.FREE, null, null, pointer, PageSides.NONE)
        // 포인터 변위의 후보가 넘는 벽의 변 — 이 프레임의 막힌 변(어느 경로의 결과든 같다).
        val blocked = sidesOver(atPointer)

        val inContact = previous != null && previous.axis != null && previous.primary != null &&
            previous.mode != WallSlideMode.FREE
        val keepPrimary = inContact && (
            atPointer[previous!!.primary!!] > 0L ||
                previous.mode == WallSlideMode.CORNER || previous.mode == WallSlideMode.HOLD
            )
        val primary = if (keepPrimary) previous!!.primary!! else (0 until SIDE_COUNT).maxBy { atPointer[it] }
        val axis = if (inContact && previous!!.primary == primary) previous.axis!! else chooseAxis(constraints, primary, dx, dy)

        val fixed = if (axis == WallSlideAxis.X) dy else dx
        val target = if (axis == WallSlideAxis.X) dx else dy
        val hint = previous?.let { if (axis == WallSlideAxis.X) it.delta.x else it.delta.y }
        val line = solveLine(constraints, axis, fixed, target, hint, primary)
        if (line.valid) {
            val mode = if (axis == WallSlideAxis.X) WallSlideMode.REDUCE_X else WallSlideMode.REDUCE_Y
            return WallSlide(line.point!!, mode, axis, primary, pointer, blocked)
        }
        return corner(constraints, axis, primary, fixed, target, hint, previous, inContact, pointer, blocked)
    }

    /** 절차 5 — 두 제약에 모두 닿은 모양. */
    private fun corner(
        constraints: Constraints,
        axis: WallSlideAxis,
        primary: Int,
        fixed: Long,
        target: Long,
        hint: Long?,
        previous: WallSlide?,
        inContact: Boolean,
        pointer: PointEMU,
        blocked: PageSides
    ): WallSlide {
        if (inContact && previous!!.axis != axis) return hold(pointer, constraints, previous, blocked)
        val start = if (previous != null && constraints.allowed(previous.delta.x, previous.delta.y)) {
            if (axis == WallSlideAxis.X) previous.delta.y else previous.delta.x
        } else {
            0L
        }
        var goodT = start
        var goodLine = solveLine(constraints, axis, goodT, target, hint, primary)
        if (!goodLine.valid) return hold(pointer, constraints, previous, blocked)
        fun stopped(line: Line): Long = if (axis == WallSlideAxis.X) line.point!!.x else line.point!!.y
        var lineHint = stopped(goodLine)
        val direction = if (fixed > start) 1L else -1L
        var step = CORNER_TOLERANCE
        var badT: Long
        while (true) {
            val t = goodT + direction * step
            if ((direction > 0L && t >= fixed) || (direction < 0L && t <= fixed)) {
                badT = fixed
                break
            }
            val line = solveLine(constraints, axis, t, target, lineHint, primary)
            if (!line.valid) {
                badT = t
                break
            }
            goodT = t
            goodLine = line
            lineHint = stopped(line)
            step *= 2L
        }
        while (abs(badT - goodT) > CORNER_TOLERANCE) {
            val mid = goodT + (badT - goodT) / 2L
            val line = solveLine(constraints, axis, mid, target, lineHint, primary)
            if (line.valid) {
                goodT = mid
                goodLine = line
                lineHint = stopped(line)
            } else {
                badT = mid
            }
        }
        return WallSlide(goodLine.point!!, WallSlideMode.CORNER, axis, primary, pointer, blocked)
    }

    /** 절차 6 — 직전 결과(없거나 허용이 아니면 원점)에서 포인터로 가는 선분 위 가장 먼 허용점. 직전의 접촉 이력을 이어받는다. */
    private fun hold(pointer: PointEMU, constraints: Constraints, previous: WallSlide?, blocked: PageSides): WallSlide {
        val history = previous?.takeIf { it.mode != WallSlideMode.FREE }
        fun result(delta: PointEMU) = WallSlide(delta, WallSlideMode.HOLD, history?.axis, history?.primary, pointer, blocked)
        if (previous != null && constraints.allowed(previous.delta.x, previous.delta.y)) {
            return result(farthestAllowedOnSegment(previous.delta, pointer, constraints::allowed))
        }
        val origin = PointEMU(0L, 0L)
        if (!constraints.allowed(0L, 0L)) return result(origin)
        return result(farthestAllowedOnSegment(origin, pointer, constraints::allowed))
    }

    /** 멈춘 성분의 선 위에서 [target] 에 가장 가까운 허용점 — 끝점 바로 바깥에서 주 제약이 넘쳤으면 유효. */
    private fun solveLine(
        constraints: Constraints,
        axis: WallSlideAxis,
        fixed: Long,
        target: Long,
        hint: Long?,
        primary: Int
    ): Line {
        fun at(u: Long) = if (axis == WallSlideAxis.X) PointEMU(u, fixed) else PointEMU(fixed, u)
        val u = solveAxisLine(target, hint) { v -> val p = at(v); constraints.maxExcess(p.x, p.y) }
            ?: return Line(null, false)
        if (u == target) return Line(at(u), true)
        val outside = at(u + sign((target - u).toDouble()).toLong())
        return Line(at(u), constraints.excess(outside.x, outside.y)[primary] > 0L)
    }

    /** 새 접촉의 멈출 성분 — 주 제약에 더 민감한 성분, 동률이면 그 변의 축. */
    private fun chooseAxis(constraints: Constraints, primary: Int, dx: Long, dy: Long): WallSlideAxis {
        val gx = abs(
            constraints.excess(dx + SENSITIVITY_SECANT, dy)[primary] - constraints.excess(dx - SENSITIVITY_SECANT, dy)[primary]
        ).toDouble()
        val gy = abs(
            constraints.excess(dx, dy + SENSITIVITY_SECANT)[primary] - constraints.excess(dx, dy - SENSITIVITY_SECANT)[primary]
        ).toDouble()
        val wallAxis = if (primary == SIDE_LEFT || primary == SIDE_RIGHT) WallSlideAxis.X else WallSlideAxis.Y
        return if (wallAxis == WallSlideAxis.X) {
            if (gy > gx * (1.0 + AXIS_TIE_RATIO)) WallSlideAxis.Y else WallSlideAxis.X
        } else {
            if (gx > gy * (1.0 + AXIS_TIE_RATIO)) WallSlideAxis.X else WallSlideAxis.Y
        }
    }

    /** [target] 중심 [SEARCH_SPAN] 폭에서 황금 분할로 초과량의 최소점을 좁히며 만나는 첫 허용 매개변수. 없으면 null. */
    private fun goldenFeasible(target: Long, excessAt: (Long) -> Long): Long? {
        var a = target - SEARCH_SPAN / 2L
        var b = target + SEARCH_SPAN / 2L
        var c = (b - (b - a) * GOLDEN).toLong()
        var d = (a + (b - a) * GOLDEN).toLong()
        var fc = excessAt(c)
        var fd = excessAt(d)
        if (fc <= 0L) return c
        if (fd <= 0L) return d
        while (b - a > GOLDEN_STOP) {
            if (fc < fd) {
                b = d
                d = c
                fd = fc
                c = (b - (b - a) * GOLDEN).toLong()
                fc = excessAt(c)
                if (fc <= 0L) return c
            } else {
                a = c
                c = d
                fc = fd
                d = (a + (b - a) * GOLDEN).toLong()
                fd = excessAt(d)
                if (fd <= 0L) return d
            }
        }
        return null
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

    /** 페이지 변 네 개의 초과량 배열([Constraints.excess])에서 0 보다 큰 변. */
    private fun sidesOver(excess: LongArray): PageSides = PageSides(
        left = excess[SIDE_LEFT] > 0L,
        top = excess[SIDE_TOP] > 0L,
        right = excess[SIDE_RIGHT] > 0L,
        bottom = excess[SIDE_BOTTOM] > 0L
    )

    private companion object {
        const val SIDE_LEFT = 0

        const val SIDE_TOP = 1

        const val SIDE_RIGHT = 2

        const val SIDE_BOTTOM = 3

        const val SIDE_COUNT = 4

        /** 선 탐색 폭 (EMU) — CUSTOM 최대 용지 한 변(1,500mm = 54,000,000 EMU)의 4배. */
        const val SEARCH_SPAN = 216_000_000L

        /** 모서리 탐색의 첫 보폭이자 종료 폭 (EMU) — 1px(5,715 EMU)의 약 1/89. */
        const val CORNER_TOLERANCE = 64L

        /**
         * 민감도 할선 폭 (EMU) — 회전 산술 절사 잡음(±수 EMU)이 기울기에 주는 오차를 잡음/폭으로 누른다. 100,000 EMU
         * (≈ 17.5px) 이면 잡음 2 EMU 의 기울기 오차가 2 × 10⁻⁵ 이다.
         */
        const val SENSITIVITY_SECANT = 100_000L

        /** 멈출 성분 동률 폭 — 두 민감도의 상대 차가 이 안이면 변의 축을 멈춘다(정확히 45° 에서 절사 잡음이 성분을 정하지 않게). */
        const val AXIS_TIE_RATIO = 0.01

        /** 이동 한도 — 한 프레임 결과 이동의 상한을 포인터 이동의 이 배수로 둔다. */
        const val MOVE_LIMIT_RATIO = 2.0

        /** 황금 분할 비 (√5 − 1)/2. */
        val GOLDEN = (sqrt(5.0) - 1.0) / 2.0

        /** 황금 분할 종료 폭 (EMU). */
        const val GOLDEN_STOP = 1_000L
    }
}
