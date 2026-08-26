package com.starpiece.docunote.presentation.compose.editor

import com.google.common.truth.Truth.assertThat
import com.starpiece.docunote.domain.editor.DeletePageFailureException
import com.starpiece.docunote.domain.editor.ExecutionOutcome
import com.starpiece.docunote.domain.editor.OverlayAddResult
import com.starpiece.docunote.domain.document.exception.DomainInvariantViolation
import com.starpiece.docunote.domain.document.model.PageId
import com.starpiece.docunote.domain.layout.exception.MergeFailureException
import com.starpiece.docunote.domain.layout.exception.PromotionFailureException
import com.starpiece.docunote.domain.layout.exception.SplitFailureException
import org.junit.Test

/**
 * [editorOutcomeMessage] 순수 함수 단위 테스트 — Snackbar 표시 문구 산출 SSoT 를 Compose
 * 호스팅 없이 직접 검증한다(production 이 소비하는 함수를 그대로 호출 — forward replica 아님).
 *
 * 성공/무해 outcome 은 null(무음)을 반환해 과잉 알림 회귀를 차단하고, 실패 outcome 은 정해진
 * 접두 문구로 시작함을 봉인한다(P9 — 최상위 `PromotionFailed` 의 "페이지 격상 실패" 문구 정정 포함).
 */
class EditorOutcomeMessageTest {

    @Test
    fun `OverlayAdded PromotionFailed — 손글씨도형 추가 실패 문구`() {
        val cause = PromotionFailureException(message = "promotion aborted at stage 6")
        val outcome = ExecutionOutcome.OverlayAdded(OverlayAddResult.PromotionFailed(cause))

        val message = editorOutcomeMessage(outcome)

        assertThat(message).isNotNull()
        assertThat(message!!).startsWith("손글씨/도형 추가 실패")
    }

    @Test
    fun `OverlayAdded PromotedAndAdded — 성공은 무음 null`() {
        val outcome = ExecutionOutcome.OverlayAdded(
            OverlayAddResult.PromotedAndAdded(promotedPageId = PageId.generate())
        )

        assertThat(editorOutcomeMessage(outcome)).isNull()
    }

    @Test
    fun `OverlayAdded AddedToPermanent — 성공은 무음 null`() {
        val outcome = ExecutionOutcome.OverlayAdded(OverlayAddResult.AddedToPermanent)

        assertThat(editorOutcomeMessage(outcome)).isNull()
    }

    @Test
    fun `최상위 PromotionFailed — 페이지 격상 실패 문구 (P9 정정 봉인)`() {
        val cause = PromotionFailureException(message = "promotion aborted at stage 6")
        val outcome = ExecutionOutcome.PromotionFailed(cause)

        val message = editorOutcomeMessage(outcome)

        assertThat(message).isNotNull()
        assertThat(message!!).startsWith("페이지 격상 실패")
    }

    @Test
    fun `SplitFailed — 페이지 나누기 실패 문구`() {
        val cause = SplitFailureException(message = "split aborted")
        val outcome = ExecutionOutcome.SplitFailed(cause)

        val message = editorOutcomeMessage(outcome)

        assertThat(message).isNotNull()
        assertThat(message!!).startsWith("페이지 나누기 실패")
    }

    @Test
    fun `MergeFailed — 페이지 합치기 실패 문구`() {
        val cause = MergeFailureException(message = "merge aborted")
        val outcome = ExecutionOutcome.MergeFailed(cause)

        val message = editorOutcomeMessage(outcome)

        assertThat(message).isNotNull()
        assertThat(message!!).startsWith("페이지 합치기 실패")
    }

    @Test
    fun `DeletePageFailed — 페이지 삭제 실패 문구`() {
        val cause = DeletePageFailureException(
            message = "DeletePage failed validation: Invariant I-D7 violation",
            cause = DomainInvariantViolation(message = "duplicate ParagraphId", invariantId = "I-D7")
        )
        val outcome = ExecutionOutcome.DeletePageFailed(cause)

        val message = editorOutcomeMessage(outcome)

        assertThat(message).isNotNull()
        assertThat(message!!).startsWith("페이지 삭제 실패")
    }

    @Test
    fun `무해 outcome 전부 — null 무음`() {
        assertThat(editorOutcomeMessage(ExecutionOutcome.Success)).isNull()
        assertThat(editorOutcomeMessage(ExecutionOutcome.BackspaceNoOp(reason = "empty document"))).isNull()
        assertThat(editorOutcomeMessage(ExecutionOutcome.SelectionClamped(reason = "out of range"))).isNull()
        assertThat(editorOutcomeMessage(ExecutionOutcome.NoOp(reason = "no-op command"))).isNull()
        assertThat(editorOutcomeMessage(null)).isNull()
    }
}
