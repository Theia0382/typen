package com.starpiece.docunote.domain.layout

import com.google.common.truth.Truth.assertThat
import com.starpiece.docunote.domain.document.model.Document
import com.starpiece.docunote.domain.document.model.DocumentId
import com.starpiece.docunote.domain.document.model.FontFamily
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
import com.starpiece.docunote.domain.document.model.TextFlow
import com.starpiece.docunote.domain.document.model.TextFormat
import com.starpiece.docunote.domain.editor.Cursor
import com.starpiece.docunote.domain.editor.EditorCommand
import com.starpiece.docunote.domain.editor.EditorEngineImpl
import com.starpiece.docunote.domain.editor.Selection
import com.starpiece.docunote.domain.editor.TextSelectionUnit
import com.starpiece.docunote.domain.formula.FormulaDigests
import com.starpiece.docunote.domain.formula.FormulaDisplay
import com.starpiece.docunote.domain.formula.FormulaLayout
import com.starpiece.docunote.domain.formula.FormulaLayoutKey
import com.starpiece.docunote.domain.layout.engine.LineXGeometry
import com.starpiece.docunote.domain.layout.model.FormulaBox
import com.starpiece.docunote.domain.layout.model.LineInfo
import com.starpiece.docunote.domain.layout.model.LineSegment
import com.starpiece.docunote.domain.layout.model.ParagraphLineLayout
import com.starpiece.docunote.domain.layout.model.PointEMU
import com.starpiece.docunote.presentation.layout.AndroidLineBreaker
import org.junit.Test

/**
 * 인라인 수식의 측정 · 줄바꿈 · 줄 높이 · hit · 캐시 해시(ADR-0281 · ADR-0287).
 *
 * 기대값은 아래 측정 표에서 손으로 계산한 리터럴이다 — 줄 높이 산식을 테스트 안에서 다시 계산하지 않는다.
 */
class FormulaLayoutTest {

    /**
     * 수기 측정 — 글자당 폭 1,000 EMU(굵게면 1,100). 높이 · baseline 은 글자 크기별 표:
     * 22 → 높이 100 · baseline 90 (아래 10), 18 → 높이 95 · baseline 60 (아래 35). 그 밖 크기는 22 와 같다.
     */
    private class TableMeasurement : ITextMeasurement {
        var formulaQueries = 0
        private fun charWidth(format: TextFormat) = if (format.bold) 1_100L else 1_000L
        override fun measureTextWidth(format: TextFormat, text: String): Long = text.length * charWidth(format)
        override fun measureTextWidth(format: TextFormat, text: String, start: Int, end: Int): Long = (end - start) * charWidth(format)
        override fun getTextHeight(format: TextFormat): Long = if (format.fontSize == 18) 95L else 100L
        override fun getBaselineOffset(format: TextFormat): Long = if (format.fontSize == 18) 60L else 90L
        override fun breakText(format: TextFormat, text: String, start: Int, end: Int, maxWidthEmu: Long): Int =
            minOf(end - start, (maxWidthEmu / charWidth(format)).toInt().coerceAtLeast(0))
        override fun measureFormula(run: Run): FormulaBox {
            formulaQueries++
            return FormulaBoxes.measure(run, { FONT }, this)
        }
    }

    private val measurement = TableMeasurement()
    private val breaker = AndroidLineBreaker(measurement)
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
    fun `자리 표지 폭은 수식 Run 의 굵게 · 글꼴과 무관하다`() {
        val plainRun = Run(RunId.generate(), Run.FORMULA_CHAR.toString(), f22, FormulaPiece("ab", FormulaDisplay.INLINE, null))
        val boldSerif = Run(
            RunId.generate(), Run.FORMULA_CHAR.toString(), TextFormat(fontSize = 22, bold = true, fontFamily = FontFamily.SERIF),
            FormulaPiece("ab", FormulaDisplay.INLINE, null)
        )

        assertThat(measurement.measureFormula(plainRun).advance).isEqualTo(4_000L)
        assertThat(measurement.measureFormula(boldSerif).advance).isEqualTo(4_000L)
    }

    @Test
    fun `자리 표지 문자열은 공백을 접고 32 코드 포인트에서 자른다`() {
        assertThat(FormulaBoxes.placeholderText(FormulaPiece("  a \n\t b  ", FormulaDisplay.INLINE, null))).isEqualTo("\$a b\$")
        val long = "x".repeat(40)
        assertThat(FormulaBoxes.placeholderText(FormulaPiece(long, FormulaDisplay.INLINE, null)))
            .isEqualTo("\$" + "x".repeat(32) + "…\$")
    }

    @Test
    fun `텍스트 Run 안의 U+FFFC 는 글자로 재고 수식 상자를 묻지 않는다`() {
        val line = breaker.calculateLineLayout(paragraph(text("a" + Run.FORMULA_CHAR + "b")), 100_000).lines.single()

        assertThat(line.segments.single().widthEMU).isEqualTo(3_000L)
        assertThat(line.segments.single().formula).isNull()
        assertThat(measurement.formulaQueries).isEqualTo(0)
    }

    // ── hit (절반 규칙) · 폭 합 ───────────────────────────────────────────────────────────

    private val geometry = LineXGeometry(measurement)

    private fun formulaSegment(width: Long) = formula(width, 50, 5).let {
        LineSegment(it, 0, 1, width, FormulaBox(width, 50, 5, it.formula!!.layout))
    }

    @Test
    fun `수식 위 hit 는 폭의 절반 기준으로 앞 · 뒤에 붙는다`() {
        val ab = text("ab")
        val line = LineInfo(0, listOf(LineSegment(ab, 0, 2, 2_000), formulaSegment(6_000)), 100, 90, 8_000, 3)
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
            0, listOf(LineSegment(a, 0, 1, 1_000), formulaSegment(6_000), LineSegment(b, 0, 1, 1_000)),
            100, 90, 8_000, 3, justifyGap = 500, justifyUnitStarts = listOf(1, 2)
        )
        val layout = ParagraphLineLayout("p", listOf(line), 100)

        assertThat(geometry.locateXInLine(layout, 0, 4_499).second).isEqualTo(1)
        assertThat(geometry.locateXInLine(layout, 0, 4_500).second).isEqualTo(2)
    }

    @Test
    fun `수식 앞 · 뒤 caret X 는 수식 폭을 건너뛴다`() {
        val ab = text("ab")
        val plain = LineInfo(0, listOf(LineSegment(ab, 0, 2, 2_000), formulaSegment(6_000)), 100, 90, 8_000, 3)
        assertThat(geometry.xInContentAt(plain, 2)).isEqualTo(2_000L)
        assertThat(geometry.xInContentAt(plain, 3)).isEqualTo(8_000L)

        // 양쪽 정렬(간격 500, 단위 a · 수식 · b): 수식 앞 = 1,000 + 500, 수식 뒤 = 7,000 + 500 × 2
        val justified = LineInfo(
            0, listOf(LineSegment(text("a"), 0, 1, 1_000), formulaSegment(6_000), LineSegment(text("b"), 0, 1, 1_000)),
            100, 90, 8_000, 3, justifyGap = 500, justifyUnitStarts = listOf(1, 2)
        )
        assertThat(geometry.xInContentAt(justified, 1)).isEqualTo(1_500L)
        assertThat(geometry.xInContentAt(justified, 2)).isEqualTo(8_000L)
    }

    @Test
    fun `run 폭 합은 수식 Run 에 수식 상자 advance 를 쓴다`() {
        assertThat(geometry.measureRunsWidth(listOf(text("ab"), formula(7_000, 50, 5)))).isEqualTo(9_000L)
    }

    // ── 줄 레이아웃 캐시 · 실제 엔진 위 단위 선택 ──────────────────────────────────────────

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
        val engine = LayoutEngineImpl(measurement, breaker)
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
        val engine = LayoutEngineImpl(measurement, breaker)
        val id = ParagraphId.generate()
        val before = documentOf(paragraph(text("ab"), formula(3_000, 50, 5, source = "x"), id = id))
        val after = documentOf(paragraph(text("abc"), formula(3_000, 50, 5, source = "x"), id = id))

        val widthBefore = engine.getLineLayout(engine.layoutDocument(before), id, 200_000)!!.lines.single().width
        val widthAfter = engine.getLineLayout(engine.layoutDocument(after), id, 200_000)!!.lines.single().width

        assertThat(widthBefore).isEqualTo(5_000L)
        assertThat(widthAfter).isEqualTo(6_000L)
    }

    @Test
    fun `수식 오른쪽 절반의 단어 · 문장 선택도 그 수식을 기준으로 한다`() {
        val layoutEngine = LayoutEngineImpl(measurement, breaker)
        val paragraph = paragraph(text("ab "), formula(6_000, 50, 5), text(" cd. ef"))
        val document = layoutEngine.layoutDocument(documentOf(paragraph))
        val pageId = document.pages.first().id
        val box = layoutEngine.resolveSelectionBounds(document, paragraph.id, 3, paragraph.id, 4)
            .single { it.pageId == pageId }.rects.single()
        val rightHalf = PointEMU(box.left + (box.right - box.left) * 3 / 4, (box.top + box.bottom) / 2)
        val engine = EditorEngineImpl(layoutEngine = layoutEngine)
        val cursor = Cursor(paragraph.id, 0)

        val word = engine.execute(document, cursor, Selection.collapsed(cursor), EditorCommand.SelectWordAt(pageId, rightHalf))
        assertThat(word.selection).isEqualTo(Selection(Cursor(paragraph.id, 3), Cursor(paragraph.id, 4)))

        val sentence = engine.execute(
            document, cursor, Selection.collapsed(cursor), EditorCommand.SelectTextUnitAt(pageId, rightHalf, TextSelectionUnit.Sentence)
        )
        assertThat(sentence.selection.focus.charOffset).isAtLeast(4)
        assertThat(sentence.selection.anchor.charOffset).isEqualTo(0)
    }

    @Test
    fun `대조 — 수식 왼쪽 절반의 단어 선택은 hit offset 의 수식 글자로 고른다`() {
        val layoutEngine = LayoutEngineImpl(measurement, breaker)
        val paragraph = paragraph(text("ab "), formula(6_000, 50, 5), text(" cd. ef"))
        val document = layoutEngine.layoutDocument(documentOf(paragraph))
        val pageId = document.pages.first().id
        val box = layoutEngine.resolveSelectionBounds(document, paragraph.id, 3, paragraph.id, 4)
            .single { it.pageId == pageId }.rects.single()
        val leftHalf = PointEMU(box.left + (box.right - box.left) / 4, (box.top + box.bottom) / 2)
        val cursor = Cursor(paragraph.id, 0)

        val word = EditorEngineImpl(layoutEngine = layoutEngine)
            .execute(document, cursor, Selection.collapsed(cursor), EditorCommand.SelectWordAt(pageId, leftHalf))

        assertThat(word.selection).isEqualTo(Selection(Cursor(paragraph.id, 3), Cursor(paragraph.id, 4)))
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
