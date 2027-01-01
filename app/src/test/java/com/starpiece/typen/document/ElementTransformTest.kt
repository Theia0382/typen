package com.starpiece.typen.document

import com.google.common.truth.Truth.assertThat
import org.junit.Test

/**
 * ElementTransform 단위 테스트
 *
 * ShapeTransformTest에서 리네임.
 *
 * 테스트 범위:
 * - apply(): 점에 Scale -> Rotate -> Translate 변환 적용
 * - inverseApply(): apply()의 역변환
 * - combine(): 두 변환 결합 (이동 합산, 회전 합산, 스케일 곱산)
 * - IDENTITY: 항등 변환 상수
 * - isIdentity(): 항등 변환 판별
 */
class ElementTransformTest {

    // ========================================================================
    // IDENTITY 및 isIdentity() 테스트
    // ========================================================================

    @Test
    fun `IDENTITY has default values`() {
        val identity = ElementTransform.IDENTITY

        assertThat(identity.offsetX.value).isEqualTo(0)
        assertThat(identity.offsetY.value).isEqualTo(0)
        assertThat(identity.rotation).isEqualTo(0f)
        assertThat(identity.scaleX).isEqualTo(1f)
        assertThat(identity.scaleY).isEqualTo(1f)
    }

    @Test
    fun `IDENTITY isIdentity returns true`() {
        assertThat(ElementTransform.IDENTITY.isIdentity()).isTrue()
    }

    @Test
    fun `default constructor is identity`() {
        val transform = ElementTransform()

        assertThat(transform.isIdentity()).isTrue()
        assertThat(transform).isEqualTo(ElementTransform.IDENTITY)
    }

    @Test
    fun `isIdentity returns false for non-zero offsetX`() {
        val transform = ElementTransform(offsetX = Emu(100L))

        assertThat(transform.isIdentity()).isFalse()
    }

    @Test
    fun `isIdentity returns false for non-zero offsetY`() {
        val transform = ElementTransform(offsetY = Emu(100L))

        assertThat(transform.isIdentity()).isFalse()
    }

    @Test
    fun `isIdentity returns false for non-zero rotation`() {
        val transform = ElementTransform(rotation = 45f)

        assertThat(transform.isIdentity()).isFalse()
    }

    @Test
    fun `isIdentity returns false for non-default scaleX`() {
        val transform = ElementTransform(scaleX = 2f)

        assertThat(transform.isIdentity()).isFalse()
    }

    @Test
    fun `isIdentity returns false for non-default scaleY`() {
        val transform = ElementTransform(scaleY = 0.5f)

        assertThat(transform.isIdentity()).isFalse()
    }

    // ========================================================================
    // apply() 테스트 - Translate only
    // ========================================================================

    @Test
    fun `apply IDENTITY returns same point`() {
        val point = PointEMU(Emu(100000), Emu(200000))
        val result = ElementTransform.IDENTITY.apply(point, pivotX = Emu(0L), pivotY = Emu(0L))

        assertThat(result).isEqualTo(point)
    }

    @Test
    fun `apply translate only moves point`() {
        val transform = ElementTransform(offsetX = Emu(50000L), offsetY = Emu(30000L))
        val point = PointEMU(Emu(100000), Emu(200000))

        val result = transform.apply(point, pivotX = Emu(0L), pivotY = Emu(0L))

        assertThat(result.x).isEqualTo(Emu(150000))
        assertThat(result.y).isEqualTo(Emu(230000))
    }

    @Test
    fun `apply negative translate`() {
        val transform = ElementTransform(offsetX = Emu(-50000L), offsetY = Emu(-30000L))
        val point = PointEMU(Emu(100000), Emu(200000))

        val result = transform.apply(point, pivotX = Emu(0L), pivotY = Emu(0L))

        assertThat(result.x).isEqualTo(Emu(50000))
        assertThat(result.y).isEqualTo(Emu(170000))
    }

    // ========================================================================
    // apply() 테스트 - Scale only
    // ========================================================================

    @Test
    fun `apply scale 2x from origin`() {
        val transform = ElementTransform(scaleX = 2f, scaleY = 2f)
        val point = PointEMU(Emu(100000), Emu(200000))

        val result = transform.apply(point, pivotX = Emu(0L), pivotY = Emu(0L))

        assertThat(result.x).isEqualTo(Emu(200000))
        assertThat(result.y).isEqualTo(Emu(400000))
    }

    @Test
    fun `apply scale 0_5x from origin`() {
        val transform = ElementTransform(scaleX = 0.5f, scaleY = 0.5f)
        val point = PointEMU(Emu(100000), Emu(200000))

        val result = transform.apply(point, pivotX = Emu(0L), pivotY = Emu(0L))

        assertThat(result.x).isEqualTo(Emu(50000))
        assertThat(result.y).isEqualTo(Emu(100000))
    }

    @Test
    fun `apply scale with pivot center`() {
        // 사각형 중심 (300000, 300000) 기준으로 2배 확대
        val transform = ElementTransform(scaleX = 2f, scaleY = 2f)
        val point = PointEMU(Emu(200000), Emu(200000))  // 중심에서 (-100000, -100000)

        val result = transform.apply(point, pivotX = Emu(300000L), pivotY = Emu(300000L))

        // Scale: (200000 - 300000) * 2 + 300000 = 100000
        assertThat(result.x).isEqualTo(Emu(100000))
        assertThat(result.y).isEqualTo(Emu(100000))
    }

    @Test
    fun `apply asymmetric scale`() {
        val transform = ElementTransform(scaleX = 2f, scaleY = 3f)
        val point = PointEMU(Emu(100000), Emu(100000))

        val result = transform.apply(point, pivotX = Emu(0L), pivotY = Emu(0L))

        assertThat(result.x).isEqualTo(Emu(200000))
        assertThat(result.y).isEqualTo(Emu(300000))
    }

    // ========================================================================
    // apply() 테스트 - Rotate only
    // ========================================================================

    @Test
    fun `apply 90 degree rotation from origin`() {
        val transform = ElementTransform(rotation = 90f)
        val point = PointEMU(Emu(100000), Emu(0))

        val result = transform.apply(point, pivotX = Emu(0L), pivotY = Emu(0L))

        // 90도 시계 방향 회전: (100000, 0) -> (0, 100000)
        // cos(90) ~ 0, sin(90) ~ 1
        // x = 100000 * cos(90) - 0 * sin(90) = 0
        // y = 100000 * sin(90) + 0 * cos(90) = 100000
        assertThat(result.x.value).isAtMost(1) // Int truncation 허용
        assertThat(result.y).isEqualTo(Emu(100000))
    }

    @Test
    fun `apply 0 degree rotation returns same point`() {
        val transform = ElementTransform(rotation = 0f)
        val point = PointEMU(Emu(100000), Emu(200000))

        val result = transform.apply(point, pivotX = Emu(0L), pivotY = Emu(0L))

        assertThat(result).isEqualTo(point)
    }

    @Test
    fun `apply 360 degree rotation returns approximately same point`() {
        val transform = ElementTransform(rotation = 360f)
        val point = PointEMU(Emu(100000), Emu(200000))

        val result = transform.apply(point, pivotX = Emu(0L), pivotY = Emu(0L))

        // 360도 회전은 원래 위치로 복귀 (Int 변환 시 부동소수점 오차 허용)
        assertThat(result.x.value).isIn(point.x.value - 1..point.x.value + 1)
        assertThat(result.y.value).isIn(point.y.value - 1..point.y.value + 1)
    }

    @Test
    fun `apply rotation with pivot`() {
        // (100000, 0)을 (0, 0) 기준으로 180도 회전
        val transform = ElementTransform(rotation = 180f)
        val point = PointEMU(Emu(100000), Emu(0))

        val result = transform.apply(point, pivotX = Emu(0L), pivotY = Emu(0L))

        // 180도 회전: (100000, 0) -> (-100000, 0) (Int 변환 시 부동소수점 오차 허용)
        assertThat(result.x.value).isIn(-100001..-99999)
        assertThat(result.y.value).isIn(-1..1)
    }

    // ========================================================================
    // apply() 테스트 - 복합 변환 (Scale + Rotate + Translate)
    // ========================================================================

    @Test
    fun `apply combined scale and translate`() {
        val transform = ElementTransform(
            offsetX = Emu(50000L),
            offsetY = Emu(50000L),
            scaleX = 2f,
            scaleY = 2f
        )
        val point = PointEMU(Emu(100000), Emu(100000))

        val result = transform.apply(point, pivotX = Emu(0L), pivotY = Emu(0L))

        // Scale: 100000 * 2 = 200000
        // Translate: 200000 + 50000 = 250000
        assertThat(result.x).isEqualTo(Emu(250000))
        assertThat(result.y).isEqualTo(Emu(250000))
    }

    // ========================================================================
    // inverseApply() 테스트
    // ========================================================================

    @Test
    fun `inverseApply IDENTITY returns same point`() {
        val point = PointEMU(Emu(100000), Emu(200000))
        val result = ElementTransform.IDENTITY.inverseApply(point, pivotX = Emu(0L), pivotY = Emu(0L))

        assertThat(result).isEqualTo(point)
    }

    @Test
    fun `inverseApply undoes translate`() {
        val transform = ElementTransform(offsetX = Emu(50000L), offsetY = Emu(30000L))
        val point = PointEMU(Emu(150000), Emu(230000))

        val result = transform.inverseApply(point, pivotX = Emu(0L), pivotY = Emu(0L))

        assertThat(result.x).isEqualTo(Emu(100000))
        assertThat(result.y).isEqualTo(Emu(200000))
    }

    @Test
    fun `inverseApply undoes scale with pivot`() {
        val transform = ElementTransform(scaleX = 2f, scaleY = 2f)
        // pivotX/Y 는 Long (EMU 좌표).
        val pivotX = 300000L
        val pivotY = 300000L

        // apply: (200000 - 300000) * 2 + 300000 = 100000
        val original = PointEMU(Emu(200000), Emu(200000))
        val applied = transform.apply(original, Emu(pivotX), Emu(pivotY))
        assertThat(applied.x).isEqualTo(Emu(100000))

        // inverseApply should recover original
        val recovered = transform.inverseApply(applied, Emu(pivotX), Emu(pivotY))
        assertThat(recovered.x.value).isIn(original.x.value - 1..original.x.value + 1)
        assertThat(recovered.y.value).isIn(original.y.value - 1..original.y.value + 1)
    }

    @Test
    fun `inverseApply undoes rotation with pivot`() {
        val transform = ElementTransform(rotation = 90f)
        val pivotX = 0L
        val pivotY = 0L

        val original = PointEMU(Emu(100000), Emu(0))
        val applied = transform.apply(original, Emu(pivotX), Emu(pivotY))
        // 90도 회전: (100000, 0) -> (~0, 100000)

        val recovered = transform.inverseApply(applied, Emu(pivotX), Emu(pivotY))
        assertThat(recovered.x.value).isIn(original.x.value - 1..original.x.value + 1)
        assertThat(recovered.y.value).isIn(original.y.value - 1..original.y.value + 1)
    }

    @Test
    fun `inverseApply undoes combined transform`() {
        val transform = ElementTransform(
            offsetX = Emu(50000L), offsetY = Emu(30000L),
            rotation = 45f,
            scaleX = 2f, scaleY = 1.5f
        )
        val pivotX = 250000L
        val pivotY = 250000L
        val original = PointEMU(Emu(200000), Emu(300000))

        val applied = transform.apply(original, Emu(pivotX), Emu(pivotY))
        val recovered = transform.inverseApply(applied, Emu(pivotX), Emu(pivotY))

        // Long 산술 + 부동소수점 오차 허용 (최대 2 EMU)
        assertThat(recovered.x.value).isIn(original.x.value - 2..original.x.value + 2)
        assertThat(recovered.y.value).isIn(original.y.value - 2..original.y.value + 2)
    }

    // ========================================================================
    // combine() 테스트
    // ========================================================================

    @Test
    fun `combine with IDENTITY returns same transform`() {
        val transform = ElementTransform(
            offsetX = Emu(100L), offsetY = Emu(200L),
            rotation = 45f,
            scaleX = 2f, scaleY = 3f
        )

        val combined = transform.combine(ElementTransform.IDENTITY)

        assertThat(combined).isEqualTo(transform)
    }

    @Test
    fun `IDENTITY combine with any returns that transform`() {
        val transform = ElementTransform(
            offsetX = Emu(100L), offsetY = Emu(200L),
            rotation = 45f,
            scaleX = 2f, scaleY = 3f
        )

        val combined = ElementTransform.IDENTITY.combine(transform)

        assertThat(combined).isEqualTo(transform)
    }

    @Test
    fun `combine offsets are additive`() {
        val t1 = ElementTransform(offsetX = Emu(100L), offsetY = Emu(200L))
        val t2 = ElementTransform(offsetX = Emu(300L), offsetY = Emu(400L))

        val combined = t1.combine(t2)

        assertThat(combined.offsetX.value).isEqualTo(400L)
        assertThat(combined.offsetY.value).isEqualTo(600L)
    }

    @Test
    fun `combine rotations are additive`() {
        val t1 = ElementTransform(rotation = 30f)
        val t2 = ElementTransform(rotation = 60f)

        val combined = t1.combine(t2)

        assertThat(combined.rotation).isEqualTo(90f)
    }

    @Test
    fun `combine scales are multiplicative`() {
        val t1 = ElementTransform(scaleX = 2f, scaleY = 3f)
        val t2 = ElementTransform(scaleX = 4f, scaleY = 0.5f)

        val combined = t1.combine(t2)

        assertThat(combined.scaleX).isEqualTo(8f)
        assertThat(combined.scaleY).isEqualTo(1.5f)
    }

    @Test
    fun `combine two full transforms`() {
        val t1 = ElementTransform(
            offsetX = Emu(100L), offsetY = Emu(200L),
            rotation = 30f,
            scaleX = 2f, scaleY = 1.5f
        )
        val t2 = ElementTransform(
            offsetX = Emu(50L), offsetY = Emu(75L),
            rotation = 15f,
            scaleX = 0.5f, scaleY = 2f
        )

        val combined = t1.combine(t2)

        assertThat(combined.offsetX.value).isEqualTo(150L)
        assertThat(combined.offsetY.value).isEqualTo(275L)
        assertThat(combined.rotation).isEqualTo(45f)
        assertThat(combined.scaleX).isEqualTo(1f)
        assertThat(combined.scaleY).isEqualTo(3f)
    }

    @Test
    fun `combine with negative offset`() {
        val t1 = ElementTransform(offsetX = Emu(500L), offsetY = Emu(300L))
        val t2 = ElementTransform(offsetX = Emu(-200L), offsetY = Emu(-100L))

        val combined = t1.combine(t2)

        assertThat(combined.offsetX.value).isEqualTo(300L)
        assertThat(combined.offsetY.value).isEqualTo(200L)
    }

    // ========================================================================
    // data class 테스트
    // ========================================================================

    @Test
    fun `data class equality`() {
        val t1 = ElementTransform(offsetX = Emu(100L), rotation = 45f, scaleX = 2f)
        val t2 = ElementTransform(offsetX = Emu(100L), rotation = 45f, scaleX = 2f)

        assertThat(t1).isEqualTo(t2)
    }

    @Test
    fun `data class copy modifies specified fields only`() {
        val original = ElementTransform(
            offsetX = Emu(100L), offsetY = Emu(200L),
            rotation = 45f,
            scaleX = 2f, scaleY = 3f
        )
        val copied = original.copy(rotation = 90f)

        assertThat(copied.offsetX.value).isEqualTo(100L)
        assertThat(copied.offsetY.value).isEqualTo(200L)
        assertThat(copied.rotation).isEqualTo(90f)
        assertThat(copied.scaleX).isEqualTo(2f)
        assertThat(copied.scaleY).isEqualTo(3f)
    }

    // ========================================================================
    // TC-D2-axes — inverseApplyWithBounds 4-축 (identity / move / rotate / scale)
    //
    // hitTestOverlay 의 transform-aware 역변환이 의존하는 산식. bounds 중심을 pivot 으로
    // 사용하며, 변환된 점을 원본 geometry 공간으로 환원함을 4 축 각각에서 단정한다.
    // 각 케이스는 apply(point, bounds 중심) 의 정확한 역(inverse) 임을 round-trip 으로 확인.
    // ========================================================================

    /** bounds = (100000, 100000) ~ (300000, 300000) → 중심 (200000, 200000) */
    private fun centeredBounds(): RectEMU =
        RectEMU(left = Emu(100000L), top = Emu(100000L), right = Emu(300000L), bottom = Emu(300000L))

    @Test
    fun `inverseApplyWithBounds identity returns same point (raw contains 동치)`() {
        val bounds = centeredBounds()
        val point = PointEMU(Emu(150000), Emu(250000))

        val result = ElementTransform.IDENTITY.inverseApplyWithBounds(point, bounds)

        // isIdentity() → point 그대로 반환 (회귀 0, R1)
        assertThat(result).isEqualTo(point)
    }

    @Test
    fun `inverseApplyWithBounds move axis undoes translate`() {
        val bounds = centeredBounds()
        val transform = ElementTransform(offsetX = Emu(40000L), offsetY = Emu(25000L))
        // 가시 위치 = bounds 안 점에 translate 적용된 좌표
        val original = PointEMU(Emu(150000), Emu(250000))
        val applied = transform.apply(original, bounds.centerX, bounds.centerY)

        val recovered = transform.inverseApplyWithBounds(applied, bounds)

        // move 축 단독 — translate 역으로 원본 환원
        assertThat(recovered.x.value).isIn(original.x.value - 1..original.x.value + 1)
        assertThat(recovered.y.value).isIn(original.y.value - 1..original.y.value + 1)
    }

    @Test
    fun `inverseApplyWithBounds rotate axis undoes rotation about bounds center`() {
        val bounds = centeredBounds()
        val transform = ElementTransform(rotation = 90f)
        val original = PointEMU(Emu(150000), Emu(250000))
        val applied = transform.apply(original, bounds.centerX, bounds.centerY)

        val recovered = transform.inverseApplyWithBounds(applied, bounds)

        // rotate 축 단독 — bounds 중심 기준 역회전으로 원본 환원
        assertThat(recovered.x.value).isIn(original.x.value - 1..original.x.value + 1)
        assertThat(recovered.y.value).isIn(original.y.value - 1..original.y.value + 1)
    }

    @Test
    fun `inverseApplyWithBounds scale axis undoes scale about bounds center`() {
        val bounds = centeredBounds()
        val transform = ElementTransform(scaleX = 2f, scaleY = 0.5f)
        val original = PointEMU(Emu(150000), Emu(280000))
        val applied = transform.apply(original, bounds.centerX, bounds.centerY)

        val recovered = transform.inverseApplyWithBounds(applied, bounds)

        // scale 축 단독 (비대칭) — bounds 중심 기준 역수 스케일로 원본 환원
        assertThat(recovered.x.value).isIn(original.x.value - 1..original.x.value + 1)
        assertThat(recovered.y.value).isIn(original.y.value - 1..original.y.value + 1)
    }

    // ========================================================================
    // inverseRotateDelta() — 화면 delta 를 회전만 역적용해 로컬 delta 로 되돌림 (SSoT primitive)
    //
    // image/shape resize 가 공유하는 회전-역변환 delta. 각도 −rotation, scale·offset 무관.
    // rotation 90° → (dx,dy) ↦ (dy, −dx) 을 독립 손계산 리터럴로 봉인한다.
    // ========================================================================

    @Test
    fun `inverseRotateDelta rotation 0 returns delta unchanged`() {
        // rotation 0 → 원본 delta 그대로.
        val result = ElementTransform.IDENTITY.inverseRotateDelta(Emu(100000), Emu(200000))

        assertThat(result.x).isEqualTo(Emu(100000L))
        assertThat(result.y).isEqualTo(Emu(200000L))
    }

    @Test
    fun `inverseRotateDelta rotation 90deg maps dx dy to dy minus-dx`() {
        // 각도 −90°: (dx,dy) ↦ (dy, −dx). (100000,0) → (0,−100000).
        val transform = ElementTransform(rotation = 90f)
        val result = transform.inverseRotateDelta(Emu(100000), Emu(0))

        assertThat(result.x.value).isIn(-1L..1L)
        assertThat(result.y.value).isIn(-100001L..-99999L)
    }

    @Test
    fun `inverseRotateDelta rotation 90deg second axis`() {
        // (0,100000) → (100000, 0).
        val transform = ElementTransform(rotation = 90f)
        val result = transform.inverseRotateDelta(Emu(0), Emu(100000))

        assertThat(result.x.value).isIn(99999L..100001L)
        assertThat(result.y.value).isIn(-1L..1L)
    }

    @Test
    fun `inverseRotateDelta ignores scale (rotation-only)`() {
        // scale 2 를 포함해도 회전만 역적용 — rotation 90 결과가 scale 무관 동일((0,−100000)).
        val transform = ElementTransform(rotation = 90f, scaleX = 2f, scaleY = 2f)
        val result = transform.inverseRotateDelta(Emu(100000), Emu(0))

        assertThat(result.x.value).isIn(-1L..1L)
        assertThat(result.y.value).isIn(-100001L..-99999L)
    }

    // ========================================================================
    // linearDelta() — 중심-이동 보상 병진 (M − I)·v (SSoT primitive)
    //
    // 반환은 보상량 (M − I)·v (선형 이미지 M·v 가 아님, M = R_θ · S). 이미지 resize·crop·Shape
    // resize 회전보정이 공유하는 산식이므로, 부호/기저/순서 규약을 독립 손계산 리터럴로 봉인한다.
    // ========================================================================

    @Test
    fun `linearDelta identity transform returns zero`() {
        // M = I → (I − I)·v = 0.
        val result = ElementTransform.IDENTITY.linearDelta(PointEMU(Emu(100000), Emu(200000)))

        assertThat(result.x).isEqualTo(Emu(0L))
        assertThat(result.y).isEqualTo(Emu(0L))
    }

    @Test
    fun `linearDelta zero vector returns zero`() {
        // v = 0 → (M − I)·0 = 0 (임의 변환).
        val transform = ElementTransform(rotation = 45f, scaleX = 2f, scaleY = 3f)
        val result = transform.linearDelta(PointEMU(Emu(0), Emu(0)))

        assertThat(result.x).isEqualTo(Emu(0L))
        assertThat(result.y).isEqualTo(Emu(0L))
    }

    @Test
    fun `linearDelta scale only asymmetric equals (s-1) v`() {
        // M = S(2,3), rot 0 → (M − I)·v = ((2−1)vx, (3−1)vy) = (vx, 2vy).
        val transform = ElementTransform(scaleX = 2f, scaleY = 3f)
        val result = transform.linearDelta(PointEMU(Emu(100000), Emu(100000)))

        assertThat(result.x.value).isIn(99999L..100001L)   // (2−1)·100000 = 100000
        assertThat(result.y.value).isIn(199999L..200001L)   // (3−1)·100000 = 200000
    }

    @Test
    fun `linearDelta rotation only 90deg`() {
        // M = R(90), scale 1. v=(100000,0) → M·v=(0,100000) → (M−I)·v=(−100000,100000).
        val transform = ElementTransform(rotation = 90f)
        val result = transform.linearDelta(PointEMU(Emu(100000), Emu(0)))

        assertThat(result.x.value).isIn(-100001L..-99999L)
        assertThat(result.y.value).isIn(99999L..100001L)
    }

    @Test
    fun `linearDelta combined scale and rotation (R7)`() {
        // M = R(90)·S(2,2). v=(100000,0): S→(200000,0), R(90)→(0,200000) → (M−I)·v=(−100000,200000).
        val transform = ElementTransform(rotation = 90f, scaleX = 2f, scaleY = 2f)
        val result = transform.linearDelta(PointEMU(Emu(100000), Emu(0)))

        assertThat(result.x.value).isIn(-100001L..-99999L)
        assertThat(result.y.value).isIn(199999L..200001L)
    }

    @Test
    fun `linearDelta returns compensation not linear image M v (sign convention)`() {
        // (M − I)·v = M·v − v — 반환이 선형 이미지 M·v 가 아니라 보상량임을 명시 봉인.
        // scale 2, rot 0: M·v = (200000, 200000), (M−I)·v = (100000, 100000).
        val transform = ElementTransform(scaleX = 2f, scaleY = 2f)
        val v = PointEMU(Emu(100000), Emu(100000))
        val delta = transform.linearDelta(v)

        // 보상량 = (M−I)·v (M·v 인 (200000,200000) 이 아님).
        assertThat(delta.x.value).isIn(99999L..100001L)
        assertThat(delta.y.value).isIn(99999L..100001L)
        // (M−I)·v + v == M·v.
        assertThat((delta.x + v.x).value).isIn(199999L..200001L)
        assertThat((delta.y + v.y).value).isIn(199999L..200001L)
    }

    @Test
    fun `linearDelta negative vector`() {
        // M = R(90). v=(−100000,0): R(90)→(0,−100000) → (M−I)·v=(100000,−100000).
        val transform = ElementTransform(rotation = 90f)
        val result = transform.linearDelta(PointEMU(Emu(-100000), Emu(0)))

        assertThat(result.x.value).isIn(99999L..100001L)
        assertThat(result.y.value).isIn(-100001L..-99999L)
    }

    // ========================================================================
    // compensatedForCenterShift() — 중심-이동 보상이 offset 에 baking 된 변환 (SSoT orchestration)
    //
    // image resize 회전보정 · crop rect 중심 이동 baking · shape resize 회전보정이 공유하는 단일
    // 경로. 보상 병진 (M − I)·(newCenter − oldCenter) 를 offset 에 가산하고, 보상 0 이면 this 반환.
    // ========================================================================

    @Test
    fun `compensatedForCenterShift identity transform returns this (no offset change)`() {
        // M = I → 보상 0 → offset 무변.
        val transform = ElementTransform(offsetX = Emu(500L), offsetY = Emu(300L))
        val result = transform.compensatedForCenterShift(PointEMU(Emu(0), Emu(0)), PointEMU(Emu(1000), Emu(1000)))

        assertThat(result).isEqualTo(transform)
    }

    @Test
    fun `compensatedForCenterShift no center shift returns this`() {
        // oldCenter == newCenter → 중심차 0 → 보상 0 → offset 무변.
        val transform = ElementTransform(offsetX = Emu(500L), scaleX = 2f, scaleY = 2f, rotation = 30f)
        val result = transform.compensatedForCenterShift(PointEMU(Emu(700), Emu(700)), PointEMU(Emu(700), Emu(700)))

        assertThat(result).isEqualTo(transform)
    }

    @Test
    fun `compensatedForCenterShift scale bakes (s-1) shift into offset preserving other fields`() {
        // scale 2, 중심차 (1000,0) → 보상 ((2−1)·1000, 0) = (1000,0) → offset += (1000,0).
        val transform = ElementTransform(offsetX = Emu(500L), offsetY = Emu(0L), scaleX = 2f, scaleY = 2f)
        val result = transform.compensatedForCenterShift(PointEMU(Emu(0), Emu(0)), PointEMU(Emu(1000), Emu(0)))

        assertThat(result.offsetX.value).isIn(1499L..1501L)   // 500 + 1000
        assertThat(result.offsetY.value).isIn(-1L..1L)
        // 선형부·회전은 보존 (offset 만 baking).
        assertThat(result.scaleX).isEqualTo(2f)
        assertThat(result.scaleY).isEqualTo(2f)
        assertThat(result.rotation).isEqualTo(0f)
    }

    @Test
    fun `compensatedForCenterShift rotation bakes (M-I) shift into offset preserving rotation`() {
        // rot 90, 중심차 (0,1000): (M−I)·v = (−1000,−1000) → offset += (−1000,−1000). 회전 보존.
        val transform = ElementTransform(offsetX = Emu(0L), offsetY = Emu(0L), rotation = 90f)
        val result = transform.compensatedForCenterShift(PointEMU(Emu(0), Emu(0)), PointEMU(Emu(0), Emu(1000)))

        assertThat(result.offsetX.value).isIn(-1001L..-999L)
        assertThat(result.offsetY.value).isIn(-1001L..-999L)
        assertThat(result.rotation).isEqualTo(90f)
    }

    @Test
    fun `linear — 선형부만 적용 (scale 뒤 회전, offset 무관)`() {
        val transform = ElementTransform(offsetX = Emu(999), offsetY = Emu(-999), rotation = 90f, scaleX = 2f, scaleY = 3f)

        val v = transform.linear(com.starpiece.typen.document.Vec2(10.0, 0.0))

        // (10, 0) → scale (20, 0) → 90° (0, 20).
        assertThat(v.x).isWithin(1e-9).of(0.0)
        assertThat(v.y).isWithin(1e-9).of(20.0)
    }
}
