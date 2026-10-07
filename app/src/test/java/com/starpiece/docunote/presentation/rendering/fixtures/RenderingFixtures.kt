package com.starpiece.docunote.presentation.rendering.fixtures

import android.graphics.Canvas
import com.starpiece.docunote.domain.document.model.Document
import com.starpiece.docunote.domain.document.model.DocumentId
import com.starpiece.docunote.domain.document.model.ElementId
import com.starpiece.docunote.domain.document.model.EphemeralPage
import com.starpiece.docunote.domain.document.model.FlowRange
import com.starpiece.docunote.domain.document.model.ImageElement
import com.starpiece.docunote.domain.document.model.PageElement
import com.starpiece.docunote.domain.document.model.PageId
import com.starpiece.docunote.domain.document.model.PageSettings
import com.starpiece.docunote.domain.document.model.Paragraph
import com.starpiece.docunote.domain.document.model.ParagraphFormat
import com.starpiece.docunote.domain.document.model.ParagraphId
import com.starpiece.docunote.domain.document.model.PermanentPage
import com.starpiece.docunote.domain.document.model.Run
import com.starpiece.docunote.domain.document.model.RunId
import com.starpiece.docunote.domain.document.model.ShapeElement
import com.starpiece.docunote.domain.document.model.StrokeElement
import com.starpiece.docunote.domain.document.model.TextFlow
import com.starpiece.docunote.domain.document.model.TextFormat
import com.starpiece.docunote.domain.handwriting.model.PenType
import com.starpiece.docunote.domain.handwriting.model.StrokePoint
import com.starpiece.docunote.domain.layout.LayoutEngine
import com.starpiece.docunote.domain.layout.model.LineInfo
import com.starpiece.docunote.domain.layout.model.PageTextSlice
import com.starpiece.docunote.domain.layout.model.ParagraphLineLayout
import com.starpiece.docunote.domain.layout.model.ParagraphSliceEntry
import com.starpiece.docunote.domain.layout.model.PointEMU
import com.starpiece.docunote.domain.layout.model.RectEMU
import com.starpiece.docunote.domain.shape.model.ShapeGeometry
import com.starpiece.docunote.domain.shape.model.ShapeStyle
import com.starpiece.docunote.domain.shape.model.ShapeType
import com.starpiece.docunote.presentation.rendering.BackgroundRenderer
import com.starpiece.docunote.presentation.rendering.ColorSpaceHint
import com.starpiece.docunote.presentation.rendering.ImageRenderer
import com.starpiece.docunote.presentation.rendering.PageRenderer
import com.starpiece.docunote.presentation.rendering.PageViewport
import com.starpiece.docunote.presentation.rendering.RenderMediaContext
import com.starpiece.docunote.presentation.rendering.RenderTarget
import com.starpiece.docunote.presentation.rendering.RenderingPipeline
import com.starpiece.docunote.presentation.rendering.ResolvedCropChrome
import com.starpiece.docunote.presentation.rendering.ResolvedHandleChrome
import com.starpiece.docunote.presentation.rendering.ShapeRenderer
import com.starpiece.docunote.presentation.rendering.StrokeRenderer
import com.starpiece.docunote.presentation.rendering.TextRenderer
import com.starpiece.docunote.testImageMedia

/**
 * RenderingFixtures.
 *
 * # 책임
 *
 * 본 파일은 [presentation/rendering/integration/] 영역의 통합 테스트가 사용할 fixture
 * (Mock sub-renderer / MockLayoutEngine / Document fixture builder) 를 단일 위치에 응집합니다.
 * `LayoutEngineV2Fixtures` 패턴과 동일한 위치 정책 (presentation Layer) 을
 * 따릅니다.
 *
 * 순수 no-op 대역은 이 파일 소관이 아닙니다 — 동거 파일
 * [com.starpiece.docunote.presentation.rendering.fixtures.NoOpRenderingPipeline] 이
 * 전 test 소스셋 공용(`compose/screens` 계열 가드 포함)으로 소유합니다. 본 파일은
 * spy(호출 카운트·결과 override)가 필요한 integration 시나리오 전용 fixture 만 담습니다.
 *
 * # 정책
 *
 * - **`Mock*` prefix**: spy 카운트 + 사용자 정의 결과 override 를 명시.
 * - **fixture builder 함수**: `buildXxxDocument(...)` / `buildXxxPage(...)` / `buildXxxOverlay(...)`
 *   네이밍 — 의도가 명시적.
 * - **단순화 정책**: invariant 만 만족하는 최소 구조. 통합 테스트 시나리오의 변별력만 검증
 *   가능하도록 경량 fixture 유지 (KISS / YAGNI).
 *
 * # 도메인 명명
 *
 * 약식 식별자 (`F`, `Fixture`) 사용 금지. Spec §11 의 도메인 명명 강제.
 *
 * @see com.starpiece.docunote.presentation.rendering.integration.RenderingPipelineIntegrationTest
 */
object RenderingFixtures {

    // ============================================================
    // RenderMediaContext fixture
    // ============================================================

    /**
     * 기본 [RenderMediaContext] (Screen / 320 dpi / dirtyRect null).
     * 통합 테스트의 시각 결과 검증과 무관한 매체 파라미터의 단일 default.
     */
    fun makeMediaContext(
        target: RenderTarget = RenderTarget.Screen,
        dpi: Float = 320f,
        dirtyRect: RectEMU? = null,
        reservedColor: ColorSpaceHint = ColorSpaceHint.SRGB
    ): RenderMediaContext = RenderMediaContext(
        target = target,
        dpi = dpi,
        dirtyRect = dirtyRect,
        reservedColor = reservedColor
    )

    // ============================================================
    // ContentArea fixture (A4 default)
    // ============================================================

    /**
     * A4 PageSettings.DEFAULT 의 contentArea (margins 적용 후) — fixture default.
     * - pageSize = A4 (7,560,000 × 10,692,000 EMU)
     * - margins = DEFAULT_40MM (1,440,000 EMU 사방)
     * - contentArea = (1_440_000, 1_440_000, 6_120_000, 9_252_000) EMU
     */
    val A4_CONTENT_AREA: RectEMU = RectEMU(
        left = 1_440_000,
        top = 1_440_000,
        right = 7_560_000 - 1_440_000,
        bottom = 10_692_000 - 1_440_000
    )

    // ============================================================
    // Document / Page / Paragraph builder
    // ============================================================

    /**
     * 단일 [PermanentPage] [Document] (paragraph N 개) 빌드.
     *
     * @param paragraphTexts 각 paragraph 의 단일 [Run.text]. 개수만큼 paragraph 생성.
     * @param overlays 페이지 [PermanentPage.overlays] (zOrder ascending 검증용 — 입력 순서 보존)
     * @return 단일 [PermanentPage] [Document]
     */
    fun buildSinglePagePermanentDocument(
        paragraphTexts: List<String> = listOf("para 0"),
        overlays: List<PageElement> = emptyList()
    ): Document {
        val page = PermanentPage(
            id = PageId.generate(),
            pageSettings = PageSettings.DEFAULT,
            overlays = overlays,
            flow = TextFlow(
                paragraphs = paragraphTexts.map { text ->
                    Paragraph(
                        id = ParagraphId.generate(),
                        format = ParagraphFormat(),
                        runs = listOf(
                            Run(
                                id = RunId.generate(),
                                text = text,
                                format = TextFormat()
                            )
                        )
                    )
                }
            )
        )
        return Document(
            id = DocumentId.generate(),
            pages = listOf(page),
            metadata = null
        )
    }

    /**
     * 다중 [PermanentPage] [Document] 빌드 (각 페이지 paragraph 1 개).
     *
     * @param pageCount 생성할 페이지 수
     * @return 다중 [PermanentPage] [Document]
     */
    fun buildMultiPermanentPageDocument(pageCount: Int): Document {
        val pages = (0 until pageCount).map { index ->
            PermanentPage(
                id = PageId.generate(),
                pageSettings = PageSettings.DEFAULT,
                overlays = emptyList(),
                flow = TextFlow(
                    paragraphs = listOf(
                        Paragraph(
                            id = ParagraphId.generate(),
                            format = ParagraphFormat(),
                            runs = listOf(
                                Run(
                                    id = RunId.generate(),
                                    text = "page $index",
                                    format = TextFormat()
                                )
                            )
                        )
                    )
                )
            )
        }
        return Document(
            id = DocumentId.generate(),
            pages = pages,
            metadata = null
        )
    }

    /**
     * [PermanentPage] + 자식 [EphemeralPage] chain [Document] — sealed 분기 / orphan 검증용.
     *
     * @param parentParagraphTexts 부모 PermanentPage 의 paragraph text 시퀀스
     * @param ephemeralFlowRange [EphemeralPage] 가 가리킬 viewport 슬라이스
     * @param parentOverlays 부모 페이지 overlays
     * @param ephemeralPageId 생성할 EphemeralPage 의 ID (orphan 시나리오에서 부모와 unlink 가능)
     * @param parentLinksEphemeral 부모 PermanentPage.ephemeralPageIds 에 본 EphemeralPage 를 link 할지 여부.
     *                             false 면 orphan 시나리오 (부모가 링크하지 않는 EphemeralPage 검증용).
     * @return PermanentPage + EphemeralPage 2 페이지 [Document]
     */
    fun buildPermanentPlusEphemeralDocument(
        parentParagraphTexts: List<String> = listOf("para 0", "para 1"),
        ephemeralFlowRange: FlowRange = FlowRange(
            startParaIndex = 0,
            startCharInPara = 0,
            endParaIndex = 1,
            endCharInPara = 0
        ),
        parentOverlays: List<PageElement> = emptyList(),
        ephemeralPageId: PageId = PageId.generate(),
        parentLinksEphemeral: Boolean = true
    ): Document {
        val parentPage = PermanentPage(
            id = PageId.generate(),
            pageSettings = PageSettings.DEFAULT,
            overlays = parentOverlays,
            flow = TextFlow(
                paragraphs = parentParagraphTexts.map { text ->
                    Paragraph(
                        id = ParagraphId.generate(),
                        format = ParagraphFormat(),
                        runs = listOf(
                            Run(
                                id = RunId.generate(),
                                text = text,
                                format = TextFormat()
                            )
                        )
                    )
                }
            ),
            ephemeralPageIds = if (parentLinksEphemeral) listOf(ephemeralPageId) else emptyList()
        )
        val ephemeralPage = EphemeralPage(
            id = ephemeralPageId,
            pageSettings = PageSettings.DEFAULT,
            overlays = emptyList(),  // I-EP1: EphemeralPage overlays 항상 empty
            flowRange = ephemeralFlowRange
        )
        return Document(
            id = DocumentId.generate(),
            pages = listOf(parentPage, ephemeralPage),
            metadata = null
        )
    }

    // ============================================================
    // Overlay builder (StrokeElement / ShapeElement / ImageElement)
    // ============================================================

    /**
     * [StrokeElement] 단순 fixture — bounds 와 zOrder 만 변별력 입력.
     *
     * @param zOrder zOrder ascending 정렬 검증용
     * @param bounds page-local EMU bounds (default = (0, 0, 1000, 1000))
     * @return 최소 invariant 만족 [StrokeElement]
     */
    fun buildStrokeOverlay(
        zOrder: Int = 0,
        bounds: RectEMU = RectEMU(left = 0, top = 0, right = 1000, bottom = 1000)
    ): StrokeElement = StrokeElement(
        id = ElementId.generate(),
        bounds = bounds,
        zOrder = zOrder,
        penType = PenType.PEN,
        color = 0xFF000000.toInt(),
        baseWidth = 1.0f,
        points = listOf(
            StrokePoint(x = bounds.left, y = bounds.top, pressure = 1.0f, timestamp = 0L),
            StrokePoint(x = bounds.right, y = bounds.bottom, pressure = 1.0f, timestamp = 1L)
        )
    )

    /**
     * [ShapeElement] 단순 fixture — RECTANGLE 시각 단순 도형.
     *
     * @param zOrder zOrder ascending 정렬 검증용
     * @param bounds page-local EMU bounds
     */
    fun buildShapeOverlay(
        zOrder: Int = 0,
        bounds: RectEMU = RectEMU(left = 0, top = 0, right = 1000, bottom = 1000)
    ): ShapeElement = ShapeElement(
        id = ElementId.generate(),
        bounds = bounds,
        zOrder = zOrder,
        shapeType = ShapeType.RECTANGLE,
        geometry = ShapeGeometry(
            vertices = listOf(
                PointEMU(x = bounds.left, y = bounds.top),
                PointEMU(x = bounds.right, y = bounds.bottom)
            )
        ),
        style = ShapeStyle.DEFAULT
    )

    /**
     * [ImageElement] 단순 fixture — referenceKey 기반.
     *
     * @param zOrder zOrder ascending 정렬 검증용
     * @param bounds page-local EMU bounds
     */
    fun buildImageOverlay(
        zOrder: Int = 0,
        bounds: RectEMU = RectEMU(left = 0, top = 0, right = 1000, bottom = 1000)
    ): ImageElement = ImageElement(
        id = ElementId.generate(),
        bounds = bounds,
        zOrder = zOrder,
        media = testImageMedia("media/img-${ElementId.generate().raw}.png"),
        mimeType = "image/png"
    )

    // ============================================================
    // Mock Sub-renderer (spy 카운트)
    // ============================================================

    /**
     * Spy [TextRenderer] — `renderParagraph` 호출 카운트와 마지막 인자 보존.
     *
     * [renderedParagraphIds] 는 호출된 순서대로의 paragraph 정체성 기록이다 — 호출
     * **개수**만으로는 "몇 번 그렸는가" 만 알 수 있고 "어느 paragraph 를 그렸는가" 는 알 수
     * 없어, 잘못된 paragraph 를 그리면서 개수만 맞는 false-green 을 통과시킬 수 있다.
     * 정체성까지 단정해야 하는 테스트는 이 목록을 사용한다.
     */
    open class MockTextRenderer : TextRenderer {
        var callCount: Int = 0
            private set
        var lastParagraphTopPageLocal: PointEMU? = null
            private set
        val paragraphTopHistory: MutableList<PointEMU> = mutableListOf()
        val renderedParagraphIds: MutableList<ParagraphId> = mutableListOf()

        override fun renderParagraph(
            canvas: Canvas,
            paragraph: Paragraph,
            lineLayout: ParagraphLineLayout,
            visibleLines: IntRange,
            paragraphTopPageLocal: PointEMU,
            mediaContext: RenderMediaContext
        ) {
            callCount++
            lastParagraphTopPageLocal = paragraphTopPageLocal
            paragraphTopHistory.add(paragraphTopPageLocal)
            renderedParagraphIds.add(paragraph.id)
        }

        fun reset() {
            callCount = 0
            lastParagraphTopPageLocal = null
            paragraphTopHistory.clear()
            renderedParagraphIds.clear()
        }
    }

    /**
     * Spy [StrokeRenderer] — render 호출 카운트와 호출 순서 보존.
     */
    open class MockStrokeRenderer : StrokeRenderer {
        var callCount: Int = 0
            private set
        val callHistory: MutableList<StrokeElement> = mutableListOf()

        override fun render(
            canvas: Canvas,
            element: StrokeElement,
            mediaContext: RenderMediaContext
        ) {
            callCount++
            callHistory.add(element)
        }

        fun reset() {
            callCount = 0
            callHistory.clear()
        }
    }

    /**
     * Spy [ShapeRenderer] — render 호출 카운트와 호출 순서 보존.
     */
    class MockShapeRenderer : ShapeRenderer {
        var callCount: Int = 0
            private set
        val callHistory: MutableList<ShapeElement> = mutableListOf()

        /** invalidatePath 호출로 무효화된 id 기록 (멱등성 검증용). */
        val invalidatedIds: MutableList<ElementId> = mutableListOf()

        override fun render(
            canvas: Canvas,
            element: ShapeElement,
            mediaContext: RenderMediaContext,
            strokeWidthMarginPt: Float
        ) {
            callCount++
            callHistory.add(element)
        }

        override fun renderLiveShape(
            canvas: Canvas,
            type: ShapeType,
            start: PointEMU,
            end: PointEMU,
            style: ShapeStyle
        ) {
            // no-op for testing
        }

        override fun renderHandles(canvas: Canvas, element: ShapeElement, chrome: ResolvedHandleChrome) {
            // no-op for testing
        }

        override fun invalidatePath(id: ElementId) {
            invalidatedIds.add(id)
        }

        fun reset() {
            callCount = 0
            callHistory.clear()
            invalidatedIds.clear()
        }
    }

    /**
     * Spy [ImageRenderer] — render 호출 카운트와 호출 순서 보존.
     */
    class MockImageRenderer : ImageRenderer {
        var callCount: Int = 0
            private set
        val callHistory: MutableList<ImageElement> = mutableListOf()

        override fun render(
            canvas: Canvas,
            element: ImageElement,
            mediaContext: RenderMediaContext
        ) {
            callCount++
            callHistory.add(element)
        }

        override fun renderHandles(canvas: Canvas, element: ImageElement, chrome: ResolvedHandleChrome) {
            // no-op for testing
        }

        override fun renderCropPreview(
            canvas: Canvas,
            element: ImageElement,
            mediaContext: RenderMediaContext,
            cropChrome: ResolvedCropChrome
        ) {
            // no-op for testing
        }

        fun reset() {
            callCount = 0
            callHistory.clear()
        }
    }

    /**
     * Spy [BackgroundRenderer] — render 호출 카운트 보존.
     */
    open class MockBackgroundRenderer : BackgroundRenderer {
        var callCount: Int = 0
            private set
        val callHistory: MutableList<PageSettings> = mutableListOf()

        override fun render(
            canvas: Canvas,
            pageSettings: PageSettings,
            mediaContext: RenderMediaContext
        ) {
            callCount++
            callHistory.add(pageSettings)
        }

        fun reset() {
            callCount = 0
            callHistory.clear()
        }
    }

    /**
     * Spy [PageRenderer] — render 호출 카운트와 인자 시퀀스 보존.
     */
    class MockPageRenderer : PageRenderer {
        var callCount: Int = 0
            private set
        data class Call(
            val canvas: Canvas,
            val document: Document,
            val page: com.starpiece.docunote.domain.document.model.Page,
            val mediaContext: RenderMediaContext,
            val skipElementIds: Set<com.starpiece.docunote.domain.document.model.ElementId>
        )
        val callHistory: MutableList<Call> = mutableListOf()

        override fun render(
            canvas: Canvas,
            document: Document,
            page: com.starpiece.docunote.domain.document.model.Page,
            mediaContext: RenderMediaContext,
            skipElementIds: Set<com.starpiece.docunote.domain.document.model.ElementId>
        ) {
            callCount++
            callHistory.add(Call(canvas, document, page, mediaContext, skipElementIds))
        }

        fun reset() {
            callCount = 0
            callHistory.clear()
        }
    }

    /**
     * Spy [RenderingPipeline] — 4 진입점 각각 호출 카운트 보존.
     */
    class MockRenderingPipeline : RenderingPipeline {
        var renderPageCallCount: Int = 0
            private set
        var renderDocumentCallCount: Int = 0
            private set
        var renderViewportCallCount: Int = 0
            private set
        var invalidateAllCachesCallCount: Int = 0
            private set

        override fun renderPage(
            canvas: Canvas,
            document: Document,
            page: com.starpiece.docunote.domain.document.model.Page,
            mediaContext: RenderMediaContext
        ) {
            renderPageCallCount++
        }

        override fun renderDocument(
            document: Document,
            mediaContext: RenderMediaContext,
            onPageBegin: (page: com.starpiece.docunote.domain.document.model.Page, pageIndex: Int) -> Canvas,
            onPageEnd: (page: com.starpiece.docunote.domain.document.model.Page, pageIndex: Int) -> Unit
        ) {
            renderDocumentCallCount++
            // onPageBegin / onPageEnd 람다 자체 검증을 위해 호출자가 mock 인 경우 페이지 순회 simulation 가능.
            document.pages.forEachIndexed { index, page ->
                onPageBegin(page, index)
                onPageEnd(page, index)
            }
        }

        override fun renderViewport(
            canvas: Canvas,
            document: Document,
            viewportPages: List<PageViewport>,
            mediaContext: RenderMediaContext,
            skipElementIds: Set<com.starpiece.docunote.domain.document.model.ElementId>
        ) {
            renderViewportCallCount++
        }

        override fun invalidateAllCaches() {
            invalidateAllCachesCallCount++
        }

        fun reset() {
            renderPageCallCount = 0
            renderDocumentCallCount = 0
            renderViewportCallCount = 0
            invalidateAllCachesCallCount = 0
        }
    }

    // ============================================================
    // Mock LayoutEngine — mockk relaxed helper
    // ============================================================

    /**
     * mockk relaxed [LayoutEngine] 빌드 — `computeContentArea` / `getLineLayout` /
     * `computePageTextSlice` 를 stub.
     *
     * # 책임
     *
     * 통합 테스트는 [DefaultPageRenderer] 가 [LayoutEngine.computeContentArea] /
     * [LayoutEngine.getLineLayout] / [LayoutEngine.computePageTextSlice] 만 호출함을
     * 가정합니다. 다른 메서드는 통합 테스트 영역 외이므로 mockk relaxed 가 자동 stub 합니다.
     *
     * # 단순화 정책
     *
     * - [computeContentArea] = 항상 [contentArea] 반환 ([A4_CONTENT_AREA] default).
     * - [getLineLayout] = `returnNullForLineLayout = true` 면 null, 아니면 [lineLayout] 반환
     *   ([simpleLineLayout] default).
     * - [computePageTextSlice] = 대상 page 의 종류에 따라 **fit 절단 없이** 전체를 슬라이스로
     *   싣는다 — PermanentPage 는 `flow.paragraphs` 전체, EphemeralPage 는 `flowRange` 의
     *   paragraph-level 슬라이스(char-level 절단 없음, endCharInPara>0 이면 그 paragraph
     *   포함) 전체를 entry 화한다. fit 이 어디서 걸치는지의 정직성은 이 fixture 의 관심사가
     *   아니다(그건 `DefaultPageRendererAutoCreationParityTest` 소관) — 본 fixture 는
     *   background/dirtyRect/overlay 등 slice 산출과 무관한 통합 흐름을 검증하는 통합
     *   테스트의 입력을 제공하는 용도다. 각 entry 의 `visibleLines` 는 `lineLayout` 전체
     *   구간, `topYInContent` 는 `lineLayout.totalHeight` 단순 누적(스페이싱 0 가정).
     * - orphan EphemeralPage(부모 미발견) 는 `null` 반환.
     *
     * # 사용 예
     *
     * ```kotlin
     * val mockLayoutEngine = RenderingFixtures.buildMockLayoutEngine()
     * val pageRenderer = DefaultPageRenderer(layoutEngine = mockLayoutEngine, ...)
     * pageRenderer.render(canvas, document, page, mediaContext)
     * verify { mockLayoutEngine.getLineLayout(any(), any(), any()) }
     * ```
     *
     * @param contentArea [computeContentArea] 가 반환할 contentArea (default = [A4_CONTENT_AREA]).
     * @param lineLayout [getLineLayout] 가 반환할 ParagraphLineLayout (default = [simpleLineLayout]).
     * @param returnNullForLineLayout `true` 면 [getLineLayout] 가 null 반환 (cache miss 시나리오).
     */
    fun buildMockLayoutEngine(
        contentArea: RectEMU = A4_CONTENT_AREA,
        lineLayout: ParagraphLineLayout = simpleLineLayout(),
        returnNullForLineLayout: Boolean = false
    ): LayoutEngine {
        val engine = io.mockk.mockk<LayoutEngine>(relaxed = true)
        io.mockk.every { engine.computeContentArea(any()) } returns contentArea
        io.mockk.every { engine.getLineLayout(any(), any<ParagraphId>(), any()) } returns
            if (returnNullForLineLayout) null else lineLayout
        io.mockk.every { engine.computePageTextSlice(any(), any()) } answers {
            val document = firstArg<Document>()
            val pageIdRaw = secondArg<String>()
            val page = document.pages.firstOrNull { it.id.raw == pageIdRaw }
            when (page) {
                is PermanentPage -> fullSlice(page.id, page.id, page.flow.paragraphs, lineLayout)
                is EphemeralPage -> {
                    val parent = document.pages.filterIsInstance<PermanentPage>()
                        .firstOrNull { page.id in it.ephemeralPageIds }
                    if (parent == null) {
                        null
                    } else {
                        val fr = page.flowRange
                        val endIdx = (if (fr.endCharInPara > 0) fr.endParaIndex + 1 else fr.endParaIndex)
                            .coerceAtMost(parent.flow.paragraphs.size)
                        val startIdx = fr.startParaIndex.coerceIn(0, endIdx)
                        fullSlice(
                            pageId = page.id,
                            ownerId = parent.id,
                            paragraphs = parent.flow.paragraphs.subList(startIdx, endIdx),
                            lineLayout = lineLayout,
                            baseIndex = startIdx
                        )
                    }
                }
                else -> null
            }
        }
        return engine
    }

    /**
     * [paragraphs] 전체를 [lineLayout] 전 구간(`visibleLines = 0..lastIndex`)으로 절단 없이
     * 싣는 [PageTextSlice] — [buildMockLayoutEngine] 전용 단순 fixture 조립 (spaceBefore/
     * spaceAfter 는 0 가정, `lineLayout.totalHeight` 단순 누적).
     *
     * [ParagraphSliceEntry.paraIndex] 의 계약은 "owner `PermanentPage.flow.paragraphs` 안
     * 0-based **절대** index" 다 (`PageTextSlice` KDoc). `EphemeralPage` 호출부는 owner 의
     * `flow.paragraphs` 를 `subList(startIdx, endIdx)` 로 잘라 [paragraphs] 로 넘기므로,
     * [baseIndex] (= `startIdx`) 를 더해야 절대 index 가 복원된다. `PermanentPage` 호출부는
     * [paragraphs] 가 이미 owner 자신의 전체 목록이므로 [baseIndex] 기본값 0 을 그대로 쓴다.
     */
    private fun fullSlice(
        pageId: PageId,
        ownerId: PageId,
        paragraphs: List<Paragraph>,
        lineLayout: ParagraphLineLayout,
        baseIndex: Int = 0
    ): PageTextSlice {
        var y = 0L
        val entries = paragraphs.mapIndexed { index, paragraph ->
            val entry = ParagraphSliceEntry(
                paraIndex = baseIndex + index,
                paragraphId = paragraph.id,
                visibleLines = 0..lineLayout.lines.lastIndex,
                topYInContent = y,
                partialHeight = lineLayout.totalHeight
            )
            y += lineLayout.totalHeight
            entry
        }
        return PageTextSlice(pageId = pageId, ownerPermanentPageId = ownerId, entries = entries)
    }

    /**
     * 단순 [ParagraphLineLayout] fixture — 1-line, 시각 정합 검증용 최소 구조.
     */
    fun simpleLineLayout(
        lineHeight: Long = 240_000L,
        baselineOffset: Long = 200_000L,
        width: Long = 200_000L,
        paragraphId: String = ParagraphId.generate().raw,
        endCharOffset: Int = 0
    ): ParagraphLineLayout = ParagraphLineLayout(
        paragraphId = paragraphId,
        lines = listOf(
            LineInfo(
                lineIndex = 0,
                segments = emptyList(),
                lineHeight = lineHeight,
                baselineOffset = baselineOffset,
                width = width,
                endCharOffset = endCharOffset
            )
        ),
        totalHeight = lineHeight
    )
}
