package com.starpiece.typen.core.rendering.image.cache

import android.graphics.Bitmap
import android.graphics.Color
import com.google.common.truth.Truth.assertThat
import com.starpiece.typen.core.document.body.MediaBody
import com.starpiece.typen.core.document.body.MemoryBodyStore
import com.starpiece.typen.core.document.image.MediaBytes
import com.starpiece.typen.core.testing.BaseTest
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.ByteArrayOutputStream
import com.starpiece.typen.core.document.body.BodyKeyInterner

/** 지금 편집 세션의 해제([ImageBitmapCache.release])는 캐시한 비트맵을 모두 놓는다 — 같은 원본 키의 다음 조회는 다시 디코딩한다. */
@RunWith(RobolectricTestRunner::class)
@Config(manifest = Config.NONE)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class ImageBitmapCacheClearTest : BaseTest() {

    private fun solidPng(color: Int): ByteArray {
        val bitmap = Bitmap.createBitmap(4, 4, Bitmap.Config.ARGB_8888)
        bitmap.eraseColor(color)
        val out = ByteArrayOutputStream()
        bitmap.compress(Bitmap.CompressFormat.PNG, 100, out)
        bitmap.recycle()
        return out.toByteArray()
    }

    @Test
    fun `지금 세션 해제 뒤 같은 원본 키의 조회는 다시 디코딩한다`() {
        val cache = ImageBitmapCache()
        val session = MemoryBodyStore()
        cache.begin(session)
        val key = BodyKeyInterner.create().media("media/img-clear.png")
        val body = MediaBody(MediaBytes(solidPng(Color.RED)))
        val first = cache.get(key, body)!!

        cache.release(session)
        val again = cache.get(key, body)!!

        assertThat(again).isNotSameInstanceAs(first)
        assertThat(cache.getCacheStatistics()["misses"]).isEqualTo(2)
        assertThat(cache.getCacheStatistics()["hits"]).isEqualTo(0)
    }

    @Test
    fun `대조 - 해제가 없으면 같은 원본 키의 재조회는 hit 한다`() {
        val cache = ImageBitmapCache()
        val key = BodyKeyInterner.create().media("media/img-clear.png")
        val body = MediaBody(MediaBytes(solidPng(Color.RED)))
        val first = cache.get(key, body)!!

        val again = cache.get(key, body)!!

        assertThat(again).isSameInstanceAs(first)
        assertThat(cache.getCacheStatistics()["hits"]).isEqualTo(1)
    }
}
