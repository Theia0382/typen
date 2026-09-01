package com.starpiece.docunote.domain.layout.cache

import com.google.common.truth.Truth.assertThat
import com.starpiece.docunote.domain.document.model.PageId
import com.starpiece.docunote.domain.document.model.Paragraph
import com.starpiece.docunote.domain.document.model.ParagraphFormat
import com.starpiece.docunote.domain.document.model.ParagraphId
import com.starpiece.docunote.domain.document.model.Run
import com.starpiece.docunote.domain.document.model.RunId
import com.starpiece.docunote.domain.document.model.TextFlow
import com.starpiece.docunote.domain.document.model.TextFormat
import com.starpiece.docunote.domain.layout.model.PageBoundaryMetric
import com.starpiece.docunote.domain.layout.model.RectEMU
import org.junit.Test

/**
 * [PageBoundaryCache] 의 산출 원본 자기 검증([PageBoundaryCache.getFresh]) 단위 테스트 —
 * LayoutEngine Spec §3.4.2 규칙 3.
 *
 * # 검증 매트릭스
 *
 * | Test | 검증 항목 |
 * |------|----------|
 * | `getFresh` — flow 불일치 → null | 산출 원본 identity 대조 |
 * | `getFresh` — contentArea 불일치 → null | 산출 원본 contentArea 대조 |
 * | `getFresh` — flow·contentArea 모두 일치 → metric | fresh hit |
 * | `getFresh` — entry 부재 → null | 미보관 `PageId` 조회 계약 |
 * | `get` peek — 세 경우 모두 metric (무검증) | 사용 금지 범위와 대비되는 peek 계약 |
 * | `getFresh` 도 LRU access 로 인정 | LRU 정합 |
 * | provenance 덮어쓰기 — 새 `sourceFlow` 로 `put` 하면 새 flow 로 hit / 구 flow 로 miss | 재-put 계약 |
 *
 * Domain Layer 순수성: `android.*` / `androidx.*` 의존 0.
 */
class PageBoundaryCacheFreshnessTest {

    private fun flow(): TextFlow = TextFlow(
        paragraphs = listOf(
            Paragraph(
                id = ParagraphId.generate(),
                format = ParagraphFormat(),
                runs = listOf(Run(id = RunId.generate(), text = "x", format = TextFormat()))
            )
        )
    )

    private fun area(right: Long = 1_000_000L): RectEMU = RectEMU(0L, 0L, right, 1_000_000L)

    private fun metric(pageId: PageId, contentArea: RectEMU): PageBoundaryMetric = PageBoundaryMetric(
        pageId = pageId,
        contentArea = contentArea,
        lastFitParaIndex = 0,
        lastFitCharInPara = 0,
        paragraphTopOffsets = emptyList()
    )

    @Test
    fun `getFresh 는 sourceFlow identity 가 다르면 null 을 반환한다`() {
        val cache = PageBoundaryCache(maxEntries = 10)
        val pageId = PageId.generate()
        val storedFlow = flow()
        val otherFlow = flow()
        cache.put(pageId, metric(pageId, area()), storedFlow)

        assertThat(cache.getFresh(pageId, otherFlow, area())).isNull()
    }

    @Test
    fun `getFresh 는 contentArea 가 다르면 null 을 반환한다`() {
        val cache = PageBoundaryCache(maxEntries = 10)
        val pageId = PageId.generate()
        val storedFlow = flow()
        cache.put(pageId, metric(pageId, area(right = 1_000_000L)), storedFlow)

        assertThat(cache.getFresh(pageId, storedFlow, area(right = 2_000_000L))).isNull()
    }

    @Test
    fun `getFresh 는 sourceFlow 와 contentArea 가 모두 일치하면 metric 을 반환한다`() {
        val cache = PageBoundaryCache(maxEntries = 10)
        val pageId = PageId.generate()
        val storedFlow = flow()
        val m = metric(pageId, area())
        cache.put(pageId, m, storedFlow)

        assertThat(cache.getFresh(pageId, storedFlow, area())).isSameInstanceAs(m)
    }

    @Test
    fun `getFresh 는 entry 가 없으면 null 을 반환한다`() {
        val cache = PageBoundaryCache(maxEntries = 10)

        assertThat(cache.getFresh(PageId.generate(), flow(), area())).isNull()
    }

    @Test
    fun `get peek 은 flow 나 contentArea 가 달라도 무검증으로 metric 을 반환한다`() {
        val cache = PageBoundaryCache(maxEntries = 10)
        val pageId = PageId.generate()
        val storedFlow = flow()
        val m = metric(pageId, area(right = 1_000_000L))
        cache.put(pageId, m, storedFlow)

        // flow 불일치 상황에서도 get 은 peek 이므로 그대로 반환한다.
        assertThat(cache.getFresh(pageId, flow(), area(right = 1_000_000L))).isNull()
        assertThat(cache.get(pageId)).isSameInstanceAs(m)

        // contentArea 불일치 상황에서도 get 은 peek 이므로 그대로 반환한다.
        assertThat(cache.getFresh(pageId, storedFlow, area(right = 2_000_000L))).isNull()
        assertThat(cache.get(pageId)).isSameInstanceAs(m)
    }

    @Test
    fun `getFresh 도 accessOrder 를 갱신해 LRU eviction 에서 살아남는다`() {
        val cache = PageBoundaryCache(maxEntries = 2)
        val p1 = PageId.generate()
        val p2 = PageId.generate()
        val p3 = PageId.generate()
        val f1 = flow()
        val f2 = flow()
        cache.put(p1, metric(p1, area()), f1)
        cache.put(p2, metric(p2, area()), f2)

        // p1 을 getFresh 로 access — LRU 순서상 p1 이 최근 사용으로 갱신된다.
        assertThat(cache.getFresh(p1, f1, area())).isNotNull()

        cache.put(p3, metric(p3, area()), flow())  // capacity 초과 → 가장 오래된(p2) evict

        assertThat(cache.get(p1)).isNotNull()
        assertThat(cache.get(p2)).isNull()
        assertThat(cache.get(p3)).isNotNull()
    }

    @Test
    fun `같은 pageId 에 새 sourceFlow 로 put 하면 새 flow 로 hit 하고 구 flow 로는 miss 한다`() {
        val cache = PageBoundaryCache(maxEntries = 10)
        val pageId = PageId.generate()
        val oldFlow = flow()
        val newFlow = flow()
        val oldMetric = metric(pageId, area())
        val newMetric = metric(pageId, area())

        cache.put(pageId, oldMetric, oldFlow)
        assertThat(cache.getFresh(pageId, oldFlow, area())).isSameInstanceAs(oldMetric)

        cache.put(pageId, newMetric, newFlow)  // 재-put — 산출 원본 갱신

        assertThat(cache.getFresh(pageId, newFlow, area())).isSameInstanceAs(newMetric)
        assertThat(cache.getFresh(pageId, oldFlow, area())).isNull()
    }
}
