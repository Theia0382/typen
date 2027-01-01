package com.starpiece.typen.core.rendering

import com.starpiece.typen.document.Emu
import android.graphics.Canvas
import com.google.common.truth.Truth.assertThat
import com.starpiece.typen.document.ElementId
import com.starpiece.typen.document.model.PermanentPage
import com.starpiece.typen.document.model.StrokeElement
import com.starpiece.typen.document.PenType
import com.starpiece.typen.document.StrokePoint
import com.starpiece.typen.document.model.domain.testing.testStroke
import com.starpiece.typen.document.LayoutEngine
import com.starpiece.typen.document.layout.domain.LayoutEngineImpl
import com.starpiece.typen.document.LayoutCacheConfig
import com.starpiece.typen.document.LineInfo
import com.starpiece.typen.document.ParagraphLineLayout
import com.starpiece.typen.document.layout.domain.testing.LayoutEngineV2Fixtures
import com.starpiece.typen.document.layout.domain.testing.MockSingleLineBreaker
import com.starpiece.typen.document.layout.domain.testing.MockTextMeasurement
import com.starpiece.typen.core.testing.BaseTest
import com.starpiece.typen.document.PageId
import com.starpiece.typen.document.RectEMU
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import com.starpiece.typen.document.model.domain.testing.TestBodies
import com.starpiece.typen.document.layout.domain.testing.TestFormulaFonts
import com.starpiece.typen.platform.logging.api.NoOpLogger

/**
 * 격상(promote) 산출물이 [DefaultPageRenderer] 의 서브렌더러 렌더 사슬에 실제로 도달하는지
 * 검증하는 렌더 도달 가드 (D5-(ii)).
 *
 * `dprX_ephemeralPage_overlaysAlwaysEmpty_subRenderersNotCalled`
 * (`DefaultPageRendererTest.kt:956-982`, `verify(exactly=0)` 3건)의 정확한 반대 방향 짝이다 —
 * 격상 전 EphemeralPage 는 overlays 가 항상 비어 서브렌더러가 호출되지 않지만, 격상 후
 * PermanentPage 는 신규 overlay 를 담고 있어 서브렌더러가 호출되어야 한다.
 *
 * # 오라클 규율
 *
 * fixture 구축(격상 산출 [com.starpiece.typen.document.model.Document] 생성)에만
 * 실 [LayoutEngineImpl] 을 사용한다 (`PromoteValidatorCrossCheckTest` KDoc "오라클 규율"
 * 규율 승계). renderer 하네스의 [LayoutEngine] 은 기존 [DefaultPageRendererTest] 와 동일하게
 * relaxed mock + `lineLayoutRegistry` value-class 우회 stub 을 사용한다.
 *
 * # 구동 입도
 *
 * [DefaultPageRenderer.render] 직접 구동으로 확정한다 — "overlays 가 서브렌더러에 도달"하는
 * 최단 사슬이 오라클 순수성이 가장 높다. `renderViewport` 경유(pageTop 축 결합)는 이미
 * `ElementLayerOwnerPageTopRenderTest` 의 RenderingPipeline 가드가 committed pageTop 축을
 * 봉인하므로 중복이다.
 */
@RunWith(RobolectricTestRunner::class)
@Config(manifest = Config.NONE)
class PromotedPageRenderReachabilityTest : BaseTest() {

    private lateinit var layoutEngine: LayoutEngine
    private lateinit var textRenderer: TextRenderer
    private lateinit var strokeRenderer: StrokeRenderer
    private lateinit var shapeRenderer: ShapeRenderer
    private lateinit var imageRenderer: ImageRenderer
    private lateinit var backgroundRenderer: BackgroundRenderer
    private lateinit var pageRenderer: DefaultPageRenderer

    /**
     * paragraphId.raw -> ParagraphLineLayout 매핑 registry — MockK + inline value class 우회
     * (`DefaultPageRendererTest.kt:95-107` 선례 승계).
     */
    private val lineLayoutRegistry = mutableMapOf<String, ParagraphLineLayout>()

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

        every { layoutEngine.computeContentArea(any()) } returns contentArea

        lineLayoutRegistry.clear()
        every { layoutEngine.getLineLayout(any(), any(), any()) } answers {
            val invokedParagraphIdRaw = secondArg<String>()
            lineLayoutRegistry[invokedParagraphIdRaw]
        }
    }

    @Test
    fun `promoted page overlay reaches strokeRenderer through render`() {
        // fixture 구축 — 실 LayoutEngineImpl 로 오버플로 + 격상 산출.
        val fixtureEngine = LayoutEngineImpl(
            textMeasurement = MockTextMeasurement(),
            lineBreaker = MockSingleLineBreaker(singleLineHeight = 50_000L),
            cacheConfig = LayoutCacheConfig.default(),
            formulaFonts = TestFormulaFonts,
            logger = NoOpLogger
        )
        val (doc, pageId) = LayoutEngineV2Fixtures.overflowDocument()
        val overflowed = fixtureEngine.layoutDocument(doc)
        val parent = overflowed.pages.first { it.id == pageId } as PermanentPage
        assertThat(parent.ephemeralPageIds).hasSize(2)
        val firstChildId = parent.ephemeralPageIds[0]

        val overlay = testStroke(
            id = ElementId.generate(), bounds = RectEMU(Emu(100), Emu(100), Emu(200), Emu(200)), zOrder = 0,
            penType = PenType.PEN, color = 0xFF000000.toInt(), baseWidth = 2.0f,
            points = listOf(StrokePoint(Emu(100), Emu(100), 0.5f, 0L), StrokePoint(Emu(200), Emu(200), 0.5f, 1L))
        )
        val promotedDoc = fixtureEngine.promote(
            document = overflowed,
            ephemeralPageId = firstChildId,
            newOverlay = overlay
        ).document
        val promotedPage = promotedDoc.pages.first { it.id == firstChildId } as PermanentPage
        assertThat(promotedPage.overlays.map { it.id }).contains(overlay.id)

        // 격상 페이지의 flow paragraph 를 renderer 하네스 registry 에 등록 — LineLayout cache
        // miss 로 인한 텍스트 skip 이 overlay 렌더 도달 관측을 오염시키지 않도록 한다.
        promotedPage.flow.paragraphs.forEach { stubLineLayout(it.id.raw, totalHeight = 50_000L) }
        // computePageTextSlice 를 fixture 구축에 쓴 실 엔진으로 위임 — 슬라이스 산식을 이
        // 테스트가 재구현하지 않는다 (R4 규율). PermanentPage 분기는 Tier 3 miss 시 on-demand
        // 로 fit 을 재산출하므로 fixtureEngine 이 promotedDoc 을 직접 warm 하지 않아도 된다.
        every { layoutEngine.computePageTextSlice(any(), any()) } answers {
            fixtureEngine.computePageTextSlice(promotedDoc, PageId(secondArg<String>()))
        }

        val canvas = mockk<Canvas>(relaxed = true)
        val mediaContext = RenderMediaContext(
            target = RenderTarget.Screen,
            dpi = 320f,
            dirtyRect = null,
            reservedColor = ColorSpaceHint.SRGB,
            bodies = TestBodies.store
        )

        pageRenderer.render(canvas, promotedDoc, promotedPage, mediaContext)

        verify(atLeast = 1) {
            strokeRenderer.render(
                canvas,
                match<StrokeElement> { it.id == overlay.id },
                mediaContext
            )
        }
    }

    private fun stubLineLayout(paragraphIdRaw: String, totalHeight: Long) {
        val singleLine = LineInfo(
            lineIndex = 0,
            segments = emptyList(),
            lineHeight = Emu(totalHeight),
            baselineOffset = Emu((totalHeight * 0.8).toLong()),
            width = Emu(0L),
            endCharOffset = 0
        )
        lineLayoutRegistry[paragraphIdRaw] = ParagraphLineLayout(
            paragraphId = paragraphIdRaw,
            lines = listOf(singleLine),
            totalHeight = Emu(totalHeight)
        )
    }
}
