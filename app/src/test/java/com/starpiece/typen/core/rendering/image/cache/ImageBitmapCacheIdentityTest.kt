package com.starpiece.typen.core.rendering.image.cache

import android.graphics.Bitmap
import android.graphics.Color
import com.google.common.truth.Truth.assertThat
import com.google.common.truth.Truth.assertWithMessage
import com.starpiece.typen.core.document.body.ImageLod
import com.starpiece.typen.core.document.body.MediaBody
import com.starpiece.typen.core.document.image.MediaBytes
import com.starpiece.typen.core.testing.BaseTest
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.ByteArrayOutputStream
import com.starpiece.typen.core.document.body.BodyKeyInterner

/**
 * [ImageBitmapCache] 의 hit 는 항목 이름(`raw`)만이 아니라 원본 키 인스턴스의 정체성으로 판정한다.
 *
 * 항목 이름은 문서 사이에서 유일하지 않을 수 있다(같은 이름에 다른 바이트를 실은 외부 파일). 이름만으로 hit 하면 앞서
 * 디코딩한 다른 문서의 비트맵이 나온다. 원본 키 인스턴스는 한 열기 안에서만 같은 원본을 가리키므로, 같은 이름의 다른 키
 * 인스턴스 조회는 그 원본을 새로 디코딩하고, 같은 키의 재조회는 캐시된 비트맵 인스턴스를 그대로 돌려준다(hit) — 실 디코딩
 * 픽셀로 본다. 원본 비트맵과 LOD 비트맵은 같은 키여도 서로 다른 항목이다.
 */
@RunWith(RobolectricTestRunner::class)
@Config(manifest = Config.NONE)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class ImageBitmapCacheIdentityTest : BaseTest() {

    private val raw = "media/img-cache-identity.png"

    /** 4×4 [color] 단색 PNG 바이트 (NATIVE 그래픽의 실 인코딩 — 디코딩 입력). */
    private fun solidPng(color: Int): ByteArray {
        val bitmap = Bitmap.createBitmap(4, 4, Bitmap.Config.ARGB_8888)
        bitmap.eraseColor(color)
        val out = ByteArrayOutputStream()
        bitmap.compress(Bitmap.CompressFormat.PNG, 100, out)
        bitmap.recycle()
        return out.toByteArray()
    }

    @Test
    fun `같은 항목 이름이라도 원본 키 인스턴스가 다르면 그 원본을 새로 디코딩한다`() {
        val cache = ImageBitmapCache()
        val redKey = BodyKeyInterner.create().media(raw)
        val blueKey = BodyKeyInterner.create().media(raw)

        val first = cache.get(redKey, MediaBody(MediaBytes(solidPng(Color.RED))))!!
        assertThat(first.getPixel(1, 1)).isEqualTo(Color.RED)

        val second = cache.get(blueKey, MediaBody(MediaBytes(solidPng(Color.BLUE))))!!

        assertWithMessage("같은 이름 · 다른 원본 키의 조회가 앞 문서의 비트맵을 돌려줬다")
            .that(second.getPixel(1, 1)).isEqualTo(Color.BLUE)
        assertThat(cache.getCacheStatistics()["misses"]).isEqualTo(2)
    }

    @Test
    fun `대조 - 같은 원본 키의 재조회는 캐시된 비트맵을 그대로 돌려준다`() {
        val cache = ImageBitmapCache()
        val key = BodyKeyInterner.create().media(raw)
        val body = MediaBody(MediaBytes(solidPng(Color.RED)))

        val first = cache.get(key, body)!!
        val again = cache.get(key, body)!!

        assertThat(again).isSameInstanceAs(first)
        assertThat(cache.getCacheStatistics()["hits"]).isEqualTo(1)
        assertThat(cache.getCacheStatistics()["misses"]).isEqualTo(1)
    }

    @Test
    fun `대조 - 같은 원본 키면 원본 바이트 인스턴스가 바뀌어도 hit 한다`() {
        // 원본이 내려갔다 다시 올라오면 바이트 인스턴스가 새로 생긴다 — 같은 키는 같은 원본이라 다시 디코딩하지 않는다.
        val cache = ImageBitmapCache()
        val key = BodyKeyInterner.create().media(raw)
        val png = solidPng(Color.RED)

        val first = cache.get(key, MediaBody(MediaBytes(png.copyOf())))!!
        val reloaded = cache.get(key, MediaBody(MediaBytes(png.copyOf())))!!

        assertThat(reloaded).isSameInstanceAs(first)
    }

    @Test
    fun `원본 비트맵과 LOD 비트맵은 같은 키여도 서로 다른 항목이다`() {
        val cache = ImageBitmapCache()
        val key = BodyKeyInterner.create().media(raw)

        val original = cache.get(key, MediaBody(MediaBytes(solidPng(Color.RED))))!!
        val lod = cache.getLod(key, ImageLod.Encoded(MediaBytes(solidPng(Color.BLUE)), 4, 4))!!

        assertThat(original.getPixel(1, 1)).isEqualTo(Color.RED)
        assertThat(lod.getPixel(1, 1)).isEqualTo(Color.BLUE)
        assertThat(cache.getCacheStatistics()["misses"]).isEqualTo(2)
    }
}
