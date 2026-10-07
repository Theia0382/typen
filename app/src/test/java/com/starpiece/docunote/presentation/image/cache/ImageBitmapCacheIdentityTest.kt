package com.starpiece.docunote.presentation.image.cache

import android.graphics.Bitmap
import android.graphics.Color
import com.google.common.truth.Truth.assertThat
import com.google.common.truth.Truth.assertWithMessage
import com.starpiece.docunote.BaseTest
import com.starpiece.docunote.domain.image.model.ImageMedia
import com.starpiece.docunote.domain.image.model.MediaBytes
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.ByteArrayOutputStream

/**
 * G9 — [ImageBitmapCache] 의 hit 는 참조 키만이 아니라 원본 바이트의 정체성으로 판정한다.
 *
 * 참조 키는 문서 사이에서 유일하지 않을 수 있다(같은 키에 다른 바이트를 실은 외부 파일). 키만으로 hit 하면 앞서
 * 디코딩한 다른 문서의 비트맵이 나온다. 이 클래스는 같은 키 · 다른 바이트의 두 번째 조회가 그 바이트를 새로
 * 디코딩하고, 같은 미디어의 재조회는 캐시된 비트맵 인스턴스를 그대로 돌려줌(hit)을 실 디코딩 픽셀로 본다.
 */
@RunWith(RobolectricTestRunner::class)
@Config(manifest = Config.NONE, sdk = [33])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class ImageBitmapCacheIdentityTest : BaseTest() {

    private val key = "media/img-cache-identity.png"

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
    fun `G9 같은 참조 키라도 원본 바이트가 다르면 그 바이트를 새로 디코딩한다`() {
        val cache = ImageBitmapCache()
        val red = ImageMedia(key, MediaBytes(solidPng(Color.RED)))
        val blue = ImageMedia(key, MediaBytes(solidPng(Color.BLUE)))

        val first = cache.get(red)!!
        assertThat(first.getPixel(1, 1)).isEqualTo(Color.RED)

        val second = cache.get(blue)!!

        assertWithMessage("같은 키 · 다른 바이트의 조회가 앞 문서의 비트맵을 돌려줬다")
            .that(second.getPixel(1, 1)).isEqualTo(Color.BLUE)
    }

    @Test
    fun `G9 대조 - 같은 미디어의 재조회는 캐시된 비트맵을 그대로 돌려준다`() {
        val cache = ImageBitmapCache()
        val red = ImageMedia(key, MediaBytes(solidPng(Color.RED)))

        val first = cache.get(red)!!
        val again = cache.get(red)!!

        assertThat(again).isSameInstanceAs(first)
        assertThat(cache.getCacheStatistics()["hits"]).isEqualTo(1)
        assertThat(cache.getCacheStatistics()["misses"]).isEqualTo(1)
    }

    @Test
    fun `G9 대조 - 같은 바이트를 공유하는 다른 미디어 인스턴스는 hit 한다`() {
        val cache = ImageBitmapCache()
        val bytes = MediaBytes(solidPng(Color.RED))

        val first = cache.get(ImageMedia(key, bytes))!!
        val other = cache.get(ImageMedia(key, bytes))!!

        assertThat(other).isSameInstanceAs(first)
    }
}
