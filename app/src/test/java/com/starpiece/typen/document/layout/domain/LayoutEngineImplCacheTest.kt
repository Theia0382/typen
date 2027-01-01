package com.starpiece.typen.document.layout.domain

import com.starpiece.typen.document.Emu
import com.google.common.truth.Truth.assertThat
import com.starpiece.typen.document.RectEMU
import com.starpiece.typen.document.PageId
import com.starpiece.typen.document.PageSettings
import com.starpiece.typen.document.model.Paragraph
import com.starpiece.typen.document.ParagraphFormat
import com.starpiece.typen.document.ParagraphId
import com.starpiece.typen.document.RunId
import com.starpiece.typen.document.model.TextFlow
import com.starpiece.typen.document.TextFormat
import com.starpiece.typen.document.LayoutCacheConfig
import com.starpiece.typen.document.layout.domain.cache.LineLayoutCache
import com.starpiece.typen.document.layout.domain.cache.PageBoundaryCache
import com.starpiece.typen.document.LineInfo
import com.starpiece.typen.document.PageBoundaryMetric
import com.starpiece.typen.document.ParagraphLineLayout
import com.starpiece.typen.document.layout.domain.testing.CountingLineBreaker
import com.starpiece.typen.document.layout.domain.testing.LayoutEngineV2Fixtures
import com.starpiece.typen.document.layout.domain.testing.MockSingleLineBreaker
import com.starpiece.typen.document.layout.domain.testing.MockTextMeasurement
import org.junit.Test
import com.starpiece.typen.document.layout.domain.testing.TestFormulaFonts
import com.starpiece.typen.platform.logging.api.NoOpLogger

/**
 * LayoutEngineImpl 책임 K (3-tier LRU 캐시 — spec §12 / §13.2) 단위 테스트.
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
 * | Tier 1 — Key data class equality (paragraphId × contentWidth × contentHash) | key 정합 |
 * | Tier 1 — layoutDocument 콘텐츠 변경 후 fresh (undo/redo stale-cache 차단) | content-hash 계약 |
 * | Tier 1 — layoutDocument 동일 콘텐츠 재요청 hit (hit-rate 비회귀) | content-hash 계약 |
 * | Tier 1 — 동일 길이·상이 문자 recompute (length-only false-green 차단) | content-hash 계약 |
 * | Tier 1 — lineSpacing 변경 miss (contentHash subsume) | content-hash 계약 |
 * | Tier 1 — run.format 변경 miss (run-format hash pinned) | content-hash 계약 |
 * | Tier 3 (PageBoundaryCache) — LRU eviction (capacity 초과) | spec §12.3 |
 * | Tier 3 — get hit / miss 동작 | spec §12.3 |
 * | Tier 3 — invalidateForPages 정확 evict | spec §12.4 |
 * | Tier 3 — clear 전체 evict | spec §12.4 |
 * | invalidateAllCaches — Tier 1 + Tier 3 일괄 evict | spec §12.4 |
 * | LayoutCacheConfig default values (Tier 1=2,000, Tier 2=200, Tier 3=500) | spec §13.2 |
 * | LayoutCacheConfig init validation (negative capacity) | invariant |
 * | PageBoundaryMetric data class equality | spec §12.3 |
 * | LineInfo.endCharOffset 산출 정합 |  / spec §3.4 |
 *
 * # 본 영역 외
 *
 * - Tier 2 (Run baseline) — TextMeasurement 위임 영역, 본 LayoutEngine 자체 캐시 보유 X
 * - 캐시 통합 시나리오 — `integration/LayoutEngineCacheIntegrationTest`
 *
 * Domain Layer 순수성: `android.*` / `androidx.*` 의존 0.
 */
class LayoutEngineImplCacheTest {

    // ============================================================
    // LayoutCacheConfig — default + invariant
    // ============================================================

    @Test
    fun `LayoutCacheConfig default values match spec section 13_2`() {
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

    private fun layout(paraId: String, totalHeight: Long = 50_000L): ParagraphLineLayout =
        ParagraphLineLayout(
            paragraphId = paraId,
            lines = listOf(
                LineInfo(
                    lineIndex = 0,
                    segments = emptyList(),
                    lineHeight = Emu(totalHeight),
                    baselineOffset = Emu(totalHeight * 4L / 5L),
                    width = Emu(0L),
                    endCharOffset = 0
                )
            ),
            totalHeight = Emu(totalHeight)
        )

    @Test
    fun `LineLayoutCache LRU evicts oldest when capacity exceeded`() {
        val cache = LineLayoutCache(maxEntries = 2)
        val key1 = LineLayoutCache.Key(ParagraphId.generate(), Emu(1_000_000), 0)
        val key2 = LineLayoutCache.Key(ParagraphId.generate(), Emu(1_000_000), 0)
        val key3 = LineLayoutCache.Key(ParagraphId.generate(), Emu(1_000_000), 0)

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
        val key = LineLayoutCache.Key(ParagraphId.generate(), Emu(1_000_000), 0)
        val value = layout(key.paragraphId.raw)

        cache.put(key, value)

        assertThat(cache.get(key)).isSameInstanceAs(value)
    }

    @Test
    fun `LineLayoutCache get miss returns null`() {
        val cache = LineLayoutCache(maxEntries = 10)
        val unknownKey = LineLayoutCache.Key(ParagraphId.generate(), Emu(1_000_000), 0)

        assertThat(cache.get(unknownKey)).isNull()
    }

    @Test
    fun `LineLayoutCache invalidateForParagraphs evicts matching paragraphIds`() {
        val cache = LineLayoutCache(maxEntries = 10)
        val paraA = ParagraphId.generate()
        val paraB = ParagraphId.generate()
        val keyA1 = LineLayoutCache.Key(paraA, Emu(1_000_000), 0)
        val keyA2 = LineLayoutCache.Key(paraA, Emu(2_000_000), 0)  // 다른 contentWidth
        val keyB = LineLayoutCache.Key(paraB, Emu(1_000_000), 0)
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
        val key = LineLayoutCache.Key(ParagraphId.generate(), Emu(1_000_000), 0)
        cache.put(key, layout(key.paragraphId.raw))

        cache.invalidateForParagraphs(emptySet())

        // entry 보존
        assertThat(cache.get(key)).isNotNull()
    }

    @Test
    fun `LineLayoutCache clear removes all entries`() {
        val cache = LineLayoutCache(maxEntries = 10)
        val k1 = LineLayoutCache.Key(ParagraphId.generate(), Emu(1_000_000), 0)
        val k2 = LineLayoutCache.Key(ParagraphId.generate(), Emu(2_000_000), 0)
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
        val k1 = LineLayoutCache.Key(ParagraphId.generate(), Emu(1_000_000), 0)
        val k2 = LineLayoutCache.Key(ParagraphId.generate(), Emu(1_000_000), 0)
        val k3 = LineLayoutCache.Key(ParagraphId.generate(), Emu(1_000_000), 0)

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
        val key1 = LineLayoutCache.Key(paraId, Emu(1_000_000), 111)
        val key2 = LineLayoutCache.Key(paraId, Emu(1_000_000), 111)
        val key3 = LineLayoutCache.Key(paraId, Emu(2_000_000), 111)  // 다른 contentWidth
        val key4 = LineLayoutCache.Key(paraId, Emu(1_000_000), 222)  // 다른 contentHash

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
            contentArea = RectEMU(Emu(0), Emu(0), Emu(1_000_000), Emu(1_000_000)),
            lastFitParaIndex = 0,
            lastFitCharInPara = 0
        )

    /** [PageBoundaryCache.put] 의 산출 원본 인자용 — 이 파일의 LRU/무효화 시나리오는 원본
     * identity 자체를 검사 대상으로 삼지 않으므로 매번 새 빈 [TextFlow] 로 충분하다. */
    private fun flow(): TextFlow = TextFlow(paragraphs = emptyList())

    @Test
    fun `PageBoundaryCache LRU evicts oldest when capacity exceeded`() {
        val cache = PageBoundaryCache(maxEntries = 2)
        val p1 = PageId.generate()
        val p2 = PageId.generate()
        val p3 = PageId.generate()

        cache.put(p1, metric(p1), flow())
        cache.put(p2, metric(p2), flow())
        cache.put(p3, metric(p3), flow())  // capacity 초과 → p1 evict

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
        cache.put(pageId, m, flow())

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
        cache.put(p1, metric(p1), flow())
        cache.put(p2, metric(p2), flow())
        cache.put(p3, metric(p3), flow())

        cache.invalidateForPages(setOf(p1, p3))

        assertThat(cache.get(p1)).isNull()
        assertThat(cache.get(p2)).isNotNull()
        assertThat(cache.get(p3)).isNull()
    }

    @Test
    fun `PageBoundaryCache invalidateForPages empty set is no-op`() {
        val cache = PageBoundaryCache(maxEntries = 10)
        val p1 = PageId.generate()
        cache.put(p1, metric(p1), flow())

        cache.invalidateForPages(emptySet())

        assertThat(cache.get(p1)).isNotNull()
    }

    @Test
    fun `PageBoundaryCache clear removes all entries`() {
        val cache = PageBoundaryCache(maxEntries = 10)
        val p1 = PageId.generate()
        val p2 = PageId.generate()
        cache.put(p1, metric(p1), flow())
        cache.put(p2, metric(p2), flow())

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
        val area = RectEMU(Emu(0), Emu(0), Emu(100), Emu(100))
        val m1 = PageBoundaryMetric(pId, area, 1, 0)
        val m2 = PageBoundaryMetric(pId, area, 1, 0)
        val m3 = PageBoundaryMetric(pId, area, 2, 0)

        assertThat(m1).isEqualTo(m2)
        assertThat(m1).isNotEqualTo(m3)
    }

    @Test(expected = IllegalArgumentException::class)
    fun `PageBoundaryMetric negative lastFitParaIndex throws`() {
        PageBoundaryMetric(
            pageId = PageId.generate(),
            contentArea = RectEMU(Emu(0), Emu(0), Emu(100), Emu(100)),
            lastFitParaIndex = -1,
            lastFitCharInPara = 0
        )
    }

    // ============================================================
    // LineInfo.endCharOffset 산출 정합
    // ============================================================

    @Test
    fun `LineInfo endCharOffset is preserved via constructor`() {
        val info = LineInfo(
            lineIndex = 0,
            segments = emptyList(),
            lineHeight = Emu(50_000L),
            baselineOffset = Emu(40_000L),
            width = Emu(100_000L),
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
            lineBreaker = counting, formulaFonts = TestFormulaFonts, logger = NoOpLogger
        )
        val para = LayoutEngineV2Fixtures.paragraph(text = "X")
        val page = LayoutEngineV2Fixtures.permanentPage(paragraphs = listOf(para))
        val doc = LayoutEngineV2Fixtures.document(pages = listOf(page))

        // populate caches
        engine.layoutDocument(doc)
        // sanity: Tier 3 cache populate 검증
        assertThat(engine.metrics.getBoundaryMetric(page.id)).isNotNull()
        // Tier 1 cache 가 populate 됐음 — 두 번째 호출 callCount 증가 X (cache hit)
        engine.getLineLayout(doc, para.id, contentWidthEmu = page.pageSettings.pageSize.widthEmu - page.pageSettings.margins.left * 2)
        val callCountBefore = counting.callCount

        // invalidateAllCaches
        engine.invalidateAllCaches()

        // Tier 3 evict
        assertThat(engine.metrics.getBoundaryMetric(page.id)).isNull()
        // Tier 1 evict — 다음 getLineLayout 호출 시 lineBreaker 재호출
        engine.getLineLayout(doc, para.id, contentWidthEmu = page.pageSettings.pageSize.widthEmu - page.pageSettings.margins.left * 2)
        assertThat(counting.callCount).isGreaterThan(callCountBefore)
    }

    // ============================================================
    // PageLayoutMetrics invalidateLineLayoutForParagraphs — Tier 1 정확 evict
    // ============================================================

    @Test
    fun `invalidateLineLayoutForParagraphs evicts only matching paragraphs`() {
        val counting = CountingLineBreaker(MockSingleLineBreaker())
        val engine = LayoutEngineImpl(
            textMeasurement = MockTextMeasurement(),
            lineBreaker = counting, formulaFonts = TestFormulaFonts, logger = NoOpLogger
        )
        val paraA = LayoutEngineV2Fixtures.paragraph(text = "A")
        val paraB = LayoutEngineV2Fixtures.paragraph(text = "B")
        val page = LayoutEngineV2Fixtures.permanentPage(paragraphs = listOf(paraA, paraB))
        val doc = LayoutEngineV2Fixtures.document(pages = listOf(page))

        // populate Tier 1
        engine.layoutDocument(doc)
        val callCountAfterPopulate = counting.callCount

        // 두 번째 호출 — cache hit 으로 callCount 그대로
        engine.getLineLayout(doc, paraA.id, contentWidthEmu = page.pageSettings.pageSize.widthEmu - page.pageSettings.margins.left * 2)
        engine.getLineLayout(doc, paraB.id, contentWidthEmu = page.pageSettings.pageSize.widthEmu - page.pageSettings.margins.left * 2)
        assertThat(counting.callCount).isEqualTo(callCountAfterPopulate)

        // paraA 만 invalidate
        engine.metrics.invalidateLineLayoutForParagraphs(setOf(paraA.id))

        // paraA 다시 호출 → miss (callCount 증가)
        engine.getLineLayout(doc, paraA.id, contentWidthEmu = page.pageSettings.pageSize.widthEmu - page.pageSettings.margins.left * 2)
        assertThat(counting.callCount).isEqualTo(callCountAfterPopulate + 1)

        // paraB 는 cache hit 그대로
        engine.getLineLayout(doc, paraB.id, contentWidthEmu = page.pageSettings.pageSize.widthEmu - page.pageSettings.margins.left * 2)
        assertThat(counting.callCount).isEqualTo(callCountAfterPopulate + 1)  // 변화 없음
    }

    // ============================================================
    // PageLayoutMetrics invalidatePageBoundaryFor — Tier 3 정확 evict
    // ============================================================

    @Test
    fun `invalidatePageBoundaryFor evicts only matching PageIds`() {
        val engine = LayoutEngineImpl(
            textMeasurement = MockTextMeasurement(),
            lineBreaker = MockSingleLineBreaker(), formulaFonts = TestFormulaFonts, logger = NoOpLogger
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
        assertThat(engine.metrics.getBoundaryMetric(page1.id)).isNotNull()
        assertThat(engine.metrics.getBoundaryMetric(page2.id)).isNotNull()

        // page1 만 invalidate
        engine.metrics.invalidatePageBoundaryFor(setOf(page1.id))

        assertThat(engine.metrics.getBoundaryMetric(page1.id)).isNull()
        assertThat(engine.metrics.getBoundaryMetric(page2.id)).isNotNull()
    }

    // ============================================================
    // Tier 1 content-hash 계약 — layoutDocument 콘텐츠 변경 후 fresh
    //   (undo/redo stale-cache 차단). 캐시 키가 콘텐츠-aware 이므로
    //   layoutDocument (무효화 호출 0) 만으로 콘텐츠 변경 시 자동 miss.
    // ============================================================

    /**
     * PermanentPage 의 content width (EMU) — production SSoT [LayoutEngineImpl.computeContentArea] 위임.
     *
     * 손수 margin 을 차감(replica)하지 않고 내부 Tier1 캐시 키 산출이 쓰는 것과 동일한
     * [LayoutEngineImpl.computeContentArea] `.width` 를 사용한다. computeContentArea 가 진화하거나
     * 비대칭 margin fixture 가 도입돼도 테스트 width 가 내부 캐시 키 width 와 조용히 갈라지지 않아
     * cache-hit 의존 오라클의 silent false-green 을 차단한다.
     */
    private fun contentWidthEmu(engine: LayoutEngineImpl, settings: PageSettings): Long =
        engine.computeContentArea(settings).width.value

    @Test
    fun `layoutDocument reflects fresh content after paragraph text change — undo stale-cache blocked`() {
        val engine = LayoutEngineImpl(
            textMeasurement = MockTextMeasurement(),
            lineBreaker = MockSingleLineBreaker(), formulaFonts = TestFormulaFonts, logger = NoOpLogger
        )
        val paraId = ParagraphId.generate()
        // undo 모사 — 동일 ParagraphId 아래 다른 콘텐츠 (길이 3 → 4).
        val paraV1 = LayoutEngineV2Fixtures.paragraph(id = paraId, text = "abc")
        val paraV2 = LayoutEngineV2Fixtures.paragraph(id = paraId, text = "abcd")
        val pageV1 = LayoutEngineV2Fixtures.permanentPage(paragraphs = listOf(paraV1))
        val pageV2 = LayoutEngineV2Fixtures.permanentPage(id = pageV1.id, paragraphs = listOf(paraV2))
        val docV1 = LayoutEngineV2Fixtures.document(pages = listOf(pageV1))
        val docV2 = LayoutEngineV2Fixtures.document(id = docV1.id, pages = listOf(pageV2))
        val width = contentWidthEmu(engine, pageV1.pageSettings)

        engine.layoutDocument(docV1)  // populate ("abc")
        engine.layoutDocument(docV2)  // 콘텐츠 변경 — 무효화 호출 0

        val layout = engine.getLineLayout(docV2, paraId, contentWidthEmu = Emu(width))
        // force-value: MockSingleLineBreaker 는 endCharOffset=textLength / width=textLength*1000 인코딩.
        // pre-fix (stale hit): endCharOffset=3 / width=3000 → RED. post-fix: 4 / 4000.
        assertThat(layout).isNotNull()
        assertThat(layout!!.lines[0].endCharOffset).isEqualTo(4)
        assertThat(layout.lines[0].width.value).isEqualTo(4000L)
    }

    @Test
    fun `layoutDocument reflects fresh content on reverse change — redo symmetric`() {
        val engine = LayoutEngineImpl(
            textMeasurement = MockTextMeasurement(),
            lineBreaker = MockSingleLineBreaker(), formulaFonts = TestFormulaFonts, logger = NoOpLogger
        )
        val paraId = ParagraphId.generate()
        // redo 대칭 — 역방향 (길이 4 → 3).
        val paraV1 = LayoutEngineV2Fixtures.paragraph(id = paraId, text = "abcd")
        val paraV2 = LayoutEngineV2Fixtures.paragraph(id = paraId, text = "abc")
        val pageV1 = LayoutEngineV2Fixtures.permanentPage(paragraphs = listOf(paraV1))
        val pageV2 = LayoutEngineV2Fixtures.permanentPage(id = pageV1.id, paragraphs = listOf(paraV2))
        val docV1 = LayoutEngineV2Fixtures.document(pages = listOf(pageV1))
        val docV2 = LayoutEngineV2Fixtures.document(id = docV1.id, pages = listOf(pageV2))
        val width = contentWidthEmu(engine, pageV1.pageSettings)

        engine.layoutDocument(docV1)  // populate ("abcd")
        engine.layoutDocument(docV2)  // 역방향 콘텐츠 복원

        val layout = engine.getLineLayout(docV2, paraId, contentWidthEmu = Emu(width))
        assertThat(layout).isNotNull()
        assertThat(layout!!.lines[0].endCharOffset).isEqualTo(3)
        assertThat(layout.lines[0].width.value).isEqualTo(3000L)
    }

    @Test
    fun `layoutDocument recomputes on same-length different-text change — length-only false-green blocked`() {
        val counting = CountingLineBreaker(MockSingleLineBreaker())
        val engine = LayoutEngineImpl(
            textMeasurement = MockTextMeasurement(),
            lineBreaker = counting, formulaFonts = TestFormulaFonts, logger = NoOpLogger
        )
        val paraId = ParagraphId.generate()
        // 동일 길이 (3) · 상이 문자 — force-value (endCharOffset/width) 는 길이-only 라 blind.
        val paraV1 = LayoutEngineV2Fixtures.paragraph(id = paraId, text = "abc")
        val paraV2 = LayoutEngineV2Fixtures.paragraph(id = paraId, text = "xyz")
        val pageV1 = LayoutEngineV2Fixtures.permanentPage(paragraphs = listOf(paraV1))
        val pageV2 = LayoutEngineV2Fixtures.permanentPage(id = pageV1.id, paragraphs = listOf(paraV2))
        val docV1 = LayoutEngineV2Fixtures.document(pages = listOf(pageV1))
        val docV2 = LayoutEngineV2Fixtures.document(id = docV1.id, pages = listOf(pageV2))

        engine.layoutDocument(docV1)
        val callCountAfterV1 = counting.callCount
        engine.layoutDocument(docV2)

        // callCount recompute oracle: post-fix (contentHash 상이) → MISS → callCount 증가.
        // pre-fix 및 잘못된 contentHash=f(text.length) 구현 → HIT → 불변 → RED.
        // 해시가 text.length 가 아닌 실제 문자에 keying 됨을 봉인 (length-only false-green 차단).
        assertThat(counting.callCount).isGreaterThan(callCountAfterV1)
    }

    @Test
    fun `layoutDocument keeps cache hit on unchanged content — hit-rate non-regression`() {
        val counting = CountingLineBreaker(MockSingleLineBreaker())
        val engine = LayoutEngineImpl(
            textMeasurement = MockTextMeasurement(),
            lineBreaker = counting, formulaFonts = TestFormulaFonts, logger = NoOpLogger
        )
        val para = LayoutEngineV2Fixtures.paragraph(text = "abc")
        val page = LayoutEngineV2Fixtures.permanentPage(paragraphs = listOf(para))
        val doc = LayoutEngineV2Fixtures.document(pages = listOf(page))
        val width = contentWidthEmu(engine, page.pageSettings)

        engine.layoutDocument(doc)
        val callCountAfterFirst = counting.callCount

        // 동일 콘텐츠 재요청 — content-unchanged → hit (blanket 무효화가 아닌 content-aware 강제).
        engine.layoutDocument(doc)
        engine.getLineLayout(doc, para.id, contentWidthEmu = Emu(width))

        assertThat(counting.callCount).isEqualTo(callCountAfterFirst)
    }

    @Test
    fun `layoutDocument recomputes on lineSpacing change — contentHash subsumes lineSpacing`() {
        val counting = CountingLineBreaker(MockSingleLineBreaker())
        val engine = LayoutEngineImpl(
            textMeasurement = MockTextMeasurement(),
            lineBreaker = counting, formulaFonts = TestFormulaFonts, logger = NoOpLogger
        )
        val paraId = ParagraphId.generate()
        // 동일 텍스트 · 상이 lineSpacing — contentHash 가 format.hashCode 로 lineSpacing 을 subsume.
        val paraV1 = LayoutEngineV2Fixtures.paragraph(
            id = paraId, text = "abc", format = ParagraphFormat(lineSpacing = 1.0f)
        )
        val paraV2 = LayoutEngineV2Fixtures.paragraph(
            id = paraId, text = "abc", format = ParagraphFormat(lineSpacing = 1.5f)
        )
        val pageV1 = LayoutEngineV2Fixtures.permanentPage(paragraphs = listOf(paraV1))
        val pageV2 = LayoutEngineV2Fixtures.permanentPage(id = pageV1.id, paragraphs = listOf(paraV2))
        val docV1 = LayoutEngineV2Fixtures.document(pages = listOf(pageV1))
        val docV2 = LayoutEngineV2Fixtures.document(id = docV1.id, pages = listOf(pageV2))

        engine.layoutDocument(docV1)
        val callCountAfterV1 = counting.callCount
        engine.layoutDocument(docV2)  // lineSpacing 변경 → contentHash 상이 → miss

        assertThat(counting.callCount).isGreaterThan(callCountAfterV1)
    }

    @Test
    fun `layoutDocument recomputes on run format change — run-format hash pinned`() {
        val counting = CountingLineBreaker(MockSingleLineBreaker())
        val engine = LayoutEngineImpl(
            textMeasurement = MockTextMeasurement(),
            lineBreaker = counting, formulaFonts = TestFormulaFonts, logger = NoOpLogger
        )
        val paraId = ParagraphId.generate()
        val runId = RunId.generate()
        // 동일 paraId · 동일 text("abc") · 동일 run.id · run.format 만 상이 (bold false → true).
        // run.id 를 고정해 유일 변수를 run.format 으로 격리 — miss 가 오직 run.format.hashCode()
        // 성분에서 비롯됨을 봉인한다. helper 의 `31 * h + run.format.hashCode()` 제거 시
        // HIT → callCount 불변 → RED (R5 lineSpacing 가드와 대칭인 run-format mutation survivor 차단).
        // force-value(endCharOffset/width) 는 format-blind 이므로 callCount recompute oracle 사용.
        val paraV1 = Paragraph(
            id = paraId,
            format = ParagraphFormat(),
            runs = listOf(LayoutEngineV2Fixtures.run(id = runId, text = "abc", format = TextFormat(bold = false)))
        )
        val paraV2 = Paragraph(
            id = paraId,
            format = ParagraphFormat(),
            runs = listOf(LayoutEngineV2Fixtures.run(id = runId, text = "abc", format = TextFormat(bold = true)))
        )
        val pageV1 = LayoutEngineV2Fixtures.permanentPage(paragraphs = listOf(paraV1))
        val pageV2 = LayoutEngineV2Fixtures.permanentPage(id = pageV1.id, paragraphs = listOf(paraV2))
        val docV1 = LayoutEngineV2Fixtures.document(pages = listOf(pageV1))
        val docV2 = LayoutEngineV2Fixtures.document(id = docV1.id, pages = listOf(pageV2))

        engine.layoutDocument(docV1)
        val callCountAfterV1 = counting.callCount
        engine.layoutDocument(docV2)  // run.format 변경 → contentHash 상이 → miss

        assertThat(counting.callCount).isGreaterThan(callCountAfterV1)
    }
}
