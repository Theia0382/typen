package com.starpiece.docunote.domain.editor

import com.starpiece.docunote.domain.editor.fixtures.EditorEngineFixtures
import com.starpiece.docunote.domain.editor.fixtures.StubLayoutEngine
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/**
 * DOCUNOTE-155 Stage 7 단위 테스트 — EditorEngineImpl 의 §11.4 RollbackToSnapshot 본문.
 *
 * # 검증 영역
 *
 * - **§11.4 RollbackToSnapshot** — IME composing cancel path 의 단일 진입점.
 *   - 명시 [DocumentSnapshot] 의 document / cursor / selection 을 그대로 복원.
 *   - [com.starpiece.docunote.domain.layout.LayoutEngine.layoutDocument] 호출 1 회 (전체 재계산).
 *   - [ExecutionOutcome.Success] outcome 반환.
 *   - UndoStack / RedoStack 변동 0 (UDQ-7 = B) — 본 단위 테스트 영역에서는 outcome / 결과
 *     인스턴스 검증으로 한정. UndoStack 자체 변동 검증은 Stage 8 통합 테스트 영역.
 *   - [com.starpiece.docunote.domain.layout.LayoutEngine.applyTextFlowChange] 호출 0 회
 *     (incremental cascading 이 아니라 layoutDocument 전체 재계산).
 */
class EditorEngineImplRollbackTest {

    private lateinit var stubLayoutEngine: StubLayoutEngine
    private lateinit var engine: EditorEngineImpl

    @Before
    fun setUp() {
        stubLayoutEngine = StubLayoutEngine()
        engine = EditorEngineImpl(layoutEngine = stubLayoutEngine)
    }

    // =================================================================================
    // §11.4 — RollbackToSnapshot 의 모델 / cursor / selection 복원
    // =================================================================================

    @Test
    fun `RollbackToSnapshot should restore document from snapshot`() {
        // 시나리오: 현재 Document A 가 모델에 반영된 상태에서 사용자가 composing 을 취소.
        // 보존된 snapshot 의 Document B 로 복원해야 함.
        val currentScenario = EditorEngineFixtures.singleParagraphDocument("current text")
        val snapshotScenario = EditorEngineFixtures.singleParagraphDocument("snapshot text")

        val snapshotCursor = Cursor(
            pageId = snapshotScenario.permanentPageIds[0],
            paragraphId = snapshotScenario.paragraphIds[0],
            charOffset = 0
        )
        val snapshotSelection = Selection.collapsed(snapshotCursor)
        val snapshot = DocumentSnapshot(
            document = snapshotScenario.document,
            cursor = snapshotCursor,
            selection = snapshotSelection
        )

        val currentCursor = Cursor(
            pageId = currentScenario.permanentPageIds[0],
            paragraphId = currentScenario.paragraphIds[0],
            charOffset = 5
        )

        val result = engine.execute(
            document = currentScenario.document,
            cursor = currentCursor,
            selection = Selection.collapsed(currentCursor),
            command = EditorCommand.RollbackToSnapshot(snapshot)
        )

        // 모델은 snapshot 의 Document 로 복원 — referential equality (StubLayoutEngine.layoutDocument
        // 는 입력을 그대로 반환).
        assertSame(snapshot.document, result.document)
    }

    @Test
    fun `RollbackToSnapshot should restore cursor from snapshot`() {
        val scenario = EditorEngineFixtures.singleParagraphDocument("hello world")
        val snapshotCursor = Cursor(
            pageId = scenario.permanentPageIds[0],
            paragraphId = scenario.paragraphIds[0],
            charOffset = 3
        )
        val snapshot = DocumentSnapshot(
            document = scenario.document,
            cursor = snapshotCursor,
            selection = Selection.collapsed(snapshotCursor)
        )

        // 현재 cursor 는 snapshot 과 다른 위치.
        val currentCursor = Cursor(
            pageId = scenario.permanentPageIds[0],
            paragraphId = scenario.paragraphIds[0],
            charOffset = 8
        )

        val result = engine.execute(
            document = scenario.document,
            cursor = currentCursor,
            selection = Selection.collapsed(currentCursor),
            command = EditorCommand.RollbackToSnapshot(snapshot)
        )

        assertEquals(snapshotCursor, result.cursor)
    }

    @Test
    fun `RollbackToSnapshot should restore selection from snapshot`() {
        val scenario = EditorEngineFixtures.singleParagraphDocument("hello world")
        val snapshotAnchor = Cursor(
            pageId = scenario.permanentPageIds[0],
            paragraphId = scenario.paragraphIds[0],
            charOffset = 1
        )
        val snapshotFocus = Cursor(
            pageId = scenario.permanentPageIds[0],
            paragraphId = scenario.paragraphIds[0],
            charOffset = 5
        )
        val snapshotSelection = Selection(anchor = snapshotAnchor, focus = snapshotFocus)
        val snapshot = DocumentSnapshot(
            document = scenario.document,
            cursor = snapshotFocus,
            selection = snapshotSelection
        )

        // 현재 selection 은 collapsed 상태 (snapshot 과 다름).
        val currentCursor = Cursor(
            pageId = scenario.permanentPageIds[0],
            paragraphId = scenario.paragraphIds[0],
            charOffset = 0
        )

        val result = engine.execute(
            document = scenario.document,
            cursor = currentCursor,
            selection = Selection.collapsed(currentCursor),
            command = EditorCommand.RollbackToSnapshot(snapshot)
        )

        assertEquals(snapshotSelection, result.selection)
        // selection 이 collapsed 가 아닌 range 인 케이스도 복원되는지 확인.
        assertTrue("Restored selection should not be collapsed", !result.selection.isCollapsed)
    }

    @Test
    fun `RollbackToSnapshot should call layoutDocument exactly once for full recalculation`() {
        val scenario = EditorEngineFixtures.singleParagraphDocument("text")
        val cursor = Cursor(
            pageId = scenario.permanentPageIds[0],
            paragraphId = scenario.paragraphIds[0],
            charOffset = 0
        )
        val snapshot = DocumentSnapshot(
            document = scenario.document,
            cursor = cursor,
            selection = Selection.collapsed(cursor)
        )

        engine.execute(
            document = scenario.document,
            cursor = cursor,
            selection = Selection.collapsed(cursor),
            command = EditorCommand.RollbackToSnapshot(snapshot)
        )

        // layoutDocument 는 1 회 호출되어야 함 (전체 재계산 위임).
        assertEquals(1, stubLayoutEngine.layoutDocumentCalls.size)
        // 호출 인자는 snapshot 의 Document 인스턴스 (referential equality).
        assertSame(snapshot.document, stubLayoutEngine.layoutDocumentCalls[0])
    }

    @Test
    fun `RollbackToSnapshot should not call applyTextFlowChange (incremental cascading)`() {
        val scenario = EditorEngineFixtures.singleParagraphDocument("text")
        val cursor = Cursor(
            pageId = scenario.permanentPageIds[0],
            paragraphId = scenario.paragraphIds[0],
            charOffset = 0
        )
        val snapshot = DocumentSnapshot(
            document = scenario.document,
            cursor = cursor,
            selection = Selection.collapsed(cursor)
        )

        engine.execute(
            document = scenario.document,
            cursor = cursor,
            selection = Selection.collapsed(cursor),
            command = EditorCommand.RollbackToSnapshot(snapshot)
        )

        // composing 단순화 정책 (UDQ-8 = B) 으로 매 갱신마다 매 InsertText / DeleteBackward 가
        // dispatch 되므로 incremental cascading 만으로는 임의 시점으로의 jump rollback 결과를
        // 표현할 수 없음 — applyTextFlowChange 호출 0 회.
        assertEquals(0, stubLayoutEngine.applyTextFlowChangeCalls.size)
    }

    @Test
    fun `RollbackToSnapshot should return Success outcome`() {
        val scenario = EditorEngineFixtures.singleParagraphDocument("text")
        val cursor = Cursor(
            pageId = scenario.permanentPageIds[0],
            paragraphId = scenario.paragraphIds[0],
            charOffset = 0
        )
        val snapshot = DocumentSnapshot(
            document = scenario.document,
            cursor = cursor,
            selection = Selection.collapsed(cursor)
        )

        val result = engine.execute(
            document = scenario.document,
            cursor = cursor,
            selection = Selection.collapsed(cursor),
            command = EditorCommand.RollbackToSnapshot(snapshot)
        )

        assertEquals(ExecutionOutcome.Success, result.outcome)
    }

    @Test
    fun `RollbackToSnapshot should ignore current document and use snapshot document only`() {
        // 시나리오: 현재 Document 와 snapshot Document 가 명백히 다른 인스턴스 — 결과는
        // snapshot Document 만 반영해야 함 (현재 Document 는 무시).
        val currentScenario = EditorEngineFixtures.singlePagePhraseDocument(
            paragraphTexts = listOf("para1", "para2", "para3")
        )
        val snapshotScenario = EditorEngineFixtures.singleParagraphDocument("snapshot only")

        val snapshotCursor = Cursor(
            pageId = snapshotScenario.permanentPageIds[0],
            paragraphId = snapshotScenario.paragraphIds[0],
            charOffset = 0
        )
        val snapshot = DocumentSnapshot(
            document = snapshotScenario.document,
            cursor = snapshotCursor,
            selection = Selection.collapsed(snapshotCursor)
        )

        val currentCursor = Cursor(
            pageId = currentScenario.permanentPageIds[0],
            paragraphId = currentScenario.paragraphIds[1],
            charOffset = 2
        )

        val result = engine.execute(
            document = currentScenario.document,
            cursor = currentCursor,
            selection = Selection.collapsed(currentCursor),
            command = EditorCommand.RollbackToSnapshot(snapshot)
        )

        // 결과 Document 는 snapshot 의 단일 paragraph Document — 현재의 3 paragraph Document 와
        // 다름.
        assertSame(snapshot.document, result.document)
        assertEquals(1, result.document.pages.size)
        // cursor 도 snapshot 의 cursor 와 동일 (현재 cursor 의 paragraphIds[1] 이 아님).
        assertEquals(snapshot.cursor, result.cursor)
    }
}
