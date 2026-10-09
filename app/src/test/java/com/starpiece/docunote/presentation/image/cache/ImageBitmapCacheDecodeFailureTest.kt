package com.starpiece.docunote.presentation.image.cache

import android.graphics.BitmapFactory
import com.starpiece.docunote.BaseTest
import com.starpiece.docunote.domain.image.model.ImageMedia
import com.starpiece.docunote.domain.image.model.MediaBytes
import io.mockk.every
import io.mockk.mockkStatic
import io.mockk.unmockkStatic
import java.io.InputStream
import org.junit.After
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * 단위 테스트 — [ImageBitmapCache.get] 의 픽셀 디코드가 실패하면 `null` 을 돌려준다(렌더러가 대체 표시를 그린다).
 * 메모리 부족([OutOfMemoryError])도 예외 실패와 같다 — 렌더 중 `Error` 가 새면 앱이 종료된다.
 *
 * [BitmapFactory.decodeStream] 을 static mock 으로 바꿔, 크기만 읽는 디코드(`inJustDecodeBounds`)는 100 × 100 을 채우고
 * 픽셀 디코드는 던지게 한다.
 */
@RunWith(RobolectricTestRunner::class)
@Config(manifest = Config.NONE)
class ImageBitmapCacheDecodeFailureTest : BaseTest() {

    private val media = ImageMedia("media/img-oom.png", MediaBytes(byteArrayOf(1, 2, 3)))

    @Before
    fun setUp() {
        mockkStatic(BitmapFactory::class)
    }

    @After
    fun tearDown() {
        unmockkStatic(BitmapFactory::class)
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

    @Test
    fun `픽셀 디코드가 메모리 부족이면 null`() {
        pixelDecodeThrows(OutOfMemoryError("simulated out-of-memory decode"))

        assertNull(ImageBitmapCache().get(media))
    }

    @Test
    fun `대조 - 픽셀 디코드가 예외면 null`() {
        pixelDecodeThrows(IllegalStateException("simulated decode failure"))

        assertNull(ImageBitmapCache().get(media))
    }
}
