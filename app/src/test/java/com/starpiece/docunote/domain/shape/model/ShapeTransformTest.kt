package com.starpiece.docunote.domain.shape.model

import com.google.common.truth.Truth.assertThat
import com.starpiece.docunote.BaseTest
import com.starpiece.docunote.domain.layout.model.PointEMU
import org.junit.Test

/**
 * ShapeTransform 단위 테스트 (DOCUNOTE-21 Stage 11)
 *
 * 테스트 범위:
 * - apply(): 점에 Scale -> Rotate -> Translate 변환 적용
 * - combine(): 두 변환 결합 (이동 합산, 회전 합산, 스케일 곱산)
 * - IDENTITY: 항등 변환 상수
 * - isIdentity(): 항등 변환 판별
 */
class ShapeTransformTest : BaseTest() {

    // ========================================================================
    // IDENTITY 및 isIdentity() 테스트
    // ========================================================================

    @Test
    fun `IDENTITY has default values`() {
        val identity = ShapeTransform.IDENTITY

        assertThat(identity.offsetX).isEqualTo(0)
        assertThat(identity.offsetY).isEqualTo(0)
        assertThat(identity.rotation).isEqualTo(0f)
        assertThat(identity.scaleX).isEqualTo(1f)
        assertThat(identity.scaleY).isEqualTo(1f)
    }

    @Test
    fun `IDENTITY isIdentity returns true`() {
        assertThat(ShapeTransform.IDENTITY.isIdentity()).isTrue()
    }

    @Test
    fun `default constructor is identity`() {
        val transform = ShapeTransform()

        assertThat(transform.isIdentity()).isTrue()
        assertThat(transform).isEqualTo(ShapeTransform.IDENTITY)
    }

    @Test
    fun `isIdentity returns false for non-zero offsetX`() {
        val transform = ShapeTransform(offsetX = 100)

        assertThat(transform.isIdentity()).isFalse()
    }

    @Test
    fun `isIdentity returns false for non-zero offsetY`() {
        val transform = ShapeTransform(offsetY = 100)

        assertThat(transform.isIdentity()).isFalse()
    }

    @Test
    fun `isIdentity returns false for non-zero rotation`() {
        val transform = ShapeTransform(rotation = 45f)

        assertThat(transform.isIdentity()).isFalse()
    }

    @Test
    fun `isIdentity returns false for non-default scaleX`() {
        val transform = ShapeTransform(scaleX = 2f)

        assertThat(transform.isIdentity()).isFalse()
    }

    @Test
    fun `isIdentity returns false for non-default scaleY`() {
        val transform = ShapeTransform(scaleY = 0.5f)

        assertThat(transform.isIdentity()).isFalse()
    }

    // ========================================================================
    // apply() 테스트 - Translate only
    // ========================================================================

    @Test
    fun `apply IDENTITY returns same point`() {
        val point = PointEMU(100000, 200000)
        val result = ShapeTransform.IDENTITY.apply(point)

        assertThat(result).isEqualTo(point)
    }

    @Test
    fun `apply translate only moves point`() {
        val transform = ShapeTransform(offsetX = 50000, offsetY = 30000)
        val point = PointEMU(100000, 200000)

        val result = transform.apply(point)

        assertThat(result.x).isEqualTo(150000)
        assertThat(result.y).isEqualTo(230000)
    }

    @Test
    fun `apply negative translate`() {
        val transform = ShapeTransform(offsetX = -50000, offsetY = -30000)
        val point = PointEMU(100000, 200000)

        val result = transform.apply(point)

        assertThat(result.x).isEqualTo(50000)
        assertThat(result.y).isEqualTo(170000)
    }

    // ========================================================================
    // apply() 테스트 - Scale only
    // ========================================================================

    @Test
    fun `apply scale 2x from origin`() {
        val transform = ShapeTransform(scaleX = 2f, scaleY = 2f)
        val point = PointEMU(100000, 200000)

        val result = transform.apply(point)

        assertThat(result.x).isEqualTo(200000)
        assertThat(result.y).isEqualTo(400000)
    }

    @Test
    fun `apply scale 0_5x from origin`() {
        val transform = ShapeTransform(scaleX = 0.5f, scaleY = 0.5f)
        val point = PointEMU(100000, 200000)

        val result = transform.apply(point)

        assertThat(result.x).isEqualTo(50000)
        assertThat(result.y).isEqualTo(100000)
    }

    @Test
    fun `apply scale with pivot center`() {
        // 사각형 중심 (300000, 300000) 기준으로 2배 확대
        val transform = ShapeTransform(scaleX = 2f, scaleY = 2f)
        val point = PointEMU(200000, 200000)  // 중심에서 (-100000, -100000)

        val result = transform.apply(point, pivotX = 300000, pivotY = 300000)

        // Scale: (200000 - 300000) * 2 + 300000 = 100000
        assertThat(result.x).isEqualTo(100000)
        assertThat(result.y).isEqualTo(100000)
    }

    @Test
    fun `apply asymmetric scale`() {
        val transform = ShapeTransform(scaleX = 2f, scaleY = 3f)
        val point = PointEMU(100000, 100000)

        val result = transform.apply(point)

        assertThat(result.x).isEqualTo(200000)
        assertThat(result.y).isEqualTo(300000)
    }

    // ========================================================================
    // apply() 테스트 - Rotate only
    // ========================================================================

    @Test
    fun `apply 90 degree rotation from origin`() {
        val transform = ShapeTransform(rotation = 90f)
        val point = PointEMU(100000, 0)

        val result = transform.apply(point)

        // 90도 시계 방향 회전: (100000, 0) -> (0, 100000)
        // cos(90) ~ 0, sin(90) ~ 1
        // x = 100000 * cos(90) - 0 * sin(90) = 0
        // y = 100000 * sin(90) + 0 * cos(90) = 100000
        assertThat(result.x).isAtMost(1) // Int truncation 허용
        assertThat(result.y).isEqualTo(100000)
    }

    @Test
    fun `apply 0 degree rotation returns same point`() {
        val transform = ShapeTransform(rotation = 0f)
        val point = PointEMU(100000, 200000)

        val result = transform.apply(point)

        assertThat(result).isEqualTo(point)
    }

    @Test
    fun `apply 360 degree rotation returns approximately same point`() {
        val transform = ShapeTransform(rotation = 360f)
        val point = PointEMU(100000, 200000)

        val result = transform.apply(point)

        // 360도 회전은 원래 위치로 복귀 (Int 변환 시 부동소수점 오차 허용)
        assertThat(result.x).isIn(point.x - 1..point.x + 1)
        assertThat(result.y).isIn(point.y - 1..point.y + 1)
    }

    @Test
    fun `apply rotation with pivot`() {
        // (100000, 0)을 (0, 0) 기준으로 180도 회전
        val transform = ShapeTransform(rotation = 180f)
        val point = PointEMU(100000, 0)

        val result = transform.apply(point, pivotX = 0, pivotY = 0)

        // 180도 회전: (100000, 0) -> (-100000, 0) (Int 변환 시 부동소수점 오차 허용)
        assertThat(result.x).isIn(-100001..-99999)
        assertThat(result.y).isIn(-1..1)
    }

    // ========================================================================
    // apply() 테스트 - 복합 변환 (Scale + Rotate + Translate)
    // ========================================================================

    @Test
    fun `apply combined scale and translate`() {
        val transform = ShapeTransform(
            offsetX = 50000,
            offsetY = 50000,
            scaleX = 2f,
            scaleY = 2f
        )
        val point = PointEMU(100000, 100000)

        val result = transform.apply(point)

        // Scale: 100000 * 2 = 200000
        // Translate: 200000 + 50000 = 250000
        assertThat(result.x).isEqualTo(250000)
        assertThat(result.y).isEqualTo(250000)
    }

    // ========================================================================
    // combine() 테스트
    // ========================================================================

    @Test
    fun `combine with IDENTITY returns same transform`() {
        val transform = ShapeTransform(
            offsetX = 100, offsetY = 200,
            rotation = 45f,
            scaleX = 2f, scaleY = 3f
        )

        val combined = transform.combine(ShapeTransform.IDENTITY)

        assertThat(combined).isEqualTo(transform)
    }

    @Test
    fun `IDENTITY combine with any returns that transform`() {
        val transform = ShapeTransform(
            offsetX = 100, offsetY = 200,
            rotation = 45f,
            scaleX = 2f, scaleY = 3f
        )

        val combined = ShapeTransform.IDENTITY.combine(transform)

        assertThat(combined).isEqualTo(transform)
    }

    @Test
    fun `combine offsets are additive`() {
        val t1 = ShapeTransform(offsetX = 100, offsetY = 200)
        val t2 = ShapeTransform(offsetX = 300, offsetY = 400)

        val combined = t1.combine(t2)

        assertThat(combined.offsetX).isEqualTo(400)
        assertThat(combined.offsetY).isEqualTo(600)
    }

    @Test
    fun `combine rotations are additive`() {
        val t1 = ShapeTransform(rotation = 30f)
        val t2 = ShapeTransform(rotation = 60f)

        val combined = t1.combine(t2)

        assertThat(combined.rotation).isEqualTo(90f)
    }

    @Test
    fun `combine scales are multiplicative`() {
        val t1 = ShapeTransform(scaleX = 2f, scaleY = 3f)
        val t2 = ShapeTransform(scaleX = 4f, scaleY = 0.5f)

        val combined = t1.combine(t2)

        assertThat(combined.scaleX).isEqualTo(8f)
        assertThat(combined.scaleY).isEqualTo(1.5f)
    }

    @Test
    fun `combine two full transforms`() {
        val t1 = ShapeTransform(
            offsetX = 100, offsetY = 200,
            rotation = 30f,
            scaleX = 2f, scaleY = 1.5f
        )
        val t2 = ShapeTransform(
            offsetX = 50, offsetY = 75,
            rotation = 15f,
            scaleX = 0.5f, scaleY = 2f
        )

        val combined = t1.combine(t2)

        assertThat(combined.offsetX).isEqualTo(150)
        assertThat(combined.offsetY).isEqualTo(275)
        assertThat(combined.rotation).isEqualTo(45f)
        assertThat(combined.scaleX).isEqualTo(1f)
        assertThat(combined.scaleY).isEqualTo(3f)
    }

    @Test
    fun `combine with negative offset`() {
        val t1 = ShapeTransform(offsetX = 500, offsetY = 300)
        val t2 = ShapeTransform(offsetX = -200, offsetY = -100)

        val combined = t1.combine(t2)

        assertThat(combined.offsetX).isEqualTo(300)
        assertThat(combined.offsetY).isEqualTo(200)
    }

    // ========================================================================
    // data class 테스트
    // ========================================================================

    @Test
    fun `data class equality`() {
        val t1 = ShapeTransform(offsetX = 100, rotation = 45f, scaleX = 2f)
        val t2 = ShapeTransform(offsetX = 100, rotation = 45f, scaleX = 2f)

        assertThat(t1).isEqualTo(t2)
    }

    @Test
    fun `data class copy modifies specified fields only`() {
        val original = ShapeTransform(
            offsetX = 100, offsetY = 200,
            rotation = 45f,
            scaleX = 2f, scaleY = 3f
        )
        val copied = original.copy(rotation = 90f)

        assertThat(copied.offsetX).isEqualTo(100)
        assertThat(copied.offsetY).isEqualTo(200)
        assertThat(copied.rotation).isEqualTo(90f)
        assertThat(copied.scaleX).isEqualTo(2f)
        assertThat(copied.scaleY).isEqualTo(3f)
    }
}
