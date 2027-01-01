package com.starpiece.typen.viewport

import com.google.common.truth.Truth.assertThat
import com.starpiece.typen.document.Px
import org.junit.Test

/**
 * PointPx 단위 테스트.
 *
 * 테스트 범위:
 * - minus 연산자 (점 − 점 증분 벡터) — 통합 제스처 엔진의 pan 프레임 증분 산출 기반
 * - offset(점 + 스칼라)과의 의미 구별
 */
class PointPxTest {

    @Test
    fun `minus returns component-wise difference vector`() {
        val result = PointPx(Px(3f), Px(5f)) - PointPx(Px(1f), Px(2f))

        assertThat(result).isEqualTo(PointPx(Px(2f), Px(3f)))
    }

    @Test
    fun `minus of identical points is origin`() {
        val p = PointPx(Px(42f), Px(-7f))

        assertThat(p - p).isEqualTo(PointPx.ORIGIN)
    }

    @Test
    fun `minus is anti-commutative`() {
        val a = PointPx(Px(10f), Px(4f))
        val b = PointPx(Px(3f), Px(9f))

        assertThat(a - b).isEqualTo(PointPx(Px(7f), Px(-5f)))
        assertThat(b - a).isEqualTo(PointPx(Px(-7f), Px(5f)))
    }

    @Test
    fun `minus handles negative coordinates`() {
        val result = PointPx(Px(-1f), Px(-1f)) - PointPx(Px(-4f), Px(2f))

        assertThat(result).isEqualTo(PointPx(Px(3f), Px(-3f)))
    }

    @Test
    fun `minus differs from offset semantics`() {
        val current = PointPx(Px(8f), Px(6f))
        val previous = PointPx(Px(5f), Px(1f))

        // minus = 점 − 점 (증분 벡터): current 대비 previous 변화량
        val delta = current - previous
        assertThat(delta).isEqualTo(PointPx(Px(3f), Px(5f)))

        // offset = 점 + 스칼라 (이동): previous 를 delta 만큼 이동하면 current 복원
        assertThat(previous.offset(delta.x, delta.y)).isEqualTo(current)
    }
}
