package com.starpiece.docunote.domain.document.model

import com.starpiece.docunote.BaseTest
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test

/**
 * Document 검증 및 경계 케이스 테스트
 *
 * Phase 2.5 Stage 3: DocumentTest 분할 (2/2)
 * 11개 테스트
 *
 * 테스트 범위:
 * - 문서 검증 (3개)
 * - 빈 문서 (3개)
 * - Factory 메서드 (2개)
 * - 복잡한 시나리오 (3개)
 */
class DocumentValidationTest : BaseTest() {

    private lateinit var document: Document

    @Before
    fun setUp() {
        document = Document()
    }

    // ============================
    // 문서 검증 테스트
    // ============================

    @Test
    fun `validate returns false for empty document`() {
        // Arrange - Empty document

        // Act & Assert
        assertFalse(document.validate())
    }

    @Test
    fun `validate returns true for valid document`() {
        // Arrange
        val section = Section()
        val paragraph = Paragraph()
        val run = Run(text = "Hello")
        paragraph.addElement(run)
        section.addParagraph(paragraph)
        document.addSection(section)

        // Act & Assert
        assertTrue(document.validate())
    }

    @Test
    fun `validate returns false if any section is invalid`() {
        // Arrange
        val validSection = Section()
        val validParagraph = Paragraph()
        val validRun = Run(text = "Valid")
        validParagraph.addElement(validRun)
        validSection.addParagraph(validParagraph)

        val invalidSection = Section() // No paragraphs

        document.addSection(validSection)
        document.addSection(invalidSection)

        // Act & Assert
        assertFalse(document.validate())
    }

    // ============================
    // 빈 문서 테스트
    // ============================

    @Test
    fun `isEmpty returns true for document with no sections`() {
        // Arrange - Empty document

        // Act & Assert
        assertTrue(document.isEmpty())
    }

    @Test
    fun `isEmpty returns true for document with empty sections`() {
        // Arrange
        val emptySection = Section()
        document.addSection(emptySection)

        // Act & Assert
        assertTrue(document.isEmpty())
    }

    @Test
    fun `isEmpty returns false for document with content`() {
        // Arrange
        val section = Section()
        val paragraph = Paragraph()
        val run = Run(text = "Content")
        paragraph.addElement(run)
        section.addParagraph(paragraph)
        document.addSection(section)

        // Act & Assert
        assertFalse(document.isEmpty())
    }

    // ============================
    // Factory 메서드 테스트
    // ============================

    @Test
    fun `createEmpty returns valid document structure`() {
        // Act
        val emptyDoc = Document.createEmpty()

        // Assert
        assertTrue(emptyDoc.validate())
        assertEquals(1, emptyDoc.getSectionCount())

        val section = emptyDoc.sections[0]
        assertEquals(1, section.paragraphs.size)

        val paragraph = section.paragraphs[0]
        assertEquals(1, paragraph.elements.size)

        val run = paragraph.elements[0] as Run
        assertEquals("", run.text)
        assertEquals(22, run.format.fontSize) // 11pt in half-points
    }

    @Test
    fun `createEmpty returns document ready for editing`() {
        // Act
        val emptyDoc = Document.createEmpty()

        // Assert - Should be able to add text immediately
        val section = emptyDoc.sections[0]
        val paragraph = section.paragraphs[0]
        val run = paragraph.runs[0]

        run.text = "Hello"
        assertEquals("Hello", paragraph.getText())
    }

    // ============================
    // 복잡한 시나리오 테스트
    // ============================

    @Test
    fun `document with multiple sections maintains order`() {
        // Arrange
        val sections = (1..5).map { Section() }
        sections.forEach { document.addSection(it) }

        // Act & Assert
        for (i in sections.indices) {
            assertEquals(sections[i], document.sections[i])
        }
    }

    @Test
    fun `removing middle section maintains order`() {
        // Arrange
        val section1 = Section()
        val section2 = Section()
        val section3 = Section()
        document.addSection(section1)
        document.addSection(section2)
        document.addSection(section3)

        // Act
        document.removeSection(section2)

        // Assert
        assertEquals(2, document.getSectionCount())
        assertEquals(section1, document.sections[0])
        assertEquals(section3, document.sections[1])
    }

    @Test
    fun `toString provides useful debug information`() {
        // Arrange
        val section = Section()
        val paragraph = Paragraph()
        val run = Run(text = "Test")
        paragraph.addElement(run)
        section.addParagraph(paragraph)
        document.addSection(section)

        // Act
        val str = document.toString()

        // Assert
        assertTrue(str.contains("Document"))
        assertTrue(str.contains("sectionCount=1"))
        assertTrue(str.contains("paragraphCount=1"))
        assertTrue(str.contains("textLength=4"))
    }
}
