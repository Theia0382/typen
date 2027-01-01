package com.starpiece.typen.formula.adapter.canvas

import com.starpiece.typen.document.Emu
import android.graphics.Canvas
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.fonts.Font
import com.google.common.truth.Truth.assertThat
import com.starpiece.typen.document.Px
import com.starpiece.typen.document.model.domain.body.MemoryBodyStore
import com.starpiece.typen.document.FormulaCurveCommand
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
import com.starpiece.typen.core.rendering.RenderMediaContext
import com.starpiece.typen.core.rendering.RenderTarget
import com.starpiece.typen.core.testing.BaseTest
import io.mockk.every
import io.mockk.mockk
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/**
 * [FormulaRendererImpl] — 조판 결과의 항목이 Canvas 호출로 바뀌는지.
 *
 * Canvas 는 MockK 로 기록한다. Paint 는 재사용되므로 그리기 호출 "시점" 의 값을 복사해 둔다. 위치 · 크기 기대값은
 * EMU × 160 / 914,400 을 손으로 계산한 리터럴이다(dpi 160). 글리프 Paint 의 텍스트 플래그는 LEGACY 그래픽이 담지 않아
 * [FormulaRendererGlyphFlagsTest] 가 NATIVE 그래픽에서 본다.
 */
@RunWith(RobolectricTestRunner::class)
class FormulaRendererImplTest : BaseTest() {

    private val mathFont = mockk<Font>()
    private val textFont = mockk<Font>()
    private val fonts = mockk<FormulaGlyphFonts> {
        every { fontOf(FormulaFont.MATH) } returns mathFont
        every { fontOf(FormulaFont.TEXT) } returns textFont
    }
    private val renderer = FormulaRendererImpl(fonts)
    private val media = RenderMediaContext(RenderTarget.Screen, dpi = 160f, bodies = MemoryBodyStore())
    private val key = FormulaLayoutKey("s".repeat(64), FormulaDisplay.INLINE, 22, "f".repeat(64), "typst 0.15.1")
    private val runColor = 0xFF123456.toInt()
    private val tolerance = 1e-3f

    private data class Call(val name: String, val args: List<Any?>)

    private data class PaintAt(
        val color: Int,
        val style: Paint.Style,
        val textSize: Float,
        val strokeWidth: Float,
        val cap: Paint.Cap,
        val join: Paint.Join,
        val dashed: Boolean,
    )

    private fun Paint.at() = PaintAt(color, style, textSize, strokeWidth, strokeCap, strokeJoin, pathEffect != null)

    /** 기록하는 Canvas — 호출 이름 · 인자(배열 · Paint · Matrix 는 그 시점 값 복사). */
    private fun recordingCanvas(calls: MutableList<Call>): Canvas = mockk(relaxed = true) {
        every { save() } answers { calls += Call("save", emptyList()); 1 }
        every { restore() } answers { calls += Call("restore", emptyList()) }
        every { translate(any<Float>(), any<Float>()) } answers { calls += Call("translate", listOf(firstArg<Float>(), secondArg<Float>())) }
        every { concat(any<Matrix>()) } answers {
            val values = FloatArray(9).also { firstArg<Matrix>().getValues(it) }
            calls += Call("concat", values.toList())
        }
        every { clipPath(any<android.graphics.Path>()) } answers { calls += Call("clipPath", emptyList()); true }
        every { drawGlyphs(any<IntArray>(), any(), any<FloatArray>(), any(), any(), any(), any()) } answers {
            calls += Call(
                "drawGlyphs",
                listOf(
                    arg<IntArray>(0).toList(), arg<FloatArray>(2).toList(), arg<Int>(4), arg<Font>(5), arg<Paint>(6).at(),
                )
            )
        }
        every { drawPath(any<android.graphics.Path>(), any<Paint>()) } answers { calls += Call("drawPath", listOf(secondArg<Paint>().at())) }
        every { drawRect(any<Float>(), any(), any(), any(), any<Paint>()) } answers {
            calls += Call("drawRect", listOf(arg<Float>(0), arg<Float>(1), arg<Float>(2), arg<Float>(3), arg<Paint>(4).at()))
        }
    }

    private fun render(vararg items: FormulaItem): List<Call> {
        val calls = mutableListOf<Call>()
        val layout = FormulaLayout(advance = Emu(0), ascent = Emu(0), descent = Emu(0), items = items.toList(), key = key)
        renderer.render(recordingCanvas(calls), layout, originX = Px(10f), baselineY = Px(20f), runColor = runColor, mediaContext = media)
        return calls
    }

    @Test
    fun `glyph runs are drawn once at the formula origin with run color`() {
        val calls = render(
            FormulaItem.Glyphs(FormulaFont.MATH, Emu(139_700), listOf(3570, 12), listOf(Emu(0L), Emu(79_908L)), listOf(Emu(0L), Emu(-50_711L)), FormulaPaint.RunColor)
        )

        assertThat(calls.map { it.name }).containsExactly("save", "translate", "drawGlyphs", "restore").inOrder()
        assertThat(calls[1].args).containsExactly(10f, 20f).inOrder()
        val (ids, positions, count, font, paint) = calls[2].args
        assertThat(ids).isEqualTo(listOf(3570, 12))
        @Suppress("UNCHECKED_CAST")
        val p = positions as List<Float>
        assertThat(p[0]).isWithin(tolerance).of(0f)
        assertThat(p[1]).isWithin(tolerance).of(0f)
        assertThat(p[2]).isWithin(tolerance).of(13.98215f) // 79,908 × 160 / 914,400
        assertThat(p[3]).isWithin(tolerance).of(-8.87332f) // −50,711 × 160 / 914,400
        assertThat(count).isEqualTo(2)
        assertThat(font).isSameInstanceAs(mathFont)
        paint as PaintAt
        assertThat(paint.color).isEqualTo(runColor)
        assertThat(paint.style).isEqualTo(Paint.Style.FILL)
        assertThat(paint.textSize).isWithin(tolerance).of(24.44444f) // 139,700 × 160 / 914,400
    }

    @Test
    fun `solid paint from the source overrides the run color and text font is used for text glyphs`() {
        val calls = render(FormulaItem.Glyphs(FormulaFont.TEXT, Emu(139_700), listOf(20904), listOf(Emu(0L)), listOf(Emu(0L)), FormulaPaint.Solid(0xFFFF4136.toInt())))
        val glyphs = calls.single { it.name == "drawGlyphs" }
        assertThat(glyphs.args[3]).isSameInstanceAs(textFont)
        assertThat((glyphs.args[4] as PaintAt).color).isEqualTo(0xFFFF4136.toInt())
    }

    @Test
    fun `a stroked line is a path drawn at the shape origin with cap, join, dash and thickness`() {
        val calls = render(
            FormulaItem.Shape(
                x = Emu(13_970), y = Emu(-34_925),
                geometry = FormulaGeometry.Line(dx = Emu(60_630), dy = Emu(0)),
                fill = null,
                fillRule = FormulaFillRule.NON_ZERO,
                stroke = FormulaStroke(FormulaPaint.RunColor, Emu(6_706), LineCap.ROUND, LineJoin.BEVEL, 4.0, listOf(Emu(12_700L), Emu(6_350L)), Emu(0)),
            )
        )

        assertThat(calls.map { it.name })
            .containsExactly("save", "translate", "save", "translate", "drawPath", "restore", "restore").inOrder()
        assertThat(calls[3].args[0] as Float).isWithin(tolerance).of(2.44444f) // 13,970 × 160 / 914,400
        assertThat(calls[3].args[1] as Float).isWithin(tolerance).of(-6.11111f) // −34,925 × 160 / 914,400
        val paint = calls[4].args[0] as PaintAt
        assertThat(paint.style).isEqualTo(Paint.Style.STROKE)
        assertThat(paint.color).isEqualTo(runColor)
        assertThat(paint.strokeWidth).isWithin(tolerance).of(1.17340f) // 6,706 × 160 / 914,400
        assertThat(paint.cap).isEqualTo(Paint.Cap.ROUND)
        assertThat(paint.join).isEqualTo(Paint.Join.BEVEL)
        assertThat(paint.dashed).isTrue()
    }

    @Test
    fun `a dash list with a single or odd number of entries is drawn without failing`() {
        for (dash in listOf(listOf(12_700L), listOf(12_700L, 25_400L, 38_100L))) {
            val calls = render(
                FormulaItem.Shape(
                    x = Emu(0), y = Emu(0),
                    geometry = FormulaGeometry.Line(dx = Emu(914_400), dy = Emu(0)),
                    fill = null,
                    fillRule = FormulaFillRule.NON_ZERO,
                    stroke = FormulaStroke(FormulaPaint.RunColor, Emu(6_706), LineCap.BUTT, LineJoin.MITER, 4.0, dash.map(::Emu), Emu(0)),
                )
            )
            assertThat((calls.single { it.name == "drawPath" }.args[0] as PaintAt).dashed).isTrue()
        }
    }

    @Test
    fun `dash intervals are pixels and an odd list is repeated once like SVG and PDF`() {
        // dpi 72 — 12,700 EMU = 1pt = 1px
        assertThat(FormulaRendererImpl.dashIntervals(emptyList(), 72f)).isNull()
        assertThat(FormulaRendererImpl.dashIntervals(listOf(Emu(12_700L), Emu(6_350L)), 72f)!!.toList()).containsExactly(1f, 0.5f).inOrder()
        assertThat(FormulaRendererImpl.dashIntervals(listOf(Emu(12_700L), Emu(6_350L), Emu(25_400L)), 72f)!!.toList())
            .containsExactly(1f, 0.5f, 2f, 1f, 0.5f, 2f).inOrder()
        assertThat(FormulaRendererImpl.dashIntervals(listOf(Emu(0L)), 72f)!!.toList()).containsExactly(0f, 0f).inOrder()
    }

    @Test
    fun `a filled rectangle is drawn with drawRect`() {
        val calls = render(
            FormulaItem.Shape(
                x = Emu(0), y = Emu(0),
                geometry = FormulaGeometry.Rect(width = Emu(914_400), height = Emu(457_200)),
                fill = FormulaPaint.Solid(0xFF000000.toInt()),
                fillRule = FormulaFillRule.NON_ZERO,
                stroke = null,
            )
        )
        val rect = calls.single { it.name == "drawRect" }
        assertThat(rect.args.take(4)).containsExactly(0f, 0f, 160f, 80f).inOrder()
        assertThat((rect.args[4] as PaintAt).style).isEqualTo(Paint.Style.FILL)
        assertThat(calls.none { it.name == "drawPath" }).isTrue()
    }

    @Test
    fun `a group concatenates its transform with translation in pixels and clips before its children`() {
        val calls = render(
            FormulaItem.Group(
                transform = FormulaTransform(0.0, 1.0, -1.0, 0.0, Emu(914_400), Emu(457_200)),
                clip = FormulaGeometry.Curve(listOf(FormulaCurveCommand.MoveTo(Emu(0), Emu(0)), FormulaCurveCommand.LineTo(Emu(12_700), Emu(0)), FormulaCurveCommand.Close)),
                items = listOf(FormulaItem.Glyphs(FormulaFont.MATH, Emu(139_700), listOf(1), listOf(Emu(0L)), listOf(Emu(0L)), FormulaPaint.RunColor)),
            )
        )

        assertThat(calls.map { it.name })
            .containsExactly("save", "translate", "save", "concat", "clipPath", "drawGlyphs", "restore", "restore").inOrder()
        // [sx, kx, tx, ky, sy, ty, 0, 0, 1] — 90° 회전, 이동 914,400 → 160px · 457,200 → 80px
        assertThat(calls[3].args).containsExactly(0f, -1f, 160f, 1f, 0f, 80f, 0f, 0f, 1f).inOrder()
    }
}
