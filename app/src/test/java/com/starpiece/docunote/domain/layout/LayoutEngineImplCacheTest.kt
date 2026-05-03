package com.starpiece.docunote.domain.layout

import com.google.common.truth.Truth.assertThat
import com.starpiece.docunote.domain.document.model.PageId
import com.starpiece.docunote.domain.document.model.PageMargins
import com.starpiece.docunote.domain.document.model.PageSettings
import com.starpiece.docunote.domain.document.model.PageSize
import com.starpiece.docunote.domain.document.model.ParagraphId
import com.starpiece.docunote.domain.layout.cache.LayoutCacheConfig
import com.starpiece.docunote.domain.layout.cache.LineLayoutCache
import com.starpiece.docunote.domain.layout.cache.PageBoundaryCache
import com.starpiece.docunote.domain.layout.fixtures.CountingLineBreaker
import com.starpiece.docunote.domain.layout.fixtures.LayoutEngineV2Fixtures
import com.starpiece.docunote.domain.layout.fixtures.MockSingleLineBreaker
import com.starpiece.docunote.domain.layout.fixtures.MockTextMeasurement
import com.starpiece.docunote.domain.layout.model.LineInfo
import com.starpiece.docunote.domain.layout.model.PageBoundaryMetric
import com.starpiece.docunote.domain.layout.model.ParagraphLineLayout
import com.starpiece.docunote.domain.layout.model.RectEMU
import org.junit.Test

/**
 * LayoutEngineImpl 책임 K (3-tier LRU 캐시 — spec v0.3 §12 / §13.2) 단위 테스트.
 *
 * # 검증 매트릭스
 *
 * | Test | 검증 항목 |
 * |------|----------|
 * | Tier 1 (LineLayoutCache) — LRU eviction (capacity 초과) | spec §12.1 |
 * | Tier 1 — get hit / miss 동작 | spec §12.1 |
 * | Tier 1 — invalidateForParagraphs 정확 evict | spec §12.4 |
 * | Tier 1 — invalidateForParagraphs 빈 set fast path | optimization |
 * | Tier 1 — clear 전체 evict | spec §12.4 |
 * | Tier 1 — accessOrder=true LRU 동작 (get 후 evict 순서 변경) | LRU 정합 |
 * | Tier 1 — Key data class equality (paragraphId × contentWidth × lineSpacing) | key 정합 |
 * | Tier 3 (PageBoundaryCache) — LRU eviction (capacity 초과) | spec §12.3 |
 * | Tier 3 — get hit / miss 동작 | spec §12.3 |
 * | Tier 3 — invalidateForPages 정확 evict | spec §12.4 |
 * | Tier 3 — clear 전체 evict | spec §12.4 |
 * | invalidateAllCaches — Tier 1 + Tier 3 일괄 evict | spec §12.4 |
 * | LayoutCacheConfig default values (Tier 1=2,000, Tier 2=200, Tier 3=500) | spec §13.2 |
 * | LayoutCacheConfig init validation (negative capacity) | invariant |
 * | PageBoundaryMetric data class equality | spec §12.3 |
 * | LineInfo.endCharOffset 산출 정합 | DI3 / spec §3.4 |
 *
 * # 본 영역 외
 *
 * - Tier 2 (Run baseline) — ITextMeasurement 위임 영역, 본 LayoutEngine 자체 캐시 보유 X
 * - 캐시 통합 시나리오 — `integration/LayoutEngineCacheIntegrationTest`
 *
 * Domain Layer 순수성: `android.*` / `androidx.*` 의존 0.
 */
class LayoutEngineImplCacheTest {

    // ============================================================
    // LayoutCacheConfig — default + invariant
    // ============================================================

    @Test
    fun `LayoutCacheConfig default values match spec v0_3 section 13_2`() {
        val config = LayoutCacheConfig.default()

        assertThat(config.maxLineLayoutEntries).isEqualTo(2_000)
        assertThat(config.maxBaselineEntries).isEqualTo(200)
        assertThat(config.maxBoundaryMetricEntries).isEqualTo(500)
    }

    @Test(expected = IllegalArgumentException::class)
    fun `LayoutCacheConfig zero maxLineLayoutEntries throws`() {
        LayoutCacheConfig(maxLineLayoutEntries = 0, maxBaselineEntries = 1, maxBoundaryMetricEntries = 1)
    }

    @Test(expected = IllegalArgumentException::class)
    fun `LayoutCacheConfig negative maxBoundaryMetricEntries throws`() {
        LayoutCacheConfig(maxLineLayoutEntries = 1, maxBaselineEntries = 1, maxBoundaryMetricEntries = -1)
    }

    @Test(expected = IllegalArgumentException::class)
    fun `LayoutCacheConfig negative maxBaselineEntries throws`() {
        LayoutCacheConfig(maxLineLayoutEntries = 1, maxBaselineEntries = 0, maxBoundaryMetricEntries = 1)
    }

    // ============================================================
    // Tier 1: LineLayoutCache LRU 동작
    // ============================================================

    private fun layout(paraId: String, totalHeight: Int = 50_000): ParagraphLineLayout =
        ParagraphLineLayout(
            paragraphId = paraId,
            lines = listOf(
                LineInfo(
                    lineIndex = 0,
                    segments = emptyList(),
                    lineHeight = totalHeight,
                    baselineOffset = totalHeight * 4 / 5,
                    width = 0,
                    endCharOffset = 0
                )
            ),
            totalHeight = totalHeight
        )

    @Test
    fun `LineLayoutCache LRU evicts oldest when capacity exceeded`() {
        val cache = LineLayoutCache(maxEntries = 2)
        val key1 = LineLayoutCache.Key(ParagraphId.generate(), 1_000_000, 1.0f)
        val key2 = LineLayoutCache.Key(ParagraphId.generate(), 1_000_000, 1.0f)
        val key3 = LineLayoutCache.Key(ParagraphId.generate(), 1_000_000, 1.0f)

        cache.put(key1, layout(key1.paragraphId.raw))
        cache.put(key2, layout(key2.paragraphId.raw))
        cache.put(key3, layout(key3.paragraphId.raw))  // capacity 초과 → key1 evict

        assertThat(cache.get(key1)).isNull()  // evicted
        assertThat(cache.get(key2)).isNotNull()
        assertThat(cache.get(key3)).isNotNull()
        assertThat(cache.size()).isEqualTo(2)
    }

    @Test
    fun `LineLayoutCache get hit returns stored value`() {
        val cache = LineLayoutCache(maxEntries = 10)
        val key = LineLayoutCache.Key(ParagraphId.generate(), 1_000_000, 1.0f)
        val value = layout(key.paragraphId.raw)

        cache.put(key, value)

        assertThat(cache.get(key)).isSameInstanceAs(value)
    }

    @Test
    fun `LineLayoutCache get miss returns null`() {
        val cache = LineLayoutCache(maxEntries = 10)
        val unknownKey = LineLayoutCache.Key(ParagraphId.generate(), 1_000_000, 1.0f)

        assertThat(cache.get(unknownKey)).isNull()
    }

    @Test
    fun `LineLayoutCache invalidateForParagraphs evicts matching paragraphIds`() {
        val cache = LineLayoutCache(maxEntries = 10)
        val paraA = ParagraphId.generate()
        val paraB = ParagraphId.generate()
        val keyA1 = LineLayoutCache.Key(paraA, 1_000_000, 1.0f)
        val keyA2 = LineLayoutCache.Key(paraA, 2_000_000, 1.0f)  // 다른 contentWidth
        val keyB = LineLayoutCache.Key(paraB, 1_000_000, 1.0f)
        cache.put(keyA1, layout(paraA.raw))
        cache.put(keyA2, layout(paraA.raw))
        cache.put(keyB, layout(paraB.raw))

        cache.invalidateForParagraphs(setOf(paraA))

        // paraA 의 모든 차원 entry evict
        assertThat(cache.get(keyA1)).isNull()
        assertThat(cache.get(keyA2)).isNull()
        // paraB 는 보존
        assertThat(cache.get(keyB)).isNotNull()
    }

    @Test
    fun `LineLayoutCache invalidateForParagraphs empty set is no-op`() {
        val cache = LineLayoutCache(maxEntries = 10)
        val key = LineLayoutCache.Key(ParagraphId.generate(), 1_000_000, 1.0f)
        cache.put(key, layout(key.paragraphId.raw))

        cache.invalidateForParagraphs(emptySet())

        // entry 보존
        assertThat(cache.get(key)).isNotNull()
    }

    @Test
    fun `LineLayoutCache clear removes all entries`() {
        val cache = LineLayoutCache(maxEntries = 10)
        val k1 = LineLayoutCache.Key(ParagraphId.generate(), 1_000_000, 1.0f)
        val k2 = LineLayoutCache.Key(ParagraphId.generate(), 2_000_000, 1.0f)
        cache.put(k1, layout(k1.paragraphId.raw))
        cache.put(k2, layout(k2.paragraphId.raw))

        cache.clear()

        assertThat(cache.get(k1)).isNull()
        assertThat(cache.get(k2)).isNull()
        assertThat(cache.size()).isEqualTo(0)
    }

    @Test
    fun `LineLayoutCache LRU access order — recently accessed entry survives eviction`() {
        val cache = LineLayoutCache(maxEntries = 2)
        val k1 = LineLayoutCache.Key(ParagraphId.generate(), 1_000_000, 1.0f)
        val k2 = LineLayoutCache.Key(ParagraphId.generate(), 1_000_000, 1.0f)
        val k3 = LineLayoutCache.Key(ParagraphId.generate(), 1_000_000, 1.0f)

        cache.put(k1, layout(k1.paragraphId.raw))
        cache.put(k2, layout(k2.paragraphId.raw))
        // k1 access (LRU 최근 사용으로 갱신)
        cache.get(k1)
        // k3 추가 → capacity 초과 → 가장 오래 사용 안 한 k2 evict (k1 access 로 보존)
        cache.put(k3, layout(k3.paragraphId.raw))

        assertThat(cache.get(k1)).isNotNull()  // 최근 access — 보존
        assertThat(cache.get(k2)).isNull()      // LRU evicted
        assertThat(cache.get(k3)).isNotNull()
    }

    @Test
    fun `LineLayoutCache_Key data class equality differs by all 3 components`() {
        val paraId = ParagraphId.generate()
        val key1 = LineLayoutCache.Key(paraId, 1_000_000, 1.0f)
        val key2 = LineLayoutCache.Key(paraId, 1_000_000, 1.0f)
        val key3 = LineLayoutCache.Key(paraId, 2_000_000, 1.0f)  // 다른 contentWidth
        val key4 = LineLayoutCache.Key(paraId, 1_000_000, 1.5f)  // 다른 lineSpacing

        assertThat(key1).isEqualTo(key2)
        assertThat(key1).isNotEqualTo(key3)
        assertThat(key1).isNotEqualTo(key4)
    }

    @Test(expected = IllegalArgumentException::class)
    fun `LineLayoutCache zero maxEntries throws`() {
        LineLayoutCache(maxEntries = 0)
    }

    // ============================================================
    // Tier 3: PageBoundaryCache LRU 동작
    // ============================================================

    private fun metric(pageId: PageId): PageBoundaryMetric =
        PageBoundaryMetric(
            pageId = pageId,
            contentArea = RectEMU(0, 0, 1_000_000, 1_000_000),
            lastFitParaIndex = 0,
            lastFitCharInPara = 0,
            paragraphTopOffsets = emptyList()
        )

    @Test
    fun `PageBoundaryCache LRU evicts oldest when capacity exceeded`() {
        val cache = PageBoundaryCache(maxEntries = 2)
        val p1 = PageId.generate()
        val p2 = PageId.generate()
        val p3 = PageId.generate()

        cache.put(p1, metric(p1))
        cache.put(p2, metric(p2))
        cache.put(p3, metric(p3))  // capacity 초과 → p1 evict

        assertThat(cache.get(p1)).isNull()
        assertThat(cache.get(p2)).isNotNull()
        assertThat(cache.get(p3)).isNotNull()
        assertThat(cache.size()).isEqualTo(2)
    }

    @Test
    fun `PageBoundaryCache get hit returns stored value`() {
        val cache = PageBoundaryCache(maxEntries = 10)
        val pageId = PageId.generate()
        val m = metric(pageId)
        cache.put(pageId, m)

        assertThat(cache.get(pageId)).isSameInstanceAs(m)
    }

    @Test
    fun `PageBoundaryCache get miss returns null`() {
        val cache = PageBoundaryCache(maxEntries = 10)

        assertThat(cache.get(PageId.generate())).isNull()
    }

    @Test
    fun `PageBoundaryCache invalidateForPages evicts matching PageIds`() {
        val cache = PageBoundaryCache(maxEntries = 10)
        val p1 = PageId.generate()
        val p2 = PageId.generate()
        val p3 = PageId.generate()
        cache.put(p1, metric(p1))
        cache.put(p2, metric(p2))
        cache.put(p3, metric(p3))

        cache.invalidateForPages(setOf(p1, p3))

        assertThat(cache.get(p1)).isNull()
        assertThat(cache.get(p2)).isNotNull()
        assertThat(cache.get(p3)).isNull()
    }

    @Test
    fun `PageBoundaryCache invalidateForPages empty set is no-op`() {
        val cache = PageBoundaryCache(maxEntries = 10)
        val p1 = PageId.generate()
        cache.put(p1, metric(p1))

        cache.invalidateForPages(emptySet())

        assertThat(cache.get(p1)).isNotNull()
    }

    @Test
    fun `PageBoundaryCache clear removes all entries`() {
        val cache = PageBoundaryCache(maxEntries = 10)
        val p1 = PageId.generate()
        val p2 = PageId.generate()
        cache.put(p1, metric(p1))
        cache.put(p2, metric(p2))

        cache.clear()

        assertThat(cache.size()).isEqualTo(0)
        assertThat(cache.get(p1)).isNull()
        assertThat(cache.get(p2)).isNull()
    }

    @Test(expected = IllegalArgumentException::class)
    fun `PageBoundaryCache zero maxEntries throws`() {
        PageBoundaryCache(maxEntries = 0)
    }

    // ============================================================
    // PageBoundaryMetric data class equality
    // ============================================================

    @Test
    fun `PageBoundaryMetric data class equality compares all fields`() {
        val pId = PageId.generate()
        val area = RectEMU(0, 0, 100, 100)
        val m1 = PageBoundaryMetric(pId, area, 1, 0, listOf(0))
        val m2 = PageBoundaryMetric(pId, area, 1, 0, listOf(0))
        val m3 = PageBoundaryMetric(pId, area, 2, 0, listOf(0))

        assertThat(m1).isEqualTo(m2)
        assertThat(m1).isNotEqualTo(m3)
    }

    @Test(expected = IllegalArgumentException::class)
    fun `PageBoundaryMetric negative lastFitParaIndex throws`() {
        PageBoundaryMetric(
            pageId = PageId.generate(),
            contentArea = RectEMU(0, 0, 100, 100),
            lastFitParaIndex = -1,
            lastFitCharInPara = 0,
            paragraphTopOffsets = emptyList()
        )
    }

    // ============================================================
    // LineInfo.endCharOffset 산출 정합 (DI3)
    // ============================================================

    @Test
    fun `LineInfo endCharOffset is preserved via constructor`() {
        val info = LineInfo(
            lineIndex = 0,
            segments = emptyList(),
            lineHeight = 50_000,
            baselineOffset = 40_000,
            width = 100_000,
            endCharOffset = 17  // 임의 char offset
        )

        assertThat(info.endCharOffset).isEqualTo(17)
    }

    // ============================================================
    // LayoutEngineImpl invalidateAllCaches — Tier 1 + Tier 3 일괄
    // ============================================================

    @Test
    fun `invalidateAllCaches evicts both Tier 1 and Tier 3 entries`() {
        val counting = CountingLineBreaker(MockSingleLineBreaker())
        val engine = LayoutEngineImpl(
            textMeasurement = MockTextMeasurement(),
            lineBreaker = counting,
            defaultDpi = CoordinateSystem.DEFAULT_DPI
        )
        val para = LayoutEngineV2Fixtures.paragraph(text = "X")
        val page = LayoutEngineV2Fixtures.permanentPage(paragraphs = listOf(para))
        val doc = LayoutEngineV2Fixtures.document(pages = listOf(page))

        // populate caches
        engine.layoutDocument(doc)
        // sanity: Tier 3 cache populate 검증
        assertThat(engine.getBoundaryMetric(page.id)).isNotNull()
        // Tier 1 cache 가 populate 됐음 — 두 번째 호출 callCount 증가 X (cache hit)
        engine.getLineLayout(doc, para.id, contentWidthEmu = page.pageSettings.pageSize.widthEmu.toInt() - 2 * page.pageSettings.margins.left.toInt())
        val callCountBefore = counting.callCount

        // invalidateAllCaches
        engine.invalidateAllCaches()

        // Tier 3 evict
        assertThat(engine.getBoundaryMetric(page.id)).isNull()
        // Tier 1 evict — 다음 getLineLayout 호출 시 lineBreaker 재호출
        engine.getLineLayout(doc, para.id, contentWidthEmu = page.pageSettings.pageSize.widthEmu.toInt() - 2 * page.pageSettings.margins.left.toInt())
        assertThat(counting.callCount).isGreaterThan(callCountBefore)
    }

    // ============================================================
    // LayoutEngineImpl invalidateLineLayoutForParagraphs — Tier 1 정확 evict
    // ============================================================

    @Test
    fun `invalidateLineLayoutForParagraphs evicts only matching paragraphs`() {
        val counting = CountingLineBreaker(MockSingleLineBreaker())
        val engine = LayoutEngineImpl(
            textMeasurement = MockTextMeasurement(),
            lineBreaker = counting,
            defaultDpi = CoordinateSystem.DEFAULT_DPI
        )
        val paraA = LayoutEngineV2Fixtures.paragraph(text = "A")
        val paraB = LayoutEngineV2Fixtures.paragraph(text = "B")
        val page = LayoutEngineV2Fixtures.permanentPage(paragraphs = listOf(paraA, paraB))
        val doc = LayoutEngineV2Fixtures.document(pages = listOf(page))

        // populate Tier 1
        engine.layoutDocument(doc)
        val callCountAfterPopulate = counting.callCount

        // 두 번째 호출 — cache hit 으로 callCount 그대로
        engine.getLineLayout(doc, paraA.id, contentWidthEmu = page.pageSettings.pageSize.widthEmu.toInt() - 2 * page.pageSettings.margins.left.toInt())
        engine.getLineLayout(doc, paraB.id, contentWidthEmu = page.pageSettings.pageSize.widthEmu.toInt() - 2 * page.pageSettings.margins.left.toInt())
        assertThat(counting.callCount).isEqualTo(callCountAfterPopulate)

        // paraA 만 invalidate
        engine.invalidateLineLayoutForParagraphs(setOf(paraA.id))

        // paraA 다시 호출 → miss (callCount 증가)
        engine.getLineLayout(doc, paraA.id, contentWidthEmu = page.pageSettings.pageSize.widthEmu.toInt() - 2 * page.pageSettings.margins.left.toInt())
        assertThat(counting.callCount).isEqualTo(callCountAfterPopulate + 1)

        // paraB 는 cache hit 그대로
        engine.getLineLayout(doc, paraB.id, contentWidthEmu = page.pageSettings.pageSize.widthEmu.toInt() - 2 * page.pageSettings.margins.left.toInt())
        assertThat(counting.callCount).isEqualTo(callCountAfterPopulate + 1)  // 변화 없음
    }

    // ============================================================
    // LayoutEngineImpl invalidatePageBoundaryFor — Tier 3 정확 evict
    // ============================================================

    @Test
    fun `invalidatePageBoundaryFor evicts only matching PageIds`() {
        val engine = LayoutEngineImpl(
            textMeasurement = MockTextMeasurement(),
            lineBreaker = MockSingleLineBreaker(),
            defaultDpi = CoordinateSystem.DEFAULT_DPI
        )
        val page1 = LayoutEngineV2Fixtures.permanentPage(
            paragraphs = listOf(LayoutEngineV2Fixtures.paragraph(text = "A"))
        )
        val page2 = LayoutEngineV2Fixtures.permanentPage(
            paragraphs = listOf(LayoutEngineV2Fixtures.paragraph(text = "B"))
        )
        val doc = LayoutEngineV2Fixtures.document(pages = listOf(page1, page2))

        // populate Tier 3
        engine.layoutDocument(doc)
        assertThat(engine.getBoundaryMetric(page1.id)).isNotNull()
        assertThat(engine.getBoundaryMetric(page2.id)).isNotNull()

        // page1 만 invalidate
        engine.invalidatePageBoundaryFor(setOf(page1.id))

        assertThat(engine.getBoundaryMetric(page1.id)).isNull()
        assertThat(engine.getBoundaryMetric(page2.id)).isNotNull()
    }
}
