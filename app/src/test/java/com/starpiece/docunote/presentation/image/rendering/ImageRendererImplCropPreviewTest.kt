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
import com.starpiece.docunote.presentation.image.cache.ScreenOriginal
import com.starpiece.docunote.presentation.rendering.ColorSpaceHint
import com.starpiece.docunote.presentation.rendering.RenderMediaContext
import com.starpiece.docunote.presentation.rendering.RenderTarget
import com.starpiece.docunote.presentation.rendering.ResolvedCropChrome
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

    /** 구 하드코딩 상수(CROP_OUTLINE_STROKE_WIDTH_PX=1.5 / CROP_HANDLE_MARK_LENGTH_PX=16 /
     * CROP_HANDLE_MARK_THICKNESS_PX=3)와 동값인 chrome — 이 값 자체가 검증 대상이 아닌 leg 는
     * 규격 수치가 화면 dp 전환 전과 동일하게 유지됨을 확인한다(G10 의 인접 안전 대조). */
    private val legacyCropChrome = ResolvedCropChrome(outlineStrokeWidthPx = 1.5f, markLengthPx = 16f, markThicknessPx = 3f)

    /** 독립 손계산 리터럴 — dim band 4개 (F ∖ cropRect). */
    private val expectedDimBands = setOf(
        RectF(0f, 0f, 160f, 40f),    // top
        RectF(0f, 120f, 160f, 160f), // bottom
        RectF(0f, 40f, 40f, 120f),   // left
        RectF(120f, 40f, 160f, 120f) // right
    )

    private fun previewElement(
        transform: ElementTransform = ElementTransform.IDENTITY
    ): ImageElement = testImage(
        id = ElementId("a"),
        bounds = bounds,
        zOrder = 0,
        media = testMedia("media/img-a.png"),
        mimeType = "image/png",
        transform = transform,
        style = ImageStyle(border = null, crop = crop)
    )

    private fun mediaContext(dpi: Float) = RenderMediaContext(
        target = RenderTarget.Screen,
        dpi = dpi,
        dirtyRect = null,
        reservedColor = ColorSpaceHint.SRGB,
        bodies = TestBodies.store
    )

    private fun rendererWithBitmap(bitmap: Bitmap?, dpi: Float): ImageRendererImpl {
        val cache = mockk<ImageBitmapCache>()
        every { cache.get(any(), any()) } returns bitmap
        every { cache.screenOriginal(any(), any(), any()) } returns (bitmap?.let { ScreenOriginal.Ready(it) } ?: ScreenOriginal.Undecodable)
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

    /**
     * [recordFloatRects] 와 같되 Paint 의 `strokeWidth` 까지 기록한다 — 두께는 그리기 인자가 아니라
     * Paint 필드 대입이라 rect·색만 보는 leg 은 두께 퇴화를 통과시킨다(G10 보완 leg 전용).
     */
    private fun recordFloatRectsWithStroke(
        sink: MutableList<Triple<RectF, Int, Float>>
    ): (Canvas) -> Unit = { canvas ->
        every {
            canvas.drawRect(any<Float>(), any<Float>(), any<Float>(), any<Float>(), any<Paint>())
        } answers {
            val r = RectF(firstArg<Float>(), secondArg<Float>(), thirdArg<Float>(), arg<Float>(3))
            val paint = arg<Paint>(4)
            sink += Triple(r, paint.color, paint.strokeWidth)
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

        renderer.renderCropPreview(canvas, previewElement(), mediaContext(160f), legacyCropChrome)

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

        renderer.renderCropPreview(canvas, previewElement(), mediaContext(160f), legacyCropChrome)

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

        renderer.renderCropPreview(canvas, previewElement(), mediaContext(160f), legacyCropChrome)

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
        renderer.renderCropPreview(canvas, previewElement(transform = transform), mediaContext(160f), legacyCropChrome)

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

        renderer.renderCropPreview(canvas, previewElement(), mediaContext(160f), legacyCropChrome)

        assertThat(dstRects).isEmpty()
        verify(exactly = 0) { canvas.drawBitmap(any<Bitmap>(), any<Rect>(), any<RectF>(), any<Paint>()) }
    }

    // ─────────────────────────────────────────────────────────────────────────
    // ICP-6 — crop 조정 핸들 마커 (8핸들: 코너 4 = 안쪽 L 2 rect / 변 중앙 4 = 단일 bar)
    // ─────────────────────────────────────────────────────────────────────────

    /**
     * crop window pixel (40,40,120,120) 기준 crop 핸들 마커 12 rect 독립 손계산.
     *
     * half = CROP_HANDLE_MARK_THICKNESS_PX/2 = 1.5, len = CROP_HANDLE_MARK_LENGTH_PX = 16.
     * 코너: 안쪽으로 뻗는 L (수평 + 수직 rect 2개), 변 중앙: 해당 변 정렬 단일 bar.
     * (production drawCropHandles 산식 재유도 replica 금지 — 좌표는 직접 손계산 리터럴.)
     */
    private val expectedCropHandleMarks = setOf(
        // TOP_LEFT (40,40) — L: 오른쪽·아래로.
        RectF(40f, 38.5f, 56f, 41.5f), RectF(38.5f, 40f, 41.5f, 56f),
        // TOP_RIGHT (120,40) — L: 왼쪽·아래로.
        RectF(104f, 38.5f, 120f, 41.5f), RectF(118.5f, 40f, 121.5f, 56f),
        // BOTTOM_LEFT (40,120) — L: 오른쪽·위로.
        RectF(40f, 118.5f, 56f, 121.5f), RectF(38.5f, 104f, 41.5f, 120f),
        // BOTTOM_RIGHT (120,120) — L: 왼쪽·위로.
        RectF(104f, 118.5f, 120f, 121.5f), RectF(118.5f, 104f, 121.5f, 120f),
        // TOP_CENTER (80,40) — 수평 bar.
        RectF(72f, 38.5f, 88f, 41.5f),
        // BOTTOM_CENTER (80,120) — 수평 bar.
        RectF(72f, 118.5f, 88f, 121.5f),
        // MIDDLE_LEFT (40,80) — 수직 bar.
        RectF(38.5f, 72f, 41.5f, 88f),
        // MIDDLE_RIGHT (120,80) — 수직 bar.
        RectF(118.5f, 72f, 121.5f, 88f)
    )

    @Test
    fun `ICP-6 — crop 조정 핸들 8종이 손계산 마커 rect 로 그려진다`() {
        val renderer = rendererWithBitmap(bitmap(), dpi = 160f)
        val floatRects = mutableListOf<Pair<RectF, Int>>()
        val canvas = mockk<Canvas>(relaxed = true)
        recordFloatRects(floatRects)(canvas)

        renderer.renderCropPreview(canvas, previewElement(), mediaContext(160f), legacyCropChrome)

        val handleMarks = floatRects
            .filter { it.second == ImageRendererImpl.CROP_HANDLE_COLOR_ARGB }
            .map { it.first }
            .toSet()
        // 12 rect (코너 4×2 L + 변 중앙 4 bar) == 독립 리터럴 집합.
        assertThat(handleMarks).isEqualTo(expectedCropHandleMarks)
    }

    // ─────────────────────────────────────────────────────────────────────────
    // ICP-7 — crop==null 최초 진입: F==bounds, dim band 0, outline==bounds (가장 흔한 진입 경로)
    // ─────────────────────────────────────────────────────────────────────────

    @Test
    fun `ICP-7 — crop null 최초-crop 프리뷰는 F==bounds 이고 dim band 가 없다`() {
        val renderer = rendererWithBitmap(bitmap(), dpi = 160f)
        val srcRects = mutableListOf<Rect?>()
        val dstRects = mutableListOf<RectF>()
        val floatRects = mutableListOf<Pair<RectF, Int>>()
        val canvas = mockk<Canvas>(relaxed = true)
        recordBitmap(srcRects, dstRects)(canvas)
        recordFloatRects(floatRects)(canvas)

        // crop == null → uncrop 이 bounds 반환 → F == crop window == bounds pixel (40,40,120,120).
        val nullCropElement = testImage(
            id = ElementId("a"),
            bounds = bounds,
            zOrder = 0,
            media = testMedia("media/img-a.png"),
            mimeType = "image/png",
            transform = ElementTransform.IDENTITY,
            style = ImageStyle(border = null, crop = null)
        )
        renderer.renderCropPreview(canvas, nullCropElement, mediaContext(160f), legacyCropChrome)

        // full source dst == bounds pixel (F==bounds), src null.
        assertThat(dstRects).hasSize(1)
        assertThat(dstRects[0]).isEqualTo(expectedCropWindowPixel)
        assertThat(srcRects[0]).isNull()
        // dim band 0 — crop 창이 F 와 일치해 4 band 가드가 모두 거짓.
        val dimBands = floatRects.filter { it.second == ImageRendererImpl.CROP_DIM_COLOR_ARGB }
        assertThat(dimBands).isEmpty()
        // outline == bounds pixel.
        val outlines = floatRects.filter { it.second == ImageRendererImpl.CROP_OUTLINE_COLOR_ARGB }
        assertThat(outlines).hasSize(1)
        assertThat(outlines[0].first).isEqualTo(expectedCropWindowPixel)
    }

    // ─────────────────────────────────────────────────────────────────────────
    // G10 — 신설 chrome 규격 주입 시 crop 핸들 마커가 그 규격으로 그려진다 (AC1)
    // ─────────────────────────────────────────────────────────────────────────

    /**
     * 주입된 [ResolvedCropChrome] (outline 0.5 / 마크 길이 7 / 두께 1) 이 crop 조정 핸들 마커
     * 12 rect 에 그대로 반영된다 — half = markThicknessPx/2 = 0.5, len = markLengthPx = 7 로 crop
     * window pixel (40,40,120,120) 기준 손계산한 독립 리터럴이며 [ICP-6] 의 구 규격(half 1.5 · len
     * 16) 산식과 같은 형태로 재산출했다(production drawCropHandles 산식 재유도 replica 금지).
     */
    private val expectedCropHandleMarksNewChrome = setOf(
        // TOP_LEFT (40,40) — L: 오른쪽·아래로.
        RectF(40f, 39.5f, 47f, 40.5f), RectF(39.5f, 40f, 40.5f, 47f),
        // TOP_RIGHT (120,40) — L: 왼쪽·아래로.
        RectF(113f, 39.5f, 120f, 40.5f), RectF(119.5f, 40f, 120.5f, 47f),
        // BOTTOM_LEFT (40,120) — L: 오른쪽·위로.
        RectF(40f, 119.5f, 47f, 120.5f), RectF(39.5f, 113f, 40.5f, 120f),
        // BOTTOM_RIGHT (120,120) — L: 왼쪽·위로.
        RectF(113f, 119.5f, 120f, 120.5f), RectF(119.5f, 113f, 120.5f, 120f),
        // TOP_CENTER (80,40) — 수평 bar.
        RectF(76.5f, 39.5f, 83.5f, 40.5f),
        // BOTTOM_CENTER (80,120) — 수평 bar.
        RectF(76.5f, 119.5f, 83.5f, 120.5f),
        // MIDDLE_LEFT (40,80) — 수직 bar.
        RectF(39.5f, 76.5f, 40.5f, 83.5f),
        // MIDDLE_RIGHT (120,80) — 수직 bar.
        RectF(119.5f, 76.5f, 120.5f, 83.5f)
    )

    @Test
    fun `G10 — 신설 chrome 규격 주입 시 crop 조정 핸들이 그 규격의 마커 rect 로 그려진다`() {
        val renderer = rendererWithBitmap(bitmap(), dpi = 160f)
        val floatRects = mutableListOf<Pair<RectF, Int>>()
        val canvas = mockk<Canvas>(relaxed = true)
        recordFloatRects(floatRects)(canvas)
        val chrome = ResolvedCropChrome(outlineStrokeWidthPx = 0.5f, markLengthPx = 7f, markThicknessPx = 1f)

        renderer.renderCropPreview(canvas, previewElement(), mediaContext(160f), chrome)

        val handleMarks = floatRects
            .filter { it.second == ImageRendererImpl.CROP_HANDLE_COLOR_ARGB }
            .map { it.first }
            .toSet()
        // 12 rect (코너 4×2 L + 변 중앙 4 bar) == 주입된 chrome 규격의 독립 리터럴 집합.
        assertThat(handleMarks).isEqualTo(expectedCropHandleMarksNewChrome)
    }

    /**
     * 주입된 [ResolvedCropChrome] 의 `outlineStrokeWidthPx` 가 crop 창 outline Paint 에 반영된다(AC1).
     *
     * outline 은 crop window rect 에 그려지므로 **rect 기하가 두께에 의존하지 않는다** — 위 G10 leg 과
     * [ICP-3] 은 rect·색만 보기 때문에, `cropOutlinePaint.strokeWidth = cropChrome.outlineStrokeWidthPx`
     * 대입이 사라져 Paint 기본값 `0f`(hairline)로 퇴화해도 전부 GREEN 이다. 이 leg 은 그 대입을 실제
     * 그리기가 받은 Paint 로 직접 대조해 zoom 무관 화면 두께 계약을 봉인한다.
     *
     * 마커 두께(`markThicknessPx`)는 rect 기하(half = 두께/2)로 드러나 G10 이 이미 잡으므로 여기서는
     * outline 축만 본다 — 두 값을 서로 다르게(0.5 / 1) 주입해 교차 대입도 RED 로 만든다.
     */
    @Test
    fun `G10b — 주입된 chrome 의 crop outline 두께가 실제 outline Paint 에 반영된다`() {
        val renderer = rendererWithBitmap(bitmap(), dpi = 160f)
        val records = mutableListOf<Triple<RectF, Int, Float>>()
        val canvas = mockk<Canvas>(relaxed = true)
        recordFloatRectsWithStroke(records)(canvas)
        val chrome = ResolvedCropChrome(outlineStrokeWidthPx = 0.5f, markLengthPx = 7f, markThicknessPx = 1f)

        renderer.renderCropPreview(canvas, previewElement(), mediaContext(160f), chrome)

        val outlines = records.filter { it.second == ImageRendererImpl.CROP_OUTLINE_COLOR_ARGB }
        assertThat(outlines).hasSize(1)
        // rect 는 crop window 리터럴 그대로(두께 무관), 두께만 주입값을 따른다.
        assertThat(outlines[0].first).isEqualTo(expectedCropWindowPixel)
        assertThat(outlines[0].third).isEqualTo(0.5f)
    }
}
