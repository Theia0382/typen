package com.starpiece.typen.core.rendering

import com.starpiece.typen.document.Emu
import android.graphics.Canvas
import android.graphics.Paint
import com.google.common.truth.Truth.assertThat
import com.starpiece.typen.document.FormulaDisplay
import com.starpiece.typen.document.FormulaLayout
import com.starpiece.typen.document.FormulaLayoutKey
import com.starpiece.typen.document.PointEMU
import com.starpiece.typen.document.FormulaPiece
import com.starpiece.typen.document.model.Paragraph
import com.starpiece.typen.document.ParagraphFormat
import com.starpiece.typen.document.ParagraphId
import com.starpiece.typen.document.model.Run
import com.starpiece.typen.document.RunId
import com.starpiece.typen.document.TextFormat
import com.starpiece.typen.document.model.domain.testing.TestBodies
import com.starpiece.typen.document.FormulaBox
import com.starpiece.typen.document.LineInfo
import com.starpiece.typen.document.LineSegment
import com.starpiece.typen.document.ParagraphLineLayout
import com.starpiece.typen.core.rendering.testing.RecordingFormulaRenderer
import com.starpiece.typen.core.testing.BaseTest
import com.starpiece.typen.typography.adapter.android.PaintPool
import com.starpiece.typen.typography.PaintPoolRole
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
 * 텍스트 렌더러의 인라인 수식 segment — 결과는 수식 렌더러로, 결과가 없으면 자리 표지로, 대체 문자는 그리지 않는다.
 *
 * dpi 72 라 EMU → px 는 12,700 으로 나눈 값이다(기대 원점은 그 리터럴).
 */
@RunWith(RobolectricTestRunner::class)
@Config(manifest = Config.NONE)
class TextRendererFormulaTest : BaseTest() {

    private lateinit var paintPool: PaintPool
    private lateinit var formulaRenderer: RecordingFormulaRenderer
    private lateinit var renderer: TextRendererImpl
    private lateinit var canvas: Canvas
    private val drawnTexts = mutableListOf<String>()

    /** 그린 글자열마다 그 X(px) — 수식 segment 뒤 글자가 수식 폭만큼 나아갔는지 본다. */
    private val drawnX = mutableMapOf<String, Float>()

    private val color = 0xFF112233.toInt()
    private val formulaFormat = TextFormat(fontSize = 22, color = color, underline = true, strikethrough = true)
    private val layout = FormulaLayout(Emu(76_200), Emu(50_800), Emu(12_700), emptyList(), FormulaLayoutKey("d", FormulaDisplay.INLINE, 22, "f", "typst 0.15.1"))

    @Before
    fun setUp() {
        paintPool = mockk(relaxed = true)
        every { paintPool.role } returns PaintPoolRole.RASTER
        every { paintPool.dpi } returns 72f
        every { paintPool.acquirePaint(any()) } returns mockk<Paint>(relaxed = true)
        every { paintPool.acquireGlyphPaint(any()) } returns mockk<Paint>(relaxed = true)
        every { paintPool.decorationLines(any()) } returns emptyList()
        formulaRenderer = RecordingFormulaRenderer()
        renderer = TextRendererImpl(rasterPoolFor = { paintPool }, formulaRenderer = formulaRenderer)
        canvas = mockk(relaxed = true)
        every { canvas.drawText(any<String>(), any(), any(), any()) } answers {
            drawnTexts += firstArg<String>()
            drawnX[firstArg()] = secondArg()
        }
        every { canvas.drawText(any<String>(), any<Int>(), any<Int>(), any(), any(), any()) } answers {
            val piece = firstArg<String>().substring(secondArg(), thirdArg())
            drawnTexts += piece
            drawnX[piece] = arg(3)
        }
    }

    private fun text(value: String) = Run(RunId.generate(), value, TextFormat(fontSize = 22), null)

    private fun formulaRun(piece: FormulaPiece) = Run(RunId.generate(), Run.FORMULA_CHAR.toString(), formulaFormat, piece)

    private fun render(paragraph: Paragraph, line: LineInfo) = renderer.renderParagraph(
        canvas = canvas,
        paragraph = paragraph,
        lineLayout = ParagraphLineLayout(paragraph.id.raw, listOf(line), line.lineHeight),
        visibleLines = 0..0,
        paragraphTopPageLocal = PointEMU(Emu(0), Emu(0)),
        mediaContext = RenderMediaContext(target = RenderTarget.Screen, dpi = 72f, bodies = TestBodies.store)
    )

    @Test
    fun `결과 있는 수식 segment 는 수식 렌더러로 그리고 대체 문자를 그리지 않는다`() {
        val ab = text("ab")
        val c = text("c")
        val f = formulaRun(FormulaPiece("x", FormulaDisplay.INLINE, layout))
        val line = LineInfo(
            0,
            listOf(
                lineSegment(ab, 0, 2, 25_400),
                lineSegment(f, 0, 1, 76_200, FormulaBox(Emu(76_200), Emu(50_800), Emu(12_700), layout)),
                lineSegment(c, 0, 1, 12_700),
            ),
            lineHeight = Emu(254_000), baselineOffset = Emu(127_000), width = Emu(114_300), endCharOffset = 4
        )

        render(Paragraph(ParagraphId.generate(), ParagraphFormat(), listOf(ab, f, c)), line)

        assertThat(formulaRenderer.calls).containsExactly(RecordingFormulaRenderer.Call(layout, 2f, 10f, color, 72f))
        assertThat(drawnTexts).containsExactly("ab", "c").inOrder()
        // "c" 는 ab 2 px + 수식 6 px 뒤
        assertThat(drawnX["c"]).isEqualTo(8f)
    }

    @Test
    fun `결과 없는 수식 segment 는 자리 표지를 글자 크기만 잇는 서식 · 오류 색 · 밑줄로 그린다`() {
        val f = formulaRun(FormulaPiece("x^2", FormulaDisplay.INLINE, null))
        val line = LineInfo(
            0, listOf(lineSegment(f, 0, 1, 63_500, FormulaBox(Emu(63_500), Emu(40_000), Emu(10_000), null))),
            lineHeight = Emu(254_000), baselineOffset = Emu(127_000), width = Emu(63_500), endCharOffset = 1
        )

        render(Paragraph(ParagraphId.generate(), ParagraphFormat(), listOf(f)), line)

        assertThat(formulaRenderer.calls).isEmpty()
        assertThat(drawnTexts).containsExactly("\$x^2\$")
        verify { paintPool.acquirePaint(TextFormat(fontSize = 22, color = TextRendererImpl.FORMULA_ERROR_COLOR, underline = true)) }
    }

    @Test
    fun `양쪽 정렬 줄의 수식은 단위 X 에 그리고 장식을 긋지 않는다`() {
        val a = text("a")
        val b = text("b")
        val f = formulaRun(FormulaPiece("x", FormulaDisplay.INLINE, layout))
        // 단위 a · 수식 · b, 간격 12,700(1 px) → 수식 X = a 폭 1 px + 간격 1 px × 1 = 2 px
        val line = LineInfo(
            0,
            listOf(
                lineSegment(a, 0, 1, 12_700),
                lineSegment(f, 0, 1, 76_200, FormulaBox(Emu(76_200), Emu(50_800), Emu(12_700), layout)),
                lineSegment(b, 0, 1, 12_700),
            ),
            lineHeight = Emu(254_000), baselineOffset = Emu(127_000), width = Emu(101_600), endCharOffset = 3,
            justifyGap = Emu(12_700), justifyUnitStarts = listOf(1, 2)
        )

        render(Paragraph(ParagraphId.generate(), ParagraphFormat(), listOf(a, f, b)), line)

        assertThat(formulaRenderer.calls.map { it.originX to it.baselineY }).containsExactly(2f to 10f)
        assertThat(drawnTexts).containsExactly("a", "b").inOrder()
        // "b" 는 a 1 px + 수식 6 px + 간격 1 px × 2 뒤
        assertThat(drawnX["b"]).isEqualTo(9f)
        verify(exactly = 0) { paintPool.decorationLines(formulaFormat) }
    }

    @Test
    fun `텍스트 Run 안의 U+FFFC 는 글자로 그리고 수식 렌더러를 부르지 않는다`() {
        val run = text("a" + Run.FORMULA_CHAR + "b")
        val line = LineInfo(
            0, listOf(lineSegment(run, 0, 3, 38_100)),
            lineHeight = Emu(254_000), baselineOffset = Emu(127_000), width = Emu(38_100), endCharOffset = 3
        )

        render(Paragraph(ParagraphId.generate(), ParagraphFormat(), listOf(run)), line)

        assertThat(formulaRenderer.calls).isEmpty()
        assertThat(drawnTexts).containsExactly("a" + Run.FORMULA_CHAR + "b")
    }
}
