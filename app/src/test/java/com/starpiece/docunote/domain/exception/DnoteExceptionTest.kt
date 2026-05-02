package com.starpiece.docunote.domain.exception

import com.google.common.truth.Truth.assertThat
import com.starpiece.docunote.domain.document.version.DnoteFormatVersion
import org.junit.Test

/**
 * [InvalidDnoteFormatException], [CorruptedContainerException],
 * [UnsupportedFormatVersionException] 단위 테스트.
 *
 * 검증 항목:
 * - Reason 별 한국어 메시지 자동 생성
 * - cause 체이닝 보존 (stack trace 추적성)
 * - DocumentException 계층 호환성 (instanceOf 검증)
 * - UnsupportedFormatVersionException 메시지 자동 포맷팅
 *
 * @see InvalidDnoteFormatException
 * @see CorruptedContainerException
 * @see UnsupportedFormatVersionException
 */
class DnoteExceptionTest {

    // ─────────── InvalidDnoteFormatException ───────────

    @Test
    fun `InvalidDnoteFormatException - 각 Reason별 메시지 생성 및 reason 보존`() {
        // NOT_A_ZIP
        val notAZip = InvalidDnoteFormatException(InvalidDnoteFormatException.Reason.NOT_A_ZIP)
        assertThat(notAZip.reason).isEqualTo(InvalidDnoteFormatException.Reason.NOT_A_ZIP)
        assertThat(notAZip.message).isEqualTo("유효한 .dnote 파일이 아닙니다 (ZIP 형식이 아님)")

        // EMPTY_FILE
        val emptyFile = InvalidDnoteFormatException(InvalidDnoteFormatException.Reason.EMPTY_FILE)
        assertThat(emptyFile.reason).isEqualTo(InvalidDnoteFormatException.Reason.EMPTY_FILE)
        assertThat(emptyFile.message).isEqualTo("유효한 .dnote 파일이 아닙니다 (빈 파일 또는 ZIP 헤더 부족)")

        // MISSING_MIMETYPE_ENTRY
        val missingMimetype = InvalidDnoteFormatException(
            InvalidDnoteFormatException.Reason.MISSING_MIMETYPE_ENTRY
        )
        assertThat(missingMimetype.reason)
            .isEqualTo(InvalidDnoteFormatException.Reason.MISSING_MIMETYPE_ENTRY)
        assertThat(missingMimetype.message)
            .isEqualTo("유효한 .dnote 파일이 아닙니다 (mimetype 항목 누락)")

        // MIMETYPE_CONTENT_MISMATCH
        val mimetypeMismatch = InvalidDnoteFormatException(
            InvalidDnoteFormatException.Reason.MIMETYPE_CONTENT_MISMATCH
        )
        assertThat(mimetypeMismatch.reason)
            .isEqualTo(InvalidDnoteFormatException.Reason.MIMETYPE_CONTENT_MISMATCH)
        assertThat(mimetypeMismatch.message)
            .isEqualTo("유효한 .dnote 파일이 아닙니다 (다른 형식의 ZIP 파일)")
    }

    @Test
    fun `InvalidDnoteFormatException - cause 체이닝 보존`() {
        // Given
        val rootCause = java.util.zip.ZipException("invalid header")

        // When
        val exception = InvalidDnoteFormatException(
            InvalidDnoteFormatException.Reason.NOT_A_ZIP,
            cause = rootCause
        )

        // Then
        assertThat(exception.cause).isSameInstanceAs(rootCause)
        assertThat(exception.cause?.message).isEqualTo("invalid header")
    }

    @Test
    fun `InvalidDnoteFormatException - DocumentException 자식 클래스`() {
        // When
        val exception = InvalidDnoteFormatException(
            InvalidDnoteFormatException.Reason.NOT_A_ZIP
        )

        // Then
        assertThat(exception).isInstanceOf(DocumentException::class.java)
    }

    // ─────────── CorruptedContainerException ───────────

    @Test
    fun `CorruptedContainerException - 메시지 및 cause 보관`() {
        // Given
        val rootCause = java.io.IOException("EOF reading entry data")

        // When
        val exception = CorruptedContainerException(
            "ZIP 컨테이너가 손상되었습니다",
            cause = rootCause
        )

        // Then
        assertThat(exception.message).isEqualTo("ZIP 컨테이너가 손상되었습니다")
        assertThat(exception.cause).isSameInstanceAs(rootCause)
        assertThat(exception).isInstanceOf(DocumentException::class.java)
    }

    // ─────────── UnsupportedFormatVersionException ───────────

    @Test
    fun `UnsupportedFormatVersionException - 프로퍼티 및 메시지 자동 생성`() {
        // Given
        val actualVersion = DnoteFormatVersion(2, 5)

        // When
        val exception = UnsupportedFormatVersionException(
            requiredMajor = 1,
            actualVersion = actualVersion
        )

        // Then
        assertThat(exception.requiredMajor).isEqualTo(1)
        assertThat(exception.actualVersion).isEqualTo(actualVersion)
        assertThat(exception.message)
            .isEqualTo("지원하지 않는 .dnote 형식 버전입니다 (앱: 1.x, 파일: 2.5)")
    }

    @Test
    fun `UnsupportedFormatVersionException - DocumentException 자식 클래스`() {
        // When
        val exception = UnsupportedFormatVersionException(
            requiredMajor = 1,
            actualVersion = DnoteFormatVersion(2, 0)
        )

        // Then
        assertThat(exception).isInstanceOf(DocumentException::class.java)
    }

    @Test
    fun `Reason enum - when 표현식 exhaustive 검증`() {
        // 신규 Reason 추가 시 컴파일 에러로 감지하는 self-doc 테스트.
        // 본 테스트가 컴파일된다면 모든 Reason이 처리되었음을 보증.
        for (reason in InvalidDnoteFormatException.Reason.values()) {
            val exception = InvalidDnoteFormatException(reason)
            val message: String = when (exception.reason) {
                InvalidDnoteFormatException.Reason.NOT_A_ZIP -> "not a zip"
                InvalidDnoteFormatException.Reason.EMPTY_FILE -> "empty"
                InvalidDnoteFormatException.Reason.MISSING_MIMETYPE_ENTRY -> "missing mimetype"
                InvalidDnoteFormatException.Reason.MIMETYPE_CONTENT_MISMATCH -> "mismatch"
            }
            assertThat(message).isNotEmpty()
        }
    }
}
