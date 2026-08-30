package com.starpiece.docunote.domain.layout

import com.google.common.truth.Truth.assertThat
import com.starpiece.docunote.BaseTest
import com.starpiece.docunote.createMockTextMeasurement
import com.starpiece.docunote.createSimpleDocument
import com.starpiece.docunote.domain.document.model.Document
import io.mockk.mockk
import org.junit.Before
import org.junit.Test

/**
 * PositionCalculator 단위 테스트
 *
 *  (P0): NaN/Infinite 검증
 *  (P1): 범위 검증
 */
class PositionCalculatorTest : BaseTest() {

    private lateinit var document: Document
    private lateinit var calculator: PositionCalculatorImpl

    @Before
    fun setup() {
        // Given: 기본 문서 및 Calculator 생성 ( — createSimpleDocument helper,  )
        document = createSimpleDocument("")
        val textMeasurement = createMockTextMeasurement()

        calculator = PositionCalculatorImpl(
            document = document,
            screenDensity = 2.0f,
            textMeasurement = textMeasurement,
            logger = mockk(relaxed = true)
        )
    }

    // ========================================================================
    //  (P0): documentToScreenPixel 음수 EMU 검증 테스트
    // ========================================================================

    @Test
    fun `documentToScreenPixel should accept valid non-negative EMU`() {
        // Given: 정상 EMU 좌표
        //    (D3 + D5=A) — documentToScreenPixel(Long) 격상 정합.
        val validEMUs = listOf(
            0L to 0L,
            100_000L to 100_000L,
            1_000_000L to 500_000L,
            10_000_000L to 10_000_000L
        )

        // When & Then: 예외 없이 변환 성공
        validEMUs.forEach { (emuX, emuY) ->
            val screen = calculator.documentToScreenPixel(emuX, emuY)
            assertThat(screen.x).isAtLeast(0f)
            assertThat(screen.y).isAtLeast(0f)
        }
    }

    @Test(expected = IllegalArgumentException::class)
    fun `documentToScreenPixel should reject negative emuX`() {
        // Given: 음수 EMU X 좌표
        //    — Long 격상.
        val negativeEmuX = -100_000L
        val validEmuY = 100_000L

        // When: 변환 시도
        calculator.documentToScreenPixel(negativeEmuX, validEmuY)

        // Then: IllegalArgumentException 발생
    }

    @Test(expected = IllegalArgumentException::class)
    fun `documentToScreenPixel should reject negative emuY`() {
        // Given: 음수 EMU Y 좌표
        val validEmuX = 100_000L
        val negativeEmuY = -100_000L

        // When: 변환 시도
        calculator.documentToScreenPixel(validEmuX, negativeEmuY)

        // Then: IllegalArgumentException 발생
    }

    @Test
    fun `documentToScreenPixel exception message should include coordinate name and value`() {
        // Given: 음수 EMU X 좌표
        val negativeEmuX = -50_000L
        val validEmuY = 100_000L

        // When: 변환 시도 및 예외 캡처
        try {
            calculator.documentToScreenPixel(negativeEmuX, validEmuY)
            org.junit.Assert.fail("Expected IllegalArgumentException")
        } catch (e: IllegalArgumentException) {
            // Then: 예외 메시지에 "emuX", 값 포함
            assertThat(e.message).contains("emuX")
            assertThat(e.message).contains("-50000")
        }
    }

    // ========================================================================
    //  (P1): documentToScreenPixel 최대값 검증 테스트
    // ========================================================================

    @Test
    fun `documentToScreenPixel should accept EMU within valid range`() {
        // Given: 유효 범위 내 EMU 값
        //    (D3 + D5=A) — MAX_EMU_COORDINATE Long 격상 + documentToScreenPixel(Long) 정합.
        val validEMUs: List<Pair<Long, Long>> = listOf(
            0L to 0L,
            1_000_000L to 500_000L,
            10_000_000L to 10_000_000L,
            CoordinateValidator.MAX_EMU_COORDINATE to CoordinateValidator.MAX_EMU_COORDINATE
        )

        // When & Then: 예외 없이 변환 성공
        validEMUs.forEach { (emuX, emuY) ->
            val screen = calculator.documentToScreenPixel(emuX, emuY)
            assertThat(screen.x).isAtLeast(0f)
            assertThat(screen.y).isAtLeast(0f)
        }
    }

    @Test(expected = IllegalArgumentException::class)
    fun `documentToScreenPixel should reject emuX exceeding MAX_EMU_COORDINATE`() {
        // Given: 최대값 초과 EMU X 좌표
        //    — Long 격상.
        val tooLargeEmuX = CoordinateValidator.MAX_EMU_COORDINATE + 1L
        val validEmuY = 100_000L

        // When: 변환 시도
        calculator.documentToScreenPixel(tooLargeEmuX, validEmuY)

        // Then: IllegalArgumentException 발생
    }

    @Test(expected = IllegalArgumentException::class)
    fun `documentToScreenPixel should reject emuY exceeding MAX_EMU_COORDINATE`() {
        // Given: 최대값 초과 EMU Y 좌표
        val validEmuX = 100_000L
        val tooLargeEmuY = CoordinateValidator.MAX_EMU_COORDINATE + 1L

        // When: 변환 시도
        calculator.documentToScreenPixel(validEmuX, tooLargeEmuY)

        // Then: IllegalArgumentException 발생
    }

    @Test
    fun `documentToScreenPixel should handle boundary value MAX_EMU_COORDINATE`() {
        // Given: 경계값 MAX_EMU_COORDINATE
        //    — MAX_EMU_COORDINATE(Long) ↔ documentToScreenPixel(Long) 동형 정합.
        val maxEmu = CoordinateValidator.MAX_EMU_COORDINATE

        // When: 변환 실행
        val screen = calculator.documentToScreenPixel(maxEmu, maxEmu)

        // Then: 정상 변환
        assertThat(screen.x).isGreaterThan(0f)
        assertThat(screen.y).isGreaterThan(0f)
    }

    @Test
    fun `documentToScreenPixel exception message should include MAX_EMU_COORDINATE`() {
        // Given: 최대값 초과 EMU X 좌표
        val tooLargeEmuX = CoordinateValidator.MAX_EMU_COORDINATE + 1000L
        val validEmuY = 100_000L

        // When: 변환 시도 및 예외 캡처
        try {
            calculator.documentToScreenPixel(tooLargeEmuX, validEmuY)
            org.junit.Assert.fail("Expected IllegalArgumentException")
        } catch (e: IllegalArgumentException) {
            // Then: 예외 메시지에 최대값 포함
            assertThat(e.message).contains("maximum")
            assertThat(e.message).contains("${CoordinateValidator.MAX_EMU_COORDINATE}")
        }
    }
}
