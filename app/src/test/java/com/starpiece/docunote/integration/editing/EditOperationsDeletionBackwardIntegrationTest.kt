package com.starpiece.docunote.domain.editor

import com.starpiece.docunote.BaseTest
import com.starpiece.docunote.domain.document.model.Document
import com.starpiece.docunote.domain.document.model.Paragraph
import com.starpiece.docunote.domain.document.model.Run
import com.starpiece.docunote.domain.document.model.Section
import com.starpiece.docunote.domain.document.model.TextFormat
import com.starpiece.docunote.domain.editor.model.DeleteDirection
import com.starpiece.docunote.domain.layout.LayoutEngine
import com.starpiece.docunote.domain.layout.PositionCalculator
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.mockito.kotlin.mock

/**
 * Edit Operations 통합 테스트 - Backspace 삭제 (Backward Deletion)
 *
 * 테스트 범위:
 * - Run 내부 삭제
 * - Run 경계 삭제
 * - Paragraph 병합
 * - 빈 Run 제거
 * - 서식 보존
 * - 한글 텍스트 삭제
 */
class EditOperationsDeletionBackwardIntegrationTest : BaseTest() {

    private lateinit var engine: TextEditorEngine
    private lateinit var mockPositionCalculator: PositionCalculator
    private lateinit var mockLayoutEngine: LayoutEngine

    @Before
    fun setUp() {
        mockPositionCalculator = mock()
        mockLayoutEngine = mock()
    }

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

    // ============================
    // Helper Methods
    // ============================

    private fun initializeEngine(
        doc: Document,
        sectionIndex: Int,
        paragraphIndex: Int,
        offset: Int
    ): TextEditorEngine {
        val mockLogger = io.mockk.mockk<com.starpiece.docunote.domain.common.logging.Logger>(relaxUnitFun = true)
        val newEngine = TextEditorEngineImpl(doc, mockPositionCalculator, mockLayoutEngine, mockLogger)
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
