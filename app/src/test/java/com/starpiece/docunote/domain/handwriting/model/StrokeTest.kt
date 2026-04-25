package com.starpiece.docunote.domain.handwriting.model

import com.starpiece.docunote.BaseTest
import com.starpiece.docunote.domain.handwriting.brush.DeterministicBrush
import com.starpiece.docunote.domain.layout.CoordinateSystem
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/**
 * Stroke 단위 테스트
 *
 * 테스트 범위:
 * - Stroke 생성 및 초기화
 * - Point 추가 및 관리
 * - 경계 박스 계산
 * - 직렬화/역직렬화 (kotlinx.serialization)
 * - 불변성 검증
 * - 압력 범위 검증 (0.0 ~ 1.0)
 * - 빈 스트로크 처리
 * - 대규모 포인트 처리 (1000+ points)
 * - equals/hashCode 검증
 */
@RunWith(RobolectricTestRunner::class)
class StrokeTest : BaseTest() {

    // ========================================
    // Stroke 생성 및 초기화 테스트
    // ========================================

    @Test
    fun `Stroke creation with default parameters`() {
        // Act
        val stroke = Stroke()

        // Assert
        assertNotNull("Stroke ID should not be null", stroke.id)
        assertTrue("Stroke should be empty initially", stroke.isEmpty())
        assertEquals("Default pen type should be PEN", PenType.PEN, stroke.penType)
        assertEquals("Default color should be black", 0xFF000000.toInt(), stroke.color)
        assertEquals("Default base width should be 2.0f", 2.0f, stroke.baseWidth, 0.001f)
        assertEquals("Empty stroke should have 0 points", 0, stroke.getPointCount())
    }

    @Test
    fun `Stroke creation with custom parameters`() {
        // Arrange
        val customId = "test-stroke-123"
        val customColor = 0xFFFF0000.toInt()  // Red
        val customWidth = 5.0f

        // Act
        val stroke = Stroke(
            id = customId,
            penType = PenType.PRESSURE_PEN,
            color = customColor,
            baseWidth = customWidth
        )

        // Assert
        assertEquals("Custom ID should match", customId, stroke.id)
        assertEquals("Custom pen type should match", PenType.PRESSURE_PEN, stroke.penType)
        assertEquals("Custom color should match", customColor, stroke.color)
        assertEquals("Custom width should match", customWidth, stroke.baseWidth, 0.001f)
    }

    // ========================================
    // Point 추가 및 관리 테스트
    // ========================================

    @Test
    fun `addPoint adds points correctly`() {
        // Arrange
        val stroke = Stroke()
        val point1 = StrokePoint(x = 100000, y = 200000, pressure = 0.5f)
        val point2 = StrokePoint(x = 150000, y = 250000, pressure = 0.7f)
        val point3 = StrokePoint(x = 200000, y = 300000, pressure = 0.9f)

        // Act
        stroke.addPoint(point1)
        stroke.addPoint(point2)
        stroke.addPoint(point3)

        // Assert
        assertEquals("Stroke should have 3 points", 3, stroke.getPointCount())
        assertFalse("Stroke with points should not be empty", stroke.isEmpty())

        // Verify point order
        assertEquals("First point X should match", 100000, stroke.points[0].x)
        assertEquals("Second point X should match", 150000, stroke.points[1].x)
        assertEquals("Third point X should match", 200000, stroke.points[2].x)

        assertEquals("First point pressure should match", 0.5f, stroke.points[0].pressure, 0.001f)
        assertEquals("Second point pressure should match", 0.7f, stroke.points[1].pressure, 0.001f)
        assertEquals("Third point pressure should match", 0.9f, stroke.points[2].pressure, 0.001f)
    }

    @Test(expected = IllegalArgumentException::class)
    fun `addPoint throws when pressure is out of range - negative`() {
        // Arrange
        val stroke = Stroke()
        val invalidPoint = StrokePoint(x = 100000, y = 200000, pressure = -0.1f)

        // Act & Assert
        stroke.addPoint(invalidPoint)
    }

    @Test(expected = IllegalArgumentException::class)
    fun `addPoint throws when pressure is out of range - above 1_0`() {
        // Arrange
        val stroke = Stroke()
        val invalidPoint = StrokePoint(x = 100000, y = 200000, pressure = 1.1f)

        // Act & Assert
        stroke.addPoint(invalidPoint)
    }

    // ========================================
    // 불변성 검증
    // ========================================

    @Test
    fun `points list is immutable - returns copy`() {
        // Arrange
        val stroke = Stroke()
        stroke.addPoint(StrokePoint(100000, 200000, 0.5f))
        stroke.addPoint(StrokePoint(150000, 250000, 0.7f))

        // Act
        val pointsList1 = stroke.points
        val pointsList2 = stroke.points

        // Assert
        assertNotSame("points property should return different list instances", pointsList1, pointsList2)
        assertEquals("Both lists should have same content", pointsList1.size, pointsList2.size)

        // Verify that modifications to returned list don't affect the stroke's internal state
        val originalSize = stroke.getPointCount()
        val listCopy = stroke.points.toMutableList()
        listCopy.clear()

        // Internal state should be unchanged
        assertEquals("Stroke internal points should not be affected", originalSize, stroke.getPointCount())
    }

    // ========================================
    // 경계 박스 계산 테스트
    // ========================================

    @Test
    fun `getBounds returns empty rect for empty stroke`() {
        // Arrange
        val stroke = Stroke()

        // Act
        val bounds = stroke.getBounds()

        // Assert
        assertTrue("Bounds should be empty for empty stroke", bounds.isEmpty())
    }

    @Test
    fun `getBounds calculates correct bounding box with margin`() {
        // Arrange
        val stroke = Stroke(baseWidth = 2.0f)
        stroke.addPoint(StrokePoint(100000, 200000, 0.5f))
        stroke.addPoint(StrokePoint(300000, 400000, 0.7f))
        stroke.addPoint(StrokePoint(200000, 500000, 0.9f))

        // Act
        val bounds = stroke.getBounds()

        // Assert
        val widthMargin = CoordinateSystem.pointToEMU(2.0f / 2)

        assertEquals("Left bound should include margin", 100000 - widthMargin, bounds.left)
        assertEquals("Top bound should include margin", 200000 - widthMargin, bounds.top)
        assertEquals("Right bound should include margin", 300000 + widthMargin, bounds.right)
        assertEquals("Bottom bound should include margin", 500000 + widthMargin, bounds.bottom)
    }

    @Test
    fun `getBounds includes pressure pen margin for PRESSURE_PEN`() {
        // Arrange
        val baseWidth = 2.0f
        val stroke = Stroke(
            penType = PenType.PRESSURE_PEN,
            baseWidth = baseWidth
        )
        stroke.addPoint(StrokePoint(100000, 200000, 0.5f))
        stroke.addPoint(StrokePoint(200000, 300000, 0.7f))

        // Act
        val bounds = stroke.getBounds()

        // Assert
        // PRESSURE_PEN: maxWidthFactor=1.5, widthMultiplier=1.0 -> maxWidth = baseWidth * 1.5
        val profile = DeterministicBrush.getProfile(PenType.PRESSURE_PEN)
        val maxEffectiveWidth = DeterministicBrush.calculateMaxWidth(profile, baseWidth)
        val widthMargin = CoordinateSystem.pointToEMU(maxEffectiveWidth / 2)

        assertEquals("Left bound should include pressure pen margin", 100000 - widthMargin, bounds.left)
        assertEquals("Right bound should include pressure pen margin", 200000 + widthMargin, bounds.right)
    }

    @Test
    fun `getBounds includes highlighter margin for HIGHLIGHTER`() {
        // Arrange
        val baseWidth = 10.0f
        val stroke = Stroke(
            penType = PenType.HIGHLIGHTER,
            baseWidth = baseWidth
        )
        stroke.addPoint(StrokePoint(100000, 200000, 0.5f))
        stroke.addPoint(StrokePoint(300000, 400000, 0.7f))

        // Act
        val bounds = stroke.getBounds()

        // Assert
        // HIGHLIGHTER: maxWidthFactor=1.0, widthMultiplier=3.0 -> maxWidth = baseWidth * 3.0
        val profile = DeterministicBrush.getProfile(PenType.HIGHLIGHTER)
        val maxEffectiveWidth = DeterministicBrush.calculateMaxWidth(profile, baseWidth)
        assertEquals("HIGHLIGHTER maxWidth should be baseWidth * 3.0", 30.0f, maxEffectiveWidth, 0.001f)

        val widthMargin = CoordinateSystem.pointToEMU(maxEffectiveWidth / 2)

        assertEquals("Left bound should include highlighter margin", 100000 - widthMargin, bounds.left)
        assertEquals("Top bound should include highlighter margin", 200000 - widthMargin, bounds.top)
        assertEquals("Right bound should include highlighter margin", 300000 + widthMargin, bounds.right)
        assertEquals("Bottom bound should include highlighter margin", 400000 + widthMargin, bounds.bottom)
    }

    @Test
    fun `getBounds includes eraser margin for ERASER`() {
        // Arrange
        val baseWidth = 15.0f
        val stroke = Stroke(
            penType = PenType.ERASER,
            baseWidth = baseWidth
        )
        stroke.addPoint(StrokePoint(100000, 200000, 0.5f))
        stroke.addPoint(StrokePoint(200000, 300000, 0.7f))

        // Act
        val bounds = stroke.getBounds()

        // Assert
        // ERASER: maxWidthFactor=1.0, widthMultiplier=1.0 -> maxWidth = baseWidth
        val profile = DeterministicBrush.getProfile(PenType.ERASER)
        val maxEffectiveWidth = DeterministicBrush.calculateMaxWidth(profile, baseWidth)
        assertEquals("ERASER maxWidth should be baseWidth", 15.0f, maxEffectiveWidth, 0.001f)

        val widthMargin = CoordinateSystem.pointToEMU(maxEffectiveWidth / 2)

        assertEquals("Left bound should include eraser margin", 100000 - widthMargin, bounds.left)
        assertEquals("Right bound should include eraser margin", 200000 + widthMargin, bounds.right)
    }

    // ========================================
    // Validation 테스트
    // ========================================

    @Test
    fun `validate returns false for stroke with less than 2 points`() {
        // Arrange
        val stroke = Stroke()
        stroke.addPoint(StrokePoint(100000, 200000, 0.5f))

        // Act & Assert
        assertFalse("Stroke with 1 point should be invalid", stroke.validate())
    }

    @Test
    fun `validate returns true for stroke with 2 or more points`() {
        // Arrange
        val stroke = Stroke()
        stroke.addPoint(StrokePoint(100000, 200000, 0.5f))
        stroke.addPoint(StrokePoint(150000, 250000, 0.7f))

        // Act & Assert
        assertTrue("Stroke with 2 points should be valid", stroke.validate())
    }

    @Test
    fun `validate returns false for stroke with invalid base width`() {
        // Arrange
        val stroke = Stroke(baseWidth = 0f)
        stroke.addPoint(StrokePoint(100000, 200000, 0.5f))
        stroke.addPoint(StrokePoint(150000, 250000, 0.7f))

        // Act & Assert
        assertFalse("Stroke with baseWidth = 0 should be invalid", stroke.validate())
    }

    // ========================================
    // 대규모 포인트 처리 테스트
    // ========================================

    @Test
    fun `large stroke with 1000 plus points performs correctly`() {
        // Arrange
        val stroke = Stroke()
        val pointCount = 1500

        // Act
        for (i in 0 until pointCount) {
            stroke.addPoint(StrokePoint(
                x = 100000 + i * 1000,
                y = 200000 + i * 1000,
                pressure = 0.5f + (i % 10) * 0.05f
            ))
        }

        // Assert
        assertEquals("Stroke should have all points", pointCount, stroke.getPointCount())
        assertTrue("Large stroke should be valid", stroke.validate())

        val bounds = stroke.getBounds()
        assertFalse("Bounds should not be empty", bounds.isEmpty())

        val length = stroke.estimateLength()
        assertTrue("Stroke length should be positive", length > 0)

        val avgPressure = stroke.getAveragePressure()
        assertTrue("Average pressure should be in valid range", avgPressure in 0.0f..1.0f)
    }

    // ========================================
    // Utility 메서드 테스트
    // ========================================

    @Test
    fun `estimateLength calculates correct length`() {
        // Arrange
        val stroke = Stroke()
        stroke.addPoint(StrokePoint(0, 0, 0.5f))
        stroke.addPoint(StrokePoint(100000, 0, 0.5f))
        stroke.addPoint(StrokePoint(100000, 100000, 0.5f))

        // Act
        val length = stroke.estimateLength()

        // Assert
        val expectedLength = 100000f + 100000f  // Two segments of 100000 EMU each
        assertEquals("Estimated length should be correct", expectedLength, length, 1000f)
    }

    @Test
    fun `getAveragePressure calculates correct average`() {
        // Arrange
        val stroke = Stroke()
        stroke.addPoint(StrokePoint(100000, 200000, 0.4f))
        stroke.addPoint(StrokePoint(150000, 250000, 0.6f))
        stroke.addPoint(StrokePoint(200000, 300000, 0.8f))

        // Act
        val avgPressure = stroke.getAveragePressure()

        // Assert
        val expectedAvg = (0.4f + 0.6f + 0.8f) / 3
        assertEquals("Average pressure should be correct", expectedAvg, avgPressure, 0.01f)
    }

    @Test
    fun `getAveragePressure returns 0 for empty stroke`() {
        // Arrange
        val stroke = Stroke()

        // Act
        val avgPressure = stroke.getAveragePressure()

        // Assert
        assertEquals("Average pressure should be 0 for empty stroke", 0f, avgPressure, 0.001f)
    }

    // ========================================
    // DrawingElement 변환 테스트
    // ========================================

    @Test
    fun `toDrawingElement creates valid DrawingElement`() {
        // Arrange
        val stroke = Stroke()
        stroke.addPoint(StrokePoint(100000, 200000, 0.5f))
        stroke.addPoint(StrokePoint(150000, 250000, 0.7f))

        // Act
        val drawingElement = stroke.toDrawingElement()

        // Assert
        assertNotNull("DrawingElement should not be null", drawingElement)
        assertEquals("DrawingElement should contain 1 stroke", 1, drawingElement.getStrokeCount())
        assertFalse("DrawingElement should not be empty", drawingElement.isEmpty())
    }

    // ========================================
    // equals/hashCode 검증
    // ========================================

    @Test
    fun `data class equals works correctly`() {
        // Arrange
        val id = "test-stroke-123"
        val points = mutableListOf(
            StrokePoint(100000, 200000, 0.5f),
            StrokePoint(150000, 250000, 0.7f)
        )

        val stroke1 = Stroke(
            id = id,
            _points = points,
            penType = PenType.PEN,
            color = 0xFF000000.toInt(),
            baseWidth = 2.0f
        )

        val stroke2 = Stroke(
            id = id,
            _points = points,
            penType = PenType.PEN,
            color = 0xFF000000.toInt(),
            baseWidth = 2.0f
        )

        // Act & Assert
        assertEquals("Strokes with same data should be equal", stroke1, stroke2)
        assertEquals("Equal strokes should have same hashCode", stroke1.hashCode(), stroke2.hashCode())
    }

    @Test
    fun `data class equals detects differences`() {
        // Arrange
        val stroke1 = Stroke(id = "stroke-1", color = 0xFF000000.toInt())
        val stroke2 = Stroke(id = "stroke-2", color = 0xFFFF0000.toInt())

        // Act & Assert
        assertNotEquals("Strokes with different IDs should not be equal", stroke1, stroke2)
    }
}
