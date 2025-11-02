package com.starpiece.docunote.domain.document.model

import com.starpiece.docunote.BaseTest
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test

/**
 * Paragraph 기본 연산 테스트
 *
 * Phase 2.5 Stage 3: ParagraphTest 분할 (1/2)
 * 20개 테스트
 *
 * 테스트 범위:
 * - Run 추가/삭제 (15개)
 * - 텍스트 조합 (5개)
 * - Run/Element 조회
 * - 양방향 참조 무결성
 */
class ParagraphBasicOperationsTest : BaseTest() {

    private lateinit var paragraph: Paragraph

    @Before
    fun setUp() {
        paragraph = Paragraph()
    }

    // ============================
    // Run 추가 테스트
    // ============================

    @Test
    fun `addElement increases element count`() {
        // Arrange
        val run = Run(text = "Hello")

        // Act
        paragraph.addElement(run)

        // Assert
        assertEquals(1, paragraph.elements.size)
        assertEquals(run, paragraph.elements[0])
    }

    @Test
    fun `addElement at index inserts at correct position`() {
        // Arrange
        val run1 = Run(text = "First")
        val run2 = Run(text = "Second")
        val run3 = Run(text = "Middle")
        paragraph.addElement(run1)
        paragraph.addElement(run2)

        // Act - Insert at middle
        paragraph.addElement(run3, index = 1)

        // Assert
        assertEquals(3, paragraph.elements.size)
        assertEquals(run1, paragraph.elements[0])
        assertEquals(run3, paragraph.elements[1])
        assertEquals(run2, paragraph.elements[2])
        assertEquals("FirstMiddleSecond", paragraph.getText())
    }

    @Test
    fun `addElement establishes parent reference`() {
        // Arrange
        val run = Run(text = "Hello")

        // Act
        paragraph.addElement(run)

        // Assert
        assertEquals(paragraph, run.parentParagraph)
    }

    @Test
    fun `addElement at invalid index throws exception`() {
        // Arrange
        val run = Run(text = "Test")

        // Act & Assert
        assertThrows(IllegalArgumentException::class.java) {
            paragraph.addElement(run, index = 5)
        }
    }

    @Test
    fun `addElement at negative index throws exception`() {
        // Arrange
        val run = Run(text = "Test")

        // Act & Assert
        assertThrows(IllegalArgumentException::class.java) {
            paragraph.addElement(run, index = -1)
        }
    }

    // ============================
    // Run 삭제 테스트
    // ============================

    @Test
    fun `removeElement decreases element count`() {
        // Arrange
        val run = Run(text = "Hello")
        paragraph.addElement(run)

        // Act
        val removed = paragraph.removeElement(run)

        // Assert
        assertTrue(removed)
        assertEquals(0, paragraph.elements.size)
    }

    @Test
    fun `removeElement clears parent reference`() {
        // Arrange
        val run = Run(text = "Hello")
        paragraph.addElement(run)

        // Act
        paragraph.removeElement(run)

        // Assert
        assertNull(run.parentParagraph)
    }

    @Test
    fun `removeElement with invalid element does nothing`() {
        // Arrange
        val run1 = Run(text = "Exists")
        val run2 = Run(text = "Not exists")
        paragraph.addElement(run1)

        // Act
        val removed = paragraph.removeElement(run2)

        // Assert
        assertFalse(removed)
        assertEquals(1, paragraph.elements.size)
    }

    @Test
    fun `removeElementAt removes correct element`() {
        // Arrange
        val run1 = Run(text = "First")
        val run2 = Run(text = "Second")
        val run3 = Run(text = "Third")
        paragraph.addElement(run1)
        paragraph.addElement(run2)
        paragraph.addElement(run3)

        // Act
        val removed = paragraph.removeElementAt(1)

        // Assert
        assertEquals(run2, removed)
        assertEquals(2, paragraph.elements.size)
        assertEquals("FirstThird", paragraph.getText())
        assertNull((removed as Run).parentParagraph)
    }

    @Test
    fun `removeElementAt with invalid index throws exception`() {
        // Arrange
        val run = Run(text = "Test")
        paragraph.addElement(run)

        // Act & Assert
        assertThrows(IllegalArgumentException::class.java) {
            paragraph.removeElementAt(5)
        }
    }

    // ============================
    // Run 조회 테스트
    // ============================

    @Test
    fun `getRunAt returns correct run`() {
        // Arrange
        val run1 = Run(text = "First")
        val run2 = Run(text = "Second")
        paragraph.addElement(run1)
        paragraph.addElement(run2)

        // Act & Assert
        assertEquals(run1, paragraph.getRunAt(0))
        assertEquals(run2, paragraph.getRunAt(1))
    }

    @Test
    fun `getRunAt with invalid index returns null`() {
        // Arrange
        val run = Run(text = "Test")
        paragraph.addElement(run)

        // Act & Assert
        assertNull(paragraph.getRunAt(5))
        assertNull(paragraph.getRunAt(-1))
    }

    @Test
    fun `getElementAt returns correct element`() {
        // Arrange
        val run1 = Run(text = "First")
        val run2 = Run(text = "Second")
        paragraph.addElement(run1)
        paragraph.addElement(run2)

        // Act & Assert
        assertEquals(run1, paragraph.getElementAt(0))
        assertEquals(run2, paragraph.getElementAt(1))
    }

    @Test
    fun `runs property filters only Run elements`() {
        // Arrange
        val run1 = Run(text = "First")
        val run2 = Run(text = "Second")
        paragraph.addElement(run1)
        paragraph.addElement(run2)

        // Act
        val runs = paragraph.runs

        // Assert
        assertEquals(2, runs.size)
        assertTrue(runs.all { it is Run })
        assertEquals(run1, runs[0])
        assertEquals(run2, runs[1])
    }

    @Test
    fun `elements property returns immutable copy`() {
        // Arrange
        val run = Run(text = "Test")
        paragraph.addElement(run)

        // Act - Get elements list
        val elementsList = paragraph.elements

        // Assert - Modifying list should not affect paragraph
        assertTrue(elementsList is List)
        // Verify it's a copy (not the internal list)
        paragraph.addElement(Run(text = "Another"))
        assertEquals(1, elementsList.size)
        assertEquals(2, paragraph.elements.size)
    }

    // ============================
    // 텍스트 조합 테스트
    // ============================

    @Test
    fun `getText concatenates all run texts`() {
        // Arrange
        paragraph.addElement(Run(text = "Hello"))
        paragraph.addElement(Run(text = " "))
        paragraph.addElement(Run(text = "World"))

        // Act
        val text = paragraph.getText()

        // Assert
        assertEquals("Hello World", text)
    }

    @Test
    fun `getText returns empty string for empty paragraph`() {
        // Arrange - Empty paragraph

        // Act & Assert
        assertEquals("", paragraph.getText())
    }

    @Test
    fun `getText with Korean characters`() {
        // Arrange
        paragraph.addElement(Run(text = "안녕"))
        paragraph.addElement(Run(text = "하세요"))

        // Act
        val text = paragraph.getText()

        // Assert
        assertEquals("안녕하세요", text)
    }

    @Test
    fun `getTextLength returns correct length`() {
        // Arrange
        paragraph.addElement(Run(text = "Hello"))
        paragraph.addElement(Run(text = " "))
        paragraph.addElement(Run(text = "World"))

        // Act
        val length = paragraph.getTextLength()

        // Assert
        assertEquals(11, length)
    }

    @Test
    fun `getTextLength returns zero for empty paragraph`() {
        // Arrange - Empty paragraph

        // Act & Assert
        assertEquals(0, paragraph.getTextLength())
    }
}
