package com.starpiece.typen.core.rendering

import com.starpiece.typen.document.Emu
import com.starpiece.typen.document.Px
import com.starpiece.typen.document.LineInfo
import com.starpiece.typen.document.LineSegment
import com.starpiece.typen.document.ParagraphLineLayout
import com.starpiece.typen.core.rendering.testing.RecordingFormulaRenderer
import com.starpiece.typen.core.testing.BaseTest
import com.starpiece.typen.typography.adapter.android.PaintPool
import com.starpiece.typen.typography.PaintPoolRole
import com.starpiece.typen.typography.TextDecorationLine
import android.graphics.Canvas
import android.graphics.Paint
import com.google.common.truth.Truth.assertThat
import com.starpiece.typen.document.model.domain.testing.TestBodies
import com.starpiece.typen.document.model.Paragraph
import com.starpiece.typen.document.ParagraphFormat
import com.starpiece.typen.document.ParagraphId
import com.starpiece.typen.document.model.Run
import com.starpiece.typen.document.RunId
import com.starpiece.typen.document.TextAlignment
import com.starpiece.typen.document.TextFormat
import com.starpiece.typen.document.PointEMU
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import com.starpiece.typen.document.layout.domain.testing.lineSegment

/**
 * [TextRendererImpl] 의 양쪽 정렬 줄 — 분배 단위별 그리기와 밑줄 · 취소선의 segment 구간 긋기.
 *
 * dpi 457.2 에서 1px = 2,000 EMU 라 EMU → px 가 정확히 나눠진다. segment 폭은 글자당 2,000 EMU(1px), 글자용
 * Paint 의 글자별 래스터 advance(`getTextRunAdvances`)는 글자당 1px 로 stub 한다(relaxed stub 은 advance 를 채우지
 * 않아 단위 위치를 가르지 못한다). 정수 px 로 올리는 `measureText` 는 글자당 2px 로 stub 해, 렌더러가 단위 위치에
 * 그 값을 쓰면 위치가 달라지게 한다. 줄: 시작 X 2,000 EMU(1px), 간격 1,000 EMU(0.5px), baseline 80,000 EMU(40px).
 * 기대값은 손으로 계산한 리터럴이다.
 */
@RunWith(RobolectricTestRunner::class)
@Config(manifest = Config.NONE)
class TextRendererImplJustifyTest : BaseTest() {

    private lateinit var paintPool: PaintPool
    private lateinit var glyphPaint: Paint
    private lateinit var plainPaint: Paint
    private lateinit var renderer: TextRendererImpl
    private val underline = TextDecorationLine(offsetFromBaselinePx = Px(3f), thicknessPx = Px(1f), color = 0xFF112233.toInt())

    @Before
    fun setUp() {
        paintPool = mockk(relaxed = true)
        glyphPaint = mockk(relaxed = true)
        plainPaint = mockk(relaxed = true)
        every { paintPool.role } returns PaintPoolRole.RASTER
        every { paintPool.dpi } returns 457.2f
        every { paintPool.acquirePaint(any()) } returns plainPaint
        every { paintPool.acquireGlyphPaint(any()) } returns glyphPaint
        every { paintPool.decorationLines(any()) } answers {
            if (firstArg<TextFormat>().underline) listOf(underline) else emptyList()
        }
        stubGlyphAdvances(perChar = 1f)
        every { glyphPaint.measureText(any<String>(), any<Int>(), any<Int>()) } answers { (thirdArg<Int>() - secondArg<Int>()) * 2f }
        renderer = TextRendererImpl(rasterPoolFor = { paintPool }, formulaRenderer = RecordingFormulaRenderer())
    }

    /** 글자용 Paint 의 글자별 래스터 advance — `advances[advancesIndex ..]` 의 `count` 칸을 [perChar] 로 채운다. */
    private fun stubGlyphAdvances(perChar: Float) {
        every {
            glyphPaint.getTextRunAdvances(any<CharArray>(), any(), any(), any(), any(), any(), any<FloatArray>(), any())
        } answers {
            val count = arg<Int>(2)
            val advances = arg<FloatArray>(6)
            val advancesIndex = arg<Int>(7)
            for (i in 0 until count) advances[advancesIndex + i] = perChar
            count * perChar
        }
    }

    private fun mediaContext() = RenderMediaContext(
        target = RenderTarget.Screen,
        dpi = 457.2f,
        dirtyRect = null,
        reservedColor = ColorSpaceHint.SRGB,
        bodies = TestBodies.store
    )

    private fun run(text: String, underline: Boolean = false) =
        Run(id = RunId.generate(), text = text, format = TextFormat(underline = underline))

    private fun paragraphOf(vararg runs: Run) =
        Paragraph(id = ParagraphId.generate(), format = ParagraphFormat(alignment = TextAlignment.JUSTIFY), runs = runs.toList())

    /** 글자당 2,000 EMU segment 들로 된 양쪽 정렬 줄 하나. */
    private fun justifiedLayout(paragraph: Paragraph, justifyUnitStarts: List<Int>, gap: Long = 1_000L): ParagraphLineLayout {
        val segments = paragraph.runs.map { lineSegment(it, 0, it.text.length, it.text.length * 2_000L) }
        val chars = paragraph.runs.sumOf { it.text.length }
        val line = LineInfo(
            lineIndex = 0,
            segments = segments,
            lineHeight = Emu(100_000L),
            baselineOffset = Emu(80_000L),
            width = Emu(chars * 2_000L),
            endCharOffset = chars,
            startX = Emu(2_000L),
            justifyGap = Emu(gap),
            justifyUnitStarts = justifyUnitStarts
        )
        return ParagraphLineLayout(paragraph.id.raw, listOf(line), Emu(100_000L))
    }

    private fun render(canvas: Canvas, paragraph: Paragraph, layout: ParagraphLineLayout) =
        renderer.renderParagraph(canvas, paragraph, layout, 0..0, PointEMU(Emu(0L), Emu(0L)), mediaContext())

    @Test
    fun `units of one segment are drawn one by one with the gap before each later unit`() {
        val canvas = mockk<Canvas>(relaxed = true)
        val paragraph = paragraphOf(run("가나다"))

        render(canvas, paragraph, justifiedLayout(paragraph, listOf(1, 2)))

        // 단위 0: 1 · 단위 1: 1 + 1(앞 글자) + 0.5 · 단위 2: 1 + 2 + 1.0
        verify(exactly = 1) { canvas.drawText("가나다", 0, 1, 1.0f, 40f, glyphPaint) }
        verify(exactly = 1) { canvas.drawText("가나다", 1, 2, 2.5f, 40f, glyphPaint) }
        verify(exactly = 1) { canvas.drawText("가나다", 2, 3, 4.0f, 40f, glyphPaint) }
        verify(exactly = 0) { paintPool.acquirePaint(any()) }
    }

    @Test
    fun `unit positions sum the unrounded run advances not the rounded measureText widths`() {
        stubGlyphAdvances(perChar = 1.5f)
        val canvas = mockk<Canvas>(relaxed = true)
        val paragraph = paragraphOf(run("abc"))

        // 간격 20,000 EMU = 10px. 단위 0: 1 · 단위 1: 1 + 1.5 + 10 · 단위 2: 1 + 3.0 + 20
        render(canvas, paragraph, justifiedLayout(paragraph, listOf(1, 2), gap = 20_000L))

        verify(exactly = 1) { canvas.drawText("abc", 0, 1, 1.0f, 40f, glyphPaint) }
        verify(exactly = 1) { canvas.drawText("abc", 1, 2, 12.5f, 40f, glyphPaint) }
        verify(exactly = 1) { canvas.drawText("abc", 2, 3, 24.0f, 40f, glyphPaint) }
        verify(exactly = 0) { glyphPaint.measureText(any<String>(), any<Int>(), any<Int>()) }
    }

    @Test
    fun `a later segment starts after the measured width of earlier segments and their gaps`() {
        val canvas = mockk<Canvas>(relaxed = true)
        val paragraph = paragraphOf(run("가나"), run("다"))

        render(canvas, paragraph, justifiedLayout(paragraph, listOf(1, 2)))

        // 둘째 segment 시작 = 1 + 2(앞 segment 4,000 EMU) + 0.5 × 2(시작 2 이하 단위 2개)
        verify(exactly = 1) { canvas.drawText("다", 0, 1, 4.0f, 40f, glyphPaint) }
    }

    @Test
    fun `a segment starting inside its run draws run offsets while unit starts stay line-local`() {
        val canvas = mockk<Canvas>(relaxed = true)
        val run = run("가나다라마")
        val paragraph = paragraphOf(run)
        // 줄바꿈 뒤 줄 — run 의 offset 2 ~ 5("다라마")가 이 줄의 유일한 segment, 단위 시작은 줄 안 offset 1 · 2
        val line = LineInfo(
            lineIndex = 1,
            segments = listOf(lineSegment(run, 2, 5, 6_000L)),
            lineHeight = Emu(100_000L),
            baselineOffset = Emu(80_000L),
            width = Emu(6_000L),
            endCharOffset = 5,
            startX = Emu(2_000L),
            justifyGap = Emu(1_000L),
            justifyUnitStarts = listOf(1, 2)
        )

        render(canvas, paragraph, ParagraphLineLayout(paragraph.id.raw, listOf(line), Emu(100_000L)))

        // 그리는 범위는 run offset(2..3 · 3..4 · 4..5), 위치는 줄 안 단위 순번으로 1 · 2.5 · 4.0
        verify(exactly = 1) { canvas.drawText("가나다라마", 2, 3, 1.0f, 40f, glyphPaint) }
        verify(exactly = 1) { canvas.drawText("가나다라마", 3, 4, 2.5f, 40f, glyphPaint) }
        verify(exactly = 1) { canvas.drawText("가나다라마", 4, 5, 4.0f, 40f, glyphPaint) }
    }

    @Test
    fun `a segment starting inside its run is shaped from its own characters`() {
        val shaped = mutableListOf<String>()
        every {
            glyphPaint.getTextRunAdvances(any<CharArray>(), any(), any(), any(), any(), any(), any<FloatArray>(), any())
        } answers {
            val chars = arg<CharArray>(0)
            val index = arg<Int>(1)
            val count = arg<Int>(2)
            shaped += String(chars, index, count)
            val advances = arg<FloatArray>(6)
            val advancesIndex = arg<Int>(7)
            for (i in 0 until count) advances[advancesIndex + i] = 1f
            count.toFloat()
        }
        val run = run("가나다라마")
        val paragraph = paragraphOf(run)
        // 줄바꿈 뒤 줄 — run 의 offset 2 ~ 5("다라마")가 이 줄의 유일한 segment
        val line = LineInfo(
            lineIndex = 1,
            segments = listOf(lineSegment(run, 2, 5, 6_000L)),
            lineHeight = Emu(100_000L),
            baselineOffset = Emu(80_000L),
            width = Emu(6_000L),
            endCharOffset = 5,
            startX = Emu(2_000L),
            justifyGap = Emu(1_000L),
            justifyUnitStarts = listOf(1, 2)
        )

        render(mockk<Canvas>(relaxed = true), paragraph, ParagraphLineLayout(paragraph.id.raw, listOf(line), Emu(100_000L)))

        assertThat(shaped).containsExactly("다라마")
    }

    @Test
    fun `underline is one rectangle per segment spanning the gaps`() {
        val canvas = mockk<Canvas>(relaxed = true)
        val paragraph = paragraphOf(run("가나", underline = true), run("다", underline = true))

        render(canvas, paragraph, justifiedLayout(paragraph, listOf(1, 2)))

        // 첫 segment: 1.0 ~ 다음 segment 시작 4.0 · 마지막 segment: 4.0 ~ 줄 시각 끝 1 + (6,000 + 1,000 × 2)/2,000 = 5.0
        // top = baseline 40 + 3, bottom = + 1
        verify(exactly = 1) { canvas.drawRect(1.0f, 43f, 4.0f, 44f, any()) }
        verify(exactly = 1) { canvas.drawRect(4.0f, 43f, 5.0f, 44f, any()) }
    }

    @Test
    fun `decoration rectangles are filled with the decoration color`() {
        val canvas = mockk<Canvas>(relaxed = true)
        val colors = mutableListOf<Int>()
        every { canvas.drawRect(any<Float>(), any(), any(), any(), any<Paint>()) } answers { colors += arg<Paint>(4).color }
        val paragraph = paragraphOf(run("가나", underline = true), run("다", underline = true))

        render(canvas, paragraph, justifiedLayout(paragraph, listOf(1, 2)))

        assertThat(colors).containsExactly(0xFF112233.toInt(), 0xFF112233.toInt())
    }

    @Test
    fun `a segment without decoration draws no rectangle`() {
        val canvas = mockk<Canvas>(relaxed = true)
        val paragraph = paragraphOf(run("가나"), run("다", underline = true))

        render(canvas, paragraph, justifiedLayout(paragraph, listOf(1, 2)))

        verify(exactly = 1) { canvas.drawRect(any<Float>(), any(), any(), any(), any<Paint>()) }
    }

    @Test
    fun `a line without justify gap keeps one drawText per segment with flag decorations`() {
        val canvas = mockk<Canvas>(relaxed = true)
        val paragraph = paragraphOf(run("가나다", underline = true))

        render(canvas, paragraph, justifiedLayout(paragraph, emptyList(), gap = 0L))

        verify(exactly = 1) { canvas.drawText("가나다", 1.0f, 40f, plainPaint) }
        verify(exactly = 0) { canvas.drawRect(any<Float>(), any(), any(), any(), any<Paint>()) }
        verify(exactly = 0) { paintPool.acquireGlyphPaint(any()) }
    }
}
