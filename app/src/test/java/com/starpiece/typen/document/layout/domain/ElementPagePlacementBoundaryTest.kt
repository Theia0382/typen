package com.starpiece.typen.document.layout.domain

import com.starpiece.typen.document.Emu
import com.google.common.truth.Truth.assertThat
import com.starpiece.typen.document.PageSides
import com.starpiece.typen.document.PointEMU
import com.starpiece.typen.document.RectEMU
import com.starpiece.typen.document.WallSlide
import com.starpiece.typen.document.WallSlideAxis
import com.starpiece.typen.document.WallSlideMode
import org.junit.Test

/**
 * 막힌 변 판정 — [ElementPagePlacement.blockedSides] · [WallSlide.blocked] · [ElementPagePlacement.drawingEndpoint].
 *
 * 막힌 변은 포인터를 그대로 따른 후보(벽 적용 전)가 그 산식의 벽을 넘는 쪽의 변이다. 경계에 딱 닿은 자리는 막힘이 아니고,
 * 페이지보다 큰 축은 덮는 범위에 빈틈이 생기는 쪽 변이다. 페이지는 A4 세로 `(0, 0)-(7 560 000, 10 692 000)` EMU 이고, 기대
 * 값은 모두 손으로 계산한 리터럴이다.
 */
class ElementPagePlacementBoundaryTest {

    private val a4 = RectEMU(Emu(0L), Emu(0L), Emu(7_560_000L), Emu(10_692_000L))

    private fun sides(left: Boolean = false, top: Boolean = false, right: Boolean = false, bottom: Boolean = false) =
        PageSides(left = left, top = top, right = right, bottom = bottom)

    // ========================================================================
    // blockedSides — 이동 · crop rect 이동
    // ========================================================================

    @Test
    fun `blockedSides - 페이지 안이면 막힘이 없다`() {
        assertThat(DefaultElementPagePlacement().blockedSides(RectEMU(Emu(1_000_000L), Emu(1_000_000L), Emu(2_000_000L), Emu(2_000_000L)), a4))
            .isEqualTo(PageSides.NONE)
    }

    @Test
    fun `blockedSides - 변에 딱 닿은 자리는 막힘이 아니다`() {
        assertThat(DefaultElementPagePlacement().blockedSides(RectEMU(Emu(5_560_000L), Emu(0L), Emu(7_560_000L), Emu(1_000_000L)), a4))
            .isEqualTo(PageSides.NONE)
    }

    @Test
    fun `blockedSides - 오른쪽으로 넘으면 오른쪽 변만 막힌다`() {
        assertThat(DefaultElementPagePlacement().blockedSides(RectEMU(Emu(6_000_000L), Emu(1_000_000L), Emu(8_000_000L), Emu(2_000_000L)), a4))
            .isEqualTo(sides(right = true))
    }

    @Test
    fun `blockedSides - 모서리로 넘으면 두 변이 함께 막힌다`() {
        assertThat(DefaultElementPagePlacement().blockedSides(RectEMU(Emu(6_000_000L), Emu(10_000_000L), Emu(8_000_000L), Emu(11_000_000L)), a4))
            .isEqualTo(sides(right = true, bottom = true))
    }

    @Test
    fun `blockedSides - 위로 넘으면 위 변이 막힌다 - 문서 위 밖 포인터`() {
        assertThat(DefaultElementPagePlacement().blockedSides(RectEMU(Emu(1_000_000L), Emu(-500_000L), Emu(2_000_000L), Emu(500_000L)), a4))
            .isEqualTo(sides(top = true))
    }

    @Test
    fun `blockedSides - 페이지보다 넓은 축은 빈틈이 생기는 반대쪽 변이 막힌다`() {
        // 폭 9 000 000 > 페이지 7 560 000 — 오른쪽으로 끌어 왼쪽 끝이 페이지 왼쪽 변 안(500 000)으로 들어왔다.
        assertThat(DefaultElementPagePlacement().blockedSides(RectEMU(Emu(500_000L), Emu(1_000_000L), Emu(9_500_000L), Emu(2_000_000L)), a4))
            .isEqualTo(sides(left = true))
        // 왼쪽으로 끌어 오른쪽 끝이 페이지 오른쪽 변 안(7 000 000)으로 들어왔다.
        assertThat(DefaultElementPagePlacement().blockedSides(RectEMU(Emu(-2_000_000L), Emu(1_000_000L), Emu(7_000_000L), Emu(2_000_000L)), a4))
            .isEqualTo(sides(right = true))
    }

    @Test
    fun `blockedSides - 페이지보다 넓은 축이 페이지를 덮고 있으면 막힘이 없다`() {
        assertThat(DefaultElementPagePlacement().blockedSides(RectEMU(Emu(-1_000_000L), Emu(1_000_000L), Emu(8_000_000L), Emu(2_000_000L)), a4))
            .isEqualTo(PageSides.NONE)
    }

    @Test
    fun `blockedSides - 켜지는 축은 translationInto 가 옮기는 축과 같다`() {
        val candidates = listOf(
            RectEMU(Emu(1_000_000L), Emu(1_000_000L), Emu(2_000_000L), Emu(2_000_000L)),
            RectEMU(Emu(6_000_000L), Emu(1_000_000L), Emu(8_000_000L), Emu(2_000_000L)),
            RectEMU(Emu(-300_000L), Emu(10_000_000L), Emu(700_000L), Emu(11_000_000L)),
            RectEMU(Emu(500_000L), Emu(-100_000L), Emu(9_500_000L), Emu(900_000L)),
            RectEMU(Emu(-1_000_000L), Emu(1_000_000L), Emu(8_000_000L), Emu(2_000_000L))
        )
        for (candidate in candidates) {
            val blocked = DefaultElementPagePlacement().blockedSides(candidate, a4)
            val shift = DefaultElementPagePlacement().translationInto(candidate, a4)
            assertThat(blocked.left || blocked.right).isEqualTo(shift.x != Emu.ZERO)
            assertThat(blocked.top || blocked.bottom).isEqualTo(shift.y != Emu.ZERO)
        }
    }

    // ========================================================================
    // WallSlide.blocked — 리사이즈 · crop 마크
    // ========================================================================

    /** 합성 페이지 (0, 0)-(2,000,000, 3,000,000). */
    private val synthetic = RectEMU(Emu(0L), Emu(0L), Emu(2_000_000L), Emu(3_000_000L))

    /** right = 1,000,000 + x + y (폭 500,000), top 100,000 · bottom [bottom]. */
    private fun diagonalRight(x: Long, y: Long, bottom: Long = 200_000L): RectEMU {
        val right = 1_000_000L + x + y
        return RectEMU(Emu(right - 500_000L), Emu(100_000L), Emu(right), Emu(bottom))
    }

    @Test
    fun `wallSlide blocked - 허용되는 변위면 막힘이 없다`() {
        val result = DefaultElementPagePlacement().wallSlideDelta(Emu(300_000L), Emu(200_000L), diagonalRight(0L, 0L), synthetic, { x, y ->
            diagonalRight(x.value, y.value)
        })

        assertThat(result.mode).isEqualTo(WallSlideMode.FREE)
        assertThat(result.blocked).isEqualTo(PageSides.NONE)
    }

    /** 기울어진 벽 — 포인터 (1,000,000, 600,000) 의 후보 right = 2,600,000 > 2,000,000: 오른쪽 변만. */
    @Test
    fun `wallSlide blocked - 기울어진 벽을 따라 미끄러지는 동안 넘는 변이 막힌다`() {
        val result = DefaultElementPagePlacement().wallSlideDelta(Emu(1_000_000L), Emu(600_000L), diagonalRight(0L, 0L), synthetic, { x, y ->
            diagonalRight(x.value, y.value)
        })

        assertThat(result.mode).isEqualTo(WallSlideMode.REDUCE_X)
        assertThat(result.blocked).isEqualTo(sides(right = true))
    }

    /** 두 제약 — 포인터 (1,000,000, 900,000) 의 후보 right = 2,900,000 > 2,000,000 · bottom = 1,100,000 > 500,000. */
    @Test
    fun `wallSlide blocked - 모서리에서 멈추면 두 변이 막힌다`() {
        val page = RectEMU(Emu(0L), Emu(0L), Emu(2_000_000L), Emu(500_000L))
        val result = DefaultElementPagePlacement().wallSlideDelta(Emu(1_000_000L), Emu(900_000L), diagonalRight(0L, 0L, 200_000L), page, { x, y ->
            diagonalRight(x.value, y.value, bottom = 200_000L + y.value)
        })

        assertThat(result.mode).isEqualTo(WallSlideMode.CORNER)
        assertThat(result.blocked).isEqualTo(sides(right = true, bottom = true))
    }

    /**
     * 주 제약을 이어받는 접촉(직전이 HOLD — 주 제약 = 아래 변)이어도 막힌 변은 이 프레임의 포인터 후보로 다시 잰다. 아래 변
     * bottom = 3,000,000 + |y − x − 200,000| − 100 은 포인터 (1,500,000, 1,700,000) 에서 2,999,900 이라 넘지 않고, 오른쪽 변
     * right = 1,000,000 + x 는 2,500,000 이라 넘는다 — 결과의 주 제약은 아래 변(3)이고 막힌 변은 오른쪽이다.
     */
    @Test
    fun `wallSlide blocked - 이어받은 주 제약이 아니라 포인터 후보가 넘는 변이다`() {
        val boundsAt = { x: Long, y: Long ->
            RectEMU(Emu(500_000L + x), Emu(100_000L), Emu(1_000_000L + x), Emu(3_000_000L + kotlin.math.abs(y - x - 200_000L) - 100L))
        }
        val reference = RectEMU(Emu(500_000L), Emu(100_000L), Emu(1_000_000L), Emu(200_000L))
        val previous = WallSlide(
            PointEMU(Emu(500_000L), Emu(700_000L)), WallSlideMode.HOLD, WallSlideAxis.X, 3, PointEMU(Emu(500_000L), Emu(700_000L)), PageSides.NONE
        )

        val result = DefaultElementPagePlacement().wallSlideDelta(Emu(1_500_000L), Emu(1_700_000L), reference, synthetic, { dx, dy -> boundsAt(dx.value, dy.value) }, previous)

        assertThat(result.primary).isEqualTo(3)
        assertThat(result.blocked).isEqualTo(sides(right = true))
    }

    /** 원점도 허용이 아닌 후보(레거시 scale ≠ 1 이미지 리사이즈의 모사) — 이력 없는 HOLD 에도 넘는 변은 막힌다. */
    @Test
    fun `wallSlide blocked - 이력 없는 HOLD 에도 넘는 변이 막힌다`() {
        val reference = RectEMU(Emu(1_000_000L), Emu(100_000L), Emu(1_500_000L), Emu(200_000L))
        val result = DefaultElementPagePlacement().wallSlideDelta(Emu(500_000L), Emu(300_000L), reference, synthetic, { _, _ ->
            RectEMU(Emu(1_500_000L), Emu(100_000L), Emu(2_500_000L), Emu(200_000L))
        })

        assertThat(result.mode).isEqualTo(WallSlideMode.HOLD)
        assertThat(result.primary).isNull()
        assertThat(result.blocked).isEqualTo(sides(right = true))
    }

    /**
     * grab 시점에 이미 밖이던 element — 벽은 페이지 변(7,560,000)이 아니라 grab 시점 오른쪽 8,000,000 이다. 후보 오른쪽
     * 7,800,000 은 그 벽 안이라 막힘이 아니고, 8,100,000 은 넘어 막힌다.
     */
    @Test
    fun `wallSlide blocked - grab 시점에 밖이던 element 는 그 바깥 자리까지 막힘이 아니다`() {
        val boundsAt = { x: Long, y: Long -> RectEMU(Emu(6_000_000L + x), Emu(1_000_000L + y), Emu(8_000_000L + x), Emu(2_000_000L + y)) }

        val inside = DefaultElementPagePlacement().wallSlideDelta(Emu(-200_000L), Emu(0L), boundsAt(0L, 0L), a4, { dx, dy -> boundsAt(dx.value, dy.value) })
        val over = DefaultElementPagePlacement().wallSlideDelta(Emu(100_000L), Emu(0L), boundsAt(0L, 0L), a4, { dx, dy -> boundsAt(dx.value, dy.value) })

        assertThat(inside.blocked).isEqualTo(PageSides.NONE)
        assertThat(over.blocked).isEqualTo(sides(right = true))
    }

    @Test
    fun `wallSlide blocked - 이동 한도로 뒤처진 프레임도 규칙 결과의 막힌 변이다`() {
        val previous = WallSlide(PointEMU(Emu(0L), Emu(0L)), WallSlideMode.FREE, null, null, PointEMU(Emu(0L), Emu(0L)), PageSides.NONE)
        val rule = WallSlide(
            PointEMU(Emu(1_000_000L), Emu(0L)), WallSlideMode.REDUCE_Y, WallSlideAxis.Y, 3, PointEMU(Emu(100_000L), Emu(0L)), sides(bottom = true)
        )

        val limited = DefaultElementPagePlacement().limitMove(previous, rule) { _, _ -> true }

        assertThat(limited.delta).isEqualTo(PointEMU(Emu(200_000L), Emu(0L)))
        assertThat(limited.blocked).isEqualTo(sides(bottom = true))
    }

    // ========================================================================
    // drawingEndpoint — 도형 그리기 끝점
    // ========================================================================

    @Test
    fun `drawingEndpoint - 페이지 밖 끝점은 돌출량 안쪽에 멈추고 넘은 변이 막힌다`() {
        // 두 단계: 페이지로 (7 560 000, 5 000 000) 에 자르고, 돌출 20 000 안쪽 사각형 [20 000, 7 540 000] 으로 다시 자른다.
        val result = DefaultElementPagePlacement().drawingEndpoint(PointEMU(Emu(8_000_000L), Emu(5_000_000L)), a4) { Emu(20_000L) }

        assertThat(result.point).isEqualTo(PointEMU(Emu(7_540_000L), Emu(5_000_000L)))
        assertThat(result.blocked).isEqualTo(sides(right = true))
    }

    @Test
    fun `drawingEndpoint - 돌출량이 0 이어도 페이지 밖 포인터는 막힌다`() {
        val result = DefaultElementPagePlacement().drawingEndpoint(PointEMU(Emu(8_000_000L), Emu(5_000_000L)), a4) { Emu(0L) }

        assertThat(result.point).isEqualTo(PointEMU(Emu(7_560_000L), Emu(5_000_000L)))
        assertThat(result.blocked).isEqualTo(sides(right = true))
    }

    @Test
    fun `drawingEndpoint - 돌출량 안쪽이면 항등이고 막힘이 없다`() {
        val result = DefaultElementPagePlacement().drawingEndpoint(PointEMU(Emu(3_000_000L), Emu(3_000_000L)), a4) { Emu(20_000L) }

        assertThat(result.point).isEqualTo(PointEMU(Emu(3_000_000L), Emu(3_000_000L)))
        assertThat(result.blocked).isEqualTo(PageSides.NONE)
    }

    @Test
    fun `drawingEndpoint - 페이지 안이어도 변에서 돌출 거리 안이면 막힌다`() {
        val result = DefaultElementPagePlacement().drawingEndpoint(PointEMU(Emu(7_550_000L), Emu(3_000_000L)), a4) { Emu(20_000L) }

        assertThat(result.point).isEqualTo(PointEMU(Emu(7_540_000L), Emu(3_000_000L)))
        assertThat(result.blocked).isEqualTo(sides(right = true))
    }

    @Test
    fun `drawingEndpoint - 문서 위 밖 끝점은 위 변이 막힌다`() {
        val result = DefaultElementPagePlacement().drawingEndpoint(PointEMU(Emu(1_000_000L), Emu(-2_000_000L)), a4) { Emu(20_000L) }

        assertThat(result.point).isEqualTo(PointEMU(Emu(1_000_000L), Emu(20_000L)))
        assertThat(result.blocked).isEqualTo(sides(top = true))
    }

    @Test
    fun `drawingEndpoint - 돌출량은 페이지로 자른 끝점으로 잰다`() {
        val received = mutableListOf<PointEMU>()

        DefaultElementPagePlacement().drawingEndpoint(PointEMU(Emu(8_000_000L), Emu(5_000_000L)), a4) { p -> received += p; Emu(20_000L) }

        assertThat(received).containsExactly(PointEMU(Emu(7_560_000L), Emu(5_000_000L)))
    }
}
