package com.starpiece.typen.document.layout.domain.engine

import com.starpiece.typen.document.Emu
import com.starpiece.typen.document.StrokePointSource
import com.starpiece.typen.document.PointEMU
import com.starpiece.typen.document.RectEMU
import com.starpiece.typen.document.model.Document
import com.starpiece.typen.document.model.EphemeralPage
import com.starpiece.typen.document.model.ImageElement
import com.starpiece.typen.document.model.PageElement
import com.starpiece.typen.document.PageId
import com.starpiece.typen.document.model.PermanentPage
import com.starpiece.typen.document.model.ShapeElement
import com.starpiece.typen.document.model.StrokeElement
import com.starpiece.typen.document.FillType
import com.starpiece.typen.document.ShapeType
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.roundToLong
import kotlin.math.sin

/**
 * 올가미 판정 — 닫힌 다각형에 **보이는 잉크가 일부라도 걸친** element 를 고른다(layout-engine Spec §11.4, ADR-0299).
 *
 * # 걸침의 정의
 *
 * 올가미 다각형([lasso] — 마지막 점에서 첫 점으로 닫는다)과 element 의 보이는 형상이 겹치거나, 형상의 선이 올가미 변에서
 * 잉크 반폭 이내에 있으면 걸침이다.
 *
 * - **획**: 중심선의 인접 두 점 선분마다 — 선분이 올가미 안 점을 가지거나, 올가미 변과 교차하거나, 변까지의 거리가 그 선분의
 *   잉크 반폭(두 끝점 필압의 [com.starpiece.typen.document.BrushProfile.halfWidthEmu] 중 큰 값 — 지우개와 같은 산식) 이내. 점 하나짜리 획은 그 점.
 * - **도형**: 렌더와 같은 꼭짓점 출처를 element 변환(pivot = bounds 중심)으로 page 좌표에 옮긴 형상 — 직선 · 화살표는 선분
 *   (화살표 머리 제외), 사각형 · 텍스트 상자는 정규화 꼭짓점 사각형의 네 변, 타원은 같은 사각형에 내접한 타원의
 *   [ELLIPSE_SEGMENTS] 분할 다각형, 다각형은 꼭짓점 닫힌 열. 판정 반폭은 [ShapeElement.inkOutsetEmu](선 잉크 돌출 SSoT).
 *   채운 도형과 텍스트 상자는 **면**도 본다(올가미가 면 안에만 있어도 걸침).
 * - **이미지**: 변환된 네 꼭짓점 사각형의 **면** + 반폭 [ImageElement.inkOutsetEmu](테두리).
 *
 * # 순서 · 후보
 *
 * 결과는 페이지 overlays 의 합성 순서([PageElement.inCompositionOrder])다. [isCandidate] 가 거짓인 element(종류 필터에서 끈 종류)는
 * 보지 않는다. 잉크 경계([PageElement.inkBoundsEmu])가 올가미 bbox 와 겹치지 않는 element 는 정밀 판정 전에 건너뛴다.
 *
 * # 결정론 · 수치
 *
 * 교차 · 안팎 판정의 외적은 Long 정수 산술이다(페이지 좌표 범위에서 넘치지 않는다). 거리는 Double 이고 결과는 Boolean 이라
 * 같은 입력은 같은 결과를 낸다. 타원 분할점은 각도 `2πk/N` 의 고정 산식이다.
 */
internal class LassoHitTest {

    private companion object {
        /** 타원 근사 다각형의 분할 수 — 반지름 대비 최대 오차 `1 − cos(π/N)` ≈ 0.12 %. */
        const val ELLIPSE_SEGMENTS: Int = 64

        private fun cross(o: PointEMU, a: PointEMU, b: PointEMU): Long =
            (a.x - o.x).value * (b.y - o.y).value - (a.y - o.y).value * (b.x - o.x).value

        private fun onSegment(p: PointEMU, a: PointEMU, b: PointEMU): Boolean =
            Emu.min(a.x, b.x) <= p.x && p.x <= Emu.max(a.x, b.x) && Emu.min(a.y, b.y) <= p.y && p.y <= Emu.max(a.y, b.y)

        private fun segmentsIntersect(a: PointEMU, b: PointEMU, c: PointEMU, d: PointEMU): Boolean {
            val d1 = cross(c, d, a)
            val d2 = cross(c, d, b)
            val d3 = cross(a, b, c)
            val d4 = cross(a, b, d)
            if (((d1 > 0 && d2 < 0) || (d1 < 0 && d2 > 0)) && ((d3 > 0 && d4 < 0) || (d3 < 0 && d4 > 0))) return true
            return (d1 == 0L && onSegment(a, c, d)) || (d2 == 0L && onSegment(b, c, d)) ||
                (d3 == 0L && onSegment(c, a, b)) || (d4 == 0L && onSegment(d, a, b))
        }

        private fun pointToSegment(p: PointEMU, a: PointEMU, b: PointEMU): Double {
            val dx = (b.x - a.x).value.toDouble()
            val dy = (b.y - a.y).value.toDouble()
            val lengthSq = dx * dx + dy * dy
            if (lengthSq == 0.0) return hypot((p.x - a.x).value.toDouble(), (p.y - a.y).value.toDouble())
            val t = (((p.x - a.x).value * dx + (p.y - a.y).value * dy) / lengthSq).coerceIn(0.0, 1.0)
            return hypot(p.x.value - (a.x.value + t * dx), p.y.value - (a.y.value + t * dy))
        }
    }

    /**
     * [pageId] 페이지에서 [lasso] 에 걸친 후보 element 를 합성 순서로 돌려준다. 페이지가 없거나 EphemeralPage 이거나 올가미
     * 점이 3개 미만이면 빈 목록.
     *
     * @param lasso 올가미 점 (page-local EMU).
     * @param isCandidate 참인 element 만 본다.
     * @param strokePoints 획의 판정 점 공급 — 원본 상주 시 원본, 아니면 LOD.
     */
    fun select(
        document: Document,
        pageId: PageId,
        lasso: List<PointEMU>,
        isCandidate: (PageElement) -> Boolean,
        strokePoints: (StrokeElement) -> StrokePointSource
    ): List<PageElement> {
        if (lasso.size < 3) return emptyList()
        val page = document.pages.firstOrNull { it.id == pageId } ?: return emptyList()
        val overlays = when (page) {
            is PermanentPage -> page.overlays
            is EphemeralPage -> return emptyList()
        }
        val polygon = Polygon(lasso)
        return PageElement.inCompositionOrder(overlays).filter { element ->
            isCandidate(element) &&
                element.inkBoundsEmu().intersects(polygon.bounds) &&
                touches(element, polygon, strokePoints)
        }
    }

    /**
     * 보이는 형상이 올가미에 일부라도 걸치는가. 포괄 갈래가 없어 새 [PageElement] 종류는 이 분기에서 접촉 판정을 정해야
     * 컴파일된다.
     *
     * @see <a href="/Guidelines/element종류추가가이드">element 종류 추가 가이드</a>
     */
    private fun touches(
        element: PageElement,
        lasso: Polygon,
        strokePoints: (StrokeElement) -> StrokePointSource
    ): Boolean = when (element) {
        is StrokeElement -> strokeTouches(element, strokePoints(element), lasso)
        is ShapeElement -> shapeTouches(element, lasso)
        is ImageElement -> {
            val quad = element.transform.transformedCorners(element.bounds)
            outlineTouches(quad, closed = true, halfWidth = element.inkOutsetEmu(), lasso = lasso) ||
                Polygon(quad).contains(lasso.points[0])
        }
    }

    private fun strokeTouches(stroke: StrokeElement, points: StrokePointSource, lasso: Polygon): Boolean {
        if (points.size == 0) return false
        fun half(i: Int): Emu = stroke.penType.profile.halfWidthEmu(stroke.baseWidth, points.pressure(i))
        if (points.size == 1) {
            val p = PointEMU(points.xEmu(0), points.yEmu(0))
            return lasso.contains(p) || lasso.distanceToBoundary(p, p) <= half(0).value
        }
        for (i in 0 until points.size - 1) {
            val a = PointEMU(points.xEmu(i), points.yEmu(i))
            val b = PointEMU(points.xEmu(i + 1), points.yEmu(i + 1))
            if (segmentTouches(a, b, Emu.max(half(i), half(i + 1)), lasso)) return true
        }
        return false
    }

    private fun shapeTouches(shape: ShapeElement, lasso: Polygon): Boolean {
        val pivotX = shape.bounds.centerX
        val pivotY = shape.bounds.centerY
        fun place(points: List<PointEMU>) = points.map { shape.transform.apply(it, pivotX, pivotY) }
        val halfWidth = shape.inkOutsetEmu()
        return when (shape.shapeType) {
            ShapeType.LINE, ShapeType.ARROW ->
                outlineTouches(place(shape.geometry.vertices), closed = false, halfWidth = halfWidth, lasso = lasso)
            ShapeType.RECTANGLE, ShapeType.TEXT_BOX, ShapeType.ELLIPSE, ShapeType.POLYGON -> {
                val outline = place(closedOutline(shape))
                val filled = shape.shapeType == ShapeType.TEXT_BOX || shape.style.fillStyle.type != FillType.NONE
                outlineTouches(outline, closed = true, halfWidth = halfWidth, lasso = lasso) ||
                    (filled && outline.size >= 3 && Polygon(outline).contains(lasso.points[0]))
            }
        }
    }

    /** 닫힌 도형의 변환 전 윤곽 꼭짓점 — 렌더(`ShapeRendererImpl.createPathForElement`)와 같은 출처. */
    private fun closedOutline(shape: ShapeElement): List<PointEMU> {
        if (shape.shapeType == ShapeType.POLYGON) return shape.geometry.vertices
        val v = shape.geometry.normalizedVertices()
        if (v.size < 2) return v
        val left = v[0].x
        val top = v[0].y
        val right = v[1].x
        val bottom = v[1].y
        return if (shape.shapeType == ShapeType.ELLIPSE) {
            val cx = (left + right).value / 2.0
            val cy = (top + bottom).value / 2.0
            val rx = (right - left).value / 2.0
            val ry = (bottom - top).value / 2.0
            List(ELLIPSE_SEGMENTS) { k ->
                val angle = 2.0 * PI * k / ELLIPSE_SEGMENTS
                PointEMU(Emu((cx + rx * cos(angle)).roundToLong()), Emu((cy + ry * sin(angle)).roundToLong()))
            }
        } else {
            listOf(PointEMU(left, top), PointEMU(right, top), PointEMU(right, bottom), PointEMU(left, bottom))
        }
    }

    /** 선(열린 · 닫힌 꼭짓점 열)의 어느 선분이라도 올가미에 걸치는가. */
    private fun outlineTouches(points: List<PointEMU>, closed: Boolean, halfWidth: Emu, lasso: Polygon): Boolean {
        if (points.isEmpty()) return false
        if (points.size == 1) return segmentTouches(points[0], points[0], halfWidth, lasso)
        val last = if (closed) points.size else points.size - 1
        for (i in 0 until last) {
            if (segmentTouches(points[i], points[(i + 1) % points.size], halfWidth, lasso)) return true
        }
        return false
    }

    /** 선분 a–b 가 올가미 안 점을 가지거나, 올가미 변과 교차하거나, 변까지 [halfWidth] 이내인가. */
    private fun segmentTouches(a: PointEMU, b: PointEMU, halfWidth: Emu, lasso: Polygon): Boolean =
        lasso.contains(a) || lasso.contains(b) || lasso.crosses(a, b) || lasso.distanceToBoundary(a, b) <= halfWidth.value

    /** 닫힌 다각형 — 마지막 점과 첫 점을 잇는다. */
    private class Polygon(val points: List<PointEMU>) {
        val bounds: RectEMU = RectEMU(
            left = Emu(points.minOf { it.x.value }),
            top = Emu(points.minOf { it.y.value }),
            right = Emu(points.maxOf { it.x.value }),
            bottom = Emu(points.maxOf { it.y.value })
        )

        private fun edge(i: Int): Pair<PointEMU, PointEMU> = points[i] to points[(i + 1) % points.size]

        /** 짝홀 규칙(even-odd) 안 판정 — 경계 위 점은 어느 쪽이든 될 수 있으나 거리 판정이 함께 잡는다. */
        fun contains(p: PointEMU): Boolean {
            var inside = false
            for (i in points.indices) {
                val (a, b) = edge(i)
                if ((a.y > p.y) != (b.y > p.y)) {
                    // p.y 높이에서 변 a–b 의 x 가 p.x 보다 오른쪽인가 — 나눗셈 없이 외적 부호로.
                    val cross = (b.x - a.x).value * (p.y - a.y).value - (p.x - a.x).value * (b.y - a.y).value
                    if ((cross > 0) == (b.y > a.y)) inside = !inside
                }
            }
            return inside
        }

        /** 선분 a–b 가 어느 변과 교차(접촉 포함)하는가. */
        fun crosses(a: PointEMU, b: PointEMU): Boolean = points.indices.any { i ->
            val (c, d) = edge(i)
            segmentsIntersect(a, b, c, d)
        }

        /** 선분 a–b 와 다각형 경계 사이 최소 거리(EMU). */
        fun distanceToBoundary(a: PointEMU, b: PointEMU): Double = points.indices.minOf { i ->
            val (c, d) = edge(i)
            minOf(
                pointToSegment(a, c, d),
                pointToSegment(b, c, d),
                pointToSegment(c, a, b),
                pointToSegment(d, a, b)
            )
        }
    }
}
