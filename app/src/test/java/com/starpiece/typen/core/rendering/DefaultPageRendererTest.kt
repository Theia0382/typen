package com.starpiece.typen.core.rendering

import com.starpiece.typen.document.Emu
import android.graphics.Canvas
import android.graphics.Path
import android.graphics.Rect
import android.graphics.RectF
import com.google.common.truth.Truth.assertThat
import com.starpiece.typen.document.model.Document
import com.starpiece.typen.document.DocumentId
import com.starpiece.typen.document.ElementId
import com.starpiece.typen.document.model.EphemeralPage
import com.starpiece.typen.document.model.FlowRange
import com.starpiece.typen.document.model.ImageElement
import com.starpiece.typen.document.model.Page
import com.starpiece.typen.document.model.PageElement
import com.starpiece.typen.document.PageId
import com.starpiece.typen.document.PageMargins
import com.starpiece.typen.document.PageSettings
import com.starpiece.typen.document.PageSize
import com.starpiece.typen.document.model.Paragraph
import com.starpiece.typen.document.ParagraphFormat
import com.starpiece.typen.document.ParagraphId
import com.starpiece.typen.document.model.PermanentPage
import com.starpiece.typen.document.model.Run
import com.starpiece.typen.document.RunId
import com.starpiece.typen.document.model.ShapeElement
import com.starpiece.typen.document.model.StrokeElement
import com.starpiece.typen.document.model.TextFlow
import com.starpiece.typen.document.TextFormat
import com.starpiece.typen.document.PenType
import com.starpiece.typen.document.StrokePoint
import com.starpiece.typen.document.LayoutEngine
import com.starpiece.typen.document.LineInfo
import com.starpiece.typen.document.PageTextSlice
import com.starpiece.typen.document.ParagraphLineLayout
import com.starpiece.typen.document.ParagraphSliceEntry
import com.starpiece.typen.core.testing.BaseTest
import com.starpiece.typen.document.ShapeGeometry
import com.starpiece.typen.document.ShapeStyle
import com.starpiece.typen.document.ShapeType
import com.starpiece.typen.document.PointEMU
import com.starpiece.typen.document.RectEMU
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import io.mockk.verifyOrder
import io.mockk.verifySequence
import org.junit.Assert.assertThrows
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import com.starpiece.typen.document.model.domain.testing.testMedia
import com.starpiece.typen.document.model.domain.testing.testStroke
import com.starpiece.typen.document.model.domain.testing.testImage
import com.starpiece.typen.document.model.domain.testing.TestBodies

/**
 * [DefaultPageRenderer] 단위 테스트.
 *
 * # 검증 매트릭스 (DPR-1 ~ DPR-13)
 *
 * | ID | 시나리오 | 검증 |
 * |:-:|---|---|
 * | **DPR-1** | 합성 순서 (Background → TextFlow → Overlays) 결정론 | mockk verifyOrder |
 * | **DPR-2** | 렌더러는 slice 의 entries 를 그대로 소비한다 (부모 fit 절단 자체는 도메인 D-S1/D-S3 전담) | TextRenderer 호출 수 |
 * | **DPR-3** | `paragraphTopPageLocal` 은 slice entry 의 `topYInContent` 를 그대로 반영한다 (재계산 없음) | 임의 리터럴 Y pass-through |
 * | **DPR-4** | EphemeralPage 는 slice entry 의 paraIndex 로 owner(부모) 문단을 찾아 그린다 | 렌더된 paragraph 정체성 |
 * | **DPR-4b** | 여러 slice entry(서로 다른 visibleLines 포함) 를 순서대로 소비한다 | paragraph·visibleLines pass-through 순서 |
 * | **DPR-5** | 슬라이스 질의 null(orphan/미발견) → RenderingException throw, canvas 무변형 | 예외 메시지 + save/restore 0회 |
 * | **DPR-5b** | 텍스트 블록 안 sub-renderer 예외 → `withClip` finally 가 save/restore 균형 보장 | save/restore 각 1회 |
 * | **DPR-6** | overlays zOrder ascending 정렬 | StrokeRenderer / ShapeRenderer 호출 순서 |
 * | **DPR-7** | overlays 같은 zOrder 안정 tiebreaker (list 순서) | sortedBy stable sort |
 * | **DPR-8** | StrokeElement / ShapeElement / ImageElement 분배 정합 | 5 sub-renderer 분배 |
 * | **DPR-9** | dirtyRect culling — entry 미교차 skip (entry 별 Y 가 이미 절대값이라 누적 부기 불요) | TextRenderer 호출 수 |
 * | **DPR-10** | dirtyRect culling — overlay 미교차 skip | StrokeRenderer 호출 수 |
 * | **DPR-11** | Background fallback 호출 (Plain — UDQ-2) | BackgroundRenderer.render 호출 |
 * | **DPR-12** | LineLayout cache miss → entry skip (호출자 책임 정책) | TextRenderer 호출 0 |
 * | **DPR-13** | 합성 순서(`inCompositionOrder`) 가 겹침 층 교차(도형·이미지 층 < 손글씨 층)로 그려진다 | 3 sub-renderer 교차 verifyOrder |
 *
 * # 격리 / 검증 전략
 *
 * - 5 sub-renderer + LayoutEngine 모두 mockk relaxed mock — 각 호출 인자 / 호출 수 검증.
 * - LayoutEngine.computeContentArea / getLineLayout / computePageTextSlice 는 registry 기반
 *   stub return ([stubLineLayout] / [stubSlice]) — Renderer 의 위임 책임만 검증 (slice 산출
 *   자체의 정직성은 `document/layout` 의 `LayoutEngineImplPageTextSliceTest` 별도 영역).
 * - [Document] / [Page] / [PageElement] 는 실제 도메인 인스턴스 — sealed 분기 자연 정합.
 *
 * @see DefaultPageRenderer
 * @see PageRenderer
 */
@RunWith(RobolectricTestRunner::class)
@Config(manifest = Config.NONE)
class DefaultPageRendererTest : BaseTest() {

    private lateinit var layoutEngine: LayoutEngine
    private lateinit var textRenderer: TextRenderer
    private lateinit var strokeRenderer: StrokeRenderer
    private lateinit var shapeRenderer: ShapeRenderer
    private lateinit var imageRenderer: ImageRenderer
    private lateinit var backgroundRenderer: BackgroundRenderer
    private lateinit var pageRenderer: DefaultPageRenderer

    /**
     * paragraphId.raw -> ParagraphLineLayout 매핑 registry.
     *
     * # MockK + inline value class 우회
     *
     * MockK 5.x 가 `@JvmInline value class ParagraphId(raw: String)` 의 invocation argument
     * 를 unboxed `String` 으로 capture 함. `eq(paragraphId)` matcher 가 boxed 비교를 시도하여
     * stub 매칭 실패 → mockk relaxed default 반환 (totalHeight=0) → main code 의 `accumulatedY`
     * 누적 실패.
     *
     * 표준 우회 — 단일 stub (`every { getLineLayout(any(), any(), any()) }`) + `answers` block
     * 에서 `secondArg<String>()` 으로 unboxed raw 직접 추출하여 registry lookup. `stubLineLayout`
     * 은 registry 에 lineLayout 을 등록할 뿐 매번 새 stub 을 등록하지 않으므로 마지막 stub
     * 우선 issue 가 없다.
     */
    private val lineLayoutRegistry = mutableMapOf<String, ParagraphLineLayout>()

    /**
     * page.id.raw -> [PageTextSlice] 매핑 registry — [lineLayoutRegistry] 와 동형의 MockK
     * 인라인 value class 우회. [stubSlice] 로 등록하며, 등록되지 않은 page 는 [setUp] 의 단일
     * stub 이 `null` 을 반환해 [DefaultPageRenderer] 의 `computePageTextSlice` null 경로
     * (page 미발견 / orphan EphemeralPage → [RenderingException]) 를 자연 시뮬레이션한다.
     */
    private val sliceRegistry = mutableMapOf<String, PageTextSlice>()

    /** A4 PageSettings 기본 contentArea (margins 적용 후). */
    private val contentArea = RectEMU(
        left = Emu(1_440_000),
        top = Emu(1_440_000),
        right = Emu((7_560_000 - 1_440_000).toLong()),
        bottom = Emu((10_692_000 - 1_440_000).toLong())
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

        // computeContentArea 기본 stub — A4 contentArea 반환
        every { layoutEngine.computeContentArea(any()) } returns contentArea

        // getLineLayout 의 registry-based stub.
        // MockK 의 inline value class 우회 (위 lineLayoutRegistry docstring 참조).
        lineLayoutRegistry.clear()
        every { layoutEngine.getLineLayout(any(), any(), any()) } answers {
            val invokedParagraphIdRaw = secondArg<String>()
            lineLayoutRegistry[invokedParagraphIdRaw]
        }

        // computePageTextSlice 의 registry-based stub (위 sliceRegistry docstring 참조).
        // 미등록 page 는 null 반환 — page 미발견 / orphan EphemeralPage 자연 시뮬레이션.
        sliceRegistry.clear()
        every { layoutEngine.computePageTextSlice(any(), any()) } answers {
            val invokedPageIdRaw = secondArg<String>()
            sliceRegistry[invokedPageIdRaw]
        }
    }

    /**
     * [page] 의 [PageTextSlice] 를 [sliceRegistry] 에 손으로 등록한다. [owner] 는 문단
     * 원본을 소유한 PermanentPage — [page] 가 PermanentPage 면 자기 자신을 전달한다.
     * [entries] 는 호출부가 직접 리터럴로 구성한다 (누적 산식 재구현 금지 — R4 규율).
     */
    private fun stubSlice(page: Page, owner: PermanentPage, entries: List<ParagraphSliceEntry>) {
        sliceRegistry[page.id.raw] = PageTextSlice(
            pageId = page.id,
            ownerPermanentPageId = owner.id,
            entries = entries
        )
    }

    /** [ParagraphSliceEntry] 리터럴 조립 축약 — 각 호출부가 값을 직접 명시한다. */
    private fun entry(
        paraIndex: Int,
        paragraphId: ParagraphId,
        visibleLines: IntRange,
        topYInContent: Long,
        partialHeight: Long
    ): ParagraphSliceEntry = ParagraphSliceEntry(
        paraIndex = paraIndex,
        paragraphId = paragraphId,
        visibleLines = visibleLines,
        topYInContent = Emu(topYInContent),
        partialHeight = Emu(partialHeight)
    )

    /**
     * DPR-1: 합성 순서 — Background → TextFlow (textRenderer) → Overlays (strokeRenderer).
     *
     * 본 테스트는 PermanentPage 1 paragraph + 1 stroke overlay 로 3 단계 합성 순서를
     * mockk [verifyOrder] 로 검증한다.
     */
    @Test
    fun dpr1_compositeOrder_backgroundFirst_thenTextFlow_thenOverlays() {
        val canvas = mockk<Canvas>(relaxed = true)
        val paragraphId = ParagraphId.generate()
        val strokeElement = makeStrokeElement(id = "stroke-1", zOrder = 0)
        val page = PermanentPage(
            id = PageId.generate(),
            pageSettings = PageSettings.DEFAULT,
            overlays = listOf(strokeElement),
            flow = TextFlow(paragraphs = listOf(makeParagraph(paragraphId, "hello")))
        )
        val document = Document(DocumentId.generate(), listOf(page), null)
        stubLineLayout(paragraphId, totalHeight = 360_000)
        stubSlice(page, page, listOf(entry(0, paragraphId, 0..0, topYInContent = 0L, partialHeight = 360_000L)))
        val mediaContext = makeMediaContext()

        pageRenderer.render(canvas, document, page, mediaContext)

        verifyOrder {
            backgroundRenderer.render(canvas, page.pageSettings, mediaContext)
            textRenderer.renderParagraph(canvas, any(), any(), any(), any(), mediaContext)
            strokeRenderer.render(canvas, strokeElement, mediaContext)
        }
    }

    /**
     * DPR-2: [DefaultPageRenderer] 는 slice 의 `entries` 를 그대로 순회해 [TextRenderer]
     * 를 호출한다 — 3 entry 를 준 slice → 3 회 호출. 부모 fit 절단 자체의 정직성(어느
     * 문단까지 fit 하는가)은 `document/layout` 의 `LayoutEngineImplPageTextSliceTest` 의 D-S1/D-S3 가
     * 전담한다 (본 테스트는 렌더러의 slice 준수만 검증).
     */
    @Test
    fun dpr2_permanentPage_rendersExactlySliceEntries() {
        val canvas = mockk<Canvas>(relaxed = true)
        val paragraphIds = List(3) { ParagraphId.generate() }
        val paragraphs = paragraphIds.map { makeParagraph(it, "para") }
        val page = PermanentPage(
            id = PageId.generate(),
            pageSettings = PageSettings.DEFAULT,
            overlays = emptyList(),
            flow = TextFlow(paragraphs = paragraphs)
        )
        val document = Document(DocumentId.generate(), listOf(page), null)
        paragraphIds.forEach { stubLineLayout(it, totalHeight = 360_000) }
        stubSlice(
            page,
            page,
            paragraphIds.mapIndexed { i, id -> entry(i, id, 0..0, topYInContent = i * 360_000L, partialHeight = 360_000L) }
        )
        val mediaContext = makeMediaContext()

        pageRenderer.render(canvas, document, page, mediaContext)

        verify(exactly = 3) {
            textRenderer.renderParagraph(canvas, any(), any(), any(), any(), mediaContext)
        }
    }

    /**
     * DPR-3: [TextRenderer.renderParagraph] 의 `paragraphTopPageLocal` 은 slice entry 의
     * `topYInContent` 를 `contentArea.top` 에 더한 값을 **그대로** 전달한다 — 렌더러는 Y 를
     * 재계산하지 않는다. 두 entry 의 `topYInContent` 를 의도적으로 line-height 누적과 무관한
     * 임의 리터럴(0 / 777,777)로 둬, 렌더러가 lineLayout.totalHeight 를 스스로 누적하는
     * (구) 산식이 아니라 slice 가 준 값을 그대로 소비함을 입증한다. paragraph 누적 Y 산식
     * 자체의 정직성은 도메인 D-S6 이 전담한다.
     */
    @Test
    fun dpr3_paragraphTopPageLocal_reflectsSliceEntryTopY_verbatim() {
        val canvas = mockk<Canvas>(relaxed = true)
        val para0Id = ParagraphId.generate()
        val para1Id = ParagraphId.generate()
        val page = PermanentPage(
            id = PageId.generate(),
            pageSettings = PageSettings.DEFAULT,
            overlays = emptyList(),
            flow = TextFlow(
                paragraphs = listOf(
                    makeParagraph(para0Id, "p0"),
                    makeParagraph(para1Id, "p1")
                )
            )
        )
        val document = Document(DocumentId.generate(), listOf(page), null)
        stubLineLayout(para0Id, totalHeight = 360_000L)
        stubLineLayout(para1Id, totalHeight = 720_000L)
        val arbitraryTopY = 777_777L // line-height 누적(360,000)과 무관한 임의 리터럴
        stubSlice(
            page,
            page,
            listOf(
                entry(0, para0Id, 0..0, topYInContent = 0L, partialHeight = 360_000L),
                entry(1, para1Id, 0..0, topYInContent = arbitraryTopY, partialHeight = 720_000L)
            )
        )
        val mediaContext = makeMediaContext()

        pageRenderer.render(canvas, document, page, mediaContext)

        val pointSlots = mutableListOf<PointEMU>()
        verify(exactly = 2) {
            textRenderer.renderParagraph(
                canvas = canvas,
                paragraph = any(),
                lineLayout = any(),
                visibleLines = any(),
                paragraphTopPageLocal = capture(pointSlots),
                mediaContext = mediaContext
            )
        }
        assertThat(pointSlots).hasSize(2)
        assertThat(pointSlots[0]).isEqualTo(
            PointEMU(contentArea.left, contentArea.top)
        )
        assertThat(pointSlots[1]).isEqualTo(
            PointEMU(contentArea.left, contentArea.top + Emu(arbitraryTopY))
        )
    }

    /**
     * DPR-4: EphemeralPage 렌더는 slice.entries 의 `paraIndex` 로 owner(부모 PermanentPage)
     * 의 `flow.paragraphs` 에서 문단을 찾아 그린다 — [FlowRange] → slice 산출 자체의
     * 정직성(어느 paragraph 가 이 페이지에 표시되는가)은 `document/layout` 의 `LayoutEngineImplPageTextSliceTest`
     * 의 D-S2 가 전담한다. 본 테스트는 EphemeralPage 렌더가 자기 자신이 아닌 **owner** 의
     * 문단 목록에서 대상을 찾음을 검증한다 (owner 재해석 소비 계약).
     */
    @Test
    fun dpr4_ephemeralPage_rendersOwnerParagraphAtSliceEntryIndex() {
        val canvas = mockk<Canvas>(relaxed = true)
        val ephemeralPageId = PageId.generate()
        val paragraphIds = List(3) { ParagraphId.generate() }
        val parentParagraphs = paragraphIds.map { makeParagraph(it, "para") }
        val parentPage = PermanentPage(
            id = PageId.generate(),
            pageSettings = PageSettings.DEFAULT,
            overlays = emptyList(),
            flow = TextFlow(paragraphs = parentParagraphs),
            ephemeralPageIds = listOf(ephemeralPageId)
        )
        val ephemeralPage = EphemeralPage(
            id = ephemeralPageId,
            pageSettings = PageSettings.DEFAULT,
            overlays = emptyList(),
            flowRange = FlowRange(startParaIndex = 1, startCharInPara = 0, endParaIndex = 2, endCharInPara = 0)
        )
        val document = Document(DocumentId.generate(), listOf(parentPage, ephemeralPage), null)
        paragraphIds.forEach { stubLineLayout(it, totalHeight = 360_000) }
        // slice: owner(parentPage) 의 paraIndex=1 문단만 표시 (구 FlowRange[1,2) 와 동일 의도).
        stubSlice(
            ephemeralPage,
            parentPage,
            listOf(entry(1, paragraphIds[1], 0..0, topYInContent = 0L, partialHeight = 360_000L))
        )
        val mediaContext = makeMediaContext()

        pageRenderer.render(canvas, document, ephemeralPage, mediaContext)

        val rendered = mutableListOf<Paragraph>()
        verify(exactly = 1) {
            textRenderer.renderParagraph(canvas, capture(rendered), any(), any(), any(), mediaContext)
        }
        assertThat(rendered).containsExactly(parentParagraphs[1])
    }

    /**
     * DPR-4b: 여러 slice entry(서로 다른 `visibleLines` 포함) 를 순서대로 owner 문단과
     * 매칭해 렌더한다 — `endCharInPara > 0` 포함 규약 자체의 slice 산출 정직성은 도메인
     * D-S4 가 전담한다. 본 테스트는 다중 entry 의 순서·paragraph·visibleLines pass-through
     * 를 검증한다.
     */
    @Test
    fun dpr4b_ephemeralPage_rendersMultipleSliceEntriesInOrder() {
        val canvas = mockk<Canvas>(relaxed = true)
        val ephemeralPageId = PageId.generate()
        val paragraphIds = List(3) { ParagraphId.generate() }
        val parentParagraphs = paragraphIds.map { makeParagraph(it, "para") }
        val parentPage = PermanentPage(
            id = PageId.generate(),
            pageSettings = PageSettings.DEFAULT,
            overlays = emptyList(),
            flow = TextFlow(paragraphs = parentParagraphs),
            ephemeralPageIds = listOf(ephemeralPageId)
        )
        val ephemeralPage = EphemeralPage(
            id = ephemeralPageId,
            pageSettings = PageSettings.DEFAULT,
            overlays = emptyList(),
            flowRange = FlowRange(startParaIndex = 0, startCharInPara = 0, endParaIndex = 1, endCharInPara = 2)
        )
        val document = Document(DocumentId.generate(), listOf(parentPage, ephemeralPage), null)
        paragraphIds.forEach { stubLineLayout(it, totalHeight = 360_000) }
        // slice: paraIndex 0 은 온전히, paraIndex 1 은 걸침(visibleLines 좁음)으로 두 entry.
        stubSlice(
            ephemeralPage,
            parentPage,
            listOf(
                entry(0, paragraphIds[0], 0..0, topYInContent = 0L, partialHeight = 360_000L),
                entry(1, paragraphIds[1], 0..0, topYInContent = 360_000L, partialHeight = 180_000L)
            )
        )
        val mediaContext = makeMediaContext()

        pageRenderer.render(canvas, document, ephemeralPage, mediaContext)

        val renderedParagraphs = mutableListOf<Paragraph>()
        val renderedVisibleLines = mutableListOf<IntRange>()
        verify(exactly = 2) {
            textRenderer.renderParagraph(
                canvas, capture(renderedParagraphs), any(), capture(renderedVisibleLines), any(), mediaContext
            )
        }
        assertThat(renderedParagraphs).containsExactly(parentParagraphs[0], parentParagraphs[1]).inOrder()
        assertThat(renderedVisibleLines).containsExactly(0..0, 0..0).inOrder()
    }

    /**
     * DPR-5: orphan EphemeralPage (`computePageTextSlice` 가 null 반환) → [RenderingException]
     * throw. 본 테스트는 [sliceRegistry] 에 [orphanEphemeralPage] 를 등록하지 않는 방식으로
     * "슬라이스 질의 null" 을 직접 시뮬레이션한다 — `flowRange`→null 산출 자체의 도메인
     * 정직성(orphan lookup 실패)은 `LayoutEngineImplPageTextSliceTest` 의 D-S5a 가 전담한다.
     *
     * # save/restore 균형 (P8 → Stage 5 재규정)
     *
     * 슬라이스 질의·owner 재해석은 두 `withClip` 블록보다 **먼저** 실행되므로(§3.3), 이 경로의
     * throw 는 어떤 canvas 블록도 열기 전에 발생한다 — `canvas.save()`/`canvas.restore()` 는
     * **0 회**다 (216 당시의 "블록 안에서 열고 finally 로 닫는다" 계약과 달리, 이제는 애초에
     * canvas 상태를 건드리지 않고 실패한다).
     */
    @Test
    fun dpr5_ephemeralPage_orphan_throwsRenderingException() {
        val canvas = mockk<Canvas>(relaxed = true)
        val orphanEphemeralPage = EphemeralPage(
            id = PageId.generate(),
            pageSettings = PageSettings.DEFAULT,
            overlays = emptyList(),
            flowRange = FlowRange(0, 0, 1, 0)
        )
        // Document 에는 orphan 하나만 등록 — sliceRegistry 에도 등록하지 않아 슬라이스 질의가
        // 자연히 null 을 반환한다 (미등록 = registry miss, setUp 참조).
        val document = Document(
            id = DocumentId.generate(),
            pages = listOf(orphanEphemeralPage),
            metadata = null
        )
        val mediaContext = makeMediaContext()

        val exception = assertThrows(RenderingException::class.java) {
            pageRenderer.render(canvas, document, orphanEphemeralPage, mediaContext)
        }
        assertThat(exception.message).contains("No PageTextSlice")
        assertThat(exception.message).contains(orphanEphemeralPage.id.raw)

        verify(exactly = 0) { canvas.save() }
        verify(exactly = 0) { canvas.restore() }
    }

    /**
     * DPR-5b: 텍스트 블록 (`withClip` 첫 블록) 안에서 sub-renderer 가 예외를 던져도
     * `finally` 가 `canvas.save()`/`canvas.restore()` 균형을 보장한다 — [withClip] KDoc
     * 의 예외 안전성 계약 실증 (216 P8 계약의 이관처). [textRenderer.renderParagraph] 를
     * throw 하도록 stub 하여 in-block 예외를 구동한다.
     */
    @Test
    fun dpr5b_exceptionInsideTextBlock_stillBalancesSaveRestore() {
        val canvas = mockk<Canvas>(relaxed = true)
        val paragraphId = ParagraphId.generate()
        val page = PermanentPage(
            id = PageId.generate(),
            pageSettings = PageSettings.DEFAULT,
            overlays = emptyList(),
            flow = TextFlow(paragraphs = listOf(makeParagraph(paragraphId, "hello")))
        )
        val document = Document(DocumentId.generate(), listOf(page), null)
        stubLineLayout(paragraphId, totalHeight = 360_000)
        stubSlice(page, page, listOf(entry(0, paragraphId, 0..0, topYInContent = 0L, partialHeight = 360_000L)))
        val mediaContext = makeMediaContext()
        every {
            textRenderer.renderParagraph(canvas, any(), any(), any(), any(), mediaContext)
        } throws RuntimeException("sub-renderer boom")

        val thrown = assertThrows(RuntimeException::class.java) {
            pageRenderer.render(canvas, document, page, mediaContext)
        }

        assertThat(thrown.message).isEqualTo("sub-renderer boom")
        verify(exactly = 1) { canvas.save() }
        verify(exactly = 1) { canvas.restore() }
    }

    // ==================== DPR-CLIP-1/2/3 — 2블록 clip 모델 (216) ====================

    /**
     * clipRect·save·restore·배경·sub-renderer dispatch 를 시간순으로 기록하는 단일 이벤트
     * 로그를 [canvas] + 5 sub-renderer 협력자에 배선한다 (P13).
     *
     * clipRect **인자만** 담는 리스트로는 순차 2블록과 중첩 clip 이 구분되지 않는다 — 중첩
     * 구현도 인자 리스트·`hasSize(2)`·save/restore **호출 수**가 전부 동일하게 나온다. 순서
     * 자체를 [events] 에 시간순으로 남겨야 두 블록 사이 restore 1회(C1 비중첩 실증) 를
     * 검증할 수 있다.
     */
    private class ClipEventLog {
        val events = mutableListOf<String>()
        val clipRects = mutableListOf<RectF>()
    }

    /**
     * [canvas] 의 `clipRect` 오버로드 전체([RectF] / 4-Float / [Rect]) 와 `clipPath` 를
     * 관측한다 — production 이 오버로드를 바꿔도(현재는 `clipRect(RectF)` 단 1곳,
     * [DefaultPageRenderer.withClip]) 순서 4성질 오라클이 그 clip 을 놓치지 않도록
     * 오버로드 우회 회귀를 차단한다. 4-Float/[Rect]/`clipPath` 로 들어온 clip 은 인자
     * 형태만 다를 뿐 같은 clip 이벤트이므로 [clipRects] extent 리스트에도 함께 쌓인다.
     */
    private fun attachClipEventLog(canvas: Canvas): ClipEventLog {
        val log = ClipEventLog()
        every { canvas.save() } answers { log.events += "save"; 0 }
        every { canvas.restore() } answers { log.events += "restore" }
        every { canvas.clipRect(any<RectF>()) } answers {
            log.clipRects += RectF(firstArg<RectF>())
            log.events += "clip"
            true
        }
        every {
            canvas.clipRect(any<Float>(), any<Float>(), any<Float>(), any<Float>())
        } answers {
            log.clipRects += RectF(firstArg<Float>(), secondArg<Float>(), thirdArg<Float>(), arg<Float>(3))
            log.events += "clip"
            true
        }
        every { canvas.clipRect(any<Rect>()) } answers {
            log.clipRects += RectF(firstArg<Rect>())
            log.events += "clip"
            true
        }
        every { canvas.clipPath(any<Path>()) } answers {
            log.events += "clip"
            true
        }
        every { backgroundRenderer.render(any(), any(), any()) } answers { log.events += "bg" }
        every {
            textRenderer.renderParagraph(any(), any(), any(), any(), any(), any())
        } answers { log.events += "text" }
        every { strokeRenderer.render(any(), any<StrokeElement>(), any()) } answers { log.events += "stroke" }
        every { shapeRenderer.render(any(), any<ShapeElement>(), any()) } answers { log.events += "shape" }
        every { imageRenderer.render(any(), any<ImageElement>(), any()) } answers { log.events += "image" }
        return log
    }

    private fun clipIndices(events: List<String>): List<Int> =
        events.withIndex().filter { it.value == "clip" }.map { it.index }

    private fun restoreIndices(events: List<String>): List<Int> =
        events.withIndex().filter { it.value == "restore" }.map { it.index }

    /** 순서 성질 ① — 두 clip 사이에 restore 가 정확히 1 회(비중첩, C1 실증). */
    private fun assertNonNestedClipBlocks(events: List<String>) {
        val clips = clipIndices(events)
        assertThat(clips).hasSize(2)
        val restoresBetween = restoreIndices(events).count { it in (clips[0] + 1) until clips[1] }
        assertThat(restoresBetween).isEqualTo(1)
    }

    /** 순서 성질 ④ — Background 가 첫 clip 보다 앞 (P2/R11). */
    private fun assertBackgroundBeforeFirstClip(events: List<String>) {
        val firstClip = clipIndices(events).first()
        val bgIndex = events.indexOf("bg")
        assertThat(bgIndex).isAtLeast(0)
        assertThat(bgIndex).isLessThan(firstClip)
    }

    /** 순서 성질 ② — text 가 첫 clip 과 그 뒤 첫 restore 사이(텍스트의 블록 1 소속, AC2). */
    private fun assertTextWithinFirstBlock(events: List<String>) {
        val firstClip = clipIndices(events)[0]
        val restoreAfterFirstClip = restoreIndices(events).first { it > firstClip }
        val textIndex = events.indexOf("text")
        assertThat(textIndex).isGreaterThan(firstClip)
        assertThat(textIndex).isLessThan(restoreAfterFirstClip)
    }

    /**
     * 순서 성질 ③ — overlay dispatch 가 둘째 clip 과 그 뒤 첫 restore **사이**(element 의
     * 블록 2 소속, AC1).
     *
     * 상한(restore)이 없으면 element 블록을 열자마자 닫고 clip 밖에서 overlay 를 그리는
     * 구현(= element 실효 무clip, page 경계 상한 소멸)이 extent·`hasSize(2)`·성질 ①②④ 를
     * 모두 통과한다 — 성질 ②(텍스트) 가 상·하한을 다 두는 것과 대칭을 맞춘다.
     */
    private fun assertOverlayWithinSecondBlock(events: List<String>, overlayEvent: String) {
        val secondClip = clipIndices(events)[1]
        val restoreAfterSecondClip = restoreIndices(events).first { it > secondClip }
        val overlayIndex = events.indexOf(overlayEvent)
        assertThat(overlayIndex).isGreaterThan(secondClip)
        assertThat(overlayIndex).isLessThan(restoreAfterSecondClip)
    }

    /**
     * DPR-CLIP-1: PermanentPage 의 clip 은 텍스트 → element 순 정확히 2블록이며, 두 블록 모두
     * page bounds 로 clip 한다(D17=A) — extent 리터럴 + 순서 4성질(P13) 을 모두 단언한다.
     *
     * # extent 로는 2블록을 판별할 수 없다
     *
     * 텍스트 clip 이 page bounds 로 넓어진 뒤로는 `clipRects[0] == clipRects[1]` 이다 — 두
     * 블록을 한 블록으로 접는 회귀도 이 extent 단언만으로는 잡히지 않는다. `hasSize(2)` +
     * 순서 4성질(비중첩 / 배경이 첫 clip 보다 앞 / 텍스트가 첫 블록 안 / overlay 가 둘째
     * 블록 안)이 2블록 구조의 유일한 판별자다.
     *
     * # pre-fix RED
     *
     * Stage 35 이전에는 텍스트 clip 이 contentArea(113.3858,113.3858,481.8898,728.5039)
     * 였고, 그 상태에서 이 단언(page bounds 리터럴)은 RED 였다.
     */
    @Test
    fun dprClip1_permanentPage_twoBlockClipSequence_matchesLiteralsAndOrder() {
        val canvas = mockk<Canvas>(relaxed = true)
        val paragraphId = ParagraphId.generate()
        val strokeElement = makeStrokeElement(id = "stroke-clip-1", zOrder = 0)
        val page = PermanentPage(
            id = PageId.generate(),
            pageSettings = PageSettings.DEFAULT,
            overlays = listOf(strokeElement),
            flow = TextFlow(paragraphs = listOf(makeParagraph(paragraphId, "hello")))
        )
        val document = Document(DocumentId.generate(), listOf(page), null)
        stubLineLayout(paragraphId, totalHeight = 360_000)
        stubSlice(page, page, listOf(entry(0, paragraphId, 0..0, topYInContent = 0L, partialHeight = 360_000L)))
        // dpi=72f 명시 — CTG(CanvasThumbnailGeneratorTest) 와 동일 좌표계로 리터럴 상호 대조.
        val mediaContext = makeMediaContext(dpi = 72f)
        val log = attachClipEventLog(canvas)

        pageRenderer.render(canvas, document, page, mediaContext)

        // (a) extent — [0] 텍스트 / [1] element, 둘 다 page bounds(A4 실효 치수 원값, D17=A).
        assertThat(log.clipRects).hasSize(2)
        val textClip = log.clipRects[0]
        assertThat(textClip.left).isWithin(0.01f).of(0f)
        assertThat(textClip.top).isWithin(0.01f).of(0f)
        assertThat(textClip.right).isWithin(0.01f).of(595.2756f)
        assertThat(textClip.bottom).isWithin(0.01f).of(841.8898f)
        val elementClip = log.clipRects[1]
        assertThat(elementClip.left).isWithin(0.01f).of(0f)
        assertThat(elementClip.top).isWithin(0.01f).of(0f)
        assertThat(elementClip.right).isWithin(0.01f).of(595.2756f)
        assertThat(elementClip.bottom).isWithin(0.01f).of(841.8898f)

        // (b) 순서 4성질 (P13)
        assertNonNestedClipBlocks(log.events)
        assertBackgroundBeforeFirstClip(log.events)
        assertTextWithinFirstBlock(log.events)
        assertOverlayWithinSecondBlock(log.events, "stroke")
    }

    /**
     * T26 — wide A4 페이지에서도 DPR-CLIP-1 과 동일한 2블록 clip 순서·extent 가 유지됨을
     * 이종 폭 리터럴로 봉인한다(회귀 가드). element clip(page bounds) 은
     * [DefaultPageRenderer] 가 `page.pageSettings.pageSize.toRectEMU()` 를 직접 읽으므로
     * (`:147` — layoutEngine 비경유) wide 치수가 별도 stub 없이 그대로 반영된다. 텍스트
     * clip 도 page bounds(`:147` 값 재소비)이며, contentArea stub 은
     * [LayoutEngine.computeContentArea] 위임이고 `renderTextFlow` 의 배치 입력용으로만 이
     * 페이지 인스턴스에 등록한다(`setUp` 의 `any()` 기본 stub 은 다른 케이스에 그대로
     * 유지 — 공유 필드 오염 금지, T13 규율과 동형).
     *
     * 리터럴(손 산출, 72dpi ÷12,700): pageBounds = (0,0,10,692,000,7,560,000) → clip
     * (0, 0, 841.8898, 595.2756) — 텍스트·element 두 블록 모두 이 값(D17=A, contentArea 는
     * 더 이상 clip extent 가 아니다).
     */
    @Test
    fun dprClip1_wideA4PermanentPage_twoBlockClipSequence_matchesWideLiterals() {
        val canvas = mockk<Canvas>(relaxed = true)
        val paragraphId = ParagraphId.generate()
        val strokeElement = makeStrokeElement(id = "stroke-clip-wide", zOrder = 0)
        val widePageSettings = PageSettings(pageSize = PageSize(widthEmu = Emu(10_692_000L), heightEmu = Emu(7_560_000L)))
        val wideContentArea = RectEMU(left = Emu(1_440_000L), top = Emu(1_440_000L), right = Emu(9_252_000L), bottom = Emu(6_120_000L))
        every { layoutEngine.computeContentArea(widePageSettings) } returns wideContentArea
        val page = PermanentPage(
            id = PageId.generate(),
            pageSettings = widePageSettings,
            overlays = listOf(strokeElement),
            flow = TextFlow(paragraphs = listOf(makeParagraph(paragraphId, "hello")))
        )
        val document = Document(DocumentId.generate(), listOf(page), null)
        stubLineLayout(paragraphId, totalHeight = 360_000)
        stubSlice(page, page, listOf(entry(0, paragraphId, 0..0, topYInContent = 0L, partialHeight = 360_000L)))
        val mediaContext = makeMediaContext(dpi = 72f)
        val log = attachClipEventLog(canvas)

        pageRenderer.render(canvas, document, page, mediaContext)

        assertThat(log.clipRects).hasSize(2)
        val textClip = log.clipRects[0]
        assertThat(textClip.left).isWithin(0.01f).of(0f)
        assertThat(textClip.top).isWithin(0.01f).of(0f)
        assertThat(textClip.right).isWithin(0.01f).of(841.8898f)
        assertThat(textClip.bottom).isWithin(0.01f).of(595.2756f)
        val elementClip = log.clipRects[1]
        assertThat(elementClip.left).isWithin(0.01f).of(0f)
        assertThat(elementClip.top).isWithin(0.01f).of(0f)
        assertThat(elementClip.right).isWithin(0.01f).of(841.8898f)
        assertThat(elementClip.bottom).isWithin(0.01f).of(595.2756f)

        assertNonNestedClipBlocks(log.events)
        assertBackgroundBeforeFirstClip(log.events)
        assertTextWithinFirstBlock(log.events)
        assertOverlayWithinSecondBlock(log.events, "stroke")
    }

    /**
     * T39 ⓑ — 정사각(7,200,000×7,200,000) 페이지에서도 2블록 clip 순서·extent 가 유지된다.
     * `isWide == false`(w == h 는 wide 아님, P14) 이지만 clip 산식은 방향 파생과 무관하게
     * `pageSize` 원값만 본다 — 양축 동일 리터럴이 그 증거다.
     *
     * 리터럴(손 산출, 72dpi ÷12,700): pageBounds = (0,0,7,200,000,7,200,000) → clip
     * (0, 0, 566.9291, 566.9291) — 텍스트·element 두 블록 모두 이 값(D17=A).
     */
    @Test
    fun dprClip1_squarePermanentPage_twoBlockClipSequence_matchesSquareLiterals() {
        val canvas = mockk<Canvas>(relaxed = true)
        val paragraphId = ParagraphId.generate()
        val strokeElement = makeStrokeElement(id = "stroke-clip-square", zOrder = 0)
        val squarePageSettings = PageSettings(pageSize = PageSize(widthEmu = Emu(7_200_000L), heightEmu = Emu(7_200_000L)))
        val squareContentArea = RectEMU(left = Emu(1_440_000L), top = Emu(1_440_000L), right = Emu(5_760_000L), bottom = Emu(5_760_000L))
        every { layoutEngine.computeContentArea(squarePageSettings) } returns squareContentArea
        val page = PermanentPage(
            id = PageId.generate(),
            pageSettings = squarePageSettings,
            overlays = listOf(strokeElement),
            flow = TextFlow(paragraphs = listOf(makeParagraph(paragraphId, "hello")))
        )
        val document = Document(DocumentId.generate(), listOf(page), null)
        stubLineLayout(paragraphId, totalHeight = 360_000)
        stubSlice(page, page, listOf(entry(0, paragraphId, 0..0, topYInContent = 0L, partialHeight = 360_000L)))
        val mediaContext = makeMediaContext(dpi = 72f)
        val log = attachClipEventLog(canvas)

        pageRenderer.render(canvas, document, page, mediaContext)

        assertThat(log.clipRects).hasSize(2)
        val textClip = log.clipRects[0]
        assertThat(textClip.left).isWithin(0.01f).of(0f)
        assertThat(textClip.top).isWithin(0.01f).of(0f)
        assertThat(textClip.right).isWithin(0.01f).of(566.9291f)
        assertThat(textClip.bottom).isWithin(0.01f).of(566.9291f)
        val elementClip = log.clipRects[1]
        assertThat(elementClip.left).isWithin(0.01f).of(0f)
        assertThat(elementClip.top).isWithin(0.01f).of(0f)
        assertThat(elementClip.right).isWithin(0.01f).of(566.9291f)
        assertThat(elementClip.bottom).isWithin(0.01f).of(566.9291f)

        assertNonNestedClipBlocks(log.events)
        assertBackgroundBeforeFirstClip(log.events)
        assertTextWithinFirstBlock(log.events)
        assertOverlayWithinSecondBlock(log.events, "stroke")
    }

    /**
     * DPR-CLIP-2: 경계를 가로지르는 paragraph (`endCharInPara > 0` EphemeralPage 슬라이스,
     * dpr4b 와 동일 fixture) 에서도 텍스트는 여전히 블록 1(첫 clip) 안에서 그려진다
     * (AC2 — 텍스트 비회귀) — 첫 clip 자체는 page bounds 로 넓어졌다(D17=A).
     *
     * # pre-fix RED
     *
     * Stage 35 이전에는 첫 clip 이 contentArea(113.3858,113.3858,481.8898,728.5039) 였고,
     * 그 상태에서 이 단언(page bounds 리터럴)은 RED 였다.
     */
    @Test
    fun dprClip2_boundaryCrossingParagraph_textStaysWithinBlockOne() {
        val canvas = mockk<Canvas>(relaxed = true)
        val ephemeralPageId = PageId.generate()
        val paragraphIds = List(3) { ParagraphId.generate() }
        val parentParagraphs = paragraphIds.map { makeParagraph(it, "para") }
        val parentPage = PermanentPage(
            id = PageId.generate(),
            pageSettings = PageSettings.DEFAULT,
            overlays = emptyList(),
            flow = TextFlow(paragraphs = parentParagraphs),
            ephemeralPageIds = listOf(ephemeralPageId)
        )
        val ephemeralPage = EphemeralPage(
            id = ephemeralPageId,
            pageSettings = PageSettings.DEFAULT,
            overlays = emptyList(),
            // viewport: paragraph 0 부터 paragraph 1 일부 (endCharInPara > 0 — 경계 가로지름)
            flowRange = FlowRange(
                startParaIndex = 0,
                startCharInPara = 0,
                endParaIndex = 1,
                endCharInPara = 2
            )
        )
        val document = Document(DocumentId.generate(), listOf(parentPage, ephemeralPage), null)
        paragraphIds.forEach { stubLineLayout(it, totalHeight = 360_000) }
        stubSlice(
            ephemeralPage,
            parentPage,
            listOf(
                entry(0, paragraphIds[0], 0..0, topYInContent = 0L, partialHeight = 360_000L),
                entry(1, paragraphIds[1], 0..0, topYInContent = 360_000L, partialHeight = 180_000L)
            )
        )
        val mediaContext = makeMediaContext(dpi = 72f)
        val log = attachClipEventLog(canvas)

        pageRenderer.render(canvas, document, ephemeralPage, mediaContext)

        assertThat(log.clipRects).hasSize(2)
        val textClip = log.clipRects[0]
        assertThat(textClip.left).isWithin(0.01f).of(0f)
        assertThat(textClip.top).isWithin(0.01f).of(0f)
        assertThat(textClip.right).isWithin(0.01f).of(595.2756f)
        assertThat(textClip.bottom).isWithin(0.01f).of(841.8898f)

        assertTextWithinFirstBlock(log.events)
    }

    /**
     * DPR-CLIP-3: EphemeralPage 는 overlays 가 항상 빈 리스트(I-EP1) 여도 element 블록이
     * 무조건 열린다 (P7 — 계약 균일성, fixture 종속 없는 강한 순서 oracle 성립 조건).
     *
     * EphemeralPage 는 Editor 가 실제로 렌더하는 page 종류다 — element clip extent 리터럴을
     * DPR-CLIP-1 과 동일하게 여기서도 봉인해, EphemeralPage 경로 자체의 extent 회귀를
     * `hasSize(2)` 만으로 놓치지 않게 한다.
     *
     * # pre-fix RED
     *
     * `hasSize(2)` 가 216 이전 1 회로 실패한다.
     */
    @Test
    fun dprClip3_ephemeralPage_elementBlockOpensUnconditionally() {
        val canvas = mockk<Canvas>(relaxed = true)
        val ephemeralPageId = PageId.generate()
        val paragraphId = ParagraphId.generate()
        val parentPage = PermanentPage(
            id = PageId.generate(),
            pageSettings = PageSettings.DEFAULT,
            overlays = emptyList(),
            flow = TextFlow(paragraphs = listOf(makeParagraph(paragraphId, "p"))),
            ephemeralPageIds = listOf(ephemeralPageId)
        )
        val ephemeralPage = EphemeralPage(
            id = ephemeralPageId,
            pageSettings = PageSettings.DEFAULT,
            overlays = emptyList(),  // I-EP1
            flowRange = FlowRange(0, 0, 1, 0)
        )
        val document = Document(DocumentId.generate(), listOf(parentPage, ephemeralPage), null)
        stubLineLayout(paragraphId, totalHeight = 360_000)
        stubSlice(
            ephemeralPage,
            parentPage,
            listOf(entry(0, paragraphId, 0..0, topYInContent = 0L, partialHeight = 360_000L))
        )
        val mediaContext = makeMediaContext(dpi = 72f)
        val log = attachClipEventLog(canvas)

        pageRenderer.render(canvas, document, ephemeralPage, mediaContext)

        assertThat(log.clipRects).hasSize(2)
        val elementClip = log.clipRects[1]
        assertThat(elementClip.left).isWithin(0.01f).of(0f)
        assertThat(elementClip.top).isWithin(0.01f).of(0f)
        assertThat(elementClip.right).isWithin(0.01f).of(595.2756f)
        assertThat(elementClip.bottom).isWithin(0.01f).of(841.8898f)
        assertNonNestedClipBlocks(log.events)
        assertBackgroundBeforeFirstClip(log.events)
    }

    // ==================== T50/T51 — 강제 1줄·1문자 가시성 (D17=A) ====================

    /**
     * T50 — X-4′ 세로 가시성: contentArea 높이(720,000 EMU)가 강제 1줄의 총높이
     * (1,324,051 EMU ≈ 1.448em)조차 담지 못하는 A5 가로 페이지에서, 강제 배치된 그 줄이
     * clip 밖(margin 안)으로 잘리지 않고 page bounds 까지 보인다(D17=A). 1,324,051 은
     * stub 주입 리터럴 — 실 metric(1.448em) 확정은 실기기 R-1 (F).
     *
     * 관계 단언의 한 변은 리터럴이 아니라 [textRenderer.renderParagraph] 가 실제로 받는
     * `paragraphTopPageLocal`(프로덕션 산출)을 capture 해 잡는다 — clip.bottom 리터럴과
     * 배치 리터럴을 각각 손 산출해 우연히 맞아떨어지는 false-green 을 막는다. `captured.y`
     * 자체도 함께 pin 해, 배치 산식(`contentArea.top + entry.topYInContent`)이 회귀해도
     * RED 가 되게 한다.
     *
     * # 이 가드가 잡는 결함 양식
     *
     * 텍스트 clip 이 contentArea 기준이면 clip.bottom = 306.1417px < 353.7048px(강제 줄의
     * 실제 하단, `(3,168,000+1,324,051)/12,700`)이 되어 줄이 clip 밖으로 잘린다.
     */
    @Test
    fun dpr50_forcedSingleLine_verticalOverflow_visibleWithinPageBoundsClip() {
        val canvas = mockk<Canvas>(relaxed = true)
        val paragraphId = ParagraphId.generate()
        val pageSettings = PageSettings(
            pageSize = PageSize(widthEmu = Emu(7_560_000L), heightEmu = Emu(5_328_000L)),
            margins = PageMargins(left = Emu(1_440_000L), top = Emu(3_168_000L), right = Emu(1_440_000L), bottom = Emu(1_440_000L))
        )
        // setUp() 의 기본 stub 은 pageSettings 무관 A4 contentArea 를 반환한다 — 이 페이지
        // 전용 contentArea 로 override 한다(선례: dprClip1_wideA4/square 테스트).
        val contentArea = RectEMU(left = Emu(1_440_000L), top = Emu(3_168_000L), right = Emu(6_120_000L), bottom = Emu(3_888_000L))
        every { layoutEngine.computeContentArea(pageSettings) } returns contentArea
        val page = PermanentPage(
            id = PageId.generate(),
            pageSettings = pageSettings,
            overlays = emptyList(),
            flow = TextFlow(paragraphs = listOf(makeParagraph(paragraphId, "Hello")))
        )
        val document = Document(DocumentId.generate(), listOf(page), null)
        stubLineLayout(paragraphId, totalHeight = 1_324_051L)
        stubSlice(page, page, listOf(entry(0, paragraphId, 0..0, topYInContent = 0L, partialHeight = 1_324_051L)))
        val mediaContext = makeMediaContext(dpi = 72f)
        val log = attachClipEventLog(canvas)

        pageRenderer.render(canvas, document, page, mediaContext)

        // (a) clip extent — 텍스트 블록도 page bounds (D17=A).
        assertThat(log.clipRects).hasSize(2)
        val textClip = log.clipRects[0]

        // (b) 관계 — 강제 줄의 실제 배치(프로덕션 캡처) 하단이 clip 안에 든다. 리터럴
        // 단언보다 먼저 확인해 Truth fail-fast 로 가려지지 않게 한다.
        val topSlots = mutableListOf<PointEMU>()
        verify(exactly = 1) {
            textRenderer.renderParagraph(
                canvas = canvas,
                paragraph = any(),
                lineLayout = any(),
                visibleLines = any(),
                paragraphTopPageLocal = capture(topSlots),
                mediaContext = mediaContext
            )
        }
        assertThat(topSlots).hasSize(1)
        assertThat(topSlots[0].y).isEqualTo(Emu(3_168_000L))
        val forcedLineBottomPx = (topSlots[0].y + Emu(1_324_051L)).value / 12_700f
        assertThat(forcedLineBottomPx).isAtMost(textClip.bottom)

        // (a 계속) clip 리터럴.
        assertThat(textClip.left).isWithin(0.01f).of(0f)
        assertThat(textClip.top).isWithin(0.01f).of(0f)
        assertThat(textClip.right).isWithin(0.01f).of(595.2756f)
        assertThat(textClip.bottom).isWithin(0.01f).of(419.5276f)
    }

    /**
     * T51 — 가로 가시성: `contentWidthEmu`(720,000 EMU)보다 넓은 강제 1문자 line(width
     * 841,248 EMU — 72pt 한글 1자 폭 리터럴)이 clip 밖(margin 안)으로 잘리지 않고 page
     * bounds 까지 보인다(D17=A). 841,248 은 stub 주입 리터럴 — 실 metric 확정은 실기기
     * R-1 (F).
     *
     * [stubLineLayoutWithWidth] 로 줄의 `width` 를 직접 지정한다 — [stubLineLayout] 은
     * `width = 0L` 로 고정되어 가로 가시성을 표현할 수 없다(R64). 관계 단언은 T50 과
     * 동형으로 `paragraphTopPageLocal.x`(프로덕션 캡처) + line width 를 clip.right 와
     * 비교한다.
     *
     * # 이 가드가 잡는 결함 양식
     *
     * 텍스트 clip 이 contentArea 기준이면 clip.right = 214.1732px < 223.7203px(강제 줄의
     * 실제 우단, `(2,000,000+841,248)/12,700`)이 되어 줄이 clip 밖으로 잘린다.
     */
    @Test
    fun dpr51_forcedSingleCharacter_horizontalOverflow_visibleWithinPageBoundsClip() {
        val canvas = mockk<Canvas>(relaxed = true)
        val paragraphId = ParagraphId.generate()
        val pageSettings = PageSettings(
            pageSize = PageSize(widthEmu = Emu(3_600_000L), heightEmu = Emu(3_600_000L)),
            margins = PageMargins(left = Emu(2_000_000L), top = Emu(1_440_000L), right = Emu(880_000L), bottom = Emu(1_440_000L))
        )
        // setUp() 의 기본 stub 은 pageSettings 무관 A4 contentArea 를 반환한다 — 이 페이지
        // 전용 contentArea 로 override 한다(선례: dprClip1_wideA4/square 테스트).
        val contentArea = RectEMU(left = Emu(2_000_000L), top = Emu(1_440_000L), right = Emu(2_720_000L), bottom = Emu(2_160_000L))
        every { layoutEngine.computeContentArea(pageSettings) } returns contentArea
        val page = PermanentPage(
            id = PageId.generate(),
            pageSettings = pageSettings,
            overlays = emptyList(),
            flow = TextFlow(paragraphs = listOf(makeParagraph(paragraphId, "A")))
        )
        val document = Document(DocumentId.generate(), listOf(page), null)
        stubLineLayoutWithWidth(paragraphId, totalHeight = 360_000L, width = 841_248L)
        stubSlice(page, page, listOf(entry(0, paragraphId, 0..0, topYInContent = 0L, partialHeight = 360_000L)))
        val mediaContext = makeMediaContext(dpi = 72f)
        val log = attachClipEventLog(canvas)

        pageRenderer.render(canvas, document, page, mediaContext)

        // (a) clip extent — 텍스트 블록도 page bounds (D17=A).
        assertThat(log.clipRects).hasSize(2)
        val textClip = log.clipRects[0]

        // (b) 관계 — 강제 1문자 line 의 실제 배치(프로덕션 캡처) 우단이 clip 안에 든다.
        // 리터럴 단언보다 먼저 확인해 Truth fail-fast 로 가려지지 않게 한다.
        val topSlots = mutableListOf<PointEMU>()
        verify(exactly = 1) {
            textRenderer.renderParagraph(
                canvas = canvas,
                paragraph = any(),
                lineLayout = any(),
                visibleLines = any(),
                paragraphTopPageLocal = capture(topSlots),
                mediaContext = mediaContext
            )
        }
        assertThat(topSlots).hasSize(1)
        assertThat(topSlots[0].x).isEqualTo(Emu(2_000_000L))
        val forcedLineRightPx = (topSlots[0].x + Emu(841_248L)).value / 12_700f
        assertThat(forcedLineRightPx).isAtMost(textClip.right)

        // (a 계속) clip 리터럴.
        assertThat(textClip.left).isWithin(0.01f).of(0f)
        assertThat(textClip.top).isWithin(0.01f).of(0f)
        assertThat(textClip.right).isWithin(0.01f).of(283.4646f)
        assertThat(textClip.bottom).isWithin(0.01f).of(283.4646f)
    }

    /**
     * DPR-6: overlays 는 zOrder ascending 으로 정렬되어 sub-renderer 분배된다.
     *
     * 입력 list 순서 (zOrder=10, zOrder=0, zOrder=5) → 정렬 후 (0, 5, 10) 순 호출.
     */
    @Test
    fun dpr6_overlays_sortedByZOrder_ascending() {
        val canvas = mockk<Canvas>(relaxed = true)
        val z0 = makeStrokeElement(id = "z0", zOrder = 0)
        val z5 = makeStrokeElement(id = "z5", zOrder = 5)
        val z10 = makeStrokeElement(id = "z10", zOrder = 10)
        val page = PermanentPage(
            id = PageId.generate(),
            pageSettings = PageSettings.DEFAULT,
            // 의도적으로 입력 list 를 zOrder 역순으로 배치
            overlays = listOf(z10, z0, z5),
            flow = TextFlow(paragraphs = emptyList())
        )
        val document = Document(DocumentId.generate(), listOf(page), null)
        stubSlice(page, page, emptyList())
        val mediaContext = makeMediaContext()

        pageRenderer.render(canvas, document, page, mediaContext)

        verifySequence {
            // Background 먼저
            backgroundRenderer.render(canvas, page.pageSettings, mediaContext)
            // overlays zOrder ascending (0, 5, 10)
            strokeRenderer.render(canvas, z0, mediaContext)
            strokeRenderer.render(canvas, z5, mediaContext)
            strokeRenderer.render(canvas, z10, mediaContext)
        }
    }

    /**
     * DPR-7: overlays 의 같은 zOrder 안에서는 입력 list 순서가 안정 tiebreaker 다
     * (Kotlin [sortedBy] = stable sort).
     */
    @Test
    fun dpr7_overlays_sameZOrder_preservesInputListOrder() {
        val canvas = mockk<Canvas>(relaxed = true)
        val a = makeStrokeElement(id = "a", zOrder = 5)
        val b = makeStrokeElement(id = "b", zOrder = 5)
        val c = makeStrokeElement(id = "c", zOrder = 5)
        val page = PermanentPage(
            id = PageId.generate(),
            pageSettings = PageSettings.DEFAULT,
            overlays = listOf(a, b, c),  // 모두 zOrder = 5
            flow = TextFlow(paragraphs = emptyList())
        )
        val document = Document(DocumentId.generate(), listOf(page), null)
        stubSlice(page, page, emptyList())
        val mediaContext = makeMediaContext()

        pageRenderer.render(canvas, document, page, mediaContext)

        verifyOrder {
            strokeRenderer.render(canvas, a, mediaContext)
            strokeRenderer.render(canvas, b, mediaContext)
            strokeRenderer.render(canvas, c, mediaContext)
        }
    }

    /**
     * DPR-8: [PageElement] sealed 자식 3 종이 각자 sub-renderer 로 분배된다.
     */
    @Test
    fun dpr8_overlays_dispatchedTo_correctSubRenderer() {
        val canvas = mockk<Canvas>(relaxed = true)
        val stroke = makeStrokeElement(id = "stroke", zOrder = 0)
        val shape = makeShapeElement(id = "shape", zOrder = 1)
        val image = makeImageElement(id = "image", zOrder = 2)
        val page = PermanentPage(
            id = PageId.generate(),
            pageSettings = PageSettings.DEFAULT,
            overlays = listOf(stroke, shape, image),
            flow = TextFlow(paragraphs = emptyList())
        )
        val document = Document(DocumentId.generate(), listOf(page), null)
        stubSlice(page, page, emptyList())
        val mediaContext = makeMediaContext()

        pageRenderer.render(canvas, document, page, mediaContext)

        verify(exactly = 1) { strokeRenderer.render(canvas, stroke, mediaContext) }
        verify(exactly = 1) { shapeRenderer.render(canvas, shape, mediaContext) }
        verify(exactly = 1) { imageRenderer.render(canvas, image, mediaContext) }
    }

    /**
     * DPR-9: dirtyRect culling — 미교차 entry skip. entry 별 Y (`topYInContent`) 가 이미
     * 절대값으로 slice 에 실려 있으므로 누적 부기가 불요하다 (순수 skip — 후속 entry 의
     * 배치는 slice 가 이미 확정한 값 그대로다).
     *
     * 시나리오: 3 paragraph (각 totalHeight = 360_000). dirtyRect 가 paragraph[0] 만
     * 포함 → paragraph[1], paragraph[2] 는 skip 되어 textRenderer 1 회 호출.
     */
    @Test
    fun dpr9_dirtyRect_culling_skipsNonIntersectingParagraphs() {
        val canvas = mockk<Canvas>(relaxed = true)
        val paragraphIds = List(3) { ParagraphId.generate() }
        val paragraphs = paragraphIds.map { makeParagraph(it, "para") }
        val page = PermanentPage(
            id = PageId.generate(),
            pageSettings = PageSettings.DEFAULT,
            overlays = emptyList(),
            flow = TextFlow(paragraphs = paragraphs)
        )
        val document = Document(DocumentId.generate(), listOf(page), null)
        val paraHeight = 360_000L
        paragraphIds.forEach { stubLineLayout(it, totalHeight = paraHeight) }
        stubSlice(
            page,
            page,
            paragraphIds.mapIndexed { i, id -> entry(i, id, 0..0, topYInContent = i * paraHeight, partialHeight = paraHeight) }
        )

        // dirtyRect = 첫 paragraph 만 포함 (top = contentArea.top, height = paraHeight - 10)
        val dirtyRect = RectEMU(
            left = contentArea.left,
            top = contentArea.top,
            right = contentArea.right,
            bottom = contentArea.top + Emu(paraHeight - 10)
        )
        val mediaContext = makeMediaContext(dirtyRect = dirtyRect)

        pageRenderer.render(canvas, document, page, mediaContext)

        // 첫 paragraph 만 그려짐 (paragraph[1], [2] 는 dirtyRect 미교차)
        verify(exactly = 1) {
            textRenderer.renderParagraph(canvas, any(), any(), any(), any(), mediaContext)
        }
    }

    /**
     * DPR-10: dirtyRect culling — overlay 가 dirtyRect 와 미교차 시 sub-renderer 호출 skip.
     */
    @Test
    fun dpr10_dirtyRect_culling_skipsNonIntersectingOverlays() {
        val canvas = mockk<Canvas>(relaxed = true)
        // Overlay A: 좌상단 영역 (dirtyRect 와 교차)
        val overlayA = makeStrokeElement(
            id = "a",
            zOrder = 0,
            bounds = RectEMU(Emu(0), Emu(0), Emu(100_000), Emu(100_000))
        )
        // Overlay B: 우하단 영역 (dirtyRect 와 미교차)
        val overlayB = makeStrokeElement(
            id = "b",
            zOrder = 1,
            bounds = RectEMU(Emu(5_000_000), Emu(5_000_000), Emu(5_100_000), Emu(5_100_000))
        )
        val page = PermanentPage(
            id = PageId.generate(),
            pageSettings = PageSettings.DEFAULT,
            overlays = listOf(overlayA, overlayB),
            flow = TextFlow(paragraphs = emptyList())
        )
        val document = Document(DocumentId.generate(), listOf(page), null)
        stubSlice(page, page, emptyList())

        // dirtyRect = 좌상단 (0..200_000, 0..200_000) — overlayA 포함, overlayB 미교차
        val dirtyRect = RectEMU(Emu(0), Emu(0), Emu(200_000), Emu(200_000))
        val mediaContext = makeMediaContext(dirtyRect = dirtyRect)

        pageRenderer.render(canvas, document, page, mediaContext)

        verify(exactly = 1) { strokeRenderer.render(canvas, overlayA, mediaContext) }
        verify(exactly = 0) { strokeRenderer.render(canvas, overlayB, mediaContext) }
    }

    /**
     * DPR-skip-1: [render] 의 `skipElementIds` 에 포함된 overlay 는 sub-renderer 분배에서
     * 제외되고 나머지 overlay 는 정상 렌더된다.
     *
     * 시나리오: 3 stroke overlay (skip / a / b). skipElementIds = {skip.id} → strokeRenderer
     * 는 a, b 만 호출하고 skip element 는 호출 0.
     */
    @Test
    fun dprSkip1_skipElementIds_excludesMatchingOverlay() {
        val canvas = mockk<Canvas>(relaxed = true)
        val skipTarget = makeStrokeElement(id = "skip", zOrder = 0)
        val keepA = makeStrokeElement(id = "a", zOrder = 1)
        val keepB = makeStrokeElement(id = "b", zOrder = 2)
        val page = PermanentPage(
            id = PageId.generate(),
            pageSettings = PageSettings.DEFAULT,
            overlays = listOf(skipTarget, keepA, keepB),
            flow = TextFlow(paragraphs = emptyList())
        )
        val document = Document(DocumentId.generate(), listOf(page), null)
        stubSlice(page, page, emptyList())
        val mediaContext = makeMediaContext()

        pageRenderer.render(
            canvas = canvas,
            document = document,
            page = page,
            mediaContext = mediaContext,
            skipElementIds = setOf(skipTarget.id)
        )

        verify(exactly = 0) { strokeRenderer.render(canvas, skipTarget, mediaContext) }
        verify(exactly = 1) { strokeRenderer.render(canvas, keepA, mediaContext) }
        verify(exactly = 1) { strokeRenderer.render(canvas, keepB, mediaContext) }
    }

    /**
     * DPR-skip-2: `skipElementIds` 기본값 (`emptySet()`) 이면 모든 overlay 가 렌더된다
     * (PDF / Thumbnail 매체 무영향 — R2 정합).
     */
    @Test
    fun dprSkip2_emptySkipSet_rendersAllOverlays() {
        val canvas = mockk<Canvas>(relaxed = true)
        val stroke = makeStrokeElement(id = "stroke", zOrder = 0)
        val shape = makeShapeElement(id = "shape", zOrder = 1)
        val image = makeImageElement(id = "image", zOrder = 2)
        val page = PermanentPage(
            id = PageId.generate(),
            pageSettings = PageSettings.DEFAULT,
            overlays = listOf(stroke, shape, image),
            flow = TextFlow(paragraphs = emptyList())
        )
        val document = Document(DocumentId.generate(), listOf(page), null)
        stubSlice(page, page, emptyList())
        val mediaContext = makeMediaContext()

        // skipElementIds 미전달 → default emptySet() — renderPage 경로 정합.
        pageRenderer.render(canvas, document, page, mediaContext)

        verify(exactly = 1) { strokeRenderer.render(canvas, stroke, mediaContext) }
        verify(exactly = 1) { shapeRenderer.render(canvas, shape, mediaContext) }
        verify(exactly = 1) { imageRenderer.render(canvas, image, mediaContext) }
    }

    /**
     * DPR-skip-3: skip 대상이 정렬 후 **중간** zOrder 위치(a / skip / b)여도 정확히 제외된다
     * — skip 술어(`element.id in skipElementIds`)가 순회 위치 무관함을 봉인.
     */
    @Test
    fun dprSkip3_skipElementIds_excludesMiddleZOrderOverlay() {
        val canvas = mockk<Canvas>(relaxed = true)
        val keepA = makeStrokeElement(id = "a", zOrder = 0)
        val skipMid = makeStrokeElement(id = "skip-mid", zOrder = 1)
        val keepB = makeStrokeElement(id = "b", zOrder = 2)
        val page = PermanentPage(
            id = PageId.generate(),
            pageSettings = PageSettings.DEFAULT,
            // 입력 list 순서도 중간 배치로 둬 정렬 후 위치 무관성을 확인.
            overlays = listOf(keepA, skipMid, keepB),
            flow = TextFlow(paragraphs = emptyList())
        )
        val document = Document(DocumentId.generate(), listOf(page), null)
        stubSlice(page, page, emptyList())
        val mediaContext = makeMediaContext()

        pageRenderer.render(
            canvas = canvas,
            document = document,
            page = page,
            mediaContext = mediaContext,
            skipElementIds = setOf(skipMid.id)
        )

        verify(exactly = 0) { strokeRenderer.render(canvas, skipMid, mediaContext) }
        verify(exactly = 1) { strokeRenderer.render(canvas, keepA, mediaContext) }
        verify(exactly = 1) { strokeRenderer.render(canvas, keepB, mediaContext) }
    }

    /**
     * DPR-11: Background fallback — [BackgroundRenderer.render] 가 page.pageSettings 와
     * 함께 호출된다 (Plain 흰색 fallback — UDQ-2 = A).
     */
    @Test
    fun dpr11_background_renderedWithPageSettings_plainFallback() {
        val canvas = mockk<Canvas>(relaxed = true)
        val page = PermanentPage(
            id = PageId.generate(),
            pageSettings = PageSettings.DEFAULT,
            overlays = emptyList(),
            flow = TextFlow(paragraphs = emptyList())
        )
        val document = Document(DocumentId.generate(), listOf(page), null)
        stubSlice(page, page, emptyList())
        val mediaContext = makeMediaContext()

        pageRenderer.render(canvas, document, page, mediaContext)

        verify(exactly = 1) {
            backgroundRenderer.render(canvas, PageSettings.DEFAULT, mediaContext)
        }
    }

    /**
     * DPR-12: [LayoutEngine.getLineLayout] 가 null (cache miss) 을 반환하면 paragraph 자체
     * 를 skip — Renderer 는 강제 산출하지 않는다 (호출자 책임 정책).
     */
    @Test
    fun dpr12_lineLayout_cacheMiss_paragraphSkipped() {
        val canvas = mockk<Canvas>(relaxed = true)
        val paragraphId = ParagraphId.generate()
        val page = PermanentPage(
            id = PageId.generate(),
            pageSettings = PageSettings.DEFAULT,
            overlays = emptyList(),
            flow = TextFlow(paragraphs = listOf(makeParagraph(paragraphId, "p")))
        )
        val document = Document(DocumentId.generate(), listOf(page), null)
        // [stubLineLayout] 호출 안 함 → [lineLayoutRegistry]
        // 에 등록되지 않음 → [setUp] 의 single stub 이 `lineLayoutRegistry[paragraphIdRaw]` lookup
        // 결과 null 반환 (cache miss 시뮬레이션). slice entry 자체는 등록 — getLineLayout 이
        // null 을 반환할 때 renderTextFlow 가 entry 를 skip 하는지가 이 테스트의 관심사다.
        stubSlice(page, page, listOf(entry(0, paragraphId, 0..0, topYInContent = 0L, partialHeight = 1L)))
        val mediaContext = makeMediaContext()

        pageRenderer.render(canvas, document, page, mediaContext)

        verify(exactly = 0) {
            textRenderer.renderParagraph(canvas, any(), any(), any(), any(), mediaContext)
        }
        // Background 는 정상 호출됨 (paragraph 와 무관)
        verify(exactly = 1) {
            backgroundRenderer.render(canvas, page.pageSettings, mediaContext)
        }
    }

    /**
     * DPR-13: `renderOverlays` 가 [PageElement.inCompositionOrder] 를 소비해 겹침 층 교차(도형·이미지 층
     * zOrder=0 < 손글씨 층 zOrder=1) 순으로 sub-renderer 를 호출한다. 입력 list [S, K, I, K2]
     * (같은 층 안 순서는 list 순서 보존) → 합성 순서 [S, I, K, K2].
     */
    @Test
    fun dpr13_overlays_renderedInCompositionOrder_acrossStackingTiers() {
        val canvas = mockk<Canvas>(relaxed = true)
        val s = makeShapeElement(id = "s", zOrder = 0)
        val k = makeStrokeElement(id = "k", zOrder = 1)
        val i = makeImageElement(id = "i", zOrder = 0)
        val k2 = makeStrokeElement(id = "k2", zOrder = 1)
        val page = PermanentPage(
            id = PageId.generate(),
            pageSettings = PageSettings.DEFAULT,
            overlays = listOf(s, k, i, k2),
            flow = TextFlow(paragraphs = emptyList())
        )
        val document = Document(DocumentId.generate(), listOf(page), null)
        stubSlice(page, page, emptyList())
        val mediaContext = makeMediaContext()

        pageRenderer.render(canvas, document, page, mediaContext)

        verifyOrder {
            shapeRenderer.render(canvas, s, mediaContext)
            imageRenderer.render(canvas, i, mediaContext)
            strokeRenderer.render(canvas, k, mediaContext)
            strokeRenderer.render(canvas, k2, mediaContext)
        }
    }

    /**
     * DPR-추가: [EphemeralPage] 는 [Page.overlays] 가 항상 빈 리스트 (I-EP1) 이므로
     * overlays 단계는 자연 skip (StrokeRenderer / ShapeRenderer / ImageRenderer 호출 0).
     */
    @Test
    fun dprX_ephemeralPage_overlaysAlwaysEmpty_subRenderersNotCalled() {
        val canvas = mockk<Canvas>(relaxed = true)
        val ephemeralPageId = PageId.generate()
        val paragraphId = ParagraphId.generate()
        val parentPage = PermanentPage(
            id = PageId.generate(),
            pageSettings = PageSettings.DEFAULT,
            overlays = emptyList(),
            flow = TextFlow(paragraphs = listOf(makeParagraph(paragraphId, "p"))),
            ephemeralPageIds = listOf(ephemeralPageId)
        )
        val ephemeralPage = EphemeralPage(
            id = ephemeralPageId,
            pageSettings = PageSettings.DEFAULT,
            overlays = emptyList(),  // I-EP1
            flowRange = FlowRange(0, 0, 1, 0)
        )
        val document = Document(DocumentId.generate(), listOf(parentPage, ephemeralPage), null)
        stubLineLayout(paragraphId, totalHeight = 360_000)
        stubSlice(
            ephemeralPage,
            parentPage,
            listOf(entry(0, paragraphId, 0..0, topYInContent = 0L, partialHeight = 360_000L))
        )
        val mediaContext = makeMediaContext()

        pageRenderer.render(canvas, document, ephemeralPage, mediaContext)

        verify(exactly = 0) { strokeRenderer.render(any(), any<StrokeElement>(), any()) }
        verify(exactly = 0) { shapeRenderer.render(any(), any<ShapeElement>(), any()) }
        verify(exactly = 0) { imageRenderer.render(any(), any<ImageElement>(), any()) }
    }

    // ==================== Test fixtures ====================

    private fun makeMediaContext(
        dirtyRect: RectEMU? = null,
        dpi: Float = 320f
    ): RenderMediaContext = RenderMediaContext(
        target = RenderTarget.Screen,
        dpi = dpi,
        dirtyRect = dirtyRect,
        reservedColor = ColorSpaceHint.SRGB,
        bodies = TestBodies.store
    )

    private fun makeParagraph(id: ParagraphId, text: String): Paragraph = Paragraph(
        id = id,
        format = ParagraphFormat(),
        runs = listOf(
            Run(id = RunId.generate(), text = text, format = TextFormat())
        )
    )

    /**
     * [LayoutEngine.getLineLayout] 의 반환을 stub — paragraphId 별로 [ParagraphLineLayout]
     * 을 1 line 으로 단순 모킹.
     */
    private fun stubLineLayout(paragraphId: ParagraphId, totalHeight: Long) {
        val singleLine = LineInfo(
            lineIndex = 0,
            segments = emptyList(),
            lineHeight = Emu(totalHeight),
            baselineOffset = Emu((totalHeight * 0.8).toLong()),
            width = Emu(0L),
            endCharOffset = 0
        )
        val lineLayout = ParagraphLineLayout(
            paragraphId = paragraphId.raw,
            lines = listOf(singleLine),
            totalHeight = Emu(totalHeight)
        )
        // registry 등록 (stub 은 [setUp] 의 단일 stub).
        // MockK + inline value class 호환성 우회 (위 [lineLayoutRegistry] docstring 참조).
        lineLayoutRegistry[paragraphId.raw] = lineLayout
    }

    /**
     * [stubLineLayout] 과 동형이나 line 의 `width`(가로 폭)를 임의 리터럴로 지정한다 —
     * [stubLineLayout] 은 `width = 0L` 로 고정되어 있어 가로 가시성 가드(clip.right 대비
     * 줄 우단)를 표현할 수 없다.
     */
    private fun stubLineLayoutWithWidth(paragraphId: ParagraphId, totalHeight: Long, width: Long) {
        val singleLine = LineInfo(
            lineIndex = 0,
            segments = emptyList(),
            lineHeight = Emu(totalHeight),
            baselineOffset = Emu((totalHeight * 0.8).toLong()),
            width = Emu(width),
            endCharOffset = 0
        )
        val lineLayout = ParagraphLineLayout(
            paragraphId = paragraphId.raw,
            lines = listOf(singleLine),
            totalHeight = Emu(totalHeight)
        )
        lineLayoutRegistry[paragraphId.raw] = lineLayout
    }

    private fun makeStrokeElement(
        id: String,
        zOrder: Int,
        bounds: RectEMU = RectEMU(Emu(0), Emu(0), Emu(100_000), Emu(100_000))
    ): StrokeElement = testStroke(
        id = ElementId(id),
        bounds = bounds,
        zOrder = zOrder,
        penType = PenType.PEN,
        color = 0xFF000000.toInt(),
        baseWidth = 1f,
        points = listOf(
            StrokePoint(x = bounds.left, y = bounds.top, pressure = 1.0f, timestamp = 0L),
            StrokePoint(x = bounds.right, y = bounds.bottom, pressure = 1.0f, timestamp = 1L)
        )
    )

    private fun makeShapeElement(
        id: String,
        zOrder: Int,
        bounds: RectEMU = RectEMU(Emu(0), Emu(0), Emu(100_000), Emu(100_000))
    ): ShapeElement = ShapeElement(
        id = ElementId(id),
        bounds = bounds,
        zOrder = zOrder,
        shapeType = ShapeType.LINE,
        geometry = ShapeGeometry(
            vertices = listOf(
                PointEMU(bounds.left, bounds.top),
                PointEMU(bounds.right, bounds.bottom)
            )
        ),
        style = ShapeStyle.DEFAULT
    )

    private fun makeImageElement(
        id: String,
        zOrder: Int,
        bounds: RectEMU = RectEMU(Emu(0), Emu(0), Emu(100_000), Emu(100_000))
    ): ImageElement = testImage(
        id = ElementId(id),
        bounds = bounds,
        zOrder = zOrder,
        media = testMedia("media/$id.png"),
        mimeType = "image/png"
    )
}
