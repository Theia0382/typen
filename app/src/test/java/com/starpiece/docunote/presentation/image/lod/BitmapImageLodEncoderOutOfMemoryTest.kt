package com.starpiece.docunote.presentation.image.lod

import android.graphics.BitmapFactory
import com.google.common.truth.Truth.assertThat
import com.starpiece.docunote.BaseTest
import com.starpiece.docunote.domain.document.body.ImageLod
import com.starpiece.docunote.domain.document.body.MediaBody
import com.starpiece.docunote.domain.image.model.MediaBytes
import io.mockk.every
import io.mockk.mockkStatic
import io.mockk.unmockkStatic
import java.io.InputStream
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * [BitmapImageLodEncoder] 는 원본 디코드가 메모리 부족이어도 예외를 던지지 않고 [ImageLod.Undecodable] 을 돌려준다 —
 * LOD 생성은 출력물이 아니라 원본이 생기는 순간(삽입 · 가져오기)의 부산물이라, 디코더가 메모리 부족을 예외로 알리게 된
 * 뒤에도 그 흐름을 막지 않는다.
 *
 * 봉인 가드다 — 지금 동작을 지키며, 판별력은 부호기의 메모리 부족 처리를 지운 임시 변이에서 예외가 새어 실패하는 것으로
 * 본다. [BitmapFactory.decodeStream] 을 static mock 으로 바꿔 픽셀 디코드만 메모리 부족을 던지게 한다.
 */
@RunWith(RobolectricTestRunner::class)
@Config(manifest = Config.NONE)
class BitmapImageLodEncoderOutOfMemoryTest : BaseTest() {

    @Before
    fun setUp() {
        mockkStatic(BitmapFactory::class)
    }

    @After
    fun tearDown() {
        unmockkStatic(BitmapFactory::class)
    }

    @Test
    fun `원본 디코드가 메모리 부족이면 예외 없이 Undecodable`() {
        every { BitmapFactory.decodeStream(any<InputStream>(), any(), any()) } answers {
            val options = arg<BitmapFactory.Options?>(2)
            if (options?.inJustDecodeBounds == true) {
                options.outWidth = 100
                options.outHeight = 100
                null
            } else {
                throw OutOfMemoryError("simulated out-of-memory decode")
            }
        }

        val lod = BitmapImageLodEncoder().encode(MediaBody(MediaBytes(byteArrayOf(1, 2, 3))))

        assertThat(lod).isEqualTo(ImageLod.Undecodable)
    }
}
