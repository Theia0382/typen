package com.starpiece.docunote.presentation.rendering

import android.graphics.Canvas
import com.google.common.truth.Truth.assertThat
import com.starpiece.docunote.BaseTest
import com.starpiece.docunote.domain.document.model.Document
import com.starpiece.docunote.domain.document.model.DocumentId
import com.starpiece.docunote.domain.document.model.EphemeralPage
import com.starpiece.docunote.domain.document.model.FlowRange
import com.starpiece.docunote.domain.document.model.PageId
import com.starpiece.docunote.domain.document.model.PageSettings
import com.starpiece.docunote.domain.document.model.Paragraph
import com.starpiece.docunote.domain.document.model.ParagraphFormat
import com.starpiece.docunote.domain.document.model.ParagraphId
import com.starpiece.docunote.domain.document.model.PermanentPage
import com.starpiece.docunote.domain.document.model.Run
import com.starpiece.docunote.domain.document.model.RunId
import com.starpiece.docunote.domain.document.model.TextFlow
import com.starpiece.docunote.domain.document.model.TextFormat
import com.starpiece.docunote.domain.layout.LayoutEngine
import com.starpiece.docunote.domain.layout.model.LineInfo
import com.starpiece.docunote.domain.layout.model.LineSegment
import com.starpiece.docunote.domain.layout.model.ParagraphLineLayout
import com.starpiece.docunote.domain.layout.model.PointEMU
import com.starpiece.docunote.domain.layout.model.RectEMU
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * [DefaultPageRenderer] 의 걸침 문단(페이지 경계에 걸친 paragraph) 이중 렌더 pre-fix RED 가드.
 *
 * # 검증 매트릭스 (P-G1 · P-G2)
 *
 * | ID | 시나리오 | 검증 |
 * |:-:|---|---|
 * | **P-G1** | regime 2 (문단 경계 정렬 오버플로) — PermanentPage 에 fit 문단 1 + over-fit 문단 1 | over-fit 문단은 [TextRenderer.renderParagraph] 미호출, 총 호출 수 1 |
 * | **P-G2** | regime 1 (문단 내부 걸침) — EphemeralPage 가 2-line 걸침 문단 + 후속 문단을 표시 | 후속 문단 호출의 `paragraphTopPageLocal.y` |
 *
 * 두 시나리오 모두 현재 [DefaultPageRenderer] 가 페이지 표시 슬라이스를 소비하지 않고
 * `renderParagraph` 호출마다 `visibleLines = 0..lineLayout.lines.lastIndex` (전체 line)
 * 를 pass-through 로 넘겨 paragraph 전체를 무조건 렌더하는 데서 오는 결함을 리터럴로
 * 봉인한다. 오라클 GREEN 전환은 Stage 5(`DefaultPageRenderer` 슬라이스 소비 전환) 소관이며,
 * 본 파일은 그 전제인 pre-fix RED 실측만 담당한다.
 *
 * # 격리 / 검증 전략
 *
 * [DefaultPageRendererTest] 와 동형의 harness(mockk relaxed 5 sub-renderer + LayoutEngine,
 * registry 기반 `getLineLayout` stub)를 이 파일에 독립적으로 재구성한다 — 다줄 stub(P-G2)이
 * `DefaultPageRendererTest.stubLineLayout` (1-line, `segments = emptyList()`) 로 표현 불가능해
 * 별도 헬퍼([stubTwoLineLayout])가 필요하기 때문이다.
 *
 * @see DefaultPageRenderer
 * @see DefaultPageRendererTest
 */
@RunWith(RobolectricTestRunner::class)
@Config(manifest = Config.NONE, sdk = [33])
class DefaultPageRendererStraddleClipGuardTest : BaseTest() {

    private lateinit var layoutEngine: LayoutEngine
    private lateinit var textRenderer: TextRenderer
    private lateinit var strokeRenderer: StrokeRenderer
    private lateinit var shapeRenderer: ShapeRenderer
    private lateinit var imageRenderer: ImageRenderer
    private lateinit var backgroundRenderer: BackgroundRenderer
    private lateinit var pageRenderer: DefaultPageRenderer

    /** paragraphId.raw -> ParagraphLineLayout registry — [DefaultPageRendererTest] 와 동형 우회. */
    private val lineLayoutRegistry = mutableMapOf<String, ParagraphLineLayout>()

    /** A4 PageSettings 기본 contentArea (margins 적용 후) — [DefaultPageRendererTest] 리터럴 재사용. */
    private val contentArea = RectEMU(
        left = 1_440_000,
        top = 1_440_000,
        right = 7_560_000 - 1_440_000,
        bottom = 10_692_000 - 1_440_000
    )

    @Before
    fun setUp() {
        layoutEngine = mockk(relaxed = true)
        textRenderer = mockk(relaxed = true)
        strokeRenderer = mockk(relaxed = true)
        shapeRenderer = mockk(relaxed = true)
        imageRenderer = mockk(relaxed = true)
        backgroundRenderer = mockk(relaxed = true)
        pageRenderer = DefaultPageRenderer(
            layoutEngine = layoutEngine,
            textRenderer = textRenderer,
            strokeRenderer = strokeRenderer,
            shapeRenderer = shapeRenderer,
            imageRenderer = imageRenderer,
            backgroundRenderer = backgroundRenderer
        )

        every { layoutEngine.computeContentArea(any()) } returns contentArea

        lineLayoutRegistry.clear()
        every { layoutEngine.getLineLayout(any(), any(), any()) } answers {
            val invokedParagraphIdRaw = secondArg<String>()
            lineLayoutRegistry[invokedParagraphIdRaw]
        }
    }

    /**
     * P-G1 — regime 2(문단 경계 정렬 오버플로): fit 문단(문단 전체가 정확히 contentArea 높이를
     * 채움) 뒤에 over-fit 문단(그 위치에서 시작하면 한 줄도 못 들어감)이 이어지는 PermanentPage.
     *
     * 현재 [DefaultPageRenderer.renderTextFlow] 는 fit 여부를 조회하지 않고
     * [PermanentPage.flow] 의 모든 paragraph 를 무조건 렌더하므로, over-fit 문단도
     * [TextRenderer.renderParagraph] 가 호출된다 — 걸침 문단이 자식 페이지에서도 다시
     * 그려지는 이중 렌더의 부모측 원인이다.
     *
     * pre-fix RED: 총 호출 수 2(리터럴 기대 1과 불일치) + over-fit 문단 호출 수 1(기대 0 과 불일치).
     */
    @Test
    fun `P-G1 permanentPage boundary-aligned overflow excludes over-fit paragraph from renderParagraph`() {
        val canvas = mockk<Canvas>(relaxed = true)
        val fitParaId = ParagraphId.generate()
        val overFitParaId = ParagraphId.generate()
        val page = PermanentPage(
            id = PageId.generate(),
            pageSettings = PageSettings.DEFAULT,
            overlays = emptyList(),
            flow = TextFlow(
                paragraphs = listOf(
                    makeParagraph(fitParaId, "fit"),
                    makeParagraph(overFitParaId, "overfit")
                )
            )
        )
        val document = Document(DocumentId.generate(), listOf(page), null)
        // fit 문단 — contentArea 높이를 정확히 채워 그 다음 문단은 한 줄도 못 들어가게 한다.
        stubSingleLineLayout(fitParaId, totalHeight = contentArea.height)
        stubSingleLineLayout(overFitParaId, totalHeight = 360_000L)
        val mediaContext = makeMediaContext()

        pageRenderer.render(canvas, document, page, mediaContext)

        // over-fit 문단은 렌더 호출에서 완전히 제외돼야 한다 (regime 2 — 부모는 fit 까지만 그린다)
        verify(exactly = 0) {
            textRenderer.renderParagraph(
                canvas,
                match<Paragraph> { it.id == overFitParaId },
                any(),
                any(),
                any(),
                mediaContext
            )
        }
        // 총 호출 수 리터럴 — fit 문단 1개만 렌더돼야 한다
        verify(exactly = 1) {
            textRenderer.renderParagraph(canvas, any(), any(), any(), any(), mediaContext)
        }
    }

    /**
     * P-G2 — regime 1(문단 내부 걸침): 걸침 문단(2-line stub, 각 줄 360,000 EMU)이 부모의
     * line 0 을 이미 소비한 뒤 자식 EphemeralPage 의 `flowRange.startCharInPara`(=5, > 0) 로
     * 이어지고, 뒤이어 후속 문단이 표시된다.
     *
     * 현재 [DefaultPageRenderer.sliceViewportParagraphs] 는 paragraph 단위로만 슬라이싱해
     * `startCharInPara` 를 참조하지 않으므로, 걸침 문단 전체(2 line, totalHeight 720,000)가
     * 자식에도 다시 그려진다. 그 결과 후속 문단의 page-local Y 가 한 줄(360,000) 만큼 더
     * 하향 오프셋된다.
     *
     * pre-fix RED: 후속 문단 `paragraphTopPageLocal.y == 2_160_000`
     * (`= contentArea.top 1,440,000 + totalHeight 720,000`, 리터럴 기대 1,800,000 과 불일치).
     */
    @Test
    fun `P-G2 ephemeralPage straddling child renders the subsequent paragraph one line too low`() {
        val canvas = mockk<Canvas>(relaxed = true)
        val ephemeralPageId = PageId.generate()
        val straddleParaId = ParagraphId.generate()
        val nextParaId = ParagraphId.generate()
        val straddlePara = makeParagraph(straddleParaId, "0123456789")
        val nextPara = makeParagraph(nextParaId, "next")
        val parentPage = PermanentPage(
            id = PageId.generate(),
            pageSettings = PageSettings.DEFAULT,
            overlays = emptyList(),
            flow = TextFlow(paragraphs = listOf(straddlePara, nextPara)),
            ephemeralPageIds = listOf(ephemeralPageId)
        )
        val ephemeralPage = EphemeralPage(
            id = ephemeralPageId,
            pageSettings = PageSettings.DEFAULT,
            overlays = emptyList(),
            // regime 1 — 걸침 문단은 charOffset 5 부터 자식에 표시된다(부모가 이미 line 0 을
            // 그렸다). endCharInPara=0 → 문단 경계에서 자연 종료(후속 문단까지 포함).
            flowRange = FlowRange(
                startParaIndex = 0,
                startCharInPara = 5,
                endParaIndex = 2,
                endCharInPara = 0
            )
        )
        val document = Document(DocumentId.generate(), listOf(parentPage, ephemeralPage), null)
        stubTwoLineLayout(straddlePara, lineHeight = 360_000L)
        stubSingleLineLayout(nextParaId, totalHeight = 200_000L)
        val mediaContext = makeMediaContext()

        pageRenderer.render(canvas, document, ephemeralPage, mediaContext)

        val pointSlots = mutableListOf<PointEMU>()
        verify(exactly = 1) {
            textRenderer.renderParagraph(
                canvas = canvas,
                paragraph = match<Paragraph> { it.id == nextParaId },
                lineLayout = any(),
                visibleLines = any(),
                paragraphTopPageLocal = capture(pointSlots),
                mediaContext = mediaContext
            )
        }
        assertThat(pointSlots).hasSize(1)
        assertThat(pointSlots[0].y).isEqualTo(1_800_000L)
    }

    // ==================== Test fixtures ====================

    private fun makeMediaContext(
        dpi: Float = 320f
    ): RenderMediaContext = RenderMediaContext(
        target = RenderTarget.Screen,
        dpi = dpi,
        dirtyRect = null,
        reservedColor = ColorSpaceHint.SRGB
    )

    private fun makeParagraph(
        id: ParagraphId,
        text: String,
        format: ParagraphFormat = ParagraphFormat()
    ): Paragraph = Paragraph(
        id = id,
        format = format,
        runs = listOf(Run(id = RunId.generate(), text = text, format = TextFormat()))
    )

    /**
     * [LayoutEngine.getLineLayout] 의 반환을 stub — 1 line 단순 모킹
     * ([DefaultPageRendererTest.stubLineLayout] 과 동형).
     */
    private fun stubSingleLineLayout(paragraphId: ParagraphId, totalHeight: Long) {
        val singleLine = LineInfo(
            lineIndex = 0,
            segments = emptyList(),
            lineHeight = totalHeight,
            baselineOffset = (totalHeight * 0.8).toLong(),
            width = 0L,
            endCharOffset = 0
        )
        lineLayoutRegistry[paragraphId.raw] = ParagraphLineLayout(
            paragraphId = paragraphId.raw,
            lines = listOf(singleLine),
            totalHeight = totalHeight
        )
    }

    /**
     * P-G2 다줄 스텁 계약 — `lines = [lineHeight × 2]`, `totalHeight = lineHeight * 2`,
     * 각 line 의 `endCharOffset` 을 명시하고 `segments` 도 그 char 수와 정합시킨다.
     *
     * [ParagraphLineLayout.findLineIndexForOffset] 은 `segments.sumOf { endOffset - startOffset }`
     * 누적으로 line 을 찾는다 — segments 가 비어 있으면 (기존 [DefaultPageRendererTest]의
     * 1-line stub 처럼) 항상 마지막 line 으로 퇴화해, 걸침 fixture 에서 절단이 무증상
     * false-green 이 된다. 본 헬퍼는 [paragraph] 의 실제 run 텍스트를 정확히 반으로 나눠 두
     * segment 에 배분한다.
     */
    private fun stubTwoLineLayout(paragraph: Paragraph, lineHeight: Long) {
        val run = paragraph.runs.first()
        val text = run.text
        val half = (text.length / 2).coerceAtLeast(1)
        val line0 = LineInfo(
            lineIndex = 0,
            segments = listOf(
                LineSegment(run = run, startOffset = 0, endOffset = half, widthEMU = half * 1_000L)
            ),
            lineHeight = lineHeight,
            baselineOffset = (lineHeight * 0.8).toLong(),
            width = half * 1_000L,
            endCharOffset = half
        )
        val line1 = LineInfo(
            lineIndex = 1,
            segments = listOf(
                LineSegment(
                    run = run,
                    startOffset = half,
                    endOffset = text.length,
                    widthEMU = (text.length - half) * 1_000L
                )
            ),
            lineHeight = lineHeight,
            baselineOffset = (lineHeight * 0.8).toLong(),
            width = (text.length - half) * 1_000L,
            endCharOffset = text.length
        )
        lineLayoutRegistry[paragraph.id.raw] = ParagraphLineLayout(
            paragraphId = paragraph.id.raw,
            lines = listOf(line0, line1),
            totalHeight = lineHeight * 2
        )
    }
}
