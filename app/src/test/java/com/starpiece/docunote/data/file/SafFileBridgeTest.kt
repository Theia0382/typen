package com.starpiece.docunote.data.file

import android.content.ContentResolver
import android.content.Context
import android.net.Uri
import androidx.test.core.app.ApplicationProvider
import com.google.common.truth.Truth.assertThat
import com.starpiece.docunote.BaseTest
import com.starpiece.docunote.domain.exception.IOException as DomainIOException
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.koin.core.context.stopKoin
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.InputStream

/**
 * SafFileBridge 단위 테스트 (DOCUNOTE-149 Stage 4 — D2 = C Hybrid).
 *
 * # 검증 범위
 * 1. writeAtomic(uri) — ContentResolver mock 정상 흐름 (T1)
 * 2. writeAtomic(uri) — openOutputStream null → IOException + tmp 보존 (T2)
 * 3. writeAtomic(uri) — writer 콜백 예외 시 ContentResolver 미호출 + tmp 보존 (T3)
 * 4. readStream(uri) — ContentResolver mock 정상 흐름 (T4)
 * 5. readStream(uri) — openInputStream null → IOException (T5)
 *
 * # atomic 봉인 보존 검증 (UDQ-2 = A)
 *
 * - SafFileBridge 가 [LocalFileManager.newTmpFile] (internal API) 위임 → tmp 디렉토리 SSoT 보존
 * - 정상 시 tmp 정리 / 실패 시 tmp 보존 동작이 [FileManager.writeAtomic] (path) 와 동일 의미
 *
 * # Mock 전략
 *
 * - Robolectric: cacheDir 등 시스템 디렉토리가 임시 영역에 매핑됨
 * - MockK: ContentResolver 분리 — Context 를 mock + cacheDir 만 실제 디렉토리로 위임
 *
 * @see SafFileBridge
 * @see LocalFileManager
 */
@RunWith(RobolectricTestRunner::class)
@Config(manifest = Config.NONE, sdk = [33])
class SafFileBridgeTest : BaseTest() {

    private lateinit var realContext: Context

    @Before
    fun setup() {
        // DocunoteApplication.onCreate 가 자동 startKoin 호출 → 본 테스트는 DI 미사용이므로 즉시 정리
        try {
            stopKoin()
        } catch (e: Exception) {
            // Koin 미시작 케이스 무시
        }

        realContext = ApplicationProvider.getApplicationContext()

        // 이전 테스트의 dnote-tmp 잔존 파일 정리
        File(realContext.cacheDir, "dnote-tmp").deleteRecursively()
    }

    @After
    fun tearDown() {
        File(realContext.cacheDir, "dnote-tmp").deleteRecursively()
    }

    // -----------------------------------------------------------------
    // T1~T3: writeAtomic(uri)
    // -----------------------------------------------------------------

    /** T1: 정상 atomic write (URI) — ContentResolver 에 byte 일치 작성, tmp 정리 */
    @Test
    fun writeAtomic_uri_writesContentToContentResolverAndCleansTmp() = runTest {
        val mockContext = mockk<Context>()
        val mockResolver = mockk<ContentResolver>()
        val capturedOutput = ByteArrayOutputStream()

        // cacheDir 은 실제 디렉토리로 위임 (LocalFileManager 의 tmp 저장소)
        val cacheDir = File(realContext.cacheDir, "saf-test-${System.nanoTime()}").apply { mkdirs() }
        every { mockContext.cacheDir } returns cacheDir
        every { mockContext.contentResolver } returns mockResolver
        val mockUri = mockk<Uri>(relaxed = true)
        every { mockResolver.openOutputStream(mockUri) } returns capturedOutput

        val fileManager = LocalFileManager(mockContext)
        val safFileBridge = SafFileBridge(mockContext, fileManager)
        val payload = "Hello via SAF URI".toByteArray(Charsets.UTF_8)

        try {
            safFileBridge.writeAtomic(mockUri) { os ->
                os.write(payload)
            }

            assertThat(capturedOutput.toByteArray()).isEqualTo(payload)
            // tmp 정리 검증 (atomic 봉인 — 정상 시 즉시 삭제)
            val tmpRoot = File(cacheDir, "dnote-tmp")
            val remaining = tmpRoot.listFiles()?.toList().orEmpty()
            assertThat(remaining).isEmpty()
            verify(exactly = 1) { mockResolver.openOutputStream(mockUri) }
        } finally {
            cacheDir.deleteRecursively()
        }
    }

    /** T2: openOutputStream null — IOException + tmp 보존 (atomic 봉인 — 실패 시 tmp 보존) */
    @Test
    fun writeAtomic_uri_openOutputStreamReturnsNull_throwsIOExceptionAndPreservesTmp() = runTest {
        val mockContext = mockk<Context>()
        val mockResolver = mockk<ContentResolver>()
        val cacheDir = File(realContext.cacheDir, "saf-test-${System.nanoTime()}").apply { mkdirs() }
        every { mockContext.cacheDir } returns cacheDir
        every { mockContext.contentResolver } returns mockResolver
        val mockUri = mockk<Uri>(relaxed = true)
        every { mockResolver.openOutputStream(mockUri) } returns null

        val fileManager = LocalFileManager(mockContext)
        val safFileBridge = SafFileBridge(mockContext, fileManager)

        var thrown: Throwable? = null
        try {
            safFileBridge.writeAtomic(mockUri) { os ->
                os.write("data".toByteArray(Charsets.UTF_8))
            }
        } catch (e: Throwable) {
            thrown = e
        }

        try {
            assertThat(thrown).isInstanceOf(DomainIOException::class.java)
            assertThat(thrown!!.message).contains("Cannot open output stream")
            // tmp 보존 (atomic 봉인 — 실패 시 복구 경로 제공)
            val tmpRoot = File(cacheDir, "dnote-tmp")
            val remaining = tmpRoot.listFiles()?.filter { it.extension == "tmp" }.orEmpty()
            assertThat(remaining).hasSize(1)
        } finally {
            cacheDir.deleteRecursively()
        }
    }

    /** T3: writer 콜백 예외 시 ContentResolver 호출 0회 + tmp 보존 */
    @Test
    fun writeAtomic_uri_writerThrows_doesNotInvokeContentResolverAndPreservesTmp() = runTest {
        val mockContext = mockk<Context>()
        val mockResolver = mockk<ContentResolver>(relaxed = true)
        val cacheDir = File(realContext.cacheDir, "saf-test-${System.nanoTime()}").apply { mkdirs() }
        every { mockContext.cacheDir } returns cacheDir
        every { mockContext.contentResolver } returns mockResolver
        val mockUri = mockk<Uri>(relaxed = true)

        val fileManager = LocalFileManager(mockContext)
        val safFileBridge = SafFileBridge(mockContext, fileManager)
        val expectedMessage = "writer failed before copy"

        var thrown: Throwable? = null
        try {
            safFileBridge.writeAtomic(mockUri) { _ -> throw RuntimeException(expectedMessage) }
        } catch (e: Throwable) {
            thrown = e
        }

        try {
            assertThat(thrown).isNotNull()
            assertThat(findRootCauseMessage(thrown!!)).isEqualTo(expectedMessage)
            verify(exactly = 0) { mockResolver.openOutputStream(any<Uri>()) }
            // tmp 보존 검증
            val tmpRoot = File(cacheDir, "dnote-tmp")
            val remaining = tmpRoot.listFiles()?.filter { it.extension == "tmp" }.orEmpty()
            assertThat(remaining).hasSize(1)
        } finally {
            cacheDir.deleteRecursively()
        }
    }

    // -----------------------------------------------------------------
    // T4~T5: readStream(uri)
    // -----------------------------------------------------------------

    /** T4: 정상 read (URI) — reader 결과 일치 */
    @Test
    fun readStream_uri_returnsReaderResult() = runTest {
        val mockContext = mockk<Context>()
        val mockResolver = mockk<ContentResolver>()
        val cacheDir = File(realContext.cacheDir, "saf-test-${System.nanoTime()}").apply { mkdirs() }
        every { mockContext.cacheDir } returns cacheDir
        every { mockContext.contentResolver } returns mockResolver
        val mockUri = mockk<Uri>(relaxed = true)
        val payload = "from SAF URI".toByteArray(Charsets.UTF_8)
        every { mockResolver.openInputStream(mockUri) } returns ByteArrayInputStream(payload)

        val fileManager = LocalFileManager(mockContext)
        val safFileBridge = SafFileBridge(mockContext, fileManager)

        try {
            val result = safFileBridge.readStream(mockUri) { input: InputStream ->
                input.readBytes()
            }

            assertThat(result).isEqualTo(payload)
            verify(exactly = 1) { mockResolver.openInputStream(mockUri) }
        } finally {
            cacheDir.deleteRecursively()
        }
    }

    /** T5: openInputStream null — IOException */
    @Test
    fun readStream_uri_openInputStreamReturnsNull_throwsIOException() = runTest {
        val mockContext = mockk<Context>()
        val mockResolver = mockk<ContentResolver>()
        val cacheDir = File(realContext.cacheDir, "saf-test-${System.nanoTime()}").apply { mkdirs() }
        every { mockContext.cacheDir } returns cacheDir
        every { mockContext.contentResolver } returns mockResolver
        val mockUri = mockk<Uri>(relaxed = true)
        every { mockResolver.openInputStream(mockUri) } returns null

        val fileManager = LocalFileManager(mockContext)
        val safFileBridge = SafFileBridge(mockContext, fileManager)

        var thrown: Throwable? = null
        try {
            safFileBridge.readStream<Unit>(mockUri) { _ -> }
        } catch (e: Throwable) {
            thrown = e
        }

        try {
            assertThat(thrown).isInstanceOf(DomainIOException::class.java)
            assertThat(thrown!!.message).contains("Cannot open input stream")
        } finally {
            cacheDir.deleteRecursively()
        }
    }

    // -----------------------------------------------------------------
    // 헬퍼
    // -----------------------------------------------------------------

    /**
     * 코루틴이 예외를 재포장할 수 있으므로 cause chain 의 가장 깊은 메시지를 추출합니다.
     */
    private fun findRootCauseMessage(throwable: Throwable): String? {
        var current: Throwable? = throwable
        var message: String? = throwable.message
        while (current?.cause != null && current.cause !== current) {
            current = current.cause
            current?.message?.let { message = it }
        }
        return message
    }
}
