package com.starpiece.docunote.domain.layout.model

import com.google.common.truth.Truth.assertThat
import com.starpiece.docunote.BaseTest
import org.junit.Test

/**
 * Point2D 단위 테스트.
 *
 * 테스트 범위:
 * - minus 연산자 (점 − 점 증분 벡터) — 통합 제스처 엔진의 pan 프레임 증분 산출 기반
 * - offset(점 + 스칼라)과의 의미 구별
 */
class Point2DTest : BaseTest() {

    @Test
    fun `minus returns component-wise difference vector`() {
        val result = Point2D(3f, 5f) - Point2D(1f, 2f)

        assertThat(result).isEqualTo(Point2D(2f, 3f))
    }

    @Test
    fun `minus of identical points is origin`() {
        val p = Point2D(42f, -7f)

        assertThat(p - p).isEqualTo(Point2D.ORIGIN)
    }

    @Test
    fun `minus is anti-commutative`() {
        val a = Point2D(10f, 4f)
        val b = Point2D(3f, 9f)

        assertThat(a - b).isEqualTo(Point2D(7f, -5f))
        assertThat(b - a).isEqualTo(Point2D(-7f, 5f))
    }

    @Test
    fun `minus handles negative coordinates`() {
        val result = Point2D(-1f, -1f) - Point2D(-4f, 2f)

        assertThat(result).isEqualTo(Point2D(3f, -3f))
    }

    @Test
    fun `minus differs from offset semantics`() {
        val current = Point2D(8f, 6f)
        val previous = Point2D(5f, 1f)

        // minus = 점 − 점 (증분 벡터): current 대비 previous 변화량
        val delta = current - previous
        assertThat(delta).isEqualTo(Point2D(3f, 5f))

        // offset = 점 + 스칼라 (이동): previous 를 delta 만큼 이동하면 current 복원
        assertThat(previous.offset(delta.x, delta.y)).isEqualTo(current)
    }
}
