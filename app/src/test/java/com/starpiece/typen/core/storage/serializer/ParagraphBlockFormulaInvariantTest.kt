package com.starpiece.typen.core.storage.serializer

import com.google.common.truth.Truth.assertThat
import com.starpiece.typen.core.document.exception.DomainInvariantViolation
import com.starpiece.typen.core.document.formula.FormulaDisplay
import com.starpiece.typen.core.document.model.FormulaPiece
import com.starpiece.typen.core.document.model.Paragraph
import com.starpiece.typen.core.document.model.ParagraphFormat
import com.starpiece.typen.core.document.model.ParagraphId
import com.starpiece.typen.core.document.model.Run
import com.starpiece.typen.core.document.model.RunId
import com.starpiece.typen.core.document.model.TextFormat
import com.starpiece.typen.core.document.model.isBlockFormula
import com.starpiece.typen.core.storage.serializer.typen.TypenDocumentSerializer
import org.junit.Assert.assertThrows
import org.junit.Test

/**
 * 블록 수식 문단 불변식 I-PA4 — 표시 형식이 블록인 수식 Run 이 든 문단은 Run 이 그 하나뿐이다(ADR-0281 · ADR-0288).
 *
 * 생성자 · 역직렬화가 위반을 거부하고, 허용 형상(블록 하나 · 인라인과 글자 · 빈 문단)은 그대로 만들어짐을 본다. 레이아웃이
 * 블록 문단을 자를 때 불변식을 지키는지는 `ParagraphRangeSplitterBlockFormulaTest` 가 본다.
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
}
