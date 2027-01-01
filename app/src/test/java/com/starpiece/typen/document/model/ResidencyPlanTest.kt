package com.starpiece.typen.document.model

import com.google.common.truth.Truth.assertThat
import com.starpiece.typen.document.PageId
import com.starpiece.typen.document.model.PageWeight
import com.starpiece.typen.document.model.ResidencyPlan
import org.junit.Test

/**
 * 상주 계획 — 보이는 페이지는 언제나, 그 밖은 거리순(같은 거리는 뒤쪽 먼저)으로 예산까지, 안 맞는 첫 페이지에서 멈춤,
 * 보이지 않는 곳의 고정분(저장소 고정 합 − 보이는 페이지 고정)은 예산에서 먼저 뺀다. 무게는 보이는 페이지와 방문한 페이지만
 * 묻는다.
 *
 * 기대 집합은 손으로 셈한 값이다 — 각 테스트의 주석이 셈을 적는다.
 */
class ResidencyPlanTest {

    private val ids = (0..5).map { PageId("p$it") }

    /** p0 ~ p5, 각 페이지 내릴 수 있는 무게 [evictable], 고정 무게 [pinned]. */
    private fun pages(evictable: List<Long> = List(6) { 10L }, pinned: List<Long> = List(6) { 0L }) =
        ids.indices.map { PageWeight(ids[it], evictable[it], pinned[it]) }

    /** 무게를 물은 페이지를 순서대로 남긴다. */
    private val asked = ArrayList<PageId>()

    /**
     * [weights] 로 계획한다 — 저장소 고정 합은 기본으로 페이지 고정 합(고정을 공유하는 페이지가 없을 때의 값).
     */
    private fun plan(
        weights: List<PageWeight>,
        visible: Set<PageId>,
        budgetBytes: Long,
        pinnedTotal: Long = weights.sumOf { it.pinnedBytes },
    ): Set<PageId> {
        val byId = weights.associateBy { it.pageId }
        return ResidencyPlan.plan(weights.map { it.pageId }, visible, budgetBytes, pinnedTotal) { id ->
            asked += id
            byId.getValue(id)
        }.keep
    }

    @Test
    fun nearestFirst_laterPageWinsTie_stopsWhenNextDoesNotFit() {
        // visible p2. 거리 1: p3(뒤쪽 먼저) 10 ≤ 25 → 남은 15, p1 10 ≤ 15 → 남은 5. 거리 2: p4 10 > 5 → 멈춤.
        val keep = plan(pages(), setOf(ids[2]), budgetBytes = 25)

        assertThat(keep).containsExactly(ids[2], ids[3], ids[1])
    }

    @Test
    fun zeroBudget_keepsVisibleOnly() {
        assertThat(plan(pages(), setOf(ids[2]), budgetBytes = 0)).containsExactly(ids[2])
    }

    @Test
    fun visiblePage_isKeptEvenWhenHeavierThanBudget() {
        // p2 혼자 100 — 예산 10 을 넘어도 보이는 페이지는 넣는다. 거리 1 의 p3 10 ≤ 10 → 넣고 남은 0, p1 10 > 0 → 멈춤.
        val keep = plan(pages(evictable = listOf(10, 10, 100, 10, 10, 10)), setOf(ids[2]), budgetBytes = 10)

        assertThat(keep).containsExactly(ids[2], ids[3])
    }

    @Test
    fun hiddenPinnedBytes_comeOutOfTheBudgetFirst() {
        // p4 고정 30 — 예산 25 에서 빼면 0 아래라 0. 미리 올리는 페이지 없음.
        val keep = plan(pages(pinned = listOf(0, 0, 0, 0, 30, 0)), setOf(ids[2]), budgetBytes = 25)

        assertThat(keep).containsExactly(ids[2])
    }

    @Test
    fun visiblePinnedBytes_doNotCountAgainstTheBudget() {
        // 고정분이 보이는 p2 에만 있으면 예산은 그대로 25 — 첫 테스트와 같은 결과.
        val keep = plan(pages(pinned = listOf(0, 0, 30, 0, 0, 0)), setOf(ids[2]), budgetBytes = 25)

        assertThat(keep).containsExactly(ids[2], ids[3], ids[1])
    }

    @Test
    fun heavyNearestPage_stopsTheWindow_withoutSkippingAhead() {
        // p3 100 > 25 → 거기서 멈춘다. p1 은 같은 거리지만 p3 다음 차례라 보지 않는다.
        val heavy = plan(pages(evictable = listOf(10, 10, 10, 100, 10, 10)), setOf(ids[2]), budgetBytes = 25)
        // 대조: p3 이 10 이면 첫 테스트와 같다.
        val light = plan(pages(), setOf(ids[2]), budgetBytes = 25)

        assertThat(heavy).containsExactly(ids[2])
        assertThat(light).containsExactly(ids[2], ids[3], ids[1])
    }

    @Test
    fun distanceIsToTheNearestVisiblePage() {
        // visible p0 · p5. 거리 1: p4(뒤쪽 먼저) · p1, 거리 2: p3 · p2. 예산 30 → p4 · p1 · p3 넣고 p2 10 > 0 → 멈춤.
        val keep = plan(pages(), setOf(ids[0], ids[5]), budgetBytes = 30)

        assertThat(keep).containsExactly(ids[0], ids[5], ids[4], ids[1], ids[3])
    }

    @Test
    fun noVisiblePageInTheDocument_plansNothing() {
        assertThat(plan(pages(), emptySet(), budgetBytes = 100)).isEmpty()
        assertThat(plan(pages(), setOf(PageId("gone")), budgetBytes = 100)).isEmpty()
    }

    @Test
    fun weightsAreAskedOnlyForVisibleAndVisitedPages() {
        // visible p0, 예산 25: p1 10 → 15, p2 10 → 5, p3 10 > 5 → 멈춤. 물은 페이지 = p0 · p1 · p2 · p3, 각 한 번. p4 · p5 는 묻지 않는다.
        val keep = plan(pages(), setOf(ids[0]), budgetBytes = 25)

        assertThat(keep).containsExactly(ids[0], ids[1], ids[2])
        assertThat(asked).containsExactly(ids[0], ids[1], ids[2], ids[3]).inOrder()
    }

    @Test
    fun aPinnedBodySharedByAVisibleAndAHiddenPage_countsOnce() {
        // 같은 고정 원본 30 이 보이는 p2 와 보이지 않는 p4 에 배치됐다 — 저장소 고정 합은 30 한 번.
        // 보이지 않는 곳의 고정 = max(0, 30 − 30) = 0, 남은 예산 25 → p3 · p1 을 넣는다(페이지별 고정 합으로 빼면 예산 0 이라 p2 뿐).
        val keep = plan(pages(pinned = listOf(0, 0, 30, 0, 30, 0)), setOf(ids[2]), budgetBytes = 25, pinnedTotal = 30)

        assertThat(keep).containsExactly(ids[2], ids[3], ids[1])
    }

    @Test
    fun aPinnedBodySharedByTwoVisiblePages_neverRaisesTheBudget() {
        // 같은 고정 원본 30 이 보이는 p2 · p3 에 배치 — 보이는 쪽 합 60 > 저장소 합 30 이어도 남은 예산은 25 를 넘지 않는다.
        // 거리 1: p4(뒤쪽 먼저) → 15, p1 → 5, 거리 2: p5 10 > 5 → 멈춤.
        val shared = plan(pages(pinned = listOf(0, 0, 30, 30, 0, 0)), setOf(ids[2], ids[3]), budgetBytes = 25, pinnedTotal = 30)
        // 대조: 공유 없이 각자 고정 30(합 60)이면 같은 결과.
        val separate = plan(pages(pinned = listOf(0, 0, 30, 30, 0, 0)), setOf(ids[2], ids[3]), budgetBytes = 25, pinnedTotal = 60)

        assertThat(separate).containsExactly(ids[2], ids[3], ids[4], ids[1])
        assertThat(shared).containsExactly(ids[2], ids[3], ids[4], ids[1])
    }

    @Test
    fun pinnedElsewhere_isTheHiddenPinnedBytes() {
        // 보이지 않는 p4 고정 7 + 어느 페이지에도 없는 고정 5 = 저장소 합 12 → 보이지 않는 곳 12. 보이는 p2 고정 3 은 빼지 않는다.
        val result = ResidencyPlan.plan(ids, setOf(ids[2]), budgetBytes = 100, pinnedTotal = 15) { id ->
            PageWeight(id, 10, if (id == ids[4]) 7 else if (id == ids[2]) 3 else 0)
        }

        assertThat(result.pinnedElsewhere).isEqualTo(12)
    }
}
