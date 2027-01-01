package com.starpiece.typen.core.rendering

import com.starpiece.typen.document.Emu
import com.starpiece.typen.document.LineInfo
import com.starpiece.typen.document.LineSegment
import com.starpiece.typen.document.ParagraphLineLayout
import com.starpiece.typen.core.rendering.testing.RecordingFormulaRenderer
import com.starpiece.typen.core.testing.BaseTest
import com.starpiece.typen.typography.adapter.android.FontResolver
import com.starpiece.typen.typography.adapter.android.PaintPool
import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import androidx.test.core.app.ApplicationProvider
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
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import com.starpiece.typen.document.layout.domain.testing.lineSegment

/**
 * [TextRendererImpl] 의 글자 크기가 매체 문맥의 dpi 를 따른다는 성질 — 한 프레임의 텍스트 위치와 글자 크기가
 * 같은 dpi 출처([RenderMediaContext.dpi])를 쓴다.
 *
 * 실 래스터 [PaintPool](앱 내장 폰트)을 공급 함수로 넘기고, 같은 렌더러 인스턴스를 dpi 160 → 320 → 160
 * 문맥으로 차례로 그려 `drawText` 에 넘어간 Paint 의 글자 크기를 읽는다. 풀은 링 버퍼라 Paint 를 보관하지 않고
 * 그 호출 시점에 값을 읽는다.
 *
 * 오라클(손계산 · float32 실값): 12 pt 글자의 글자 크기 = pt × dpi / 72 — dpi 160 에서 `26.666668f`,
 * dpi 320 에서 `53.333336f`. 세 번째 leg 는 dpi 가 되돌아왔을 때도 풀이 바뀌는지(역방향)를 본다.
 */
@RunWith(RobolectricTestRunner::class)
@Config(manifest = Config.NONE)
class TextRendererImplRasterPoolDpiTest : BaseTest() {

    private val fontResolver = FontResolver(ApplicationProvider.getApplicationContext<Context>().assets)

    @Test
    fun `glyph size follows the media context dpi of each render`() {
        val renderer = TextRendererImpl(rasterPoolFor = { dpi -> PaintPool.raster(dpi, fontResolver) }, formulaRenderer = RecordingFormulaRenderer())

        val sizes = listOf(160f, 320f, 160f).map { dpi -> renderedTextSize(renderer, dpi) }

        assertThat(sizes[0]).isWithin(1e-4f).of(26.666668f)
        assertThat(sizes[1]).isWithin(1e-4f).of(53.333336f)
        assertThat(sizes[2]).isWithin(1e-4f).of(26.666668f)
    }

    private fun renderedTextSize(renderer: TextRendererImpl, dpi: Float): Float {
        val sizes = mutableListOf<Float>()
        val canvas = mockk<Canvas>(relaxed = true)
        every { canvas.drawText(any<String>(), any(), any(), any<Paint>()) } answers {
            sizes += arg<Paint>(3).textSize
        }
        val paragraph = Paragraph(
            id = ParagraphId.generate(),
            format = ParagraphFormat(alignment = TextAlignment.LEFT),
            runs = listOf(Run(id = RunId.generate(), text = "가", format = TextFormat(fontSize = 24)))
        )
        renderer.renderParagraph(
            canvas = canvas,
            paragraph = paragraph,
            lineLayout = singleLine(paragraph),
            visibleLines = 0..0,
            paragraphTopPageLocal = PointEMU(Emu(0L), Emu(0L)),
            mediaContext = RenderMediaContext(target = RenderTarget.Screen, dpi = dpi, bodies = TestBodies.store)
        )
        return sizes.single()
    }

    private fun singleLine(paragraph: Paragraph): ParagraphLineLayout {
        val run = paragraph.runs.single()
        val segment = lineSegment(run = run, startOffset = 0, endOffset = run.text.length, widthEMU = 152_400L)
        val line = LineInfo(
            lineIndex = 0,
            segments = listOf(segment),
            lineHeight = Emu(360_000L),
            baselineOffset = Emu(288_000L),
            width = Emu(152_400L),
            endCharOffset = run.text.length
        )
        return ParagraphLineLayout(paragraphId = paragraph.id.raw, lines = listOf(line), totalHeight = Emu(360_000L))
    }
}
