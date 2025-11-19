package com.starpiece.docunote.domain.editor

import com.starpiece.docunote.BaseTest
import com.starpiece.docunote.domain.document.model.Document
import com.starpiece.docunote.domain.document.model.Paragraph
import com.starpiece.docunote.domain.document.model.Run
import com.starpiece.docunote.domain.document.model.Section
import com.starpiece.docunote.domain.editor.model.CursorDirection
import com.starpiece.docunote.domain.layout.LayoutEngine
import com.starpiece.docunote.domain.layout.PositionCalculator
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.mockito.kotlin.mock

/**
 * CursorMovement 통합 테스트 - 엣지 케이스 (Edge Cases)
 *
 * 테스트 범위:
 * - 문서 경계
 * - 빈 Run/Paragraph
 * - 한글/특수문자
 */
class CursorMovementEdgeCasesIntegrationTest : BaseTest() {

    private lateinit var textEditorEngine: TextEditorEngine
    private lateinit var mockPositionCalculator: PositionCalculator
    private lateinit var mockLayoutEngine: LayoutEngine

    @Before
    fun setUp() {
        mockPositionCalculator = mock()
        mockLayoutEngine = mock()
    }

    /**
     * 테스트 1: Paragraph 시작에서 왼쪽 이동 불가 (첫 Paragraph)
     *
     * 시나리오: "|Hello" (첫 번째 Paragraph)
     * 이동 시도: 변화 없음
     *
     * 핵심: 문서 시작점에서는 더 이상 이동 불가
     */
    @Test
    fun `test cursor left movement at document start - no change`() {
        // Given: Single Paragraph at start
        val doc = createDocumentWithRuns(listOf("Hello"))
        textEditorEngine = initializeEngine(doc, 0, 0, 0) // "|Hello"

        val initialPosition = textEditorEngine.getCursorPosition()

        // When
        textEditorEngine.moveCursor(CursorDirection.LEFT)

        // Then
        val finalPosition = textEditorEngine.getCursorPosition()
        assertEquals(initialPosition.paragraph, finalPosition.paragraph)
        assertEquals(initialPosition.offset, finalPosition.offset)
        assertEquals(0, finalPosition.offset)
    }

    /**
     * 테스트 2: Paragraph 끝에서 오른쪽 이동 불가 (마지막 Paragraph)
     *
     * 시나리오: "Hello|" (마지막 Paragraph)
     * 이동 시도: 변화 없음
     *
     * 핵심: 문서 끝점에서는 더 이상 이동 불가
     */
    @Test
    fun `test cursor right movement at document end - no change`() {
        // Given: Single Paragraph at end
        val doc = createDocumentWithRuns(listOf("Hello"))
        textEditorEngine = initializeEngine(doc, 0, 0, 5) // "Hello|"

        val initialPosition = textEditorEngine.getCursorPosition()

        // When
        textEditorEngine.moveCursor(CursorDirection.RIGHT)

        // Then
        val finalPosition = textEditorEngine.getCursorPosition()
        assertEquals(initialPosition.paragraph, finalPosition.paragraph)
        assertEquals(initialPosition.offset, finalPosition.offset)
        assertEquals(5, finalPosition.offset)
    }

    /**
     * 테스트 3: 빈 Run 처리
     *
     * 시나리오: "Hello" + "" + "World" (중간에 빈 Run)
     * 커서 이동: "Hello|" → "Hello|World"
     *
     * 핵심: 빈 Run은 커서 이동에 영향 없음
     */
    @Test
    fun `test cursor movement with empty run in middle`() {
        // Given: 3 Runs, 중간이 빈 문자열
        val doc = createDocumentWithRuns(listOf("Hello", "", "World"))
        textEditorEngine = initializeEngine(doc, 0, 0, 5) // "Hello|"

        // When
        textEditorEngine.moveCursor(CursorDirection.RIGHT)

        // Then
        val position = textEditorEngine.getCursorPosition()
        assertEquals(6, position.offset) // "Hello|World" (빈 Run 건너뜀)
    }

    /**
     * 테스트 4: 빈 Paragraph 처리
     *
     * 시나리오:
     * Paragraph 0: "Hello|"
     * Paragraph 1: "" (빈 Paragraph)
     * Paragraph 2: "World"
     *
     * 이동: Paragraph 0 → Paragraph 1 → Paragraph 2
     *
     * 핵심: 빈 Paragraph에서도 정상 이동
     */
    @Test
    fun `test cursor movement through empty paragraph`() {
        // Given: 3 Paragraphs (중간이 빈 Paragraph)
        val doc = createDocumentWithParagraphs(listOf("Hello", "", "World"))
        textEditorEngine = initializeEngine(doc, 0, 0, 5) // Paragraph 0, offset 5

        // When & Then
        textEditorEngine.moveCursor(CursorDirection.RIGHT)
        var position = textEditorEngine.getCursorPosition()
        assertEquals(0, position.offset) // Paragraph 1 시작
        assertEquals("", position.paragraph.getText())

        textEditorEngine.moveCursor(CursorDirection.RIGHT)
        position = textEditorEngine.getCursorPosition()
        assertEquals(0, position.offset) // Paragraph 2 시작
        assertEquals("World", position.paragraph.getText())
    }

    /**
     * 테스트 5: 한글 텍스트 처리
     *
     * 시나리오: "안녕|하세요" → "안녕하|세요"
     * Run 구조: "안녕" + "하세요" (2 Runs)
     *
     * 핵심: 유니코드 문자도 정확히 1 offset씩 이동
     */
    @Test
    fun `test cursor movement with Korean text`() {
        // Given: "안녕" + "하세요" (2 Runs)
        val doc = createDocumentWithRuns(listOf("안녕", "하세요"))
        textEditorEngine = initializeEngine(doc, 0, 0, 2) // "안녕|하세요"

        // When
        textEditorEngine.moveCursor(CursorDirection.RIGHT)

        // Then
        val position = textEditorEngine.getCursorPosition()
        assertEquals(3, position.offset) // "안녕하|세요"

        // Run 매핑 확인
        val (run, runOffset) = position.paragraph.mapToRun(position.offset)
        assertEquals("하세요", run?.text)
        assertEquals(1, runOffset)
    }

    /**
     * 테스트 6: 특수문자 처리
     *
     * 시나리오: "Hello\n|World" (개행 문자 포함)
     * 커서 이동: 정상 처리
     *
     * 핵심: 특수문자도 일반 문자처럼 처리
     */
    @Test
    fun `test cursor movement with special characters`() {
        // Given: "Hello\n" + "World" (개행 포함)
        val doc = createDocumentWithRuns(listOf("Hello\n", "World"))
        textEditorEngine = initializeEngine(doc, 0, 0, 6) // "Hello\n|World"

        // When
        textEditorEngine.moveCursor(CursorDirection.LEFT)

        // Then
        val position = textEditorEngine.getCursorPosition()
        assertEquals(5, position.offset) // "Hello|\nWorld"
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
        val runs = texts.map { Run(text = it) }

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
