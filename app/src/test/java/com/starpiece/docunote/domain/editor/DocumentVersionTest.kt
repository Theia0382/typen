package com.starpiece.docunote.domain.editor

import com.starpiece.docunote.createParagraph
import com.starpiece.docunote.domain.common.logging.Logger
import com.starpiece.docunote.domain.document.model.Document
import com.starpiece.docunote.domain.document.model.Run
import com.starpiece.docunote.domain.document.model.Section
import com.starpiece.docunote.domain.document.model.TextAlignment
import com.starpiece.docunote.domain.document.model.TextFormat
import com.starpiece.docunote.domain.editor.model.DeleteDirection
import com.starpiece.docunote.domain.editor.model.SimpleTextFormat
import com.starpiece.docunote.domain.layout.LayoutEngine
import com.starpiece.docunote.domain.layout.PositionCalculator
import com.starpiece.docunote.setCursorToEnd
import io.mockk.mockk
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test

/**
 * [TextEditorEngineImpl.documentVersion] 검증 (DOCUNOTE-138, T1 + T2).
 *
 * # 검증 시나리오
 *
 * - T1: 초기값 0L → mutation 후 증가 → setDocument 후 0L 초기화
 * - T2: 8개 mutation 경로 (insertText, deleteText, applyFormat, applyAlignment,
 *   createNewParagraph, insertPageBreak, deleteRange, applyFormatToRange) 모두 bump 호출
 *
 * # 의도
 *
 * 자동 저장 hook 의 SSoT 인 documentVersion 의 무결성 확보 — 어떤 mutation 경로도
 * bump 누락 시 사용자 데이터 손실 위험.
 */
class DocumentVersionTest {

    private lateinit var document: Document
    private lateinit var section: Section
    private lateinit var layoutEngine: LayoutEngine
    private lateinit var positionCalculator: PositionCalculator
    private lateinit var logger: Logger
    private lateinit var engine: TextEditorEngineImpl

    @Before
    fun setUp() {
        document = Document()
        section = Section()
        document.addSection(section)

        layoutEngine = mockk(relaxUnitFun = true)
        positionCalculator = mockk(relaxed = true)
        logger = mockk(relaxUnitFun = true)
    }

    // ========================================================================
    // T1: 라이프사이클 검증
    // ========================================================================

    @Test
    fun `initial documentVersion is zero`() {
        // Given
        val paragraph = createParagraph(Run(text = "Hello"))
        section.addParagraph(paragraph)
        engine = TextEditorEngineImpl(document, positionCalculator, layoutEngine, logger)

        // Then
        assertEquals(0L, engine.documentVersion.value)
    }

    @Test
    fun `insertText increments documentVersion by 1`() {
        // Given
        val paragraph = createParagraph(Run(text = "Hello"))
        section.addParagraph(paragraph)
        engine = TextEditorEngineImpl(document, positionCalculator, layoutEngine, logger)
        engine.setCursorToEnd(paragraph)
        val initial = engine.documentVersion.value

        // When
        engine.insertText("a")

        // Then
        assertEquals(initial + 1, engine.documentVersion.value)
    }

    @Test
    fun `deleteText increments documentVersion`() {
        // Given
        val paragraph = createParagraph(Run(text = "Hello"))
        section.addParagraph(paragraph)
        engine = TextEditorEngineImpl(document, positionCalculator, layoutEngine, logger)
        engine.setCursorToEnd(paragraph)
        val initial = engine.documentVersion.value

        // When
        engine.deleteText(DeleteDirection.BACKWARD)

        // Then
        assertEquals(initial + 1, engine.documentVersion.value)
    }

    @Test
    fun `setDocument resets documentVersion to zero`() {
        // Given
        val paragraph = createParagraph(Run(text = "Hello"))
        section.addParagraph(paragraph)
        engine = TextEditorEngineImpl(document, positionCalculator, layoutEngine, logger)
        engine.setCursorToEnd(paragraph)
        engine.insertText("a")  // version = 1
        engine.insertText("b")  // version = 2
        assert(engine.documentVersion.value > 0L) { "Version should be > 0 before setDocument" }

        // When: 새 Document 로드
        val newDoc = Document().apply {
            val s = Section()
            addSection(s)
            s.addParagraph(createParagraph(Run(text = "New")))
        }
        engine.setDocument(newDoc)

        // Then: 0L 초기화
        assertEquals(0L, engine.documentVersion.value)
    }

    @Test
    fun `markModified increments documentVersion`() {
        // Given
        val paragraph = createParagraph(Run(text = "Hello"))
        section.addParagraph(paragraph)
        engine = TextEditorEngineImpl(document, positionCalculator, layoutEngine, logger)
        val initial = engine.documentVersion.value

        // When
        engine.markModified()

        // Then
        assertEquals(initial + 1, engine.documentVersion.value)
    }

    // ========================================================================
    // T2: 8 mutation 경로 검증 — 모든 경로가 bump 호출
    // ========================================================================

    @Test
    fun `insertText path bumps version`() {
        val paragraph = createParagraph(Run(text = "Hello"))
        section.addParagraph(paragraph)
        engine = TextEditorEngineImpl(document, positionCalculator, layoutEngine, logger)
        engine.setCursorToEnd(paragraph)

        val before = engine.documentVersion.value
        engine.insertText("X")
        assert(engine.documentVersion.value > before) { "insertText should bump version" }
    }

    @Test
    fun `deleteText BACKWARD path bumps version`() {
        val paragraph = createParagraph(Run(text = "Hello"))
        section.addParagraph(paragraph)
        engine = TextEditorEngineImpl(document, positionCalculator, layoutEngine, logger)
        engine.setCursorToEnd(paragraph)

        val before = engine.documentVersion.value
        engine.deleteText(DeleteDirection.BACKWARD)
        assert(engine.documentVersion.value > before) { "deleteText(BACKWARD) should bump version" }
    }

    @Test
    fun `deleteText FORWARD path bumps version`() {
        val paragraph = createParagraph(Run(text = "Hello"))
        section.addParagraph(paragraph)
        engine = TextEditorEngineImpl(document, positionCalculator, layoutEngine, logger)
        // 커서 시작 위치 → forward 시 'H' 삭제

        val before = engine.documentVersion.value
        engine.deleteText(DeleteDirection.FORWARD)
        assert(engine.documentVersion.value > before) { "deleteText(FORWARD) should bump version" }
    }

    @Test
    fun `applyFormat path bumps version`() {
        val paragraph = createParagraph(Run(text = "Hello"))
        section.addParagraph(paragraph)
        engine = TextEditorEngineImpl(document, positionCalculator, layoutEngine, logger)

        val before = engine.documentVersion.value
        engine.applyFormat(SimpleTextFormat(isBold = true))
        assert(engine.documentVersion.value > before) { "applyFormat should bump version" }
    }

    @Test
    fun `applyAlignment path bumps version`() {
        val paragraph = createParagraph(Run(text = "Hello"))
        section.addParagraph(paragraph)
        engine = TextEditorEngineImpl(document, positionCalculator, layoutEngine, logger)

        val before = engine.documentVersion.value
        engine.applyAlignment(TextAlignment.CENTER)
        assert(engine.documentVersion.value > before) { "applyAlignment should bump version" }
    }

    @Test
    fun `createNewParagraph path bumps version`() {
        val paragraph = createParagraph(Run(text = "Hello"))
        section.addParagraph(paragraph)
        engine = TextEditorEngineImpl(document, positionCalculator, layoutEngine, logger)
        engine.setCursorToEnd(paragraph)

        val before = engine.documentVersion.value
        engine.createNewParagraph()
        assert(engine.documentVersion.value > before) { "createNewParagraph should bump version" }
    }

    @Test
    fun `insertPageBreak path bumps version`() {
        val paragraph = createParagraph(Run(text = "Hello"))
        section.addParagraph(paragraph)
        engine = TextEditorEngineImpl(document, positionCalculator, layoutEngine, logger)
        engine.setCursorToEnd(paragraph)  // 빈 문서가 아니어야 insertPageBreak 가 mutation 수행

        val before = engine.documentVersion.value
        engine.insertPageBreak()
        assert(engine.documentVersion.value > before) { "insertPageBreak should bump version" }
    }

    @Test
    fun `deleteRange path bumps version`() {
        val paragraph = createParagraph(Run(text = "Hello World"))
        section.addParagraph(paragraph)
        engine = TextEditorEngineImpl(document, positionCalculator, layoutEngine, logger)

        val before = engine.documentVersion.value
        engine.deleteRange(paragraph, 0, 5)  // "Hello" 삭제
        assert(engine.documentVersion.value > before) { "deleteRange should bump version" }
    }

    @Test
    fun `applyFormatToRange path bumps version`() {
        val paragraph = createParagraph(Run(text = "Hello World"))
        section.addParagraph(paragraph)
        engine = TextEditorEngineImpl(document, positionCalculator, layoutEngine, logger)

        val before = engine.documentVersion.value
        engine.applyFormatToRange(paragraph, 0, 5, TextFormat(bold = true))
        assert(engine.documentVersion.value > before) { "applyFormatToRange should bump version" }
    }

    // ========================================================================
    // 추가 검증: Multiple mutations 누적 증가
    // ========================================================================

    @Test
    fun `multiple mutations accumulate version`() {
        // Given
        val paragraph = createParagraph(Run(text = "Hello"))
        section.addParagraph(paragraph)
        engine = TextEditorEngineImpl(document, positionCalculator, layoutEngine, logger)
        engine.setCursorToEnd(paragraph)

        // When: 5회 insertText
        repeat(5) { engine.insertText("a") }

        // Then: 5 이상 (insertPageBreak 등 다중 bump 가 아니므로 정확히 5)
        assertEquals(5L, engine.documentVersion.value)
    }
}
