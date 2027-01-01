package com.starpiece.typen.document

import com.google.common.truth.Truth.assertThat
import com.starpiece.typen.document.FormulaDisplay
import com.starpiece.typen.document.FormulaFillRule
import com.starpiece.typen.document.FormulaFont
import com.starpiece.typen.document.FormulaGeometry
import com.starpiece.typen.document.FormulaItem
import com.starpiece.typen.document.FormulaLayout
import com.starpiece.typen.document.FormulaLayoutKey
import com.starpiece.typen.document.FormulaPaint
import com.starpiece.typen.document.FormulaStroke
import com.starpiece.typen.document.FormulaTransform
import com.starpiece.typen.document.LineCap
import com.starpiece.typen.document.LineJoin
import com.starpiece.typen.document.model.domain.testing.groupDepth
import org.junit.Test

/**
 * [FormulaLayout.isWellFormed] — 렌더러로 바로 가는 값의 형상 검사(ADR-0296). 상한 · 값마다 걸리는 형태와 바로 그 앞의 정상 형태를 짝으로 둔다.
 */
class FormulaLayoutWellFormedTest {

    private val key = FormulaLayoutKey("digest", FormulaDisplay.INLINE, 22, "font", "typst 0.15.1")
    private val identity = FormulaTransform(sx = 1.0, ky = 0.0, kx = 0.0, sy = 1.0, tx = Emu(0), ty = Emu(0))
    private val glyphs = FormulaItem.Glyphs(FormulaFont.MATH, Emu(139_700), listOf(1), listOf(Emu(0L)), listOf(Emu(0L)), FormulaPaint.RunColor)

    private fun layoutOf(vararg items: FormulaItem, descent: Long = 100) =
        FormulaLayout(advance = Emu(1_000), ascent = Emu(500), descent = Emu(descent), items = items.toList(), key = key)

    private fun nested(depth: Int, transform: FormulaTransform = identity): FormulaItem =
        (1..depth).fold(glyphs as FormulaItem) { inner, _ -> FormulaItem.Group(transform, null, listOf(inner)) }

    private fun stroke(thickness: Long = 12_700, miterLimit: Double = 4.0, dash: List<Long> = emptyList()) =
        FormulaStroke(FormulaPaint.RunColor, Emu(thickness), LineCap.BUTT, LineJoin.MITER, miterLimit, dash.map(::Emu), Emu(0))

    private fun line(stroke: FormulaStroke) =
        FormulaItem.Shape(Emu(0), Emu(0), FormulaGeometry.Line(Emu(1_000), Emu(0)), null, FormulaFillRule.NON_ZERO, stroke)

    @Test
    fun `그룹 중첩이 상한을 넘으면 어긋나고 상한까지는 맞다`() {
        assertThat(layoutOf(nested(FormulaLayout.MAX_GROUP_DEPTH + 1)).isWellFormed()).isFalse()
        assertThat(layoutOf(nested(FormulaLayout.MAX_GROUP_DEPTH)).isWellFormed()).isTrue()
    }

    @Test
    fun `변환 계수가 NaN 이거나 무한이면 어긋난다`() {
        assertThat(layoutOf(nested(1, identity.copy(sx = Double.NaN))).isWellFormed()).isFalse()
        assertThat(layoutOf(nested(1, identity.copy(ky = Double.POSITIVE_INFINITY))).isWellFormed()).isFalse()
        assertThat(layoutOf(nested(1, identity.copy(sx = 0.5, kx = -0.25))).isWellFormed()).isTrue()
    }

    @Test
    fun `선 굵기 · 점선 간격이 음수이거나 이음 한계가 NaN 이면 어긋난다`() {
        assertThat(layoutOf(line(stroke(thickness = -1))).isWellFormed()).isFalse()
        assertThat(layoutOf(line(stroke(dash = listOf(12_700, -1)))).isWellFormed()).isFalse()
        assertThat(layoutOf(line(stroke(miterLimit = Double.NaN))).isWellFormed()).isFalse()
        assertThat(layoutOf(line(stroke(thickness = 0, dash = listOf(0, 12_700)))).isWellFormed()).isTrue()
    }

    @Test
    fun `글자 크기가 0 이면 어긋난다`() {
        assertThat(layoutOf(glyphs.copy(size = Emu(0))).isWellFormed()).isFalse()
        assertThat(layoutOf(glyphs.copy(size = Emu(1))).isWellFormed()).isTrue()
    }

    @Test
    fun `경계 값의 부호는 보지 않는다 — 음수 descent 도 맞다`() {
        assertThat(layoutOf(glyphs, descent = -200).isWellFormed()).isTrue()
    }

    @Test
    fun `그룹 깊이를 잰다`() {
        assertThat(layoutOf(glyphs).groupDepth()).isEqualTo(0)
        assertThat(layoutOf(nested(3), glyphs).groupDepth()).isEqualTo(3)
    }
}
