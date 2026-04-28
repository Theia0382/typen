package com.starpiece.docunote.data.library.thumbnail

import android.graphics.Bitmap
import com.google.common.truth.Truth.assertThat
import com.starpiece.docunote.BaseTest
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * [ThumbnailCache] 단위 테스트 (DOCUNOTE-135 Stage 1 Step 7)
 *
 * # 검증 시나리오 (TC-1 ~ TC-4)
 *
 * - **TC-1**: put → get round-trip
 * - **TC-2**: 33번째 put → 가장 오래된 항목 evict (size = 32)
 * - **TC-3**: remove 동작 (멱등 포함)
 * - **TC-4**: clear 동작
 */
@RunWith(RobolectricTestRunner::class)
@Config(manifest = Config.NONE, sdk = [33])
class ThumbnailCacheTest : BaseTest() {

    private fun makeBitmap(): Bitmap = Bitmap.createBitmap(1, 1, Bitmap.Config.ARGB_8888)

    /** TC-1: put → get round-trip 동일 인스턴스 반환 */
    @Test
    fun TC1_putAndGetReturnsSameInstance() {
        val cache = ThumbnailCache()
        val bitmap = makeBitmap()

        cache.put("id-1", bitmap)
        val retrieved = cache.get("id-1")

        assertThat(retrieved).isSameInstanceAs(bitmap)
        assertThat(cache.size()).isEqualTo(1)
    }

    /** TC-1.5: get(미존재 ID) → null */
    @Test
    fun TC1_getReturnsNullForUnknownId() {
        val cache = ThumbnailCache()
        assertThat(cache.get("non-existent")).isNull()
    }

    /** TC-2: 33번째 put → 가장 오래된 항목 evict, size = 32 유지 */
    @Test
    fun TC2_evictsOldestWhenExceedingCapacity() {
        val cache = ThumbnailCache(maxEntries = 32)

        // 32개 채우기 — get() 호출하면 access 순서가 변경되므로 회피
        repeat(32) { i ->
            cache.put("id-$i", makeBitmap())
        }
        assertThat(cache.size()).isEqualTo(32)

        // 33번째 → "id-0" evict 예상 (LRU 순서, 위에서 get 호출 안 했으므로 id-0 가 LRU)
        cache.put("id-32", makeBitmap())
        assertThat(cache.size()).isEqualTo(32)
        assertThat(cache.get("id-0")).isNull()       // 가장 오래된 것 제거
        assertThat(cache.get("id-32")).isNotNull()   // 신규 항목 존재
    }

    /** TC-2.5: 작은 용량 (3) 으로 명시적 LRU 동작 검증 */
    @Test
    fun TC2_smallCapacityEvictsCorrectly() {
        val cache = ThumbnailCache(maxEntries = 3)
        val b0 = makeBitmap()
        val b1 = makeBitmap()
        val b2 = makeBitmap()
        val b3 = makeBitmap()

        cache.put("id-0", b0)
        cache.put("id-1", b1)
        cache.put("id-2", b2)
        assertThat(cache.size()).isEqualTo(3)

        // 4번째 put → "id-0" evict
        cache.put("id-3", b3)
        assertThat(cache.size()).isEqualTo(3)
        assertThat(cache.get("id-0")).isNull()
        assertThat(cache.get("id-1")).isSameInstanceAs(b1)
        assertThat(cache.get("id-2")).isSameInstanceAs(b2)
        assertThat(cache.get("id-3")).isSameInstanceAs(b3)
    }

    /** TC-3: remove 동작 — 항목 제거, 멱등성 (없는 ID 도 안전) */
    @Test
    fun TC3_removeRemovesItem() {
        val cache = ThumbnailCache()
        cache.put("id-1", makeBitmap())
        assertThat(cache.get("id-1")).isNotNull()

        cache.remove("id-1")
        assertThat(cache.get("id-1")).isNull()
        assertThat(cache.size()).isEqualTo(0)

        // 멱등 — 없는 ID 제거 시도해도 예외 없음
        cache.remove("non-existent")
        cache.remove("id-1")  // 이미 제거됨
        assertThat(cache.size()).isEqualTo(0)
    }

    /** TC-4: clear 동작 — 모든 항목 제거 */
    @Test
    fun TC4_clearRemovesAllItems() {
        val cache = ThumbnailCache()
        repeat(10) { i -> cache.put("id-$i", makeBitmap()) }
        assertThat(cache.size()).isEqualTo(10)

        cache.clear()
        assertThat(cache.size()).isEqualTo(0)
        repeat(10) { i ->
            assertThat(cache.get("id-$i")).isNull()
        }
    }

    /** TC-4.5: maxEntries 검증 — 0 이하 → IllegalArgumentException */
    @Test(expected = IllegalArgumentException::class)
    fun TC4_zeroMaxEntriesThrows() {
        ThumbnailCache(maxEntries = 0)
    }

    @Test(expected = IllegalArgumentException::class)
    fun TC4_negativeMaxEntriesThrows() {
        ThumbnailCache(maxEntries = -1)
    }
}
