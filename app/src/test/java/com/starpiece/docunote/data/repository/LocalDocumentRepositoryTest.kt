package com.starpiece.docunote.data.repository

import com.google.common.truth.Truth.assertThat
import com.starpiece.docunote.data.file.FileManager
import com.starpiece.docunote.data.serializer.DocumentSerializer
import com.starpiece.docunote.domain.document.exception.DomainInvariantViolation
import com.starpiece.docunote.domain.document.model.Document
import com.starpiece.docunote.domain.exception.DeserializationException
import io.mockk.coEvery
import io.mockk.mockk
import kotlinx.coroutines.test.runTest
import org.junit.Test
import com.starpiece.docunote.domain.document.repository.OpenedDocument
import com.starpiece.docunote.domain.document.body.MemoryBodyStore

/**
 * [LocalDocumentRepository.openDocument] 단위 테스트 — T10 (F9 로드 일원화 회귀 가드).
 *
 * `EditorScreenHost` 가 F9 이후 유일하게 경유하는 로드 지점(`DocumentRepository.openDocument`)
 * 이 (i) 정상 문서를 그대로 반환하고 (ii) domain 검증 실패시 `DomainInvariantViolation` 을
 * cause chain 에 보존한 채 `DeserializationException` 으로 귀착함을 실증한다 — `EditorScreenHost`
 * 의 `formatLoadFailureReason` 이 이 cause chain 을 전제로 invariantId 를 복원한다.
 */
class LocalDocumentRepositoryTest {

    private val fileManager: FileManager = mockk()
    private val serializer: DocumentSerializer = mockk()
    private val repository = LocalDocumentRepository(fileManager, serializer)

    /** T10-5: 정상 문서 로드 — DocumentRepository.openDocument 경유로도 동등 결과 */
    @Test
    fun openDocument_validDocument_returnsDocumentAsIs() = runTest {
        val document = Document.createEmpty()
        coEvery { fileManager.fileExists("/path/doc.dnote") } returns true
        val opened = OpenedDocument(document, MemoryBodyStore())
        coEvery { fileManager.readStream<OpenedDocument>("/path/doc.dnote", any()) } returns opened

        val result = repository.openDocument("/path/doc.dnote")

        assertThat(result).isSameInstanceAs(opened)
        assertThat(result.document).isSameInstanceAs(document)
    }

    /** T10-6: 불변식 위반 — DomainInvariantViolation 이 cause chain 에 보존된 DeserializationException 귀착 */
    @Test
    fun openDocument_invariantViolation_wrapsAsDeserializationExceptionPreservingCause() = runTest {
        val violation = DomainInvariantViolation(
            message = "Invariant I-PP3 violation: last EphemeralPage.flowRange does not reach end of parent flow",
            invariantId = "I-PP3",
        )
        coEvery { fileManager.fileExists("/path/bad.dnote") } returns true
        coEvery { fileManager.readStream<OpenedDocument>("/path/bad.dnote", any()) } throws violation

        var thrown: Throwable? = null
        try {
            repository.openDocument("/path/bad.dnote")
        } catch (e: Throwable) {
            thrown = e
        }

        assertThat(thrown).isInstanceOf(DeserializationException::class.java)
        val cause = generateSequence(thrown) { it.cause }
            .filterIsInstance<DomainInvariantViolation>()
            .firstOrNull()
        assertThat(cause).isNotNull()
        assertThat(cause?.invariantId).isEqualTo("I-PP3")
    }
}
