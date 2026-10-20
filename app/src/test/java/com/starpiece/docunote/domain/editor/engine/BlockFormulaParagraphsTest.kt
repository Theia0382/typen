package com.starpiece.docunote.domain.editor.engine

import com.google.common.truth.Truth.assertThat
import com.starpiece.docunote.domain.document.model.FormulaPiece
import com.starpiece.docunote.domain.document.model.Paragraph
import com.starpiece.docunote.domain.document.model.ParagraphFormat
import com.starpiece.docunote.domain.document.model.ParagraphId
import com.starpiece.docunote.domain.document.model.Run
import com.starpiece.docunote.domain.document.model.RunId
import com.starpiece.docunote.domain.document.model.TextAlignment
import com.starpiece.docunote.domain.document.model.TextFormat
import com.starpiece.docunote.domain.formula.FormulaDisplay
import org.junit.Test

/**
 * 블록 수식 문단 규칙의 판정 — 블록 문단 서식 · 이웃 서식 · 두 문단 잇기의 처분(ADR-0288).
 *
 * 기대 서식은 손으로 적은 리터럴이다.
 */
class BlockFormulaParagraphsTest {

    private val f15 = ParagraphFormat(alignment = TextAlignment.LEFT, lineSpacing = 1.5f)
    private val right = ParagraphFormat(alignment = TextAlignment.RIGHT, lineSpacing = 2.0f)
    private val blockFormat = ParagraphFormat(alignment = TextAlignment.CENTER, lineSpacing = 1.5f)

    private fun block(format: ParagraphFormat = blockFormat) = Paragraph(
        ParagraphId.generate(),
        format,
        listOf(Run(RunId.generate(), Run.FORMULA_CHAR.toString(), TextFormat(), FormulaPiece("x", FormulaDisplay.BLOCK, null)))
    )

    private fun text(value: String, format: ParagraphFormat = f15) =
        Paragraph(ParagraphId.generate(), format, listOf(Run(RunId.generate(), value, TextFormat(), null)))

    private fun empty(format: ParagraphFormat = f15) =
        Paragraph(ParagraphId.generate(), format, listOf(Run(RunId.generate(), "", TextFormat(), null)))

    // ── blockFormat ────────────────────────────────────────────────────────────────────────────

    @Test
    fun `블록 문단 서식은 넣은 자리 서식에서 정렬만 가운데 · 첫 줄 들여쓰기만 0 이다`() {
        val host = ParagraphFormat(
            alignment = TextAlignment.JUSTIFY,
            leftIndent = 100L,
            rightIndent = 200L,
            firstLineIndent = 228_600L,
            lineSpacing = 1.5f,
            spaceBefore = 300L,
            spaceAfter = 400L,
        )

        assertThat(BlockFormulaParagraphs.blockFormat(host)).isEqualTo(
            ParagraphFormat(
                alignment = TextAlignment.CENTER,
                leftIndent = 100L,
                rightIndent = 200L,
                firstLineIndent = 0L,
                lineSpacing = 1.5f,
                spaceBefore = 300L,
                spaceAfter = 400L,
            )
        )
    }

    // ── neighborFormat ─────────────────────────────────────────────────────────────────────────

    @Test
    fun `이웃 서식은 앞쪽의 블록 아닌 문단이 우선이고 블록 문단은 건너뛴다`() {
        val paragraphs = listOf(text("앞", right), block(), empty(), text("뒤"))

        assertThat(BlockFormulaParagraphs.neighborFormat(paragraphs, 2)).isEqualTo(right)
    }

    @Test
    fun `앞쪽에 블록 아닌 문단이 없으면 뒤쪽에서 찾는다`() {
        val paragraphs = listOf(block(), empty(), block(), text("뒤", right))

        assertThat(BlockFormulaParagraphs.neighborFormat(paragraphs, 1)).isEqualTo(right)
    }

    @Test
    fun `이웃이 모두 블록이거나 없으면 기본 서식이다`() {
        assertThat(BlockFormulaParagraphs.neighborFormat(listOf(block(), empty(right), block()), 1)).isEqualTo(ParagraphFormat())
        assertThat(BlockFormulaParagraphs.neighborFormat(listOf(empty(right)), 0)).isEqualTo(ParagraphFormat())
    }

    @Test
    fun `대상 문단 자신의 서식은 쓰지 않는다`() {
        val paragraphs = listOf(text("앞"), empty(right))

        assertThat(BlockFormulaParagraphs.neighborFormat(paragraphs, 1)).isEqualTo(f15)
    }

    // ── joinOf ─────────────────────────────────────────────────────────────────────────────────

    @Test
    fun `블록 문단이 없으면 잇는다`() {
        assertThat(BlockFormulaParagraphs.joinOf(text("a"), text("b"))).isEqualTo(BlockJoin.MERGE)
        assertThat(BlockFormulaParagraphs.joinOf(empty(), text("b"))).isEqualTo(BlockJoin.MERGE)
        assertThat(BlockFormulaParagraphs.joinOf(empty(), empty())).isEqualTo(BlockJoin.MERGE)
    }

    @Test
    fun `블록 문단과 빈 문단이면 블록 문단만 남긴다`() {
        assertThat(BlockFormulaParagraphs.joinOf(block(), empty())).isEqualTo(BlockJoin.KEEP_HEAD)
        assertThat(BlockFormulaParagraphs.joinOf(block(), Paragraph(ParagraphId.generate(), f15, emptyList())))
            .isEqualTo(BlockJoin.KEEP_HEAD)
        assertThat(BlockFormulaParagraphs.joinOf(empty(), block())).isEqualTo(BlockJoin.KEEP_TAIL)
        assertThat(BlockFormulaParagraphs.joinOf(Paragraph(ParagraphId.generate(), f15, emptyList()), block()))
            .isEqualTo(BlockJoin.KEEP_TAIL)
    }

    @Test
    fun `블록 문단과 글자 문단 · 블록 문단끼리는 잇지 않는다`() {
        assertThat(BlockFormulaParagraphs.joinOf(block(), text("b"))).isEqualTo(BlockJoin.SEPARATE)
        assertThat(BlockFormulaParagraphs.joinOf(text("a"), block())).isEqualTo(BlockJoin.SEPARATE)
        assertThat(BlockFormulaParagraphs.joinOf(block(), block())).isEqualTo(BlockJoin.SEPARATE)
    }
}
