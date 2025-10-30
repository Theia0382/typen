package com.starpiece.docunote.domain.document.model

import com.starpiece.docunote.BaseTest
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test

/**
 * Run 도메인 모델 테스트
 *
 * 테스트 범위:
 * - TextFormat 적용
 * - 텍스트 삽입
 * - 텍스트 삭제
 * - Run 분할
 * - Run 병합
 * - 빈 Run 처리
 * - 특수문자/한글 처리
 *
 * .docx 호환성 검증:
 * - Run은 동일한 서식을 가진 텍스트 조각 (w:r)
 * - 서식 변경 시 Run 분할 필요
 * - 동일 서식 Run은 병합 가능
 */
class RunTest : BaseTest() {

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
    // 빈 Run 처리 테스트
    // ============================

    @Test
    fun `empty run is valid`() {
        // Arrange
        val emptyRun = Run(text = "")

        // Act & Assert
        assertTrue(emptyRun.validate())
    }

    @Test
    fun `empty run can receive text`() {
        // Arrange
        val emptyRun = Run(text = "")

        // Act
        emptyRun.insertText(0, "Hello")

        // Assert
        assertEquals("Hello", emptyRun.text)
    }

    @Test
    fun `operations on empty run`() {
        // Arrange
        val emptyRun = Run(text = "")

        // Act - Insert text
        emptyRun.insertText(0, "Test")

        // Assert
        assertEquals("Test", emptyRun.text)

        // Act - Delete all
        emptyRun.deleteText(0, 4)

        // Assert
        assertEquals("", emptyRun.text)
    }

    // ============================
    // 특수문자 처리 테스트
    // ============================

    @Test
    fun `run with newline characters`() {
        // Arrange
        run = Run(text = "Line1\nLine2")

        // Act & Assert
        assertEquals("Line1\nLine2", run.text)
        assertEquals(11, run.text.length)
    }

    @Test
    fun `run with tab characters`() {
        // Arrange
        run = Run(text = "Col1\tCol2")

        // Act & Assert
        assertEquals("Col1\tCol2", run.text)
    }

    @Test
    fun `run with mixed special characters`() {
        // Arrange
        run = Run(text = "Text\twith\nspecial\r\ncharacters")

        // Act & Assert
        assertTrue(run.validate())
        assertTrue(run.text.contains("\t"))
        assertTrue(run.text.contains("\n"))
    }

    @Test
    fun `run with unicode characters`() {
        // Arrange
        run = Run(text = "Unicode: 你好 мир 🌍")

        // Act
        run.insertText(8, " Hello")

        // Assert
        assertTrue(run.text.contains("Hello"))
        assertTrue(run.validate())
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

    // ============================
    // 복잡한 시나리오 테스트
    // ============================

    @Test
    fun `sequential insert and delete operations`() {
        // Arrange
        run = Run(text = "")

        // Act - Multiple inserts
        run.insertText(0, "Hello")
        run.insertText(5, " World")
        run.insertText(11, "!")

        // Assert
        assertEquals("Hello World!", run.text)

        // Act - Delete middle
        run.deleteText(5, 11) // Remove " World"

        // Assert
        assertEquals("Hello!", run.text)
    }

    @Test
    fun `split and merge cycle`() {
        // Arrange
        val format = TextFormat(bold = true)
        run = Run(text = "HelloWorld", format = format)

        // Act - Split
        val run2 = run.split(5)

        // Assert after split
        assertEquals("Hello", run.text)
        assertEquals("World", run2.text)

        // Act - Merge back
        run.mergeWith(run2)

        // Assert after merge
        assertEquals("HelloWorld", run.text)
        assertTrue(run.format.bold)
    }

    @Test
    fun `toString provides useful debug information`() {
        // Arrange
        run = Run(text = "This is a very long text that definitely exceeds twenty characters")

        // Act
        val str = run.toString()

        // Assert
        assertTrue(str.contains("Run"))
        assertTrue(str.contains("text="))
        assertTrue(str.contains("format="))
        // Long text should be truncated
        assertTrue(str.contains("..."))
    }

    @Test
    fun `text property is mutable`() {
        // Arrange
        run = Run(text = "Original")

        // Act
        run.text = "Modified"

        // Assert
        assertEquals("Modified", run.text)
    }

    @Test
    fun `format modification after creation`() {
        // Arrange
        val run = Run(text = "Test", format = TextFormat())

        // Act - Create new format and assign it
        run.format = run.format.copy(bold = true, italic = true, fontSize = 24)

        // Assert
        assertTrue(run.format.bold)
        assertTrue(run.format.italic)
        assertEquals(24, run.format.fontSize)
    }
}
