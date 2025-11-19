package com.starpiece.docunote.domain.editor

import com.starpiece.docunote.BaseTest
import com.starpiece.docunote.domain.document.model.Document
import com.starpiece.docunote.domain.document.model.Paragraph
import com.starpiece.docunote.domain.document.model.Run
import com.starpiece.docunote.domain.document.model.Section
import com.starpiece.docunote.domain.document.model.TextFormat
import com.starpiece.docunote.domain.editor.model.CursorDirection
import com.starpiece.docunote.domain.editor.model.SimpleTextFormat
import com.starpiece.docunote.domain.layout.LayoutEngine
import com.starpiece.docunote.domain.layout.PositionCalculator
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.mockito.kotlin.mock

/**
 * CursorMovement 통합 테스트 - 복잡한 시나리오 (Complex Scenarios)
 *
 * 테스트 범위:
 * - 다중 Paragraph 순회
 * - 서식 변경 후 커서 위치
 * - 긴 텍스트 정확도
 * - 경계 플래그 검증
 */
class CursorMovementComplexIntegrationTest : BaseTest() {

    private lateinit var textEditorEngine: TextEditorEngine
    private lateinit var mockPositionCalculator: PositionCalculator
    private lateinit var mockLayoutEngine: LayoutEngine

    @Before
    fun setUp() {
        mockPositionCalculator = mock()
        mockLayoutEngine = mock()
    }

    /**
     * 테스트 1: 여러 Paragraph 연속 이동
     *
     * 시나리오:
     * Paragraph 0: "A"
     * Paragraph 1: "B"
     * Paragraph 2: "C"
     *
     * 이동: A| → |B → B| → |C → C|
     *
     * 핵심: 여러 Paragraph를 순회하며 정확히 이동
     */
    @Test
    fun `test cursor movement across multiple paragraphs`() {
        // Given: 3 Paragraphs
        val doc = createDocumentWithParagraphs(listOf("A", "B", "C"))
        textEditorEngine = initializeEngine(doc, 0, 0, 1) // "A|"

        val section = doc.sections.first()

        // When & Then
        textEditorEngine.moveCursor(CursorDirection.RIGHT)
        var position = textEditorEngine.getCursorPosition()
        assertEquals(section.paragraphs[1], position.paragraph)
        assertEquals(0, position.offset) // "|B"

        textEditorEngine.moveCursor(CursorDirection.RIGHT)
        position = textEditorEngine.getCursorPosition()
        assertEquals(section.paragraphs[1], position.paragraph)
        assertEquals(1, position.offset) // "B|"

        textEditorEngine.moveCursor(CursorDirection.RIGHT)
        position = textEditorEngine.getCursorPosition()
        assertEquals(section.paragraphs[2], position.paragraph)
        assertEquals(0, position.offset) // "|C"

        textEditorEngine.moveCursor(CursorDirection.RIGHT)
        position = textEditorEngine.getCursorPosition()
        assertEquals(section.paragraphs[2], position.paragraph)
        assertEquals(1, position.offset) // "C|"
    }

    /**
     * 테스트 2: 서식 변경 후 커서 위치 유지
     *
     * 시나리오: "Hel|lo" → Bold 적용 → "Hel|lo" (위치 동일)
     * Run 구조 변화: "Hello" → "Hel" + "lo" (2 Runs)
     *
     * 핵심: 서식 변경이 커서 offset에 영향 없음
     */
    @Test
    fun `test cursor position maintained after formatting change`() {
        // Given: "Hello" (단일 Run)
        val doc = createDocumentWithRuns(listOf("Hello"))
        textEditorEngine = initializeEngine(doc, 0, 0, 3) // "Hel|lo"

        val initialOffset = textEditorEngine.getCursorPosition().offset

        // When: Bold 적용 (Run 분할 발생)
        textEditorEngine.applyFormat(SimpleTextFormat(isBold = true))

        // Then: Paragraph offset 유지
        val finalPosition = textEditorEngine.getCursorPosition()
        assertEquals(initialOffset, finalPosition.offset) // offset 변화 없음
        assertEquals(3, finalPosition.offset)
    }

    /**
     * 테스트 3: 긴 텍스트에서 정확도 검증
     *
     * 시나리오: 100자 텍스트의 중간 위치 이동
     * Run 구조: 10개 Run (각 10자)
     *
     * 핵심: 긴 텍스트에서도 정확한 offset 계산
     */
    @Test
    fun `test cursor movement accuracy in long text`() {
        // Given: 10개 Run, 각 10자 (총 100자)
        val runs = (0 until 10).map { "Text$it-123" } // 각 10자
        val doc = createDocumentWithRuns(runs)
        textEditorEngine = initializeEngine(doc, 0, 0, 50) // 중간 위치

        // When: 10칸 오른쪽 이동
        repeat(10) {
            textEditorEngine.moveCursor(CursorDirection.RIGHT)
        }

        // Then
        val position = textEditorEngine.getCursorPosition()
        assertEquals(60, position.offset)

        // Backward 10칸
        repeat(10) {
            textEditorEngine.moveCursor(CursorDirection.LEFT)
        }

        val finalPosition = textEditorEngine.getCursorPosition()
        assertEquals(50, finalPosition.offset)
    }

    /**
     * 테스트 4: isAtParagraphStart/End 검증
     *
     * 시나리오: Paragraph 시작/끝 플래그 정확도 검증
     *
     * 핵심: CursorPosition helper 메서드 동작 확인
     */
    @Test
    fun `test cursor position boundary flags`() {
        // Given: "Hello"
        val doc = createDocumentWithRuns(listOf("Hello"))

        // Test start
        textEditorEngine = initializeEngine(doc, 0, 0, 0)
        var position = textEditorEngine.getCursorPosition()
        assertTrue(position.isAtParagraphStart())
        assertFalse(position.isAtParagraphEnd())

        // Test middle
        textEditorEngine = initializeEngine(doc, 0, 0, 3)
        position = textEditorEngine.getCursorPosition()
        assertFalse(position.isAtParagraphStart())
        assertFalse(position.isAtParagraphEnd())

        // Test end
        textEditorEngine = initializeEngine(doc, 0, 0, 5)
        position = textEditorEngine.getCursorPosition()
        assertFalse(position.isAtParagraphStart())
        assertTrue(position.isAtParagraphEnd())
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

    private fun createDocumentWithRuns(texts: List<String>): Document {
        val runs = texts.map { Run(text = it, format = TextFormat()) }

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
