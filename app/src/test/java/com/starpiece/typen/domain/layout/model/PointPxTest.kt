package com.starpiece.typen.domain.layout.model

import com.google.common.truth.Truth.assertThat
import com.starpiece.typen.core.testing.BaseTest
import org.junit.Test

/**
 * PointPx 단위 테스트.
 *
 * 테스트 범위:
 * - minus 연산자 (점 − 점 증분 벡터) — 통합 제스처 엔진의 pan 프레임 증분 산출 기반
 * - offset(점 + 스칼라)과의 의미 구별
 */
class PointPxTest : BaseTest() {

    @Test
    fun `minus returns component-wise difference vector`() {
        val result = PointPx(3f, 5f) - PointPx(1f, 2f)

        assertThat(result).isEqualTo(PointPx(2f, 3f))
    }

    @Test
    fun `minus of identical points is origin`() {
        val p = PointPx(42f, -7f)

        assertThat(p - p).isEqualTo(PointPx.ORIGIN)
    }

    @Test
    fun `minus is anti-commutative`() {
        val a = PointPx(10f, 4f)
        val b = PointPx(3f, 9f)

        assertThat(a - b).isEqualTo(PointPx(7f, -5f))
        assertThat(b - a).isEqualTo(PointPx(-7f, 5f))
    }

    @Test
    fun `minus handles negative coordinates`() {
        val result = PointPx(-1f, -1f) - PointPx(-4f, 2f)

        assertThat(result).isEqualTo(PointPx(3f, -3f))
    }

    @Test
    fun `minus differs from offset semantics`() {
        val current = PointPx(8f, 6f)
        val previous = PointPx(5f, 1f)

        // minus = 점 − 점 (증분 벡터): current 대비 previous 변화량
        val delta = current - previous
        assertThat(delta).isEqualTo(PointPx(3f, 5f))

        // offset = 점 + 스칼라 (이동): previous 를 delta 만큼 이동하면 current 복원
        assertThat(previous.offset(delta.x, delta.y)).isEqualTo(current)
    }
}
