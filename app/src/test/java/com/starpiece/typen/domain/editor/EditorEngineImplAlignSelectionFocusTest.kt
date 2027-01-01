package com.starpiece.typen.domain.editor

import com.starpiece.typen.document.CursorAffinity
import com.starpiece.typen.domain.editor.fixtures.EditorEngineFixtures
import com.starpiece.typen.domain.editor.fixtures.StubLayoutEngine
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Before
import org.junit.Test
import com.starpiece.typen.document.layout.domain.DefaultElementPageTranslation

/**
 * 단위 테스트 — [EditorCommand.AlignSelectionFocus] 의 `EditorEngineImpl` 실행부.
 *
 * # 검증 영역
 *
 * - [SelectionEdge] 가 가리키는 Document 순서 끝이 이미 focus 가 아니면 anchor / focus 를
 *   맞바꾸고 cursor 를 새 focus 로 갱신 — `Cursor` 인스턴스(affinity 포함)를 그대로 교환한다.
 * - 이미 그 끝이 focus 이면(정렬된 입력, 교차 입력 모두) [ExecutionOutcome.NoOp] + 무변동.
 * - collapsed selection 은 [ExecutionOutcome.NoOp] + 무변동.
 * - cross-paragraph selection 도 같은 규칙으로 정렬·교환된다.
 */
class EditorEngineImplAlignSelectionFocusTest {

    private lateinit var stubLayoutEngine: StubLayoutEngine
    private lateinit var undoStack: DefaultUndoStack
    private lateinit var engine: EditorEngineImpl

    @Before
    fun setUp() {
        stubLayoutEngine = StubLayoutEngine()
        undoStack = DefaultUndoStack()
        engine = EditorEngineImpl(layoutEngine = stubLayoutEngine, undoStack = undoStack, pageTranslation = DefaultElementPageTranslation())
    }

    @Test
    fun `Start edge on ordered selection swaps anchor and focus`() {
        val builder = EditorEngineFixtures.singleParagraphDocument("Hello World")
        val paragraphId = builder.paragraphIds[0]
        val anchor = Cursor(paragraphId, 2, CursorAffinity.Downstream)
        val focus = Cursor(paragraphId, 5, CursorAffinity.Upstream)
        val selection = Selection(anchor = anchor, focus = focus)

        val result = engine.execute(
            builder.document, focus, selection,
            EditorCommand.AlignSelectionFocus(SelectionEdge.Start)
        )

        assertEquals(Cursor(paragraphId, 5, CursorAffinity.Upstream), result.selection.anchor)
        assertEquals(Cursor(paragraphId, 2, CursorAffinity.Downstream), result.selection.focus)
        assertEquals(Cursor(paragraphId, 2, CursorAffinity.Downstream), result.cursor)
        assertEquals(ExecutionOutcome.Success, result.outcome)
        assertSame(builder.document, result.document)
    }

    @Test
    fun `End edge already at focus is NoOp with input preserved`() {
        val builder = EditorEngineFixtures.singleParagraphDocument("Hello World")
        val paragraphId = builder.paragraphIds[0]
        val anchor = Cursor(paragraphId, 2, CursorAffinity.Downstream)
        val focus = Cursor(paragraphId, 5, CursorAffinity.Upstream)
        val selection = Selection(anchor = anchor, focus = focus)

        val result = engine.execute(
            builder.document, focus, selection,
            EditorCommand.AlignSelectionFocus(SelectionEdge.End)
        )

        assertEquals(ExecutionOutcome.NoOp("AlignSelectionFocus already focus"), result.outcome)
        assertSame(builder.document, result.document)
        assertEquals(focus, result.cursor)
        assertEquals(selection, result.selection)
    }

    @Test
    fun `crossed anchor and focus with Start edge is NoOp because focus is already the start`() {
        val builder = EditorEngineFixtures.singleParagraphDocument("Hello World")
        val paragraphId = builder.paragraphIds[0]
        // anchor(5) 가 focus(2) 보다 뒤 — 드래그를 거꾸로 한 크로스 입력. focus 가 이미
        // Document 순서 시작점이다.
        val anchor = Cursor(paragraphId, 5)
        val focus = Cursor(paragraphId, 2)
        val selection = Selection(anchor = anchor, focus = focus)

        val result = engine.execute(
            builder.document, focus, selection,
            EditorCommand.AlignSelectionFocus(SelectionEdge.Start)
        )

        assertEquals(ExecutionOutcome.NoOp("AlignSelectionFocus already focus"), result.outcome)
        assertSame(builder.document, result.document)
        assertEquals(selection, result.selection)
    }

    @Test
    fun `collapsed selection is NoOp`() {
        val builder = EditorEngineFixtures.singleParagraphDocument("Hello World")
        val cursor = Cursor(builder.paragraphIds[0], 3)
        val selection = Selection.collapsed(cursor)

        val result = engine.execute(
            builder.document, cursor, selection,
            EditorCommand.AlignSelectionFocus(SelectionEdge.Start)
        )

        assertEquals(ExecutionOutcome.NoOp("AlignSelectionFocus selection collapsed"), result.outcome)
        assertSame(builder.document, result.document)
        assertEquals(cursor, result.cursor)
        assertEquals(selection, result.selection)
    }

    @Test
    fun `cross-paragraph selection with Start edge swaps anchor and focus`() {
        val builder = EditorEngineFixtures.singlePagePhraseDocument(
            paragraphTexts = listOf("Hello", "World")
        )
        val firstParagraphId = builder.paragraphIds[0]
        val secondParagraphId = builder.paragraphIds[1]
        val anchor = Cursor(firstParagraphId, 1)
        val focus = Cursor(secondParagraphId, 3)
        val selection = Selection(anchor = anchor, focus = focus)

        val result = engine.execute(
            builder.document, focus, selection,
            EditorCommand.AlignSelectionFocus(SelectionEdge.Start)
        )

        assertEquals(Cursor(secondParagraphId, 3), result.selection.anchor)
        assertEquals(Cursor(firstParagraphId, 1), result.selection.focus)
        assertEquals(Cursor(firstParagraphId, 1), result.cursor)
        assertEquals(ExecutionOutcome.Success, result.outcome)
        assertSame(builder.document, result.document)
    }
}
