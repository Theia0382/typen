package com.starpiece.docunote.domain.handwriting.model

import org.junit.Assert.*
import org.junit.Test

/**
 * PenConfig 단위 테스트
 *
 * 테스트 범위:
 * - 기본 PenConfig 생성
 * - 커스텀 색상 및 굵기 설정
 * - PenConfig 불변성 검증
 * - 유효하지 않은 값 처리 (음수 굵기, 잘못된 색상)
 * - equals/hashCode 검증
 */
class PenConfigTest {

    // ========================================
    // 기본 PenConfig 생성 테스트
    // ========================================

    @Test
    fun `default PenConfig has correct values`() {
        // Act
        val config = PenConfig.default()

        // Assert
        assertEquals("Default pen type should be PEN", PenType.PEN, config.penType)
        assertEquals("Default color should be black", 0xFF000000.toInt(), config.color)
        assertEquals("Default base width should be 2.0f", 2.0f, config.baseWidth, 0.001f)
        assertEquals("Default min width should be 1.0f", 1.0f, config.minWidth, 0.001f)
        assertEquals("Default max width should be 4.0f", 4.0f, config.maxWidth, 0.001f)
        assertEquals("Default alpha should be 255", 255, config.alpha)
        assertTrue("Default config should be valid", config.validate())
    }

    @Test
    fun `highlighter preset has correct values`() {
        // Act
        val config = PenConfig.highlighter()

        // Assert
        assertEquals("Highlighter pen type should be HIGHLIGHTER", PenType.HIGHLIGHTER, config.penType)
        assertEquals("Highlighter color should be yellow", HighlighterColors.YELLOW, config.color)
        assertEquals("Highlighter base width should be 10.0f", 10.0f, config.baseWidth, 0.001f)
        assertEquals("Highlighter min width should be 10.0f", 10.0f, config.minWidth, 0.001f)
        assertEquals("Highlighter max width should be 10.0f", 10.0f, config.maxWidth, 0.001f)
        assertEquals("Highlighter alpha should be 128", 128, config.alpha)
        assertTrue("Highlighter config should be valid", config.validate())
    }

    @Test
    fun `pressurePen preset has correct values`() {
        // Act
        val config = PenConfig.pressurePen()

        // Assert
        assertEquals("Pressure pen type should be PRESSURE_PEN", PenType.PRESSURE_PEN, config.penType)
        assertEquals("Pressure pen color should be black", 0xFF000000.toInt(), config.color)
        assertEquals("Pressure pen base width should be 2.0f", 2.0f, config.baseWidth, 0.001f)
        assertEquals("Pressure pen min width should be 1.0f", 1.0f, config.minWidth, 0.001f)
        assertEquals("Pressure pen max width should be 4.0f", 4.0f, config.maxWidth, 0.001f)
        assertEquals("Pressure pen alpha should be 255", 255, config.alpha)
        assertTrue("Pressure pen config should be valid", config.validate())
    }

    // ========================================
    // 커스텀 색상 및 굵기 설정 테스트
    // ========================================

    @Test
    fun `withColor creates new config with different color`() {
        // Arrange
        val original = PenConfig.default()
        val newColor = 0xFFFF0000.toInt()  // Red

        // Act
        val modified = original.withColor(newColor)

        // Assert
        assertNotSame("withColor should return new instance", original, modified)
        assertEquals("Original config should not change", 0xFF000000.toInt(), original.color)
        assertEquals("Modified config should have new color", newColor, modified.color)
        assertEquals("Other properties should remain same", original.penType, modified.penType)
        assertEquals("Other properties should remain same", original.baseWidth, modified.baseWidth, 0.001f)
    }

    @Test
    fun `withWidth creates new config with different width`() {
        // Arrange
        val original = PenConfig.default()
        val newWidth = 5.0f

        // Act
        val modified = original.withWidth(newWidth)

        // Assert
        assertNotSame("withWidth should return new instance", original, modified)
        assertEquals("Original config should not change", 2.0f, original.baseWidth, 0.001f)
        assertEquals("Modified config should have new width", newWidth, modified.baseWidth, 0.001f)
        assertEquals("Other properties should remain same", original.penType, modified.penType)
        assertEquals("Other properties should remain same", original.color, modified.color)
    }

    @Test
    fun `withPenType creates new config with different pen type and defaults`() {
        // Arrange
        val original = PenConfig.default()

        // Act
        val modified = original.withPenType(PenType.HIGHLIGHTER)

        // Assert
        assertNotSame("withPenType should return new instance", original, modified)
        assertEquals("Original config should not change", PenType.PEN, original.penType)
        assertEquals("Modified config should have new pen type", PenType.HIGHLIGHTER, modified.penType)
        assertEquals("Modified config should use pen type default width",
            PenType.HIGHLIGHTER.getDefaultWidth(), modified.baseWidth, 0.001f)
        assertEquals("Modified config should use pen type default alpha",
            PenType.HIGHLIGHTER.getAlpha(), modified.alpha)
    }

    @Test
    fun `withAlpha creates new config with different alpha`() {
        // Arrange
        val original = PenConfig.default()
        val newAlpha = 128

        // Act
        val modified = original.withAlpha(newAlpha)

        // Assert
        assertNotSame("withAlpha should return new instance", original, modified)
        assertEquals("Original config should not change", 255, original.alpha)
        assertEquals("Modified config should have new alpha", newAlpha, modified.alpha)
    }

    @Test(expected = IllegalArgumentException::class)
    fun `withAlpha throws when alpha is negative`() {
        // Arrange
        val config = PenConfig.default()

        // Act & Assert
        config.withAlpha(-1)
    }

    @Test(expected = IllegalArgumentException::class)
    fun `withAlpha throws when alpha is above 255`() {
        // Arrange
        val config = PenConfig.default()

        // Act & Assert
        config.withAlpha(256)
    }

    // ========================================
    // PenConfig 불변성 검증
    // ========================================

    @Test
    fun `PenConfig is immutable - with methods return new instances`() {
        // Arrange
        val original = PenConfig.default()

        // Act
        val modified1 = original.withColor(0xFFFF0000.toInt())
        val modified2 = original.withWidth(5.0f)
        val modified3 = original.withAlpha(128)

        // Assert
        assertNotSame("withColor should create new instance", original, modified1)
        assertNotSame("withWidth should create new instance", original, modified2)
        assertNotSame("withAlpha should create new instance", original, modified3)

        // All different instances
        assertNotSame("Each modification should create different instance", modified1, modified2)
        assertNotSame("Each modification should create different instance", modified2, modified3)

        // Original unchanged
        assertEquals("Original should remain unchanged", 0xFF000000.toInt(), original.color)
        assertEquals("Original should remain unchanged", 2.0f, original.baseWidth, 0.001f)
        assertEquals("Original should remain unchanged", 255, original.alpha)
    }

    // ========================================
    // 유효하지 않은 값 처리 테스트
    // ========================================

    @Test
    fun `validate returns false when baseWidth is negative`() {
        // Arrange
        val config = PenConfig(baseWidth = -1.0f)

        // Act & Assert
        assertFalse("Config with negative baseWidth should be invalid", config.validate())
    }

    @Test
    fun `validate returns false when baseWidth is zero`() {
        // Arrange
        val config = PenConfig(baseWidth = 0f)

        // Act & Assert
        assertFalse("Config with zero baseWidth should be invalid", config.validate())
    }

    @Test
    fun `validate returns false when minWidth is negative`() {
        // Arrange
        val config = PenConfig(minWidth = -1.0f)

        // Act & Assert
        assertFalse("Config with negative minWidth should be invalid", config.validate())
    }

    @Test
    fun `validate returns false when maxWidth is less than minWidth`() {
        // Arrange
        val config = PenConfig(minWidth = 5.0f, maxWidth = 3.0f)

        // Act & Assert
        assertFalse("Config with maxWidth < minWidth should be invalid", config.validate())
    }

    @Test
    fun `validate returns true when maxWidth equals minWidth`() {
        // Arrange - Highlighter case: fixed width
        val config = PenConfig(minWidth = 10.0f, maxWidth = 10.0f, baseWidth = 10.0f)

        // Act & Assert
        assertTrue("Config with maxWidth == minWidth should be valid (for fixed width pens)", config.validate())
    }

    @Test
    fun `validate returns false when alpha is negative`() {
        // Arrange
        val config = PenConfig(alpha = -1)

        // Act & Assert
        assertFalse("Config with negative alpha should be invalid", config.validate())
    }

    @Test
    fun `validate returns false when alpha is above 255`() {
        // Arrange
        val config = PenConfig(alpha = 256)

        // Act & Assert
        assertFalse("Config with alpha > 255 should be invalid", config.validate())
    }

    @Test
    fun `validate returns true for valid config`() {
        // Arrange
        val config = PenConfig(
            penType = PenType.PRESSURE_PEN,
            color = 0xFFFF0000.toInt(),
            baseWidth = 3.0f,
            minWidth = 2.0f,
            maxWidth = 5.0f,
            alpha = 200
        )

        // Act & Assert
        assertTrue("Valid config should pass validation", config.validate())
    }

    // ========================================
    // equals/hashCode 검증
    // ========================================

    @Test
    fun `data class equals works correctly for same values`() {
        // Arrange
        val config1 = PenConfig(
            penType = PenType.PEN,
            color = 0xFF000000.toInt(),
            baseWidth = 2.0f,
            minWidth = 1.0f,
            maxWidth = 4.0f,
            alpha = 255
        )

        val config2 = PenConfig(
            penType = PenType.PEN,
            color = 0xFF000000.toInt(),
            baseWidth = 2.0f,
            minWidth = 1.0f,
            maxWidth = 4.0f,
            alpha = 255
        )

        // Act & Assert
        assertEquals("Configs with same values should be equal", config1, config2)
        assertEquals("Equal configs should have same hashCode", config1.hashCode(), config2.hashCode())
    }

    @Test
    fun `data class equals detects differences`() {
        // Arrange
        val config1 = PenConfig(color = 0xFF000000.toInt())
        val config2 = PenConfig(color = 0xFFFF0000.toInt())

        // Act & Assert
        assertNotEquals("Configs with different colors should not be equal", config1, config2)
    }

    @Test
    fun `copy creates independent instance`() {
        // Arrange
        val original = PenConfig.default()

        // Act
        val copied = original.copy(color = 0xFFFF0000.toInt())

        // Assert
        assertNotSame("copy should create new instance", original, copied)
        assertEquals("Original color should not change", 0xFF000000.toInt(), original.color)
        assertEquals("Copied config should have new color", 0xFFFF0000.toInt(), copied.color)
    }

    // ========================================
    // 프리셋 커스터마이징 테스트
    // ========================================

    @Test
    fun `highlighter preset accepts custom color`() {
        // Arrange
        val customColor = 0xFF00FF00.toInt()  // Green

        // Act
        val config = PenConfig.highlighter(color = customColor)

        // Assert
        assertEquals("Highlighter should accept custom color", customColor, config.color)
        assertEquals("Highlighter type should remain", PenType.HIGHLIGHTER, config.penType)
    }

    @Test
    fun `pressurePen preset accepts custom color`() {
        // Arrange
        val customColor = 0xFF0000FF.toInt()  // Blue

        // Act
        val config = PenConfig.pressurePen(color = customColor)

        // Assert
        assertEquals("Pressure pen should accept custom color", customColor, config.color)
        assertEquals("Pressure pen type should remain", PenType.PRESSURE_PEN, config.penType)
    }
}
