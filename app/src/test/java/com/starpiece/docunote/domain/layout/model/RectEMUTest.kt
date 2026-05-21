package com.starpiece.docunote.domain.layout.model

import com.google.common.truth.Truth.assertThat
import com.starpiece.docunote.BaseTest
import com.starpiece.docunote.domain.layout.CoordinateSystem
import com.starpiece.docunote.domain.layout.CoordinateValidator
import org.junit.Test

/**
 * RectEMU 단위 테스트
 *
 * Stage 2 (P1): RectEMU 유효성 검증
 */
class RectEMUTest : BaseTest() {

    // ========================================================================
    // Stage 2 (P1): RectEMU.validate() 테스트
    // ========================================================================

    @Test
    fun `validate should accept valid non-negative coordinates`() {
        // Given: 유효한 RectEMU
        // DOCUNOTE-163 Phase 1 Stage 2 (UDQ-163-5 = A) — MAX_EMU_COORDINATE Long 격상 후 .toLong() 변환 부재.
        val validRects = listOf(
            RectEMU(0, 0, 100, 100),
            RectEMU(100, 100, 200, 200),
            RectEMU(0, 0, 1_000_000, 1_000_000),
            RectEMU(0, 0, CoordinateValidator.MAX_EMU_COORDINATE, CoordinateValidator.MAX_EMU_COORDINATE)
        )

        // When & Then: 예외 없이 검증 통과
        validRects.forEach { rect ->
            rect.validate() // 예외 없음
            assertThat(rect.isValid()).isTrue()
        }
    }

    @Test(expected = IllegalArgumentException::class)
    fun `validate should reject negative left`() {
        // Given: 음수 left
        val rect = RectEMU(-100, 0, 100, 100)

        // When: 검증 시도
        rect.validate()

        // Then: IllegalArgumentException 발생
    }

    @Test(expected = IllegalArgumentException::class)
    fun `validate should reject negative top`() {
        // Given: 음수 top
        val rect = RectEMU(0, -100, 100, 100)

        // When: 검증 시도
        rect.validate()

        // Then: IllegalArgumentException 발생
    }

    @Test(expected = IllegalArgumentException::class)
    fun `validate should reject negative right`() {
        // Given: 음수 right
        val rect = RectEMU(0, 0, -100, 100)

        // When: 검증 시도
        rect.validate()

        // Then: IllegalArgumentException 발생
    }

    @Test(expected = IllegalArgumentException::class)
    fun `validate should reject negative bottom`() {
        // Given: 음수 bottom
        val rect = RectEMU(0, 0, 100, -100)

        // When: 검증 시도
        rect.validate()

        // Then: IllegalArgumentException 발생
    }

    @Test(expected = IllegalArgumentException::class)
    fun `validate should reject left greater than right`() {
        // Given: left > right (음수 width)
        val rect = RectEMU(200, 0, 100, 100)

        // When: 검증 시도
        rect.validate()

        // Then: IllegalArgumentException 발생
    }

    @Test(expected = IllegalArgumentException::class)
    fun `validate should reject top greater than bottom`() {
        // Given: top > bottom (음수 height)
        val rect = RectEMU(0, 200, 100, 100)

        // When: 검증 시도
        rect.validate()

        // Then: IllegalArgumentException 발생
    }

    @Test(expected = IllegalArgumentException::class)
    fun `validate should reject left exceeding MAX_EMU_COORDINATE`() {
        // Given: left 최대값 초과
        // DOCUNOTE-163 Phase 1 Stage 2 (UDQ-163-5 = A) — MAX_EMU_COORDINATE Long 격상 후 .toLong() 변환 부재.
        val rect = RectEMU(CoordinateValidator.MAX_EMU_COORDINATE + 1L, 0L, CoordinateValidator.MAX_EMU_COORDINATE + 100L, 100L)

        // When: 검증 시도
        rect.validate()

        // Then: IllegalArgumentException 발생
    }

    @Test(expected = IllegalArgumentException::class)
    fun `validate should reject right exceeding MAX_EMU_COORDINATE`() {
        // Given: right 최대값 초과
        val rect = RectEMU(0L, 0L, CoordinateValidator.MAX_EMU_COORDINATE + 1L, 100L)

        // When: 검증 시도
        rect.validate()

        // Then: IllegalArgumentException 발생
    }

    @Test
    fun `validate should accept boundary value MAX_EMU_COORDINATE`() {
        // Given: 경계값 MAX_EMU_COORDINATE
        val rect = RectEMU(0L, 0L, CoordinateValidator.MAX_EMU_COORDINATE, CoordinateValidator.MAX_EMU_COORDINATE)

        // When: 검증 실행
        rect.validate()

        // Then: 예외 없이 통과
        assertThat(rect.isValid()).isTrue()
    }

    @Test
    fun `isValid should return false for invalid rect without throwing exception`() {
        // Given: 유효하지 않은 RectEMU들
        // DOCUNOTE-163 Phase 1 Stage 2 (UDQ-163-5 = A) — MAX_EMU_COORDINATE Long 격상 후 .toLong() 변환 부재.
        val invalidRects = listOf(
            RectEMU(-100, 0, 100, 100),           // 음수 left
            RectEMU(200, 0, 100, 100),            // left > right
            RectEMU(0L, 0L, CoordinateValidator.MAX_EMU_COORDINATE + 1L, 100L) // 최대값 초과
        )

        // When & Then: 예외 없이 false 반환
        invalidRects.forEach { rect ->
            assertThat(rect.isValid()).isFalse()
        }
    }

    @Test
    fun `isValid should return true for valid rect`() {
        // Given: 유효한 RectEMU
        val validRect = RectEMU(0, 0, 100, 100)

        // When: isValid() 호출
        val result = validRect.isValid()

        // Then: true 반환
        assertThat(result).isTrue()
    }

    @Test
    fun `validate exception message should include coordinate name and value`() {
        // Given: 음수 left를 가진 RectEMU
        val rect = RectEMU(-50, 0, 100, 100)

        // When: 검증 시도 및 예외 캡처
        try {
            rect.validate()
            org.junit.Assert.fail("Expected IllegalArgumentException")
        } catch (e: IllegalArgumentException) {
            // Then: 예외 메시지에 "left", 값 포함
            assertThat(e.message).contains("left")
            assertThat(e.message).contains("-50")
        }
    }

    @Test
    fun `validate exception message for inverted rect should include both coordinates`() {
        // Given: left > right인 RectEMU
        val rect = RectEMU(200, 0, 100, 100)

        // When: 검증 시도 및 예외 캡처
        try {
            rect.validate()
            org.junit.Assert.fail("Expected IllegalArgumentException")
        } catch (e: IllegalArgumentException) {
            // Then: 예외 메시지에 "left", "right", 값들 포함
            assertThat(e.message).contains("left")
            assertThat(e.message).contains("right")
            assertThat(e.message).contains("200")
            assertThat(e.message).contains("100")
        }
    }
}
