package com.starpiece.docunote.presentation.rendering

import android.graphics.Canvas
import com.google.common.truth.Truth.assertThat
import com.starpiece.docunote.BaseTest
import com.starpiece.docunote.domain.document.model.Document
import com.starpiece.docunote.domain.document.model.DocumentId
import com.starpiece.docunote.domain.document.model.FlowRange
import com.starpiece.docunote.domain.document.model.EphemeralPage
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
import io.mockk.mockk
import io.mockk.verify
import io.mockk.verifyOrder
import io.mockk.verifySequence
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * [RenderingPipelineImpl] 단위 테스트.
 *
 * # 검증 매트릭스 (RPI-1 ~ RPI-5)
 *
 * | ID | 시나리오 | 검증 |
 * |:-:|---|---|
 * | **RPI-1** | `renderPage` 위임 | [PageRenderer.render] 1 회 호출 + 인자 정합 |
 * | **RPI-2** | `renderDocument` 페이지 순회 | [PageRenderer.render] N 회 호출 + onPageBegin / onPageEnd 순서 |
 * | **RPI-3** | `renderViewport` 가시 페이지만 | [PageRenderer.render] 가시 페이지 수만큼 호출 |
 * | **RPI-4** | `invalidateAllCaches` no-op | exception 0 + 동작 확인 |
 * | **RPI-5** | `renderDocument` 빈 Document | [PageRenderer.render] 0 회 호출 |
 *
 * # 격리 / 검증 전략
 *
 * - [PageRenderer] 는 mockk relaxed mock — 본 클래스의 위임 책임만 검증한다.
 * - [Document] / [Page] 는 실제 도메인 인스턴스 (mock 안 함) — sealed 분기 자연 정합 검증.
 * - [Canvas] 는 mockk relaxed (Robolectric 환경, Canvas 생성 비용 회피).
 *
 * @see RenderingPipelineImpl
 * @see PageRenderer
 */
@RunWith(RobolectricTestRunner::class)
@Config(manifest = Config.NONE, sdk = [33])
class RenderingPipelineImplTest : BaseTest() {

    private lateinit var pageRenderer: PageRenderer
    private lateinit var pipeline: RenderingPipelineImpl

    @Before
    fun setUp() {
        pageRenderer = mockk(relaxed = true)
        pipeline = RenderingPipelineImpl(pageRenderer)
    }

    /**
     * RPI-1: `renderPage` 는 [PageRenderer.render] 로 단순 위임한다 (인자 그대로 전달).
     */
    @Test
    fun rpi1_renderPage_delegatesToPageRenderer_withSameArgs() {
        val canvas = mockk<Canvas>(relaxed = true)
        val document = buildSinglePagePermanentDocument()
        val page = document.pages.first()
        val mediaContext = makeMediaContext()

        pipeline.renderPage(canvas, document, page, mediaContext)

        verify(exactly = 1) {
            pageRenderer.render(canvas, document, page, mediaContext)
        }
    }

    /**
     * RPI-2: `renderDocument` 는 모든 페이지에 대해 [PageRenderer.render] 를 호출하며,
     * onPageBegin → render → onPageEnd 순서를 결정론적으로 유지한다.
     */
    @Test
    fun rpi2_renderDocument_iteratesAllPages_inOrder() {
        val document = buildTwoPagePermanentDocument()
        val mediaContext = makeMediaContext()
        val canvas0 = mockk<Canvas>(relaxed = true)
        val canvas1 = mockk<Canvas>(relaxed = true)

        val onBeginCalls = mutableListOf<Pair<Page, Int>>()
        val onEndCalls = mutableListOf<Pair<Page, Int>>()

        pipeline.renderDocument(
            document = document,
            mediaContext = mediaContext,
            onPageBegin = { page, index ->
                onBeginCalls += page to index
                if (index == 0) canvas0 else canvas1
            },
            onPageEnd = { page, index ->
                onEndCalls += page to index
            }
        )

        // 페이지 순서 (0, 1) 정합
        assertThat(onBeginCalls).hasSize(2)
        assertThat(onBeginCalls[0].second).isEqualTo(0)
        assertThat(onBeginCalls[1].second).isEqualTo(1)
        assertThat(onEndCalls).hasSize(2)
        assertThat(onEndCalls[0].second).isEqualTo(0)
        assertThat(onEndCalls[1].second).isEqualTo(1)

        // PageRenderer.render 가 각 페이지 별 canvas 와 함께 호출됨
        verifySequence {
            pageRenderer.render(canvas0, document, document.pages[0], mediaContext)
            pageRenderer.render(canvas1, document, document.pages[1], mediaContext)
        }
    }

    /**
     * RPI-3: `renderViewport` 는 viewportPages list 의 [PageViewport.page] 만
     * [PageRenderer.render] 로 위임 호출한다 — Document 의 다른 페이지는 호출되지 않는다.
     *
     * 
     *
     * 시그니처 격상: `viewportPages: List<Page>` → `viewportPages: List<PageViewport>`.
     * 본 테스트는 `pageLocalClip = null` 단순 path 만 검증한다 — non-null clip 시
     * mediaContext.copy(clipBounds = ...) 정합 검증은 RPI-3c 가 담당한다.
     */
    @Test
    fun rpi3_renderViewport_onlyDispatchesViewportPages() {
        val document = buildTwoPagePermanentDocument()
        val mediaContext = makeMediaContext()
        val canvas = mockk<Canvas>(relaxed = true)
        // pageLocalClip = null → mediaContext.copy(clipBounds = null) 적용 → 원본 mediaContext 와 동등.
        val viewportPages = listOf(
            PageViewport(page = document.pages[1], pageLocalClip = null, pageTopContentPx = 0f)
        )

        pipeline.renderViewport(canvas, document, viewportPages, mediaContext)

        verify(exactly = 1) {
            pageRenderer.render(canvas, document, document.pages[1], mediaContext)
        }
        // 첫 페이지는 호출되지 않음 — verify exactly = 1 위 검증으로 자연 보장
        verify(exactly = 0) {
            pageRenderer.render(canvas, document, document.pages[0], mediaContext)
        }
    }

    /**
     * RPI-3 보강: `renderViewport` 가 viewportPages 순서를 그대로 보존하여 호출.
     *
     * 
     *
     * 시그니처 격상 정합 — [PageViewport] list 의 순서가 보존됨을 검증.
     */
    @Test
    fun rpi3b_renderViewport_preservesViewportPageOrder() {
        val document = buildTwoPagePermanentDocument()
        val mediaContext = makeMediaContext()
        val canvas = mockk<Canvas>(relaxed = true)
        val viewportPages = listOf(
            PageViewport(page = document.pages[1], pageLocalClip = null, pageTopContentPx = 0f),
            PageViewport(page = document.pages[0], pageLocalClip = null, pageTopContentPx = 1872f)
        )  // 역순 가시

        pipeline.renderViewport(canvas, document, viewportPages, mediaContext)

        verifyOrder {
            pageRenderer.render(canvas, document, document.pages[1], mediaContext)
            pageRenderer.render(canvas, document, document.pages[0], mediaContext)
        }
    }

    /**
     * RPI-3c: `renderViewport` 의 [PageViewport.pageLocalClip] non-null 시 page 별
     * `mediaContext.copy(clipBounds = pageLocalClip)` 으로 [PageRenderer.render] 위임.
     *
     * 
     *
     * page-local clip 을 통한 culling 정밀도 위임 정합 — sub-renderer 가 자기 bounds ∩
     * clipBounds 만 그리도록 [RenderMediaContext.clipBounds] 가 page 별 override 됨을 검증.
     */
    @Test
    fun rpi3c_renderViewport_pageLocalClipPropagatesToMediaContext() {
        val document = buildTwoPagePermanentDocument()
        val baseMediaContext = makeMediaContext()  // clipBounds = null
        val canvas = mockk<Canvas>(relaxed = true)
        val pageLocalClip = com.starpiece.docunote.domain.layout.model.RectEMU(
            left = 100_000,
            top = 200_000,
            right = 1_000_000,
            bottom = 2_000_000
        )
        val viewportPages = listOf(
            PageViewport(page = document.pages[0], pageLocalClip = pageLocalClip, pageTopContentPx = 0f)
        )

        pipeline.renderViewport(canvas, document, viewportPages, baseMediaContext)

        // mediaContext.copy(clipBounds = pageLocalClip) 가 PageRenderer.render 로 전달됨.
        verify(exactly = 1) {
            pageRenderer.render(
                canvas,
                document,
                document.pages[0],
                baseMediaContext.copy(clipBounds = pageLocalClip)
            )
        }
    }

    /**
     * RPI-4: `invalidateAllCaches` 는 no-op 이며 exception 을 발생시키지
     * 않는다. PageRenderer 호출도 발생하지 않음.
     */
    @Test
    fun rpi4_invalidateAllCaches_noOp_doesNotThrow() {
        // exception 없음만 검증 (no-op)
        pipeline.invalidateAllCaches()

        verify(exactly = 0) { pageRenderer.render(any(), any(), any(), any()) }
    }

    /**
     * RPI-5: 빈 [Document.pages] 에 대해 `renderDocument` 는 [PageRenderer.render] 를
     * 호출하지 않는다 — onPageBegin / onPageEnd 도 호출 안 됨.
     */
    @Test
    fun rpi5_renderDocument_emptyPages_dispatchesNothing() {
        val emptyDocument = Document(
            id = DocumentId.generate(),
            pages = emptyList(),
            metadata = null
        )
        val mediaContext = makeMediaContext()
        var beginCalls = 0
        var endCalls = 0

        pipeline.renderDocument(
            document = emptyDocument,
            mediaContext = mediaContext,
            onPageBegin = { _, _ -> beginCalls++; mockk(relaxed = true) },
            onPageEnd = { _, _ -> endCalls++ }
        )

        assertThat(beginCalls).isEqualTo(0)
        assertThat(endCalls).isEqualTo(0)
        verify(exactly = 0) { pageRenderer.render(any(), any(), any(), any()) }
    }

    /**
     * RPI-6: [EphemeralPage] 도 [PageRenderer.render] 로 단순 위임된다 (sealed match 책임은
     * [PageRenderer] 영역 — 본 [RenderingPipelineImpl] 은 sealed match 를 알지 않는다).
     */
    @Test
    fun rpi6_renderPage_ephemeralPage_alsoDelegates() {
        val canvas = mockk<Canvas>(relaxed = true)
        val document = buildPermanentPlusEphemeralDocument()
        val ephemeralPage = document.pages.last() as EphemeralPage
        val mediaContext = makeMediaContext()

        pipeline.renderPage(canvas, document, ephemeralPage, mediaContext)

        verify(exactly = 1) {
            pageRenderer.render(canvas, document, ephemeralPage, mediaContext)
        }
    }

    /**
     * RPI-7: `renderViewport` 는 각 [PageViewport] 별로
     * `canvas.save() / canvas.translate(0f, pageTopContentPx) / pageRenderer.render(...) /
     * canvas.restore()` 의 순서를 결정론적으로 호출한다.
     *
     * 
     *
     * R2 회귀 복구 검증 — multi-page vertical advance 의 SSoT 위임. page A 의 translate 가
     * page B 에 누적되지 않도록 save / restore 격리 + 각 page 의 pageTopContentPx 가 그대로
     * canvas.translate 인자로 전달됨을 봉인한다.
     */
    @Test
    fun rpi7_renderViewport_invokesCanvasSaveTranslateRestore_perPage() {
        val document = buildTwoPagePermanentDocument()
        val mediaContext = makeMediaContext()
        val canvas = mockk<Canvas>(relaxed = true)
        val viewportPages = listOf(
            PageViewport(
                page = document.pages[0],
                pageLocalClip = null,
                pageTopContentPx = 0f
            ),
            PageViewport(
                page = document.pages[1],
                pageLocalClip = null,
                pageTopContentPx = 1872f
            )
        )

        pipeline.renderViewport(canvas, document, viewportPages, mediaContext)

        // 각 page 별 save → translate → render → restore 의 순서 결정론.
        // verifyOrder 는 호출 순서만 봉인 (호출 횟수는 verify 로 별도).
        verifyOrder {
            canvas.save()
            canvas.translate(0f, 0f)
            pageRenderer.render(canvas, document, document.pages[0], mediaContext)
            canvas.restore()
            canvas.save()
            canvas.translate(0f, 1872f)
            pageRenderer.render(canvas, document, document.pages[1], mediaContext)
            canvas.restore()
        }

        // save / restore / translate 호출 횟수 = page 수 (2)
        verify(exactly = 2) { canvas.save() }
        verify(exactly = 2) { canvas.restore() }
    }

    /**
     * RPI-8: `renderViewport` 는 전달받은 `skipElementIds` 를 각 [PageViewport] 의
     * [PageRenderer.render] 위임에 그대로 전파한다 (Screen 매체 ephemeral-body skip 인프라).
     */
    @Test
    fun rpi8_renderViewport_propagatesSkipElementIds() {
        val document = buildTwoPagePermanentDocument()
        val mediaContext = makeMediaContext()
        val canvas = mockk<Canvas>(relaxed = true)
        val skipIds = setOf(
            com.starpiece.docunote.domain.document.model.ElementId("ephemeral-1")
        )
        val viewportPages = listOf(
            PageViewport(page = document.pages[0], pageLocalClip = null, pageTopContentPx = 0f)
        )

        pipeline.renderViewport(canvas, document, viewportPages, mediaContext, skipIds)

        verify(exactly = 1) {
            pageRenderer.render(canvas, document, document.pages[0], mediaContext, skipIds)
        }
    }

    /**
     * RPI-9: `renderPage` / `renderDocument` 위임은 `skipElementIds` 를 미전달하여
     * default `emptySet()` 로 [PageRenderer.render] 를 호출한다 — PDF / Thumbnail 매체
     * 무영향 (R2 정합).
     */
    @Test
    fun rpi9_renderPage_passesEmptySkipSet() {
        val canvas = mockk<Canvas>(relaxed = true)
        val document = buildSinglePagePermanentDocument()
        val page = document.pages.first()
        val mediaContext = makeMediaContext()

        pipeline.renderPage(canvas, document, page, mediaContext)

        verify(exactly = 1) {
            pageRenderer.render(canvas, document, page, mediaContext, emptySet())
        }
    }

    /**
     * RPI-10: `renderDocument` 의 페이지 순회 위임도 각 페이지에 대해 default `emptySet()` 로
     * [PageRenderer.render] 를 호출함을 명시 봉인한다 (R2 — PDF / 전체 문서 렌더 매체 무영향).
     */
    @Test
    fun rpi10_renderDocument_passesEmptySkipSetPerPage() {
        val document = buildTwoPagePermanentDocument()
        val mediaContext = makeMediaContext()
        val canvas0 = mockk<Canvas>(relaxed = true)
        val canvas1 = mockk<Canvas>(relaxed = true)

        pipeline.renderDocument(
            document = document,
            mediaContext = mediaContext,
            onPageBegin = { _, index -> if (index == 0) canvas0 else canvas1 },
            onPageEnd = { _, _ -> }
        )

        verify(exactly = 1) {
            pageRenderer.render(canvas0, document, document.pages[0], mediaContext, emptySet())
        }
        verify(exactly = 1) {
            pageRenderer.render(canvas1, document, document.pages[1], mediaContext, emptySet())
        }
    }

    // ==================== Test fixtures ====================

    /** 기본 RenderMediaContext (Screen / 320 dpi / dirtyRect null). */
    private fun makeMediaContext(): RenderMediaContext = RenderMediaContext(
        target = RenderTarget.Screen,
        dpi = 320f
    )

    /** 단일 PermanentPage Document (paragraph 1 개). */
    private fun buildSinglePagePermanentDocument(): Document {
        val page = PermanentPage(
            id = PageId.generate(),
            pageSettings = PageSettings.DEFAULT,
            overlays = emptyList(),
            flow = TextFlow(
                paragraphs = listOf(
                    Paragraph(
                        id = ParagraphId.generate(),
                        format = ParagraphFormat(),
                        runs = listOf(
                            Run(id = RunId.generate(), text = "single page", format = TextFormat())
                        )
                    )
                )
            )
        )
        return Document(
            id = DocumentId.generate(),
            pages = listOf(page),
            metadata = null
        )
    }

    /** 두 PermanentPage Document (각 paragraph 1 개). */
    private fun buildTwoPagePermanentDocument(): Document {
        val page0 = PermanentPage(
            id = PageId.generate(),
            pageSettings = PageSettings.DEFAULT,
            overlays = emptyList(),
            flow = TextFlow(
                paragraphs = listOf(
                    Paragraph(
                        id = ParagraphId.generate(),
                        format = ParagraphFormat(),
                        runs = listOf(
                            Run(id = RunId.generate(), text = "page 0", format = TextFormat())
                        )
                    )
                )
            )
        )
        val page1 = PermanentPage(
            id = PageId.generate(),
            pageSettings = PageSettings.DEFAULT,
            overlays = emptyList(),
            flow = TextFlow(
                paragraphs = listOf(
                    Paragraph(
                        id = ParagraphId.generate(),
                        format = ParagraphFormat(),
                        runs = listOf(
                            Run(id = RunId.generate(), text = "page 1", format = TextFormat())
                        )
                    )
                )
            )
        )
        return Document(
            id = DocumentId.generate(),
            pages = listOf(page0, page1),
            metadata = null
        )
    }

    /** PermanentPage 1 + EphemeralPage 1 Document — sealed match 분기 확인용. */
    private fun buildPermanentPlusEphemeralDocument(): Document {
        val ephemeralPageId = PageId.generate()
        val parentPage = PermanentPage(
            id = PageId.generate(),
            pageSettings = PageSettings.DEFAULT,
            overlays = emptyList(),
            flow = TextFlow(
                paragraphs = listOf(
                    Paragraph(
                        id = ParagraphId.generate(),
                        format = ParagraphFormat(),
                        runs = listOf(
                            Run(id = RunId.generate(), text = "para 0", format = TextFormat())
                        )
                    )
                )
            ),
            ephemeralPageIds = listOf(ephemeralPageId)
        )
        val ephemeralPage = EphemeralPage(
            id = ephemeralPageId,
            pageSettings = PageSettings.DEFAULT,
            overlays = emptyList(),
            flowRange = FlowRange(
                startParaIndex = 0,
                startCharInPara = 0,
                endParaIndex = 1,
                endCharInPara = 0
            )
        )
        return Document(
            id = DocumentId.generate(),
            pages = listOf(parentPage, ephemeralPage),
            metadata = null
        )
    }
}
