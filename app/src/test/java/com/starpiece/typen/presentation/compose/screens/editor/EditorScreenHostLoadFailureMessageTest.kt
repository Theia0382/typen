package com.starpiece.typen.presentation.compose.screens.editor

import com.google.common.truth.Truth.assertThat
import com.starpiece.typen.core.document.exception.CorruptedContainerException
import com.starpiece.typen.core.document.exception.DeserializationException
import com.starpiece.typen.core.document.exception.DomainInvariantViolation
import com.starpiece.typen.core.document.exception.FileNotFoundException
import com.starpiece.typen.core.document.exception.IOException
import com.starpiece.typen.core.document.exception.UnsupportedFormatVersionException
import com.starpiece.typen.core.document.version.TypenFormatVersion
import org.junit.Test

/**
 * [formatLoadFailureReason] 단위 테스트 — 로드 실패 다이얼로그 · 복구 modal 열기 실패 줄의 문면.
 *
 * 상세 표면이라 `문서 열기 실패: {사유} (진단: {코드})` 다(ADR-0189). 사유는 원인 사슬에서 가장 구체적인
 * 분류로 고르고, 진단 코드는 원인 사슬의 클래스 이름 · 불변식 ID 만 싣는다 — 예외 메시지(절대 경로 · 문서
 * ID)는 싣지 않는다. 문서 저장소는 역직렬화 단계의 실패를 `DeserializationException` 으로 감싸 내보내므로
 * 대부분의 경우를 그 감싼 형태로 잰다.
 */
class EditorScreenHostLoadFailureMessageTest {

    /** 불변식 위반(감싼 형태) → 구조 검증 실패, invariantId 는 진단 코드에 남는다 */
    @Test
    fun formatLoadFailureReason_wrappedDomainInvariantViolation_keepsInvariantIdInDiagnostic() {
        val violation = DomainInvariantViolation(
            message = "Invariant I-PP3 violation: last EphemeralPage.flowRange does not reach end of parent flow",
            invariantId = "I-PP3",
        )
        val wrapped = DeserializationException("Failed to deserialize document: /path/doc.typen", violation)

        assertThat(formatLoadFailureReason(wrapped))
            .isEqualTo("문서 열기 실패: 문서 구조 검증에 실패했습니다 (진단: DeserializationException ← I-PP3)")
    }

    /** 불변식 위반이 사슬 최상위 자체인 경우도 같다 */
    @Test
    fun formatLoadFailureReason_directDomainInvariantViolation_keepsInvariantIdInDiagnostic() {
        val violation = DomainInvariantViolation(message = "Invariant I-D2 violation", invariantId = "I-D2")

        assertThat(formatLoadFailureReason(violation))
            .isEqualTo("문서 열기 실패: 문서 구조 검증에 실패했습니다 (진단: I-D2)")
    }

    /** 컨테이너 손상(감싼 형태) → 손상, 메시지의 경로는 싣지 않는다 */
    @Test
    fun formatLoadFailureReason_corruptedContainer_showsCorruptedWithoutPath() {
        val wrapped = DeserializationException(
            "Failed to deserialize document: /data/user/0/x/files/library/a.typen",
            CorruptedContainerException(".typen 컨테이너가 잘려 있습니다 (EOF)"),
        )

        assertThat(formatLoadFailureReason(wrapped))
            .isEqualTo("문서 열기 실패: 문서 파일이 손상되었습니다 (진단: DeserializationException ← CorruptedContainerException)")
    }

    /** 원인 없는 역직렬화 실패 → 손상 */
    @Test
    fun formatLoadFailureReason_bareDeserializationFailure_showsCorrupted() {
        val cause = DeserializationException("Failed to deserialize document: /path/doc.typen", RuntimeException("corrupt zip"))

        assertThat(formatLoadFailureReason(cause))
            .isEqualTo("문서 열기 실패: 문서 파일이 손상되었습니다 (진단: DeserializationException ← RuntimeException)")
    }

    /** 더 새로운 형식 버전 → 새 버전 앱 문면 */
    @Test
    fun formatLoadFailureReason_unsupportedFormatVersion_showsNewerVersionText() {
        val wrapped = DeserializationException(
            "Failed to deserialize document: /path/doc.typen",
            UnsupportedFormatVersionException(requiredMajor = 2, actualVersion = TypenFormatVersion(3, 0)),
        )

        assertThat(formatLoadFailureReason(wrapped)).startsWith("문서 열기 실패: 더 새로운 버전의 앱에서 만든 문서입니다 (진단: ")
    }

    /** 파일 없음 · 읽기 실패 → 각자의 문면 */
    @Test
    fun formatLoadFailureReason_fileNotFoundAndReadFailure_showDistinctTexts() {
        assertThat(formatLoadFailureReason(FileNotFoundException("Document not found: /path/doc.typen")))
            .isEqualTo("문서 열기 실패: 문서 파일을 찾을 수 없습니다 (진단: FileNotFoundException)")
        assertThat(formatLoadFailureReason(IOException("Failed to read file: /path/doc.typen")))
            .isEqualTo("문서 열기 실패: 문서 파일을 읽지 못했습니다 (진단: IOException)")
    }

    /** 이름 없는 익명 예외 → 원인 미상, 진단 코드 없음 */
    @Test
    fun formatLoadFailureReason_anonymousException_showsUnknownWithoutDiagnostic() {
        val cause = object : RuntimeException("message with /path/doc.typen") {}

        assertThat(formatLoadFailureReason(cause)).isEqualTo("문서 열기 실패: 원인을 알 수 없습니다")
    }
}
