package com.starpiece.typen.presentation.util

import com.google.common.truth.Truth.assertThat
import com.starpiece.typen.core.document.version.TypenFormatVersion
import com.starpiece.typen.core.document.exception.CorruptedContainerException
import com.starpiece.typen.core.document.exception.DeserializationException
import com.starpiece.typen.core.document.exception.DocumentException
import com.starpiece.typen.core.document.exception.FileNotFoundException as DomainFileNotFoundException
import com.starpiece.typen.core.document.exception.IOException as DomainIOException
import com.starpiece.typen.core.document.exception.InputTooLargeException
import com.starpiece.typen.core.document.exception.InsufficientStorageException
import com.starpiece.typen.core.document.exception.InvalidTypenFormatException
import com.starpiece.typen.core.document.exception.InvalidDocumentException
import com.starpiece.typen.core.document.exception.SerializationException
import com.starpiece.typen.core.document.exception.UnsupportedFormatVersionException
import org.junit.Test
import java.io.FileNotFoundException as JavaFileNotFoundException
import java.io.IOException as JavaIOException

private const val FORMAT_REJECTED = "Import 실패: 이 형식은 가져올 수 없습니다 (.typen 파일이 아님)"
private const val NON_FORMAT_FAILURE =
    "Import 실패: 파일을 열 수 없습니다. 기기에 내려받은 후 다시 시도해 주세요"
private const val CORRUPTED_OR_INCOMPATIBLE = "Import 실패: 손상되었거나 호환되지 않는 .typen 파일입니다"
private const val TOO_LARGE = "Import 실패: 파일이 너무 커서 가져올 수 없습니다"
private const val INSUFFICIENT_STORAGE = "Import 실패: 저장 공간이 부족합니다. 공간을 확보한 뒤 다시 시도해 주세요"

/**
 * [importFailureMessage] 단위 테스트.
 *
 * 예외 타입 전건([DocumentException] sealed 하위 10종 + `java.io` 계열 2종 + 일반
 * [RuntimeException])을 입력해 기대 문면과 **독립 리터럴**로 비교한다. 도메인
 * `IOException`/`FileNotFoundException` 과 `java.io` 동명 타입은 FQN import alias 로
 * 구분해 각각 별도 케이스로 검증한다.
 */
class ImportFailureMessagesTest {

    // ① 형식 거부 — InvalidTypenFormatException × Reason 4종

    @Test
    fun invalidTypenFormatException_notAZip_mapsToFormatRejectedMessage() {
        val cause = InvalidTypenFormatException(InvalidTypenFormatException.Reason.NOT_A_ZIP)
        assertThat(importFailureMessage(cause)).isEqualTo(FORMAT_REJECTED)
    }

    @Test
    fun invalidTypenFormatException_emptyFile_mapsToFormatRejectedMessage() {
        val cause = InvalidTypenFormatException(InvalidTypenFormatException.Reason.EMPTY_FILE)
        assertThat(importFailureMessage(cause)).isEqualTo(FORMAT_REJECTED)
    }

    @Test
    fun invalidTypenFormatException_missingMimetypeEntry_mapsToFormatRejectedMessage() {
        val cause =
            InvalidTypenFormatException(InvalidTypenFormatException.Reason.MISSING_MIMETYPE_ENTRY)
        assertThat(importFailureMessage(cause)).isEqualTo(FORMAT_REJECTED)
    }

    @Test
    fun invalidTypenFormatException_mimetypeContentMismatch_mapsToFormatRejectedMessage() {
        val cause =
            InvalidTypenFormatException(InvalidTypenFormatException.Reason.MIMETYPE_CONTENT_MISMATCH)
        assertThat(importFailureMessage(cause)).isEqualTo(FORMAT_REJECTED)
    }

    // ② 비형식 실패 — core.document.exception 3종

    @Test
    fun domainIOException_mapsToNonFormatFailureMessage() {
        val cause = DomainIOException("disk error")
        assertThat(importFailureMessage(cause)).isEqualTo(NON_FORMAT_FAILURE)
    }

    @Test
    fun domainFileNotFoundException_mapsToNonFormatFailureMessage() {
        val cause = DomainFileNotFoundException("not found")
        assertThat(importFailureMessage(cause)).isEqualTo(NON_FORMAT_FAILURE)
    }

    @Test
    fun insufficientStorageException_mapsToInsufficientStorageMessage() {
        val cause = InsufficientStorageException("no space")
        assertThat(importFailureMessage(cause)).isEqualTo(INSUFFICIENT_STORAGE)
    }

    // ③ 손상/비호환 — 잔여 DocumentException 5종

    @Test
    fun corruptedContainerException_mapsToCorruptedOrIncompatibleMessage() {
        val cause = CorruptedContainerException("missing part")
        assertThat(importFailureMessage(cause)).isEqualTo(CORRUPTED_OR_INCOMPATIBLE)
    }

    @Test
    fun deserializationException_mapsToCorruptedOrIncompatibleMessage() {
        val cause = DeserializationException("bad json")
        assertThat(importFailureMessage(cause)).isEqualTo(CORRUPTED_OR_INCOMPATIBLE)
    }

    @Test
    fun invalidDocumentException_mapsToCorruptedOrIncompatibleMessage() {
        val cause = InvalidDocumentException("invalid structure")
        assertThat(importFailureMessage(cause)).isEqualTo(CORRUPTED_OR_INCOMPATIBLE)
    }

    @Test
    fun unsupportedFormatVersionException_mapsToCorruptedOrIncompatibleMessage() {
        val cause = UnsupportedFormatVersionException(
            requiredMajor = 2,
            actualVersion = TypenFormatVersion(major = 3, minor = 0),
        )
        assertThat(importFailureMessage(cause)).isEqualTo(CORRUPTED_OR_INCOMPATIBLE)
    }

    @Test
    fun serializationException_mapsToCorruptedOrIncompatibleMessage() {
        val cause = SerializationException("cannot serialize")
        assertThat(importFailureMessage(cause)).isEqualTo(CORRUPTED_OR_INCOMPATIBLE)
    }

    // ④ else 폴백 — DocumentException 계열 밖 (java.io FQN 구분 + 일반 RuntimeException)

    @Test
    fun javaIoIOException_mapsToNonFormatFailureMessage() {
        val cause = JavaIOException("stream closed")
        assertThat(importFailureMessage(cause)).isEqualTo(NON_FORMAT_FAILURE)
    }

    @Test
    fun javaIoFileNotFoundException_mapsToNonFormatFailureMessage() {
        val cause = JavaFileNotFoundException("no such file")
        assertThat(importFailureMessage(cause)).isEqualTo(NON_FORMAT_FAILURE)
    }

    @Test
    fun genericRuntimeException_mapsToNonFormatFailureMessage() {
        val cause = RuntimeException("unexpected")
        assertThat(importFailureMessage(cause)).isEqualTo(NON_FORMAT_FAILURE)
    }

    // ④ 너무 큼 — Import 게이트의 기술 상한 초과

    @Test
    fun inputTooLargeException_mapsToTooLargeMessage() {
        val cause = InputTooLargeException(InputTooLargeException.Limit.EAGER_TOTAL, "eager")
        assertThat(importFailureMessage(cause)).isEqualTo(TOO_LARGE)
    }

    @Test
    fun outOfMemoryError_mapsToTooLargeMessage() {
        // 진입점은 Throwable 을 잡는다 — 게이트 상한 아래에서도 이 기기의 메모리에 올리지 못한 입력
        assertThat(importFailureMessage(OutOfMemoryError("Java heap space"))).isEqualTo(TOO_LARGE)
    }

    // 전건 사상 단정 — DocumentException 하위 10종 전부가 알려진 리터럴 중 하나로 사상됨
    //
    // 전건 고정의 실 가드는 production 의 DocumentException exhaustive when
    // (ImportFailureMessages.kt, 컴파일 시점 — 하위 타입 추가 시 분기 누락이 컴파일 에러로
    // 드러난다)이며, 이 테스트는 사상 결과가 알려진 문면 안에 드는지만 고정한다.

    @Test
    fun allDocumentExceptionSubtypes_mapToOneOfTheKnownMessages() {
        val knownMessages = setOf(FORMAT_REJECTED, NON_FORMAT_FAILURE, CORRUPTED_OR_INCOMPATIBLE, TOO_LARGE, INSUFFICIENT_STORAGE)
        val allSubtypes: List<DocumentException> = listOf(
            InvalidTypenFormatException(InvalidTypenFormatException.Reason.NOT_A_ZIP),
            CorruptedContainerException("missing part"),
            UnsupportedFormatVersionException(2, TypenFormatVersion(3, 0)),
            DomainFileNotFoundException("not found"),
            DomainIOException("disk error"),
            InsufficientStorageException("no space"),
            InvalidDocumentException("invalid structure"),
            SerializationException("cannot serialize"),
            DeserializationException("bad json"),
            InputTooLargeException(InputTooLargeException.Limit.ENTRY_COUNT, "count"),
        )

        allSubtypes.forEach { cause ->
            assertThat(importFailureMessage(cause)).isIn(knownMessages)
        }
    }
}
