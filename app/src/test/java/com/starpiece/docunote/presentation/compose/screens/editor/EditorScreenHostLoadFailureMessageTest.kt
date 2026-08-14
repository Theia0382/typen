package com.starpiece.docunote.presentation.compose.screens.editor

import com.google.common.truth.Truth.assertThat
import com.starpiece.docunote.domain.document.exception.DomainInvariantViolation
import com.starpiece.docunote.domain.exception.DeserializationException
import org.junit.Test

/**
 * [formatLoadFailureReason] 단위 테스트 — T10 (F9 로드 일원화 진단성 상쇄 처분의 실증).
 *
 * `DocumentRepository.loadDocument` 경유 로드는 domain 검증 실패를
 * `DeserializationException(cause = DomainInvariantViolation)` 으로 wrap 한다
 * (`LocalDocumentRepository.loadDocument`). 이 cause chain 에서 `invariantId` 를 복원해
 * 화면 문구에 보존하는지를 [formatLoadFailureReason] 단독으로 검증한다 — Compose 계층
 * 없이도 로드 실패 진단성(invariantId 표출)이 성립함을 확인하는 순수 함수 가드다.
 */
class EditorScreenHostLoadFailureMessageTest {

    /** T10-1: DeserializationException(cause=DomainInvariantViolation) → invariantId 보존 */
    @Test
    fun formatLoadFailureReason_wrappedDomainInvariantViolation_preservesInvariantId() {
        val violation = DomainInvariantViolation(
            message = "Invariant I-PP3 violation: last EphemeralPage.flowRange does not reach end of parent flow",
            invariantId = "I-PP3",
        )
        val wrapped = DeserializationException("Failed to deserialize document: /path/doc.dnote", violation)

        val reason = formatLoadFailureReason(wrapped)

        assertThat(reason).isEqualTo("문서 검증 실패 (I-PP3)")
    }

    /** T10-2: cause chain 최상위에 DomainInvariantViolation 자체가 온 경우도 동일하게 보존 */
    @Test
    fun formatLoadFailureReason_directDomainInvariantViolation_preservesInvariantId() {
        val violation = DomainInvariantViolation(
            message = "Invariant I-D2 violation",
            invariantId = "I-D2",
        )

        val reason = formatLoadFailureReason(violation)

        assertThat(reason).isEqualTo("문서 검증 실패 (I-D2)")
    }

    /** T10-3: cause chain 에 DomainInvariantViolation 이 없으면 일반 메시지로 폴백 */
    @Test
    fun formatLoadFailureReason_noInvariantViolationInChain_fallsBackToGenericMessage() {
        val cause = DeserializationException("Failed to deserialize document: /path/doc.dnote", RuntimeException("corrupt zip"))

        val reason = formatLoadFailureReason(cause)

        assertThat(reason).isEqualTo("문서 열기 실패: ${cause.message}")
    }

    /** T10-4: cause 가 없고 message 도 없는 예외 — 클래스 simpleName 으로 폴백 */
    @Test
    fun formatLoadFailureReason_noMessageNoCause_fallsBackToClassName() {
        val cause = object : RuntimeException() {}

        val reason = formatLoadFailureReason(cause)

        assertThat(reason).isEqualTo("문서 열기 실패: ${cause::class.simpleName}")
    }
}
