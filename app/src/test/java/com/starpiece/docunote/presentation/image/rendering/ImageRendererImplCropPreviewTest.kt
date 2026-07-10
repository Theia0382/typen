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
import com.starpiece.docunote.presentation.image.cache.ImageBitmapCache
import com.starpiece.docunote.presentation.rendering.ColorSpaceHint
import com.starpiece.docunote.presentation.rendering.RenderMediaContext
import com.starpiece.docunote.presentation.rendering.RenderTarget
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/**
 * [ImageRendererImpl.renderCropPreview] 편집-중 프리뷰 단위 테스트 (AC1/AC2 프리뷰).
 *
 * committed [ImageRendererImpl.render] 는 잘린 부분영역(crop window)만 그리지만, crop 편집 중에는
 * 전체 소스(full-source frame F)를 보여주며 crop 창을 조정해야 하므로 divergent 한 프리뷰를 그린다.
 *
 * 테스트 범위:
 * - **재-crop element**(알려진 committed bounds + crop)의 full bitmap 이 **리터럴 F rect** (src==null)
 *   에 그려짐 — committed crop clip 미사용(full source).
 * - **dim overlay** 영역이 **F ∖ cropRect** (4 band 리터럴).
 * - crop 창 outline 이 crop window 리터럴 rect.
 * - **transform(회전) 정합**: 회전 element 도 drawBitmap dst == 동일 F 리터럴 + canvas.rotate 호출
 *   (withElementTransform 블록 공간).
 *
 * # oracle 원칙 (실 렌더 측정 + 독립 리터럴)
 * - production [ImageRendererImpl.renderCropPreview] 를 **실제 호출**(mock renderer 아님).
 * - 기대 F rect / dim band / crop 창은 테스트가 committed bounds·crop 으로 **직접 손계산**한 독립
 *   리터럴 (production `uncrop` / band 산식 재유도 replica 금지).
 *
 * # 픽스처 손계산 (dpi 160, 914,400 EMU = 1 inch = 160 px)
 * - crop = (0.25, 0.25, 0.75, 0.75) → cw = ch = 0.5.
 * - committed bounds = RectEMU(228600, 228600, 685800, 685800) → 0.25..0.75 inch → pixel (40,40,120,120).
 * - uncrop: fullW = 457200 / 0.5 = 914400, fullLeft = 228600 - 0.25*914400 = 0 → F = (0,0,914400,914400)
 *   → pixel RectF(0,0,160,160).
 * - dim band (F ∖ cropRect): top(0,0,160,40) / bottom(0,120,160,160) / left(0,40,40,120) / right(120,40,160,120).
 */
@RunWith(RobolectricTestRunner::class)
class ImageRendererImplCropPreviewTest : BaseTest() {

    private val bitmapWidth = 100
    private val bitmapHeight = 80

    /** committed crop (재-crop 진입) — cw = ch = 0.5. */
    private val crop = ImageCrop(left = 0.25f, top = 0.25f, right = 0.75f, bottom = 0.75f)

    /** committed bounds (= 현 crop window). 0.25..0.75 inch @ 160dpi → pixel (40,40,120,120). */
    private val bounds = RectEMU(left = 228_600L, top = 228_600L, right = 685_800L, bottom = 685_800L)

    /** 독립 손계산 리터럴 — full-source frame F pixel. */
    private val expectedFramePixel = RectF(0f, 0f, 160f, 160f)

    /** 독립 손계산 리터럴 — crop window pixel. */
    private val expectedCropWindowPixel = RectF(40f, 40f, 120f, 120f)

    /** 독립 손계산 리터럴 — dim band 4개 (F ∖ cropRect). */
    private val expectedDimBands = setOf(
        RectF(0f, 0f, 160f, 40f),    // top
        RectF(0f, 120f, 160f, 160f), // bottom
        RectF(0f, 40f, 40f, 120f),   // left
        RectF(120f, 40f, 160f, 120f) // right
    )

    private fun previewElement(
        transform: ElementTransform = ElementTransform.IDENTITY
    ): ImageElement = ImageElement(
        id = ElementId("a"),
        bounds = bounds,
        zOrder = 0,
        referenceKey = "media/img-a.png",
        mimeType = "image/png",
        transform = transform,
        style = ImageStyle(border = null, crop = crop)
    )

    private fun mediaContext(dpi: Float) = RenderMediaContext(
        target = RenderTarget.Screen,
        dpi = dpi,
        dirtyRect = null,
        clipBounds = null,
        reservedColor = ColorSpaceHint.SRGB
    )

    private fun rendererWithBitmap(bitmap: Bitmap?, dpi: Float): ImageRendererImpl {
        val cache = mockk<ImageBitmapCache>()
        every { cache.get(any(), any()) } returns bitmap
        return ImageRendererImpl(imageBitmapCache = cache, dpi = dpi)
    }

    private fun bitmap() = Bitmap.createBitmap(bitmapWidth, bitmapHeight, Bitmap.Config.ARGB_8888)

    /** drawBitmap(src, dst) 값 복사 기록. */
    private fun recordBitmap(
        srcRects: MutableList<Rect?>,
        dstRects: MutableList<RectF>
    ): (Canvas) -> Unit = { canvas ->
        every { canvas.drawBitmap(any<Bitmap>(), any<Rect>(), any<RectF>(), any<Paint>()) } answers {
            srcRects += secondArg<Rect?>()?.let { Rect(it) }
            dstRects += RectF(thirdArg<RectF>())
        }
    }

    /** float 오버로드 drawRect(l,t,r,b, paint) 를 (rect, paint.color) 로 기록. */
    private fun recordFloatRects(sink: MutableList<Pair<RectF, Int>>): (Canvas) -> Unit = { canvas ->
        every {
            canvas.drawRect(any<Float>(), any<Float>(), any<Float>(), any<Float>(), any<Paint>())
        } answers {
            val r = RectF(firstArg<Float>(), secondArg<Float>(), thirdArg<Float>(), arg<Float>(3))
            sink += r to arg<Paint>(4).color
        }
    }

    // ─────────────────────────────────────────────────────────────────────────
    // ICP-1 — full bitmap 이 리터럴 F rect 에 src==null 로 그려진다 (full source, committed clip 미사용)
    // ─────────────────────────────────────────────────────────────────────────

    @Test
    fun `ICP-1 — 재-crop 프리뷰는 full bitmap 을 리터럴 F rect 에 src null 로 그린다`() {
        val renderer = rendererWithBitmap(bitmap(), dpi = 160f)
        val srcRects = mutableListOf<Rect?>()
        val dstRects = mutableListOf<RectF>()
        val canvas = mockk<Canvas>(relaxed = true)
        recordBitmap(srcRects, dstRects)(canvas)

        renderer.renderCropPreview(canvas, previewElement(), mediaContext(160f))

        assertThat(srcRects).hasSize(1)
        // full source — committed crop src Rect 미사용.
        assertThat(srcRects[0]).isNull()
        // 독립 리터럴 F pixel — production uncrop 재유도 금지.
        assertThat(dstRects).hasSize(1)
        assertThat(dstRects[0]).isEqualTo(expectedFramePixel)
    }

    // ─────────────────────────────────────────────────────────────────────────
    // ICP-2 — dim overlay 영역 == F ∖ cropRect (4 band 리터럴)
    // ─────────────────────────────────────────────────────────────────────────

    @Test
    fun `ICP-2 — dim overlay 는 F 안 crop 창 밖 4 band 를 덮는다`() {
        val renderer = rendererWithBitmap(bitmap(), dpi = 160f)
        val floatRects = mutableListOf<Pair<RectF, Int>>()
        val canvas = mockk<Canvas>(relaxed = true)
        recordFloatRects(floatRects)(canvas)

        renderer.renderCropPreview(canvas, previewElement(), mediaContext(160f))

        val dimBands = floatRects
            .filter { it.second == ImageRendererImpl.CROP_DIM_COLOR_ARGB }
            .map { it.first }
            .toSet()
        // 독립 리터럴 4 band == F ∖ cropRect.
        assertThat(dimBands).isEqualTo(expectedDimBands)
    }

    // ─────────────────────────────────────────────────────────────────────────
    // ICP-3 — crop 창 outline 이 crop window 리터럴 rect
    // ─────────────────────────────────────────────────────────────────────────

    @Test
    fun `ICP-3 — crop 창 outline 은 crop window 리터럴 rect 에 그려진다`() {
        val renderer = rendererWithBitmap(bitmap(), dpi = 160f)
        val floatRects = mutableListOf<Pair<RectF, Int>>()
        val canvas = mockk<Canvas>(relaxed = true)
        recordFloatRects(floatRects)(canvas)

        renderer.renderCropPreview(canvas, previewElement(), mediaContext(160f))

        val outlines = floatRects
            .filter { it.second == ImageRendererImpl.CROP_OUTLINE_COLOR_ARGB }
            .map { it.first }
        assertThat(outlines).hasSize(1)
        assertThat(outlines[0]).isEqualTo(expectedCropWindowPixel)
    }

    // ─────────────────────────────────────────────────────────────────────────
    // ICP-4 — transform(회전) 정합: drawBitmap dst == 동일 F 리터럴 + canvas.rotate 호출
    // ─────────────────────────────────────────────────────────────────────────

    @Test
    fun `ICP-4 — 회전 element 도 동일 F 리터럴에 그리고 withElementTransform 블록에서 rotate 한다`() {
        val renderer = rendererWithBitmap(bitmap(), dpi = 160f)
        val srcRects = mutableListOf<Rect?>()
        val dstRects = mutableListOf<RectF>()
        val canvas = mockk<Canvas>(relaxed = true)
        recordBitmap(srcRects, dstRects)(canvas)

        val transform = ElementTransform(rotation = 30f, scaleX = 1.2f, scaleY = 0.8f)
        renderer.renderCropPreview(canvas, previewElement(transform = transform), mediaContext(160f))

        // dst F 는 pixel 공간 리터럴 — transform 은 Canvas matrix 로 별도 적용되어 dst 는 불변.
        assertThat(dstRects).hasSize(1)
        assertThat(dstRects[0]).isEqualTo(expectedFramePixel)
        assertThat(srcRects[0]).isNull()
        // withElementTransform 블록 — 회전이 Canvas matrix 로 적용됨(공간 정합).
        verify(atLeast = 1) { canvas.rotate(30f, any(), any()) }
    }

    // ─────────────────────────────────────────────────────────────────────────
    // ICP-5 — bitmap null 프리뷰는 full source 를 그리지 않는다 (소스 부재)
    // ─────────────────────────────────────────────────────────────────────────

    @Test
    fun `ICP-5 — bitmap null 이면 full source drawBitmap 미발생`() {
        val renderer = rendererWithBitmap(bitmap = null, dpi = 160f)
        val srcRects = mutableListOf<Rect?>()
        val dstRects = mutableListOf<RectF>()
        val canvas = mockk<Canvas>(relaxed = true)
        recordBitmap(srcRects, dstRects)(canvas)

        renderer.renderCropPreview(canvas, previewElement(), mediaContext(160f))

        assertThat(dstRects).isEmpty()
        verify(exactly = 0) { canvas.drawBitmap(any<Bitmap>(), any<Rect>(), any<RectF>(), any<Paint>()) }
    }
}
