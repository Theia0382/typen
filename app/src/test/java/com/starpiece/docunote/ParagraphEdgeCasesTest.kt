package com.starpiece.docunote.domain.document.model

import com.starpiece.docunote.BaseTest
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test

/**
 * Paragraph 경계 케이스 테스트
 *
 * Phase 2.5 Stage 3: ParagraphTest 분할 (2/2)
 * 14개 테스트
 *
 * 테스트 범위:
 * - 빈 Paragraph (4개)
 * - 검증 (3개)
 * - 복잡한 시나리오 (7개)
 * - 양방향 참조 무결성
 * - Section 관계
 */
class ParagraphEdgeCasesTest : BaseTest() {

    private lateinit var paragraph: Paragraph

    @Before
    fun setUp() {
        paragraph = Paragraph()
    }

    // ============================
    // 빈 Paragraph 테스트
    // ============================

    @Test
    fun `isEmpty returns true for paragraph with no elements`() {
        // Arrange - Empty paragraph

        // Act & Assert
        assertTrue(paragraph.isEmpty())
    }

    @Test
    fun `isEmpty returns true for paragraph with empty runs`() {
        // Arrange
        paragraph.addElement(Run(text = ""))
        paragraph.addElement(Run(text = ""))

        // Act & Assert
        assertTrue(paragraph.isEmpty())
    }

    @Test
    fun `isEmpty returns false for paragraph with content`() {
        // Arrange
        paragraph.addElement(Run(text = "Content"))

        // Act & Assert
        assertFalse(paragraph.isEmpty())
    }

    @Test
    fun `isEmpty returns false with mixed empty and non-empty runs`() {
        // Arrange
        paragraph.addElement(Run(text = ""))
        paragraph.addElement(Run(text = "Content"))
        paragraph.addElement(Run(text = ""))

        // Act & Assert
        assertFalse(paragraph.isEmpty())
    }

    // ============================
    // Paragraph 검증 테스트
    // ============================

    @Test
    fun `validate returns true for valid paragraph`() {
        // Arrange
        paragraph.addElement(Run(text = "Valid content"))

        // Act & Assert
        assertTrue(paragraph.validate())
    }

    @Test
    fun `validate returns true for empty paragraph`() {
        // Arrange - Empty paragraph (valid during editing)

        // Act & Assert
        assertTrue(paragraph.validate())
    }

    @Test
    fun `validate returns true for paragraph with empty runs`() {
        // Arrange
        paragraph.addElement(Run(text = ""))

        // Act & Assert
        assertTrue(paragraph.validate())
    }

    // ============================
    // 복잡한 시나리오 테스트
    // ============================

    @Test
    fun `paragraph with multiple runs maintains order`() {
        // Arrange
        val runs = (1..5).map { Run(text = "Run$it") }
        runs.forEach { paragraph.addElement(it) }

        // Act & Assert
        for (i in runs.indices) {
            assertEquals(runs[i], paragraph.runs[i])
        }
        assertEquals("Run1Run2Run3Run4Run5", paragraph.getText())
    }

    @Test
    fun `removing middle run maintains order`() {
        // Arrange
        val run1 = Run(text = "First")
        val run2 = Run(text = "Middle")
        val run3 = Run(text = "Last")
        paragraph.addElement(run1)
        paragraph.addElement(run2)
        paragraph.addElement(run3)

        // Act
        paragraph.removeElement(run2)

        // Assert
        assertEquals(2, paragraph.elements.size)
        assertEquals("FirstLast", paragraph.getText())
    }

    @Test
    fun `adding runs at different positions`() {
        // Arrange
        val run1 = Run(text = "First")
        val run2 = Run(text = "Last")
        val run3 = Run(text = "Middle")

        // Act
        paragraph.addElement(run1, index = 0)
        paragraph.addElement(run2, index = 1)
        paragraph.addElement(run3, index = 1)

        // Assert
        assertEquals("FirstMiddleLast", paragraph.getText())
    }

    @Test
    fun `parent section reference is maintained`() {
        // Arrange
        val section = Section()

        // Act
        section.addParagraph(paragraph)

        // Assert
        assertEquals(section, paragraph.parentSection)
    }

    @Test
    fun `section removesParagraph clears parent reference`() {
        // Arrange
        val section = Section()
        section.addParagraph(paragraph)

        // Act
        section.removeParagraph(paragraph)

        // Assert
        assertNull(paragraph.parentSection)
    }

    @Test
    fun `toString provides useful debug information`() {
        // Arrange
        paragraph.addElement(Run(text = "This is a very long text that exceeds thirty characters"))

        // Act
        val str = paragraph.toString()

        // Assert
        assertTrue(str.contains("Paragraph"))
        assertTrue(str.contains("text="))
        assertTrue(str.contains("elementCount=1"))
        // Long text should be truncated
        assertTrue(str.contains("..."))
    }

    @Test
    fun `format property is mutable`() {
        // Arrange
        val format = ParagraphFormat(alignment = TextAlignment.CENTER)

        // Act
        paragraph.format = format

        // Assert
        assertEquals(TextAlignment.CENTER, paragraph.format.alignment)
    }
}
