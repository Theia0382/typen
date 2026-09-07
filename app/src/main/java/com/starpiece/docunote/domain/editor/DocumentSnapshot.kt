package com.starpiece.docunote.domain.editor

import com.starpiece.docunote.domain.document.model.Document

/**
 * [Document] + [Cursor] + [Selection] 의 immutable snapshot — UndoStack / Redo / Rollback 활용.
 *
 * **사용 시나리오**:
 * - **UndoStack entry**: 각 [EditorCommand] dispatch 직전의 모델 / cursor / selection state
 *   를 [DocumentSnapshot] 으로 capture 한 후 UndoStack 에 push.
 * - **RedoStack entry**: [EditorCommand.Undo] 시 현재 state 를 RedoStack 에 push.
 * - **RollbackToSnapshot**: IME composing cancel path 에서 ViewModel 이 직전 commit 시점의
 *   [DocumentSnapshot] 을 보유하다 [EditorCommand.RollbackToSnapshot] 으로 복원 dispatch.
 *
 * **immutable 보장**:
 * 모든 field 는 immutable 데이터 클래스 / value class 이므로 [DocumentSnapshot] 인스턴스는
 * 그 자체로 immutable 입니다. UndoStack 안에서의 인스턴스 보존 비용은 구조적 sharing 으로
 * 최소화됩니다 (Document 안의 변경되지 않은 paragraph / Run / overlay 등은 인스턴스 동일성
 * 보존).
 *
 * @property document snapshot 시점의 [Document].
 * @property cursor snapshot 시점의 [Cursor].
 * @property selection snapshot 시점의 [Selection]. undo/redo 소비자는 이 필드를 읽지 않는다
 *   ([EditorCommand.RollbackToSnapshot] 만 읽는다) — undo/redo 는 복원한 cursor 에서 collapsed
 *   된 selection 을 반환한다.
 *
 * @see EditorCommand.Undo
 * @see EditorCommand.Redo
 * @see EditorCommand.RollbackToSnapshot
 * @see <a href="/Docs/Specs/editor/docunote-editor-spec">Editor Spec §11</a>
 */
data class DocumentSnapshot(
    val document: Document,
    val cursor: Cursor,
    val selection: Selection
)
