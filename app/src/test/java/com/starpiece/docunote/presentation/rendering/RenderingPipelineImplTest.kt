package com.starpiece.docunote.presentation.rendering

import android.graphics.Canvas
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
import com.starpiece.docunote.domain.layout.model.PointPx
import com.google.common.truth.Truth.assertThat
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import io.mockk.verifyOrder
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowTrace
import com.starpiece.docunote.TestBodies

/**
 * [RenderingPipelineImpl] 단위 테스트.
 *
 * # 검증 매트릭스
 *
 * | ID | 시나리오 | 검증 |
 * |:-:|---|---|
 * | **RPI-1** | `renderPage` 위임 | [PageRenderer.render] 1 회 호출 + 인자 정합 |
 * | **RPI-3** | `renderViewport` 가시 페이지만 | [PageRenderer.render] 가시 페이지 수만큼 호출 |
 * | **RPI-10** | 매체 공용 진입의 trace 구간 | 두 진입 모두 프레임 측정 구간을 열지 않음 |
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
@Config(manifest = Config.NONE)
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
     * RPI-3: `renderViewport` 는 viewportPages list 의 [PageViewport.page] 만
     * [PageRenderer.render] 로 위임 호출한다 — Document 의 다른 페이지는 호출되지 않는다.
     *
     * 
     *
     * 시그니처 격상: `viewportPages: List<Page>` → `viewportPages: List<PageViewport>`.
     * renderViewport 는 각 [PageViewport] 의 [PageViewport.page] 를 그대로 [mediaContext]
     * 와 함께 위임한다 — mediaContext 는 page 별로 변형되지 않는다.
     */
    @Test
    fun rpi3_renderViewport_onlyDispatchesViewportPages() {
        val document = buildTwoPagePermanentDocument()
        val mediaContext = makeMediaContext()
        val canvas = mockk<Canvas>(relaxed = true)
        val viewportPages = listOf(
            PageViewport(page = document.pages[1], pageOriginContentPx = PointPx(0f, 0f))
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
            PageViewport(page = document.pages[1], pageOriginContentPx = PointPx(0f, 0f)),
            PageViewport(page = document.pages[0], pageOriginContentPx = PointPx(0f, 1872f))
        )  // 역순 가시

        pipeline.renderViewport(canvas, document, viewportPages, mediaContext)

        verifyOrder {
            pageRenderer.render(canvas, document, document.pages[1], mediaContext)
            pageRenderer.render(canvas, document, document.pages[0], mediaContext)
        }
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
     * `canvas.save() / canvas.translate(o.x, o.y) / pageRenderer.render(...) /
     * canvas.restore()` 의 순서를 결정론적으로 호출한다.
     *
     * 회귀 복구 검증 — multi-page 격자 병진의 SSoT 위임. page A 의 translate 가
     * page B 에 누적되지 않도록 save / restore 격리 + 각 page 의 pageOriginContentPx 가 그대로
     * canvas.translate 인자(x·y 모두)로 전달됨을 봉인한다.
     */
    @Test
    fun rpi7_renderViewport_invokesCanvasSaveTranslateRestore_perPage() {
        val document = buildTwoPagePermanentDocument()
        val mediaContext = makeMediaContext()
        val canvas = mockk<Canvas>(relaxed = true)
        val viewportPages = listOf(
            PageViewport(
                page = document.pages[0],
                pageOriginContentPx = PointPx(0f, 0f)
            ),
            PageViewport(
                page = document.pages[1],
                pageOriginContentPx = PointPx(0f, 1872f)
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
     * RPI-7b: `renderViewport` 는 `canvas.translate` 에 [PageViewport.pageOriginContentPx] 의
     * x·y 를 각각 넘긴다(축 뒤바뀜 판별 — x·y 에 서로 다른 값을 넣어 인자 순서 정합을 봉인).
     */
    @Test
    fun rpi7b_renderViewport_translatesByOriginXAndY() {
        val document = buildTwoPagePermanentDocument()
        val mediaContext = makeMediaContext()
        val canvas = mockk<Canvas>(relaxed = true)
        val viewportPages = listOf(
            PageViewport(page = document.pages[0], pageOriginContentPx = PointPx(37f, 500f))
        )

        pipeline.renderViewport(canvas, document, viewportPages, mediaContext)

        verify(exactly = 1) { canvas.translate(37f, 500f) }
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
            PageViewport(page = document.pages[0], pageOriginContentPx = PointPx(0f, 0f))
        )

        pipeline.renderViewport(canvas, document, viewportPages, mediaContext, skipIds)

        verify(exactly = 1) {
            pageRenderer.render(canvas, document, document.pages[0], mediaContext, skipIds)
        }
    }

    /**
     * RPI-9: `renderPage` 위임은 `skipElementIds` 를 미전달하여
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
     * RPI-10: 렌더 파이프라인은 프레임 측정 구간을 열지 않는다 — `renderViewport` 는 편집 화면 콘텐츠 Canvas 뿐 아니라
     * 썸네일 생성 · 스포이드 색 캡처도 쓰는 매체 공용 진입이라, 여기서 구간을 열면 화면 콘텐츠 재기록 횟수에 다른 매체의
     * 렌더가 섞인다(구간은 편집 화면의 호출부가 연다).
     *
     * 기록기 생존 대조: [PageRenderer.render] 가 연 구간 `probe` 는 기록된다 — 이 하네스가 trace 구간을 관측함을 같은
     * 실행에서 보인다(구간 부재 단언이 관측 불능으로 통과하지 않게).
     */
    @Test
    fun rpi10_renderEntries_openNoFrameMeasurementSection() {
        val document = buildTwoPagePermanentDocument()
        val mediaContext = makeMediaContext()
        val canvas = mockk<Canvas>(relaxed = true)
        every { pageRenderer.render(any(), any(), any(), any(), any()) } answers {
            android.os.Trace.beginSection("probe")
            android.os.Trace.endSection()
        }
        ShadowTrace.reset()

        pipeline.renderViewport(
            canvas,
            document,
            listOf(PageViewport(page = document.pages[0], pageOriginContentPx = PointPx(0f, 0f))),
            mediaContext
        )
        pipeline.renderPage(canvas, document, document.pages[1], mediaContext)

        assertThat(ShadowTrace.getPreviousSections().toList()).containsExactly("probe", "probe")
        assertThat(ShadowTrace.getCurrentSections()).isEmpty()
    }

    // ==================== Test fixtures ====================

    /** 기본 RenderMediaContext (Screen / 320 dpi / dirtyRect null). */
    private fun makeMediaContext(): RenderMediaContext = RenderMediaContext(
        target = RenderTarget.Screen,
        dpi = 320f,
        bodies = TestBodies.store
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
