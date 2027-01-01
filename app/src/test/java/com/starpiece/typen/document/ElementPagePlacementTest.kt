package com.starpiece.typen.document

import com.google.common.truth.Truth.assertThat
import com.starpiece.typen.document.layout.domain.DefaultElementPagePlacement
import org.junit.Test

/**
 * [ElementPagePlacement] 단위 테스트 — 도형·이미지 배치 경계(호출측이 넘기는 판정 경계 — 잉크 경계)의 페이지
 * 사각형 배치 산식.
 *
 * 페이지는 A4 세로 (0, 0)-(7,560,000, 10,692,000) EMU. 기대값은 전부 수기 계산한 리터럴이다.
 *
 * 검증 항목:
 * 1. [ElementPagePlacement.translationInto] — 안이면 항등, 넘친 축만 이동(네 변), 두 축 동시,
 *    페이지보다 큰 축(덮는 범위 양 끝·안쪽 항등)
 * 2. [ElementPagePlacement.overflowNotIncreased] — reference 가 안일 때 = "candidate 가 안",
 *    reference 가 밖일 때 줄이면 허용·늘리면 거부
 * 3. [ElementPagePlacement.wallSlideDelta] — 합성 경계 함수(변위의 1차식)로 수기 리터럴 대조: 그대로 · 한 성분
 *    멈춤(x · y) · 멈출 성분(민감도 · 1% 동률 · 접촉 중 고정) · 두 제약 모서리 · 조각별 1차 경계의 모서리 · 모서리 탐색의
 *    시작(직전 결과에서 가까운 전환점) · 절사 잡음 위
 *    추종 · grab 시점에 이미 밖인 변의 한계 · 이어가기(직전 결과 기준 · 이력 계승 · 원점) · 호출 수 상한
 * 4. [ElementPagePlacement.solveAxisLine] · [ElementPagePlacement.limitMove] — 선 탐색 원형 · 이동 한도
 */
class ElementPagePlacementTest {

    private val a4 = RectEMU(Emu(0L), Emu(0L), Emu(7_560_000L), Emu(10_692_000L))

    // ========================================================================
    // translationInto
    // ========================================================================

    @Test
    fun `translationInto - 페이지 안이면 0 이다`() {
        val visible = RectEMU(Emu(1_000_000L), Emu(2_000_000L), Emu(3_000_000L), Emu(4_000_000L))

        assertThat(DefaultElementPagePlacement().translationInto(visible, a4)).isEqualTo(PointEMU(Emu(0L), Emu(0L)))
    }

    @Test
    fun `translationInto - 변에 딱 붙어 있으면 0 이다`() {
        val visible = RectEMU(Emu(6_560_000L), Emu(9_692_000L), Emu(7_560_000L), Emu(10_692_000L))

        assertThat(DefaultElementPagePlacement().translationInto(visible, a4)).isEqualTo(PointEMU(Emu(0L), Emu(0L)))
    }

    @Test
    fun `translationInto - 오른쪽으로 넘치면 오른쪽 변에 맞춘다`() {
        // right 9,000,000 → 7,560,000 : dx = -1,440,000
        val visible = RectEMU(Emu(8_000_000L), Emu(1_000_000L), Emu(9_000_000L), Emu(2_000_000L))

        assertThat(DefaultElementPagePlacement().translationInto(visible, a4)).isEqualTo(PointEMU(Emu(-1_440_000L), Emu(0L)))
    }

    @Test
    fun `translationInto - 왼쪽으로 넘치면 왼쪽 변에 맞춘다`() {
        // left -500,000 → 0 : dx = 500,000
        val visible = RectEMU(Emu(-500_000L), Emu(1_000_000L), Emu(500_000L), Emu(2_000_000L))

        assertThat(DefaultElementPagePlacement().translationInto(visible, a4)).isEqualTo(PointEMU(Emu(500_000L), Emu(0L)))
    }

    @Test
    fun `translationInto - 위로 넘치면 위쪽 변에 맞춘다`() {
        // top -300,000 → 0 : dy = 300,000
        val visible = RectEMU(Emu(1_000_000L), Emu(-300_000L), Emu(2_000_000L), Emu(700_000L))

        assertThat(DefaultElementPagePlacement().translationInto(visible, a4)).isEqualTo(PointEMU(Emu(0L), Emu(300_000L)))
    }

    @Test
    fun `translationInto - 아래로 넘치면 아래쪽 변에 맞춘다`() {
        // bottom 11,000,000 → 10,692,000 : dy = -308,000
        val visible = RectEMU(Emu(1_000_000L), Emu(10_000_000L), Emu(2_000_000L), Emu(11_000_000L))

        assertThat(DefaultElementPagePlacement().translationInto(visible, a4)).isEqualTo(PointEMU(Emu(0L), Emu(-308_000L)))
    }

    @Test
    fun `translationInto - 두 축이 함께 넘치면 두 축 모두 맞춘다`() {
        // right 8,000,000 → dx = -440,000 · top -200,000 → dy = 200,000
        val visible = RectEMU(Emu(7_000_000L), Emu(-200_000L), Emu(8_000_000L), Emu(800_000L))

        assertThat(DefaultElementPagePlacement().translationInto(visible, a4)).isEqualTo(PointEMU(Emu(-440_000L), Emu(200_000L)))
    }

    @Test
    fun `translationInto - 페이지보다 넓은 축은 왼쪽 변 안쪽이면 왼쪽 변까지 당긴다`() {
        // 폭 9,000,000 > 7,560,000. left 100,000 > 0 → dx = -100,000 (left = 0, right = 9,000,000 ≥ 7,560,000)
        val visible = RectEMU(Emu(100_000L), Emu(1_000_000L), Emu(9_100_000L), Emu(2_000_000L))

        assertThat(DefaultElementPagePlacement().translationInto(visible, a4)).isEqualTo(PointEMU(Emu(-100_000L), Emu(0L)))
    }

    @Test
    fun `translationInto - 페이지보다 넓은 축은 오른쪽 변 안쪽이면 오른쪽 변까지 민다`() {
        // 폭 9,000,000. right 7,000,000 < 7,560,000 → dx = 560,000 (left = -1,440,000)
        val visible = RectEMU(Emu(-2_000_000L), Emu(1_000_000L), Emu(7_000_000L), Emu(2_000_000L))

        assertThat(DefaultElementPagePlacement().translationInto(visible, a4)).isEqualTo(PointEMU(Emu(560_000L), Emu(0L)))
    }

    @Test
    fun `translationInto - 페이지보다 넓은 축이 페이지를 덮고 있으면 0 이다`() {
        // left -1,000,000 ∈ [-1,440,000, 0]
        val visible = RectEMU(Emu(-1_000_000L), Emu(1_000_000L), Emu(8_000_000L), Emu(2_000_000L))

        assertThat(DefaultElementPagePlacement().translationInto(visible, a4)).isEqualTo(PointEMU(Emu(0L), Emu(0L)))
    }

    @Test
    fun `translationInto - 페이지보다 높은 축도 덮는 범위로 맞춘다`() {
        // 높이 12,000,000 > 10,692,000. top 500,000 > 0 → dy = -500,000
        val visible = RectEMU(Emu(1_000_000L), Emu(500_000L), Emu(2_000_000L), Emu(12_500_000L))

        assertThat(DefaultElementPagePlacement().translationInto(visible, a4)).isEqualTo(PointEMU(Emu(0L), Emu(-500_000L)))
    }

    @Test
    fun `translationInto - 페이지 원점이 0 이 아니어도 페이지 변 기준이다`() {
        val page = RectEMU(Emu(1_000_000L), Emu(1_000_000L), Emu(2_000_000L), Emu(2_000_000L))
        // left 500,000 < 1,000,000 → dx = 500,000 · bottom 2,300,000 > 2,000,000 → dy = -300,000
        val visible = RectEMU(Emu(500_000L), Emu(1_800_000L), Emu(900_000L), Emu(2_300_000L))

        assertThat(DefaultElementPagePlacement().translationInto(visible, page)).isEqualTo(PointEMU(Emu(500_000L), Emu(-300_000L)))
    }

    // ========================================================================
    // overflowNotIncreased
    // ========================================================================

    @Test
    fun `overflowNotIncreased - reference 가 안이고 candidate 도 안이면 true`() {
        val reference = RectEMU(Emu(1_000_000L), Emu(1_000_000L), Emu(2_000_000L), Emu(2_000_000L))
        val candidate = RectEMU(Emu(1_000_000L), Emu(1_000_000L), Emu(7_560_000L), Emu(3_000_000L))

        assertThat(DefaultElementPagePlacement().overflowNotIncreased(candidate, reference, a4)).isTrue()
    }

    @Test
    fun `overflowNotIncreased - reference 가 안이고 candidate 가 1 EMU 라도 넘치면 false`() {
        val reference = RectEMU(Emu(1_000_000L), Emu(1_000_000L), Emu(2_000_000L), Emu(2_000_000L))
        val candidate = RectEMU(Emu(1_000_000L), Emu(1_000_000L), Emu(7_560_001L), Emu(2_000_000L))

        assertThat(DefaultElementPagePlacement().overflowNotIncreased(candidate, reference, a4)).isFalse()
    }

    @Test
    fun `overflowNotIncreased - reference 가 오른쪽으로 넘쳐 있을 때 줄이면 true`() {
        // reference 초과 1,440,000 → candidate 초과 440,000
        val reference = RectEMU(Emu(0L), Emu(1_000_000L), Emu(9_000_000L), Emu(2_000_000L))
        val candidate = RectEMU(Emu(0L), Emu(1_000_000L), Emu(8_000_000L), Emu(2_000_000L))

        assertThat(DefaultElementPagePlacement().overflowNotIncreased(candidate, reference, a4)).isTrue()
    }

    @Test
    fun `overflowNotIncreased - reference 가 오른쪽으로 넘쳐 있을 때 더 넘치면 false`() {
        val reference = RectEMU(Emu(0L), Emu(1_000_000L), Emu(9_000_000L), Emu(2_000_000L))
        val candidate = RectEMU(Emu(0L), Emu(1_000_000L), Emu(9_000_001L), Emu(2_000_000L))

        assertThat(DefaultElementPagePlacement().overflowNotIncreased(candidate, reference, a4)).isFalse()
    }

    @Test
    fun `overflowNotIncreased - reference 가 오른쪽으로만 넘쳐 있으면 다른 변으로 넘치는 것은 false`() {
        // 오른쪽은 줄었지만 위로 새로 넘침
        val reference = RectEMU(Emu(0L), Emu(1_000_000L), Emu(9_000_000L), Emu(2_000_000L))
        val candidate = RectEMU(Emu(0L), Emu(-1L), Emu(8_000_000L), Emu(2_000_000L))

        assertThat(DefaultElementPagePlacement().overflowNotIncreased(candidate, reference, a4)).isFalse()
    }

    // ========================================================================
    // wallSlideDelta — 벽 따라 미끄러짐 (벽 쪽으로 미는 성분만 멈춤)
    // ========================================================================

    /** 합성 페이지 (0, 0)-(2,000,000, 3,000,000). */
    private val synthetic = RectEMU(Emu(0L), Emu(0L), Emu(2_000_000L), Emu(3_000_000L))

    /** right = 1,000,000 + x + y (폭 500,000), top 100,000 · bottom [bottom]. */
    private fun diagonalRight(x: Long, y: Long, bottom: Long = 200_000L, noise: Long = 0L): RectEMU {
        val right = 1_000_000L + x + y + noise
        return RectEMU(Emu(right - 500_000L), Emu(100_000L), Emu(right), Emu(bottom))
    }

    @Test
    fun `wallSlideDelta - 허용되는 변위는 그대로다`() {
        val result = DefaultElementPagePlacement().wallSlideDelta(Emu(300_000L), Emu(200_000L), diagonalRight(0L, 0L), synthetic, { x, y ->
            diagonalRight(x.value, y.value)
        })

        assertThat(result.delta).isEqualTo(PointEMU(Emu(300_000L), Emu(200_000L)))
        assertThat(result.mode).isEqualTo(WallSlideMode.FREE)
    }

    /**
     * 기울어진 벽 하나 — 제약 x + y ≤ 1,000,000(오른쪽 변). 두 성분의 민감도가 같아(동률) 오른쪽 변의 축 x 를 멈추고
     * y 는 포인터 그대로: t = (1,000,000, 600,000) → (400,000, 600,000).
     */
    @Test
    fun `wallSlideDelta - 기울어진 벽 하나에는 벽 쪽 성분만 멈춘다`() {
        val result = DefaultElementPagePlacement().wallSlideDelta(Emu(1_000_000L), Emu(600_000L), diagonalRight(0L, 0L), synthetic, { x, y ->
            diagonalRight(x.value, y.value)
        })

        assertThat(result.delta).isEqualTo(PointEMU(Emu(400_000L), Emu(600_000L)))
        assertThat(result.mode).isEqualTo(WallSlideMode.REDUCE_X)
        assertThat(result.axis).isEqualTo(WallSlideAxis.X)
        assertThat(result.primary).isEqualTo(2)
    }

    /**
     * 두 제약 — x + y ≤ 1,000,000(오른쪽)과 bottom = 200,000 + y ≤ 500,000(y ≤ 300,000). t = (1,000,000, 900,000) 은
     * 가로선 y = 900,000 이 아래 변에 막혀 비므로, grab(y = 0)에서 포인터 쪽으로 y 를 옮기며 가로선이 유효한 끝 y = 300,000
     * 을 찾는다(64 EMU 안) — 두 변에 모두 닿은 (700,000, 300,000).
     */
    @Test
    fun `wallSlideDelta - 두 제약에 모두 막히면 모서리에서 멈춘다`() {
        val page = RectEMU(Emu(0L), Emu(0L), Emu(2_000_000L), Emu(500_000L))
        val result = DefaultElementPagePlacement().wallSlideDelta(Emu(1_000_000L), Emu(900_000L), diagonalRight(0L, 0L, 200_000L), page, { x, y ->
            diagonalRight(x.value, y.value, bottom = 200_000L + y.value)
        })

        assertThat(result.mode).isEqualTo(WallSlideMode.CORNER)
        assertThat(result.delta.y.value).isIn(com.google.common.collect.Range.closed(300_000L - 64L, 300_000L))
        assertThat(result.delta.x + result.delta.y).isEqualTo(Emu(1_000_000L))
    }

    /**
     * 축 정렬 상자 — right = 1,000,000 + x, bottom = 200,000 + y. 오른쪽 변만 넘치고 x 에만 민감해 x 를 멈춘다:
     * t = (1,500,000, 100,000) → (1,000,000, 100,000) (닿은 축만 멈춘다).
     */
    @Test
    fun `wallSlideDelta - 축 정렬 제약은 닿은 축만 멈춘다`() {
        val boundsAt = { x: Long, y: Long -> RectEMU(Emu(500_000L + x), Emu(100_000L + y), Emu(1_000_000L + x), Emu(200_000L + y)) }
        val result = DefaultElementPagePlacement().wallSlideDelta(Emu(1_500_000L), Emu(100_000L), boundsAt(0L, 0L), synthetic, { dx, dy -> boundsAt(dx.value, dy.value) })

        assertThat(result.delta).isEqualTo(PointEMU(Emu(1_000_000L), Emu(100_000L)))
    }

    /** 아래 변 — bottom = 200,000 + y ≤ 500,000. t = (100,000, 400,000) → y 를 멈춰 (100,000, 300,000). */
    @Test
    fun `wallSlideDelta - 위아래 변은 y 를 멈춘다`() {
        val page = RectEMU(Emu(0L), Emu(0L), Emu(2_000_000L), Emu(500_000L))
        val boundsAt = { x: Long, y: Long -> RectEMU(Emu(500_000L + x), Emu(100_000L + y), Emu(1_000_000L + x), Emu(200_000L + y)) }
        val result = DefaultElementPagePlacement().wallSlideDelta(Emu(100_000L), Emu(400_000L), boundsAt(0L, 0L), page, { dx, dy -> boundsAt(dx.value, dy.value) })

        assertThat(result.delta).isEqualTo(PointEMU(Emu(100_000L), Emu(300_000L)))
        assertThat(result.mode).isEqualTo(WallSlideMode.REDUCE_Y)
    }

    /**
     * 멈출 성분 = 넘친 변에 더 민감한 성분 — right = 1,000,000 + x/10 + y 는 y 에 10배 민감해 오른쪽 변이어도 y 를 멈춘다:
     * t = (500,000, 1,200,000) → 세로선 x = 500,000 에서 y ≤ 950,000 → (500,000, 950,000).
     */
    @Test
    fun `wallSlideDelta - 벽 쪽으로 더 세게 미는 성분을 멈춘다`() {
        val boundsAt = { x: Long, y: Long -> val r = 1_000_000L + x / 10L + y; RectEMU(Emu(r - 500_000L), Emu(100_000L), Emu(r), Emu(200_000L)) }
        val result = DefaultElementPagePlacement().wallSlideDelta(Emu(500_000L), Emu(1_200_000L), boundsAt(0L, 0L), synthetic, { dx, dy -> boundsAt(dx.value, dy.value) })

        assertThat(result.delta).isEqualTo(PointEMU(Emu(500_000L), Emu(950_000L)))
        assertThat(result.axis).isEqualTo(WallSlideAxis.Y)
    }

    /**
     * 1% 동률 — right = 1,000,000 + x + 1.005·y 는 y 쪽이 0.5% 크지만 동률 폭 안이라 오른쪽 변의 축 x 를 멈춘다:
     * t = (1,000,000, 600,000) → x ≤ 2,000,000 − 1,000,000 − 603,000 = 397,000 → (397,000, 600,000).
     */
    @Test
    fun `wallSlideDelta - 민감도 차가 1퍼센트 안이면 변의 축을 멈춘다`() {
        val boundsAt = { x: Long, y: Long ->
            val r = 1_000_000L + x + (y * 1_005L) / 1_000L; RectEMU(Emu(r - 500_000L), Emu(100_000L), Emu(r), Emu(200_000L))
        }
        val result = DefaultElementPagePlacement().wallSlideDelta(Emu(1_000_000L), Emu(600_000L), boundsAt(0L, 0L), synthetic, { dx, dy -> boundsAt(dx.value, dy.value) })

        assertThat(result.delta).isEqualTo(PointEMU(Emu(397_000L), Emu(600_000L)))
        assertThat(result.axis).isEqualTo(WallSlideAxis.X)
    }

    /**
     * 접촉 중 성분 고정 — 위 "더 세게 미는 성분" 경계(y 에 10배 민감)라도 직전이 x 를 멈춘 접촉이면 x 를 계속 멈춘다:
     * 가로선 y = 1,200,000 에서 x/10 ≤ −200,000 → x = −2,000,000.
     */
    @Test
    fun `wallSlideDelta - 접촉 중에는 멈춘 성분을 바꾸지 않는다`() {
        val boundsAt = { x: Long, y: Long -> val r = 1_000_000L + x / 10L + y; RectEMU(Emu(r - 500_000L), Emu(100_000L), Emu(r), Emu(200_000L)) }
        val previous = WallSlide(PointEMU(Emu(0L), Emu(1_000_000L)), WallSlideMode.REDUCE_X, WallSlideAxis.X, 2, PointEMU(Emu(0L), Emu(1_000_000L)), PageSides.NONE)
        val result = DefaultElementPagePlacement().wallSlideRule(Emu(500_000L), Emu(1_200_000L), boundsAt(0L, 0L), synthetic, { dx, dy -> boundsAt(dx.value, dy.value) }, previous)

        assertThat(result.delta).isEqualTo(PointEMU(Emu(-2_000_000L), Emu(1_200_000L)))
        assertThat(result.axis).isEqualTo(WallSlideAxis.X)
    }

    /**
     * 조각별 1차 경계 — right = 1,000,000 + max(x, 2y). t = (1,200,000, 800,000) 은 y 에 더 민감해(2y 가 큼) y 를 멈추지만
     * 세로선 x = 1,200,000 은 x 만으로 벽을 넘어 비므로, grab(x = 0)에서 x 를 옮겨 유효한 끝 x = 1,000,000 을 찾는다 —
     * (1,000,000, 500,000)(64 EMU 안).
     */
    @Test
    fun `wallSlideDelta - 조각별 1차 경계에서도 모서리를 찾는다`() {
        fun kinked(x: Long, y: Long): RectEMU {
            val right = 1_000_000L + maxOf(x, 2L * y)
            return RectEMU(Emu(right - 500_000L), Emu(100_000L), Emu(right), Emu(200_000L))
        }
        val reference = kinked(0L, 0L)
        val result = DefaultElementPagePlacement().wallSlideDelta(Emu(1_200_000L), Emu(800_000L), reference, synthetic, { dx, dy -> kinked(dx.value, dy.value) })

        assertThat(result.mode).isEqualTo(WallSlideMode.CORNER)
        assertThat(result.delta.x.value).isIn(com.google.common.collect.Range.closed(1_000_000L - 64L, 1_000_000L))
        assertThat(result.delta.y).isEqualTo(Emu(500_000L))
    }

    /**
     * 모서리 탐색의 시작 — 오른쪽 변(right = 1,000,000 + x)이 x 를 멈추고(x ≤ 1,000,000), 아래 변이 y 를 [0, 300,000] ∪
     * [1,000,000, 1,200,000] 으로 묶는다(bottom = 1,800,000 + y 가 벽 3,000,000 을 넘지 않는 y ≤ 1,200,000 에, 구멍
     * 300,000 < y < 1,000,000 에서는 2,000,000 을 더해 넘침 — 선을 따라 단조가 아닌 경계). 포인터 (1,500,000, 1,500,000)
     * 의 주 제약은 더 크게 넘친 오른쪽 변(500,000 대 300,000)이고, 그 가로선은 아래 변에 막혀 비어 모서리를 찾는데, 직전
     * 결과 (1,000,000, 1,100,000) 에서 시작하면 가까운 전환점 y = 1,200,000 에서, 직전이 없으면 grab(y = 0)에서 시작해
     * y = 300,000 에서 멈춘다(각각 64 EMU 안) — 직전 결과에서 먼 전환점으로 건너뛰지 않는다.
     */
    @Test
    fun `wallSlideDelta - 모서리는 직전 결과에서 가장 가까운 전환점을 찾는다`() {
        val boundsAt = { x: Long, y: Long ->
            val hole = if (y > 300_000L && y < 1_000_000L) 2_000_000L else 0L
            RectEMU(Emu(500_000L + x), Emu(100_000L + y), Emu(1_000_000L + x), Emu(1_800_000L + y + hole))
        }
        val reference = boundsAt(0L, 0L)
        val previous = WallSlide(PointEMU(Emu(1_000_000L), Emu(1_100_000L)), WallSlideMode.REDUCE_X, WallSlideAxis.X, 2, PointEMU(Emu(1_200_000L), Emu(1_100_000L)), PageSides.NONE)

        val continued = DefaultElementPagePlacement().wallSlideDelta(Emu(1_500_000L), Emu(1_500_000L), reference, synthetic, { dx, dy -> boundsAt(dx.value, dy.value) }, previous)
        val fresh = DefaultElementPagePlacement().wallSlideDelta(Emu(1_500_000L), Emu(1_500_000L), reference, synthetic, { dx, dy -> boundsAt(dx.value, dy.value) }, null)

        assertThat(continued.mode).isEqualTo(WallSlideMode.CORNER)
        assertThat(continued.delta.x).isEqualTo(Emu(1_000_000L))
        assertThat(continued.delta.y.value).isIn(com.google.common.collect.Range.closed(1_200_000L - 64L, 1_200_000L))
        assertThat(fresh.mode).isEqualTo(WallSlideMode.CORNER)
        assertThat(fresh.delta.x).isEqualTo(Emu(1_000_000L))
        assertThat(fresh.delta.y.value).isIn(com.google.common.collect.Range.closed(300_000L - 64L, 300_000L))
    }

    /**
     * 절사 잡음 위 추종 — right = 1,000,000 + x + ⌊2·sin(0.37x + 0.011y)⌋ (벽과 나란한 y 에는 잡음만 의존, 실 45°
     * TOP_RIGHT 의 `h_right = 상수 + dx` 와 같은 구조). t = (1,500,000, k × 57,150), k = 1..40 경로에서 결과가 엄격
     * 허용이고, 벽(2,000,000)에 3 EMU 이내로 닿으며, y 는 포인터 y 그대로다(따라가는 성분).
     *
     * 대조 — 같은 잡음·경로를 "모든 판정 +3 EMU 허용 오차" 의 순차 절차(X 먼저 y = 0 자세, 이어서 Y 이분 탐색)로
     * 풀면 p_y 가 비단조다: 일괄 허용 오차는 문턱을 옮길 뿐 조각을 없애지 못한다.
     */
    @Test
    fun `wallSlideDelta - 절사 잡음이 있어도 따라가는 성분은 포인터 그대로다`() {
        fun noisy(x: Long, y: Long): RectEMU {
            val right = 1_000_000L + x + kotlin.math.floor(2.0 * kotlin.math.sin(0.37 * x + 0.011 * y)).toLong()
            return RectEMU(Emu(right - 500_000L), Emu(100_000L), Emu(right), Emu(200_000L))
        }
        val reference = noisy(0L, 0L)
        var previous: WallSlide? = null
        for (k in 1..40) {
            val r = DefaultElementPagePlacement().wallSlideDelta(Emu(1_500_000L), Emu(57_150L * k), reference, synthetic, { dx, dy -> noisy(dx.value, dy.value) }, previous)
            previous = r
            val bounds = noisy(r.delta.x.value, r.delta.y.value)
            assertThat(DefaultElementPagePlacement().overflowNotIncreased(bounds, reference, synthetic)).isTrue()
            assertThat(2_000_000L - bounds.right.value).isAtMost(3L)
            assertThat(r.delta.y).isEqualTo(Emu(57_150L * k))
        }

        // 대조 leg — 일괄 허용 오차 τ = 3 의 순차 절차(테스트 안 참조 구현, 제품 코드 아님).
        fun largest(delta: Long, ok: (Long) -> Boolean): Long {
            if (delta == 0L || ok(delta)) return delta
            var lo = 0L
            var hi = delta
            while (hi - lo > 1L) {
                val mid = lo + (hi - lo) / 2L
                if (ok(mid)) lo = mid else hi = mid
            }
            return lo
        }
        val tolerantYs = (1..40).map { k ->
            val within = { x: Long, y: Long -> noisy(x, y).right <= Emu(2_000_003L) }
            val fittedX = largest(1_500_000L) { x -> within(x, 0L) }
            largest(57_150L * k) { y -> within(fittedX, y) }
        }
        assertThat(tolerantYs.zipWithNext().all { (a, b) -> b >= a }).isFalse()
    }

    /**
     * 초과량 비악화 판정과 같은 집합이다 — grab 시점에 이미 오른쪽 벽 밖(right 2,100,000)이면 한계는
     * max(벽, grab 시점 값) = 2,100,000: 그 안쪽으로 줄이는 변위는 그대로, 더 넘치는 변위는 2,100,000 에 멈춘다.
     */
    @Test
    fun `wallSlideDelta - grab 시점에 이미 밖이면 그 값까지 허용한다`() {
        val boundsAt = { x: Long, _: Long -> RectEMU(Emu(1_600_000L + x), Emu(100_000L), Emu(2_100_000L + x), Emu(200_000L)) }
        val reference = boundsAt(0L, 0L)

        assertThat(DefaultElementPagePlacement().wallSlideDelta(Emu(-50_000L), Emu(0L), reference, synthetic, { dx, dy -> boundsAt(dx.value, dy.value) }).delta)
            .isEqualTo(PointEMU(Emu(-50_000L), Emu(0L)))
        assertThat(DefaultElementPagePlacement().wallSlideDelta(Emu(300_000L), Emu(0L), reference, synthetic, { dx, dy -> boundsAt(dx.value, dy.value) }).delta)
            .isEqualTo(PointEMU(Emu(0L), Emu(0L)))
    }

    /**
     * 원점도 허용이 아닌 후보(grab 시점 기하를 원점에서 재현하지 못하는 경계 — 레거시 scale ≠ 1 이미지 리사이즈의
     * 모사)에서 어떤 변위로도 초과가 줄지 않으면 원점 변위를 돌려준다. reference 는 페이지 안 (1,000,000,
     * 100,000)-(1,500,000, 200,000) 이고, 후보 right 는 변위와 무관하게 2,500,000(벽 2,000,000 너머)이다.
     */
    @Test
    fun `wallSlideDelta - 허용되는 변위가 없고 원점도 허용이 아니면 원점이다`() {
        val reference = RectEMU(Emu(1_000_000L), Emu(100_000L), Emu(1_500_000L), Emu(200_000L))
        val result = DefaultElementPagePlacement().wallSlideDelta(Emu(500_000L), Emu(300_000L), reference, synthetic, { _, _ ->
            RectEMU(Emu(1_500_000L), Emu(100_000L), Emu(2_500_000L), Emu(200_000L))
        })

        assertThat(result.delta).isEqualTo(PointEMU(Emu(0L), Emu(0L)))
        assertThat(result.mode).isEqualTo(WallSlideMode.HOLD)
    }

    /**
     * 이어가기 — 오른쪽 변(right = 1,000,000 + x)과 아래 변이 함께 걸린다. 아래 변은 bottom = 3,000,000 +
     * |y − x − 200,000| − 100 이라 띠 |y − x − 200,000| ≤ 100 밖에서 벽(3,000,000)을 넘는다. grab 시점 경계 [reference] 는
     * 페이지 안 모양이라 아래 변 한계는 벽 그대로다 — 경계 함수의 원점이 grab 시점 기하를 재현하지 못하는 경우(레거시
     * scale ≠ 1 이미지 리사이즈)의 모사. 가로선이 비고 모서리 시작 선도 아래 변에 막히면, 직전 결과 (500,000, 700,000)에서
     * 포인터 (1,500,000, 1,700,000)로 가는 선분(띠 위) 위 가장 먼 허용점 (1,000,000, 1,200,000). 직전 결과가 없으면 원점이
     * 허용이 아니라(띠 밖) 원점이다 — 원점 광선 점과 다르다. 이어가기 결과는 직전의 주 제약 · 멈춘 성분을 이어받는다.
     */
    @Test
    fun `wallSlideDelta - 선 풀이가 실패하면 직전 결과에서 이어간다`() {
        val boundsAt = { x: Long, y: Long ->
            RectEMU(Emu(500_000L + x), Emu(100_000L), Emu(1_000_000L + x), Emu(3_000_000L + kotlin.math.abs(y - x - 200_000L) - 100L))
        }
        val reference = RectEMU(Emu(500_000L), Emu(100_000L), Emu(1_000_000L), Emu(200_000L))
        val previous = WallSlide(PointEMU(Emu(500_000L), Emu(700_000L)), WallSlideMode.REDUCE_X, WallSlideAxis.X, 2, PointEMU(Emu(500_000L), Emu(700_000L)), PageSides.NONE)

        val continued = DefaultElementPagePlacement().wallSlideDelta(Emu(1_500_000L), Emu(1_700_000L), reference, synthetic, { dx, dy -> boundsAt(dx.value, dy.value) }, previous)
        val fresh = DefaultElementPagePlacement().wallSlideDelta(Emu(1_500_000L), Emu(1_700_000L), reference, synthetic, { dx, dy -> boundsAt(dx.value, dy.value) }, null)

        assertThat(continued.delta).isEqualTo(PointEMU(Emu(1_000_000L), Emu(1_200_000L)))
        assertThat(continued.mode).isEqualTo(WallSlideMode.HOLD)
        assertThat(continued.axis).isEqualTo(WallSlideAxis.X)
        assertThat(continued.primary).isEqualTo(2)
        assertThat(fresh.delta).isEqualTo(PointEMU(Emu(0L), Emu(0L)))
    }

    /** 호출 수 상한 — 한 성분 모드 ≤ 150 · 모서리 ≤ 1,500 (후보 재구성 = 경계 함수 호출). */
    @Test
    fun `wallSlideDelta - 경계 함수 호출 수가 상한 안이다`() {
        var calls = 0
        val oneAxis = DefaultElementPagePlacement().wallSlideDelta(Emu(1_000_000L), Emu(600_000L), diagonalRight(0L, 0L), synthetic, { x, y ->
            calls++; diagonalRight(x.value, y.value)
        })
        assertThat(oneAxis.mode).isEqualTo(WallSlideMode.REDUCE_X)
        assertThat(calls).isAtMost(150)

        calls = 0
        val page = RectEMU(Emu(0L), Emu(0L), Emu(2_000_000L), Emu(500_000L))
        val corner = DefaultElementPagePlacement().wallSlideDelta(Emu(1_000_000L), Emu(900_000L), diagonalRight(0L, 0L, 200_000L), page, { x, y ->
            calls++; diagonalRight(x.value, y.value, bottom = 200_000L + y.value)
        })
        assertThat(corner.mode).isEqualTo(WallSlideMode.CORNER)
        assertThat(calls).isAtMost(1_500)
    }

    // ========================================================================
    // solveAxisLine · limitMove
    // ========================================================================

    /** 허용 u ≤ 1,000 — 목표 5,000 에 가장 가까운 허용 값 1,000, 목표가 허용이면 그대로, 허용점이 없으면 없음([OptionalEmu.None]). */
    @Test
    fun `solveAxisLine - 목표에 가장 가까운 허용 값`() {
        assertThat(DefaultElementPagePlacement().solveAxisLine(Emu(5_000L), OptionalEmu.None) { u -> u - Emu(1_000L) }).isEqualTo(OptionalEmu.Some(Emu(1_000L)))
        assertThat(DefaultElementPagePlacement().solveAxisLine(Emu(700L), OptionalEmu.None) { u -> u - Emu(1_000L) }).isEqualTo(OptionalEmu.Some(Emu(700L)))
        assertThat(DefaultElementPagePlacement().solveAxisLine(Emu(5_000L), OptionalEmu.Some(Emu(200L))) { u -> u - Emu(1_000L) }).isEqualTo(OptionalEmu.Some(Emu(1_000L)))
        assertThat(DefaultElementPagePlacement().solveAxisLine(Emu(5_000L), OptionalEmu.None) { _ -> Emu(1L) }).isEqualTo(OptionalEmu.None)
    }

    /**
     * 이동 한도 — 직전 (0, 0)·포인터 (0, 0) 에서 규칙 결과 (1,000,000, 0)·포인터 (100,000, 0) 이면 한도 2 × 100,000 까지만:
     * (200,000, 0). 한도점이 허용이 아니면(x ≤ 150,000 만 허용) 직전에서 한도점으로 가는 선분 위 가장 먼 허용점
     * (150,000, 0). 모드 · 이력은 규칙 결과의 것. 한도 안이면 그대로, 첫 프레임이면 그대로.
     */
    @Test
    fun `limitMove - 결과 이동을 포인터 이동의 두 배로 묶는다`() {
        val previous = WallSlide(PointEMU(Emu(0L), Emu(0L)), WallSlideMode.FREE, null, null, PointEMU(Emu(0L), Emu(0L)), PageSides.NONE)
        val far = WallSlide(PointEMU(Emu(1_000_000L), Emu(0L)), WallSlideMode.REDUCE_Y, WallSlideAxis.Y, 3, PointEMU(Emu(100_000L), Emu(0L)), PageSides.NONE)
        val near = WallSlide(PointEMU(Emu(150_000L), Emu(0L)), WallSlideMode.REDUCE_Y, WallSlideAxis.Y, 3, PointEMU(Emu(100_000L), Emu(0L)), PageSides.NONE)

        val limited = DefaultElementPagePlacement().limitMove(previous, far) { _, _ -> true }
        assertThat(limited.delta).isEqualTo(PointEMU(Emu(200_000L), Emu(0L)))
        assertThat(limited.mode).isEqualTo(WallSlideMode.REDUCE_Y)
        assertThat(limited.primary).isEqualTo(3)
        val limitedByWall = DefaultElementPagePlacement().limitMove(previous, far) { x, _ -> x <= Emu(150_000L) }
        assertThat(limitedByWall.delta).isEqualTo(PointEMU(Emu(150_000L), Emu(0L)))
        assertThat(limitedByWall.mode).isEqualTo(WallSlideMode.REDUCE_Y)
        assertThat(DefaultElementPagePlacement().limitMove(previous, near) { _, _ -> true }).isEqualTo(near)
        assertThat(DefaultElementPagePlacement().limitMove(null, far) { _, _ -> true }).isEqualTo(far)
    }

    // ==================== translationRegion — crop rect 이동의 허용 변위 ====================

    @Test
    fun `translationRegion — 축 정렬이면 페이지 변에 닿는 축만 멈춘다`() {
        // visible (100,100)-(300,200), 페이지 (0,0)-(1000,1000) → x 변위 ≤ 700 · y 변위 ≤ 800. 목표 (2000, 50) → (700, 50).
        val region = DefaultElementPagePlacement().translationRegion(
            RectEMU(Emu(100), Emu(100), Emu(300), Emu(200)), RectEMU(Emu(0), Emu(0), Emu(1000), Emu(1000)), Vec2(1.0, 0.0), Vec2(0.0, 1.0)
        )

        assertThat(region.nearestPoint(Vec2(2000.0, 50.0))).isEqualTo(Vec2(700.0, 50.0))
    }

    @Test
    fun `translationRegion — 페이지보다 큰 축은 페이지를 덮는 범위`() {
        // 폭 1200 > 페이지 1000, visible x −100 ~ 1100 → 허용 x 변위 [1000 − 1100, 0 − (−100)] = [−100, 100].
        val region = DefaultElementPagePlacement().translationRegion(
            RectEMU(Emu(-100), Emu(0), Emu(1100), Emu(100)), RectEMU(Emu(0), Emu(0), Emu(1000), Emu(1000)), Vec2(1.0, 0.0), Vec2(0.0, 1.0)
        )

        assertThat(region.nearestPoint(Vec2(500.0, 0.0))).isEqualTo(Vec2(100.0, 0.0))
        assertThat(region.nearestPoint(Vec2(-500.0, 0.0))).isEqualTo(Vec2(-100.0, 0.0))
    }

    @Test
    fun `translationRegion — 로컬 축이 돌아 있으면 로컬 x 변위가 페이지 y 변위가 된다`() {
        // element 90° — 로컬 (1, 0) 이 페이지 (0, 1). visible (100,100)-(300,200) 의 페이지 y 여유 800 → 로컬 x ≤ 800.
        val region = DefaultElementPagePlacement().translationRegion(
            RectEMU(Emu(100), Emu(100), Emu(300), Emu(200)), RectEMU(Emu(0), Emu(0), Emu(1000), Emu(1000)), Vec2(0.0, 1.0), Vec2(-1.0, 0.0)
        )

        val p = region.nearestPoint(Vec2(2000.0, 0.0))!!
        assertThat(p.x).isWithin(1e-6).of(800.0)
        assertThat(p.y).isWithin(1e-6).of(0.0)
        // 로컬 y 변위 1 은 페이지 x 변위 −1 — 페이지 x 여유 [−100, 700] 이 로컬 y 를 [−700, 100] 로 묶는다. 목표 (0, 2000) → (0, 100).
        val q = region.nearestPoint(Vec2(0.0, 2000.0))!!
        assertThat(q.x).isWithin(1e-6).of(0.0)
        assertThat(q.y).isWithin(1e-6).of(100.0)
    }

    @Test
    fun `translationInto 는 축 정렬 translationRegion 에서 0 변위에 가장 가까운 점과 같다 — 두 함수가 같은 축 규칙`() {
        // 작은 축(오른쪽 · 왼쪽으로 넘침) · 큰 축(왼쪽 변 안쪽 · 오른쪽 변 안쪽 · 덮음) 다섯 갈래, 페이지 (0,0)-(1000,1000).
        // 손계산 — 작은 축 x 800 ~ 1100 → −100, −50 ~ 150 → 50; 큰 축 x 100 ~ 1300 → −100, −300 ~ 900 → 100, −10 ~ 1010 → 0.
        val page = RectEMU(Emu(0), Emu(0), Emu(1000), Emu(1000))
        val cases = listOf(
            RectEMU(Emu(800), Emu(0), Emu(1100), Emu(100)) to -100L,
            RectEMU(Emu(-50), Emu(0), Emu(150), Emu(100)) to 50L,
            RectEMU(Emu(100), Emu(0), Emu(1300), Emu(100)) to -100L,
            RectEMU(Emu(-300), Emu(0), Emu(900), Emu(100)) to 100L,
            RectEMU(Emu(-10), Emu(0), Emu(1010), Emu(100)) to 0L
        )
        for ((visible, expectedX) in cases) {
            val into = DefaultElementPagePlacement().translationInto(visible, page)
            val nearest = DefaultElementPagePlacement().translationRegion(visible, page, Vec2(1.0, 0.0), Vec2(0.0, 1.0))
                .nearestPoint(Vec2(0.0, 0.0))!!

            assertThat(into).isEqualTo(PointEMU(Emu(expectedX), Emu(0L)))
            assertThat(nearest.x).isWithin(1e-6).of(expectedX.toDouble())
            assertThat(nearest.y).isWithin(1e-6).of(0.0)
        }
    }
}
