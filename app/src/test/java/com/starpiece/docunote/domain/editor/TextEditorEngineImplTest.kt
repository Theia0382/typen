package com.starpiece.docunote.domain.editor

import com.starpiece.docunote.createParagraph
import com.starpiece.docunote.domain.document.model.Document
import com.starpiece.docunote.domain.document.model.Paragraph
import com.starpiece.docunote.domain.document.model.ParagraphFormat
import com.starpiece.docunote.domain.document.model.Run
import com.starpiece.docunote.domain.document.model.Section
import com.starpiece.docunote.domain.document.model.TextAlignment
import com.starpiece.docunote.domain.document.model.TextFormat
import com.starpiece.docunote.domain.editor.model.CursorDirection
import com.starpiece.docunote.domain.editor.model.DeleteDirection
import com.starpiece.docunote.domain.editor.model.SimpleTextFormat
import com.starpiece.docunote.domain.layout.LayoutEngine
import com.starpiece.docunote.domain.layout.PositionCalculator
import com.starpiece.docunote.domain.layout.model.DocumentPosition
import com.starpiece.docunote.domain.common.logging.Logger
import com.starpiece.docunote.setCursorToEnd
import io.mockk.clearMocks
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/**
 * TextEditorEngineImpl 테스트 (28개 TC)
 *
 * 참고: Domain테스트계획서v2.md Section 3.1 (라인 703-1191)
 *
 * 구성:
 * - 3.1.1 insertText() - 10개 TC
 * - 3.1.2 deleteText(BACKWARD) - 5개 TC
 * - 3.1.3 deleteText(FORWARD) - 3개 TC
 * - 3.1.4 moveCursor() - 6개 TC
 * - 3.1.5 createNewParagraph() - 4개 TC
 *
 * 작성일: 2025-11-05
 * 이슈: DOCUNOTE-67 Phase 1 Task 1.1
 */
class TextEditorEngineImplTest {

    private lateinit var document: Document
    private lateinit var section: Section
    private lateinit var layoutEngine: LayoutEngine
    private lateinit var positionCalculator: PositionCalculator
    private lateinit var logger: Logger
    private lateinit var engine: TextEditorEngineImpl

    @Before
    fun setUp() {
        // 기본 문서 구조 생성
        document = Document()
        section = Section()
        document.addSection(section)

        // Mock 객체 생성
        layoutEngine = mockk(relaxUnitFun = true)
        positionCalculator = mockk(relaxed = true)
        logger = mockk(relaxUnitFun = true)

        // Engine 초기화는 각 테스트에서 수행
    }

    // ========================================================================
    // 3.1.1 insertText() - 10개 TC
    // ========================================================================

    @Test
    fun `insertText should append text to existing run with same format`() {
        // Given: "Hello" Run (normal)
        val paragraph = createParagraph(Run("Hello"))
        section.addParagraph(paragraph)
        engine = TextEditorEngineImpl(document, positionCalculator, layoutEngine, logger)
        engine.setCursorToEnd(paragraph)

        // When: " World" 삽입 (같은 서식)
        engine.insertText(" World")

        // Then: 기존 Run에 추가됨
        assertEquals(1, paragraph.runs.size)
        assertEquals("Hello World", paragraph.runs[0].text)
    }

    @Test
    fun `insertText should split run when format changes`() {
        // Given: "Hello" Run (normal), 커서는 끝
        val paragraph = createParagraph(Run("Hello"))
        section.addParagraph(paragraph)
        engine = TextEditorEngineImpl(document, positionCalculator, layoutEngine, logger)
        engine.setCursorToEnd(paragraph)
        engine.applyFormat(SimpleTextFormat(isBold = true))

        // When: "World" 삽입 (볼드)
        engine.insertText("World")

        // Then: 2개 Run으로 분할
        assertEquals(2, paragraph.runs.size)
        assertEquals("Hello", paragraph.runs[0].text)
        assertFalse(paragraph.runs[0].format.bold)
        assertEquals("World", paragraph.runs[1].text)
        assertTrue(paragraph.runs[1].format.bold)
    }

    @Test
    fun `insertText should insert in middle of run when format matches`() {
        // Given: "HelloWorld" Run, 커서는 offset 5 (o와 W 사이)
        val run = Run("HelloWorld")
        val paragraph = createParagraph(run)
        section.addParagraph(paragraph)
        engine = TextEditorEngineImpl(document, positionCalculator, layoutEngine, logger)
        engine.setCursorPosition(DocumentPosition(section, paragraph, run, 5))

        // When: " " 삽입
        engine.insertText(" ")

        // Then: Run에 직접 삽입됨
        assertEquals(1, paragraph.runs.size)
        assertEquals("Hello World", paragraph.runs[0].text)
    }

    @Test
    fun `insertText should split run at insertion point when format changes`() {
        // Given: "HelloWorld" Run (normal), 커서는 offset 5
        val run = Run("HelloWorld")
        val paragraph = createParagraph(run)
        section.addParagraph(paragraph)
        engine = TextEditorEngineImpl(document, positionCalculator, layoutEngine, logger)
        engine.setCursorPosition(DocumentPosition(section, paragraph, run, 5))
        engine.applyFormat(SimpleTextFormat(isBold = true))

        // When: "X" 삽입 (볼드)
        engine.insertText("X")

        // Then: 3개 Run으로 분할
        assertEquals(3, paragraph.runs.size)
        assertEquals("Hello", paragraph.runs[0].text)
        assertFalse(paragraph.runs[0].format.bold)
        assertEquals("X", paragraph.runs[1].text)
        assertTrue(paragraph.runs[1].format.bold)
        assertEquals("World", paragraph.runs[2].text)
        assertFalse(paragraph.runs[2].format.bold)
    }

    @Test
    fun `insertText should create new run in empty paragraph`() {
        // Given: 빈 Paragraph
        val paragraph = Paragraph()
        section.addParagraph(paragraph)
        engine = TextEditorEngineImpl(document, positionCalculator, layoutEngine, logger)
        engine.setCursorPosition(DocumentPosition(section, paragraph, null, 0))

        // When: "Hello" 삽입
        engine.insertText("Hello")

        // Then: 새 Run 생성
        assertEquals(1, paragraph.runs.size)
        assertEquals("Hello", paragraph.runs[0].text)
    }

    @Test
    fun `insertText should trigger adjacent run merging with same format`() {
        // Given: "Hello" (normal) + "World" (normal) 2개 Run
        val paragraph = createParagraph(Run("Hello"), Run("World"))
        section.addParagraph(paragraph)
        engine = TextEditorEngineImpl(document, positionCalculator, layoutEngine, logger)
        engine.setCursorToEnd(paragraph)

        // When: " " 삽입 (같은 서식)
        engine.insertText(" ")

        // Then: mergeAdjacentRunsWithSameFormat() 호출로 2개 → 1개 병합
        assertEquals(1, paragraph.runs.size)
        assertEquals("HelloWorld ", paragraph.runs[0].text)
    }

    @Test
    fun `insertText should update cursor position correctly`() {
        // Given: "Hello" Run, 커서는 시작 (offset 0)
        val paragraph = createParagraph(Run("Hello"))
        section.addParagraph(paragraph)
        engine = TextEditorEngineImpl(document, positionCalculator, layoutEngine, logger)
        engine.setCursorPosition(DocumentPosition(section, paragraph, paragraph.runs[0], 0))

        // When: "X" 삽입
        engine.insertText("X")

        // Then: 커서는 offset 1로 이동
        val cursor = engine.getCursorPosition()
        assertEquals(1, cursor.offset)
    }

    @Test
    fun `insertText should invalidate layout engine`() {
        // Given
        val paragraph = createParagraph(Run("Hello"))
        section.addParagraph(paragraph)
        engine = TextEditorEngineImpl(document, positionCalculator, layoutEngine, logger)
        engine.setCursorToEnd(paragraph)

        // When
        engine.insertText("X")

        // Then
        verify(atLeast = 1) { layoutEngine.invalidate(paragraph) }
    }

    @Test
    fun `insertText should handle multi-character insertion`() {
        // Given: 빈 Paragraph
        val paragraph = Paragraph()
        section.addParagraph(paragraph)
        engine = TextEditorEngineImpl(document, positionCalculator, layoutEngine, logger)
        engine.setCursorPosition(DocumentPosition(section, paragraph, null, 0))

        // When: 긴 문자열 삽입
        engine.insertText("The quick brown fox")

        // Then
        assertEquals("The quick brown fox", paragraph.getText())
    }

    @Test
    fun `insertText should do nothing when empty string inserted`() {
        // Given
        val paragraph = createParagraph(Run("Hello"))
        section.addParagraph(paragraph)
        engine = TextEditorEngineImpl(document, positionCalculator, layoutEngine, logger)
        val initialRunCount = paragraph.runs.size

        // When
        engine.insertText("")

        // Then: 변화 없음
        assertEquals(initialRunCount, paragraph.runs.size)
        assertEquals("Hello", paragraph.runs[0].text)
    }

    // ========================================================================
    // 3.1.2 deleteText(BACKWARD) - 5개 TC
    // ========================================================================

    @Test
    fun `deleteBackward should delete single character in paragraph`() {
        // Given: "Hello" Run, 커서는 offset 5 (끝)
        val paragraph = createParagraph(Run("Hello"))
        section.addParagraph(paragraph)
        engine = TextEditorEngineImpl(document, positionCalculator, layoutEngine, logger)
        engine.setCursorToEnd(paragraph)

        // When: Backspace
        engine.deleteText(DeleteDirection.BACKWARD)

        // Then: "Hell"
        assertEquals("Hell", paragraph.runs[0].text)
        assertEquals(4, engine.getCursorPosition().offset)
    }

    @Test
    fun `deleteBackward should delete across runs without merging when format differs`() {
        // Given: "Hello" (normal) + "World" (bold), 커서는 "World" 시작
        val run1 = Run(text = "Hello", format = TextFormat())
        val run2 = Run(text = "World", format = TextFormat(bold = true))
        val paragraph = createParagraph(run1, run2)
        section.addParagraph(paragraph)
        engine = TextEditorEngineImpl(document, positionCalculator, layoutEngine, logger)
        engine.setCursorPosition(DocumentPosition(section, paragraph, run2, 0))

        // When: Backspace
        engine.deleteText(DeleteDirection.BACKWARD)

        // Then: run1 마지막 문자 삭제, "Hell" + "World"
        assertEquals(2, paragraph.runs.size)
        assertEquals("Hell", paragraph.runs[0].text)
        assertEquals("World", paragraph.runs[1].text)
    }

    @Test
    fun `deleteBackward should merge paragraphs without merging runs when format differs`() {
        // Given: P1 "Hello" (normal), P2 "World" (bold), 커서는 P2 시작
        val paragraph1 = createParagraph(Run("Hello"))
        val paragraph2 = createParagraph(Run(text = "World", format = TextFormat(bold = true)))
        section.addParagraph(paragraph1)
        section.addParagraph(paragraph2)
        engine = TextEditorEngineImpl(document, positionCalculator, layoutEngine, logger)
        engine.setCursorPosition(DocumentPosition(section, paragraph2, paragraph2.runs[0], 0))

        // When: Backspace
        engine.deleteText(DeleteDirection.BACKWARD)

        // Then: P2가 P1로 병합, Run은 그대로 (2개)
        assertEquals(1, section.paragraphs.size)
        assertEquals(2, section.paragraphs[0].runs.size)
        assertEquals("Hello", section.paragraphs[0].runs[0].text)
        assertEquals("World", section.paragraphs[0].runs[1].text)
    }

    @Test
    fun `deleteBackward should merge paragraphs and runs when format matches`() {
        // Given: P1 "Hello" (normal), P2 "World" (normal), 커서는 P2 시작
        val paragraph1 = createParagraph(Run("Hello"))
        val paragraph2 = createParagraph(Run("World"))
        section.addParagraph(paragraph1)
        section.addParagraph(paragraph2)
        engine = TextEditorEngineImpl(document, positionCalculator, layoutEngine, logger)
        engine.setCursorPosition(DocumentPosition(section, paragraph2, paragraph2.runs[0], 0))

        // When: Backspace
        engine.deleteText(DeleteDirection.BACKWARD)

        // Then: P2가 P1로 병합, Run도 병합 (1개)
        assertEquals(1, section.paragraphs.size)
        assertEquals(1, section.paragraphs[0].runs.size)
        assertEquals("HelloWorld", section.paragraphs[0].runs[0].text)
    }

    @Test
    fun `deleteBackward should do nothing at document start`() {
        // Given: 첫 Paragraph 시작, 커서는 offset 0
        val paragraph = createParagraph(Run("Hello"))
        section.addParagraph(paragraph)
        engine = TextEditorEngineImpl(document, positionCalculator, layoutEngine, logger)
        engine.setCursorPosition(DocumentPosition(section, paragraph, paragraph.runs[0], 0))

        // When: Backspace
        engine.deleteText(DeleteDirection.BACKWARD)

        // Then: 변화 없음
        assertEquals("Hello", paragraph.runs[0].text)
        assertEquals(0, engine.getCursorPosition().offset)
    }

    // ========================================================================
    // 3.1.3 deleteText(FORWARD) - 3개 TC
    // ========================================================================

    @Test
    fun `deleteForward should delete single character in paragraph`() {
        // Given: "Hello", 커서는 offset 0 (시작)
        val paragraph = createParagraph(Run("Hello"))
        section.addParagraph(paragraph)
        engine = TextEditorEngineImpl(document, positionCalculator, layoutEngine, logger)
        engine.setCursorPosition(DocumentPosition(section, paragraph, paragraph.runs[0], 0))

        // When: Delete
        engine.deleteText(DeleteDirection.FORWARD)

        // Then: "ello"
        assertEquals("ello", paragraph.runs[0].text)
        assertEquals(0, engine.getCursorPosition().offset) // 커서 유지
    }

    @Test
    fun `deleteForward should merge paragraphs when at paragraph end`() {
        // Given: P1 "Hello", P2 "World", 커서는 P1 끝
        val paragraph1 = createParagraph(Run("Hello"))
        val paragraph2 = createParagraph(Run("World"))
        section.addParagraph(paragraph1)
        section.addParagraph(paragraph2)
        engine = TextEditorEngineImpl(document, positionCalculator, layoutEngine, logger)
        engine.setCursorToEnd(paragraph1)

        // When: Delete
        engine.deleteText(DeleteDirection.FORWARD)

        // Then: P2가 P1로 병합
        assertEquals(1, section.paragraphs.size)
        assertEquals("HelloWorld", section.paragraphs[0].getText())
    }

    @Test
    fun `deleteForward should do nothing at document end`() {
        // Given: 마지막 Paragraph, 커서는 끝
        val paragraph = createParagraph(Run("Hello"))
        section.addParagraph(paragraph)
        engine = TextEditorEngineImpl(document, positionCalculator, layoutEngine, logger)
        engine.setCursorToEnd(paragraph)

        // When: Delete
        engine.deleteText(DeleteDirection.FORWARD)

        // Then: 변화 없음
        assertEquals("Hello", paragraph.runs[0].text)
    }

    // ========================================================================
    // 3.1.4 moveCursor() - 6개 TC
    // ========================================================================

    @Test
    fun `moveCursorLeft should move within paragraph`() {
        // Given: "Hello", 커서는 offset 3
        val paragraph = createParagraph(Run("Hello"))
        section.addParagraph(paragraph)
        engine = TextEditorEngineImpl(document, positionCalculator, layoutEngine, logger)
        engine.setCursorPosition(DocumentPosition(section, paragraph, paragraph.runs[0], 3))

        // When
        engine.moveCursor(CursorDirection.LEFT)

        // Then: offset 2
        assertEquals(2, engine.getCursorPosition().offset)
    }

    @Test
    fun `moveCursorLeft should move to previous paragraph end when at start`() {
        // Given: P1 "Hello", P2 "World", 커서는 P2 시작 (offset 0)
        val paragraph1 = createParagraph(Run("Hello"))
        val paragraph2 = createParagraph(Run("World"))
        section.addParagraph(paragraph1)
        section.addParagraph(paragraph2)
        engine = TextEditorEngineImpl(document, positionCalculator, layoutEngine, logger)
        engine.setCursorPosition(DocumentPosition(section, paragraph2, paragraph2.runs[0], 0))

        // When
        engine.moveCursor(CursorDirection.LEFT)

        // Then: P1 끝으로 이동 (offset 5)
        val cursor = engine.getCursorPosition()
        assertEquals(paragraph1, cursor.paragraph)
        assertEquals(5, cursor.offset) // "Hello".length
    }

    @Test
    fun `moveCursorLeft should do nothing at document start`() {
        // Given: 첫 Paragraph 시작
        val paragraph = createParagraph(Run("Hello"))
        section.addParagraph(paragraph)
        engine = TextEditorEngineImpl(document, positionCalculator, layoutEngine, logger)
        engine.setCursorPosition(DocumentPosition(section, paragraph, paragraph.runs[0], 0))

        // When
        engine.moveCursor(CursorDirection.LEFT)

        // Then: 이동 없음
        assertEquals(0, engine.getCursorPosition().offset)
    }

    @Test
    fun `moveCursorRight should move within paragraph`() {
        // Given: "Hello", 커서는 offset 2
        val paragraph = createParagraph(Run("Hello"))
        section.addParagraph(paragraph)
        engine = TextEditorEngineImpl(document, positionCalculator, layoutEngine, logger)
        engine.setCursorPosition(DocumentPosition(section, paragraph, paragraph.runs[0], 2))

        // When
        engine.moveCursor(CursorDirection.RIGHT)

        // Then: offset 3
        assertEquals(3, engine.getCursorPosition().offset)
    }

    @Test
    fun `moveCursorRight should move to next paragraph start when at end`() {
        // Given: P1 "Hello", P2 "World", 커서는 P1 끝
        val paragraph1 = createParagraph(Run("Hello"))
        val paragraph2 = createParagraph(Run("World"))
        section.addParagraph(paragraph1)
        section.addParagraph(paragraph2)
        engine = TextEditorEngineImpl(document, positionCalculator, layoutEngine, logger)
        engine.setCursorToEnd(paragraph1)

        // When
        engine.moveCursor(CursorDirection.RIGHT)

        // Then: P2 시작으로 이동
        val cursor = engine.getCursorPosition()
        assertEquals(paragraph2, cursor.paragraph)
        assertEquals(0, cursor.offset)
    }

    @Test
    fun `moveCursorRight should do nothing at document end`() {
        // Given: 마지막 Paragraph 끝
        val paragraph = createParagraph(Run("Hello"))
        section.addParagraph(paragraph)
        engine = TextEditorEngineImpl(document, positionCalculator, layoutEngine, logger)
        engine.setCursorToEnd(paragraph)

        // When
        engine.moveCursor(CursorDirection.RIGHT)

        // Then: 이동 없음
        val cursor = engine.getCursorPosition()
        assertEquals(paragraph, cursor.paragraph)
        assertEquals(5, cursor.offset) // "Hello".length
    }

    // ========================================================================
    // 3.1.5 createNewParagraph() - 4개 TC
    // ========================================================================

    @Test
    fun `createNewParagraph should split run at cursor position`() {
        // Given: "HelloWorld", 커서는 offset 5
        val run = Run("HelloWorld")
        val paragraph = createParagraph(run)
        section.addParagraph(paragraph)
        engine = TextEditorEngineImpl(document, positionCalculator, layoutEngine, logger)
        engine.setCursorPosition(DocumentPosition(section, paragraph, run, 5))

        // When: Enter
        engine.createNewParagraph()

        // Then: 2개 Paragraph, "Hello" + "World"
        assertEquals(2, section.paragraphs.size)
        assertEquals("Hello", section.paragraphs[0].getText())
        assertEquals("World", section.paragraphs[1].getText())

        // 커서는 새 Paragraph 시작
        val cursor = engine.getCursorPosition()
        assertEquals(section.paragraphs[1], cursor.paragraph)
        assertEquals(0, cursor.offset)
    }

    @Test
    fun `createNewParagraph should create empty new paragraph when at run end`() {
        // Given: "Hello", 커서는 끝
        val paragraph = createParagraph(Run("Hello"))
        section.addParagraph(paragraph)
        engine = TextEditorEngineImpl(document, positionCalculator, layoutEngine, logger)
        engine.setCursorToEnd(paragraph)

        // When: Enter
        engine.createNewParagraph()

        // Then: P1 "Hello", P2 "" (빈 Run)
        assertEquals(2, section.paragraphs.size)
        assertEquals("Hello", section.paragraphs[0].getText())
        assertEquals("", section.paragraphs[1].getText())
    }

    @Test
    fun `createNewParagraph should inherit paragraph format`() {
        // Given: Paragraph (alignment = CENTER)
        val paragraph = Paragraph(format = ParagraphFormat(alignment = TextAlignment.CENTER))
        paragraph.addElement(Run("Hello"))
        section.addParagraph(paragraph)
        engine = TextEditorEngineImpl(document, positionCalculator, layoutEngine, logger)
        engine.setCursorToEnd(paragraph)

        // When: Enter
        engine.createNewParagraph()

        // Then: 새 Paragraph도 CENTER
        assertEquals(TextAlignment.CENTER, section.paragraphs[1].format.alignment)
    }

    @Test
    fun `createNewParagraph should invalidate both paragraphs`() {
        // Given
        val paragraph = createParagraph(Run("Hello"))
        section.addParagraph(paragraph)
        engine = TextEditorEngineImpl(document, positionCalculator, layoutEngine, logger)
        engine.setCursorToEnd(paragraph)
        clearMocks(layoutEngine) // 이전 호출 제거

        // When
        engine.createNewParagraph()

        // Then: 두 Paragraph 모두 invalidate 호출
        verify(exactly = 2) { layoutEngine.invalidate(any()) }
    }
}
