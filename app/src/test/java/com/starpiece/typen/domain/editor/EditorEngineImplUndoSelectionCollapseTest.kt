package com.starpiece.typen.domain.editor

import com.starpiece.typen.domain.editor.fixtures.EditorEngineFixtures
import com.starpiece.typen.domain.editor.fixtures.StubLayoutEngine
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import com.starpiece.typen.document.layout.domain.DefaultElementPageTranslation

/**
 * 단위 테스트 — [com.starpiece.typen.domain.editor.engine.UndoHistory.undo] / [com.starpiece.typen.domain.editor.engine.UndoHistory.redo] 가 복원하는 selection 이
 * 항상 collapsed 임을 검증한다.
 *
 * # 배경
 *
 * undo/redo 로 non-collapsed selection 이 복원되면, Long-press 로 세운 텍스트 선택·context
 * 메뉴가 "되돌리기 한 번"만으로 재표출되는 것처럼 보인다 — 사용자가 의도하지 않은 선택 상태의
 * 부활이다. [com.starpiece.typen.domain.editor.engine.UndoHistory.undo] / [com.starpiece.typen.domain.editor.engine.UndoHistory.redo] 는 snapshot 의 cursor 는 그대로
 * 복원하되, selection 은 그 cursor 에서 [Selection.collapsed] 로 접어 반환한다 — UndoStack /
 * RedoStack 이 비어 있는 [ExecutionOutcome.NoOp] 갈래는 이 규칙의 적용 대상이 아니며 입력
 * selection 을 그대로 보존한다(G-UNDO5).
 *
 * 본 클래스는 `EditorViewModelTextSelectionTest` 의 옛 G9("undo 가 non-collapsed selection 을
 * 복원하면 메뉴가 재표출된다")를 대체한다 — G9 는 stub 이 `execute(any(), any(), any(), any())`
 * 로 결과를 고정해 도메인의 실 undo/redo 규칙에 도달하지 못했다(stub 이 결과를 정해 도메인
 * 규칙을 관측할 수 없음). 본 클래스는 실 [EditorEngineImpl] + 실 [DefaultUndoStack] 으로 그
 * 규칙 자체를 직접 관측한다.
 */
class EditorEngineImplUndoSelectionCollapseTest {

    private lateinit var stubLayoutEngine: StubLayoutEngine
    private lateinit var undoStack: DefaultUndoStack
    private lateinit var engine: EditorEngineImpl

    @Before
    fun setUp() {
        stubLayoutEngine = StubLayoutEngine()
        // debounce 비활성화 (bufferWindowMs = 0) — 매 mutation 마다 별도 UndoStack entry 를 push.
        undoStack = DefaultUndoStack(bufferWindowMs = 0L)
        engine = EditorEngineImpl(layoutEngine = stubLayoutEngine, undoStack = undoStack, pageTranslation = DefaultElementPageTranslation())
    }

    @Test
    fun `G-UNDO3 undo after ApplyTextFormat over a non-collapsed range collapses selection at cursor`() {
        val builder = EditorEngineFixtures.singleParagraphDocument("Hello")
        val rangeStart = EditorEngineFixtures.cursorAt(builder, paragraphIndex = 0, charOffset = 0)
        val cursor = EditorEngineFixtures.cursorAt(builder, paragraphIndex = 0, charOffset = 5)
        val rangeSelection = Selection(anchor = rangeStart, focus = cursor)
        val beforeBoldDocument = builder.document
        assertTrue("시나리오 전제 — bold 적용 대상 selection 은 non-collapsed", !rangeSelection.isCollapsed)

        val afterBold = engine.execute(
            document = beforeBoldDocument,
            cursor = cursor,
            selection = rangeSelection,
            command = EditorCommand.ApplyTextFormat(TextFormatPatch(bold = true))
        )
        assertEquals(ExecutionOutcome.Success, afterBold.outcome)

        val afterUndo = engine.execute(
            document = afterBold.document,
            cursor = afterBold.cursor,
            selection = afterBold.selection,
            command = EditorCommand.Undo
        )

        assertEquals(ExecutionOutcome.Success, afterUndo.outcome)
        assertSame(
            "Undo 는 bold 적용 직전 document 인스턴스로 되돌린다",
            beforeBoldDocument,
            afterUndo.document
        )
        assertEquals(cursor, afterUndo.cursor)
        assertEquals(
            "Undo 가 복원한 selection 은 그 cursor 에서 collapsed 여야 한다",
            Selection.collapsed(cursor),
            afterUndo.selection
        )
        assertTrue(afterUndo.selection.isCollapsed)
        assertEquals("collapsed selection 의 anchor 는 cursor 와 같아야 한다", cursor, afterUndo.selection.anchor)
        assertEquals("collapsed selection 의 focus 는 cursor 와 같아야 한다", cursor, afterUndo.selection.focus)
    }

    @Test
    fun `G-UNDO4 redo after that undo also collapses selection at cursor`() {
        val builder = EditorEngineFixtures.singleParagraphDocument("Hello")
        val rangeStart = EditorEngineFixtures.cursorAt(builder, paragraphIndex = 0, charOffset = 0)
        val cursor = EditorEngineFixtures.cursorAt(builder, paragraphIndex = 0, charOffset = 5)
        val rangeSelection = Selection(anchor = rangeStart, focus = cursor)
        val beforeBoldDocument = builder.document

        val afterBold = engine.execute(
            document = beforeBoldDocument,
            cursor = cursor,
            selection = rangeSelection,
            command = EditorCommand.ApplyTextFormat(TextFormatPatch(bold = true))
        )
        val afterBoldDocument = afterBold.document

        val afterUndo = engine.execute(
            document = afterBold.document,
            cursor = afterBold.cursor,
            selection = afterBold.selection,
            command = EditorCommand.Undo
        )

        val afterRedo = engine.execute(
            document = afterUndo.document,
            cursor = afterUndo.cursor,
            selection = afterUndo.selection,
            command = EditorCommand.Redo
        )

        assertEquals(ExecutionOutcome.Success, afterRedo.outcome)
        assertSame(
            "Redo 는 bold 적용 직후 document 인스턴스로 forward 한다",
            afterBoldDocument,
            afterRedo.document
        )
        assertEquals(cursor, afterRedo.cursor)
        assertEquals(
            "Redo 가 복원한 selection 도 그 cursor 에서 collapsed 여야 한다",
            Selection.collapsed(cursor),
            afterRedo.selection
        )
        assertTrue(afterRedo.selection.isCollapsed)
        assertEquals("collapsed selection 의 anchor 는 cursor 와 같아야 한다", cursor, afterRedo.selection.anchor)
        assertEquals("collapsed selection 의 focus 는 cursor 와 같아야 한다", cursor, afterRedo.selection.focus)
    }

    @Test
    fun `G-UNDO5 undo with an empty UndoStack is NoOp and leaves a non-collapsed selection untouched`() {
        val builder = EditorEngineFixtures.singleParagraphDocument("Hello")
        val rangeStart = EditorEngineFixtures.cursorAt(builder, paragraphIndex = 0, charOffset = 0)
        val cursor = EditorEngineFixtures.cursorAt(builder, paragraphIndex = 0, charOffset = 5)
        val rangeSelection = Selection(anchor = rangeStart, focus = cursor)
        val document = builder.document

        val result = engine.execute(
            document = document,
            cursor = cursor,
            selection = rangeSelection,
            command = EditorCommand.Undo
        )

        assertEquals(ExecutionOutcome.NoOp("UndoStack empty"), result.outcome)
        assertSame(document, result.document)
        assertEquals(cursor, result.cursor)
        assertEquals(
            "빈 UndoStack 의 NoOp 갈래는 D21=A collapse 규칙이 번지지 않아 non-collapsed selection " +
                "을 그대로 보존한다",
            rangeSelection,
            result.selection
        )
    }
}
