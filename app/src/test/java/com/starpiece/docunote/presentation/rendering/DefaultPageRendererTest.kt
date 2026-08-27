package com.starpiece.docunote.presentation.rendering

import android.graphics.Canvas
import android.graphics.Path
import android.graphics.Rect
import android.graphics.RectF
import com.google.common.truth.Truth.assertThat
import com.starpiece.docunote.BaseTest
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
import com.starpiece.docunote.domain.shape.model.ShapeGeometry
import com.starpiece.docunote.domain.shape.model.ShapeStyle
import com.starpiece.docunote.domain.shape.model.ShapeType
import com.starpiece.docunote.domain.layout.model.LineInfo
import com.starpiece.docunote.domain.layout.model.ParagraphLineLayout
import com.starpiece.docunote.domain.layout.model.PointEMU
import com.starpiece.docunote.domain.layout.model.RectEMU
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

/**
 * [DefaultPageRenderer] 단위 테스트.
 *
 * # 검증 매트릭스 (DPR-1 ~ DPR-12)
 *
 * | ID | 시나리오 | 검증 |
 * |:-:|---|---|
 * | **DPR-1** | 합성 순서 (Background → TextFlow → Overlays) 결정론 | mockk verifyOrder |
 * | **DPR-2** | PermanentPage TextFlow — flow.paragraphs 전체 렌더 | TextRenderer 호출 수 |
 * | **DPR-3** | PermanentPage 누적 Y advance (paragraph 간) | paragraphTopPageLocal Y 정합 |
 * | **DPR-4** | EphemeralPage — 부모 PermanentPage lookup 후 viewport slice | TextRenderer paragraph 수 |
 * | **DPR-5** | EphemeralPage orphan → RenderingException throw | UDQ-3 = C |
 * | **DPR-6** | overlays zOrder ascending 정렬 | StrokeRenderer / ShapeRenderer 호출 순서 |
 * | **DPR-7** | overlays 같은 zOrder 안정 tiebreaker (list 순서) | sortedBy stable sort |
 * | **DPR-8** | StrokeElement / ShapeElement / ImageElement 분배 정합 | 5 sub-renderer 분배 |
 * | **DPR-9** | dirtyRect culling — paragraph 미교차 skip + 누적 advance 정확 | TextRenderer 호출 수 |
 * | **DPR-10** | dirtyRect culling — overlay 미교차 skip | StrokeRenderer 호출 수 |
 * | **DPR-11** | Background fallback 호출 (Plain — UDQ-2) | BackgroundRenderer.render 호출 |
 * | **DPR-12** | LineLayout cache miss → paragraph skip (호출자 책임 정책) | TextRenderer 호출 0 |
 *
 * # 격리 / 검증 전략
 *
 * - 5 sub-renderer + LayoutEngine 모두 mockk relaxed mock — 각 호출 인자 / 호출 수 검증.
 * - LayoutEngine.computeContentArea / getLineLayout 는 stub return — Renderer 의 위임
 *   책임만 검증 (LayoutEngine 동작 자체는 별도 영역).
 * - [Document] / [Page] / [PageElement] 는 실제 도메인 인스턴스 — sealed 분기 자연 정합.
 *
 * @see DefaultPageRenderer
 * @see PageRenderer
 */
@RunWith(RobolectricTestRunner::class)
@Config(manifest = Config.NONE, sdk = [33])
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

    /** A4 PageSettings 기본 contentArea (margins 적용 후). */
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

        // computeContentArea 기본 stub — A4 contentArea 반환
        every { layoutEngine.computeContentArea(any()) } returns contentArea

        // getLineLayout 의 registry-based stub.
        // MockK 의 inline value class 우회 (위 lineLayoutRegistry docstring 참조).
        lineLayoutRegistry.clear()
        every { layoutEngine.getLineLayout(any(), any(), any()) } answers {
            val invokedParagraphIdRaw = secondArg<String>()
            lineLayoutRegistry[invokedParagraphIdRaw]
        }
    }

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
        val mediaContext = makeMediaContext()

        pageRenderer.render(canvas, document, page, mediaContext)

        verifyOrder {
            backgroundRenderer.render(canvas, page.pageSettings, mediaContext)
            textRenderer.renderParagraph(canvas, any(), any(), any(), any(), mediaContext)
            strokeRenderer.render(canvas, strokeElement, mediaContext)
        }
    }

    /**
     * DPR-2: PermanentPage 의 [TextFlow.paragraphs] 전체에 대해 [TextRenderer.renderParagraph]
     * 가 N 회 호출된다 (3 paragraph → 3 회).
     */
    @Test
    fun dpr2_permanentPage_rendersAllParagraphs() {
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
        val mediaContext = makeMediaContext()

        pageRenderer.render(canvas, document, page, mediaContext)

        verify(exactly = 3) {
            textRenderer.renderParagraph(canvas, any(), any(), any(), any(), mediaContext)
        }
    }

    /**
     * DPR-3: paragraph 누적 Y advance — 첫 paragraph 의 top = contentArea.top,
     * 두 번째 paragraph 의 top = contentArea.top + lineLayout[0].totalHeight.
     */
    @Test
    fun dpr3_paragraphAccumulatedY_advance_byTotalHeight() {
        val canvas = mockk<Canvas>(relaxed = true)
        val para0Id = ParagraphId.generate()
        val para1Id = ParagraphId.generate()
        val para0Height = 360_000L
        val para1Height = 720_000L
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
        stubLineLayout(para0Id, totalHeight = para0Height)
        stubLineLayout(para1Id, totalHeight = para1Height)
        val mediaContext = makeMediaContext()

        pageRenderer.render(canvas, document, page, mediaContext)

        // capture-based 검증.
        // MockK 의 `eq(PointEMU(...))` 매칭은 `verify(exactly = 1)` per pattern 으로 cover 가능
        // 하지만 paragraphTopPageLocal 의 누적 advance 결정론을 검증하려면 호출 순서가 중요하다.
        // capture 리스트로 두 호출의 paragraphTopPageLocal 을 순서대로 받아 invariant 검증.
        // 첫 paragraph: (contentArea.left, contentArea.top) — accumulatedY = 0
        // 두 번째 paragraph: (contentArea.left, contentArea.top + para0Height) — accumulatedY = para0Height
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
            PointEMU(contentArea.left, contentArea.top + para0Height)
        )
    }

    /**
     * DPR-4: EphemeralPage — 부모 [PermanentPage] lookup 후 [FlowRange] 가 가리키는
     * paragraph 슬라이스만 렌더 (`endCharInPara == 0` 자연 정렬 케이스).
     */
    @Test
    fun dpr4_ephemeralPage_lookupParent_andRenderViewportSlice() {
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
            // viewport: 두 번째 paragraph 만 가리킴 (paragraph 1 의 시작 ~ paragraph 2 의 시작)
            flowRange = FlowRange(
                startParaIndex = 1,
                startCharInPara = 0,
                endParaIndex = 2,
                endCharInPara = 0
            )
        )
        val document = Document(DocumentId.generate(), listOf(parentPage, ephemeralPage), null)
        paragraphIds.forEach { stubLineLayout(it, totalHeight = 360_000) }
        val mediaContext = makeMediaContext()

        pageRenderer.render(canvas, document, ephemeralPage, mediaContext)

        // viewport 슬라이스 = paragraphs[1, 2) = 1 paragraph 만 렌더
        verify(exactly = 1) {
            textRenderer.renderParagraph(canvas, any(), any(), any(), any(), mediaContext)
        }
    }

    /**
     * DPR-4 보강: EphemeralPage `endCharInPara > 0` 케이스 — paragraph 가 페이지에 걸친 경우
     * `endParaIndex` 위치 paragraph 도 포함한 슬라이스를 렌더한다.
     */
    @Test
    fun dpr4b_ephemeralPage_endCharInParaPositive_includesEndParagraph() {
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
            // viewport: paragraph 0 부터 paragraph 1 일부 (endCharInPara > 0)
            flowRange = FlowRange(
                startParaIndex = 0,
                startCharInPara = 0,
                endParaIndex = 1,
                endCharInPara = 2
            )
        )
        val document = Document(DocumentId.generate(), listOf(parentPage, ephemeralPage), null)
        paragraphIds.forEach { stubLineLayout(it, totalHeight = 360_000) }
        val mediaContext = makeMediaContext()

        pageRenderer.render(canvas, document, ephemeralPage, mediaContext)

        // endCharInPara > 0 → paragraph[0], paragraph[1] 두 개 렌더
        verify(exactly = 2) {
            textRenderer.renderParagraph(canvas, any(), any(), any(), any(), mediaContext)
        }
    }

    /**
     * DPR-5: orphan EphemeralPage (부모 PermanentPage 미발견) → [RenderingException] throw.
     *
     * Document.pages 에 포함되지 않은 [EphemeralPage] 인스턴스를 [render] 에 직접 전달하여
     * [findParentPermanentPage] 의 null 반환을 강제한다 (UDQ-3 = C selective catch 정책).
     *
     * # save/restore 균형 (P8)
     *
     * throw 는 텍스트 블록(`withClip`) 안에서 발생한다 — `withClip` 의 `finally` 가 텍스트
     * 블록의 `restore` 를 보장하고 예외가 전파되며, element 블록은 열리지 않는다. 즉
     * `canvas.save()` 와 `canvas.restore()` 는 정확히 1 회씩만 호출된다.
     *
     * # pre-fix RED
     *
     * 216 이전 코드는 단일 `canvas.save()` 뒤 orphan 경로가 try 없이 throw 로 이탈해
     * `canvas.restore()` 가 실행되지 않았다 — `restore` verify(exactly=1) 가 0 회로 실패한다.
     */
    @Test
    fun dpr5_ephemeralPage_orphan_throwsRenderingException() {
        val canvas = mockk<Canvas>(relaxed = true)
        // Document 안 PermanentPage 가 EphemeralPage 의 부모로 등록되지 않은 케이스
        val unrelatedPage = PermanentPage(
            id = PageId.generate(),
            pageSettings = PageSettings.DEFAULT,
            overlays = emptyList(),
            flow = TextFlow(paragraphs = listOf(makeParagraph(ParagraphId.generate(), "p"))),
            ephemeralPageIds = emptyList()  // EphemeralPage 가 부모에 등록 안 됨
        )
        val orphanEphemeralPage = EphemeralPage(
            id = PageId.generate(),
            pageSettings = PageSettings.DEFAULT,
            overlays = emptyList(),
            flowRange = FlowRange(0, 0, 1, 0)
        )
        // Document 에 두 페이지를 모두 등록 — 단, ephemeralPageIds 에는 등록되지 않아 orphan
        val document = Document(
            id = DocumentId.generate(),
            pages = listOf(unrelatedPage, orphanEphemeralPage),
            metadata = null
        )
        val mediaContext = makeMediaContext()

        val exception = assertThrows(RenderingException::class.java) {
            pageRenderer.render(canvas, document, orphanEphemeralPage, mediaContext)
        }
        assertThat(exception.message).contains("Orphan EphemeralPage")
        assertThat(exception.message).contains(orphanEphemeralPage.id.raw)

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
     * DPR-CLIP-1: PermanentPage 의 clip 은 텍스트(contentArea) → element(page bounds) 순
     * 정확히 2블록이다 — extent 리터럴 + 순서 4성질(P13) 을 모두 단언한다.
     *
     * # pre-fix RED
     *
     * 216 이전 코드는 clipRect 를 contentArea 1 회만 호출한다 — `hasSize(2)` 가 실패하고
     * 순서 성질 ①③ 도 둘째 clip 부재로 성립하지 않는다.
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
        // dpi=72f 명시 — CTG(CanvasThumbnailGeneratorTest) 와 동일 좌표계로 리터럴 상호 대조.
        val mediaContext = makeMediaContext(dpi = 72f)
        val log = attachClipEventLog(canvas)

        pageRenderer.render(canvas, document, page, mediaContext)

        // (a) extent — [0] 텍스트(contentArea) / [1] element(page bounds, A4 non-swap).
        assertThat(log.clipRects).hasSize(2)
        val textClip = log.clipRects[0]
        assertThat(textClip.left).isWithin(0.01f).of(113.3858f)
        assertThat(textClip.top).isWithin(0.01f).of(113.3858f)
        assertThat(textClip.right).isWithin(0.01f).of(481.8898f)
        assertThat(textClip.bottom).isWithin(0.01f).of(728.5039f)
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
     * DPR-CLIP-2: 경계를 가로지르는 paragraph (`endCharInPara > 0` EphemeralPage 슬라이스,
     * dpr4b 와 동일 fixture) 에서도 텍스트는 여전히 블록 1(contentArea) 안에서 그려진다
     * (AC2 — 텍스트 비회귀).
     *
     * # pre-fix RED
     *
     * `hasSize(2)` 가 216 이전 1 회로 실패한다.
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
        val mediaContext = makeMediaContext(dpi = 72f)
        val log = attachClipEventLog(canvas)

        pageRenderer.render(canvas, document, ephemeralPage, mediaContext)

        assertThat(log.clipRects).hasSize(2)
        val textClip = log.clipRects[0]
        assertThat(textClip.left).isWithin(0.01f).of(113.3858f)
        assertThat(textClip.top).isWithin(0.01f).of(113.3858f)
        assertThat(textClip.right).isWithin(0.01f).of(481.8898f)
        assertThat(textClip.bottom).isWithin(0.01f).of(728.5039f)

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
        val mediaContext = makeMediaContext()

        pageRenderer.render(canvas, document, page, mediaContext)

        verify(exactly = 1) { strokeRenderer.render(canvas, stroke, mediaContext) }
        verify(exactly = 1) { shapeRenderer.render(canvas, shape, mediaContext) }
        verify(exactly = 1) { imageRenderer.render(canvas, image, mediaContext) }
    }

    /**
     * DPR-9: dirtyRect culling — paragraph 가 dirtyRect 와 미교차 시 [TextRenderer] 호출
     * skip + 누적 Y advance 는 정확히 진행 (후속 paragraph 배치 정합).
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

        // dirtyRect = 첫 paragraph 만 포함 (top = contentArea.top, height = paraHeight - 10)
        val dirtyRect = RectEMU(
            left = contentArea.left,
            top = contentArea.top,
            right = contentArea.right,
            bottom = contentArea.top + paraHeight - 10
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
            bounds = RectEMU(0, 0, 100_000, 100_000)
        )
        // Overlay B: 우하단 영역 (dirtyRect 와 미교차)
        val overlayB = makeStrokeElement(
            id = "b",
            zOrder = 1,
            bounds = RectEMU(5_000_000, 5_000_000, 5_100_000, 5_100_000)
        )
        val page = PermanentPage(
            id = PageId.generate(),
            pageSettings = PageSettings.DEFAULT,
            overlays = listOf(overlayA, overlayB),
            flow = TextFlow(paragraphs = emptyList())
        )
        val document = Document(DocumentId.generate(), listOf(page), null)

        // dirtyRect = 좌상단 (0..200_000, 0..200_000) — overlayA 포함, overlayB 미교차
        val dirtyRect = RectEMU(0, 0, 200_000, 200_000)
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
        val mediaContext = makeMediaContext()

        // skipElementIds 미전달 → default emptySet() — renderPage / renderDocument 경로 정합.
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
        // 결과 null 반환 (cache miss 시뮬레이션).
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
        reservedColor = ColorSpaceHint.SRGB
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
            lineHeight = totalHeight,
            baselineOffset = (totalHeight * 0.8).toLong(),
            width = 0L,
            endCharOffset = 0
        )
        val lineLayout = ParagraphLineLayout(
            paragraphId = paragraphId.raw,
            lines = listOf(singleLine),
            totalHeight = totalHeight
        )
        // registry 등록 (stub 은 [setUp] 의 단일 stub).
        // MockK + inline value class 호환성 우회 (위 [lineLayoutRegistry] docstring 참조).
        lineLayoutRegistry[paragraphId.raw] = lineLayout
    }

    private fun makeStrokeElement(
        id: String,
        zOrder: Int,
        bounds: RectEMU = RectEMU(0, 0, 100_000, 100_000)
    ): StrokeElement = StrokeElement(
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
        bounds: RectEMU = RectEMU(0, 0, 100_000, 100_000)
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
        bounds: RectEMU = RectEMU(0, 0, 100_000, 100_000)
    ): ImageElement = ImageElement(
        id = ElementId(id),
        bounds = bounds,
        zOrder = zOrder,
        referenceKey = "media/$id.png",
        mimeType = "image/png"
    )
}
