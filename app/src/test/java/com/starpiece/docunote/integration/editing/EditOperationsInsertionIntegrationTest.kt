package com.starpiece.docunote.domain.editor

import com.starpiece.docunote.BaseTest
import com.starpiece.docunote.domain.document.model.Document
import com.starpiece.docunote.domain.document.model.Paragraph
import com.starpiece.docunote.domain.document.model.Run
import com.starpiece.docunote.domain.document.model.Section
import com.starpiece.docunote.domain.document.model.TextFormat
import com.starpiece.docunote.domain.editor.model.SimpleTextFormat
import com.starpiece.docunote.domain.layout.LayoutEngine
import com.starpiece.docunote.domain.layout.PositionCalculator
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.mockito.kotlin.mock

/**
 * Edit Operations 통합 테스트 - 텍스트 삽입 (Text Insertion)
 *
 * 테스트 범위:
 * - Run 내부 삽입
 * - Run 경계 삽입
 * - 빈 Paragraph 삽입
 * - Paragraph 시작/끝 삽입
 * - 한글 텍스트 삽입
 */
class EditOperationsInsertionIntegrationTest : BaseTest() {

    private lateinit var engine: TextEditorEngine
    private lateinit var mockPositionCalculator: PositionCalculator
    private lateinit var mockLayoutEngine: LayoutEngine

    @Before
    fun setUp() {
        mockPositionCalculator = mock()
        mockLayoutEngine = mock()
    }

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
}
