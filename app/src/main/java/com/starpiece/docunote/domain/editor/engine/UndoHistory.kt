package com.starpiece.docunote.domain.editor.engine

import com.starpiece.docunote.domain.document.model.Document
import com.starpiece.docunote.domain.editor.Cursor
import com.starpiece.docunote.domain.editor.DocumentSnapshot
import com.starpiece.docunote.domain.editor.EditorCommand
import com.starpiece.docunote.domain.editor.EditorResult
import com.starpiece.docunote.domain.editor.ExecutionOutcome
import com.starpiece.docunote.domain.editor.Selection
import com.starpiece.docunote.domain.editor.UndoStack
import com.starpiece.docunote.domain.editor.computeRevealTarget
import com.starpiece.docunote.domain.layout.LayoutEngine

/**
 * Undo / Redo 복원과 IME 조합 취소 롤백 (editor Spec §10 · §11.1).
 *
 * 세 경로 모두 snapshot 문서를 그 시점 [LayoutEngine] 으로 전체 재계산(`layoutDocument`)해 복원한다 —
 * incremental cascading 만으로는 임의 시점으로의 jump rollback 결과를 표현할 수 없다. 기록(push)은
 * 편집 엔진의 `execute` 가 명령 속성으로 정한다.
 *
 * @property undoStack Undo / Redo snapshot 보관소 — 편집 엔진과 같은 인스턴스.
 * @property layoutEngine 호출 시점의 엔진 공급자 — 편집 엔진의 재바인딩을 따르도록 필드에 담지 않는다.
 */
internal class UndoHistory(
    private val undoStack: UndoStack,
    private val layoutEngine: () -> LayoutEngine
) {

    /**
     * spec §10 — UndoStack 의 직전 snapshot 으로 rollback.
     *
     * # 알고리즘
     *
     * 1. [UndoStack.undo] 호출 — top snapshot pop + RedoStack 으로 이동.
     * 2. UndoStack 이 비어 있으면 (return null) [EditorResult.outcome] 은
     *    [ExecutionOutcome.NoOp], [EditorResult.document] / [EditorResult.cursor] /
     *    [EditorResult.selection] 은 입력 인자 그대로 (변경 없음) 반환.
     * 3. [LayoutEngine.layoutDocument] 호출 — snapshot 의 Document 를 입력으로 전체 재계산
     *    (EphemeralPage chain / lineLayout / boundary cache 일관 갱신). incremental cascading
     *    만으로는 임의 시점으로의 jump rollback 결과 표현 불가.
     * 4. cursor 는 snapshot 의 cursor 를 그대로 보존, selection 은 그 cursor 에서 collapsed 로
     *    돌린다 — 되돌리기는 문서와 커서만 되돌린다. 되돌리기 · 다시 실행은 사용자가 세워둔 선택을
     *    되살리지 않는다는 정책이다(`/Decisions/ADR-0080-텍스트선택수명의맥락이탈트리거확장`) —
     *    snapshot 전량(selection 포함)을 복원하는 것은 [rollbackTo] 뿐이다.
     * 5. [computeRevealTarget] 로 되돌림 지점(복원 직전 문서와 복원 직후 · 재계산 전 snapshot 문서의
     *    identity diff — `/Decisions/ADR-0129-되돌림지점의산출권위를복원전후문서identitydiff로`)을
     *    산출해 [EditorResult.revealTarget] 에 싣는다(2항의 empty 갈래는 `null`).
     *
     * # 되돌림 지점 산출의 인자 (계약)
     *
     * `before` 는 [currentDocument], `after` 는 **3항의 재계산을 거치지 않은** snapshot 문서다
     * — 3항이 산출한 문서를 `after` 로 넘기지 않는다. [LayoutEngine.layoutDocument] 는 자식
     * chain 을 보유한 페이지를 전량 새 인스턴스로 재생성하므로(내용은 그대로), 그 산출물을
     * 넘기면 실제로는 안 바뀐 페이지까지 "래퍼 인스턴스만 다르면 변경이 아니다" 라는 단
     * 하나의 규칙에 의존해 걸러야 한다. snapshot 문서를 넘기면 그 의존이 실제로 재계산 세대가
     * 어긋난 페이지로 한정된다 — 두 선택이 같은 결과를 내더라도 부담이 다르다.
     *
     * # outcome
     *
     * 본 dispatch 는 사용자 의도된 모델 변경이 아닌 "rollback" 이지만, ViewModel 관점에서는
     * 모델 / cursor / selection 이 갱신되는 정상 dispatch 이므로 [ExecutionOutcome.Success]
     * 를 반환합니다 (UndoStack empty 케이스만 [ExecutionOutcome.NoOp]).
     *
     * @param currentDocument 현재 [Document] (UndoStack empty 시 그대로 반환) — 되돌림 지점
     *   산출의 `before` 인자이기도 하다.
     * @param currentCursor 현재 [Cursor] (UndoStack empty 시 그대로 반환).
     * @param currentSelection 현재 [Selection] (UndoStack empty 시 그대로 반환).
     * @return rollback 결과 [EditorResult] (empty 면 입력 그대로 + NoOp outcome +
     *   [EditorResult.revealTarget] `null`).
     */
    fun undo(
        currentDocument: Document,
        currentCursor: Cursor,
        currentSelection: Selection
    ): EditorResult {
        // Editor Spec §10 — 호출자가 mutation 직후 state 를 capture 하여 UndoStack 에 주입한다.
        // currentSnapshot 을 RedoStack 에 push 하여 Undo↔Redo round-trip forward semantics 를 보장한다.
        val currentSnapshot = DocumentSnapshot(
            document = currentDocument,
            cursor = currentCursor,
            selection = currentSelection
        )
        val snapshot = undoStack.undo(currentSnapshot) ?: return noOpResult(
            document = currentDocument,
            cursor = currentCursor,
            selection = currentSelection,
            reason = "UndoStack empty"
        )
        val recalculatedDocument = layoutEngine().layoutDocument(snapshot.document)
        return EditorResult(
            document = recalculatedDocument,
            cursor = snapshot.cursor,
            selection = Selection.collapsed(snapshot.cursor),
            outcome = ExecutionOutcome.Success,
            revealTarget = computeRevealTarget(before = currentDocument, after = snapshot.document)
        )
    }

    /**
     * spec §10 — RedoStack 의 직전 snapshot 으로 forward.
     *
     * [undo] 와 대칭 — [UndoStack.redo] 호출 + [LayoutEngine.layoutDocument] 전체 재계산.
     * RedoStack 이 비어 있으면 [ExecutionOutcome.NoOp] + 입력 인자 그대로 반환.
     *
     * [EditorResult.revealTarget] 산출도 [undo] 와 완전 대칭이다 — `before` 는
     * [currentDocument], `after` 는 재계산을 거치지 않은 snapshot 문서이며(그 인자 선택의
     * 근거는 [undo] KDoc 의 "되돌림 지점 산출의 인자" 절), 전후 비교는 방향을 모르므로 같은
     * 산출 하나로 양방향이 성립한다. RedoStack empty 갈래는 `null` 이다.
     *
     * # RedoStack 이 비워지는 케이스
     *
     * - [UndoStack.push] 호출 시 자동 비움 (분기 stack 정책 — Redo branch 0).
     * - 즉, 사용자가 Undo 후 새 mutation 을 발생시키면 직전 Redo branch 가 폐기됩니다.
     *
     * @param currentDocument 현재 [Document] (RedoStack empty 시 그대로 반환) — 되돌림 지점
     *   산출의 `before` 인자이기도 하다.
     * @param currentCursor 현재 [Cursor] (RedoStack empty 시 그대로 반환).
     * @param currentSelection 현재 [Selection] (RedoStack empty 시 그대로 반환).
     * @return forward 결과 [EditorResult] (empty 면 입력 그대로 + NoOp outcome +
     *   [EditorResult.revealTarget] `null`).
     */
    fun redo(
        currentDocument: Document,
        currentCursor: Cursor,
        currentSelection: Selection
    ): EditorResult {
        // Editor Spec §10 — 호출자가 mutation 직전 state 를 capture 하여 RedoStack 에 주입한다.
        // currentSnapshot 을 UndoStack 에 push 하여 Undo↔Redo round-trip backward semantics 를 보장한다.
        val currentSnapshot = DocumentSnapshot(
            document = currentDocument,
            cursor = currentCursor,
            selection = currentSelection
        )
        val snapshot = undoStack.redo(currentSnapshot) ?: return noOpResult(
            document = currentDocument,
            cursor = currentCursor,
            selection = currentSelection,
            reason = "RedoStack empty"
        )
        val recalculatedDocument = layoutEngine().layoutDocument(snapshot.document)
        return EditorResult(
            document = recalculatedDocument,
            cursor = snapshot.cursor,
            selection = Selection.collapsed(snapshot.cursor),
            outcome = ExecutionOutcome.Success,
            revealTarget = computeRevealTarget(before = currentDocument, after = snapshot.document)
        )
    }

    /**
     * editor Spec §11.1 · §10.4 — 명시 [snapshot] 으로 rollback. IME composing cancel path 의 단일 진입점.
     *
     * UndoStack 외부 동작:
     * 본 메서드는 UndoStack / RedoStack 에 새 entry 를 push 하지 않습니다. composing 시작
     * 시점에 보존된 [DocumentSnapshot] 을 그대로 모델 / cursor / selection 에 복원합니다.
     *
     * **LayoutEngine 전체 재계산**:
     * composing 중에는 갱신마다 삽입([EditorCommand.InsertText]) · 커서 앞 대체
     * ([EditorCommand.ReplaceTextBeforeCursor]) 가 dispatch 되므로 incremental cascading reflow
     * 만으로는 임의 시점으로의 jump rollback 결과를 표현할 수 없습니다. 따라서 본 메서드는 [LayoutEngine.layoutDocument] 로 전체
     * 재계산을 위임하여 EphemeralPage chain / lineLayout / boundary cache 를 일관 갱신합니다.
     *
     * **outcome**:
     * 본 dispatch 는 사용자 의도된 모델 변경이 아닌 "취소 동작" 이지만, ViewModel 관점
     * 에서는 모델 / cursor / selection 이 갱신되는 정상 dispatch 이므로
     * [ExecutionOutcome.Success] 를 반환합니다.
     *
     * **[EditorResult.revealTarget] 은 언제나 `null`**:
     * [undo]/[redo] 와 재계산 위임 형태가 같지만, 본 메서드는 한글 조합 취소마다 dispatch
     * 되는 경로이므로 뷰포트 추종·강조 신호를 싣지 않습니다 — 신호가 새면 조합 중 화면이
     * 튀어 입력이 망가집니다. 사용자 되돌림([undo]/[redo])과 조합 취소는 같은 복원 형태를
     * 쓰지만 다른 사건입니다.
     *
     * @param snapshot 복원 대상 [DocumentSnapshot] — composing 시작 시점에 보존된 (Document, Cursor, Selection).
     * @return [snapshot] 의 모델 / cursor / selection 을 그대로 보유한 [EditorResult]
     *   ([EditorResult.revealTarget] 은 `null`).
     */
    fun rollbackTo(snapshot: DocumentSnapshot): EditorResult {
        val recalculatedDocument = layoutEngine().layoutDocument(snapshot.document)
        return EditorResult(
            document = recalculatedDocument,
            cursor = snapshot.cursor,
            selection = snapshot.selection,
            outcome = ExecutionOutcome.Success
        )
    }
}
