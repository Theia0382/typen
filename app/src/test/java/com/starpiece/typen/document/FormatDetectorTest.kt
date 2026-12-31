package com.starpiece.typen.document

import com.google.common.truth.Truth.assertThat
import com.starpiece.typen.document.storage.adapter.typen.testing.FormatDetectorTestFixtures
import org.junit.Test
import org.junit.function.ThrowingRunnable
import java.io.ByteArrayInputStream
import java.io.FilterInputStream
import java.io.InputStream
import com.starpiece.typen.document.storage.adapter.typen.serializer.typen.DefaultFormatDetector

/**
 * [FormatDetector] 단위 테스트.
 *
 * 검증 범위:
 * 1. [FormatDetector.verifyMagic] - magic bytes 기반 식별 (M1~M9)
 * 2. 첫 항목 짧은 읽기 — 첫 항목이 크거나 mimetype 내용 뒤에 꼬리가 붙어도 끝까지 읽기 전에 거부 (F1~F3)
 * 3. [FormatDetector.verifyHead] - 스테이징 복사 앞부분의 조기 판정 (H1~H7)
 *
 * @see FormatDetector
 * @see FormatDetectorTestFixtures
 */
class FormatDetectorTest {

    // ─────────── verifyMagic (M1~M9) ───────────

    @Test
    fun `M1 - 정상 typen ZIP은 통과`() {
        // Given
        val bytes = FormatDetectorTestFixtures.createValidTypenBytes()
        val input = ByteArrayInputStream(bytes)

        // When/Then: 예외 없이 끝난다
        DefaultFormatDetector().verifyMagic(input)
    }

    @Test
    fun `M2 - 빈 파일은 EMPTY_FILE`() {
        // Given
        val input = ByteArrayInputStream(byteArrayOf())

        // When/Then
        val exception = assertThrows(InvalidTypenFormatException::class.java) {
            DefaultFormatDetector().verifyMagic(input)
        }
        assertThat(exception.reason).isEqualTo(InvalidTypenFormatException.Reason.EMPTY_FILE)
    }

    @Test
    fun `M3 - 4 bytes 미만은 EMPTY_FILE`() {
        // Given
        val input = ByteArrayInputStream(byteArrayOf(0x50, 0x4B))

        // When/Then
        val exception = assertThrows(InvalidTypenFormatException::class.java) {
            DefaultFormatDetector().verifyMagic(input)
        }
        assertThat(exception.reason).isEqualTo(InvalidTypenFormatException.Reason.EMPTY_FILE)
    }

    @Test
    fun `M4 - ZIP 헤더 없는 텍스트는 NOT_A_ZIP`() {
        // Given
        val input = ByteArrayInputStream("Hello, world!".toByteArray())

        // When/Then
        val exception = assertThrows(InvalidTypenFormatException::class.java) {
            DefaultFormatDetector().verifyMagic(input)
        }
        assertThat(exception.reason).isEqualTo(InvalidTypenFormatException.Reason.NOT_A_ZIP)
    }

    @Test
    fun `M5 - 첫 entry가 mimetype이 아니면 MISSING_MIMETYPE_ENTRY`() {
        // Given
        val bytes = FormatDetectorTestFixtures.createMissingMimetypeBytes()
        val input = ByteArrayInputStream(bytes)

        // When/Then
        val exception = assertThrows(InvalidTypenFormatException::class.java) {
            DefaultFormatDetector().verifyMagic(input)
        }
        assertThat(exception.reason)
            .isEqualTo(InvalidTypenFormatException.Reason.MISSING_MIMETYPE_ENTRY)
    }

    @Test
    fun `M6 - mimetype 내용이 EPUB MIME이면 MIMETYPE_CONTENT_MISMATCH`() {
        // Given
        val bytes = FormatDetectorTestFixtures.createMimetypeMismatchBytes("application/epub+zip")
        val input = ByteArrayInputStream(bytes)

        // When/Then
        val exception = assertThrows(InvalidTypenFormatException::class.java) {
            DefaultFormatDetector().verifyMagic(input)
        }
        assertThat(exception.reason)
            .isEqualTo(InvalidTypenFormatException.Reason.MIMETYPE_CONTENT_MISMATCH)
    }

    @Test
    fun `M7 - mimetype 끝에 LF 개행이 있어도 통과 (trimEnd 적용)`() {
        // Given
        val bytes = FormatDetectorTestFixtures.createValidTypenBytesWithTrailingNewline()
        val input = ByteArrayInputStream(bytes)

        // When/Then: 예외 없이 끝난다
        DefaultFormatDetector().verifyMagic(input)
    }

    @Test
    fun `M8 - ByteArrayInputStream (mark 지원) 정상 동작`() {
        // Given
        val bytes = FormatDetectorTestFixtures.createValidTypenBytes()
        val input = ByteArrayInputStream(bytes)
        assertThat(input.markSupported()).isTrue() // mark 지원 경로 검증

        // When/Then: 예외 없이 끝난다
        DefaultFormatDetector().verifyMagic(input)
    }

    @Test
    fun `M9 - mark 미지원 stream도 정상 동작 (BufferedInputStream 자동 래핑)`() {
        // Given: mark를 지원하지 않는 InputStream wrapper
        val bytes = FormatDetectorTestFixtures.createValidTypenBytes()
        val noMarkInput = NoMarkInputStream(ByteArrayInputStream(bytes))
        assertThat(noMarkInput.markSupported()).isFalse() // mark 미지원 경로 검증

        // When/Then: 예외 없이 끝난다
        DefaultFormatDetector().verifyMagic(noMarkInput)
    }

    // ─────────── 첫 항목 짧은 읽기 (F1~F3) ───────────

    @Test
    fun `F1 - 첫 entry가 1 MiB 큰 항목이면 내용을 읽기 전에 MISSING_MIMETYPE_ENTRY`() {
        val input = FormatDetectorTestFixtures.CountingInputStream(ByteArrayInputStream(FormatDetectorTestFixtures.createLargeFirstEntryBytes(1_048_576)))

        val exception = assertThrows(InvalidTypenFormatException::class.java) {
            DefaultFormatDetector().verifyMagic(input)
        }

        assertThat(exception.reason).isEqualTo(InvalidTypenFormatException.Reason.MISSING_MIMETYPE_ENTRY)
        assertThat(input.count).isLessThan(65_536L)
    }

    @Test
    fun `F2 - mimetype 내용 뒤에 1 MiB 꼬리가 붙으면 끝까지 읽기 전에 MIMETYPE_CONTENT_MISMATCH`() {
        val input = FormatDetectorTestFixtures.CountingInputStream(ByteArrayInputStream(FormatDetectorTestFixtures.createOversizedMimetypeBytes(1_048_576)))

        val exception = assertThrows(InvalidTypenFormatException::class.java) {
            DefaultFormatDetector().verifyMagic(input)
        }

        assertThat(exception.reason).isEqualTo(InvalidTypenFormatException.Reason.MIMETYPE_CONTENT_MISMATCH)
        assertThat(input.count).isLessThan(65_536L)
    }

    @Test
    fun `F3 - mimetype 내용을 읽는 상한은 vendor MIME 34 바이트 더하기 개행 2 바이트`() {
        // "application/vnd.typen.document+zip" = 34 바이트
        assertThat(DefaultFormatDetector.MIMETYPE_READ_LIMIT).isEqualTo(36)
    }

    // ─────────── verifyHead (H1~H7) ───────────

    @Test
    fun `H1 - 정상 typen 앞 38 바이트는 통과`() {
        val bytes = FormatDetectorTestFixtures.createValidTypenBytes()

        DefaultFormatDetector().verifyHead(bytes, 38, ended = false)
        DefaultFormatDetector().verifyMagic(ByteArrayInputStream(bytes)) // 대조 — 같은 입력의 전체 판정도 통과
    }

    @Test
    fun `H2 - 서명이 다르면 verifyMagic 과 같은 NOT_A_ZIP`() {
        val bytes = "Hello, world! this is not a zip file at all".toByteArray()

        val head = assertThrows(InvalidTypenFormatException::class.java) {
            DefaultFormatDetector().verifyHead(bytes, bytes.size, ended = false)
        }
        val full = assertThrows(InvalidTypenFormatException::class.java) {
            DefaultFormatDetector().verifyMagic(ByteArrayInputStream(bytes))
        }

        assertThat(head.reason).isEqualTo(InvalidTypenFormatException.Reason.NOT_A_ZIP)
        assertThat(full.reason).isEqualTo(head.reason)
    }

    @Test
    fun `H3 - 4 바이트 전에 끝나면 verifyMagic 과 같은 EMPTY_FILE`() {
        val bytes = byteArrayOf(0x50, 0x4B)

        val head = assertThrows(InvalidTypenFormatException::class.java) {
            DefaultFormatDetector().verifyHead(bytes, bytes.size, ended = true)
        }
        val full = assertThrows(InvalidTypenFormatException::class.java) {
            DefaultFormatDetector().verifyMagic(ByteArrayInputStream(bytes))
        }

        assertThat(head.reason).isEqualTo(InvalidTypenFormatException.Reason.EMPTY_FILE)
        assertThat(full.reason).isEqualTo(head.reason)
    }

    @Test
    fun `H4 - 4 바이트 전이라도 입력이 이어지면 판정을 미룬다`() {
        DefaultFormatDetector().verifyHead(byteArrayOf(0x50, 0x4B), 2, ended = false)
    }

    @Test
    fun `H5 - 첫 이름이 mimetype 이 아니면 verifyMagic 과 같은 MISSING_MIMETYPE_ENTRY`() {
        val bytes = FormatDetectorTestFixtures.createMissingMimetypeBytes()

        val head = assertThrows(InvalidTypenFormatException::class.java) {
            DefaultFormatDetector().verifyHead(bytes, minOf(bytes.size, DefaultFormatDetector.HEAD_PROBE_SIZE), ended = false)
        }
        val full = assertThrows(InvalidTypenFormatException::class.java) {
            DefaultFormatDetector().verifyMagic(ByteArrayInputStream(bytes))
        }

        assertThat(head.reason).isEqualTo(InvalidTypenFormatException.Reason.MISSING_MIMETYPE_ENTRY)
        assertThat(full.reason).isEqualTo(head.reason)
    }

    @Test
    fun `H6 - 이름까지 받기 전에는 서명만 본다`() {
        // 서명은 맞고 이름 길이 필드 전(10 바이트)에서 끊긴 앞부분 — 이름이 틀린 입력이라도 아직 거부하지 않는다
        val bytes = FormatDetectorTestFixtures.createMissingMimetypeBytes()

        DefaultFormatDetector().verifyHead(bytes, 10, ended = false)
        assertThat(DefaultFormatDetector.HEAD_PROBE_SIZE).isEqualTo(38)
    }

    @Test
    fun `H7 - 첫 이름이 길이는 같고 바이트가 다르면 verifyMagic 과 같은 MISSING_MIMETYPE_ENTRY`() {
        // 첫 항목 이름 "MIMETYPE" — mimetype 과 길이(8 바이트)가 같아 이름 바이트 대조까지 간다
        val bytes = FormatDetectorTestFixtures.createMisnamedFirstEntryBytes("MIMETYPE")

        val head = assertThrows(InvalidTypenFormatException::class.java) {
            DefaultFormatDetector().verifyHead(bytes, DefaultFormatDetector.HEAD_PROBE_SIZE, ended = false)
        }
        val full = assertThrows(InvalidTypenFormatException::class.java) {
            DefaultFormatDetector().verifyMagic(ByteArrayInputStream(bytes))
        }

        assertThat(head.reason).isEqualTo(InvalidTypenFormatException.Reason.MISSING_MIMETYPE_ENTRY)
        assertThat(full.reason).isEqualTo(head.reason)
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
