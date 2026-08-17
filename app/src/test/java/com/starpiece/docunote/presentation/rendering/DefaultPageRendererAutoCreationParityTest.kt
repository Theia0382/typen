package com.starpiece.docunote.presentation.rendering

import android.graphics.Canvas
import com.google.common.truth.Truth.assertThat
import com.starpiece.docunote.BaseTest
import com.starpiece.docunote.domain.document.model.Document
import com.starpiece.docunote.domain.document.model.DocumentId
import com.starpiece.docunote.domain.document.model.EphemeralPage
import com.starpiece.docunote.domain.document.model.Paragraph
import com.starpiece.docunote.domain.document.model.PermanentPage
import com.starpiece.docunote.domain.layout.LayoutEngine
import com.starpiece.docunote.domain.layout.LayoutEngineImpl
import com.starpiece.docunote.domain.layout.cache.LayoutCacheConfig
import com.starpiece.docunote.domain.layout.fixtures.LayoutEngineV2Fixtures
import com.starpiece.docunote.domain.layout.fixtures.MockSingleLineBreaker
import com.starpiece.docunote.domain.layout.fixtures.MockTextMeasurement
import com.starpiece.docunote.domain.layout.model.LineInfo
import com.starpiece.docunote.domain.layout.model.ParagraphLineLayout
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
 * Auto-Creation (실 [LayoutEngineImpl] 구동) 산출 [EphemeralPage] 를 [DefaultPageRenderer] 로
 * 실제 렌더시킨 결과의 렌더 정합 가드 (AC3-c 렌더 축).
 *
 * [DefaultPageRendererTest] 의 DPR-4 계열은 손조립 [com.starpiece.docunote.domain.document.model.FlowRange]
 * 로 "몇 개" paragraph 가 렌더됐는지만 단언한다. 본 클래스는 실 Auto-Creation 이 산출한
 * flowRange 로 렌더한 결과가 **어느 paragraph** 인지까지 단언해, ADR-0023 D1 합집합 모델의
 * fit 경계 시작 자식이 렌더 계층에서도 올바른 뷰포트 슬라이스를 만들어냄을 실증한다.
 *
 * # 오라클 규율 — replica 금지
 *
 * 기대 paragraph 텍스트는 이 테스트가 직접 명시한 **독립 리터럴**이다. [DefaultPageRenderer]
 * 의 `sliceViewportParagraphs` 슬라이스 산식은 private 이고 클래스 자체가
 * `android.graphics.Canvas` 에 의존해 순수 JVM 도메인 패키지에서 호출 경로가 없다 —
 * 여기서 그 산식을 재유도해 기대값을 만들면 replica 오라클이 되어 false-green 을 재생산하므로,
 * 기대값은 4 fit/page(height 200,000 EMU / lineHeight 50,000 EMU) · 10 paragraph 라는
 * 고정 파라미터로부터 사전에 알려진 상수(`LayoutEngineImplAutoCreationTest` 동일 파라미터
 * 선례 — 첫 자식 flowRange=[4,8), 둘째 자식 flowRange=[8,10))를 리터럴로 명시한다.
 *
 * @see DefaultPageRenderer
 * @see DefaultPageRendererTest
 */
@RunWith(RobolectricTestRunner::class)
@Config(manifest = Config.NONE, sdk = [33])
class DefaultPageRendererAutoCreationParityTest : BaseTest() {

    private lateinit var layoutEngine: LayoutEngine
    private lateinit var textRenderer: TextRenderer
    private lateinit var pageRenderer: DefaultPageRenderer

    /** paragraphId.raw -> ParagraphLineLayout 매핑 registry (MockK inline value class 우회). */
    private val lineLayoutRegistry = mutableMapOf<String, ParagraphLineLayout>()

    private val contentArea = RectEMU(left = 0L, top = 0L, right = 100_000L, bottom = 200_000L)

    @Before
    fun setUp() {
        layoutEngine = mockk(relaxed = true)
        textRenderer = mockk(relaxed = true)
        val strokeRenderer: StrokeRenderer = mockk(relaxed = true)
        val shapeRenderer: ShapeRenderer = mockk(relaxed = true)
        val imageRenderer: ImageRenderer = mockk(relaxed = true)
        val backgroundRenderer: BackgroundRenderer = mockk(relaxed = true)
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

    private fun stubLineLayout(paragraph: Paragraph, totalHeight: Long = 10_000L) {
        val singleLine = LineInfo(
            lineIndex = 0,
            segments = emptyList(),
            lineHeight = totalHeight,
            baselineOffset = (totalHeight * 0.8).toLong(),
            width = 0L,
            endCharOffset = 0
        )
        lineLayoutRegistry[paragraph.id.raw] = ParagraphLineLayout(
            paragraphId = paragraph.id.raw,
            lines = listOf(singleLine),
            totalHeight = totalHeight
        )
    }

    private fun makeMediaContext(): RenderMediaContext = RenderMediaContext(
        target = RenderTarget.Screen,
        dpi = 320f,
        dirtyRect = null,
        reservedColor = ColorSpaceHint.SRGB
    )

    /**
     * 4 fit/page (height 200,000 EMU / lineHeight 50,000 EMU), 10 paragraph 오버플로 문서를
     * 실 [LayoutEngineImpl] 로 구동 — 첫 자식 flowRange=[4,8), 둘째 자식 flowRange=[8,10).
     */
    private fun overflowedParentAndChildren(): Triple<PermanentPage, EphemeralPage, EphemeralPage> {
        val engine = LayoutEngineImpl(
            textMeasurement = MockTextMeasurement(),
            lineBreaker = MockSingleLineBreaker(singleLineHeight = 50_000L),
            cacheConfig = LayoutCacheConfig.default()
        )
        val settings = LayoutEngineV2Fixtures.smallPageSettings(heightEmu = 200_000L)
        val paragraphs = (1..10).map { LayoutEngineV2Fixtures.paragraph(text = "P$it") }
        val page = LayoutEngineV2Fixtures.permanentPage(pageSettings = settings, paragraphs = paragraphs)
        val doc = LayoutEngineV2Fixtures.document(pages = listOf(page))

        val result = engine.layoutDocument(doc)
        val parent = result.pages.first { it.id == page.id } as PermanentPage
        // 실물 오버플로 산출 사전 확인 — 자식 2 개 미형성이면 본 가드가 공허해진다.
        assertThat(parent.ephemeralPageIds).hasSize(2)
        val firstChild = result.pages.first { it.id == parent.ephemeralPageIds[0] } as EphemeralPage
        val secondChild = result.pages.first { it.id == parent.ephemeralPageIds[1] } as EphemeralPage
        return Triple(parent, firstChild, secondChild)
    }

    @Test
    fun `first Auto-Creation child renders exactly the fit-boundary paragraph slice P5 through P8`() {
        val canvas = mockk<Canvas>(relaxed = true)
        val (parent, firstChild, secondChild) = overflowedParentAndChildren()
        parent.flow.paragraphs.forEach { stubLineLayout(it) }
        // 전 페이지를 담는다 — parent.ephemeralPageIds 가 2 개인데 자식 1 개만 실으면 문서가
        // 도메인 불변식(I-PP2 자식 인스턴스 대응 / I-D3)을 위반한 상태가 되어, "실 Auto-Creation
        // 산출물" 이라는 본 가드의 전제가 조립 단계에서 약해진다. 슬라이스는 parent.flow 와
        // 대상 page 의 flowRange 에만 의존하므로 렌더 대상만 바꿔 단언은 그대로 성립한다.
        val document = Document(
            id = DocumentId.generate(),
            pages = listOf(parent, firstChild, secondChild),
            metadata = null
        )

        pageRenderer.render(canvas, document, firstChild, makeMediaContext())

        val renderedParagraphs = mutableListOf<Paragraph>()
        verify(exactly = 4) {
            textRenderer.renderParagraph(
                canvas = canvas,
                paragraph = capture(renderedParagraphs),
                lineLayout = any(),
                paragraphTopPageLocal = any(),
                mediaContext = any()
            )
        }
        // 독립 리터럴 기대값 — flowRange 로부터 재계산하지 않는다.
        assertThat(renderedParagraphs.map { it.runs.first().text })
            .containsExactly("P5", "P6", "P7", "P8")
            .inOrder()
    }

    @Test
    fun `second Auto-Creation child renders exactly the fit-boundary paragraph slice P9 through P10`() {
        val canvas = mockk<Canvas>(relaxed = true)
        val (parent, firstChild, secondChild) = overflowedParentAndChildren()
        parent.flow.paragraphs.forEach { stubLineLayout(it) }
        val document = Document(
            id = DocumentId.generate(),
            pages = listOf(parent, firstChild, secondChild),
            metadata = null
        )

        pageRenderer.render(canvas, document, secondChild, makeMediaContext())

        val renderedParagraphs = mutableListOf<Paragraph>()
        verify(exactly = 2) {
            textRenderer.renderParagraph(
                canvas = canvas,
                paragraph = capture(renderedParagraphs),
                lineLayout = any(),
                paragraphTopPageLocal = any(),
                mediaContext = any()
            )
        }
        assertThat(renderedParagraphs.map { it.runs.first().text })
            .containsExactly("P9", "P10")
            .inOrder()
    }
}
