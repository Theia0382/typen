package com.starpiece.typen.domain.layout.engine

import com.google.common.truth.Truth.assertThat
import com.starpiece.typen.core.document.formula.FormulaDisplay
import com.starpiece.typen.core.document.model.FlowRange
import com.starpiece.typen.core.document.model.FormulaPiece
import com.starpiece.typen.core.document.model.Paragraph
import com.starpiece.typen.core.document.model.ParagraphFormat
import com.starpiece.typen.core.document.model.ParagraphId
import com.starpiece.typen.core.document.model.Run
import com.starpiece.typen.core.document.model.RunId
import com.starpiece.typen.core.document.model.TextFormat
import com.starpiece.typen.core.document.model.isBlockFormula
import org.junit.Test

/** 레이아웃 조각이 블록 수식 문단을 잘라도 문단 불변식 I-PA4(블록 수식 Run 은 문단에 혼자 있다)를 깨지 않는다(ADR-0288). */
class ParagraphRangeSplitterBlockFormulaTest {

    private fun block() =
        Run(RunId.generate(), Run.FORMULA_CHAR.toString(), TextFormat(), FormulaPiece("x", FormulaDisplay.BLOCK, null))

    private fun text(value: String) = Run(RunId.generate(), value, TextFormat(), null)

    private fun paragraph(vararg runs: Run) = Paragraph(ParagraphId.generate(), ParagraphFormat(), runs.toList())

    @Test
    fun `레이아웃 조각은 블록 문단을 통째 또는 빈 조각으로 자른다 (봉인)`() {
        val blockParagraph = paragraph(block())

        val (extracted, remaining, _) =
            ParagraphRangeSplitter.extractCharRangeWithParagraphSplit(listOf(blockParagraph), FlowRange(0, 0, 0, 1))

        assertThat(extracted.map { it.runs.size }).containsExactly(1)
        assertThat(extracted.single().isBlockFormula()).isTrue()
        assertThat(remaining.map { it.runs.size }).containsExactly(0, 0).inOrder()
    }

    @Test
    fun `여러 문단 조각도 블록 문단의 앞 · 뒤 경계에서 통째 또는 빈 조각으로 자른다 (봉인)`() {
        val first = paragraph(block())
        val last = paragraph(block())

        val (extracted, remaining, _) = ParagraphRangeSplitter.extractCharRangeWithParagraphSplit(
            listOf(first, paragraph(text("ab")), last),
            FlowRange(0, 1, 2, 1)
        )

        assertThat(extracted.map { it.runs.size }).containsExactly(0, 1, 1).inOrder()
        assertThat(extracted[2].isBlockFormula()).isTrue()
        assertThat(remaining.map { it.runs.size }).containsExactly(1, 0).inOrder()
        assertThat(remaining[0].isBlockFormula()).isTrue()
    }
}
