package com.starpiece.typen.presentation.util

import com.google.common.truth.Truth.assertThat
import com.starpiece.typen.core.document.exception.DeserializationException
import com.starpiece.typen.core.document.exception.DomainInvariantViolation
import com.starpiece.typen.core.document.exception.InvalidTypenFormatException
import com.starpiece.typen.core.document.exception.InvalidDocumentException
import com.starpiece.typen.domain.library.model.SaveFailureKind
import org.junit.Test

/** 저장 · 로드 실패 사유 문면 사상의 단위 계약 — 분류별 고정 한국어 문구 (ADR-0189). */
class DocumentFailureMessagesTest {

    @Test
    fun saveFailureReasonText_everyKindHasFixedText() {
        val expected = mapOf(
            SaveFailureKind.INSUFFICIENT_STORAGE to "저장 공간이 부족합니다",
            SaveFailureKind.WRITE_FAILED to "파일을 쓰지 못했습니다",
            SaveFailureKind.INVALID_DOCUMENT to "문서 구조 검증에 실패했습니다",
            SaveFailureKind.INTERNAL to "앱 내부 오류가 발생했습니다",
            SaveFailureKind.TARGET_ABSENT to "문서가 삭제되어 저장할 수 없습니다",
            SaveFailureKind.UNKNOWN to "원인을 알 수 없습니다",
        )

        assertThat(SaveFailureKind.entries.associateWith { saveFailureReasonText(it) }).isEqualTo(expected)
    }

    @Test
    fun loadFailureReasonText_invalidDocumentAndFormatRejection() {
        assertThat(loadFailureReasonText(InvalidDocumentException("Document validation failed: /p (I-1: x)")))
            .isEqualTo("문서 구조 검증에 실패했습니다")
        assertThat(loadFailureReasonText(InvalidTypenFormatException(InvalidTypenFormatException.Reason.values().first())))
            .isEqualTo("문서 파일이 손상되었습니다")
    }

    /** 문서 저장소는 역직렬화 실패를 [DeserializationException] 으로 감싸 내보낸다 — 문구는 그 안의 불변식 위반으로 정해진다. */
    @Test
    fun loadFailureReasonText_invariantViolationInsideDeserializationFailure() {
        val violation = DomainInvariantViolation(message = "formula run text", invariantId = "I-R3")
        assertThat(loadFailureReasonText(DeserializationException("Failed to deserialize document", violation)))
            .isEqualTo("문서 구조 검증에 실패했습니다")
        assertThat(loadFailureReasonText(DeserializationException("Failed to deserialize document", IllegalStateException("x"))))
            .isEqualTo("문서 파일이 손상되었습니다")
    }

    @Test
    fun loadFailureReasonText_nonDocumentFailure_isUnknown() {
        assertThat(loadFailureReasonText(IllegalStateException("boom"))).isEqualTo("원인을 알 수 없습니다")
    }

    @Test
    fun withDiagnostic_appendsOnlyWhenPresent() {
        assertThat(withDiagnostic("파일을 쓰지 못했습니다", "IOException")).isEqualTo("파일을 쓰지 못했습니다 (진단: IOException)")
        assertThat(withDiagnostic("파일을 쓰지 못했습니다", null)).isEqualTo("파일을 쓰지 못했습니다")
        assertThat(withDiagnostic("파일을 쓰지 못했습니다", " ")).isEqualTo("파일을 쓰지 못했습니다")
    }
}
