package com.starpiece.typen.document.layout.domain.engine

import com.starpiece.typen.document.Emu
import com.google.common.truth.Truth.assertThat
import com.starpiece.typen.document.ParagraphFormat
import com.starpiece.typen.document.model.Run
import com.starpiece.typen.document.RunId
import com.starpiece.typen.document.TextAlignment
import com.starpiece.typen.document.TextFormat
import com.starpiece.typen.document.LineInfo
import com.starpiece.typen.document.LineSegment
import com.starpiece.typen.document.ParagraphLineLayout
import org.junit.Test
import com.starpiece.typen.document.layout.domain.testing.lineSegment
import com.starpiece.typen.document.layout.domain.JustifyUnits

/**
 * [LineHorizontalPlacement.place] — 줄 시작 X · 양쪽 정렬 간격의 산식.
 *
 * 본문 폭 10,000 EMU, 글자당 1,000 EMU 인 줄을 손으로 짓고, 기대값은 산식을 손으로 계산한 리터럴이다
 * (테스트 안에서 산식을 다시 계산하지 않는다).
 */
class LineHorizontalPlacementTest {

    private val contentWidth = 10_000L

    /** 글자당 1,000 EMU 인 segment 들로 된 줄. 배치는 endCharOffset 을 읽지 않으므로 그 줄 글자 수로 둔다. */
    private fun line(index: Int, vararg texts: String): LineInfo {
        val segments = texts.map { text ->
            lineSegment(Run(id = RunId.generate(), text = text, format = TextFormat()), 0, text.length, text.length * 1_000L)
        }
        val chars = texts.sumOf { it.length }
        return LineInfo(
            lineIndex = index,
            segments = segments,
            lineHeight = Emu(50_000L),
            baselineOffset = Emu(40_000L),
            width = Emu(chars * 1_000L),
            endCharOffset = chars
        )
    }

    private fun layoutOf(vararg lines: LineInfo) =
        ParagraphLineLayout(paragraphId = "p", lines = lines.toList(), totalHeight = Emu(50_000L * lines.size))

    private fun place(layout: ParagraphLineLayout, alignment: TextAlignment, firstLineIndent: Long = 0L) =
        LineHorizontalPlacement(JustifyUnits()).place(layout, ParagraphFormat(alignment = alignment, firstLineIndent = Emu(firstLineIndent)), Emu(contentWidth))

    @Test
    fun `left starts at zero`() {
        val placed = place(layoutOf(line(0, "abcd")), TextAlignment.LEFT)
        assertThat(placed.lines[0].startX.value).isEqualTo(0L)
    }

    @Test
    fun `center and right of a single line use the content width not the line width`() {
        // slack = 10,000 − 4,000 = 6,000 → CENTER 3,000 · RIGHT 6,000
        assertThat(place(layoutOf(line(0, "abcd")), TextAlignment.CENTER).lines[0].startX.value).isEqualTo(3_000L)
        assertThat(place(layoutOf(line(0, "abcd")), TextAlignment.RIGHT).lines[0].startX.value).isEqualTo(6_000L)
    }

    @Test
    fun `center halves an odd slack by integer division`() {
        // 본문 10,001 · 5 글자(5,000): slack 5,001 / 2 = 2,500
        val placed = LineHorizontalPlacement(JustifyUnits()).place(
            layoutOf(line(0, "abcde")),
            ParagraphFormat(alignment = TextAlignment.CENTER),
            Emu(10_001L)
        )
        assertThat(placed.lines[0].startX.value).isEqualTo(2_500L)
    }

    @Test
    fun `first line indent shifts only the first line and narrows its available width`() {
        // 첫 줄: 1,000 + (10,000 − 1,000 − 4,000)/2 = 3,500 · 둘째 줄: (10,000 − 4,000)/2 = 3,000
        val placed = place(layoutOf(line(0, "abcd"), line(1, "efgh")), TextAlignment.CENTER, firstLineIndent = 1_000L)
        assertThat(placed.lines[0].startX.value).isEqualTo(3_500L)
        assertThat(placed.lines[1].startX.value).isEqualTo(3_000L)
    }

    @Test
    fun `negative first line indent starts left of the content area`() {
        // LEFT: −2,000 · RIGHT: −2,000 + (10,000 + 2,000 − 4,000) = 6,000
        assertThat(place(layoutOf(line(0, "abcd")), TextAlignment.LEFT, firstLineIndent = -2_000L).lines[0].startX.value)
            .isEqualTo(-2_000L)
        assertThat(place(layoutOf(line(0, "abcd")), TextAlignment.RIGHT, firstLineIndent = -2_000L).lines[0].startX.value)
            .isEqualTo(6_000L)
    }

    @Test
    fun `a line wider than the content folds slack to zero`() {
        // 12 글자 = 12,000 > 10,000 → slack 0 → CENTER 도 들여쓰기 위치
        assertThat(place(layoutOf(line(0, "abcdefghijkl")), TextAlignment.CENTER).lines[0].startX.value).isEqualTo(0L)
        assertThat(
            place(layoutOf(line(0, "abcdefghijkl")), TextAlignment.RIGHT, firstLineIndent = 1_000L).lines[0].startX.value
        ).isEqualTo(1_000L)
    }

    @Test
    fun `justify distributes the slack between units on non-last lines`() {
        // 첫 줄 "가나다라": 간격 3곳, slack 6,000 → gap 2,000, visualWidth 4,000 + 6,000 = 10,000
        val placed = place(layoutOf(line(0, "가나다라"), line(1, "마바")), TextAlignment.JUSTIFY)
        val first = placed.lines[0]
        assertThat(first.startX.value).isEqualTo(0L)
        assertThat(first.justifyGap.value).isEqualTo(2_000L)
        assertThat(first.justifyUnitStarts).containsExactly(1, 2, 3).inOrder()
        assertThat(first.visualWidth.value).isEqualTo(10_000L)
    }

    @Test
    fun `justify leaves the last line left aligned`() {
        val placed = place(layoutOf(line(0, "가나다라"), line(1, "마바")), TextAlignment.JUSTIFY)
        val last = placed.lines[1]
        assertThat(last.startX.value).isEqualTo(0L)
        assertThat(last.justifyGap.value).isEqualTo(0L)
        assertThat(last.justifyUnitStarts).isEmpty()
    }

    @Test
    fun `justify drops the integer division remainder`() {
        // 본문 9,000 · 첫 줄 4 글자: slack 5,000 / 3 = 1,666, visualWidth 4,000 + 4,998 = 8,998
        val placed = LineHorizontalPlacement(JustifyUnits()).place(
            layoutOf(line(0, "가나다라"), line(1, "마")),
            ParagraphFormat(alignment = TextAlignment.JUSTIFY),
            Emu(9_000L)
        )
        assertThat(placed.lines[0].justifyGap.value).isEqualTo(1_666L)
        assertThat(placed.lines[0].visualWidth.value).isEqualTo(8_998L)
    }

    @Test
    fun `justify with a single unit or no slack has no gap`() {
        val singleUnit = place(layoutOf(line(0, "가"), line(1, "나")), TextAlignment.JUSTIFY).lines[0]
        assertThat(singleUnit.justifyGap.value).isEqualTo(0L)
        assertThat(singleUnit.justifyUnitStarts).isEmpty()

        val full = place(layoutOf(line(0, "가나다라마바사아자차"), line(1, "카")), TextAlignment.JUSTIFY).lines[0]
        assertThat(full.justifyGap.value).isEqualTo(0L)
        assertThat(full.justifyUnitStarts).isEmpty()
    }

    @Test
    fun `justify units span segments of different runs`() {
        // "가나" + "다" 두 segment → 줄 안 단위 시작 1, 2 · slack 7,000 / 2 = 3,500
        val placed = place(layoutOf(line(0, "가나", "다"), line(1, "라")), TextAlignment.JUSTIFY).lines[0]
        assertThat(placed.justifyUnitStarts).containsExactly(1, 2).inOrder()
        assertThat(placed.justifyGap.value).isEqualTo(3_500L)
    }

    @Test
    fun `justify first line indent narrows the distributed slack`() {
        // 1,000 들여쓰기: startX 1,000, slack 10,000 − 1,000 − 4,000 = 5,000 / 3 = 1,666
        val placed = place(layoutOf(line(0, "가나다라"), line(1, "마")), TextAlignment.JUSTIFY, firstLineIndent = 1_000L)
        assertThat(placed.lines[0].startX.value).isEqualTo(1_000L)
        assertThat(placed.lines[0].justifyGap.value).isEqualTo(1_666L)
    }

    @Test
    fun `placement keeps line split and heights unchanged`() {
        val source = layoutOf(line(0, "abcd"), line(1, "ef"))
        val placed = place(source, TextAlignment.RIGHT)
        assertThat(placed.paragraphId).isEqualTo(source.paragraphId)
        assertThat(placed.totalHeight).isEqualTo(source.totalHeight)
        placed.lines.zip(source.lines).forEach { (after, before) ->
            assertThat(after.segments).isEqualTo(before.segments)
            assertThat(after.lineHeight).isEqualTo(before.lineHeight)
            assertThat(after.baselineOffset).isEqualTo(before.baselineOffset)
            assertThat(after.width).isEqualTo(before.width)
            assertThat(after.endCharOffset).isEqualTo(before.endCharOffset)
        }
    }
}
