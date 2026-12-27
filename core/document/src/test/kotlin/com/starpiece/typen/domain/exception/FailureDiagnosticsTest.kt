package com.starpiece.typen.domain.exception

import com.google.common.truth.Truth.assertThat
import com.starpiece.typen.core.document.exception.DeserializationException
import com.starpiece.typen.core.document.exception.DomainInvariantViolation
import com.starpiece.typen.core.document.exception.IOException
import org.junit.Test

/** [failureDiagnosticCode] 의 단위 계약 — 클래스 이름 · 불변식 ID 만, 예외 메시지는 싣지 않는다 (ADR-0189). */
class FailureDiagnosticsTest {

    @Test
    fun chainOfClassNames_joinedWithArrow_messageNeverIncluded() {
        val cause = IOException(
            "Failed to move temporary file to target: /data/user/0/x/files/library/abc.typen.",
            java.io.IOException("rename failed: DocumentId(raw=abc)"),
        )

        assertThat(failureDiagnosticCode(cause)).isEqualTo("IOException ← IOException")
    }

    @Test
    fun invariantViolationElement_isReplacedByInvariantId() {
        val cause = DeserializationException(
            "Failed to deserialize document: /path/doc.typen",
            DomainInvariantViolation(message = "I-PP3 violated at /path", invariantId = "I-PP3"),
        )

        assertThat(failureDiagnosticCode(cause)).isEqualTo("DeserializationException ← I-PP3")
    }

    @Test
    fun chainLongerThanFourElements_isCutAtFour() {
        val cause = IOException("a", IOException("b", IOException("c", IOException("d", IllegalStateException("e")))))

        assertThat(failureDiagnosticCode(cause)).isEqualTo("IOException ← IOException ← IOException ← IOException")
    }

    @Test
    fun cyclicChain_terminates() {
        val first = RuntimeException("first")
        val second = IllegalStateException("second", first)
        first.initCause(second)

        assertThat(failureDiagnosticCode(first)).isEqualTo("RuntimeException ← IllegalStateException")
    }

    @Test
    fun anonymousClassesAreSkipped_allAnonymousYieldsNull() {
        val anonymous = object : RuntimeException("x") {}

        assertThat(failureDiagnosticCode(anonymous)).isNull()
        assertThat(failureDiagnosticCode(IOException("wrap", anonymous))).isEqualTo("IOException")
    }

    @Test
    fun resultIsCappedAt120Characters() {
        val longId = "I-" + "X".repeat(200)
        val cause = DomainInvariantViolation(message = "m", invariantId = longId)

        val code = failureDiagnosticCode(cause)

        assertThat(code).hasLength(120)
        assertThat(code).isEqualTo(longId.take(120))
    }
}
