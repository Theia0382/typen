package com.starpiece.typen.files.adapter.local

import android.system.ErrnoException
import android.system.OsConstants
import com.google.common.truth.Truth.assertThat
import com.starpiece.typen.core.testing.BaseTest
import com.starpiece.typen.files.FileOperationException
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * 저장 실패 판별([AndroidStorageFailureClassifier.isNoSpaceLeft] · [AndroidStorageFailureClassifier.classifyWrite])의 단위 계약.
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
class AndroidStorageFailureClassifierTest : BaseTest() {

    private val classifier = AndroidStorageFailureClassifier()

    @Test
    fun isNoSpaceLeft_errnoEdquotUnderIoException_true() {
        val failure = java.io.IOException("write failed", ErrnoException("write", OsConstants.EDQUOT))

        assertThat(classifier.isNoSpaceLeft(failure)).isTrue()
    }

    @Test
    fun isNoSpaceLeft_errnoEnospcAtTop_true() {
        assertThat(classifier.isNoSpaceLeft(ErrnoException("fsync", OsConstants.ENOSPC))).isTrue()
    }

    @Test
    fun isNoSpaceLeft_otherErrnoWithoutToken_false() {
        val failure = java.io.IOException("write failed", ErrnoException("write", OsConstants.EIO))

        assertThat(classifier.isNoSpaceLeft(failure)).isFalse()
    }

    @Test
    fun isNoSpaceLeft_edquotMessageToken_true() {
        val failure = java.io.IOException("write failed: EDQUOT (Disk quota exceeded)")

        assertThat(classifier.isNoSpaceLeft(failure)).isTrue()
    }

    @Test
    fun isNoSpaceLeft_tokenInNestedCauseMessage_true() {
        val failure = java.io.IOException(
            "outer",
            java.io.SyncFailedException("sync failed: ENOSPC (No space left on device)"),
        )

        assertThat(classifier.isNoSpaceLeft(failure)).isTrue()
    }

    @Test
    fun isNoSpaceLeft_nullMessageWithoutCause_false() {
        assertThat(classifier.isNoSpaceLeft(java.io.IOException())).isFalse()
    }

    /** 사슬의 여덟째 원소(첨자 7)까지는 판별 대상이다. */
    @Test
    fun isNoSpaceLeft_tokenAtEighthElement_true() {
        assertThat(classifier.isNoSpaceLeft(chainWithNoSpaceTokenAt(index = 7))).isTrue()
    }

    /** 아홉째 원소(첨자 8)부터는 보지 않는다 — 깊이 상한. */
    @Test
    fun isNoSpaceLeft_tokenAtNinthElement_false() {
        assertThat(classifier.isNoSpaceLeft(chainWithNoSpaceTokenAt(index = 8))).isFalse()
    }

    /** 원인이 서로를 가리키는 순환 사슬에서도 끝나고, 토큰이 없으면 공간 부족이 아니다. */
    @Test(timeout = 5_000)
    fun isNoSpaceLeft_cyclicCauseChain_terminatesFalse() {
        val first = java.io.IOException("first")
        val second = java.io.IOException("second")
        first.initCause(second)
        second.initCause(first)

        assertThat(classifier.isNoSpaceLeft(first)).isFalse()
    }

    @Test
    fun classifyWrite_noSpace_noSpacePreservingCause() {
        val failure = java.io.IOException("write failed", ErrnoException("write", OsConstants.ENOSPC))

        val classified = classifier.classifyWrite("/target/doc.typen", failure)

        assertThat(classified).isInstanceOf(FileOperationException.NoSpace::class.java)
        assertThat(classified.cause).isSameInstanceAs(failure)
    }

    @Test
    fun classifyWrite_otherFailure_failedPreservingCause() {
        val failure = java.io.IOException("disk error")

        val classified = classifier.classifyWrite("/target/doc.typen", failure)

        assertThat(classified).isInstanceOf(FileOperationException.Failed::class.java)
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
