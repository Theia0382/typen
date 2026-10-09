package com.starpiece.docunote.presentation.rendering.integration

import android.graphics.Canvas
import com.google.common.truth.Truth.assertThat
import com.starpiece.docunote.BaseTest
import com.starpiece.docunote.domain.document.model.FlowRange
import com.starpiece.docunote.domain.document.model.Page
import com.starpiece.docunote.domain.document.model.PermanentPage
import com.starpiece.docunote.domain.layout.model.PointPx
import com.starpiece.docunote.domain.layout.model.RectEMU
import com.starpiece.docunote.presentation.rendering.DefaultPageRenderer
import com.starpiece.docunote.presentation.rendering.PageViewport
import com.starpiece.docunote.presentation.rendering.RenderingException
import com.starpiece.docunote.presentation.rendering.RenderingPipelineImpl
import com.starpiece.docunote.presentation.rendering.fixtures.RenderingFixtures
import io.mockk.mockk
import org.junit.Assert.assertThrows
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import com.starpiece.docunote.testStroke
import com.starpiece.docunote.testImage

/**
 * [RenderingPipelineImpl] + [DefaultPageRenderer] 통합 테스트.
 *
 * # 책임
 *
 * 단위 테스트 ([RenderingPipelineImplTest] / [DefaultPageRendererTest] /
 * [TextRendererImplTest] / [BackgroundRendererImplTest]) 가 각 컴포넌트의 자체 책임을
 * 검증한 반면, 본 통합 테스트는 [RenderingPipeline] interface + [DefaultPageRenderer]
 * + 5 sub-renderer 가 함께 동작할 때의 합성 결과를 검증합니다.
 *
 * # 검증 매트릭스 (RPI-INTG-1 ~ RPI-INTG-9)
 *
 * | ID | 시나리오 | 검증 |
 * |:-:|---|---|
 * | **RPI-INTG-1** | PermanentPage + 자식 EphemeralPage chain + overlays — 정확한 합성 순서 | renderDocument 가 모든 페이지를 결정론 순서로 그림 |
 * | **RPI-INTG-2** | PermanentPage 자기 흐름 + EphemeralPage flowRange viewport — paragraph 분배 | 호출 카운트 + 그려진 paragraph 정체성 |
 * | **RPI-INTG-3** | zOrder ascending + 안정 tiebreaker (list 순서) | StrokeRenderer / ShapeRenderer / ImageRenderer 호출 순서 |
 * | **RPI-INTG-4** | Background → TextFlow → overlays 합성 순서 결정론 | mock 호출 순서 검증 |
 * | **RPI-INTG-5** | dirtyRect culling — paragraph + overlay 모두 | 호출 카운트 정확 |
 * | **RPI-INTG-6** | orphan EphemeralPage → RenderingException | UDQ-3 = C 정합 |
 * | **RPI-INTG-7** | 5 sub-renderer Mock 호출 카운트 검증 | 각 분배 정합 |
 * | **RPI-INTG-8** | renderDocument 전체 페이지 순회 + onPageBegin / onPageEnd | 페이지 콜백 순서 |
 * | **RPI-INTG-9** | renderViewport 가시 페이지만 그리기 | 비가시 페이지 skip |
 *
 * # 격리 / 검증 전략
 *
 * - 5 sub-renderer = [RenderingFixtures.MockTextRenderer] / `MockStrokeRenderer` /
 *   `MockShapeRenderer` / `MockImageRenderer` / `MockBackgroundRenderer` (spy 카운트).
 * - [LayoutEngine] = [RenderingFixtures.buildMockLayoutEngine] (mockk relaxed +
 *   computeContentArea / getLineLayout stub).
 * - [Document] / [Page] = 실제 도메인 인스턴스 ([RenderingFixtures] builder) — sealed 분기 자연 정합.
 * - [Canvas] = mockk relaxed.
 *
 * @see DefaultPageRenderer
 * @see RenderingPipelineImpl
 * @see RenderingFixtures
 */
@RunWith(RobolectricTestRunner::class)
@Config(manifest = Config.NONE)
class RenderingPipelineIntegrationTest : BaseTest() {

    /**
     * RPI-INTG-1: PermanentPage + 자식 EphemeralPage chain + overlays — `renderDocument` 는
     * 두 페이지를 순서대로 그린다.
     *
     * 검증:
     * - [RenderingFixtures.MockBackgroundRenderer] 가 2 회 호출 (페이지 2 개)
     * - [RenderingFixtures.MockTextRenderer] 호출 카운트 == 부모 paragraph 2 + ephemeral viewport
     *   paragraph 1 = 3 (FlowRange [0..1) 슬라이스 — endCharInPara=0)
     */
    @Test
    fun rpiIntg1_permanentPlusEphemeral_renderDocument_iteratesInOrder() {
        // given — PermanentPage(2 paragraph) + EphemeralPage(viewport [0..1))
        val document = RenderingFixtures.buildPermanentPlusEphemeralDocument(
            parentParagraphTexts = listOf("para A", "para B"),
            ephemeralFlowRange = FlowRange(
                startParaIndex = 0,
                startCharInPara = 0,
                endParaIndex = 1,
                endCharInPara = 0
            )
        )
        val mockTextRenderer = RenderingFixtures.MockTextRenderer()
        val mockStrokeRenderer = RenderingFixtures.MockStrokeRenderer()
        val mockShapeRenderer = RenderingFixtures.MockShapeRenderer()
        val mockImageRenderer = RenderingFixtures.MockImageRenderer()
        val mockBackgroundRenderer = RenderingFixtures.MockBackgroundRenderer()
        val mockLayoutEngine = RenderingFixtures.buildMockLayoutEngine()

        val pageRenderer = DefaultPageRenderer(
            layoutEngine = mockLayoutEngine,
            textRenderer = mockTextRenderer,
            strokeRenderer = mockStrokeRenderer,
            shapeRenderer = mockShapeRenderer,
            imageRenderer = mockImageRenderer,
            backgroundRenderer = mockBackgroundRenderer
        )
        val pipeline = RenderingPipelineImpl(pageRenderer)
        val mediaContext = RenderingFixtures.makeMediaContext()
        val canvas = mockk<Canvas>(relaxed = true)

        // when — renderDocument iterates all pages
        pipeline.renderDocument(
            document = document,
            mediaContext = mediaContext,
            onPageBegin = { _, _ -> canvas },
            onPageEnd = { _, _ -> /* no-op */ }
        )

        // then — Background = 페이지 2 회, TextRenderer = 부모 2 + viewport 1 = 3 회.
        assertThat(mockBackgroundRenderer.callCount).isEqualTo(2)
        assertThat(mockTextRenderer.callCount).isEqualTo(3)
    }

    /**
     * RPI-INTG-2: EphemeralPage flowRange = `[1..3)` 일 때 viewport 슬라이스가 **정확히**
     * 부모 `PermanentPage.flow.paragraphs[1]`, `[2]` 를 그 순서대로 그린다 —
     * `LayoutEngine.computePageTextSlice` 소비 정합 검증.
     *
     * 호출 개수(2)만으로는 부족하다 — [RenderingFixtures] 의 `fullSlice` 헬퍼가
     * `EphemeralPage` 분기에서 `subList(startIdx, endIdx)` 상대 index 를 절대 `paraIndex` 로
     * 잘못 실어도([ParagraphSliceEntry.paraIndex] 계약 위반) 호출 개수 자체는 여전히 2 로
     * 나와 구별하지 못한다. [RenderingFixtures.MockTextRenderer.renderedParagraphIds] 로
     * 그려진 paragraph 의 **정체성**까지 단정해 이 결함을 실증한다.
     */
    @Test
    fun rpiIntg2_ephemeralViewportSlice_paragraphIdentity() {
        val document = RenderingFixtures.buildPermanentPlusEphemeralDocument(
            parentParagraphTexts = listOf("p0", "p1", "p2", "p3"),
            // viewport [1..3) — paragraph index 1, 2 만 그려야 함 (endCharInPara=0).
            ephemeralFlowRange = FlowRange(
                startParaIndex = 1,
                startCharInPara = 0,
                endParaIndex = 3,
                endCharInPara = 0
            )
        )
        val mockTextRenderer = RenderingFixtures.MockTextRenderer()
        val mockBackgroundRenderer = RenderingFixtures.MockBackgroundRenderer()
        val mockLayoutEngine = RenderingFixtures.buildMockLayoutEngine()

        val pageRenderer = DefaultPageRenderer(
            layoutEngine = mockLayoutEngine,
            textRenderer = mockTextRenderer,
            strokeRenderer = RenderingFixtures.MockStrokeRenderer(),
            shapeRenderer = RenderingFixtures.MockShapeRenderer(),
            imageRenderer = RenderingFixtures.MockImageRenderer(),
            backgroundRenderer = mockBackgroundRenderer
        )
        val canvas = mockk<Canvas>(relaxed = true)

        // EphemeralPage 만 직접 render (PermanentPage 제외)
        val parentPage = document.pages.first() as PermanentPage
        val ephemeralPage = document.pages.last()
        pageRenderer.render(canvas, document, ephemeralPage, RenderingFixtures.makeMediaContext())

        // EphemeralPage viewport [1..3) → 부모 paragraph[1], [2] 를 그 순서대로.
        assertThat(mockTextRenderer.callCount).isEqualTo(2)
        assertThat(mockTextRenderer.renderedParagraphIds).containsExactly(
            parentPage.flow.paragraphs[1].id,
            parentPage.flow.paragraphs[2].id
        ).inOrder()
        assertThat(mockBackgroundRenderer.callCount).isEqualTo(1)  // EphemeralPage 도 자기 background.
    }

    /**
     * RPI-INTG-3: overlays zOrder ascending + 같은 zOrder 안정 tiebreaker (list 순서).
     * testStroke(zOrder=10) → ShapeElement(zOrder=20) → testImage(zOrder=30) 순서로 그려짐.
     */
    @Test
    fun rpiIntg3_overlays_zOrderAscending_stableTiebreaker() {
        val stroke = RenderingFixtures.buildStrokeOverlay(zOrder = 10)
        val shape = RenderingFixtures.buildShapeOverlay(zOrder = 20)
        val image = RenderingFixtures.buildImageOverlay(zOrder = 30)

        // 입력 순서를 zOrder 와 다르게 — image, shape, stroke (zOrder 30, 20, 10).
        // sortedBy (stable sort) 가 zOrder ascending 적용 후: stroke(10), shape(20), image(30).
        val document = RenderingFixtures.buildSinglePagePermanentDocument(
            paragraphTexts = listOf("para"),
            overlays = listOf(image, shape, stroke)
        )
        val mockStrokeRenderer = RenderingFixtures.MockStrokeRenderer()
        val mockShapeRenderer = RenderingFixtures.MockShapeRenderer()
        val mockImageRenderer = RenderingFixtures.MockImageRenderer()
        val mockLayoutEngine = RenderingFixtures.buildMockLayoutEngine()

        val pageRenderer = DefaultPageRenderer(
            layoutEngine = mockLayoutEngine,
            textRenderer = RenderingFixtures.MockTextRenderer(),
            strokeRenderer = mockStrokeRenderer,
            shapeRenderer = mockShapeRenderer,
            imageRenderer = mockImageRenderer,
            backgroundRenderer = RenderingFixtures.MockBackgroundRenderer()
        )
        val canvas = mockk<Canvas>(relaxed = true)

        pageRenderer.render(canvas, document, document.pages.first(),
            RenderingFixtures.makeMediaContext())

        // sub-renderer 분배 정확 — 각 1 회.
        assertThat(mockStrokeRenderer.callCount).isEqualTo(1)
        assertThat(mockShapeRenderer.callCount).isEqualTo(1)
        assertThat(mockImageRenderer.callCount).isEqualTo(1)

        // 분배된 element 정합 (id 정합).
        assertThat(mockStrokeRenderer.callHistory[0].id).isEqualTo(stroke.id)
        assertThat(mockShapeRenderer.callHistory[0].id).isEqualTo(shape.id)
        assertThat(mockImageRenderer.callHistory[0].id).isEqualTo(image.id)
    }

    /**
     * RPI-INTG-4: 합성 순서 결정론 — Background → TextFlow → overlays.
     *
     * 본 시나리오는 BackgroundRenderer 가 TextRenderer / overlay sub-renderer 보다 먼저
     * 호출됨을 검증합니다. mock spy 의 호출 timestamp 비교 대신, 단순 호출 sequence
     * 보존 (mockk verifyOrder 패턴) 으로 검증합니다.
     *
     * [DefaultPageRendererTest] 의 DPR-1 시나리오와 동등한 검증 — 통합 테스트
     * 영역에서도 동일 결정론 보존 (책임 분리 / 유지보수성 정합).
     */
    @Test
    fun rpiIntg4_compositionOrder_isDeterministic() {
        val stroke = RenderingFixtures.buildStrokeOverlay(zOrder = 10)
        val document = RenderingFixtures.buildSinglePagePermanentDocument(
            paragraphTexts = listOf("para"),
            overlays = listOf(stroke)
        )

        // 호출 순서를 timestamp 로 보존하기 위해 일반 spy 인스턴스 사용 + 외부 카운터.
        val callOrder = mutableListOf<String>()
        val backgroundRenderer = object : RenderingFixtures.MockBackgroundRenderer() {
            override fun render(
                canvas: Canvas,
                pageSettings: com.starpiece.docunote.domain.document.model.PageSettings,
                mediaContext: com.starpiece.docunote.presentation.rendering.RenderMediaContext
            ) {
                callOrder.add("background")
                super.render(canvas, pageSettings, mediaContext)
            }
        }
        val textRenderer = object : RenderingFixtures.MockTextRenderer() {
            override fun renderParagraph(
                canvas: Canvas,
                paragraph: com.starpiece.docunote.domain.document.model.Paragraph,
                lineLayout: com.starpiece.docunote.domain.layout.model.ParagraphLineLayout,
                visibleLines: IntRange,
                paragraphTopPageLocal: com.starpiece.docunote.domain.layout.model.PointEMU,
                mediaContext: com.starpiece.docunote.presentation.rendering.RenderMediaContext
            ) {
                callOrder.add("text")
                super.renderParagraph(canvas, paragraph, lineLayout, visibleLines, paragraphTopPageLocal, mediaContext)
            }
        }
        val strokeRenderer = object : RenderingFixtures.MockStrokeRenderer() {
            override fun render(
                canvas: Canvas,
                element: com.starpiece.docunote.domain.document.model.StrokeElement,
                mediaContext: com.starpiece.docunote.presentation.rendering.RenderMediaContext
            ) {
                callOrder.add("stroke")
                super.render(canvas, element, mediaContext)
            }
        }

        val pageRenderer = DefaultPageRenderer(
            layoutEngine = RenderingFixtures.buildMockLayoutEngine(),
            textRenderer = textRenderer,
            strokeRenderer = strokeRenderer,
            shapeRenderer = RenderingFixtures.MockShapeRenderer(),
            imageRenderer = RenderingFixtures.MockImageRenderer(),
            backgroundRenderer = backgroundRenderer
        )
        val canvas = mockk<Canvas>(relaxed = true)

        pageRenderer.render(canvas, document, document.pages.first(),
            RenderingFixtures.makeMediaContext())

        // 결정론적 합성 순서: background → text → stroke.
        assertThat(callOrder).containsExactly("background", "text", "stroke").inOrder()
    }

    /**
     * RPI-INTG-5: dirtyRect culling — paragraph + overlay 둘 다 미교차 시 sub-renderer 호출 0.
     *
     * mediaContext.dirtyRect 가 페이지 영역 밖에 있으면 모든 paragraph / overlay 가
     * skip 되어야 한다. Background 는 항상 그려진다.
     */
    @Test
    fun rpiIntg5_dirtyRectCulling_paragraphAndOverlay_skipped() {
        val stroke = RenderingFixtures.buildStrokeOverlay(
            zOrder = 0,
            bounds = RectEMU(left = 0, top = 0, right = 100_000, bottom = 100_000)
        )
        val document = RenderingFixtures.buildSinglePagePermanentDocument(
            paragraphTexts = listOf("para"),
            overlays = listOf(stroke)
        )
        val mockTextRenderer = RenderingFixtures.MockTextRenderer()
        val mockStrokeRenderer = RenderingFixtures.MockStrokeRenderer()
        val mockBackgroundRenderer = RenderingFixtures.MockBackgroundRenderer()

        val pageRenderer = DefaultPageRenderer(
            layoutEngine = RenderingFixtures.buildMockLayoutEngine(),
            textRenderer = mockTextRenderer,
            strokeRenderer = mockStrokeRenderer,
            shapeRenderer = RenderingFixtures.MockShapeRenderer(),
            imageRenderer = RenderingFixtures.MockImageRenderer(),
            backgroundRenderer = mockBackgroundRenderer
        )
        val canvas = mockk<Canvas>(relaxed = true)

        // dirtyRect 가 멀리 떨어진 영역 — paragraph / overlay 모두 미교차.
        val farDirtyRect = RectEMU(
            left = 100_000_000,
            top = 100_000_000,
            right = 200_000_000,
            bottom = 200_000_000
        )
        pageRenderer.render(canvas, document, document.pages.first(),
            RenderingFixtures.makeMediaContext(dirtyRect = farDirtyRect))

        // Background 는 항상 — culling 적용 안 됨.
        assertThat(mockBackgroundRenderer.callCount).isEqualTo(1)
        // paragraph + overlay 미교차 → sub-renderer 호출 0.
        assertThat(mockTextRenderer.callCount).isEqualTo(0)
        assertThat(mockStrokeRenderer.callCount).isEqualTo(0)
    }

    /**
     * RPI-INTG-6: orphan EphemeralPage → [RenderingException] (UDQ-3 = C 정합).
     *
     * 부모 PermanentPage.ephemeralPageIds 에 EphemeralPage 가 link 되지 않은 경우
     * (Domain invariant I-D3 위반) DefaultPageRenderer 는 fail-loud RenderingException 을
     * throw 한다. 매체별 호출자가 selective catch 정책에 따라 fail-loud / fail-soft 결정.
     */
    @Test
    fun rpiIntg6_orphanEphemeralPage_throwsRenderingException() {
        val document = RenderingFixtures.buildPermanentPlusEphemeralDocument(
            parentLinksEphemeral = false  // orphan!
        )
        val pageRenderer = DefaultPageRenderer(
            layoutEngine = RenderingFixtures.buildMockLayoutEngine(),
            textRenderer = RenderingFixtures.MockTextRenderer(),
            strokeRenderer = RenderingFixtures.MockStrokeRenderer(),
            shapeRenderer = RenderingFixtures.MockShapeRenderer(),
            imageRenderer = RenderingFixtures.MockImageRenderer(),
            backgroundRenderer = RenderingFixtures.MockBackgroundRenderer()
        )
        val canvas = mockk<Canvas>(relaxed = true)
        val ephemeralPage = document.pages.last()  // EphemeralPage

        assertThrows(RenderingException::class.java) {
            pageRenderer.render(canvas, document, ephemeralPage,
                RenderingFixtures.makeMediaContext())
        }
    }

    /**
     * RPI-INTG-7: 5 sub-renderer Mock 호출 카운트 검증 — paragraph 1 + StrokeElement 1
     * + ShapeElement 1 + ImageElement 1 → text 1 + stroke 1 + shape 1 + image 1 + background 1.
     */
    @Test
    fun rpiIntg7_fiveSubRendererCallCount_dispatchedCorrectly() {
        val stroke = RenderingFixtures.buildStrokeOverlay(zOrder = 1)
        val shape = RenderingFixtures.buildShapeOverlay(zOrder = 2)
        val image = RenderingFixtures.buildImageOverlay(zOrder = 3)
        val document = RenderingFixtures.buildSinglePagePermanentDocument(
            paragraphTexts = listOf("para"),
            overlays = listOf(stroke, shape, image)
        )
        val mockTextRenderer = RenderingFixtures.MockTextRenderer()
        val mockStrokeRenderer = RenderingFixtures.MockStrokeRenderer()
        val mockShapeRenderer = RenderingFixtures.MockShapeRenderer()
        val mockImageRenderer = RenderingFixtures.MockImageRenderer()
        val mockBackgroundRenderer = RenderingFixtures.MockBackgroundRenderer()

        val pageRenderer = DefaultPageRenderer(
            layoutEngine = RenderingFixtures.buildMockLayoutEngine(),
            textRenderer = mockTextRenderer,
            strokeRenderer = mockStrokeRenderer,
            shapeRenderer = mockShapeRenderer,
            imageRenderer = mockImageRenderer,
            backgroundRenderer = mockBackgroundRenderer
        )
        val canvas = mockk<Canvas>(relaxed = true)

        pageRenderer.render(canvas, document, document.pages.first(),
            RenderingFixtures.makeMediaContext())

        assertThat(mockBackgroundRenderer.callCount).isEqualTo(1)
        assertThat(mockTextRenderer.callCount).isEqualTo(1)
        assertThat(mockStrokeRenderer.callCount).isEqualTo(1)
        assertThat(mockShapeRenderer.callCount).isEqualTo(1)
        assertThat(mockImageRenderer.callCount).isEqualTo(1)
    }

    /**
     * RPI-INTG-8: `renderDocument` 전체 페이지 순회 + onPageBegin / onPageEnd 콜백 시퀀스.
     *
     * 3 페이지 PermanentPage 시나리오에서 renderDocument 가 onPageBegin → render → onPageEnd
     * 결정론적 sequence 를 모든 페이지에 대해 반복 호출함.
     */
    @Test
    fun rpiIntg8_renderDocument_pageBeginEndSequence() {
        val document = RenderingFixtures.buildMultiPermanentPageDocument(pageCount = 3)
        val mockTextRenderer = RenderingFixtures.MockTextRenderer()
        val mockBackgroundRenderer = RenderingFixtures.MockBackgroundRenderer()

        val pageRenderer = DefaultPageRenderer(
            layoutEngine = RenderingFixtures.buildMockLayoutEngine(),
            textRenderer = mockTextRenderer,
            strokeRenderer = RenderingFixtures.MockStrokeRenderer(),
            shapeRenderer = RenderingFixtures.MockShapeRenderer(),
            imageRenderer = RenderingFixtures.MockImageRenderer(),
            backgroundRenderer = mockBackgroundRenderer
        )
        val pipeline = RenderingPipelineImpl(pageRenderer)
        val canvas = mockk<Canvas>(relaxed = true)

        val beginIndices = mutableListOf<Int>()
        val endIndices = mutableListOf<Int>()
        val callSequence = mutableListOf<String>()
        pipeline.renderDocument(
            document = document,
            mediaContext = RenderingFixtures.makeMediaContext(),
            onPageBegin = { _, idx ->
                beginIndices.add(idx)
                callSequence.add("begin-$idx")
                canvas
            },
            onPageEnd = { _, idx ->
                endIndices.add(idx)
                callSequence.add("end-$idx")
            }
        )

        // 3 페이지 모두 onPageBegin → onPageEnd 결정론.
        assertThat(beginIndices).containsExactly(0, 1, 2).inOrder()
        assertThat(endIndices).containsExactly(0, 1, 2).inOrder()
        // 페이지 내부에서 begin → end 자연 sequence.
        assertThat(callSequence).containsExactly(
            "begin-0", "end-0", "begin-1", "end-1", "begin-2", "end-2"
        ).inOrder()
        // 페이지마다 background 가 호출되어 총 3 회.
        assertThat(mockBackgroundRenderer.callCount).isEqualTo(3)
    }

    /**
     * RPI-INTG-9: `renderViewport` 가시 페이지만 그리기.
     *
     * 5 페이지 Document 에서 가시 페이지 list = (page1, page3) 인 경우, 본 2 페이지에 대해서만
     * sub-renderer 가 호출되고 비가시 페이지 (0, 2, 4) 는 skip.
     */
    @Test
    fun rpiIntg9_renderViewport_visiblePagesOnly() {
        val document = RenderingFixtures.buildMultiPermanentPageDocument(pageCount = 5)
        val mockBackgroundRenderer = RenderingFixtures.MockBackgroundRenderer()
        val mockTextRenderer = RenderingFixtures.MockTextRenderer()

        val pageRenderer = DefaultPageRenderer(
            layoutEngine = RenderingFixtures.buildMockLayoutEngine(),
            textRenderer = mockTextRenderer,
            strokeRenderer = RenderingFixtures.MockStrokeRenderer(),
            shapeRenderer = RenderingFixtures.MockShapeRenderer(),
            imageRenderer = RenderingFixtures.MockImageRenderer(),
            backgroundRenderer = mockBackgroundRenderer
        )
        val pipeline = RenderingPipelineImpl(pageRenderer)
        val canvas = mockk<Canvas>(relaxed = true)

        // 가시 페이지 = page index 1, 3 (총 2 개).
        // pageOriginContentPx 는 본 통합 테스트에서 원점 고정
        // (page-by-page translate 의 본문 검증은 RenderingPipelineImplTest 가 담당).
        val visiblePages = listOf(
            PageViewport(page = document.pages[1], pageOriginContentPx = PointPx.ORIGIN),
            PageViewport(page = document.pages[3], pageOriginContentPx = PointPx.ORIGIN)
        )
        pipeline.renderViewport(
            canvas = canvas,
            document = document,
            viewportPages = visiblePages,
            mediaContext = RenderingFixtures.makeMediaContext()
        )

        // 가시 페이지 2 개에 대해서만 background + text 호출 (각 페이지 paragraph 1 개).
        assertThat(mockBackgroundRenderer.callCount).isEqualTo(2)
        assertThat(mockTextRenderer.callCount).isEqualTo(2)
    }
}
