package com.starpiece.docunote.domain.editor

import com.starpiece.docunote.domain.document.model.Document
import com.starpiece.docunote.domain.document.model.EphemeralPage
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
 * (editor Spec §24.8, 참고: editor Spec §8.7.1). A-1~A-6 은 선택이 텍스트를 걸친 시각
 * 페이지가 2장 이상일 때 대상이 그 전 구간으로 확장되는 갈래(ADR-0136)를 다룬다.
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

    // =================================================================================
    // A-1~A-6 — 전체 선택이 걸친 시각 페이지 전 구간으로 확장(ADR-0136). F3p 는
    // [EditorEngineFixtures.crossFlowF3pDocument] — 흐름 A(문단 0,1) + 자식 EphemeralPage EA
    // (A 문단 1 을 담음) + 흐름 B(문단 0,1, 자식 없음). paragraphIds 순서는 [A0,A1,B0,B1].
    // =================================================================================

    private fun ephemeralChildIdOf(document: Document): PageId =
        document.pages.first { it is EphemeralPage }.id

    @Test
    fun `A-1 forward cross-flow selection spanning two visual pages selects the whole span and lands cursor at focus`() {
        val builder = EditorEngineFixtures.crossFlowF3pDocument()
        stubCaretOn(ephemeralChildIdOf(builder.document))
        val anchor = EditorEngineFixtures.cursorAt(builder, 1, 2) // A1 offset 2
        val focus = EditorEngineFixtures.cursorAt(builder, 2, 3) // B0 offset 3
        val selection = Selection(anchor, focus)
        // 독립 리터럴 — 걸친 시각 페이지는 EA(흐름 A 의 자식)·PB(흐름 B 는 자식이 없어 owner
        // 자신 전체가 1 장) 둘이다 — 첫 EA 시작 ~ 끝 PB 끝.
        val expected = Selection(Cursor(builder.paragraphIds[1], 0), Cursor(builder.paragraphIds[3], 4))
        // 활성 술어는 무동작 판정의 정확한 여집합 — 아직 전부 선택되지 않았으므로 true.
        assertTrue(engine.canSelectPageText(builder.document, focus, selection))

        val result = engine.execute(builder.document, focus, selection, EditorCommand.SelectPageText)

        assertEquals(ExecutionOutcome.Success, result.outcome)
        assertEquals(expected, result.selection)
        assertEquals(expected.focus, result.cursor)
        assertSame(builder.document, result.document)
    }

    @Test
    fun `A-2 re-invoking SelectPageText on the A-1 result should be NoOp already-fully-selected and canSelectPageText false`() {
        val builder = EditorEngineFixtures.crossFlowF3pDocument()
        stubCaretOn(ephemeralChildIdOf(builder.document))
        val fullySpanned = Selection(Cursor(builder.paragraphIds[1], 0), Cursor(builder.paragraphIds[3], 4))

        val result = engine.execute(builder.document, fullySpanned.focus, fullySpanned, EditorCommand.SelectPageText)

        assertEquals(ExecutionOutcome.NoOp("SelectPageText already fully selected"), result.outcome)
        assertSame(builder.document, result.document)
        assertFalse(engine.canSelectPageText(builder.document, fullySpanned.focus, fullySpanned))
    }

    @Test
    fun `A-3 a backward cross-flow selection resolves to the same spanned range as its forward counterpart`() {
        val builder = EditorEngineFixtures.crossFlowF3pDocument()
        stubCaretOn(ephemeralChildIdOf(builder.document))
        val start = EditorEngineFixtures.cursorAt(builder, 1, 2) // A1 offset 2
        val end = EditorEngineFixtures.cursorAt(builder, 2, 3) // B0 offset 3
        val backward = Selection(anchor = end, focus = start)
        val expected = Selection(Cursor(builder.paragraphIds[1], 0), Cursor(builder.paragraphIds[3], 4))

        val result = engine.execute(builder.document, backward.focus, backward, EditorCommand.SelectPageText)

        assertEquals(ExecutionOutcome.Success, result.outcome)
        assertEquals(expected, result.selection)
    }

    @Test
    fun `A-4 a selection starting exactly at a page's normalized end excludes that page from the span`() {
        val builder = EditorEngineFixtures.crossFlowF3pDocument()
        stubCaretOn(ephemeralChildIdOf(builder.document))
        val anchor = EditorEngineFixtures.cursorAt(builder, 0, 5) // A0 offset 5 — PA's exact normalized end
        val focus = EditorEngineFixtures.cursorAt(builder, 2, 2) // B0 offset 2
        val selection = Selection(anchor, focus)
        // PA 는 걸치지 않는다(시작점이 PA 정규형 끝과 정확히 같음) — EA 시작 ~ PB 끝.
        val expected = Selection(Cursor(builder.paragraphIds[1], 0), Cursor(builder.paragraphIds[3], 4))

        val result = engine.execute(builder.document, focus, selection, EditorCommand.SelectPageText)

        assertEquals(ExecutionOutcome.Success, result.outcome)
        assertEquals(expected, result.selection)
    }

    @Test
    fun `A-5 a single-flow selection spanning two visual pages of the same owner expands to the whole owner`() {
        val builder = EditorEngineFixtures.crossFlowF3pDocument()
        stubCaretOn(ephemeralChildIdOf(builder.document))
        val anchor = EditorEngineFixtures.cursorAt(builder, 0, 2) // A0 offset 2
        val focus = EditorEngineFixtures.cursorAt(builder, 1, 3) // A1 offset 3
        val selection = Selection(anchor, focus)
        // 걸친 시각 페이지 PA·EA 둘(같은 흐름의 자동 분할 경계) — PA 시작 ~ EA 끝.
        val expected = Selection(Cursor(builder.paragraphIds[0], 0), Cursor(builder.paragraphIds[1], 5))

        val result = engine.execute(builder.document, focus, selection, EditorCommand.SelectPageText)

        assertEquals(ExecutionOutcome.Success, result.outcome)
        assertEquals(expected, result.selection)
    }

    @Test
    fun `A-6 a selection that only covers a flow boundary falls back to the single display page (no page spanned)`() {
        val builder = EditorEngineFixtures.crossFlowF3pDocument()
        val flowAPageId = builder.permanentPageIds[0]
        stubCaretOn(flowAPageId)
        val anchor = EditorEngineFixtures.cursorAt(builder, 1, 5) // A1 offset 5 — flow A end
        val focus = EditorEngineFixtures.cursorAt(builder, 2, 0) // B0 offset 0 — flow B start
        val selection = Selection(anchor, focus)
        // 0 장 걸침 — ①(stub 표시 페이지) 로 낙하: PA 범위.
        val expected = Selection(Cursor(builder.paragraphIds[0], 0), Cursor(builder.paragraphIds[0], 5))

        val result = engine.execute(builder.document, focus, selection, EditorCommand.SelectPageText)

        assertEquals(ExecutionOutcome.Success, result.outcome)
        assertEquals(expected, result.selection)
    }
}
