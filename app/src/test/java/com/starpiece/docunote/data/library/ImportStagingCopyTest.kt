package com.starpiece.docunote.data.library

import com.google.common.truth.Truth.assertThat
import com.starpiece.docunote.data.serializer.dnote.FormatDetectorTestFixtures
import com.starpiece.docunote.data.serializer.dnote.FormatDetectorTestFixtures.CountingInputStream
import com.starpiece.docunote.domain.exception.InsufficientStorageException
import com.starpiece.docunote.domain.exception.InvalidDnoteFormatException
import com.starpiece.docunote.testing.DnoteFixtureFactory
import kotlinx.coroutines.runBlocking
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.io.OutputStream
import com.starpiece.docunote.domain.exception.IOException as DomainIOException

/**
 * [copyToStaging] — 앞부분 판정(`.dnote` 가 아니면 나머지를 읽지 않음), 쓰기 쪽 실패 분류, 읽기 쪽 실패 보존, 정상 입력 전량 복사.
 */
class ImportStagingCopyTest {

    @Test
    fun `ZIP 이 아닌 10 MiB 입력은 앞부분에서 NOT_A_ZIP 으로 멈춘다`() = runBlocking {
        val input = CountingInputStream(ByteArrayInputStream(ByteArray(10 * 1024 * 1024)))
        val output = ByteArrayOutputStream()

        val thrown = runCatching { copyToStaging(input, output, "staging.dnote") }.exceptionOrNull()

        assertThat(thrown).isInstanceOf(InvalidDnoteFormatException::class.java)
        assertThat((thrown as InvalidDnoteFormatException).reason).isEqualTo(InvalidDnoteFormatException.Reason.NOT_A_ZIP)
        assertThat(input.count).isAtMost(65_536L)
    }

    @Test
    fun `첫 항목 이름이 mimetype 이 아니면 앞부분에서 MISSING_MIMETYPE_ENTRY`() = runBlocking {
        val input = CountingInputStream(ByteArrayInputStream(FormatDetectorTestFixtures.createLargeFirstEntryBytes(1_048_576)))

        val thrown = runCatching { copyToStaging(input, ByteArrayOutputStream(), "staging.dnote") }.exceptionOrNull()

        assertThat((thrown as InvalidDnoteFormatException).reason).isEqualTo(InvalidDnoteFormatException.Reason.MISSING_MIMETYPE_ENTRY)
        assertThat(input.count).isAtMost(65_536L)
    }

    @Test
    fun `대조 - 정상 dnote 는 끝까지 같은 바이트로 복사한다`() = runBlocking {
        val bytes = DnoteFixtureFactory.createMinimalDnote("복사")
        val output = ByteArrayOutputStream()

        copyToStaging(ByteArrayInputStream(bytes), output, "staging.dnote")

        assertThat(output.toByteArray()).isEqualTo(bytes)
    }

    @Test
    fun `2 바이트로 끝나는 입력은 EMPTY_FILE`() = runBlocking {
        val thrown = runCatching {
            copyToStaging(ByteArrayInputStream(byteArrayOf(0x50, 0x4B)), ByteArrayOutputStream(), "staging.dnote")
        }.exceptionOrNull()

        assertThat((thrown as InvalidDnoteFormatException).reason).isEqualTo(InvalidDnoteFormatException.Reason.EMPTY_FILE)
    }

    @Test
    fun `쓰기가 ENOSPC 로 실패하면 공간 부족 예외`() = runBlocking {
        val output = FailingOutputStream("write failed: ENOSPC (No space left on device)")

        val thrown = runCatching {
            copyToStaging(ByteArrayInputStream(DnoteFixtureFactory.createMinimalDnote("공간")), output, "staging.dnote")
        }.exceptionOrNull()

        assertThat(thrown).isInstanceOf(InsufficientStorageException::class.java)
    }

    @Test
    fun `대조 - 그 밖의 쓰기 실패는 도메인 입출력 예외`() = runBlocking {
        val output = FailingOutputStream("write failed: EIO (I/O error)")

        val thrown = runCatching {
            copyToStaging(ByteArrayInputStream(DnoteFixtureFactory.createMinimalDnote("입출력")), output, "staging.dnote")
        }.exceptionOrNull()

        assertThat(thrown).isInstanceOf(DomainIOException::class.java)
    }

    @Test
    fun `대조 - 읽기 실패는 표준 입출력 예외 그대로`() = runBlocking {
        val input = object : InputStream() {
            override fun read(): Int = throw java.io.IOException("provider closed")
            override fun read(b: ByteArray, off: Int, len: Int): Int = throw java.io.IOException("provider closed")
        }

        val thrown = runCatching { copyToStaging(input, ByteArrayOutputStream(), "staging.dnote") }.exceptionOrNull()

        assertThat(thrown!!::class).isEqualTo(java.io.IOException::class)
    }

    /** 쓰기마다 [message] 의 입출력 예외를 던지는 출력. */
    private class FailingOutputStream(private val message: String) : OutputStream() {
        override fun write(b: Int) = throw java.io.IOException(message)
        override fun write(b: ByteArray, off: Int, len: Int) = throw java.io.IOException(message)
    }
}
