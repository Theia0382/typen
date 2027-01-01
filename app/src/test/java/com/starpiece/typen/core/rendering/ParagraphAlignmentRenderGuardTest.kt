package com.starpiece.typen.core.rendering

import com.starpiece.typen.document.Emu
import com.starpiece.typen.document.layout.domain.LayoutEngineImpl
import com.starpiece.typen.document.layout.domain.testing.LayoutEngineV2Fixtures
import com.starpiece.typen.document.layout.domain.testing.MockTextMeasurement
import com.starpiece.typen.core.rendering.testing.RecordingFormulaRenderer
import com.starpiece.typen.core.testing.BaseTest
import com.starpiece.typen.typography.adapter.android.PaintPool
import com.starpiece.typen.typography.PaintPoolRole
import android.graphics.Canvas
import android.graphics.Paint
import com.google.common.truth.Truth.assertThat
import com.starpiece.typen.document.model.domain.testing.TestBodies
import com.starpiece.typen.document.model.Document
import com.starpiece.typen.document.PageMargins
import com.starpiece.typen.document.PageSettings
import com.starpiece.typen.document.PageSize
import com.starpiece.typen.document.model.Paragraph
import com.starpiece.typen.document.ParagraphFormat
import com.starpiece.typen.document.TextAlignment
import io.mockk.every
import io.mockk.mockk
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import com.starpiece.typen.document.layout.domain.engine.LineBreaker
import com.starpiece.typen.document.layout.domain.testing.TestFormulaFonts
import com.starpiece.typen.platform.logging.api.NoOpLogger

/**
 * 실 [LayoutEngineImpl] + 실 [TextRendererImpl] 을 [DefaultPageRenderer] 로 묶어 그렸을 때 문단 정렬 · 첫 줄
 * 들여쓰기 · 줄 간격이 글자 위치에 반영되는지 — 화면 · PDF · 썸네일이 공유하는 렌더 경로의 수정 가드.
 *
 * 조립: [MockTextMeasurement](글자 폭 1,000 · 높이 50,000 · baseline 40,000 EMU) + 실 [LineBreaker].
 * 페이지 2,286,000 × 3,000,000 EMU, 여백 왼쪽 · 오른쪽 571,500 · 위 0 → contentArea left 571,500(200px@320dpi)
 * · 폭 1,143,000. "abcd" 폭 4,000 EMU. 기대 x(px) = (contentArea.left + 줄 시작 X) × 320 / 914,400 를 손으로
 * 계산한 리터럴:
 * - LEFT: 200.0
 * - CENTER: 줄 시작 (1,143,000 − 4,000)/2 = 569,500 → 200 + 199.3001 = 399.3001
 * - RIGHT: 1,139,000 → 200 + 398.6001 = 598.6001
 * - 첫 줄 들여쓰기 285,750(100px): 300.0
 * 줄 간격 2.0 의 baseline y: (40,000 + 50,000) × 320 / 914,400 = 31.496, 1.0 은 40,000 → 13.998.
 */
@RunWith(RobolectricTestRunner::class)
@Config(manifest = Config.NONE)
class ParagraphAlignmentRenderGuardTest : BaseTest() {

    private lateinit var paintPool: PaintPool
    private lateinit var stubPaint: Paint

    @Before
    fun setUp() {
        paintPool = mockk(relaxed = true)
        stubPaint = mockk(relaxed = true)
        every { paintPool.role } returns PaintPoolRole.RASTER
        every { paintPool.dpi } returns 320f
        every { paintPool.acquirePaint(any()) } returns stubPaint
    }

    private fun mediaContext() = RenderMediaContext(
        target = RenderTarget.Screen,
        dpi = 320f,
        dirtyRect = null,
        reservedColor = ColorSpaceHint.SRGB,
        bodies = TestBodies.store
    )

    private fun para(alignment: TextAlignment = TextAlignment.LEFT, firstLineIndent: Long = 0L, lineSpacing: Float = 1.0f): Paragraph =
        LayoutEngineV2Fixtures.paragraph(
            text = "abcd",
            format = ParagraphFormat(alignment = alignment, firstLineIndent = Emu(firstLineIndent), lineSpacing = lineSpacing)
        )

    private fun docOf(paragraph: Paragraph): Document =
        LayoutEngineV2Fixtures.document(
            pages = listOf(
                LayoutEngineV2Fixtures.permanentPage(
                    pageSettings = PageSettings(
                        pageSize = PageSize(widthEmu = Emu(2_286_000L), heightEmu = Emu(3_000_000L)),
                        margins = PageMargins(top = Emu(0L), right = Emu(571_500L), bottom = Emu(0L), left = Emu(571_500L))
                    ),
                    paragraphs = listOf(paragraph)
                )
            )
        )

    /** 문단을 그려 첫 drawText 의 (x, y) 를 돌려준다. */
    private fun drawFirstText(paragraph: Paragraph): Pair<Float, Float> {
        val engine = LayoutEngineImpl(MockTextMeasurement(), LineBreaker(MockTextMeasurement(), TestFormulaFonts), formulaFonts = TestFormulaFonts, logger = NoOpLogger)
        val renderer = DefaultPageRenderer(
            layoutEngine = engine,
            textRenderer = TextRendererImpl(rasterPoolFor = { paintPool }, formulaRenderer = RecordingFormulaRenderer()),
            strokeRenderer = mockk(relaxed = true),
            shapeRenderer = mockk(relaxed = true),
            imageRenderer = mockk(relaxed = true),
            backgroundRenderer = mockk(relaxed = true)
        )
        val xs = mutableListOf<Float>()
        val ys = mutableListOf<Float>()
        val canvas = mockk<Canvas>(relaxed = true)
        every { canvas.drawText(any<String>(), capture(xs), capture(ys), any()) } returns Unit
        val doc = engine.layoutDocument(docOf(paragraph))
        renderer.render(canvas, doc, doc.pages.first(), mediaContext())
        return xs.first() to ys.first()
    }

    @Test
    fun `left aligned single line starts at the content left`() {
        assertThat(drawFirstText(para()).first).isWithin(0.001f).of(200.0f)
    }

    @Test
    fun `centered single line starts at the content center minus half its width`() {
        assertThat(drawFirstText(para(TextAlignment.CENTER)).first).isWithin(0.001f).of(399.3001f)
    }

    @Test
    fun `right aligned single line ends at the content right`() {
        assertThat(drawFirstText(para(TextAlignment.RIGHT)).first).isWithin(0.001f).of(598.6001f)
    }

    @Test
    fun `first line indent shifts the first line`() {
        assertThat(drawFirstText(para(firstLineIndent = 285_750L)).first).isWithin(0.001f).of(300.0f)
    }

    @Test
    fun `single spacing baseline is the glyph baseline`() {
        assertThat(drawFirstText(para()).second).isWithin(0.001f).of(13.998f)
    }

    @Test
    fun `double spacing lowers the baseline by the extra space`() {
        assertThat(drawFirstText(para(lineSpacing = 2.0f)).second).isWithin(0.001f).of(31.496f)
    }
}
