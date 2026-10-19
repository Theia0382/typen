package com.starpiece.docunote.domain.layout

import com.google.common.truth.Truth.assertThat
import com.starpiece.docunote.domain.document.model.Document
import com.starpiece.docunote.domain.document.model.DocumentId
import com.starpiece.docunote.domain.document.model.EphemeralPage
import com.starpiece.docunote.domain.document.model.FlowRange
import com.starpiece.docunote.domain.document.model.FormulaPiece
import com.starpiece.docunote.domain.document.model.PageId
import com.starpiece.docunote.domain.document.model.PageMargins
import com.starpiece.docunote.domain.document.model.PageSettings
import com.starpiece.docunote.domain.document.model.PageSize
import com.starpiece.docunote.domain.document.model.Paragraph
import com.starpiece.docunote.domain.document.model.ParagraphFormat
import com.starpiece.docunote.domain.document.model.ParagraphId
import com.starpiece.docunote.domain.document.model.PermanentPage
import com.starpiece.docunote.domain.document.model.Run
import com.starpiece.docunote.domain.document.model.RunId
import com.starpiece.docunote.domain.document.model.TextAlignment
import com.starpiece.docunote.domain.document.model.TextFlow
import com.starpiece.docunote.domain.document.model.TextFormat
import com.starpiece.docunote.domain.formula.FormulaDigests
import com.starpiece.docunote.domain.formula.FormulaDisplay
import com.starpiece.docunote.domain.formula.FormulaLayout
import com.starpiece.docunote.domain.formula.FormulaLayoutKey
import com.starpiece.docunote.domain.layout.engine.LineHorizontalPlacement
import com.starpiece.docunote.domain.layout.model.FormulaBox
import com.starpiece.docunote.domain.layout.model.LineInfo
import com.starpiece.docunote.presentation.layout.AndroidLineBreaker
import org.junit.Test

/**
 * 블록 수식 문단의 줄바꿈 · 줄 높이 · 가로 배치 · 페이지 넘김 (봉인 — ADR-0281 · ADR-0288).
 *
 * 블록 수식 문단은 레이아웃이 따로 알지 않는다 — 수식 segment 하나의 줄이고, 줄 높이는 수식 상자로, 가로 자리는 문단 정렬로,
 * 페이지 넘김은 줄 단위 fit 으로 정해진다. 기대값은 아래 측정 표에서 손으로 계산한 리터럴이다.
 */
class BlockFormulaLayoutTest {

    /** 수기 측정 — 글자당 폭 1,000 EMU, 글자 크기와 무관하게 높이 100 · baseline 90 (아래 10). */
    private class TableMeasurement : ITextMeasurement {
        override fun measureTextWidth(format: TextFormat, text: String): Long = text.length * 1_000L
        override fun measureTextWidth(format: TextFormat, text: String, start: Int, end: Int): Long = (end - start) * 1_000L
        override fun getTextHeight(format: TextFormat): Long = 100L
        override fun getBaselineOffset(format: TextFormat): Long = 90L
        override fun breakText(format: TextFormat, text: String, start: Int, end: Int, maxWidthEmu: Long): Int =
            minOf(end - start, (maxWidthEmu / 1_000L).toInt().coerceAtLeast(0))
        override fun measureFormula(run: Run): FormulaBox = FormulaBoxes.measure(run, { FONT }, this)
    }

    private val measurement = TableMeasurement()
    private val breaker = AndroidLineBreaker(measurement)
    private val f22 = TextFormat(fontSize = 22)

    private fun formulaRun(display: FormulaDisplay, advance: Long, ascent: Long, descent: Long, source: String = "sum_(i=1)^n i") =
        Run(
            RunId.generate(), Run.FORMULA_CHAR.toString(), f22,
            FormulaPiece(source, display, layoutOf(source, display, advance, ascent, descent))
        )

    private fun blockParagraph(advance: Long, ascent: Long, descent: Long, lineSpacing: Float = 1.5f) = Paragraph(
        ParagraphId.generate(),
        ParagraphFormat(alignment = TextAlignment.CENTER, lineSpacing = lineSpacing),
        listOf(formulaRun(FormulaDisplay.BLOCK, advance, ascent, descent))
    )

    private fun LineInfo.metrics() = Triple(lineHeight, baselineOffset, leading)

    // ── 줄 · 가로 배치 ─────────────────────────────────────────────────────────────────────────

    @Test
    fun `블록 수식 문단은 수식 상자 하나의 줄이고 줄 높이는 수식으로 정해진다`() {
        val paragraph = blockParagraph(advance = 1_000_000, ascent = 400_000, descent = 200_000)

        val layout = breaker.calculateLineLayout(paragraph, 3_000_000)

        val line = layout.lines.single()
        assertThat(line.segments.single().formula).isNotNull()
        assertThat(line.segments.single().widthEMU).isEqualTo(1_000_000L)
        // top = max(90, 400,000) = 400,000 · bottom = max(10, 200,000) = 200,000 → raw 600,000, × 1.5 = 900,000,
        // leading 300,000, baseline 300,000 + 400,000 = 700,000
        assertThat(line.metrics()).isEqualTo(Triple(900_000L, 700_000L, 300_000L))
    }

    @Test
    fun `가운데 정렬 블록 수식은 본문 폭 가운데에 놓인다`() {
        val paragraph = blockParagraph(advance = 1_000_000, ascent = 400_000, descent = 200_000)

        val placed = LineHorizontalPlacement.place(breaker.calculateLineLayout(paragraph, 3_000_000), paragraph.format, 3_000_000)

        // slack = 3,000,000 − 1,000,000 = 2,000,000 → startX = 1,000,000
        assertThat(placed.lines.single().startX).isEqualTo(1_000_000L)
    }

    @Test
    fun `본문보다 넓은 블록 수식은 들여쓰기 위치에서 시작해 오른쪽으로 넘친다`() {
        val paragraph = blockParagraph(advance = 4_000_000, ascent = 400_000, descent = 200_000)

        val placed = LineHorizontalPlacement.place(breaker.calculateLineLayout(paragraph, 3_000_000), paragraph.format, 3_000_000)

        assertThat(placed.lines.single().segments.single().widthEMU).isEqualTo(4_000_000L)
        assertThat(placed.lines.single().startX).isEqualTo(0L)
    }

    // ── 페이지 넘김 ────────────────────────────────────────────────────────────────────────────

    /**
     * 첫 문단 = 인라인 수식 한 줄(ascent 400,000 · descent 100,000 → 줄 높이 500,000), 둘째 = 블록 수식 문단(줄 간격 1.0 ·
     * ascent 400,000 · descent 200,000 → 줄 높이 600,000). 본문 높이가 1,100,000 이상이면 둘 다 첫 페이지에 들고, 그보다
     * 작으면 블록 수식 문단이 통째로 다음 페이지로 간다.
     */
    private fun twoParagraphDocument(pageHeight: Long): Document {
        val first = Paragraph(
            ParagraphId.generate(),
            ParagraphFormat(),
            listOf(formulaRun(FormulaDisplay.INLINE, advance = 1_000, ascent = 400_000, descent = 100_000, source = "x"))
        )
        val block = blockParagraph(advance = 1_000_000, ascent = 400_000, descent = 200_000, lineSpacing = 1.0f)
        val settings = PageSettings(
            pageSize = PageSize(widthEmu = 3_000_000, heightEmu = pageHeight),
            margins = PageMargins(left = 0, top = 0, right = 0, bottom = 0)
        )
        return Document(
            DocumentId.generate(),
            listOf(PermanentPage(PageId.generate(), settings, emptyList(), TextFlow(listOf(first, block)), emptyList())),
            null
        )
    }

    @Test
    fun `남은 높이가 블록 수식 줄보다 작으면 블록 수식 문단이 통째로 다음 페이지로 간다`() {
        val laidOut = LayoutEngineImpl(measurement, breaker).layoutDocument(twoParagraphDocument(pageHeight = 1_000_000))

        assertThat(laidOut.pages).hasSize(2)
        val overflow = laidOut.pages[1] as EphemeralPage
        assertThat(overflow.flowRange).isEqualTo(FlowRange(1, 0, 2, 0))
    }

    @Test
    fun `대조 — 남은 높이가 블록 수식 줄 이상이면 첫 페이지에 든다`() {
        val laidOut = LayoutEngineImpl(measurement, breaker).layoutDocument(twoParagraphDocument(pageHeight = 1_100_000))

        assertThat(laidOut.pages).hasSize(1)
    }

    private companion object {
        const val FONT = "block-layout-test-font"

        fun layoutOf(source: String, display: FormulaDisplay, advance: Long, ascent: Long, descent: Long) = FormulaLayout(
            advance = advance,
            ascent = ascent,
            descent = descent,
            items = emptyList(),
            key = FormulaLayoutKey(FormulaDigests.sourceDigest(source), display, 22, FONT, "typst 0.15.1"),
        )
    }
}
