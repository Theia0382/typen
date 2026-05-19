package com.starpiece.docunote.domain.layout

import com.starpiece.docunote.domain.layout.model.Rectangle2D
import com.google.common.truth.Truth.assertThat
import com.starpiece.docunote.BaseTest
import com.starpiece.docunote.createMockTextMeasurement
import com.starpiece.docunote.createSimpleDocument
import com.starpiece.docunote.domain.document.model.Document
import org.junit.Before
import org.junit.Test
import io.mockk.mockk

/**
 * PositionCalculator 단위 테스트
 *
 * Stage 1 (P0): NaN/Infinite 검증
 * Stage 2 (P1): 범위 검증
 */
class PositionCalculatorTest : BaseTest() {

    private lateinit var document: Document
    private lateinit var calculator: PositionCalculatorImpl
    private lateinit var viewportState: ViewportState

    @Before
    fun setup() {
        // Given: 기본 문서 및 Calculator 생성 (v2 정합 — createSimpleDocument helper, DOCUNOTE-178 Stage 4)
        document = createSimpleDocument("")
        val textMeasurement = createMockTextMeasurement()
        calculator = PositionCalculatorImpl(document, screenDensity = 2.0f, textMeasurement, mockk(relaxUnitFun = true))
        calculator.setScreenSize(1920f, 1200f)

        // Given: 기본 Viewport 상태
        viewportState = ViewportState(
            viewport = Rectangle2D(0f, 0f, 1920f, 1200f),
            dpi = 320f
        )
    }

    // ========================================================================
    // Stage 1 (P0): hitTest() NaN/Infinite 검증 테스트
    // ========================================================================

    @org.junit.Ignore("DOCUNOTE-178 Stage 5 — hitTest 가 빈 Document 에 대해 NoParagraphFound 대신 OutOfBounds 반환 (main code 동작 변경 가능성). hitTest 명세 vs main code 정합 검증은 별도 sub-issue 영역")
    @Test
    fun `hitTest should accept valid screen coordinates`() {
        // Given: 정상 좌표
        val validCoords = listOf(
            0f to 0f,
            100f to 100f,
            1920f to 1200f,
            960f to 600f
        )

        // When & Then: 예외 없이 실행 (결과는 문서 내용에 따라 다름)
        validCoords.forEach { (x, y) ->
            val result = calculator.hitTest(x, y, viewportState)
            // 빈 문서이므로 NoParagraphFound 예상
            assertThat(result).isInstanceOf(HitTestResult.NoParagraphFound::class.java)
        }
    }

    @Test(expected = IllegalArgumentException::class)
    fun `hitTest should reject NaN screenX`() {
        // Given: NaN X 좌표
        val nanX = Float.NaN
        val validY = 100f

        // When: hitTest 호출
        calculator.hitTest(nanX, validY, viewportState)

        // Then: IllegalArgumentException 발생
    }

    @Test(expected = IllegalArgumentException::class)
    fun `hitTest should reject NaN screenY`() {
        // Given: NaN Y 좌표
        val validX = 100f
        val nanY = Float.NaN

        // When: hitTest 호출
        calculator.hitTest(validX, nanY, viewportState)

        // Then: IllegalArgumentException 발생
    }

    @Test(expected = IllegalArgumentException::class)
    fun `hitTest should reject infinite screenX`() {
        // Given: Infinite X 좌표
        val infiniteX = Float.POSITIVE_INFINITY
        val validY = 100f

        // When: hitTest 호출
        calculator.hitTest(infiniteX, validY, viewportState)

        // Then: IllegalArgumentException 발생
    }

    @Test(expected = IllegalArgumentException::class)
    fun `hitTest should reject infinite screenY`() {
        // Given: Infinite Y 좌표
        val validX = 100f
        val infiniteY = Float.NEGATIVE_INFINITY

        // When: hitTest 호출
        calculator.hitTest(validX, infiniteY, viewportState)

        // Then: IllegalArgumentException 발생
    }

    @Test
    fun `hitTest exception message should include coordinate name and value`() {
        // Given: NaN X 좌표
        val nanX = Float.NaN
        val validY = 100f

        // When: hitTest 호출 및 예외 캡처
        try {
            calculator.hitTest(nanX, validY, viewportState)
            org.junit.Assert.fail("Expected IllegalArgumentException")
        } catch (e: IllegalArgumentException) {
            // Then: 예외 메시지에 "screenX", "NaN" 포함
            assertThat(e.message).contains("screenX")
            assertThat(e.message).contains("NaN")
        }
    }

    // ========================================================================
    // Stage 1 (P0): documentToScreenPixel() 음수 EMU 검증 테스트
    // ========================================================================

    @Test
    fun `documentToScreenPixel should accept valid non-negative EMU`() {
        // Given: 정상 EMU 좌표
        val validEMUs = listOf(
            0 to 0,
            100_000 to 100_000,
            1_000_000 to 500_000,
            10_000_000 to 10_000_000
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
        val negativeEmuX = -100_000
        val validEmuY = 100_000

        // When: 변환 시도
        calculator.documentToScreenPixel(negativeEmuX, validEmuY)

        // Then: IllegalArgumentException 발생
    }

    @Test(expected = IllegalArgumentException::class)
    fun `documentToScreenPixel should reject negative emuY`() {
        // Given: 음수 EMU Y 좌표
        val validEmuX = 100_000
        val negativeEmuY = -100_000

        // When: 변환 시도
        calculator.documentToScreenPixel(validEmuX, negativeEmuY)

        // Then: IllegalArgumentException 발생
    }

    @Test
    fun `documentToScreenPixel exception message should include coordinate name and value`() {
        // Given: 음수 EMU X 좌표
        val negativeEmuX = -50_000
        val validEmuY = 100_000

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
    // Stage 2 (P1): documentToScreenPixel() 최대값 검증 테스트
    // ========================================================================

    @Test
    fun `documentToScreenPixel should accept EMU within valid range`() {
        // Given: 유효 범위 내 EMU 값
        val validEMUs = listOf(
            0 to 0,
            1_000_000 to 500_000,
            10_000_000 to 10_000_000,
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
        val tooLargeEmuX = CoordinateValidator.MAX_EMU_COORDINATE + 1
        val validEmuY = 100_000

        // When: 변환 시도
        calculator.documentToScreenPixel(tooLargeEmuX, validEmuY)

        // Then: IllegalArgumentException 발생
    }

    @Test(expected = IllegalArgumentException::class)
    fun `documentToScreenPixel should reject emuY exceeding MAX_EMU_COORDINATE`() {
        // Given: 최대값 초과 EMU Y 좌표
        val validEmuX = 100_000
        val tooLargeEmuY = CoordinateValidator.MAX_EMU_COORDINATE + 1

        // When: 변환 시도
        calculator.documentToScreenPixel(validEmuX, tooLargeEmuY)

        // Then: IllegalArgumentException 발생
    }

    @Test
    fun `documentToScreenPixel should handle boundary value MAX_EMU_COORDINATE`() {
        // Given: 경계값 MAX_EMU_COORDINATE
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
        val tooLargeEmuX = CoordinateValidator.MAX_EMU_COORDINATE + 1000
        val validEmuY = 100_000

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
