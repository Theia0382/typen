package com.starpiece.typen.core.rendering

import android.graphics.Canvas
import com.google.common.truth.Truth.assertThat
import com.starpiece.typen.document.Emu
import com.starpiece.typen.document.model.Document
import com.starpiece.typen.document.model.EphemeralPage
import com.starpiece.typen.document.model.FlowRange
import com.starpiece.typen.document.PageId
import com.starpiece.typen.document.model.Paragraph
import com.starpiece.typen.document.model.PermanentPage
import com.starpiece.typen.document.ILineBreaker
import com.starpiece.typen.document.layout.domain.LayoutEngineImpl
import com.starpiece.typen.document.LayoutCacheConfig
import com.starpiece.typen.document.ParagraphLineLayout
import com.starpiece.typen.document.layout.domain.testing.LayoutEngineV2Fixtures
import com.starpiece.typen.document.layout.domain.testing.MockTextMeasurement
import com.starpiece.typen.document.layout.domain.testing.RegistryLineBreaker
import com.starpiece.typen.document.layout.domain.testing.segmentedLineLayout
import com.starpiece.typen.core.testing.BaseTest
import com.starpiece.typen.document.PointEMU
import io.mockk.clearMocks
import io.mockk.mockk
import io.mockk.verify
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import com.starpiece.typen.document.model.domain.testing.TestBodies
import com.starpiece.typen.document.layout.domain.testing.TestFormulaFonts
import com.starpiece.typen.platform.logging.api.NoOpLogger

/**
 * 교차 엔진(생산 격자 ≠ 소비 격자) 경계 불일치 — 렌더층(cold 결합) 가드.
 *
 * `DefaultPageRendererAutoCreationParityTest` 의 c-3 fixture 형상(3 페이지 chain, P0/P1/P2
 * 각 3-line)을 승계하되, coldBreaker 에 **p2(ephemeral↔ephemeral 이음매)만** 상이 분할을
 * 등록한다 — p0·p1(Permanent↔첫 자식 이음매)은 warm 과 동일 분할로 고정한다(이 가드가 겨냥하지
 * 않는 이음매 축이 가드를 오염하지 않게 하는 구성 — 발산은 p2 에만 둔다). 기존 c-3 fixture 는
 * private 이라 이 신설 파일에서 참조할 수 없으므로 로컬로 재조립한다.
 *
 * # 검증 매트릭스 (XR-1 ~ XR-2)
 *
 * | ID | 시나리오 | pre-fix |
 * |:-:|---|---|
 * | XR-1 | A-chain 문서를 상이 분할 cold 엔진으로 부모·중간 자식·마지막 자식 렌더 — 걸침 문단 p2 의 line 집합 서로소+합집합 | RED |
 * | XR-2 | 발산 자식의 첫 entry 가 EMPTY 로 스냅된 뒤 후속 문단의 Y == contentArea.top | 신설 규약 — pre-fix 에서도 실패하나(RED) 이 축이 겨냥하는 결함의 표현이 아니라 무관한 사유의 실패라 AC5 RED 증거로 청구하지 않음(XE-1 이 도메인층 증거 담당) |
 */
@RunWith(RobolectricTestRunner::class)
@Config(manifest = Config.NONE)
class DefaultPageRendererCrossEngineGuardTest : BaseTest() {

    private fun newEngine(breaker: ILineBreaker): LayoutEngineImpl = LayoutEngineImpl(
        textMeasurement = MockTextMeasurement(),
        lineBreaker = breaker,
        cacheConfig = LayoutCacheConfig.default(),
        formulaFonts = TestFormulaFonts,
        logger = NoOpLogger
    )

    private fun threeLineLayoutUniform(paragraph: Paragraph, lineHeight: Long = 50_000L): ParagraphLineLayout =
        segmentedLineLayout(paragraph, List(3) { lineHeight })

    private fun realPageRenderer(engine: LayoutEngineImpl, tr: TextRenderer): DefaultPageRenderer = DefaultPageRenderer(
        layoutEngine = engine,
        textRenderer = tr,
        strokeRenderer = mockk(relaxed = true),
        shapeRenderer = mockk(relaxed = true),
        imageRenderer = mockk(relaxed = true),
        backgroundRenderer = mockk(relaxed = true)
    )

    private fun makeMediaContext(): RenderMediaContext = RenderMediaContext(
        target = RenderTarget.Screen,
        dpi = 320f,
        dirtyRect = null,
        reservedColor = ColorSpaceHint.SRGB,
        bodies = TestBodies.store
    )

    // ==================== XR-1 fixture — c-3 형상 재조립 + p2 발산 ====================

    private class ChainFixture(
        val document: Document,
        val middleChild: EphemeralPage,
        val lastChild: EphemeralPage,
        val p0: Paragraph,
        val p1: Paragraph,
        val p2: Paragraph
    )

    /** 엔진 A — p0·p1 균등 3-line, p2 `[4,3,2]` 비균등(경계 char 7). `LayoutEngineImplCrossEngineSliceGuardTest.buildDivergentChain` 과 동형(로컬 재조립). */
    private fun buildDivergentChain(): ChainFixture {
        val breaker = RegistryLineBreaker()
        val p0 = LayoutEngineV2Fixtures.paragraph(text = "AAABBBCCC")
        val p1 = LayoutEngineV2Fixtures.paragraph(text = "DDDEEEFFF")
        val p2 = LayoutEngineV2Fixtures.paragraph(text = "GGGHHHIII")
        breaker.register(p0, threeLineLayoutUniform(p0))
        breaker.register(p1, threeLineLayoutUniform(p1))
        breaker.register(p2, segmentedLineLayout(p2, List(3) { 50_000L }, charSplits = listOf(4, 3, 2)))
        val settings = LayoutEngineV2Fixtures.smallPageSettings(heightEmu = 220_000L)
        val page = LayoutEngineV2Fixtures.permanentPage(pageSettings = settings, paragraphs = listOf(p0, p1, p2))
        val doc = LayoutEngineV2Fixtures.document(pages = listOf(page))
        val engineA = newEngine(breaker)
        val result = engineA.layoutDocument(doc)
        val parent = result.pages.first { it.id == page.id } as PermanentPage
        require(parent.ephemeralPageIds.size == 2) {
            "fixture precondition: expected 2 ephemeral children, got ${parent.ephemeralPageIds.size}"
        }
        val middleChild = result.pages.first { it.id == parent.ephemeralPageIds[0] } as EphemeralPage
        val lastChild = result.pages.first { it.id == parent.ephemeralPageIds[1] } as EphemeralPage
        return ChainFixture(result, middleChild, lastChild, p0, p1, p2)
    }

    /** p0·p1 은 warm 과 동일 분할, p2(ephemeral↔ephemeral 이음매)만 균등(`[3,3,3]`)으로 등록한 cold 엔진. */
    private fun coldConsumingEngine(fixture: ChainFixture): LayoutEngineImpl {
        val coldBreaker = RegistryLineBreaker()
        coldBreaker.register(fixture.p0, threeLineLayoutUniform(fixture.p0))
        coldBreaker.register(fixture.p1, threeLineLayoutUniform(fixture.p1))
        coldBreaker.register(fixture.p2, threeLineLayoutUniform(fixture.p2))
        return newEngine(coldBreaker)
    }

    @Test
    fun `XR-1 cold engine renders the ephemeral seam paragraph's lines disjoint and complete across the middle and last child`() {
        val canvas = mockk<Canvas>(relaxed = true)
        val fixture = buildDivergentChain()
        val coldEngine = coldConsumingEngine(fixture)
        val tr = mockk<TextRenderer>(relaxed = true)
        val renderer = realPageRenderer(coldEngine, tr)
        val ctx = makeMediaContext()

        renderer.render(canvas, fixture.document, fixture.middleChild, ctx)
        val middleParagraphs = mutableListOf<Paragraph>()
        val middleVisibleLines = mutableListOf<IntRange>()
        verify(exactly = 2) {
            tr.renderParagraph(canvas, capture(middleParagraphs), any(), capture(middleVisibleLines), any(), any())
        }
        val middleP2Index = middleParagraphs.indexOfFirst { it.id == fixture.p2.id }
        assertThat(middleP2Index).isAtLeast(0)
        val middleP2Lines = middleVisibleLines[middleP2Index].toSet()
        // 다음 render() 의 verify 가 이 호출들과 섞이지 않도록 기록만 초기화(stub 은 유지).
        clearMocks(tr, answers = false, recordedCalls = true)

        renderer.render(canvas, fixture.document, fixture.lastChild, ctx)
        val lastParagraphs = mutableListOf<Paragraph>()
        val lastVisibleLines = mutableListOf<IntRange>()
        verify(exactly = 1) {
            tr.renderParagraph(canvas, capture(lastParagraphs), any(), capture(lastVisibleLines), any(), any())
        }
        assertThat(lastParagraphs.single().id).isEqualTo(fixture.p2.id)
        val lastP2Lines = lastVisibleLines.single().toSet()

        // pre-fix: middleP2Lines={0,1,2}, lastP2Lines={2} — line 2 가 두 페이지 렌더 호출에
        // 모두 포함된다(RED).
        assertThat(middleP2Lines.intersect(lastP2Lines)).isEmpty()
        assertThat(middleP2Lines union lastP2Lines).isEqualTo((0..2).toSet())
    }

    // ==================== XR-2 fixture — legacy 퇴화 경계 재현 (로컬 재조립) ====================

    private class DegenerateBoundaryFixture(
        val engine: LayoutEngineImpl,
        val document: Document,
        val ephB: EphemeralPage,
        val p1: Paragraph
    )

    /**
     * `LayoutEngineImplCrossEngineSliceGuardTest.buildDegenerateBoundaryFixture` 와 동형 —
     * Permanent(p_intro 만) → EphemeralA("부모", p0 전체) → EphemeralB("자식", p0 의 퇴화
     * 잔여 + p1). 렌더 관측 대상은 EphemeralB 뿐이므로 EphemeralA 는 조립하되 별도 참조는
     * 반환하지 않는다.
     */
    private fun buildDegenerateBoundaryFixture(): DegenerateBoundaryFixture {
        val breaker = RegistryLineBreaker()
        val pIntro = LayoutEngineV2Fixtures.paragraph(text = "Z")
        val p0 = LayoutEngineV2Fixtures.paragraph(text = "AB")
        val p1 = LayoutEngineV2Fixtures.paragraph(text = "CD")
        breaker.register(pIntro, segmentedLineLayout(pIntro, listOf(60_000L)))
        breaker.register(p0, segmentedLineLayout(p0, listOf(50_000L)))
        breaker.register(p1, segmentedLineLayout(p1, listOf(40_000L)))
        val settings = LayoutEngineV2Fixtures.smallPageSettings(heightEmu = 60_000L)
        val ephAId = PageId.generate()
        val ephBId = PageId.generate()
        val parent = LayoutEngineV2Fixtures.permanentPage(
            pageSettings = settings,
            paragraphs = listOf(pIntro, p0, p1),
            ephemeralPageIds = listOf(ephAId, ephBId)
        )
        val ephA = LayoutEngineV2Fixtures.ephemeralPage(
            id = ephAId,
            pageSettings = settings,
            flowRange = FlowRange(startParaIndex = 1, startCharInPara = 0, endParaIndex = 1, endCharInPara = 2)
        )
        val ephB = LayoutEngineV2Fixtures.ephemeralPage(
            id = ephBId,
            pageSettings = settings,
            flowRange = FlowRange(startParaIndex = 1, startCharInPara = 2, endParaIndex = 3, endCharInPara = 0)
        )
        val doc = LayoutEngineV2Fixtures.document(pages = listOf(parent, ephA, ephB))
        val engine = newEngine(breaker)
        return DegenerateBoundaryFixture(engine, doc, ephB, p1)
    }

    /**
     * 스냅 후 EphemeralB 의 첫 entry(p0 의 퇴화 잔여)는 EMPTY 다 — EMPTY 는 spacing 을
     * 소비하지 않으므로 후속 문단(p1) 은 `paragraphTopPageLocal.y == contentArea.top`
     * 에서 렌더돼야 한다. pre-fix 트리에서도 이 단언은 실패한다(RED — 실측 `expected 0 but
     * was 50000`). 그러나 스냅 이전엔 이 regime 의 EMPTY entry 자체가 없어(첫 entry 가 p0 의
     * phantom 렌더로 채워짐) 그 실패는 이 축이 겨냥하는 결함의 다른 표현이 아니라 무관한
     * 사유(존재하지 않는 EMPTY entry 대신 phantom 렌더가 자리를 차지)에서 온다 — 그래서
     * **pre-fix RED 를 AC5 증거로 청구하지 않는다** — 도메인층 XE-1 이 RED 증거를 담당하고,
     * 본 축은 렌더층 관측 대상만 pin 한다.
     */
    @Test
    fun `XR-2 the following paragraph after a snapped EMPTY entry renders at contentArea top`() {
        val canvas = mockk<Canvas>(relaxed = true)
        val fixture = buildDegenerateBoundaryFixture()
        val tr = mockk<TextRenderer>(relaxed = true)
        val renderer = realPageRenderer(fixture.engine, tr)

        renderer.render(canvas, fixture.document, fixture.ephB, makeMediaContext())

        val childParagraphs = mutableListOf<Paragraph>()
        val childY = mutableListOf<PointEMU>()
        verify(exactly = 2) {
            tr.renderParagraph(canvas, capture(childParagraphs), any(), any(), capture(childY), any())
        }
        val p1Index = childParagraphs.indexOfFirst { it.id == fixture.p1.id }
        assertThat(p1Index).isAtLeast(0)
        assertThat(childY[p1Index].y).isEqualTo(Emu(0L))
    }
}
