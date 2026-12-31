package com.starpiece.typen.core.storage.repository

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.google.common.truth.Truth.assertThat
import com.google.common.truth.Truth.assertWithMessage
import com.starpiece.typen.core.document.testing.createPermanentPage
import com.starpiece.typen.core.document.testing.openDocumentForTest
import com.starpiece.typen.core.document.testing.saveDocument
import com.starpiece.typen.files.FileManager
import com.starpiece.typen.files.FileOperationException
import com.starpiece.typen.files.adapter.local.LocalFileManager
import com.starpiece.typen.core.storage.serializer.DocumentSerializer
import com.starpiece.typen.core.storage.serializer.OpenMode
import com.starpiece.typen.core.storage.testing.serialize
import com.starpiece.typen.core.testing.BaseTest
import com.starpiece.typen.core.document.body.BodyOrigins
import com.starpiece.typen.core.document.body.BodyStore
import com.starpiece.typen.core.document.model.Document
import com.starpiece.typen.core.document.model.DocumentId
import com.starpiece.typen.core.document.exception.DeserializationException
import com.starpiece.typen.core.document.exception.InvalidDocumentException
import com.starpiece.typen.core.document.exception.FileNotFoundException as DomainFileNotFoundException
import com.starpiece.typen.core.document.exception.IOException as DomainIOException
import com.starpiece.typen.core.document.exception.InsufficientStorageException
import com.starpiece.typen.core.document.exception.SerializationException as DomainSerializationException
import io.mockk.coEvery
import io.mockk.mockk
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runTest
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.koin.core.context.stopKoin
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import java.io.OutputStream
import com.starpiece.typen.core.document.repository.OpenedDocument
import com.starpiece.typen.core.document.body.MemoryBodyStore
import com.starpiece.typen.testing.testFileManager

/**
 * [LocalDocumentRepository] 의 실패 분류 가드 — 실 [LocalFileManager] 결선.
 *
 * 기존 `LocalDocumentRepositoryTest` 는 파일 포트가 mockk 라 원자 쓰기의 분류를 지나지 않는다.
 * 이 클래스는 실 원자 쓰기를 거쳐 저장소가 호출자에게 내보내는 예외 타입을 고정한다.
 *
 * 저장 분류 계약(ADR-0190): 쓰기 · 동기화 단계의 표준 입출력 실패는 공간 부족이면
 * [InsufficientStorageException], 그 밖이면 도메인 `IOException` 이다 — "직렬화 오류" 가 아니다.
 * 직렬화기 자신의 직렬화 실패는 도메인 `SerializationException` 이다.
 *
 * 파일 포트가 그 계약을 어기고 표준 입출력 예외를 그대로 내보내도 저장소는 도메인 `IOException`
 * 으로 감싼다 — 이 방어 갈래만 계약 밖 포트(mockk)로 잰다.
 */
@RunWith(RobolectricTestRunner::class)
@Config(manifest = Config.NONE)
class LocalDocumentRepositoryFailureClassificationTest : BaseTest() {

    private lateinit var fileManager: LocalFileManager
    private lateinit var workDir: File

    @Before
    fun setup() {
        try {
            stopKoin()
        } catch (e: Exception) {
            // Koin 이 시작되지 않은 경우 무시
        }
        val context: Context = ApplicationProvider.getApplicationContext()
        fileManager = testFileManager(context)
        workDir = File(context.filesDir, "classification-${System.nanoTime()}").apply { mkdirs() }
    }

    /** G-R1: 직렬화 중 일반 쓰기 실패 → 도메인 IOException */
    @Test
    fun saveDocument_serializerWriteFails_classifiedAsDomainIoException() = runTest {
        val repository = repositoryThrowingOnSerialize { java.io.IOException("disk error") }

        val thrown = captureSaveFailure(repository)

        assertThat(thrown).isInstanceOf(DomainIOException::class.java)
    }

    /** G-R1: 직렬화 중 공간 부족 쓰기 실패 → InsufficientStorageException */
    @Test
    fun saveDocument_serializerWriteFailsNoSpace_classifiedAsInsufficientStorage() = runTest {
        val repository = repositoryThrowingOnSerialize {
            java.io.IOException("write failed: ENOSPC (No space left on device)")
        }

        val thrown = captureSaveFailure(repository)

        assertThat(thrown).isInstanceOf(InsufficientStorageException::class.java)
    }

    /** G-R1 대조 leg: 직렬화기 자신의 직렬화 실패 → 도메인 SerializationException */
    @Test
    fun saveDocument_serializerEncodingFails_classifiedAsDomainSerializationException() = runTest {
        val repository = repositoryThrowingOnSerialize {
            kotlinx.serialization.SerializationException("encoding failed")
        }

        val thrown = captureSaveFailure(repository)

        assertThat(thrown).isInstanceOf(DomainSerializationException::class.java)
    }

    /** 포트 계약 밖 구현이 표준 입출력 예외를 그대로 내보내면 → 도메인 IOException, 원인 보존 */
    @Test
    fun saveDocument_portLeaksRawIoException_classifiedAsDomainIoExceptionPreservingCause() = runTest {
        val port = mockk<FileManager>()
        coEvery { port.writeAtomic(any(), any()) } throws java.io.IOException("raw port failure")
        val repository = LocalDocumentRepository(port, object : DocumentSerializer {
            override fun serialize(document: Document, origins: BodyOrigins, output: OutputStream) = Unit
            override fun open(file: File, mode: OpenMode): OpenedDocument = error("이 가드에서 쓰지 않는다")
        })

        var thrown: Throwable? = null
        try {
            repository.saveDocument(Document.createEmpty(), File(workDir, "port.typen").absolutePath)
        } catch (e: Throwable) {
            thrown = e
        }

        assertThat(thrown).isInstanceOf(DomainIOException::class.java)
        // 코루틴 스택 추적 복원이 경계를 넘는 예외를 사본으로 바꿀 수 있어, 원인 보존은 사슬의 메시지로 잰다
        val causeMessages = generateSequence(thrown) { it.cause?.takeIf { cause -> cause !== it } }
            .take(8)
            .map { it.message }
            .toList()
        assertThat(causeMessages).contains("raw port failure")
    }

    // -----------------------------------------------------------------
    // DOCUNOTE-305 S3 가드 — 연산 도중 관측된 취소는 문서 예외가 아니라 취소로 나간다
    //   (ADR-0052 "취소된 시도는 저장하지 않았다" 가 저장소 계층에서 성립하는 전제).
    //   취소는 직렬화기 · 역직렬화기 안에서 요청하고, 파일 연산의 디스패처 전환 복귀에서 관측된다.
    // -----------------------------------------------------------------

    /** G-C1: 쓰기 블록 중 취소 → 호출자는 CancellationException, 목적지는 이미 새 내용으로 교체됨 */
    @Test
    fun saveDocument_cancelledDuringWrite_propagatesCancellationAfterReplacingTarget() = runTest {
        val target = File(workDir, "cancel-during-write.typen")
        lateinit var job: Job
        var serializeCalls = 0
        val repository = LocalDocumentRepository(
            fileManager,
            object : DocumentSerializer {
                override fun serialize(document: Document, origins: BodyOrigins, output: OutputStream) {
                    serializeCalls++
                    output.write(WRITTEN_CONTENT.toByteArray(Charsets.UTF_8))
                    job.cancel()
                }

                override fun open(file: File, mode: OpenMode): OpenedDocument = error("이 가드에서 쓰지 않는다")
            },
        )
        var thrown: Throwable? = null
        job = launch {
            try {
                repository.saveDocument(Document.createEmpty(), target.absolutePath)
            } catch (e: Throwable) {
                thrown = e
            }
        }
        job.join()

        // 전제 — 취소가 쓰기 블록 안에서 요청됐고, 블록은 끝까지 돌아 목적지를 교체했다
        assertThat(serializeCalls).isEqualTo(1)
        assertThat(target.readText(Charsets.UTF_8)).isEqualTo(WRITTEN_CONTENT)
        assertThat(thrown).isInstanceOf(CancellationException::class.java)
    }

    /** G-C1 대조 leg: 진입 전에 이미 취소된 저장 → CancellationException, 목적지 미생성 (현행도 같음) */
    @Test
    fun saveDocument_alreadyCancelledOnEntry_propagatesCancellationWithoutWriting() = runTest {
        val target = File(workDir, "cancel-before-entry.typen")
        var serializeCalls = 0
        val repository = LocalDocumentRepository(
            fileManager,
            object : DocumentSerializer {
                override fun serialize(document: Document, origins: BodyOrigins, output: OutputStream) {
                    serializeCalls++
                }

                override fun open(file: File, mode: OpenMode): OpenedDocument = error("이 가드에서 쓰지 않는다")
            },
        )
        var thrown: Throwable? = null
        val job = launch {
            coroutineContext.cancel()
            try {
                repository.saveDocument(Document.createEmpty(), target.absolutePath)
            } catch (e: Throwable) {
                thrown = e
            }
        }
        job.join()

        assertThat(thrown).isInstanceOf(CancellationException::class.java)
        assertThat(serializeCalls).isEqualTo(0)
        assertThat(target.exists()).isFalse()
    }

    /** G-C2: 읽기 중 취소 → 호출자는 CancellationException */
    @Test
    fun openDocument_cancelledDuringRead_propagatesCancellation() = runTest {
        val source = File(workDir, "cancel-during-read.typen").apply { writeText("bytes") }
        lateinit var job: Job
        var deserializeCalls = 0
        val bodies = CloseCountingStore()
        val repository = LocalDocumentRepository(
            fileManager,
            object : DocumentSerializer {
                override fun serialize(document: Document, origins: BodyOrigins, output: OutputStream) = Unit

                override fun open(file: File, mode: OpenMode): OpenedDocument {
                    deserializeCalls++
                    job.cancel()
                    return OpenedDocument(Document.createEmpty(), bodies)
                }
            },
        )
        var thrown: Throwable? = null
        job = launch {
            try {
                repository.openDocumentForTest(source.absolutePath)
            } catch (e: Throwable) {
                thrown = e
            }
        }
        job.join()

        assertThat(deserializeCalls).isEqualTo(1)
        assertThat(thrown).isInstanceOf(CancellationException::class.java)
        // 취소가 연 결과를 버렸다 — 연 문서(파일 핸들을 쥘 수 있는 저장소)는 저장소가 닫는다
        assertThat(bodies.closes).isEqualTo(1)
    }

    /** G-C2 대조 leg: 취소 없는 로드 → 역직렬화 결과 반환, 연 문서는 받은 쪽 몫이라 닫지 않는다 */
    @Test
    fun openDocument_notCancelled_returnsDeserializedDocument() = runTest {
        val source = File(workDir, "read.typen").apply { writeText("bytes") }
        val expected = Document.createEmpty()
        val bodies = CloseCountingStore()
        val repository = LocalDocumentRepository(
            fileManager,
            object : DocumentSerializer {
                override fun serialize(document: Document, origins: BodyOrigins, output: OutputStream) = Unit
                override fun open(file: File, mode: OpenMode): OpenedDocument = OpenedDocument(expected, bodies)
            },
        )

        assertThat(repository.openDocumentForTest(source.absolutePath)).isEqualTo(expected)
        assertThat(bodies.closes).isEqualTo(0)
    }

    /** 연 뒤 관계 불변식 검증이 실패하면 연 문서를 닫고 [InvalidDocumentException] 을 던진다. */
    @Test
    fun openDocument_validationFailsAfterOpening_closesTheOpenedDocument() = runTest {
        val source = File(workDir, "invalid.typen").apply { writeText("bytes") }
        val page = createPermanentPage("same page twice")
        val invalid = Document(id = DocumentId.generate(), pages = listOf(page, page))
        val bodies = CloseCountingStore()
        val repository = LocalDocumentRepository(
            fileManager,
            object : DocumentSerializer {
                override fun serialize(document: Document, origins: BodyOrigins, output: OutputStream) = Unit
                override fun open(file: File, mode: OpenMode): OpenedDocument = OpenedDocument(invalid, bodies)
            },
        )

        var thrown: Throwable? = null
        try {
            repository.openDocument(source.absolutePath)
        } catch (e: Throwable) {
            thrown = e
        }

        assertThat(thrown).isInstanceOf(InvalidDocumentException::class.java)
        assertThat(bodies.closes).isEqualTo(1)
    }

    /**
     * G-F1: 읽기 콜백 안의 표준 입출력 실패 — 파일 연산이 [FileOperationException.Failed] 로 바꾸고, 저장소는 그것을 도메인
     * IOException 으로 내보낸다. 역직렬화 오류로 감싸지 않는다(입출력 실패는 파일 형식 문제가 아니다).
     */
    @Test
    fun openDocument_readerIoFailure_classifiedAsDomainIoExceptionNotDeserialization() = runTest {
        val source = File(workDir, "read-io-failure.typen").apply { writeText("bytes") }
        val readFailure = java.io.IOException("read failed: EIO (I/O error)")
        val repository = LocalDocumentRepository(
            fileManager,
            object : DocumentSerializer {
                override fun serialize(document: Document, origins: BodyOrigins, output: OutputStream) = Unit
                override fun open(file: File, mode: OpenMode): OpenedDocument = throw readFailure
            },
        )

        val thrown = runCatching { repository.openDocumentForTest(source.absolutePath) }.exceptionOrNull()

        assertThat(thrown).isInstanceOf(DomainIOException::class.java)
        // 코루틴이 디스패처를 넘으며 예외 사본을 만들 수 있어(스택 복원) 원인은 사슬에서 찾는다
        assertThat(causeChainOf(thrown!!)).contains(readFailure)
        assertThat(causeChainOf(thrown).filterIsInstance<FileOperationException>()).isEmpty()
    }

    /**
     * G-F1 대조 leg: 읽기 콜백이 던진 역직렬화 오류는 파일 연산을 그대로 지나와 그대로 나간다 — 파일 연산이 표준 입출력 예외만
     * 바꾸는지 본다(저장소는 역직렬화 오류를 그대로 내보내는 종류로 다룬다).
     */
    @Test
    fun openDocument_readerThrowsDeserializationException_propagatesUnchanged() = runTest {
        val source = File(workDir, "read-document-exception.typen").apply { writeText("bytes") }
        val invalid = DeserializationException("not a document")
        val repository = LocalDocumentRepository(
            fileManager,
            object : DocumentSerializer {
                override fun serialize(document: Document, origins: BodyOrigins, output: OutputStream) = Unit
                override fun open(file: File, mode: OpenMode): OpenedDocument = throw invalid
            },
        )

        val thrown = runCatching { repository.openDocumentForTest(source.absolutePath) }.exceptionOrNull()

        assertThat(causeChainOf(thrown!!)).contains(invalid)
        assertThat(causeChainOf(thrown).filterIsInstance<FileOperationException>()).isEmpty()
    }

    /** G-F2: 삭제 중 파일이 사라짐 — 파일 연산의 [FileOperationException.NotFound] 는 문서 FileNotFoundException 이 된다. */
    @Test
    fun deleteDocument_fileVanishes_classifiedAsDocumentFileNotFound() = runTest {
        val port = mockk<FileManager>()
        coEvery { port.fileExists(any()) } returns true
        coEvery { port.deleteFile(any()) } throws FileOperationException.NotFound("gone")
        val repository = LocalDocumentRepository(port, unusedSerializer())

        val thrown = runCatching { repository.deleteDocument("/library/doc.typen") }.exceptionOrNull()

        assertThat(thrown).isInstanceOf(DomainFileNotFoundException::class.java)
    }

    /** G-F2 대조 leg: 그 밖의 삭제 실패는 도메인 IOException 이고 메시지를 옮긴다 — 파일 연산 예외는 원인 사슬에 끼지 않는다. */
    @Test
    fun deleteDocument_deleteFails_classifiedAsDomainIoExceptionWithTheMessage() = runTest {
        val failure = FileOperationException.Failed("permission denied")
        val port = mockk<FileManager>()
        coEvery { port.fileExists(any()) } returns true
        coEvery { port.deleteFile(any()) } throws failure
        val repository = LocalDocumentRepository(port, unusedSerializer())

        val thrown = runCatching { repository.deleteDocument("/library/doc.typen") }.exceptionOrNull()

        assertThat(thrown).isInstanceOf(DomainIOException::class.java)
        assertThat(thrown!!.message).isEqualTo("permission denied")
        assertThat(causeChainOf(thrown).filterIsInstance<FileOperationException>()).isEmpty()
    }

    /** 원인 사슬 — 코루틴의 스택 복원이 만든 사본을 건너 원래 예외까지 본다. */
    private fun causeChainOf(failure: Throwable): List<Throwable> = generateSequence(failure) { it.cause }.take(8).toList()

    private fun unusedSerializer(): DocumentSerializer = object : DocumentSerializer {
        override fun serialize(document: Document, origins: BodyOrigins, output: OutputStream) = error("이 가드에서 쓰지 않는다")
        override fun open(file: File, mode: OpenMode): OpenedDocument = error("이 가드에서 쓰지 않는다")
    }

    private fun repositoryThrowingOnSerialize(failure: () -> Throwable): LocalDocumentRepository =
        LocalDocumentRepository(
            fileManager,
            object : DocumentSerializer {
                override fun serialize(document: Document, origins: BodyOrigins, output: OutputStream) {
                    output.write("partial".toByteArray(Charsets.UTF_8))
                    throw failure()
                }

                override fun open(file: File, mode: OpenMode): OpenedDocument =
                    error("deserialize 는 이 가드에서 쓰지 않는다")
            },
        )

    private suspend fun captureSaveFailure(repository: LocalDocumentRepository): Throwable {
        val target = File(workDir, "doc.typen")
        var thrown: Throwable? = null
        try {
            repository.saveDocument(Document.createEmpty(), target.absolutePath)
        } catch (e: Throwable) {
            thrown = e
        }
        assertWithMessage("saveDocument 가 실패하지 않았다").that(thrown).isNotNull()
        assertWithMessage("실패한 저장이 목적지를 만들었다").that(target.exists()).isFalse()
        return thrown!!
    }

    /** 닫힌 횟수를 세는 저장소 — 원본 조회 · 고정은 빈 메모리 저장소에 맡긴다. */
    private class CloseCountingStore(private val delegate: BodyStore = MemoryBodyStore()) : BodyStore by delegate {
        var closes = 0
        override fun close() {
            closes++
        }
    }

    private companion object {
        const val WRITTEN_CONTENT = "written-before-cancel-observed"
    }
}
