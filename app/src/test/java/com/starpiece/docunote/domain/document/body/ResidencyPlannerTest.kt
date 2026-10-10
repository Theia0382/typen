package com.starpiece.docunote.domain.document.body

import com.google.common.truth.Truth.assertThat
import com.starpiece.docunote.domain.document.model.PageId
import org.junit.Test

/**
 * 상주 계획 — 보이는 페이지는 언제나, 그 밖은 거리순(같은 거리는 뒤쪽 먼저)으로 예산까지, 안 맞는 첫 페이지에서 멈춤,
 * 보이지 않는 페이지의 고정분은 예산에서 먼저 뺀다.
 *
 * 기대 집합은 손으로 셈한 값이다 — 각 테스트의 주석이 셈을 적는다.
 */
class ResidencyPlannerTest {

    private val ids = (0..5).map { PageId("p$it") }

    /** p0 ~ p5, 각 페이지 내릴 수 있는 무게 [evictable], 고정 무게 [pinned]. */
    private fun pages(evictable: List<Long> = List(6) { 10L }, pinned: List<Long> = List(6) { 0L }) =
        ids.indices.map { PageWeight(ids[it], evictable[it], pinned[it]) }

    @Test
    fun nearestFirst_laterPageWinsTie_stopsWhenNextDoesNotFit() {
        // visible p2. 거리 1: p3(뒤쪽 먼저) 10 ≤ 25 → 남은 15, p1 10 ≤ 15 → 남은 5. 거리 2: p4 10 > 5 → 멈춤.
        val keep = ResidencyPlanner.plan(pages(), setOf(ids[2]), budgetBytes = 25)

        assertThat(keep).containsExactly(ids[2], ids[3], ids[1])
    }

    @Test
    fun zeroBudget_keepsVisibleOnly() {
        assertThat(ResidencyPlanner.plan(pages(), setOf(ids[2]), budgetBytes = 0)).containsExactly(ids[2])
    }

    @Test
    fun visiblePage_isKeptEvenWhenHeavierThanBudget() {
        // p2 혼자 100 — 예산 10 을 넘어도 보이는 페이지는 넣는다. 거리 1 의 p3 10 ≤ 10 → 넣고 남은 0, p1 10 > 0 → 멈춤.
        val keep = ResidencyPlanner.plan(pages(evictable = listOf(10, 10, 100, 10, 10, 10)), setOf(ids[2]), budgetBytes = 10)

        assertThat(keep).containsExactly(ids[2], ids[3])
    }

    @Test
    fun hiddenPinnedBytes_comeOutOfTheBudgetFirst() {
        // p4 고정 30 — 예산 25 에서 빼면 0 아래라 0. 미리 올리는 페이지 없음.
        val keep = ResidencyPlanner.plan(pages(pinned = listOf(0, 0, 0, 0, 30, 0)), setOf(ids[2]), budgetBytes = 25)

        assertThat(keep).containsExactly(ids[2])
    }

    @Test
    fun visiblePinnedBytes_doNotCountAgainstTheBudget() {
        // 고정분이 보이는 p2 에만 있으면 예산은 그대로 25 — 첫 테스트와 같은 결과.
        val keep = ResidencyPlanner.plan(pages(pinned = listOf(0, 0, 30, 0, 0, 0)), setOf(ids[2]), budgetBytes = 25)

        assertThat(keep).containsExactly(ids[2], ids[3], ids[1])
    }

    @Test
    fun heavyNearestPage_stopsTheWindow_withoutSkippingAhead() {
        // p3 100 > 25 → 거기서 멈춘다. p1 은 같은 거리지만 p3 다음 차례라 보지 않는다.
        val heavy = ResidencyPlanner.plan(pages(evictable = listOf(10, 10, 10, 100, 10, 10)), setOf(ids[2]), budgetBytes = 25)
        // 대조: p3 이 10 이면 첫 테스트와 같다.
        val light = ResidencyPlanner.plan(pages(), setOf(ids[2]), budgetBytes = 25)

        assertThat(heavy).containsExactly(ids[2])
        assertThat(light).containsExactly(ids[2], ids[3], ids[1])
    }

    @Test
    fun distanceIsToTheNearestVisiblePage() {
        // visible p0 · p5. 거리 1: p4(뒤쪽 먼저) · p1, 거리 2: p3 · p2. 예산 30 → p4 · p1 · p3 넣고 p2 10 > 0 → 멈춤.
        val keep = ResidencyPlanner.plan(pages(), setOf(ids[0], ids[5]), budgetBytes = 30)

        assertThat(keep).containsExactly(ids[0], ids[5], ids[4], ids[1], ids[3])
    }

    @Test
    fun noVisiblePageInTheDocument_plansNothing() {
        assertThat(ResidencyPlanner.plan(pages(), emptySet(), budgetBytes = 100)).isEmpty()
        assertThat(ResidencyPlanner.plan(pages(), setOf(PageId("gone")), budgetBytes = 100)).isEmpty()
    }
}
