package com.starpiece.docunote.domain.editor

import com.starpiece.docunote.domain.document.findOwningPermanentPage
import com.starpiece.docunote.domain.document.findRunAtOffset
import com.starpiece.docunote.domain.document.model.PermanentPage
import com.starpiece.docunote.domain.document.model.Run
import com.starpiece.docunote.domain.document.model.TextFormat
import com.starpiece.docunote.domain.document.plainText
import com.starpiece.docunote.domain.editor.fixtures.EditorEngineFixtures
import com.starpiece.docunote.domain.editor.fixtures.StubLayoutEngine
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/**
 * 단위 테스트 — [EditorEngineImpl] 의 선택 대체 프롤로그(editor Spec §4.1.4 — `execute` 의
 * `replaceSelectionIfNeeded` + `continueAfterReplacement`).
 *
 * # 검증 영역
 *
 * - **T5(AC3)** — 4 명령({@code InsertText}/{@code DeleteBackward}/{@code DeleteForward}/
 *   {@code InsertParagraphBreak}) × {단일 문단 부분 선택, 다단락 선택} 대체.
 * - **T5b** — composing group 안 선택 대체 → Undo 1회로 원문 복원.
 * - **T6** — `InsertText("a\nb")` 대체(재귀 경로, 프롤로그 재발화 없음).
 * - **T7** — `InsertText("")` 위 선택 → NoOp(회귀 봉인).
 * - **T8(P4/P23)** — 삽입 base 서식(bold Run 경계 · 선두 carrier · 빈 문단 시작 다단락).
 * - **T37(D15/P45)** — 선택 대체 직후 이어치는 둘째 글자의 착지 Run(Run 경계 착지 SSoT 수렴).
 * - **T9(P6/P28)** — 선택 대체가 debounce chain 을 끊는다(undo entry 3).
 * - **T10** — 프롤로그 Aborted(cross-owner) 위 InsertText / DeleteBackward → NoOp, mutation 0.
 */
class EditorEngineImplSelectionReplacementTest {

    private lateinit var stubLayoutEngine: StubLayoutEngine
    private lateinit var engine: EditorEngineImpl

    @Before
    fun setUp() {
        stubLayoutEngine = StubLayoutEngine()
        engine = EditorEngineImpl(layoutEngine = stubLayoutEngine)
    }

    private fun paragraphText(document: com.starpiece.docunote.domain.document.model.Document, paragraphId: com.starpiece.docunote.domain.document.model.ParagraphId): String =
        document.findOwningPermanentPage(paragraphId)!!.let { (owner, index) -> owner.flow.paragraphs[index].plainText() }

    // =================================================================================
    // T5 — 단일 문단 부분 선택 대체
    // =================================================================================

    @Test
    fun `InsertText over single paragraph selection should replace and land after inserted text`() {
        val builder = EditorEngineFixtures.singleParagraphDocument("Hello World")
        val selection = Selection(
            anchor = EditorEngineFixtures.cursorAt(builder, 0, 2),
            focus = EditorEngineFixtures.cursorAt(builder, 0, 7)
        )

        val result = engine.execute(builder.document, selection.anchor, selection, EditorCommand.InsertText("X"))

        assertEquals(ExecutionOutcome.Success, result.outcome)
        assertEquals("HeXorld", paragraphText(result.document, builder.paragraphIds[0]))
        assertEquals(Cursor(builder.paragraphIds[0], 3), result.cursor)
        assertTrue(result.selection.isCollapsed)
        assertTrue(engine.canUndo)
        val undone = engine.execute(result.document, result.cursor, result.selection, EditorCommand.Undo)
        assertSame(builder.document, undone.document)
        assertFalse(engine.canUndo)
    }

    @Test
    fun `DeleteBackward over single paragraph selection should be equivalent to selection delete`() {
        val builder = EditorEngineFixtures.singleParagraphDocument("Hello World")
        val selection = Selection(
            anchor = EditorEngineFixtures.cursorAt(builder, 0, 2),
            focus = EditorEngineFixtures.cursorAt(builder, 0, 7)
        )

        val result = engine.execute(builder.document, selection.anchor, selection, EditorCommand.DeleteBackward)

        assertEquals(ExecutionOutcome.Success, result.outcome)
        assertEquals("Heorld", paragraphText(result.document, builder.paragraphIds[0]))
        assertEquals(Cursor(builder.paragraphIds[0], 2), result.cursor)
        assertTrue(result.selection.isCollapsed)
        val undone = engine.execute(result.document, result.cursor, result.selection, EditorCommand.Undo)
        assertSame(builder.document, undone.document)
        assertFalse(engine.canUndo)
    }

    @Test
    fun `DeleteForward over single paragraph selection should be equivalent to selection delete`() {
        val builder = EditorEngineFixtures.singleParagraphDocument("Hello World")
        val selection = Selection(
            anchor = EditorEngineFixtures.cursorAt(builder, 0, 2),
            focus = EditorEngineFixtures.cursorAt(builder, 0, 7)
        )

        val result = engine.execute(builder.document, selection.anchor, selection, EditorCommand.DeleteForward)

        assertEquals(ExecutionOutcome.Success, result.outcome)
        assertEquals("Heorld", paragraphText(result.document, builder.paragraphIds[0]))
        assertEquals(Cursor(builder.paragraphIds[0], 2), result.cursor)
        assertTrue(result.selection.isCollapsed)
        val undone = engine.execute(result.document, result.cursor, result.selection, EditorCommand.Undo)
        assertSame(builder.document, undone.document)
        assertFalse(engine.canUndo)
    }

    @Test
    fun `InsertParagraphBreak over single paragraph selection should splice then split at join point`() {
        val builder = EditorEngineFixtures.singleParagraphDocument("Hello World")
        val selection = Selection(
            anchor = EditorEngineFixtures.cursorAt(builder, 0, 2),
            focus = EditorEngineFixtures.cursorAt(builder, 0, 7)
        )

        val result = engine.execute(builder.document, selection.anchor, selection, EditorCommand.InsertParagraphBreak)

        assertEquals(ExecutionOutcome.Success, result.outcome)
        val paragraphs = result.document.findOwningPermanentPage(builder.paragraphIds[0])!!.first.flow.paragraphs
        assertEquals(2, paragraphs.size)
        assertEquals("He", paragraphs[0].plainText())
        assertEquals("orld", paragraphs[1].plainText())
        assertEquals(Cursor(paragraphs[1].id, 0), result.cursor)
        assertTrue(result.selection.isCollapsed)
        val undone = engine.execute(result.document, result.cursor, result.selection, EditorCommand.Undo)
        assertSame(builder.document, undone.document)
        assertFalse(engine.canUndo)
    }

    // =================================================================================
    // T5 — 다단락 선택 대체
    // =================================================================================

    @Test
    fun `InsertText over multi paragraph selection should splice paragraphs and insert at join point`() {
        val builder = EditorEngineFixtures.singlePagePhraseDocument(listOf("Hello", "World"))
        val selection = Selection(
            anchor = EditorEngineFixtures.cursorAt(builder, 0, 2),
            focus = EditorEngineFixtures.cursorAt(builder, 1, 3)
        )

        val result = engine.execute(builder.document, selection.anchor, selection, EditorCommand.InsertText("X"))

        assertEquals(ExecutionOutcome.Success, result.outcome)
        val paragraphs = result.document.findOwningPermanentPage(builder.paragraphIds[0])!!.first.flow.paragraphs
        assertEquals(1, paragraphs.size)
        assertEquals("HeXld", paragraphs.single().plainText())
        assertEquals(Cursor(builder.paragraphIds[0], 3), result.cursor)
        assertTrue(result.selection.isCollapsed)
        assertTrue(engine.canUndo)
        val undone = engine.execute(result.document, result.cursor, result.selection, EditorCommand.Undo)
        assertSame(builder.document, undone.document)
        assertFalse(engine.canUndo)
    }

    @Test
    fun `DeleteBackward over multi paragraph selection should splice paragraphs without extra deletion`() {
        val builder = EditorEngineFixtures.singlePagePhraseDocument(listOf("Hello", "World"))
        val selection = Selection(
            anchor = EditorEngineFixtures.cursorAt(builder, 0, 2),
            focus = EditorEngineFixtures.cursorAt(builder, 1, 3)
        )

        val result = engine.execute(builder.document, selection.anchor, selection, EditorCommand.DeleteBackward)

        assertEquals(ExecutionOutcome.Success, result.outcome)
        val paragraphs = result.document.findOwningPermanentPage(builder.paragraphIds[0])!!.first.flow.paragraphs
        assertEquals(1, paragraphs.size)
        assertEquals("Held", paragraphs.single().plainText())
        assertEquals(Cursor(builder.paragraphIds[0], 2), result.cursor)
        assertTrue(result.selection.isCollapsed)
        val undone = engine.execute(result.document, result.cursor, result.selection, EditorCommand.Undo)
        assertSame(builder.document, undone.document)
        assertFalse(engine.canUndo)
    }

    @Test
    fun `DeleteForward over multi paragraph selection should splice paragraphs without extra deletion`() {
        val builder = EditorEngineFixtures.singlePagePhraseDocument(listOf("Hello", "World"))
        val selection = Selection(
            anchor = EditorEngineFixtures.cursorAt(builder, 0, 2),
            focus = EditorEngineFixtures.cursorAt(builder, 1, 3)
        )

        val result = engine.execute(builder.document, selection.anchor, selection, EditorCommand.DeleteForward)

        assertEquals(ExecutionOutcome.Success, result.outcome)
        val paragraphs = result.document.findOwningPermanentPage(builder.paragraphIds[0])!!.first.flow.paragraphs
        assertEquals(1, paragraphs.size)
        assertEquals("Held", paragraphs.single().plainText())
        assertEquals(Cursor(builder.paragraphIds[0], 2), result.cursor)
        assertTrue(result.selection.isCollapsed)
        val undone = engine.execute(result.document, result.cursor, result.selection, EditorCommand.Undo)
        assertSame(builder.document, undone.document)
        assertFalse(engine.canUndo)
    }

    @Test
    fun `InsertParagraphBreak over multi paragraph selection should splice then split at join point`() {
        val builder = EditorEngineFixtures.singlePagePhraseDocument(listOf("Hello", "World"))
        val selection = Selection(
            anchor = EditorEngineFixtures.cursorAt(builder, 0, 2),
            focus = EditorEngineFixtures.cursorAt(builder, 1, 3)
        )

        val result = engine.execute(builder.document, selection.anchor, selection, EditorCommand.InsertParagraphBreak)

        assertEquals(ExecutionOutcome.Success, result.outcome)
        val paragraphs = result.document.findOwningPermanentPage(builder.paragraphIds[0])!!.first.flow.paragraphs
        assertEquals(2, paragraphs.size)
        assertEquals("He", paragraphs[0].plainText())
        assertEquals("ld", paragraphs[1].plainText())
        assertEquals(Cursor(paragraphs[1].id, 0), result.cursor)
        assertTrue(result.selection.isCollapsed)
        val undone = engine.execute(result.document, result.cursor, result.selection, EditorCommand.Undo)
        assertSame(builder.document, undone.document)
        assertFalse(engine.canUndo)
    }

    // =================================================================================
    // T5b — composing group 안 선택 대체
    // =================================================================================

    @Test
    fun `selection replacement inside a composing group should undo as a single unit`() {
        val builder = EditorEngineFixtures.singleParagraphDocument("Hello World")
        val selection = Selection(
            anchor = EditorEngineFixtures.cursorAt(builder, 0, 2),
            focus = EditorEngineFixtures.cursorAt(builder, 0, 7)
        )

        engine.beginUndoGroup()
        val composing1 = engine.execute(builder.document, selection.anchor, selection, EditorCommand.InsertText("ㄱ"))
        assertEquals(ExecutionOutcome.Success, composing1.outcome)
        // 선택이 실제로 대체됐는지의 판별 단언 — group 이 시작 snapshot 만 보존하는 특성상
        // Undo 후 원문 복원은 프롤로그 적용 여부와 무관하게 항상 성립하므로(group 은 그 자체로
        // 시작 지점을 보존한다), 프롤로그가 선택을 대체했는지는 group 진행 **도중** 의 문서로만
        // 판별할 수 있다 — 대체됐다면 "Heㄱorld"(선택 삭제 후 삽입), 대체되지 않았다면 focus
        // 위치(offset 7)에 삽입돼 "Hello Wㄱorld" 가 된다.
        assertEquals(
            "the selection must be replaced even while a composing group is active",
            "Heㄱorld",
            paragraphText(composing1.document, builder.paragraphIds[0])
        )
        val composing2 = engine.execute(
            composing1.document, composing1.cursor, composing1.selection, EditorCommand.InsertText("가")
        )
        assertEquals(ExecutionOutcome.Success, composing2.outcome)
        engine.commitUndoGroup()

        assertTrue(engine.canUndo)
        val undone = engine.execute(composing2.document, composing2.cursor, composing2.selection, EditorCommand.Undo)

        assertEquals(ExecutionOutcome.Success, undone.outcome)
        assertSame(builder.document, undone.document)
        assertEquals("Hello World", paragraphText(undone.document, builder.paragraphIds[0]))
        assertTrue(undone.selection.isCollapsed)
        assertFalse(engine.canUndo)
    }

    // =================================================================================
    // T6 — 개행 포함 삽입(재귀 경로)
    // =================================================================================

    @Test
    fun `InsertText with embedded newline over selection should not re-trigger the prologue`() {
        val builder = EditorEngineFixtures.singleParagraphDocument("Hello World")
        val selection = Selection(
            anchor = EditorEngineFixtures.cursorAt(builder, 0, 2),
            focus = EditorEngineFixtures.cursorAt(builder, 0, 7)
        )

        val result = engine.execute(builder.document, selection.anchor, selection, EditorCommand.InsertText("a\nb"))

        assertEquals(ExecutionOutcome.Success, result.outcome)
        val paragraphs = result.document.findOwningPermanentPage(builder.paragraphIds[0])!!.first.flow.paragraphs
        assertEquals(2, paragraphs.size)
        assertEquals("Hea", paragraphs[0].plainText())
        assertEquals("borld", paragraphs[1].plainText())
        assertTrue(engine.canUndo)
        val undone = engine.execute(result.document, result.cursor, result.selection, EditorCommand.Undo)
        assertSame(
            "the recursive newline split must have pushed exactly one Undo entry",
            builder.document,
            undone.document
        )
        assertFalse(engine.canUndo)
    }

    // =================================================================================
    // T7 — 빈 삽입 텍스트는 여전히 NoOp
    // =================================================================================

    @Test
    fun `InsertText with empty text over a selection should remain NoOp`() {
        val builder = EditorEngineFixtures.singleParagraphDocument("Hello World")
        val selection = Selection(
            anchor = EditorEngineFixtures.cursorAt(builder, 0, 2),
            focus = EditorEngineFixtures.cursorAt(builder, 0, 7)
        )

        val result = engine.execute(builder.document, selection.anchor, selection, EditorCommand.InsertText(""))

        assertEquals(ExecutionOutcome.NoOp(INSERT_TEXT_EMPTY_REASON), result.outcome)
        assertSame(builder.document, result.document)
        assertFalse(engine.canUndo)
    }

    // =================================================================================
    // T8 — 삽입 base 서식(P4/P23)
    // =================================================================================

    @Test
    fun `typing over a selection starting at a bold run boundary should adopt the following run format`() {
        val builder = EditorEngineFixtures.singleParagraphMultiRunDocument(
            listOf("Plain" to TextFormat(bold = false), "Bold" to TextFormat(bold = true))
        )
        val selection = Selection(
            anchor = EditorEngineFixtures.cursorAt(builder, 0, 5),
            focus = EditorEngineFixtures.cursorAt(builder, 0, 8)
        )

        val result = engine.execute(builder.document, selection.anchor, selection, EditorCommand.InsertText("X"))

        assertEquals(ExecutionOutcome.Success, result.outcome)
        val paragraph = result.document.findOwningPermanentPage(builder.paragraphIds[0])!!.first.flow.paragraphs.single()
        assertEquals("PlainXd", paragraph.plainText())
        val insertedRun = paragraph.runs.first { "X" in it.text }
        assertTrue("inserted text must adopt the following (Bold) run's format, not the preceding Plain run", insertedRun.format.bold)
    }

    @Test
    fun `typing over a selection starting at a leading zero length carrier should skip it`() {
        val builder = EditorEngineFixtures.singleParagraphMultiRunDocument(
            listOf("" to TextFormat(bold = false), "Hi" to TextFormat(bold = true))
        )
        val selection = Selection(
            anchor = EditorEngineFixtures.cursorAt(builder, 0, 0),
            focus = EditorEngineFixtures.cursorAt(builder, 0, 2)
        )

        val result = engine.execute(builder.document, selection.anchor, selection, EditorCommand.InsertText("X"))

        assertEquals(ExecutionOutcome.Success, result.outcome)
        val paragraph = result.document.findOwningPermanentPage(builder.paragraphIds[0])!!.first.flow.paragraphs.single()
        assertEquals("X", paragraph.plainText())
        assertTrue("carrier run must be skipped in favor of the real (Bold) run", paragraph.runs.single().format.bold)
    }

    @Test
    fun `typing over a multi paragraph selection starting in an empty carrier paragraph should fall back to the carrier format`() {
        val pageId = com.starpiece.docunote.domain.document.model.PageId.generate()
        val emptyParagraphId = com.starpiece.docunote.domain.document.model.ParagraphId.generate()
        val secondParagraphId = com.starpiece.docunote.domain.document.model.ParagraphId.generate()
        val emptyParagraph = com.starpiece.docunote.domain.document.model.Paragraph(
            id = emptyParagraphId,
            format = com.starpiece.docunote.domain.document.model.ParagraphFormat(),
            runs = listOf(Run(id = com.starpiece.docunote.domain.document.model.RunId.generate(), text = "", format = TextFormat(bold = true)))
        )
        val secondParagraph = com.starpiece.docunote.domain.document.model.Paragraph(
            id = secondParagraphId,
            format = com.starpiece.docunote.domain.document.model.ParagraphFormat(),
            runs = listOf(Run(id = com.starpiece.docunote.domain.document.model.RunId.generate(), text = "World", format = TextFormat(bold = false)))
        )
        val permanentPage = PermanentPage(
            id = pageId,
            pageSettings = EditorEngineFixtures.defaultPageSettings(),
            overlays = emptyList(),
            flow = com.starpiece.docunote.domain.document.model.TextFlow(paragraphs = listOf(emptyParagraph, secondParagraph)),
            ephemeralPageIds = emptyList()
        )
        val document = com.starpiece.docunote.domain.document.model.Document(
            id = com.starpiece.docunote.domain.document.model.DocumentId.generate(),
            pages = listOf(permanentPage),
            metadata = null
        )
        val anchor = Cursor(emptyParagraphId, 0)
        val focus = Cursor(secondParagraphId, 3)
        val selection = Selection(anchor, focus)

        val result = engine.execute(document, anchor, selection, EditorCommand.InsertText("X"))

        assertEquals(ExecutionOutcome.Success, result.outcome)
        val paragraph = result.document.findOwningPermanentPage(emptyParagraphId)!!.first.flow.paragraphs.single()
        assertEquals("Xld", paragraph.plainText())
        val insertedRun = paragraph.runs.first { "X" in it.text }
        assertTrue("empty start paragraph must fall back to its carrier's format", insertedRun.format.bold)
    }

    /**
     * K — 선택 대체(첫 글자, T8 규칙)가 새 bold Run 을 심은 뒤, 그 자리에 이어치는 둘째
     * 글자가 같은 Run 에 착지하는지(editor Spec §20.6). `plainText` 는 기점(버그)에서도
     * 동일 문자열이 나오는 non-vacuity 선행 확인일 뿐 판별력이 없다 — 판별은 착지 Run
     * 지목(id·format·text)으로 한다.
     */
    @Test
    fun `typing a second character right after a selection replacement should land in the newly created run`() {
        val builder = EditorEngineFixtures.singleParagraphMultiRunDocument(
            listOf("ab " to TextFormat(), "cd" to TextFormat(bold = true), " ef" to TextFormat())
        )
        val selection = Selection(
            anchor = EditorEngineFixtures.cursorAt(builder, 0, 3),
            focus = EditorEngineFixtures.cursorAt(builder, 0, 5)
        )

        val firstInsert = engine.execute(builder.document, selection.anchor, selection, EditorCommand.InsertText("X"))
        assertEquals(ExecutionOutcome.Success, firstInsert.outcome)

        val secondInsert = engine.execute(
            firstInsert.document,
            firstInsert.cursor,
            firstInsert.selection,
            EditorCommand.InsertText("Y")
        )
        assertEquals(ExecutionOutcome.Success, secondInsert.outcome)

        val paragraph = secondInsert.document.findOwningPermanentPage(builder.paragraphIds[0])!!.first.flow.paragraphs.single()
        // non-vacuity 선행 확인 — 이 문자열 자체는 기점(버그)에서도 동일하게 산출된다.
        assertEquals("ab XY ef", paragraph.plainText())

        val landingRun = paragraph.findRunAtOffset(secondInsert.cursor.charOffset)!!
        assertTrue("second character must land in the bold run the first replacement created, not the following plain run", landingRun.format.bold)
        assertEquals("XY", landingRun.text)
    }

    // =================================================================================
    // T9 — 선택 대체가 debounce chain 을 끊는다(P6/P28)
    // =================================================================================

    @Test
    fun `selection replacement should not be debounce-merged with adjacent typing`() {
        var currentTimeMs = 0L
        val undoStack = DefaultUndoStack(bufferWindowMs = 800L, timeProvider = { currentTimeMs })
        val timedEngine = EditorEngineImpl(layoutEngine = stubLayoutEngine, undoStack = undoStack)
        val builder = EditorEngineFixtures.singleParagraphDocument("Hello World")
        val cursor0 = EditorEngineFixtures.cursorAt(builder, 0, 11)

        currentTimeMs = 1000L
        val r1 = timedEngine.execute(
            builder.document, cursor0, Selection.collapsed(cursor0), EditorCommand.InsertText("!")
        )
        assertEquals(ExecutionOutcome.Success, r1.outcome)

        currentTimeMs = 1200L
        val replaceSelection = Selection(
            anchor = Cursor(builder.paragraphIds[0], 2),
            focus = Cursor(builder.paragraphIds[0], 7)
        )
        val r2 = timedEngine.execute(r1.document, replaceSelection.anchor, replaceSelection, EditorCommand.InsertText("X"))
        assertEquals(ExecutionOutcome.Success, r2.outcome)

        currentTimeMs = 1250L
        val r3 = timedEngine.execute(r2.document, r2.cursor, r2.selection, EditorCommand.InsertText("Y"))
        assertEquals(ExecutionOutcome.Success, r3.outcome)

        val u1 = timedEngine.execute(r3.document, r3.cursor, r3.selection, EditorCommand.Undo)
        assertSame("3rd push must be its own entry", r2.document, u1.document)
        assertTrue("2 more entries remain", timedEngine.canUndo)

        val u2 = timedEngine.execute(u1.document, u1.cursor, u1.selection, EditorCommand.Undo)
        assertSame(
            "2nd push (selection replacement) must be its own entry — not merged with the 1st",
            r1.document,
            u2.document
        )
        assertTrue("1 more entry remains", timedEngine.canUndo)

        val u3 = timedEngine.execute(u2.document, u2.cursor, u2.selection, EditorCommand.Undo)
        assertSame("1st push must be its own entry", builder.document, u3.document)
        assertFalse("exactly 3 entries were pushed", timedEngine.canUndo)
    }

    // =================================================================================
    // T10 — 프롤로그 Aborted(cross-owner)
    // =================================================================================

    @Test
    fun `InsertText over a cross-owner selection should be aborted to NoOp with zero insertion`() {
        val cursorPolicy = CursorPolicy.default().copy(crossPermanentSelectionAllowed = true)
        val crossOwnerEngine = EditorEngineImpl(layoutEngine = stubLayoutEngine, cursorPolicy = cursorPolicy)
        val builder = EditorEngineFixtures.twoPermanentPagesDocument("Page one text", "Page two text")
        val anchor = EditorEngineFixtures.cursorAt(builder, 0, 3)
        val focus = EditorEngineFixtures.cursorAt(builder, 1, 4)
        val selection = Selection(anchor = anchor, focus = focus)

        val result = crossOwnerEngine.execute(builder.document, anchor, selection, EditorCommand.InsertText("X"))

        assertEquals(
            ExecutionOutcome.NoOp("DeleteSelection cross-PermanentPage selection unsupported"),
            result.outcome
        )
        assertSame(builder.document, result.document)
        assertEquals("Page one text", paragraphText(result.document, builder.paragraphIds[0]))
        assertEquals("Page two text", paragraphText(result.document, builder.paragraphIds[1]))
        assertFalse(crossOwnerEngine.canUndo)
    }

    @Test
    fun `DeleteBackward over a cross-owner selection should be aborted to NoOp without deletion`() {
        val cursorPolicy = CursorPolicy.default().copy(crossPermanentSelectionAllowed = true)
        val crossOwnerEngine = EditorEngineImpl(layoutEngine = stubLayoutEngine, cursorPolicy = cursorPolicy)
        val builder = EditorEngineFixtures.twoPermanentPagesDocument("Page one text", "Page two text")
        val anchor = EditorEngineFixtures.cursorAt(builder, 0, 3)
        val focus = EditorEngineFixtures.cursorAt(builder, 1, 4)
        val selection = Selection(anchor = anchor, focus = focus)

        val result = crossOwnerEngine.execute(builder.document, anchor, selection, EditorCommand.DeleteBackward)

        assertEquals(
            ExecutionOutcome.NoOp("DeleteSelection cross-PermanentPage selection unsupported"),
            result.outcome
        )
        assertSame(builder.document, result.document)
        assertEquals("Page one text", paragraphText(result.document, builder.paragraphIds[0]))
        assertEquals("Page two text", paragraphText(result.document, builder.paragraphIds[1]))
        assertFalse(crossOwnerEngine.canUndo)
    }
}
