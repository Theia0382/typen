package com.starpiece.typen.presentation.compose.screens.layers

import com.google.common.truth.Truth.assertThat
import com.starpiece.typen.application.viewmodel.element.BoundaryBlock
import com.starpiece.typen.document.Emu
import com.starpiece.typen.document.RectEMU
import com.starpiece.typen.document.PageId
import com.starpiece.typen.document.PageSide
import com.starpiece.typen.document.PageSides
import org.junit.Test

/**
 * 경계 막힘 하이라이트의 페이드 정책 [boundaryFadeFactor] 와 변 단위 추적 [BoundaryHighlightTracker].
 *
 * 페이드는 꺼진 뒤 150 ms 선형 1 → 0 이다(사용자 확정). 기대 알파는 산식 재유도가 아니라 수기 리터럴이다. 시각은 나노초 —
 * 1 ms = 1 000 000 ns.
 */
class BoundaryHighlightTrackerTest {

    private val page = PageId("page-1")
    private val right = PageSides(left = false, top = false, right = true, bottom = false)
    private val bottom = PageSides(left = false, top = false, right = false, bottom = true)
    private val near = RectEMU(Emu(5_000_000L), Emu(1_000_000L), Emu(7_560_000L), Emu(2_000_000L))
    private val slid = RectEMU(Emu(5_000_000L), Emu(1_500_000L), Emu(7_560_000L), Emu(2_500_000L))

    private fun ms(value: Long): Long = value * 1_000_000L

    // ==================== boundaryFadeFactor ====================

    @Test
    fun `fade factor - 켜져 있으면 1`() {
        assertThat(boundaryFadeFactor(null)).isEqualTo(1f)
    }

    @Test
    fun `fade factor - 꺼진 시각보다 이르거나 같으면 1`() {
        assertThat(boundaryFadeFactor(-5L)).isEqualTo(1f)
        assertThat(boundaryFadeFactor(0L)).isEqualTo(1f)
    }

    @Test
    fun `fade factor - 75 ms 에 절반 150 ms 에 0`() {
        assertThat(boundaryFadeFactor(75L)).isEqualTo(0.5f)
        assertThat(boundaryFadeFactor(150L)).isEqualTo(0f)
        assertThat(boundaryFadeFactor(200L)).isEqualTo(0f)
    }

    // ==================== BoundaryHighlightTracker ====================

    @Test
    fun `켜진 변은 즉시 알파 1 이다`() {
        val tracker = BoundaryHighlightTracker()

        tracker.update(listOf(BoundaryBlock(page, right, near)), ms(10))

        assertThat(tracker.edges(ms(10))).containsExactly(BoundaryEdge(page, PageSide.RIGHT, near, 1f))
        assertThat(tracker.isFading(ms(10))).isFalse()
    }

    @Test
    fun `막힌 동안 접촉 경계가 바뀌면 최신 경계를 쓴다`() {
        val tracker = BoundaryHighlightTracker()
        tracker.update(listOf(BoundaryBlock(page, right, near)), ms(10))

        tracker.update(listOf(BoundaryBlock(page, right, slid)), ms(18))

        assertThat(tracker.edges(ms(18))).containsExactly(BoundaryEdge(page, PageSide.RIGHT, slid, 1f))
    }

    @Test
    fun `빠진 변은 마지막 경계에 남아 페이드하고 다 옅어지면 지운다`() {
        val tracker = BoundaryHighlightTracker()
        tracker.update(listOf(BoundaryBlock(page, right, near)), ms(10))

        tracker.update(listOf(BoundaryBlock(page, bottom, slid)), ms(20))

        assertThat(tracker.edges(ms(95))).containsExactly(
            BoundaryEdge(page, PageSide.RIGHT, near, 0.5f),
            BoundaryEdge(page, PageSide.BOTTOM, slid, 1f)
        )
        assertThat(tracker.isFading(ms(95))).isTrue()
        assertThat(tracker.edges(ms(170))).containsExactly(BoundaryEdge(page, PageSide.BOTTOM, slid, 1f))
        assertThat(tracker.isFading(ms(170))).isFalse()
    }

    @Test
    fun `상태가 없어지면 켜져 있던 변이 모두 페이드한다`() {
        val tracker = BoundaryHighlightTracker()
        tracker.update(listOf(BoundaryBlock(page, PageSides(left = false, top = false, right = true, bottom = true), near)), ms(10))

        tracker.update(emptyList(), ms(20))

        assertThat(tracker.edges(ms(20)).map { it.alpha }).containsExactly(1f, 1f)
        assertThat(tracker.edges(ms(95)).map { it.alpha }).containsExactly(0.5f, 0.5f)
        assertThat(tracker.edges(ms(170))).isEmpty()
        assertThat(tracker.isFading(ms(170))).isFalse()
    }

    @Test
    fun `페이드 중 다시 막히면 즉시 알파 1 이다`() {
        val tracker = BoundaryHighlightTracker()
        tracker.update(listOf(BoundaryBlock(page, right, near)), ms(10))
        tracker.update(emptyList(), ms(20))

        tracker.update(listOf(BoundaryBlock(page, right, slid)), ms(95))

        assertThat(tracker.edges(ms(95))).containsExactly(BoundaryEdge(page, PageSide.RIGHT, slid, 1f))
        assertThat(tracker.isFading(ms(95))).isFalse()
    }

    @Test
    fun `같은 페이지 같은 변이 둘이면 접촉 경계의 합집합이다`() {
        val tracker = BoundaryHighlightTracker()

        tracker.update(listOf(BoundaryBlock(page, right, near), BoundaryBlock(page, right, slid)), ms(10))

        assertThat(tracker.edges(ms(10))).containsExactly(
            BoundaryEdge(page, PageSide.RIGHT, RectEMU(Emu(5_000_000L), Emu(1_000_000L), Emu(7_560_000L), Emu(2_500_000L)), 1f)
        )
    }

    @Test
    fun `켜진 변 목록은 페이드 중인 변을 빼고 낸다`() {
        val tracker = BoundaryHighlightTracker()
        tracker.update(listOf(BoundaryBlock(page, right, near)), ms(10))
        assertThat(tracker.activeSides).containsExactly(page to PageSide.RIGHT)

        tracker.update(emptyList(), ms(20))

        assertThat(tracker.activeSides).isEmpty()
    }
}
