package com.starpiece.typen.document.model.domain.exception

import com.google.common.truth.Truth.assertThat
import com.starpiece.typen.document.DocumentException
import com.starpiece.typen.document.FileNotFoundException
import com.starpiece.typen.document.IOException
import com.starpiece.typen.document.InsufficientStorageException
import com.starpiece.typen.files.FileOperationException
import org.junit.Test

/**
 * [DocumentException.fromFileFailure] — 파일 연산의 실패 세 갈래가 각각의 문서 예외가 되고, 메시지와 원래 원인(표준 입출력
 * 예외)을 옮긴다. 파일 연산 예외는 사슬에 끼지 않는다 — 진단 코드가 사슬로 만들어지기 때문이다(ADR-0189).
 */
class DocumentExceptionFromFileFailureTest {

    @Test
    fun notFound_becomesFileNotFoundWithTheMessage() {
        val mapped = DocumentException.fromFileFailure(FileOperationException.NotFound("File not found: /a.typen"))

        assertThat(mapped).isInstanceOf(FileNotFoundException::class.java)
        assertThat(mapped.message).isEqualTo("File not found: /a.typen")
    }

    @Test
    fun noSpace_becomesInsufficientStorageKeepingTheOriginalCause() {
        val io = java.io.IOException("write failed: ENOSPC (No space left on device)")
        val failure = FileOperationException.NoSpace("Not enough storage space while writing: /a.typen", io)

        val mapped = DocumentException.fromFileFailure(failure)

        assertThat(mapped).isInstanceOf(InsufficientStorageException::class.java)
        assertThat(mapped.message).isEqualTo("Not enough storage space while writing: /a.typen")
        assertThat(mapped.cause).isSameInstanceAs(io)
    }

    @Test
    fun failed_becomesIoExceptionKeepingTheOriginalCause() {
        val io = java.io.IOException("disk error")
        val failure = FileOperationException.Failed("Failed to move temporary file to target: /a.typen.", io)

        val mapped = DocumentException.fromFileFailure(failure)

        assertThat(mapped).isInstanceOf(IOException::class.java)
        assertThat(mapped.cause).isSameInstanceAs(io)
    }

    /** 원인 사슬에 겹친 파일 연산 예외(스택 복원의 사본 등)는 건너뛰고 원래 원인을 둔다. */
    @Test
    fun nestedFileFailures_areSkippedToTheOriginalCause() {
        val io = java.io.IOException("read failed")
        val recoveredCopy = FileOperationException.Failed("Failed to read file: /a", FileOperationException.Failed("Failed to read file: /a", io))

        val mapped = DocumentException.fromFileFailure(recoveredCopy)

        assertThat(mapped.cause).isSameInstanceAs(io)
    }

    /** 원인 없는 실패(부모 디렉터리 생성 실패 등)는 원인 없는 문서 예외가 된다. */
    @Test
    fun failedWithoutCause_becomesIoExceptionWithoutCause() {
        val mapped = DocumentException.fromFileFailure(FileOperationException.Failed("Failed to create parent directory: /lib"))

        assertThat(mapped).isInstanceOf(IOException::class.java)
        assertThat(mapped.cause).isNull()
    }

    /**
     * 진단 코드가 파일 연산 모듈을 나누기 전과 같다 — 동기화 단계의 공간 부족은 `InsufficientStorageException ← IOException ← SyncFailedException`.
     * 대조: 파일 연산 예외가 사슬에 끼면 `… ← NoSpace ← …` 가 되어 이 리터럴과 어긋난다.
     */
    @Test
    fun diagnosticCode_isTheSameAsBeforeTheFilesModule() {
        val io = java.io.IOException("write failed", java.io.SyncFailedException("sync failed: ENOSPC"))
        val mapped = DocumentException.fromFileFailure(FileOperationException.NoSpace("Not enough storage space while writing: /a", io))

        assertThat(DocumentException.failureDiagnosticCode(mapped)).isEqualTo("InsufficientStorageException ← IOException ← SyncFailedException")
    }
}
