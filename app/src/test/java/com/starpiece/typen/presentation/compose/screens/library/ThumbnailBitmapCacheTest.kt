package com.starpiece.typen.presentation.compose.screens.library

import android.graphics.Bitmap
import com.google.common.truth.Truth.assertThat
import com.starpiece.typen.core.testing.BaseTest
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * [ThumbnailBitmapCache] — 키 규칙(항목 id + 썸네일 완료 시각)과 LRU 용량.
 */
@RunWith(RobolectricTestRunner::class)
@Config(manifest = Config.NONE)
class ThumbnailBitmapCacheTest : BaseTest() {

    private fun bitmap(): Bitmap = Bitmap.createBitmap(1, 1, Bitmap.Config.ARGB_8888)

    @Test
    fun `G7b - 완료 시각이 바뀐 세대는 옛 비트맵을 돌려주지 않는다`() {
        val cache = ThumbnailBitmapCache()
        val generation1 = bitmap()
        cache.put("id-1", 1_000L, generation1)

        assertThat(cache.get("id-1", 2_000L)).isNull()
        assertThat(cache.get("id-1", 1_000L)).isSameInstanceAs(generation1)
    }

    @Test
    fun `완료 시각이 없는 항목도 그 세대로 조회된다`() {
        val cache = ThumbnailBitmapCache()
        val image = bitmap()
        cache.put("id-1", null, image)

        assertThat(cache.get("id-1", null)).isSameInstanceAs(image)
        assertThat(cache.get("id-1", 1_000L)).isNull()
    }

    @Test
    fun `다른 항목은 같은 완료 시각이어도 섞이지 않는다`() {
        val cache = ThumbnailBitmapCache()
        cache.put("id-1", 1_000L, bitmap())

        assertThat(cache.get("id-2", 1_000L)).isNull()
    }

    @Test
    fun `용량을 넘으면 가장 오래 쓰지 않은 항목이 빠진다`() {
        val cache = ThumbnailBitmapCache(maxEntries = 3)
        val b1 = bitmap()
        val b2 = bitmap()
        val b3 = bitmap()
        cache.put("id-0", 1L, bitmap())
        cache.put("id-1", 1L, b1)
        cache.put("id-2", 1L, b2)
        cache.put("id-3", 1L, b3)

        assertThat(cache.size()).isEqualTo(3)
        assertThat(cache.get("id-0", 1L)).isNull()
        assertThat(cache.get("id-1", 1L)).isSameInstanceAs(b1)
        assertThat(cache.get("id-2", 1L)).isSameInstanceAs(b2)
        assertThat(cache.get("id-3", 1L)).isSameInstanceAs(b3)
    }

    @Test(expected = IllegalArgumentException::class)
    fun `용량은 양수여야 한다`() {
        ThumbnailBitmapCache(maxEntries = 0)
    }
}
