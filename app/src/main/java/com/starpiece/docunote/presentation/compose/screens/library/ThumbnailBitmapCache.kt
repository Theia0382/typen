package com.starpiece.docunote.presentation.compose.screens.library

import android.graphics.Bitmap
import android.util.LruCache

/**
 * Library 카드 썸네일 비트맵의 LRU 메모리 캐시 — 디스크의 썸네일 파일을 다시 디코드하지 않게 한다.
 *
 * 키는 (항목 id, 썸네일 완료 시각)이다. 썸네일이 다시 만들어지면 저장소가 항목의 완료 시각을 바꾸므로 옛 비트맵은 새 키로
 * 조회되지 않는다 — 저장소가 이 캐시를 따로 무효화할 필요가 없다. 삭제된 항목의 비트맵은 조회되지 않은 채 LRU 용량 안에서
 * 밀려날 때까지 남는다.
 *
 * 소비자는 Library 카드다(조회 · 적재). [LruCache] 는 내부 동기화로 여러 스레드에서 써도 안전하다.
 *
 * @param maxEntries 최대 항목 수(기본 32 — 화면의 가시 카드 수의 두 배 여유)
 */
class ThumbnailBitmapCache(maxEntries: Int = DEFAULT_MAX_ENTRIES) {

    init {
        require(maxEntries > 0) { "maxEntries must be positive: $maxEntries" }
    }

    private data class Key(val itemId: String, val thumbnailUpdatedAt: Long?)

    private val lru = LruCache<Key, Bitmap>(maxEntries)

    /** [itemId] 의 [thumbnailUpdatedAt] 세대 비트맵. 없으면 `null`. */
    fun get(itemId: String, thumbnailUpdatedAt: Long?): Bitmap? = lru.get(Key(itemId, thumbnailUpdatedAt))

    /** [itemId] 의 [thumbnailUpdatedAt] 세대 비트맵을 넣는다 — 용량을 넘으면 가장 오래 쓰지 않은 항목이 빠진다. */
    fun put(itemId: String, thumbnailUpdatedAt: Long?, bitmap: Bitmap) {
        lru.put(Key(itemId, thumbnailUpdatedAt), bitmap)
    }

    /** 현재 항목 수. */
    fun size(): Int = lru.size()

    private companion object {
        const val DEFAULT_MAX_ENTRIES = 32
    }
}
