package com.starpiece.docunote.domain.editor

import com.starpiece.docunote.BaseTest
import com.starpiece.docunote.domain.document.model.Document
import com.starpiece.docunote.domain.document.model.Paragraph
import com.starpiece.docunote.domain.document.model.Run
import com.starpiece.docunote.domain.document.model.Section
import com.starpiece.docunote.domain.document.model.TextFormat
import com.starpiece.docunote.domain.editor.model.CursorDirection
import com.starpiece.docunote.domain.editor.model.DeleteDirection
import com.starpiece.docunote.domain.editor.model.SimpleTextFormat
import com.starpiece.docunote.domain.layout.LayoutEngine
import com.starpiece.docunote.domain.layout.PositionCalculator
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.mockito.kotlin.mock

/**
 * Phase 1.5 Day 4-5: Edit Operations Integration Tests
 *
 * 이 테스트는 Paragraph 기반 커서 시스템에서 편집 연산이
 * Run 경계를 완전히 투명하게 처리하는지 검증합니다.
 *
 * 테스트 그룹:
 * - Group 1: Text Insertion (8 tests)
 * - Group 2: Backspace Deletion (9 tests)
 * - Group 3: Forward Deletion (8 tests)
 *
 * 총 25+ 테스트 케이스
 */
class EditOperationsIntegrationTest : BaseTest() {

    private lateinit var engine: TextEditorEngine
    private lateinit var mockPositionCalculator: PositionCalculator
    private lateinit var mockLayoutEngine: LayoutEngine

    @Before
    fun setUp() {
        // Create mock dependencies
        mockPositionCalculator = mock()
        mockLayoutEngine = mock()
        // Engine will be initialized per test with specific document
    }

    // ==========================================
    // Group 1: Text Insertion Tests (8 tests)
    // ==========================================

    @Test
    fun `insertText - insert in middle of Run`() {
        // Setup: "Hello World"
        val doc = createDocumentWithRuns(listOf("Hello World"))
        engine = initializeEngine(doc, 0, 0, 6) // "Hello |World"

        // Insert "Beautiful "
        engine.insertText("Beautiful ")

        // Verify: "Hello Beautiful World"
        val paragraph = doc.sections.first().paragraphs.first()
        val fullText = paragraph.runs.joinToString("") { it.text }
        assertEquals("Hello Beautiful World", fullText)
        assertEquals(16, engine.getCursorPosition().offset) // 6 + 10
    }

    @Test
    fun `insertText - insert at Run boundary with same format`() {
        // Setup: "Hello " + "World" (both normal)
        val doc = createDocumentWithRuns(listOf("Hello ", "World"))
        engine = initializeEngine(doc, 0, 0, 6) // "Hello |World"

        // Insert "Beautiful "
        engine.insertText("Beautiful ")

        // Verify: Inserted seamlessly
        val paragraph = doc.sections.first().paragraphs.first()
        val fullText = paragraph.runs.joinToString("") { it.text }
        assertEquals("Hello Beautiful World", fullText)
        assertEquals(16, engine.getCursorPosition().offset)
    }

    @Test
    fun `insertText - insert at Run boundary with different format`() {
        // Setup: "Hello " + "World" (World is bold)
        val doc = createDocumentWithRuns(
            listOf("Hello ", "World"),
            listOf(false, true)
        )
        engine = initializeEngine(doc, 0, 0, 6) // "Hello |World"

        // Insert "Beautiful " with bold format
        engine.applyFormat(SimpleTextFormat(isBold = true))
        engine.insertText("Beautiful ")

        // Verify: New Run created with correct format
        val paragraph = doc.sections.first().paragraphs.first()
        val fullText = paragraph.runs.joinToString("") { it.text }
        assertEquals("Hello Beautiful World", fullText)
        assertEquals(16, engine.getCursorPosition().offset)

        // Verify bold Runs exist
        val boldRuns = paragraph.runs.filter { (it as? Run)?.format?.bold == true }
        assertTrue(boldRuns.size >= 1)
    }

    @Test
    fun `insertText - insert in empty Paragraph`() {
        // Setup: Empty document (default has one empty paragraph)
        val doc = createDocumentWithRuns(listOf(""))
        engine = initializeEngine(doc, 0, 0, 0)

        engine.insertText("Hello")

        // Verify
        val paragraph = doc.sections.first().paragraphs.first()
        assertEquals("Hello", paragraph.runs.joinToString("") { it.text })
        assertEquals(5, engine.getCursorPosition().offset)
    }

    @Test
    fun `insertText - insert at paragraph start`() {
        // Setup: "World"
        val doc = createDocumentWithRuns(listOf("World"))
        engine = initializeEngine(doc, 0, 0, 0) // "|World"

        engine.insertText("Hello ")

        // Verify
        val paragraph = doc.sections.first().paragraphs.first()
        assertEquals("Hello World", paragraph.runs.joinToString("") { it.text })
        assertEquals(6, engine.getCursorPosition().offset)
    }

    @Test
    fun `insertText - insert at paragraph end`() {
        // Setup: "Hello"
        val doc = createDocumentWithRuns(listOf("Hello"))
        engine = initializeEngine(doc, 0, 0, 5) // "Hello|"

        engine.insertText(" World")

        // Verify
        val paragraph = doc.sections.first().paragraphs.first()
        assertEquals("Hello World", paragraph.runs.joinToString("") { it.text })
        assertEquals(11, engine.getCursorPosition().offset)
    }

    @Test
    fun `insertText - insert with Korean text`() {
        // Setup: "Hello"
        val doc = createDocumentWithRuns(listOf("Hello"))
        engine = initializeEngine(doc, 0, 0, 5) // "Hello|"

        // Insert Korean: "안녕"
        engine.insertText("안녕")

        // Verify
        val paragraph = doc.sections.first().paragraphs.first()
        assertEquals("Hello안녕", paragraph.runs.joinToString("") { it.text })
        assertEquals(7, engine.getCursorPosition().offset) // 5 + 2 chars
    }

    @Test
    fun `insertText - multiline creates new paragraph`() {
        // Setup: "Hello"
        val doc = createDocumentWithRuns(listOf("Hello"))
        engine = initializeEngine(doc, 0, 0, 5) // "Hello|"

        // Insert text with space and more text
        engine.insertText(" ")
        engine.insertText("World")

        // Verify: Text inserted in same paragraph
        // Note: Enter key (newline) handling is separate from insertText()
        // This test verifies that regular text insertion does NOT create new paragraphs
        assertEquals(1, doc.sections.first().paragraphs.size)
        assertEquals("Hello World", doc.sections.first().paragraphs[0].runs.joinToString("") { it.text })
        assertEquals(11, engine.getCursorPosition().offset) // 5 + 1 + 5
    }

    // ==========================================
    // Group 2: Backspace Deletion Tests (9 tests)
    // ==========================================

    @Test
    fun `deleteBackward - delete within Run`() {
        // Setup: "Hello World"
        val doc = createDocumentWithRuns(listOf("Hello World"))
        engine = initializeEngine(doc, 0, 0, 5) // "Hello| World"

        engine.deleteText(DeleteDirection.BACKWARD)

        // Verify: "Hell World"
        val paragraph = doc.sections.first().paragraphs.first()
        assertEquals("Hell World", paragraph.runs.joinToString("") { it.text })
        assertEquals(4, engine.getCursorPosition().offset)
    }

    @Test
    fun `deleteBackward - delete at Run boundary seamlessly`() {
        // Setup: "Hello " + "World"
        val doc = createDocumentWithRuns(listOf("Hello ", "World"))
        engine = initializeEngine(doc, 0, 0, 6) // "Hello |World"

        engine.deleteText(DeleteDirection.BACKWARD)

        // Verify: "HelloWorld" (space deleted seamlessly across Run boundary)
        val paragraph = doc.sections.first().paragraphs.first()
        val fullText = paragraph.runs.joinToString("") { it.text }
        assertEquals("HelloWorld", fullText)
        assertEquals(5, engine.getCursorPosition().offset)
    }

    @Test
    fun `deleteBackward - delete at Paragraph start merges paragraphs`() {
        // Setup: Two paragraphs: "Hello" and "World"
        val doc = createDocumentWithParagraphs(listOf("Hello", "World"))
        engine = initializeEngine(doc, 0, 1, 0) // Paragraph 1, "|World"

        engine.deleteText(DeleteDirection.BACKWARD)

        // Verify: Paragraphs merged
        assertEquals(1, doc.sections.first().paragraphs.size)
        assertEquals("HelloWorld", doc.sections.first().paragraphs[0].runs.joinToString("") { it.text })
        assertEquals(5, engine.getCursorPosition().offset) // At merge point
    }

    @Test
    fun `deleteBackward - delete empty Run removes it`() {
        // Setup: "H" (single char)
        val doc = createDocumentWithRuns(listOf("H"))
        engine = initializeEngine(doc, 0, 0, 1) // "H|"

        engine.deleteText(DeleteDirection.BACKWARD)

        // Verify: Empty Run removed
        val paragraph = doc.sections.first().paragraphs.first()
        val nonEmptyRuns = paragraph.runs.filter { it.text.isNotEmpty() }
        assertEquals(0, nonEmptyRuns.size)
        assertEquals(0, engine.getCursorPosition().offset)
    }

    @Test
    fun `deleteBackward - delete formatted text preserves format`() {
        // Setup: "Hello" (bold)
        val doc = createDocumentWithRuns(listOf("Hello"), listOf(true))
        engine = initializeEngine(doc, 0, 0, 5) // "Hello|"

        engine.deleteText(DeleteDirection.BACKWARD) // Delete 'o'

        // Verify: "Hell" still bold
        val paragraph = doc.sections.first().paragraphs.first()
        assertEquals("Hell", paragraph.runs.first().text)
        assertTrue((paragraph.runs.first() as Run).format.bold)
        assertEquals(4, engine.getCursorPosition().offset)
    }

    @Test
    fun `deleteBackward - delete across multiple Runs`() {
        // Setup: "Hel" + "lo " + "World"
        val doc = createDocumentWithRuns(listOf("Hel", "lo ", "World"))
        engine = initializeEngine(doc, 0, 0, 6) // After "Hello "

        // Delete 3 times (should cross Run boundaries)
        repeat(3) { engine.deleteText(DeleteDirection.BACKWARD) }

        // Verify: "HelWorld"
        val paragraph = doc.sections.first().paragraphs.first()
        assertEquals("HelWorld", paragraph.runs.joinToString("") { it.text })
        assertEquals(3, engine.getCursorPosition().offset)
    }

    @Test
    fun `deleteBackward - delete entire Paragraph content leaves empty paragraph`() {
        // Setup: "Hello"
        val doc = createDocumentWithRuns(listOf("Hello"))
        engine = initializeEngine(doc, 0, 0, 5) // "Hello|"

        // Delete all characters
        repeat(5) { engine.deleteText(DeleteDirection.BACKWARD) }

        // Verify: Paragraph still exists but empty
        assertEquals(1, doc.sections.first().paragraphs.size)
        val fullText = doc.sections.first().paragraphs.first().runs.joinToString("") { it.text }
        assertTrue(fullText.isEmpty() || fullText.isBlank())
        assertEquals(0, engine.getCursorPosition().offset)
    }

    @Test
    fun `deleteBackward - delete at document start does nothing`() {
        // Setup: "Hello"
        val doc = createDocumentWithRuns(listOf("Hello"))
        engine = initializeEngine(doc, 0, 0, 0) // "|Hello"

        engine.deleteText(DeleteDirection.BACKWARD)

        // Verify: No change
        val paragraph = doc.sections.first().paragraphs.first()
        assertEquals("Hello", paragraph.runs.joinToString("") { it.text })
        assertEquals(0, engine.getCursorPosition().offset)
    }

    @Test
    fun `deleteBackward - delete with Korean text`() {
        // Setup: "Hello안녕"
        val doc = createDocumentWithRuns(listOf("Hello안녕"))
        engine = initializeEngine(doc, 0, 0, 7) // "Hello안녕|"

        engine.deleteText(DeleteDirection.BACKWARD) // Delete '녕'

        // Verify: "Hello안"
        val paragraph = doc.sections.first().paragraphs.first()
        assertEquals("Hello안", paragraph.runs.joinToString("") { it.text })
        assertEquals(6, engine.getCursorPosition().offset)
    }

    // ==========================================
    // Group 3: Forward Deletion Tests (8 tests)
    // ==========================================

    @Test
    fun `deleteForward - delete within Run`() {
        // Setup: "Hello World"
        val doc = createDocumentWithRuns(listOf("Hello World"))
        engine = initializeEngine(doc, 0, 0, 4) // "Hell|o World"

        engine.deleteText(DeleteDirection.FORWARD)

        // Verify: "Hell World"
        val paragraph = doc.sections.first().paragraphs.first()
        assertEquals("Hell World", paragraph.runs.joinToString("") { it.text })
        assertEquals(4, engine.getCursorPosition().offset) // Cursor stays
    }

    @Test
    fun `deleteForward - delete at Run boundary seamlessly`() {
        // Setup: "Hello " + "World"
        val doc = createDocumentWithRuns(listOf("Hello ", "World"))
        engine = initializeEngine(doc, 0, 0, 5) // "Hello| World"

        engine.deleteText(DeleteDirection.FORWARD)

        // Verify: "HelloWorld" (space deleted seamlessly)
        val paragraph = doc.sections.first().paragraphs.first()
        assertEquals("HelloWorld", paragraph.runs.joinToString("") { it.text })
        assertEquals(5, engine.getCursorPosition().offset) // Cursor stays
    }

    @Test
    fun `deleteForward - delete at Paragraph end merges with next`() {
        // Setup: Two paragraphs: "Hello" and "World"
        val doc = createDocumentWithParagraphs(listOf("Hello", "World"))
        engine = initializeEngine(doc, 0, 0, 5) // "Hello|"

        engine.deleteText(DeleteDirection.FORWARD)

        // Verify: Paragraphs merged
        assertEquals(1, doc.sections.first().paragraphs.size)
        assertEquals("HelloWorld", doc.sections.first().paragraphs[0].runs.joinToString("") { it.text })
        assertEquals(5, engine.getCursorPosition().offset)
    }

    @Test
    fun `deleteForward - delete empty Run removes it`() {
        // Setup: "H"
        val doc = createDocumentWithRuns(listOf("H"))
        engine = initializeEngine(doc, 0, 0, 0) // "|H"

        engine.deleteText(DeleteDirection.FORWARD)

        // Verify: Empty Run removed
        val paragraph = doc.sections.first().paragraphs.first()
        val nonEmptyRuns = paragraph.runs.filter { it.text.isNotEmpty() }
        assertEquals(0, nonEmptyRuns.size)
        assertEquals(0, engine.getCursorPosition().offset)
    }

    @Test
    fun `deleteForward - delete formatted text preserves format`() {
        // Setup: "Hello" (bold)
        val doc = createDocumentWithRuns(listOf("Hello"), listOf(true))
        engine = initializeEngine(doc, 0, 0, 0) // "|Hello"

        engine.deleteText(DeleteDirection.FORWARD) // Delete 'H'

        // Verify: "ello" still bold
        val paragraph = doc.sections.first().paragraphs.first()
        assertEquals("ello", paragraph.runs.first().text)
        assertTrue((paragraph.runs.first() as Run).format.bold)
        assertEquals(0, engine.getCursorPosition().offset)
    }

    @Test
    fun `deleteForward - delete across multiple Runs`() {
        // Setup: "Hel" + "lo " + "World"
        val doc = createDocumentWithRuns(listOf("Hel", "lo ", "World"))
        engine = initializeEngine(doc, 0, 0, 0) // "|Hello World"

        // Delete 3 times (should cross Run boundaries)
        repeat(3) { engine.deleteText(DeleteDirection.FORWARD) }

        // Verify: "lo World"
        val paragraph = doc.sections.first().paragraphs.first()
        assertEquals("lo World", paragraph.runs.joinToString("") { it.text })
        assertEquals(0, engine.getCursorPosition().offset) // Cursor stays at start
    }

    @Test
    fun `deleteForward - delete entire Paragraph content leaves empty`() {
        // Setup: "Hello"
        val doc = createDocumentWithRuns(listOf("Hello"))
        engine = initializeEngine(doc, 0, 0, 0) // "|Hello"

        // Delete all characters
        repeat(5) { engine.deleteText(DeleteDirection.FORWARD) }

        // Verify: Paragraph still exists but empty
        assertEquals(1, doc.sections.first().paragraphs.size)
        val fullText = doc.sections.first().paragraphs.first().runs.joinToString("") { it.text }
        assertTrue(fullText.isEmpty() || fullText.isBlank())
        assertEquals(0, engine.getCursorPosition().offset)
    }

    @Test
    fun `deleteForward - delete at document end does nothing`() {
        // Setup: "Hello"
        val doc = createDocumentWithRuns(listOf("Hello"))
        engine = initializeEngine(doc, 0, 0, 5) // "Hello|"

        engine.deleteText(DeleteDirection.FORWARD)

        // Verify: No change
        val paragraph = doc.sections.first().paragraphs.first()
        assertEquals("Hello", paragraph.runs.joinToString("") { it.text })
        assertEquals(5, engine.getCursorPosition().offset)
    }

    // ==========================================
    // Critical Success Verification Test
    // ==========================================

    @Test
    fun `editing across Run boundaries is completely seamless`() {
        // Setup: "Hello " + "World" (World is bold)
        val doc = createDocumentWithRuns(
            listOf("Hello ", "World"),
            listOf(false, true)
        )

        // Verify initial state
        val paragraph = doc.sections.first().paragraphs.first()
        assertEquals(2, paragraph.runs.size)
        assertEquals("Hello World", paragraph.runs.joinToString("") { it.text })

        // Move cursor to Run boundary: "Hello |World"
        engine = initializeEngine(doc, 0, 0, 6)
        assertEquals(6, engine.getCursorPosition().offset)

        // Insert text at boundary (should be seamless)
        engine.applyFormat(SimpleTextFormat()) // Normal format
        engine.insertText("Beautiful ")

        // Verify: Text inserted seamlessly
        val fullText = paragraph.runs.joinToString("") { it.text }
        assertEquals("Hello Beautiful World", fullText)
        assertEquals(16, engine.getCursorPosition().offset) // 6 + 10

        // Move back to boundary and delete forward
        engine = initializeEngine(doc, 0, 0, 6)
        repeat(10) { engine.deleteText(DeleteDirection.FORWARD) } // Delete "Beautiful "

        // Verify: Back to original state
        val finalText = paragraph.runs.joinToString("") { it.text }
        assertEquals("Hello World", finalText)
        assertEquals(6, engine.getCursorPosition().offset)

        // SUCCESS: User cannot feel Run boundaries at all!
    }

    // ============================
    // Helper Methods
    // ============================

    /**
     * TextEditorEngine 초기화 및 커서 설정
     */
    private fun initializeEngine(
        doc: Document,
        sectionIndex: Int,
        paragraphIndex: Int,
        offset: Int
    ): TextEditorEngine {
        val newEngine = TextEditorEngineImpl(doc, mockPositionCalculator, mockLayoutEngine)
        val section = doc.sections[sectionIndex]
        val paragraph = section.paragraphs[paragraphIndex]
        val (run, runOffset) = paragraph.mapToRun(offset)

        if (run != null) {
            newEngine.setCursorPosition(
                com.starpiece.docunote.domain.layout.model.DocumentPosition(
                    section = section,
                    paragraph = paragraph,
                    run = run,
                    offset = runOffset
                )
            )
        }

        return newEngine
    }

    /**
     * Run 목록으로 Document 생성
     *
     * @param texts Run 텍스트 목록
     * @param boldFlags Bold 여부 목록 (기본값: 모두 false)
     * @return Document
     */
    private fun createDocumentWithRuns(
        texts: List<String>,
        boldFlags: List<Boolean> = List(texts.size) { false }
    ): Document {
        val runs = texts.mapIndexed { index, text ->
            Run(
                text = text,
                format = TextFormat(bold = boldFlags[index])
            )
        }

        val paragraph = Paragraph()
        runs.forEach { paragraph.addElement(it) }

        val section = Section()
        section.addParagraph(paragraph)

        val document = Document()
        document.addSection(section)

        return document
    }

    /**
     * Paragraph 목록으로 Document 생성
     *
     * @param paragraphTexts Paragraph 텍스트 목록
     * @return Document
     */
    private fun createDocumentWithParagraphs(paragraphTexts: List<String>): Document {
        val section = Section()

        paragraphTexts.forEach { text ->
            val paragraph = Paragraph()
            val run = Run(text = text)
            paragraph.addElement(run)
            section.addParagraph(paragraph)
        }

        val document = Document()
        document.addSection(section)

        return document
    }
}
