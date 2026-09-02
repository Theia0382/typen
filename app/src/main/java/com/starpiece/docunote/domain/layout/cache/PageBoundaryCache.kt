package com.starpiece.docunote.domain.layout.cache

import com.starpiece.docunote.domain.document.model.PageId
import com.starpiece.docunote.domain.document.model.TextFlow
import com.starpiece.docunote.domain.layout.model.PageBoundaryMetric
import com.starpiece.docunote.domain.layout.model.RectEMU

/**
 * Tier 3 (Page boundary metric) LRU 캐시 — LayoutEngine spec §12.3 / §13.2 정합.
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
 * # 산출 원본 자기 검증 (spec §3.4.2 규칙 3)
 *
 * entry 는 [PageBoundaryMetric] 과 함께 그 metric 을 산출한 원본 [TextFlow] 참조([Entry.sourceFlow])를
 * 보관한다. [getFresh] 는 질의된 페이지의 `flow` identity 와 `contentArea` 동등을 대조해 둘 다
 * 일치할 때만 값을 반환하고, 그 외에는 `null` — 정합 판정을 캐시 스스로 수행하므로 무효화
 * 호출자의 규율에 의존하지 않는다.
 *
 * | 트리거 | 적용 메서드 |
 * |--------|-----------|
 * | pageSettings 변경 | [invalidateForPages] (해당 PageId + 자식 EphemeralPage Ids 전달 — 선택적 조기 evict) |
 * | flow.paragraphs 변경 (PermanentPage) | [getFresh] 의 조회 시 자기 검증이 정합을 보장([invalidateForPages] 은 선택적 조기 evict) |
 * | flowRange 변경 (EphemeralPage) | 무효화 대상 없음 — [invalidateForPages] 호출은 실질 no-op(EphemeralPage 는 entry 를 갖지 않음). 표시 경계 정합은 조회 시 경계 스냅(spec §3.4.2 규칙 1·2)이 성립 |
 * | ITextMeasurement 변경 / 폰트 변경 | [clear] (전체 evict) |
 *
 * # cascading reflow 트리거 적용
 *
 * Reflow 4-step (LayoutEngine.applyTextFlowChange) 의 Step 4 (boundary metric
 * 캐시 갱신) 가 `put(pageId, metric, sourceFlow)` 호출로 store. put 은
 * `computeAndCachePermanentPageLayout(page: PermanentPage)` 단일 지점에서만 일어나
 * PermanentPage 만 entry 를 갖는다 — EphemeralPage 는 entry 자체가 없으므로 Auto-Creation /
 * Auto-Disposal 이 자식 EphemeralPage id 를 교체·재사용하더라도 stale hit 위험이 없다.
 * [invalidateForPages] 는 선택적 조기 evict helper — 정합 자체는 [getFresh] 의 자기 검증이 보장한다.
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
 * @see <a href="/Docs/Specs/layout-engine/docunote-layout-engine-spec">LayoutEngine spec §12.3 / §12.4</a>
 */
internal class PageBoundaryCache(private val maxEntries: Int) {

    init {
        require(maxEntries > 0) { "maxEntries must be positive: $maxEntries" }
    }

    /**
     * entry 값 — [metric] 과 그것을 산출한 원본 [sourceFlow] 참조(identity 대조용). 산출
     * 시점의 `contentArea` 는 [PageBoundaryMetric.contentArea] 가 그대로 보유한다.
     */
    private class Entry(val metric: PageBoundaryMetric, val sourceFlow: TextFlow)

    /**
     * LRU 동작 보장 LinkedHashMap.
     *
     * `accessOrder = true` 가 `get` / `put` 모두를 *access* 로 간주. `removeEldestEntry`
     * override 가 size > maxEntries 시 자동 evict.
     */
    private val map: LinkedHashMap<PageId, Entry> = object : LinkedHashMap<PageId, Entry>(
        /* initialCapacity = */ INITIAL_CAPACITY,
        /* loadFactor = */ LOAD_FACTOR,
        /* accessOrder = */ true
    ) {
        override fun removeEldestEntry(eldest: Map.Entry<PageId, Entry>?): Boolean =
            size > maxEntries
    }

    /**
     * 무검증 캐시 peek. miss 시 null 반환.
     *
     * # 사용 금지 범위
     *
     * **정합 판정에 사용 금지** — production 소비 조회는 [getFresh] 하나다. 본 메서드가 반환하는
     * 값은 산출 원본이 질의 시점의 `flow` 와 같은지 검증하지 않는다. 본 메서드의 정당한 용도는
     * 재산출 직후 회수(캐시 store 직후 자기 자신의 값을 즉시 읽는 fast path)와 테스트 seam
     * (`LayoutEngineImpl.getBoundaryMetric`) 뿐이다.
     */
    fun get(pageId: PageId): PageBoundaryMetric? = map[pageId]?.metric

    /**
     * 산출 원본 자기 검증 조회 — spec §3.4.2 규칙 3.
     *
     * entry 가 있고 그 [Entry.sourceFlow] 가 [currentFlow] 와 같은 인스턴스([Entry.sourceFlow] 는
     * identity 대조 — `TextFlow` 는 `data class` 가 아니므로 `===`)이며 저장된 metric 의
     * `contentArea` 가 [contentArea] 와 같을 때만 metric 을 반환한다. 그 외(entry 부재 · flow
     * 불일치 · contentArea 불일치)에는 `null` — 호출자가 동기 재산출 후 [put] 으로 갱신할 신호다.
     *
     * @param pageId 질의 대상 PageId
     * @param currentFlow 질의 시점의 `PermanentPage.flow` (identity 대조 원본)
     * @param contentArea 질의 시점의 contentArea (margins·pageSize 반영 후)
     * @return 산출 원본이 질의 시점과 일치하는 [PageBoundaryMetric], 불일치·부재 시 `null`
     */
    fun getFresh(pageId: PageId, currentFlow: TextFlow, contentArea: RectEMU): PageBoundaryMetric? {
        val entry = map[pageId] ?: return null
        if (entry.sourceFlow !== currentFlow) return null
        if (entry.metric.contentArea != contentArea) return null
        return entry.metric
    }

    /**
     * 캐시 store. 동일 키 entry 가 이미 있으면 덮어쓰기 + access 갱신.
     *
     * size 가 [maxEntries] 초과 시 가장 오래된 entry 자동 evict.
     *
     * @param sourceFlow [metric] 을 산출한 원본 `TextFlow` — [getFresh] 의 identity 대조 기준.
     *        2-인자 `put` 은 두지 않는다 — 산출 원본 없는 store 를 허용하면 자기 검증이 첫
     *        store 부터 무력화된다.
     */
    fun put(pageId: PageId, metric: PageBoundaryMetric, sourceFlow: TextFlow) {
        map[pageId] = Entry(metric = metric, sourceFlow = sourceFlow)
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
