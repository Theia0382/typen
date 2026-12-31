package com.starpiece.typen.core.document.body

import com.starpiece.typen.core.document.model.PageId

/**
 * 상주 계획의 페이지 하나.
 *
 * @property pageId 페이지.
 * @property evictableBytes 그 페이지의 내릴 수 있는 원본(메모리에 올린 컨테이너 원본 · 컨테이너에만 있는 원본) 무게 합.
 * @property pinnedBytes 그 페이지의 고정 원본 무게 합 — 내릴 수 없다.
 */
data class PageWeight(val pageId: PageId, val evictableBytes: Long, val pinnedBytes: Long)

/**
 * 상주 계획 하나의 결과.
 *
 * @property keep 원본을 메모리에 둘 페이지 — 순회 순서는 보이는 페이지(문서 순서) → 거리순으로 넣은 순서.
 * @property pinnedElsewhere 보이지 않는 곳(보이지 않는 페이지 · 어느 페이지에도 없는 원본)의 고정 무게 — 예산에서 먼저 뺀 값.
 */
data class ResidencyPlan(val keep: Set<PageId>, val pinnedElsewhere: Long) {

    /** 어느 페이지의 원본을 메모리에 둘지 정하는 순수 산식. */
    companion object {
        /**
         * 원본을 메모리에 둘 페이지 집합.
         *
         * 1. [visible] 의 페이지는 무게와 무관하게 언제나 넣는다 — 정지 화면은 언제나 원본이다.
         * 2. 보이지 않는 곳의 고정 = max(0, [pinnedTotal] − 보이는 페이지들의 [PageWeight.pinnedBytes] 합), 남은 예산 =
         *    max(0, [budgetBytes] − 그 값). 고정 원본은 내릴 수 없으므로 예산을 먼저 쓴다 — 넘으면 넘친 채 두고 미리 올리는 페이지가
         *    없어진다. 고정 원본은 [pinnedTotal] 에서 한 번만 센다(여러 페이지에 배치된 같은 이미지도 메모리에는 한 번 있다). 안쪽
         *    하한은 고정 키 하나가 보이는 페이지 둘 이상에 걸려 보이는 쪽 합이 [pinnedTotal] 을 넘을 때 남은 예산이 [budgetBytes] 를
         *    넘지 않게 한다.
         * 3. 보이지 않는 페이지를 거리순으로 방문한다 — 거리는 [pages] 안 순번 차이로 가장 가까운 보이는 페이지까지의 값, 같은
         *    거리면 순번이 큰(뒤쪽) 페이지 먼저.
         * 4. 방문한 페이지의 [PageWeight.evictableBytes] 가 남은 예산 이하면 넣고 차감한다. 넘으면 거기서 멈춘다 — 결과는 언제나
         *    "거리 d 이하 전부" 꼴의 창 하나라, 가까운 페이지를 빼고 먼 페이지를 남기는 일이 없다.
         *
         * [weightOf] 는 보이는 페이지와 방문한 페이지에만, 페이지마다 한 번 불린다 — 무게 조회는 문서의 원본 키 수가 아니라 예산 창에
         * 묶인다(방문 순서를 정하는 정렬은 페이지 수에 비례한다).
         * [visible] 이 [pages] 와 겹치지 않으면(비었거나 지금 문서에 없는 페이지뿐) 빈 계획 — 호출자는 이때 아무것도 내리지 않는다.
         *
         * @param pages 문서의 페이지 순서.
         * @param visible 화면에 보이는 페이지.
         * @param budgetBytes 보이는 페이지 밖에 둘 원본(고정 포함)의 상한.
         * @param pinnedTotal 저장소에 고정된 원본 전체의 무게(문서 밖에서만 쥐어진 고정 포함).
         * @param weightOf 페이지의 원본 무게.
         */
        fun plan(
            pages: List<PageId>,
            visible: Set<PageId>,
            budgetBytes: Long,
            pinnedTotal: Long,
            weightOf: (PageId) -> PageWeight,
        ): ResidencyPlan {
            val visibleIndices = pages.indices.filter { pages[it] in visible }
            if (visibleIndices.isEmpty()) return ResidencyPlan(emptySet(), 0)

            val keep = LinkedHashSet<PageId>()
            var visiblePinned = 0L
            for (index in visibleIndices) {
                keep += pages[index]
                visiblePinned += weightOf(pages[index]).pinnedBytes
            }
            val pinnedElsewhere = (pinnedTotal - visiblePinned).coerceAtLeast(0)
            var remaining = (budgetBytes - pinnedElsewhere).coerceAtLeast(0)

            val hidden = pages.indices.filter { pages[it] !in visible }
            val ordered = hidden.sortedWith(
                compareBy<Int> { index -> visibleIndices.minOf { kotlin.math.abs(it - index) } }.thenByDescending { it }
            )
            for (index in ordered) {
                val weight = weightOf(pages[index]).evictableBytes
                if (weight > remaining) break
                keep += pages[index]
                remaining -= weight
            }
            return ResidencyPlan(keep, pinnedElsewhere)
        }
    }
}
