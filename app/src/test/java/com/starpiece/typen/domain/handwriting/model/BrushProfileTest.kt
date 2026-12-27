package com.starpiece.typen.domain.handwriting.model

import com.starpiece.typen.core.document.stroke.BrushProfile
import com.starpiece.typen.core.testing.BaseTest
import com.google.common.truth.Truth.assertThat
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/**
 * BrushProfile 단위 테스트
 *
 * 테스트 범위:
 * - 유효한 값으로 생성 성공
 * - init 블록 Validation 규칙 검증
 * - data class equals/hashCode 검증
 * - copy() 메서드 동작 검증
 */
@RunWith(RobolectricTestRunner::class)
class BrushProfileTest : BaseTest() {

    // ========================================
    // 유효한 값으로 생성 성공
    // ========================================

    @Test
    fun `BrushProfile creation with valid values succeeds`() {
        // Act
        val profile = BrushProfile(
            minWidthFactor = 0.5f,
            maxWidthFactor = 1.5f,
            widthMultiplier = 1.0f,
            alpha = 255,
            usePressure = true
        )

        // Assert
        assertThat(profile.minWidthFactor).isEqualTo(0.5f)
        assertThat(profile.maxWidthFactor).isEqualTo(1.5f)
        assertThat(profile.widthMultiplier).isEqualTo(1.0f)
        assertThat(profile.alpha).isEqualTo(255)
        assertThat(profile.usePressure).isTrue()
    }

    @Test
    fun `BrushProfile creation with boundary alpha values succeeds`() {
        // Act - alpha = 0 (완전 투명)
        val transparentProfile = BrushProfile(
            minWidthFactor = 1.0f,
            maxWidthFactor = 1.0f,
            widthMultiplier = 1.0f,
            alpha = 0,
            usePressure = false
        )

        // Act - alpha = 255 (완전 불투명)
        val opaqueProfile = BrushProfile(
            minWidthFactor = 1.0f,
            maxWidthFactor = 1.0f,
            widthMultiplier = 1.0f,
            alpha = 255,
            usePressure = false
        )

        // Assert
        assertThat(transparentProfile.alpha).isEqualTo(0)
        assertThat(opaqueProfile.alpha).isEqualTo(255)
    }

    @Test
    fun `BrushProfile creation with equal min and max width factors succeeds`() {
        // Act
        val profile = BrushProfile(
            minWidthFactor = 1.0f,
            maxWidthFactor = 1.0f,
            widthMultiplier = 1.0f,
            alpha = 255,
            usePressure = false
        )

        // Assert
        assertThat(profile.minWidthFactor).isEqualTo(profile.maxWidthFactor)
    }

    // ========================================
    // Validation 규칙 위반 테스트
    // ========================================

    @Test(expected = IllegalArgumentException::class)
    fun `BrushProfile throws when minWidthFactor is zero`() {
        BrushProfile(
            minWidthFactor = 0f,
            maxWidthFactor = 1.0f,
            widthMultiplier = 1.0f,
            alpha = 255,
            usePressure = false
        )
    }

    @Test(expected = IllegalArgumentException::class)
    fun `BrushProfile throws when minWidthFactor is negative`() {
        BrushProfile(
            minWidthFactor = -0.1f,
            maxWidthFactor = 1.0f,
            widthMultiplier = 1.0f,
            alpha = 255,
            usePressure = false
        )
    }

    @Test(expected = IllegalArgumentException::class)
    fun `BrushProfile throws when maxWidthFactor is less than minWidthFactor`() {
        BrushProfile(
            minWidthFactor = 1.0f,
            maxWidthFactor = 0.5f,
            widthMultiplier = 1.0f,
            alpha = 255,
            usePressure = false
        )
    }

    @Test(expected = IllegalArgumentException::class)
    fun `BrushProfile throws when widthMultiplier is zero`() {
        BrushProfile(
            minWidthFactor = 1.0f,
            maxWidthFactor = 1.0f,
            widthMultiplier = 0f,
            alpha = 255,
            usePressure = false
        )
    }

    @Test(expected = IllegalArgumentException::class)
    fun `BrushProfile throws when widthMultiplier is negative`() {
        BrushProfile(
            minWidthFactor = 1.0f,
            maxWidthFactor = 1.0f,
            widthMultiplier = -1.0f,
            alpha = 255,
            usePressure = false
        )
    }

    @Test(expected = IllegalArgumentException::class)
    fun `BrushProfile throws when alpha is negative`() {
        BrushProfile(
            minWidthFactor = 1.0f,
            maxWidthFactor = 1.0f,
            widthMultiplier = 1.0f,
            alpha = -1,
            usePressure = false
        )
    }

    @Test(expected = IllegalArgumentException::class)
    fun `BrushProfile throws when alpha exceeds 255`() {
        BrushProfile(
            minWidthFactor = 1.0f,
            maxWidthFactor = 1.0f,
            widthMultiplier = 1.0f,
            alpha = 256,
            usePressure = false
        )
    }

    // ========================================
    // data class equals/hashCode 검증
    // ========================================

    @Test
    fun `data class equals returns true for identical profiles`() {
        // Arrange
        val profile1 = BrushProfile(0.5f, 1.5f, 1.0f, 255, true)
        val profile2 = BrushProfile(0.5f, 1.5f, 1.0f, 255, true)

        // Assert
        assertThat(profile1).isEqualTo(profile2)
        assertThat(profile1.hashCode()).isEqualTo(profile2.hashCode())
    }

    @Test
    fun `data class equals returns false for different profiles`() {
        // Arrange
        val profile1 = BrushProfile(0.5f, 1.5f, 1.0f, 255, true)
        val profile2 = BrushProfile(1.0f, 1.0f, 3.0f, 128, false)

        // Assert
        assertThat(profile1).isNotEqualTo(profile2)
    }

    // ========================================
    // copy() 메서드 동작 검증
    // ========================================

    @Test
    fun `copy creates new instance with modified properties`() {
        // Arrange
        val original = BrushProfile(0.5f, 1.5f, 1.0f, 255, true)

        // Act
        val copied = original.copy(alpha = 128, usePressure = false)

        // Assert
        assertThat(copied.minWidthFactor).isEqualTo(original.minWidthFactor)
        assertThat(copied.maxWidthFactor).isEqualTo(original.maxWidthFactor)
        assertThat(copied.widthMultiplier).isEqualTo(original.widthMultiplier)
        assertThat(copied.alpha).isEqualTo(128)
        assertThat(copied.usePressure).isFalse()
        assertThat(copied).isNotSameInstanceAs(original)
    }

    @Test(expected = IllegalArgumentException::class)
    fun `copy with invalid values still validates`() {
        // Arrange
        val original = BrushProfile(0.5f, 1.5f, 1.0f, 255, true)

        // Act - copy with invalid alpha
        original.copy(alpha = 300)
    }
}
