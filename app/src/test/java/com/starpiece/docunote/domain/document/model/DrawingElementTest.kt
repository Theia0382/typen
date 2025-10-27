package com.starpiece.docunote.domain.document.model

import com.starpiece.docunote.domain.handwriting.model.PenType
import com.starpiece.docunote.domain.handwriting.model.Stroke
import com.starpiece.docunote.domain.handwriting.model.StrokePoint
import com.starpiece.docunote.domain.layout.CoordinateSystem
import com.starpiece.docunote.domain.layout.model.RectEMU
import org.junit.Assert.*
import org.junit.Test

/**
 * DrawingElement 단위 테스트
 *
 * 테스트 범위:
 * - DrawingElement 생성
 * - Stroke 리스트 관리 (추가/제거/clear)
 * - 경계 박스 계산
 * - 직렬화/역직렬화
 * - 빈 DrawingElement 처리
 * - equals/hashCode 검증
 */
class DrawingElementTest {

    private fun createTestStroke(
        startX: Int,
        startY: Int,
        pointCount: Int = 3,
        penType: PenType = PenType.PEN
    ): Stroke {
        val stroke = Stroke(penType = penType)
        repeat(pointCount) { i ->
            stroke.addPoint(StrokePoint(
                x = startX + i * 100000,
                y = startY + i * 100000,
                pressure = 0.5f + i * 0.1f
            ))
        }
        return stroke
    }

    // ========================================
    // DrawingElement 생성 테스트
    // ========================================

    @Test
    fun `DrawingElement creation with default parameters`() {
        // Act
        val element = DrawingElement()

        // Assert
        assertNotNull("DrawingElement ID should not be null", element.id)
        assertTrue("DrawingElement should be empty initially", element.isEmpty())
        assertEquals("Empty element should have 0 strokes", 0, element.getStrokeCount())
        assertEquals("Empty element should have 0 total points", 0, element.getTotalPointCount())
        assertTrue("Empty element bounds should be empty", element.bounds.isEmpty())
    }

    @Test
    fun `DrawingElement creation with custom ID`() {
        // Arrange
        val customId = "test-drawing-123"

        // Act
        val element = DrawingElement(id = customId)

        // Assert
        assertEquals("Custom ID should match", customId, element.id)
    }

    // ========================================
    // Stroke 리스트 관리 테스트
    // ========================================

    @Test
    fun `addStroke adds stroke and updates bounds`() {
        // Arrange
        val element = DrawingElement()
        val stroke = createTestStroke(startX = 100000, startY = 200000, pointCount = 3)

        // Act
        element.addStroke(stroke)

        // Assert
        assertEquals("Element should have 1 stroke", 1, element.getStrokeCount())
        assertFalse("Element should not be empty", element.isEmpty())
        assertEquals("Total point count should match", 3, element.getTotalPointCount())
        assertFalse("Bounds should not be empty after adding stroke", element.bounds.isEmpty())
    }

    @Test
    fun `addStroke with multiple strokes updates bounds correctly`() {
        // Arrange
        val element = DrawingElement()
        val stroke1 = createTestStroke(startX = 100000, startY = 200000, pointCount = 2)
        val stroke2 = createTestStroke(startX = 500000, startY = 600000, pointCount = 2)

        // Act
        element.addStroke(stroke1)
        element.addStroke(stroke2)

        // Assert
        assertEquals("Element should have 2 strokes", 2, element.getStrokeCount())
        assertEquals("Total point count should be 4", 4, element.getTotalPointCount())

        val bounds = element.bounds
        assertTrue("Bounds should contain all strokes", bounds.left <= 100000)
        assertTrue("Bounds should contain all strokes", bounds.right >= 600000)
    }

    @Test(expected = IllegalArgumentException::class)
    fun `addStroke throws when stroke is invalid`() {
        // Arrange
        val element = DrawingElement()
        val invalidStroke = Stroke()  // Empty stroke, invalid (needs at least 2 points)

        // Act & Assert
        element.addStroke(invalidStroke)
    }

    @Test
    fun `removeStroke removes stroke and updates bounds`() {
        // Arrange
        val element = DrawingElement()
        val stroke1 = createTestStroke(startX = 100000, startY = 200000)
        val stroke2 = createTestStroke(startX = 500000, startY = 600000)

        element.addStroke(stroke1)
        element.addStroke(stroke2)

        // Act
        val removed = element.removeStroke(stroke1)

        // Assert
        assertTrue("removeStroke should return true when stroke is removed", removed)
        assertEquals("Element should have 1 stroke after removal", 1, element.getStrokeCount())
        assertEquals("Element should contain stroke2", stroke2, element.strokes[0])

        // Bounds should be updated
        val bounds = element.bounds
        assertTrue("Bounds should be updated after removal", bounds.left >= 500000 - 100000)
    }

    @Test
    fun `removeStroke returns false when stroke not found`() {
        // Arrange
        val element = DrawingElement()
        val stroke1 = createTestStroke(startX = 100000, startY = 200000)
        val stroke2 = createTestStroke(startX = 500000, startY = 600000)

        element.addStroke(stroke1)

        // Act
        val removed = element.removeStroke(stroke2)

        // Assert
        assertFalse("removeStroke should return false when stroke not found", removed)
        assertEquals("Element should still have 1 stroke", 1, element.getStrokeCount())
    }

    @Test
    fun `clearStrokes removes all strokes and resets bounds`() {
        // Arrange
        val element = DrawingElement()
        element.addStroke(createTestStroke(100000, 200000))
        element.addStroke(createTestStroke(500000, 600000))

        // Act
        element.clearStrokes()

        // Assert
        assertTrue("Element should be empty after clearStrokes", element.isEmpty())
        assertEquals("Element should have 0 strokes", 0, element.getStrokeCount())
        assertEquals("Total point count should be 0", 0, element.getTotalPointCount())
        assertTrue("Bounds should be empty after clearStrokes", element.bounds.isEmpty())
    }

    // ========================================
    // 불변성 검증
    // ========================================

    @Test
    fun `strokes list is immutable - returns copy`() {
        // Arrange
        val element = DrawingElement()
        element.addStroke(createTestStroke(100000, 200000))

        // Act
        val strokesList1 = element.strokes
        val strokesList2 = element.strokes

        // Assert
        assertNotSame("strokes property should return different list instances", strokesList1, strokesList2)
        assertEquals("Both lists should have same content", strokesList1.size, strokesList2.size)

        // Verify we cannot modify the returned list
        try {
            (strokesList1 as MutableList).clear()
            fail("Returned list should be immutable")
        } catch (e: UnsupportedOperationException) {
            // Expected - list is immutable
        } catch (e: ClassCastException) {
            // Also acceptable - not a MutableList
        }
    }

    // ========================================
    // 경계 박스 계산 테스트
    // ========================================

    @Test
    fun `bounds calculation includes all strokes`() {
        // Arrange
        val element = DrawingElement()

        // Stroke 1: (100000, 200000) to (300000, 400000)
        val stroke1 = Stroke(baseWidth = 2.0f)
        stroke1.addPoint(StrokePoint(100000, 200000, 0.5f))
        stroke1.addPoint(StrokePoint(300000, 400000, 0.7f))

        // Stroke 2: (500000, 100000) to (700000, 300000)
        val stroke2 = Stroke(baseWidth = 2.0f)
        stroke2.addPoint(StrokePoint(500000, 100000, 0.5f))
        stroke2.addPoint(StrokePoint(700000, 300000, 0.7f))

        // Act
        element.addStroke(stroke1)
        element.addStroke(stroke2)

        // Assert
        val bounds = element.bounds
        val margin = CoordinateSystem.pointToEMU(2.0f / 2)

        assertEquals("Left bound should be minimum X with margin", 100000 - margin, bounds.left)
        assertEquals("Top bound should be minimum Y with margin", 100000 - margin, bounds.top)
        assertEquals("Right bound should be maximum X with margin", 700000 + margin, bounds.right)
        assertEquals("Bottom bound should be maximum Y with margin", 400000 + margin, bounds.bottom)
    }

    @Test
    fun `bounds are empty for empty DrawingElement`() {
        // Arrange
        val element = DrawingElement()

        // Act
        val bounds = element.bounds

        // Assert
        assertTrue("Bounds should be empty for empty DrawingElement", bounds.isEmpty())
    }

    // ========================================
    // Validation 테스트
    // ========================================

    @Test
    fun `validate returns false for empty DrawingElement`() {
        // Arrange
        val element = DrawingElement()

        // Act & Assert
        assertFalse("Empty DrawingElement should be invalid", element.validate())
    }

    @Test
    fun `validate returns true for DrawingElement with valid strokes`() {
        // Arrange
        val element = DrawingElement()
        element.addStroke(createTestStroke(100000, 200000))

        // Act & Assert
        assertTrue("DrawingElement with valid stroke should be valid", element.validate())
    }

    // ========================================
    // 직렬화/역직렬화 테스트
    // ========================================

    @Test
    fun `toJson serializes DrawingElement correctly`() {
        // Arrange
        val element = DrawingElement(id = "test-element-123")
        element.addStroke(createTestStroke(100000, 200000))

        // Act
        val json = element.toJson()

        // Assert
        assertNotNull("JSON should not be null", json)
        assertTrue("JSON should contain element ID", json.contains("test-element-123"))
        assertTrue("JSON should contain strokes", json.contains("strokes"))
    }

    @Test
    fun `fromJson deserializes DrawingElement correctly`() {
        // Arrange
        val original = DrawingElement(id = "test-element-456")
        original.addStroke(createTestStroke(100000, 200000, pointCount = 2))

        val json = original.toJson()

        // Act
        val deserialized = DrawingElement.fromJson(json)

        // Assert
        assertEquals("Deserialized ID should match", original.id, deserialized.id)
        assertEquals("Deserialized stroke count should match", original.getStrokeCount(), deserialized.getStrokeCount())
        assertEquals("Deserialized total points should match", original.getTotalPointCount(), deserialized.getTotalPointCount())
    }

    @Test
    fun `serialization round-trip preserves data`() {
        // Arrange
        val original = DrawingElement()
        original.addStroke(createTestStroke(100000, 200000, pointCount = 3))
        original.addStroke(createTestStroke(500000, 600000, pointCount = 4))

        // Act
        val json = original.toJson()
        val restored = DrawingElement.fromJson(json)

        // Assert
        assertEquals("ID should be preserved", original.id, restored.id)
        assertEquals("Stroke count should be preserved", original.getStrokeCount(), restored.getStrokeCount())
        assertEquals("Total point count should be preserved", original.getTotalPointCount(), restored.getTotalPointCount())

        // Verify strokes content
        for (i in 0 until original.getStrokeCount()) {
            val originalStroke = original.strokes[i]
            val restoredStroke = restored.strokes[i]

            assertEquals("Stroke point count should match", originalStroke.getPointCount(), restoredStroke.getPointCount())
            assertEquals("Stroke pen type should match", originalStroke.penType, restoredStroke.penType)
            assertEquals("Stroke color should match", originalStroke.color, restoredStroke.color)
        }
    }

    // ========================================
    // equals/hashCode 검증
    // ========================================

    @Test
    fun `data class equals works correctly for same data`() {
        // Arrange
        val id = "test-element-789"
        val strokes = mutableListOf(createTestStroke(100000, 200000))
        val bounds = RectEMU(100000, 200000, 300000, 400000)

        val element1 = DrawingElement(id = id, _strokes = strokes, bounds = bounds)
        val element2 = DrawingElement(id = id, _strokes = strokes, bounds = bounds)

        // Act & Assert
        assertEquals("DrawingElements with same data should be equal", element1, element2)
        assertEquals("Equal DrawingElements should have same hashCode", element1.hashCode(), element2.hashCode())
    }

    @Test
    fun `data class equals detects differences`() {
        // Arrange
        val element1 = DrawingElement(id = "element-1")
        val element2 = DrawingElement(id = "element-2")

        // Act & Assert
        assertNotEquals("DrawingElements with different IDs should not be equal", element1, element2)
    }

    // ========================================
    // Utility 메서드 테스트
    // ========================================

    @Test
    fun `getTotalPointCount sums all stroke points`() {
        // Arrange
        val element = DrawingElement()
        element.addStroke(createTestStroke(100000, 200000, pointCount = 3))
        element.addStroke(createTestStroke(500000, 600000, pointCount = 5))
        element.addStroke(createTestStroke(900000, 1000000, pointCount = 2))

        // Act
        val totalPoints = element.getTotalPointCount()

        // Assert
        assertEquals("Total point count should be sum of all stroke points", 10, totalPoints)
    }

    @Test
    fun `isEmpty returns correct values`() {
        // Arrange
        val element = DrawingElement()

        // Assert - Initially empty
        assertTrue("New DrawingElement should be empty", element.isEmpty())

        // Act - Add stroke
        element.addStroke(createTestStroke(100000, 200000))

        // Assert - Not empty anymore
        assertFalse("DrawingElement with strokes should not be empty", element.isEmpty())

        // Act - Clear strokes
        element.clearStrokes()

        // Assert - Empty again
        assertTrue("DrawingElement should be empty after clearStrokes", element.isEmpty())
    }
}
