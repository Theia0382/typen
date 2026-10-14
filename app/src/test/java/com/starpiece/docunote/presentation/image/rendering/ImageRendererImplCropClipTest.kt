package com.starpiece.docunote.presentation.image.rendering

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.RectF
import com.google.common.truth.Truth.assertThat
import com.starpiece.docunote.BaseTest
import com.starpiece.docunote.domain.document.model.ElementId
import com.starpiece.docunote.domain.document.model.ImageElement
import com.starpiece.docunote.domain.image.model.ImageCrop
import com.starpiece.docunote.domain.image.model.ImageStyle
import com.starpiece.docunote.domain.layout.model.ElementTransform
import com.starpiece.docunote.domain.layout.model.RectEMU
import com.starpiece.docunote.domain.shape.model.LineStyle
import com.starpiece.docunote.presentation.image.cache.ImageBitmapCache
import com.starpiece.docunote.presentation.image.cache.ScreenOriginal
import com.starpiece.docunote.presentation.rendering.ColorSpaceHint
import com.starpiece.docunote.presentation.rendering.RenderMediaContext
import com.starpiece.docunote.presentation.rendering.RenderTarget
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import com.starpiece.docunote.testMedia
import com.starpiece.docunote.testImage
import com.starpiece.docunote.TestBodies

/**
 * [ImageRendererImpl] crop 단일 clip (`drawBitmap` src [Rect]) 단위 테스트 (AC2).
 *
 * 테스트 범위:
 * - crop == null → src == null fast path (무-crop 무회귀)
 * - crop != null → 소스 픽셀 src [Rect] (정규화 분율 × 비트맵 dims, round + clamp)
 * - **3 committed 경로(Editor / PDF / Thumbnail) 시각 동등**: DPI 만 다른 3 인스턴스가
 *   crop == 소스-bitmap-local 분율이므로 **DPI 무관 동일 src Rect** 산출
 * - **직교 합성**: crop ⊥ border (src = crop window, border dst = full bounds),
 *   crop ⊥ transform (회전/스케일 무관 동일 src Rect), crop + bitmap == null (drawBitmap 미발생)
 *
 * # oracle 원칙 (Compose oracle — 실 렌더 측정 + 독립 리터럴)
 * - production [ImageRendererImpl.render] 를 **실제 호출**(mock renderer 아님).
 * - 기대 src Rect 는 테스트가 crop 분율 × bitmap dims 로 **직접 손계산**한 독립 리터럴
 *   (production `cropToSrcRect` 재유도 replica 금지).
 * - crop clip 삽입 전(src == null)에는 crop 케이스 단언이 RED — 삽입 후 GREEN.
 *
 * Canvas 는 MockK record 로 관측한다 — src Rect 는 값 복사로 snapshot 한다.
 */
@RunWith(RobolectricTestRunner::class)
class ImageRendererImplCropClipTest : BaseTest() {

    /** 소스 비트맵 픽셀 폭/높이 — src Rect 손계산의 독립 기준. */
    private val bitmapWidth = 100
    private val bitmapHeight = 80

    /**
     * 테스트 crop 분율 (0.1, 0.2, 0.6, 0.9).
     *
     * 독립 리터럴 src Rect (round(분율 × dims)):
     * left = round(0.1 × 100) = 10, top = round(0.2 × 80) = 16,
     * right = round(0.6 × 100) = 60, bottom = round(0.9 × 80) = 72.
     */
    private val crop = ImageCrop(left = 0.1f, top = 0.2f, right = 0.6f, bottom = 0.9f)
    private val expectedSrcRect = Rect(10, 16, 60, 72)

    private fun imageElement(
        id: String = "a",
        crop: ImageCrop? = null,
        border: LineStyle? = null,
        transform: ElementTransform = ElementTransform.IDENTITY
    ): ImageElement = testImage(
        id = ElementId(id),
        // bounds 1 inch (914,400 EMU) — @ 160dpi => full dst RectF(0, 0, 160, 160).
        bounds = RectEMU(left = 0L, top = 0L, right = 914_400L, bottom = 914_400L),
        zOrder = 0,
        media = testMedia("media/img-$id.png"),
        mimeType = "image/png",
        transform = transform,
        style = ImageStyle(border = border, crop = crop)
    )

    private fun mediaContext(dpi: Float) = RenderMediaContext(
        target = RenderTarget.Screen,
        dpi = dpi,
        dirtyRect = null,
        reservedColor = ColorSpaceHint.SRGB,
        bodies = TestBodies.store
    )

    /**
     * `drawBitmap` src Rect 와 `drawRect`(border) RectF 를 호출 시점 값 복사로 기록한다.
     * src == null 도 그대로 보존(fast path 관측).
     */
    private fun recordingCanvas(
        srcRects: MutableList<Rect?>,
        borderRects: MutableList<RectF> = mutableListOf()
    ): Canvas {
        val canvas = mockk<Canvas>(relaxed = true)
        every { canvas.drawBitmap(any<Bitmap>(), any<Rect>(), any<RectF>(), any<Paint>()) } answers {
            val src = secondArg<Rect?>()
            srcRects += src?.let { Rect(it) }
        }
        every { canvas.drawRect(any<RectF>(), any<Paint>()) } answers {
            borderRects += RectF(firstArg<RectF>())
        }
        return canvas
    }

    private fun rendererWithBitmap(bitmap: Bitmap?, dpi: Float): ImageRendererImpl {
        val cache = mockk<ImageBitmapCache>()
        every { cache.get(any(), any()) } returns bitmap
        every { cache.screenOriginal(any(), any(), any()) } returns (bitmap?.let { ScreenOriginal.Ready(it) } ?: ScreenOriginal.Undecodable)
        return ImageRendererImpl(imageBitmapCache = cache, dpi = dpi)
    }

    private fun bitmap() = Bitmap.createBitmap(bitmapWidth, bitmapHeight, Bitmap.Config.ARGB_8888)

    // ─────────────────────────────────────────────────────────────────────────
    // crop == null → src == null (fast path, 무-crop 무회귀)
    // ─────────────────────────────────────────────────────────────────────────

    @Test
    fun `ICC-1 — crop null 이미지는 drawBitmap src 가 null 이다`() {
        val bitmap = bitmap()
        val renderer = rendererWithBitmap(bitmap, dpi = 160f)
        val srcRects = mutableListOf<Rect?>()
        val canvas = recordingCanvas(srcRects)

        renderer.render(canvas, imageElement(crop = null), mediaContext(160f))

        assertThat(srcRects).hasSize(1)
        assertThat(srcRects[0]).isNull()
        verify(exactly = 1) { canvas.drawBitmap(any<Bitmap>(), isNull<Rect>(), any<RectF>(), any<Paint>()) }
    }

    // ─────────────────────────────────────────────────────────────────────────
    // crop != null → 소스 픽셀 src Rect (독립 리터럴)
    // ─────────────────────────────────────────────────────────────────────────

    @Test
    fun `ICC-2 — crop 이미지는 drawBitmap src 가 분율 사상 픽셀 Rect 이다`() {
        val bitmap = bitmap()
        val renderer = rendererWithBitmap(bitmap, dpi = 160f)
        val srcRects = mutableListOf<Rect?>()
        val canvas = recordingCanvas(srcRects)

        renderer.render(canvas, imageElement(crop = crop), mediaContext(160f))

        assertThat(srcRects).hasSize(1)
        // 독립 리터럴 — production cropToSrcRect 재유도 금지.
        assertThat(srcRects[0]).isEqualTo(expectedSrcRect)
    }

    // ─────────────────────────────────────────────────────────────────────────
    // AC2 — 3 committed 경로 시각 동등 (Editor / PDF / Thumbnail, DPI 무관 동일 src Rect)
    // ─────────────────────────────────────────────────────────────────────────

    @Test
    fun `ICC-3 — 3 committed 경로가 crop 에 대해 동일 src Rect 를 산출한다`() {
        // Editor(160) / Thumbnail(96) / PDF(300) 대표 DPI — crop 은 소스-bitmap-local 분율이라
        // DPI 무관. 3 별도 인스턴스가 동일 클래스 코드(:285)를 실행하므로 동일 결과.
        val dpis = listOf(160f, 96f, 300f)
        val observed = dpis.map { dpi ->
            val srcRects = mutableListOf<Rect?>()
            val canvas = recordingCanvas(srcRects)
            rendererWithBitmap(bitmap(), dpi = dpi)
                .render(canvas, imageElement(crop = crop), mediaContext(dpi))
            assertThat(srcRects).hasSize(1)
            srcRects[0]
        }

        // 3 경로 모두 동일 독립 리터럴 src Rect.
        observed.forEach { assertThat(it).isEqualTo(expectedSrcRect) }
        assertThat(observed.toSet()).hasSize(1)
    }

    // ─────────────────────────────────────────────────────────────────────────
    // 직교 합성 — crop ⊥ border
    // ─────────────────────────────────────────────────────────────────────────

    @Test
    fun `ICC-4 — crop 와 border 동시 element 는 src=crop window 이고 border dst=full bounds 이다`() {
        val bitmap = bitmap()
        val renderer = rendererWithBitmap(bitmap, dpi = 160f)
        val srcRects = mutableListOf<Rect?>()
        val borderRects = mutableListOf<RectF>()
        val canvas = recordingCanvas(srcRects, borderRects)

        val border = LineStyle(color = 0xFF0000FF.toInt(), width = 1f)
        renderer.render(canvas, imageElement(crop = crop, border = border), mediaContext(160f))

        // crop src = crop window (소스 부분영역, 독립 리터럴).
        assertThat(srcRects).hasSize(1)
        assertThat(srcRects[0]).isEqualTo(expectedSrcRect)

        // border dst = full bounds (crop window 아님) — 1 inch @ 160dpi => RectF(0,0,160,160).
        // crop(src)⊥border(dst) 직교 확인.
        assertThat(borderRects).hasSize(1)
        assertThat(borderRects[0]).isEqualTo(RectF(0f, 0f, 160f, 160f))
    }

    // ─────────────────────────────────────────────────────────────────────────
    // 직교 합성 — crop ⊥ transform (회전/스케일 무관 동일 src Rect)
    // ─────────────────────────────────────────────────────────────────────────

    @Test
    fun `ICC-5 — crop 는 transform(회전 스케일)과 무관하게 동일 src Rect 를 산출한다`() {
        val bitmap = bitmap()
        val renderer = rendererWithBitmap(bitmap, dpi = 160f)
        val srcRects = mutableListOf<Rect?>()
        val canvas = recordingCanvas(srcRects)

        val transform = ElementTransform(rotation = 30f, scaleX = 1.5f, scaleY = 0.8f)
        renderer.render(canvas, imageElement(crop = crop, transform = transform), mediaContext(160f))

        // src Rect 는 crop × bitmap dims 만의 함수 — transform 과 직교(동일 리터럴).
        assertThat(srcRects).hasSize(1)
        assertThat(srcRects[0]).isEqualTo(expectedSrcRect)
    }

    // ─────────────────────────────────────────────────────────────────────────
    // 직교 합성 — crop + bitmap == null → drawBitmap 미발생 (placeholder, IRB-3 미러)
    // ─────────────────────────────────────────────────────────────────────────

    @Test
    fun `ICC-6 — crop 가 설정되어 있어도 bitmap null placeholder 경로에서는 drawBitmap 미발생`() {
        val renderer = rendererWithBitmap(bitmap = null, dpi = 160f)
        val srcRects = mutableListOf<Rect?>()
        val canvas = recordingCanvas(srcRects)

        renderer.render(canvas, imageElement(crop = crop), mediaContext(160f))

        // 소스 부재 — crop clip 미적용, drawBitmap 자체가 발생하지 않는다.
        assertThat(srcRects).isEmpty()
        verify(exactly = 0) { canvas.drawBitmap(any<Bitmap>(), any<Rect>(), any<RectF>(), any<Paint>()) }
    }

    // ─────────────────────────────────────────────────────────────────────────
    // malformed / degenerate crop 분율 → clamp + 최소 1px (R7 / D7=C 렌더 최후방어)
    // ─────────────────────────────────────────────────────────────────────────

    /** 단일 crop 케이스를 render 하고 관측된 src Rect 1개를 반환한다 (예외 없음). */
    private fun renderSrcRect(cropValue: ImageCrop): Rect? {
        val srcRects = mutableListOf<Rect?>()
        val canvas = recordingCanvas(srcRects)
        rendererWithBitmap(bitmap(), dpi = 160f)
            .render(canvas, imageElement(crop = cropValue), mediaContext(160f))
        assertThat(srcRects).hasSize(1)
        return srcRects[0]
    }

    @Test
    fun `ICC-7 — degenerate(left==right) crop 은 최소 1px src Rect 로 흡수된다`() {
        // left=right=0.5 → left=round(0.5×100)=50, right=coerceIn(51,100)=51 (최소 1px).
        val src = renderSrcRect(ImageCrop(left = 0.5f, top = 0.2f, right = 0.5f, bottom = 0.9f))
        assertThat(src).isEqualTo(Rect(50, 16, 51, 72))
    }

    @Test
    fun `ICC-8 — inverted(left greater than right) crop 도 유효 Rect(right greater than left)로 흡수`() {
        // left=0.9→90, right=0.1→10→coerceIn(left+1=91,100)=91. right>left 보장.
        val src = renderSrcRect(ImageCrop(left = 0.9f, top = 0.2f, right = 0.1f, bottom = 0.9f))
        assertThat(src).isEqualTo(Rect(90, 16, 91, 72))
    }

    @Test
    fun `ICC-9 — 범위 밖 crop(음수 또는 1 초과)은 소스 픽셀 범위로 clamp 된다`() {
        // left=-0.2→-20→coerceIn(0,99)=0, right=1.5→150→coerceIn(1,100)=100.
        val src = renderSrcRect(ImageCrop(left = -0.2f, top = 0.2f, right = 1.5f, bottom = 0.9f))
        assertThat(src).isEqualTo(Rect(0, 16, 100, 72))
    }

    @Test
    fun `ICC-10 — 반올림 정책은 round(half-up) (floor 와 구별)`() {
        // left=0.125(정확 표현) × 100 = 12.5 → roundToInt()=13 (half-up). floor 이면 12 → RED.
        // right=0.6→60, top=0.2→16, bottom=0.9→72 는 정수-정확.
        val src = renderSrcRect(ImageCrop(left = 0.125f, top = 0.2f, right = 0.6f, bottom = 0.9f))
        assertThat(src).isEqualTo(Rect(13, 16, 60, 72))
    }
}
