package com.starpiece.docunote.domain.editor

import com.starpiece.docunote.domain.document.findOwningPermanentPage
import com.starpiece.docunote.domain.document.model.PermanentPage
import com.starpiece.docunote.domain.document.model.TextFormat
import com.starpiece.docunote.domain.editor.fixtures.EditorEngineFixtures
import com.starpiece.docunote.domain.editor.fixtures.StubLayoutEngine
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNotSame
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/**
 * 단위 테스트 — EditorEngineImpl 의 §4 Insert / Delete / Backspace / Format
 * 본문.
 *
 * # 검증 영역
 *
 * - §4.1 InsertText (paragraph 중간 / 끝 / 빈 paragraph / 빈 text 케이스)
 * - §4.2 DeleteBackward (WithinParagraph / MergeWithPreviousParagraph / **NoOp — AC3 핵심**)
 * - §4.2 DeleteForward (paragraph 중간 / 끝 단일 page / 마지막 paragraph 마지막 char)
 * - ApplyTextFormat (selection 범위 Run 분할 + format 적용 + 흐름 횡단 구간별 적용, 참고: editor Spec §4.3.2)
 * - ApplyParagraphFormat (paragraph 단위 format 단일 교체 + 흐름 횡단 구간별 적용, 참고: editor Spec §4.3.1)
 *
 * # AC3 핵심 — cross-PermanentPage Backspace 차단 (I-FP5 강제)
 *
 * [`backspaceAtFirstCharOfPermanentPageShouldBeNoOp`] /
 * [`backspaceAtFirstCharOfSecondPermanentPageShouldBeNoOp`] 가 AC3 검증 영역.
 */
class EditorEngineImplInsertDeleteTest {

    private lateinit var stubLayoutEngine: StubLayoutEngine
    private lateinit var engine: EditorEngineImpl

    @Before
    fun setUp() {
        stubLayoutEngine = StubLayoutEngine()
        engine = EditorEngineImpl(layoutEngine = stubLayoutEngine)
    }

    // =================================================================================
    // §4.1 — InsertText
    // =================================================================================

    @Test
    fun `insertText at paragraph middle should insert text and advance cursor`() {
        val builder = EditorEngineFixtures.singleParagraphDocument("Hello World")
        val cursor = EditorEngineFixtures.cursorAt(builder, paragraphIndex = 0, charOffset = 5)
        val selection = Selection.collapsed(cursor)

        val result = engine.execute(
            document = builder.document,
            cursor = cursor,
            selection = selection,
            command = EditorCommand.InsertText(" beautiful")
        )

        assertEquals(ExecutionOutcome.Success, result.outcome)
        assertEquals(15, result.cursor.charOffset)
        val updatedParagraph = result.document.findOwningPermanentPage(builder.paragraphIds[0])
            ?.first?.flow?.paragraphs?.first { it.id == builder.paragraphIds[0] }
        assertNotNull(updatedParagraph)
        val concatenated = updatedParagraph!!.runs.joinToString("") { it.text }
        assertEquals("Hello beautiful World", concatenated)
    }

    @Test
    fun `insertText at paragraph end should append text`() {
        val builder = EditorEngineFixtures.singleParagraphDocument("Hello")
        val cursor = EditorEngineFixtures.cursorAt(builder, paragraphIndex = 0, charOffset = 5)
        val selection = Selection.collapsed(cursor)

        val result = engine.execute(
            document = builder.document,
            cursor = cursor,
            selection = selection,
            command = EditorCommand.InsertText(" World")
        )

        assertEquals(ExecutionOutcome.Success, result.outcome)
        assertEquals(11, result.cursor.charOffset)
        val updatedParagraph = result.document.findOwningPermanentPage(builder.paragraphIds[0])
            ?.first?.flow?.paragraphs?.first { it.id == builder.paragraphIds[0] }!!
        assertEquals("Hello World", updatedParagraph.runs.joinToString("") { it.text })
    }

    @Test
    fun `insertText into empty paragraph should create new run with text`() {
        val builder = EditorEngineFixtures.emptyParagraphDocument()
        val cursor = EditorEngineFixtures.cursorAt(builder, paragraphIndex = 0, charOffset = 0)
        val selection = Selection.collapsed(cursor)

        val result = engine.execute(
            document = builder.document,
            cursor = cursor,
            selection = selection,
            command = EditorCommand.InsertText("First input")
        )

        assertEquals(ExecutionOutcome.Success, result.outcome)
        assertEquals(11, result.cursor.charOffset)
        val updatedParagraph = result.document.findOwningPermanentPage(builder.paragraphIds[0])
            ?.first?.flow?.paragraphs?.first { it.id == builder.paragraphIds[0] }!!
        assertEquals(1, updatedParagraph.runs.size)
        assertEquals("First input", updatedParagraph.runs.single().text)
    }

    @Test
    fun `insertText with empty string should be NoOp`() {
        val builder = EditorEngineFixtures.singleParagraphDocument("Hello")
        val cursor = EditorEngineFixtures.cursorAt(builder, paragraphIndex = 0, charOffset = 3)
        val selection = Selection.collapsed(cursor)

        val result = engine.execute(
            document = builder.document,
            cursor = cursor,
            selection = selection,
            command = EditorCommand.InsertText("")
        )

        assertTrue(
            "Outcome should be NoOp for empty text",
            result.outcome is ExecutionOutcome.NoOp
        )
        assertSame("Document should be unchanged", builder.document, result.document)
        assertEquals(cursor, result.cursor)
        // StubLayoutEngine.applyTextFlowChange 가 호출되지 않았는지 확인.
        assertEquals(0, stubLayoutEngine.applyTextFlowChangeCalls.size)
    }

    // =================================================================================
    // §4.2 — DeleteBackward (Backspace)
    // =================================================================================

    @Test
    fun `backspace at paragraph middle should delete previous char`() {
        val builder = EditorEngineFixtures.singleParagraphDocument("Hello World")
        val cursor = EditorEngineFixtures.cursorAt(builder, paragraphIndex = 0, charOffset = 6)
        val selection = Selection.collapsed(cursor)

        val result = engine.execute(
            document = builder.document,
            cursor = cursor,
            selection = selection,
            command = EditorCommand.DeleteBackward
        )

        assertEquals(ExecutionOutcome.Success, result.outcome)
        assertEquals(5, result.cursor.charOffset)
        val updatedParagraph = result.document.findOwningPermanentPage(builder.paragraphIds[0])
            ?.first?.flow?.paragraphs?.first { it.id == builder.paragraphIds[0] }!!
        assertEquals("HelloWorld", updatedParagraph.runs.joinToString("") { it.text })
    }

    @Test
    fun `backspace at paragraph start should merge with previous paragraph`() {
        val builder = EditorEngineFixtures.singlePagePhraseDocument(listOf("Hello", "World"))
        // cursor = 두 번째 paragraph 의 charOffset 0
        val cursor = EditorEngineFixtures.cursorAt(builder, paragraphIndex = 1, charOffset = 0)
        val selection = Selection.collapsed(cursor)

        val result = engine.execute(
            document = builder.document,
            cursor = cursor,
            selection = selection,
            command = EditorCommand.DeleteBackward
        )

        assertEquals(ExecutionOutcome.Success, result.outcome)
        // cursor 는 head paragraph (paragraphIds[0]) 의 charOffset 5 (이전 paragraph 의 끝).
        assertEquals(builder.paragraphIds[0], result.cursor.paragraphId)
        assertEquals(5, result.cursor.charOffset)

        val owner = result.document.findOwningPermanentPage(builder.paragraphIds[0])!!
        assertEquals(1, owner.first.flow.paragraphs.size)
        val mergedParagraph = owner.first.flow.paragraphs.single()
        assertEquals("HelloWorld", mergedParagraph.runs.joinToString("") { it.text })
    }

    /**
     * AC3 핵심 검증 — PermanentPage 첫 paragraph 의 charOffset 0 에서 Backspace 는 NoOp.
     *
     * I-FP5 강제로 Document 무변동 + ExecutionOutcome.BackspaceNoOp 보고.
     */
    @Test
    fun `backspaceAtFirstCharOfPermanentPageShouldBeNoOp`() {
        val builder = EditorEngineFixtures.singleParagraphDocument("Hello")
        val cursor = EditorEngineFixtures.cursorAt(builder, paragraphIndex = 0, charOffset = 0)
        val selection = Selection.collapsed(cursor)

        val result = engine.execute(
            document = builder.document,
            cursor = cursor,
            selection = selection,
            command = EditorCommand.DeleteBackward
        )

        assertTrue(
            "Outcome should be BackspaceNoOp for first char of PermanentPage",
            result.outcome is ExecutionOutcome.BackspaceNoOp
        )
        assertSame("Document should be unchanged", builder.document, result.document)
        assertEquals(cursor, result.cursor)
        // StubLayoutEngine.applyTextFlowChange 가 호출되지 않았는지 확인.
        assertEquals(0, stubLayoutEngine.applyTextFlowChangeCalls.size)
    }

    /**
     * AC3 핵심 검증 — 두 번째 PermanentPage 의 첫 paragraph 첫 char 에서 Backspace 도 NoOp.
     *
     * I-FP5 강제: cross-PermanentPage 의 paragraph 병합은 명시 사용자 정책으로만 허용 (spec §4.2.2).
     * 따라서 Editor 가 자동 병합하지 않고 NoOp 으로 처리됩니다.
     */
    @Test
    fun `backspaceAtFirstCharOfSecondPermanentPageShouldBeNoOp`() {
        val builder = EditorEngineFixtures.twoPermanentPagesDocument(
            page1ParagraphText = "Page1Content",
            page2ParagraphText = "Page2Content"
        )
        // cursor = page2 의 첫 paragraph 의 charOffset 0
        val cursor = Cursor(
            paragraphId = builder.paragraphIds[1],
            charOffset = 0
        )
        val selection = Selection.collapsed(cursor)

        val result = engine.execute(
            document = builder.document,
            cursor = cursor,
            selection = selection,
            command = EditorCommand.DeleteBackward
        )

        assertTrue(
            "Backspace at first char of second PermanentPage must be NoOp (I-FP5)",
            result.outcome is ExecutionOutcome.BackspaceNoOp
        )
        assertSame(
            "Document must be unchanged (cross-PermanentPage Backspace blocked)",
            builder.document,
            result.document
        )
        // page2 의 paragraph 가 page1 으로 병합되지 않고 그대로 보존되었는지 확인.
        val page1 = result.document.pages[0] as PermanentPage
        val page2 = result.document.pages[1] as PermanentPage
        assertEquals(1, page1.flow.paragraphs.size)
        assertEquals(1, page2.flow.paragraphs.size)
        assertEquals("Page2Content", page2.flow.paragraphs.single().runs.single().text)
    }

    // =================================================================================
    // §4.2 — DeleteForward
    // =================================================================================

    @Test
    fun `deleteForward at paragraph middle should delete next char`() {
        val builder = EditorEngineFixtures.singleParagraphDocument("Hello World")
        val cursor = EditorEngineFixtures.cursorAt(builder, paragraphIndex = 0, charOffset = 5)
        val selection = Selection.collapsed(cursor)

        val result = engine.execute(
            document = builder.document,
            cursor = cursor,
            selection = selection,
            command = EditorCommand.DeleteForward
        )

        assertEquals(ExecutionOutcome.Success, result.outcome)
        assertEquals(5, result.cursor.charOffset)
        val updatedParagraph = result.document.findOwningPermanentPage(builder.paragraphIds[0])
            ?.first?.flow?.paragraphs?.first { it.id == builder.paragraphIds[0] }!!
        assertEquals("HelloWorld", updatedParagraph.runs.joinToString("") { it.text })
    }

    @Test
    fun `deleteForward at paragraph end with next paragraph should merge with next`() {
        val builder = EditorEngineFixtures.singlePagePhraseDocument(listOf("Hello", "World"))
        // cursor = 첫 번째 paragraph 의 charOffset 5 (paragraph 끝)
        val cursor = EditorEngineFixtures.cursorAt(builder, paragraphIndex = 0, charOffset = 5)
        val selection = Selection.collapsed(cursor)

        val result = engine.execute(
            document = builder.document,
            cursor = cursor,
            selection = selection,
            command = EditorCommand.DeleteForward
        )

        assertEquals(ExecutionOutcome.Success, result.outcome)
        val owner = result.document.findOwningPermanentPage(builder.paragraphIds[0])!!
        assertEquals(1, owner.first.flow.paragraphs.size)
        val mergedParagraph = owner.first.flow.paragraphs.single()
        assertEquals("HelloWorld", mergedParagraph.runs.joinToString("") { it.text })
    }

    @Test
    fun `deleteForward at last char of last paragraph should be NoOp`() {
        val builder = EditorEngineFixtures.singleParagraphDocument("Hello")
        val cursor = EditorEngineFixtures.cursorAt(builder, paragraphIndex = 0, charOffset = 5)
        val selection = Selection.collapsed(cursor)

        val result = engine.execute(
            document = builder.document,
            cursor = cursor,
            selection = selection,
            command = EditorCommand.DeleteForward
        )

        assertTrue(
            "DeleteForward at last char of last paragraph must be NoOp (I-FP5 dual)",
            result.outcome is ExecutionOutcome.BackspaceNoOp
        )
        assertSame("Document should be unchanged", builder.document, result.document)
    }

    // =================================================================================
    // §4.3.2 — ApplyTextFormat
    // =================================================================================

    @Test
    fun `applyTextFormat over selection within single paragraph should split runs and apply format`() {
        val builder = EditorEngineFixtures.singleParagraphDocument("Hello World")
        // selection: chars 0..5 ("Hello")
        val anchor = EditorEngineFixtures.cursorAt(builder, paragraphIndex = 0, charOffset = 0)
        val focus = EditorEngineFixtures.cursorAt(builder, paragraphIndex = 0, charOffset = 5)
        val selection = Selection(anchor = anchor, focus = focus)

        val result = engine.execute(
            document = builder.document,
            cursor = focus,
            selection = selection,
            command = EditorCommand.ApplyTextFormat(TextFormatPatch(bold = true))
        )

        assertEquals(ExecutionOutcome.Success, result.outcome)
        val updatedParagraph = result.document.findOwningPermanentPage(builder.paragraphIds[0])
            ?.first?.flow?.paragraphs?.first { it.id == builder.paragraphIds[0] }!!

        // "Hello" 는 bold = true, " World" 는 bold = false.
        assertEquals(2, updatedParagraph.runs.size)
        assertEquals("Hello", updatedParagraph.runs[0].text)
        assertTrue("First run must have bold = true", updatedParagraph.runs[0].format.bold)
        assertEquals(" World", updatedParagraph.runs[1].text)
        assertTrue("Second run must have bold = false", !updatedParagraph.runs[1].format.bold)
    }

    @Test
    fun `applyTextFormat with cross-PermanentPage selection should bold the per-flow segments`() {
        val builder = EditorEngineFixtures.twoPermanentPagesDocument(
            page1ParagraphText = "PageOne",
            page2ParagraphText = "PageTwo"
        )
        // cross-PermanentPage selection: anchor = page1 paragraph, focus = page2 paragraph.
        val anchor = Cursor(
            paragraphId = builder.paragraphIds[0],
            charOffset = 2
        )
        val focus = Cursor(
            paragraphId = builder.paragraphIds[1],
            charOffset = 4
        )
        val selection = Selection(anchor = anchor, focus = focus)

        val result = engine.execute(
            document = builder.document,
            cursor = focus,
            selection = selection,
            command = EditorCommand.ApplyTextFormat(TextFormatPatch(bold = true))
        )

        assertEquals(ExecutionOutcome.Success, result.outcome)
        val page1 = result.document.findOwningPermanentPage(builder.paragraphIds[0])!!.first
        val page2 = result.document.findOwningPermanentPage(builder.paragraphIds[1])!!.first
        val paragraph1 = page1.flow.paragraphs.single()
        val paragraph2 = page2.flow.paragraphs.single()

        // page1 "PageOne" — "Pa"(평) + "geOne"(굵), 흐름 끝까지.
        assertEquals(2, paragraph1.runs.size)
        assertEquals("Pa", paragraph1.runs[0].text)
        assertTrue(!paragraph1.runs[0].format.bold)
        assertEquals("geOne", paragraph1.runs[1].text)
        assertTrue(paragraph1.runs[1].format.bold)

        // page2 "PageTwo" — 흐름 머리부터 "Page"(굵) + "Two"(평).
        assertEquals(2, paragraph2.runs.size)
        assertEquals("Page", paragraph2.runs[0].text)
        assertTrue(paragraph2.runs[0].format.bold)
        assertEquals("Two", paragraph2.runs[1].text)
        assertTrue(!paragraph2.runs[1].format.bold)

        // 두 흐름은 서로 다른 PermanentPage 로 남는다(흐름 격리 — 잇지 않음).
        assertEquals(2, result.document.pages.size)
    }

    @Test
    fun `applyTextFormat with collapsed selection should be NoOp`() {
        val builder = EditorEngineFixtures.singleParagraphDocument("Hello")
        val cursor = EditorEngineFixtures.cursorAt(builder, paragraphIndex = 0, charOffset = 3)
        val selection = Selection.collapsed(cursor)

        val result = engine.execute(
            document = builder.document,
            cursor = cursor,
            selection = selection,
            command = EditorCommand.ApplyTextFormat(TextFormatPatch(italic = true))
        )

        assertTrue(
            "Outcome should be NoOp for collapsed selection",
            result.outcome is ExecutionOutcome.NoOp
        )
        assertSame("Document should be unchanged", builder.document, result.document)
    }

    @Test
    fun `applyTextFormat over multi-run selection should merge adjacent same-format runs`() {
        // Run1: "Hello" (bold=false), Run2: " World" (italic=true), Run3: "!" (bold=false)
        val builder = EditorEngineFixtures.singleParagraphMultiRunDocument(
            runs = listOf(
                "Hello" to TextFormat(bold = false),
                " World" to TextFormat(italic = true),
                "!" to TextFormat(bold = false)
            )
        )
        // 전체 selection — bold = true 적용
        val anchor = EditorEngineFixtures.cursorAt(builder, paragraphIndex = 0, charOffset = 0)
        val focus = EditorEngineFixtures.cursorAt(builder, paragraphIndex = 0, charOffset = 12)
        val selection = Selection(anchor = anchor, focus = focus)

        val result = engine.execute(
            document = builder.document,
            cursor = focus,
            selection = selection,
            command = EditorCommand.ApplyTextFormat(TextFormatPatch(bold = true))
        )

        assertEquals(ExecutionOutcome.Success, result.outcome)
        val updatedParagraph = result.document.findOwningPermanentPage(builder.paragraphIds[0])
            ?.first?.flow?.paragraphs?.first { it.id == builder.paragraphIds[0] }!!

        // Run1 ("Hello", bold=true), Run2 (" World", italic=true + bold=true), Run3 ("!", bold=true).
        // Run1 / Run3 은 bold=true 동일하지만 Run2 가 italic 으로 인해 분리됨.
        assertEquals(3, updatedParagraph.runs.size)
        assertTrue(updatedParagraph.runs.all { it.format.bold })
        assertTrue(!updatedParagraph.runs[0].format.italic)
        assertTrue(updatedParagraph.runs[1].format.italic)
        assertTrue(!updatedParagraph.runs[2].format.italic)
    }

    // =================================================================================
    // §4.3.1 — ApplyParagraphFormat
    // =================================================================================

    @Test
    fun `applyParagraphFormat with collapsed cursor should update single paragraph format`() {
        val builder = EditorEngineFixtures.singlePagePhraseDocument(listOf("Hello", "World"))
        val cursor = EditorEngineFixtures.cursorAt(builder, paragraphIndex = 0, charOffset = 2)
        val selection = Selection.collapsed(cursor)

        val result = engine.execute(
            document = builder.document,
            cursor = cursor,
            selection = selection,
            command = EditorCommand.ApplyParagraphFormat(
                ParagraphFormatPatch(alignment = com.starpiece.docunote.domain.document.model.TextAlignment.CENTER)
            )
        )

        assertEquals(ExecutionOutcome.Success, result.outcome)
        val owner = result.document.findOwningPermanentPage(builder.paragraphIds[0])!!.first
        // 첫 번째 paragraph 만 alignment = CENTER, 두 번째 paragraph 는 LEFT 보존.
        assertEquals(
            com.starpiece.docunote.domain.document.model.TextAlignment.CENTER,
            owner.flow.paragraphs[0].format.alignment
        )
        assertEquals(
            com.starpiece.docunote.domain.document.model.TextAlignment.LEFT,
            owner.flow.paragraphs[1].format.alignment
        )
    }

    @Test
    fun `applyParagraphFormat with selection covering multiple paragraphs should update all`() {
        val builder = EditorEngineFixtures.singlePagePhraseDocument(
            listOf("First", "Second", "Third")
        )
        val anchor = EditorEngineFixtures.cursorAt(builder, paragraphIndex = 0, charOffset = 1)
        val focus = EditorEngineFixtures.cursorAt(builder, paragraphIndex = 2, charOffset = 1)
        val selection = Selection(anchor = anchor, focus = focus)

        val result = engine.execute(
            document = builder.document,
            cursor = focus,
            selection = selection,
            command = EditorCommand.ApplyParagraphFormat(
                ParagraphFormatPatch(alignment = com.starpiece.docunote.domain.document.model.TextAlignment.RIGHT)
            )
        )

        assertEquals(ExecutionOutcome.Success, result.outcome)
        val owner = result.document.findOwningPermanentPage(builder.paragraphIds[0])!!.first
        // 모든 paragraph (3 개) 가 alignment = RIGHT.
        owner.flow.paragraphs.forEach { paragraph ->
            assertEquals(
                com.starpiece.docunote.domain.document.model.TextAlignment.RIGHT,
                paragraph.format.alignment
            )
        }
    }

    /**
     * ApplyTextFormat 축과 대칭인 흐름 횡단 대조 leg — selection 이 서로 다른 PermanentPage(흐름)
     * 에 걸치면 ApplyParagraphFormat 도 ApplyTextFormat 과 동일하게
     * [com.starpiece.docunote.domain.document.flowSegmentsBetween] 이 분해한 구간마다 독립적으로
     * 적용된다(흐름끼리는 잇지 않음, 참고: editor Spec §4.3.1 · §4.3.2).
     */
    @Test
    fun `applyParagraphFormat with cross-PermanentPage selection should center the per-flow segments`() {
        val builder = EditorEngineFixtures.twoPermanentPagesDocument(
            page1ParagraphText = "PageOne",
            page2ParagraphText = "PageTwo"
        )
        // cross-PermanentPage selection: anchor = page1 paragraph, focus = page2 paragraph.
        val anchor = Cursor(
            paragraphId = builder.paragraphIds[0],
            charOffset = 2
        )
        val focus = Cursor(
            paragraphId = builder.paragraphIds[1],
            charOffset = 4
        )
        val selection = Selection(anchor = anchor, focus = focus)

        val result = engine.execute(
            document = builder.document,
            cursor = focus,
            selection = selection,
            command = EditorCommand.ApplyParagraphFormat(
                ParagraphFormatPatch(
                    alignment = com.starpiece.docunote.domain.document.model.TextAlignment.CENTER
                )
            )
        )

        assertEquals(ExecutionOutcome.Success, result.outcome)
        val page1 = result.document.findOwningPermanentPage(builder.paragraphIds[0])!!.first
        val page2 = result.document.findOwningPermanentPage(builder.paragraphIds[1])!!.first
        assertEquals(
            com.starpiece.docunote.domain.document.model.TextAlignment.CENTER,
            page1.flow.paragraphs.single().format.alignment
        )
        assertEquals(
            com.starpiece.docunote.domain.document.model.TextAlignment.CENTER,
            page2.flow.paragraphs.single().format.alignment
        )
        assertEquals(2, result.document.pages.size)
    }

    // =================================================================================
    // 부수 검증 — immutable copy 패턴 (referential equality)
    // =================================================================================

    @Test
    fun `insertText should produce new Document instance distinct from original`() {
        val builder = EditorEngineFixtures.singleParagraphDocument("Hello")
        val cursor = EditorEngineFixtures.cursorAt(builder, paragraphIndex = 0, charOffset = 5)
        val selection = Selection.collapsed(cursor)

        val result = engine.execute(
            document = builder.document,
            cursor = cursor,
            selection = selection,
            command = EditorCommand.InsertText("!")
        )

        assertNotSame("New Document instance must be returned", builder.document, result.document)
    }
}
