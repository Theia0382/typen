package com.starpiece.docunote.data.library.thumbnail

import android.graphics.Bitmap
import android.util.LruCache

/**
 * 썸네일 비트맵 LRU 메모리 캐시 (DOCUNOTE-135 Stage 1 Step 4)
 *
 * # 책임
 *
 * Library 화면이 표시할 [Bitmap] 을 메모리에 캐싱하여 반복 디코딩 비용을 줄인다.
 * 디스크 → 메모리 디코딩 자체와 UI 표시는 본 클래스 범위 외이며,
 * DOCUNOTE-136 의 ViewModel 책임이다.
 *
 * # 결정 (Planning P5)
 *
 * - **자료구조**: [LruCache] — Android 기본, 동시성 안전
 * - **용량**: 기본 32 항목 — 일반적인 라이브러리 화면 가시 카드 수의 2배 여유
 * - **eviction**: 가장 오래 접근되지 않은 항목 자동 제거
 *
 * # 라이프사이클
 *
 * - 본 이슈에서는 메모리 캐시 인터페이스만 제공 (구독자 없음)
 * - DOCUNOTE-136: ViewModel 이 디스크 → [put] → UI [get] 흐름 wire
 * - DOCUNOTE-135 [com.starpiece.docunote.data.library.LocalLibraryRepository.delete]: 삭제 시 [remove] 호출
 *
 * # Threading
 *
 * [LruCache] 는 내부적으로 동기화되어 있으므로 멀티 스레드 안전.
 *
 * @param maxEntries 최대 캐시 항목 수 (기본 32)
 *
 * @see com.starpiece.docunote.data.library.LocalLibraryRepository
 */
class ThumbnailCache(
    maxEntries: Int = DEFAULT_MAX_ENTRIES,
) {

    init {
        require(maxEntries > 0) { "maxEntries must be positive: $maxEntries" }
    }

    private val lru = LruCache<String, Bitmap>(maxEntries)

    /**
     * [itemId] 에 해당하는 캐시된 [Bitmap] 을 반환한다.
     *
     * @return 캐시 미스 시 `null`
     */
    fun get(itemId: String): Bitmap? = lru.get(itemId)

    /**
     * [itemId] 에 [bitmap] 을 캐시한다 (기존 값 덮어씀).
     *
     * 용량 초과 시 가장 오래 접근되지 않은 항목이 자동 evict 된다.
     */
    fun put(itemId: String, bitmap: Bitmap) {
        lru.put(itemId, bitmap)
    }

    /**
     * [itemId] 항목을 캐시에서 제거한다.
     *
     * 항목이 없으면 no-op (멱등).
     */
    fun remove(itemId: String) {
        lru.remove(itemId)
    }

    /**
     * 모든 캐시 항목을 제거한다.
     *
     * 메모리 압박 시 또는 라이브러리 전체 새로고침 시 호출.
     */
    fun clear() {
        lru.evictAll()
    }

    /**
     * 현재 캐시 항목 수.
     *
     * 디버깅 / 테스트 검증 용도.
     */
    fun size(): Int = lru.size()

    companion object {
        /** 기본 최대 캐시 항목 수 (Planning P5) */
        const val DEFAULT_MAX_ENTRIES: Int = 32
    }
}
