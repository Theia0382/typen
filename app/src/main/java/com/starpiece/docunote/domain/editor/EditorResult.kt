package com.starpiece.docunote.domain.editor

import com.starpiece.docunote.domain.document.model.Document
import com.starpiece.docunote.domain.layout.exception.MergeFailureException
import com.starpiece.docunote.domain.layout.exception.PromotionFailureException
import com.starpiece.docunote.domain.layout.exception.SplitFailureException

/**
 * `EditorEngine.execute(command)` 의 결과 — 새 [Document] / [Cursor] / [Selection] + outcome.
 *
 * Editor spec §13.1: EditorEngine 의 모든 dispatch 결과는 본 단일
 * [EditorResult] 데이터 클래스로 통일 표현됩니다. ViewModel 은 [document] / [cursor] /
 * [selection] 으로 StateFlow 를 갱신하고, [outcome] 으로 사용자 피드백 / 로깅 / 통계 처리를
 * 수행합니다.
 *
 * **immutable copy 정책**:
 * [document] 는 새 [Document] 인스턴스 (immutable copy) 입니다. 직전 [Document] 인스턴스
 * 동일성과 비교하면 `===` (referential equality) 가 false 일 수 있으나, 변경되지 않은
 * 하위 element (paragraph / Run / overlay 등) 의 인스턴스는 그대로 보존됩니다 (구조적 sharing).
 *
 * **no-op 케이스**:
 * I-FP5 강제로 [EditorCommand.DeleteBackward] 가 no-op 인 경우 [document] 는 입력과 동일한
 * 인스턴스이고 [outcome] 은 [ExecutionOutcome.BackspaceNoOp] 입니다 (변경 없음 + 사유 명시).
 *
 * @property document 새 [Document] 인스턴스.
 * @property cursor 갱신된 [Cursor] (paragraphId / charOffset 재매핑 결과).
 * @property selection 갱신된 [Selection] (collapse / clamp 등의 결과 반영).
 * @property outcome dispatch 결과 [ExecutionOutcome] (사용자 피드백 / 로깅용).
 * @property goalXInContent 수직 이동([EditorCommand.MoveCursor] 의 [CursorTarget.Direction] Up/Down)
 *   결과의 실효 목표 X 좌표(캡처값 또는 clamp 후 보존값) — contentArea-local EMU. 그 외 명령과
 *   NoOp / SelectionClamped 는 `null`.
 * @property revealTarget [EditorCommand.Undo] / [EditorCommand.Redo] 가 복원한 변경 지점 —
 *   뷰포트 추종·강조가 향할 자리. 복원 전 문서와 복원 직후(재계산 전) 문서의 identity diff로
 *   산출된다([computeRevealTarget]). UndoStack/RedoStack 이 비어 NoOp 인 경우와
 *   [EditorCommand.RollbackToSnapshot](IME composing cancel 의 단일 진입점)은 `null` — 그 외
 *   명령은 언제나 `null`.
 *
 * @see EditorCommand
 * @see <a href="/Docs/Specs/editor/docunote-editor-spec">Editor spec §13.1</a>
 */
data class EditorResult(
    val document: Document,
    val cursor: Cursor,
    val selection: Selection,
    val outcome: ExecutionOutcome,
    val goalXInContent: Long? = null,
    val revealTarget: RevealTarget? = null
)

/**
 * `EditorEngine.execute(command)` 의 outcome — 사용자 피드백을 위한 sealed interface.
 *
 * Editor spec §13.1: outcome 은 ViewModel 이 사용자에게 알림 / 토스트 /
 * UI 상태 변경 / 통계 로깅 등을 수행하는 데 사용되는 명시 결과입니다. 단순한 boolean
 * 성공 / 실패 대신, 케이스별 sealed 자식으로 표현되어 exhaustive when 처리가 강제됩니다.
 *
 * @see EditorResult
 * @see <a href="/Docs/Specs/editor/docunote-editor-spec">Editor spec §13.1</a>
 */
sealed interface ExecutionOutcome {

    /**
     * dispatch 가 정상 완료됨 — 사용자에게 별도 알림 없이 모델 / cursor / selection 이 갱신됨.
     */
    data object Success : ExecutionOutcome

    /**
     * [EditorCommand.AddOverlay] 의 결과 — 격상 발생 / 미발생 / 실패 케이스를 [OverlayAddResult]
     * 안에 담아 전달.
     *
     * @property result overlay 추가의 세부 결과 [OverlayAddResult].
     */
    data class OverlayAdded(val result: OverlayAddResult) : ExecutionOutcome

    /**
     * 격상 / Split / Merge 등의 atomic transaction 이 실패한 경우 — Document 무변동.
     *
     * [OverlayAdded] 의 [OverlayAddResult.PromotionFailed] 와 다른 점: 본 outcome 은 다른 경로
     * 에서 발생한 격상 실패 (예: 별도 명령이 트리거한 격상) 또는 Split / Merge 실패의
     * 통합 표현입니다.
     *
     * @property cause 실패 원인 [PromotionFailureException].
     */
    data class PromotionFailed(val cause: PromotionFailureException) : ExecutionOutcome

    /**
     * [EditorCommand.DeleteBackward] 가 I-FP5 강제로 no-op 처리된 케이스.
     *
     * cursor 가 PermanentPage 의 첫 paragraph 의 charOffset == 0 인 상태에서 발생 — 사용자가
     * 화면상 변화가 없는 이유를 알 수 있도록 [reason] 으로 도메인 사유를 명시 전달합니다.
     *
     * @property reason no-op 사유의 도메인 명명 (예: `"first-char-of-permanent-page"`).
     */
    data class BackspaceNoOp(val reason: String) : ExecutionOutcome

    /**
     * selection 이 모델 변경에 의해 clamp 되었음을 알리는 outcome.
     *
     * 예: paragraph 가 reflow 로 다른 PermanentPage 로 이동 + selection 이 cross-PermanentPage
     * 로 의도되지 않게 확장된 경우 — Editor 가 selection 을 owner PermanentPage 안으로
     * clamp 하고 사용자에게 알립니다.
     *
     * @property reason clamp 사유의 도메인 명명.
     */
    data class SelectionClamped(val reason: String) : ExecutionOutcome

    /**
     * dispatch 가 Document 변경 없이 종료된 케이스 (no-op) — cursor / selection 의 처분은
     * 명령별로 규정된다(대개 무변동이나, 예외적으로 [EditorCommand.MoveCursor]`(CursorTarget.Coordinate)`
     * 의 미해상 갈래는 활성 selection 이 있으면 그 selection 을 Document 순서 시작점으로 접는다).
     *
     * 예: [EditorCommand.InsertText] 의 text 가 빈 문자열 / [EditorCommand.Undo] 가 빈 UndoStack
     * 에 호출된 경우.
     *
     * @property reason no-op 사유의 도메인 명명.
     */
    data class NoOp(val reason: String) : ExecutionOutcome

    /**
     * 페이지 나누기 atomic transaction 실패 — Document 무변동, cursor / selection 보존.
     *
     * Editor spec §8.4 / §13.1. [EditorCommand.SplitPageAtCursor] dispatch 결과 발생하는
     * 실패 outcome 입니다. 발생원은 둘입니다 — (1) LayoutEngine 의 split atomic transaction
     * 실패(자식 EphemeralPage 경계 정렬 사전조건 위반 등), (2) Editor 진입부의 재해석 최종
     * 국면(`cursor.paragraphId` 가 Document 안에 없는 경우 — ADR-0031). 두 경우 모두
     * Document / cursor / selection 은 입력 인자 그대로 보존되며, UI 는 [cause] 의 메시지를
     * 토대로 분할 실패 안내를 표시할 수 있습니다.
     *
     * SplitPerformed 정보 풍부화는 미도입 (단순화). 성공 시 outcome 은
     * [Success] 로 단일화되고, 실패 시에만 본 outcome 으로 분기됩니다.
     *
     * @property cause 실패 원인 [SplitFailureException].
     */
    data class SplitFailed(val cause: SplitFailureException) : ExecutionOutcome

    /**
     * 페이지 합치기 atomic transaction 실패 — Document 무변동, cursor / selection 보존.
     *
     * Editor spec §8.5 / §13.1. [EditorCommand.MergeAdjacentPages] dispatch 결과
     * LayoutEngine 의 merge atomic transaction 이 실패한 경우 ViewModel 에 보고하기 위한
     * outcome 입니다. Document / cursor / selection 모두 입력 인자 그대로 보존되며, UI 는
     * [cause] 의 메시지를 토대로 합치기 실패 안내를 표시할 수 있습니다.
     *
     * 성공 시 outcome 은 [Success] 로 단일화되고, 실패 시에만 본 outcome 으로
     * 분기됩니다.
     *
     * @property cause 실패 원인 [MergeFailureException].
     */
    data class MergeFailed(val cause: MergeFailureException) : ExecutionOutcome

    /**
     * 페이지 삭제 atomic transaction 실패 — Document 무변동, cursor / selection 보존.
     *
     * editor Spec §8.7 / §13.1. [EditorCommand.DeletePage] dispatch 결과 첫 자식 격상
     * ((b) 경로) 또는 삭제 후 invariant 검증이 실패한 경우 ViewModel 에 보고하기 위한
     * outcome 입니다. Document / cursor / selection 모두 입력 인자 그대로 보존되며, UI 는
     * [cause] 의 메시지를 토대로 삭제 실패 안내를 표시할 수 있습니다.
     *
     * 정책 거부(마지막 page / 대상 해상 불가)는 본 outcome 이 아니라 [NoOp] 으로 표현됩니다
     * (UI 비활성이 1차 방어이므로 무알림 — editor Spec §8.7).
     *
     * @property cause 실패 원인 [DeletePageFailureException].
     */
    data class DeletePageFailed(val cause: DeletePageFailureException) : ExecutionOutcome

    /**
     * [EditorCommand.SelectWordAt] 의 결과 — 히트 지점의 단어를 selection 으로 설정함.
     *
     * cursor 는 단어 끝(focus)에 위치하고, selection 은 단어 경계 `[start, end)` 범위입니다.
     *
     * editor Spec §24.1 결과 갈래.
     */
    data object WordSelected : ExecutionOutcome

    /**
     * [EditorCommand.SelectWordAt] 의 결과 — 히트 지점에 단어가 없어 cursor 만 배치됨.
     *
     * 공백 · 구두점 · 빈 문단 위 long-press, 또는 히트 지점이 실제 글자 box 밖(마지막 줄
     * 아래 · 줄 끝 오른쪽 등)인 경우입니다. selection 은 그 지점에서 collapse 됩니다.
     *
     * editor Spec §24.1 결과 갈래.
     */
    data object WordAbsentCaretPlaced : ExecutionOutcome

    /**
     * [EditorCommand.SelectTextUnitAt] 의 결과(`Sentence` / `Paragraph`) — 히트 지점의 텍스트
     * 단위를 selection 으로 설정함.
     *
     * cursor 는 범위 끝(focus)에 위치하고, selection 은 그 범위입니다. `Word` 단위는 이 갈래가
     * 아니라 [WordSelected] 로 귀결됩니다(어휘 동등, `executeSelectTextUnit` 공용 위임).
     *
     * editor Spec §24.10 / §24.1(단어 공용 게이트) 결과 갈래, ADR-0116.
     *
     * @property unit 산출된 범위 단위.
     */
    data class TextUnitSelected(val unit: TextSelectionUnit) : ExecutionOutcome

    /**
     * [EditorCommand.SelectTextUnitAt] 의 결과(`Sentence` / `Paragraph`) — 히트 지점에 [unit]
     * 범위가 없어 cursor 만 배치됨.
     *
     * 공백 · 구두점 · 빈 문단 위, 또는 히트 지점이 실제 글자 box 밖(마지막 줄 아래 · 줄 끝
     * 오른쪽 등)인 경우입니다. selection 은 그 지점에서 collapse 됩니다. `Word` 단위는 이
     * 갈래가 아니라 [WordAbsentCaretPlaced] 로 귀결됩니다.
     *
     * editor Spec §24.10 / §24.1(단어 공용 게이트) 결과 갈래, ADR-0116.
     *
     * @property unit 요청했던 범위 단위.
     */
    data class TextUnitAbsentCaretPlaced(val unit: TextSelectionUnit) : ExecutionOutcome
}
