package com.starpiece.typen.domain.library.model

import com.google.common.truth.Truth.assertThat
import com.starpiece.typen.core.document.exception.DomainInvariantViolation
import com.starpiece.typen.core.document.version.TypenFormatVersion
import com.starpiece.typen.core.document.exception.CorruptedContainerException
import com.starpiece.typen.core.document.exception.DeserializationException
import com.starpiece.typen.core.document.exception.FileNotFoundException
import com.starpiece.typen.core.document.exception.IOException
import com.starpiece.typen.core.document.exception.InsufficientStorageException
import com.starpiece.typen.core.document.exception.InputTooLargeException
import com.starpiece.typen.core.document.exception.InvalidTypenFormatException
import com.starpiece.typen.core.document.exception.InvalidDocumentException
import com.starpiece.typen.core.document.exception.SerializationException
import com.starpiece.typen.core.document.exception.UnsupportedFormatVersionException
import org.junit.Test

/** [SaveFailureReason.from] 분류 · [SaveFailureKind.fromName] 되읽기의 단위 계약 (ADR-0189). */
class SaveFailureReasonTest {

    @Test
    fun from_insufficientStorage_classifiesAsInsufficientStorage() {
        val reason = SaveFailureReason.from(InsufficientStorageException("full: /data/x.typen", java.io.IOException("ENOSPC")))

        assertThat(reason).isEqualTo(
            SaveFailureReason(SaveFailureKind.INSUFFICIENT_STORAGE, "InsufficientStorageException ← IOException"),
        )
    }

    @Test
    fun from_domainIoAndFileNotFound_classifyAsWriteFailed() {
        assertThat(SaveFailureReason.from(IOException("move failed: /data/x.typen")).kind).isEqualTo(SaveFailureKind.WRITE_FAILED)
        assertThat(SaveFailureReason.from(FileNotFoundException("/data/x.typen")).kind).isEqualTo(SaveFailureKind.WRITE_FAILED)
    }

    @Test
    fun from_invalidDocument_classifiesAsInvalidDocument_keepingInvariantId() {
        val cause = InvalidDocumentException(
            "Cannot save invalid document. Document ID: DocumentId(raw=abc)",
            DomainInvariantViolation(message = "I-PP3 violated", invariantId = "I-PP3"),
        )

        assertThat(SaveFailureReason.from(cause))
            .isEqualTo(SaveFailureReason(SaveFailureKind.INVALID_DOCUMENT, "InvalidDocumentException ← I-PP3"))
    }

    @Test
    fun from_serializationAndContainerAndNonDocumentFailures_classifyAsInternal() {
        assertThat(SaveFailureReason.from(SerializationException("x")).kind).isEqualTo(SaveFailureKind.INTERNAL)
        assertThat(SaveFailureReason.from(CorruptedContainerException("x")).kind).isEqualTo(SaveFailureKind.INTERNAL)
        assertThat(SaveFailureReason.from(IllegalStateException("x")).kind).isEqualTo(SaveFailureKind.INTERNAL)
    }

    @Test
    fun from_deserializationAndFormatAndVersionFailures_classifyAsInternal() {
        assertThat(SaveFailureReason.from(DeserializationException("x")).kind).isEqualTo(SaveFailureKind.INTERNAL)
        assertThat(SaveFailureReason.from(InvalidTypenFormatException(InvalidTypenFormatException.Reason.NOT_A_ZIP)).kind)
            .isEqualTo(SaveFailureKind.INTERNAL)
        assertThat(
            SaveFailureReason.from(
                UnsupportedFormatVersionException(requiredMajor = 2, actualVersion = TypenFormatVersion(3, 0)),
            ).kind,
        ).isEqualTo(SaveFailureKind.INTERNAL)
    }

    @Test
    fun from_inputTooLarge_classifiesAsInternal() {
        // 저장 경로는 이 예외를 던지지 않는다 — Import 게이트 전용. exhaustive 분류에서 형식 예외와 같은 자리
        val cause = InputTooLargeException(InputTooLargeException.Limit.ENTRY_SIZE, "x")
        assertThat(SaveFailureReason.from(cause))
            .isEqualTo(SaveFailureReason(SaveFailureKind.INTERNAL, "InputTooLargeException"))
    }

    @Test
    fun targetAbsent_hasNoDiagnostic() {
        assertThat(SaveFailureReason.TARGET_ABSENT).isEqualTo(SaveFailureReason(SaveFailureKind.TARGET_ABSENT, null))
    }

    @Test
    fun fromName_knownNameRoundTrips_unknownOrMissingIsUnknown() {
        SaveFailureKind.entries.forEach { assertThat(SaveFailureKind.fromName(it.name)).isEqualTo(it) }
        assertThat(SaveFailureKind.fromName(null)).isEqualTo(SaveFailureKind.UNKNOWN)
        assertThat(SaveFailureKind.fromName("FUTURE_KIND")).isEqualTo(SaveFailureKind.UNKNOWN)
        assertThat(SaveFailureKind.fromName("write_failed")).isEqualTo(SaveFailureKind.UNKNOWN)
    }
}
