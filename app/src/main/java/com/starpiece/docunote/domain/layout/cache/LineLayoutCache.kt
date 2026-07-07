package com.starpiece.docunote.domain.layout.cache

import com.starpiece.docunote.domain.document.model.ParagraphId
import com.starpiece.docunote.domain.layout.model.ParagraphLineLayout

/**
 * Tier 1 (Paragraph lineLayout) LRU 캐시 — LayoutEngine spec v0.3 §12.1 / §13.2 정합.
 *
 * # 책임
 *
 * `(ParagraphId, contentWidthEmu, contentHash)` → `ParagraphLineLayout` 매핑을 LRU 정책으로
 * 보관. capacity 초과 시 가장 오래 사용되지 않은 (least recently used) entry 가 자동 evict.
 *
 * # LRU 구현 패턴
 *
 * `java.util.LinkedHashMap(initialCapacity, loadFactor, accessOrder = true)` + `removeEldestEntry`
 * override 의 JVM 표준 패턴 사용. `accessOrder = true` 가 `get` / `put` 모두를 *access* 로 간주
 * 하여 LRU 동작 자연 보장. `androidx.collection.LruCache` 미사용 (Android 의존 — Domain Layer
 * 순수성 보존).
 *
 * # Tier 2 (Run baseline) 와의 격리
 *
 * 본 캐시는 Tier 1 (lineLayout) 만 보관. Tier 2 (Run baseline) 는 spec v0.3 §12.2 정합으로
 * LayoutEngine / 본 캐시가 보유하지 않으며, `ITextMeasurement` 구현체 (Presentation Layer 의
 * `AndroidTextMeasurement` / `PaintPool` / `FontMetrics`) 가 자체 정책으로 캐시 관리.
 * LayoutEngine 은 매 호출마다 `ITextMeasurement.getBaselineOffset(format)` 위임만 수행.
 *
 * # 무효화 정책 (spec §12.4)
 *
 * | 트리거 | 적용 메서드 |
 * |--------|-----------|
 * | paragraph.runs / paragraph.format 변경 | [invalidateForParagraphs] (paragraphId 매칭 entry evict) |
 * | pageSettings 변경 | [invalidateForParagraphs] (해당 PermanentPage 의 모든 paragraphId 전달) |
 * | ITextMeasurement 변경 / 폰트 변경 | [clear] (전체 evict) |
 *
 * paragraph.runs / paragraph.format 변경은 [Key.contentHash] 로도 identity 에 편입되어, 위
 * 명시 무효화가 없더라도 콘텐츠가 바뀌면 키가 (거의 항상) 달라져 자동 miss→재계산된다. hit
 * 판정은 32-bit [Key.contentHash] 의 해시 동치만으로 이뤄지고 콘텐츠 값 자체를 비교하지 않으므로,
 * 서로 다른 콘텐츠가 동일 해시로 충돌하는 ~2^-32 확률의 경우에 한해 stale entry 를 반환할 이론적
 * 여지가 있다 (표준 해시 캐시 관행상 무시 가능한 수준). [invalidateForParagraphs] 는 편집 경로에서
 * 옛 contentHash entry 를 eager evict 하여 LRU 위생을 유지하는 역할로 존치된다.
 *
 * # Domain Layer 순수성
 *
 * 본 클래스 + 모든 의존 타입 (`ParagraphId` / `ParagraphLineLayout`) 은 Domain Layer 위치.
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
 * @see <a href="/Docs/Specs/layout-engine/docunote-layout-engine-spec-v0.3">LayoutEngine spec v0.3 §12.1 / §12.4</a>
 */
internal class LineLayoutCache(private val maxEntries: Int) {

    init {
        require(maxEntries > 0) { "maxEntries must be positive: $maxEntries" }
    }

    /**
     * Tier 1 캐시 키 — paragraph × contentWidth × contentHash.
     *
     * `contentHash` 는 line-layout 에 영향하는 paragraph 콘텐츠 (runs + format) 의 32-bit 구조
     * 해시. 콘텐츠가 바뀌면 키가 (거의 항상) 달라져 자동 miss→재계산된다. hit 판정은 해시 동치만
     * 으로 이뤄지고 콘텐츠 값을 비교하지 않으므로, ~2^-32 확률의 해시 충돌 시에 한해 stale 콘텐츠를
     * 반환할 이론적 여지가 있으나 표준 해시 캐시 관행상 무시 가능한 수준이다. 해시 조립 범위 (커버
     * 필드) 의 유일 의미 권위는 `LayoutEngineImpl.lineLayoutContentHash` 이다 — 여기서 재서술하지
     * 않는다 (DRY).
     */
    data class Key(
        val paragraphId: ParagraphId,
        val contentWidthEmu: Long,
        val contentHash: Int
    )

    /**
     * LRU 동작 보장 LinkedHashMap.
     *
     * `accessOrder = true` 가 `get` / `put` 모두를 *access* 로 간주하여 가장 최근 사용 entry 가
     * 끝으로, 가장 오래된 (least recently used) entry 가 앞으로 정렬.
     *
     * `removeEldestEntry` override 가 size > maxEntries 시 가장 오래된 entry 자동 evict.
     */
    private val map: LinkedHashMap<Key, ParagraphLineLayout> = object : LinkedHashMap<Key, ParagraphLineLayout>(
        /* initialCapacity = */ INITIAL_CAPACITY,
        /* loadFactor = */ LOAD_FACTOR,
        /* accessOrder = */ true
    ) {
        override fun removeEldestEntry(eldest: Map.Entry<Key, ParagraphLineLayout>?): Boolean =
            size > maxEntries
    }

    /**
     * 캐시 hit 조회. miss 시 null 반환.
     *
     * `accessOrder = true` 정합으로 hit 시 해당 entry 가 *most recently used* 로 갱신.
     */
    fun get(key: Key): ParagraphLineLayout? = map[key]

    /**
     * 캐시 store. 동일 키 entry 가 이미 있으면 덮어쓰기 + access 갱신.
     *
     * size 가 [maxEntries] 초과 시 가장 오래된 entry 자동 evict ([removeEldestEntry] 위임).
     */
    fun put(key: Key, value: ParagraphLineLayout) {
        map[key] = value
    }

    /**
     * 전체 캐시 evict — spec §12.4 의 ITextMeasurement 변경 / 폰트 변경 트리거 적용.
     */
    fun clear() {
        map.clear()
    }

    /**
     * paragraphId 단위 evict — spec §12.4 의 paragraph.runs / paragraph.format 변경 트리거 적용.
     *
     * [paragraphIds] 안에 포함된 paragraphId 의 모든 contentWidthEmu / contentHash 차원 entry 를
     * 일괄 evict (동일 paragraph 의 모든 dimension 캐시).
     *
     * # idempotent
     *
     * 동일 paragraphId 를 두 번 호출해도 결과 동일. Reflow 4-step 안 호출이 안전.
     *
     * # concurrent modification 차단
     *
     * `keys` 직접 iteration 후 remove 는 `ConcurrentModificationException` 위험 — `toList()` 로
     * snapshot 후 순회.
     *
     * @param paragraphIds 무효화 대상 paragraph 식별자 set
     */
    fun invalidateForParagraphs(paragraphIds: Set<ParagraphId>) {
        if (paragraphIds.isEmpty()) return
        val keysToEvict = map.keys.filter { it.paragraphId in paragraphIds }
        for (key in keysToEvict) {
            map.remove(key)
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
         * `LinkedHashMap` initial capacity — 4 부터 시작 (default `LinkedHashMap` 도 16 이지만,
         * Tier 1 캐시는 capacity 가 `maxEntries` 보다 훨씬 적게 시작해도 자체 grow). LRU 동작
         * 자체에는 영향 0.
         */
        private const val INITIAL_CAPACITY = 16

        /**
         * `LinkedHashMap` 표준 load factor.
         */
        private const val LOAD_FACTOR = 0.75f
    }
}
