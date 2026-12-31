package com.starpiece.typen.core.typography

import com.starpiece.typen.core.layout.engine.FormulaBoxMeasurer
import com.starpiece.typen.core.document.formula.FormulaFontIdentity
import com.google.common.truth.Truth.assertThat
import com.starpiece.typen.core.document.formula.FormulaDisplay
import com.starpiece.typen.core.document.formula.FormulaLayout
import com.starpiece.typen.core.document.formula.FormulaLayoutKey
import com.starpiece.typen.core.document.model.Document
import com.starpiece.typen.core.document.model.DocumentId
import com.starpiece.typen.core.document.model.FontFamily
import com.starpiece.typen.core.document.model.FormulaPiece
import com.starpiece.typen.core.document.model.PageId
import com.starpiece.typen.core.document.model.PageMargins
import com.starpiece.typen.core.document.model.PageSettings
import com.starpiece.typen.core.document.model.PageSize
import com.starpiece.typen.core.document.model.Paragraph
import com.starpiece.typen.core.document.model.ParagraphFormat
import com.starpiece.typen.core.document.model.ParagraphId
import com.starpiece.typen.core.document.model.PermanentPage
import com.starpiece.typen.core.document.model.Run
import com.starpiece.typen.core.document.model.RunId
import com.starpiece.typen.core.document.model.TextFlow
import com.starpiece.typen.core.document.model.TextFormat
import com.starpiece.typen.core.layout.ITextMeasurement
import com.starpiece.typen.core.layout.LayoutEngineImpl
import com.starpiece.typen.core.layout.model.LineInfo
import org.junit.Test
import com.starpiece.typen.core.layout.engine.LineBreaker
import com.starpiece.typen.platform.logging.api.NoOpLogger

/**
 * 인라인 수식의 측정 · 줄바꿈 · 줄 높이 · 캐시 해시(ADR-0281 · ADR-0287).
 *
 * 기대값은 아래 측정 표에서 손으로 계산한 리터럴이다 — 줄 높이 산식을 테스트 안에서 다시 계산하지 않는다.
 */
class FormulaLayoutTest {

    /**
     * 수기 측정 — 글자당 폭 1,000 EMU(굵게면 1,100). 높이 · baseline 은 글자 크기별 표:
     * 22 → 높이 100 · baseline 90 (아래 10), 18 → 높이 95 · baseline 60 (아래 35). 그 밖 크기는 22 와 같다.
     */
    private class TableMeasurement : ITextMeasurement {
        private fun charWidth(format: TextFormat) = if (format.bold) 1_100L else 1_000L
        override fun measureTextWidth(format: TextFormat, text: String): Long = text.length * charWidth(format)
        override fun measureTextWidth(format: TextFormat, text: String, start: Int, end: Int): Long = (end - start) * charWidth(format)
        override fun getTextHeight(format: TextFormat): Long = if (format.fontSize == 18) 95L else 100L
        override fun getBaselineOffset(format: TextFormat): Long = if (format.fontSize == 18) 60L else 90L
        override fun breakText(format: TextFormat, text: String, start: Int, end: Int, maxWidthEmu: Long): Int =
            minOf(end - start, (maxWidthEmu / charWidth(format)).toInt().coerceAtLeast(0))
    }

    /** 수식 폰트 정체 — 테스트 결과 키의 digest [FONT] 를 낸다. */
    private object Fonts : FormulaFontIdentity {
        override val fontDigest: String = FONT
    }

    private val measurement = TableMeasurement()
    private val fonts = Fonts
    private val breaker = LineBreaker(measurement, fonts)
    private val f22 = TextFormat(fontSize = 22)
    private val f18 = TextFormat(fontSize = 18)

    private fun text(value: String, format: TextFormat = f22) = Run(RunId.generate(), value, format, null)

    private fun formula(advance: Long, ascent: Long, descent: Long, source: String = "x", format: TextFormat = f22) = Run(
        RunId.generate(), Run.FORMULA_CHAR.toString(), format,
        FormulaPiece(source, FormulaDisplay.INLINE, layoutOf(source, advance, ascent, descent, format.fontSize))
    )

    private fun paragraph(vararg runs: Run, lineSpacing: Float = 1.0f, id: ParagraphId = ParagraphId.generate()) =
        Paragraph(id, ParagraphFormat(lineSpacing = lineSpacing), runs.toList())

    private fun LineInfo.metrics() = Triple(lineHeight, baselineOffset, leading)

    // ── 줄 높이 (텍스트 줄은 지금 산식 그대로) ───────────────────────────────────────────────

    @Test
    fun `텍스트만 든 줄은 높이 최댓값 · baseline 최댓값을 따로 쓴다 (봉인)`() {
        val line = breaker.calculateLineLayout(paragraph(text("ab", f22), text("cd", f18)), 100_000).lines.single()

        // 22: (100, 90), 18: (95, 60) → raw = max 높이 100, baseline = max baseline 90
        assertThat(line.metrics()).isEqualTo(Triple(100L, 90L, 0L))
    }

    @Test
    fun `텍스트 박스 안에 드는 수식이 든 줄은 텍스트 줄과 높이가 같다`() {
        val line = breaker.calculateLineLayout(paragraph(text("ab"), formula(5_000, ascent = 50, descent = 5)), 100_000).lines.single()

        assertThat(line.metrics()).isEqualTo(Triple(100L, 90L, 0L))
    }

    @Test
    fun `아래로 깊은 수식은 줄 아래를 늘린다`() {
        val line = breaker.calculateLineLayout(paragraph(text("ab"), formula(5_000, ascent = 50, descent = 40)), 100_000).lines.single()

        // top = max(90, 50) = 90, bottom = max(100 − 90, 40) = 40 → 130
        assertThat(line.metrics()).isEqualTo(Triple(130L, 90L, 0L))
    }

    @Test
    fun `위로 높은 수식은 줄 위를 늘리고 baseline 을 내린다`() {
        val line = breaker.calculateLineLayout(paragraph(text("ab"), formula(5_000, ascent = 120, descent = 5)), 100_000).lines.single()

        // top = 120, bottom = max(10, 5) = 10 → 130
        assertThat(line.metrics()).isEqualTo(Triple(130L, 120L, 0L))
    }

    @Test
    fun `위 · 아래로 모두 큰 수식`() {
        val line = breaker.calculateLineLayout(paragraph(text("ab"), formula(5_000, ascent = 120, descent = 40)), 100_000).lines.single()

        assertThat(line.metrics()).isEqualTo(Triple(160L, 120L, 0L))
    }

    @Test
    fun `수식만 든 줄도 그 글자 크기 텍스트 줄 이상이다`() {
        val line = breaker.calculateLineLayout(paragraph(formula(5_000, ascent = 30, descent = 5)), 100_000).lines.single()

        assertThat(line.metrics()).isEqualTo(Triple(100L, 90L, 0L))
    }

    @Test
    fun `줄 간격 배수는 수식 줄의 raw 높이에 곱한다`() {
        val line = breaker.calculateLineLayout(
            paragraph(text("ab"), formula(5_000, ascent = 50, descent = 40), lineSpacing = 1.5f), 100_000
        ).lines.single()

        // raw 130 → 줄 195, leading 65, baseline 65 + 90 = 155
        assertThat(line.metrics()).isEqualTo(Triple(195L, 155L, 65L))
    }

    @Test
    fun `수식이 든 문단의 텍스트 전용 줄은 텍스트 문단과 같은 값이다`() {
        // 폭 4,000: "abcd" 가 첫 줄을 채우고 수식(깊음)은 둘째 줄
        val lines = breaker.calculateLineLayout(paragraph(text("abcd"), formula(3_000, ascent = 50, descent = 40)), 4_000).lines

        assertThat(lines.map { it.metrics() }).containsExactly(Triple(100L, 90L, 0L), Triple(130L, 90L, 0L)).inOrder()
    }

    // ── 수식 segment · 넘침 · 자리 표지 ────────────────────────────────────────────────────

    @Test
    fun `수식 segment 의 폭은 저장 결과의 advance 이고 상자를 싣는다`() {
        val line = breaker.calculateLineLayout(paragraph(text("ab"), formula(7_000, 50, 5), text("c")), 100_000).lines.single()

        assertThat(line.segments.map { it.widthEMU }).containsExactly(2_000L, 7_000L, 1_000L).inOrder()
        assertThat(line.segments[1].formula!!.advance).isEqualTo(7_000L)
        assertThat(line.segments[1].formula!!.layout).isNotNull()
        assertThat(line.segments.map { it.formula == null }).containsExactly(true, false, true).inOrder()
    }

    @Test
    fun `들어가지 않는 수식은 다음 줄로 가고 줄보다 넓은 수식은 혼자 한 줄이다`() {
        val lines = breaker.calculateLineLayout(
            paragraph(text("aaaa"), formula(7_000, 50, 5), formula(20_000, 50, 5)), 10_000
        ).lines

        assertThat(lines.map { line -> line.segments.map { it.widthEMU } })
            .containsExactly(listOf(4_000L), listOf(7_000L), listOf(20_000L)).inOrder()
        assertThat(lines.map { it.endCharOffset }).containsExactly(4, 5, 6).inOrder()
    }

    @Test
    fun `결과가 없거나 무효인 수식은 자리 표지 폭이다`() {
        val missing = Run(RunId.generate(), Run.FORMULA_CHAR.toString(), f22, FormulaPiece("x^2", FormulaDisplay.INLINE, null))
        val staleFont = Run(
            RunId.generate(), Run.FORMULA_CHAR.toString(), f22,
            FormulaPiece("x^2", FormulaDisplay.INLINE, layoutOf("x^2", 7_000, 50, 5, 22, fontDigest = "old-font"))
        )

        val widths = breaker.calculateLineLayout(paragraph(missing, staleFont), 100_000).lines.single().segments.map { it.widthEMU }

        // "$x^2$" 5 자 × 1,000
        assertThat(widths).containsExactly(5_000L, 5_000L).inOrder()
    }

    @Test
    fun `줄 조각은 Run 의 ID · 서식 · 텍스트를 싣고 수식 조각만 자리 표지를 그릴 수식 원문을 싣는다`() {
        val ab = text("ab")
        val missing = Run(RunId.generate(), Run.FORMULA_CHAR.toString(), f18, FormulaPiece("x^2", FormulaDisplay.INLINE, null))

        val segments = breaker.calculateLineLayout(paragraph(ab, missing), 100_000).lines.single().segments

        assertThat(segments.map { it.runId }).containsExactly(ab.id, missing.id).inOrder()
        assertThat(segments.map { it.format }).containsExactly(TextFormat(fontSize = 22), TextFormat(fontSize = 18)).inOrder()
        assertThat(segments.map { it.runText }).containsExactly("ab", "\uFFFC").inOrder()
        assertThat(segments[0].formulaPiece).isNull()
        assertThat(segments[1].formulaPiece).isEqualTo(FormulaPiece("x^2", FormulaDisplay.INLINE, null))
        assertThat(segments[1].formula!!.layout).isNull()
    }

    @Test
    fun `자리 표지 폭은 수식 Run 의 굵게 · 글꼴과 무관하다`() {
        val plainRun = Run(RunId.generate(), Run.FORMULA_CHAR.toString(), f22, FormulaPiece("ab", FormulaDisplay.INLINE, null))
        val boldSerif = Run(
            RunId.generate(), Run.FORMULA_CHAR.toString(), TextFormat(fontSize = 22, bold = true, fontFamily = FontFamily.SERIF),
            FormulaPiece("ab", FormulaDisplay.INLINE, null)
        )

        val boxes = FormulaBoxMeasurer(fonts, measurement)
        assertThat(boxes.measure(plainRun).advance).isEqualTo(4_000L)
        assertThat(boxes.measure(boldSerif).advance).isEqualTo(4_000L)
    }

    @Test
    fun `자리 표지 문자열은 공백을 접고 32 코드 포인트에서 자른다`() {
        assertThat(FormulaPiece("  a \n\t b  ", FormulaDisplay.INLINE, null).placeholderText()).isEqualTo("\$a b\$")
        val long = "x".repeat(40)
        assertThat(FormulaPiece(long, FormulaDisplay.INLINE, null).placeholderText())
            .isEqualTo("\$" + "x".repeat(32) + "…\$")
    }

    @Test
    fun `텍스트 Run 안의 U+FFFC 는 글자로 재고 수식 상자를 묻지 않는다`() {
        val line = breaker.calculateLineLayout(paragraph(text("a" + Run.FORMULA_CHAR + "b")), 100_000).lines.single()

        // 수식 상자로 잘못 보내면 수식 조각이 없는 Run 이라 상자 측정이 IllegalArgumentException 을 던져 이 테스트가 실패한다
        assertThat(line.segments.single().widthEMU).isEqualTo(3_000L)
        assertThat(line.segments.single().formula).isNull()
    }

    // ── 줄 레이아웃 캐시 ──────────────────────────────────────────────────────────────────

    private val settings = PageSettings(
        pageSize = PageSize(widthEmu = 200_000, heightEmu = 400_000),
        margins = PageMargins(left = 0, top = 0, right = 0, bottom = 0)
    )

    private fun documentOf(paragraph: Paragraph) = Document(
        DocumentId.generate(),
        listOf(PermanentPage(PageId.generate(), settings, emptyList(), TextFlow(listOf(paragraph)), emptyList())),
        null
    )

    @Test
    fun `수식 소스만 바뀐 문단(같은 텍스트)은 줄 레이아웃을 다시 계산한다`() {
        val engine = LayoutEngineImpl(measurement, breaker, formulaFonts = fonts, logger = NoOpLogger)
        val id = ParagraphId.generate()
        val before = documentOf(paragraph(text("ab"), formula(3_000, 50, 5, source = "x"), id = id))
        val after = documentOf(paragraph(text("ab"), formula(9_000, 50, 5, source = "y"), id = id))

        val widthBefore = engine.getLineLayout(engine.layoutDocument(before), id, 200_000)!!.lines.single().width
        val widthAfter = engine.getLineLayout(engine.layoutDocument(after), id, 200_000)!!.lines.single().width

        assertThat(widthBefore).isEqualTo(5_000L)
        assertThat(widthAfter).isEqualTo(11_000L)
    }

    @Test
    fun `대조 — 텍스트를 바꾼 문단은 줄 레이아웃을 다시 계산한다`() {
        val engine = LayoutEngineImpl(measurement, breaker, formulaFonts = fonts, logger = NoOpLogger)
        val id = ParagraphId.generate()
        val before = documentOf(paragraph(text("ab"), formula(3_000, 50, 5, source = "x"), id = id))
        val after = documentOf(paragraph(text("abc"), formula(3_000, 50, 5, source = "x"), id = id))

        val widthBefore = engine.getLineLayout(engine.layoutDocument(before), id, 200_000)!!.lines.single().width
        val widthAfter = engine.getLineLayout(engine.layoutDocument(after), id, 200_000)!!.lines.single().width

        assertThat(widthBefore).isEqualTo(5_000L)
        assertThat(widthAfter).isEqualTo(6_000L)
    }

    private companion object {
        const val FONT = "layout-test-font"

        fun layoutOf(source: String, advance: Long, ascent: Long, descent: Long, size: Int, fontDigest: String = FONT) = FormulaLayout(
            advance = advance,
            ascent = ascent,
            descent = descent,
            items = emptyList(),
            key = FormulaLayoutKey(FormulaPiece.sourceDigest(source), FormulaDisplay.INLINE, size, fontDigest, "typst 0.15.1"),
        )
    }
}
