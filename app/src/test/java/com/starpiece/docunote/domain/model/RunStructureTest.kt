package com.starpiece.docunote.domain.document.model

import com.starpiece.docunote.BaseTest
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test

/**
 * Run 도메인 모델 테스트 - 구조 작업 (Structure Operations)
 *
 * 테스트 범위:
 * - Run 분할
 * - Run 병합
 * - Parent reference
 * - Run 검증
 */
class RunStructureTest : BaseTest() {

    private lateinit var run: Run

    @Before
    fun setUp() {
        run = Run(text = "Hello World", format = TextFormat())
    }

    // ============================
    // Run 분할 테스트
    // ============================

    @Test
    fun `split creates two runs with matching format`() {
        // Arrange
        val format = TextFormat(bold = true, italic = true)
        run = Run(text = "HelloWorld", format = format)

        // Act
        val newRun = run.split(5)

        // Assert
        assertEquals("Hello", run.text)
        assertEquals("World", newRun.text)
        assertEquals(format.bold, newRun.format.bold)
        assertEquals(format.italic, newRun.format.italic)
    }

    @Test
    fun `split preserves text correctly`() {
        // Arrange
        run = Run(text = "0123456789")

        // Act
        val newRun = run.split(5)

        // Assert
        assertEquals("01234", run.text)
        assertEquals("56789", newRun.text)
    }

    @Test
    fun `split at different positions`() {
        // Arrange
        run = Run(text = "ABCDEFGH")

        // Act - Split at position 2
        val run2 = run.split(2)

        // Assert
        assertEquals("AB", run.text)
        assertEquals("CDEFGH", run2.text)

        // Act - Split run2 at position 2
        val run3 = run2.split(2)

        // Assert
        assertEquals("CD", run2.text)
        assertEquals("EFGH", run3.text)
    }

    @Test
    fun `split with Korean text`() {
        // Arrange
        run = Run(text = "안녕하세요")

        // Act
        val newRun = run.split(2)

        // Assert
        assertEquals("안녕", run.text)
        assertEquals("하세요", newRun.text)
    }

    @Test
    fun `split at invalid offset throws exception`() {
        // Arrange
        run = Run(text = "Hello")

        // Act & Assert - Offset at start (0)
        assertThrows(IllegalArgumentException::class.java) {
            run.split(0)
        }

        // Act & Assert - Offset at end (length)
        assertThrows(IllegalArgumentException::class.java) {
            run.split(5)
        }

        // Act & Assert - Offset beyond length
        assertThrows(IllegalArgumentException::class.java) {
            run.split(10)
        }

        // Act & Assert - Negative offset
        assertThrows(IllegalArgumentException::class.java) {
            run.split(-1)
        }
    }

    @Test
    fun `split does not affect original format object`() {
        // Arrange
        val originalFormat = TextFormat(bold = true)
        run = Run(text = "HelloWorld", format = originalFormat)

        // Act
        val newRun = run.split(5)

        // Modify new run's format
        newRun.format = newRun.format.copy(italic = true)

        // Assert - Original format should be unchanged
        assertFalse(originalFormat.italic)
        assertTrue(newRun.format.italic)
    }

    // ============================
    // Run 병합 테스트
    // ============================

    @Test
    fun `canMergeWith returns true for same format`() {
        // Arrange
        val format = TextFormat(bold = true, fontSize = 24)
        val run1 = Run(text = "Hello", format = format)
        val run2 = Run(text = " World", format = format.copy())

        // Act & Assert
        assertTrue(run1.canMergeWith(run2))
    }

    @Test
    fun `canMergeWith returns false for different bold`() {
        // Arrange
        val run1 = Run(text = "Hello", format = TextFormat(bold = true))
        val run2 = Run(text = "World", format = TextFormat(bold = false))

        // Act & Assert
        assertFalse(run1.canMergeWith(run2))
    }

    @Test
    fun `canMergeWith returns false for different italic`() {
        // Arrange
        val run1 = Run(text = "Hello", format = TextFormat(italic = true))
        val run2 = Run(text = "World", format = TextFormat(italic = false))

        // Act & Assert
        assertFalse(run1.canMergeWith(run2))
    }

    @Test
    fun `canMergeWith returns false for different fontSize`() {
        // Arrange
        val run1 = Run(text = "Hello", format = TextFormat(fontSize = 20))
        val run2 = Run(text = "World", format = TextFormat(fontSize = 24))

        // Act & Assert
        assertFalse(run1.canMergeWith(run2))
    }

    @Test
    fun `mergeWith combines text correctly`() {
        // Arrange
        val format = TextFormat()
        val run1 = Run(text = "Hello", format = format)
        val run2 = Run(text = " World", format = format.copy())

        // Act
        run1.mergeWith(run2)

        // Assert
        assertEquals("Hello World", run1.text)
    }

    @Test
    fun `mergeWith preserves format`() {
        // Arrange
        val format = TextFormat(bold = true, italic = true)
        val run1 = Run(text = "Hello", format = format)
        val run2 = Run(text = " World", format = format.copy())

        // Act
        run1.mergeWith(run2)

        // Assert
        assertTrue(run1.format.bold)
        assertTrue(run1.format.italic)
    }

    @Test
    fun `mergeWith with empty run`() {
        // Arrange
        val format = TextFormat()
        val run1 = Run(text = "Hello", format = format)
        val run2 = Run(text = "", format = format.copy())

        // Act
        run1.mergeWith(run2)

        // Assert
        assertEquals("Hello", run1.text)
    }

    @Test
    fun `mergeWith with Korean text`() {
        // Arrange
        val format = TextFormat()
        val run1 = Run(text = "안녕", format = format)
        val run2 = Run(text = "하세요", format = format.copy())

        // Act
        run1.mergeWith(run2)

        // Assert
        assertEquals("안녕하세요", run1.text)
    }

    @Test
    fun `mergeWith with incompatible format throws exception`() {
        // Arrange
        val run1 = Run(text = "Hello", format = TextFormat(bold = true))
        val run2 = Run(text = "World", format = TextFormat(italic = true))

        // Act & Assert
        assertThrows(IllegalArgumentException::class.java) {
            run1.mergeWith(run2)
        }
    }

    // ============================
    // Parent reference 테스트
    // ============================

    @Test
    fun `parent paragraph reference is maintained`() {
        // Arrange
        val paragraph = Paragraph()
        run = Run(text = "Test")

        // Act
        paragraph.addElement(run)

        // Assert
        assertEquals(paragraph, run.parentParagraph)
    }

    @Test
    fun `parent reference cleared on removal`() {
        // Arrange
        val paragraph = Paragraph()
        run = Run(text = "Test")
        paragraph.addElement(run)

        // Act
        paragraph.removeElement(run)

        // Assert
        assertNull(run.parentParagraph)
    }

    // ============================
    // Run 검증 테스트
    // ============================

    @Test
    fun `validate returns true for valid run`() {
        // Arrange
        val validRun = Run(text = "Valid content")

        // Act & Assert
        assertTrue(validRun.validate())
    }

    @Test
    fun `validate returns true for empty run`() {
        // Arrange
        val emptyRun = Run(text = "")

        // Act & Assert
        assertTrue(emptyRun.validate())
    }
}
