package com.starpiece.typen.data.library

import com.google.common.truth.Truth.assertThat
import com.starpiece.typen.document.InsufficientStorageException
import com.starpiece.typen.document.InvalidTypenFormatException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.io.OutputStream
import com.starpiece.typen.document.IOException as DomainIOException
import com.starpiece.typen.document.storage.adapter.typen.testing.FormatDetectorTestFixtures
import com.starpiece.typen.document.storage.adapter.typen.testing.TypenFixtureFactory
import com.starpiece.typen.files.adapter.local.AndroidStorageFailureClassifier
import com.starpiece.typen.document.storage.adapter.typen.serializer.typen.DefaultFormatDetector
import com.starpiece.typen.document.storage.adapter.typen.testing.FormatDetectorTestFixtures.CountingInputStream

/**
 * [copyToStaging] — 앞부분 판정(`.typen` 이 아니면 나머지를 읽지 않음), 쓰기 쪽 실패 분류, 읽기 쪽 실패 보존, 정상 입력 전량 복사,
 * 도중 취소(다음 버퍼를 읽지 않음).
 */
class ImportStagingCopyTest {

    @Test
    fun `ZIP 이 아닌 10 MiB 입력은 앞부분에서 NOT_A_ZIP 으로 멈춘다`() = runBlocking {
        val input = CountingInputStream(ByteArrayInputStream(ByteArray(10 * 1024 * 1024)))
        val output = ByteArrayOutputStream()

        val thrown = runCatching { copyToStaging(input, output, "staging.typen", AndroidStorageFailureClassifier(), formatDetector = DefaultFormatDetector()) }.exceptionOrNull()

        assertThat(thrown).isInstanceOf(InvalidTypenFormatException::class.java)
        assertThat((thrown as InvalidTypenFormatException).reason).isEqualTo(InvalidTypenFormatException.Reason.NOT_A_ZIP)
        assertThat(input.count).isAtMost(65_536L)
    }

    @Test
    fun `첫 항목 이름이 mimetype 이 아니면 앞부분에서 MISSING_MIMETYPE_ENTRY`() = runBlocking {
        val input = CountingInputStream(ByteArrayInputStream(FormatDetectorTestFixtures.createLargeFirstEntryBytes(1_048_576)))

        val thrown = runCatching { copyToStaging(input, ByteArrayOutputStream(), "staging.typen", AndroidStorageFailureClassifier(), formatDetector = DefaultFormatDetector()) }.exceptionOrNull()

        assertThat((thrown as InvalidTypenFormatException).reason).isEqualTo(InvalidTypenFormatException.Reason.MISSING_MIMETYPE_ENTRY)
        assertThat(input.count).isAtMost(65_536L)
    }

    @Test
    fun `대조 - 정상 typen 은 끝까지 같은 바이트로 복사한다`() = runBlocking {
        val bytes = TypenFixtureFactory.createMinimalTypen("복사")
        val output = ByteArrayOutputStream()

        copyToStaging(ByteArrayInputStream(bytes), output, "staging.typen", AndroidStorageFailureClassifier(), formatDetector = DefaultFormatDetector())

        assertThat(output.toByteArray()).isEqualTo(bytes)
    }

    @Test
    fun `2 바이트로 끝나는 입력은 EMPTY_FILE`() = runBlocking {
        val thrown = runCatching {
            copyToStaging(ByteArrayInputStream(byteArrayOf(0x50, 0x4B)), ByteArrayOutputStream(), "staging.typen", AndroidStorageFailureClassifier(), formatDetector = DefaultFormatDetector())
        }.exceptionOrNull()

        assertThat((thrown as InvalidTypenFormatException).reason).isEqualTo(InvalidTypenFormatException.Reason.EMPTY_FILE)
    }

    @Test
    fun `쓰기가 ENOSPC 로 실패하면 공간 부족 예외`() = runBlocking {
        val output = FailingOutputStream("write failed: ENOSPC (No space left on device)")

        val thrown = runCatching {
            copyToStaging(ByteArrayInputStream(TypenFixtureFactory.createMinimalTypen("공간")), output, "staging.typen", AndroidStorageFailureClassifier(), formatDetector = DefaultFormatDetector())
        }.exceptionOrNull()

        assertThat(thrown).isInstanceOf(InsufficientStorageException::class.java)
    }

    @Test
    fun `대조 - 그 밖의 쓰기 실패는 도메인 입출력 예외`() = runBlocking {
        val output = FailingOutputStream("write failed: EIO (I/O error)")

        val thrown = runCatching {
            copyToStaging(ByteArrayInputStream(TypenFixtureFactory.createMinimalTypen("입출력")), output, "staging.typen", AndroidStorageFailureClassifier(), formatDetector = DefaultFormatDetector())
        }.exceptionOrNull()

        assertThat(thrown).isInstanceOf(DomainIOException::class.java)
    }

    @Test
    fun `대조 - 읽기 실패는 표준 입출력 예외 그대로`() = runBlocking {
        val input = object : InputStream() {
            override fun read(): Int = throw java.io.IOException("provider closed")
            override fun read(b: ByteArray, off: Int, len: Int): Int = throw java.io.IOException("provider closed")
        }

        val thrown = runCatching { copyToStaging(input, ByteArrayOutputStream(), "staging.typen", AndroidStorageFailureClassifier(), formatDetector = DefaultFormatDetector()) }.exceptionOrNull()

        assertThat(thrown!!::class).isEqualTo(java.io.IOException::class)
    }

    @Test
    fun `복사 도중 취소되면 다음 버퍼를 읽지 않고 취소로 끝난다`() = runBlocking {
        val bytes = paddedTypen()
        lateinit var job: Job
        val input = ChunkedInputStream(bytes) { job.cancel() }
        val output = ByteArrayOutputStream()
        var thrown: Throwable? = null

        job = launch {
            try {
                copyToStaging(input, output, "staging.typen", AndroidStorageFailureClassifier(), formatDetector = DefaultFormatDetector())
            } catch (e: Throwable) {
                thrown = e
                throw e
            }
        }
        job.join()

        // 블로킹 읽기는 취소를 보지 않는다 — 버퍼마다의 확인이 없으면 끝까지 읽은 뒤에야 취소로 끝난다.
        assertThat(thrown).isInstanceOf(CancellationException::class.java)
        assertThat(input.reads).isEqualTo(1)
        assertThat(output.size()).isAtMost(64 * 1024)
    }

    @Test
    fun `대조 - 취소가 없으면 같은 입력을 끝까지 복사한다`() = runBlocking {
        val bytes = paddedTypen()
        val input = ChunkedInputStream(bytes) {}
        val output = ByteArrayOutputStream()

        copyToStaging(input, output, "staging.typen", AndroidStorageFailureClassifier(), formatDetector = DefaultFormatDetector())

        assertThat(input.reads).isGreaterThan(1)
        assertThat(output.toByteArray()).isEqualTo(bytes)
    }

    /** 정상 `.typen` 뒤에 0 바이트를 붙여 복사 버퍼 여러 개 분량(1 MiB 넘게)으로 늘린 입력 — 앞부분 판정은 통과한다. */
    private fun paddedTypen(): ByteArray = TypenFixtureFactory.createMinimalTypen("취소") + ByteArray(1024 * 1024)

    /** [bytes] 를 요청 길이만큼 내주며 읽기 횟수를 세고, 매 읽기 뒤 [onRead] 를 부르는 입력. */
    private class ChunkedInputStream(private val bytes: ByteArray, private val onRead: () -> Unit) : InputStream() {
        var reads = 0
            private set
        private var position = 0

        override fun read(): Int {
            val one = ByteArray(1)
            return if (read(one, 0, 1) < 0) -1 else one[0].toInt() and 0xFF
        }

        override fun read(b: ByteArray, off: Int, len: Int): Int {
            if (position >= bytes.size) return -1
            val count = minOf(len, bytes.size - position)
            System.arraycopy(bytes, position, b, off, count)
            position += count
            reads++
            onRead()
            return count
        }
    }

    /** 쓰기마다 [message] 의 입출력 예외를 던지는 출력. */
    private class FailingOutputStream(private val message: String) : OutputStream() {
        override fun write(b: Int) = throw java.io.IOException(message)
        override fun write(b: ByteArray, off: Int, len: Int) = throw java.io.IOException(message)
    }
}
