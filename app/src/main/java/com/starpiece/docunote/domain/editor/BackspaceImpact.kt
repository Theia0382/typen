package com.starpiece.docunote.domain.editor

import com.starpiece.docunote.domain.document.model.PageId
import com.starpiece.docunote.domain.document.model.ParagraphId

/**
 * [EditorCommand.DeleteBackward] 의 영향 범위 산출 결과 — Editor v2 의 핵심 invariant 보장
 * 메커니즘.
 *
 * **목적**:
 * `resolveBackspaceImpactRange(document, cursor)` 가 cursor 위치 기준으로 Backspace 의 영향
 * 범위를 결정합니다. 모든 mutation 은 cursor 의 owner PermanentPage 안으로 한정되며,
 * cross-PermanentPage 영향은 차단됩니다 (I-FP5 강제).
 *
 * **invariant**:
 * - I-FP5 (PermanentPage 첫 char Backspace no-op): cursor 가 PermanentPage 의 첫 paragraph
 *   의 charOffset == 0 인 상태에서 Backspace 는 [NoOp] 으로 결정되며, 모델 변경이 발생하지
 *   않습니다 (cursor / Document 모두 무변동). cross-PermanentPage 의 paragraph 병합은 명시
 *   사용자 정책으로만 허용됩니다 (Editor spec v0.3 §4.2.5).
 *
 * @see EditorCommand.DeleteBackward
 * @see <a href="/Docs/Specs/editor/docunote-editor-spec-v0.3">Editor spec v0.3 §4.2</a>
 */
sealed interface BackspaceImpact {

    /**
     * Backspace 가 paragraph 안 char 만 삭제 (paragraph 자체는 보존).
     *
     * cursor.charOffset > 0 인 케이스. paragraph 의 Run 컬렉션 안에서 charOffset - 1 위치의
     * char 를 삭제하고, 인접 Run 의 format 이 동일하면 병합합니다.
     *
     * @property pageId cursor 의 owner [PageId].
     * @property paragraphId 영향 받는 paragraph 의 [ParagraphId].
     */
    data class WithinParagraph(val pageId: PageId, val paragraphId: ParagraphId) : BackspaceImpact

    /**
     * Backspace 가 paragraph 경계 — 직전 paragraph 와 병합.
     *
     * cursor.charOffset == 0 이고, cursor 의 paragraph 가 owner PermanentPage 의 첫 paragraph
     * 가 아닌 경우. 직전 paragraph 의 마지막 char (= paragraph break) 가 삭제되어 두 paragraph
     * 가 단일 paragraph 로 병합됩니다. cursor 는 병합 후 paragraph 의 (이전 prevParagraph 의 끝)
     * 위치로 이동합니다.
     *
     * @property pageId cursor 의 owner [PageId].
     * @property previousParagraphId 병합 대상 직전 paragraph 의 [ParagraphId].
     * @property currentParagraphId 병합되어 사라지는 현재 paragraph 의 [ParagraphId].
     */
    data class MergeWithPreviousParagraph(
        val pageId: PageId,
        val previousParagraphId: ParagraphId,
        val currentParagraphId: ParagraphId
    ) : BackspaceImpact

    /**
     * Backspace 가 PermanentPage 의 첫 char — no-op.
     *
     * cursor 가 owner PermanentPage 의 첫 paragraph 의 charOffset == 0 인 상태. I-FP5 강제로
     * 모델 변경이 발생하지 않습니다.
     */
    data object NoOp : BackspaceImpact

    /**
     * cursor 가 유효 paragraph 에 매핑되지 않음 — illegal state.
     *
     * cursor.paragraphId 가 Document 안 어떤 PermanentPage 의 flow.paragraphs 에도 속하지
     * 않는 경우. 정상 동작에서는 발생하지 않으며, 발생 시 ViewModel 이 cursor 재매핑 또는
     * 사용자 알림을 결정해야 합니다.
     */
    data object None : BackspaceImpact
}
