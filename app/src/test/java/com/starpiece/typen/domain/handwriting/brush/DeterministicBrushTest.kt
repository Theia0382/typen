package com.starpiece.typen.domain.handwriting.brush

import com.starpiece.typen.core.document.stroke.BrushProfile
import com.starpiece.typen.core.document.stroke.PenType
import com.starpiece.typen.core.testing.BaseTest
import com.google.common.truth.Truth.assertThat
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/**
 * BrushProfile 펜별 프로필 단위 테스트
 *
 * 테스트 범위:
 * - PenType.profile 모든 PenType 프로파일 정확성 검증
 * - calculateWidth() PenType별 결과 검증 (Planning 검증표 기준)
 * - calculateWidth() 경계값 테스트 (pressure 0.0, 0.5, 1.0)
 * - calculateWidth() 에러 처리 (음수 baseWidth, pressure 범위 초과)
 * - calculateStrokeWidth() 동작 검증
 * - calculateMaxWidth() PenType별 검증
 * - 결정론성 검증 (동일 입력 100회 반복)
 * - 기존 수식 호환성 (StrokePoint.getEffectiveWidth와 동일 결과)
 */
@RunWith(RobolectricTestRunner::class)
class DeterministicBrushTest : BaseTest() {

    // ========================================
    // PenType.profile 테스트
    // ========================================

    @Test
    fun `PenType profile returns correct profile for PEN`() {
        // Act
        val profile = PenType.PEN.profile

        // Assert
        assertThat(profile).isEqualTo(
            BrushProfile(
                minWidthFactor = 1.0f,
                maxWidthFactor = 1.0f,
                widthMultiplier = 1.0f,
                alpha = 255,
                usePressure = false
            )
        )
    }

    @Test
    fun `PenType profile returns correct profile for PRESSURE_PEN`() {
        // Act
        val profile = PenType.PRESSURE_PEN.profile

        // Assert — tune 후 PRESSURE_PEN 필압 범위 조정 (0.5/1.5 → 0.2/1.0)
        assertThat(profile).isEqualTo(
            BrushProfile(
                minWidthFactor = 0.2f,
                maxWidthFactor = 1.0f,
                widthMultiplier = 1.0f,
                alpha = 255,
                usePressure = true
            )
        )
    }

    @Test
    fun `PenType profile returns correct profile for HIGHLIGHTER`() {
        // Act
        val profile = PenType.HIGHLIGHTER.profile

        // Assert
        assertThat(profile).isEqualTo(
            BrushProfile(
                minWidthFactor = 1.0f,
                maxWidthFactor = 1.0f,
                widthMultiplier = 3.0f,
                alpha = 128,
                usePressure = false
            )
        )
    }

    @Test
    fun `PenType profile returns correct profile for ERASER`() {
        // Act
        val profile = PenType.ERASER.profile

        // Assert
        assertThat(profile).isEqualTo(
            BrushProfile(
                minWidthFactor = 1.0f,
                maxWidthFactor = 1.0f,
                widthMultiplier = 1.0f,
                alpha = 255,
                usePressure = false
            )
        )
    }

    // ========================================
    // calculateWidth() - PEN 테스트
    // ========================================

    @Test
    fun `calculateWidth PEN returns fixed width regardless of pressure`() {
        // Arrange
        val profile = PenType.PEN.profile
        val baseWidth = 2.0f

        // Act & Assert - pressure 무관하게 동일한 결과
        assertThat(profile.calculateWidth(baseWidth, 0.0f))
            .isWithin(0.001f).of(2.0f)
        assertThat(profile.calculateWidth(baseWidth, 0.5f))
            .isWithin(0.001f).of(2.0f)
        assertThat(profile.calculateWidth(baseWidth, 1.0f))
            .isWithin(0.001f).of(2.0f)
    }

    // ========================================
    // calculateWidth() - PRESSURE_PEN 테스트
    // ========================================

    @Test
    fun `calculateWidth PRESSURE_PEN at pressure 0 returns minimum width`() {
        // Arrange
        val profile = PenType.PRESSURE_PEN.profile
        val baseWidth = 2.0f

        // Act
        val result = profile.calculateWidth(baseWidth, 0.0f)

        // Assert — tune: 2.0 * 0.2 * 1.0 = 0.4 (이전 0.5/1.5 → 0.2/1.0 조정)
        assertThat(result).isWithin(0.001f).of(0.4f)
    }

    @Test
    fun `calculateWidth PRESSURE_PEN at pressure 1 returns maximum width`() {
        // Arrange
        val profile = PenType.PRESSURE_PEN.profile
        val baseWidth = 2.0f

        // Act
        val result = profile.calculateWidth(baseWidth, 1.0f)

        // Assert — tune: 2.0 * 1.0 * 1.0 = 2.0
        assertThat(result).isWithin(0.001f).of(2.0f)
    }

    @Test
    fun `calculateWidth PRESSURE_PEN at pressure 0_5 returns middle width`() {
        // Arrange
        val profile = PenType.PRESSURE_PEN.profile
        val baseWidth = 2.0f

        // Act
        val result = profile.calculateWidth(baseWidth, 0.5f)

        // Assert — tune: 2.0 * (0.2 + (1.0 - 0.2) * 0.5) * 1.0 = 2.0 * 0.6 = 1.2
        assertThat(result).isWithin(0.001f).of(1.2f)
    }

    @Test
    fun `calculateWidth PRESSURE_PEN at pressure 0_7 with baseWidth 5`() {
        // Arrange — tune: baseWidth=5.0pt, pressure=0.7 → widthFactor=0.76 → 3.8pt
        val profile = PenType.PRESSURE_PEN.profile
        val baseWidth = 5.0f

        // Act
        val result = profile.calculateWidth(baseWidth, 0.7f)

        // Assert — 5.0 * (0.2 + (1.0 - 0.2) * 0.7) * 1.0 = 5.0 * 0.76 = 3.8
        assertThat(result).isWithin(0.001f).of(3.8f)
    }

    // ========================================
    // calculateWidth() - HIGHLIGHTER 테스트
    // ========================================

    @Test
    fun `calculateWidth HIGHLIGHTER returns 3x width`() {
        // Arrange
        val profile = PenType.HIGHLIGHTER.profile
        val baseWidth = 10.0f

        // Act
        val result = profile.calculateWidth(baseWidth, 0.0f)

        // Assert - 10.0 * 1.0 * 3.0 = 30.0
        assertThat(result).isWithin(0.001f).of(30.0f)
    }

    @Test
    fun `calculateWidth HIGHLIGHTER returns same width regardless of pressure`() {
        // Arrange
        val profile = PenType.HIGHLIGHTER.profile
        val baseWidth = 10.0f

        // Act & Assert
        assertThat(profile.calculateWidth(baseWidth, 0.0f))
            .isWithin(0.001f).of(30.0f)
        assertThat(profile.calculateWidth(baseWidth, 1.0f))
            .isWithin(0.001f).of(30.0f)
    }

    // ========================================
    // calculateWidth() - ERASER 테스트
    // ========================================

    @Test
    fun `calculateWidth ERASER returns fixed width`() {
        // Arrange
        val profile = PenType.ERASER.profile
        val baseWidth = 15.0f

        // Act & Assert - pressure 무관하게 동일
        assertThat(profile.calculateWidth(baseWidth, 0.0f))
            .isWithin(0.001f).of(15.0f)
        assertThat(profile.calculateWidth(baseWidth, 1.0f))
            .isWithin(0.001f).of(15.0f)
    }

    // ========================================
    // calculateWidth() - 경계값 테스트
    // ========================================

    @Test
    fun `calculateWidth with baseWidth 0 returns 0`() {
        // Arrange
        val profile = PenType.PRESSURE_PEN.profile

        // Act
        val result = profile.calculateWidth(0f, 0.5f)

        // Assert
        assertThat(result).isEqualTo(0f)
    }

    @Test(expected = IllegalArgumentException::class)
    fun `calculateWidth throws when pressure is negative`() {
        val profile = PenType.PEN.profile
        profile.calculateWidth(2.0f, -0.1f)
    }

    @Test(expected = IllegalArgumentException::class)
    fun `calculateWidth throws when pressure exceeds 1`() {
        val profile = PenType.PEN.profile
        profile.calculateWidth(2.0f, 1.1f)
    }

    @Test(expected = IllegalArgumentException::class)
    fun `calculateWidth throws when baseWidth is negative`() {
        val profile = PenType.PEN.profile
        profile.calculateWidth(-1.0f, 0.5f)
    }

    // ========================================
    // calculateStrokeWidth() 테스트
    // ========================================

    @Test
    fun `calculateStrokeWidth delegates to calculateWidth`() {
        // Arrange
        val profile = PenType.PRESSURE_PEN.profile
        val baseWidth = 2.0f
        val avgPressure = 0.6f

        // Act
        val strokeWidth = profile.calculateStrokeWidth(baseWidth, avgPressure)
        val directWidth = profile.calculateWidth(baseWidth, avgPressure)

        // Assert - 두 메서드 결과가 동일해야 함
        assertThat(strokeWidth).isEqualTo(directWidth)
    }

    // ========================================
    // calculateMaxWidth() 테스트
    // ========================================

    @Test
    fun `calculateMaxWidth PEN returns baseWidth`() {
        // Arrange
        val profile = PenType.PEN.profile

        // Act
        val result = profile.calculateMaxWidth(2.0f)

        // Assert - 2.0 * 1.0 * 1.0 = 2.0
        assertThat(result).isWithin(0.001f).of(2.0f)
    }

    @Test
    fun `calculateMaxWidth PRESSURE_PEN returns 1_5x baseWidth`() {
        // Arrange
        val profile = PenType.PRESSURE_PEN.profile

        // Act
        val result = profile.calculateMaxWidth(2.0f)

        // Assert — tune (maxWidthFactor 1.5 → 1.0): 2.0 * 1.0 * 1.0 = 2.0
        assertThat(result).isWithin(0.001f).of(2.0f)
    }

    @Test
    fun `calculateMaxWidth HIGHLIGHTER returns 3x baseWidth`() {
        // Arrange
        val profile = PenType.HIGHLIGHTER.profile

        // Act
        val result = profile.calculateMaxWidth(10.0f)

        // Assert - 10.0 * 1.0 * 3.0 = 30.0
        assertThat(result).isWithin(0.001f).of(30.0f)
    }

    @Test
    fun `calculateMaxWidth ERASER returns baseWidth`() {
        // Arrange
        val profile = PenType.ERASER.profile

        // Act
        val result = profile.calculateMaxWidth(15.0f)

        // Assert - 15.0 * 1.0 * 1.0 = 15.0
        assertThat(result).isWithin(0.001f).of(15.0f)
    }

    @Test(expected = IllegalArgumentException::class)
    fun `calculateMaxWidth throws when baseWidth is negative`() {
        val profile = PenType.PEN.profile
        profile.calculateMaxWidth(-1.0f)
    }

    // ========================================
    // 결정론성 검증
    // ========================================

    @Test
    fun `determinism verification - same input 100 times produces same output`() {
        // Arrange
        val profile = PenType.PRESSURE_PEN.profile
        val baseWidth = 3.7f
        val pressure = 0.63f

        // Act - 첫 번째 계산 결과를 기준으로 100회 반복
        val expected = profile.calculateWidth(baseWidth, pressure)

        // Assert - 100회 반복 모두 동일한 결과
        repeat(100) { iteration ->
            val result = profile.calculateWidth(baseWidth, pressure)
            assertThat(result).isEqualTo(expected)
        }
    }

    // ========================================
    // 기존 수식 호환성 검증
    // ========================================

    @Test
    fun `compatibility with current BrushProfile formula for PRESSURE_PEN`() {
        // tune 후 PRESSURE_PEN min/max: 0.2 / 1.0 (이전 0.5 / 1.5)
        // 수식: baseWidth * (minWidthFactor + (maxWidthFactor - minWidthFactor) * pressure) * widthMultiplier
        // PRESSURE_PEN: min=0.2, max=1.0, multiplier=1.0

        val profile = PenType.PRESSURE_PEN.profile
        val baseWidth = 2.0f
        val testPressures = floatArrayOf(0.0f, 0.1f, 0.25f, 0.5f, 0.75f, 0.9f, 1.0f)

        for (pressure in testPressures) {
            // 현 SSoT 수식 (BrushProfile 정의 정합)
            val minFactor = 0.2f
            val maxFactor = 1.0f
            val expectedFactor = minFactor + (maxFactor - minFactor) * pressure
            val expectedWidth = baseWidth * expectedFactor

            // BrushProfile 산출
            val actualWidth = profile.calculateWidth(baseWidth, pressure)

            assertThat(actualWidth).isWithin(0.0001f).of(expectedWidth)
        }
    }

    @Test
    fun `compatibility with legacy formula for PEN - fixed width`() {
        // 기존 PEN: baseWidth 그대로 반환
        val profile = PenType.PEN.profile
        val baseWidth = 2.0f

        val result = profile.calculateWidth(baseWidth, 0.5f)
        assertThat(result).isWithin(0.001f).of(baseWidth)
    }

    @Test
    fun `compatibility with legacy formula for HIGHLIGHTER - fixed width`() {
        // 기존 HIGHLIGHTER: baseWidth 그대로 반환 (형광펜 배율은 Renderer에서 적용했음)
        // BrushProfile: widthMultiplier=3.0f 포함
        // 이 테스트는 BrushProfile 이 형광펜 배율을 올바르게 적용하는지 확인
        val profile = PenType.HIGHLIGHTER.profile
        val baseWidth = 10.0f

        val result = profile.calculateWidth(baseWidth, 0.5f)

        // 형광펜: baseWidth * 1.0 * 3.0 = 30.0
        assertThat(result).isWithin(0.001f).of(baseWidth * 3.0f)
    }
}
