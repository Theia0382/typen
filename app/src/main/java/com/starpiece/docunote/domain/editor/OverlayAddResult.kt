package com.starpiece.docunote.domain.editor

import com.starpiece.docunote.domain.document.model.PageId
import com.starpiece.docunote.domain.layout.exception.PromotionFailureException

/**
 * [EditorCommand.AddOverlay] command 의 실행 결과 — ViewModel 이 사용자 피드백 결정에 사용.
 *
 * **목적**:
 * EphemeralPage 에 overlay 를 추가하면 PermanentPage 로의 격상 atomic transaction 이 트리거
 * 될 수 있습니다 (Editor spec v0.3 §5.3, LayoutEngine spec v0.3 §7.2). 본 sealed interface 는
 * 격상 발생 여부 / 격상 실패 여부를 ViewModel 에게 명시 전달합니다.
 *
 * **invariant**:
 * - I-FP3 (격상 시 PageId 승계): [PromotedAndAdded] 는 EphemeralPage 의 PageId 를 그대로 보유
 *   한 PermanentPage 가 생성되며, cursor.pageId 등 외부 참조의 재매핑이 불필요합니다.
 *
 * @see EditorCommand.AddOverlay
 * @see <a href="/Docs/Specs/editor/docunote-editor-spec-v0.3">Editor spec v0.3 §5</a>
 * @see <a href="/Docs/Specs/layout-engine/docunote-layout-engine-spec-v0.3">LayoutEngine spec v0.3 §7.2</a>
 */
sealed interface OverlayAddResult {

    /**
     * overlay 가 기존 PermanentPage 에 추가됨 — 격상 미발생.
     *
     * 사용자가 PermanentPage 를 직접 대상으로 overlay 를 추가하거나, EphemeralPage 가 격상
     * 조건 (LayoutEngine spec v0.3 §7.2 의 격상 invariant) 을 충족하지 않는 경우.
     */
    data object AddedToPermanent : OverlayAddResult

    /**
     * EphemeralPage 가 PermanentPage 로 격상 + overlay 추가됨 — atomic transaction 성공.
     *
     * PageId 는 격상 전 EphemeralPage 의 ID 가 그대로 승계됩니다 (I-FP3). cursor / selection
     * 등 [PageId] 참조는 재매핑 불필요 (paragraph 인스턴스 동일성도 보존).
     *
     * @property promotedPageId 격상된 PermanentPage 의 [PageId] (= 원래 EphemeralPage 의
     *                          PageId).
     */
    data class PromotedAndAdded(val promotedPageId: PageId) : OverlayAddResult

    /**
     * 격상 atomic transaction 실패 — Document 무변동.
     *
     * LayoutEngine 의 격상 atomic transaction 이 invariant 위반 (I-P3 ElementId 충돌 등) 으로
     * 실패한 경우. 부분 성공 상태는 불가능하므로 모든 stage 변경이 폐기되고 Document 는
     * 격상 시도 직전 상태와 동일합니다.
     *
     * @property cause 격상 실패 원인 [PromotionFailureException].
     */
    data class PromotionFailed(val cause: PromotionFailureException) : OverlayAddResult
}
