package com.starpiece.docunote.domain.editor

import java.util.ArrayDeque
import java.util.Deque

/**
 * [UndoStack] 의 표준 구현 — 두 개의 LIFO [Deque] (undoStack / redoStack) 보유.
 *
 * # 알고리즘 (ESC-1 옵션 B — currentSnapshot 외부 주입)
 *
 * - [push] : undoStack 에 push + redoStack.clear (분기 stack 정책 — Redo branch 0).
 * - [undo] : undoStack 에서 pop (backward target 반환) + **인자 `currentSnapshot` 을 redoStack 으로
 *   push** (mutation 직후 state).
 * - [redo] : redoStack 에서 pop (forward target 반환) + **인자 `currentSnapshot` 을 undoStack 으로
 *   push** (mutation 직전 state).
 * - [clear] : undoStack + redoStack 모두 비움.
 *
 * 종전 구현은 pop 한 snapshot 자체를 반대 stack 으로 push 했으나 (`redoStack.push(snapshot)` /
 * `undoStack.push(snapshot)`), 이는 Undo↔Redo round-trip 에서 fixed point 가 발생하는 결함이
 * 있어 ESC-1 옵션 B 로 정정 — Editor spec v0.6 §10.
 *
 * # 메모리 사용량
 *
 * 본 구현은 [DocumentSnapshot] 인스턴스의 reference 만 보유합니다. Document immutable 패턴의
 * 구조적 sharing 으로 변경되지 않은 paragraph / Run / overlay 등 하위 element 인스턴스는
 * 인스턴스 동일성이 보존되므로, 연속 mutation 으로 N 개의 snapshot 이 stack 에 쌓여도 실제
 * 메모리 증가량은 변경된 부분 트리만큼만 발생합니다.
 *
 * # debounce buffering 미적용 (D7 = B 의 단순 LIFO stack)
 *
 * 본 구현은 단순 LIFO stack 동작만 제공합니다. 연속 [EditorCommand.InsertText] /
 * [EditorCommand.DeleteBackward] 명령을 단일 entry 로 묶는 debounce buffering 은 후속 보강
 * 영역으로, 본 클래스는 매 [push] 호출마다 별도 entry 로 보관합니다 (사용자가 한 글자씩
 * Undo 가능한 정밀 stack 동작).
 *
 * # Domain Layer 순수성
 *
 * 본 클래스는 `java.util.ArrayDeque` 만 사용 — JVM 표준 라이브러리 의존, `android.*` /
 * `androidx.*` 의존 0.
 *
 * # thread safety
 *
 * 본 구현은 thread-safe 하지 않습니다. EditorEngine 의 모든 dispatch 가 단일 스레드 (UI
 * 스레드 또는 Editor 의 단일 dispatcher) 에서 직렬 수행된다는 전제 — Editor v0.3 spec
 * §13.1 의 단일 transaction 정책 정합. 다중 스레드 동시 접근이 필요한 경우 외부 동기화
 * 책임은 호출자에 위임됩니다.
 *
 * @see UndoStack
 * @see DocumentSnapshot
 * @see <a href="/Docs/Specs/editor/docunote-editor-spec-v0.6">Editor spec v0.6 §10 + §11</a>
 */
class DefaultUndoStack : UndoStack {

    private val undoStack: Deque<DocumentSnapshot> = ArrayDeque()
    private val redoStack: Deque<DocumentSnapshot> = ArrayDeque()

    override val canUndo: Boolean get() = undoStack.isNotEmpty()
    override val canRedo: Boolean get() = redoStack.isNotEmpty()

    override fun push(snapshot: DocumentSnapshot) {
        undoStack.push(snapshot)
        redoStack.clear()
    }

    override fun undo(currentSnapshot: DocumentSnapshot): DocumentSnapshot? {
        val snapshot = undoStack.pollFirst() ?: return null
        // ESC-1 옵션 B — 호출자가 주입한 currentSnapshot (mutation 직후 state) 을 RedoStack 으로 push.
        // 종전 구현은 `redoStack.push(snapshot)` (= backward target 자체) 으로 Redo round-trip 결함.
        redoStack.push(currentSnapshot)
        return snapshot
    }

    override fun redo(currentSnapshot: DocumentSnapshot): DocumentSnapshot? {
        val snapshot = redoStack.pollFirst() ?: return null
        // ESC-1 옵션 B — 호출자가 주입한 currentSnapshot (mutation 직전 state) 을 UndoStack 으로 push.
        // 종전 구현은 `undoStack.push(snapshot)` (= forward target 자체) 으로 Undo round-trip 결함.
        undoStack.push(currentSnapshot)
        return snapshot
    }

    override fun clear() {
        undoStack.clear()
        redoStack.clear()
    }
}
