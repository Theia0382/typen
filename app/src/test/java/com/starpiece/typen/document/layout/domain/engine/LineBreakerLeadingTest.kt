package com.starpiece.typen.document.layout.domain.engine

import com.starpiece.typen.document.Emu
import com.google.common.truth.Truth.assertThat
import com.starpiece.typen.document.model.Paragraph
import com.starpiece.typen.document.ParagraphFormat
import com.starpiece.typen.document.layout.domain.testing.LayoutEngineV2Fixtures
import com.starpiece.typen.document.layout.domain.testing.MockTextMeasurement
import org.junit.Test
import com.starpiece.typen.document.layout.domain.testing.TestFormulaFonts

/**
 * 줄 간격 배수로 늘어난 공간(`leading`)이 줄 박스 위쪽에 놓이고 baseline 이 그만큼 내려가는지.
 *
 * [MockTextMeasurement] — 글자 높이 50,000 · baseline 40,000 EMU. 기대값은 손으로 계산한 리터럴.
 */
class LineBreakerLeadingTest {

    private val breaker = LineBreaker(MockTextMeasurement(), TestFormulaFonts)

    private fun para(text: String, lineSpacing: Float): Paragraph =
        LayoutEngineV2Fixtures.paragraph(text = text, format = ParagraphFormat(lineSpacing = lineSpacing))

    @Test
    fun `double spacing puts the extra space above the glyphs`() {
        val line = breaker.calculateLineLayout(para("ab", 2.0f), Emu(10_000L)).lines.single()
        // 50,000 × 2 = 100,000 · leading 50,000 · baseline 40,000 + 50,000
        assertThat(line.lineHeight.value).isEqualTo(100_000L)
        assertThat(line.leading.value).isEqualTo(50_000L)
        assertThat(line.baselineOffset.value).isEqualTo(90_000L)
    }

    @Test
    fun `single spacing has no leading`() {
        val line = breaker.calculateLineLayout(para("ab", 1.0f), Emu(10_000L)).lines.single()
        assertThat(line.lineHeight.value).isEqualTo(50_000L)
        assertThat(line.leading.value).isEqualTo(0L)
        assertThat(line.baselineOffset.value).isEqualTo(40_000L)
    }

    @Test
    fun `spacing below one keeps leading at zero`() {
        // 0.5 → 25,000 줄 박스, leading 은 음수가 아니라 0, baseline 그대로
        val line = breaker.calculateLineLayout(para("ab", 0.5f), Emu(10_000L)).lines.single()
        assertThat(line.lineHeight.value).isEqualTo(25_000L)
        assertThat(line.leading.value).isEqualTo(0L)
        assertThat(line.baselineOffset.value).isEqualTo(40_000L)
    }

    @Test
    fun `spacing under the minimum is raised to the minimum`() {
        // 0.3 → 하한 0.5 → 25,000
        assertThat((breaker.calculateLineLayout(para("ab", 0.3f), Emu(10_000L)).lines.single().lineHeight).value).isEqualTo(25_000L)
    }

    @Test
    fun `empty paragraph gets the same leading`() {
        val line = breaker.calculateLineLayout(para("", 1.5f), Emu(10_000L)).lines.single()
        // 50,000 × 1.5 = 75,000 · leading 25,000 · baseline 65,000
        assertThat(line.lineHeight.value).isEqualTo(75_000L)
        assertThat(line.leading.value).isEqualTo(25_000L)
        assertThat(line.baselineOffset.value).isEqualTo(65_000L)
    }

    @Test
    fun `every wrapped line carries the leading`() {
        // 본문 10,000 · 글자 1,000 → 12 글자는 10 + 2 두 줄
        val lines = breaker.calculateLineLayout(para("abcdefghijkl", 2.0f), Emu(10_000L)).lines
        assertThat(lines.map { it.leading.value }).containsExactly(50_000L, 50_000L).inOrder()
        assertThat(lines.map { it.baselineOffset.value }).containsExactly(90_000L, 90_000L).inOrder()
    }
}
