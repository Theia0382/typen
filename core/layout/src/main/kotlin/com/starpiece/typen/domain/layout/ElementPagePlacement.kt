package com.starpiece.typen.domain.layout

import com.starpiece.typen.core.document.geometry.PointEMU
import com.starpiece.typen.core.document.geometry.RectEMU
import com.starpiece.typen.core.document.geometry.Vec2
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.roundToLong
import kotlin.math.sign
import kotlin.math.sqrt

/**
 * 도형·이미지 배치 경계의 페이지 사각형 배치 산식 SSoT.
 *
 * 도형·이미지는 잉크 경계(회전·이동이 반영된 축 정렬 경계 상자를 선 잉크 돌출만큼 넓힌 경계 —
 * [com.starpiece.typen.core.document.model.inkBoundsEmu])가 owner 페이지 사각형
 * (`pageSettings.pageSize.toRectEMU()` — committed 렌더의 element clip 과 같은 사각형) 안에
 * 머문다 — 벽에 닿은 선이 잘리지 않는다. 이 object 는 사각형(과 사각형을 내는 함수)만 받으며, 어떤 경계를
 * 넘길지는 호출측이 정한다(배치 경로는 모두 잉크 경계를 넘긴다).
 *
 * 이동·리사이즈·crop·회전 커밋·스타일 변경 커밋·도형 그리기 확정·용지 변경·이미지 삽입 배치·올가미 묶음 이동 · 붙여넣기가 모두 이
 * object 의 함수로만 그 규칙을 판정·집행한다 — 평행 이동([translationInto]), 자르기 모드 crop rect 이동의 허용 변위([translationRegion]),
 * 초과량 비악화 판정([overflowNotIncreased]), 묶음 이동의 변별 비악화 벽([bundleMoveDelta]), 리사이즈·crop 의 벽 따라
 * 미끄러짐([wallSlideDelta] 와 그 부품 [solveAxisLine] · [limitMove]), 도형 그리기 끝점([drawingEndpoint]). 산식은 이 한
 * 곳에 있으며, 다른 배치 경로도 경계 산식을 따로 두지 않고 이 함수들을 쓴다.
 *
 * # 막힌 변
 *
 * 조작이 벽에 막혔는지와 어느 변에 막혔는지(경계 막힘 하이라이트의 입력)도 여기서 판정한다 — 포인터를 그대로 따른 후보(벽
 * 적용 전)가 그 산식의 벽을 넘는 쪽의 변이다. 평행 이동 계열은 [blockedSides], 벽 따라 미끄러짐은 [WallSlide.blocked],
 * 묶음 이동은 [BundleMove.blocked], 그리기 끝점은 [DrawingEndpoint.blocked] 가 낸다. 페이지보다 큰 축은 덮는 범위에
 * 빈틈이 생기는 쪽 변이다. 경계에 딱 닿은 자리는 막힘이 아니다.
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
 * EMU 다. 페이지 밖 좌표(음수 포함)를 그대로 받는다 — 좌표 값의 부호 · 크기를 검사하지 않는다.
 *
 * # Domain Layer 순수성
 *
 * `android.*` / `androidx.*` 의존 0. 입출력은 정수(EMU)다 — 선 탐색의 황금 분할 · 민감도 · 이동 한도만 내부에서
 * 부동소수 산술을 쓰고, 결과 변위는 정수로 되돌린 뒤 실제 경계로 판정한다.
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
    fun translationInto(visible: RectEMU, page: RectEMU): PointEMU {
        val x = axisRange(visible.left, visible.right, page.left, page.right)
        val y = axisRange(visible.top, visible.bottom, page.top, page.bottom)
        // 허용 구간 [lo, hi] 에서 0 에 가장 가까운 변위 — 이미 들어 있으면 0, 넘쳤으면 넘친 쪽 끝.
        return PointEMU(x = 0L.coerceIn(x.lo, x.hi), y = 0L.coerceIn(y.lo, y.hi))
    }

    /**
     * 포인터를 그대로 따른 자리의 판정 경계 [candidate] 가 [translationInto] 의 축 규칙으로 막히는 페이지 변 — 이동 ·
     * 자르기 모드 crop rect 이동의 막힌 변.
     *
     * 이하 축은 넘은 쪽 변이고, 페이지보다 큰 축은 덮는 범위에 빈틈이 생기는 쪽 변이다(오른쪽으로 끌어 왼쪽 끝이 페이지 왼쪽
     * 변 안으로 들어오면 왼쪽 변). 켜지는 축은 `translationInto(candidate, page)` 가 0 이 아닌 축과 같다 — 경계에 딱 닿은
     * 자리는 막힘이 아니다.
     *
     * @param candidate 벽 적용 전 후보의 판정 경계 — 잉크 경계 (page-local EMU).
     * @param page owner 페이지 사각형 (page-local EMU).
     * @return 막힌 변 (막히지 않으면 [PageSides.NONE]).
     */
    fun blockedSides(candidate: RectEMU, page: RectEMU): PageSides = blockedBy(
        x = axisRange(candidate.left, candidate.right, page.left, page.right),
        y = axisRange(candidate.top, candidate.bottom, page.top, page.bottom),
        dx = 0L,
        dy = 0L
    )

    /**
     * [visible] 을 변위 `p = d.x · xAxis + d.y · yAxis` 만큼 옮겼을 때 [page] 안에 드는 변위 d 의 영역 — [translationInto]
     * 와 같은 축별 규칙(페이지보다 큰 축은 페이지를 덮는 범위)을 변위 공간의 반평면 4개로 낸다.
     *
     * 자르기 모드에서 crop rect 를 옮길 때 쓴다 — crop rect 를 element 로컬 변위 d 만큼 옮기면(source 는 화면에 고정)
     * 가시 내용 · 잉크 경계는 선형부 `M·d` 만큼 강체 평행 이동하므로, [xAxis] · [yAxis] 에 `M` 의 두 열을 넘기면
     * "잉크 경계가 페이지 안" 이 d 의 볼록 영역이 된다. 그 영역 안에서 포인터 목표의 가장 가까운 점이 페이지 변을 따라
     * 미끄러지는 이동이다(§30.1 이동과 같은 종류 — 경로 무관).
     *
     * @param visible 옮길 element 의 판정 경계 — 잉크 경계 (page-local EMU).
     * @param page owner 페이지 사각형 (page-local EMU).
     * @param xAxis 변위 d 의 x 성분 1 이 만드는 page-local 변위 (EMU).
     * @param yAxis 변위 d 의 y 성분 1 이 만드는 page-local 변위 (EMU).
     * @return 허용 변위 d 의 영역.
     */
    fun translationRegion(visible: RectEMU, page: RectEMU, xAxis: Vec2, yAxis: Vec2): ConvexRegion {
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

    /**
     * 올가미 묶음 이동 한 프레임의 표시 변위 — 변마다 **더 넘치지 않게**(editor Spec §38, ADR-0300).
     *
     * [intent] 는 손가락을 그대로 따른 grab 기준 누적 변위, [grabVisible] 은 grab 시점(또는 페이지 전환 직후) 묶음의 합집합
     * 잉크 경계다. 페이지를 변마다 [allowance] 만큼 넓힌 사각형에 [translationInto] 와 같은 축 규칙([axisRange] — 페이지보다
     * 큰 축은 덮는 범위)을 적용한 허용 구간으로 [intent] 를 축별로 자른다 — 벽에 닿은 축만 멈추고 다른 축은 손가락을 따른다.
     *
     * 허용 초과량은 표시 위치의 초과량이 줄어든 만큼 함께 줄어든다(변마다 `min(이전, 지금)`) — 한 번 들어온 만큼은 다시 나가지
     * 못하고, 다 들어온 변은 0 이 되어 이후 [translationInto] 와 같은 벽이다. 그래서 grab 시점에 이미 밖에 걸친 묶음은 잡는
     * 순간 튀지 않고(`intent = 0` 이면 변위 0), 밖으로 더 나가지 않는다. [allowance] 가 0 이면 결과는
     * `intent + translationInto(grabVisible + intent, page)` 와 같다.
     *
     * @param grabVisible 묶음 합집합 잉크 경계 — grab 시점 위치 (page-local EMU).
     * @param page 소유 페이지 사각형 (page-local EMU).
     * @param intent grab 기준 손가락 누적 변위 (EMU).
     * @param allowance 변마다 허용하는 초과량 — grab 시점은 [Overflow.of]`(grabVisible, page)`, 페이지 전환 직후는 [Overflow.NONE].
     * @return 표시 변위, 갱신된 허용 초과량, 이 프레임에 자른 벽을 [intent] 가 넘은 변.
     */
    fun bundleMoveDelta(grabVisible: RectEMU, page: RectEMU, intent: PointEMU, allowance: Overflow): BundleMove {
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

    /**
     * 페이지 사각형 네 변 밖으로 넘어간 양(넘지 않았으면 0, EMU) — [bundleMoveDelta] 의 허용 초과량.
     */
    data class Overflow(val left: Long, val top: Long, val right: Long, val bottom: Long) {
        companion object {
            /** 넘침 없음 — 페이지 전환 직후 묶음은 새 페이지 안으로 들어온다. */
            val NONE = Overflow(0L, 0L, 0L, 0L)

            /** [rect] 가 [page] 네 변 밖으로 넘어간 양. */
            fun of(rect: RectEMU, page: RectEMU): Overflow = Overflow(
                left = overflowLeft(rect, page),
                top = overflowTop(rect, page),
                right = overflowRight(rect, page),
                bottom = overflowBottom(rect, page)
            )
        }
    }

    /**
     * [bundleMoveDelta] 의 결과.
     *
     * @property delta 표시 변위 (EMU).
     * @property allowance 다음 프레임에 넘길 허용 초과량.
     * @property blocked 손가락 누적 변위가 이 프레임의 벽(페이지를 갱신 전 허용 초과량만큼 넓힌 사각형)을 넘은 변 — 묶음
     *   이동의 막힌 변.
     */
    data class BundleMove(val delta: PointEMU, val allowance: Overflow, val blocked: PageSides)

    /**
     * 도형 그리기 끝점 한 프레임의 결과 — [drawingEndpoint] 가 낸다.
     *
     * @property point 쓸 끝점 (owner page-local EMU).
     * @property blocked clamp 전 포인터가 돌출량 안쪽 사각형 밖인 변 — 그리기 끝점의 막힌 변.
     */
    data class DrawingEndpoint(val point: PointEMU, val blocked: PageSides)

    /**
     * 도형 그리기 한 프레임의 끝점 — 그리는 도형의 선이 페이지 변에서 잘리지 않는 자리.
     *
     * [pointer](owner page-local, clamp 전 — 문서 밖 포인터도 연속 좌표)를 [page] 에 축별로 넣고([PointEMU.clampTo]),
     * 그 점으로 잰 선 잉크 돌출량([outsetAt])만큼 안쪽 사각형으로 한 번 더 축별로 넣는다 — 이탈한 축만 경계에 고정되고
     * 다른 축은 포인터를 따른다(안쪽 사각형 안은 항등). 안쪽 사각형이 퇴화하면(돌출량이 페이지 반폭 이상) 시작 쪽 변에서
     * 돌출량 안쪽 한 자리다. 막힌 변은 clamp 전 [pointer] 가 안쪽 사각형 밖인 쪽이다 — 돌출량이 0 인 도형이 페이지 밖으로
     * 나가도 잡힌다.
     *
     * @param pointer 포인터 끝점 (owner page-local EMU, clamp 전).
     * @param page owner 페이지 사각형 (page-local EMU).
     * @param outsetAt 끝점 → 그 끝점으로 그린 도형의 선 잉크 돌출량 (EMU, 0 이상). page clamp 뒤 · 안쪽 clamp 전 끝점을 받는다.
     * @return 쓸 끝점과 막힌 변.
     */
    fun drawingEndpoint(pointer: PointEMU, page: RectEMU, outsetAt: (PointEMU) -> Long): DrawingEndpoint {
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
     * 리사이즈·crop 한 프레임의 벽 따라 미끄러짐 — 포인터 변위 ([dx], [dy]) 로 만든 후보가 페이지 밖으로 더 넘치면,
     * **벽 쪽으로 미는 성분만 멈추고 다른 성분은 포인터를 그대로 따르는** 변위를 찾는다. 도형이 납작해져 뒤집히는 구간도
     * 그대로 통과하고, 두 벽에 모두 막히면 그 모서리에서 멈춘다.
     *
     * 허용 = 페이지 변 네 개가 각각 `max(벽, grab 시점 값)`(위·왼쪽은 min)을 넘지 않음 — [overflowNotIncreased] 와 같은
     * 집합이다.
     *
     * # 절차
     *
     * 1. **그대로** — 포인터 변위가 허용이면 그대로([WallSlideMode.FREE]).
     * 2. **주 제약 · 멈출 성분** — 주 제약은 넘친 페이지 변 가운데 초과량이 가장 큰 것. 멈출 성분은 주 제약의 초과량이
     *    포인터 x · y 에 얼마나 민감한지(포인터 둘레 ±[SENSITIVITY_SECANT] 할선)를 재어 **더 민감한 성분**이다. 차가
     *    [AXIS_TIE_RATIO] 이내면 동률 — 좌·우 변이면 x, 위·아래 변이면 y. **접촉 중**([previous] 가 REDUCE · CORNER,
     *    또는 이력을 이어받은 HOLD)이면 주 제약과 멈출 성분을 바꾸지 않는다(주 제약이 더는 넘치지 않고 직전이 REDUCE 면
     *    새 접촉) — 접촉 도중 성분을 바꾸면 두 해 사이를 건너뛴다.
     * 3. **선 풀이** — x 를 멈추면 가로선 `y = dy`, y 를 멈추면 세로선 `x = dx` 위에서 [solveAxisLine] 으로 포인터 성분에
     *    가장 가까운 허용 값을 찾는다. 선 위 허용 집합은 구간이다(모서리가 선을 따라 단조). 끝점 바로 바깥(1 EMU)에서
     *    **주 제약이 넘쳤으면 유효** — 그 끝점이 결과다([WallSlideMode.REDUCE_X] · [WallSlideMode.REDUCE_Y]).
     * 4. 선이 비었거나 끝점이 주 제약 아닌 페이지 변에 막혔으면 5.
     * 5. **모서리** — 멈춘 성분은 그대로 두고, 따라가는 좌표를 직전 결과(허용이면 — 모드 무관, 없으면 grab 0)에서 포인터
     *    쪽으로 [CORNER_TOLERANCE] · 2ⁱ 보폭으로 옮기며 선을 풀어 처음 유효하지 않은 곳을 찾고, 마지막 유효 좌표까지
     *    [CORNER_TOLERANCE] 로 좁힌다. 그 선의 끝점이 결과다([WallSlideMode.CORNER]) — 끝점이 다른 제약에 막혀 있었으면 두
     *    제약에 모두 닿은 모양이고, 선이 비어 있었으면 멈춘 성분을 어떻게 줄여도 주 제약 안에 들 수 없게 되기 직전의 모양이다
     *    (끄는 꼭짓점 자신이 벽에 닿은 모양 등). 직전 결과에서 가장 가까운 전환점을 찾으므로 먼 전환점으로 건너뛰지 않는다.
     *    접촉 중인데 성분이 다르거나 시작 좌표의 선이 유효하지 않으면 6.
     * 6. **이어가기** — 직전 결과(허용)에서 포인터로 가는 선분 위 가장 먼 허용점. 직전이 없거나 허용이 아니면 원점에서,
     *    원점도 허용이 아니면 원점([WallSlideMode.HOLD]). 직전의 주 제약 · 멈춘 성분을 이어받는다.
     * 7. **이동 한도** — 결과가 직전 결과에서 포인터 이동의 [MOVE_LIMIT_RATIO] 배보다 멀면 [limitMove] 로 그 거리까지만
     *    간다 — 드문 전환에서 모양이 한 프레임에 건너뛰지 않고 몇 프레임에 걸쳐 따라잡는다.
     *
     * 따라가는 좌표는 포인터 값이고 탐색은 멈추는 성분 방향으로만 한다 — 선 끝점은 이분 탐색의 허용 쪽이라 엄격 허용이며,
     * 회전 산술의 절사 잡음은 멈추는 성분의 수 EMU 로만 나타난다(판정에 허용 오차를 두지 않는다).
     *
     * @param dx 포인터 누적 변위 X (EMU).
     * @param dy 포인터 누적 변위 Y (EMU).
     * @param reference 조작 시작 시점의 판정 경계 — 잉크 경계 (page-local EMU).
     * @param page owner 페이지 사각형 (page-local EMU).
     * @param boundsAt 변위 → 후보의 판정 경계(잉크 경계). 원점은 grab 시점 기하다.
     * @param previous 같은 조작의 직전 프레임 결과 — 첫 프레임이면 null.
     * @return 이 프레임의 결과 — 다음 프레임에 [previous] 로 넘긴다.
     */
    fun wallSlideDelta(
        dx: Long,
        dy: Long,
        reference: RectEMU,
        page: RectEMU,
        boundsAt: (Long, Long) -> RectEMU,
        previous: WallSlide? = null
    ): WallSlide {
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

    /**
     * 한 축 위의 허용 매개변수 가운데 [target] 에 가장 가까운 값 — 벽 따라 미끄러짐의 선 탐색 원형.
     *
     * [excessAt] 은 매개변수 → 초과량(0 이하면 허용)이고, 허용 집합이 한 구간이며 초과량이 그 밖으로 단조라고 가정한다.
     * 먼저 [hint] 를, 허용이 아니면 [target] 중심 [SEARCH_SPAN] 폭에서 황금 분할로 초과량의 최소점을 좁히며 허용점을 찾고,
     * 그 점에서 [target] 쪽으로 1 까지 이분 탐색해 가장 먼 허용 값을 낸다. [target] 이 허용이면 그대로다.
     *
     * @param target 목표 매개변수(포인터 성분).
     * @param hint 먼저 시험할 매개변수(직전 결과) — 없으면 null.
     * @param excessAt 매개변수 → 초과량 (EMU).
     * @return 가장 가까운 허용 매개변수. 허용점을 찾지 못하면 null.
     */
    fun solveAxisLine(target: Long, hint: Long?, excessAt: (Long) -> Long): Long? {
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

    /**
     * 이동 한도 — [rule] 의 변위가 [previous] 변위에서 포인터 이동(두 결과의 `pointer` 사이 거리)의
     * [MOVE_LIMIT_RATIO] 배보다 멀면, 직전 변위에서 그 거리만큼 떨어진 점까지의 선분 위 가장 먼 허용점으로 바꾼다.
     * 모드 · 주 제약 · 멈춘 성분 · 막힌 변은 [rule] 의 것을 둔다. 첫 프레임([previous] = null)이면 그대로다.
     *
     * 한도가 걸린 동안 결과는 규칙의 변위보다 뒤처지고, 포인터가 멈추면(이동 0) 그 자리에 머문다.
     *
     * @param previous 직전 프레임 결과.
     * @param rule 이 프레임의 규칙 결과.
     * @param allowed 변위의 허용 판정.
     * @return 이동 한도를 건 결과.
     */
    fun limitMove(previous: WallSlide?, rule: WallSlide, allowed: (Long, Long) -> Boolean): WallSlide {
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

    private const val SIDE_LEFT = 0
    private const val SIDE_TOP = 1
    private const val SIDE_RIGHT = 2
    private const val SIDE_BOTTOM = 3
    private const val SIDE_COUNT = 4

    /** 선 탐색 폭 (EMU) — CUSTOM 최대 용지 한 변(1,500mm = 54,000,000 EMU)의 4배. */
    private const val SEARCH_SPAN = 216_000_000L

    /** 모서리 탐색의 첫 보폭이자 종료 폭 (EMU) — 1px(5,715 EMU)의 약 1/89. */
    private const val CORNER_TOLERANCE = 64L

    /**
     * 민감도 할선 폭 (EMU) — 회전 산술 절사 잡음(±수 EMU)이 기울기에 주는 오차를 잡음/폭으로 누른다. 100,000 EMU
     * (≈ 17.5px) 이면 잡음 2 EMU 의 기울기 오차가 2 × 10⁻⁵ 이다.
     */
    private const val SENSITIVITY_SECANT = 100_000L

    /** 멈출 성분 동률 폭 — 두 민감도의 상대 차가 이 안이면 변의 축을 멈춘다(정확히 45° 에서 절사 잡음이 성분을 정하지 않게). */
    private const val AXIS_TIE_RATIO = 0.01

    /** 이동 한도 — 한 프레임 결과 이동의 상한을 포인터 이동의 이 배수로 둔다. */
    private const val MOVE_LIMIT_RATIO = 2.0

    /** 황금 분할 비 (√5 − 1)/2. */
    private val GOLDEN = (sqrt(5.0) - 1.0) / 2.0

    /** 황금 분할 종료 폭 (EMU). */
    private const val GOLDEN_STOP = 1_000L

    /** 페이지 변 네 개의 초과량 배열([Constraints.excess])에서 0 보다 큰 변. */
    private fun sidesOver(excess: LongArray): PageSides = PageSides(
        left = excess[SIDE_LEFT] > 0L,
        top = excess[SIDE_TOP] > 0L,
        right = excess[SIDE_RIGHT] > 0L,
        bottom = excess[SIDE_BOTTOM] > 0L
    )

    private fun overflowLeft(rect: RectEMU, page: RectEMU): Long = maxOf(0L, page.left - rect.left)
    private fun overflowTop(rect: RectEMU, page: RectEMU): Long = maxOf(0L, page.top - rect.top)
    private fun overflowRight(rect: RectEMU, page: RectEMU): Long = maxOf(0L, rect.right - page.right)
    private fun overflowBottom(rect: RectEMU, page: RectEMU): Long = maxOf(0L, rect.bottom - page.bottom)
}
