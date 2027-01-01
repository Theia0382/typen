package com.starpiece.typen.core.rendering

import com.starpiece.typen.document.Emu
import android.graphics.Canvas
import com.google.common.truth.Truth.assertThat
import com.starpiece.typen.document.model.Document
import com.starpiece.typen.document.DocumentId
import com.starpiece.typen.document.model.EphemeralPage
import com.starpiece.typen.document.PageId
import com.starpiece.typen.document.PageSettings
import com.starpiece.typen.document.model.Paragraph
import com.starpiece.typen.document.ParagraphFormat
import com.starpiece.typen.document.model.PermanentPage
import com.starpiece.typen.document.model.TextFlow
import com.starpiece.typen.document.LayoutEngine
import com.starpiece.typen.document.layout.domain.LayoutEngineImpl
import com.starpiece.typen.document.LayoutCacheConfig
import com.starpiece.typen.document.CursorAffinity
import com.starpiece.typen.document.LineInfo
import com.starpiece.typen.document.PageTextSlice
import com.starpiece.typen.document.ParagraphLineLayout
import com.starpiece.typen.document.layout.domain.testing.LayoutEngineV2Fixtures
import com.starpiece.typen.document.layout.domain.testing.MockSingleLineBreaker
import com.starpiece.typen.document.layout.domain.testing.MockTextMeasurement
import com.starpiece.typen.document.layout.domain.testing.RegistryLineBreaker
import com.starpiece.typen.document.layout.domain.testing.segmentedLineLayout
import com.starpiece.typen.core.testing.BaseTest
import com.starpiece.typen.document.PointEMU
import com.starpiece.typen.document.RectEMU
import io.mockk.clearMocks
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import org.junit.Assert.assertThrows
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import com.starpiece.typen.document.model.domain.testing.TestBodies
import com.starpiece.typen.document.layout.domain.testing.TestFormulaFonts
import com.starpiece.typen.platform.logging.api.NoOpLogger

/**
 * Auto-Creation (실 [LayoutEngineImpl] 구동) 산출 [EphemeralPage] 를 [DefaultPageRenderer] 로
 * 실제 렌더시킨 결과의 렌더 정합 가드 (AC3-c 렌더 축) — 통합 정직성의 **load-bearing** 오라클.
 *
 * [DefaultPageRendererTest] 의 DPR-4 계열은 손조립 [com.starpiece.typen.document.model.FlowRange]
 * 로 "몇 개" paragraph 가 렌더됐는지만 단언한다. 본 클래스는 실 Auto-Creation 이 산출한
 * flowRange 로 렌더한 결과가 **어느 paragraph** 인지까지 단언해, ADR-0023 D1 합집합 모델의
 * fit 경계 시작 자식이 렌더 계층에서도 올바른 뷰포트 슬라이스를 만들어냄을 실증한다.
 *
 * # 오라클 규율 — replica 금지
 *
 * 기대 paragraph 텍스트는 이 테스트가 직접 명시한 **독립 리터럴**이다. [DefaultPageRenderer]
 * 는 slice entry 를 그대로 소비할 뿐 슬라이스 산식을 보유하지 않으므로, 기대값은 fixture
 * 파라미터(문단 line 수·lineHeight·contentArea.height)로부터 이 테스트가 직접 손계산한다 —
 * `computePageTextSlice` 자체를 호출해 기대값을 만들면 replica 오라클이 되므로 그렇게 하지
 * 않는다. leg P5~P10 두 테스트의 기대값은 4 fit/page(height 200,000 EMU / lineHeight 50,000
 * EMU) · 10 paragraph 라는 고정 파라미터로부터 사전에 알려진 상수(`LayoutEngineImplAutoCreationTest`
 * 동일 파라미터 선례 — 첫 자식 flowRange=[4,8), 둘째 자식 flowRange=[8,10))를 리터럴로 명시한다.
 *
 * # 걸침(straddle) 케이스 c-1 ~ c-6 (§3.8-c)
 *
 * | ID | 시나리오 |
 * |:-:|---|
 * | c-1 | regime 1 — 자식 `startCharInPara > 0` 단일 걸침 |
 * | c-2 | regime 2 — 문단 경계 정렬 오버플로 (over-fit 문단 부모에서 완전 배제) |
 * | c-3 | 3 페이지 chain 중간 자식 — start·end 양측 절단 |
 * | c-4 | Tier3 캐시 warm 축 가드 — `layoutDocument` 미구동 새 [LayoutEngineImpl] 로도 fit 이 정합 |
 * | c-5 | caret ↔ render 동시 대조 — **각각** 독립 리터럴과 비교 (상호 비교 금지) |
 * | c-6 | spaceBefore>0 걸침 — 렌더·caret 결합층 spacing 가드, **각각** 독립 리터럴과 비교 |
 *
 * 이 6 케이스는 [layoutEngine] mockk 대역을 쓰지 않고 **실 [LayoutEngineImpl] 인스턴스를
 * [DefaultPageRenderer] 에 직접 주입**한다 — `computeContentArea`/`getLineLayout`/
 * `computePageTextSlice` 전부가 같은 실 도메인 산출물이므로 "슬라이스를 준수한다"(P-G1/P-G2)
 * 와 "fit 이 옳다"(본 클래스)를 함께 증명하는 유일한 계층이다(§3.8-c 서두). line 분할은
 * `MockMultiLineBreaker`(`segments = emptyList()`) 대신 이 파일 전용
 * [RegistryLineBreaker]/[threeLineLayout] 을 쓴다 — 공유 breaker 의 빈 `segments` 는
 * `findLineIndexForOffset` 를 항상 마지막 line 으로 퇴화시켜(규율 ⑤) 걸침 절단 지점이
 * 무증상으로 틀려도 GREEN 이 되는 false-green 표면을 열기 때문이다
 * (`LayoutEngineImplPageTextSliceTest` 의 동일 근거 채택).
 *
 * @see DefaultPageRenderer
 * @see DefaultPageRendererTest
 */
@RunWith(RobolectricTestRunner::class)
@Config(manifest = Config.NONE)
class DefaultPageRendererAutoCreationParityTest : BaseTest() {

    private lateinit var layoutEngine: LayoutEngine
    private lateinit var textRenderer: TextRenderer
    private lateinit var pageRenderer: DefaultPageRenderer

    /** paragraphId.raw -> ParagraphLineLayout 매핑 registry (MockK inline value class 우회). */
    private val lineLayoutRegistry = mutableMapOf<String, ParagraphLineLayout>()

    private val contentArea = RectEMU(left = Emu(0L), top = Emu(0L), right = Emu(100_000L), bottom = Emu(200_000L))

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
            lineHeight = Emu(totalHeight),
            baselineOffset = Emu((totalHeight * 0.8).toLong()),
            width = Emu(0L),
            endCharOffset = 0
        )
        lineLayoutRegistry[paragraph.id.raw] = ParagraphLineLayout(
            paragraphId = paragraph.id.raw,
            lines = listOf(singleLine),
            totalHeight = Emu(totalHeight)
        )
    }

    private fun makeMediaContext(): RenderMediaContext = RenderMediaContext(
        target = RenderTarget.Screen,
        dpi = 320f,
        dirtyRect = null,
        reservedColor = ColorSpaceHint.SRGB,
        bodies = TestBodies.store
    )

    /** [overflowedParentAndChildren] 반환 — [engine] 은 [layoutDocument] 로 이미 warm 된 실 인스턴스. */
    private data class OverflowFixture(
        val engine: LayoutEngineImpl,
        val parent: PermanentPage,
        val firstChild: EphemeralPage,
        val secondChild: EphemeralPage
    )

    /**
     * 4 fit/page (height 200,000 EMU / lineHeight 50,000 EMU), 10 paragraph 오버플로 문서를
     * 실 [LayoutEngineImpl] 로 구동 — 첫 자식 flowRange=[4,8), 둘째 자식 flowRange=[8,10).
     */
    private fun overflowedParentAndChildren(): OverflowFixture {
        val engine = LayoutEngineImpl(
            textMeasurement = MockTextMeasurement(),
            lineBreaker = MockSingleLineBreaker(singleLineHeight = 50_000L),
            cacheConfig = LayoutCacheConfig.default(),
            formulaFonts = TestFormulaFonts,
            logger = NoOpLogger
        )
        val (doc, pageId) = LayoutEngineV2Fixtures.overflowDocument()

        val result = engine.layoutDocument(doc)
        val parent = result.pages.first { it.id == pageId } as PermanentPage
        // 실물 오버플로 산출 사전 확인 — 자식 2 개 미형성이면 본 가드가 공허해진다.
        assertThat(parent.ephemeralPageIds).hasSize(2)
        val firstChild = result.pages.first { it.id == parent.ephemeralPageIds[0] } as EphemeralPage
        val secondChild = result.pages.first { it.id == parent.ephemeralPageIds[1] } as EphemeralPage
        return OverflowFixture(engine, parent, firstChild, secondChild)
    }

    /**
     * `layoutEngine` mockk 대역의 `computePageTextSlice` 를 [engine](같은 문서를 만든 실
     * 인스턴스)로 위임한다 — 슬라이스 산식을 이 테스트가 재구현하지 않고, warm 캐시를 보유한
     * 실 도메인 산출물을 그대로 쓴다 (R4 규율).
     */
    private fun delegateSliceToRealEngine(engine: LayoutEngineImpl, document: Document) {
        every { layoutEngine.computePageTextSlice(any(), any()) } answers {
            engine.computePageTextSlice(document, PageId(secondArg<String>()))
        }
    }

    @Test
    fun `first Auto-Creation child renders exactly the fit-boundary paragraph slice P5 through P8`() {
        val canvas = mockk<Canvas>(relaxed = true)
        val fixture = overflowedParentAndChildren()
        val parent = fixture.parent
        val firstChild = fixture.firstChild
        val secondChild = fixture.secondChild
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
        delegateSliceToRealEngine(fixture.engine, document)

        pageRenderer.render(canvas, document, firstChild, makeMediaContext())

        val renderedParagraphs = mutableListOf<Paragraph>()
        verify(exactly = 4) {
            textRenderer.renderParagraph(
                canvas = canvas,
                paragraph = capture(renderedParagraphs),
                lineLayout = any(),
                visibleLines = any(),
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
        val fixture = overflowedParentAndChildren()
        val parent = fixture.parent
        val firstChild = fixture.firstChild
        val secondChild = fixture.secondChild
        parent.flow.paragraphs.forEach { stubLineLayout(it) }
        val document = Document(
            id = DocumentId.generate(),
            pages = listOf(parent, firstChild, secondChild),
            metadata = null
        )
        delegateSliceToRealEngine(fixture.engine, document)

        pageRenderer.render(canvas, document, secondChild, makeMediaContext())

        val renderedParagraphs = mutableListOf<Paragraph>()
        verify(exactly = 2) {
            textRenderer.renderParagraph(
                canvas = canvas,
                paragraph = capture(renderedParagraphs),
                lineLayout = any(),
                visibleLines = any(),
                paragraphTopPageLocal = any(),
                mediaContext = any()
            )
        }
        assertThat(renderedParagraphs.map { it.runs.first().text })
            .containsExactly("P9", "P10")
            .inOrder()
    }

    // ==================== 걸침(straddle) c-1 ~ c-6 fixtures (§3.8-c) ====================

    /**
     * [paragraph] 의 실제 run 텍스트를 정확히 3 line 에 균등 분배하고, 각 line 의
     * `segments`/`endCharOffset` 을 그 char 범위와 정합시킨다(규율 ⑤). 텍스트 길이는 3 의
     * 배수여야 한다(fixture 단순화 — c-1~c-6 은 모두 9 자 텍스트를 쓴다).
     */
    private fun threeLineLayout(paragraph: Paragraph, lineHeight: Long = 50_000L): ParagraphLineLayout {
        val textLength = paragraph.runs.first().text.length
        require(textLength % 3 == 0 && textLength > 0) {
            "fixture text length must be a positive multiple of 3: $textLength"
        }
        return segmentedLineLayout(paragraph, List(3) { lineHeight })
    }

    /** [LayoutEngineImpl] 을 직접 주입한 실 도메인 × 실 렌더러 합성 [DefaultPageRenderer]. */
    private fun realPageRenderer(engine: LayoutEngineImpl, tr: TextRenderer): DefaultPageRenderer = DefaultPageRenderer(
        layoutEngine = engine,
        textRenderer = tr,
        strokeRenderer = mockk(relaxed = true),
        shapeRenderer = mockk(relaxed = true),
        imageRenderer = mockk(relaxed = true),
        backgroundRenderer = mockk(relaxed = true)
    )

    /**
     * c-1/c-4/c-5/c-6 공용 2 문단 걸침 fixture — P0(3 line, 각 50,000 EMU) 전체(150,000) fit +
     * P1(3 line) 은 line0(50,000) 만 fit(누적 200,000 ≤ contentArea.height 220,000, +line1
     * 은 250,000 > 220,000) — 자식 1 개(P1 의 line1·2)만 형성되는 regime 1 단일 걸침.
     *
     * [p1Format] 은 c-6(spaceBefore>0 걸침) 전용 파라미터 — 기본값(spaceBefore=0)은 c-1/c-4/c-5
     * 의 거동을 그대로 보존한다. 20,000(= contentArea.height 220,000 − 누적 200,000) 이하로
     * 유지해야 P1 line0 의 부모 fit 판정(§3.3 `accumulatedHeight + line.lineHeight >
     * contentHeight` 초과 검사)이 이 값 때문에 뒤집히지 않는다.
     */
    private class StraddleFixture(
        val engine: LayoutEngineImpl,
        val document: Document,
        val parent: PermanentPage,
        val child: EphemeralPage,
        val p0: Paragraph,
        val p1: Paragraph
    )

    private fun straddleTwoParagraphFixture(p1Format: ParagraphFormat = ParagraphFormat()): StraddleFixture {
        val breaker = RegistryLineBreaker()
        val p0 = LayoutEngineV2Fixtures.paragraph(text = "AAABBBCCC")
        val p1 = LayoutEngineV2Fixtures.paragraph(text = "DDDEEEFFF", format = p1Format)
        breaker.register(p0, threeLineLayout(p0))
        breaker.register(p1, threeLineLayout(p1))
        val settings = LayoutEngineV2Fixtures.smallPageSettings(heightEmu = 220_000L)
        val page = LayoutEngineV2Fixtures.permanentPage(pageSettings = settings, paragraphs = listOf(p0, p1))
        val doc = LayoutEngineV2Fixtures.document(pages = listOf(page))
        val engine = LayoutEngineImpl(
            textMeasurement = MockTextMeasurement(),
            lineBreaker = breaker,
            cacheConfig = LayoutCacheConfig.default(),
            formulaFonts = TestFormulaFonts,
            logger = NoOpLogger
        )
        val result = engine.layoutDocument(doc)
        val parent = result.pages.first { it.id == page.id } as PermanentPage
        assertThat(parent.ephemeralPageIds).hasSize(1)
        val child = result.pages.first { it.id == parent.ephemeralPageIds[0] } as EphemeralPage
        return StraddleFixture(engine, result, parent, child, p0, p1)
    }

    /**
     * c-1: regime 1 — 자식 `startCharInPara > 0` 단일 걸침. 부모는 P0 전체 + P1 line0 만,
     * 자식은 P1 line1·2 만 — 두 렌더 호출 집합에 걸쳐 P1 의 line 이 서로소이며 합집합이
     * 문단 전체(0..2)임을 봉인한다(AC1).
     */
    @Test
    fun `c-1 regime 1 straddle child renders lines that are disjoint from and complete the parent`() {
        val canvas = mockk<Canvas>(relaxed = true)
        val fixture = straddleTwoParagraphFixture()
        val tr = mockk<TextRenderer>(relaxed = true)
        val renderer = realPageRenderer(fixture.engine, tr)
        val ctx = makeMediaContext()

        renderer.render(canvas, fixture.document, fixture.parent, ctx)
        val parentParagraphs = mutableListOf<Paragraph>()
        val parentVisibleLines = mutableListOf<IntRange>()
        val parentY = mutableListOf<PointEMU>()
        verify(exactly = 2) {
            tr.renderParagraph(
                canvas, capture(parentParagraphs), any(), capture(parentVisibleLines), capture(parentY), any()
            )
        }
        assertThat(parentParagraphs.map { it.id }).containsExactly(fixture.p0.id, fixture.p1.id).inOrder()
        assertThat(parentVisibleLines).containsExactly(0..2, 0..0).inOrder()
        // 독립 리터럴 — P0 은 contentArea.top(0), P1 은 P0 높이(150,000)만큼 하향.
        assertThat(parentY[0].y).isEqualTo(Emu(0L))
        assertThat(parentY[1].y).isEqualTo(Emu(150_000L))
        // 다음 render() 의 verify 가 이 호출들과 섞이지 않도록 기록만 초기화(stub 은 유지).
        clearMocks(tr, answers = false, recordedCalls = true)

        renderer.render(canvas, fixture.document, fixture.child, ctx)
        val childParagraphs = mutableListOf<Paragraph>()
        val childVisibleLines = mutableListOf<IntRange>()
        val childY = mutableListOf<PointEMU>()
        verify(exactly = 1) {
            tr.renderParagraph(
                canvas, capture(childParagraphs), any(), capture(childVisibleLines), capture(childY), any()
            )
        }
        assertThat(childParagraphs.single().id).isEqualTo(fixture.p1.id)
        assertThat(childVisibleLines.single()).isEqualTo(1..2)
        // 독립 리터럴 — 자식 첫(유일) entry 는 contentArea.top 그대로(한 줄 하향 오프셋 소멸, AC2).
        assertThat(childY.single().y).isEqualTo(Emu(0L))

        // AC1 — P1 의 line 집합이 부모·자식 사이 서로소 + 합집합 = 문단 전체.
        val parentP1Lines = parentVisibleLines[1].toSet()
        val childP1Lines = childVisibleLines.single().toSet()
        assertThat(parentP1Lines.intersect(childP1Lines)).isEmpty()
        assertThat(parentP1Lines union childP1Lines).isEqualTo((0..2).toSet())
    }

    /**
     * c-2: regime 2 — 문단 경계 정렬 오버플로. P0(3 line, 150,000) 이 contentArea.height
     * (150,000) 를 정확히 채워, P1 은 line0 조차 부모에 들어가지 않는다 — over-fit 문단이
     * 부모의 renderParagraph 호출에서 완전히 배제됨을 봉인한다(AC1 — P-G1 과 같은 regime
     * 이지만 여기서는 실 도메인 fit 으로 재현한다).
     */
    @Test
    fun `c-2 regime 2 boundary-aligned overflow excludes the over-fit paragraph from the parent entirely`() {
        val canvas = mockk<Canvas>(relaxed = true)
        val breaker = RegistryLineBreaker()
        val p0 = LayoutEngineV2Fixtures.paragraph(text = "AAABBBCCC")
        val p1 = LayoutEngineV2Fixtures.paragraph(text = "DDDEEEFFF")
        breaker.register(p0, threeLineLayout(p0))
        breaker.register(p1, threeLineLayout(p1))
        val settings = LayoutEngineV2Fixtures.smallPageSettings(heightEmu = 150_000L)
        val page = LayoutEngineV2Fixtures.permanentPage(pageSettings = settings, paragraphs = listOf(p0, p1))
        val doc = LayoutEngineV2Fixtures.document(pages = listOf(page))
        val engine = LayoutEngineImpl(
            textMeasurement = MockTextMeasurement(),
            lineBreaker = breaker,
            cacheConfig = LayoutCacheConfig.default(),
            formulaFonts = TestFormulaFonts,
            logger = NoOpLogger
        )
        val result = engine.layoutDocument(doc)
        val parent = result.pages.first { it.id == page.id } as PermanentPage
        assertThat(parent.ephemeralPageIds).hasSize(1)
        val child = result.pages.first { it.id == parent.ephemeralPageIds[0] } as EphemeralPage
        val tr = mockk<TextRenderer>(relaxed = true)
        val renderer = realPageRenderer(engine, tr)
        val ctx = makeMediaContext()

        renderer.render(canvas, result, parent, ctx)
        verify(exactly = 0) {
            tr.renderParagraph(canvas, match<Paragraph> { it.id == p1.id }, any(), any(), any(), any())
        }
        verify(exactly = 1) {
            tr.renderParagraph(canvas, match<Paragraph> { it.id == p0.id }, any(), any(), any(), any())
        }

        renderer.render(canvas, result, child, ctx)
        val childVisibleLines = mutableListOf<IntRange>()
        val childY = mutableListOf<PointEMU>()
        verify(exactly = 1) {
            tr.renderParagraph(
                canvas, match<Paragraph> { it.id == p1.id }, any(), capture(childVisibleLines), capture(childY), any()
            )
        }
        assertThat(childVisibleLines.single()).isEqualTo(0..2)
        assertThat(childY.single().y).isEqualTo(Emu(0L))
    }

    /**
     * c-3: 3 페이지 chain 중간 자식(P0/P1/P2, 각 3 line) — 부모는 P0 전체 + P1 line0, 중간
     * 자식은 P1 line1·2 + P2 line0·1(start·end 양측 절단), 마지막 자식은 P2 line2 만. AC1
     * 문면의 "chain 상·하단 모두" 를 렌더러층에서 봉인한다.
     */
    @Test
    fun `c-3 three-page chain middle child truncates both its start and its end`() {
        val canvas = mockk<Canvas>(relaxed = true)
        val breaker = RegistryLineBreaker()
        val p0 = LayoutEngineV2Fixtures.paragraph(text = "AAABBBCCC")
        val p1 = LayoutEngineV2Fixtures.paragraph(text = "DDDEEEFFF")
        val p2 = LayoutEngineV2Fixtures.paragraph(text = "GGGHHHIII")
        breaker.register(p0, threeLineLayout(p0))
        breaker.register(p1, threeLineLayout(p1))
        breaker.register(p2, threeLineLayout(p2))
        val settings = LayoutEngineV2Fixtures.smallPageSettings(heightEmu = 220_000L)
        val page = LayoutEngineV2Fixtures.permanentPage(pageSettings = settings, paragraphs = listOf(p0, p1, p2))
        val doc = LayoutEngineV2Fixtures.document(pages = listOf(page))
        val engine = LayoutEngineImpl(
            textMeasurement = MockTextMeasurement(),
            lineBreaker = breaker,
            cacheConfig = LayoutCacheConfig.default(),
            formulaFonts = TestFormulaFonts,
            logger = NoOpLogger
        )
        val result = engine.layoutDocument(doc)
        val parent = result.pages.first { it.id == page.id } as PermanentPage
        // 실물 3 페이지 chain 사전 확인 — 자식 2 개 미형성이면 본 가드가 공허해진다.
        assertThat(parent.ephemeralPageIds).hasSize(2)
        val middleChild = result.pages.first { it.id == parent.ephemeralPageIds[0] } as EphemeralPage
        val lastChild = result.pages.first { it.id == parent.ephemeralPageIds[1] } as EphemeralPage
        val tr = mockk<TextRenderer>(relaxed = true)
        val renderer = realPageRenderer(engine, tr)
        val ctx = makeMediaContext()

        renderer.render(canvas, result, parent, ctx)
        val parentVisibleLines = mutableListOf<IntRange>()
        verify(exactly = 2) {
            tr.renderParagraph(canvas, any(), any(), capture(parentVisibleLines), any(), any())
        }
        assertThat(parentVisibleLines).containsExactly(0..2, 0..0).inOrder() // P0, P1[0..0]
        clearMocks(tr, answers = false, recordedCalls = true)

        renderer.render(canvas, result, middleChild, ctx)
        val middleParagraphs = mutableListOf<Paragraph>()
        val middleVisibleLines = mutableListOf<IntRange>()
        val middleY = mutableListOf<PointEMU>()
        verify(exactly = 2) {
            tr.renderParagraph(
                canvas, capture(middleParagraphs), any(), capture(middleVisibleLines), capture(middleY), any()
            )
        }
        assertThat(middleParagraphs.map { it.id }).containsExactly(p1.id, p2.id).inOrder()
        assertThat(middleVisibleLines).containsExactly(1..2, 0..1).inOrder()
        assertThat(middleY[0].y).isEqualTo(Emu(0L)) // 중간 자식 첫 entry — contentArea.top
        assertThat(middleY[1].y).isEqualTo(Emu(100_000L)) // P1 잔여(line1·2) 높이
        clearMocks(tr, answers = false, recordedCalls = true)

        renderer.render(canvas, result, lastChild, ctx)
        val lastVisibleLines = mutableListOf<IntRange>()
        val lastY = mutableListOf<PointEMU>()
        verify(exactly = 1) {
            tr.renderParagraph(
                canvas, match<Paragraph> { it.id == p2.id }, any(), capture(lastVisibleLines), capture(lastY), any()
            )
        }
        assertThat(lastVisibleLines.single()).isEqualTo(2..2)
        assertThat(lastY.single().y).isEqualTo(Emu(0L))

        // AC1 chain 상·하단 — P1: 부모{0} ∪ 중간자식{1,2} = 전체, 서로소.
        val p1Lines = parentVisibleLines[1].toSet() union middleVisibleLines[0].toSet()
        assertThat(parentVisibleLines[1].toSet().intersect(middleVisibleLines[0].toSet())).isEmpty()
        assertThat(p1Lines).isEqualTo((0..2).toSet())
        // P2: 중간자식{0,1} ∪ 마지막자식{2} = 전체, 서로소.
        val p2Lines = middleVisibleLines[1].toSet() union lastVisibleLines.single().toSet()
        assertThat(middleVisibleLines[1].toSet().intersect(lastVisibleLines.single().toSet())).isEmpty()
        assertThat(p2Lines).isEqualTo((0..2).toSet())
    }

    /**
     * c-4 (Tier3 캐시 warm 축 가드): [straddleTwoParagraphFixture] 를 만든 **warm** 엔진이
     * 아니라 `layoutDocument` 를 한 번도 구동하지 않은 **새** [LayoutEngineImpl](같은
     * breaker/설정 — warm 엔진과 바이트 동일한 layout 을 재등록)로 부모·자식을 렌더해도 line
     * 집합이 여전히 서로소 + 합집합 = 전체다.
     *
     * # 검출 범위 한정
     *
     * 두 엔진의 line 분할이 재등록으로 구성상 항등이므로, 본 케이스가 검출할 수 있는 것은
     * Tier3 metric 캐시 miss 시 재산출 경로의 회귀뿐이다 — 매체 proxy 가 아니다. "경계를 만든
     * layout ≠ 렌더 시점 layout"(교차 엔진 발산) regime 은 원리적으로 표현하지 못하며, 그
     * regime 은 [DefaultPageRendererCrossEngineGuardTest](XR-1)가 별도로 봉인한다.
     */
    @Test
    fun `c-4 a warm-equivalent re-registered engine still produces disjoint complete line coverage`() {
        val canvas = mockk<Canvas>(relaxed = true)
        val fixture = straddleTwoParagraphFixture()
        val coldBreaker = RegistryLineBreaker()
        coldBreaker.register(fixture.p0, threeLineLayout(fixture.p0))
        coldBreaker.register(fixture.p1, threeLineLayout(fixture.p1))
        // layoutDocument 미구동 — Tier 3 metric cache 완전 비어 있는 새 엔진.
        val coldEngine = LayoutEngineImpl(
            textMeasurement = MockTextMeasurement(),
            lineBreaker = coldBreaker,
            cacheConfig = LayoutCacheConfig.default(),
            formulaFonts = TestFormulaFonts,
            logger = NoOpLogger
        )
        val tr = mockk<TextRenderer>(relaxed = true)
        val renderer = realPageRenderer(coldEngine, tr)
        val ctx = makeMediaContext()

        renderer.render(canvas, fixture.document, fixture.parent, ctx)
        val parentVisibleLines = mutableListOf<IntRange>()
        verify(exactly = 2) {
            tr.renderParagraph(canvas, any(), any(), capture(parentVisibleLines), any(), any())
        }
        clearMocks(tr, answers = false, recordedCalls = true)

        renderer.render(canvas, fixture.document, fixture.child, ctx)
        val childVisibleLines = mutableListOf<IntRange>()
        verify(exactly = 1) {
            tr.renderParagraph(
                canvas, match<Paragraph> { it.id == fixture.p1.id }, any(), capture(childVisibleLines), any(), any()
            )
        }

        // parent 절단점(P1 의 line0 만)과 자식 시작점(line1 부터)이 cold 엔진에서도 정확히 일치.
        assertThat(parentVisibleLines[1]).isEqualTo(0..0)
        val coldP1Lines = parentVisibleLines[1].toSet() union childVisibleLines.single().toSet()
        assertThat(parentVisibleLines[1].toSet().intersect(childVisibleLines.single().toSet())).isEmpty()
        assertThat(coldP1Lines).isEqualTo((0..2).toSet())
    }

    /**
     * c-5: caret ↔ render 동시 대조(AC2 의 실질) — 걸침 자식의 첫 가시 line 첫 char(P1 의
     * charOffset 3, line1 시작)에 대해 [LayoutEngineImpl.resolveCaretPosition] 의 `rect.top`
     * 과 [TextRenderer.renderParagraph] 의 `paragraphTopPageLocal.y` 를 **각각** 독립
     * 리터럴(`contentArea.top` = 0L)과 비교한다 — 두 값을 서로 비교하는 형태는 A-2 전환 후
     * 항진이 되므로 금지한다(§3.8-c 규율).
     */
    @Test
    fun `c-5 caret and render each independently land on contentArea top for the straddling child`() {
        val canvas = mockk<Canvas>(relaxed = true)
        val fixture = straddleTwoParagraphFixture()

        val caret = fixture.engine.resolveCaretPosition(
            fixture.document, fixture.p1.id, charOffset = 3, affinity = CursorAffinity.Downstream
        )
        assertThat(caret).isNotNull()
        assertThat(caret!!.pageId).isEqualTo(fixture.child.id)
        assertThat(caret.rect.top).isEqualTo(Emu(0L))

        val tr = mockk<TextRenderer>(relaxed = true)
        val renderer = realPageRenderer(fixture.engine, tr)
        renderer.render(canvas, fixture.document, fixture.child, makeMediaContext())
        val childY = mutableListOf<PointEMU>()
        verify(exactly = 1) {
            tr.renderParagraph(canvas, any(), any(), any(), capture(childY), any())
        }
        assertThat(childY.single().y).isEqualTo(Emu(0L))
    }

    /**
     * c-6: spaceBefore>0 걸침 — 걸침 자식의 첫(유일) entry 는 `contentArea.top +
     * spaceBefore` 다(`PageLayoutMetrics.kt` `buildParagraphSliceEntries` — 비-EMPTY entry
     * 진입 시 `acc += fmt.spaceBefore` 가산, 자식은 `acc` 가 0 에서 시작). 렌더
     * (`paragraphTopPageLocal.y`)와 caret(`resolveCaretPosition(...).rect.top`)을 **각각**
     * 독립 리터럴(`spaceBefore`)과 대조한다 — 두 값을 서로 비교하는 형태는 항진이 되므로
     * 금지한다(c-5 규율 승계).
     *
     * spaceBefore 값은 [straddleTwoParagraphFixture] KDoc 이 규정한 상한(20,000) 이하로
     * 잡아 부모의 P1 line0 fit 판정이 이 값 때문에 뒤집히지 않게 한다 — 뒤집히면 자식이
     * P1 line0 부터(현재 line1 부터가 아니라) 시작해 본 케이스의 전제(단일 entry, charOffset
     * 3 이 line1 시작)가 깨진다.
     */
    @Test
    fun `c-6 render and caret each independently include spaceBefore on the straddling child`() {
        val canvas = mockk<Canvas>(relaxed = true)
        val spaceBefore = 10_000L
        val fixture = straddleTwoParagraphFixture(p1Format = ParagraphFormat(spaceBefore = Emu(spaceBefore)))

        val caret = fixture.engine.resolveCaretPosition(
            fixture.document, fixture.p1.id, charOffset = 3, affinity = CursorAffinity.Downstream
        )
        assertThat(caret).isNotNull()
        assertThat(caret!!.pageId).isEqualTo(fixture.child.id)
        // 독립 리터럴 — contentArea.top(0) + spaceBefore.
        assertThat(caret.rect.top).isEqualTo(Emu(spaceBefore))

        val tr = mockk<TextRenderer>(relaxed = true)
        val renderer = realPageRenderer(fixture.engine, tr)
        renderer.render(canvas, fixture.document, fixture.child, makeMediaContext())
        val childY = mutableListOf<PointEMU>()
        verify(exactly = 1) {
            tr.renderParagraph(canvas, any(), any(), any(), capture(childY), any())
        }
        // 독립 리터럴 — caret.rect.top 과 상호 비교하지 않는다 (c-5 규율).
        assertThat(childY.single().y).isEqualTo(Emu(spaceBefore))
    }

    /**
     * owner 재해석 실패(§3.3 신설 fail-loud 경로) — slice 의 `ownerPermanentPageId` 가
     * [Document.pages] 에 존재하지 않으면 [RenderingException] 을 throw 한다. DPR-5(orphan
     * slice 자체가 null)와 대칭이다.
     */
    @Test
    fun `owner PermanentPage referenced by the slice is not found in Document throws RenderingException`() {
        val canvas = mockk<Canvas>(relaxed = true)
        val page = PermanentPage(
            id = PageId.generate(),
            pageSettings = PageSettings.DEFAULT,
            overlays = emptyList(),
            flow = TextFlow(paragraphs = emptyList())
        )
        val document = Document(DocumentId.generate(), listOf(page), null)
        val danglingOwnerId = PageId.generate() // document.pages 어디에도 없는 owner
        every { layoutEngine.computePageTextSlice(any(), any()) } returns PageTextSlice(
            pageId = page.id,
            ownerPermanentPageId = danglingOwnerId,
            entries = emptyList()
        )

        val exception = assertThrows(RenderingException::class.java) {
            pageRenderer.render(canvas, document, page, makeMediaContext())
        }
        assertThat(exception.message).contains("Slice owner")
        assertThat(exception.message).contains(danglingOwnerId.raw)
    }
}
