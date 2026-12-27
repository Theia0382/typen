package com.starpiece.typen.core.storage.file

import android.system.ErrnoException
import android.system.OsConstants
import com.google.common.truth.Truth.assertThat
import com.starpiece.typen.core.document.exception.IOException as DomainIOException
import com.starpiece.typen.core.document.exception.InsufficientStorageException
import com.starpiece.typen.core.testing.BaseTest
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * 원자 쓰기 실패 분류 함수([isNoSpaceLeft] · [classifyWriteFailure])의 단위 계약.
 *
 * 공간 부족 판별은 원인 사슬을 최대 8원소까지 따라가며, errno 예외 원소는 errno 가 `ENOSPC` ·
 * `EDQUOT` 인지로, 그 밖의 원소는 메시지의 같은 토큰으로 판정한다. 어느 원소도 해당하지
 * 않으면 공간 부족이 아니다 — 호출자는 일반 입출력 실패로 분류한다(ADR-0190).
 *
 * errno 예외는 Robolectric 의 `OsConstants` 상수로 만든다 — 그 값은 실기기 errno 번호와 다른
 * 차례 값이라 숫자 리터럴(ENOSPC = 28)로 만들면 다른 errno 가 된다.
 */
@RunWith(RobolectricTestRunner::class)
@Config(manifest = Config.NONE)
class StorageFailuresTest : BaseTest() {

    @Test
    fun isNoSpaceLeft_errnoEdquotUnderIoException_true() {
        val failure = java.io.IOException("write failed", ErrnoException("write", OsConstants.EDQUOT))

        assertThat(failure.isNoSpaceLeft()).isTrue()
    }

    @Test
    fun isNoSpaceLeft_errnoEnospcAtTop_true() {
        assertThat(ErrnoException("fsync", OsConstants.ENOSPC).isNoSpaceLeft()).isTrue()
    }

    @Test
    fun isNoSpaceLeft_otherErrnoWithoutToken_false() {
        val failure = java.io.IOException("write failed", ErrnoException("write", OsConstants.EIO))

        assertThat(failure.isNoSpaceLeft()).isFalse()
    }

    @Test
    fun isNoSpaceLeft_edquotMessageToken_true() {
        val failure = java.io.IOException("write failed: EDQUOT (Disk quota exceeded)")

        assertThat(failure.isNoSpaceLeft()).isTrue()
    }

    @Test
    fun isNoSpaceLeft_tokenInNestedCauseMessage_true() {
        val failure = java.io.IOException(
            "outer",
            java.io.SyncFailedException("sync failed: ENOSPC (No space left on device)"),
        )

        assertThat(failure.isNoSpaceLeft()).isTrue()
    }

    @Test
    fun isNoSpaceLeft_nullMessageWithoutCause_false() {
        assertThat(java.io.IOException().isNoSpaceLeft()).isFalse()
    }

    /** 사슬의 여덟째 원소(첨자 7)까지는 판별 대상이다. */
    @Test
    fun isNoSpaceLeft_tokenAtEighthElement_true() {
        assertThat(chainWithNoSpaceTokenAt(index = 7).isNoSpaceLeft()).isTrue()
    }

    /** 아홉째 원소(첨자 8)부터는 보지 않는다 — 깊이 상한. */
    @Test
    fun isNoSpaceLeft_tokenAtNinthElement_false() {
        assertThat(chainWithNoSpaceTokenAt(index = 8).isNoSpaceLeft()).isFalse()
    }

    /** 원인이 서로를 가리키는 순환 사슬에서도 끝나고, 토큰이 없으면 공간 부족이 아니다. */
    @Test(timeout = 5_000)
    fun isNoSpaceLeft_cyclicCauseChain_terminatesFalse() {
        val first = java.io.IOException("first")
        val second = java.io.IOException("second")
        first.initCause(second)
        second.initCause(first)

        assertThat(first.isNoSpaceLeft()).isFalse()
    }

    @Test
    fun classifyWriteFailure_noSpace_insufficientStoragePreservingCause() {
        val failure = java.io.IOException("write failed", ErrnoException("write", OsConstants.ENOSPC))

        val classified = classifyWriteFailure("/target/doc.typen", failure)

        assertThat(classified).isInstanceOf(InsufficientStorageException::class.java)
        assertThat(classified.cause).isSameInstanceAs(failure)
    }

    @Test
    fun classifyWriteFailure_otherFailure_domainIoExceptionPreservingCause() {
        val failure = java.io.IOException("disk error")

        val classified = classifyWriteFailure("/target/doc.typen", failure)

        assertThat(classified).isInstanceOf(DomainIOException::class.java)
        assertThat(classified.cause).isSameInstanceAs(failure)
    }

    /**
     * 첨자 [index] 원소의 메시지에만 `ENOSPC` 토큰이 있는 사슬 — 첨자 0 이 최외곽이고, 나머지
     * 원소의 메시지에는 토큰이 없다.
     */
    private fun chainWithNoSpaceTokenAt(index: Int): Throwable {
        var current: Throwable = java.io.IOException("write failed: ENOSPC (No space left on device)")
        repeat(index) { level -> current = java.io.IOException("wrapper $level", current) }
        return current
    }
}
