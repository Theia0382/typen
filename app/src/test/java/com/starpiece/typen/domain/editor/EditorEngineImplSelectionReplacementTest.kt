package com.starpiece.typen.domain.editor

import com.starpiece.typen.core.document.model.Document
import com.starpiece.typen.core.document.model.Paragraph
import com.starpiece.typen.core.document.model.PermanentPage
import com.starpiece.typen.core.document.model.Run
import com.starpiece.typen.core.document.model.RunId
import com.starpiece.typen.core.document.model.TextFlow
import com.starpiece.typen.core.document.model.TextFormat
import com.starpiece.typen.core.layout.model.CursorAffinity
import com.starpiece.typen.domain.editor.fixtures.DocumentBuilderResult
import com.starpiece.typen.domain.editor.fixtures.EditorEngineFixtures
import com.starpiece.typen.domain.editor.fixtures.StubLayoutEngine
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import com.starpiece.typen.core.layout.DefaultElementPageTranslation

/**
 * 단위 테스트 — [EditorEngineImpl] 의 선택 대체 프롤로그(editor Spec §4.1.4 — `execute` 의
 * `SelectionReplacer.replace` + `continueAfterReplacement`).
 *
 * # 검증 영역
 *
 * - **T5(선택 대체)** — 4 명령({@code InsertText}/{@code DeleteBackward}/{@code DeleteForward}/
 *   {@code InsertParagraphBreak}) × {단일 문단 부분 선택, 다단락 선택} 대체.
 * - **T5b** — composing group 안 선택 대체 → Undo 1회로 원문 복원.
 * - **T6** — `InsertText("a\nb")` 대체(재귀 경로, 프롤로그 재발화 없음).
 * - **T7** — `InsertText("")` 위 선택 → NoOp(회귀 봉인).
 * - **T8(editor Spec §4.1.4)** — 삽입 base 서식(bold Run 경계 · 선두 carrier · 빈 문단 시작 다단락).
 * - **T37(ADR-0095)** — 선택 대체 직후 이어치는 둘째 글자의 착지 Run(Run 경계 착지 SSoT 수렴).
 * - **T47~T50** — 선택 대체 뒤 후속 타이핑의 Undo 흡수(barrier-before/after 두 축) — 삽입
 *   계열 대체는 후속 타이핑을 같은 entry 로 흡수하고, 삭제 계열 대체 / window 초과는 별도
 *   entry 로 남는다(참고: editor Spec §10.2.2).
 * - **R(흐름 횡단 선택 대체)** — 여러 PermanentPage(흐름)에 걸친 선택 위 InsertText(여러 줄
 *   붙여넣기 포함) / InsertParagraphBreak / DeleteBackward / DeleteForward 대체가 흐름별 구간
 *   삭제(페이지 구조 보존) 위에서 이어지고, 새 문단 서식은 삭제 전 선택 첫 문자의 서식을
 *   승계한다. 흐름 경계만 덮은 선택은 삭제 없이 시작점에 그대로 이어 삽입된다.
 */
class EditorEngineImplSelectionReplacementTest {

    private lateinit var stubLayoutEngine: StubLayoutEngine
    private lateinit var engine: EditorEngineImpl

    @Before
    fun setUp() {
        stubLayoutEngine = StubLayoutEngine()
        engine = EditorEngineImpl(layoutEngine = stubLayoutEngine, pageTranslation = DefaultElementPageTranslation())
    }

    private fun paragraphText(document: com.starpiece.typen.core.document.model.Document, paragraphId: com.starpiece.typen.core.document.model.ParagraphId): String =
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
        // ADR-0106 — InsertText 결과 caret 은 무조건 upstream.
        assertEquals(Cursor(builder.paragraphIds[0], 3, CursorAffinity.Upstream), result.cursor)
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
        // ADR-0106 — InsertText 결과 caret 은 무조건 upstream.
        assertEquals(Cursor(builder.paragraphIds[0], 3, CursorAffinity.Upstream), result.cursor)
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
    // T8 — 삽입 base 서식(editor Spec §4.1.4)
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
        val pageId = com.starpiece.typen.core.document.model.PageId.generate()
        val emptyParagraphId = com.starpiece.typen.core.document.model.ParagraphId.generate()
        val secondParagraphId = com.starpiece.typen.core.document.model.ParagraphId.generate()
        val emptyParagraph = com.starpiece.typen.core.document.model.Paragraph(
            id = emptyParagraphId,
            format = com.starpiece.typen.core.document.model.ParagraphFormat(),
            runs = listOf(Run(id = com.starpiece.typen.core.document.model.RunId.generate(), text = "", format = TextFormat(bold = true)))
        )
        val secondParagraph = com.starpiece.typen.core.document.model.Paragraph(
            id = secondParagraphId,
            format = com.starpiece.typen.core.document.model.ParagraphFormat(),
            runs = listOf(Run(id = com.starpiece.typen.core.document.model.RunId.generate(), text = "World", format = TextFormat(bold = false)))
        )
        val permanentPage = PermanentPage(
            id = pageId,
            pageSettings = EditorEngineFixtures.defaultPageSettings(),
            overlays = emptyList(),
            flow = com.starpiece.typen.core.document.model.TextFlow(paragraphs = listOf(emptyParagraph, secondParagraph)),
            ephemeralPageIds = emptyList()
        )
        val document = com.starpiece.typen.core.document.model.Document(
            id = com.starpiece.typen.core.document.model.DocumentId.generate(),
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
    // T47~T50 — 선택 대체 뒤 후속 타이핑의 Undo 흡수(barrier-before/after, 참고: editor Spec §10.2.2)
    // =================================================================================

    /**
     * T47 — 선행 타이핑 뒤 삽입 계열 대체가 일어나면, window 안에서 그 뒤에 이어치는 타이핑은
     * 대체가 만든 entry 로 흡수된다(barrier-before 로 직전 타이핑과는 분리되되, barrier-after 는
     * 걸리지 않아 후속 타이핑을 흡수 — ADR-0094 본체).
     */
    @Test
    fun `typing right after an insert-like selection replacement should merge into that entry`() {
        var currentTimeMs = 0L
        val undoStack = DefaultUndoStack(bufferWindowMs = 800L, timeProvider = { currentTimeMs })
        val timedEngine = EditorEngineImpl(layoutEngine = stubLayoutEngine, undoStack = undoStack, pageTranslation = DefaultElementPageTranslation())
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

        currentTimeMs = 1250L // window(800ms) 안.
        val r3 = timedEngine.execute(r2.document, r2.cursor, r2.selection, EditorCommand.InsertText("Y"))
        assertEquals(ExecutionOutcome.Success, r3.outcome)

        val u1 = timedEngine.execute(r3.document, r3.cursor, r3.selection, EditorCommand.Undo)
        assertSame("replacement + Y must undo in one step (chainable barrier-after not set)", r1.document, u1.document)
        assertTrue("1 more entry remains (the leading '!')", timedEngine.canUndo)

        val u2 = timedEngine.execute(u1.document, u1.cursor, u1.selection, EditorCommand.Undo)
        assertSame("2nd entry must restore to the pre-'!' document", builder.document, u2.document)
        assertFalse("exactly 2 entries were pushed", timedEngine.canUndo)
    }

    /**
     * T48 — 선행 타이핑 없이 대체만 일어난 뒤, window 를 넘겨 이어치면 별도 entry 로 남는다
     * (barrier-after 축과 무관하게 window 산식 자체는 그대로 유지 — 가드).
     */
    @Test
    fun `typing after an insert-like selection replacement beyond the buffer window should stay a separate entry`() {
        var currentTimeMs = 0L
        val undoStack = DefaultUndoStack(bufferWindowMs = 800L, timeProvider = { currentTimeMs })
        val timedEngine = EditorEngineImpl(layoutEngine = stubLayoutEngine, undoStack = undoStack, pageTranslation = DefaultElementPageTranslation())
        val builder = EditorEngineFixtures.singleParagraphDocument("Hello World")
        val replaceSelection = Selection(
            anchor = EditorEngineFixtures.cursorAt(builder, 0, 2),
            focus = EditorEngineFixtures.cursorAt(builder, 0, 7)
        )

        currentTimeMs = 1200L
        val r1 = timedEngine.execute(builder.document, replaceSelection.anchor, replaceSelection, EditorCommand.InsertText("X"))
        assertEquals(ExecutionOutcome.Success, r1.outcome)

        currentTimeMs = 2200L // +1000ms > 800ms window.
        val r2 = timedEngine.execute(r1.document, r1.cursor, r1.selection, EditorCommand.InsertText("Y"))
        assertEquals(ExecutionOutcome.Success, r2.outcome)

        val u1 = timedEngine.execute(r2.document, r2.cursor, r2.selection, EditorCommand.Undo)
        assertSame("window exceeded — Y alone must be undone first", r1.document, u1.document)
        assertTrue("1 more entry remains (the replacement)", timedEngine.canUndo)

        val u2 = timedEngine.execute(u1.document, u1.cursor, u1.selection, EditorCommand.Undo)
        assertSame("2nd entry must restore to the pre-replacement document", builder.document, u2.document)
        assertFalse("exactly 2 entries were pushed", timedEngine.canUndo)
    }

    /**
     * T49 — 선택 위 DeleteBackward 는 대체 위 항등(editor Spec §4.1.4)이라 삭제 계열 대체다. window 안에
     * 이어치는 타이핑도 별도 entry 로 남는다(`chainsAfterReplacement` 는 삽입 계열만 해제).
     */
    @Test
    fun `typing after a delete-like selection replacement should stay a separate entry`() {
        var currentTimeMs = 0L
        val undoStack = DefaultUndoStack(bufferWindowMs = 800L, timeProvider = { currentTimeMs })
        val timedEngine = EditorEngineImpl(layoutEngine = stubLayoutEngine, undoStack = undoStack, pageTranslation = DefaultElementPageTranslation())
        val builder = EditorEngineFixtures.singleParagraphDocument("Hello World")
        val replaceSelection = Selection(
            anchor = EditorEngineFixtures.cursorAt(builder, 0, 2),
            focus = EditorEngineFixtures.cursorAt(builder, 0, 7)
        )

        currentTimeMs = 1200L
        val r1 = timedEngine.execute(builder.document, replaceSelection.anchor, replaceSelection, EditorCommand.DeleteBackward)
        assertEquals(ExecutionOutcome.Success, r1.outcome)

        currentTimeMs = 1250L // window 안이지만 삭제 계열 대체 뒤라 흡수되지 않아야 한다.
        val r2 = timedEngine.execute(r1.document, r1.cursor, r1.selection, EditorCommand.InsertText("Y"))
        assertEquals(ExecutionOutcome.Success, r2.outcome)

        val u1 = timedEngine.execute(r2.document, r2.cursor, r2.selection, EditorCommand.Undo)
        assertSame("Y alone must be undone first", r1.document, u1.document)
        assertTrue("1 more entry remains (the deletion)", timedEngine.canUndo)

        val u2 = timedEngine.execute(u1.document, u1.cursor, u1.selection, EditorCommand.Undo)
        assertSame("2nd entry must restore to the pre-deletion document", builder.document, u2.document)
        assertFalse("exactly 2 entries were pushed", timedEngine.canUndo)
    }

    /**
     * 선택 위 InsertParagraphBreak 는 대체 위 항등이며 명령 속성 `traits().bufferable` 이 false 라
     * `chainable` 산식이 먼저 단락된다(`SelectionReplacementPlan.ParagraphBreak.chainsAfterReplacement`
     * 자체는 실효 0 — ADR-0094 · editor Spec §4.1.4 · 참고: §10.2.2).
     * window 안에 이어치는 타이핑도 별도 entry 로 남는다.
     */
    @Test
    fun `typing after an InsertParagraphBreak selection replacement should stay a separate entry`() {
        var currentTimeMs = 0L
        val undoStack = DefaultUndoStack(bufferWindowMs = 800L, timeProvider = { currentTimeMs })
        val timedEngine = EditorEngineImpl(layoutEngine = stubLayoutEngine, undoStack = undoStack, pageTranslation = DefaultElementPageTranslation())
        val builder = EditorEngineFixtures.singleParagraphDocument("Hello World")
        val replaceSelection = Selection(
            anchor = EditorEngineFixtures.cursorAt(builder, 0, 2),
            focus = EditorEngineFixtures.cursorAt(builder, 0, 7)
        )

        currentTimeMs = 1200L
        val r1 = timedEngine.execute(builder.document, replaceSelection.anchor, replaceSelection, EditorCommand.InsertParagraphBreak)
        assertEquals(ExecutionOutcome.Success, r1.outcome)

        currentTimeMs = 1250L // window 안.
        val r2 = timedEngine.execute(r1.document, r1.cursor, r1.selection, EditorCommand.InsertText("Y"))
        assertEquals(ExecutionOutcome.Success, r2.outcome)

        val u1 = timedEngine.execute(r2.document, r2.cursor, r2.selection, EditorCommand.Undo)
        assertSame("Y alone must be undone first", r1.document, u1.document)
        assertTrue("1 more entry remains (the paragraph break)", timedEngine.canUndo)

        val u2 = timedEngine.execute(u1.document, u1.cursor, u1.selection, EditorCommand.Undo)
        assertSame("2nd entry must restore to the pre-break document", builder.document, u2.document)
        assertFalse("exactly 2 entries were pushed", timedEngine.canUndo)
    }

    // =================================================================================
    // R — 흐름 횡단 선택 대체(F3: A["Hello","Alpha"] · M["Mid1","Mid2"] · E[] · B["World","Beta"])
    // =================================================================================

    @Test
    fun `R-1 InsertText over a cross-flow selection should replace across flows and land after the inserted text`() {
        val builder = EditorEngineFixtures.crossFlowF3Document()
        val anchor = EditorEngineFixtures.cursorAt(builder, 0, 2) // (A0,2)
        val focus = EditorEngineFixtures.cursorAt(builder, 4, 3) // (B0,3)
        val selection = Selection(anchor = anchor, focus = focus)

        val result = engine.execute(builder.document, anchor, selection, EditorCommand.InsertText("X"))

        assertEquals(ExecutionOutcome.Success, result.outcome)
        assertEquals("HeX", paragraphText(result.document, builder.paragraphIds[0]))
        // ADR-0106 — InsertText 결과 caret 은 무조건 upstream.
        assertEquals(Cursor(builder.paragraphIds[0], 3, CursorAffinity.Upstream), result.cursor)
        assertTrue(result.selection.isCollapsed)

        val undone = engine.execute(result.document, result.cursor, result.selection, EditorCommand.Undo)
        assertEquals(ExecutionOutcome.Success, undone.outcome)
        assertSame(builder.document, undone.document)
        assertFalse(engine.canUndo)
    }

    @Test
    fun `R-2 InsertText over a flow-boundary-only selection should insert at the start point and leave the next flow untouched`() {
        val builder = EditorEngineFixtures.crossFlowF3Document()
        val anchor = EditorEngineFixtures.cursorAt(builder, 1, 5) // (A1,5) — "Alpha" 끝
        val focus = EditorEngineFixtures.cursorAt(builder, 2, 0) // (Mid1,0)
        val selection = Selection(anchor = anchor, focus = focus)

        val result = engine.execute(builder.document, anchor, selection, EditorCommand.InsertText("X"))

        assertEquals(ExecutionOutcome.Success, result.outcome)
        assertEquals("AlphaX", paragraphText(result.document, builder.paragraphIds[1]))
        assertEquals("Mid1", paragraphText(result.document, builder.paragraphIds[2]))
    }

    @Test
    fun `R-3 InsertParagraphBreak over a cross-flow selection should split at the start flow's join point`() {
        val builder = EditorEngineFixtures.crossFlowF3Document()
        val anchor = EditorEngineFixtures.cursorAt(builder, 0, 2) // (A0,2)
        val focus = EditorEngineFixtures.cursorAt(builder, 4, 3) // (B0,3)
        val selection = Selection(anchor = anchor, focus = focus)

        val result = engine.execute(builder.document, anchor, selection, EditorCommand.InsertParagraphBreak)

        assertEquals(ExecutionOutcome.Success, result.outcome)
        val pageA = result.document.findOwningPermanentPage(builder.paragraphIds[0])!!.first
        assertEquals(listOf("He", ""), pageA.flow.paragraphs.map { it.plainText() })
        assertEquals(builder.paragraphIds[0], pageA.flow.paragraphs[0].id)
    }

    @Test
    fun `R-4 DeleteBackward over a cross-flow selection should be identical to DeleteSelection alone`() {
        val builder = EditorEngineFixtures.crossFlowF3Document()
        val anchor = EditorEngineFixtures.cursorAt(builder, 0, 2) // (A0,2)
        val focus = EditorEngineFixtures.cursorAt(builder, 4, 3) // (B0,3)
        val selection = Selection(anchor = anchor, focus = focus)

        val result = engine.execute(builder.document, anchor, selection, EditorCommand.DeleteBackward)

        assertEquals(ExecutionOutcome.Success, result.outcome)
        val pageA = result.document.findOwningPermanentPage(builder.paragraphIds[0])!!.first
        val pageM = result.document.findOwningPermanentPage(builder.paragraphIds[2])!!.first
        val pageB = result.document.findOwningPermanentPage(builder.paragraphIds[4])!!.first
        assertEquals(listOf("He"), pageA.flow.paragraphs.map { it.plainText() })
        assertEquals(listOf(""), pageM.flow.paragraphs.map { it.plainText() })
        assertEquals(listOf("ld", "Beta"), pageB.flow.paragraphs.map { it.plainText() })
        assertEquals(Cursor(builder.paragraphIds[0], 2), result.cursor)
    }

    /**
     * F3 의 A 첫 문단 "Hello" 를 "He"(평) + "llo"(굵) 두 Run 으로 바꾼 변형 — 선택 시작점
     * (A0,2) 뒤 첫 문자('l')의 서식(굵게)이 시작점 앞 문자('e')의 서식(평문)과 다르다.
     */
    private fun crossFlowF3WithBoldTailDocument(): DocumentBuilderResult {
        val base = EditorEngineFixtures.crossFlowF3Document()
        val pageA = base.document.pages[0] as PermanentPage
        val originalA0 = pageA.flow.paragraphs[0]
        val boldTailA0 = Paragraph(
            id = originalA0.id,
            format = originalA0.format,
            runs = listOf(
                Run(RunId.generate(), "He", TextFormat(bold = false)),
                Run(RunId.generate(), "llo", TextFormat(bold = true))
            )
        )
        val updatedA = PermanentPage(
            id = pageA.id,
            pageSettings = pageA.pageSettings,
            overlays = pageA.overlays,
            flow = TextFlow(paragraphs = listOf(boldTailA0) + pageA.flow.paragraphs.drop(1)),
            ephemeralPageIds = pageA.ephemeralPageIds
        )
        val pages = base.document.pages.toMutableList().also { it[0] = updatedA }
        return base.copy(document = Document(id = base.document.id, pages = pages, metadata = base.document.metadata))
    }

    @Test
    fun `R-3b InsertParagraphBreak over a cross-flow selection should seed the new paragraph with the selection's first character format`() {
        val builder = crossFlowF3WithBoldTailDocument()
        val anchor = EditorEngineFixtures.cursorAt(builder, 0, 2) // (A0,2) — 선택 첫 문자 'l'(굵게)
        val focus = EditorEngineFixtures.cursorAt(builder, 4, 3) // (B0,3)
        val selection = Selection(anchor = anchor, focus = focus)

        val result = engine.execute(builder.document, anchor, selection, EditorCommand.InsertParagraphBreak)

        assertEquals(ExecutionOutcome.Success, result.outcome)
        val pageA = result.document.findOwningPermanentPage(builder.paragraphIds[0])!!.first
        assertEquals(listOf("He", ""), pageA.flow.paragraphs.map { it.plainText() })
        assertFalse(pageA.flow.paragraphs[0].runs.single().format.bold)
        // 새 문단 carrier = 삭제 전 선택 첫 문자('l')의 서식 — 접합점 앞 "He"(평문)가 아니다.
        val newParagraph = pageA.flow.paragraphs[1]
        assertTrue(newParagraph.runs.single().format.bold)
        assertEquals(Cursor(newParagraph.id, 0), result.cursor)
    }

    @Test
    fun `R-5 DeleteForward over a cross-flow selection should be identical to DeleteSelection alone`() {
        val builder = EditorEngineFixtures.crossFlowF3Document()
        val anchor = EditorEngineFixtures.cursorAt(builder, 4, 3) // (B0,3)
        val focus = EditorEngineFixtures.cursorAt(builder, 0, 2) // (A0,2)
        val selection = Selection(anchor = anchor, focus = focus)

        val result = engine.execute(builder.document, focus, selection, EditorCommand.DeleteForward)

        assertEquals(ExecutionOutcome.Success, result.outcome)
        val pageA = result.document.findOwningPermanentPage(builder.paragraphIds[0])!!.first
        val pageM = result.document.findOwningPermanentPage(builder.paragraphIds[2])!!.first
        val pageB = result.document.findOwningPermanentPage(builder.paragraphIds[4])!!.first
        assertEquals(listOf("He"), pageA.flow.paragraphs.map { it.plainText() })
        assertEquals(listOf(""), pageM.flow.paragraphs.map { it.plainText() })
        assertEquals(listOf("ld", "Beta"), pageB.flow.paragraphs.map { it.plainText() })
        assertEquals(Cursor(builder.paragraphIds[0], 2), result.cursor)
    }

    @Test
    fun `R-6 multi-line paste over a cross-flow selection should land in the start flow and undo as one unit`() {
        val builder = EditorEngineFixtures.crossFlowF3Document()
        val anchor = EditorEngineFixtures.cursorAt(builder, 0, 2) // (A0,2)
        val focus = EditorEngineFixtures.cursorAt(builder, 4, 3) // (B0,3)
        val selection = Selection(anchor = anchor, focus = focus)

        val result = engine.execute(builder.document, anchor, selection, EditorCommand.InsertText("X\nY"))

        assertEquals(ExecutionOutcome.Success, result.outcome)
        val pageA = result.document.findOwningPermanentPage(builder.paragraphIds[0])!!.first
        val pageM = result.document.findOwningPermanentPage(builder.paragraphIds[2])!!.first
        val pageB = result.document.findOwningPermanentPage(builder.paragraphIds[4])!!.first
        assertEquals(listOf("HeX", "Y"), pageA.flow.paragraphs.map { it.plainText() })
        assertEquals(listOf(""), pageM.flow.paragraphs.map { it.plainText() })
        assertEquals(listOf("ld", "Beta"), pageB.flow.paragraphs.map { it.plainText() })
        assertEquals(builder.permanentPageIds, result.document.pages.map { it.id })

        val undone = engine.execute(result.document, result.cursor, result.selection, EditorCommand.Undo)
        assertEquals(ExecutionOutcome.Success, undone.outcome)
        assertSame(builder.document, undone.document)
        assertFalse(engine.canUndo)
    }
}
