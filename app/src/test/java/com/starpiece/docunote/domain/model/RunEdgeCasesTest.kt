package com.starpiece.docunote.domain.document.model

import com.starpiece.docunote.BaseTest
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test

/**
 * Run 도메인 모델 테스트 - 엣지 케이스 (Edge Cases)
 *
 * 테스트 범위:
 * - 빈 Run 처리
 * - 특수문자 처리
 * - 복잡한 시나리오
 */
class RunEdgeCasesTest : BaseTest() {

    private lateinit var run: Run

    @Before
    fun setUp() {
        run = Run(text = "Hello World", format = TextFormat())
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
