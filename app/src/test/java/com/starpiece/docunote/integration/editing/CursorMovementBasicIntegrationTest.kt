package com.starpiece.docunote.domain.editor

import com.starpiece.docunote.BaseTest
import com.starpiece.docunote.domain.document.model.Document
import com.starpiece.docunote.domain.document.model.Paragraph
import com.starpiece.docunote.domain.document.model.Run
import com.starpiece.docunote.domain.document.model.Section
import com.starpiece.docunote.domain.document.model.TextFormat
import com.starpiece.docunote.domain.editor.model.CursorDirection
import com.starpiece.docunote.domain.layout.LayoutEngine
import com.starpiece.docunote.domain.layout.PositionCalculator
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.mockito.kotlin.mock

/**
 * CursorMovement 통합 테스트 - 기본 이동 (Basic Movement)
 *
 * 테스트 범위:
 * - Single Run 내 이동
 * - Run 경계 이동
 * - Paragraph 간 이동
 */
class CursorMovementBasicIntegrationTest : BaseTest() {

    private lateinit var textEditorEngine: TextEditorEngine
    private lateinit var mockPositionCalculator: PositionCalculator
    private lateinit var mockLayoutEngine: LayoutEngine

    @Before
    fun setUp() {
        mockPositionCalculator = mock()
        mockLayoutEngine = mock()
    }

    /**
     * 테스트 1: 단일 Run 내 왼쪽 이동
     *
     * 시나리오: "Hello|" → "Hell|o"
     * 검증: Paragraph offset이 정확히 1 감소
     */
    @Test
    fun `test cursor left movement within single run`() {
        // Given: "Hello" (단일 Run)
        val doc = createDocumentWithRuns(listOf("Hello"))
        textEditorEngine = initializeEngine(doc, 0, 0, 5) // "Hello|"

        // When
        textEditorEngine.moveCursor(CursorDirection.LEFT)

        // Then
        val position = textEditorEngine.getCursorPosition()
        assertEquals(4, position.offset) // "Hell|o"
        assertEquals("Hello", position.paragraph.getText())
    }

    /**
     * 테스트 2: 단일 Run 내 오른쪽 이동
     *
     * 시나리오: "|Hello" → "H|ello"
     * 검증: Paragraph offset이 정확히 1 증가
     */
    @Test
    fun `test cursor right movement within single run`() {
        // Given: "Hello" (단일 Run)
        val doc = createDocumentWithRuns(listOf("Hello"))
        textEditorEngine = initializeEngine(doc, 0, 0, 0) // "|Hello"

        // When
        textEditorEngine.moveCursor(CursorDirection.RIGHT)

        // Then
        val position = textEditorEngine.getCursorPosition()
        assertEquals(1, position.offset) // "H|ello"
        assertEquals("Hello", position.paragraph.getText())
    }

    /**
     * 테스트 3: Run 경계를 넘는 왼쪽 이동 (투명성)
     *
     * 시나리오: "Hello **W|orld**" → "Hello| **World**"
     * Run 구조:
     * - Run 0: "Hello " (normal)
     * - Run 1: "World" (bold)
     *
     * 핵심: Run 경계에서 멈추지 않고 자연스럽게 이동
     */
    @Test
    fun `test cursor left movement across run boundary - transparency`() {
        // Given: "Hello " + "World" (2 Runs)
        val doc = createDocumentWithRuns(
            listOf("Hello ", "World"),
            listOf(false, true) // 두 번째 Run만 bold
        )
        textEditorEngine = initializeEngine(doc, 0, 0, 6) // "Hello |World"

        // When
        textEditorEngine.moveCursor(CursorDirection.LEFT)

        // Then
        val position = textEditorEngine.getCursorPosition()
        assertEquals(5, position.offset) // "Hello| World"

        // Run 매핑 확인 (내부 구현 검증)
        val (run, runOffset) = position.paragraph.mapToRun(position.offset)
        assertEquals("Hello ", run?.text)
        assertEquals(5, runOffset)
    }

    /**
     * 테스트 4: Run 경계를 넘는 오른쪽 이동 (투명성)
     *
     * 시나리오: "Hello| **World**" → "Hello |**World**"
     * Run 구조:
     * - Run 0: "Hello " (normal)
     * - Run 1: "World" (bold)
     *
     * 핵심: 사용자는 Run 경계를 느끼지 않음
     */
    @Test
    fun `test cursor right movement across run boundary - transparency`() {
        // Given: "Hello " + "World" (2 Runs)
        val doc = createDocumentWithRuns(
            listOf("Hello ", "World"),
            listOf(false, true)
        )
        textEditorEngine = initializeEngine(doc, 0, 0, 5) // "Hello| World"

        // When
        textEditorEngine.moveCursor(CursorDirection.RIGHT)

        // Then
        val position = textEditorEngine.getCursorPosition()
        assertEquals(6, position.offset) // "Hello |World"

        // Run 매핑 확인
        val (run, runOffset) = position.paragraph.mapToRun(position.offset)
        assertEquals("World", run?.text)
        assertEquals(0, runOffset)
    }

    /**
     * 테스트 5: 다중 Run 연속 이동 (투명성 검증)
     *
     * 시나리오: "A|B**C**D" → "AB|**C**D" → "ABC|**D**" → "ABC**D|**"
     * Run 구조:
     * - Run 0: "AB" (normal)
     * - Run 1: "C" (bold)
     * - Run 2: "D" (italic)
     *
     * 핵심: 3개 Run 경계를 넘어 자연스럽게 이동
     */
    @Test
    fun `test cursor movement across multiple runs - no boundaries felt`() {
        // Given: "AB" + "C" + "D" (3 Runs)
        val doc = createDocumentWithMultipleFormats(
            listOf("AB", "C", "D"),
            listOf(
                TextFormat(bold = false, italic = false),
                TextFormat(bold = true, italic = false),
                TextFormat(bold = false, italic = true)
            )
        )
        textEditorEngine = initializeEngine(doc, 0, 0, 1) // "A|BCD"

        // When & Then
        textEditorEngine.moveCursor(CursorDirection.RIGHT)
        assertEquals(2, textEditorEngine.getCursorPosition().offset) // "AB|CD"

        textEditorEngine.moveCursor(CursorDirection.RIGHT)
        assertEquals(3, textEditorEngine.getCursorPosition().offset) // "ABC|D"

        textEditorEngine.moveCursor(CursorDirection.RIGHT)
        assertEquals(4, textEditorEngine.getCursorPosition().offset) // "ABCD|"

        // Backward movement
        textEditorEngine.moveCursor(CursorDirection.LEFT)
        assertEquals(3, textEditorEngine.getCursorPosition().offset) // "ABC|D"

        textEditorEngine.moveCursor(CursorDirection.LEFT)
        assertEquals(2, textEditorEngine.getCursorPosition().offset) // "AB|CD"

        textEditorEngine.moveCursor(CursorDirection.LEFT)
        assertEquals(1, textEditorEngine.getCursorPosition().offset) // "A|BCD"
    }

    /**
     * 테스트 6: Paragraph 간 왼쪽 이동 (Level 2)
     *
     * 시나리오:
     * Paragraph 0: "Hello"
     * Paragraph 1: "|World"
     *
     * 이동 후:
     * Paragraph 0: "Hello|"
     * Paragraph 1: "World"
     *
     * 핵심: Paragraph 경계를 넘어 이전 Paragraph 끝으로 이동
     */
    @Test
    fun `test cursor left movement across paragraphs - Level 2`() {
        // Given: 2 Paragraphs
        val doc = createDocumentWithParagraphs(listOf("Hello", "World"))
        textEditorEngine = initializeEngine(doc, 0, 1, 0) // Paragraph 1, offset 0: "|World"

        // When
        textEditorEngine.moveCursor(CursorDirection.LEFT)

        // Then
        val position = textEditorEngine.getCursorPosition()
        val section = doc.sections.first()
        assertEquals(section.paragraphs[0], position.paragraph) // Paragraph 0
        assertEquals(5, position.offset) // "Hello|"
    }

    /**
     * 테스트 7: Paragraph 간 오른쪽 이동 (Level 2)
     *
     * 시나리오:
     * Paragraph 0: "Hello|"
     * Paragraph 1: "World"
     *
     * 이동 후:
     * Paragraph 0: "Hello"
     * Paragraph 1: "|World"
     *
     * 핵심: Paragraph 경계를 넘어 다음 Paragraph 시작으로 이동
     */
    @Test
    fun `test cursor right movement across paragraphs - Level 2`() {
        // Given: 2 Paragraphs
        val doc = createDocumentWithParagraphs(listOf("Hello", "World"))
        textEditorEngine = initializeEngine(doc, 0, 0, 5) // Paragraph 0, offset 5: "Hello|"

        // When
        textEditorEngine.moveCursor(CursorDirection.RIGHT)

        // Then
        val position = textEditorEngine.getCursorPosition()
        val section = doc.sections.first()
        assertEquals(section.paragraphs[1], position.paragraph) // Paragraph 1
        assertEquals(0, position.offset) // "|World"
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
        val engine = TextEditorEngineImpl(doc, mockPositionCalculator, mockLayoutEngine, mockLogger)
        val section = doc.sections[sectionIndex]
        val paragraph = section.paragraphs[paragraphIndex]
        val (run, runOffset) = paragraph.mapToRun(offset)

        if (run != null) {
            engine.setCursorPosition(
                com.starpiece.docunote.domain.layout.model.DocumentPosition(
                    section = section,
                    paragraph = paragraph,
                    run = run,
                    offset = runOffset
                )
            )
        }

        return engine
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

    private fun createDocumentWithMultipleFormats(
        texts: List<String>,
        formats: List<TextFormat>
    ): Document {
        val runs = texts.mapIndexed { index, text ->
            Run(text = text, format = formats[index])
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
