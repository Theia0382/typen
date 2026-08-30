package com.starpiece.docunote.domain.layout

import com.starpiece.docunote.BaseTest
import com.starpiece.docunote.createMockTextMeasurement
import com.starpiece.docunote.createSimpleDocument
import com.google.common.truth.Truth.assertThat
import com.starpiece.docunote.domain.document.model.Document
import io.mockk.mockk
import org.junit.Before
import org.junit.Test
import kotlin.math.abs

/**
 * PositionCalculator 기본 좌표 변환 테스트
 *
 * 검증 항목:
 * 1. 문서 좌표(EMU) → 화면 좌표(pixel) 변환
 *
 * 허용 오차: < 0.5 픽셀
 */
class PositionCalculatorBasicTest : BaseTest() {

    private lateinit var calculator: PositionCalculatorImpl
    private lateinit var document: Document
    private val screenDensity = 2.0f // 320 DPI (160 × 2.0)
    private val dpi = 320f

    @Before
    fun setUp() {
        // 정합: createSimpleDocument helper 사용
        document = createSimpleDocument("Hello World")
        val textMeasurement = createMockTextMeasurement()
        calculator = PositionCalculatorImpl(document, screenDensity, textMeasurement, mockk(relaxUnitFun = true))
    }

    // ========================================================================
    // Test: 문서 좌표 → 화면 좌표 변환
    // ========================================================================

    @Test
    fun `documentToScreenPixel should convert EMU coordinates correctly`() {
        // Given: 문서 좌표 (EMU)
        //    (D3 + D5=A) — documentToScreenPixel(Long) 격상 정합.
        val emuX = 1_000_000L
        val emuY = 2_000_000L

        // When: 문서 → 화면 변환
        val screenCoord = calculator.documentToScreenPixel(emuX, emuY)

        // Then: 올바른 픽셀 좌표 반환
        //    dpi=320f 에서 1,000,000 / 2,000,000 EMU 의 산출값을 literal 로 못박는다
        //    (320 / 914400 EMU/inch 변환 — 생산 경로 CoordinateSystem.emuToPixel 재호출 금지).
        val expectedX = 349.9562f
        val expectedY = 699.9125f

        val diffX = abs(screenCoord.x - expectedX)
        val diffY = abs(screenCoord.y - expectedY)

        assertThat(diffX).isLessThan(0.01f)
        assertThat(diffY).isLessThan(0.01f)
    }
}
