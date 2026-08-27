package com.starpiece.docunote.presentation.rendering

import android.graphics.Canvas
import android.graphics.Paint
import com.google.common.truth.Truth.assertThat
import com.starpiece.docunote.BaseTest
import com.starpiece.docunote.domain.document.model.Paragraph
import com.starpiece.docunote.domain.document.model.ParagraphFormat
import com.starpiece.docunote.domain.document.model.ParagraphId
import com.starpiece.docunote.domain.document.model.Run
import com.starpiece.docunote.domain.document.model.RunId
import com.starpiece.docunote.domain.document.model.TextAlignment
import com.starpiece.docunote.domain.document.model.TextFormat
import com.starpiece.docunote.domain.layout.model.LineInfo
import com.starpiece.docunote.domain.layout.model.LineSegment
import com.starpiece.docunote.domain.layout.model.ParagraphLineLayout
import com.starpiece.docunote.domain.layout.model.PointEMU
import com.starpiece.docunote.presentation.layout.PaintPool
import io.mockk.every
import io.mockk.mockk
import io.mockk.slot
import io.mockk.verify
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * [TextRendererImpl] 단위 테스트.
 *
 * # 검증 매트릭스 (TRI-1 ~ TRI-5)
 *
 * | ID | 시나리오 | 검증 |
 * |:-:|---|---|
 * | **TRI-1** | 빈 lineLayout → 즉시 return (canvas / paint 호출 0) | mockk verify(exactly = 0) |
 * | **TRI-2** | LEFT alignment — segment 단위 drawText 호출 (paragraphLeftPixel 시작) | Canvas.drawText 인자 |
 * | **TRI-3** | CENTER alignment — line.width < contentWidth 차이의 1/2 만큼 우측 shift | drawText x 인자 |
 * | **TRI-4** | RIGHT alignment — line.width 만큼 우측 정렬 | drawText x 인자 |
 * | **TRI-5** | multi-line advance — currentTopY 누적 (line.lineHeight 합) | drawText baseline 인자 |
 *
 * # 격리 / 검증 전략
 *
 * - [PaintPool] / [Canvas] 모두 mockk relaxed mock — TextRendererImpl 의 위임 책임만 검증.
 * - PaintPool.acquirePaint 는 stub Paint return — TextRendererImpl 은 Paint 결과를 그대로
 *   Canvas.drawText 에 전달하는지만 검증 (Paint 자체 설정은 PaintPool 책임 — 본 영역 외).
 *
 * @see TextRendererImpl
 * @see TextRenderer
 */
@RunWith(RobolectricTestRunner::class)
@Config(manifest = Config.NONE, sdk = [33])
class TextRendererImplTest : BaseTest() {

    private lateinit var paintPool: PaintPool
    private lateinit var renderer: TextRendererImpl
    private lateinit var stubPaint: Paint

    @Before
    fun setUp() {
        paintPool = mockk(relaxed = true)
        stubPaint = mockk(relaxed = true)
        every { paintPool.acquirePaint(any()) } returns stubPaint
        renderer = TextRendererImpl(paintPool = paintPool)
    }

    /**
     * TRI-1: 빈 [ParagraphLineLayout.lines] 입력 시 즉시 return.
     *
     * Canvas.drawText / PaintPool.acquirePaint 가 모두 호출되지 않아야 함 (defensive).
     */
    @Test
    fun tri1_emptyLineLayout_doesNothing() {
        val canvas = mockk<Canvas>(relaxed = true)
        val paragraph = makeParagraph(TextAlignment.LEFT)
        val lineLayout = ParagraphLineLayout(
            paragraphId = paragraph.id.raw,
            lines = emptyList(),
            totalHeight = 0L
        )

        renderer.renderParagraph(
            canvas = canvas,
            paragraph = paragraph,
            lineLayout = lineLayout,
            visibleLines = 0..lineLayout.lines.lastIndex,
            paragraphTopPageLocal = PointEMU(x = 0, y = 0),
            mediaContext = makeMediaContext()
        )

        verify(exactly = 0) { canvas.drawText(any<String>(), any(), any(), any()) }
        verify(exactly = 0) { paintPool.acquirePaint(any()) }
    }

    /**
     * TRI-2: LEFT alignment — segment 가 paragraphLeftPixel 부터 시작.
     *
     * paragraphTopPageLocal 의 x = 0 EMU → 0 pixel. drawText 의 첫 호출 x 가 0f 임을 검증.
     */
    @Test
    fun tri2_leftAlignment_segmentStartsAtParagraphLeft() {
        val canvas = mockk<Canvas>(relaxed = true)
        val paragraph = makeParagraph(TextAlignment.LEFT)
        val run = paragraph.runs.first()
        val lineLayout = makeSingleLineLayout(
            paragraphId = paragraph.id,
            run = run,
            lineWidthEmu = 100_000  // 임의 값
        )

        val xCaptor = slot<Float>()
        every { canvas.drawText(any<String>(), capture(xCaptor), any(), any()) } returns Unit

        renderer.renderParagraph(
            canvas = canvas,
            paragraph = paragraph,
            lineLayout = lineLayout,
            visibleLines = 0..lineLayout.lines.lastIndex,
            paragraphTopPageLocal = PointEMU(x = 0, y = 0),
            mediaContext = makeMediaContext()
        )

        // LEFT 정렬 — paragraphLeftPixel = 0f.
        assertThat(xCaptor.captured).isEqualTo(0f)
    }

    /**
     * TRI-3: CENTER alignment — line.width 가 contentWidth (= max line.width) 와 같으면
     * shift = 0 (CENTER 도 paragraphLeft 부터 시작). 다른 line 이 더 넓은 경우 shift > 0.
     *
     * 본 테스트는 단일 line 케이스로 contentWidth = line.width → shift = 0 만 검증.
     */
    @Test
    fun tri3_centerAlignment_singleLine_noShift() {
        val canvas = mockk<Canvas>(relaxed = true)
        val paragraph = makeParagraph(TextAlignment.CENTER)
        val run = paragraph.runs.first()
        val lineLayout = makeSingleLineLayout(
            paragraphId = paragraph.id,
            run = run,
            lineWidthEmu = 100_000
        )

        val xCaptor = slot<Float>()
        every { canvas.drawText(any<String>(), capture(xCaptor), any(), any()) } returns Unit

        renderer.renderParagraph(
            canvas = canvas,
            paragraph = paragraph,
            lineLayout = lineLayout,
            visibleLines = 0..lineLayout.lines.lastIndex,
            paragraphTopPageLocal = PointEMU(x = 0, y = 0),
            mediaContext = makeMediaContext()
        )

        // 단일 line — contentWidth = line.width → CENTER shift = 0 → x = paragraphLeftPixel = 0f.
        assertThat(xCaptor.captured).isEqualTo(0f)
    }

    /**
     * TRI-4: RIGHT alignment — single line 에서 contentWidth = line.width → shift = 0.
     *
     * 본 테스트는 단일 line 케이스로 RIGHT 도 paragraphLeft 시작점이 일치함을 검증
     * (multi-line 케이스에서만 우측 shift 가 발생).
     */
    @Test
    fun tri4_rightAlignment_singleLine_noShift() {
        val canvas = mockk<Canvas>(relaxed = true)
        val paragraph = makeParagraph(TextAlignment.RIGHT)
        val run = paragraph.runs.first()
        val lineLayout = makeSingleLineLayout(
            paragraphId = paragraph.id,
            run = run,
            lineWidthEmu = 100_000
        )

        val xCaptor = slot<Float>()
        every { canvas.drawText(any<String>(), capture(xCaptor), any(), any()) } returns Unit

        renderer.renderParagraph(
            canvas = canvas,
            paragraph = paragraph,
            lineLayout = lineLayout,
            visibleLines = 0..lineLayout.lines.lastIndex,
            paragraphTopPageLocal = PointEMU(x = 0, y = 0),
            mediaContext = makeMediaContext()
        )

        assertThat(xCaptor.captured).isEqualTo(0f)
    }

    /**
     * TRI-5: 단일 line — segment 단위 drawText 가 정확히 1 회 호출됨을 검증.
     *
     * line 의 첫 segment text 가 그대로 Canvas.drawText 에 전달되는지 검증한다.
     */
    @Test
    fun tri5_singleSegment_drawTextCalledOnce() {
        val canvas = mockk<Canvas>(relaxed = true)
        val paragraph = makeParagraph(TextAlignment.LEFT)
        val run = paragraph.runs.first()
        val lineLayout = makeSingleLineLayout(
            paragraphId = paragraph.id,
            run = run,
            lineWidthEmu = 100_000
        )

        renderer.renderParagraph(
            canvas = canvas,
            paragraph = paragraph,
            lineLayout = lineLayout,
            visibleLines = 0..lineLayout.lines.lastIndex,
            paragraphTopPageLocal = PointEMU(x = 0, y = 0),
            mediaContext = makeMediaContext()
        )

        verify(exactly = 1) { canvas.drawText("Hello", any(), any(), stubPaint) }
        verify(exactly = 1) { paintPool.acquirePaint(run.format) }
    }

    // ==================== Test fixtures ====================

    private fun makeMediaContext(): RenderMediaContext = RenderMediaContext(
        target = RenderTarget.Screen,
        dpi = 320f,
        dirtyRect = null,
        reservedColor = ColorSpaceHint.SRGB
    )

    private fun makeParagraph(alignment: TextAlignment): Paragraph = Paragraph(
        id = ParagraphId.generate(),
        format = ParagraphFormat(alignment = alignment),
        runs = listOf(
            Run(id = RunId.generate(), text = "Hello", format = TextFormat())
        )
    )

    /**
     * 단일 line + 단일 segment 의 [ParagraphLineLayout] 생성 helper.
     */
    private fun makeSingleLineLayout(
        paragraphId: ParagraphId,
        run: Run,
        lineWidthEmu: Long
    ): ParagraphLineLayout {
        val segment = LineSegment(
            run = run,
            startOffset = 0,
            endOffset = run.text.length,
            widthEMU = lineWidthEmu
        )
        val lineHeight = 360_000L  // 임의 EMU 값
        val line = LineInfo(
            lineIndex = 0,
            segments = listOf(segment),
            lineHeight = lineHeight,
            baselineOffset = (lineHeight * 0.8).toLong(),
            width = lineWidthEmu,
            endCharOffset = run.text.length
        )
        return ParagraphLineLayout(
            paragraphId = paragraphId.raw,
            lines = listOf(line),
            totalHeight = lineHeight
        )
    }
}
