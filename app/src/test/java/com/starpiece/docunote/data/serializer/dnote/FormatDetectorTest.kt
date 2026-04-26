package com.starpiece.docunote.data.serializer.dnote

import com.google.common.truth.Truth.assertThat
import com.starpiece.docunote.domain.exception.InvalidDnoteFormatException
import org.junit.Test
import org.junit.function.ThrowingRunnable
import java.io.ByteArrayInputStream
import java.io.FilterInputStream
import java.io.InputStream

/**
 * [FormatDetector] 단위 테스트.
 *
 * 검증 범위:
 * 1. [FormatDetector.detectByExtension] - 확장자 기반 식별 (E1~E9)
 * 2. [FormatDetector.detectByMagic] - magic bytes 기반 식별 (M1~M9)
 * 3. [FormatDetector.detect] - 복합 식별 (확장자 우선, magic 폴백) (D1~D5)
 *
 * @see FormatDetector
 * @see FormatDetectorTestFixtures
 */
class FormatDetectorTest {

    // ─────────── detectByExtension (E1~E9) ───────────

    @Test
    fun `E1 - dnote 확장자는 DNOTE`() {
        assertThat(FormatDetector.detectByExtension("test.dnote"))
            .isEqualTo(DocumentFormat.DNOTE)
    }

    @Test
    fun `E2 - 대소문자 무관 dnote 확장자`() {
        assertThat(FormatDetector.detectByExtension("test.DNOTE"))
            .isEqualTo(DocumentFormat.DNOTE)
        assertThat(FormatDetector.detectByExtension("test.Dnote"))
            .isEqualTo(DocumentFormat.DNOTE)
        assertThat(FormatDetector.detectByExtension("test.dNoTe"))
            .isEqualTo(DocumentFormat.DNOTE)
    }

    @Test
    fun `E3 - json 확장자는 UNKNOWN`() {
        assertThat(FormatDetector.detectByExtension("test.json"))
            .isEqualTo(DocumentFormat.UNKNOWN)
    }

    @Test
    fun `E4 - 확장자 없는 파일은 UNKNOWN`() {
        assertThat(FormatDetector.detectByExtension("test"))
            .isEqualTo(DocumentFormat.UNKNOWN)
    }

    @Test
    fun `E5 - 절대 경로 dnote는 DNOTE`() {
        assertThat(FormatDetector.detectByExtension("/sdcard/Documents/test.dnote"))
            .isEqualTo(DocumentFormat.DNOTE)
    }

    @Test
    fun `E6 - content URI dnote는 DNOTE`() {
        assertThat(
            FormatDetector.detectByExtension(
                "content://com.android.providers/document/test.dnote"
            )
        ).isEqualTo(DocumentFormat.DNOTE)
    }

    @Test
    fun `E7 - 빈 문자열은 UNKNOWN`() {
        assertThat(FormatDetector.detectByExtension(""))
            .isEqualTo(DocumentFormat.UNKNOWN)
    }

    @Test
    fun `E8 - dot로 시작하는 파일은 UNKNOWN (hidden file 간주)`() {
        assertThat(FormatDetector.detectByExtension(".dnote"))
            .isEqualTo(DocumentFormat.UNKNOWN)
    }

    @Test
    fun `E9 - 다중 dot 파일은 마지막 dot 이후만 확장자로 간주`() {
        assertThat(FormatDetector.detectByExtension("my.test.dnote"))
            .isEqualTo(DocumentFormat.DNOTE)
        assertThat(FormatDetector.detectByExtension("my.dnote.json"))
            .isEqualTo(DocumentFormat.UNKNOWN)
    }

    @Test
    fun `E10 - dot로 끝나는 파일은 UNKNOWN`() {
        assertThat(FormatDetector.detectByExtension("test."))
            .isEqualTo(DocumentFormat.UNKNOWN)
    }

    // ─────────── detectByMagic (M1~M9) ───────────

    @Test
    fun `M1 - 정상 dnote ZIP은 DNOTE`() {
        // Given
        val bytes = FormatDetectorTestFixtures.createValidDnoteBytes()
        val input = ByteArrayInputStream(bytes)

        // When
        val result = FormatDetector.detectByMagic(input)

        // Then
        assertThat(result).isEqualTo(DocumentFormat.DNOTE)
    }

    @Test
    fun `M2 - 빈 파일은 EMPTY_FILE`() {
        // Given
        val input = ByteArrayInputStream(byteArrayOf())

        // When/Then
        val exception = assertThrows(InvalidDnoteFormatException::class.java) {
            FormatDetector.detectByMagic(input)
        }
        assertThat(exception.reason).isEqualTo(InvalidDnoteFormatException.Reason.EMPTY_FILE)
    }

    @Test
    fun `M3 - 4 bytes 미만은 EMPTY_FILE`() {
        // Given
        val input = ByteArrayInputStream(byteArrayOf(0x50, 0x4B))

        // When/Then
        val exception = assertThrows(InvalidDnoteFormatException::class.java) {
            FormatDetector.detectByMagic(input)
        }
        assertThat(exception.reason).isEqualTo(InvalidDnoteFormatException.Reason.EMPTY_FILE)
    }

    @Test
    fun `M4 - ZIP 헤더 없는 텍스트는 NOT_A_ZIP`() {
        // Given
        val input = ByteArrayInputStream("Hello, world!".toByteArray())

        // When/Then
        val exception = assertThrows(InvalidDnoteFormatException::class.java) {
            FormatDetector.detectByMagic(input)
        }
        assertThat(exception.reason).isEqualTo(InvalidDnoteFormatException.Reason.NOT_A_ZIP)
    }

    @Test
    fun `M5 - 첫 entry가 mimetype이 아니면 MISSING_MIMETYPE_ENTRY`() {
        // Given
        val bytes = FormatDetectorTestFixtures.createMissingMimetypeBytes()
        val input = ByteArrayInputStream(bytes)

        // When/Then
        val exception = assertThrows(InvalidDnoteFormatException::class.java) {
            FormatDetector.detectByMagic(input)
        }
        assertThat(exception.reason)
            .isEqualTo(InvalidDnoteFormatException.Reason.MISSING_MIMETYPE_ENTRY)
    }

    @Test
    fun `M6 - mimetype 내용이 EPUB MIME이면 MIMETYPE_CONTENT_MISMATCH`() {
        // Given
        val bytes = FormatDetectorTestFixtures.createMimetypeMismatchBytes("application/epub+zip")
        val input = ByteArrayInputStream(bytes)

        // When/Then
        val exception = assertThrows(InvalidDnoteFormatException::class.java) {
            FormatDetector.detectByMagic(input)
        }
        assertThat(exception.reason)
            .isEqualTo(InvalidDnoteFormatException.Reason.MIMETYPE_CONTENT_MISMATCH)
    }

    @Test
    fun `M7 - mimetype 끝에 LF 개행이 있어도 DNOTE (trimEnd 적용)`() {
        // Given
        val bytes = FormatDetectorTestFixtures.createValidDnoteBytesWithTrailingNewline()
        val input = ByteArrayInputStream(bytes)

        // When
        val result = FormatDetector.detectByMagic(input)

        // Then
        assertThat(result).isEqualTo(DocumentFormat.DNOTE)
    }

    @Test
    fun `M8 - ByteArrayInputStream (mark 지원) 정상 동작`() {
        // Given
        val bytes = FormatDetectorTestFixtures.createValidDnoteBytes()
        val input = ByteArrayInputStream(bytes)
        assertThat(input.markSupported()).isTrue() // mark 지원 경로 검증

        // When
        val result = FormatDetector.detectByMagic(input)

        // Then
        assertThat(result).isEqualTo(DocumentFormat.DNOTE)
    }

    @Test
    fun `M9 - mark 미지원 stream도 정상 동작 (BufferedInputStream 자동 래핑)`() {
        // Given: mark를 지원하지 않는 InputStream wrapper
        val bytes = FormatDetectorTestFixtures.createValidDnoteBytes()
        val noMarkInput = NoMarkInputStream(ByteArrayInputStream(bytes))
        assertThat(noMarkInput.markSupported()).isFalse() // mark 미지원 경로 검증

        // When
        val result = FormatDetector.detectByMagic(noMarkInput)

        // Then
        assertThat(result).isEqualTo(DocumentFormat.DNOTE)
    }

    // ─────────── detect (복합) (D1~D5) ───────────

    @Test
    fun `D1 - 확장자 dnote는 magic 미검사하고 즉시 DNOTE`() {
        // Given
        val bytes = FormatDetectorTestFixtures.createValidDnoteBytes()
        val input = ByteArrayInputStream(bytes)

        // When
        val result = FormatDetector.detect("test.dnote", input)

        // Then
        assertThat(result).isEqualTo(DocumentFormat.DNOTE)
    }

    @Test
    fun `D2 - 확장자 json이지만 실제 dnote ZIP이면 magic 폴백으로 DNOTE`() {
        // Given: 사용자가 .json으로 명명한 .dnote 파일
        val bytes = FormatDetectorTestFixtures.createValidDnoteBytes()
        val input = ByteArrayInputStream(bytes)

        // When
        val result = FormatDetector.detect("test.json", input)

        // Then
        assertThat(result).isEqualTo(DocumentFormat.DNOTE)
    }

    @Test
    fun `D3 - 확장자 dnote는 magic이 깨져도 DNOTE 반환 (확장자 신뢰)`() {
        // Given: .dnote 확장자 + ZIP 아닌 내용 (Defense in Depth는 DnoteDocumentSerializer 책임)
        val input = ByteArrayInputStream("Hello".toByteArray())

        // When
        val result = FormatDetector.detect("test.dnote", input)

        // Then: 확장자 신뢰 정책에 따라 DNOTE 반환 (P2 정책)
        assertThat(result).isEqualTo(DocumentFormat.DNOTE)
    }

    @Test
    fun `D4 - 확장자 없으면 magic 검증 진입 (정상 dnote ZIP)`() {
        // Given: 확장자 없는 파일 + 정상 dnote ZIP 내용
        val bytes = FormatDetectorTestFixtures.createValidDnoteBytes()
        val input = ByteArrayInputStream(bytes)

        // When
        val result = FormatDetector.detect("", input)

        // Then
        assertThat(result).isEqualTo(DocumentFormat.DNOTE)
    }

    @Test
    fun `D5 - 확장자 unknown + ZIP 아닌 내용은 InvalidDnoteFormatException throw`() {
        // Given
        val input = ByteArrayInputStream("Hello".toByteArray())

        // When/Then
        val exception = assertThrows(InvalidDnoteFormatException::class.java) {
            FormatDetector.detect("test", input)
        }
        assertThat(exception.reason).isEqualTo(InvalidDnoteFormatException.Reason.NOT_A_ZIP)
    }

    // ─────────── 헬퍼 ───────────

    /**
     * mark/reset을 지원하지 않는 InputStream wrapper.
     *
     * [FormatDetector]가 [java.io.BufferedInputStream]으로 자동 래핑하는 경로를
     * 검증하기 위해 사용.
     */
    private class NoMarkInputStream(delegate: InputStream) : FilterInputStream(delegate) {
        override fun markSupported(): Boolean = false
    }

    /**
     * JUnit 4용 assertThrows 헬퍼 (Truth 친화).
     */
    private inline fun <reified T : Throwable> assertThrows(
        expected: Class<T>,
        runnable: ThrowingRunnable
    ): T {
        return org.junit.Assert.assertThrows(expected, runnable)
    }
}
