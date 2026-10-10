package com.starpiece.docunote.domain.document.body

import com.starpiece.docunote.domain.document.model.PageId

/**
 * 상주 계획의 페이지 하나.
 *
 * @property pageId 페이지.
 * @property evictableBytes 그 페이지의 내릴 수 있는 원본(메모리에 올린 컨테이너 원본 · 컨테이너에만 있는 원본) 무게 합.
 * @property pinnedBytes 그 페이지의 고정 원본 무게 합 — 내릴 수 없다.
 */
data class PageWeight(val pageId: PageId, val evictableBytes: Long, val pinnedBytes: Long)

/** 어느 페이지의 원본을 메모리에 둘지 정하는 순수 함수. */
object ResidencyPlanner {

    /**
     * 원본을 메모리에 둘 페이지 집합.
     *
     * 1. [visible] 의 페이지는 무게와 무관하게 언제나 넣는다 — 정지 화면은 언제나 원본이다.
     * 2. 남은 예산 = [budgetBytes] − 보이지 않는 페이지의 [PageWeight.pinnedBytes] 합(0 아래면 0). 고정 원본은 내릴 수
     *    없으므로 예산을 넘으면 넘친 채 두고, 미리 올리는 페이지가 없어진다.
     * 3. 보이지 않는 페이지를 거리순으로 본다 — 거리는 [pages] 안 순번 차이로 가장 가까운 보이는 페이지까지의 값,
     *    같은 거리면 순번이 큰(뒤쪽) 페이지 먼저.
     * 4. 그 페이지의 [PageWeight.evictableBytes] 가 남은 예산 이하면 넣고 차감한다. 넘으면 거기서 멈춘다 — 결과는 언제나
     *    "거리 d 이하 전부" 꼴의 창 하나라, 가까운 페이지를 빼고 먼 페이지를 남기는 일이 없다.
     *
     * [visible] 이 [pages] 와 겹치지 않으면(비었거나 지금 문서에 없는 페이지뿐) 빈 집합 — 호출자는 이때 아무것도 내리지
     * 않는다.
     *
     * 돌려준 집합의 순회 순서는 보이는 페이지([pages] 순서) → 넣은 순서(거리순)다 — 호출자가 이 순서로 올리면 보이는 페이지가
     * 먼저 원본이 된다.
     *
     * @param pages 문서의 페이지 순서대로의 무게.
     * @param visible 화면에 보이는 페이지.
     * @param budgetBytes 보이는 페이지 밖에 둘 원본(고정 포함)의 상한.
     */
    fun plan(pages: List<PageWeight>, visible: Set<PageId>, budgetBytes: Long): Set<PageId> {
        val visibleIndices = pages.indices.filter { pages[it].pageId in visible }
        if (visibleIndices.isEmpty()) return emptySet()

        val keep = LinkedHashSet<PageId>()
        visibleIndices.forEach { keep += pages[it].pageId }

        val hidden = pages.indices.filter { pages[it].pageId !in visible }
        var remaining = (budgetBytes - hidden.sumOf { pages[it].pinnedBytes }).coerceAtLeast(0)

        val ordered = hidden.sortedWith(
            compareBy<Int> { index -> visibleIndices.minOf { kotlin.math.abs(it - index) } }.thenByDescending { it }
        )
        for (index in ordered) {
            val weight = pages[index].evictableBytes
            if (weight > remaining) break
            keep += pages[index].pageId
            remaining -= weight
        }
        return keep
    }
}
