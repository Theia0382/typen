package com.starpiece.docunote.domain.layout

import com.starpiece.docunote.domain.layout.model.PointEMU
import com.starpiece.docunote.domain.layout.model.RectEMU

/**
 * 도형·이미지 배치 경계의 페이지 사각형 배치 산식 SSoT.
 *
 * 도형·이미지는 잉크 경계(회전·이동이 반영된 축 정렬 경계 상자를 선 잉크 돌출만큼 넓힌 경계 —
 * [com.starpiece.docunote.domain.document.model.inkBoundsEmu])가 owner 페이지 사각형
 * (`pageSettings.pageSize.toRectEMU()` — committed 렌더의 element clip 과 같은 사각형) 안에
 * 머문다 — 벽에 닿은 선이 잘리지 않는다. 이 object 는 사각형만 받으며, 어떤 경계를 넘길지는 호출측이
 * 정한다(배치 경로는 모두 잉크 경계를 넘긴다). 이동·리사이즈·crop·회전 커밋·용지 변경이 모두 이 object 의 두 함수로만 그 규칙을
 * 판정·집행한다 — 산식은 이 한 곳에 있으며, 다른 배치 경로도 경계 산식을 따로 두지 않고 이 함수를
 * 쓴다.
 *
 * # 페이지보다 큰 축
 *
 * 한 축의 폭(높이)이 페이지보다 크면 그 축은 페이지 안에 들 수 없다. 그 축에서는 element 가
 * **페이지를 덮는** 범위, 즉 페이지의 두 변이 모두 element 안에 드는 위치만 허용한다 — 가장자리
 * 안쪽으로 빈틈이 생기는 위치로는 옮기지 않는다.
 *
 * # 좌표
 *
 * 두 사각형 모두 같은 owner 페이지 기준 page-local EMU 다. 페이지 밖 좌표(음수 포함)를 그대로
 * 받는다 — [RectEMU.validate] 를 호출하지 않는다.
 *
 * # Domain Layer 순수성
 *
 * `android.*` / `androidx.*` 의존 0. 정수(EMU) 산술만 한다.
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
