package com.starpiece.docunote.presentation.rendering

import android.graphics.Canvas
import android.graphics.Path
import android.graphics.RectF
import com.google.common.truth.Truth.assertThat
import com.starpiece.docunote.BaseTest
import com.starpiece.docunote.TestBodies
import com.starpiece.docunote.domain.document.model.ElementId
import com.starpiece.docunote.domain.handwriting.model.PenType
import com.starpiece.docunote.domain.handwriting.model.StrokePoint
import com.starpiece.docunote.domain.layout.model.RectEMU
import com.starpiece.docunote.presentation.handwriting.rendering.HandwritingRenderer
import com.starpiece.docunote.presentation.image.cache.ImageBitmapCache
import com.starpiece.docunote.presentation.image.rendering.ImageRendererImpl
import com.starpiece.docunote.presentation.shape.rendering.ShapeRendererImpl
import com.starpiece.docunote.presentation.shape.rendering.ShapeRendererImplTestSupport
import com.starpiece.docunote.testImage
import com.starpiece.docunote.testMedia
import com.starpiece.docunote.testStroke
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * 도형 · 이미지 · 획 렌더러가 픽셀 환산에 **매체 문맥의 dpi**([RenderMediaContext.dpi])를 쓴다는 성질 — 한 프레임의
 * dpi 출처가 매체 문맥 하나다. 렌더러는 dpi 를 생성 인자로 받지 않으므로, 같은 인스턴스를 dpi 160 과 320 문맥으로
 * 차례로 그려 관측 좌표가 문맥을 따라 바뀌는지 본다.
 *
 * 오라클(손계산): 1 inch = 914,400 EMU — 914,400 EMU 는 dpi 160 에서 160 px, dpi 320 에서 320 px.
 *
 * - 도형: (0,0)-(914,400, 914,400) 사각형의 그려진 경로 우하단
 * - 이미지: 같은 bounds 의 선택 테두리 `drawRect` 우하단(핸들 렌더)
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
        val renderer = ImageRendererImpl(ImageBitmapCache())
        val image = testImage(
            id = ElementId.generate(),
            bounds = RectEMU(0L, 0L, inch, inch),
            zOrder = 0,
            media = testMedia("dpi-probe.png"),
            mimeType = "image/png"
        )
        val chrome = ResolvedHandleChrome(
            handleRadiusPx = 8f,
            handleStrokeWidthPx = 2f,
            boundsBorderStrokeWidthPx = 1.5f,
            rotationHandleOffsetEmu = 180_000L
        )

        val first = mockk<Canvas>(relaxed = true)
        renderer.renderHandles(first, image, chrome, mediaContext(160f))
        val second = mockk<Canvas>(relaxed = true)
        renderer.renderHandles(second, image, chrome, mediaContext(320f))

        verify(exactly = 1) { first.drawRect(0f, 0f, 160f, 160f, any()) }
        verify(exactly = 1) { second.drawRect(0f, 0f, 320f, 320f, any()) }
    }

    @Test
    fun `stroke renderer converts with the media context dpi of each render`() {
        val renderer = HandwritingRenderer()
        val stroke = testStroke(
            id = ElementId.generate(),
            bounds = RectEMU(0L, 0L, inch, inch),
            zOrder = 0,
            penType = PenType.PEN,
            color = 0xFF000000.toInt(),
            baseWidth = 1f,
            points = listOf(
                StrokePoint(x = 0L, y = 0L, pressure = 1.0f, timestamp = 0L),
                StrokePoint(x = inch, y = inch, pressure = 1.0f, timestamp = 1L)
            )
        )

        val first = drawnPathBounds { canvas -> renderer.render(canvas, stroke, mediaContext(160f)) }
        val second = drawnPathBounds { canvas -> renderer.render(canvas, stroke, mediaContext(320f)) }

        assertThat(first.right).isWithin(1e-3f).of(160f)
        assertThat(first.bottom).isWithin(1e-3f).of(160f)
        assertThat(second.right).isWithin(1e-3f).of(320f)
        assertThat(second.bottom).isWithin(1e-3f).of(320f)
    }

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
