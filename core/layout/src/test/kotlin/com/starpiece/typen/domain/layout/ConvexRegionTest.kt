package com.starpiece.typen.domain.layout

import com.starpiece.typen.core.document.geometry.Vec2
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * [ConvexRegion] 반평면 교집합 · 가장 가까운 점 단위 테스트 — 순수 JVM.
 *
 * 기대값은 손계산 리터럴이다. 상자 `0 ≤ x ≤ 10, 0 ≤ y ≤ 5` 를 기본 fixture 로 쓴다.
 */
class ConvexRegionTest {

    private val box = ConvexRegion(
        listOf(
            HalfPlane(1.0, 0.0, 10.0),   // x ≤ 10
            HalfPlane(-1.0, 0.0, 0.0),   // x ≥ 0
            HalfPlane(0.0, 1.0, 5.0),    // y ≤ 5
            HalfPlane(0.0, -1.0, 0.0)    // y ≥ 0
        )
    )

    /**
     * 좌표 허용 오차 1e-6 — 교점은 넉넉한 시작 상자([ConvexRegion.BOX_HALF_EXTENT])를 거쳐 보간되어 경계를 따라
     * 1e-7 수준의 부동소수 오차가 남는다. 소비자(crop 산식)는 결과를 정수 EMU 로 반올림하므로 1 EMU 보다 훨씬 작은 오차다.
     */
    private fun assertVec(expected: Vec2, actual: Vec2?) {
        actual!!
        assertEquals("x", expected.x, actual.x, 1e-6)
        assertEquals("y", expected.y, actual.y, 1e-6)
    }

    @Test
    fun `안의 점은 그대로`() {
        assertTrue(box.contains(Vec2(3.0, 4.0)))
        assertVec(Vec2(3.0, 4.0), box.nearestPoint(Vec2(3.0, 4.0)))
    }

    @Test
    fun `경계 위의 점은 안이다`() {
        assertTrue(box.contains(Vec2(10.0, 5.0)))
    }

    @Test
    fun `한 축만 넘친 점은 그 축만 경계로 — 다른 축은 따라간다`() {
        assertFalse(box.contains(Vec2(15.0, 3.0)))
        assertVec(Vec2(10.0, 3.0), box.nearestPoint(Vec2(15.0, 3.0)))
    }

    @Test
    fun `두 축 다 넘친 점은 모서리`() {
        assertVec(Vec2(10.0, 5.0), box.nearestPoint(Vec2(20.0, 20.0)))
    }

    @Test
    fun `기운 변에서는 법선 방향으로 투영된다`() {
        // x + y ≤ 4 (기운 변) ∩ x ≥ 0 ∩ y ≥ 0. 점 (5, 1) → 변 위 가장 가까운 점 (4, 0) 쪽 투영 (3.5 − … ) 계산:
        // (5,1) 에서 x + y = 4 로의 수선 발 = (5,1) − ((5+1−4)/2)·(1,1) = (4, 0).
        val triangle = ConvexRegion(
            listOf(HalfPlane(1.0, 1.0, 4.0), HalfPlane(-1.0, 0.0, 0.0), HalfPlane(0.0, -1.0, 0.0))
        )

        assertVec(Vec2(4.0, 0.0), triangle.nearestPoint(Vec2(5.0, 1.0)))
        // (3, 3) → 수선 발 (2, 2).
        assertVec(Vec2(2.0, 2.0), triangle.nearestPoint(Vec2(3.0, 3.0)))
    }

    @Test
    fun `등식 둘로 만든 선분 영역도 비지 않는다`() {
        // y = 0 (y ≤ 0 ∩ y ≥ 0) ∩ 0 ≤ x ≤ 10 — 선분. 점 (12, 7) → (10, 0).
        val segment = ConvexRegion(
            listOf(
                HalfPlane(0.0, 1.0, 0.0), HalfPlane(0.0, -1.0, 0.0),
                HalfPlane(1.0, 0.0, 10.0), HalfPlane(-1.0, 0.0, 0.0)
            )
        )

        assertVec(Vec2(10.0, 0.0), segment.nearestPoint(Vec2(12.0, 7.0)))
        assertVec(Vec2(4.0, 0.0), segment.nearestPoint(Vec2(4.0, -3.0)))
    }

    @Test
    fun `서로 어긋난 반평면이면 비고 null`() {
        val empty = ConvexRegion(listOf(HalfPlane(1.0, 0.0, 1.0), HalfPlane(-1.0, 0.0, -2.0))) // x ≤ 1 ∩ x ≥ 2

        assertNull(empty.nearestPoint(Vec2(0.0, 0.0)))
        assertFalse(empty.contains(Vec2(1.5, 0.0)))
    }

    @Test
    fun `계수가 둘 다 0 인 반평면은 상수 판정 — 거짓이면 빈다`() {
        val alwaysTrue = box.intersect(ConvexRegion(listOf(HalfPlane(0.0, 0.0, 0.3))))
        val alwaysFalse = box.intersect(ConvexRegion(listOf(HalfPlane(0.0, 0.0, -0.3))))

        assertVec(Vec2(10.0, 3.0), alwaysTrue.nearestPoint(Vec2(15.0, 3.0)))
        assertNull(alwaysFalse.nearestPoint(Vec2(15.0, 3.0)))
    }

    @Test
    fun `계수 크기가 달라도 거리는 정규화한 법선 기준`() {
        // x ≤ 10 을 계수 1e-7 배로 적은 반평면 — 같은 경계.
        val scaled = ConvexRegion(listOf(HalfPlane(1e-7, 0.0, 1e-6)))

        assertVec(Vec2(10.0, 3.0), scaled.nearestPoint(Vec2(15.0, 3.0)))
    }

    @Test
    fun `거의 나란한 두 반평면의 좁은 쐐기에서도 안의 점을 찾는다`() {
        // y ≤ 1e-6·x 와 y ≥ −1e-6·x (x ≤ 100) — x 축을 따라 좁은 쐐기. 점 (50, 10) → (≈50, ≈5e-5).
        val wedge = ConvexRegion(
            listOf(HalfPlane(-1e-6, 1.0, 0.0), HalfPlane(-1e-6, -1.0, 0.0), HalfPlane(1.0, 0.0, 100.0))
        )

        val p = wedge.nearestPoint(Vec2(50.0, 10.0))!!
        assertEquals(50.0, p.x, 1e-3)
        assertEquals(5e-5, p.y, 1e-6)
    }

    @Test
    fun `같은 입력이면 같은 결과`() {
        val a = box.nearestPoint(Vec2(-7.0, 9.0))
        val b = box.nearestPoint(Vec2(-7.0, 9.0))

        assertEquals(a, b)
        assertVec(Vec2(0.0, 5.0), a)
    }
}
