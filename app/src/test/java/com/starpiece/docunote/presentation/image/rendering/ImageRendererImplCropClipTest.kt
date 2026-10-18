package com.starpiece.docunote.presentation.image.rendering

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Matrix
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
 * [ImageRendererImpl] committed crop 그리기 단위 테스트 — crop rect clip · source 배치 행렬 · 부분 비트맵 src [Rect].
 *
 * 테스트 범위:
 * - crop == null → src == null fast path (무-crop 무회귀)
 * - crop != null → crop rect(dst px)로 clip, source 배치 행렬(비트맵 픽셀 → element 로컬 px)을 걸고, crop rect 가 덮는 비트맵
 *   픽셀의 축 정렬 범위를 **바깥으로 반올림**(floor · ceil)한 src [Rect] 를 그 자리(dst = src 와 같은 픽셀 좌표)에 그린다
 * - **3 committed 경로(Editor / PDF / Thumbnail) 시각 동등**: crop 이 source 분율이라 DPI 무관 동일 src Rect
 * - **직교 합성**: crop ⊥ border (border dst = crop rect 전체), crop ⊥ transform, crop + bitmap == null (drawBitmap 미발생)
 * - 계약 밖 crop: 넓이 0 은 crop 없는 배치(원본 전체), 범위 밖은 비트맵 범위로 clamp
 *
 * 축 정렬이 아닌(crop rect 가 source 에 대해 돈) crop 의 화소 결과는 [ImageRendererImplCropPixelTest] 가 본다.
 *
 * # oracle 원칙 (실 렌더 측정 + 독립 리터럴)
 * - production [ImageRendererImpl.render] 를 **실제 호출**(mock renderer 아님).
 * - 기대 src Rect · 행렬 사상점은 테스트가 crop 분율 × bitmap dims 로 **직접 손계산**한 독립 리터럴.
 *
 * Canvas 는 MockK record 로 관측한다 — src Rect · 행렬은 값 복사로 snapshot 한다.
 */
@RunWith(RobolectricTestRunner::class)
class ImageRendererImplCropClipTest : BaseTest() {

    /** 소스 비트맵 픽셀 폭/높이 — src Rect 손계산의 독립 기준. */
    private val bitmapWidth = 100
    private val bitmapHeight = 80

    /**
     * 테스트 crop 분율 (0.125, 0.25, 0.625, 0.875) — 모두 2 진 정확값이라 부동소수 잡음이 없다.
     *
     * 독립 리터럴 src Rect (바깥 반올림 floor(최소 × dims) · ceil(최대 × dims)):
     * left = floor(0.125 × 100 = 12.5) = 12 (round 면 13), top = 0.25 × 80 = 20,
     * right = ceil(0.625 × 100 = 62.5) = 63 (round 면 63), bottom = 0.875 × 80 = 70.
     */
    private val crop = ImageCrop(left = 0.125f, top = 0.25f, right = 0.625f, bottom = 0.875f)
    private val expectedSrcRect = Rect(12, 20, 63, 70)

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
        borderRects: MutableList<RectF> = mutableListOf(),
        dstRects: MutableList<RectF> = mutableListOf(),
        clipRects: MutableList<RectF> = mutableListOf(),
        matrices: MutableList<Matrix> = mutableListOf()
    ): Canvas {
        val canvas = mockk<Canvas>(relaxed = true)
        every { canvas.drawBitmap(any<Bitmap>(), any<Rect>(), any<RectF>(), any<Paint>()) } answers {
            val src = secondArg<Rect?>()
            srcRects += src?.let { Rect(it) }
            dstRects += RectF(thirdArg<RectF>())
        }
        every { canvas.clipRect(any<RectF>()) } answers {
            clipRects += RectF(firstArg<RectF>())
            true
        }
        every { canvas.concat(any<Matrix>()) } answers { matrices += Matrix(firstArg<Matrix>()) }
        every { canvas.drawRect(any<RectF>(), any<Paint>()) } answers {
            borderRects += RectF(firstArg<RectF>())
        }
        return canvas
    }

    private fun rendererWithBitmap(bitmap: Bitmap?, dpi: Float): ImageRendererImpl {
        val cache = mockk<ImageBitmapCache>()
        every { cache.get(any(), any()) } returns bitmap
        every { cache.screenOriginal(any(), any(), any()) } returns (bitmap?.let { ScreenOriginal.Ready(it) } ?: ScreenOriginal.Undecodable)
        return ImageRendererImpl(imageBitmapCache = cache)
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
        // 독립 리터럴 — production 산식 재유도 금지.
        assertThat(srcRects[0]).isEqualTo(expectedSrcRect)
    }

    // ─────────────────────────────────────────────────────────────────────────
    // AC2 — 3 committed 경로 시각 동등 (Editor / PDF / Thumbnail, DPI 무관 동일 src Rect)
    // ─────────────────────────────────────────────────────────────────────────

    @Test
    fun `ICC-3 — 3 committed 경로가 crop 에 대해 동일 src Rect 를 산출한다`() {
        // Editor(160) / Thumbnail(96) / PDF(300) 대표 DPI — crop 은 소스-bitmap-local 분율이라
        // DPI 무관. 3 별도 인스턴스가 동일 클래스 코드를 실행하므로 동일 결과.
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
    fun `ICC-4 — crop 와 border 동시 element 는 src=crop 부분 비트맵이고 border dst=crop rect 전체이다`() {
        val bitmap = bitmap()
        val renderer = rendererWithBitmap(bitmap, dpi = 160f)
        val srcRects = mutableListOf<Rect?>()
        val borderRects = mutableListOf<RectF>()
        val canvas = recordingCanvas(srcRects, borderRects)

        val border = LineStyle(color = 0xFF0000FF.toInt(), width = 1f)
        renderer.render(canvas, imageElement(crop = crop, border = border), mediaContext(160f))

        // crop src = crop rect 가 덮는 부분 비트맵(독립 리터럴).
        assertThat(srcRects).hasSize(1)
        assertThat(srcRects[0]).isEqualTo(expectedSrcRect)

        // border dst = crop rect(bounds) 전체 — 1 inch @ 160dpi => RectF(0,0,160,160).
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

        // src Rect 는 crop × bitmap dims 만의 함수 — transform 과 직교(동일 리터럴, transform 은 Canvas 행렬로 따로 걸린다).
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

        // 소스 부재 — crop 그리기 미적용, drawBitmap 자체가 발생하지 않는다.
        assertThat(srcRects).isEmpty()
        verify(exactly = 0) { canvas.drawBitmap(any<Bitmap>(), any<Rect>(), any<RectF>(), any<Paint>()) }
    }

    // ─────────────────────────────────────────────────────────────────────────
    // clip · 행렬 — crop rect 로 자르고 비트맵 픽셀을 crop rect 자리로 보낸다
    // ─────────────────────────────────────────────────────────────────────────

    @Test
    fun `ICC-10 — crop rect 로 clip 하고 행렬이 crop 범위의 비트맵 픽셀을 crop rect 꼭짓점으로 보낸다`() {
        val srcRects = mutableListOf<Rect?>()
        val dstRects = mutableListOf<RectF>()
        val clipRects = mutableListOf<RectF>()
        val matrices = mutableListOf<Matrix>()
        val canvas = recordingCanvas(srcRects, dstRects = dstRects, clipRects = clipRects, matrices = matrices)

        rendererWithBitmap(bitmap(), dpi = 160f).render(canvas, imageElement(crop = crop), mediaContext(160f))

        // clip = crop rect px (1 inch @ 160 dpi).
        assertThat(clipRects).containsExactly(RectF(0f, 0f, 160f, 160f))
        // dst = src 와 같은 비트맵 픽셀 좌표 — 행렬이 자리를 옮긴다.
        assertThat(dstRects).containsExactly(RectF(expectedSrcRect))
        // 비트맵 (12.5, 20) — crop 왼 위 분율 (0.125, 0.25) — 은 crop rect 왼 위 (0, 0) 으로,
        // (62.5, 70) — 오른 아래 분율 (0.625, 0.875) — 은 (160, 160) 으로.
        assertThat(matrices).hasSize(1)
        val points = floatArrayOf(12.5f, 20f, 62.5f, 70f)
        matrices[0].mapPoints(points)
        val expected = floatArrayOf(0f, 0f, 160f, 160f)
        for (i in expected.indices) assertThat(points[i]).isWithin(1e-3f).of(expected[i])
    }

    @Test
    fun `ICC-11 — PDF 72 dpi 와 다른 비트맵 크기에서는 그 매체의 clip · src · 행렬 리터럴이다`() {
        // 같은 crop (0.125, 0.25, 0.625, 0.875) · 같은 crop rect(1 inch) 를 PDF(72 dpi) 에 원본 200 × 160 으로 그린다.
        // clip = 1 inch @ 72 dpi = (0, 0, 72, 72). src = (0.125 × 200, 0.25 × 160, 0.625 × 200, 0.875 × 160) = (25, 40, 125, 140).
        // source rect = 폭 914,400 ÷ 0.5 = 1,828,800 EMU(144 px) · 높이 914,400 ÷ 0.625 = 1,463,040 EMU(115.2 px),
        // 원점 (−0.125 × 144, −0.25 × 115.2) = (−18, −28.8) px → 비트맵 (25, 40) 은 (0, 0), (125, 140) 은 (72, 72).
        val srcRects = mutableListOf<Rect?>()
        val clipRects = mutableListOf<RectF>()
        val matrices = mutableListOf<Matrix>()
        val canvas = recordingCanvas(srcRects, clipRects = clipRects, matrices = matrices)
        val pdfBitmap = Bitmap.createBitmap(200, 160, Bitmap.Config.ARGB_8888)
        val pdf = RenderMediaContext(
            target = RenderTarget.Pdf,
            dpi = 72f,
            dirtyRect = null,
            reservedColor = ColorSpaceHint.SRGB,
            bodies = TestBodies.store
        )

        rendererWithBitmap(pdfBitmap, dpi = 72f).render(canvas, imageElement(crop = crop), pdf)

        assertThat(clipRects).containsExactly(RectF(0f, 0f, 72f, 72f))
        assertThat(srcRects).containsExactly(Rect(25, 40, 125, 140))
        assertThat(matrices).hasSize(1)
        val points = floatArrayOf(25f, 40f, 125f, 140f)
        matrices[0].mapPoints(points)
        val expected = floatArrayOf(0f, 0f, 72f, 72f)
        for (i in expected.indices) assertThat(points[i]).isWithin(1e-3f).of(expected[i])
    }

    // ─────────────────────────────────────────────────────────────────────────
    // 계약 밖 crop — 넓이 0 은 crop 없는 배치, 범위 밖은 clamp, 꼭짓점 순서가 뒤집혀도 범위를 덮는다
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
    fun `ICC-7 — 넓이 0(left==right) crop 은 crop 없는 배치로 원본 전체를 그린다`() {
        // 두 변이 퇴화 → source 배치가 crop rect 그대로(산식의 non-throw 처분) → crop rect 가 원본 전체를 덮는다.
        val src = renderSrcRect(ImageCrop(left = 0.5f, top = 0.2f, right = 0.5f, bottom = 0.9f))
        assertThat(src).isEqualTo(Rect(0, 0, 100, 80))
    }

    @Test
    fun `ICC-8 — 꼭짓점 순서가 뒤집힌(left greater than right) crop 도 그 범위를 덮는 src Rect`() {
        // 분율 x 범위 [0.1, 0.9] → floor(10.0…) = 10, ceil(89.99…) = 90. y [0.2, 0.9] → 16, 72.
        val src = renderSrcRect(ImageCrop(left = 0.9f, top = 0.2f, right = 0.1f, bottom = 0.9f))
        assertThat(src).isEqualTo(Rect(10, 16, 90, 72))
    }

    @Test
    fun `ICC-9 — 범위 밖 crop(음수 또는 1 초과)은 소스 픽셀 범위로 clamp 된다`() {
        // left=-0.2→-20→0, right=1.5→150→100. y [0.2, 0.9] → 16, 72.
        val src = renderSrcRect(ImageCrop(left = -0.2f, top = 0.2f, right = 1.5f, bottom = 0.9f))
        assertThat(src).isEqualTo(Rect(0, 16, 100, 72))
    }
}
