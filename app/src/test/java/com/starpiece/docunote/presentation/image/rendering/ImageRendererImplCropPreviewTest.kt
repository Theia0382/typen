package com.starpiece.docunote.presentation.image.rendering

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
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
import com.starpiece.docunote.presentation.rendering.fixtures.CropPreviewInputs
import com.starpiece.docunote.testMedia
import com.starpiece.docunote.testImage
import com.starpiece.docunote.TestBodies

/**
 * [ImageRendererImpl.renderCropPreview] crop 미리보기 단위 테스트 — 그리기 호출 기록(mock Canvas)으로 본다.
 *
 * committed [ImageRendererImpl.render] 는 crop rect 안만 그리지만, crop 모드에서는 이미지 원본 전체(source rect)를 보여주며
 * crop rect 를 조정한다. 두 단계 dim · 기운 source · 마크 뒤 원 · 회전 핸들 자리의 화소 결과는
 * [ImageRendererImplCropPixelTest] 가 실 Bitmap 으로 본다.
 *
 * 테스트 범위:
 * - 이미지 원본 전체가 source 배치 행렬(비트맵 픽셀 → source rect px) 아래 (0, 0) 에 그려진다 — 행렬이 비트맵 네 꼭짓점을
 *   **리터럴 F rect** 꼭짓점으로 보낸다.
 * - 두 단계 dim 이 2단계 → 1단계 순서로 각 색의 path 하나씩.
 * - crop rect outline 이 crop rect 리터럴.
 * - **transform(회전) 정합**: 회전 element 도 같은 source 행렬 + canvas.rotate 호출(withElementTransform 블록 공간).
 *
 * # oracle 원칙 (실 렌더 측정 + 독립 리터럴)
 * - production [ImageRendererImpl.renderCropPreview] 를 **실제 호출**(mock renderer 아님).
 * - 기대 F rect / crop rect 는 테스트가 bounds·crop 으로 **직접 손계산**한 독립 리터럴(source 배치 산식 재유도 금지).
 *
 * # 픽스처 손계산 (dpi 160, 914,400 EMU = 1 inch = 160 px)
 * - crop = (0.25, 0.25, 0.75, 0.75) → cw = ch = 0.5.
 * - bounds(crop rect) = RectEMU(228600, 228600, 685800, 685800) → 0.25..0.75 inch → pixel (40,40,120,120).
 * - source rect: 폭 = 457200 / 0.5 = 914400, 왼 끝 = 228600 − 0.25 × 914400 = 0 → F = (0,0,914400,914400)
 *   → pixel RectF(0,0,160,160). 비트맵 100 × 80 → 행렬 scale (1.6, 2.0), 이동 0.
 */
@RunWith(RobolectricTestRunner::class)
class ImageRendererImplCropPreviewTest : BaseTest() {

    private val bitmapWidth = 100
    private val bitmapHeight = 80

    /** committed crop (재-crop 진입) — cw = ch = 0.5. */
    private val crop = ImageCrop(left = 0.25f, top = 0.25f, right = 0.75f, bottom = 0.75f)

    /** committed bounds (= 현 crop rect). 0.25..0.75 inch @ 160dpi → pixel (40,40,120,120). */
    private val bounds = RectEMU(left = 228_600L, top = 228_600L, right = 685_800L, bottom = 685_800L)

    /** 독립 손계산 리터럴 — source rect F 꼭짓점 pixel (TL · TR · BR · BL). */
    private val expectedFrameCorners = floatArrayOf(0f, 0f, 160f, 0f, 160f, 160f, 0f, 160f)

    /** 독립 손계산 리터럴 — crop rect pixel. */
    private val expectedCropRectPixel = RectF(40f, 40f, 120f, 120f)

    /** 구 하드코딩 상수(CROP_OUTLINE_STROKE_WIDTH_PX=1.5 / CROP_HANDLE_MARK_LENGTH_PX=16 /
     * CROP_HANDLE_MARK_THICKNESS_PX=3)와 동값인 chrome — 이 값 자체가 검증 대상이 아닌 leg 는
     * 규격 수치가 화면 dp 전환 전과 동일하게 유지됨을 확인한다(G10 의 인접 안전 대조). */
    private val legacyCropChrome = ResolvedCropChrome(outlineStrokeWidthPx = 1.5f, markLengthPx = 16f, edgeMarkLengthPx = 28f, markThicknessPx = 3f, markBackdropRadiusPx = 14f)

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
        return ImageRendererImpl(imageBitmapCache = cache)
    }

    private fun bitmap() = Bitmap.createBitmap(bitmapWidth, bitmapHeight, Bitmap.Config.ARGB_8888)

    /**
     * `concat` 행렬과 `drawBitmap(bitmap, x, y, paint)` 원점을 기록한다. 행렬은 비트맵 네 꼭짓점을 사상한 점(`x0, y0, …`)으로
     * 남긴다 — 행렬 값 배치가 아니라 사상 결과로 판정한다.
     */
    private fun recordBitmapAtOrigin(
        concatCorners: MutableList<FloatArray>,
        bitmapOrigins: MutableList<Pair<Float, Float>>
    ): (Canvas) -> Unit = { canvas ->
        every { canvas.concat(any<Matrix>()) } answers {
            val points = floatArrayOf(
                0f, 0f, bitmapWidth.toFloat(), 0f,
                bitmapWidth.toFloat(), bitmapHeight.toFloat(), 0f, bitmapHeight.toFloat()
            )
            Matrix(firstArg<Matrix>()).mapPoints(points)
            concatCorners += points
        }
        every { canvas.drawBitmap(any<Bitmap>(), any<Float>(), any<Float>(), any<Paint>()) } answers {
            bitmapOrigins += secondArg<Float>() to thirdArg<Float>()
        }
    }

    /** `drawPath` 의 Paint 색을 차례로 기록한다. */
    private fun recordPathColors(sink: MutableList<Int>): (Canvas) -> Unit = { canvas ->
        every { canvas.drawPath(any<Path>(), any<Paint>()) } answers { sink += secondArg<Paint>().color }
    }

    private fun assertCornersNear(expected: FloatArray, actual: FloatArray) {
        assertThat(actual.size).isEqualTo(expected.size)
        for (i in expected.indices) assertThat(actual[i]).isWithin(1e-3f).of(expected[i])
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
    // ICP-1 — 이미지 원본 전체가 source 행렬 아래 (0,0) 에 — 행렬이 비트맵 꼭짓점을 리터럴 F 로 보낸다
    // ─────────────────────────────────────────────────────────────────────────

    @Test
    fun `ICP-1 — 재-crop 미리보기는 이미지 원본 전체를 source 행렬로 리터럴 F 에 그린다`() {
        val renderer = rendererWithBitmap(bitmap(), dpi = 160f)
        val corners = mutableListOf<FloatArray>()
        val origins = mutableListOf<Pair<Float, Float>>()
        val canvas = mockk<Canvas>(relaxed = true)
        recordBitmapAtOrigin(corners, origins)(canvas)

        renderer.renderCropPreview(canvas, previewElement(), mediaContext(160f), legacyCropChrome, CropPreviewInputs.handleChrome(), CropPreviewInputs.dim(), null)

        assertThat(origins).containsExactly(0f to 0f)
        assertThat(corners).hasSize(1)
        assertCornersNear(expectedFrameCorners, corners[0])
        // 미리보기는 crop rect 로 clip 하지 않는다 — 원본 전체를 보인다.
        verify(exactly = 0) { canvas.clipRect(any<RectF>()) }
        verify(exactly = 0) { canvas.drawBitmap(any<Bitmap>(), any<Rect>(), any<RectF>(), any<Paint>()) }
    }

    // ─────────────────────────────────────────────────────────────────────────
    // ICP-2 — 두 단계 dim: 2단계(source 밖) → 1단계(source 안 · crop rect 밖) 순서로 path 하나씩
    // ─────────────────────────────────────────────────────────────────────────

    @Test
    fun `ICP-2 — 두 단계 dim 이 2단계 다음 1단계 순서로 각 색 path 하나씩 그려진다`() {
        val renderer = rendererWithBitmap(bitmap(), dpi = 160f)
        val pathColors = mutableListOf<Int>()
        val canvas = mockk<Canvas>(relaxed = true)
        recordPathColors(pathColors)(canvas)

        renderer.renderCropPreview(canvas, previewElement(), mediaContext(160f), legacyCropChrome, CropPreviewInputs.handleChrome(), CropPreviewInputs.dim(), null)

        assertThat(pathColors).containsExactly(CropPreviewInputs.STRONG_ARGB, CropPreviewInputs.LIGHT_ARGB).inOrder()
    }

    // ─────────────────────────────────────────────────────────────────────────
    // ICP-3 — crop rect outline 이 crop rect 리터럴
    // ─────────────────────────────────────────────────────────────────────────

    @Test
    fun `ICP-3 — crop rect outline 은 crop rect 리터럴에 그려진다`() {
        val renderer = rendererWithBitmap(bitmap(), dpi = 160f)
        val floatRects = mutableListOf<Pair<RectF, Int>>()
        val canvas = mockk<Canvas>(relaxed = true)
        recordFloatRects(floatRects)(canvas)

        renderer.renderCropPreview(canvas, previewElement(), mediaContext(160f), legacyCropChrome, CropPreviewInputs.handleChrome(), CropPreviewInputs.dim(), null)

        val outlines = floatRects
            .filter { it.second == ImageRendererImpl.CROP_OUTLINE_COLOR_ARGB }
            .map { it.first }
        assertThat(outlines).hasSize(1)
        assertThat(outlines[0]).isEqualTo(expectedCropRectPixel)
    }

    // ─────────────────────────────────────────────────────────────────────────
    // ICP-4 — transform(회전) 정합: 같은 source 행렬 + canvas.rotate 호출
    // ─────────────────────────────────────────────────────────────────────────

    @Test
    fun `ICP-4 — 회전 element 도 같은 source 행렬로 그리고 withElementTransform 블록에서 rotate 한다`() {
        val renderer = rendererWithBitmap(bitmap(), dpi = 160f)
        val corners = mutableListOf<FloatArray>()
        val origins = mutableListOf<Pair<Float, Float>>()
        val canvas = mockk<Canvas>(relaxed = true)
        recordBitmapAtOrigin(corners, origins)(canvas)

        val transform = ElementTransform(rotation = 30f, scaleX = 1.2f, scaleY = 0.8f)
        renderer.renderCropPreview(canvas, previewElement(transform = transform), mediaContext(160f), legacyCropChrome, CropPreviewInputs.handleChrome(), CropPreviewInputs.dim(), null)

        // source 행렬은 element 로컬 px — transform 은 Canvas matrix 로 별도 적용되어 행렬은 불변.
        assertThat(corners).hasSize(1)
        assertCornersNear(expectedFrameCorners, corners[0])
        // withElementTransform 블록 — 회전이 Canvas matrix 로 적용됨(공간 정합).
        verify(atLeast = 1) { canvas.rotate(30f, any(), any()) }
    }

    // ─────────────────────────────────────────────────────────────────────────
    // ICP-5 — bitmap null 미리보기는 이미지 원본을 그리지 않고 나머지는 그린다
    // ─────────────────────────────────────────────────────────────────────────

    @Test
    fun `ICP-5 — bitmap null 이면 이미지 원본 drawBitmap 은 없고 dim 과 outline 은 그린다`() {
        val renderer = rendererWithBitmap(bitmap = null, dpi = 160f)
        val corners = mutableListOf<FloatArray>()
        val origins = mutableListOf<Pair<Float, Float>>()
        val pathColors = mutableListOf<Int>()
        val canvas = mockk<Canvas>(relaxed = true)
        recordBitmapAtOrigin(corners, origins)(canvas)
        recordPathColors(pathColors)(canvas)

        renderer.renderCropPreview(canvas, previewElement(), mediaContext(160f), legacyCropChrome, CropPreviewInputs.handleChrome(), CropPreviewInputs.dim(), null)

        assertThat(origins).isEmpty()
        verify(exactly = 0) { canvas.drawBitmap(any<Bitmap>(), any<Rect>(), any<RectF>(), any<Paint>()) }
        assertThat(pathColors).containsExactly(CropPreviewInputs.STRONG_ARGB, CropPreviewInputs.LIGHT_ARGB).inOrder()
    }

    // ─────────────────────────────────────────────────────────────────────────
    // ICP-6 — crop 조정 핸들 마커 (8핸들: 코너 4 = 안쪽 L 2 rect / 변 중앙 4 = 단일 bar)
    // ─────────────────────────────────────────────────────────────────────────

    /**
     * crop rect pixel (40,40,120,120) 기준 crop 핸들 마커 12 rect 독립 손계산.
     *
     * half = markThicknessPx/2 = 1.5, 꼭짓점 L 자 팔 len = markLengthPx = 16, 변 중앙 bar 길이 = edgeMarkLengthPx = 28
     * (반 길이 14). 코너: 안쪽으로 뻗는 L (수평 + 수직 rect 2개), 변 중앙: 해당 변 정렬 단일 bar.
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
        RectF(66f, 38.5f, 94f, 41.5f),
        // BOTTOM_CENTER (80,120) — 수평 bar.
        RectF(66f, 118.5f, 94f, 121.5f),
        // MIDDLE_LEFT (40,80) — 수직 bar.
        RectF(38.5f, 66f, 41.5f, 94f),
        // MIDDLE_RIGHT (120,80) — 수직 bar.
        RectF(118.5f, 66f, 121.5f, 94f)
    )

    @Test
    fun `ICP-6 — crop 조정 핸들 8종이 손계산 마커 rect 로 그려진다`() {
        val renderer = rendererWithBitmap(bitmap(), dpi = 160f)
        val floatRects = mutableListOf<Pair<RectF, Int>>()
        val canvas = mockk<Canvas>(relaxed = true)
        recordFloatRects(floatRects)(canvas)

        renderer.renderCropPreview(canvas, previewElement(), mediaContext(160f), legacyCropChrome, CropPreviewInputs.handleChrome(), CropPreviewInputs.dim(), null)

        val handleMarks = floatRects
            .filter { it.second == ImageRendererImpl.CROP_HANDLE_COLOR_ARGB }
            .map { it.first }
            .toSet()
        // 12 rect (코너 4×2 L + 변 중앙 4 bar) == 독립 리터럴 집합.
        assertThat(handleMarks).isEqualTo(expectedCropHandleMarks)
    }

    // ─────────────────────────────────────────────────────────────────────────
    // ICP-7 — crop==null 최초 진입: source 행렬이 비트맵을 bounds 로, outline==bounds (가장 흔한 진입 경로)
    // ─────────────────────────────────────────────────────────────────────────

    @Test
    fun `ICP-7 — crop null 최초-crop 미리보기는 source rect 가 bounds 이다`() {
        val renderer = rendererWithBitmap(bitmap(), dpi = 160f)
        val corners = mutableListOf<FloatArray>()
        val origins = mutableListOf<Pair<Float, Float>>()
        val floatRects = mutableListOf<Pair<RectF, Int>>()
        val canvas = mockk<Canvas>(relaxed = true)
        recordBitmapAtOrigin(corners, origins)(canvas)
        recordFloatRects(floatRects)(canvas)

        // crop == null → source rect == crop rect == bounds pixel (40,40,120,120).
        val nullCropElement = testImage(
            id = ElementId("a"),
            bounds = bounds,
            zOrder = 0,
            media = testMedia("media/img-a.png"),
            mimeType = "image/png",
            transform = ElementTransform.IDENTITY,
            style = ImageStyle(border = null, crop = null)
        )
        renderer.renderCropPreview(canvas, nullCropElement, mediaContext(160f), legacyCropChrome, CropPreviewInputs.handleChrome(), CropPreviewInputs.dim(), null)

        assertThat(corners).hasSize(1)
        assertCornersNear(floatArrayOf(40f, 40f, 120f, 40f, 120f, 120f, 40f, 120f), corners[0])
        // outline == bounds pixel.
        val outlines = floatRects.filter { it.second == ImageRendererImpl.CROP_OUTLINE_COLOR_ARGB }
        assertThat(outlines).hasSize(1)
        assertThat(outlines[0].first).isEqualTo(expectedCropRectPixel)
    }

    // ─────────────────────────────────────────────────────────────────────────
    // G10 — 신설 chrome 규격 주입 시 crop 핸들 마커가 그 규격으로 그려진다 (AC1)
    // ─────────────────────────────────────────────────────────────────────────

    /**
     * 주입된 [ResolvedCropChrome] (outline 0.5 / 꼭짓점 팔 7 / 변 막대 11 / 두께 1) 이 crop 조정 핸들 마커
     * 12 rect 에 그대로 반영된다 — half = markThicknessPx/2 = 0.5, 꼭짓점 len = markLengthPx = 7, 변 막대 반 길이 =
     * edgeMarkLengthPx/2 = 5.5 로 crop. 두 길이를 서로 다르게 주입해 꼭짓점 · 변 길이를 맞바꾼 그리기도 RED 로 만든다. crop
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
        RectF(74.5f, 39.5f, 85.5f, 40.5f),
        // BOTTOM_CENTER (80,120) — 수평 bar.
        RectF(74.5f, 119.5f, 85.5f, 120.5f),
        // MIDDLE_LEFT (40,80) — 수직 bar.
        RectF(39.5f, 74.5f, 40.5f, 85.5f),
        // MIDDLE_RIGHT (120,80) — 수직 bar.
        RectF(119.5f, 74.5f, 120.5f, 85.5f)
    )

    @Test
    fun `G10 — 신설 chrome 규격 주입 시 crop 조정 핸들이 그 규격의 마커 rect 로 그려진다`() {
        val renderer = rendererWithBitmap(bitmap(), dpi = 160f)
        val floatRects = mutableListOf<Pair<RectF, Int>>()
        val canvas = mockk<Canvas>(relaxed = true)
        recordFloatRects(floatRects)(canvas)
        val chrome = ResolvedCropChrome(outlineStrokeWidthPx = 0.5f, markLengthPx = 7f, edgeMarkLengthPx = 11f, markThicknessPx = 1f, markBackdropRadiusPx = 14f)

        renderer.renderCropPreview(canvas, previewElement(), mediaContext(160f), chrome, CropPreviewInputs.handleChrome(), CropPreviewInputs.dim(), null)

        val handleMarks = floatRects
            .filter { it.second == ImageRendererImpl.CROP_HANDLE_COLOR_ARGB }
            .map { it.first }
            .toSet()
        // 12 rect (코너 4×2 L + 변 중앙 4 bar) == 주입된 chrome 규격의 독립 리터럴 집합.
        assertThat(handleMarks).isEqualTo(expectedCropHandleMarksNewChrome)
    }

    /**
     * 주입된 [ResolvedCropChrome] 의 `outlineStrokeWidthPx` 가 crop rect outline Paint 에 반영된다(AC1).
     *
     * outline 은 crop rect 에 그려지므로 **rect 기하가 두께에 의존하지 않는다** — 위 G10 leg 과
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
        val chrome = ResolvedCropChrome(outlineStrokeWidthPx = 0.5f, markLengthPx = 7f, edgeMarkLengthPx = 11f, markThicknessPx = 1f, markBackdropRadiusPx = 14f)

        renderer.renderCropPreview(canvas, previewElement(), mediaContext(160f), chrome, CropPreviewInputs.handleChrome(), CropPreviewInputs.dim(), null)

        val outlines = records.filter { it.second == ImageRendererImpl.CROP_OUTLINE_COLOR_ARGB }
        assertThat(outlines).hasSize(1)
        // rect 는 crop rect 리터럴 그대로(두께 무관), 두께만 주입값을 따른다.
        assertThat(outlines[0].first).isEqualTo(expectedCropRectPixel)
        assertThat(outlines[0].third).isEqualTo(0.5f)
    }

    // ─────────────────────────────────────────────────────────────────────────
    // renderHandles — 기운 crop 의 이미지는 변 중점 없이 핸들 5 개
    // ─────────────────────────────────────────────────────────────────────────

    /**
     * crop rect 가 이미지 축에 나란하지 않은 이미지(기운 crop)는 변 중점 4 핸들을 그리지 않는다 — 꼭짓점 4 + 회전 = 핸들 5 ×
     * 원 2(흰 채우기 + 파란 테두리) = drawCircle 10 회. 대조: 축 정렬 crop 이미지는 9 × 2 = 18 회.
     *
     * 원 중심(손계산, 0.1 px 반올림): bounds 0.25 ~ 0.75 inch @ 160 dpi → px (40,40)-(120,120), 회전 오프셋 228,600 EMU = 40 px
     * → 꼭짓점 (40,40) · (120,40) · (40,120) · (120,120), 회전 핸들 (80, 0).
     */
    @Test
    fun `renderHandles — 기운 crop 이미지는 꼭짓점과 회전 핸들만 그린다`() {
        val renderer = rendererWithBitmap(bitmap(), dpi = 160f)
        val tilted = testImage(
            id = ElementId("a"),
            bounds = bounds,
            zOrder = 0,
            media = testMedia("media/img-a.png"),
            mimeType = "image/png",
            style = ImageStyle(crop = ImageCrop(0.2f, 0.1f, 0.7f, 0.8f, topRightDy = 0.15f, bottomLeftDx = -0.1f))
        )
        val canvas = mockk<Canvas>(relaxed = true)
        val xs = mutableListOf<Float>()
        val ys = mutableListOf<Float>()

        renderer.renderHandles(canvas, tilted, CropPreviewInputs.handleChrome(), mediaContext(160f))

        verify(exactly = 10) { canvas.drawCircle(capture(xs), capture(ys), any(), any()) }
        val centers = xs.zip(ys).map { (x, y) -> Math.round(x * 10f) / 10f to Math.round(y * 10f) / 10f }.toSet()
        assertThat(centers).containsExactly(40f to 40f, 120f to 40f, 40f to 120f, 120f to 120f, 80f to 0f)
    }

    @Test
    fun `renderHandles — 축 정렬 crop 이미지는 9 핸들을 그린다`() {
        val renderer = rendererWithBitmap(bitmap(), dpi = 160f)
        val canvas = mockk<Canvas>(relaxed = true)

        renderer.renderHandles(canvas, previewElement(), CropPreviewInputs.handleChrome(), mediaContext(160f))

        verify(exactly = 18) { canvas.drawCircle(any(), any(), any(), any()) }
    }
}
