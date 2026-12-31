package com.starpiece.typen.core.layout.engine

import com.starpiece.typen.core.document.formula.FormulaFontIdentity
import com.google.common.truth.Truth.assertThat
import com.starpiece.typen.core.document.formula.FormulaDigests
import com.starpiece.typen.core.document.formula.FormulaDisplay
import com.starpiece.typen.core.document.formula.FormulaLayout
import com.starpiece.typen.core.document.formula.FormulaLayoutKey
import com.starpiece.typen.core.document.model.FormulaPiece
import com.starpiece.typen.core.document.model.Run
import com.starpiece.typen.core.document.model.RunId
import com.starpiece.typen.core.document.model.TextFormat
import com.starpiece.typen.core.layout.ITextMeasurement
import com.starpiece.typen.core.layout.model.FormulaBox
import com.starpiece.typen.core.layout.model.LineInfo
import com.starpiece.typen.core.layout.model.LineSegment
import com.starpiece.typen.core.layout.model.ParagraphLineLayout
import org.junit.Test
import com.starpiece.typen.core.layout.testing.lineSegment

/**
 * 수식이 든 줄의 가로 좌표 — hit 의 절반 규칙, 수식 앞 · 뒤 caret, run 폭 합(ADR-0281 · ADR-0287).
 *
 * 텍스트는 글자당 1,000 EMU 로 잰다. 기대값은 손으로 계산한 리터럴이다.
 */
class LineXGeometryFormulaTest {

    /** 글자당 폭 1,000 EMU · 높이 100 · baseline 90. */
    private class TableMeasurement : ITextMeasurement {
        override fun measureTextWidth(format: TextFormat, text: String): Long = text.length * 1_000L
        override fun measureTextWidth(format: TextFormat, text: String, start: Int, end: Int): Long = (end - start) * 1_000L
        override fun getTextHeight(format: TextFormat): Long = 100L
        override fun getBaselineOffset(format: TextFormat): Long = 90L
        override fun breakText(format: TextFormat, text: String, start: Int, end: Int, maxWidthEmu: Long): Int =
            minOf(end - start, (maxWidthEmu / 1_000L).toInt().coerceAtLeast(0))
    }

    /** 수식 폰트 정체 — 테스트 결과 키의 digest [FONT] 를 낸다. */
    private object Fonts : FormulaFontIdentity {
        override val fontDigest: String = FONT
    }

    private val f22 = TextFormat(fontSize = 22)

    private fun text(value: String) = Run(RunId.generate(), value, f22, null)

    private fun formula(advance: Long, ascent: Long, descent: Long) = Run(
        RunId.generate(), Run.FORMULA_CHAR.toString(), f22,
        FormulaPiece("x", FormulaDisplay.INLINE, layoutOf("x", advance, ascent, descent, f22.fontSize))
    )

    private val geometry = TableMeasurement().let { LineXGeometry(it, FormulaBoxMeasurer(Fonts, it)) }

    private fun formulaSegment(width: Long) = formula(width, 50, 5).let {
        lineSegment(it, 0, 1, width, FormulaBox(width, 50, 5, it.formula!!.layout))
    }

    @Test
    fun `수식 위 hit 는 폭의 절반 기준으로 앞 · 뒤에 붙는다`() {
        val ab = text("ab")
        val line = LineInfo(0, listOf(lineSegment(ab, 0, 2, 2_000), formulaSegment(6_000)), 100, 90, 8_000, 3)
        val layout = ParagraphLineLayout("p", listOf(line), 100)

        assertThat(geometry.locateXInLine(layout, 0, 2_000L + 2_999L).second).isEqualTo(2)
        assertThat(geometry.locateXInLine(layout, 0, 2_000L + 3_000L).second).isEqualTo(3)
    }

    @Test
    fun `양쪽 정렬 줄의 수식 단위도 절반 기준이다`() {
        val a = text("a")
        val b = text("b")
        // 단위 [0,1) a · [1,2) 수식 · [2,3) b, 간격 500 → 수식 왼쪽 = 1,000 + 500 = 1,500, 절반 경계 = 1,500 + 3,000
        val line = LineInfo(
            0, listOf(lineSegment(a, 0, 1, 1_000), formulaSegment(6_000), lineSegment(b, 0, 1, 1_000)),
            100, 90, 8_000, 3, justifyGap = 500, justifyUnitStarts = listOf(1, 2)
        )
        val layout = ParagraphLineLayout("p", listOf(line), 100)

        assertThat(geometry.locateXInLine(layout, 0, 4_499).second).isEqualTo(1)
        assertThat(geometry.locateXInLine(layout, 0, 4_500).second).isEqualTo(2)
    }

    @Test
    fun `수식 앞 · 뒤 caret X 는 수식 폭을 건너뛴다`() {
        val ab = text("ab")
        val plain = LineInfo(0, listOf(lineSegment(ab, 0, 2, 2_000), formulaSegment(6_000)), 100, 90, 8_000, 3)
        assertThat(geometry.xInContentAt(plain, 2)).isEqualTo(2_000L)
        assertThat(geometry.xInContentAt(plain, 3)).isEqualTo(8_000L)

        // 양쪽 정렬(간격 500, 단위 a · 수식 · b): 수식 앞 = 1,000 + 500, 수식 뒤 = 7,000 + 500 × 2
        val justified = LineInfo(
            0, listOf(lineSegment(text("a"), 0, 1, 1_000), formulaSegment(6_000), lineSegment(text("b"), 0, 1, 1_000)),
            100, 90, 8_000, 3, justifyGap = 500, justifyUnitStarts = listOf(1, 2)
        )
        assertThat(geometry.xInContentAt(justified, 1)).isEqualTo(1_500L)
        assertThat(geometry.xInContentAt(justified, 2)).isEqualTo(8_000L)
    }

    @Test
    fun `run 폭 합은 수식 Run 에 수식 상자 advance 를 쓴다`() {
        assertThat(geometry.measureRunsWidth(listOf(text("ab"), formula(7_000, 50, 5)))).isEqualTo(9_000L)
    }

    private companion object {
        const val FONT = "layout-test-font"

        fun layoutOf(source: String, advance: Long, ascent: Long, descent: Long, size: Int, fontDigest: String = FONT) = FormulaLayout(
            advance = advance,
            ascent = ascent,
            descent = descent,
            items = emptyList(),
            key = FormulaLayoutKey(FormulaDigests.sourceDigest(source), FormulaDisplay.INLINE, size, fontDigest, "typst 0.15.1"),
        )
    }
}
