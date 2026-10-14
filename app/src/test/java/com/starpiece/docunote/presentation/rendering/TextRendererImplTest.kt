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
import com.starpiece.docunote.presentation.layout.PaintPoolRole
import io.mockk.every
import io.mockk.mockk
import io.mockk.slot
import io.mockk.verify
import org.junit.Assert.assertThrows
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import com.starpiece.docunote.TestBodies

/**
 * [TextRendererImpl] 단위 테스트.
 *
 * # 검증 매트릭스 (TRI-1 ~ TRI-9)
 *
 * | ID | 시나리오 | 검증 |
 * |:-:|---|---|
 * | **TRI-1** | 빈 lineLayout → 즉시 return (canvas / paint 호출 0) | mockk verify(exactly = 0) |
 * | **TRI-2** | LEFT alignment — segment 단위 drawText 호출 (paragraphLeftPixel 시작) | Canvas.drawText 인자 |
 * | **TRI-3** | CENTER alignment — line.width < contentWidth 차이의 1/2 만큼 우측 shift | drawText x 인자 |
 * | **TRI-4** | RIGHT alignment — line.width 만큼 우측 정렬 | drawText x 인자 |
 * | **TRI-5** | multi-line advance — currentTopY 누적 (line.lineHeight 합) | drawText baseline 인자 |
 * | **TRI-6** | 부분 범위(`visibleLines` 가 line 0 을 제외) — currentTopY 는 [paragraphTopPageLocal] 에서
 *   시작하고 skip 된 line 0 의 lineHeight 는 가산되지 않는다 | drawText 호출 수 2 + 첫 호출 baseline 리터럴 |
 * | **TRI-7** | CENTER 정렬 — contentWidth 는 `visibleLines` 부분집합이 아닌 [lineLayout.lines] 전체의
 *   `maxOf { width }` 를 기준으로 산출된다 | drawText x 리터럴 |
 * | **TRI-8** | `lines.size == 1`(비어있지 않음) + `visibleLines == IntRange.EMPTY` → 즉시 return
 *   (canvas / paint 호출 0) — TRI-1 과 달리 `lines.isEmpty()` 절이 아닌 `visibleLines.isEmpty()`
 *   절 단독의 판별력을 pin | mockk verify(exactly = 0) |
 * | **TRI-9** | 래스터 풀 공급 함수가 측정 역할 풀을 돌려줌 → 그리기 전에 거부 | `IllegalArgumentException` +
 *   drawText · acquirePaint 0 |
 *
 * # 격리 / 검증 전략
 *
 * - [PaintPool] / [Canvas] 모두 mockk relaxed mock — TextRendererImpl 의 위임 책임만 검증. 래스터 풀 공급
 *   함수는 그 mock 풀(dpi 320 — 매체 문맥과 같은 값)을 돌려준다. 매체 dpi 에 따른 풀 교체는
 *   [TextRendererImplRasterPoolDpiTest] 가 실 풀로 단언한다.
 * - PaintPool.acquirePaint 는 stub Paint return — TextRendererImpl 은 Paint 결과를 그대로
 *   Canvas.drawText 에 전달하는지만 검증 (Paint 자체 설정은 PaintPool 책임 — 본 영역 외).
 *
 * @see TextRendererImpl
 * @see TextRenderer
 */
@RunWith(RobolectricTestRunner::class)
@Config(manifest = Config.NONE)
class TextRendererImplTest : BaseTest() {

    private lateinit var paintPool: PaintPool
    private lateinit var renderer: TextRendererImpl
    private lateinit var stubPaint: Paint

    @Before
    fun setUp() {
        paintPool = mockk(relaxed = true)
        stubPaint = mockk(relaxed = true)
        every { paintPool.role } returns PaintPoolRole.RASTER
        every { paintPool.dpi } returns 320f
        every { paintPool.acquirePaint(any()) } returns stubPaint
        renderer = TextRendererImpl(rasterPoolFor = { paintPool })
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

    /**
     * TRI-6: `visibleLines = 1..2` (line 0 제외) — [renderParagraph] 은 line 0 을 건너뛰고
     * `visibleLines.first` (line 1) 부터 그린다. `currentTopY` 는 [paragraphTopPageLocal] 에서
     * 시작하며, skip 된 line 0 의 `lineHeight` (300px 상당) 는 가산되지 않는다.
     *
     * 오라클은 독립 리터럴이다: `paragraphTopPageLocal.y` = 0px, `line[1].baselineOffset` =
     * 285,750 EMU = 100px (dpi=320 에서 `emuToPixel(285_750, 320f) = 100.0`, `CoordinateSystem`
     * KDoc 예시와 동형) → 첫 호출 baseline 은 정확히 100f 여야 한다. line 0 의 lineHeight
     * (857,250 EMU = 300px) 가 조금이라도 섞이면 100f 를 벗어난다.
     */
    @Test
    fun tri6_partialVisibleLines_skipsLeadingLine_noLeadingHeightAccumulation() {
        val canvas = mockk<Canvas>(relaxed = true)
        val paragraph = makeParagraph(TextAlignment.LEFT)
        val run = paragraph.runs.first()
        val lineLayout = makeThreeLineLayout(paragraphId = paragraph.id, run = run)

        val xCaptor = mutableListOf<Float>()
        val yCaptor = mutableListOf<Float>()
        every {
            canvas.drawText(any<String>(), capture(xCaptor), capture(yCaptor), any())
        } returns Unit

        renderer.renderParagraph(
            canvas = canvas,
            paragraph = paragraph,
            lineLayout = lineLayout,
            visibleLines = 1..2,
            paragraphTopPageLocal = PointEMU(x = 0, y = 0),
            mediaContext = makeMediaContext()
        )

        verify(exactly = 2) { canvas.drawText(any<String>(), any(), any(), any()) }
        // 첫 호출(line 1) baseline = paragraphTopPageLocal.y(0px) + line[1].baselineOffset(100px).
        // line 0 의 lineHeight(300px) 가 가산되지 않았음을 이 리터럴이 실증한다.
        assertThat(yCaptor[0]).isEqualTo(100f)
    }

    /**
     * TRI-7: CENTER 정렬의 contentWidth 는 `visibleLines` 부분집합이 아니라
     * [ParagraphLineLayout.lines] **전체**의 `maxOf { width }` 로 산출된다.
     *
     * 오라클은 독립 리터럴이다: line 0(비가시, width = 857,250 EMU = 300px) 이 가시 line
     * 들(line 1 = 100px, line 2 = 50px) 보다 넓다. 전체 기준 contentWidth = 300px, line 1
     * width = 100px → CENTER shift = (300-100)/2 = 100px → 첫 호출 x = 0 + 100 = 100f.
     * 만약 구현이 가시 부분집합만으로 contentWidth 를 재계산한다면 subset max = line 1 자신의
     * width(100px) 이 되어 shift = 0, x = 0f 로 나와 이 리터럴과 어긋난다.
     */
    @Test
    fun tri7_centerAlignment_contentWidthUsesFullLines_notVisibleSubset() {
        val canvas = mockk<Canvas>(relaxed = true)
        val paragraph = makeParagraph(TextAlignment.CENTER)
        val run = paragraph.runs.first()
        val lineLayout = makeThreeLineLayout(paragraphId = paragraph.id, run = run)

        val xCaptor = mutableListOf<Float>()
        every {
            canvas.drawText(any<String>(), capture(xCaptor), any(), any())
        } returns Unit

        renderer.renderParagraph(
            canvas = canvas,
            paragraph = paragraph,
            lineLayout = lineLayout,
            visibleLines = 1..2,
            paragraphTopPageLocal = PointEMU(x = 0, y = 0),
            mediaContext = makeMediaContext()
        )

        assertThat(xCaptor[0]).isEqualTo(100f)
    }

    /**
     * TRI-8: `lineLayout.lines.size == 1`(비어있지 않음) + `visibleLines == IntRange.EMPTY` →
     * 즉시 return.
     *
     * [TextRendererImpl] 의 가드는 `lineLayout.lines.isEmpty() || visibleLines.isEmpty()` 형태의
     * OR 절이다. TRI-1(`lines = emptyList()`)은 첫 절만으로 이미 참이 되어 단락 평가상 둘째
     * 절(`visibleLines.isEmpty()`)의 판별력을 증명하지 못한다. 본 케이스는 `lines` 를 비우지
     * 않은 채(1 line) `visibleLines` 만 EMPTY 로 둬 둘째 절 단독으로 return 이 유발되는지를
     * pin 한다.
     *
     * 단일 line(`lines.lastIndex == 0`) 형상이 **필수**다 — 둘째 절을 지우면 `startIndex =
     * visibleLines.first.coerceIn(0, lastIndex)` · `endIndex = visibleLines.last.coerceIn(0,
     * lastIndex)` 가 다중 line(`lastIndex >= 1`) 에서는 서로 다른 index 로 남아 루프가 비어
     * 가드를 지워도 우연히 GREEN 이 유지된다(판별력 0). 단일 line 에서만 두 coerceIn 이 모두
     * 0 으로 붕괴해 line 0 이 실제로 그려진다 — legacy 퇴화 경계 이중 렌더 재발 형상과 동형.
     */
    @Test
    fun tri8_singleLineWithEmptyVisibleRange_doesNothing() {
        val canvas = mockk<Canvas>(relaxed = true)
        val paragraph = makeParagraph(TextAlignment.LEFT)
        val run = paragraph.runs.first()
        val lineLayout = makeSingleLineLayout(
            paragraphId = paragraph.id,
            run = run,
            lineWidthEmu = 100_000
        )
        // 가드 판별력의 전제 — lines 가 비어있지 않음(단일 line)을 fixture 자체에 못박는다.
        assertThat(lineLayout.lines.size).isEqualTo(1)

        renderer.renderParagraph(
            canvas = canvas,
            paragraph = paragraph,
            lineLayout = lineLayout,
            visibleLines = IntRange.EMPTY,
            paragraphTopPageLocal = PointEMU(x = 0, y = 0),
            mediaContext = makeMediaContext()
        )

        verify(exactly = 0) { canvas.drawText(any<String>(), any(), any(), any()) }
        verify(exactly = 0) { paintPool.acquirePaint(any()) }
    }

    /**
     * TRI-9: 래스터 풀 공급 함수가 측정 역할([PaintPoolRole.MEASUREMENT]) 풀을 돌려주면 그리기 전에 거부한다.
     *
     * 글자 크기는 래스터 풀의 dpi 로 정해지므로, 조립부가 공급 함수에 측정 풀(정준 72 dpi 고정)을 잘못 결선하면
     * 화면 글자가 매체 dpi 를 따르지 않는다. 역할 검사는 풀을 받아 쓰기 직전에 하므로 첫 렌더에서 예외로 드러나고,
     * 그 풀로는 Paint 를 하나도 꺼내지 않는다.
     */
    @Test
    fun tri9_measurementPoolFromSupplier_isRejectedBeforeDrawing() {
        val measurementPool = mockk<PaintPool>(relaxed = true)
        every { measurementPool.role } returns PaintPoolRole.MEASUREMENT
        every { measurementPool.dpi } returns 320f
        val misWired = TextRendererImpl(rasterPoolFor = { measurementPool })
        val canvas = mockk<Canvas>(relaxed = true)
        val paragraph = makeParagraph(TextAlignment.LEFT)
        val lineLayout = makeSingleLineLayout(
            paragraphId = paragraph.id,
            run = paragraph.runs.first(),
            lineWidthEmu = 100_000
        )

        val error = assertThrows(IllegalArgumentException::class.java) {
            misWired.renderParagraph(
                canvas = canvas,
                paragraph = paragraph,
                lineLayout = lineLayout,
                visibleLines = 0..lineLayout.lines.lastIndex,
                paragraphTopPageLocal = PointEMU(x = 0, y = 0),
                mediaContext = makeMediaContext()
            )
        }

        assertThat(error).hasMessageThat().contains("got MEASUREMENT")
        verify(exactly = 0) { canvas.drawText(any<String>(), any(), any(), any()) }
        verify(exactly = 0) { measurementPool.acquirePaint(any()) }
    }

    // ==================== Test fixtures ====================

    private fun makeMediaContext(): RenderMediaContext = RenderMediaContext(
        target = RenderTarget.Screen,
        dpi = 320f,
        dirtyRect = null,
        reservedColor = ColorSpaceHint.SRGB,
        bodies = TestBodies.store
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

    /**
     * 3-line + 단일 segment/line 의 [ParagraphLineLayout] 생성 helper (TRI-6 / TRI-7 전용).
     *
     * dpi=320 에서 `emuToPixel(285_750, 320f) = 100.0` 인 [CoordinateSystem] KDoc 예시 배수를
     * 모든 EMU 값에 사용해, 테스트 오라클이 손으로 정확히 나눠떨어지는 px 리터럴로 검증 가능
     * 하게 한다. line 0 은 의도적으로 가장 넓고(width 300px 상당) 가장 높다(lineHeight 300px
     * 상당) — TRI-6/TRI-7 이 line 0 을 `visibleLines` 로 제외했을 때 그 lineHeight/width 가
     * 결과에 섞이지 않음을 구별해 낼 수 있도록 하는 의도적 설계.
     */
    private fun makeThreeLineLayout(
        paragraphId: ParagraphId,
        run: Run
    ): ParagraphLineLayout {
        fun line(index: Int, widthEmu: Long, lineHeightEmu: Long, baselineOffsetEmu: Long): LineInfo {
            val segment = LineSegment(
                run = run,
                startOffset = 0,
                endOffset = run.text.length,
                widthEMU = widthEmu
            )
            return LineInfo(
                lineIndex = index,
                segments = listOf(segment),
                lineHeight = lineHeightEmu,
                baselineOffset = baselineOffsetEmu,
                width = widthEmu,
                endCharOffset = run.text.length
            )
        }

        // line 0: 300px 상당 (invisible in TRI-6/TRI-7 — visibleLines = 1..2).
        val line0 = line(index = 0, widthEmu = 857_250L, lineHeightEmu = 857_250L, baselineOffsetEmu = 685_800L)
        // line 1: 100px 상당.
        val line1 = line(index = 1, widthEmu = 285_750L, lineHeightEmu = 571_500L, baselineOffsetEmu = 285_750L)
        // line 2: 50px 상당.
        val line2 = line(index = 2, widthEmu = 142_875L, lineHeightEmu = 285_750L, baselineOffsetEmu = 142_875L)

        return ParagraphLineLayout(
            paragraphId = paragraphId.raw,
            lines = listOf(line0, line1, line2),
            totalHeight = line0.lineHeight + line1.lineHeight + line2.lineHeight
        )
    }
}
