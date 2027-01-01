package com.starpiece.typen.core.rendering

import com.starpiece.typen.document.Emu
import android.graphics.Canvas
import com.google.common.truth.Truth.assertThat
import com.starpiece.typen.document.model.Document
import com.starpiece.typen.document.PageId
import com.starpiece.typen.document.model.Paragraph
import com.starpiece.typen.document.model.PermanentPage
import com.starpiece.typen.document.LayoutEngine
import com.starpiece.typen.document.layout.domain.LayoutEngineImpl
import com.starpiece.typen.document.LayoutCacheConfig
import com.starpiece.typen.document.LineInfo
import com.starpiece.typen.document.ParagraphLineLayout
import com.starpiece.typen.document.layout.domain.testing.LayoutEngineV2Fixtures
import com.starpiece.typen.document.layout.domain.testing.MockSingleLineBreaker
import com.starpiece.typen.document.layout.domain.testing.MockTextMeasurement
import com.starpiece.typen.document.layout.domain.testing.PromotionFixtures
import com.starpiece.typen.core.testing.BaseTest
import com.starpiece.typen.document.RectEMU
import io.mockk.clearMocks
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
 * 격상(promote) 산출 [Document] 를 `Document.pages` 시각 순서로 실제 [DefaultPageRenderer] 로
 * 렌더한 결과가 [머리]→[가운데]→[꼬리] 본문 읽기 순서를 보존하는지 검증하는 가드 (AC-2-1 렌더 축).
 *
 * # 보장 범위 한정
 *
 * 본 가드는 "렌더 호출 시퀀스(밴드별 paragraph 텍스트) + 밴드 선두 문단의 단조 증가" 만
 * 보장한다. clip 이후 실제 화면 가시 순서(스크롤·viewport culling 이후 무엇이 눈에 보이는가)
 * 는 이 가드의 보장 범위 밖이며, 그 축은 실기기 관측이 담당한다.
 *
 * # 오라클 규율 — replica 금지
 *
 * 기대 밴드는 [LayoutEngineV2Fixtures.overflowDocument] 의 고정 파라미터(4 fit/page,
 * height 200,000 EMU / lineHeight 50,000 EMU, 10 paragraph)로부터 사전에 알려진 독립
 * 리터럴이다 ([DefaultPageRendererAutoCreationParityTest] 동일 파라미터 선례 승계) — 프로덕션의
 * flowRange 산식이나 [DefaultPageRenderer] 의 private 슬라이스 산식을 테스트 내에서 재유도하지
 * 않는다.
 *
 * @see DefaultPageRenderer
 * @see DefaultPageRendererAutoCreationParityTest
 */
@RunWith(RobolectricTestRunner::class)
@Config(manifest = Config.NONE)
class PromotedDocumentReadingOrderParityTest : BaseTest() {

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

    /**
     * [LayoutEngineV2Fixtures.overflowDocument] 를 실 [LayoutEngineImpl] 로 분산시킨 뒤 첫
     * 자식(후행 형제 1 개 보유)을 격상한 문서 — `LayoutEngineImplPromoteSlotPreservationTest`
     * leg A 시나리오 승계.
     */
    private fun promotedDocument(): Pair<LayoutEngineImpl, Document> {
        val engine = LayoutEngineImpl(
            textMeasurement = MockTextMeasurement(),
            lineBreaker = MockSingleLineBreaker(singleLineHeight = 50_000L),
            cacheConfig = LayoutCacheConfig.default(),
            formulaFonts = TestFormulaFonts,
            logger = NoOpLogger
        )
        val (doc, pageId) = LayoutEngineV2Fixtures.overflowDocument()
        val overflowed = engine.layoutDocument(doc)
        val parentBefore = overflowed.pages.first { it.id == pageId } as PermanentPage
        // 실물 오버플로 산출 사전 확인 — 자식 2 개 미형성이면 본 가드가 공허해진다.
        assertThat(parentBefore.ephemeralPageIds).hasSize(2)
        val firstChildId = parentBefore.ephemeralPageIds[0]
        val promoted = engine.promote(
            document = overflowed,
            ephemeralPageId = firstChildId,
            newOverlay = PromotionFixtures.newStrokeOverlay()
        ).document
        return engine to promoted
    }

    /**
     * `Document.pages` 를 시각 순서 그대로 순회 렌더하고, 페이지별 밴드의 paragraph 텍스트
     * 시퀀스를 반환한다. 페이지마다 recorded call 을 비워 밴드를 분리한다 (전체 렌더 호출
     * 시퀀스는 이 순회 자체가 이미 인코딩한다).
     */
    private fun renderBands(engine: LayoutEngineImpl, document: Document): List<List<String>> {
        val canvas = mockk<Canvas>(relaxed = true)
        val mediaContext = makeMediaContext()
        document.pages.filterIsInstance<PermanentPage>().forEach { permanent ->
            permanent.flow.paragraphs.forEach { stubLineLayout(it) }
        }
        // computePageTextSlice 를 promotedDocument() 구축에 쓴 실 엔진으로 위임 (R4 규율).
        every { layoutEngine.computePageTextSlice(any(), any()) } answers {
            engine.computePageTextSlice(document, PageId(secondArg<String>()))
        }

        val renderedBands = mutableListOf<List<String>>()
        for (page in document.pages) {
            clearMocks(textRenderer, answers = false, recordedCalls = true, childMocks = false, verificationMarks = true, exclusionRules = false)
            pageRenderer.render(canvas, document, page, mediaContext)
            val captured = mutableListOf<Paragraph>()
            verify {
                textRenderer.renderParagraph(
                    canvas = canvas,
                    paragraph = capture(captured),
                    lineLayout = any(),
                    visibleLines = any(),
                    paragraphTopPageLocal = any(),
                    mediaContext = any()
                )
            }
            renderedBands += captured.map { it.runs.first().text }
        }
        return renderedBands
    }

    @Test
    fun `promoted document renders parent, promoted, and following child in original reading order`() {
        // 밴드별 paragraph 텍스트 리터럴 시퀀스 — 부모(머리) → promoted(가운데) → 후행 자식(꼬리).
        // promoted.flow 자체는 P5~P10(꼬리까지 흡수)를 담고 있으나, 슬라이스 소비 전환 이후
        // 렌더 밴드는 그 flow 의 **fit 경계까지만**(contentArea 4-line/page 이므로 P5~P8) 그려진다
        // — 나머지(P9·P10)는 이미 존재하는 후행 EphemeralPage 밴드가 정확히 이어받는다. 전량 렌더
        // 시절의 오라클은 promoted 밴드에 P9·P10 을 이중으로 실었었다 — 이 리터럴 갱신 자체가
        // 이중 렌더 결함 수리의 실측이다.
        val (engine, document) = promotedDocument()
        assertThat(renderBands(engine, document)).containsExactly(
            listOf("P1", "P2", "P3", "P4"),
            listOf("P5", "P6", "P7", "P8"),
            listOf("P9", "P10")
        ).inOrder()
    }

    /**
     * 밴드 선두 문단 단조 증가 — clip 과 무관하게 읽기 순서를 인코딩하는 실질 근거이며 AC-2-1
     * 판정의 핵심 항이다. 시퀀스 단언과 **별도 `@Test`** 로 둔다 — 한 메서드 안에 두면 앞선
     * 시퀀스 단언의 실패로 short-circuit 되어 이 항의 판별력이 독립적으로 실측되지 않는다.
     */
    @Test
    fun `rendered band leading paragraphs increase monotonically across the promoted document`() {
        val (engine, document) = promotedDocument()
        assertThat(renderBands(engine, document).map { it.first() })
            .containsExactly("P1", "P5", "P9")
            .inOrder()
    }
}
