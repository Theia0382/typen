package com.starpiece.docunote.data.repository

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.google.common.truth.Truth.assertThat
import com.google.common.truth.Truth.assertWithMessage
import com.starpiece.docunote.BaseTest
import com.starpiece.docunote.data.file.FileManager
import com.starpiece.docunote.data.file.LocalFileManager
import com.starpiece.docunote.data.serializer.DocumentSerializer
import com.starpiece.docunote.domain.document.model.Document
import com.starpiece.docunote.domain.exception.IOException as DomainIOException
import com.starpiece.docunote.domain.exception.InsufficientStorageException
import com.starpiece.docunote.domain.exception.SerializationException as DomainSerializationException
import io.mockk.coEvery
import io.mockk.mockk
import kotlinx.coroutines.test.runTest
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.koin.core.context.stopKoin
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import java.io.InputStream
import java.io.OutputStream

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
@Config(manifest = Config.NONE, sdk = [33])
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
        fileManager = LocalFileManager(context)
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
            override fun serialize(document: Document, output: OutputStream) = Unit
            override fun deserialize(input: InputStream): Document = error("이 가드에서 쓰지 않는다")
        })

        var thrown: Throwable? = null
        try {
            repository.saveDocument(Document.createEmpty(), File(workDir, "port.dnote").absolutePath)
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

    private fun repositoryThrowingOnSerialize(failure: () -> Throwable): LocalDocumentRepository =
        LocalDocumentRepository(
            fileManager,
            object : DocumentSerializer {
                override fun serialize(document: Document, output: OutputStream) {
                    output.write("partial".toByteArray(Charsets.UTF_8))
                    throw failure()
                }

                override fun deserialize(input: InputStream): Document =
                    error("deserialize 는 이 가드에서 쓰지 않는다")
            },
        )

    private suspend fun captureSaveFailure(repository: LocalDocumentRepository): Throwable {
        val target = File(workDir, "doc.dnote")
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
}
