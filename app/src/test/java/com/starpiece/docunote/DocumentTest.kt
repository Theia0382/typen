package com.starpiece.docunote.domain.document.model

import com.starpiece.docunote.BaseTest
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test

/**
 * Document 도메인 모델 테스트
 *
 * 테스트 범위:
 * - Section 추가/삭제
 * - Section 순서 관리
 * - 문서 검증
 * - 빈 문서 처리
 * - 통계 메서드
 *
 * .docx 호환성 검증:
 * - Document는 최소 1개 이상의 Section 필요 (w:document)
 * - 양방향 참조 무결성 (Document ↔ Section)
 */
class DocumentTest : BaseTest() {

    private lateinit var document: Document

    @Before
    fun setUp() {
        document = Document()
    }

    // ============================
    // Section 추가 테스트
    // ============================

    @Test
    fun `addSection increases section count`() {
        // Arrange
        val section = Section()

        // Act
        document.addSection(section)

        // Assert
        assertEquals(1, document.getSectionCount())
        assertEquals(section, document.sections[0])
    }

    @Test
    fun `addSection at index inserts correctly`() {
        // Arrange
        val section1 = Section()
        val section2 = Section()
        val section3 = Section()
        document.addSection(section1)
        document.addSection(section2)

        // Act - Insert at middle
        document.addSection(section3, index = 1)

        // Assert
        assertEquals(3, document.getSectionCount())
        assertEquals(section1, document.sections[0])
        assertEquals(section3, document.sections[1])
        assertEquals(section2, document.sections[2])
    }

    @Test
    fun `addSection establishes parent reference`() {
        // Arrange
        val section = Section()

        // Act
        document.addSection(section)

        // Assert
        assertEquals(document, section.parentDocument)
    }

    @Test
    fun `addSection at invalid index throws exception`() {
        // Arrange
        val section = Section()

        // Act & Assert
        assertThrows(IllegalArgumentException::class.java) {
            document.addSection(section, index = 5)
        }
    }

    @Test
    fun `addSection at negative index throws exception`() {
        // Arrange
        val section = Section()

        // Act & Assert
        assertThrows(IllegalArgumentException::class.java) {
            document.addSection(section, index = -1)
        }
    }

    // ============================
    // Section 삭제 테스트
    // ============================

    @Test
    fun `removeSection decreases count`() {
        // Arrange
        val section = Section()
        document.addSection(section)

        // Act
        val removed = document.removeSection(section)

        // Assert
        assertTrue(removed)
        assertEquals(0, document.getSectionCount())
    }

    @Test
    fun `removeSection clears parent reference`() {
        // Arrange
        val section = Section()
        document.addSection(section)

        // Act
        document.removeSection(section)

        // Assert
        assertNull(section.parentDocument)
    }

    @Test
    fun `removeSection with non-existent section returns false`() {
        // Arrange
        val section1 = Section()
        val section2 = Section()
        document.addSection(section1)

        // Act
        val removed = document.removeSection(section2)

        // Assert
        assertFalse(removed)
        assertEquals(1, document.getSectionCount())
    }

    @Test
    fun `removeSectionAt removes correct section`() {
        // Arrange
        val section1 = Section()
        val section2 = Section()
        val section3 = Section()
        document.addSection(section1)
        document.addSection(section2)
        document.addSection(section3)

        // Act
        val removed = document.removeSectionAt(1)

        // Assert
        assertEquals(section2, removed)
        assertEquals(2, document.getSectionCount())
        assertEquals(section1, document.sections[0])
        assertEquals(section3, document.sections[1])
        assertNull(removed.parentDocument)
    }

    @Test
    fun `removeSectionAt with invalid index throws exception`() {
        // Arrange
        val section = Section()
        document.addSection(section)

        // Act & Assert
        assertThrows(IllegalArgumentException::class.java) {
            document.removeSectionAt(5)
        }
    }

    // ============================
    // Section 조회 테스트
    // ============================

    @Test
    fun `getSectionAt returns correct section`() {
        // Arrange
        val section1 = Section()
        val section2 = Section()
        document.addSection(section1)
        document.addSection(section2)

        // Act & Assert
        assertEquals(section1, document.getSectionAt(0))
        assertEquals(section2, document.getSectionAt(1))
    }

    @Test
    fun `getSectionAt with invalid index returns null`() {
        // Arrange
        val section = Section()
        document.addSection(section)

        // Act & Assert
        assertNull(document.getSectionAt(5))
        assertNull(document.getSectionAt(-1))
    }

    @Test
    fun `sections property returns immutable copy`() {
        // Arrange
        val section = Section()
        document.addSection(section)

        // Act - Get sections list
        val sectionsList = document.sections

        // Assert - Modifying list should not affect document
        assertTrue(sectionsList is List)
        // Verify it's a copy (not the internal list)
        document.addSection(Section())
        assertEquals(1, sectionsList.size)
        assertEquals(2, document.sections.size)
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
    // 통계 메서드 테스트
    // ============================

    @Test
    fun `getTotalTextLength returns zero for empty document`() {
        // Arrange - Empty document

        // Act & Assert
        assertEquals(0, document.getTotalTextLength())
    }

    @Test
    fun `getTotalTextLength sums all section lengths`() {
        // Arrange
        val section1 = Section()
        val paragraph1 = Paragraph()
        val run1 = Run(text = "Hello") // 5 chars
        paragraph1.addElement(run1)
        section1.addParagraph(paragraph1)

        val section2 = Section()
        val paragraph2 = Paragraph()
        val run2 = Run(text = "World") // 5 chars
        paragraph2.addElement(run2)
        section2.addParagraph(paragraph2)

        document.addSection(section1)
        document.addSection(section2)

        // Act & Assert
        assertEquals(10, document.getTotalTextLength())
    }

    @Test
    fun `getText concatenates all section texts with double newline`() {
        // Arrange
        val section1 = Section()
        val paragraph1 = Paragraph()
        val run1 = Run(text = "First Section")
        paragraph1.addElement(run1)
        section1.addParagraph(paragraph1)

        val section2 = Section()
        val paragraph2 = Paragraph()
        val run2 = Run(text = "Second Section")
        paragraph2.addElement(run2)
        section2.addParagraph(paragraph2)

        document.addSection(section1)
        document.addSection(section2)

        // Act
        val text = document.getText()

        // Assert
        assertEquals("First Section\n\nSecond Section", text)
    }

    @Test
    fun `getTotalParagraphCount sums all paragraphs`() {
        // Arrange
        val section1 = Section()
        section1.addParagraph(Paragraph())
        section1.addParagraph(Paragraph())

        val section2 = Section()
        section2.addParagraph(Paragraph())

        document.addSection(section1)
        document.addSection(section2)

        // Act & Assert
        assertEquals(3, document.getTotalParagraphCount())
    }

    @Test
    fun `getSectionCount returns correct count`() {
        // Arrange - Empty document initially
        assertEquals(0, document.getSectionCount())

        // Act - Add sections
        document.addSection(Section())
        document.addSection(Section())
        document.addSection(Section())

        // Assert
        assertEquals(3, document.getSectionCount())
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
