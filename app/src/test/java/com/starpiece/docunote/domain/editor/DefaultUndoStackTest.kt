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
     * ESC-1 옵션 B (Editor spec v0.6 §10.3) — `stack.undo(currentSnapshot)` /
     * `stack.redo(currentSnapshot)` 의 currentSnapshot 인자에 전달할 dummy. 호출 결과
     * (반환 snapshot / canUndo / canRedo) 가 currentSnapshot 의 내용과 무관한 testcase 영역
     * 에서 사용 — currentSnapshot 의 영향 자체를 검증하는 testcase (예: redo-after-undo,
     * LIFO mirror) 는 별도 의미 있는 snapshot 을 전달.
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
    fun `redo after undo should pop redoStack top (= currentSnapshot from undo)`() {
        // ESC-1 옵션 B (Editor spec v0.6 §10.3) — undo(currentSnapshot) 는 currentSnapshot 을
        // redoStack 으로 push (종전 path: backward target 자체를 push → Redo round-trip 결함).
        // 따라서 redo() 의 반환값은 직전 undo() 에 주입된 currentSnapshot (= mutation 직후
        // state) — 종전 test 의 "redo 는 undone snapshot 반환" 기대와 의미 변경.
        val snapshot = makeSnapshot("A")
        val currentAtUndo = makeSnapshot("current-at-undo")
        stack.push(snapshot)
        stack.undo(currentAtUndo) // currentAtUndo 가 redoStack 으로 이동.

        val redone = stack.redo(dummySnapshot)

        assertSame(
            "redo should return currentSnapshot injected at prior undo (v0.6 옵션 B)",
            currentAtUndo,
            redone
        )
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
        // ESC-1 옵션 B (Editor spec v0.6 §10.3) — undo(currentSnapshot) 는 currentSnapshot
        // (= 호출 시점의 mutation 직후 state) 을 redoStack 으로 push. 본 test 는 옵션 B
        // semantics 정합 후 redoStack 의 LIFO 순서를 검증.
        //
        // 시나리오: push A → push B → undo(C_b) → undo(C_a) → redo → redo.
        //  - undo (B) — undoStack pop = B, redoStack push C_b.       redoStack = [C_b]
        //  - undo (A) — undoStack pop = A, redoStack push C_a.       redoStack = [C_b, C_a(top)]
        //  - redo     — redoStack pop = C_a (LIFO top).               redoStack = [C_b]
        //  - redo     — redoStack pop = C_b.                          redoStack = []
        val snapshotA = makeSnapshot("A")
        val snapshotB = makeSnapshot("B")
        val currentAtUndoB = makeSnapshot("current-when-B-undone") // undo B 시 redoStack 으로 push
        val currentAtUndoA = makeSnapshot("current-when-A-undone") // undo A 시 redoStack 으로 push

        stack.push(snapshotA)
        stack.push(snapshotB)
        assertSame(snapshotB, stack.undo(currentAtUndoB))
        assertSame(snapshotA, stack.undo(currentAtUndoA))

        // redoStack LIFO: 마지막에 push 된 currentAtUndoA 가 top.
        assertSame(
            "First redo should return last pushed to redoStack (= currentAtUndoA)",
            currentAtUndoA,
            stack.redo(dummySnapshot)
        )
        assertSame(
            "Second redo should return next in redoStack (= currentAtUndoB)",
            currentAtUndoB,
            stack.redo(dummySnapshot)
        )
        assertNull("Third redo on empty redoStack should return null", stack.redo(dummySnapshot))
    }
}
