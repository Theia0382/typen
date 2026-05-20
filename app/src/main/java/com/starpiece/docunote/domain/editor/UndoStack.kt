package com.starpiece.docunote.domain.editor

/**
 * Editor 의 Undo / Redo stack — [DocumentSnapshot] 의 LIFO 보관소.
 *
 * # 책임
 *
 * Editor v0.3 spec §10 + §11 정합. [com.starpiece.docunote.domain.document.model.Document] /
 * [Cursor] / [Selection] 의 immutable snapshot 을 stack 으로 보관 — Document 는 Kotlin data
 * class 의 구조적 공유 (변경되지 않은 paragraph / Run / overlay 등 하위 element 인스턴스가
 * 보존됨) 로 reference 보유만으로 충분 (얕은 복제 비용).
 *
 * # 단순 LIFO stack 정책 (D7 = B)
 *
 * 본 인터페이스는 단순 LIFO stack 동작만 정의합니다 — 연속 [EditorCommand.InsertText] /
 * [EditorCommand.DeleteBackward] 명령을 단일 Undo entry 로 묶는 debounce buffering 은
 * **후속 보강 영역** 입니다. 본 단계에서는 매 mutation command 마다 별도 entry 로 push
 * 하며, [com.starpiece.docunote.domain.editor.CursorPolicy.insertBufferWindowMs] /
 * [com.starpiece.docunote.domain.editor.CursorPolicy.deleteBufferWindowMs] 는 향후 보강 영역
 * 에서만 사용됩니다.
 *
 * # 분기 stack 정책 (Redo branch 0)
 *
 * [push] 호출 시 [redo] 로 forward 가능했던 RedoStack 은 자동 비움. 사용자가 Undo 후
 * 새로운 mutation 을 발생시키면 직전 Redo branch 가 폐기되고 단일 history line 이 유지
 * 됩니다 (분기 history 미지원).
 *
 * # immutable 보장
 *
 * 본 인터페이스의 모든 인자 / 반환값 ([DocumentSnapshot]) 은 immutable 데이터 클래스 입니다.
 * 호출자 (EditorEngineImpl) 가 stack 에 push 한 인스턴스를 외부에서 변경하지 못하므로 stack
 * 의 entry 는 push 시점의 모델 / cursor / selection state 를 영구 보존합니다.
 *
 * # Domain Layer 순수성
 *
 * 본 인터페이스 + 모든 시그니처 타입 ([DocumentSnapshot]) 은 Domain Layer 위치 — `android.*` /
 * `androidx.*` 의존 0. 표준 구현 [DefaultUndoStack] 은 `java.util.ArrayDeque` (JVM 표준) 만
 * 사용하므로 Domain Layer 순수성이 보존됩니다.
 *
 * # ESC-1 정정 (Editor spec v0.6 §10 — currentSnapshot 외부 주입, 옵션 B)
 *
 * 종전 구현 ([undo] / [redo] 인자 0) 은 backward target 자체를 RedoStack 에 push (또는 forward
 * target 자체를 UndoStack 에 push) 하여 Undo↔Redo round-trip 에서 fixed point 가 발생했음
 * (Investigation §3.1.3 / Planning §3.1.3 / editor-spec v0.6 §10 ESC-1 옵션 B). 본 정정은
 * **호출자 (EditorEngineImpl) 가 호출 직전 모델 / cursor / selection 의 현재 state 를
 * [DocumentSnapshot] 으로 capture 하여 인자로 주입**하도록 시그니처를 변경했습니다. 즉:
 *
 * - [undo] : `currentSnapshot` = mutation **직후** state → RedoStack 으로 push. 반환값 = pop 한
 *   mutation **직전** state (backward target).
 * - [redo] : `currentSnapshot` = mutation **직전** state → UndoStack 으로 push. 반환값 = pop 한
 *   mutation **직후** state (forward target).
 *
 * 본 정정으로 Undo↔Redo round-trip 의 모델 / cursor / selection 항등성이 회복됩니다.
 *
 * @see DefaultUndoStack
 * @see DocumentSnapshot
 * @see EditorCommand.Undo
 * @see EditorCommand.Redo
 * @see <a href="/Docs/Specs/editor/docunote-editor-spec-v0.6">Editor spec v0.6 §10 + §11</a>
 */
interface UndoStack {

    /**
     * 새 [snapshot] 을 UndoStack 에 push — RedoStack 자동 비움.
     *
     * **분기 stack 정책**: push 호출 시 RedoStack 은 자동 비워집니다. 사용자가 Undo 후 새
     * mutation 을 발생시키면 직전 Redo branch 가 폐기되고 단일 history line 이 유지됩니다.
     *
     * **호출 시점**: `EditorEngine.execute(command)` 의 분기에서 mutation 이 발생한 결과를
     * 산출하기 직전 — 명령 dispatch 직전의 (Document, Cursor, Selection) state 를 capture 한
     * [DocumentSnapshot] 을 push (UDQ-7 = B 의 Undo/Redo 알고리즘). [EditorCommand.Undo] /
     * [EditorCommand.Redo] / [EditorCommand.RollbackToSnapshot] 는 push 하지 않습니다.
     *
     * @param snapshot push 할 [DocumentSnapshot] (mutation 발생 직전의 모델 / cursor / selection).
     */
    fun push(snapshot: DocumentSnapshot)

    /**
     * UndoStack 의 top entry 를 pop 하여 backward 대상 snapshot 을 반환 — [currentSnapshot] 은
     * RedoStack 으로 push (옵션 B — 호출자가 mutation 직후의 외부 state 를 주입).
     *
     * # ESC-1 정정 (옵션 B — currentSnapshot 외부 주입)
     *
     * 종전 구현은 `redoStack.push(snapshot)` (즉 backward target 자체를 RedoStack 에 push) 으로
     * Redo semantics 가 어긋났음 — Redo 는 mutation 직후 state 로 forward 해야 하지만, 종전에는
     * Redo 가 다시 backward target 으로 되돌아가 fixed point 가 발생. ESC-1 옵션 B 정정으로
     * **호출자가 mutation 직후의 현재 state (`currentSnapshot`) 를 인자로 주입**하면 본 메서드는
     * 그 인자를 RedoStack 에 push 하여 forward semantics 를 회복합니다 (UDQ-179-3 = non-nullable).
     *
     * **호출 시점**: `EditorEngine.undo(currentDocument, currentCursor, currentSelection)` 본문 —
     * 호출 직전 호출자는 `DocumentSnapshot(currentDocument, currentCursor, currentSelection)` 으로
     * mutation 직후의 state 를 capture 한 후 본 메서드의 인자로 전달.
     *
     * **반환값 semantics**: UndoStack 에서 pop 한 snapshot — mutation **직전** state (backward
     * target). 호출자 (EditorEngineImpl) 는 본 snapshot 의 [DocumentSnapshot.document] /
     * [DocumentSnapshot.cursor] / [DocumentSnapshot.selection] 으로 모델 / cursor / selection 을
     * 복원합니다.
     *
     * **stack empty 처리**: UndoStack 이 비어 있으면 null 반환 + [currentSnapshot] 은 무시
     * (RedoStack push 0). 호출자는 [EditorResult.outcome] 으로 [ExecutionOutcome.NoOp] 를 반환합니다.
     *
     * @param currentSnapshot mutation **직후** state ([Document] + [Cursor] + [Selection] capture).
     *   stack 이 비어 있지 않을 때 RedoStack 으로 push 됨 (옵션 B — forward semantics 회복).
     * @return backward 대상 [DocumentSnapshot] (mutation 직전), stack 비어 있으면 null.
     */
    fun undo(currentSnapshot: DocumentSnapshot): DocumentSnapshot?

    /**
     * RedoStack 의 top entry 를 pop 하여 forward 대상 snapshot 을 반환 — [currentSnapshot] 은
     * UndoStack 으로 push (옵션 B — 호출자가 mutation 직전의 외부 state 를 주입).
     *
     * # ESC-1 정정 (옵션 B — currentSnapshot 외부 주입)
     *
     * [undo] 와 대칭 — 종전 구현은 `undoStack.push(snapshot)` (즉 forward target 자체를 UndoStack
     * 에 push) 으로 Undo semantics 가 어긋났음. ESC-1 옵션 B 정정으로 **호출자가 mutation 직전의
     * 현재 state (`currentSnapshot`) 를 인자로 주입**하면 본 메서드는 그 인자를 UndoStack 에 push
     * 하여 backward semantics 를 회복합니다 (UDQ-179-3 = non-nullable).
     *
     * **호출 시점**: `EditorEngine.redo(currentDocument, currentCursor, currentSelection)` 본문 —
     * 호출 직전 호출자는 `DocumentSnapshot(currentDocument, currentCursor, currentSelection)` 으로
     * mutation 직전의 state 를 capture 한 후 본 메서드의 인자로 전달.
     *
     * **반환값 semantics**: RedoStack 에서 pop 한 snapshot — mutation **직후** state (forward
     * target). 호출자 (EditorEngineImpl) 는 본 snapshot 으로 모델 / cursor / selection 을 복원합니다.
     *
     * **stack empty 처리**: RedoStack 이 비어 있으면 null 반환 + [currentSnapshot] 은 무시
     * (UndoStack push 0). [push] 가 호출되어 RedoStack 이 자동 비워진 직후라면 항상 null 입니다.
     *
     * @param currentSnapshot mutation **직전** state ([Document] + [Cursor] + [Selection] capture).
     *   stack 이 비어 있지 않을 때 UndoStack 으로 push 됨 (옵션 B — backward semantics 회복).
     * @return forward 대상 [DocumentSnapshot] (mutation 직후), RedoStack 비어 있으면 null.
     */
    fun redo(currentSnapshot: DocumentSnapshot): DocumentSnapshot?

    /**
     * UndoStack / RedoStack 양쪽을 모두 비움.
     *
     * **호출 시점**: 문서 새로 열기 / 새 문서 생성 등 history 를 처음 상태로 reset 해야 하는
     * 사용자 액션. 본 메서드 호출 후 [canUndo] / [canRedo] 는 모두 false 를 반환합니다.
     */
    fun clear()

    /**
     * Undo 가능 여부 — UndoStack 이 비어 있지 않으면 true.
     *
     * ViewModel 이 Undo UI 버튼의 enabled / disabled state 를 결정할 때 사용. 본 property 는
     * stack 의 즉시 상태를 반영하므로 외부 캐싱 없이 직접 호출 가능합니다.
     */
    val canUndo: Boolean

    /**
     * Redo 가능 여부 — RedoStack 이 비어 있지 않으면 true.
     *
     * ViewModel 이 Redo UI 버튼의 enabled / disabled state 를 결정할 때 사용. [push] 호출 후
     * 직접 호출하면 항상 false (분기 stack 정책 — RedoStack 자동 비움).
     */
    val canRedo: Boolean
}
