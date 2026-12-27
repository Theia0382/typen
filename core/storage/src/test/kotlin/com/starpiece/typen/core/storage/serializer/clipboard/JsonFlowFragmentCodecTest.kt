package com.starpiece.typen.core.storage.serializer.clipboard

import com.google.common.truth.Truth.assertThat
import com.starpiece.typen.core.document.formula.FormulaDisplay
import com.starpiece.typen.core.document.formula.FormulaFillRule
import com.starpiece.typen.core.document.formula.FormulaFont
import com.starpiece.typen.core.document.formula.FormulaGeometry
import com.starpiece.typen.core.document.formula.FormulaItem
import com.starpiece.typen.core.document.formula.FormulaLayout
import com.starpiece.typen.core.document.formula.FormulaLayoutKey
import com.starpiece.typen.core.document.formula.FormulaPaint
import com.starpiece.typen.core.document.formula.FormulaStroke
import com.starpiece.typen.core.document.formula.FormulaTransform
import com.starpiece.typen.core.document.formula.MAX_GROUP_DEPTH
import com.starpiece.typen.core.document.fragment.FlowFragment
import com.starpiece.typen.core.document.fragment.FragmentParagraph
import com.starpiece.typen.core.document.fragment.FragmentPiece
import com.starpiece.typen.core.document.model.FormulaPiece
import com.starpiece.typen.core.document.model.TextFormat
import com.starpiece.typen.core.document.shape.LineCap
import com.starpiece.typen.core.document.shape.LineJoin
import org.junit.Test

/**
 * [JsonFlowFragmentCodec] — 클립 표현의 왕복 · 판 · 해독 실패 강등 · 조판 결과 형상 검사(ADR-0293 · ADR-0296).
 */
class JsonFlowFragmentCodecTest {

    private val codec = JsonFlowFragmentCodec()
    private val big = TextFormat(fontSize = 40, bold = true)
    private val key = FormulaLayoutKey("digest", FormulaDisplay.INLINE, 40, "font", "typst 0.15.1")
    private val identity = FormulaTransform(sx = 1.0, ky = 0.0, kx = 0.0, sy = 1.0, tx = 0, ty = 0)
    private val glyphs = FormulaItem.Glyphs(FormulaFont.MATH, 139_700, listOf(3570), listOf(0L), listOf(0L), FormulaPaint.RunColor)

    private fun layoutOf(vararg items: FormulaItem) =
        FormulaLayout(advance = 79_908, ascent = 500, descent = -20, items = items.toList(), key = key)

    private fun nested(depth: Int): FormulaItem =
        (1..depth).fold(glyphs as FormulaItem) { inner, _ -> FormulaItem.Group(identity, null, listOf(inner)) }

    private fun strokedLine(thickness: Long) = FormulaItem.Shape(
        0, 0, FormulaGeometry.Line(1_000, 0), null, FormulaFillRule.NON_ZERO,
        FormulaStroke(FormulaPaint.RunColor, thickness, LineCap.BUTT, LineJoin.MITER, 4.0, emptyList(), 0)
    )

    private fun inlineFormula(layout: FormulaLayout?) =
        FlowFragment(listOf(FragmentParagraph.Inline(listOf(FragmentPiece.Formula(FormulaPiece("x", FormulaDisplay.INLINE, layout), big)))))

    private fun FlowFragment.singleFormula(): FragmentPiece.Formula =
        (paragraphs.single() as FragmentParagraph.Inline).pieces.single() as FragmentPiece.Formula

    @Test
    fun `인라인 · 블록 · 빈 줄 · 결과 있음과 없음이 그대로 왕복한다`() {
        val fragment = FlowFragment(
            listOf(
                FragmentParagraph.Inline(
                    listOf(
                        FragmentPiece.Text("가"),
                        FragmentPiece.Formula(FormulaPiece("x^2", FormulaDisplay.INLINE, layoutOf(glyphs, nested(2))), big),
                    )
                ),
                FragmentParagraph.Inline(emptyList()),
                FragmentParagraph.BlockFormula(FormulaPiece("sum_(i=1)^n i", FormulaDisplay.BLOCK, null), TextFormat(fontSize = 22)),
            )
        )

        val decoded = codec.decode(codec.encode(fragment))

        assertThat(decoded).isEqualTo(fragment)
    }

    @Test
    fun `wire 는 판과 조각을 담고 계산 속성은 싣지 않는다`() {
        val encoded = codec.encode(inlineFormula(null))

        assertThat(encoded).startsWith(VERSION_HEAD)
        assertThat(encoded).doesNotContain("containsFormula")
    }

    @Test
    fun `다른 판 · 깨진 JSON · 조각 불변식 위반은 null 이다`() {
        val encoded = codec.encode(inlineFormula(null))

        assertThat(codec.decode(encoded.replace(VERSION_1, VERSION_2))).isNull()
        assertThat(codec.decode(encoded.dropLast(3))).isNull()
        assertThat(codec.decode("not json")).isNull()
        assertThat(codec.decode(encoded.replace(DISPLAY_INLINE, DISPLAY_BLOCK))).isNull()
    }

    @Test
    fun `아주 깊게 중첩된 그룹은 해독이 실패해 null 이고 얕은 같은 구조는 해독된다`() {
        val glyphJson = codec.encode(inlineFormula(layoutOf(glyphs))).substringAfter(ITEMS_OPEN).substringBefore(ITEMS_CLOSE_KEY)
        val oneGroup = codec.encode(inlineFormula(layoutOf(nested(1))))
        val groupHead = GROUP_HEAD.find(oneGroup)!!.value
        val oneLevel = groupHead + glyphJson + "]}"
        assertThat(oneGroup).contains(oneLevel)
        fun deep(depth: Int) = oneGroup.replace(oneLevel, groupHead.repeat(depth) + glyphJson + "]}".repeat(depth))

        assertThat(codec.decode(deep(100_000))).isNull()
        assertThat(codec.decode(deep(3))).isNotNull()
    }

    @Test
    fun `형상 검사에 어긋난 결과만 버리고 수식은 남긴다`() {
        val tooDeep = codec.decode(codec.encode(inlineFormula(layoutOf(nested(MAX_GROUP_DEPTH + 1)))))!!.singleFormula()
        val atLimit = codec.decode(codec.encode(inlineFormula(layoutOf(nested(MAX_GROUP_DEPTH)))))!!.singleFormula()
        val negativeStroke = codec.decode(codec.encode(inlineFormula(layoutOf(strokedLine(thickness = -1)))))!!.singleFormula()

        assertThat(tooDeep.formula.source).isEqualTo("x")
        assertThat(tooDeep.format).isEqualTo(big)
        assertThat(tooDeep.formula.layout).isNull()
        assertThat(atLimit.formula.layout).isNotNull()
        assertThat(negativeStroke.formula.layout).isNull()
    }

    @Test
    fun `NaN · 무한 수치는 Json 이 받지 않아 조각 전체가 해독 실패다`() {
        val encoded = codec.encode(inlineFormula(layoutOf(nested(1))))
        assertThat(encoded).contains(SX_ONE)

        assertThat(codec.decode(encoded.replace(SX_ONE, SX_NAN))).isNull()
        assertThat(codec.decode(encoded.replace(SX_ONE, SX_HUGE))).isNull()
    }

    private companion object {
        const val VERSION_HEAD = "{\"version\":1,\"fragment\":"
        const val VERSION_1 = "\"version\":1"
        const val VERSION_2 = "\"version\":2"
        const val DISPLAY_INLINE = "\"display\":\"INLINE\""
        const val DISPLAY_BLOCK = "\"display\":\"BLOCK\""
        const val ITEMS_OPEN = "\"items\":["
        const val ITEMS_CLOSE_KEY = "],\"key\""
        const val SX_ONE = "\"sx\":1.0"
        const val SX_NAN = "\"sx\":NaN"
        const val SX_HUGE = "\"sx\":1e400"
        val GROUP_HEAD = Regex("\\{\"type\":\"group\".*?\"items\":\\[")
    }
}
