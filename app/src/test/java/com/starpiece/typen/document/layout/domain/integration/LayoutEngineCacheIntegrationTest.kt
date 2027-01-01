package com.starpiece.typen.document.layout.domain.integration

import com.starpiece.typen.document.Emu
import com.google.common.truth.Truth.assertThat
import com.starpiece.typen.document.layout.domain.LayoutEngineImpl
import com.starpiece.typen.document.LayoutCacheConfig
import com.starpiece.typen.document.layout.domain.testing.CountingLineBreaker
import com.starpiece.typen.document.layout.domain.testing.LayoutEngineV2Fixtures
import com.starpiece.typen.document.layout.domain.testing.MockSingleLineBreaker
import com.starpiece.typen.document.layout.domain.testing.MockTextMeasurement
import org.junit.Test
import com.starpiece.typen.document.layout.domain.testing.TestFormulaFonts
import com.starpiece.typen.platform.logging.api.NoOpLogger

/**
 * LayoutEngine cache 통합 시나리오 #3.
 *
 * # 시나리오
 *
 * 3-tier 캐시 통합 동작:
 * 1. layoutDocument → Tier 1 (lineLayout) + Tier 3 (boundaryMetric) 캐시 populate
 * 2. paragraph 변경 시뮬레이션 (invalidatedParagraphIds + applyTextFlowChange)
 *    → Tier 1 evict (해당 paragraphId) → 재계산
 * 3. PermanentPage 변경 시뮬레이션 (changedPermanentPageIds) → Tier 3 갱신
 * 4. invalidateAllCaches → 전체 evict
 *
 * # 검증 항목
 *
 * - Tier 1 cache hit: 동일 paragraph 두 번 호출 — lineBreaker 1 회만 호출
 * - Tier 1 cache miss after invalidation: invalidate 후 재호출 — lineBreaker 추가 호출
 * - Tier 3 cache hit: layoutDocument 후 getBoundaryMetric → entry 보유
 * - Tier 3 cache evict via invalidatePageBoundaryFor
 * - invalidateAllCaches: Tier 1 + Tier 3 일괄 evict
 *
 * # 본 영역 외
 *
 * - 단일 PermanentPage end-to-end — [LayoutEngineEndToEndTest]
 * - Multi-page Reflow — [LayoutEngineMultiPageTest]
 *
 * Domain Layer 순수성: `android.*` / `androidx.*` 의존 0.
 */
class LayoutEngineCacheIntegrationTest {

    private fun newEngine(
        counting: CountingLineBreaker = CountingLineBreaker(MockSingleLineBreaker()),
        cacheConfig: LayoutCacheConfig = LayoutCacheConfig.default()
    ): Pair<LayoutEngineImpl, CountingLineBreaker> {
        val engine = LayoutEngineImpl(
            textMeasurement = MockTextMeasurement(),
            lineBreaker = counting,
            cacheConfig = cacheConfig,
            formulaFonts = TestFormulaFonts,
            logger = NoOpLogger
        )
        return engine to counting
    }

    private fun contentWidthOf(page: com.starpiece.typen.document.model.PermanentPage): Long {
        // contentArea.width = pageSize.width - margins.left - margins.right
        //    정합 — LayoutEngine.getLineLayout(contentWidthEmu: Long) 격상으로 반환 Long.
        return (page.pageSettings.pageSize.widthEmu - page.pageSettings.margins.left - page.pageSettings.margins.right).value
    }

    @Test
    fun `Tier 1 cache hit — second getLineLayout call does not re-invoke lineBreaker`() {
        val (engine, counting) = newEngine()
        val para = LayoutEngineV2Fixtures.paragraph(text = "X")
        val page = LayoutEngineV2Fixtures.permanentPage(paragraphs = listOf(para))
        val doc = LayoutEngineV2Fixtures.document(pages = listOf(page))

        engine.getLineLayout(doc, para.id, Emu(contentWidthOf(page)))
        val callsAfterFirst = counting.callCount
        engine.getLineLayout(doc, para.id, Emu(contentWidthOf(page)))
        val callsAfterSecond = counting.callCount

        assertThat(callsAfterSecond).isEqualTo(callsAfterFirst)
    }

    @Test
    fun `Tier 1 cache evict — invalidateLineLayoutForParagraphs forces re-computation`() {
        val (engine, counting) = newEngine()
        val para = LayoutEngineV2Fixtures.paragraph(text = "X")
        val page = LayoutEngineV2Fixtures.permanentPage(paragraphs = listOf(para))
        val doc = LayoutEngineV2Fixtures.document(pages = listOf(page))

        engine.getLineLayout(doc, para.id, Emu(contentWidthOf(page)))
        val callsBefore = counting.callCount

        engine.metrics.invalidateLineLayoutForParagraphs(setOf(para.id))
        engine.getLineLayout(doc, para.id, Emu(contentWidthOf(page)))

        // invalidate 후 재호출 시 lineBreaker 호출 횟수 증가
        assertThat(counting.callCount).isGreaterThan(callsBefore)
    }

    @Test
    fun `Tier 3 cache populate — layoutDocument stores metric per PermanentPage`() {
        val (engine, _) = newEngine()
        val page1 = LayoutEngineV2Fixtures.permanentPage(
            paragraphs = listOf(LayoutEngineV2Fixtures.paragraph(text = "A"))
        )
        val page2 = LayoutEngineV2Fixtures.permanentPage(
            paragraphs = listOf(LayoutEngineV2Fixtures.paragraph(text = "B"))
        )
        val doc = LayoutEngineV2Fixtures.document(pages = listOf(page1, page2))

        engine.layoutDocument(doc)

        assertThat(engine.metrics.getBoundaryMetric(page1.id)).isNotNull()
        assertThat(engine.metrics.getBoundaryMetric(page2.id)).isNotNull()
    }

    @Test
    fun `Tier 3 cache evict — invalidatePageBoundaryFor removes metric`() {
        val (engine, _) = newEngine()
        val page = LayoutEngineV2Fixtures.permanentPage(
            paragraphs = listOf(LayoutEngineV2Fixtures.paragraph(text = "X"))
        )
        val doc = LayoutEngineV2Fixtures.document(pages = listOf(page))

        engine.layoutDocument(doc)
        assertThat(engine.metrics.getBoundaryMetric(page.id)).isNotNull()

        engine.metrics.invalidatePageBoundaryFor(setOf(page.id))

        assertThat(engine.metrics.getBoundaryMetric(page.id)).isNull()
    }

    @Test
    fun `invalidateAllCaches — Tier 1 + Tier 3 evict in single call`() {
        val (engine, counting) = newEngine()
        val para = LayoutEngineV2Fixtures.paragraph(text = "X")
        val page = LayoutEngineV2Fixtures.permanentPage(paragraphs = listOf(para))
        val doc = LayoutEngineV2Fixtures.document(pages = listOf(page))

        engine.layoutDocument(doc)
        val callsBefore = counting.callCount
        assertThat(engine.metrics.getBoundaryMetric(page.id)).isNotNull()

        engine.invalidateAllCaches()

        // Tier 3 evict
        assertThat(engine.metrics.getBoundaryMetric(page.id)).isNull()
        // Tier 1 evict — 재호출 시 lineBreaker 추가 호출
        engine.getLineLayout(doc, para.id, Emu(contentWidthOf(page)))
        assertThat(counting.callCount).isGreaterThan(callsBefore)
    }

    @Test
    fun `applyTextFlowChange + invalidatedParagraphIds — Tier 1 evict + Tier 3 갱신`() {
        val (engine, counting) = newEngine()
        val para = LayoutEngineV2Fixtures.paragraph(text = "X")
        val page = LayoutEngineV2Fixtures.permanentPage(paragraphs = listOf(para))
        val doc = LayoutEngineV2Fixtures.document(pages = listOf(page))

        // 1차: layoutDocument
        engine.layoutDocument(doc)
        val callsAfterPopulate = counting.callCount

        // 2차: applyTextFlowChange + invalidatedParagraphIds
        engine.applyTextFlowChange(
            document = doc,
            changedPermanentPageIds = setOf(page.id),
            invalidatedParagraphIds = setOf(para.id)
        )

        // Tier 1 evict + Auto-Create + boundary metric 갱신
        // → lineBreaker 추가 호출 (cache miss after invalidate)
        assertThat(counting.callCount).isGreaterThan(callsAfterPopulate)
        // Tier 3 cache 도 갱신됨
        assertThat(engine.metrics.getBoundaryMetric(page.id)).isNotNull()
    }

    @Test
    fun `Tier 1 LRU integration — small capacity forces eviction during layoutDocument`() {
        val smallConfig = LayoutCacheConfig(
            maxLineLayoutEntries = 2,  // 매우 작은 capacity
            maxBaselineEntries = 200,
            maxBoundaryMetricEntries = 500
        )
        val (engine, counting) = newEngine(cacheConfig = smallConfig)
        val paragraphs = (1..5).map { LayoutEngineV2Fixtures.paragraph(text = "P$it") }
        val page = LayoutEngineV2Fixtures.permanentPage(paragraphs = paragraphs)
        val doc = LayoutEngineV2Fixtures.document(pages = listOf(page))

        // layoutDocument: 5 paragraph 모두 산출 — capacity 2 이므로 LRU evict 발생
        engine.layoutDocument(doc)
        val callsAfterFirst = counting.callCount

        // 첫 번째 paragraph 재조회 — 이미 LRU evict 됐으면 cache miss → callCount 증가
        engine.getLineLayout(doc, paragraphs[0].id, Emu(contentWidthOf(page)))

        // capacity 2 < 5 paragraph → 첫 paragraph 는 evict 되어 재호출 발생
        assertThat(counting.callCount).isGreaterThan(callsAfterFirst)
    }

    @Test
    fun `Tier 3 LRU integration — small capacity forces eviction during multi-page layoutDocument`() {
        val smallConfig = LayoutCacheConfig(
            maxLineLayoutEntries = 2_000,
            maxBaselineEntries = 200,
            maxBoundaryMetricEntries = 2  // 매우 작은 capacity
        )
        val (engine, _) = newEngine(cacheConfig = smallConfig)
        // 3 PermanentPage — capacity 2 이므로 첫 page evict
        val pages = (1..3).map {
            LayoutEngineV2Fixtures.permanentPage(
                paragraphs = listOf(LayoutEngineV2Fixtures.paragraph(text = "P$it"))
            )
        }
        val doc = LayoutEngineV2Fixtures.document(pages = pages)

        engine.layoutDocument(doc)

        // 첫 page 의 boundary metric 은 LRU evict 됨
        assertThat(engine.metrics.getBoundaryMetric(pages[0].id)).isNull()
        // 마지막 두 page 는 보존
        assertThat(engine.metrics.getBoundaryMetric(pages[1].id)).isNotNull()
        assertThat(engine.metrics.getBoundaryMetric(pages[2].id)).isNotNull()
    }
}
