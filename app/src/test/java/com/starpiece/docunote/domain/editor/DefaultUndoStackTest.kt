package com.starpiece.docunote.domain.editor

import com.starpiece.docunote.domain.editor.fixtures.EditorEngineFixtures
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/**
 * 단위 테스트 — [DefaultUndoStack] 의 LIFO 동작 + composing group + debounce buffering 검증.
 *
 * # 검증 영역
 *
 * - **push** : undoStack 에 push + redoStack 자동 비움 (분기 stack 정책).
 * - **undo** : undoStack 에서 pop + redoStack 으로 push (rollback 대상 snapshot 반환).
 * - **redo** : redoStack 에서 pop + undoStack 으로 push (forward 대상 snapshot 반환).
 * - **clear** : undoStack + redoStack + group + debounce 상태 모두 비움.
 * - **canUndo / canRedo** : stack 의 비어 있음 여부 직접 반영.
 * - **LIFO order** : push A → push B → undo = B → undo = A 순서 검증.
 * - **group** : beginGroup / commitGroup / cancelGroup / 자동 commit / 이중 beginGroup.
 * - **debounce** : time-based buffer window 내 연속 push skip + non-bufferable 중단.
 * - **T46** : `push` 의 `chainable` 축(barrier-after) — 흡수 허용 / 차단 / 기본값 등가 /
 *   skip 갈래의 부기 보존 / `commitGroup` 의 barrier-after 확정이 group 을 관통하지 않음.
 */
class DefaultUndoStackTest {

    /**
     * 테스트에서 시간을 제어하기 위한 mutable time provider.
     */
    private var currentTimeMs: Long = 0L

    /**
     * debounce buffer window = 800ms (CursorPolicy.insertBufferWindowMs default 정합).
     */
    private val bufferWindowMs = 800L

    private lateinit var stack: DefaultUndoStack

    /**
     * 외부 state 주입 (Editor spec §10.3) — `stack.undo(currentSnapshot)` / `stack.redo(currentSnapshot)` 의
     * currentSnapshot 인자에 전달할 dummy.
     */
    private lateinit var dummySnapshot: DocumentSnapshot

    @Before
    fun setUp() {
        currentTimeMs = 0L
        stack = DefaultUndoStack(
            bufferWindowMs = bufferWindowMs,
            timeProvider = { currentTimeMs }
        )
        dummySnapshot = makeSnapshot("dummy current state")
    }

    /**
     * 임의의 [DocumentSnapshot] 생성 helper — fixture 의 [EditorEngineFixtures.singleParagraphDocument]
     * 로 단순 Document 를 만들어 cursor / selection 도 단순 collapse 상태로 보유.
     */
    private fun makeSnapshot(text: String): DocumentSnapshot {
        val scenario = EditorEngineFixtures.singleParagraphDocument(text)
        val cursor = Cursor(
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
        // 시간을 충분히 진행시켜 debounce 를 피함.
        currentTimeMs += bufferWindowMs + 100
        stack.undo(dummySnapshot)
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
        val snapshot = makeSnapshot("A")
        val currentAtUndo = makeSnapshot("current-at-undo")
        stack.push(snapshot)
        stack.undo(currentAtUndo) // currentAtUndo 가 redoStack 으로 이동.

        val redone = stack.redo(dummySnapshot)

        assertSame(
            "redo should return currentSnapshot injected at prior undo",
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

        val redone = stack.redo(dummySnapshot)

        assertNull("redo on empty redoStack should return null", redone)
        assertTrue("canUndo should remain true (push 1 회 + redo 0 회)", stack.canUndo)
    }

    // =================================================================================
    // clear — undoStack + redoStack + group + debounce 모두 비움
    // =================================================================================

    @Test
    fun `clear should empty both undoStack and redoStack`() {
        val snapshotA = makeSnapshot("A")
        val snapshotB = makeSnapshot("B")
        stack.push(snapshotA)
        currentTimeMs += bufferWindowMs + 100
        stack.push(snapshotB)
        stack.undo(dummySnapshot)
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
        currentTimeMs += bufferWindowMs + 100
        stack.push(snapshotB)
        currentTimeMs += bufferWindowMs + 100
        stack.push(snapshotC)

        // LIFO order: C → B → A.
        assertSame("First undo should return last pushed (C)", snapshotC, stack.undo(dummySnapshot))
        assertSame("Second undo should return middle pushed (B)", snapshotB, stack.undo(dummySnapshot))
        assertSame("Third undo should return first pushed (A)", snapshotA, stack.undo(dummySnapshot))
        assertNull("Fourth undo on empty stack should return null", stack.undo(dummySnapshot))
    }

    @Test
    fun `redo should also follow LIFO order (mirror of undo)`() {
        val snapshotA = makeSnapshot("A")
        val snapshotB = makeSnapshot("B")
        val currentAtUndoB = makeSnapshot("current-when-B-undone")
        val currentAtUndoA = makeSnapshot("current-when-A-undone")

        stack.push(snapshotA)
        currentTimeMs += bufferWindowMs + 100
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

    // =================================================================================
    // 기존 push(snapshot) 호환성 — default parameter 정상 동작
    // =================================================================================

    @Test
    fun `push with default bufferable parameter should work as before`() {
        val snapshot = makeSnapshot("compat-test")

        // 기존 호출 형태: push(snapshot) — default bufferable = true.
        stack.push(snapshot)

        assertTrue("canUndo should be true after push with default param", stack.canUndo)
        assertSame("undo should return the pushed snapshot", snapshot, stack.undo(dummySnapshot))
    }

    // =================================================================================
    // Group 테스트 — T1: beginGroup → push x3 → commitGroup → stack 에 1 entry
    // =================================================================================

    @Test
    fun `T1 beginGroup then multiple pushes then commitGroup should create single entry`() {
        val snapshotA = makeSnapshot("A-first")
        val snapshotB = makeSnapshot("B-mid")
        val snapshotC = makeSnapshot("C-last")

        stack.beginGroup()
        assertTrue("isGroupActive should be true after beginGroup", stack.isGroupActive)

        stack.push(snapshotA) // 첫 push → group 복원 지점으로 보존.
        stack.push(snapshotB) // group 내 → 무시.
        stack.push(snapshotC) // group 내 → 무시.

        stack.commitGroup()
        assertFalse("isGroupActive should be false after commitGroup", stack.isGroupActive)

        // undoStack 에 1 entry (snapshotA — 첫 push).
        assertTrue("canUndo should be true after commitGroup", stack.canUndo)
        val undone = stack.undo(dummySnapshot)
        assertSame("undo should return first push of group (A)", snapshotA, undone)

        // 더 이상 entry 없음.
        assertFalse("canUndo should be false after single undo", stack.canUndo)
    }

    // =================================================================================
    // Group 테스트 — T2: beginGroup → push x3 → cancelGroup → snapshot 반환 + stack 변동 0
    // =================================================================================

    @Test
    fun `T2 beginGroup then pushes then cancelGroup should return first snapshot without stack change`() {
        val snapshotA = makeSnapshot("A-first")
        val snapshotB = makeSnapshot("B-mid")
        val snapshotC = makeSnapshot("C-last")

        stack.beginGroup()
        stack.push(snapshotA)
        stack.push(snapshotB)
        stack.push(snapshotC)

        val cancelled = stack.cancelGroup()

        assertSame("cancelGroup should return first push snapshot", snapshotA, cancelled)
        assertFalse("isGroupActive should be false after cancelGroup", stack.isGroupActive)
        assertFalse("canUndo should be false (no stack change)", stack.canUndo)
    }

    // =================================================================================
    // Group 테스트 — T3: group 중 undo → 자동 commitGroup 후 undo
    // =================================================================================

    @Test
    fun `T3 undo during active group should auto-commit then undo`() {
        val snapshotA = makeSnapshot("A")
        val snapshotB = makeSnapshot("B")

        stack.beginGroup()
        stack.push(snapshotA) // group 복원 지점.
        stack.push(snapshotB) // group 내 무시.

        // undo 시 group 자동 commit → undoStack 에 snapshotA push → undo 로 snapshotA 반환.
        val undone = stack.undo(dummySnapshot)

        assertFalse("isGroupActive should be false after auto-commit via undo", stack.isGroupActive)
        assertSame("undo should return auto-committed group entry (A)", snapshotA, undone)
        assertFalse("canUndo should be false after single entry undo", stack.canUndo)
    }

    // =================================================================================
    // Group 테스트 — T4: group 미활성 시 commitGroup/cancelGroup → 무동작
    // =================================================================================

    @Test
    fun `T4 commitGroup when no group active should be no-op`() {
        val snapshot = makeSnapshot("A")
        stack.push(snapshot)

        // group 미활성 시 commitGroup — no-op.
        stack.commitGroup()

        assertTrue("canUndo should remain true", stack.canUndo)
        assertFalse("isGroupActive should remain false", stack.isGroupActive)
    }

    @Test
    fun `T4 cancelGroup when no group active should return null`() {
        val snapshot = makeSnapshot("A")
        stack.push(snapshot)

        val cancelled = stack.cancelGroup()

        assertNull("cancelGroup without active group should return null", cancelled)
        assertTrue("canUndo should remain true", stack.canUndo)
    }

    // =================================================================================
    // Group 테스트 — T5: 이중 beginGroup → 암묵 commit + 새 group 시작
    // =================================================================================

    @Test
    fun `T5 nested beginGroup should auto-commit first group then start new`() {
        val snapshotA = makeSnapshot("A-group1")
        val snapshotB = makeSnapshot("B-group2")

        stack.beginGroup()
        stack.push(snapshotA) // group1 복원 지점.

        // 이중 beginGroup → group1 암묵 commit + group2 시작.
        stack.beginGroup()

        // group1 의 snapshotA 가 undoStack 에 push 되어야 함.
        assertTrue("canUndo should be true after auto-commit of first group", stack.canUndo)
        assertTrue("isGroupActive should be true for second group", stack.isGroupActive)

        stack.push(snapshotB) // group2 복원 지점.
        stack.commitGroup() // group2 commit.

        // undoStack: [snapshotA(bottom), snapshotB(top)] — LIFO.
        assertSame("undo should return group2 entry (B)", snapshotB, stack.undo(dummySnapshot))
        assertSame("undo should return group1 entry (A)", snapshotA, stack.undo(dummySnapshot))
        assertFalse("canUndo should be false after both undone", stack.canUndo)
    }

    // =================================================================================
    // Group 테스트 — 빈 group (push 0 회) commitGroup → undoStack push 0
    // =================================================================================

    @Test
    fun `empty group commitGroup should not push anything`() {
        stack.beginGroup()
        stack.commitGroup()

        assertFalse("isGroupActive should be false", stack.isGroupActive)
        assertFalse("canUndo should be false (empty group committed)", stack.canUndo)
    }

    /**
     * 빈 group(내부 push 0 회)의 commitGroup 도 barrier-after 를 확정한다 — entry 를 만들지
     * 않을 뿐 부기는 동일하게 갱신된다. group 앞의 bufferable push 가 남긴 chainable 상태가
     * 빈 group 을 관통해 그 뒤 push 를 흡수하지 않아야 한다.
     */
    @Test
    fun `commitGroup on an empty group should still barrier-after a following bufferable push`() {
        val snapshotE = makeSnapshot("E-before-empty-group")
        val snapshotF = makeSnapshot("F-after-empty-group")

        currentTimeMs = 1000L
        stack.push(snapshotE, bufferable = true) // chainable 기본값 = true.

        currentTimeMs = 1100L // within window from E.
        stack.beginGroup()
        stack.commitGroup() // 빈 group — undoStack push 없음, barrier-after 만 확정.

        currentTimeMs = 1200L // E 로부터 window 안이지만 barrier-after 가 걸려야 한다.
        stack.push(snapshotF, bufferable = true)

        // undoStack 이 2개 entry([F, E])여야 한다 — F 가 E 로 흡수되면 1개로 붕괴한다.
        val first = stack.undo(dummySnapshot)
        assertSame("undo should return F (barrier-after prevents absorption into E)", snapshotF, first)
        val second = stack.undo(dummySnapshot)
        assertSame("undo should return E", snapshotE, second)
        assertFalse(stack.canUndo)
    }

    // =================================================================================
    // Group 테스트 — clear() 시 group 해제
    // =================================================================================

    @Test
    fun `clear should deactivate group`() {
        stack.beginGroup()
        stack.push(makeSnapshot("A"))
        assertTrue(stack.isGroupActive)

        stack.clear()

        assertFalse("isGroupActive should be false after clear", stack.isGroupActive)
        assertFalse("canUndo should be false after clear", stack.canUndo)
    }

    // =================================================================================
    // Group 테스트 — group 내 push 시 redoStack 도 clear
    // =================================================================================

    @Test
    fun `push during group should clear redoStack`() {
        // 시나리오: push A → undo → beginGroup → push B (group 내) → redoStack 비움 확인.
        val snapshotA = makeSnapshot("A")
        stack.push(snapshotA)
        stack.undo(dummySnapshot)
        assertTrue("canRedo should be true after undo", stack.canRedo)

        stack.beginGroup()
        stack.push(makeSnapshot("B-in-group"))

        assertFalse("canRedo should be false after push in group (branch policy)", stack.canRedo)
    }

    // =================================================================================
    // Debounce 테스트 — T6: 빠른 연속 push (간격 < 800ms) → 1 entry
    // =================================================================================

    @Test
    fun `T6 rapid consecutive bufferable pushes within window should create single entry`() {
        val snapshotA = makeSnapshot("A-first")
        val snapshotB = makeSnapshot("B-second")
        val snapshotC = makeSnapshot("C-third")

        currentTimeMs = 1000L
        stack.push(snapshotA, bufferable = true)

        currentTimeMs = 1500L // +500ms < 800ms window.
        stack.push(snapshotB, bufferable = true)

        currentTimeMs = 1700L // +200ms < 800ms window.
        stack.push(snapshotC, bufferable = true)

        // undoStack 에 1 entry (snapshotA — 첫 push).
        assertTrue("canUndo should be true", stack.canUndo)
        val undone = stack.undo(dummySnapshot)
        assertSame("undo should return first snapshot (A) due to debounce", snapshotA, undone)
        assertFalse("canUndo should be false after single undo", stack.canUndo)
    }

    // =================================================================================
    // Debounce 테스트 — T7: 느린 push (간격 >= 800ms) → 별도 entry
    // =================================================================================

    @Test
    fun `T7 pushes with interval exceeding window should create separate entries`() {
        val snapshotA = makeSnapshot("A")
        val snapshotB = makeSnapshot("B")

        currentTimeMs = 1000L
        stack.push(snapshotA, bufferable = true)

        currentTimeMs = 1900L // +900ms >= 800ms window.
        stack.push(snapshotB, bufferable = true)

        // undoStack 에 2 entry: [A(bottom), B(top)].
        assertSame("undo should return B (last pushed)", snapshotB, stack.undo(dummySnapshot))
        assertSame("undo should return A (first pushed)", snapshotA, stack.undo(dummySnapshot))
        assertFalse("canUndo should be false after both undone", stack.canUndo)
    }

    // =================================================================================
    // Debounce 테스트 — T8: bufferable=false → debounce 무시
    // =================================================================================

    @Test
    fun `T8 non-bufferable push should bypass debounce and create separate entry`() {
        val snapshotA = makeSnapshot("A")
        val snapshotB = makeSnapshot("B-format")

        currentTimeMs = 1000L
        stack.push(snapshotA, bufferable = true)

        currentTimeMs = 1100L // +100ms < 800ms window, but B is non-bufferable.
        stack.push(snapshotB, bufferable = false)

        // undoStack 에 2 entry: [A, B].
        assertSame("undo should return B (non-bufferable bypassed debounce)", snapshotB, stack.undo(dummySnapshot))
        assertSame("undo should return A", snapshotA, stack.undo(dummySnapshot))
    }

    // =================================================================================
    // Debounce 테스트 — T9: group active 시 debounce 무시 (group 우선)
    // =================================================================================

    @Test
    fun `T9 push during active group should ignore debounce and follow group logic`() {
        val snapshotA = makeSnapshot("A")
        val snapshotB = makeSnapshot("B")

        stack.beginGroup()

        currentTimeMs = 1000L
        stack.push(snapshotA, bufferable = true) // group 복원 지점.

        currentTimeMs = 1100L // debounce window 내이지만 group 활성 → group 로직 적용.
        stack.push(snapshotB, bufferable = true) // group 내 무시.

        stack.commitGroup()

        // undoStack 에 1 entry (snapshotA — group 의 첫 push).
        val undone = stack.undo(dummySnapshot)
        assertSame("undo should return group first snapshot (A), debounce ignored", snapshotA, undone)
        assertFalse("canUndo should be false", stack.canUndo)
    }

    // =================================================================================
    // Debounce 테스트 — 이전 push 가 non-bufferable 이면 다음 bufferable push 에 debounce 미적용
    // =================================================================================

    @Test
    fun `bufferable push after non-bufferable push should create separate entry even within window`() {
        val snapshotA = makeSnapshot("A-format")
        val snapshotB = makeSnapshot("B-text")

        currentTimeMs = 1000L
        stack.push(snapshotA, bufferable = false)

        currentTimeMs = 1100L // +100ms < 800ms window, but previous was non-bufferable.
        stack.push(snapshotB, bufferable = true)

        // 2 entries: [A, B].
        assertSame("undo should return B", snapshotB, stack.undo(dummySnapshot))
        assertSame("undo should return A", snapshotA, stack.undo(dummySnapshot))
    }

    // =================================================================================
    // Debounce 테스트 — debounce chain: 800ms window 내 연속 → skip, window 초과 → 새 entry
    // =================================================================================

    @Test
    fun `debounce chain should split at window boundary`() {
        val snapshotA = makeSnapshot("A")
        val snapshotB = makeSnapshot("B")
        val snapshotC = makeSnapshot("C")
        val snapshotD = makeSnapshot("D")

        // 연속 타이핑: A → B → C 는 window 내, D 는 window 초과.
        currentTimeMs = 1000L
        stack.push(snapshotA, bufferable = true)

        currentTimeMs = 1300L // +300ms → skip.
        stack.push(snapshotB, bufferable = true)

        currentTimeMs = 1600L // +300ms (from B push time 1300, elapsed 300) → skip.
        stack.push(snapshotC, bufferable = true)

        currentTimeMs = 2500L // +900ms (from C push time 1600, elapsed 900) → 새 entry.
        stack.push(snapshotD, bufferable = true)

        // undoStack: [A(bottom), D(top)].
        assertSame("undo should return D (new window)", snapshotD, stack.undo(dummySnapshot))
        assertSame("undo should return A (debounce chain start)", snapshotA, stack.undo(dummySnapshot))
        assertFalse("canUndo should be false", stack.canUndo)
    }

    // =================================================================================
    // Debounce 테스트 — 시간 경과 추적: push 시점의 시간이 올바르게 갱신되는지
    // =================================================================================

    @Test
    fun `debounce timer should update on each bufferable push even when skipped`() {
        val snapshotA = makeSnapshot("A")
        val snapshotB = makeSnapshot("B")
        val snapshotC = makeSnapshot("C")

        // A at 0ms → B at 700ms (skip, timer → 700ms) → C at 1400ms (+700ms from 700 → skip).
        // 전체 경과 1400ms 이지만 각 step 간격이 700ms < 800ms 이므로 debounce chain 유지.
        currentTimeMs = 0L
        stack.push(snapshotA, bufferable = true)

        currentTimeMs = 700L
        stack.push(snapshotB, bufferable = true) // skip, lastPushTimeMs → 700.

        currentTimeMs = 1400L
        stack.push(snapshotC, bufferable = true) // elapsed = 1400 - 700 = 700 < 800 → skip.

        // 1 entry: A.
        assertSame("only first snapshot should remain", snapshotA, stack.undo(dummySnapshot))
        assertFalse(stack.canUndo)
    }

    // =================================================================================
    // T46 — push 의 chainable 축(barrier-after, ADR-0094) — DefaultUndoStack 단위 검증
    // =================================================================================

    /**
     * `bufferable=false, chainable=true` (선택 대체가 남기는 barrier-before 만·barrier-after
     * 없음 형태) 는 window 안의 후속 bufferable push 를 흡수한다.
     */
    @Test
    fun `T46 chainable true should let a subsequent bufferable push absorb into this entry`() {
        val snapshotA = makeSnapshot("A-replacement")
        val snapshotB = makeSnapshot("B-typing")

        currentTimeMs = 1000L
        stack.push(snapshotA, bufferable = false, chainable = true)

        currentTimeMs = 1300L // window 안.
        stack.push(snapshotB, bufferable = true)

        // 1 entry — B 가 A 의 entry 로 흡수.
        assertSame("undo should return A (B absorbed into A's entry)", snapshotA, stack.undo(dummySnapshot))
        assertFalse("no more entries", stack.canUndo)
    }

    /**
     * `bufferable=false, chainable=false` (barrier-before + barrier-after 모두) 는 window
     * 안이어도 후속 push 를 별도 entry 로 남긴다 — 종전 단일 축의 `bufferable=false` 거동과
     * 동일.
     */
    @Test
    fun `T46 chainable false should keep a subsequent bufferable push as a separate entry`() {
        val snapshotA = makeSnapshot("A-format")
        val snapshotB = makeSnapshot("B-typing")

        currentTimeMs = 1000L
        stack.push(snapshotA, bufferable = false, chainable = false)

        currentTimeMs = 1300L // window 안이지만 A 가 사슬을 끊었다.
        stack.push(snapshotB, bufferable = true)

        assertSame("undo should return B (separate entry)", snapshotB, stack.undo(dummySnapshot))
        assertSame("undo should return A", snapshotA, stack.undo(dummySnapshot))
        assertFalse("no more entries", stack.canUndo)
    }

    /**
     * 기본값 `chainable = bufferable` 은 종전 단일 축 의미와 정확히 같다 — 명명 인자를 주지
     * 않은 기존 호출부가 전부 무변경으로 남는 이유.
     */
    @Test
    fun `T46 default chainable parameter should equal the bufferable axis`() {
        val snapshotA = makeSnapshot("A")
        val snapshotB = makeSnapshot("B")

        currentTimeMs = 1000L
        stack.push(snapshotA, bufferable = true) // chainable 기본값 = true.

        currentTimeMs = 1300L
        stack.push(snapshotB, bufferable = true)

        // A 의 chainable=true(기본값) 이므로 B 가 흡수된다.
        assertSame("undo should return A (default chainable absorbs B)", snapshotA, stack.undo(dummySnapshot))
        assertFalse(stack.canUndo)
    }

    /**
     * skip 갈래(흡수된 push)는 `lastPushChainable` 을 갱신하지 않는다 — 흡수된 push 는 entry
     * 를 만들지 않으므로 직전 entry 의 chainable 이 그대로 유효해야 한다.
     */
    @Test
    fun `T46 an absorbed push must not overwrite the chainable bookkeeping`() {
        val snapshotA = makeSnapshot("A-replacement")
        val snapshotB = makeSnapshot("B-typing-1")
        val snapshotC = makeSnapshot("C-typing-2")

        currentTimeMs = 1000L
        stack.push(snapshotA, bufferable = false, chainable = true)

        currentTimeMs = 1300L // B 는 A 의 entry 로 흡수(chainable=true 이므로 chainable=false 로
        // 실려 갔다면 이 push 는 skip 되지 않았을 것).
        stack.push(snapshotB, bufferable = true, chainable = false)

        currentTimeMs = 1600L // C 도 여전히 흡수돼야 한다 — B 는 entry 를 만들지 않았으므로
        // B 의 chainable=false 가 부기를 덮어쓰지 않았어야 한다.
        stack.push(snapshotC, bufferable = true)

        assertSame("undo should return A (B, C both absorbed)", snapshotA, stack.undo(dummySnapshot))
        assertFalse("no more entries", stack.canUndo)
    }

    /**
     * group 인접 축 — `commitGroup` 이 barrier-after 를 확정하므로, 대체 push 가 남긴
     * `chainable=true` 상태가 group 을 관통해 후속 타이핑에 새어 나가지 않는다(ADR-0094).
     */
    @Test
    fun `T46 commitGroup should barrier-after so a following push does not absorb into the group entry`() {
        val snapshotA = makeSnapshot("A-replacement")
        val snapshotB = makeSnapshot("B-group-first")
        val snapshotC = makeSnapshot("C-after-group")

        currentTimeMs = 1000L
        stack.push(snapshotA, bufferable = false, chainable = true) // 선택 대체 형태.

        currentTimeMs = 1100L // window 안 — group 이 없다면 흡수됐을 시점.
        stack.beginGroup()
        stack.push(snapshotB) // group 복원 지점.
        stack.commitGroup() // B 를 push + barrier-after 확정.

        currentTimeMs = 1200L // window 안이지만 commitGroup 이 사슬을 끊었다.
        stack.push(snapshotC, bufferable = true)

        // undoStack: [C, B, A] — C 가 group entry(B) 로 흡수되지 않는다.
        assertSame("undo should return C (barrier-after prevents absorption)", snapshotC, stack.undo(dummySnapshot))
        assertSame("undo should return B (committed group)", snapshotB, stack.undo(dummySnapshot))
        assertSame("undo should return A (initial replacement)", snapshotA, stack.undo(dummySnapshot))
        assertFalse(stack.canUndo)
    }

    // =================================================================================
    // Group + Debounce 통합 — commitGroup 이 barrier-after 를 확정해 group 종료 후 첫 push 는
    // 직전 상태(선행 push 의 chainable)와 무관하게 흡수되지 않는다(ADR-0094)
    // =================================================================================

    @Test
    fun `push after group commit should not be debounce-absorbed into the group entry`() {
        val snapshotA = makeSnapshot("A-before-group")
        val snapshotB = makeSnapshot("B-group-first")
        val snapshotC = makeSnapshot("C-after-group")

        // A push (bufferable, chainable=true 기본값) → beginGroup → B push → commitGroup →
        // C push (bufferable, within window).
        currentTimeMs = 1000L
        stack.push(snapshotA, bufferable = true)

        currentTimeMs = 1100L // within window from A.
        stack.beginGroup()
        stack.push(snapshotB) // group 복원 지점.
        stack.commitGroup() // B 를 undoStack 에 push + barrier-after 확정(lastPushChainable=false).

        currentTimeMs = 1200L // A 의 push 로부터는 window 안이지만, commitGroup 이 barrier-after
        // 를 확정했으므로 이 push 는 lastPushChainable=false 를 만나 흡수되지 않는다 — group
        // 앞에 어떤 push 가 있었는지(bufferable/chainable 값)와 무관하게 barrier 가 걸린다.
        stack.push(snapshotC, bufferable = true)

        // undoStack: [C, B, A] — C 는 별도 entry.
        val first = stack.undo(dummySnapshot)
        assertSame("undo should return C (barrier-after prevents absorption into group entry)", snapshotC, first)
        val second = stack.undo(dummySnapshot)
        assertSame("undo should return B (committed group)", snapshotB, second)
        val third = stack.undo(dummySnapshot)
        assertSame("undo should return A (initial push)", snapshotA, third)
        assertFalse(stack.canUndo)
    }

    // =================================================================================
    // redo 시 group active → 자동 commit
    // =================================================================================

    @Test
    fun `redo during active group should auto-commit then redo`() {
        // 시나리오: push A → undo → beginGroup (push 없음 — 빈 group) → redo.
        // group 내 push 가 없으므로 redoStack 이 유지되어 redo 가 정상 수행됩니다.
        // (group 내 push 가 있으면 분기 stack 정책에 의해 redoStack 이 비워집니다.)
        val snapshotA = makeSnapshot("A")

        stack.push(snapshotA)
        currentTimeMs += bufferWindowMs + 100
        val currentAtUndo = makeSnapshot("current-at-undo")
        stack.undo(currentAtUndo) // A → undoStack pop, currentAtUndo → redoStack.
        assertTrue("canRedo should be true after undo", stack.canRedo)

        // beginGroup 만 호출하고 push 없이 redo 호출 → 자동 commitGroup (빈 group — no-op) 후 redo.
        stack.beginGroup()
        assertTrue("isGroupActive should be true", stack.isGroupActive)

        val redone = stack.redo(dummySnapshot)

        assertFalse("isGroupActive should be false after auto-commit via redo", stack.isGroupActive)
        assertSame(
            "redo should return currentAtUndo from redoStack",
            currentAtUndo,
            redone
        )
    }

    @Test
    fun `group push clears redoStack so redo returns null`() {
        // 시나리오: push A → undo → beginGroup → push B (group 내) → redo.
        // group 내 push 가 redoStack 을 비우므로 redo 는 null.
        val snapshotA = makeSnapshot("A")

        stack.push(snapshotA)
        currentTimeMs += bufferWindowMs + 100
        val currentAtUndo = makeSnapshot("current-at-undo")
        stack.undo(currentAtUndo)
        assertTrue("canRedo should be true before group push", stack.canRedo)

        stack.beginGroup()
        stack.push(makeSnapshot("B-in-group")) // redoStack clear.

        assertFalse("canRedo should be false after group push (branch policy)", stack.canRedo)

        val redone = stack.redo(dummySnapshot)
        assertNull("redo should return null since redoStack was cleared by group push", redone)
    }

    // =================================================================================
    // cancelGroup — push 0 회 시 null 반환
    // =================================================================================

    @Test
    fun `cancelGroup with no pushes should return null`() {
        stack.beginGroup()
        val cancelled = stack.cancelGroup()

        assertNull("cancelGroup with no pushes should return null", cancelled)
        assertFalse("isGroupActive should be false", stack.isGroupActive)
    }

    // =================================================================================
    // group 소유자 — 수식 편집 패널 group 은 조합 끝 알림이 닫지 못한다 (ADR-0289)
    // =================================================================================

    @Test
    fun `formula panel group is not committed or cancelled by the composing owner`() {
        val snapshotA = makeSnapshot("A-first")
        val snapshotB = makeSnapshot("B-mid")

        stack.beginGroup(UndoGroupOwner.FORMULA_PANEL)
        stack.push(snapshotA)
        stack.commitGroup(UndoGroupOwner.COMPOSING) // 다른 소유자 — no-op
        assertNull(stack.cancelGroup(UndoGroupOwner.COMPOSING)) // 다른 소유자 — no-op
        stack.push(snapshotB)

        assertEquals(UndoGroupOwner.FORMULA_PANEL, stack.activeGroupOwner)
        assertTrue(stack.isGroupActive)
        assertFalse("group 안 push 는 entry 를 만들지 않는다", stack.canUndo)

        stack.commitGroup(UndoGroupOwner.FORMULA_PANEL)

        assertNull(stack.activeGroupOwner)
        assertSame(snapshotA, stack.undo(dummySnapshot))
        assertFalse("패널 group 은 entry 하나", stack.canUndo)
    }

    @Test
    fun `formula panel group cancel by its owner returns the first snapshot without an entry`() {
        val snapshotA = makeSnapshot("A-first")

        stack.beginGroup(UndoGroupOwner.FORMULA_PANEL)
        stack.push(snapshotA)
        stack.push(makeSnapshot("B-mid"))

        assertSame(snapshotA, stack.cancelGroup(UndoGroupOwner.FORMULA_PANEL))
        assertNull(stack.activeGroupOwner)
        assertFalse(stack.canUndo)
    }

    @Test
    fun `beginGroup of another owner implicitly commits the open group`() {
        val composingFirst = makeSnapshot("composing-first")
        val panelFirst = makeSnapshot("panel-first")

        stack.beginGroup() // COMPOSING
        stack.push(composingFirst)
        stack.beginGroup(UndoGroupOwner.FORMULA_PANEL) // 조합 group 암묵 확정
        stack.push(panelFirst)
        stack.commitGroup(UndoGroupOwner.FORMULA_PANEL)

        assertSame(panelFirst, stack.undo(dummySnapshot))
        assertSame(composingFirst, stack.undo(dummySnapshot))
        assertFalse(stack.canUndo)
    }

    // =================================================================================
    // 깊이 상한 — 기본 상한 100 (ADR-0218)
    // =================================================================================

    /** [count] 개의 서로 다른 스냅샷을 디바운스 없이 하나씩 push 하고, push 순서대로 돌려준다. */
    private fun pushDistinct(count: Int): List<DocumentSnapshot> =
        (1..count).map { index ->
            makeSnapshot("entry $index").also { stack.push(it, bufferable = false) }
        }

    /** undo 를 null 이 나올 때까지 반복해, 돌려받은 스냅샷을 받은 순서대로 돌려준다. */
    private fun undoAll(): List<DocumentSnapshot> {
        val undone = mutableListOf<DocumentSnapshot>()
        while (true) {
            undone += stack.undo(dummySnapshot) ?: return undone
        }
    }

    @Test
    fun `depth cap - 101 pushes keep only the latest 100 entries and drop the oldest`() {
        val pushed = pushDistinct(101)

        val undone = undoAll()

        assertEquals("Undo 는 100 단계에서 멈춘다", 100, undone.size)
        assertSame("가장 오래 남은 항목은 두 번째로 push 한 스냅샷이다", pushed[1], undone.last())
    }

    @Test
    fun `depth cap control - 100 pushes keep every entry including the first`() {
        val pushed = pushDistinct(100)

        val undone = undoAll()

        assertEquals(100, undone.size)
        assertSame("상한 이하면 첫 항목이 남는다", pushed[0], undone.last())
    }

    @Test
    fun `depth cap - a committed group entry beyond the cap drops the oldest entry`() {
        val pushed = pushDistinct(100)
        stack.beginGroup()
        stack.push(makeSnapshot("group start"))
        stack.commitGroup()

        val undone = undoAll()

        assertEquals("그룹 확정도 상한을 지킨다", 100, undone.size)
        assertSame("첫 push 스냅샷은 버려지고 두 번째가 가장 오래 남는다", pushed[1], undone.last())
    }

    @Test
    fun `depth cap control - a committed group entry within the cap keeps the first entry`() {
        val pushed = pushDistinct(99)
        stack.beginGroup()
        stack.push(makeSnapshot("group start"))
        stack.commitGroup()

        val undone = undoAll()

        assertEquals(100, undone.size)
        assertSame(pushed[0], undone.last())
    }

    @Test
    fun `depth cap - undo then redo round trip stays within the cap`() {
        pushDistinct(100)
        repeat(30) { stack.undo(dummySnapshot) }
        repeat(30) { stack.redo(dummySnapshot) }

        assertEquals("redo 로 돌아와도 Undo 는 100 단계", 100, undoAll().size)
    }
}
