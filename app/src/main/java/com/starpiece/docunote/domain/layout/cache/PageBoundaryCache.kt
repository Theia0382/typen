package com.starpiece.docunote.domain.layout.cache

import com.starpiece.docunote.domain.document.model.PageId
import com.starpiece.docunote.domain.layout.model.PageBoundaryMetric

/**
 * Tier 3 (Page boundary metric) LRU 캐시 — LayoutEngine spec v0.3 §12.3 / §13.2 정합.
 *
 * # 책임
 *
 * `PageId` → [PageBoundaryMetric] 매핑을 LRU 정책으로 보관. capacity 초과 시 가장 오래
 * 사용되지 않은 (least recently used) entry 자동 evict.
 *
 * # 보관 데이터
 *
 * [PageBoundaryMetric] 는 spec §12.3 정합으로 다음을 포함:
 *   - `contentArea: RectEMU` — Page 의 contentArea (margins 적용 후)
 *   - `lastFitParaIndex: Int` — `computeFitRange` 결과 (boundary 검출)
 *   - `lastFitCharInPara: Int` — paragraph 안 char offset (exclusive)
 *   - `paragraphTopOffsets: List<Long>` — paragraph 별 누적 Y 오프셋 (Page-local EMU, contentArea.top 기준)
 *
 * # LRU 구현 패턴
 *
 * Tier 1 ([LineLayoutCache]) 와 동일한 `LinkedHashMap(initialCapacity, loadFactor,
 * accessOrder = true)` + `removeEldestEntry` override 패턴. Domain Layer 순수성 보존
 * (`androidx.collection.LruCache` 미사용).
 *
 * # 무효화 정책 (spec §12.4)
 *
 * | 트리거 | 적용 메서드 |
 * |--------|-----------|
 * | pageSettings 변경 | [invalidateForPages] (해당 PageId + 자식 EphemeralPage Ids 전달) |
 * | flow.paragraphs 변경 (PermanentPage) | [invalidateForPages] (해당 PermanentPageId + 자식 EphemeralPage Ids) |
 * | flowRange 변경 (EphemeralPage) | [invalidateForPages] (해당 EphemeralPageId) |
 * | ITextMeasurement 변경 / 폰트 변경 | [clear] (전체 evict) |
 *
 * # cascading reflow 트리거 적용
 *
 * Reflow 4-step (LayoutEngine.applyTextFlowChange) 의 Step 4 (boundary metric
 * 캐시 갱신) 가 `put(pageId, metric)` 호출로 store. put 은
 * `computeAndCachePermanentPageLayout(page: PermanentPage)` 단일 지점에서만 일어나
 * PermanentPage 만 entry 를 갖는다 — EphemeralPage 는 entry 자체가 없으므로 Auto-Creation /
 * Auto-Disposal 이 자식 EphemeralPage id 를 교체·재사용하더라도 stale hit 위험이 없다.
 * 본 클래스는 무효화 helper 만 제공 — 호출 시점은 `applyTextFlowChange` 본문(pageSettings /
 * flow.paragraphs 변경 시의 [invalidateForPages]) + 호출자 책임.
 *
 * # Domain Layer 순수성
 *
 * 본 클래스 + 모든 의존 타입 (`PageId` / `PageBoundaryMetric`) 은 Domain Layer 위치.
 * `android.*` / `androidx.*` 의존 0.
 *
 * # Thread safety
 *
 * 본 클래스는 thread-safe 가 아니다 — LayoutEngine 단일 스레드 (Editor coroutine context)
 * 사용 전제. 다중 스레드 호출 시 호출자 측 동기화 책임.
 *
 * @property maxEntries LRU 한도 (capacity 초과 시 가장 오래 사용되지 않은 entry evict)
 *
 * @see com.starpiece.docunote.domain.layout.LayoutEngineImpl
 * @see LayoutCacheConfig
 * @see <a href="/Docs/Specs/layout-engine/docunote-layout-engine-spec-v0.3">LayoutEngine spec v0.3 §12.3 / §12.4</a>
 */
internal class PageBoundaryCache(private val maxEntries: Int) {

    init {
        require(maxEntries > 0) { "maxEntries must be positive: $maxEntries" }
    }

    /**
     * LRU 동작 보장 LinkedHashMap.
     *
     * `accessOrder = true` 가 `get` / `put` 모두를 *access* 로 간주. `removeEldestEntry`
     * override 가 size > maxEntries 시 자동 evict.
     */
    private val map: LinkedHashMap<PageId, PageBoundaryMetric> = object : LinkedHashMap<PageId, PageBoundaryMetric>(
        /* initialCapacity = */ INITIAL_CAPACITY,
        /* loadFactor = */ LOAD_FACTOR,
        /* accessOrder = */ true
    ) {
        override fun removeEldestEntry(eldest: Map.Entry<PageId, PageBoundaryMetric>?): Boolean =
            size > maxEntries
    }

    /**
     * 캐시 hit 조회. miss 시 null 반환.
     */
    fun get(pageId: PageId): PageBoundaryMetric? = map[pageId]

    /**
     * 캐시 store. 동일 키 entry 가 이미 있으면 덮어쓰기 + access 갱신.
     *
     * size 가 [maxEntries] 초과 시 가장 오래된 entry 자동 evict.
     */
    fun put(pageId: PageId, metric: PageBoundaryMetric) {
        map[pageId] = metric
    }

    /**
     * 전체 캐시 evict — spec §12.4 의 ITextMeasurement 변경 / 폰트 변경 트리거 적용.
     */
    fun clear() {
        map.clear()
    }

    /**
     * PageId 단위 evict — spec §12.4 의 pageSettings / flow.paragraphs / flowRange 변경 트리거 적용.
     *
     * # idempotent
     *
     * 동일 PageId 를 두 번 호출해도 결과 동일.
     *
     * # 호출자 책임 (cascading 자식 chain)
     *
     * spec §12.4 의 "PermanentPage + 자식" 무효화는 본 메서드 단일 호출로 표현 — 호출자가
     * `invalidateForPages(setOf(permanentId) + childEphemeralIds)` 형식으로 자식 chain 까지
     * 합쳐서 전달. 본 메서드는 단순 PageId 매칭 evict 만 수행.
     *
     * @param pageIds 무효화 대상 PageId set
     */
    fun invalidateForPages(pageIds: Set<PageId>) {
        if (pageIds.isEmpty()) return
        for (pageId in pageIds) {
            map.remove(pageId)
        }
    }

    /**
     * 현재 캐시 entry 수 — 모니터링 / 테스트 용도.
     *
     * 본 메서드는 internal 가시성만 — 외부 API 노출 X.
     */
    internal fun size(): Int = map.size

    companion object {
        /**
         * `LinkedHashMap` initial capacity — 4 부터 시작 (LRU 동작 자체에는 영향 0).
         */
        private const val INITIAL_CAPACITY = 16

        /**
         * `LinkedHashMap` 표준 load factor.
         */
        private const val LOAD_FACTOR = 0.75f
    }
}
