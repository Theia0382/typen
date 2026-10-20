package com.starpiece.docunote.presentation.rendering

import com.starpiece.docunote.presentation.rendering.fixtures.RecordingFormulaRenderer
import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import androidx.test.core.app.ApplicationProvider
import com.google.common.truth.Truth.assertWithMessage
import com.starpiece.docunote.BaseTest
import com.starpiece.docunote.TestBodies
import com.starpiece.docunote.domain.document.model.Document
import com.starpiece.docunote.domain.document.model.DocumentId
import com.starpiece.docunote.domain.document.model.PageId
import com.starpiece.docunote.domain.document.model.PageSettings
import com.starpiece.docunote.domain.document.model.Paragraph
import com.starpiece.docunote.domain.document.model.ParagraphFormat
import com.starpiece.docunote.domain.document.model.ParagraphId
import com.starpiece.docunote.domain.document.model.PermanentPage
import com.starpiece.docunote.domain.document.model.Run
import com.starpiece.docunote.domain.document.model.RunId
import com.starpiece.docunote.domain.document.model.TextAlignment
import com.starpiece.docunote.domain.document.model.TextFlow
import com.starpiece.docunote.domain.document.model.TextFormat
import com.starpiece.docunote.domain.layout.CoordinateSystem
import com.starpiece.docunote.domain.layout.model.PointEMU
import com.starpiece.docunote.presentation.layout.FontResolver
import com.starpiece.docunote.presentation.layout.PaintPool
import com.starpiece.docunote.presentation.layout.fixtures.CanonicalDpiStackFixtures
import io.mockk.every
import io.mockk.mockk
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * 양쪽 정렬 줄을 번들 실 폰트로 그렸을 때 비말단 줄의 마지막 글자 끝이 본문 오른쪽 끝을 넘지도, 못 미치지도 않는지.
 *
 * 측정 스택(정준 DPI 선형 advance)이 배치한 양쪽 정렬 줄은 글자 폭 합 + 간격 합 = 본문 폭이다. 렌더러가 단위
 * 위치를 정수 px 로 올리는 `Paint.measureText` 누적으로 정하면 단위마다 올림이 쌓여 줄 끝이 본문 끝을 넘는다
 * (advance 가 정수 px 가 아닌 단위마다 올림이 붙는다 — 72 dpi 의 11 pt 한글처럼 1 em 이 정수 px 인 글자는 붙지
 * 않는다). 올림 없는 래스터 advance 로 정하면 남는 차는 측정 · 래스터 선형 advance 의 차뿐이다 — 그 상한은
 * [TextRasterDriftGuardTest] 와 같은 0.03 px × 그 줄의 글리프 수다.
 *
 * 양쪽 정렬 줄은 본문 끝까지 채워져야 하므로 같은 상한 안에서 본문 끝에 못 미치지도 않는다 — 간격을 빼먹거나
 * 단위 위치를 앞당기는 렌더러를 잡는다.
 *
 * 실 폰트 advance 가 필요해 NATIVE 그래픽으로 돌린다. 캔버스는 mock 으로 두고 `drawText` 의 X 를 채록해, 줄의
 * 마지막 그리기 X + 그 글자들의 래스터 advance 를 줄 끝으로 본다. 매체 dpi 는 PDF 래스터 문맥과 같은 72 와 화면
 * 수준 280 두 가지. 같은 글을 왼쪽 정렬로 그린 줄(단위별 그리기 없음)은 대조다.
 */
@RunWith(RobolectricTestRunner::class)
@Config(manifest = Config.NONE)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class TextRendererJustifyRasterGuardTest : BaseTest() {

    private fun fontResolver(): FontResolver =
        FontResolver(ApplicationProvider.getApplicationContext<Context>().assets)

    /** 그리기 한 번 — 줄 baseline Y · 그리기 시작 X · 그린 글자. */
    private data class DrawCall(val baselineY: Float, val x: Float, val text: String)

    private fun documentOf(alignment: TextAlignment): Document {
        val paragraph = Paragraph(
            id = ParagraphId.generate(),
            format = ParagraphFormat(alignment = alignment),
            runs = listOf(Run(id = RunId.generate(), text = MIXED_TEXT, format = TextFormat()))
        )
        val page = PermanentPage(
            id = PageId.generate(),
            pageSettings = PageSettings.DEFAULT,
            overlays = emptyList(),
            flow = TextFlow(paragraphs = listOf(paragraph))
        )
        return Document(id = DocumentId.generate(), pages = listOf(page), metadata = null)
    }

    /** [alignment] 문단을 [dpi] 로 그려 비말단 줄마다 (줄 끝 px, 본문 끝 px, 글리프 수) 를 낸다. */
    private fun lineEnds(alignment: TextAlignment, dpi: Float): List<Triple<Float, Float, Int>> {
        val fontResolver = fontResolver()
        val document = documentOf(alignment)
        val page = document.pages.single() as PermanentPage
        val paragraph = page.flow.paragraphs.single()
        val engine = CanonicalDpiStackFixtures.measurementStack(fontResolver)
        val contentWidthEmu = engine.computeContentArea(page.pageSettings).width
        val layout = engine.getLineLayout(document, paragraph.id, contentWidthEmu)
        assertWithMessage("문단의 줄 레이아웃이 없다").that(layout).isNotNull()
        assertWithMessage("전제 — 비말단 줄이 있어야 한다").that(layout!!.lines.size).isAtLeast(3)

        val calls = mutableListOf<DrawCall>()
        val canvas = mockk<Canvas>(relaxed = true)
        every { canvas.drawText(any<String>(), any<Int>(), any<Int>(), any<Float>(), any<Float>(), any<Paint>()) } answers {
            calls += DrawCall(arg(4), arg(3), firstArg<String>().substring(secondArg(), thirdArg()))
        }
        every { canvas.drawText(any<String>(), any<Float>(), any<Float>(), any<Paint>()) } answers {
            calls += DrawCall(arg(2), arg(1), firstArg())
        }
        val renderer = TextRendererImpl(rasterPoolFor = { PaintPool.raster(it, fontResolver) }, formulaRenderer = RecordingFormulaRenderer())
        renderer.renderParagraph(
            canvas,
            paragraph,
            layout,
            layout.lines.indices,
            PointEMU(0L, 0L),
            RenderMediaContext(
                target = RenderTarget.Screen,
                dpi = dpi,
                dirtyRect = null,
                reservedColor = ColorSpaceHint.SRGB,
                bodies = TestBodies.store
            )
        )

        val measurePaint = PaintPool.raster(dpi, fontResolver).acquirePaint(TextFormat())
        val bodyRightPx = CoordinateSystem.emuToPixel(contentWidthEmu, dpi)
        val byLine = calls.groupBy { it.baselineY }.toSortedMap().values.toList()
        assertWithMessage("그린 줄 수가 레이아웃 줄 수와 다르다").that(byLine.size).isEqualTo(layout.lines.size)
        return byLine.dropLast(1).mapIndexed { index, lineCalls ->
            val last = lineCalls.maxBy { it.x }
            val endPx = last.x + measurePaint.getRunAdvance(last.text, 0, last.text.length, 0, last.text.length, false, last.text.length)
            Triple(endPx, bodyRightPx, layout.lines[index].segments.sumOf { it.length })
        }
    }

    private fun overshoots(alignment: TextAlignment, dpi: Float): List<String> =
        lineEnds(alignment, dpi).mapIndexedNotNull { index, (endPx, bodyRightPx, glyphs) ->
            val bound = bodyRightPx + DRIFT_PER_GLYPH_PX * glyphs
            if (endPx > bound) "줄 $index: 끝 ${endPx}px > 상한 ${bound}px (본문 끝 ${bodyRightPx}px, 글리프 $glyphs)" else null
        }

    private fun shortfalls(dpi: Float): List<String> =
        lineEnds(TextAlignment.JUSTIFY, dpi).mapIndexedNotNull { index, (endPx, bodyRightPx, glyphs) ->
            val bound = bodyRightPx - DRIFT_PER_GLYPH_PX * glyphs
            if (endPx < bound) "줄 $index: 끝 ${endPx}px < 하한 ${bound}px (본문 끝 ${bodyRightPx}px, 글리프 $glyphs)" else null
        }

    @Test
    fun `justified lines reach the body right edge at pdf and screen raster dpi`() {
        val violations = shortfalls(PDF_DPI) + shortfalls(SCREEN_DPI)
        assertWithMessage("양쪽 정렬 줄 끝이 본문 끝에 못 미친다: $violations").that(violations).isEmpty()
    }

    @Test
    fun `justified lines end within the body right edge at pdf raster dpi`() {
        val violations = overshoots(TextAlignment.JUSTIFY, PDF_DPI)
        assertWithMessage("양쪽 정렬 줄 끝이 본문 끝을 넘는다(${PDF_DPI}dpi): $violations").that(violations).isEmpty()
    }

    @Test
    fun `justified lines end within the body right edge at screen raster dpi`() {
        val violations = overshoots(TextAlignment.JUSTIFY, SCREEN_DPI)
        assertWithMessage("양쪽 정렬 줄 끝이 본문 끝을 넘는다(${SCREEN_DPI}dpi): $violations").that(violations).isEmpty()
    }

    @Test
    fun `left aligned lines of the same text stay within the body right edge`() {
        val violations = overshoots(TextAlignment.LEFT, PDF_DPI) + overshoots(TextAlignment.LEFT, SCREEN_DPI)
        assertWithMessage("왼쪽 정렬 줄 끝이 본문 끝을 넘는다: $violations").that(violations).isEmpty()
    }

    private companion object {
        private const val PDF_DPI = 72f
        private const val SCREEN_DPI = 280f

        /** 측정 · 래스터 선형 advance 의 글리프당 차 상한 — [TextRasterDriftGuardTest] 의 혼합 문단 상한과 같은 값. */
        private const val DRIFT_PER_GLYPH_PX = 0.03f

        /** 라틴 · 공백 · 숫자 · 한글이 섞인 여러 줄 문단. */
        private val MIXED_TEXT =
            "Sphinx of black quartz, judge my vow 12 정렬 검증 문단 and the lazy dog. ".repeat(8)
    }
}
