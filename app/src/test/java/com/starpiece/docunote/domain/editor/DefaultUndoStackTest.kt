package com.starpiece.docunote.domain.editor

import com.starpiece.docunote.domain.editor.fixtures.EditorEngineFixtures
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/**
 * DOCUNOTE-155 Stage 8 단위 테스트 — [DefaultUndoStack] 의 LIFO 동작 검증.
 *
 * # 검증 영역
 *
 * - **push** : undoStack 에 push + redoStack 자동 비움 (분기 stack 정책 — Redo branch 0).
 * - **undo** : undoStack 에서 pop + redoStack 으로 push (rollback 대상 snapshot 반환).
 * - **redo** : redoStack 에서 pop + undoStack 으로 push (forward 대상 snapshot 반환).
 * - **clear** : undoStack + redoStack 모두 비움.
 * - **canUndo / canRedo** : stack 의 비어 있음 여부 직접 반영.
 * - **LIFO order** : push A → push B → undo = B → undo = A 순서 검증.
 *
 * # 검증 영역 외 (debounce buffering 후속 보강 영역)
 *
 * D7 = B 의 단순 LIFO stack 정책으로 매 push 가 별도 entry 가 됨. 연속 [EditorCommand.InsertText] /
 * [EditorCommand.DeleteBackward] 명령을 단일 Undo entry 로 묶는 debounce buffering 은 향후
 * 보강 영역 — 본 단위 테스트는 buffering window 검증 영역 0.
 */
class DefaultUndoStackTest {

    private lateinit var stack: DefaultUndoStack

    /**
     * ESC-1 옵션 B 시그니처 cascade 영역 — `stack.undo(currentSnapshot)` / `stack.redo(currentSnapshot)`
     * 의 currentSnapshot 인자에 전달할 dummy. 본 단위 테스트는 [DefaultUndoStack] 의 LIFO pop /
     * canUndo / canRedo / identity 동작만 검증하므로 currentSnapshot 의 내용은 stack 결과에 영향
     * 0 — Stage 3 cascade 영역 (test 본질 영역 변경 X, 시그니처 cascade 만). ESC-1 옵션 B 의미
     * 검증 (Undo↔Redo round-trip 항등성) 은 Stage 6 영역.
     */
    private lateinit var dummySnapshot: DocumentSnapshot

    @Before
    fun setUp() {
        stack = DefaultUndoStack()
        dummySnapshot = makeSnapshot("dummy current state")
    }

    /**
     * 임의의 [DocumentSnapshot] 생성 helper — fixture 의 [EditorEngineFixtures.singleParagraphDocument]
     * 로 단순 Document 를 만들어 cursor / selection 도 단순 collapse 상태로 보유.
     */
    private fun makeSnapshot(text: String): DocumentSnapshot {
        val scenario = EditorEngineFixtures.singleParagraphDocument(text)
        val cursor = Cursor(
            pageId = scenario.permanentPageIds[0],
            paragraphId = scenario.paragraphIds[0],
            charOffset = 0
        )
        return DocumentSnapshot(
            document = scenario.document,
            cursor = cursor,
            selection = Selection.collapsed(cursor)
        )
    }

    // =================================================================================
    // canUndo / canRedo — 초기 상태
    // =================================================================================

    @Test
    fun `initial stack should have canUndo false and canRedo false`() {
        assertFalse("UndoStack should be empty initially", stack.canUndo)
        assertFalse("RedoStack should be empty initially", stack.canRedo)
    }

    // =================================================================================
    // push — undoStack 에 push + redoStack 자동 비움
    // =================================================================================

    @Test
    fun `push should make canUndo true and canRedo false`() {
        val snapshot = makeSnapshot("snapshot A")

        stack.push(snapshot)

        assertTrue("canUndo should be true after push", stack.canUndo)
        assertFalse("canRedo should be false after push", stack.canRedo)
    }

    @Test
    fun `push after undo should clear redoStack (branch policy)`() {
        // 시나리오: push A → undo → push B 시 redoStack 자동 비움.
        val snapshotA = makeSnapshot("A")
        val snapshotB = makeSnapshot("B")

        stack.push(snapshotA)
        stack.undo(dummySnapshot) // A 가 redoStack 으로 이동.
        assertTrue("canRedo should be true after undo", stack.canRedo)

        stack.push(snapshotB) // 분기 stack 정책 — RedoStack 자동 비움.

        assertTrue("canUndo should be true after second push", stack.canUndo)
        assertFalse("canRedo should be false after push (branch policy)", stack.canRedo)
    }

    // =================================================================================
    // undo — undoStack 에서 pop + redoStack 으로 push
    // =================================================================================

    @Test
    fun `undo should pop top snapshot and move to redoStack`() {
        val snapshot = makeSnapshot("A")
        stack.push(snapshot)

        val popped = stack.undo(dummySnapshot)

        assertSame("undo should return pushed snapshot", snapshot, popped)
        assertFalse("canUndo should be false after popping single entry", stack.canUndo)
        assertTrue("canRedo should be true after undo", stack.canRedo)
    }

    @Test
    fun `undo on empty stack should return null`() {
        val popped = stack.undo(dummySnapshot)

        assertNull("undo on empty stack should return null", popped)
        assertFalse("canUndo should remain false", stack.canUndo)
        assertFalse("canRedo should remain false", stack.canRedo)
    }

    // =================================================================================
    // redo — redoStack 에서 pop + undoStack 으로 push
    // =================================================================================

    @Test
    fun `redo after undo should restore snapshot to undoStack`() {
        val snapshot = makeSnapshot("A")
        stack.push(snapshot)
        stack.undo(dummySnapshot)

        val redone = stack.redo(dummySnapshot)

        assertSame("redo should return undone snapshot", snapshot, redone)
        assertTrue("canUndo should be true after redo", stack.canUndo)
        assertFalse("canRedo should be false after popping single entry", stack.canRedo)
    }

    @Test
    fun `redo on empty redoStack should return null`() {
        val snapshot = makeSnapshot("A")
        stack.push(snapshot)
        // push 직후 — redoStack 은 비어 있음 (분기 stack 정책).

        val redone = stack.redo(dummySnapshot)

        assertNull("redo on empty redoStack should return null", redone)
        assertTrue("canUndo should remain true (push 1 회 + redo 0 회)", stack.canUndo)
    }

    // =================================================================================
    // clear — undoStack + redoStack 모두 비움
    // =================================================================================

    @Test
    fun `clear should empty both undoStack and redoStack`() {
        // 시나리오: push 2 개 + undo 1 개 → undoStack 1 개 + redoStack 1 개 → clear.
        val snapshotA = makeSnapshot("A")
        val snapshotB = makeSnapshot("B")
        stack.push(snapshotA)
        stack.push(snapshotB)
        stack.undo(dummySnapshot) // B 가 redoStack 으로 이동.
        assertTrue(stack.canUndo)
        assertTrue(stack.canRedo)

        stack.clear()

        assertFalse("canUndo should be false after clear", stack.canUndo)
        assertFalse("canRedo should be false after clear", stack.canRedo)
        assertNull("undo on cleared stack should return null", stack.undo(dummySnapshot))
        assertNull("redo on cleared stack should return null", stack.redo(dummySnapshot))
    }

    // =================================================================================
    // LIFO order — push A → push B → undo = B → undo = A
    // =================================================================================

    @Test
    fun `multiple pushes should be popped in LIFO order`() {
        val snapshotA = makeSnapshot("A")
        val snapshotB = makeSnapshot("B")
        val snapshotC = makeSnapshot("C")

        stack.push(snapshotA)
        stack.push(snapshotB)
        stack.push(snapshotC)

        // LIFO order: C → B → A.
        assertSame("First undo should return last pushed (C)", snapshotC, stack.undo(dummySnapshot))
        assertSame("Second undo should return middle pushed (B)", snapshotB, stack.undo(dummySnapshot))
        assertSame("Third undo should return first pushed (A)", snapshotA, stack.undo(dummySnapshot))
        assertNull("Fourth undo on empty stack should return null", stack.undo(dummySnapshot))
    }

    @Test
    fun `redo should also follow LIFO order (mirror of undo)`() {
        // 시나리오: push A → push B → undo (B) → undo (A) → redo (A) → redo (B).
        val snapshotA = makeSnapshot("A")
        val snapshotB = makeSnapshot("B")

        stack.push(snapshotA)
        stack.push(snapshotB)
        assertSame(snapshotB, stack.undo(dummySnapshot))
        assertSame(snapshotA, stack.undo(dummySnapshot))

        // redoStack 의 top 은 A (마지막에 redo 로 이동) → 그 다음이 B.
        assertSame("First redo should return A (most recent undo target)", snapshotA, stack.redo(dummySnapshot))
        assertSame("Second redo should return B", snapshotB, stack.redo(dummySnapshot))
        assertNull("Third redo on empty redoStack should return null", stack.redo(dummySnapshot))
    }
}
