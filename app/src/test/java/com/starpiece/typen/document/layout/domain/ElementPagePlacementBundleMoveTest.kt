package com.starpiece.typen.document.layout.domain

import com.google.common.truth.Truth.assertThat
import com.starpiece.typen.document.Emu
import com.starpiece.typen.document.PointEMU
import com.starpiece.typen.document.RectEMU
import org.junit.Test
import com.starpiece.typen.document.ElementPagePlacement.Overflow
import com.starpiece.typen.document.PageSides

/**
 * [ElementPagePlacement.bundleMoveDelta] — 올가미 묶음 이동의 변별 비악화 벽(ADR-0300).
 *
 * 페이지 (0, 0)-(10 000, 10 000) EMU. 기대 변위 · 허용 초과량은 손으로 계산한 리터럴이다. 대조 leg: 허용 초과량 0 이면
 * 단일 element 이동의 [ElementPagePlacement.translationInto] 와 같은 벽이다.
 */
class ElementPagePlacementBundleMoveTest {

    private val page = RectEMU(Emu(0L), Emu(0L), Emu(10_000L), Emu(10_000L))

    @Test
    fun `bundle inside the page follows the finger and stops per axis at the wall`() {
        val grab = RectEMU(Emu(1_000L), Emu(1_000L), Emu(3_000L), Emu(3_000L))

        val move = DefaultElementPagePlacement().bundleMoveDelta(grab, page, PointEMU(Emu(-5_000L), Emu(2_000L)), Overflow.of(grab, page))

        // 왼쪽 벽까지 −1 000 에서 멈추고, 세로 2 000 은 그대로 따른다.
        assertThat(move.delta).isEqualTo(PointEMU(Emu(-1_000L), Emu(2_000L)))
        assertThat(move.allowance).isEqualTo(Overflow.NONE)
    }

    @Test
    fun `zero allowance matches the single element translationInto wall`() {
        val grab = RectEMU(Emu(1_000L), Emu(1_000L), Emu(3_000L), Emu(3_000L))
        val intent = PointEMU(Emu(8_500L), Emu(-4_000L))
        val moved = RectEMU(grab.left + intent.x, grab.top + intent.y, grab.right + intent.x, grab.bottom + intent.y)
        val pullBack = DefaultElementPagePlacement().translationInto(moved, page)

        val move = DefaultElementPagePlacement().bundleMoveDelta(grab, page, intent, Overflow.NONE)

        assertThat(move.delta).isEqualTo(PointEMU(intent.x + pullBack.x, intent.y + pullBack.y))
        assertThat(move.delta).isEqualTo(PointEMU(Emu(7_000L), Emu(-1_000L)))
    }

    @Test
    fun `bundle already over the left edge does not jump on grab and cannot go further out`() {
        val grab = RectEMU(Emu(-300L), Emu(1_000L), Emu(1_700L), Emu(2_000L))
        val allowance = Overflow.of(grab, page)
        assertThat(allowance).isEqualTo(Overflow(left = Emu(300L), top = Emu(0L), right = Emu(0L), bottom = Emu(0L)))

        // 잡는 순간(변위 0) — 튀지 않는다.
        assertThat(DefaultElementPagePlacement().bundleMoveDelta(grab, page, PointEMU(Emu(0L), Emu(0L)), allowance).delta)
            .isEqualTo(PointEMU(Emu(0L), Emu(0L)))
        // 더 왼쪽으로 — 막힌다.
        assertThat(DefaultElementPagePlacement().bundleMoveDelta(grab, page, PointEMU(Emu(-500L), Emu(0L)), allowance).delta)
            .isEqualTo(PointEMU(Emu(0L), Emu(0L)))
        // 오른쪽으로 100 — 따른다, 왼쪽 초과량 300 → 200 으로 줄어든다.
        val inward = DefaultElementPagePlacement().bundleMoveDelta(grab, page, PointEMU(Emu(100L), Emu(0L)), allowance)
        assertThat(inward.delta).isEqualTo(PointEMU(Emu(100L), Emu(0L)))
        assertThat(inward.allowance).isEqualTo(Overflow(left = Emu(200L), top = Emu(0L), right = Emu(0L), bottom = Emu(0L)))
        // 줄어든 허용으로 다시 왼쪽 끝까지 — 초과 200 위치(변위 100)에서 멈춘다.
        assertThat(DefaultElementPagePlacement().bundleMoveDelta(grab, page, PointEMU(Emu(-500L), Emu(0L)), inward.allowance).delta)
            .isEqualTo(PointEMU(Emu(100L), Emu(0L)))
    }

    @Test
    fun `once fully inside the edge the bundle meets the normal wall`() {
        val grab = RectEMU(Emu(-300L), Emu(1_000L), Emu(1_700L), Emu(2_000L))

        val inside = DefaultElementPagePlacement().bundleMoveDelta(grab, page, PointEMU(Emu(400L), Emu(0L)), Overflow.of(grab, page))
        assertThat(inside.delta).isEqualTo(PointEMU(Emu(400L), Emu(0L)))
        assertThat(inside.allowance).isEqualTo(Overflow.NONE)

        // 다시 왼쪽으로 크게 — 왼쪽 변(묶음 left = 0, 변위 300)에서 멈춘다.
        assertThat(DefaultElementPagePlacement().bundleMoveDelta(grab, page, PointEMU(Emu(-2_000L), Emu(0L)), inside.allowance).delta)
            .isEqualTo(PointEMU(Emu(300L), Emu(0L)))
    }

    @Test
    fun `bundle wider than the page on both sides cannot move on that axis`() {
        val grab = RectEMU(Emu(-100L), Emu(0L), Emu(10_100L), Emu(100L))
        val allowance = Overflow.of(grab, page)

        assertThat(DefaultElementPagePlacement().bundleMoveDelta(grab, page, PointEMU(Emu(-50L), Emu(0L)), allowance).delta.x).isEqualTo(Emu(0L))
        assertThat(DefaultElementPagePlacement().bundleMoveDelta(grab, page, PointEMU(Emu(50L), Emu(0L)), allowance).delta.x).isEqualTo(Emu(0L))
    }

    @Test
    fun `bundle wider than the page with zero allowance covers the page`() {
        // 폭 11 000 > 페이지 10 000 — 허용 0 이면 페이지를 덮는 범위 dx ∈ [10 000 − 11 200, 0 − 200] = [−1 200, −200].
        val grab = RectEMU(Emu(200L), Emu(0L), Emu(11_200L), Emu(100L))

        assertThat(DefaultElementPagePlacement().bundleMoveDelta(grab, page, PointEMU(Emu(0L), Emu(0L)), Overflow.NONE).delta.x).isEqualTo(Emu(-200L))
        assertThat(DefaultElementPagePlacement().bundleMoveDelta(grab, page, PointEMU(Emu(-5_000L), Emu(0L)), Overflow.NONE).delta.x)
            .isEqualTo(Emu(-1_200L))
    }

    @Test
    fun `after a page switch zero allowance pulls an outside bundle into the new page`() {
        // 전환 직후 새 페이지 기준 위쪽 밖 400 — 허용 0 이면 그 프레임에 들어온다.
        val grab = RectEMU(Emu(1_000L), Emu(-400L), Emu(2_000L), Emu(600L))

        val move = DefaultElementPagePlacement().bundleMoveDelta(grab, page, PointEMU(Emu(0L), Emu(0L)), Overflow.NONE)

        assertThat(move.delta).isEqualTo(PointEMU(Emu(0L), Emu(400L)))
    }

    // ========================================================================
    // blocked — 묶음 이동의 막힌 변 (A4 세로 (0, 0)-(7 560 000, 10 692 000))
    // ========================================================================

    private val a4 = RectEMU(Emu(0L), Emu(0L), Emu(7_560_000L), Emu(10_692_000L))

    @Test
    fun `blocked - zero allowance bundle pushed past the right edge is blocked on the right`() {
        val grab = RectEMU(Emu(6_000_000L), Emu(1_000_000L), Emu(7_000_000L), Emu(2_000_000L))

        val move = DefaultElementPagePlacement().bundleMoveDelta(grab, a4, PointEMU(Emu(1_000_000L), Emu(0L)), Overflow.NONE)

        assertThat(move.delta).isEqualTo(PointEMU(Emu(560_000L), Emu(0L)))
        assertThat(move.blocked).isEqualTo(PageSides(left = false, top = false, right = true, bottom = false))
    }

    @Test
    fun `blocked - bundle already over the right edge is blocked only when the finger pushes further out`() {
        // grab 시점 오른쪽으로 100 000 밖 — 첫 프레임 허용 초과량 right = 100 000.
        val grab = RectEMU(Emu(6_660_000L), Emu(1_000_000L), Emu(7_660_000L), Emu(2_000_000L))
        val allowance = Overflow.of(grab, a4)
        val right = PageSides(left = false, top = false, right = true, bottom = false)

        assertThat(DefaultElementPagePlacement().bundleMoveDelta(grab, a4, PointEMU(Emu(0L), Emu(0L)), allowance).blocked).isEqualTo(PageSides.NONE)
        assertThat(DefaultElementPagePlacement().bundleMoveDelta(grab, a4, PointEMU(Emu(50_000L), Emu(0L)), allowance).blocked).isEqualTo(right)
        val inward = DefaultElementPagePlacement().bundleMoveDelta(grab, a4, PointEMU(Emu(-50_000L), Emu(0L)), allowance)
        assertThat(inward.blocked).isEqualTo(PageSides.NONE)
        assertThat(inward.allowance.right).isEqualTo(Emu(50_000L))

        // 한 번 들어온 만큼은 다시 나가지 못한다 — 다음 프레임 intent 0 은 줄어든 벽(오른쪽 7 610 000)을 넘는다.
        val next = DefaultElementPagePlacement().bundleMoveDelta(grab, a4, PointEMU(Emu(0L), Emu(0L)), inward.allowance)
        assertThat(next.delta).isEqualTo(PointEMU(Emu(-50_000L), Emu(0L)))
        assertThat(next.blocked).isEqualTo(right)
    }
}
