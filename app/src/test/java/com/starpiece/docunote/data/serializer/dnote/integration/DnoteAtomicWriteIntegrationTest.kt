package com.starpiece.docunote.data.serializer.dnote.integration

import android.content.ContentResolver
import android.content.Context
import android.net.Uri
import androidx.test.core.app.ApplicationProvider
import com.google.common.truth.Truth.assertThat
import com.starpiece.docunote.BaseTest
import com.starpiece.docunote.data.file.LocalFileManager
import com.starpiece.docunote.data.file.SafFileBridge
import com.starpiece.docunote.data.serializer.dnote.DnoteDocumentSerializer
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.koin.core.context.stopKoin
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.OutputStream
import com.starpiece.docunote.domain.exception.IOException as DomainIOException

/**
 * .dnote Atomic Write 통합 테스트 (DOCUNOTE-129 Stage 2, AW-1~AW-4).
 *
 * Planning Worklog §3.2 (5) 의 4 개 시나리오를 검증합니다:
 *
 * | ID | 시나리오 |
 * |---|---|
 * | AW-1 | writer 콜백 도중 OOM/Exception → 사용자 URI 무변경, tmp 파일 보존 (I-AW-1) |
 * | AW-2 | 정상 atomic write 성공 → tmp 파일 즉시 삭제 검증 |
 * | AW-3 | 동시 [LocalFileManager.writeAtomic] (URI) 2 회 호출 → tmp UUID 충돌 없음 (I-AW-3) |
 * | AW-4 | 디스크 풀 시뮬레이션 (target [OutputStream] 예외 주입) → tmp 보존 |
 *
 * # 환경
 * - Robolectric (실제 cacheDir 사용 + ContentResolver mock)
 * - [LocalFileManager.writeAtomic]([Uri]) 직접 검증
 *
 * # Atomic Write 알고리즘 (LocalFileManager 구현)
 *
 * 1. `cacheDir/dnote-tmp/{uuid}.tmp` 에 writer 콜백 결과 작성
 * 2. tmp → 사용자 URI (ContentResolver) 복사
 * 3. 정상 시 tmp 즉시 삭제, 실패 시 tmp 보존
 *
 * @see LocalFileManager
 * @see DnoteDocumentSerializer
 */
@RunWith(RobolectricTestRunner::class)
@Config(manifest = Config.NONE, sdk = [33])
class DnoteAtomicWriteIntegrationTest : BaseTest() {

    private lateinit var realContext: Context
    private lateinit var workCacheDir: File
    private lateinit var tmpDir: File

    @Before
    fun setup() {
        // DocunoteApplication.onCreate 가 startKoin 호출 → 본 테스트는 DI 미사용
        try {
            stopKoin()
        } catch (e: Exception) {
            // ignore
        }

        realContext = ApplicationProvider.getApplicationContext()

        // 격리된 cacheDir (mock Context 가 cacheDir 으로 반환)
        workCacheDir = File(realContext.cacheDir, "aw-${System.nanoTime()}").apply { mkdirs() }
        tmpDir = File(workCacheDir, "dnote-tmp")
        // 이전 잔존 정리
        tmpDir.deleteRecursively()
    }

    @After
    fun tearDown() {
        workCacheDir.deleteRecursively()
    }

    // ============================================================
    // 헬퍼
    // ============================================================

    /**
     * mock [Context] (cacheDir + ContentResolver) 와 [SafFileBridge], [Uri] 를 생성합니다.
     *
     * # DOCUNOTE-149 Stage 4 갱신
     *
     * Uri 흐름은 [SafFileBridge] 가 위임받음. 따라서 본 helper 는 [SafFileBridge] 를
     * 반환하며 동일 atomic 정책 (LocalFileManager.newTmpFile() 위임) 을 검증합니다.
     *
     * @param targetOutputStream URI 로 복사될 output stream (null 이면 ContentResolver 가 null 반환)
     * @return Triple<SafFileBridge, Uri, mockResolver>
     */
    private fun makeMockedFileManager(
        targetOutputStream: OutputStream?
    ): Triple<SafFileBridge, Uri, ContentResolver> {
        val mockContext = mockk<Context>()
        val mockResolver = mockk<ContentResolver>()
        val mockUri = mockk<Uri>(relaxed = true)

        every { mockContext.cacheDir } returns workCacheDir
        every { mockContext.contentResolver } returns mockResolver
        every { mockResolver.openOutputStream(mockUri) } returns targetOutputStream

        val localFileManager = LocalFileManager(mockContext)
        val safFileBridge = SafFileBridge(mockContext, localFileManager)
        return Triple(safFileBridge, mockUri, mockResolver)
    }

    /** 현재 tmp 디렉토리 내 잔존 파일 목록. */
    private fun listTmpFiles(): List<File> =
        tmpDir.listFiles()?.toList().orEmpty()

    // ============================================================
    // AW-1: writer 콜백 도중 OOM/Exception → tmp 보존, target 무변경
    // ============================================================

    /**
     * AW-1: writer 콜백 중 [OutOfMemoryError] 발생 시
     * - 사용자 URI (target output stream) 으로 데이터가 복사되지 않음
     * - tmp 파일이 보존됨 (정확히 0 개일 수도 있고 부분 작성된 파일이 남을 수도 있음 — finally 의 copied=false 로 삭제 안 함)
     */
    @Test
    fun aw1_writerThrowsOom_preservesTmpAndDoesNotMutateUri() = runTest {
        // Given: target stream 은 mock 되어 있으나, writer 가 OOM 던지므로 도달하지 않아야 함
        val targetCaptured = ByteArrayOutputStream()
        val (safFileBridge, mockUri, mockResolver) = makeMockedFileManager(targetCaptured)

        var writerInvoked = false
        var thrown: Throwable? = null

        // When
        try {
            safFileBridge.writeAtomic(mockUri) { os ->
                writerInvoked = true
                // 일부만 write 후 OOM 시뮬레이션
                os.write("partial".toByteArray(Charsets.UTF_8))
                throw OutOfMemoryError("simulated OOM during serialize")
            }
        } catch (e: Throwable) {
            thrown = e
        }

        // Then
        assertThat(writerInvoked).isTrue()
        assertThat(thrown).isInstanceOf(OutOfMemoryError::class.java)
        // 사용자 URI 로의 복사는 발생하지 않음 (writer 단계에서 throw)
        assertThat(targetCaptured.toByteArray()).isEmpty()
        // tmp 파일은 보존 (copied=false → tmp.delete() 미호출)
        // 단 writer 가 OOM 으로 종료되어 일부 bytes 가 tmp 에 남아 있을 수 있음
        val remaining = listTmpFiles()
        assertThat(remaining).hasSize(1)
        assertThat(remaining[0].length()).isAtLeast(0L)
    }

    // ============================================================
    // AW-2: 정상 atomic write → tmp 즉시 삭제
    // ============================================================

    /**
     * AW-2: 정상 라운드트립 후 cache/dnote-tmp 디렉터리에 잔존 tmp 파일이 0 개임을 검증.
     */
    @Test
    fun aw2_successfulAtomicWrite_cleansTmpDirectory() = runTest {
        // Given: 실제 .dnote 직렬화 byte 를 ByteArrayOutputStream 으로 캡처
        val targetCaptured = ByteArrayOutputStream()
        val (safFileBridge, mockUri, _) = makeMockedFileManager(targetCaptured)

        val doc = DnoteIntegrationFixtures.makeSmallDocument(seed = 100L)
        val serializer = DnoteDocumentSerializer()

        // When: writeAtomic 통해 직렬화
        safFileBridge.writeAtomic(mockUri) { outputStream ->
            serializer.serialize(doc, outputStream)
        }

        // Then
        // 1) target 에 .dnote (ZIP) byte 가 도달
        val savedBytes = targetCaptured.toByteArray()
        assertThat(savedBytes).isNotEmpty()
        // ZIP 매직 바이트 (PK) 검증
        assertThat(savedBytes[0]).isEqualTo(0x50.toByte()) // P
        assertThat(savedBytes[1]).isEqualTo(0x4B.toByte()) // K

        // 2) tmp 디렉토리 잔존 파일 0
        val remaining = listTmpFiles()
        assertThat(remaining).isEmpty()
    }

    // ============================================================
    // AW-3: 동시 writeAtomic 호출 — tmp UUID 충돌 없음
    // ============================================================

    /**
     * AW-3: 동시 [LocalFileManager.writeAtomic]([Uri]) 2 회 호출 시
     * - tmp 파일은 UUID 기반이므로 충돌하지 않음
     * - 두 작업 모두 독립적인 tmp → target 복사 수행
     * - 정상 종료 후 tmp 디렉토리는 0 개로 정리됨
     *
     * 참고: 실제 race 가 발생하기 어려우므로 (UUID 충돌 확률 ~0) 본 테스트는
     * concurrent 호출이 예외 없이 완료되고 tmp 가 정리됨을 검증합니다.
     */
    @Test
    fun aw3_concurrentWriteAtomicCalls_noTmpCollisionAndAllSucceed() = runBlocking {
        // Given
        val target1 = ByteArrayOutputStream()
        val target2 = ByteArrayOutputStream()

        // 각 호출마다 독립된 fileManager + URI (단, 같은 cacheDir 공유)
        val (safFileBridge1, uri1, _) = makeMockedFileManager(target1)
        val (safFileBridge2, uri2, _) = makeMockedFileManager(target2)

        // When: 두 SafFileBridge.writeAtomic 호출 동시 실행 (DOCUNOTE-149 Stage 10)
        val deferred = listOf(
            async {
                safFileBridge1.writeAtomic(uri1) { os ->
                    os.write("payload-1".toByteArray(Charsets.UTF_8))
                }
            },
            async {
                safFileBridge2.writeAtomic(uri2) { os ->
                    os.write("payload-2".toByteArray(Charsets.UTF_8))
                }
            }
        )
        deferred.awaitAll()

        // Then: 양쪽 target 모두 데이터 도달
        assertThat(target1.toByteArray()).isEqualTo("payload-1".toByteArray(Charsets.UTF_8))
        assertThat(target2.toByteArray()).isEqualTo("payload-2".toByteArray(Charsets.UTF_8))

        // tmp 디렉토리는 모두 정리됨 (UUID 기반이므로 충돌 없음)
        val remaining = listTmpFiles()
        assertThat(remaining).isEmpty()
    }

    // ============================================================
    // AW-4: target OutputStream 예외 주입 (디스크 풀 시뮬레이션)
    // ============================================================

    /**
     * AW-4: target [OutputStream] 의 write 가 예외를 던지는 시나리오 (디스크 풀 등 OS 레벨 오류).
     * - tmp 는 정상 작성됨
     * - tmp → target 복사 도중 IOException 발생
     * - finally 절에서 copied=false 이므로 tmp 파일 보존
     * - [LocalFileManager] 가 [DomainIOException] 으로 wrap 후 throw
     */
    @Test
    fun aw4_targetStreamFailure_preservesTmp() = runTest {
        // Given: target stream 의 write 가 항상 IOException 던짐
        val brokenTarget = object : OutputStream() {
            override fun write(b: Int) {
                throw java.io.IOException("simulated disk full")
            }
            override fun write(b: ByteArray, off: Int, len: Int) {
                throw java.io.IOException("simulated disk full")
            }
        }
        val (safFileBridge, mockUri, _) = makeMockedFileManager(brokenTarget)

        var thrown: Throwable? = null

        // When
        try {
            safFileBridge.writeAtomic(mockUri) { os ->
                os.write("hello world".toByteArray(Charsets.UTF_8))
            }
        } catch (e: Throwable) {
            thrown = e
        }

        // Then
        assertThat(thrown).isInstanceOf(DomainIOException::class.java)
        assertThat(thrown!!.message).contains("Failed to copy temporary file to URI")

        // tmp 파일 보존 (정확히 1 개)
        val remaining = listTmpFiles()
        assertThat(remaining).hasSize(1)
        // tmp 안에는 writer 의 결과가 정상 작성되어 있어야 함
        assertThat(remaining[0].readBytes())
            .isEqualTo("hello world".toByteArray(Charsets.UTF_8))
    }
}
