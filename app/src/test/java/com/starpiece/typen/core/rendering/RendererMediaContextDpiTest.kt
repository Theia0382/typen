package com.starpiece.typen.core.rendering

import android.graphics.Canvas
import android.graphics.Path
import android.graphics.RectF
import com.google.common.truth.Truth.assertThat
import com.starpiece.typen.document.RectEMU
import com.starpiece.typen.document.ElementId
import com.starpiece.typen.document.PenType
import com.starpiece.typen.document.StrokePoint
import com.starpiece.typen.document.model.domain.testing.TestBodies
import com.starpiece.typen.document.model.domain.testing.testImage
import com.starpiece.typen.document.model.domain.testing.testMedia
import com.starpiece.typen.document.model.domain.testing.testStroke
import com.starpiece.typen.core.rendering.handwriting.rendering.HandwritingRenderer
import com.starpiece.typen.core.rendering.image.cache.ImageBitmapCache
import com.starpiece.typen.core.rendering.image.cache.ScreenOriginal
import com.starpiece.typen.core.rendering.image.rendering.ImageRendererImpl
import com.starpiece.typen.core.rendering.shape.rendering.ShapeRendererImpl
import com.starpiece.typen.core.rendering.shape.rendering.ShapeRendererImplTestSupport
import com.starpiece.typen.core.rendering.testing.CropPreviewInputs
import com.starpiece.typen.core.testing.BaseTest
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import com.starpiece.typen.document.layout.domain.crop.DefaultImageCropGeometry
import com.starpiece.typen.document.Emu
import com.starpiece.typen.document.Px

/**
 * 도형 · 이미지 · 획 렌더러가 픽셀 환산에 **매체 문맥의 dpi**([RenderMediaContext.dpi])를 쓴다는 성질 — 한 프레임의
 * dpi 출처가 매체 문맥 하나다. 렌더러는 dpi 를 생성 인자로 받지 않으므로, 같은 인스턴스를 dpi 160 과 320 문맥으로
 * 차례로 그려 관측 좌표가 문맥을 따라 바뀌는지 본다.
 *
 * 오라클(손계산): 1 inch = 914,400 EMU — 914,400 EMU 는 dpi 160 에서 160 px, dpi 320 에서 320 px.
 *
 * - 도형: (0,0)-(914,400, 914,400) 사각형의 그려진 경로 우하단
 * - 이미지: 같은 bounds 의 선택 테두리 `drawRect` 우하단(핸들 렌더), 비트맵이 없을 때 그리는 placeholder 대각선
 *   `drawLine` 끝점(본체 렌더), crop 편집 프리뷰의 crop rect outline `drawRect` 우하단
 * - 획: (0,0) → (914,400, 914,400) PEN 획의 그려진 경로 우하단
 *
 * 경로 · Paint 는 렌더러가 재사용하므로 그리기 호출 시점에 bounds 를 읽는다.
 */
@RunWith(RobolectricTestRunner::class)
@Config(manifest = Config.NONE)
class RendererMediaContextDpiTest : BaseTest() {

    private val inch = 914_400L

    @Test
    fun `shape renderer converts with the media context dpi of each render`() {
        val renderer = ShapeRendererImpl()
        val shape = ShapeRendererImplTestSupport.rectShape(ElementId.generate(), 0L, 0L, inch, inch)

        val first = drawnPathBounds { canvas -> renderer.render(canvas, shape, mediaContext(160f)) }
        val second = drawnPathBounds { canvas -> renderer.render(canvas, shape, mediaContext(320f)) }

        assertThat(first.right).isWithin(1e-3f).of(160f)
        assertThat(first.bottom).isWithin(1e-3f).of(160f)
        assertThat(second.right).isWithin(1e-3f).of(320f)
        assertThat(second.bottom).isWithin(1e-3f).of(320f)
    }

    @Test
    fun `image renderer handles convert with the media context dpi of each render`() {
        val renderer = ImageRendererImpl(ImageBitmapCache(), cropGeometry = DefaultImageCropGeometry())
        val image = testImage(
            id = ElementId.generate(),
            bounds = RectEMU(Emu(0L), Emu(0L), Emu(inch), Emu(inch)),
            zOrder = 0,
            media = testMedia("dpi-probe.png"),
            mimeType = "image/png"
        )
        val chrome = ResolvedHandleChrome(
            handleRadiusPx = Px(8f),
            handleStrokeWidthPx = Px(2f),
            boundsBorderStrokeWidthPx = Px(1.5f),
            rotationHandleOffsetEmu = Emu(180_000L)
        )

        val first = mockk<Canvas>(relaxed = true)
        renderer.renderHandles(first, image, chrome, mediaContext(160f))
        val second = mockk<Canvas>(relaxed = true)
        renderer.renderHandles(second, image, chrome, mediaContext(320f))

        verify(exactly = 1) { first.drawRect(0f, 0f, 160f, 160f, any()) }
        verify(exactly = 1) { second.drawRect(0f, 0f, 320f, 320f, any()) }
    }

    @Test
    fun `image renderer body converts with the media context dpi of each render`() {
        val renderer = ImageRendererImpl(undecodableCache(), cropGeometry = DefaultImageCropGeometry())
        val image = probeImage()

        val first = mockk<Canvas>(relaxed = true)
        renderer.render(first, image, mediaContext(160f))
        val second = mockk<Canvas>(relaxed = true)
        renderer.render(second, image, mediaContext(320f))

        verify(exactly = 1) { first.drawLine(0f, 0f, 160f, 160f, any()) }
        verify(exactly = 1) { second.drawLine(0f, 0f, 320f, 320f, any()) }
    }

    @Test
    fun `image renderer crop preview converts with the media context dpi of each render`() {
        val renderer = ImageRendererImpl(undecodableCache(), cropGeometry = DefaultImageCropGeometry())
        val image = probeImage()
        val cropChrome = ResolvedCropChrome(outlineStrokeWidthPx = Px(1.5f), markLengthPx = Px(16f), edgeMarkLengthPx = Px(28f), markThicknessPx = Px(3f), markBackdropRadiusPx = Px(14f))

        val first = mockk<Canvas>(relaxed = true)
        renderer.renderCropPreview(first, image, mediaContext(160f), cropChrome, CropPreviewInputs.handleChrome(), CropPreviewInputs.dim(), null)
        val second = mockk<Canvas>(relaxed = true)
        renderer.renderCropPreview(second, image, mediaContext(320f), cropChrome, CropPreviewInputs.handleChrome(), CropPreviewInputs.dim(), null)

        verify(exactly = 1) { first.drawRect(0f, 0f, 160f, 160f, any()) }
        verify(exactly = 1) { second.drawRect(0f, 0f, 320f, 320f, any()) }
    }

    @Test
    fun `stroke renderer converts with the media context dpi of each render`() {
        val renderer = HandwritingRenderer()
        val stroke = testStroke(
            id = ElementId.generate(),
            bounds = RectEMU(Emu(0L), Emu(0L), Emu(inch), Emu(inch)),
            zOrder = 0,
            penType = PenType.PEN,
            color = 0xFF000000.toInt(),
            baseWidth = 1f,
            points = listOf(
                StrokePoint(x = Emu(0L), y = Emu(0L), pressure = 1.0f, timestamp = 0L),
                StrokePoint(x = Emu(inch), y = Emu(inch), pressure = 1.0f, timestamp = 1L)
            )
        )

        val first = drawnPathBounds { canvas -> renderer.render(canvas, stroke, mediaContext(160f)) }
        val second = drawnPathBounds { canvas -> renderer.render(canvas, stroke, mediaContext(320f)) }

        assertThat(first.right).isWithin(1e-3f).of(160f)
        assertThat(first.bottom).isWithin(1e-3f).of(160f)
        assertThat(second.right).isWithin(1e-3f).of(320f)
        assertThat(second.bottom).isWithin(1e-3f).of(320f)
    }

    /** 원본 비트맵을 내지 못하는 캐시 — 본체는 placeholder 로, crop 프리뷰는 비트맵 없이 그려진다. */
    private fun undecodableCache(): ImageBitmapCache = mockk<ImageBitmapCache>().also { cache ->
        every { cache.get(any(), any()) } returns null
        every { cache.screenOriginal(any(), any(), any()) } returns ScreenOriginal.Undecodable
    }

    /** (0,0)-(914,400, 914,400) EMU 이미지 — LOD 없음(디코딩 불가). */
    private fun probeImage() = testImage(
        id = ElementId.generate(),
        bounds = RectEMU(Emu(0L), Emu(0L), Emu(inch), Emu(inch)),
        zOrder = 0,
        media = testMedia("dpi-probe.png"),
        mimeType = "image/png"
    )

    private fun mediaContext(dpi: Float) =
        RenderMediaContext(target = RenderTarget.Screen, dpi = dpi, bodies = TestBodies.store)

    /** [draw] 가 처음 그린 경로의 bounds — 그리기 호출 시점에 읽는다(렌더러가 경로를 재사용). */
    private fun drawnPathBounds(draw: (Canvas) -> Unit): RectF {
        val bounds = mutableListOf<RectF>()
        val canvas = mockk<Canvas>(relaxed = true)
        every { canvas.drawPath(any<Path>(), any()) } answers {
            bounds += RectF().also { arg<Path>(0).computeBounds(it, true) }
        }
        draw(canvas)
        return bounds.first()
    }
}
