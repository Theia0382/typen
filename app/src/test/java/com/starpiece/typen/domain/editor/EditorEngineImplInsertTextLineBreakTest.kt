package com.starpiece.typen.domain.editor

import com.starpiece.typen.document.Emu
import com.starpiece.typen.document.RectEMU
import com.starpiece.typen.document.model.PermanentPage
import com.starpiece.typen.document.CaretPosition
import com.starpiece.typen.domain.editor.fixtures.EditorEngineFixtures
import com.starpiece.typen.domain.editor.fixtures.StubLayoutEngine
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import com.starpiece.typen.document.layout.domain.DefaultElementPageTranslation

/**
 * 단위 테스트 — EditorEngineImpl 의 §4.1 InsertText 안 `'\n'`
 * 분기 (Domain Layer SSoT — F6 fix).
 *
 * # 검증 영역
 *
 * -2 (Domain Layer SSoT) + 정합:
 *
 * - **`text == "\n"` 단독** → InsertParagraphBreak 단일 dispatch (paragraph 분할).
 * - **`text == "Hello\nWorld"`** → InsertText("Hello") + InsertParagraphBreak +
 *   InsertText("World") atomic 합성.
 * - **`text == "\nHello"`** → InsertParagraphBreak + InsertText("Hello").
 * - **`text == "Hello\n"`** → InsertText("Hello") + InsertParagraphBreak.
 * - **`text == "\n\n"`** → InsertParagraphBreak + InsertParagraphBreak (R4 정합).
 * - **`text == "A\nB\nC"`** → InsertText("A") + Break + InsertText("B") + Break + InsertText("C").
 * - **`text == "Hello"` (no `'\n'`)** → 기존 path 보존 (재귀 무한 loop 회피 정합).
 * - **`text == ""`** → no-op (기존 분기 보존).
 *
 * # Domain Layer 책임 검증
 *
 * 본 테스트는 `TextInputViewModel.insertText` 안 `'\n'` 감지 →
 * `createNewParagraph` 자동 호출 책임의 Domain Layer 격상 검증.
 *
 * # R3 정합 — 재귀 무한 loop 회피
 *
 * `TextEditing.insertText → insertTextWithLineBreaks → insertText(segment)` 의 재귀
 * 호출이 `'\n'` 미포함 segment 만 진입하므로 본 테스트는 multi-line text (예: "A\nB\nC") 가
 * 정상 종결되는지 검증합니다.
 */
class EditorEngineImplInsertTextLineBreakTest {

    private lateinit var stubLayoutEngine: StubLayoutEngine
    private lateinit var engine: EditorEngineImpl

    @Before
    fun setUp() {
        stubLayoutEngine = StubLayoutEngine()
        engine = EditorEngineImpl(layoutEngine = stubLayoutEngine, pageTranslation = DefaultElementPageTranslation())
        // 다른 명령 경로가 참조할 수 있는 stub 의 단순 echo 응답 기본값.
        stubLayoutEngine.stubCaretPosition = CaretPosition(
            pageId = com.starpiece.typen.document.PageId.generate(),
            rect = RectEMU(left = Emu(0), top = Emu(0), right = Emu(0), bottom = Emu(0)),
            baselineOffsetEmu = Emu(0)
        )
    }

    // =================================================================================
    // Case 1 — text == "\n" 단독 → InsertParagraphBreak 단일 dispatch
    // =================================================================================

    @Test
    fun `insertText with single newline should split paragraph (single InsertParagraphBreak)`() {
        val builder = EditorEngineFixtures.singleParagraphDocument("Hello")
        val originalParagraphId = builder.paragraphIds[0]
        // cursor = 중간 (charOffset = 2 — "He" / "llo" 분할 예상).
        val cursor = EditorEngineFixtures.cursorAt(builder, paragraphIndex = 0, charOffset = 2)
        val selection = Selection.collapsed(cursor)
        // resolveCaretPosition 권위 응답 — 본 시나리오 owner page 사용.
        val ownerPageId = builder.permanentPageIds[0]
        stubLayoutEngine.stubCaretPosition = CaretPosition(
            pageId = ownerPageId,
            rect = RectEMU(left = Emu(0), top = Emu(0), right = Emu(0), bottom = Emu(0)),
            baselineOffsetEmu = Emu(0)
        )

        val result = engine.execute(
            document = builder.document,
            cursor = cursor,
            selection = selection,
            command = EditorCommand.InsertText("\n")
        )

        assertEquals(ExecutionOutcome.Success, result.outcome)
        val owner = result.document.findOwningPermanentPage(originalParagraphId)
        assertNotNull(owner)
        val paragraphs = owner!!.first.flow.paragraphs
        assertEquals("Paragraph count should grow 1 → 2 (single \\n)", 2, paragraphs.size)
        // leftPart : 원본 paragraph.id 승계 + "He"
        assertEquals(originalParagraphId, paragraphs[0].id)
        assertEquals("He", paragraphs[0].runs.joinToString("") { it.text })
        // rightPart : 신규 ParagraphId + "llo"
        assertEquals("llo", paragraphs[1].runs.joinToString("") { it.text })
        // cursor : rightPart 의 charOffset 0
        assertEquals(paragraphs[1].id, result.cursor.paragraphId)
        assertEquals(0, result.cursor.charOffset)
    }

    // =================================================================================
    // Case 2 — text == "Hello\nWorld" → InsertText("Hello") + Break + InsertText("World")
    // =================================================================================

    @Test
    fun `insertText with text BEFORE and AFTER newline should split paragraph and insert both segments`() {
        val builder = EditorEngineFixtures.emptyParagraphDocument()
        val originalParagraphId = builder.paragraphIds[0]
        val cursor = EditorEngineFixtures.cursorAt(builder, paragraphIndex = 0, charOffset = 0)
        val selection = Selection.collapsed(cursor)
        val ownerPageId = builder.permanentPageIds[0]
        stubLayoutEngine.stubCaretPosition = CaretPosition(
            pageId = ownerPageId,
            rect = RectEMU(left = Emu(0), top = Emu(0), right = Emu(0), bottom = Emu(0)),
            baselineOffsetEmu = Emu(0)
        )

        val result = engine.execute(
            document = builder.document,
            cursor = cursor,
            selection = selection,
            command = EditorCommand.InsertText("Hello\nWorld")
        )

        assertEquals(ExecutionOutcome.Success, result.outcome)
        val owner = result.document.pages.filterIsInstance<PermanentPage>().first { it.id == ownerPageId }
        val paragraphs = owner.flow.paragraphs
        assertEquals("Paragraph count should grow 1 → 2", 2, paragraphs.size)
        // leftPart : 원본 paragraph.id 승계 + "Hello"
        assertEquals(originalParagraphId, paragraphs[0].id)
        assertEquals("Hello", paragraphs[0].runs.joinToString("") { it.text })
        // rightPart : 신규 ParagraphId + "World"
        assertEquals("World", paragraphs[1].runs.joinToString("") { it.text })
        // cursor : rightPart 의 charOffset 5 ("World" 끝)
        assertEquals(paragraphs[1].id, result.cursor.paragraphId)
        assertEquals(5, result.cursor.charOffset)
    }

    // =================================================================================
    // Case 3 — text == "\nHello" → InsertParagraphBreak + InsertText("Hello")
    // =================================================================================

    @Test
    fun `insertText with leading newline should split first then insert`() {
        val builder = EditorEngineFixtures.singleParagraphDocument("Foo")
        val originalParagraphId = builder.paragraphIds[0]
        // cursor = paragraph 끝 (charOffset = 3).
        val cursor = EditorEngineFixtures.cursorAt(builder, paragraphIndex = 0, charOffset = 3)
        val selection = Selection.collapsed(cursor)
        val ownerPageId = builder.permanentPageIds[0]
        stubLayoutEngine.stubCaretPosition = CaretPosition(
            pageId = ownerPageId,
            rect = RectEMU(left = Emu(0), top = Emu(0), right = Emu(0), bottom = Emu(0)),
            baselineOffsetEmu = Emu(0)
        )

        val result = engine.execute(
            document = builder.document,
            cursor = cursor,
            selection = selection,
            command = EditorCommand.InsertText("\nHello")
        )

        assertEquals(ExecutionOutcome.Success, result.outcome)
        val owner = result.document.findOwningPermanentPage(originalParagraphId)!!
        val paragraphs = owner.first.flow.paragraphs
        assertEquals(2, paragraphs.size)
        // leftPart : 원본 + "Foo" 그대로 (cursor 가 paragraph 끝).
        assertEquals(originalParagraphId, paragraphs[0].id)
        assertEquals("Foo", paragraphs[0].runs.joinToString("") { it.text })
        // rightPart : 신규 ParagraphId + "Hello"
        assertEquals("Hello", paragraphs[1].runs.joinToString("") { it.text })
        // cursor : rightPart charOffset 5 ("Hello" 끝).
        assertEquals(paragraphs[1].id, result.cursor.paragraphId)
        assertEquals(5, result.cursor.charOffset)
    }

    // =================================================================================
    // Case 4 — text == "Hello\n" → InsertText("Hello") + InsertParagraphBreak
    // =================================================================================

    @Test
    fun `insertText with trailing newline should insert then split`() {
        val builder = EditorEngineFixtures.emptyParagraphDocument()
        val originalParagraphId = builder.paragraphIds[0]
        val cursor = EditorEngineFixtures.cursorAt(builder, paragraphIndex = 0, charOffset = 0)
        val selection = Selection.collapsed(cursor)
        val ownerPageId = builder.permanentPageIds[0]
        stubLayoutEngine.stubCaretPosition = CaretPosition(
            pageId = ownerPageId,
            rect = RectEMU(left = Emu(0), top = Emu(0), right = Emu(0), bottom = Emu(0)),
            baselineOffsetEmu = Emu(0)
        )

        val result = engine.execute(
            document = builder.document,
            cursor = cursor,
            selection = selection,
            command = EditorCommand.InsertText("Hello\n")
        )

        assertEquals(ExecutionOutcome.Success, result.outcome)
        val owner = result.document.findOwningPermanentPage(originalParagraphId)!!
        val paragraphs = owner.first.flow.paragraphs
        assertEquals(2, paragraphs.size)
        // leftPart : 원본 paragraph.id + "Hello"
        assertEquals(originalParagraphId, paragraphs[0].id)
        assertEquals("Hello", paragraphs[0].runs.joinToString("") { it.text })
        // rightPart : 신규 + 빈 paragraph
        assertTrue("rightPart must be empty", paragraphs[1].runs.all { it.text.isEmpty() } || paragraphs[1].runs.isEmpty())
        // cursor : rightPart charOffset 0
        assertEquals(paragraphs[1].id, result.cursor.paragraphId)
        assertEquals(0, result.cursor.charOffset)
    }

    // =================================================================================
    // Case 5 — text == "Hello" (no '\n') → 기존 path 보존 (재귀 무한 loop 회피)
    // =================================================================================

    @Test
    fun `insertText without newline should follow legacy path (no recursion guard issue)`() {
        val builder = EditorEngineFixtures.singleParagraphDocument("ABC")
        val originalParagraphId = builder.paragraphIds[0]
        val cursor = EditorEngineFixtures.cursorAt(builder, paragraphIndex = 0, charOffset = 1)
        val selection = Selection.collapsed(cursor)

        val result = engine.execute(
            document = builder.document,
            cursor = cursor,
            selection = selection,
            command = EditorCommand.InsertText("XYZ")
        )

        assertEquals(ExecutionOutcome.Success, result.outcome)
        val owner = result.document.findOwningPermanentPage(originalParagraphId)!!
        val paragraphs = owner.first.flow.paragraphs
        // paragraph count 무변동 — 단순 InsertText path.
        assertEquals(1, paragraphs.size)
        assertEquals("AXYZBC", paragraphs[0].runs.joinToString("") { it.text })
        // cursor : charOffset 4 ("AXYZ" 끝).
        assertEquals(originalParagraphId, result.cursor.paragraphId)
        assertEquals(4, result.cursor.charOffset)
    }

    // =================================================================================
    // Case 6 — text == "" (empty) → 기존 분기 보존 (NoOp)
    // =================================================================================

    @Test
    fun `insertText with empty string should be NoOp (not affected by newline branch)`() {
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
            "Empty text should be NoOp (legacy branch preserved)",
            result.outcome is ExecutionOutcome.NoOp
        )
        // Document 무변동.
        assertSame(builder.document, result.document)
    }

    // =================================================================================
    // Case 7 — text == "\n\n" → InsertParagraphBreak + InsertParagraphBreak (R4 정합)
    // =================================================================================

    @Test
    fun `insertText with consecutive newlines should produce N paragraph breaks`() {
        val builder = EditorEngineFixtures.singleParagraphDocument("Hello")
        val originalParagraphId = builder.paragraphIds[0]
        val cursor = EditorEngineFixtures.cursorAt(builder, paragraphIndex = 0, charOffset = 5)
        val selection = Selection.collapsed(cursor)
        val ownerPageId = builder.permanentPageIds[0]
        stubLayoutEngine.stubCaretPosition = CaretPosition(
            pageId = ownerPageId,
            rect = RectEMU(left = Emu(0), top = Emu(0), right = Emu(0), bottom = Emu(0)),
            baselineOffsetEmu = Emu(0)
        )

        val result = engine.execute(
            document = builder.document,
            cursor = cursor,
            selection = selection,
            command = EditorCommand.InsertText("\n\n")
        )

        assertEquals(ExecutionOutcome.Success, result.outcome)
        val owner = result.document.findOwningPermanentPage(originalParagraphId)!!
        val paragraphs = owner.first.flow.paragraphs
        // 1 paragraph + 2 \n → 3 paragraphs.
        assertEquals("\\n\\n must yield 1 → 3 paragraphs", 3, paragraphs.size)
        assertEquals(originalParagraphId, paragraphs[0].id)
        assertEquals("Hello", paragraphs[0].runs.joinToString("") { it.text })
    }

    // =================================================================================
    // Case 8 — text == "A\nB\nC" → multi-line split atomic 합성
    // =================================================================================

    @Test
    fun `insertText with multiple newlines should atomically split and insert in order`() {
        val builder = EditorEngineFixtures.emptyParagraphDocument()
        val originalParagraphId = builder.paragraphIds[0]
        val cursor = EditorEngineFixtures.cursorAt(builder, paragraphIndex = 0, charOffset = 0)
        val selection = Selection.collapsed(cursor)
        val ownerPageId = builder.permanentPageIds[0]
        stubLayoutEngine.stubCaretPosition = CaretPosition(
            pageId = ownerPageId,
            rect = RectEMU(left = Emu(0), top = Emu(0), right = Emu(0), bottom = Emu(0)),
            baselineOffsetEmu = Emu(0)
        )

        val result = engine.execute(
            document = builder.document,
            cursor = cursor,
            selection = selection,
            command = EditorCommand.InsertText("A\nB\nC")
        )

        assertEquals(ExecutionOutcome.Success, result.outcome)
        val owner = result.document.pages.filterIsInstance<PermanentPage>().first { it.id == ownerPageId }
        val paragraphs = owner.flow.paragraphs
        assertEquals("3 segments + 2 breaks → 3 paragraphs", 3, paragraphs.size)
        assertEquals(originalParagraphId, paragraphs[0].id)
        assertEquals("A", paragraphs[0].runs.joinToString("") { it.text })
        assertEquals("B", paragraphs[1].runs.joinToString("") { it.text })
        assertEquals("C", paragraphs[2].runs.joinToString("") { it.text })
        // cursor : 마지막 paragraph charOffset 1 ("C" 끝).
        assertEquals(paragraphs[2].id, result.cursor.paragraphId)
        assertEquals(1, result.cursor.charOffset)
    }
}
