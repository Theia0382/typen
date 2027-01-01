package com.starpiece.typen.document.model.domain.formula

import com.starpiece.typen.document.Emu
import com.google.common.truth.Truth.assertThat
import com.starpiece.typen.document.FormulaCurveCommand
import com.starpiece.typen.document.FormulaDisplay
import com.starpiece.typen.document.FormulaFailureKind
import com.starpiece.typen.document.FormulaFillRule
import com.starpiece.typen.document.FormulaFont
import com.starpiece.typen.document.FormulaGeometry
import com.starpiece.typen.document.FormulaItem
import com.starpiece.typen.document.FormulaLayout
import com.starpiece.typen.document.FormulaLayoutKey
import com.starpiece.typen.document.FormulaPaint
import com.starpiece.typen.document.FormulaRequest
import com.starpiece.typen.document.FormulaStroke
import com.starpiece.typen.document.FormulaTransform
import com.starpiece.typen.document.LineCap
import com.starpiece.typen.document.LineJoin
import org.junit.Assert.assertThrows
import org.junit.Test

/** 수식 조판 포트의 값 모델 — 값 동등 · 불변식 · 실패 종류 어휘. */
class FormulaModelTest {

    private val key = FormulaLayoutKey(
        sourceDigest = "a".repeat(64),
        display = FormulaDisplay.INLINE,
        fontSizeHalfPoints = 22,
        fontDigest = "b".repeat(64),
        engineVersion = "typst 0.15.1",
    )

    private fun layout(): FormulaLayout = FormulaLayout(
        advance = Emu(79_908),
        ascent = Emu(61_747),
        descent = Emu(1_537),
        items = listOf(
            FormulaItem.Glyphs(FormulaFont.MATH, Emu(139_700), listOf(3570), listOf(Emu(0L)), listOf(Emu(0L)), FormulaPaint.RunColor),
            FormulaItem.Shape(
                x = Emu(13_970), y = Emu(-34_925),
                geometry = FormulaGeometry.Line(dx = Emu(60_630), dy = Emu(0)),
                fill = null,
                fillRule = FormulaFillRule.NON_ZERO,
                stroke = FormulaStroke(FormulaPaint.Solid(0xFF000000.toInt()), Emu(6_706), LineCap.BUTT, LineJoin.MITER, 4.0, emptyList(), Emu(0)),
            ),
            FormulaItem.Group(
                transform = FormulaTransform(0.0, 1.0, -1.0, 0.0, Emu(100), Emu(200)),
                clip = FormulaGeometry.Curve(listOf(FormulaCurveCommand.MoveTo(Emu(0), Emu(0)), FormulaCurveCommand.LineTo(Emu(10), Emu(0)), FormulaCurveCommand.Close)),
                items = emptyList(),
            ),
        ),
        key = key,
    )

    @Test
    fun `layouts built from the same values are equal`() {
        assertThat(layout()).isEqualTo(layout())
        assertThat(layout().hashCode()).isEqualTo(layout().hashCode())
    }

    @Test
    fun `a different key makes a different layout`() {
        assertThat(layout().copy(key = key.copy(fontSizeHalfPoints = 44))).isNotEqualTo(layout())
        assertThat(layout().copy(key = key.copy(display = FormulaDisplay.BLOCK))).isNotEqualTo(layout())
    }

    @Test
    fun `glyph lists must have the same length`() {
        assertThrows(IllegalArgumentException::class.java) {
            FormulaItem.Glyphs(FormulaFont.TEXT, Emu(1), listOf(1, 2), listOf(Emu(0L)), listOf(Emu(0L), Emu(0L)), FormulaPaint.RunColor)
        }
        assertThrows(IllegalArgumentException::class.java) {
            FormulaItem.Glyphs(FormulaFont.TEXT, Emu(1), listOf(1), listOf(Emu(0L)), listOf(Emu(0L), Emu(0L)), FormulaPaint.RunColor)
        }
    }

    @Test
    fun `request font size must be positive`() {
        assertThrows(IllegalArgumentException::class.java) { FormulaRequest("x", FormulaDisplay.INLINE, 0) }
        assertThat(FormulaRequest("x", FormulaDisplay.INLINE, 1).fontSizeHalfPoints).isEqualTo(1)
    }

    @Test
    fun `failure kinds are the four in the formula contract`() {
        assertThat(FormulaFailureKind.entries.map { it.name })
            .containsExactly("SOURCE_ERROR", "TIMEOUT", "ENGINE_PANIC", "ENGINE_UNAVAILABLE").inOrder()
    }
}
