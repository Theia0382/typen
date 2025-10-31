package com.starpiece.docunote.domain.document.model

import com.starpiece.docunote.BaseTest
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test

/**
 * Run 도메인 모델 테스트 - 텍스트 작업 (Text Operations)
 *
 * 테스트 범위:
 * - TextFormat 적용
 * - 텍스트 삽입
 * - 텍스트 삭제
 */
class RunTextOperationsTest : BaseTest() {

    private lateinit var run: Run

    @Before
    fun setUp() {
        run = Run(text = "Hello World", format = TextFormat())
    }

    // ============================
    // TextFormat 적용 테스트
    // ============================

    @Test
    fun `format property is mutable`() {
        // Arrange
        val newFormat = TextFormat(bold = true, italic = true)

        // Act
        run.format = newFormat

        // Assert
        assertTrue(run.format.bold)
        assertTrue(run.format.italic)
    }

    @Test
    fun `format copy creates independent instance`() {
        // Arrange
        val originalFormat = TextFormat(bold = true)

        // Act - Create modified copy
        val copiedFormat = originalFormat.copy(bold = false, italic = true)

        // Assert - Copy has different values
        assertFalse(copiedFormat.bold)
        assertTrue(copiedFormat.italic)
        assertTrue(originalFormat.bold)
        assertFalse(originalFormat.italic)
    }

    @Test
    fun `run with different formats are not equal`() {
        // Arrange
        val format1 = TextFormat(bold = true)
        val format2 = TextFormat(italic = true)

        // Act & Assert
        assertNotEquals(format1, format2)
    }

    // ============================
    // 텍스트 삽입 테스트
    // ============================

    @Test
    fun `insertText at start prepends text`() {
        // Arrange
        run = Run(text = "World")

        // Act
        run.insertText(0, "Hello ")

        // Assert
        assertEquals("Hello World", run.text)
    }

    @Test
    fun `insertText at middle inserts correctly`() {
        // Arrange
        run = Run(text = "HelloWorld")

        // Act
        run.insertText(5, " ")

        // Assert
        assertEquals("Hello World", run.text)
    }

    @Test
    fun `insertText at end appends text`() {
        // Arrange
        run = Run(text = "Hello")

        // Act
        run.insertText(5, " World")

        // Assert
        assertEquals("Hello World", run.text)
    }

    @Test
    fun `insertText with Korean characters`() {
        // Arrange
        run = Run(text = "안녕")

        // Act
        run.insertText(2, "하세요")

        // Assert
        assertEquals("안녕하세요", run.text)
    }

    @Test
    fun `insertText with emoji`() {
        // Arrange
        run = Run(text = "Hello")

        // Act
        run.insertText(5, " 👋")

        // Assert
        assertEquals("Hello 👋", run.text)
    }

    @Test
    fun `insertText with empty string does nothing`() {
        // Arrange
        val originalText = run.text

        // Act
        run.insertText(5, "")

        // Assert
        assertEquals(originalText, run.text)
    }

    @Test
    fun `insertText at invalid offset throws exception`() {
        // Arrange
        run = Run(text = "Hello")

        // Act & Assert - Negative offset
        assertThrows(IllegalArgumentException::class.java) {
            run.insertText(-1, "Test")
        }

        // Act & Assert - Offset beyond length
        assertThrows(IllegalArgumentException::class.java) {
            run.insertText(10, "Test")
        }
    }

    // ============================
    // 텍스트 삭제 테스트
    // ============================

    @Test
    fun `deleteText removes characters correctly`() {
        // Arrange
        run = Run(text = "Hello World")

        // Act
        run.deleteText(5, 11) // Remove " World"

        // Assert
        assertEquals("Hello", run.text)
    }

    @Test
    fun `deleteText at start`() {
        // Arrange
        run = Run(text = "Hello World")

        // Act
        run.deleteText(0, 6) // Remove "Hello "

        // Assert
        assertEquals("World", run.text)
    }

    @Test
    fun `deleteText in middle`() {
        // Arrange
        run = Run(text = "Hello Beautiful World")

        // Act
        // Remove " Beautiful " (including both spaces)
        // Indices: "Hello"(0-4) + " Beautiful "(5-15) + "World"(16-20)
        // deleteText(5, 16) removes from index 5 (inclusive) to 16 (exclusive)
        run.deleteText(5, 16)

        // Assert
        // Result: "Hello" + "World" (no space between)
        assertEquals("HelloWorld", run.text)
    }

    @Test
    fun `deleteText at end`() {
        // Arrange
        run = Run(text = "Hello World")

        // Act
        run.deleteText(5, 11) // Remove " World"

        // Assert
        assertEquals("Hello", run.text)
    }

    @Test
    fun `deleteText entire text results in empty run`() {
        // Arrange
        run = Run(text = "Delete me")

        // Act
        run.deleteText(0, 9)

        // Assert
        assertEquals("", run.text)
    }

    @Test
    fun `deleteText with Korean characters`() {
        // Arrange
        run = Run(text = "안녕하세요")

        // Act
        run.deleteText(2, 5) // Remove "하세요"

        // Assert
        assertEquals("안녕", run.text)
    }

    @Test
    fun `deleteText with invalid range throws exception`() {
        // Arrange
        run = Run(text = "Hello")

        // Act & Assert - Negative start
        assertThrows(IllegalArgumentException::class.java) {
            run.deleteText(-1, 3)
        }

        // Act & Assert - End beyond length
        assertThrows(IllegalArgumentException::class.java) {
            run.deleteText(0, 10)
        }

        // Act & Assert - Start >= End
        assertThrows(IllegalArgumentException::class.java) {
            run.deleteText(3, 3)
        }

        assertThrows(IllegalArgumentException::class.java) {
            run.deleteText(3, 2)
        }
    }
}
