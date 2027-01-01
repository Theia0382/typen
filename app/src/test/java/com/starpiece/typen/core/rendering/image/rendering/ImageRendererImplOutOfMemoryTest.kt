package com.starpiece.typen.core.rendering.image.rendering

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.RectF
import com.google.common.truth.Truth.assertThat
import com.google.common.truth.Truth.assertWithMessage
import com.starpiece.typen.document.Emu
import com.starpiece.typen.document.ImageLod
import com.starpiece.typen.document.RectEMU
import com.starpiece.typen.document.MediaBytes
import com.starpiece.typen.document.ElementId
import com.starpiece.typen.document.model.ImageElement
import com.starpiece.typen.document.model.domain.testing.TestBodies
import com.starpiece.typen.document.model.domain.testing.testImage
import com.starpiece.typen.document.model.domain.testing.testMedia
import com.starpiece.typen.core.rendering.RenderMediaContext
import com.starpiece.typen.core.rendering.RenderTarget
import com.starpiece.typen.core.rendering.image.cache.ImageBitmapCache
import com.starpiece.typen.core.testing.BaseTest
import io.mockk.every
import io.mockk.mockk
import io.mockk.mockkStatic
import io.mockk.unmockkStatic
import java.io.InputStream
import kotlinx.coroutines.test.StandardTestDispatcher
import org.junit.After
import org.junit.Assert.assertThrows
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import com.starpiece.typen.document.layout.domain.crop.DefaultImageCropGeometry

/**
 * 원본 디코드가 메모리 부족일 때 [ImageRendererImpl] 의 매체별 처분.
 *
 * - 원본으로만 그리는 PDF · 썸네일: 대체 표시를 담은 출력을 내지 않고 예외로 그 렌더를 실패시킨다 — 원인은 메모리 부족
 *   ([OutOfMemoryError])이다. 같은 문서의 출력물이 기기 메모리 상태에 따라 달라지지 않게 한다.
 * - 다시 그리는 화면: 원본은 그리기 밖 작업자가 디코드하므로, 그 디코드가 메모리 부족이면 LOD 를 계속 그린다(대체
 *   표시가 아니다 — 이미지가 있다는 문서 상태를 더 정확히 보인다). 준비 신호도 오르지 않는다. 그리기 자리에서 하는 LOD
 *   디코드가 메모리 부족이면 대체 표시(회색 채움 `#F0F0F0`)를 그리고 던지지 않는다.
 * - 원본이 손상돼 디코드되지 않는 경우(메모리 부족이 아님)는 PDF 에서도 대체 표시다 — 디코딩 불가 원본의 대체 표시는
 *   문서 상태의 표시라 모든 매체에 그린다.
 *
 * 실 [ImageBitmapCache] · 실 렌더러를 쓰고 [BitmapFactory.decodeStream] 만 static mock 으로 바꾼다 — 크기만 읽는 디코드
 * (`inJustDecodeBounds`)는 100 × 100 을 채우고, 픽셀 디코드는 메모리 부족을 던지거나 `null`(손상)을 돌려준다. 원본만
 * 메모리 부족인 경우는 첫 바이트로 LOD 스트림을 가려 LOD 는 512 × 512 비트맵을 돌려준다. 캐시를 mock 하면 디코더 · 캐시를
 * 거치는 실제 신호 경로를 건너뛰므로 쓰지 않는다. 캐시의 화면 원본 작업자는 [StandardTestDispatcher] 로 넣어 디코드 시점을
 * 정한다.
 *
 * 오라클은 예외 타입 이름이 아니라 `RuntimeException` 과 원인 `OutOfMemoryError` 로 쓴다 — PDF · 썸네일에서도 메모리
 * 부족을 대체 표시로 그리는 구현에 이 테스트가 컴파일되어 그 구현(던지지 않음)을 실패로 잡는다.
 */
@RunWith(RobolectricTestRunner::class)
@Config(manifest = Config.NONE)
class ImageRendererImplOutOfMemoryTest : BaseTest() {

    private val dpi = 72f
    private val dispatcher = StandardTestDispatcher()
    private val cache = ImageBitmapCache(dispatcher)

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
    fun `대조 - 화면 렌더는 원본 디코드 메모리 부족이면 LOD 를 계속 그리고 준비 신호를 올리지 않는다`() {
        originalDecodeThrowsOutOfMemory()
        render(RenderTarget.Screen, mockk(relaxed = true))
        dispatcher.scheduler.advanceUntilIdle()
        val fills = mutableListOf<Int>()
        val widths = mutableListOf<Int>()

        render(RenderTarget.Screen, fillRecordingCanvas(fills, widths))

        assertWithMessage("메모리 부족 뒤 그린 비트맵 폭").that(widths).containsExactly(512)
        assertWithMessage("대체 표시 채움 색").that(fills).doesNotContain(PLACEHOLDER_FILL)
        assertThat(cache.readyEpoch.value).isEqualTo(0L)
    }

    @Test
    fun `대조 - 화면 렌더는 그리기 자리의 LOD 디코드가 메모리 부족이면 대체 표시를 그리고 던지지 않는다`() {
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

    /** 원본 픽셀 디코드만 메모리 부족 — LOD 스트림(첫 바이트 [LOD_MARK])은 512 × 512 로 읽고 그 크기 비트맵을 돌려준다. */
    private fun originalDecodeThrowsOutOfMemory() {
        every { BitmapFactory.decodeStream(any<InputStream>(), any(), any()) } answers {
            val isLod = firstArg<InputStream>().read() == LOD_MARK
            val options = arg<BitmapFactory.Options?>(2)
            when {
                options?.inJustDecodeBounds == true -> {
                    options.outWidth = if (isLod) 512 else 100
                    options.outHeight = if (isLod) 512 else 100
                    null
                }
                isLod -> Bitmap.createBitmap(512, 512, Bitmap.Config.ARGB_8888)
                else -> throw OutOfMemoryError("simulated out-of-memory decode")
            }
        }
    }

    private fun render(target: RenderTarget, canvas: Canvas) {
        val renderer = ImageRendererImpl(imageBitmapCache = cache, cropGeometry = DefaultImageCropGeometry())
        renderer.render(canvas, imageElement, RenderMediaContext(target = target, dpi = dpi, bodies = TestBodies.store))
    }

    /** `drawRect(RectF, Paint)` 의 FILL Paint 색과 `drawBitmap` 비트맵 폭을 기록하는 relaxed Canvas. */
    private fun fillRecordingCanvas(fills: MutableList<Int>, widths: MutableList<Int> = mutableListOf()): Canvas {
        val canvas = mockk<Canvas>(relaxed = true)
        every { canvas.drawRect(any<RectF>(), any()) } answers {
            val paint = secondArg<Paint>()
            if (paint.style == Paint.Style.FILL) fills += paint.color
        }
        every { canvas.drawBitmap(any<Bitmap>(), any<Rect>(), any<RectF>(), any()) } answers {
            widths += firstArg<Bitmap>().width
        }
        return canvas
    }

    private val imageElement: ImageElement = testImage(
        id = ElementId("image-oom"),
        bounds = RectEMU(left = Emu(0L), top = Emu(0L), right = Emu(914_400L), bottom = Emu(914_400L)),
        zOrder = 0,
        media = testMedia("media/img-render-oom.png"),
        mimeType = "image/png",
        lod = ImageLod.Encoded(MediaBytes(byteArrayOf(LOD_MARK.toByte(), 9, 9)), widthPx = 512, heightPx = 512),
    )

    private companion object {
        /** `ImageRendererImpl.PLACEHOLDER_FILL_COLOR_HEX` `#F0F0F0` 의 독립 리터럴. */
        const val PLACEHOLDER_FILL = 0xFFF0F0F0.toInt()

        /** LOD 바이트의 첫 바이트 — 원본 바이트(`testMedia` 기본 `1, 2, 3, 4`)와 가른다. */
        const val LOD_MARK = 9
    }
}
