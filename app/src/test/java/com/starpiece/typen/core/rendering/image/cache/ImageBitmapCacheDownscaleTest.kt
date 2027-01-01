package com.starpiece.typen.core.rendering.image.cache

import android.graphics.Bitmap
import java.io.ByteArrayOutputStream
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertSame
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import com.starpiece.typen.document.model.domain.testing.testMedia
import com.starpiece.typen.document.model.domain.testing.TestMedia
import com.starpiece.typen.core.testing.BaseTest

/**
 * 단위 테스트 — [ImageBitmapCache] 가 긴 변 2048 px 를 넘는 이미지를 긴 변 2048 의 목표 크기로 정확히 디코드한다.
 *
 * 실제 코덱 디코드가 필요해 NATIVE 그래픽에서 돈다 — 이 그래픽 모드는 PNG · JPEG 인코딩과 `inSampleSize` 표본 디코드를
 * 실제로 수행한다(표본 2 로 4096 × 3072 PNG 를 읽으면 2048 × 1536). 기대 크기는 손 계산한 리터럴이다 — 축척
 * `min(2048 / 폭, 2048 / 높이)` 의 단정도 곱 뒤 버림.
 */
@RunWith(RobolectricTestRunner::class)
@Config(manifest = Config.NONE)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class ImageBitmapCacheDownscaleTest : BaseTest() {

    private fun encoded(width: Int, height: Int, format: Bitmap.CompressFormat): ByteArray {
        val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        bitmap.eraseColor(0xFF336699.toInt())
        val out = ByteArrayOutputStream()
        bitmap.compress(format, 90, out)
        bitmap.recycle()
        return out.toByteArray()
    }

    private fun media(key: String, width: Int, height: Int, format: Bitmap.CompressFormat = Bitmap.CompressFormat.PNG) =
        testMedia(key, encoded(width, height, format))

    private fun decodedSize(media: TestMedia): Pair<Int, Int> {
        val bitmap = ImageBitmapCache().get(media.key, media.body)
        assertNotNull(bitmap)
        return bitmap!!.width to bitmap.height
    }

    @Test
    fun `긴 변이 상한을 조금 넘는 PNG 는 긴 변 2048 로 디코드한다`() {
        assertEquals(2048 to 1365, decodedSize(media("media/img-a.png", 2100, 1400)))
    }

    @Test
    fun `긴 변이 상한을 조금 넘는 JPEG 는 긴 변 2048 로 디코드한다`() {
        assertEquals(
            2048 to 1365,
            decodedSize(media("media/img-a.jpg", 2100, 1400, Bitmap.CompressFormat.JPEG))
        )
    }

    @Test
    fun `표본 2 로 읽어도 목표 크기로 정확히 줄인다`() {
        assertEquals(2048 to 1498, decodedSize(media("media/img-b.png", 4100, 3000)))
    }

    @Test
    fun `대조 - 상한 이하는 원본 크기 그대로`() {
        assertEquals(2048 to 1536, decodedSize(media("media/img-c.png", 2048, 1536)))
    }

    @Test
    fun `표본 디코드가 곧 목표 크기면 그 비트맵을 해제하지 않고 캐시한다`() {
        val cache = ImageBitmapCache()
        val media = media("media/img-d.png", 4096, 3072)

        val first = cache.get(media.key, media.body)
        val second = cache.get(media.key, media.body)

        assertNotNull(first)
        assertEquals(2048 to 1536, first!!.width to first.height)
        assertFalse(first.isRecycled)
        assertSame(first, second)
    }
}
