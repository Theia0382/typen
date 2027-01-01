package com.starpiece.typen.domain.editor

import com.starpiece.typen.document.CursorAffinity
import com.starpiece.typen.document.Emu
import com.starpiece.typen.document.SelectionFragment
import com.starpiece.typen.document.TextHitResult
import com.starpiece.typen.domain.editor.fixtures.EditorEngineFixtures
import com.starpiece.typen.domain.editor.fixtures.StubLayoutEngine
import com.starpiece.typen.document.PointEMU
import com.starpiece.typen.document.RectEMU
import com.starpiece.typen.document.PageId
import com.starpiece.typen.document.ParagraphId
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertSame
import org.junit.Before
import org.junit.Test
import com.starpiece.typen.document.layout.domain.DefaultElementPageTranslation

/**
 * 단위 테스트 — [EditorCommand.SelectWordAt] / [EditorCommand.CollapseSelection] 의
 * `EditorEngineImpl` 실행부.
 *
 * # 검증 영역
 *
 * - hit test 실패 / paragraph 미발견 → [ExecutionOutcome.NoOp] + 입력 그대로 보존.
 * - 글자 위 long-press → [ExecutionOutcome.WordSelected] (단어 경계로 selection 설정).
 * - D5=B "글자 위" 판정(`isPointOnGlyphAt`) — glyph rect 포함 / Y 밖 / X 밖 / 빈 rect list /
 *   다른 pageId fragment 의 5 가지 경로가 모두 [ExecutionOutcome.WordAbsentCaretPlaced] 로
 *   귀결됨.
 * - [EditorCommand.CollapseSelection] — 비-collapsed → collapse + `Success`, 이미 collapsed
 *   → `NoOp`.
 * - Undo 정책 — 두 명령 모두 UndoStack push 0 (G-UNDO1 / G-UNDO2).
 *
 * `EditorEngineImplBufferableTest` 가 명령 속성 `traits().bufferable` 의 false 를 별도 검증한다.
 */
class EditorEngineImplSelectWordAtTest {

    private lateinit var stubLayoutEngine: StubLayoutEngine
    private lateinit var undoStack: DefaultUndoStack
    private lateinit var engine: EditorEngineImpl

    @Before
    fun setUp() {
        stubLayoutEngine = StubLayoutEngine()
        undoStack = DefaultUndoStack()
        engine = EditorEngineImpl(layoutEngine = stubLayoutEngine, undoStack = undoStack, pageTranslation = DefaultElementPageTranslation())
    }

    // =================================================================================
    // T-D3 (i) — hit test 실패 → NoOp, 입력 그대로 보존
    // =================================================================================

    @Test
    fun `hitTestText null resolves to NoOp with input preserved`() {
        val builder = EditorEngineFixtures.singleParagraphDocument("Hello World")
        val pageId = builder.permanentPageIds[0]
        val cursor = Cursor(builder.paragraphIds[0], 3)
        val selection = Selection.collapsed(cursor)
        stubLayoutEngine.stubTextHitResult = null

        val result = engine.execute(
            builder.document, cursor, selection,
            EditorCommand.SelectWordAt(pageId, PointEMU(Emu(0), Emu(0)))
        )

        assertEquals(ExecutionOutcome.NoOp(SELECT_WORD_AT_UNRESOLVABLE_REASON), result.outcome)
        assertSame(builder.document, result.document)
        assertEquals(cursor, result.cursor)
        assertEquals(selection, result.selection)
    }

    @Test
    fun `hit paragraph not found in document resolves to NoOp with input preserved`() {
        val builder = EditorEngineFixtures.singleParagraphDocument("Hello World")
        val pageId = builder.permanentPageIds[0]
        val cursor = Cursor(builder.paragraphIds[0], 0)
        val selection = Selection.collapsed(cursor)
        val danglingParagraphId = com.starpiece.typen.document.ParagraphId.generate()
        stubLayoutEngine.stubTextHitResult = TextHitResult(
            paragraphId = danglingParagraphId,
            paragraphIndex = 0,
            lineIndex = 0,
            segmentIndex = 0,
            charOffset = 0
        )

        val result = engine.execute(
            builder.document, cursor, selection,
            EditorCommand.SelectWordAt(pageId, PointEMU(Emu(0), Emu(0)))
        )

        assertEquals(ExecutionOutcome.NoOp(SELECT_WORD_AT_UNRESOLVABLE_REASON), result.outcome)
        assertSame(builder.document, result.document)
        assertEquals(cursor, result.cursor)
        assertEquals(selection, result.selection)
    }

    // =================================================================================
    // T-D3 (ii)(v)(vi) — 단어 위 → WordSelected, document 참조 보존, clamp 없음
    // =================================================================================

    @Test
    fun `word hit resolves to WordSelected with word boundary as selection`() {
        val builder = EditorEngineFixtures.singleParagraphDocument("Hello World")
        val pageId = builder.permanentPageIds[0]
        val paragraphId = builder.paragraphIds[0]
        val cursor = Cursor(paragraphId, 8)
        val selection = Selection.collapsed(cursor)
        stubLayoutEngine.stubTextHitResult = TextHitResult(
            paragraphId = paragraphId,
            paragraphIndex = 0,
            lineIndex = 0,
            segmentIndex = 0,
            charOffset = 0
        )
        val glyphRect = RectEMU(left = Emu(0), top = Emu(0), right = Emu(100), bottom = Emu(100))
        stubLayoutEngine.stubSelectionBounds = listOf(SelectionFragment(pageId, listOf(glyphRect)))

        val result = engine.execute(
            builder.document, cursor, selection,
            EditorCommand.SelectWordAt(pageId, PointEMU(Emu(50), Emu(50)))
        )

        assertEquals(ExecutionOutcome.WordSelected, result.outcome)
        assertSame("document instance is preserved — SelectWordAt mutates no model", builder.document, result.document)
        assertEquals(Cursor(paragraphId, 5), result.cursor)
        assertEquals(Selection(Cursor(paragraphId, 0), Cursor(paragraphId, 5)), result.selection)
    }

    // =================================================================================
    // T-D4 (D5=B) — isPointOnGlyphAt 의 5 경로, 모두 WordAbsentCaretPlaced 로 귀결
    // =================================================================================

    @Test
    fun `press inside glyph rect but on whitespace resolves to WordAbsentCaretPlaced`() {
        // "a  b" offset 2 — 이중 공백 중앙(대조군 b, TextBoundaryResolverTest 봉인) → 단어 없음.
        // onGlyph 는 true 로 만들어 판정력이 wordRangeAt 자체에 있음을 분리 확인한다.
        val builder = EditorEngineFixtures.singleParagraphDocument("a  b")
        val pageId = builder.permanentPageIds[0]
        val paragraphId = builder.paragraphIds[0]
        val cursor = Cursor(paragraphId, 0)
        val selection = Selection.collapsed(cursor)
        stubLayoutEngine.stubTextHitResult = TextHitResult(
            paragraphId = paragraphId,
            paragraphIndex = 0,
            lineIndex = 0,
            segmentIndex = 0,
            charOffset = 2
        )
        val glyphRect = RectEMU(left = Emu(0), top = Emu(0), right = Emu(100), bottom = Emu(100))
        stubLayoutEngine.stubSelectionBounds = listOf(SelectionFragment(pageId, listOf(glyphRect)))

        val result = engine.execute(
            builder.document, cursor, selection,
            EditorCommand.SelectWordAt(pageId, PointEMU(Emu(50), Emu(50)))
        )

        assertEquals(ExecutionOutcome.WordAbsentCaretPlaced, result.outcome)
        assertEquals(Cursor(paragraphId, 2), result.cursor)
        assertEquals(Selection.collapsed(Cursor(paragraphId, 2)), result.selection)
    }

    /**
     * C-1 — long-press(SelectWordAt) 도 탭과 같은 규칙 — hit 의 affinity 가 `hitCursor` 로
     * 그대로 승계된다. stub 전파 가드다 — 생산 규칙은 실엔진 가드(G14)가 잰다.
     */
    @Test
    fun `SelectWordAt on margin caret placement propagates the hit's Upstream affinity to the placed cursor (C-1)`() {
        val builder = EditorEngineFixtures.singleParagraphDocument("Hello World")
        val pageId = builder.permanentPageIds[0]
        val paragraphId = builder.paragraphIds[0]
        val cursor = Cursor(paragraphId, 0)
        val selection = Selection.collapsed(cursor)
        stubLayoutEngine.stubTextHitResult = TextHitResult(
            paragraphId = paragraphId, paragraphIndex = 0, lineIndex = 0, segmentIndex = 0, charOffset = 4,
            affinity = CursorAffinity.Upstream
        )
        stubLayoutEngine.stubSelectionBounds = emptyList()

        val result = engine.execute(
            builder.document, cursor, selection,
            EditorCommand.SelectWordAt(pageId, PointEMU(Emu(500), Emu(50)))
        )

        assertEquals(ExecutionOutcome.WordAbsentCaretPlaced, result.outcome)
        assertEquals(Cursor(paragraphId, 4, CursorAffinity.Upstream), result.cursor)
        assertEquals(Selection.collapsed(Cursor(paragraphId, 4, CursorAffinity.Upstream)), result.selection)
    }

    @Test
    fun `press below glyph rect (last line below) resolves to WordAbsentCaretPlaced`() {
        val builder = EditorEngineFixtures.singleParagraphDocument("Hello World")
        val pageId = builder.permanentPageIds[0]
        val paragraphId = builder.paragraphIds[0]
        val cursor = Cursor(paragraphId, 0)
        val selection = Selection.collapsed(cursor)
        stubLayoutEngine.stubTextHitResult = TextHitResult(
            paragraphId = paragraphId, paragraphIndex = 0, lineIndex = 0, segmentIndex = 0, charOffset = 0
        )
        val glyphRect = RectEMU(left = Emu(0), top = Emu(0), right = Emu(100), bottom = Emu(100))
        stubLayoutEngine.stubSelectionBounds = listOf(SelectionFragment(pageId, listOf(glyphRect)))

        // press.y(150) >= rect.bottom(100) — Y 밖.
        val result = engine.execute(
            builder.document, cursor, selection,
            EditorCommand.SelectWordAt(pageId, PointEMU(Emu(50), Emu(150)))
        )

        assertEquals(ExecutionOutcome.WordAbsentCaretPlaced, result.outcome)
        assertEquals(Cursor(paragraphId, 0), result.cursor)
        assertEquals(Selection.collapsed(Cursor(paragraphId, 0)), result.selection)
    }

    @Test
    fun `press at glyph right edge (line end right, half-open exclusion) resolves to WordAbsentCaretPlaced`() {
        val builder = EditorEngineFixtures.singleParagraphDocument("Hello World")
        val pageId = builder.permanentPageIds[0]
        val paragraphId = builder.paragraphIds[0]
        val cursor = Cursor(paragraphId, 0)
        val selection = Selection.collapsed(cursor)
        stubLayoutEngine.stubTextHitResult = TextHitResult(
            paragraphId = paragraphId, paragraphIndex = 0, lineIndex = 0, segmentIndex = 0, charOffset = 0
        )
        val glyphRect = RectEMU(left = Emu(0), top = Emu(0), right = Emu(100), bottom = Emu(100))
        stubLayoutEngine.stubSelectionBounds = listOf(SelectionFragment(pageId, listOf(glyphRect)))

        // press.x(100) == rect.right(100) — RectEMU.contains 는 반개구간(x < right)이라 밖.
        val result = engine.execute(
            builder.document, cursor, selection,
            EditorCommand.SelectWordAt(pageId, PointEMU(Emu(100), Emu(50)))
        )

        assertEquals(ExecutionOutcome.WordAbsentCaretPlaced, result.outcome)
    }

    @Test
    fun `empty selection bounds (clamped to empty range) resolves to WordAbsentCaretPlaced`() {
        val builder = EditorEngineFixtures.singleParagraphDocument("Hello World")
        val pageId = builder.permanentPageIds[0]
        val paragraphId = builder.paragraphIds[0]
        val cursor = Cursor(paragraphId, 0)
        val selection = Selection.collapsed(cursor)
        stubLayoutEngine.stubTextHitResult = TextHitResult(
            paragraphId = paragraphId, paragraphIndex = 0, lineIndex = 0, segmentIndex = 0, charOffset = 11
        )
        stubLayoutEngine.stubSelectionBounds = emptyList()

        val result = engine.execute(
            builder.document, cursor, selection,
            EditorCommand.SelectWordAt(pageId, PointEMU(Emu(500), Emu(50)))
        )

        assertEquals(ExecutionOutcome.WordAbsentCaretPlaced, result.outcome)
        assertEquals(Cursor(paragraphId, 11), result.cursor)
    }

    @Test
    fun `glyph rect on a different page (seam) resolves to WordAbsentCaretPlaced`() {
        val builder = EditorEngineFixtures.singleParagraphDocument("Hello World")
        val pageId = builder.permanentPageIds[0]
        val otherPageId = PageId.generate()
        val paragraphId = builder.paragraphIds[0]
        val cursor = Cursor(paragraphId, 0)
        val selection = Selection.collapsed(cursor)
        stubLayoutEngine.stubTextHitResult = TextHitResult(
            paragraphId = paragraphId, paragraphIndex = 0, lineIndex = 0, segmentIndex = 0, charOffset = 0
        )
        val glyphRect = RectEMU(left = Emu(0), top = Emu(0), right = Emu(100), bottom = Emu(100))
        // fragment 의 pageId 가 입력 pageId 와 다름 — 필터링되어 rects 는 비게 된다.
        stubLayoutEngine.stubSelectionBounds = listOf(SelectionFragment(otherPageId, listOf(glyphRect)))

        val result = engine.execute(
            builder.document, cursor, selection,
            EditorCommand.SelectWordAt(pageId, PointEMU(Emu(50), Emu(50)))
        )

        assertEquals(ExecutionOutcome.WordAbsentCaretPlaced, result.outcome)
    }

    @Test
    fun `empty paragraph resolves to WordAbsentCaretPlaced`() {
        val builder = EditorEngineFixtures.emptyParagraphDocument()
        val pageId = builder.permanentPageIds[0]
        val paragraphId = builder.paragraphIds[0]
        val cursor = Cursor(paragraphId, 0)
        val selection = Selection.collapsed(cursor)
        stubLayoutEngine.stubTextHitResult = TextHitResult(
            paragraphId = paragraphId, paragraphIndex = 0, lineIndex = 0, segmentIndex = 0, charOffset = 0
        )
        stubLayoutEngine.stubSelectionBounds = emptyList()

        val result = engine.execute(
            builder.document, cursor, selection,
            EditorCommand.SelectWordAt(pageId, PointEMU(Emu(0), Emu(0)))
        )

        assertEquals(ExecutionOutcome.WordAbsentCaretPlaced, result.outcome)
        assertEquals(Cursor(paragraphId, 0), result.cursor)
    }

    // =================================================================================
    // T-D7 — CollapseSelection
    // =================================================================================

    /**
     * forward selection(anchor 이 focus 보다 앞) — 착지는 anchor(Document 순서 시작점)이며
     * cursor(= focus)와 다르다.
     */
    @Test
    fun `CollapseSelection on non-collapsed selection collapses to the document-order start with Success`() {
        val builder = EditorEngineFixtures.singleParagraphDocument("Hello World")
        val paragraphId = builder.paragraphIds[0]
        val cursor = Cursor(paragraphId, 5)
        val selection = Selection(Cursor(paragraphId, 0), Cursor(paragraphId, 5))
        val landing = Cursor(paragraphId, 0)

        val result = engine.execute(
            builder.document, cursor, selection, EditorCommand.CollapseSelection
        )

        assertEquals(ExecutionOutcome.Success, result.outcome)
        assertSame(builder.document, result.document)
        assertEquals(landing, result.cursor)
        assertEquals(Selection.collapsed(landing), result.selection)
    }

    /**
     * backward selection(anchor 이 focus 보다 뒤, 같은 paragraph) — 착지는 여전히 Document
     * 순서 시작점이지만 이 배치에서는 그것이 focus(= cursor)와 같다. 착지 산식 변경 전후로
     * 값이 갈리지 않는 무변동 대조군 — RED 가 아니다.
     */
    @Test
    fun `CollapseSelection on backward same-paragraph selection collapses to the document-order start which equals focus`() {
        val builder = EditorEngineFixtures.singleParagraphDocument("Hello World")
        val paragraphId = builder.paragraphIds[0]
        val cursor = Cursor(paragraphId, 0)
        val selection = Selection(anchor = Cursor(paragraphId, 5), focus = Cursor(paragraphId, 0))
        val landing = Cursor(paragraphId, 0)

        val result = engine.execute(
            builder.document, cursor, selection, EditorCommand.CollapseSelection
        )

        assertEquals(ExecutionOutcome.Success, result.outcome)
        assertEquals(landing, result.cursor)
        assertEquals(Selection.collapsed(landing), result.selection)
    }

    /**
     * cross-paragraph forward selection(anchor 이 앞 paragraph, focus 가 뒤 paragraph) —
     * paragraph index 비교 경로. 착지는 anchor 이며 cursor(= focus, 뒤 paragraph)와 다르다.
     */
    @Test
    fun `CollapseSelection on cross-paragraph forward selection collapses to the earlier paragraph`() {
        val builder = EditorEngineFixtures.singlePagePhraseDocument(listOf("first paragraph", "second paragraph"))
        val firstParagraphId = builder.paragraphIds[0]
        val secondParagraphId = builder.paragraphIds[1]
        val cursor = Cursor(secondParagraphId, 3)
        val selection = Selection(anchor = Cursor(firstParagraphId, 2), focus = cursor)
        val landing = Cursor(firstParagraphId, 2)

        val result = engine.execute(
            builder.document, cursor, selection, EditorCommand.CollapseSelection
        )

        assertEquals(ExecutionOutcome.Success, result.outcome)
        assertEquals(landing, result.cursor)
        assertEquals(Selection.collapsed(landing), result.selection)
    }

    /**
     * cross-paragraph backward selection(anchor 이 뒤 paragraph, focus 가 앞 paragraph) —
     * paragraph index 비교 경로의 반대 방향. Document 순서 시작점은 focus(= cursor, 앞
     * paragraph)와 같다 — anchor 라벨이 아니라 paragraph 순서가 착지를 정한다는 것을
     * 보여주는 케이스.
     */
    @Test
    fun `CollapseSelection on cross-paragraph backward selection collapses to the earlier paragraph`() {
        val builder = EditorEngineFixtures.singlePagePhraseDocument(listOf("first paragraph", "second paragraph"))
        val firstParagraphId = builder.paragraphIds[0]
        val secondParagraphId = builder.paragraphIds[1]
        val cursor = Cursor(firstParagraphId, 2)
        val selection = Selection(anchor = Cursor(secondParagraphId, 3), focus = cursor)
        val landing = Cursor(firstParagraphId, 2)

        val result = engine.execute(
            builder.document, cursor, selection, EditorCommand.CollapseSelection
        )

        assertEquals(ExecutionOutcome.Success, result.outcome)
        assertEquals(landing, result.cursor)
        assertEquals(Selection.collapsed(landing), result.selection)
    }

    /**
     * 미해상 끝점 — anchor 의 paragraph 가 Document 의 어느 PermanentPage 에도 없으면
     * [orderSelectionByDocumentPositionOrNull] 이 null 을 돌려주고
     * [orderSelectionByDocumentPosition] 은 anchor 우선 fallback 을 쓴다 — 착지는 anchor
     * 그대로(cursor 인 focus 와 다름).
     */
    @Test
    fun `CollapseSelection on selection with an unresolvable anchor paragraph falls back to anchor`() {
        val builder = EditorEngineFixtures.singleParagraphDocument("Hello World")
        val unresolvableAnchor = Cursor(ParagraphId.generate(), 4)
        val cursor = Cursor(builder.paragraphIds[0], 7)
        val selection = Selection(anchor = unresolvableAnchor, focus = cursor)

        val result = engine.execute(
            builder.document, cursor, selection, EditorCommand.CollapseSelection
        )

        assertEquals(ExecutionOutcome.Success, result.outcome)
        assertEquals(unresolvableAnchor, result.cursor)
        assertEquals(Selection.collapsed(unresolvableAnchor), result.selection)
    }

    @Test
    fun `CollapseSelection on already-collapsed selection is NoOp`() {
        val builder = EditorEngineFixtures.singleParagraphDocument("Hello World")
        val cursor = Cursor(builder.paragraphIds[0], 3)
        val selection = Selection.collapsed(cursor)

        val result = engine.execute(
            builder.document, cursor, selection, EditorCommand.CollapseSelection
        )

        assertEquals(ExecutionOutcome.NoOp("CollapseSelection selection already collapsed"), result.outcome)
        assertSame(builder.document, result.document)
        assertEquals(cursor, result.cursor)
        assertEquals(selection, result.selection)
    }

    // =================================================================================
    // G-UNDO1 / G-UNDO2 — UndoStack push 0
    // =================================================================================

    /**
     * G-UNDO1 — `CollapseSelection` 은 Document 를 변경하지 않으므로 Undo 대상이 아니다.
     *
     * **guard-first**: 명령 속성의 Undo 기록 제외(`traits()` 의 `recordsUndo = false` — SelectWordAt ·
     * CollapseSelection 포함)가 없으면 이 명령의
     * `Success` outcome 이 outcome-기반 when 의 `Success -> true` 로 떨어져 push 된다 —
     * 이 테스트가 그 RED 를 관측했다 (Stage Worklog 에 RED 출력 기록).
     */
    @Test
    fun `G-UNDO1 CollapseSelection does not push an Undo entry`() {
        val builder = EditorEngineFixtures.singleParagraphDocument("Hello World")
        val paragraphId = builder.paragraphIds[0]
        val cursor = Cursor(paragraphId, 5)
        val selection = Selection(Cursor(paragraphId, 0), Cursor(paragraphId, 5))

        val result = engine.execute(
            builder.document, cursor, selection, EditorCommand.CollapseSelection
        )

        assertEquals(ExecutionOutcome.Success, result.outcome)
        assertFalse("CollapseSelection must not be recorded as an Undo entry", undoStack.canUndo)
    }

    /**
     * G-UNDO2 — `SelectWordAt` 도 Undo 대상이 아니다.
     *
     * **guard-first 가 아니다** — `WordSelected`/`WordAbsentCaretPlaced` 는 outcome 의
     * exhaustive `when` 에 컴파일러가 분기 등록을 강제하므로, 그 등록 없이는 애초에
     * 컴파일이 되지 않는다. 즉 이 케이스는 처음부터 GREEN 이며, 판정력은 G-UNDO1 이 갖는다.
     */
    @Test
    fun `G-UNDO2 SelectWordAt does not push an Undo entry`() {
        val builder = EditorEngineFixtures.singleParagraphDocument("Hello World")
        val pageId = builder.permanentPageIds[0]
        val paragraphId = builder.paragraphIds[0]
        val cursor = Cursor(paragraphId, 0)
        val selection = Selection.collapsed(cursor)
        stubLayoutEngine.stubTextHitResult = TextHitResult(
            paragraphId = paragraphId, paragraphIndex = 0, lineIndex = 0, segmentIndex = 0, charOffset = 0
        )
        val glyphRect = RectEMU(left = Emu(0), top = Emu(0), right = Emu(100), bottom = Emu(100))
        stubLayoutEngine.stubSelectionBounds = listOf(SelectionFragment(pageId, listOf(glyphRect)))

        val result = engine.execute(
            builder.document, cursor, selection,
            EditorCommand.SelectWordAt(pageId, PointEMU(Emu(50), Emu(50)))
        )

        assertEquals(ExecutionOutcome.WordSelected, result.outcome)
        assertFalse("SelectWordAt must not be recorded as an Undo entry", undoStack.canUndo)
    }
}
