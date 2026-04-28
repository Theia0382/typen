package com.starpiece.docunote.data.file

import android.content.ContentResolver
import android.content.Context
import android.net.Uri
import androidx.test.core.app.ApplicationProvider
import com.google.common.truth.Truth.assertThat
import com.starpiece.docunote.BaseTest
import com.starpiece.docunote.domain.exception.FileNotFoundException as DomainFileNotFoundException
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
import java.io.OutputStream

/**
 * LocalFileManager 단위 테스트 (DOCUNOTE-125)
 *
 * 검증 범위:
 * 1. writeAtomic(path) — 정상 + 예외 흐름 (5)
 * 2. writeAtomic(uri) — 정상 + ContentResolver mock 흐름 (3)
 * 3. readStream(path) — 정상 + 예외 흐름 (4)
 * 4. readStream(uri) — 정상 + ContentResolver mock 흐름 (2)
 * 5. 회귀 — cacheDir 디렉토리 자동 생성 (1)
 *
 * Mock 전략 (P8):
 * - Robolectric: 실제 cacheDir / external dir이 임시 디렉토리에 매핑됨
 * - MockK: ContentResolver 분리 테스트 시 Context를 mock + cacheDir만 실제 디렉토리로 위임
 *
 * 자원 close 검증:
 * - InputStream/OutputStream은 콜백 종료 후 close되어야 함 → MockK verify 또는
 *   spy stream의 close 호출 검증
 *
 * @see LocalFileManager
 * @see FileManager
 */
@RunWith(RobolectricTestRunner::class)
@Config(manifest = Config.NONE, sdk = [33])
class LocalFileManagerTest : BaseTest() {

    private lateinit var realContext: Context
    private lateinit var realFileManager: LocalFileManager
    private lateinit var workDir: File

    @Before
    fun setup() {
        // DocunoteApplication.onCreate가 자동 startKoin을 호출 → 본 테스트는 DI 미사용이므로 즉시 정리
        try {
            stopKoin()
        } catch (e: Exception) {
            // Koin이 시작되지 않은 경우 무시
        }

        realContext = ApplicationProvider.getApplicationContext()
        realFileManager = LocalFileManager(realContext)

        // 매 테스트마다 격리된 작업 디렉토리
        workDir = File(realContext.cacheDir, "test-work-${System.nanoTime()}").apply {
            mkdirs()
        }

        // 이전 테스트의 dnote-tmp 잔존 파일 정리
        File(realContext.cacheDir, "dnote-tmp").deleteRecursively()
    }

    @After
    fun tearDown() {
        workDir.deleteRecursively()
        File(realContext.cacheDir, "dnote-tmp").deleteRecursively()
    }

    // -----------------------------------------------------------------
    // T1~T5: writeAtomic(path)
    // -----------------------------------------------------------------

    /** T1: 정상 atomic write — 파일 내용 일치 및 tmp 삭제 */
    @Test
    fun writeAtomic_path_writesContentCorrectlyAndCleansTmp() = runTest {
        val target = File(workDir, "doc.dnote")
        val payload = "Hello, Docunote!".toByteArray(Charsets.UTF_8)

        realFileManager.writeAtomic(target.absolutePath) { os ->
            os.write(payload)
        }

        assertThat(target.exists()).isTrue()
        assertThat(target.readBytes()).isEqualTo(payload)

        val tmpDir = File(realContext.cacheDir, "dnote-tmp")
        val remaining = tmpDir.listFiles()?.toList().orEmpty()
        assertThat(remaining).isEmpty()
    }

    /** T2: writer 콜백 예외 — target 미생성, tmp 보존 */
    @Test
    fun writeAtomic_path_writerThrows_preservesTmpAndDoesNotCreateTarget() = runTest {
        val target = File(workDir, "doc.dnote")
        val expectedMessage = "simulated writer failure"

        var thrown: Throwable? = null
        try {
            realFileManager.writeAtomic(target.absolutePath) { os ->
                os.write("partial".toByteArray(Charsets.UTF_8))
                throw RuntimeException(expectedMessage)
            }
        } catch (e: Throwable) {
            thrown = e
        }

        // 코루틴이 예외를 재포장할 수 있으므로 cause chain을 따라 메시지 검증
        assertThat(thrown).isNotNull()
        assertThat(findRootCauseMessage(thrown!!)).isEqualTo(expectedMessage)
        assertThat(target.exists()).isFalse()

        val tmpDir = File(realContext.cacheDir, "dnote-tmp")
        val remaining = tmpDir.listFiles()?.filter { it.extension == "tmp" }.orEmpty()
        assertThat(remaining).hasSize(1)
    }

    /** T3: parent 디렉토리 자동 생성 */
    @Test
    fun writeAtomic_path_createsParentDirectoryAutomatically() = runTest {
        val target = File(workDir, "nested/deep/path/doc.dnote")
        val payload = "auto-mkdirs".toByteArray(Charsets.UTF_8)

        // sanity check
        assertThat(target.parentFile!!.exists()).isFalse()

        realFileManager.writeAtomic(target.absolutePath) { os ->
            os.write(payload)
        }

        assertThat(target.parentFile!!.exists()).isTrue()
        assertThat(target.exists()).isTrue()
        assertThat(target.readBytes()).isEqualTo(payload)
    }

    /** T4: 큰 데이터 (1MB) — 정상 작성 */
    @Test
    fun writeAtomic_path_largeData_writesCorrectly() = runTest {
        val target = File(workDir, "large.bin")
        val payload = ByteArray(1024 * 1024) { (it and 0xFF).toByte() }

        realFileManager.writeAtomic(target.absolutePath) { os ->
            os.write(payload)
        }

        assertThat(target.exists()).isTrue()
        assertThat(target.length()).isEqualTo(payload.size.toLong())
        assertThat(target.readBytes()).isEqualTo(payload)
    }

    /** T5: writer 정상 종료 후 OutputStream이 자동 close되었는지 — 추가 write 시도 시 실패 */
    @Test
    fun writeAtomic_path_outputStreamIsClosedAfterCallback() = runTest {
        val target = File(workDir, "doc.dnote")
        var capturedStream: OutputStream? = null

        realFileManager.writeAtomic(target.absolutePath) { os ->
            capturedStream = os
            os.write("data".toByteArray(Charsets.UTF_8))
        }

        // OutputStream이 close된 후에는 write 시도가 실패해야 함
        // (FileOutputStream은 close 후 IOException 발생)
        var didThrow = false
        try {
            capturedStream?.write(0x42)
            // 일부 OutputStream 구현은 close 후 write가 IOException을 던지지 않을 수 있음.
            // FileOutputStream의 표준 동작 검증 — 실제로 throw되는지 확인
        } catch (e: java.io.IOException) {
            didThrow = true
        } catch (e: Throwable) {
            didThrow = true
        }

        assertThat(didThrow).isTrue()
    }

    // -----------------------------------------------------------------
    // T6~T8: writeAtomic(uri)
    // -----------------------------------------------------------------

    /** T6: 정상 atomic write (URI) — ContentResolver에 byte 일치 작성, tmp 삭제 */
    @Test
    fun writeAtomic_uri_writesContentToContentResolverAndCleansTmp() = runTest {
        val mockContext = mockk<Context>()
        val mockResolver = mockk<ContentResolver>()
        val capturedOutput = ByteArrayOutputStream()

        // cacheDir은 실제 디렉토리로 위임 (LocalFileManager의 tmp 저장소)
        val cacheDir = File(realContext.cacheDir, "uri-test-${System.nanoTime()}").apply { mkdirs() }
        every { mockContext.cacheDir } returns cacheDir
        every { mockContext.contentResolver } returns mockResolver
        val mockUri = mockk<Uri>(relaxed = true)
        every { mockResolver.openOutputStream(mockUri) } returns capturedOutput

        val fileManager = LocalFileManager(mockContext)
        val payload = "Hello via URI".toByteArray(Charsets.UTF_8)

        try {
            fileManager.writeAtomic(mockUri) { os ->
                os.write(payload)
            }

            assertThat(capturedOutput.toByteArray()).isEqualTo(payload)
            // tmp 정리 검증
            val tmpRoot = File(cacheDir, "dnote-tmp")
            val remaining = tmpRoot.listFiles()?.toList().orEmpty()
            assertThat(remaining).isEmpty()
            verify(exactly = 1) { mockResolver.openOutputStream(mockUri) }
        } finally {
            cacheDir.deleteRecursively()
        }
    }

    /** T7: openOutputStream null — IOException + tmp 보존 */
    @Test
    fun writeAtomic_uri_openOutputStreamReturnsNull_throwsIOExceptionAndPreservesTmp() = runTest {
        val mockContext = mockk<Context>()
        val mockResolver = mockk<ContentResolver>()
        val cacheDir = File(realContext.cacheDir, "uri-test-${System.nanoTime()}").apply { mkdirs() }
        every { mockContext.cacheDir } returns cacheDir
        every { mockContext.contentResolver } returns mockResolver
        val mockUri = mockk<Uri>(relaxed = true)
        every { mockResolver.openOutputStream(mockUri) } returns null

        val fileManager = LocalFileManager(mockContext)

        var thrown: Throwable? = null
        try {
            fileManager.writeAtomic(mockUri) { os ->
                os.write("data".toByteArray(Charsets.UTF_8))
            }
        } catch (e: Throwable) {
            thrown = e
        }

        try {
            assertThat(thrown).isInstanceOf(DomainIOException::class.java)
            assertThat(thrown!!.message).contains("Cannot open output stream")
            // tmp 보존
            val tmpRoot = File(cacheDir, "dnote-tmp")
            val remaining = tmpRoot.listFiles()?.filter { it.extension == "tmp" }.orEmpty()
            assertThat(remaining).hasSize(1)
        } finally {
            cacheDir.deleteRecursively()
        }
    }

    /** T8: writer 콜백 예외 시 ContentResolver 호출 0회 + tmp 보존 */
    @Test
    fun writeAtomic_uri_writerThrows_doesNotInvokeContentResolverAndPreservesTmp() = runTest {
        val mockContext = mockk<Context>()
        val mockResolver = mockk<ContentResolver>(relaxed = true)
        val cacheDir = File(realContext.cacheDir, "uri-test-${System.nanoTime()}").apply { mkdirs() }
        every { mockContext.cacheDir } returns cacheDir
        every { mockContext.contentResolver } returns mockResolver
        val mockUri = mockk<Uri>(relaxed = true)

        val fileManager = LocalFileManager(mockContext)
        val expectedMessage = "writer failed before copy"

        var thrown: Throwable? = null
        try {
            fileManager.writeAtomic(mockUri) { _ -> throw RuntimeException(expectedMessage) }
        } catch (e: Throwable) {
            thrown = e
        }

        try {
            assertThat(thrown).isNotNull()
            assertThat(findRootCauseMessage(thrown!!)).isEqualTo(expectedMessage)
            verify(exactly = 0) { mockResolver.openOutputStream(any<Uri>()) }
            val tmpRoot = File(cacheDir, "dnote-tmp")
            val remaining = tmpRoot.listFiles()?.filter { it.extension == "tmp" }.orEmpty()
            assertThat(remaining).hasSize(1)
        } finally {
            cacheDir.deleteRecursively()
        }
    }

    // -----------------------------------------------------------------
    // T9~T12: readStream(path)
    // -----------------------------------------------------------------

    /** T9: 정상 read — reader 결과 일치 */
    @Test
    fun readStream_path_returnsReaderResult() = runTest {
        val target = File(workDir, "read.bin")
        val payload = "to be read".toByteArray(Charsets.UTF_8)
        target.writeBytes(payload)

        val result = realFileManager.readStream(target.absolutePath) { input ->
            input.readBytes()
        }

        assertThat(result).isEqualTo(payload)
    }

    /** T10: 파일 없음 — DomainFileNotFoundException */
    @Test
    fun readStream_path_fileNotExists_throwsFileNotFoundException() = runTest {
        val missing = File(workDir, "missing.bin").absolutePath

        var thrown: Throwable? = null
        try {
            realFileManager.readStream<Unit>(missing) { _ -> }
        } catch (e: Throwable) {
            thrown = e
        }

        assertThat(thrown).isInstanceOf(DomainFileNotFoundException::class.java)
    }

    /** T11: reader 콜백 예외 — 그대로 전파 (close는 use 블록이 처리) */
    @Test
    fun readStream_path_readerThrows_propagatesException() = runTest {
        val target = File(workDir, "read.bin")
        target.writeBytes("data".toByteArray(Charsets.UTF_8))

        val expectedMessage = "simulated reader failure"
        var thrown: Throwable? = null
        try {
            realFileManager.readStream<Unit>(target.absolutePath) { _ -> throw RuntimeException(expectedMessage) }
        } catch (e: Throwable) {
            thrown = e
        }

        assertThat(thrown).isNotNull()
        assertThat(findRootCauseMessage(thrown!!)).isEqualTo(expectedMessage)
    }

    /** T12: 빈 파일 정상 처리 */
    @Test
    fun readStream_path_emptyFile_returnsEmptyResult() = runTest {
        val target = File(workDir, "empty.bin")
        target.createNewFile()

        val result = realFileManager.readStream(target.absolutePath) { input ->
            input.readBytes()
        }

        assertThat(result).isEqualTo(ByteArray(0))
    }

    // -----------------------------------------------------------------
    // T13~T14: readStream(uri)
    // -----------------------------------------------------------------

    /** T13: 정상 read (URI) — reader 결과 일치 */
    @Test
    fun readStream_uri_returnsReaderResult() = runTest {
        val mockContext = mockk<Context>()
        val mockResolver = mockk<ContentResolver>()
        val cacheDir = File(realContext.cacheDir, "uri-test-${System.nanoTime()}").apply { mkdirs() }
        every { mockContext.cacheDir } returns cacheDir
        every { mockContext.contentResolver } returns mockResolver
        val mockUri = mockk<Uri>(relaxed = true)
        val payload = "from URI".toByteArray(Charsets.UTF_8)
        every { mockResolver.openInputStream(mockUri) } returns ByteArrayInputStream(payload)

        val fileManager = LocalFileManager(mockContext)

        try {
            val result = fileManager.readStream(mockUri) { input: InputStream ->
                input.readBytes()
            }

            assertThat(result).isEqualTo(payload)
            verify(exactly = 1) { mockResolver.openInputStream(mockUri) }
        } finally {
            cacheDir.deleteRecursively()
        }
    }

    /** T14: openInputStream null — DomainIOException */
    @Test
    fun readStream_uri_openInputStreamReturnsNull_throwsIOException() = runTest {
        val mockContext = mockk<Context>()
        val mockResolver = mockk<ContentResolver>()
        val cacheDir = File(realContext.cacheDir, "uri-test-${System.nanoTime()}").apply { mkdirs() }
        every { mockContext.cacheDir } returns cacheDir
        every { mockContext.contentResolver } returns mockResolver
        val mockUri = mockk<Uri>(relaxed = true)
        every { mockResolver.openInputStream(mockUri) } returns null

        val fileManager = LocalFileManager(mockContext)

        var thrown: Throwable? = null
        try {
            fileManager.readStream<Unit>(mockUri) { _ -> }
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
    // T15: 회귀 — cacheDir 자동 디렉토리 생성
    // -----------------------------------------------------------------

    /** T15: cacheDir에 dnote-tmp 디렉토리가 없어도 자동 생성됨 */
    @Test
    fun writeAtomic_path_createsDnoteTmpDirectoryWhenMissing() = runTest {
        // 사전: dnote-tmp 디렉토리 삭제
        val tmpRoot = File(realContext.cacheDir, "dnote-tmp")
        tmpRoot.deleteRecursively()
        assertThat(tmpRoot.exists()).isFalse()

        val target = File(workDir, "doc.dnote")
        realFileManager.writeAtomic(target.absolutePath) { os ->
            os.write("hello".toByteArray(Charsets.UTF_8))
        }

        // 작성 후 dnote-tmp 디렉토리가 존재해야 함 (정상 시 tmp 파일은 삭제되었어도 디렉토리는 남음)
        assertThat(tmpRoot.exists()).isTrue()
        assertThat(target.exists()).isTrue()
    }

    // -----------------------------------------------------------------
    // DOCUNOTE-137 LFM-1: baseDir D4 정책 검증
    // -----------------------------------------------------------------

    /**
     * LFM-1: getDefaultDirectory 가 D4 정책 (`filesDir/library`) 경로를 반환한다.
     *
     * 이전: `getExternalFilesDir(DOCUMENTS)/Docunote`
     * 이후: `filesDir/library` (앱 전용 내부 저장소)
     */
    @Test
    fun getDefaultDirectory_returnsInternalLibraryPath_D4() {
        val baseDirPath = realFileManager.getDefaultDirectory()
        val expectedRoot = realContext.filesDir.absolutePath

        // baseDir 가 filesDir 하위에 위치 (외부 저장소 미사용)
        assertThat(baseDirPath).startsWith(expectedRoot)

        // baseDir 의 마지막 segment 가 "library"
        assertThat(File(baseDirPath).name).isEqualTo("library")

        // 외부 저장소 경로 패턴 ("Documents/Docunote") 미포함
        assertThat(baseDirPath).doesNotContain("Documents/Docunote")
        assertThat(baseDirPath).doesNotContain("Android/data")

        // 디렉토리 자동 생성됨 (lazy by 호출 시 mkdirs)
        assertThat(File(baseDirPath).exists()).isTrue()
        assertThat(File(baseDirPath).isDirectory).isTrue()
    }

    // -----------------------------------------------------------------
    // 헬퍼
    // -----------------------------------------------------------------

    /**
     * 코루틴이 예외를 재포장할 수 있으므로 cause chain의 가장 깊은 메시지를 추출합니다.
     *
     * 예: throw RuntimeException("foo")가 코루틴 머신에 의해 새 RuntimeException("foo")로 다시 던져질 때,
     * 인스턴스는 다르지만 메시지는 동일하므로 메시지 기반 검증이 안전합니다.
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
