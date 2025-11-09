package com.starpiece.docunote.presentation.handwriting.compose

import com.google.common.truth.Truth.assertThat
import com.starpiece.docunote.domain.handwriting.model.PenType
import com.starpiece.docunote.domain.handwriting.model.Stroke
import com.starpiece.docunote.domain.handwriting.model.StrokePoint
import org.junit.Assert.*
import org.junit.Test

/**
 * InkStrokeConverter 단위 테스트
 *
 * Phase 3 Stage 2: InkStrokeManager 구현 검증
 *
 * **테스트 범위**:
 * 1. toInkStroke: Legacy Stroke → Ink Stroke 변환 정확성
 * 2. fromInkStroke: Ink Stroke → Legacy Stroke 역변환 정확성
 * 3. 양방향 변환: 왕복 변환 후 데이터 보존 확인
 * 4. 좌표 변환: EMU ↔ Pixel 변환 정확도 (±1px 오차)
 * 5. 필압 보존: Pressure 데이터 손실 없음
 * 6. 예외 처리: 빈 Stroke, 유효하지 않은 입력 거부
 */
class InkStrokeConverterTest {

    companion object {
        // 테스트 상수
        private const val TEST_DPI = 160f
        private const val TEST_COLOR = 0xFF000000.toInt()  // Black
        private const val TEST_WIDTH = 2.0f
        private const val COORDINATE_TOLERANCE = 1.0f  // ±1px 허용 오차
    }

    /**
     * Test: toInkStroke - 기본 변환 정확성
     *
     * 검증:
     * - StrokePoint → StrokeInput 변환
     * - 포인트 개수 보존
     * - 좌표 변환 정확성 (EMU → Pixel)
     * - 필압 보존
     */
    @Test
    fun toInkStroke_convertsCorrectly() {
        // Given: Legacy Stroke (2개 포인트)
        val stroke = Stroke(
            id = "test-1",
            penType = PenType.PEN,
            color = TEST_COLOR,
            baseWidth = TEST_WIDTH
        ).apply {
            addPoint(StrokePoint(x = 0, y = 0, pressure = 1.0f))
            addPoint(StrokePoint(x = 914_400, y = 914_400, pressure = 0.5f))  // 1 inch EMU
        }

        val brush = BrushFactory.createBrush(PenType.PEN, TEST_COLOR, TEST_WIDTH)

        // When: Convert to Ink Stroke
        val inkStroke = InkStrokeConverter.toInkStroke(stroke, brush, TEST_DPI)

        // Then: Verify conversion
        assertEquals(2, inkStroke.inputs.size)

        // 첫 번째 포인트 검증 (0, 0)
        assertEquals(0f, inkStroke.inputs.get(0).x, COORDINATE_TOLERANCE)
        assertEquals(0f, inkStroke.inputs.get(0).y, COORDINATE_TOLERANCE)
        assertEquals(1.0f, inkStroke.inputs.get(0).pressure, 0.01f)

        // 두 번째 포인트 검증 (1 inch EMU = 160 pixels @ 160 DPI)
        assertEquals(160f, inkStroke.inputs.get(1).x, COORDINATE_TOLERANCE)
        assertEquals(160f, inkStroke.inputs.get(1).y, COORDINATE_TOLERANCE)
        assertEquals(0.5f, inkStroke.inputs.get(1).pressure, 0.01f)
    }

    /**
     * Test: fromInkStroke - 역변환 정확성
     *
     * 검증:
     * - StrokeInput → StrokePoint 변환
     * - 포인트 개수 보존
     * - 좌표 변환 정확성 (Pixel → EMU)
     * - 메타데이터 보존
     */
    @Test
    fun fromInkStroke_convertsCorrectly() {
        // Given: Legacy Stroke → Ink Stroke
        val originalStroke = Stroke(
            id = "test-2",
            penType = PenType.PRESSURE_PEN,
            color = TEST_COLOR,
            baseWidth = TEST_WIDTH
        ).apply {
            addPoint(StrokePoint(x = 0, y = 0, pressure = 1.0f))
            addPoint(StrokePoint(x = 360_000, y = 360_000, pressure = 0.8f))  // 1 cm EMU
        }

        val brush = BrushFactory.createBrush(PenType.PRESSURE_PEN, TEST_COLOR, TEST_WIDTH)
        val inkStroke = InkStrokeConverter.toInkStroke(originalStroke, brush, TEST_DPI)

        // When: Convert back to Legacy Stroke
        val convertedStroke = InkStrokeConverter.fromInkStroke(
            inkStroke = inkStroke,
            dpi = TEST_DPI,
            id = "test-2-converted",
            penType = PenType.PRESSURE_PEN,
            color = TEST_COLOR,
            baseWidth = TEST_WIDTH
        )

        // Then: Verify reverse conversion
        assertEquals(2, convertedStroke.points.size)
        assertEquals(PenType.PRESSURE_PEN, convertedStroke.penType)
        assertEquals(TEST_COLOR, convertedStroke.color)
        assertEquals(TEST_WIDTH, convertedStroke.baseWidth, 0.01f)

        // 좌표 검증 (EMU 단위, ±1000 EMU 허용 오차)
        val emuTolerance = 1000.0  // ±1px 오차를 EMU로 환산
        assertThat(convertedStroke.points[0].x.toDouble()).isWithin(emuTolerance).of(0.0)
        assertThat(convertedStroke.points[0].y.toDouble()).isWithin(emuTolerance).of(0.0)
        assertThat(convertedStroke.points[1].x.toDouble()).isWithin(emuTolerance).of(360_000.0)
        assertThat(convertedStroke.points[1].y.toDouble()).isWithin(emuTolerance).of(360_000.0)

        // 필압 검증
        assertEquals(1.0f, convertedStroke.points[0].pressure, 0.01f)
        assertEquals(0.8f, convertedStroke.points[1].pressure, 0.01f)
    }

    /**
     * Test: 양방향 변환 - 데이터 보존 확인
     *
     * Legacy → Ink → Legacy 왕복 변환 후 데이터 손실 검증
     */
    @Test
    fun roundTripConversion_preservesData() {
        // Given: Original Legacy Stroke
        val originalStroke = Stroke(
            id = "test-3",
            penType = PenType.HIGHLIGHTER,
            color = 0x80FFFF00.toInt(),  // Yellow highlighter
            baseWidth = 10.0f
        ).apply {
            addPoint(StrokePoint(x = 100_000, y = 200_000, pressure = 1.0f))
            addPoint(StrokePoint(x = 300_000, y = 400_000, pressure = 0.9f))
            addPoint(StrokePoint(x = 500_000, y = 600_000, pressure = 0.7f))
        }

        val brush = BrushFactory.createBrush(PenType.HIGHLIGHTER, originalStroke.color, 10.0f)

        // When: Round-trip conversion
        val inkStroke = InkStrokeConverter.toInkStroke(originalStroke, brush, TEST_DPI)
        val convertedStroke = InkStrokeConverter.fromInkStroke(
            inkStroke = inkStroke,
            dpi = TEST_DPI,
            id = originalStroke.id,
            penType = originalStroke.penType,
            color = originalStroke.color,
            baseWidth = originalStroke.baseWidth
        )

        // Then: Verify data preservation
        assertEquals(originalStroke.points.size, convertedStroke.points.size)
        assertEquals(originalStroke.penType, convertedStroke.penType)
        assertEquals(originalStroke.baseWidth, convertedStroke.baseWidth, 0.01f)

        // 각 포인트의 필압 검증
        for (i in originalStroke.points.indices) {
            assertEquals(
                "Point $i pressure mismatch",
                originalStroke.points[i].pressure,
                convertedStroke.points[i].pressure,
                0.01f
            )
        }
    }

    /**
     * Test: toInkStroke - 빈 Stroke 예외 처리
     */
    @Test(expected = IllegalArgumentException::class)
    fun toInkStroke_emptyStroke_throwsException() {
        // Given: Empty Stroke
        val emptyStroke = Stroke(
            id = "empty",
            penType = PenType.PEN,
            color = TEST_COLOR,
            baseWidth = TEST_WIDTH
        )

        val brush = BrushFactory.createBrush(PenType.PEN, TEST_COLOR, TEST_WIDTH)

        // When: Convert to Ink Stroke (should throw)
        InkStrokeConverter.toInkStroke(emptyStroke, brush, TEST_DPI)
    }

    /**
     * Test: 필압 범위 보존 확인
     *
     * 다양한 필압 값이 정확히 보존되는지 검증
     */
    @Test
    fun conversion_preservesPressureRange() {
        // Given: Stroke with varied pressure
        val stroke = Stroke(
            id = "pressure-test",
            penType = PenType.PRESSURE_PEN,
            color = TEST_COLOR,
            baseWidth = TEST_WIDTH
        ).apply {
            addPoint(StrokePoint(x = 0, y = 0, pressure = 0.0f))
            addPoint(StrokePoint(x = 100_000, y = 100_000, pressure = 0.25f))
            addPoint(StrokePoint(x = 200_000, y = 200_000, pressure = 0.5f))
            addPoint(StrokePoint(x = 300_000, y = 300_000, pressure = 0.75f))
            addPoint(StrokePoint(x = 400_000, y = 400_000, pressure = 1.0f))
        }

        val brush = BrushFactory.createBrush(PenType.PRESSURE_PEN, TEST_COLOR, TEST_WIDTH)

        // When: Convert to Ink Stroke
        val inkStroke = InkStrokeConverter.toInkStroke(stroke, brush, TEST_DPI)

        // Then: Verify pressure preservation
        assertEquals(5, inkStroke.inputs.size)
        assertEquals(0.0f, inkStroke.inputs.get(0).pressure, 0.01f)
        assertEquals(0.25f, inkStroke.inputs.get(1).pressure, 0.01f)
        assertEquals(0.5f, inkStroke.inputs.get(2).pressure, 0.01f)
        assertEquals(0.75f, inkStroke.inputs.get(3).pressure, 0.01f)
        assertEquals(1.0f, inkStroke.inputs.get(4).pressure, 0.01f)
    }

    /**
     * Test: 고해상도 DPI에서 좌표 변환 정확성
     */
    @Test
    fun conversion_highDPI_accurateCoordinates() {
        // Given: High DPI (320 DPI)
        val highDpi = 320f
        val stroke = Stroke(
            id = "high-dpi-test",
            penType = PenType.PEN,
            color = TEST_COLOR,
            baseWidth = TEST_WIDTH
        ).apply {
            addPoint(StrokePoint(x = 914_400, y = 914_400, pressure = 1.0f))  // 1 inch EMU
        }

        val brush = BrushFactory.createBrush(PenType.PEN, TEST_COLOR, TEST_WIDTH)

        // When: Convert at high DPI
        val inkStroke = InkStrokeConverter.toInkStroke(stroke, brush, highDpi)

        // Then: 1 inch EMU = 320 pixels @ 320 DPI
        assertEquals(320f, inkStroke.inputs.get(0).x, COORDINATE_TOLERANCE)
        assertEquals(320f, inkStroke.inputs.get(0).y, COORDINATE_TOLERANCE)
    }
}
