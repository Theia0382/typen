package com.starpiece.docunote.domain.editor

import com.starpiece.docunote.domain.document.model.Document
import com.starpiece.docunote.domain.document.model.PageId
import com.starpiece.docunote.domain.editor.fixtures.EditorEngineFixtures
import com.starpiece.docunote.domain.editor.fixtures.StubLayoutEngine
import com.starpiece.docunote.domain.layout.LayoutEngine
import com.starpiece.docunote.domain.layout.model.CaretPosition
import com.starpiece.docunote.domain.layout.model.CursorAffinity
import com.starpiece.docunote.domain.layout.model.PointEMU
import com.starpiece.docunote.domain.layout.model.RectEMU
import com.starpiece.docunote.domain.layout.model.SelectionFragment
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/**
 * 단위 테스트 — [EditorEngineImpl] 의 [EditorCommand.SelectPageText] 본문 + 활성 술어
 * [EditorEngineImpl.canSelectPageText] (editor Spec §24.8), 그리고 그 둘과
 * [EditorCommand.DeletePage] 가 공유하는 대상 해상 [EditorEngineImpl.resolveDisplayPageId]
 * (editor Spec §24.8, 참고: editor Spec §8.7.1).
 *
 * [StubLayoutEngine.stubCaretPosition] 으로 표시 페이지를 지정하고, 호출 인자는
 * [StubLayoutEngine.resolveCaretPositionCalls] 로 검증한다.
 */
class EditorEngineImplSelectPageTextTest {

    private lateinit var stubLayoutEngine: StubLayoutEngine
    private lateinit var engine: EditorEngineImpl

    @Before
    fun setUp() {
        stubLayoutEngine = StubLayoutEngine()
        engine = EditorEngineImpl(layoutEngine = stubLayoutEngine)
    }

    private fun stubCaretOn(pageId: PageId) {
        stubLayoutEngine.stubCaretPosition = CaretPosition(
            pageId = pageId,
            rect = RectEMU(0, 0, 0, 0),
            baselineOffsetEmu = 0L
        )
    }

    // =================================================================================
    // ① Success
    // =================================================================================

    @Test
    fun `① select page text on a collapsed caret should select the whole page and land cursor at focus`() {
        val builder = EditorEngineFixtures.singlePagePhraseDocument(listOf("Hello", "World"))
        stubCaretOn(builder.permanentPageIds.first())
        val cursor = EditorEngineFixtures.cursorAt(builder, 0, 2)
        val selection = Selection.collapsed(cursor)
        // 독립 리터럴 — "Hello"(문단 0) + "World"(문단 1), 끝점은 문단 1 의 length(5).
        val expectedRange = Selection(Cursor(builder.paragraphIds[0], 0), Cursor(builder.paragraphIds[1], 5))

        val result = engine.execute(builder.document, cursor, selection, EditorCommand.SelectPageText)

        assertEquals(ExecutionOutcome.Success, result.outcome)
        assertEquals(expectedRange, result.selection)
        assertEquals(expectedRange.focus, result.cursor)
        assertSame(builder.document, result.document)
        assertFalse(engine.canUndo)
        assertNull(result.goalXInContent)
    }

    // =================================================================================
    // ②③④ NoOp — 엔진 계약(3 값 보존)
    // =================================================================================

    @Test
    fun `② select page text when already fully selected forward should be NoOp and preserve inputs`() {
        val builder = EditorEngineFixtures.singlePagePhraseDocument(listOf("Hello", "World"))
        stubCaretOn(builder.permanentPageIds.first())
        // 독립 리터럴 — "Hello"(문단 0) + "World"(문단 1), 끝점은 문단 1 의 length(5).
        val range = Selection(Cursor(builder.paragraphIds[0], 0), Cursor(builder.paragraphIds[1], 5))
        val cursor = range.focus

        val result = engine.execute(builder.document, cursor, range, EditorCommand.SelectPageText)

        assertEquals(
            ExecutionOutcome.NoOp("SelectPageText already fully selected"),
            result.outcome
        )
        assertSame(builder.document, result.document)
        assertEquals(cursor, result.cursor)
        assertEquals(range, result.selection)
    }

    @Test
    fun `② select page text when already fully selected backward should be NoOp and preserve inputs`() {
        val builder = EditorEngineFixtures.singlePagePhraseDocument(listOf("Hello", "World"))
        stubCaretOn(builder.permanentPageIds.first())
        // 독립 리터럴 — "Hello"(문단 0) + "World"(문단 1), 끝점은 문단 1 의 length(5).
        val range = Selection(Cursor(builder.paragraphIds[0], 0), Cursor(builder.paragraphIds[1], 5))
        val backward = Selection(anchor = range.focus, focus = range.anchor)
        val cursor = backward.focus

        val result = engine.execute(builder.document, cursor, backward, EditorCommand.SelectPageText)

        assertEquals(
            ExecutionOutcome.NoOp("SelectPageText already fully selected"),
            result.outcome
        )
        assertSame(builder.document, result.document)
        assertEquals(cursor, result.cursor)
        assertEquals(backward, result.selection)
    }

    @Test
    fun `③ select page text on a page with no selectable text should be NoOp and preserve inputs`() {
        val builder = EditorEngineFixtures.emptyParagraphDocument()
        stubCaretOn(builder.permanentPageIds.first())
        val cursor = EditorEngineFixtures.cursorAt(builder, 0, 0)
        val selection = Selection.collapsed(cursor)

        val result = engine.execute(builder.document, cursor, selection, EditorCommand.SelectPageText)

        assertEquals(
            ExecutionOutcome.NoOp("SelectPageText no selectable text on display page"),
            result.outcome
        )
        assertSame(builder.document, result.document)
        assertEquals(cursor, result.cursor)
        assertEquals(selection, result.selection)
    }

    @Test
    fun `④ select page text with an unresolvable caret should be NoOp and preserve inputs`() {
        val builder = EditorEngineFixtures.singlePagePhraseDocument(listOf("Hello", "World"))
        // stubCaretPosition 미설정 — 기본 null (caret 미해상 시뮬레이션).
        val cursor = EditorEngineFixtures.cursorAt(builder, 0, 2)
        val selection = Selection.collapsed(cursor)

        val result = engine.execute(builder.document, cursor, selection, EditorCommand.SelectPageText)

        assertEquals(
            ExecutionOutcome.NoOp("SelectPageText no selectable text on display page"),
            result.outcome
        )
        assertSame(builder.document, result.document)
        assertEquals(cursor, result.cursor)
        assertEquals(selection, result.selection)
    }

    // =================================================================================
    // ⑤ canSelectPageText override — EditorEngine 기본 body(false) 대조
    // =================================================================================

    @Test
    fun `⑤ canSelectPageText override returns true for a selectable non-fully-selected page, unlike the interface default`() {
        val builder = EditorEngineFixtures.singlePagePhraseDocument(listOf("Hello", "World"))
        stubCaretOn(builder.permanentPageIds.first())
        val cursor = EditorEngineFixtures.cursorAt(builder, 0, 2)
        val selection = Selection.collapsed(cursor)

        val overridden = engine.canSelectPageText(builder.document, cursor, selection)
        val defaultInterfaceValue = minimalEditorEngineWithoutOverride().canSelectPageText(
            builder.document, cursor, selection
        )

        assertTrue(overridden)
        assertFalse(
            "interface default body must stay false — the override is what makes this true",
            defaultInterfaceValue
        )
    }

    /**
     * `canSelectPageText` 를 override 하지 않은 최소 [EditorEngine] 익명 구현 — 인터페이스 default
     * body(항상 false) 를 직접 잰다([EditorEngineImplComposingGroupTest] 의 "default interface
     * methods" 패턴과 동형).
     */
    private fun minimalEditorEngineWithoutOverride(): EditorEngine = object : EditorEngine {
        override fun execute(document: Document, cursor: Cursor, selection: Selection, command: EditorCommand): EditorResult =
            throw NotImplementedError("Not used in this test")

        override fun undo(currentDocument: Document, currentCursor: Cursor, currentSelection: Selection): EditorResult =
            throw NotImplementedError("Not used in this test")

        override fun redo(currentDocument: Document, currentCursor: Cursor, currentSelection: Selection): EditorResult =
            throw NotImplementedError("Not used in this test")

        override fun queryCaretScreenPosition(document: Document, cursor: Cursor): CaretPosition? = null

        override fun querySelectionBounds(document: Document, selection: Selection): List<SelectionFragment> = emptyList()

        override fun extractSelectedText(document: Document, selection: Selection): String = ""

        override fun resolveCursorAtPoint(document: Document, pageId: PageId, pointPageLocal: PointEMU): Cursor? = null

        override fun rebindLayoutEngine(layoutEngine: LayoutEngine) = throw NotImplementedError("Not used in this test")
    }

    @Test
    fun `⑤ canSelectPageText override returns false for a page with no selectable text`() {
        val builder = EditorEngineFixtures.emptyParagraphDocument()
        stubCaretOn(builder.permanentPageIds.first())
        val cursor = EditorEngineFixtures.cursorAt(builder, 0, 0)
        val selection = Selection.collapsed(cursor)

        assertFalse(engine.canSelectPageText(builder.document, cursor, selection))
    }

    @Test
    fun `⑤ canSelectPageText override returns false for an unresolvable caret`() {
        val builder = EditorEngineFixtures.singlePagePhraseDocument(listOf("Hello", "World"))
        val cursor = EditorEngineFixtures.cursorAt(builder, 0, 2)
        val selection = Selection.collapsed(cursor)

        assertFalse(engine.canSelectPageText(builder.document, cursor, selection))
    }

    // =================================================================================
    // ⑥ 프롤로그 비적용 — 비-collapsed selection 위 SelectPageText 는 범위를 지우지 않는다
    // =================================================================================

    @Test
    fun `⑥ select page text over an existing non-collapsed selection must not delete it first`() {
        val builder = EditorEngineFixtures.singlePagePhraseDocument(listOf("Hello", "World"))
        stubCaretOn(builder.permanentPageIds.first())
        val existingSelection = Selection(
            anchor = EditorEngineFixtures.cursorAt(builder, 0, 1),
            focus = EditorEngineFixtures.cursorAt(builder, 0, 3)
        )

        val result = engine.execute(builder.document, existingSelection.focus, existingSelection, EditorCommand.SelectPageText)

        assertEquals(ExecutionOutcome.Success, result.outcome)
        assertSame("SelectPageText must not delete the pre-existing selection first", builder.document, result.document)
    }

    // =================================================================================
    // ⑦ 시작점 권위 — anchorPoint(document-order start) 로만 caret 질의, focus/cursor 아님
    // =================================================================================

    @Test
    fun `⑦ resolvePageTextRange queries resolveCaretPosition with the document-order start point only`() {
        val builder = EditorEngineFixtures.singlePagePhraseDocument(listOf("Hello", "World"))
        stubCaretOn(builder.permanentPageIds.first())
        val startPoint = EditorEngineFixtures.cursorAt(builder, 0, 1)
        val endPoint = EditorEngineFixtures.cursorAt(builder, 1, 3)
        // backward selection — anchor 는 focus 보다 뒤(end), focus 는 시작(start). cursor 인자로는
        // 또 다른 값(endPoint)을 넘겨 anchorPoint 가 cursor 도, anchor 도 아닌 정렬 start 만 쓰는지 가른다.
        val selection = Selection(anchor = endPoint, focus = startPoint)

        engine.execute(builder.document, endPoint, selection, EditorCommand.SelectPageText)

        assertEquals(
            listOf(StubLayoutEngine.ParagraphOffsetCall(startPoint.paragraphId, startPoint.charOffset)),
            stubLayoutEngine.resolveCaretPositionCalls
        )
    }

    // =================================================================================
    // ⑧ DeletePage 대상 해상 — SelectPageText 와 같은 anchorPoint(document-order start) 공유
    // =================================================================================

    /**
     * [EditorCommand.DeletePage] 의 대상 해상은 [cursor] 단독이 아니라
     * [EditorEngineImpl.resolveDisplayPageId] 로 [EditorCommand.SelectPageText] 와 같은
     * anchorPoint(정렬 start)를 공유한다(ADR-0093, 참고: editor Spec §8.7.1). backward
     * 비-collapsed 선택 + 그 둘 중 어느 쪽도 아닌 별도 cursor 로 DeletePage 를 실행해,
     * 기록된 질의 인자가 cursor 도 anchor(field) 도 아닌 정렬 start 뿐임을 가른다.
     */
    @Test
    fun `⑧ DeletePage resolves its target via the document-order start point, not the raw cursor`() {
        val builder = EditorEngineFixtures.twoPermanentPagesDocument("Alpha", "Beta")
        stubCaretOn(builder.permanentPageIds[0])
        val startPoint = EditorEngineFixtures.cursorAt(builder, 0, 0)
        val endPoint = EditorEngineFixtures.cursorAt(builder, 1, 2)
        // backward selection — anchor(field) 는 정렬 start 보다 뒤(end), focus 가 정렬 start.
        val selection = Selection(anchor = endPoint, focus = startPoint)

        engine.execute(builder.document, endPoint, selection, EditorCommand.DeletePage)

        assertEquals(
            listOf(StubLayoutEngine.ParagraphOffsetCall(startPoint.paragraphId, startPoint.charOffset)),
            stubLayoutEngine.resolveCaretPositionCalls
        )
    }

    // =================================================================================
    // ⑨ ADR-0107 — collapsed 커서의 Upstream affinity 가 SelectPageText·DeletePage 의 표시 페이지
    // 해상 질의로 그대로 전달된다 (caret 이 보이는 페이지 = 대상 페이지, ADR-0093).
    // =================================================================================

    @Test
    fun `⑨ SelectPageText passes a collapsed cursor's Upstream affinity through to resolveCaretPosition (ADR-0107)`() {
        val builder = EditorEngineFixtures.singlePagePhraseDocument(listOf("Hello", "World"))
        stubCaretOn(builder.permanentPageIds.first())
        val cursor = EditorEngineFixtures.cursorAt(builder, 0, 5).copy(affinity = CursorAffinity.Upstream)
        val selection = Selection.collapsed(cursor)

        engine.execute(builder.document, cursor, selection, EditorCommand.SelectPageText)

        assertEquals(
            listOf(
                StubLayoutEngine.ParagraphOffsetCall(cursor.paragraphId, cursor.charOffset, CursorAffinity.Upstream)
            ),
            stubLayoutEngine.resolveCaretPositionCalls
        )
    }

    @Test
    fun `⑨ DeletePage passes a collapsed cursor's Upstream affinity through to resolveCaretPosition (ADR-0107)`() {
        val builder = EditorEngineFixtures.singlePagePhraseDocument(listOf("Hello", "World"))
        stubCaretOn(builder.permanentPageIds.first())
        val cursor = EditorEngineFixtures.cursorAt(builder, 0, 5).copy(affinity = CursorAffinity.Upstream)
        val selection = Selection.collapsed(cursor)

        engine.execute(builder.document, cursor, selection, EditorCommand.DeletePage)

        assertEquals(
            listOf(
                StubLayoutEngine.ParagraphOffsetCall(cursor.paragraphId, cursor.charOffset, CursorAffinity.Upstream)
            ),
            stubLayoutEngine.resolveCaretPositionCalls
        )
    }

    /**
     * 비-collapsed selection 은 anchorPoint 가 정렬 start 를 Downstream 으로 정규화하므로,
     * start 커서 자신이 Upstream 이어도 질의에는 Downstream 이 전달된다(음성 leg).
     */
    @Test
    fun `⑨ SelectPageText normalizes a non-collapsed selection's start to Downstream regardless of its own affinity`() {
        val builder = EditorEngineFixtures.singlePagePhraseDocument(listOf("Hello", "World"))
        stubCaretOn(builder.permanentPageIds.first())
        val startPoint = EditorEngineFixtures.cursorAt(builder, 0, 1).copy(affinity = CursorAffinity.Upstream)
        val endPoint = EditorEngineFixtures.cursorAt(builder, 1, 3)
        val selection = Selection(anchor = startPoint, focus = endPoint)

        engine.execute(builder.document, endPoint, selection, EditorCommand.SelectPageText)

        assertEquals(
            listOf(
                StubLayoutEngine.ParagraphOffsetCall(
                    startPoint.paragraphId, startPoint.charOffset, CursorAffinity.Downstream
                )
            ),
            stubLayoutEngine.resolveCaretPositionCalls
        )
    }
}
