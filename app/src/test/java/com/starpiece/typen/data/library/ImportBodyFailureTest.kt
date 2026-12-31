package com.starpiece.typen.data.library

import com.google.common.truth.Truth.assertThat
import com.starpiece.typen.core.document.body.BodyUnavailableException
import com.starpiece.typen.core.document.exception.CorruptedContainerException
import com.starpiece.typen.core.document.exception.InsufficientStorageException
import org.junit.Test
import java.util.zip.ZipException
import com.starpiece.typen.core.document.exception.IOException as DomainIOException
import com.starpiece.typen.files.adapter.local.AndroidStorageFailureClassifier

/** [importBodyFailure] — 본문 선검증 실패를 원인 사슬로 문서 예외에 사상한다. */
class ImportBodyFailureTest {

    private fun unavailable(cause: Throwable?) = BodyUnavailableException("stroke-key").apply { if (cause != null) initCause(cause) }

    @Test
    fun `원인이 컨테이너 손상이면 컨테이너 손상`() {
        val result = importBodyFailure(unavailable(CorruptedContainerException("체크섬 불일치")), AndroidStorageFailureClassifier())

        assertThat(result).isInstanceOf(CorruptedContainerException::class.java)
    }

    @Test
    fun `원인이 ZIP 예외면 입출력보다 먼저 컨테이너 손상`() {
        val result = importBodyFailure(unavailable(ZipException("invalid entry")), AndroidStorageFailureClassifier())

        assertThat(result).isInstanceOf(CorruptedContainerException::class.java)
    }

    @Test
    fun `원인이 ENOSPC 입출력이면 공간 부족`() {
        val result = importBodyFailure(unavailable(java.io.IOException("read failed: ENOSPC (No space left on device)")), AndroidStorageFailureClassifier())

        assertThat(result).isInstanceOf(InsufficientStorageException::class.java)
    }

    @Test
    fun `원인이 그 밖의 입출력이면 도메인 입출력 예외`() {
        val result = importBodyFailure(unavailable(java.io.IOException("read failed: EIO (I/O error)")), AndroidStorageFailureClassifier())

        assertThat(result).isInstanceOf(DomainIOException::class.java)
    }

    @Test
    fun `원인이 없으면 컨테이너 손상`() {
        val result = importBodyFailure(unavailable(null), AndroidStorageFailureClassifier())

        assertThat(result).isInstanceOf(CorruptedContainerException::class.java)
    }

    @Test
    fun `사상한 예외는 원래 예외를 원인으로 보존한다`() {
        val original = unavailable(CorruptedContainerException("체크섬 불일치"))

        assertThat(importBodyFailure(original, AndroidStorageFailureClassifier()).cause).isSameInstanceAs(original)
    }
}
