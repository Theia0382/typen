package com.starpiece.docunote.domain.editor

import com.starpiece.docunote.domain.document.model.PageElement
import com.starpiece.docunote.domain.document.model.PageId

/**
 * 사용자 액션을 표현하는 sealed interface — Editor v2 의 single dispatch 진입점.
 *
 * **단일 dispatch 정책 (D3 = A)** — Editor spec v0.3 §10.1:
 * 모든 사용자 액션은 [EditorCommand] sealed interface 의 자식으로 표현되며, ViewModel 이
 * Presentation 입력을 [EditorCommand] 로 변환한 뒤 `EditorEngine.execute(command)` 단일
 * 메서드에 dispatch 합니다. 각 [EditorCommand] dispatch 는 다음 4 단계의 단일 transaction
 * 입니다:
 * 1. 모델 변경 (Document 갱신).
 * 2. LayoutEngine 호출 (reflow / 격상 / Split / Merge — 필요 시).
 * 3. cursor / selection state 갱신 (재매핑).
 * 4. UndoStack snapshot 추가 (Undo/Redo/RollbackToSnapshot 제외 — UDQ-7 = B).
 *
 * **Undo/Redo/Rollback 분리 (UDQ-7 = B)** — Editor spec v0.3 §11:
 * [Undo] / [Redo] / [RollbackToSnapshot] 는 다른 [EditorCommand] 와 동일한 sealed interface
 * 안 자식으로 표현되지만, EditorEngine 안에서 UndoStack snapshot 을 추가하지 않습니다.
 * - [Undo]: UndoStack 의 직전 snapshot 으로 rollback (RedoStack 에 현재 push).
 * - [Redo]: RedoStack 의 직전 snapshot 으로 forward (UndoStack 에 현재 push).
 * - [RollbackToSnapshot]: IME composing cancel path 의 단일 진입점. UndoStack / RedoStack
 *   변동 0, 단순히 모델 / cursor / selection 을 명시 snapshot 으로 복원.
 *
 * **invariant**:
 * - I-FP5 (PermanentPage 첫 char Backspace no-op): [DeleteBackward] 의 영향 범위는 cursor 의
 *   owner PermanentPage 안으로 한정 (Editor spec v0.3 §4.2).
 * - I-FP3 (격상 시 PageId 승계): [AddOverlay] 가 EphemeralPage 를 PermanentPage 로 격상시킬
 *   때 PageId 가 보존됨 (Editor spec v0.3 §5).
 *
 * @see EditorResult
 * @see <a href="/Docs/Specs/editor/docunote-editor-spec-v0.3">Editor spec v0.3 §10.1 / §11</a>
 */
sealed interface EditorCommand {

    /**
     * 텍스트 삽입 — cursor 위치에 [text] 삽입.
     *
     * cursor.charOffset 위치에 [text] 가 삽입되고, cursor 는 `text.length` 만큼 전진합니다.
     * paragraph 의 Run 컬렉션 안에서 charOffset 이 속한 Run 을 찾아 그 Run.text 안에 문자열을
     * 삽입합니다 (Run.format 보존). charOffset 이 정확히 Run 경계라면 cursor.format 정책에
     * 따라 직전 Run append 또는 새 Run 분할로 결정됩니다.
     *
     * Editor spec v0.3 §4.1.
     *
     * @property text 삽입할 문자열. 빈 문자열이면 no-op.
     */
    data class InsertText(val text: String) : EditorCommand

    /**
     * Backspace — cursor 직전 char 삭제.
     *
     * 영향 범위는 cursor 의 owner PermanentPage 안으로 한정됩니다 (I-FP5 강제). 영향 범위
     * 결정은 [BackspaceImpact] sealed interface 로 표현되며, [BackspaceImpact.NoOp] 케이스
     * (PermanentPage 첫 char) 에서는 모델 변경이 발생하지 않습니다.
     *
     * Editor spec v0.3 §4.2.
     */
    data object DeleteBackward : EditorCommand

    /**
     * Delete — cursor 직후 char 삭제 (정방향 삭제).
     *
     * [DeleteBackward] 와 대칭적으로 동작합니다. cursor.charOffset == paragraph.length 분기로
     * 처리하며, 영향 범위는 owner PermanentPage 안으로 한정됩니다. 마지막 paragraph 의
     * 마지막 char 에서 Delete 는 no-op 입니다.
     *
     * Editor spec v0.3 §4.2.
     */
    data object DeleteForward : EditorCommand

    /**
     * paragraph 분할 — Enter 키. cursor 위치에서 paragraph 를 둘로 나눕니다.
     *
     * cursor 가 위치한 paragraph 의 charOffset 위치에서 paragraph 가 split 되고, 새 ParagraphId
     * 가 발급된 paragraph 가 다음 위치에 삽입됩니다. cursor 는 새 paragraph 의 charOffset == 0
     * 으로 이동합니다.
     *
     * Editor spec v0.3 §4.3.
     */
    data object InsertParagraphBreak : EditorCommand

    /**
     * TextFormat 적용 — selection 범위에 partial format 적용.
     *
     * [TextFormatPatch] 의 nullable field 만 변경되며, selection 안의 Run 들은 charOffset
     * 위치에서 split / merge 됩니다 (Run.format 변경 시 분할, 인접 Run 의 format 이 정확히
     * 동일하면 텍스트 concat + 단일 Run 으로 병합).
     *
     * Editor spec v0.3 §4.4.
     *
     * @property patch 적용할 [TextFormatPatch] (nullable field 만 변경).
     */
    data class ApplyTextFormat(val patch: TextFormatPatch) : EditorCommand

    /**
     * ParagraphFormat 적용 — cursor 또는 selection 의 owner paragraph 들에 적용.
     *
     * [ParagraphFormatPatch] 의 nullable field 만 변경되며, paragraph 단위로 paragraph.format
     * 만 교체됩니다. Run 분할 / 병합은 발생하지 않습니다.
     *
     * Editor spec v0.3 §4.5.
     *
     * @property patch 적용할 [ParagraphFormatPatch] (nullable field 만 변경).
     */
    data class ApplyParagraphFormat(val patch: ParagraphFormatPatch) : EditorCommand

    /**
     * cursor 이동 — selection 비활성 (anchor == focus).
     *
     * [target] 으로 cursor 를 이동시키고 selection 을 collapse 합니다.
     *
     * Editor spec v0.3 §4.6.
     *
     * @property target cursor 이동 목표 [CursorTarget].
     */
    data class MoveCursor(val target: CursorTarget) : EditorCommand

    /**
     * selection 확장 — anchor 보존 + focus 이동.
     *
     * Shift+드래그 / Shift+방향키 시나리오. anchor 는 그대로 두고 focus 만 [target] 으로
     * 이동시킵니다. selection 이 collapsed 상태였다면 anchor 는 직전 cursor 위치로 고정됩니다.
     *
     * Editor spec v0.3 §4.6.
     *
     * @property target focus 이동 목표 [CursorTarget].
     */
    data class ExtendSelection(val target: CursorTarget) : EditorCommand

    /**
     * overlay 추가 — EphemeralPage 격상 트리거 가능.
     *
     * [pageId] 의 Page 에 [element] 를 추가합니다. 대상이 EphemeralPage 라면 PermanentPage
     * 로의 격상 atomic transaction 이 발생하며 PageId 가 승계됩니다 (I-FP3). 결과는
     * [OverlayAddResult] 로 [EditorResult.outcome] 안에서 전달됩니다.
     *
     * Editor spec v0.3 §5.
     *
     * @property pageId overlay 추가 대상 [PageId].
     * @property element 추가할 [PageElement] (StrokeElement / ShapeElement / ImageElement).
     */
    data class AddOverlay(val pageId: PageId, val element: PageElement) : EditorCommand

    /**
     * 새 페이지 추가 — anchor 페이지 다음 위치에 빈 PermanentPage 삽입.
     *
     * [anchorPageId] 가 가리키는 PermanentPage 의 다음 위치에 빈 PermanentPage 가 삽입됩니다.
     * EphemeralPage 가 anchor 인 경우 anchor 의 부모 PermanentPage 다음 위치에 삽입됩니다
     * (Editor spec v0.3 §5.4).
     *
     * @property anchorPageId 새 PermanentPage 가 삽입될 anchor [PageId].
     */
    data class InsertNewPageAfter(val anchorPageId: PageId) : EditorCommand

    /**
     * Undo — UndoStack 의 직전 snapshot 으로 rollback.
     *
     * 현재 [DocumentSnapshot] 을 RedoStack 에 push 하고, UndoStack 의 직전 snapshot 으로 모델 /
     * cursor / selection 을 복원합니다. UndoStack 이 비어 있으면 no-op.
     *
     * **UDQ-7 = B** — Editor spec v0.3 §11: 본 command 는 UndoStack 에 새 snapshot 을 추가
     * 하지 않습니다.
     */
    data object Undo : EditorCommand

    /**
     * Redo — RedoStack 의 직전 snapshot 으로 forward.
     *
     * 현재 [DocumentSnapshot] 을 UndoStack 에 push 하고, RedoStack 의 직전 snapshot 으로 모델 /
     * cursor / selection 을 복원합니다. RedoStack 이 비어 있으면 no-op.
     *
     * **UDQ-7 = B** — Editor spec v0.3 §11: 본 command 는 UndoStack 에 새 snapshot 을 추가
     * 하지 않습니다.
     */
    data object Redo : EditorCommand

    /**
     * 명시 snapshot 으로 rollback — IME composing cancel path 의 단일 진입점.
     *
     * UndoStack / RedoStack 변동 0. 단순히 모델 / cursor / selection 을 [snapshot] 으로 복원
     * 합니다. IME composing 도중 ESC / focus loss 등으로 composing 이 취소되어야 하는 경우
     * ViewModel 이 직전 commit 시점의 [DocumentSnapshot] 을 보유하다 본 command 로 dispatch
     * 합니다.
     *
     * **UDQ-7 = B** — Editor spec v0.3 §11.4: 본 command 는 UndoStack 에 새 snapshot 을 추가
     * 하지 않습니다.
     *
     * @property snapshot 복원 대상 [DocumentSnapshot].
     */
    data class RollbackToSnapshot(val snapshot: DocumentSnapshot) : EditorCommand
}
