package com.starpiece.docunote.domain.layout

import com.google.common.truth.Truth.assertThat
import com.starpiece.docunote.BaseTest
import com.starpiece.docunote.domain.layout.model.PointEMU
import com.starpiece.docunote.domain.layout.model.RectEMU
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
 * 3. [ElementPagePlacement.nearestAllowedDelta] — 합성 경계 함수(변위의 1차식)로 수기 투영 리터럴 대조(단일
 *    벽 · 두 벽 꼭짓점 · 축 정렬 상자), 절사 잡음 위 연속성과 포인터 추종, 조각별 1차 경계의 허용·벽 접촉,
 *    grab 시점에 이미 밖인 변의 한계, 허용 변위가 없을 때의 원점, 항등
 */
class ElementPagePlacementTest : BaseTest() {

    private val a4 = RectEMU(0L, 0L, 7_560_000L, 10_692_000L)

    // ========================================================================
    // translationInto
    // ========================================================================

    @Test
    fun `translationInto - 페이지 안이면 0 이다`() {
        val visible = RectEMU(1_000_000L, 2_000_000L, 3_000_000L, 4_000_000L)

        assertThat(ElementPagePlacement.translationInto(visible, a4)).isEqualTo(PointEMU(0L, 0L))
    }

    @Test
    fun `translationInto - 변에 딱 붙어 있으면 0 이다`() {
        val visible = RectEMU(6_560_000L, 9_692_000L, 7_560_000L, 10_692_000L)

        assertThat(ElementPagePlacement.translationInto(visible, a4)).isEqualTo(PointEMU(0L, 0L))
    }

    @Test
    fun `translationInto - 오른쪽으로 넘치면 오른쪽 변에 맞춘다`() {
        // right 9,000,000 → 7,560,000 : dx = -1,440,000
        val visible = RectEMU(8_000_000L, 1_000_000L, 9_000_000L, 2_000_000L)

        assertThat(ElementPagePlacement.translationInto(visible, a4)).isEqualTo(PointEMU(-1_440_000L, 0L))
    }

    @Test
    fun `translationInto - 왼쪽으로 넘치면 왼쪽 변에 맞춘다`() {
        // left -500,000 → 0 : dx = 500,000
        val visible = RectEMU(-500_000L, 1_000_000L, 500_000L, 2_000_000L)

        assertThat(ElementPagePlacement.translationInto(visible, a4)).isEqualTo(PointEMU(500_000L, 0L))
    }

    @Test
    fun `translationInto - 위로 넘치면 위쪽 변에 맞춘다`() {
        // top -300,000 → 0 : dy = 300,000
        val visible = RectEMU(1_000_000L, -300_000L, 2_000_000L, 700_000L)

        assertThat(ElementPagePlacement.translationInto(visible, a4)).isEqualTo(PointEMU(0L, 300_000L))
    }

    @Test
    fun `translationInto - 아래로 넘치면 아래쪽 변에 맞춘다`() {
        // bottom 11,000,000 → 10,692,000 : dy = -308,000
        val visible = RectEMU(1_000_000L, 10_000_000L, 2_000_000L, 11_000_000L)

        assertThat(ElementPagePlacement.translationInto(visible, a4)).isEqualTo(PointEMU(0L, -308_000L))
    }

    @Test
    fun `translationInto - 두 축이 함께 넘치면 두 축 모두 맞춘다`() {
        // right 8,000,000 → dx = -440,000 · top -200,000 → dy = 200,000
        val visible = RectEMU(7_000_000L, -200_000L, 8_000_000L, 800_000L)

        assertThat(ElementPagePlacement.translationInto(visible, a4)).isEqualTo(PointEMU(-440_000L, 200_000L))
    }

    @Test
    fun `translationInto - 페이지보다 넓은 축은 왼쪽 변 안쪽이면 왼쪽 변까지 당긴다`() {
        // 폭 9,000,000 > 7,560,000. left 100,000 > 0 → dx = -100,000 (left = 0, right = 9,000,000 ≥ 7,560,000)
        val visible = RectEMU(100_000L, 1_000_000L, 9_100_000L, 2_000_000L)

        assertThat(ElementPagePlacement.translationInto(visible, a4)).isEqualTo(PointEMU(-100_000L, 0L))
    }

    @Test
    fun `translationInto - 페이지보다 넓은 축은 오른쪽 변 안쪽이면 오른쪽 변까지 민다`() {
        // 폭 9,000,000. right 7,000,000 < 7,560,000 → dx = 560,000 (left = -1,440,000)
        val visible = RectEMU(-2_000_000L, 1_000_000L, 7_000_000L, 2_000_000L)

        assertThat(ElementPagePlacement.translationInto(visible, a4)).isEqualTo(PointEMU(560_000L, 0L))
    }

    @Test
    fun `translationInto - 페이지보다 넓은 축이 페이지를 덮고 있으면 0 이다`() {
        // left -1,000,000 ∈ [-1,440,000, 0]
        val visible = RectEMU(-1_000_000L, 1_000_000L, 8_000_000L, 2_000_000L)

        assertThat(ElementPagePlacement.translationInto(visible, a4)).isEqualTo(PointEMU(0L, 0L))
    }

    @Test
    fun `translationInto - 페이지보다 높은 축도 덮는 범위로 맞춘다`() {
        // 높이 12,000,000 > 10,692,000. top 500,000 > 0 → dy = -500,000
        val visible = RectEMU(1_000_000L, 500_000L, 2_000_000L, 12_500_000L)

        assertThat(ElementPagePlacement.translationInto(visible, a4)).isEqualTo(PointEMU(0L, -500_000L))
    }

    @Test
    fun `translationInto - 페이지 원점이 0 이 아니어도 페이지 변 기준이다`() {
        val page = RectEMU(1_000_000L, 1_000_000L, 2_000_000L, 2_000_000L)
        // left 500,000 < 1,000,000 → dx = 500,000 · bottom 2,300,000 > 2,000,000 → dy = -300,000
        val visible = RectEMU(500_000L, 1_800_000L, 900_000L, 2_300_000L)

        assertThat(ElementPagePlacement.translationInto(visible, page)).isEqualTo(PointEMU(500_000L, -300_000L))
    }

    // ========================================================================
    // overflowNotIncreased
    // ========================================================================

    @Test
    fun `overflowNotIncreased - reference 가 안이고 candidate 도 안이면 true`() {
        val reference = RectEMU(1_000_000L, 1_000_000L, 2_000_000L, 2_000_000L)
        val candidate = RectEMU(1_000_000L, 1_000_000L, 7_560_000L, 3_000_000L)

        assertThat(ElementPagePlacement.overflowNotIncreased(candidate, reference, a4)).isTrue()
    }

    @Test
    fun `overflowNotIncreased - reference 가 안이고 candidate 가 1 EMU 라도 넘치면 false`() {
        val reference = RectEMU(1_000_000L, 1_000_000L, 2_000_000L, 2_000_000L)
        val candidate = RectEMU(1_000_000L, 1_000_000L, 7_560_001L, 2_000_000L)

        assertThat(ElementPagePlacement.overflowNotIncreased(candidate, reference, a4)).isFalse()
    }

    @Test
    fun `overflowNotIncreased - reference 가 오른쪽으로 넘쳐 있을 때 줄이면 true`() {
        // reference 초과 1,440,000 → candidate 초과 440,000
        val reference = RectEMU(0L, 1_000_000L, 9_000_000L, 2_000_000L)
        val candidate = RectEMU(0L, 1_000_000L, 8_000_000L, 2_000_000L)

        assertThat(ElementPagePlacement.overflowNotIncreased(candidate, reference, a4)).isTrue()
    }

    @Test
    fun `overflowNotIncreased - reference 가 오른쪽으로 넘쳐 있을 때 더 넘치면 false`() {
        val reference = RectEMU(0L, 1_000_000L, 9_000_000L, 2_000_000L)
        val candidate = RectEMU(0L, 1_000_000L, 9_000_001L, 2_000_000L)

        assertThat(ElementPagePlacement.overflowNotIncreased(candidate, reference, a4)).isFalse()
    }

    @Test
    fun `overflowNotIncreased - reference 가 오른쪽으로만 넘쳐 있으면 다른 변으로 넘치는 것은 false`() {
        // 오른쪽은 줄었지만 위로 새로 넘침
        val reference = RectEMU(0L, 1_000_000L, 9_000_000L, 2_000_000L)
        val candidate = RectEMU(0L, -1L, 8_000_000L, 2_000_000L)

        assertThat(ElementPagePlacement.overflowNotIncreased(candidate, reference, a4)).isFalse()
    }

    // ========================================================================
    // nearestAllowedDelta — 벽 따라 미끄러짐 (2D 투영)
    // ========================================================================

    /** 합성 페이지 (0, 0)-(2,000,000, 3,000,000). */
    private val synthetic = RectEMU(0L, 0L, 2_000_000L, 3_000_000L)

    /** right = 1,000,000 + x + y (폭 500,000), top 100,000 · bottom [bottom]. */
    private fun diagonalRight(x: Long, y: Long, bottom: Long = 200_000L, noise: Long = 0L): RectEMU {
        val right = 1_000_000L + x + y + noise
        return RectEMU(right - 500_000L, 100_000L, right, bottom)
    }

    @Test
    fun `nearestAllowedDelta - 허용되는 변위는 그대로다`() {
        val result = ElementPagePlacement.nearestAllowedDelta(300_000L, 200_000L, diagonalRight(0L, 0L), synthetic) { x, y ->
            diagonalRight(x, y)
        }

        assertThat(result).isEqualTo(PointEMU(300_000L, 200_000L))
    }

    /**
     * 단일 벽 — 제약 x + y ≤ 1,000,000. t = (1,000,000, 600,000) 의 투영
     * p = t − ((1,600,000 − 1,000,000)/2)·(1, 1) = (700,000, 300,000).
     */
    @Test
    fun `nearestAllowedDelta - 기울어진 벽 하나에는 수직으로 투영한다`() {
        val result = ElementPagePlacement.nearestAllowedDelta(1_000_000L, 600_000L, diagonalRight(0L, 0L), synthetic) { x, y ->
            diagonalRight(x, y)
        }

        assertThat(result).isEqualTo(PointEMU(700_000L, 300_000L))
    }

    /**
     * 두 벽 — x + y ≤ 1,000,000 과 bottom = 200,000 + y ≤ 500,000(y ≤ 300,000). t = (1,000,000, 900,000) 의 단일
     * 투영 (550,000, 450,000) 은 y 위반 → 꼭짓점 (700,000, 300,000). t − p = 300,000·(1, 1) + 300,000·(0, 1),
     * 두 계수 ≥ 0 (KKT).
     */
    @Test
    fun `nearestAllowedDelta - 두 벽이 만나는 꼭짓점으로 투영한다`() {
        val page = RectEMU(0L, 0L, 2_000_000L, 500_000L)
        val result = ElementPagePlacement.nearestAllowedDelta(1_000_000L, 900_000L, diagonalRight(0L, 0L, 200_000L), page) { x, y ->
            diagonalRight(x, y, bottom = 200_000L + y)
        }

        assertThat(result).isEqualTo(PointEMU(700_000L, 300_000L))
    }

    /**
     * 축 정렬 상자 — right = 1,000,000 + x, bottom = 200,000 + y. 허용 영역이 축 정렬 상자라 결과는 축별
     * clamp: t = (1,500,000, 100,000) → (1,000,000, 100,000) (닿은 축만 멈춘다).
     */
    @Test
    fun `nearestAllowedDelta - 축 정렬 제약은 닿은 축만 멈춘다`() {
        val boundsAt = { x: Long, y: Long -> RectEMU(500_000L + x, 100_000L + y, 1_000_000L + x, 200_000L + y) }
        val result = ElementPagePlacement.nearestAllowedDelta(1_500_000L, 100_000L, boundsAt(0L, 0L), synthetic, boundsAt)

        assertThat(result).isEqualTo(PointEMU(1_000_000L, 100_000L))
    }

    /**
     * 절사 잡음 위 연속성 — right = 1,000,000 + x + ⌊2·sin(0.37x + 0.011y)⌋ (벽과 나란한 y 에는 잡음만 의존,
     * 실 45° TOP_RIGHT 의 `h_right = 상수 + dx` 와 같은 구조). t = (1,500,000, k × 57,150), k = 1..40 경로에서
     * 결과가 엄격 허용이고, 벽(2,000,000)에 256 EMU 이내로 닿으며, p_y 가 포인터 y 를 따라 줄지 않는다. 벽이 y 에
     * 무관하므로(잡음 제외) 투영은 (1,000,000, 포인터 y) 다 — p_y 는 포인터 y 전량을 256 EMU 안에서 따른다.
     *
     * 대조 — 같은 잡음·경로를 "모든 판정 +3 EMU 허용 오차" 의 순차 절차(X 먼저 y = 0 자세, 이어서 Y 이분 탐색)로
     * 풀면 p_y 가 비단조다: 일괄 허용 오차는 문턱을 옮길 뿐 조각을 없애지 못한다.
     */
    @Test
    fun `nearestAllowedDelta - 절사 잡음이 있어도 벽을 따라 한 방향으로 미끄러진다`() {
        fun noisy(x: Long, y: Long): RectEMU {
            val right = 1_000_000L + x + kotlin.math.floor(2.0 * kotlin.math.sin(0.37 * x + 0.011 * y)).toLong()
            return RectEMU(right - 500_000L, 100_000L, right, 200_000L)
        }
        val reference = noisy(0L, 0L)
        val results = (1..40).map { k ->
            ElementPagePlacement.nearestAllowedDelta(1_500_000L, 57_150L * k, reference, synthetic, ::noisy)
        }

        for ((index, p) in results.withIndex()) {
            val bounds = noisy(p.x, p.y)
            assertThat(ElementPagePlacement.overflowNotIncreased(bounds, reference, synthetic)).isTrue()
            assertThat(2_000_000L - bounds.right).isAtMost(256L)
            assertThat(kotlin.math.abs(57_150L * (index + 1) - p.y)).isAtMost(256L)
        }
        assertThat(results.zipWithNext().all { (a, b) -> b.y >= a.y }).isTrue()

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
            val within = { x: Long, y: Long -> noisy(x, y).right <= 2_000_003L }
            val fittedX = largest(1_500_000L) { x -> within(x, 0L) }
            largest(57_150L * k) { y -> within(fittedX, y) }
        }
        assertThat(tolerantYs.zipWithNext().all { (a, b) -> b >= a }).isFalse()
    }

    /**
     * 조각별 1차 경계 — right = 1,000,000 + max(x, 2y). t = (1,200,000, 800,000) 은 벽 너머. 결과는 엄격 허용이고
     * right 가 벽 2,000,000 에서 256 EMU 이내다(변 앞 정지 없음). 최근접(참 투영 (1,000,000, 500,000))은 1차가
     * 아닌 구간이라 보장하지 않는다.
     */
    @Test
    fun `nearestAllowedDelta - 조각별 1차 경계에서도 허용이고 벽에 닿는다`() {
        fun kinked(x: Long, y: Long): RectEMU {
            val right = 1_000_000L + maxOf(x, 2L * y)
            return RectEMU(right - 500_000L, 100_000L, right, 200_000L)
        }
        val reference = kinked(0L, 0L)
        val p = ElementPagePlacement.nearestAllowedDelta(1_200_000L, 800_000L, reference, synthetic, ::kinked)

        val bounds = kinked(p.x, p.y)
        assertThat(ElementPagePlacement.overflowNotIncreased(bounds, reference, synthetic)).isTrue()
        assertThat(2_000_000L - bounds.right).isAtMost(256L)

        // 모형 재수립이 결과를 참 투영점 (1,000,000, 500,000) 쪽으로 당긴다. 원점 모형 하나(할선 기울기 (1, 2))로
        // 풀면 모형 해 (840,000, 80,000) 에서 포인터 쪽 선분의 벽 접점 (1,000,000, 400,000) — 참 투영점에서 100,000.
        // 재수립 2회 뒤에는 (1,000,000, 443,617) 근처 — 80,000 안쪽이어야 한다.
        val offOptimum = kotlin.math.hypot((p.x - 1_000_000L).toDouble(), (p.y - 500_000L).toDouble())
        assertThat(offOptimum).isLessThan(80_000.0)
    }

    /**
     * 초과량 비악화 판정과 반평면 한계가 같은 집합이다 — grab 시점에 이미 오른쪽 벽 밖(right 2,100,000)이면
     * 한계는 max(벽, grab 시점 값) = 2,100,000: 그 안쪽으로 줄이는 변위는 그대로, 더 넘치는 변위는 2,100,000 에 멈춘다.
     */
    @Test
    fun `nearestAllowedDelta - grab 시점에 이미 밖이면 그 값까지 허용한다`() {
        val boundsAt = { x: Long, _: Long -> RectEMU(1_600_000L + x, 100_000L, 2_100_000L + x, 200_000L) }
        val reference = boundsAt(0L, 0L)

        assertThat(ElementPagePlacement.nearestAllowedDelta(-50_000L, 0L, reference, synthetic, boundsAt))
            .isEqualTo(PointEMU(-50_000L, 0L))
        assertThat(ElementPagePlacement.nearestAllowedDelta(300_000L, 0L, reference, synthetic, boundsAt))
            .isEqualTo(PointEMU(0L, 0L))
    }

    /**
     * 원점도 허용이 아닌 후보(grab 시점 기하를 원점에서 재현하지 못하는 경계 — 레거시 scale ≠ 1 이미지 리사이즈의
     * 모사)에서 어떤 변위로도 초과가 줄지 않으면 원점 변위를 돌려준다. reference 는 페이지 안 (1,000,000,
     * 100,000)-(1,500,000, 200,000) 이고, 후보 right 는 변위와 무관하게 2,500,000(벽 2,000,000 너머)이다.
     */
    @Test
    fun `nearestAllowedDelta - 허용되는 변위가 없고 원점도 허용이 아니면 원점이다`() {
        val reference = RectEMU(1_000_000L, 100_000L, 1_500_000L, 200_000L)
        val result = ElementPagePlacement.nearestAllowedDelta(500_000L, 300_000L, reference, synthetic) { _, _ ->
            RectEMU(1_500_000L, 100_000L, 2_500_000L, 200_000L)
        }

        assertThat(result).isEqualTo(PointEMU(0L, 0L))
    }
}
