package com.starpiece.docunote.presentation.image.rendering

import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import com.google.common.truth.Truth.assertThat
import com.google.common.truth.Truth.assertWithMessage
import com.starpiece.docunote.BaseTest
import com.starpiece.docunote.TestBodies
import com.starpiece.docunote.domain.document.model.ElementId
import com.starpiece.docunote.domain.document.model.ImageElement
import com.starpiece.docunote.domain.layout.model.RectEMU
import com.starpiece.docunote.presentation.image.cache.ImageBitmapCache
import com.starpiece.docunote.presentation.rendering.RenderMediaContext
import com.starpiece.docunote.presentation.rendering.RenderTarget
import com.starpiece.docunote.testImage
import com.starpiece.docunote.testMedia
import io.mockk.every
import io.mockk.mockk
import io.mockk.mockkStatic
import io.mockk.unmockkStatic
import java.io.InputStream
import org.junit.After
import org.junit.Assert.assertThrows
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * 원본 디코드가 메모리 부족일 때 [ImageRendererImpl] 의 매체별 처분.
 *
 * - 원본으로만 그리는 PDF · 썸네일: 대체 표시를 담은 출력을 내지 않고 예외로 그 렌더를 실패시킨다 — 원인은 메모리 부족
 *   ([OutOfMemoryError])이다. 같은 문서의 출력물이 기기 메모리 상태에 따라 달라지지 않게 한다.
 * - 다시 그리는 화면: 지금처럼 대체 표시(회색 채움 `#F0F0F0`)를 그리고 던지지 않는다.
 * - 원본이 손상돼 디코드되지 않는 경우(메모리 부족이 아님)는 PDF 에서도 대체 표시다 — 디코딩 불가 원본의 대체 표시는
 *   문서 상태의 표시라 모든 매체에 그린다.
 *
 * 실 [ImageBitmapCache] · 실 렌더러를 쓰고 [BitmapFactory.decodeStream] 만 static mock 으로 바꾼다 — 크기만 읽는 디코드
 * (`inJustDecodeBounds`)는 100 × 100 을 채우고, 픽셀 디코드는 메모리 부족을 던지거나 `null`(손상)을 돌려준다. 캐시를
 * mock 하면 디코더 · 캐시를 거치는 실제 신호 경로를 건너뛰므로 쓰지 않는다.
 *
 * 오라클은 `RuntimeException` 과 원인 `OutOfMemoryError` 로만 쓴다 — 새 예외 타입을 이름으로 단언하지 않아, 메모리 부족을
 * 대체 표시로 삼키던 이전 코드에서도 이 테스트가 컴파일되고 그 동작(던지지 않음)에서 실패한다.
 */
@RunWith(RobolectricTestRunner::class)
@Config(manifest = Config.NONE)
class ImageRendererImplOutOfMemoryTest : BaseTest() {

    private val dpi = 72f

    @Before
    fun setUp() {
        mockkStatic(BitmapFactory::class)
    }

    @After
    fun tearDown() {
        unmockkStatic(BitmapFactory::class)
    }

    @Test
    fun `PDF 렌더는 원본 디코드 메모리 부족을 예외로 던진다`() {
        pixelDecodeThrowsOutOfMemory()

        val thrown = assertThrows(RuntimeException::class.java) {
            render(RenderTarget.Pdf, mockk(relaxed = true))
        }

        assertThat(thrown.cause).isInstanceOf(OutOfMemoryError::class.java)
    }

    @Test
    fun `썸네일 렌더는 원본 디코드 메모리 부족을 예외로 던진다`() {
        pixelDecodeThrowsOutOfMemory()

        val thrown = assertThrows(RuntimeException::class.java) {
            render(RenderTarget.Thumbnail, mockk(relaxed = true))
        }

        assertThat(thrown.cause).isInstanceOf(OutOfMemoryError::class.java)
    }

    @Test
    fun `대조 - 화면 렌더는 원본 디코드 메모리 부족이면 대체 표시를 그리고 던지지 않는다`() {
        pixelDecodeThrowsOutOfMemory()
        val fills = mutableListOf<Int>()

        render(RenderTarget.Screen, fillRecordingCanvas(fills))

        assertWithMessage("대체 표시 채움 색").that(fills).contains(PLACEHOLDER_FILL)
    }

    @Test
    fun `대조 - 손상 원본은 PDF 렌더에서도 대체 표시를 그리고 던지지 않는다`() {
        every { BitmapFactory.decodeStream(any<InputStream>(), any(), any()) } answers {
            val options = arg<BitmapFactory.Options?>(2)
            if (options?.inJustDecodeBounds == true) {
                options.outWidth = 100
                options.outHeight = 100
            }
            null
        }
        val fills = mutableListOf<Int>()

        render(RenderTarget.Pdf, fillRecordingCanvas(fills))

        assertWithMessage("대체 표시 채움 색").that(fills).contains(PLACEHOLDER_FILL)
    }

    private fun pixelDecodeThrowsOutOfMemory() {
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
    }

    private fun render(target: RenderTarget, canvas: Canvas) {
        val renderer = ImageRendererImpl(imageBitmapCache = ImageBitmapCache(), dpi = dpi)
        renderer.render(canvas, imageElement(), RenderMediaContext(target = target, dpi = dpi, bodies = TestBodies.store))
    }

    /** `drawRect(RectF, Paint)` 의 FILL Paint 색을 기록하는 relaxed Canvas. */
    private fun fillRecordingCanvas(fills: MutableList<Int>): Canvas {
        val canvas = mockk<Canvas>(relaxed = true)
        every { canvas.drawRect(any<RectF>(), any()) } answers {
            val paint = secondArg<Paint>()
            if (paint.style == Paint.Style.FILL) fills += paint.color
        }
        return canvas
    }

    private fun imageElement(): ImageElement = testImage(
        id = ElementId("image-oom"),
        bounds = RectEMU(left = 0L, top = 0L, right = 914_400L, bottom = 914_400L),
        zOrder = 0,
        media = testMedia("media/img-render-oom.png"),
        mimeType = "image/png",
    )

    private companion object {
        /** `ImageRendererImpl.PLACEHOLDER_FILL_COLOR_HEX` `#F0F0F0` 의 독립 리터럴. */
        const val PLACEHOLDER_FILL = 0xFFF0F0F0.toInt()
    }
}
