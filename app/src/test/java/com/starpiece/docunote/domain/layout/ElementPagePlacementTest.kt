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
}
