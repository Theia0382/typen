package com.starpiece.typen.core.rendering.image.rendering

import com.starpiece.typen.document.Emu
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import com.google.common.truth.Truth.assertWithMessage
import com.starpiece.typen.document.ElementTransform
import com.starpiece.typen.document.RectEMU
import com.starpiece.typen.document.Vec2
import com.starpiece.typen.document.ImageCrop
import com.starpiece.typen.document.ImageStyle
import com.starpiece.typen.document.ElementId
import com.starpiece.typen.document.model.ImageElement
import com.starpiece.typen.document.model.domain.testing.TestBodies
import com.starpiece.typen.document.model.domain.testing.testImage
import com.starpiece.typen.document.model.domain.testing.testMedia
import com.starpiece.typen.document.CropRotationDrag
import com.starpiece.typen.document.ImageCropGeometry
import com.starpiece.typen.core.rendering.ColorSpaceHint
import com.starpiece.typen.core.rendering.RenderMediaContext
import com.starpiece.typen.core.rendering.RenderTarget
import com.starpiece.typen.core.rendering.ResolvedCropChrome
import com.starpiece.typen.core.rendering.image.cache.ImageBitmapCache
import com.starpiece.typen.core.rendering.image.cache.ScreenOriginal
import com.starpiece.typen.core.rendering.testing.CropPreviewInputs
import com.starpiece.typen.core.testing.BaseTest
import io.mockk.every
import io.mockk.mockk
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.GraphicsMode
import kotlin.math.abs
import com.starpiece.typen.document.layout.domain.crop.DefaultImageCropGeometry
import com.starpiece.typen.document.Px

/**
 * [ImageRendererImpl] crop 그리기의 화소 결과 — committed 렌더(crop rect 가 source 에 대해 돈 crop · crop rect clip)와 crop 미리보기(두 단계 dim ·
 * 기운 source · crop 마크 뒤 원 · 회전 핸들 자리)를 실 Bitmap 에 그려 읽는다. 실 화소를 읽으므로 `@GraphicsMode(NATIVE)` 다.
 *
 * # 픽스처 (dpi 160 — 1 px = 5,715 EMU)
 *
 * - crop rect(bounds) = (40, 40)-(120, 120) px = (228,600, 228,600)-(685,800, 685,800) EMU. 중심 (80, 80).
 * - 그리는 Canvas 는 흰 바탕 300 × 300 에 (50, 50) 이동 — 아래 좌표는 모두 page-local px 이고 화소는 (+50, +50) 에서 읽는다.
 * - dim 바깥 사각형 (−50, −50)-(250, 250) — 그리는 Canvas 전체.
 *
 * # 기대 색 (손계산)
 *
 * - 2단계 dim(검정 alpha 128) 위 흰 바탕: 255 × (1 − 128/255) = 127 → (127, 127, 127).
 * - 1단계 dim(검정 alpha 51 = 0.2) 위 빨강: 255 × 0.8 = 204 → (204, 0, 0).
 * - 마크 뒤 원(흰 alpha 153 = 0.6) 위 1단계 dim 빨강: R = 255 × 0.6 + 204 × 0.4 = 234.6, G = B = 153 → (235, 153, 153).
 * - 회전 핸들 원 안: 흰 채우기 (255, 255, 255).
 *
 * # 45° source 기하 (손계산)
 *
 * 한 변 80 px 정사각 source 를 중심 (80, 80) 둘레로 45° 돌리면 `|x − 80| + |y − 80| ≤ 40√2 = 56.57` 인 마름모다. crop rect 는
 * grab 크기(80)에 맞춤 배율 1 / (cos 45° + sin 45°) = 0.7071 을 곱한 한 변 56.57 → (51.7, 51.7)-(108.3, 108.3).
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class ImageRendererImplCropPixelTest : BaseTest() {

    private val dpi = 160f
    private val shift = 50

    private val cropRect = RectEMU(Emu(228_600L), Emu(228_600L), Emu(685_800L), Emu(685_800L))

    private val chrome = ResolvedCropChrome(
        outlineStrokeWidthPx = Px(1.5f),
        markLengthPx = Px(16f),
        edgeMarkLengthPx = Px(28f),
        markThicknessPx = Px(3f),
        markBackdropRadiusPx = Px(14f)
    )

    private fun solidBitmap(color: Int, width: Int = 100, height: Int = 100): Bitmap =
        Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888).apply { eraseColor(color) }

    /** 왼쪽 절반 빨강 · 오른쪽 절반 파랑 100 × 100. */
    private fun halvesBitmap(): Bitmap = solidBitmap(Color.BLUE).apply {
        Canvas(this).drawRect(0f, 0f, 50f, 100f, Paint().apply { color = Color.RED })
    }

    private fun renderer(bitmap: Bitmap): ImageRendererImpl {
        val cache = mockk<ImageBitmapCache>()
        every { cache.get(any(), any()) } returns bitmap
        every { cache.screenOriginal(any(), any(), any()) } returns ScreenOriginal.Ready(bitmap)
        return ImageRendererImpl(imageBitmapCache = cache, cropGeometry = DefaultImageCropGeometry())
    }

    private fun mediaContext() = RenderMediaContext(
        target = RenderTarget.Screen,
        dpi = dpi,
        dirtyRect = null,
        reservedColor = ColorSpaceHint.SRGB,
        bodies = TestBodies.store
    )

    private fun element(bounds: RectEMU, crop: ImageCrop?, rotation: Float = 0f): ImageElement = testImage(
        id = ElementId("a"),
        bounds = bounds,
        zOrder = 0,
        media = testMedia("media/img-a.png"),
        mimeType = "image/png",
        transform = ElementTransform(rotation = rotation),
        style = ImageStyle(border = null, crop = crop)
    )

    /**
     * [cropRect] 크기 source 를 element 로컬에서 중심 둘레로 [degrees] 돌리고 crop rect 를 맞춘 element — crop rect 가 source 에
     * 대해 `−degrees` 돈 crop 평행사변형(element 회전은 0 — 로컬 배치만 본다).
     */
    private fun rotatedSourceElement(degrees: Double): ImageElement {
        val c = Math.cos(Math.toRadians(degrees))
        val s = Math.sin(Math.toRadians(degrees))
        val source = DefaultImageCropGeometry().sourcePlacement(cropRect, null).linearAbout(Vec2(457_200.0, 457_200.0), c, -s, s, c)
        val fitted = DefaultImageCropGeometry().fitCropRect(cropRect, source)
        return element(fitted, DefaultImageCropGeometry().cropFor(fitted, source))
    }

    private fun draw(block: (Canvas) -> Unit): Bitmap {
        val target = Bitmap.createBitmap(300, 300, Bitmap.Config.ARGB_8888).apply { eraseColor(Color.WHITE) }
        val canvas = Canvas(target)
        canvas.translate(shift.toFloat(), shift.toFloat())
        block(canvas)
        return target
    }

    private fun preview(element: ImageElement, bitmap: Bitmap, drag: CropRotationDrag? = null): Bitmap = draw { canvas ->
        renderer(bitmap).renderCropPreview(
            canvas, element, mediaContext(), chrome, CropPreviewInputs.handleChrome(), CropPreviewInputs.dim(), drag
        )
    }

    private fun committed(element: ImageElement, bitmap: Bitmap): Bitmap = draw { canvas ->
        renderer(bitmap).render(canvas, element, mediaContext())
    }

    private fun assertRgb(what: String, bitmap: Bitmap, x: Int, y: Int, r: Int, g: Int, b: Int) {
        val pixel = bitmap.getPixel(x + shift, y + shift)
        val actual = Triple(Color.red(pixel), Color.green(pixel), Color.blue(pixel))
        val near = abs(actual.first - r) <= 2 && abs(actual.second - g) <= 2 && abs(actual.third - b) <= 2
        assertWithMessage("$what ($x, $y) — 기대 ($r, $g, $b), 실제 $actual").that(near).isTrue()
    }

    // ==================== committed ====================

    @Test
    fun `committed — 축 정렬 crop 은 crop rect 에 source 의 가운데를 그린다`() {
        // crop (0.25..0.75) → source rect (0,0)-(160,160) px, 이미지 원본의 빨강 · 파랑 경계(x = 50/100)는 x = 80.
        val bitmap = committed(element(cropRect, ImageCrop(0.25f, 0.25f, 0.75f, 0.75f)), halvesBitmap())

        assertRgb("crop rect 왼쪽", bitmap, 60, 80, 255, 0, 0)
        assertRgb("crop rect 오른쪽", bitmap, 100, 80, 0, 0, 255)
        assertRgb("crop rect 밖", bitmap, 30, 80, 255, 255, 255)
    }

    @Test
    fun `committed — source 를 90도 돌린 crop 은 이미지 원본의 왼쪽이 위로 간다`() {
        // 시계 방향 90° — source 의 왼 변 중점 (40, 80) 이 (80, 40) 으로. 정사각이라 맞춤 배율 1(crop rect 그대로).
        val bitmap = committed(rotatedSourceElement(90.0), halvesBitmap())

        assertRgb("위쪽", bitmap, 80, 50, 255, 0, 0)
        assertRgb("아래쪽", bitmap, 80, 110, 0, 0, 255)
    }

    @Test
    fun `committed — source 를 45도 돌린 crop 은 crop rect 로 잘린다`() {
        val bitmap = committed(rotatedSourceElement(45.0), solidBitmap(Color.RED))

        assertRgb("crop rect 가운데", bitmap, 80, 80, 255, 0, 0)
        // (45, 80): 마름모 안(|dx| + |dy| = 35)이지만 crop rect (51.7..108.3) 밖 — clip 으로 그리지 않는다.
        assertRgb("마름모 안 · crop rect 밖", bitmap, 45, 80, 255, 255, 255)
    }

    // ==================== crop 미리보기 ====================

    @Test
    fun `미리보기 — source 밖은 2단계, source 안 crop rect 밖은 1단계, crop rect 안은 원색`() {
        val bitmap = preview(element(cropRect, ImageCrop(0.25f, 0.25f, 0.75f, 0.75f)), solidBitmap(Color.RED))

        assertRgb("source 밖", bitmap, 200, 80, 127, 127, 127)
        assertRgb("source 안 · crop rect 밖", bitmap, 140, 80, 204, 0, 0)
        assertRgb("crop rect 안", bitmap, 80, 80, 255, 0, 0)
    }

    @Test
    fun `미리보기 — 45도 source 는 마름모가 source 다`() {
        val bitmap = preview(rotatedSourceElement(45.0), solidBitmap(Color.RED))

        // (40, 40) 화소 중심 (40.5, 40.5): |dx| + |dy| = 79 > 56.57 — 원래 정사각 안이지만 마름모 밖.
        assertRgb("정사각 모서리 · 마름모 밖", bitmap, 40, 40, 127, 127, 127)
        // (80, 30): |dy| = 50 ≤ 56.57 — 원래 정사각 위(y < 40)지만 마름모 안, crop rect 밖.
        assertRgb("정사각 밖 · 마름모 안", bitmap, 80, 30, 204, 0, 0)
        assertRgb("crop rect 안", bitmap, 80, 80, 255, 0, 0)
    }

    @Test
    fun `미리보기 — crop 마크 뒤에 흰 반투명 원이 깔린다`() {
        val bitmap = preview(element(cropRect, ImageCrop(0.25f, 0.25f, 0.75f, 0.75f)), solidBitmap(Color.RED))

        // (46, 32): 왼 위 꼭짓점 (40, 40) 에서 10 — 원(반지름 14) 안, 마크(L 자) · 외곽선 밖, source 안 · crop rect 밖.
        assertRgb("마크 뒤 원", bitmap, 46, 32, 235, 153, 153)
    }

    @Test
    fun `미리보기 — 변 중점 막대는 원 지름만큼 길어 원 끝까지 검다`() {
        val bitmap = preview(element(cropRect, ImageCrop(0.25f, 0.25f, 0.75f, 0.75f)), solidBitmap(Color.RED))

        // 위 변 중점 (80, 40) 의 막대는 66 ~ 94(길이 28 = 원 지름). (92, 40) 은 중점에서 12 — 꼭짓점 팔 길이(16)의 반 8 을
        // 넘어 원(반지름 14) 안이고, 막대가 꼭짓점 길이였다면 흰 원 위였을 자리.
        assertRgb("막대 끝 가까이", bitmap, 92, 40, 0, 0, 0)
        assertRgb("막대 반대쪽 끝 가까이", bitmap, 68, 40, 0, 0, 0)
    }

    @Test
    fun `미리보기 — 회전 핸들은 crop rect 위 변 중앙 위 40 px 에 있다`() {
        val bitmap = preview(element(cropRect, ImageCrop(0.25f, 0.25f, 0.75f, 0.75f)), solidBitmap(Color.RED))

        assertRgb("회전 핸들 원 안", bitmap, 80, 0, 255, 255, 255)
    }

    @Test
    fun `미리보기 — 끄는 동안 회전 핸들은 grab 반지름 자리이고 element 회전을 따라 돈다`() {
        // crop rect 를 90° 돌린 element(회전 90) — grab 반높이 40 px + 오프셋 40 px = 반지름 80 의 로컬 자리 (80, 0) 이 element
        // 변환으로 시계 방향 90° → 중심 (80, 80) 의 오른쪽 (160, 80).
        val drag = CropRotationDrag(grabHalfHeightEmu = Emu(228_600L))
        val bitmap = preview(element(cropRect, ImageCrop(0.25f, 0.25f, 0.75f, 0.75f), rotation = 90f), solidBitmap(Color.RED), drag)

        assertRgb("돈 자리", bitmap, 160, 80, 255, 255, 255)
        assertRgb("정지 자리는 비었다", bitmap, 80, 0, 204, 0, 0)
    }
}
