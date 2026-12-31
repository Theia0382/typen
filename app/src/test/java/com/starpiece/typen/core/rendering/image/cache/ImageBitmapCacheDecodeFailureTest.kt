package com.starpiece.typen.core.rendering.image.cache

import android.graphics.Bitmap
import android.graphics.BitmapFactory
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
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import com.starpiece.typen.document.model.domain.testing.testMedia
import com.starpiece.typen.document.model.domain.testing.TestMedia
import com.starpiece.typen.core.testing.BaseTest

/**
 * 단위 테스트 — [ImageBitmapCache.get] 의 픽셀 디코드나 목표 크기 축소가 예외로 실패하면 `null` 을 돌려준다(렌더러가 대체
 * 표시를 그린다). 메모리 부족([OutOfMemoryError])은 원본 손상이 아니라 기기 상태라 `null` 과 구별해 원인이 메모리 부족인
 * `RuntimeException` 으로 알린다 — 처분은 렌더러가 매체에 따라 정한다. `Error` 자체는 새지 않는다(렌더 중 새면 앱이
 * 종료된다). 실패는 캐시에 남지 않아 다음 조회가 다시 디코딩한다. 축소 단계에서 실패하면 이미 디코딩한 표본 비트맵을 놓는다.
 *
 * 메모리 부족 단언은 예외 타입 이름이 아니라 `RuntimeException` 과 원인 `OutOfMemoryError` 로 쓴다 — 메모리 부족을
 * `null` 로 돌려주는 구현에도 이 테스트가 컴파일되어 그 구현을 실패로 잡는다.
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
    fun `픽셀 디코드가 메모리 부족이면 원인이 메모리 부족인 예외를 던지고 실패를 남기지 않는다`() {
        val cache = ImageBitmapCache()
        pixelDecodeThrows(OutOfMemoryError("simulated out-of-memory decode"))

        val thrown = assertThrows(RuntimeException::class.java) { cache.get(media.key, media.body) }
        assertTrue(thrown.cause is OutOfMemoryError)

        // 다음 조회는 다시 디코딩한다 — 메모리가 돌아오면 같은 원본이 그려진다.
        val sample = Bitmap.createBitmap(100, 100, Bitmap.Config.ARGB_8888)
        pixelDecodeReturns(100, 100, sample)
        assertNotNull(cache.get(media.key, media.body))
    }

    @Test
    fun `대조 - 픽셀 디코드가 예외면 null`() {
        pixelDecodeThrows(IllegalStateException("simulated decode failure"))

        assertNull(ImageBitmapCache().get(media.key, media.body))
    }

    /**
     * 원본 2100 × 1400 은 목표 2048 × 1365 로 줄여야 한다. 표본 디코드가 목표와 다른 크기(10 × 10)를 돌려주므로 축소를
     * 부르고, 축소가 메모리 부족이면 원인이 메모리 부족인 예외를 던지며 표본 비트맵은 놓였다.
     */
    @Test
    fun `축소가 메모리 부족이면 표본 비트맵을 놓고 원인이 메모리 부족인 예외를 던진다`() {
        val sample = Bitmap.createBitmap(10, 10, Bitmap.Config.ARGB_8888)
        pixelDecodeReturns(2100, 1400, sample)
        every { Bitmap.createScaledBitmap(any(), any(), any(), any()) } throws OutOfMemoryError("simulated out-of-memory scale")

        val thrown = assertThrows(RuntimeException::class.java) { ImageBitmapCache().get(media.key, media.body) }
        assertTrue(thrown.cause is OutOfMemoryError)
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
