package com.starpiece.typen.domain.document.model

import com.google.common.truth.Truth.assertThat
import com.starpiece.typen.core.document.exception.DomainInvariantViolation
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
import com.starpiece.typen.data.serializer.typen.TypenDocumentSerializer
import com.starpiece.typen.domain.layout.engine.ParagraphRangeSplitter
import org.junit.Assert.assertThrows
import org.junit.Test

/**
 * 블록 수식 문단 불변식 I-PA4 — 표시 형식이 블록인 수식 Run 이 든 문단은 Run 이 그 하나뿐이다(ADR-0281 · ADR-0288).
 *
 * 생성자 · 역직렬화가 위반을 거부하고, 허용 형상(블록 하나 · 인라인과 글자 · 빈 문단)은 그대로 만들어지며, 레이아웃 조각이
 * 블록 문단을 잘라도 불변식을 깨지 않음을 본다.
 */
class ParagraphBlockFormulaInvariantTest {

    private val fc = Run.FORMULA_CHAR.toString()

    private fun block() = Run(RunId.generate(), fc, TextFormat(), FormulaPiece("x", FormulaDisplay.BLOCK, null))
    private fun inline() = Run(RunId.generate(), fc, TextFormat(), FormulaPiece("x", FormulaDisplay.INLINE, null))
    private fun text(value: String) = Run(RunId.generate(), value, TextFormat(), null)

    private fun paragraph(vararg runs: Run) = Paragraph(ParagraphId.generate(), ParagraphFormat(), runs.toList())

    @Test
    fun `블록 수식 Run 과 다른 Run 을 함께 담은 문단은 I-PA4 위반이다`() {
        listOf(
            listOf(block(), text("a")),
            listOf(block(), text("")),
            listOf(inline(), block()),
        ).forEach { runs ->
            val ex = assertThrows(DomainInvariantViolation::class.java) { paragraph(*runs.toTypedArray()) }
            assertThat(ex.invariantId).isEqualTo("I-PA4")
        }
    }

    @Test
    fun `블록 수식 하나 · 인라인 수식과 글자 · 빈 문단은 만들어진다`() {
        assertThat(paragraph(block()).isBlockFormula()).isTrue()
        assertThat(paragraph(inline(), text("a")).isBlockFormula()).isFalse()
        assertThat(paragraph(inline()).isBlockFormula()).isFalse()
        assertThat(paragraph().isBlockFormula()).isFalse()
        assertThat(paragraph(text("")).isBlockFormula()).isFalse()
    }

    @Test
    fun `위반 문단은 역직렬화되지 않는다`() {
        val json = TypenDocumentSerializer.createDefaultJson()
        val valid = json.encodeToString(Paragraph.serializer(), paragraph(inline(), text("a")))
        assertThat(valid).contains("\"display\":\"INLINE\"")

        val violating = valid.replace("\"display\":\"INLINE\"", "\"display\":\"BLOCK\"")
        val ex = assertThrows(DomainInvariantViolation::class.java) {
            json.decodeFromString(Paragraph.serializer(), violating)
        }
        assertThat(ex.invariantId).isEqualTo("I-PA4")
    }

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
