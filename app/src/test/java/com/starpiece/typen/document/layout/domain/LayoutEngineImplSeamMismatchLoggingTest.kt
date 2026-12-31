package com.starpiece.typen.document.layout.domain

import com.google.common.truth.Truth.assertThat
import com.starpiece.typen.document.model.Document
import com.starpiece.typen.document.model.EphemeralPage
import com.starpiece.typen.document.model.Paragraph
import com.starpiece.typen.document.model.PermanentPage
import com.starpiece.typen.document.LayoutCacheConfig
import com.starpiece.typen.document.layout.domain.testing.LayoutEngineV2Fixtures
import com.starpiece.typen.document.layout.domain.testing.MockTextMeasurement
import com.starpiece.typen.document.layout.domain.testing.RegistryLineBreaker
import com.starpiece.typen.document.layout.domain.testing.segmentedLineLayout
import com.starpiece.typen.platform.logging.api.Logger
import com.starpiece.typen.platform.logging.api.NoOpLogger
import com.starpiece.typen.platform.logging.api.testing.RecordingLogger
import org.junit.Test
import com.starpiece.typen.document.layout.domain.testing.TestFormulaFonts
import com.starpiece.typen.document.ILineBreaker

/**
 * I-LE3(layout-engine Spec §3.4.2 규칙 3) 이음매 불일치 감지 — `LayoutEngineImpl` 이 Ephemeral
 * arm 첫 자식 슬라이스 질의마다 부모 Tier-3 metric 스냅 경계와 자식 `flowRange` 스냅 경계를
 * 비교해 관측을 남기는지 검증한다.
 *
 * # 조립 순서 고정
 *
 * 감지는 부모 Tier-3 metric 의 **비강제 peek**(`PageBoundaryCache.getFresh`)이라, 부모 metric
 * 이 캐시에 없으면 비교 자체를 하지 않고 skip 한다. "warning 0" 이 *비교했고 일치*(자기정합
 * leg)인지 *아예 비교하지 않음*(미캐시 leg)인지 구분하려면, 발산 leg·자기정합 leg 모두 자식
 * 슬라이스를 질의하기 **전에** `engine.computePageTextSlice(doc, parent.id)` 로 엔진 자신의
 * Tier-3 를 먼저 채우고 `getBoundaryMetric(parent.id) != null` 로 fresh 보유를 선행 단언한다.
 * 캐시를 강제로 시드하는 production seam 은 신설하지 않는다 — 실제 조회 경로(Permanent arm)를
 * 그대로 태워 채운다.
 *
 * # RED 청구 없음
 *
 * 본 감지 로직 자체가 이 Stage 의 신설물이므로 "코드 변경 전 RED" 개념이 없다 — 4 leg 전부
 * 회귀 가드(post-fix 계약)로 신설한다.
 */
class LayoutEngineImplSeamMismatchLoggingTest {

    private fun newEngine(breaker: ILineBreaker, logger: Logger): LayoutEngineImpl = LayoutEngineImpl(
        textMeasurement = MockTextMeasurement(),
        lineBreaker = breaker,
        cacheConfig = LayoutCacheConfig.default(),
        logger = logger,
        formulaFonts = TestFormulaFonts
    )

    private class SeamFixture(
        val document: Document,
        val parent: PermanentPage,
        val firstChild: EphemeralPage,
        val p0: Paragraph
    )

    /**
     * 엔진 A([3,3,3] 균등 3-line, 경계 char 3/6/9)로 실 [LayoutEngineImpl.layoutDocument] 를
     * 구동해 Permanent + 첫 자식 1 개짜리 chain 을 만든다. `contentArea.height = 100,000` 이
     * p0(총 150,000, line 당 50,000)의 line 0~1(합 100,000, boundary-aligned)까지만 fit 시켜
     * `parent.lastFitParaIndex = 0` / `lastFitCharInPara = 6`(line1.endCharOffset), 첫 자식
     * `flowRange.startCharInPara = 6` 을 얻는다 — 자식은 나머지 line2(50,000) 하나만 담아
     * 자식 수 1 로 수렴한다(아래 `require` 로 픽스처 전제 pin).
     */
    private fun buildSeamChain(): SeamFixture {
        val breaker = RegistryLineBreaker()
        val p0 = LayoutEngineV2Fixtures.paragraph(text = "AAABBBCCC")
        breaker.register(p0, segmentedLineLayout(p0, List(3) { 50_000L }, charSplits = listOf(3, 3, 3)))
        val settings = LayoutEngineV2Fixtures.smallPageSettings(heightEmu = 100_000L)
        val page = LayoutEngineV2Fixtures.permanentPage(pageSettings = settings, paragraphs = listOf(p0))
        val doc = LayoutEngineV2Fixtures.document(pages = listOf(page))
        val engineA = newEngine(breaker, NoOpLogger)
        val result = engineA.layoutDocument(doc)
        val parent = result.pages.first { it.id == page.id } as PermanentPage
        require(parent.ephemeralPageIds.size == 1) {
            "fixture precondition: expected 1 ephemeral child, got ${parent.ephemeralPageIds.size}"
        }
        val firstChild = result.pages.first { it.id == parent.ephemeralPageIds[0] } as EphemeralPage
        return SeamFixture(result, parent, firstChild, p0)
    }

    /**
     * [buildSeamChain] 을 다른 line 분할(`[4,3,2]`, 경계 char 4/7/9)로 소비하는 cold 엔진 —
     * Permanent↔첫 자식 이음매 격자 발산. B 자신의 fit(`lastFitCharInPara = 7`, line1 경계
     * 스냅 index 2)과 A 가 남긴 자식 `flowRange.startCharInPara = 6`(B 격자로 스냅하면 line1
     * 내부 → boundary index 1)이 어긋난다.
     */
    private fun coldDivergentEngine(fixture: SeamFixture, logger: Logger): LayoutEngineImpl {
        val coldBreaker = RegistryLineBreaker()
        coldBreaker.register(
            fixture.p0,
            segmentedLineLayout(fixture.p0, List(3) { 50_000L }, charSplits = listOf(4, 3, 2))
        )
        return newEngine(coldBreaker, logger)
    }

    /** [buildSeamChain] 을 SAME 격자(`[3,3,3]`)로 소비하는 cold 엔진 — 자기정합. */
    private fun coldSelfConsistentEngine(fixture: SeamFixture, logger: Logger): LayoutEngineImpl {
        val coldBreaker = RegistryLineBreaker()
        coldBreaker.register(
            fixture.p0,
            segmentedLineLayout(fixture.p0, List(3) { 50_000L }, charSplits = listOf(3, 3, 3))
        )
        return newEngine(coldBreaker, logger)
    }

    @Test
    fun `divergent grid logs one I-LE3 warning after the parent metric is primed`() {
        val fixture = buildSeamChain()
        val logger = RecordingLogger()
        val coldEngine = coldDivergentEngine(fixture, logger)

        coldEngine.computePageTextSlice(fixture.document, fixture.parent.id)
        assertThat(coldEngine.metrics.getBoundaryMetric(fixture.parent.id)).isNotNull()

        coldEngine.computePageTextSlice(fixture.document, fixture.firstChild.id)

        assertThat(logger.warnings).hasSize(1)
        val message = logger.warnings.single().message
        assertThat(message).contains("I-LE3")
        // cold 격자 [4,3,2] 의 endCharOffset 4/7/9 — 부모 fit char 7 은 boundary index 2
        // (line0.end=4<=7, line1.end=7<=7) 로, 자식 flowRange char 6 은 boundary index 1
        // (line0.end=4<=6, line1.end=7>6) 로 스냅한다. parentEnd > childStart 이므로 kind=dup.
        assertThat(message).contains("parentEnd=(0, 2)")
        assertThat(message).contains("childStart=(0, 1)")
        assertThat(message).contains("kind=dup")
    }

    @Test
    fun `self-consistent grid logs nothing once the parent metric is confirmed fresh`() {
        val fixture = buildSeamChain()
        val logger = RecordingLogger()
        val coldEngine = coldSelfConsistentEngine(fixture, logger)

        coldEngine.computePageTextSlice(fixture.document, fixture.parent.id)
        assertThat(coldEngine.metrics.getBoundaryMetric(fixture.parent.id)).isNotNull()

        coldEngine.computePageTextSlice(fixture.document, fixture.firstChild.id)

        assertThat(logger.warnings).isEmpty()
    }

    @Test
    fun `uncached parent skips comparison without forcing parent fit`() {
        val fixture = buildSeamChain()
        val logger = RecordingLogger()
        val coldEngine = coldDivergentEngine(fixture, logger)

        // 부모 슬라이스를 먼저 질의하지 않는다 — 비강제 peek 이 miss 로 즉시 skip 해야 한다.
        coldEngine.computePageTextSlice(fixture.document, fixture.firstChild.id)

        assertThat(logger.warnings).isEmpty()
        assertThat(coldEngine.metrics.getBoundaryMetric(fixture.parent.id)).isNull()
    }

    @Test
    fun `repeated identical mismatch is logged only once`() {
        val fixture = buildSeamChain()
        val logger = RecordingLogger()
        val coldEngine = coldDivergentEngine(fixture, logger)

        coldEngine.computePageTextSlice(fixture.document, fixture.parent.id)
        assertThat(coldEngine.metrics.getBoundaryMetric(fixture.parent.id)).isNotNull()

        repeat(3) { coldEngine.computePageTextSlice(fixture.document, fixture.firstChild.id) }

        assertThat(logger.warnings).hasSize(1)
    }

    /**
     * 억제는 관측 손실이 아니다 — 같은 부모에 대해 튜플 조합이 바뀌면 다시 채록된다
     * (`seamMismatchLastLogged` 는 부모당 영구 억제가 아니라 "마지막 채록 조합" 대조다).
     * 첫 불일치를 채록한 뒤 첫 자식의 `flowRange` 만 다른 시작 위치로 바꿔 다시 질의하면,
     * 스냅 튜플 조합이 달라져 두 번째 warning 이 남아야 한다.
     */
    @Test
    fun `a changed seam tuple logs again even though the parent was already logged once`() {
        val fixture = buildSeamChain()
        val logger = RecordingLogger()
        val coldEngine = coldDivergentEngine(fixture, logger)

        coldEngine.computePageTextSlice(fixture.document, fixture.parent.id)
        assertThat(coldEngine.metrics.getBoundaryMetric(fixture.parent.id)).isNotNull()
        coldEngine.computePageTextSlice(fixture.document, fixture.firstChild.id)
        assertThat(logger.warnings).hasSize(1)

        val movedChild = EphemeralPage(
            id = fixture.firstChild.id,
            pageSettings = fixture.firstChild.pageSettings,
            overlays = emptyList(),
            flowRange = fixture.firstChild.flowRange.copy(startCharInPara = 3)
        )
        val v2 = Document(
            id = fixture.document.id,
            pages = fixture.document.pages.map { if (it.id == movedChild.id) movedChild else it },
            metadata = fixture.document.metadata
        )

        coldEngine.computePageTextSlice(v2, movedChild.id)

        assertThat(logger.warnings).hasSize(2)
    }
}
