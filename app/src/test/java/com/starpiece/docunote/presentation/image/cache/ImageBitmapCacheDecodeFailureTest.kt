package com.starpiece.docunote.presentation.image.cache

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import com.starpiece.docunote.BaseTest
import io.mockk.every
import io.mockk.mockkStatic
import io.mockk.unmockkStatic
import java.io.InputStream
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNotSame
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import com.starpiece.docunote.testMedia
import com.starpiece.docunote.TestMedia

/**
 * 단위 테스트 — [ImageBitmapCache.get] 의 픽셀 디코드나 목표 크기 축소가 실패하면 `null` 을 돌려준다(렌더러가 대체 표시를
 * 그린다). 메모리 부족([OutOfMemoryError])도 예외 실패와 같다 — 렌더 중 `Error` 가 새면 앱이 종료된다. 축소 단계에서
 * 실패하면 이미 디코딩한 표본 비트맵을 놓는다.
 *
 * [BitmapFactory.decodeStream] 을 static mock 으로 바꿔, 크기만 읽는 디코드(`inJustDecodeBounds`)는 지정한 크기를 채우고
 * 픽셀 디코드는 던지거나 준비한 표본 비트맵을 돌려주게 한다. 축소 실패는 [Bitmap.createScaledBitmap] 을 static mock 으로
 * 던지게 한다.
 */
@RunWith(RobolectricTestRunner::class)
@Config(manifest = Config.NONE)
class ImageBitmapCacheDecodeFailureTest : BaseTest() {

    private val media = testMedia("media/img-oom.png", byteArrayOf(1, 2, 3))

    @Before
    fun setUp() {
        mockkStatic(BitmapFactory::class)
        mockkStatic(Bitmap::class)
    }

    @After
    fun tearDown() {
        unmockkStatic(BitmapFactory::class)
        unmockkStatic(Bitmap::class)
    }

    private fun pixelDecodeThrows(error: Throwable) {
        every { BitmapFactory.decodeStream(any<InputStream>(), any(), any()) } answers {
            val options = arg<BitmapFactory.Options?>(2)
            if (options?.inJustDecodeBounds == true) {
                options.outWidth = 100
                options.outHeight = 100
                null
            } else {
                throw error
            }
        }
    }

    /** 크기만 읽는 디코드는 [width] × [height] 를 채우고, 픽셀 디코드는 [sample] 을 돌려준다. */
    private fun pixelDecodeReturns(width: Int, height: Int, sample: Bitmap) {
        every { BitmapFactory.decodeStream(any<InputStream>(), any(), any()) } answers {
            val options = arg<BitmapFactory.Options?>(2)
            if (options?.inJustDecodeBounds == true) {
                options.outWidth = width
                options.outHeight = height
                null
            } else {
                sample
            }
        }
    }

    @Test
    fun `픽셀 디코드가 메모리 부족이면 null`() {
        pixelDecodeThrows(OutOfMemoryError("simulated out-of-memory decode"))

        assertNull(ImageBitmapCache().get(media.key, media.body))
    }

    @Test
    fun `대조 - 픽셀 디코드가 예외면 null`() {
        pixelDecodeThrows(IllegalStateException("simulated decode failure"))

        assertNull(ImageBitmapCache().get(media.key, media.body))
    }

    /**
     * 원본 2100 × 1400 은 목표 2048 × 1365 로 줄여야 한다. 표본 디코드가 목표와 다른 크기(10 × 10)를 돌려주므로 축소를
     * 부르고, 축소가 메모리 부족이면 `null` 이고 표본 비트맵은 놓였다.
     */
    @Test
    fun `축소가 메모리 부족이면 표본 비트맵을 놓고 null`() {
        val sample = Bitmap.createBitmap(10, 10, Bitmap.Config.ARGB_8888)
        pixelDecodeReturns(2100, 1400, sample)
        every { Bitmap.createScaledBitmap(any(), any(), any(), any()) } throws OutOfMemoryError("simulated out-of-memory scale")

        assertNull(ImageBitmapCache().get(media.key, media.body))
        assertTrue(sample.isRecycled)
    }

    @Test
    fun `대조 - 축소가 되면 표본 비트맵을 놓고 목표 크기의 축소본을 돌려준다`() {
        val sample = Bitmap.createBitmap(10, 10, Bitmap.Config.ARGB_8888)
        pixelDecodeReturns(2100, 1400, sample)

        val bitmap = ImageBitmapCache().get(media.key, media.body)

        assertNotNull(bitmap)
        assertEquals(2048 to 1365, bitmap!!.width to bitmap.height)
        assertNotSame(sample, bitmap)
        assertFalse(bitmap.isRecycled)
        assertTrue(sample.isRecycled)
    }
}
