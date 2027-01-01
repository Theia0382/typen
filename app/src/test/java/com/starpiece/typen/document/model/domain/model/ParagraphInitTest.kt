package com.starpiece.typen.document.model.domain.model

import com.google.common.truth.Truth.assertThat
import com.starpiece.typen.document.DomainInvariantViolation
import com.starpiece.typen.document.ParagraphFormat
import com.starpiece.typen.document.ParagraphId
import com.starpiece.typen.document.RunId
import com.starpiece.typen.document.TextFormat
import com.starpiece.typen.document.model.Paragraph
import com.starpiece.typen.document.model.Run
import org.junit.Assert.assertThrows
import org.junit.Test

/**
 * [Paragraph] init 블록 invariant 단위 테스트.
 *
 * spec §5.6 의 단일 인스턴스 invariant 가 init 시점에 강제됨을 검증:
 * - **I-PA2** (`runs` 안 [RunId] 유일)
 *
 * Domain Layer 순수성: `android.*` / `androidx.*` 의존 0.
 */
class ParagraphInitTest {

    private fun newRun(id: RunId = RunId.generate(), text: String = ""): Run =
        Run(id = id, text = text, format = TextFormat())

    @Test
    fun `Paragraph with empty runs passes init`() {
        Paragraph(
            id = ParagraphId.generate(),
            format = ParagraphFormat(),
            runs = emptyList()
        )
    }

    @Test
    fun `Paragraph with distinct RunIds passes init`() {
        Paragraph(
            id = ParagraphId.generate(),
            format = ParagraphFormat(),
            runs = listOf(newRun(), newRun(), newRun())
        )
    }

    @Test
    fun `I-PA2 init violation when runs have duplicate RunId`() {
        val sharedId = RunId.generate()
        val ex = assertThrows(DomainInvariantViolation::class.java) {
            Paragraph(
                id = ParagraphId.generate(),
                format = ParagraphFormat(),
                runs = listOf(newRun(sharedId), newRun(sharedId))
            )
        }
        assertThat(ex.invariantId).isEqualTo("I-PA2")
    }
}
