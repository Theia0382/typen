package com.starpiece.docunote.domain.document.exception

import com.google.common.truth.Truth.assertThat
import org.junit.Test

/**
 * [DomainInvariantViolation] 단위 테스트.
 *
 * spec v0.2 §5 의 invariant ID 매핑 검증:
 * - [DomainInvariantViolation.invariantId] read-only 노출
 * - [DomainInvariantViolation.message] 형식
 * - [RuntimeException] 계층 확인 (Domain Layer 순수성)
 *
 * Domain Layer 순수성: `android.*` / `androidx.*` 의존 0.
 */
class DomainInvariantViolationTest {

    @Test
    fun `invariantId is read-only and exposes the supplied id`() {
        val ex = DomainInvariantViolation(
            message = "test message",
            invariantId = "I-EP1"
        )
        assertThat(ex.invariantId).isEqualTo("I-EP1")
    }

    @Test
    fun `message is exposed via getMessage`() {
        val ex = DomainInvariantViolation(
            message = "test message",
            invariantId = "I-D2"
        )
        assertThat(ex.message).isEqualTo("test message")
    }

    @Test
    fun `extends RuntimeException for unchecked semantics`() {
        val ex: Throwable = DomainInvariantViolation(
            message = "x",
            invariantId = "I-PP3"
        )
        assertThat(ex).isInstanceOf(RuntimeException::class.java)
    }

    @Test
    fun `multiple invariantId values supported (string opaque)`() {
        // spec §5 의 ID 그룹 (D / PP / EP / PA / R / PE / TF / FP) 가 모두 valid String
        val ids = listOf(
            "I-D2", "I-D3", "I-D4", "I-D5", "I-D6",
            "I-PP2", "I-PP3", "I-PP4",
            "I-EP1", "I-EP2", "I-EP3", "I-EP4",
            "I-TF1", "I-TF3",
            "I-PA2", "I-PE1",
            "I-P2", "I-P3"
        )
        for (id in ids) {
            val ex = DomainInvariantViolation(message = "violation: $id", invariantId = id)
            assertThat(ex.invariantId).isEqualTo(id)
        }
    }
}
