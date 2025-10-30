package com.starpiece.docunote.domain.editor

import com.starpiece.docunote.BaseTest
import com.starpiece.docunote.domain.document.model.Document
import com.starpiece.docunote.domain.document.model.Paragraph
import com.starpiece.docunote.domain.document.model.Run
import com.starpiece.docunote.domain.document.model.Section
import com.starpiece.docunote.domain.document.model.TextFormat
import com.starpiece.docunote.domain.editor.model.CursorDirection
import com.starpiece.docunote.domain.editor.model.CursorPosition
import com.starpiece.docunote.domain.editor.model.SimpleTextFormat
import com.starpiece.docunote.domain.layout.LayoutEngine
import com.starpiece.docunote.domain.layout.PositionCalculator
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.mockito.kotlin.mock

/**
 * Phase 1.5 Day 2-3 통합 테스트
 *
 * CursorPosition 리팩토링 후 커서 이동 동작 검증
 *
 * 핵심 테스트 목표:
 * 1. Run 경계 투명성: "Hello **World**"가 "Hello World"와 동일하게 동작
 * 2. Paragraph offset 기반 커서 이동 정확성
 * 3. Level 1 (Paragraph 내부) / Level 2 (Paragraph 간) 이동 검증
 * 4. 빈 Run, 빈 Paragraph 엣지 케이스 처리
 * 5. 서식 변경 시 커서 위치 유지
 */
class CursorMovementIntegrationTest : BaseTest() {

    private lateinit var textEditorEngine: TextEditorEngine
    private lateinit var mockPositionCalculator: PositionCalculator
    private lateinit var mockLayoutEngine: LayoutEngine

    @Before
    fun setUp() {
        // Create mock dependencies
        mockPositionCalculator = mock()
        mockLayoutEngine = mock()

        // Engine will be initialized per test with specific document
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

    /**
     * 테스트 8: Paragraph 시작에서 왼쪽 이동 불가 (첫 Paragraph)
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
     * 테스트 9: Paragraph 끝에서 오른쪽 이동 불가 (마지막 Paragraph)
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
     * 테스트 10: 빈 Run 처리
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
     * 테스트 11: 빈 Paragraph 처리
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
     * 테스트 12: 한글 텍스트 처리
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
     * 테스트 13: 특수문자 처리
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

    /**
     * 테스트 14: 여러 Paragraph 연속 이동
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
     * 테스트 15: 서식 변경 후 커서 위치 유지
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
     * 테스트 16: 긴 텍스트에서 정확도 검증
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
     * 테스트 17: isAtParagraphStart/End 검증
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

    /**
     * TextEditorEngine 초기화 및 커서 설정
     *
     * @param doc Document
     * @param sectionIndex Section 인덱스
     * @param paragraphIndex Paragraph 인덱스
     * @param offset 커서 offset
     * @return TextEditorEngine
     */
    private fun initializeEngine(
        doc: Document,
        sectionIndex: Int,
        paragraphIndex: Int,
        offset: Int
    ): TextEditorEngine {
        val engine = TextEditorEngineImpl(doc, mockPositionCalculator, mockLayoutEngine)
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
     * 다양한 서식의 Run으로 Document 생성
     *
     * @param texts Run 텍스트 목록
     * @param formats TextFormat 목록
     * @return Document
     */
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
