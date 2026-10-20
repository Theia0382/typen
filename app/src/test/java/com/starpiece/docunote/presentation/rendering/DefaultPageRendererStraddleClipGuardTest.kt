package com.starpiece.docunote.presentation.rendering

import android.graphics.Canvas
import com.google.common.truth.Truth.assertThat
import com.starpiece.docunote.BaseTest
import com.starpiece.docunote.domain.document.model.Document
import com.starpiece.docunote.domain.document.model.DocumentId
import com.starpiece.docunote.domain.document.model.EphemeralPage
import com.starpiece.docunote.domain.document.model.FlowRange
import com.starpiece.docunote.domain.document.model.Page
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
import com.starpiece.docunote.domain.layout.model.PageTextSlice
import com.starpiece.docunote.domain.layout.model.ParagraphLineLayout
import com.starpiece.docunote.domain.layout.model.ParagraphSliceEntry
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
import com.starpiece.docunote.TestBodies

/**
 * [DefaultPageRenderer] 의 걸침 문단(페이지 경계에 걸친 paragraph) 이중 렌더 방지 가드.
 *
 * # 검증 매트릭스 (P-G1 ~ P-G3)
 *
 * | ID | 시나리오 | 검증 |
 * |:-:|---|---|
 * | **P-G1** | regime 2 (문단 경계 정렬 오버플로) — PermanentPage 에 fit 문단 1 + over-fit 문단 1 | over-fit 문단은 [TextRenderer.renderParagraph] 미호출, 총 호출 수 1 |
 * | **P-G2** | regime 1 (문단 내부 걸침) — EphemeralPage 가 2-line 걸침 문단 + 후속 문단을 표시 | 후속 문단 호출의 `paragraphTopPageLocal.y` |
 * | **P-G3** | 같은 걸침 문단이 부모·자식 양쪽에 등장 — 부모는 line 0 만, 자식은 line 1 만 | 양쪽 호출의 `visibleLines` 리터럴 + 자식 첫 호출 Y = contentArea.top |
 *
 * [DefaultPageRenderer] 는 `LayoutEngine.computePageTextSlice` 가 반환하는 페이지 표시
 * 슬라이스([PageTextSlice])의 `entries` 를 그대로 순회해 [TextRenderer.renderParagraph] 를
 * 호출한다 — [visibleLines]/`topYInContent` 는 slice 가 결정하고 렌더러는 재계산하지 않는다.
 * 본 파일은 그 소비가 걸침 시나리오(regime 1/2)에서 이중 렌더·오프셋 없이 정확함을 봉인한다.
 *
 * # 격리 / 검증 전략
 *
 * [DefaultPageRendererTest] 와 동형의 harness(mockk relaxed 5 sub-renderer + LayoutEngine,
 * registry 기반 `getLineLayout`/`computePageTextSlice` stub)를 이 파일에 독립적으로
 * 재구성한다 — 다줄 stub(P-G2)이 `DefaultPageRendererTest.stubLineLayout` (1-line,
 * `segments = emptyList()`) 로 표현 불가능해 별도 헬퍼([stubTwoLineLayout])가 필요하기
 * 때문이다. slice entry 는 각 테스트가 직접 리터럴로 조립한다 (누적 산식 재구현 금지).
 *
 * @see DefaultPageRenderer
 * @see DefaultPageRendererTest
 */
@RunWith(RobolectricTestRunner::class)
@Config(manifest = Config.NONE)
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

    /** page.id.raw -> PageTextSlice registry — [DefaultPageRendererTest.sliceRegistry] 와 동형 우회. */
    private val sliceRegistry = mutableMapOf<String, PageTextSlice>()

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

        sliceRegistry.clear()
        every { layoutEngine.computePageTextSlice(any(), any()) } answers {
            val invokedPageIdRaw = secondArg<String>()
            sliceRegistry[invokedPageIdRaw]
        }
    }

    /** [page] 의 [PageTextSlice] 를 [sliceRegistry] 에 손으로 등록한다 ([owner] = 문단 원본 소유 PermanentPage). */
    private fun stubSlice(page: Page, owner: PermanentPage, entries: List<ParagraphSliceEntry>) {
        sliceRegistry[page.id.raw] = PageTextSlice(
            pageId = page.id,
            ownerPermanentPageId = owner.id,
            entries = entries
        )
    }

    /**
     * P-G1 — regime 2(문단 경계 정렬 오버플로): fit 문단(문단 전체가 정확히 contentArea 높이를
     * 채움) 뒤에 over-fit 문단(그 위치에서 시작하면 한 줄도 못 들어감)이 이어지는 PermanentPage.
     *
     * [DefaultPageRenderer] 는 slice 의 `entries` 만 순회하므로, over-fit 문단이 slice 에
     * 실리지 않으면 [TextRenderer.renderParagraph] 가 그 문단에 대해 호출되지 않는다 — fit
     * 문단만 정확히 1 회 그려진다.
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
        // slice: fit 문단 1개만 포함 — over-fit 문단은 도메인 fit 이 아예 entries 에 싣지 않는다.
        stubSlice(
            page,
            page,
            listOf(ParagraphSliceEntry(0, fitParaId, 0..0, topYInContent = 0L, partialHeight = contentArea.height))
        )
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
     * [DefaultPageRenderer] 는 slice entry 의 `topYInContent` 를 그대로 소비하므로, 자식의
     * 걸침 문단은 line1 만(`visibleLines = 1..1`) 그려지고 후속 문단의 page-local Y 는
     * `contentArea.top + 걸침 문단 line1 높이` 로 정확히 배치된다(한 줄 초과 하향 오프셋 없음).
     */
    @Test
    fun `P-G2 ephemeralPage straddling child places the subsequent paragraph exactly one line below contentArea top`() {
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
        // slice: 자식은 걸침 문단의 line1 만(visibleLines=1..1, topY=0) + 후속 문단 line0
        // (topY=360,000 — 걸침 문단 line1 의 높이) 을 표시한다.
        stubSlice(
            ephemeralPage,
            parentPage,
            listOf(
                ParagraphSliceEntry(0, straddleParaId, 1..1, topYInContent = 0L, partialHeight = 360_000L),
                ParagraphSliceEntry(1, nextParaId, 0..0, topYInContent = 360_000L, partialHeight = 200_000L)
            )
        )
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

    /**
     * P-G3 — 같은 걸침 문단(2-line stub, 각 줄 360,000 EMU)이 부모에는 line 0 만, 자식에는
     * line 1 만 표시되는 slice 를 각각 렌더해 `visibleLines` 가 그대로 pass-through 됨을
     * 리터럴로 봉인한다 — 부모는 `0..0`, 자식은 `1..1`, 자식의 첫 호출 Y 는
     * `contentArea.top` (한 줄 하향 오프셋 없음).
     */
    @Test
    fun `P-G3 straddling paragraph carries visibleLines 0-0 on the parent and 1-1 on the child, child first Y at contentArea top`() {
        val canvas = mockk<Canvas>(relaxed = true)
        val straddleParaId = ParagraphId.generate()
        val straddlePara = makeParagraph(straddleParaId, "0123456789")
        val ephemeralPageId = PageId.generate()
        val parentPage = PermanentPage(
            id = PageId.generate(),
            pageSettings = PageSettings.DEFAULT,
            overlays = emptyList(),
            flow = TextFlow(paragraphs = listOf(straddlePara)),
            ephemeralPageIds = listOf(ephemeralPageId)
        )
        val ephemeralPage = EphemeralPage(
            id = ephemeralPageId,
            pageSettings = PageSettings.DEFAULT,
            overlays = emptyList(),
            flowRange = FlowRange(startParaIndex = 0, startCharInPara = 5, endParaIndex = 1, endCharInPara = 0)
        )
        val document = Document(DocumentId.generate(), listOf(parentPage, ephemeralPage), null)
        stubTwoLineLayout(straddlePara, lineHeight = 360_000L)
        stubSlice(
            parentPage,
            parentPage,
            listOf(ParagraphSliceEntry(0, straddleParaId, 0..0, topYInContent = 0L, partialHeight = 360_000L))
        )
        stubSlice(
            ephemeralPage,
            parentPage,
            listOf(ParagraphSliceEntry(0, straddleParaId, 1..1, topYInContent = 0L, partialHeight = 360_000L))
        )
        val mediaContext = makeMediaContext()

        pageRenderer.render(canvas, document, parentPage, mediaContext)
        val parentVisibleLines = mutableListOf<IntRange>()
        verify(exactly = 1) {
            textRenderer.renderParagraph(canvas, any(), any(), capture(parentVisibleLines), any(), mediaContext)
        }
        assertThat(parentVisibleLines).containsExactly(0..0)

        pageRenderer.render(canvas, document, ephemeralPage, mediaContext)
        val childVisibleLines = mutableListOf<IntRange>()
        val childTopY = mutableListOf<PointEMU>()
        verify(exactly = 2) {
            textRenderer.renderParagraph(
                canvas, any(), any(), capture(childVisibleLines), capture(childTopY), mediaContext
            )
        }
        // 앞 verify(1회) 호출까지 누적 매칭되므로 마지막(자식) 호출이 리스트의 두 번째 원소.
        assertThat(childVisibleLines[1]).isEqualTo(1..1)
        assertThat(childTopY[1].y).isEqualTo(contentArea.top)
    }

    // ==================== Test fixtures ====================

    private fun makeMediaContext(
        dpi: Float = 320f
    ): RenderMediaContext = RenderMediaContext(
        target = RenderTarget.Screen,
        dpi = dpi,
        dirtyRect = null,
        reservedColor = ColorSpaceHint.SRGB,
        bodies = TestBodies.store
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
     *
     * `segments = emptyList()` 이므로 [ParagraphLineLayout.findLineIndexForOffset] 은
     * `segments.sumOf { endOffset - startOffset }` 누적이 항상 0 이라 어떤 offset 에도
     * 마지막 line 으로 퇴화한다(단일 line 이므로 자명하게 `0..0`) — [visibleLines] 가
     * 자명하게 단일 line 인 문단에만 쓴다. 걸침(2-line) 문단은 [stubTwoLineLayout] 을 쓴다.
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
