package com.starpiece.typen.core.rendering.image.rendering

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.RectF
import com.google.common.truth.Truth.assertThat
import com.google.common.truth.Truth.assertWithMessage
import com.starpiece.typen.document.Emu
import com.starpiece.typen.document.ImageLod
import com.starpiece.typen.document.MediaBody
import com.starpiece.typen.document.model.domain.body.MemoryBodyStore
import com.starpiece.typen.document.ElementId
import com.starpiece.typen.document.model.ImageElement
import com.starpiece.typen.document.MediaBytes
import com.starpiece.typen.document.RectEMU
import com.starpiece.typen.core.rendering.RenderMediaContext
import com.starpiece.typen.core.rendering.RenderTarget
import com.starpiece.typen.core.rendering.image.cache.ImageBitmapCache
import com.starpiece.typen.core.testing.BaseTest
import com.starpiece.typen.document.model.domain.testing.testImage
import com.starpiece.typen.document.model.domain.testing.TestMedia
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.test.StandardTestDispatcher
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.ByteArrayOutputStream
import com.starpiece.typen.document.BodyKeyInterner
import com.starpiece.typen.document.layout.domain.crop.DefaultImageCropGeometry

/**
 * 화면 매체의 원본 이미지는 그리기 자리에서 디코드하지 않는다 — [ImageRendererImpl] 은 원본 비트맵이 준비되기 전이면 LOD 를
 * 그리고 디코드를 작업자에 맡기며, 작업자가 끝낸 뒤의 그리기는 원본을 그린다. 손상 원본은 한 번 디코드한 뒤 대체 표시로
 * 고정된다. PDF 는 같은 캐시로도 그 자리에서 원본을 디코드해 그린다.
 *
 * 실 캐시 · 실 디코드(NATIVE 그래픽)를 쓰고, 작업자 디스패처만 [StandardTestDispatcher] 로 넣어 디코드 시점을 정한다. 그려진
 * 비트맵은 `drawBitmap` 을 기록하는 Canvas 로 본다 — 4000 × 3000 원본의 화면 비트맵은 폭 2048, LOD 는 폭 512 다.
 */
@RunWith(RobolectricTestRunner::class)
@Config(manifest = Config.NONE)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class ImageRendererImplScreenOriginalTest : BaseTest() {

    private val dpi = 160f
    private val dispatcher = StandardTestDispatcher()
    private val cache = ImageBitmapCache(dispatcher)
    private val renderer = ImageRendererImpl(imageBitmapCache = cache, cropGeometry = DefaultImageCropGeometry())

    /**
     * 앞 세션 해제 테스트의 다음 세션 표지 — 캐시는 지금 세션 표지를 약한 참조로 쥐어 수거된 표지를 "지금 세션 없음"(해제가
     * 전부 비운다)으로 읽으므로 테스트 인스턴스가 붙든다.
     */
    private val nextSession = MemoryBodyStore()

    private fun runWorker() = dispatcher.scheduler.advanceUntilIdle()

    private fun screenDecodes(): Any? = cache.getCacheStatistics()["screenDecodes"]

    @Test
    fun `화면은 원본 비트맵이 준비되기 전에 그리기 자리에서 디코드하지 않고 LOD 를 그린다`() {
        val (element, bodies) = imageWithOriginal("pending", ORIGINAL)

        val first = drawnWidths(RenderTarget.Screen, element, bodies)

        assertWithMessage("준비 전 그림의 비트맵 폭").that(first).containsExactly(512)
        assertThat(screenDecodes()).isEqualTo(0)

        runWorker()
        val second = drawnWidths(RenderTarget.Screen, element, bodies)

        assertWithMessage("작업자가 끝난 뒤 그림의 비트맵 폭").that(second).containsExactly(2048)
        assertThat(screenDecodes()).isEqualTo(1)
    }

    @Test
    fun `대조 - PDF 는 같은 캐시로도 그 자리에서 원본을 디코드해 그린다`() {
        val (element, bodies) = imageWithOriginal("pdf", ORIGINAL)

        val widths = drawnWidths(RenderTarget.Pdf, element, bodies)

        assertThat(widths).containsExactly(2048)
        assertThat(screenDecodes()).isEqualTo(0)
    }

    @Test
    fun `대조 - 원본이 메모리에 없으면 화면은 LOD 를 그리고 디코드를 요청하지 않는다`() {
        val media = TestMedia(BodyKeyInterner.create().media("media/img-absent.png"), ORIGINAL)
        val element = image(media)

        val widths = drawnWidths(RenderTarget.Screen, element, MemoryBodyStore())
        runWorker()

        assertThat(widths).containsExactly(512)
        assertThat(screenDecodes()).isEqualTo(0)
    }

    @Test
    fun `손상 원본은 한 번 디코드한 뒤 대체 표시로 고정되고 다시 디코드하지 않는다`() {
        val (element, bodies) = imageWithOriginal("broken", MediaBody(MediaBytes(byteArrayOf(1, 2, 3, 4))))

        drawnWidths(RenderTarget.Screen, element, bodies)
        runWorker()
        val fills = mutableListOf<Int>()
        val widths = drawnWidths(RenderTarget.Screen, element, bodies, fills)
        drawnWidths(RenderTarget.Screen, element, bodies)
        runWorker()

        assertWithMessage("손상 확정 뒤 그린 비트맵").that(widths).isEmpty()
        assertWithMessage("대체 표시 채움 색").that(fills).contains(PLACEHOLDER_FILL)
        assertThat(screenDecodes()).isEqualTo(1)
    }

    @Test
    fun `대조 - 정상 원본은 한 번 디코드한 뒤 hit 로 원본을 그린다`() {
        val (element, bodies) = imageWithOriginal("normal", ORIGINAL)

        drawnWidths(RenderTarget.Screen, element, bodies)
        runWorker()
        drawnWidths(RenderTarget.Screen, element, bodies)
        val widths = drawnWidths(RenderTarget.Screen, element, bodies)
        runWorker()

        assertThat(widths).containsExactly(2048)
        assertThat(screenDecodes()).isEqualTo(1)
    }

    @Test
    fun `화면 요청은 문맥의 원본 조회를 세션으로 실어 그 세션의 해제가 요청을 버린다`() {
        val (element, bodies) = imageWithOriginal("session", ORIGINAL)
        cache.begin(bodies)
        drawnWidths(RenderTarget.Screen, element, bodies)
        cache.begin(nextSession)

        cache.release(bodies)
        runWorker()

        assertThat(screenDecodes()).isEqualTo(0)
    }

    @Test
    fun `대조 - 관계없는 세션의 해제는 화면 요청을 버리지 않는다`() {
        val (element, bodies) = imageWithOriginal("other-session", ORIGINAL)
        cache.begin(bodies)
        drawnWidths(RenderTarget.Screen, element, bodies)
        cache.begin(nextSession)

        cache.release(MemoryBodyStore())
        runWorker()

        assertThat(screenDecodes()).isEqualTo(1)
    }

    private fun imageWithOriginal(name: String, original: MediaBody): Pair<ImageElement, MemoryBodyStore> {
        val media = TestMedia(BodyKeyInterner.create().media("media/img-screen-$name.png"), original)
        val bodies = MemoryBodyStore().apply { pin(media.key, media.body) }
        return image(media) to bodies
    }

    private fun image(media: TestMedia): ImageElement = testImage(
        id = ElementId("image-${media.key.raw}"),
        bounds = RectEMU(left = Emu(0L), top = Emu(0L), right = Emu(914_400L), bottom = Emu(685_800L)),
        zOrder = 0,
        media = media,
        mimeType = "image/png",
        lod = LOD,
    )

    /** [target] 매체로 한 번 그리고 `drawBitmap` 된 비트맵 폭을 돌려준다. [fills] 에 FILL 사각형 색을 모은다. */
    private fun drawnWidths(
        target: RenderTarget,
        element: ImageElement,
        bodies: MemoryBodyStore,
        fills: MutableList<Int> = mutableListOf(),
    ): List<Int> {
        val widths = mutableListOf<Int>()
        val canvas = mockk<Canvas>(relaxed = true)
        every { canvas.drawBitmap(any<Bitmap>(), any<Rect>(), any<RectF>(), any()) } answers {
            widths += firstArg<Bitmap>().width
        }
        every { canvas.drawBitmap(any<Bitmap>(), isNull<Rect>(), any<RectF>(), any()) } answers {
            widths += firstArg<Bitmap>().width
        }
        every { canvas.drawRect(any<RectF>(), any()) } answers {
            val paint = secondArg<Paint>()
            if (paint.style == Paint.Style.FILL) fills += paint.color
        }
        renderer.render(canvas, element, RenderMediaContext(target = target, dpi = dpi, bodies = bodies))
        return widths
    }

    private companion object {
        /** `ImageRendererImpl.PLACEHOLDER_FILL_COLOR_HEX` `#F0F0F0` 의 독립 리터럴. */
        val PLACEHOLDER_FILL = Color.rgb(0xF0, 0xF0, 0xF0)

        val ORIGINAL = MediaBody(MediaBytes(png(4000, 3000)))

        /** 512 × 384 LOD — 디코드는 형식을 묻지 않으므로 PNG 바이트로 둔다. */
        val LOD = ImageLod.Encoded(MediaBytes(png(512, 384)), widthPx = 512, heightPx = 384)

        fun png(width: Int, height: Int): ByteArray {
            val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
            bitmap.eraseColor(Color.BLUE)
            val out = ByteArrayOutputStream()
            bitmap.compress(Bitmap.CompressFormat.PNG, 100, out)
            bitmap.recycle()
            return out.toByteArray()
        }
    }
}
