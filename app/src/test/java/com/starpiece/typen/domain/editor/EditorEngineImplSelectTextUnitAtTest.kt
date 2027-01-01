package com.starpiece.typen.domain.editor

import com.starpiece.typen.document.Emu
import com.starpiece.typen.document.PointEMU
import com.starpiece.typen.document.RectEMU
import com.starpiece.typen.document.SelectionFragment
import com.starpiece.typen.document.TextHitResult
import com.starpiece.typen.domain.editor.fixtures.EditorEngineFixtures
import com.starpiece.typen.domain.editor.fixtures.StubLayoutEngine
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import com.starpiece.typen.document.layout.domain.DefaultElementPageTranslation

/**
 * 단위 테스트 — [EditorCommand.SelectTextUnitAt] 의 `EditorEngineImpl` 실행부.
 *
 * # 검증 영역
 *
 * - `Paragraph` 단위 글자 위 히트 → [ExecutionOutcome.TextUnitSelected] (문단 전체 범위).
 * - 빈 문단 위 히트 → [ExecutionOutcome.TextUnitAbsentCaretPlaced] + selection collapse.
 * - `Sentence` 단위 리터럴 — [TextBoundaryResolverTest] 와 같은 문장열의 engine 경로 재확인.
 * - hit test 실패 → 세 단위 모두 [ExecutionOutcome.NoOp], 입력 보존.
 * - `SelectTextUnitAt(unit = Word)` 는 [EditorCommand.SelectWordAt] 과 같은 결과로 귀결된다
 *   (`SelectionEditing.selectTextUnit` 공용 위임 봉인 — 사본 없음).
 *
 * 문장 · 문단도 단어와 같은 글자 위 판정(선택 협력 객체 `SelectionEditing` 의 `isPointOnGlyphAt`)을 공유한다
 * (ADR-0116) — 글자 box 밖(마지막 줄 아래 · 여백)이면 문장 · 문단 모두
 * `TextUnitAbsentCaretPlaced`.
 */
class EditorEngineImplSelectTextUnitAtTest {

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
    // G8 — Paragraph 단위, 글자 위 → TextUnitSelected(Paragraph), 전체 [0,len) 범위
    // =================================================================================

    @Test
    fun `paragraph unit on glyph resolves to TextUnitSelected with whole paragraph range`() {
        val builder = EditorEngineFixtures.singleParagraphDocument("abc def")
        val pageId = builder.permanentPageIds[0]
        val paragraphId = builder.paragraphIds[0]
        val cursor = Cursor(paragraphId, 3)
        val selection = Selection.collapsed(cursor)
        stubLayoutEngine.stubTextHitResult = TextHitResult(
            paragraphId = paragraphId,
            paragraphIndex = 0,
            lineIndex = 0,
            segmentIndex = 0,
            charOffset = 3
        )
        val glyphRect = RectEMU(left = Emu(0), top = Emu(0), right = Emu(100), bottom = Emu(100))
        stubLayoutEngine.stubSelectionBounds = listOf(SelectionFragment(pageId, listOf(glyphRect)))

        val result = engine.execute(
            builder.document, cursor, selection,
            EditorCommand.SelectTextUnitAt(pageId, PointEMU(Emu(50), Emu(50)), TextSelectionUnit.Paragraph)
        )

        assertEquals(ExecutionOutcome.TextUnitSelected(TextSelectionUnit.Paragraph), result.outcome)
        assertEquals(Cursor(paragraphId, 0), result.selection.anchor)
        assertEquals(Cursor(paragraphId, 7), result.selection.focus)
        assertEquals(Cursor(paragraphId, 7), result.cursor)
    }

    // =================================================================================
    // G8 — Paragraph 단위, 빈 문단 → TextUnitAbsentCaretPlaced(Paragraph) + collapsed
    // =================================================================================

    @Test
    fun `paragraph unit on empty paragraph resolves to TextUnitAbsentCaretPlaced and collapses`() {
        val builder = EditorEngineFixtures.singleParagraphDocument("")
        val pageId = builder.permanentPageIds[0]
        val paragraphId = builder.paragraphIds[0]
        val cursor = Cursor(paragraphId, 0)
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
            EditorCommand.SelectTextUnitAt(pageId, PointEMU(Emu(50), Emu(50)), TextSelectionUnit.Paragraph)
        )

        assertEquals(ExecutionOutcome.TextUnitAbsentCaretPlaced(TextSelectionUnit.Paragraph), result.outcome)
        assertEquals(Cursor(paragraphId, 0), result.cursor)
        assertTrue(result.selection.isCollapsed)
    }

    // =================================================================================
    // G8 — Sentence 단위 리터럴 — 문장 offset 8 → [7,13)
    // =================================================================================

    @Test
    fun `sentence unit on glyph resolves to TextUnitSelected with sentence range 7 to 13`() {
        val text = "안녕하세요. 반갑습니다! 잘 지내셨나요? 네"
        val builder = EditorEngineFixtures.singleParagraphDocument(text)
        val pageId = builder.permanentPageIds[0]
        val paragraphId = builder.paragraphIds[0]
        val cursor = Cursor(paragraphId, 8)
        val selection = Selection.collapsed(cursor)
        stubLayoutEngine.stubTextHitResult = TextHitResult(
            paragraphId = paragraphId,
            paragraphIndex = 0,
            lineIndex = 0,
            segmentIndex = 0,
            charOffset = 8
        )
        val glyphRect = RectEMU(left = Emu(0), top = Emu(0), right = Emu(100), bottom = Emu(100))
        stubLayoutEngine.stubSelectionBounds = listOf(SelectionFragment(pageId, listOf(glyphRect)))

        val result = engine.execute(
            builder.document, cursor, selection,
            EditorCommand.SelectTextUnitAt(pageId, PointEMU(Emu(50), Emu(50)), TextSelectionUnit.Sentence)
        )

        assertEquals(ExecutionOutcome.TextUnitSelected(TextSelectionUnit.Sentence), result.outcome)
        assertEquals(Cursor(paragraphId, 7), result.selection.anchor)
        assertEquals(Cursor(paragraphId, 13), result.selection.focus)
        assertEquals(Cursor(paragraphId, 13), result.cursor)
    }

    // =================================================================================
    // G8 — hitTest null → 세 단위 모두 NoOp, 입력 보존
    // =================================================================================

    @Test
    fun `hitTestText null resolves to NoOp for Sentence unit with input preserved`() {
        val builder = EditorEngineFixtures.singleParagraphDocument("Hello World")
        val pageId = builder.permanentPageIds[0]
        val cursor = Cursor(builder.paragraphIds[0], 3)
        val selection = Selection.collapsed(cursor)
        stubLayoutEngine.stubTextHitResult = null

        val result = engine.execute(
            builder.document, cursor, selection,
            EditorCommand.SelectTextUnitAt(pageId, PointEMU(Emu(0), Emu(0)), TextSelectionUnit.Sentence)
        )

        assertEquals(ExecutionOutcome.NoOp(SELECT_WORD_AT_UNRESOLVABLE_REASON), result.outcome)
        assertEquals(cursor, result.cursor)
        assertEquals(selection, result.selection)
    }

    @Test
    fun `hitTestText null resolves to NoOp for Paragraph unit with input preserved`() {
        val builder = EditorEngineFixtures.singleParagraphDocument("Hello World")
        val pageId = builder.permanentPageIds[0]
        val cursor = Cursor(builder.paragraphIds[0], 3)
        val selection = Selection.collapsed(cursor)
        stubLayoutEngine.stubTextHitResult = null

        val result = engine.execute(
            builder.document, cursor, selection,
            EditorCommand.SelectTextUnitAt(pageId, PointEMU(Emu(0), Emu(0)), TextSelectionUnit.Paragraph)
        )

        assertEquals(ExecutionOutcome.NoOp(SELECT_WORD_AT_UNRESOLVABLE_REASON), result.outcome)
        assertEquals(cursor, result.cursor)
        assertEquals(selection, result.selection)
    }

    // =================================================================================
    // G9 — 글자 box 밖 → 문장 · 문단 모두 TextUnitAbsentCaretPlaced (게이트 공유, ADR-0116)
    // =================================================================================

    @Test
    fun `sentence unit off glyph box resolves to TextUnitAbsentCaretPlaced`() {
        val text = "안녕하세요. 반갑습니다! 잘 지내셨나요? 네"
        val builder = EditorEngineFixtures.singleParagraphDocument(text)
        val pageId = builder.permanentPageIds[0]
        val paragraphId = builder.paragraphIds[0]
        val cursor = Cursor(paragraphId, 8)
        val selection = Selection.collapsed(cursor)
        stubLayoutEngine.stubTextHitResult = TextHitResult(
            paragraphId = paragraphId,
            paragraphIndex = 0,
            lineIndex = 0,
            segmentIndex = 0,
            charOffset = 8
        )
        // glyph rect 를 히트 지점과 겹치지 않게 배치 — "글자 box 밖"(마지막 줄 아래) 재현.
        val glyphRect = RectEMU(left = Emu(0), top = Emu(0), right = Emu(100), bottom = Emu(100))
        stubLayoutEngine.stubSelectionBounds = listOf(SelectionFragment(pageId, listOf(glyphRect)))

        val result = engine.execute(
            builder.document, cursor, selection,
            EditorCommand.SelectTextUnitAt(pageId, PointEMU(Emu(9999), Emu(9999)), TextSelectionUnit.Sentence)
        )

        assertEquals(ExecutionOutcome.TextUnitAbsentCaretPlaced(TextSelectionUnit.Sentence), result.outcome)
        assertTrue(result.selection.isCollapsed)
    }

    @Test
    fun `paragraph unit off glyph box resolves to TextUnitAbsentCaretPlaced`() {
        val builder = EditorEngineFixtures.singleParagraphDocument("abc def")
        val pageId = builder.permanentPageIds[0]
        val paragraphId = builder.paragraphIds[0]
        val cursor = Cursor(paragraphId, 3)
        val selection = Selection.collapsed(cursor)
        stubLayoutEngine.stubTextHitResult = TextHitResult(
            paragraphId = paragraphId,
            paragraphIndex = 0,
            lineIndex = 0,
            segmentIndex = 0,
            charOffset = 3
        )
        val glyphRect = RectEMU(left = Emu(0), top = Emu(0), right = Emu(100), bottom = Emu(100))
        stubLayoutEngine.stubSelectionBounds = listOf(SelectionFragment(pageId, listOf(glyphRect)))

        val result = engine.execute(
            builder.document, cursor, selection,
            EditorCommand.SelectTextUnitAt(pageId, PointEMU(Emu(9999), Emu(9999)), TextSelectionUnit.Paragraph)
        )

        assertEquals(ExecutionOutcome.TextUnitAbsentCaretPlaced(TextSelectionUnit.Paragraph), result.outcome)
        assertTrue(result.selection.isCollapsed)
    }

    // =================================================================================
    // G8 — SelectTextUnitAt(unit = Word) == SelectWordAt 결과 동등 (위임 봉인)
    // =================================================================================

    @Test
    fun `SelectTextUnitAt with Word unit yields the same result as SelectWordAt`() {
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

        val viaWord = engine.execute(
            builder.document, cursor, selection,
            EditorCommand.SelectWordAt(pageId, PointEMU(Emu(50), Emu(50)))
        )
        val viaTextUnit = engine.execute(
            builder.document, cursor, selection,
            EditorCommand.SelectTextUnitAt(pageId, PointEMU(Emu(50), Emu(50)), TextSelectionUnit.Word)
        )

        assertEquals(viaWord.outcome, viaTextUnit.outcome)
        assertEquals(viaWord.cursor, viaTextUnit.cursor)
        assertEquals(viaWord.selection, viaTextUnit.selection)
        assertEquals(ExecutionOutcome.WordSelected, viaTextUnit.outcome)
    }
}
