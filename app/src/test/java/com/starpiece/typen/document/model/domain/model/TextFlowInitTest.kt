package com.starpiece.typen.document.model.domain.model

import com.google.common.truth.Truth.assertThat
import com.starpiece.typen.document.DomainInvariantViolation
import com.starpiece.typen.document.ParagraphFormat
import com.starpiece.typen.document.ParagraphId
import com.starpiece.typen.document.model.Paragraph
import com.starpiece.typen.document.model.TextFlow
import org.junit.Assert.assertThrows
import org.junit.Test

/**
 * [TextFlow] init 블록 invariant 단위 테스트.
 *
 * spec §5.5 의 단일 인스턴스 invariant 가 init 시점에 강제됨을 검증:
 * - **I-TF3** (`paragraphs` 안 [ParagraphId] 유일)
 *
 * Domain Layer 순수성: `android.*` / `androidx.*` 의존 0.
 */
class TextFlowInitTest {

    private fun newParagraph(id: ParagraphId = ParagraphId.generate()): Paragraph =
        Paragraph(id = id, format = ParagraphFormat(), runs = emptyList())

    @Test
    fun `TextFlow with empty paragraphs passes init`() {
        TextFlow(paragraphs = emptyList())
    }

    @Test
    fun `TextFlow with distinct ParagraphIds passes init`() {
        TextFlow(paragraphs = listOf(newParagraph(), newParagraph(), newParagraph()))
    }

    @Test
    fun `I-TF3 init violation when paragraphs have duplicate ParagraphId`() {
        val sharedId = ParagraphId.generate()
        val ex = assertThrows(DomainInvariantViolation::class.java) {
            TextFlow(paragraphs = listOf(newParagraph(sharedId), newParagraph(sharedId)))
        }
        assertThat(ex.invariantId).isEqualTo("I-TF3")
    }
}
