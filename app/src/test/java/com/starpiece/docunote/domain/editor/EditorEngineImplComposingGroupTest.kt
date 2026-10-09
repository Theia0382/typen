package com.starpiece.docunote.domain.editor

import com.starpiece.docunote.domain.editor.fixtures.EditorEngineFixtures
import com.starpiece.docunote.domain.editor.fixtures.StubLayoutEngine
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/**
 * 단위 테스트 — [EditorEngineImpl] 의 composing group 위임 API.
 *
 * # 검증 영역
 *
 * - [EditorEngine.beginUndoGroup] → [UndoStack.beginGroup] 위임 확인.
 * - [EditorEngine.commitUndoGroup] → [UndoStack.commitGroup] 위임 확인.
 * - [EditorEngine.cancelUndoGroup] → [UndoStack.cancelGroup] 위임 확인 (snapshot 반환).
 * - [EditorEngine.isUndoGroupActive] → [UndoStack.isGroupActive] 위임 확인.
 * - composing group 라이프사이클 통합 (beginGroup → execute mutations → commitGroup → undo
 *   로 단일 entry 복원).
 * - cancelGroup 후 snapshot 반환으로 RollbackToSnapshot 가능 확인.
 * - default interface method 가 기존 테스트를 깨뜨리지 않는지는 기존 테스트 suite 통과로
 *   자동 검증됩니다.
 */
class EditorEngineImplComposingGroupTest {

    private lateinit var stubLayoutEngine: StubLayoutEngine
    private lateinit var engine: EditorEngineImpl

    @Before
    fun setUp() {
        stubLayoutEngine = StubLayoutEngine()
        engine = EditorEngineImpl(layoutEngine = stubLayoutEngine)
    }

    // =================================================================================
    // beginUndoGroup / isUndoGroupActive
    // =================================================================================

    @Test
    fun `beginUndoGroup should activate group`() {
        assertFalse("Group should be inactive initially", engine.isUndoGroupActive)
        engine.beginUndoGroup()
        assertTrue("Group should be active after beginUndoGroup", engine.isUndoGroupActive)
    }

    @Test
    fun `commitUndoGroup should deactivate group`() {
        engine.beginUndoGroup()
        assertTrue(engine.isUndoGroupActive)
        engine.commitUndoGroup()
        assertFalse("Group should be inactive after commitUndoGroup", engine.isUndoGroupActive)
    }

    // =================================================================================
    // cancelUndoGroup — snapshot 반환
    // =================================================================================

    @Test
    fun `cancelUndoGroup should return null when group is inactive`() {
        assertNull("cancelUndoGroup on inactive group should return null", engine.cancelUndoGroup())
    }

    @Test
    fun `cancelUndoGroup should return first snapshot when group was active and mutations pushed`() {
        // 1. Document 준비.
        val scenario = EditorEngineFixtures.singleParagraphDocument("hello")
        val cursor = Cursor(
            paragraphId = scenario.paragraphIds[0],
            charOffset = 5
        )
        val selection = Selection.collapsed(cursor)

        // 2. beginUndoGroup.
        engine.beginUndoGroup()
        assertTrue(engine.isUndoGroupActive)

        // 3. mutation (InsertText) — push 가 group 에 의해 첫 snapshot 만 보존.
        val result1 = engine.execute(
            document = scenario.document,
            cursor = cursor,
            selection = selection,
            command = EditorCommand.InsertText("X")
        )
        assertEquals(ExecutionOutcome.Success, result1.outcome)

        // 4. cancelUndoGroup — 첫 snapshot (mutation 직전 상태) 반환.
        val cancelledSnapshot = engine.cancelUndoGroup()
        assertNotNull("cancelUndoGroup should return snapshot after group mutation", cancelledSnapshot)
        assertFalse("Group should be inactive after cancelUndoGroup", engine.isUndoGroupActive)

        // 5. 반환된 snapshot 의 document 는 mutation 직전의 원본이어야 함.
        assertSame(
            "Cancelled snapshot's document should be the pre-mutation document",
            scenario.document,
            cancelledSnapshot!!.document
        )
    }

    // =================================================================================
    // 통합 시나리오 — beginGroup → mutations → commitGroup → undo 로 단일 entry 복원
    // =================================================================================

    @Test
    fun `composing group should merge multiple mutations into single undo entry`() {
        // 1. 초기 Document.
        val scenario = EditorEngineFixtures.singleParagraphDocument("hello")
        val initialCursor = Cursor(
            paragraphId = scenario.paragraphIds[0],
            charOffset = 5
        )
        val initialSelection = Selection.collapsed(initialCursor)

        // 2. beginUndoGroup — composing 시작.
        engine.beginUndoGroup()

        // 3. 연속 3 회 InsertText mutation.
        var currentDoc = scenario.document
        var currentCursor = initialCursor
        var currentSelection = initialSelection
        for (ch in listOf("ㅎ", "하", "한")) {
            val result = engine.execute(
                document = currentDoc,
                cursor = currentCursor,
                selection = currentSelection,
                command = EditorCommand.InsertText(ch)
            )
            assertEquals(ExecutionOutcome.Success, result.outcome)
            currentDoc = result.document
            currentCursor = result.cursor
            currentSelection = result.selection
        }

        // 4. commitUndoGroup — 3 회 mutation 이 단일 Undo entry 로 합쳐져야 함.
        engine.commitUndoGroup()
        assertFalse(engine.isUndoGroupActive)

        // 5. Undo 1 회 — 단일 entry 로 composing 시작 직전 상태로 복원.
        val undoResult = engine.undo(currentDoc, currentCursor, currentSelection)
        assertEquals(ExecutionOutcome.Success, undoResult.outcome)

        // 6. Undo 결과의 document 는 최초 원본이어야 함 (3 회 mutation 모두 되돌림).
        assertSame(
            "After undoing a committed group, document should be the original",
            scenario.document,
            undoResult.document
        )
    }

    // =================================================================================
    // default interface method 호환성
    // =================================================================================

    @Test
    fun `EditorEngine default interface methods should be no-op`() {
        // 익명 EditorEngine 구현으로 default method 가 no-op / false / null 인지 검증.
        val minimalEngine = object : EditorEngine {
            override fun execute(
                document: com.starpiece.docunote.domain.document.model.Document,
                cursor: Cursor,
                selection: Selection,
                command: EditorCommand
            ): EditorResult = throw NotImplementedError("Not used in this test")

            override fun undo(
                currentDocument: com.starpiece.docunote.domain.document.model.Document,
                currentCursor: Cursor,
                currentSelection: Selection
            ): EditorResult = throw NotImplementedError("Not used in this test")

            override fun redo(
                currentDocument: com.starpiece.docunote.domain.document.model.Document,
                currentCursor: Cursor,
                currentSelection: Selection
            ): EditorResult = throw NotImplementedError("Not used in this test")

            override fun queryCaretScreenPosition(
                document: com.starpiece.docunote.domain.document.model.Document,
                cursor: Cursor
            ) = null

            override fun querySelectionBounds(
                document: com.starpiece.docunote.domain.document.model.Document,
                selection: Selection
            ) = emptyList<com.starpiece.docunote.domain.layout.model.SelectionFragment>()

            override fun extractSelectedText(
                document: com.starpiece.docunote.domain.document.model.Document,
                selection: Selection
            ) = ""

            override fun resolveCursorAtPoint(
                document: com.starpiece.docunote.domain.document.model.Document,
                pageId: com.starpiece.docunote.domain.document.model.PageId,
                pointPageLocal: com.starpiece.docunote.domain.layout.model.PointEMU
            ) = null

            override fun rebindLayoutEngine(
                layoutEngine: com.starpiece.docunote.domain.layout.LayoutEngine
            ) = throw NotImplementedError("Not used in this test")
        }

        // default methods — no exception, expected return values.
        minimalEngine.beginUndoGroup()  // no-op
        minimalEngine.commitUndoGroup() // no-op
        assertNull(minimalEngine.cancelUndoGroup())
        assertFalse(minimalEngine.isUndoGroupActive)
    }
}
