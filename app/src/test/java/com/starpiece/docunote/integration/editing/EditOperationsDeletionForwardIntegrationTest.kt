package com.starpiece.docunote.domain.editor

import com.starpiece.docunote.BaseTest
import com.starpiece.docunote.domain.document.model.Document
import com.starpiece.docunote.domain.document.model.Paragraph
import com.starpiece.docunote.domain.document.model.Run
import com.starpiece.docunote.domain.document.model.Section
import com.starpiece.docunote.domain.document.model.TextFormat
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
 * Edit Operations 통합 테스트 - Forward 삭제 및 종합 검증
 *
 * 테스트 범위:
 * - Run 내부 삭제
 * - Run 경계 삭제
 * - Paragraph 병합
 * - 빈 Run 제거
 * - 서식 보존
 * - 종합 seamless 검증
 */
class EditOperationsDeletionForwardIntegrationTest : BaseTest() {

    private lateinit var engine: TextEditorEngine
    private lateinit var mockPositionCalculator: PositionCalculator
    private lateinit var mockLayoutEngine: LayoutEngine

    @Before
    fun setUp() {
        mockPositionCalculator = mock()
        mockLayoutEngine = mock()
    }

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
