package com.starpiece.docunote.domain.layout.model

import com.google.common.truth.Truth.assertThat
import com.starpiece.docunote.BaseTest
import org.junit.Test
import kotlin.math.sqrt

/**
 * PointEMU 단위 테스트 (DOCUNOTE-21 Stage 11)
 *
 * 테스트 범위:
 * - 기본 생성 및 프로퍼티
 * - distanceTo() 유클리드 거리 계산
 * - offset() 오프셋 적용
 * - midpoint() 중간점 계산
 * - ZERO 상수
 * - RectEMU 상호운용 확장 프로퍼티 (center, topLeft, topRight 등)
 */
class PointEMUTest : BaseTest() {

    // ========================================================================
    // 기본 생성 및 프로퍼티 테스트
    // ========================================================================

    @Test
    fun `PointEMU creation preserves x and y`() {
        val point = PointEMU(100000, 200000)

        assertThat(point.x).isEqualTo(100000)
        assertThat(point.y).isEqualTo(200000)
    }

    @Test
    fun `PointEMU ZERO has coordinates 0 and 0`() {
        assertThat(PointEMU.ZERO.x).isEqualTo(0)
        assertThat(PointEMU.ZERO.y).isEqualTo(0)
    }

    @Test
    fun `PointEMU data class equality`() {
        val p1 = PointEMU(500, 600)
        val p2 = PointEMU(500, 600)

        assertThat(p1).isEqualTo(p2)
        assertThat(p1.hashCode()).isEqualTo(p2.hashCode())
    }

    @Test
    fun `PointEMU data class inequality`() {
        val p1 = PointEMU(500, 600)
        val p2 = PointEMU(500, 601)

        assertThat(p1).isNotEqualTo(p2)
    }

    @Test
    fun `PointEMU supports negative coordinates`() {
        val point = PointEMU(-100, -200)

        assertThat(point.x).isEqualTo(-100)
        assertThat(point.y).isEqualTo(-200)
    }

    // ========================================================================
    // distanceTo() 테스트
    // ========================================================================

    @Test
    fun `distanceTo same point returns 0`() {
        val point = PointEMU(100, 200)

        assertThat(point.distanceTo(point)).isWithin(0.001).of(0.0)
    }

    @Test
    fun `distanceTo ZERO from origin returns 0`() {
        assertThat(PointEMU.ZERO.distanceTo(PointEMU.ZERO)).isWithin(0.001).of(0.0)
    }

    @Test
    fun `distanceTo horizontal points`() {
        val p1 = PointEMU(0, 0)
        val p2 = PointEMU(300000, 0)

        assertThat(p1.distanceTo(p2)).isWithin(0.001).of(300000.0)
    }

    @Test
    fun `distanceTo vertical points`() {
        val p1 = PointEMU(0, 0)
        val p2 = PointEMU(0, 400000)

        assertThat(p1.distanceTo(p2)).isWithin(0.001).of(400000.0)
    }

    @Test
    fun `distanceTo diagonal points - 3-4-5 triangle`() {
        val p1 = PointEMU(0, 0)
        val p2 = PointEMU(300000, 400000)

        // sqrt(300000^2 + 400000^2) = sqrt(90000000000 + 160000000000) = 500000
        assertThat(p1.distanceTo(p2)).isWithin(0.001).of(500000.0)
    }

    @Test
    fun `distanceTo is symmetric`() {
        val p1 = PointEMU(100, 200)
        val p2 = PointEMU(400, 600)

        assertThat(p1.distanceTo(p2)).isWithin(0.001).of(p2.distanceTo(p1))
    }

    @Test
    fun `distanceTo with large EMU values`() {
        // A4 용지 크기 정도 (297mm x 210mm)
        val p1 = PointEMU(0, 0)
        val p2 = PointEMU(10692000, 7560000) // ~297mm x ~210mm in EMU

        val expected = sqrt(10692000.0 * 10692000.0 + 7560000.0 * 7560000.0)
        assertThat(p1.distanceTo(p2)).isWithin(1.0).of(expected)
    }

    // ========================================================================
    // offset() 테스트
    // ========================================================================

    @Test
    fun `offset with zero returns same coordinates`() {
        val point = PointEMU(100, 200)
        val result = point.offset(0, 0)

        assertThat(result).isEqualTo(point)
    }

    @Test
    fun `offset with positive values`() {
        val point = PointEMU(100, 200)
        val result = point.offset(50, 75)

        assertThat(result.x).isEqualTo(150)
        assertThat(result.y).isEqualTo(275)
    }

    @Test
    fun `offset with negative values`() {
        val point = PointEMU(100, 200)
        val result = point.offset(-30, -50)

        assertThat(result.x).isEqualTo(70)
        assertThat(result.y).isEqualTo(150)
    }

    @Test
    fun `offset does not mutate original point`() {
        val original = PointEMU(100, 200)
        val result = original.offset(50, 75)

        assertThat(original.x).isEqualTo(100)
        assertThat(original.y).isEqualTo(200)
        assertThat(result).isNotEqualTo(original)
    }

    @Test
    fun `offset from ZERO`() {
        val result = PointEMU.ZERO.offset(914400, 914400)

        assertThat(result.x).isEqualTo(914400)
        assertThat(result.y).isEqualTo(914400)
    }

    // ========================================================================
    // midpoint() 테스트
    // ========================================================================

    @Test
    fun `midpoint of same point returns same point`() {
        val point = PointEMU(100, 200)
        val mid = point.midpoint(point)

        assertThat(mid).isEqualTo(point)
    }

    @Test
    fun `midpoint calculation`() {
        val p1 = PointEMU(100, 200)
        val p2 = PointEMU(300, 400)
        val mid = p1.midpoint(p2)

        assertThat(mid.x).isEqualTo(200)
        assertThat(mid.y).isEqualTo(300)
    }

    @Test
    fun `midpoint is symmetric`() {
        val p1 = PointEMU(100, 200)
        val p2 = PointEMU(300, 400)

        assertThat(p1.midpoint(p2)).isEqualTo(p2.midpoint(p1))
    }

    @Test
    fun `midpoint with ZERO`() {
        val point = PointEMU(200, 400)
        val mid = PointEMU.ZERO.midpoint(point)

        assertThat(mid.x).isEqualTo(100)
        assertThat(mid.y).isEqualTo(200)
    }

    @Test
    fun `midpoint integer division truncates`() {
        // (1 + 2) / 2 = 1 (integer division)
        val p1 = PointEMU(1, 1)
        val p2 = PointEMU(2, 2)
        val mid = p1.midpoint(p2)

        assertThat(mid.x).isEqualTo(1) // (1+2)/2 = 1
        assertThat(mid.y).isEqualTo(1)
    }

    // ========================================================================
    // RectEMU 상호운용 확장 프로퍼티 테스트
    // ========================================================================

    @Test
    fun `RectEMU center returns correct PointEMU`() {
        val rect = RectEMU(100, 200, 500, 600)

        assertThat(rect.center).isEqualTo(PointEMU(300, 400))
    }

    @Test
    fun `RectEMU topLeft returns correct PointEMU`() {
        val rect = RectEMU(100, 200, 500, 600)

        assertThat(rect.topLeft).isEqualTo(PointEMU(100, 200))
    }

    @Test
    fun `RectEMU topRight returns correct PointEMU`() {
        val rect = RectEMU(100, 200, 500, 600)

        assertThat(rect.topRight).isEqualTo(PointEMU(500, 200))
    }

    @Test
    fun `RectEMU bottomLeft returns correct PointEMU`() {
        val rect = RectEMU(100, 200, 500, 600)

        assertThat(rect.bottomLeft).isEqualTo(PointEMU(100, 600))
    }

    @Test
    fun `RectEMU bottomRight returns correct PointEMU`() {
        val rect = RectEMU(100, 200, 500, 600)

        assertThat(rect.bottomRight).isEqualTo(PointEMU(500, 600))
    }

    @Test
    fun `RectEMU topCenter returns correct PointEMU`() {
        val rect = RectEMU(100, 200, 500, 600)

        assertThat(rect.topCenter).isEqualTo(PointEMU(300, 200))
    }

    @Test
    fun `RectEMU bottomCenter returns correct PointEMU`() {
        val rect = RectEMU(100, 200, 500, 600)

        assertThat(rect.bottomCenter).isEqualTo(PointEMU(300, 600))
    }

    @Test
    fun `RectEMU middleLeft returns correct PointEMU`() {
        val rect = RectEMU(100, 200, 500, 600)

        assertThat(rect.middleLeft).isEqualTo(PointEMU(100, 400))
    }

    @Test
    fun `RectEMU middleRight returns correct PointEMU`() {
        val rect = RectEMU(100, 200, 500, 600)

        assertThat(rect.middleRight).isEqualTo(PointEMU(500, 400))
    }

    @Test
    fun `RectEMU empty center is ZERO`() {
        val rect = RectEMU.empty()

        assertThat(rect.center).isEqualTo(PointEMU.ZERO)
    }
}
