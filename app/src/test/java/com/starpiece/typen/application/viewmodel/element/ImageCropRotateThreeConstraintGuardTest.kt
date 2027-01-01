package com.starpiece.typen.application.viewmodel.element

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Matrix
import com.starpiece.typen.document.ElementId
import com.starpiece.typen.document.Emu
import com.starpiece.typen.document.model.ImageElement
import com.starpiece.typen.document.ImageCrop
import com.starpiece.typen.document.ImageStyle
import com.starpiece.typen.document.ElementTransform
import com.starpiece.typen.document.RectEMU
import com.starpiece.typen.core.rendering.ColorSpaceHint
import com.starpiece.typen.core.rendering.RenderMediaContext
import com.starpiece.typen.core.rendering.RenderTarget
import com.starpiece.typen.core.rendering.ResolvedCropChrome
import com.starpiece.typen.core.rendering.image.cache.ImageBitmapCache
import com.starpiece.typen.core.rendering.image.cache.ScreenOriginal
import com.starpiece.typen.core.rendering.image.rendering.ImageRendererImpl
import com.starpiece.typen.core.rendering.testing.CropPreviewInputs
import com.starpiece.typen.core.rendering.testing.rendererWithBitmap
import com.starpiece.typen.core.testing.BaseTest
import io.mockk.every
import io.mockk.mockk
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import com.starpiece.typen.document.model.domain.testing.testMedia
import com.starpiece.typen.document.model.domain.testing.testImage
import com.starpiece.typen.document.model.domain.testing.TestBodies
import com.starpiece.typen.document.layout.domain.crop.DefaultImageCropGeometry
import com.starpiece.typen.document.Px

/**
 * crop×rotate 세 제약 동시 실 CTM 가드 (AC2) — D3 재설계의 세 제약을 실 [Matrix] 로 각각 측정한다.
 *
 * # 세 제약 (정적 단일 pivot 으로는 동시 불가 → pivot=`bounds.center` + 연속 δ baking)
 *
 * - **제약1 (본체 정지)**: crop rect 이동 프레임 사이에서 source 전체 본체가 화면상 정지.
 * - **제약2 (가시 중심 회전)**: 회전이 crop rect 중심(`bounds.center`)을 축으로 돈다.
 * - **제약3 (커밋 무점프)**: committed 렌더 pivot 이 `bounds.center` 라 프리뷰(동일 pivot)와 무점프.
 *
 * # semantics
 *
 * crop 이미지 pivot 은 crop rect 중심(`bounds.center`)으로 통일되어 있고, crop rect 중심 이동은
 * δ=(M−I)·(B(t).center−B₀.center) 로 offset 에 연속 baking 되어 세 제약이 동시에 성립한다. 구 규약(pivot=
 * source rect `F` 중심)에서는 off-center crop 에서 `F.center ≠ bounds.center` 이므로 (제약2·3) 회전·
 * 커밋 pivot 이 가시 중심이 아니고 (제약1) 은 F 중심 세션-불변에만 의존해 어긋난다.
 *
 * # oracle 원칙 (실 CTM, replica·pivot any() 금지)
 *
 * production [ImageRendererImpl.render] / [ImageRendererImpl.renderCropPreview] 가 Canvas 에 적용하는
 * translate/rotate/scale 인자를 그대로 포착해 Canvas 보편 합성 순서(translate→rotate→scale)로 실
 * [Matrix] 를 구성한다. pivot 값은 production 이 산출하며, 기대값은 **독립 손계산 pixel 리터럴**이다.
 *
 * # 회귀 검출 계약
 *
 * off-center crop(`F.center=(80,80) ≠ bounds.center=(48,64)`) fixture 로 목표 `bounds.center` pivot
 * 값과 구 규약 F 중심 값이 상이하므로, pivot 을 F 중심으로 회귀시키면 제약2/3 pivot 리터럴·회전 불변
 * 단언과 제약1 본체 규약값 단언이 모두 RED 로 검출된다.
 */
@RunWith(RobolectricTestRunner::class)
class ImageCropRotateThreeConstraintGuardTest : BaseTest() {

    private val dpi = 160f

    /** 본 파일의 오라클(pivot 3-제약)과 무관한 임의 crop chrome 리터럴 — 신설 필수 인자 배선만 확인. */
    private val cropChrome = ResolvedCropChrome(outlineStrokeWidthPx = Px(1.5f), markLengthPx = Px(16f), edgeMarkLengthPx = Px(28f), markThicknessPx = Px(3f), markBackdropRadiusPx = Px(14f))

    /** off-center crop — cw=ch=0.4, F.center ≠ bounds.center. */
    private val crop = ImageCrop(left = 0.1f, top = 0.2f, right = 0.5f, bottom = 0.6f)

    /** committed bounds (= crop rect) — pixel (16,32,80,96). */
    private val bounds = RectEMU(left = Emu(91_440L), top = Emu(182_880L), right = Emu(457_200L), bottom = Emu(548_640L))

    /** 독립 손계산 리터럴 — crop rect 중심(pixel). 목표 pivot. */
    private val bCenterPixelX = 48f
    private val bCenterPixelY = 64f

    /** 독립 손계산 리터럴 — source rect F 중심(pixel). 구 규약(기각) pivot / off-center 대조. */
    private val fCenterPixelX = 80f
    private val fCenterPixelY = 80f

    /** rotation 이 섞인 실 Matrix 사상이라 float 허용오차. */
    private val tol = 0.05f

    private val imageRebuilder = ImageElementRebuilder()

    private fun bitmap() = Bitmap.createBitmap(100, 80, Bitmap.Config.ARGB_8888)

    private fun rendererWithBitmap(): ImageRendererImpl {
        val cache = mockk<ImageBitmapCache>()
        val bitmap = bitmap()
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

    private fun element(
        crop: ImageCrop? = this.crop,
        bounds: RectEMU = this.bounds,
        transform: ElementTransform = ElementTransform(rotation = 30f, scaleX = 1.3f, scaleY = 0.7f)
    ): ImageElement = testImage(
        id = ElementId("crop-3c"),
        bounds = bounds,
        zOrder = 0,
        media = testMedia("media/img-crop-3c.png"),
        mimeType = "image/png",
        transform = transform,
        style = ImageStyle(border = null, crop = crop)
    )

    // ─────────────────────────────────────────────────────────────────────────
    // 실 CTM 포착 (CNJ/CEBF 와 동일 패턴 — production 산출 인자로 실 Matrix 합성)
    // ─────────────────────────────────────────────────────────────────────────

    private class CapturedCtm {
        var tx: Float? = null; var ty: Float? = null
        var rotDeg: Float? = null; var rotPx: Float? = null; var rotPy: Float? = null
        var scaleX: Float? = null; var scaleY: Float? = null; var scalePx: Float? = null; var scalePy: Float? = null

        fun toMatrix(): Matrix {
            val m = Matrix()
            tx?.let { m.setTranslate(it, ty!!) }
            rotDeg?.let { m.preRotate(it, rotPx!!, rotPy!!) }
            scaleX?.let { m.preScale(it, scaleY!!, scalePx!!, scalePy!!) }
            return m
        }
    }

    private fun captureCtm(render: (Canvas) -> Unit): CapturedCtm {
        val cap = CapturedCtm()
        val canvas = mockk<Canvas>(relaxed = true)
        every { canvas.translate(any(), any()) } answers { cap.tx = firstArg(); cap.ty = secondArg() }
        every { canvas.rotate(any(), any(), any()) } answers {
            cap.rotDeg = firstArg(); cap.rotPx = secondArg(); cap.rotPy = thirdArg()
        }
        every { canvas.scale(any(), any(), any(), any()) } answers {
            cap.scaleX = firstArg(); cap.scaleY = secondArg(); cap.scalePx = arg(2); cap.scalePy = arg(3)
        }
        render(canvas)
        return cap
    }

    private fun mapPoint(m: Matrix, x: Float, y: Float): FloatArray {
        val pts = floatArrayOf(x, y)
        m.mapPoints(pts)
        return pts
    }

    private fun maxDelta(a: FloatArray, b: FloatArray): Float {
        var mx = 0f
        for (i in a.indices) {
            val d = kotlin.math.abs(a[i] - b[i])
            if (d > mx) mx = d
        }
        return mx
    }

    // ─────────────────────────────────────────────────────────────────────────
    // 제약3 — committed 렌더 pivot == bounds.center (구 규약 F 중심 회귀 시 RED)
    // ─────────────────────────────────────────────────────────────────────────

    @Test
    fun `제약3 — committed 렌더 pivot 은 crop rect 중심(bounds_center)`() {
        val ctm = captureCtm { c -> rendererWithBitmap().render(c, element(), mediaContext()) }
        assertEquals("committed rotate pivot X == bounds.center", bCenterPixelX, ctm.rotPx!!, tol)
        assertEquals("committed rotate pivot Y == bounds.center", bCenterPixelY, ctm.rotPy!!, tol)
        assertEquals("committed scale pivot X == bounds.center", bCenterPixelX, ctm.scalePx!!, tol)
        assertEquals("committed scale pivot Y == bounds.center", bCenterPixelY, ctm.scalePy!!, tol)
        // fixture 판별력 — bounds.center ≠ F.center (off-center 확정, false-green 차단).
        assertTrue("fixture off-center", kotlin.math.abs(bCenterPixelX - fCenterPixelX) > tol)
    }

    // ─────────────────────────────────────────────────────────────────────────
    // 제약1(pivot 성분) — 프리뷰 pivot == bounds.center (pre-fix RED)
    // ─────────────────────────────────────────────────────────────────────────

    @Test
    fun `제약1 — crop 편집 프리뷰 pivot 은 crop rect 중심(bounds_center)`() {
        val ctm = captureCtm { c -> rendererWithBitmap().renderCropPreview(c, element(), mediaContext(), cropChrome, CropPreviewInputs.handleChrome(), CropPreviewInputs.dim(), null) }
        assertEquals("preview rotate pivot X == bounds.center", bCenterPixelX, ctm.rotPx!!, tol)
        assertEquals("preview rotate pivot Y == bounds.center", bCenterPixelY, ctm.rotPy!!, tol)
    }

    // ─────────────────────────────────────────────────────────────────────────
    // 제약2 — 가시 중심 회전: committed 가시 중심(bounds.center) 화면 위치가 회전각 무관 불변
    // ─────────────────────────────────────────────────────────────────────────

    @Test
    fun `제약2 — 회전각 30 60 에서 가시 중심(bounds_center)의 화면 위치가 불변 (offset 0 이면 == bounds_center)`() {
        val ctm30 = captureCtm { c ->
            rendererWithBitmap().render(c, element(transform = ElementTransform(rotation = 30f, scaleX = 1.3f, scaleY = 0.7f)), mediaContext())
        }
        val ctm60 = captureCtm { c ->
            rendererWithBitmap().render(c, element(transform = ElementTransform(rotation = 60f, scaleX = 1.3f, scaleY = 0.7f)), mediaContext())
        }

        val p30 = mapPoint(ctm30.toMatrix(), bCenterPixelX, bCenterPixelY)
        val p60 = mapPoint(ctm60.toMatrix(), bCenterPixelX, bCenterPixelY)

        // 회전 불변점 = 가시 중심 → 두 각도에서 동일 화면 위치.
        assertEquals("가시 중심 회전 불변 X (rot30↔rot60)", p30[0], p60[0], tol)
        assertEquals("가시 중심 회전 불변 Y (rot30↔rot60)", p30[1], p60[1], tol)
        // offset 0 → screen(bounds.center) == bounds.center pixel.
        assertEquals("가시 중심 화면 위치 == bounds.center X", bCenterPixelX, p30[0], tol)
        assertEquals("가시 중심 화면 위치 == bounds.center Y", bCenterPixelY, p30[1], tol)
    }

    // ─────────────────────────────────────────────────────────────────────────
    // 제약1(본체 정지) — crop rect 이동 2 프레임의 프리뷰 본체(F) 화면 코너가 bounds.center 규약값 불변
    //   (δ baking 필요 → pre-fix RED). + no-δ 양성대조(δ 없으면 bounds.center pivot 이 프레임마다 drift).
    // ─────────────────────────────────────────────────────────────────────────

    // 본체 정지 전용 프레임 — 세 프레임 모두 source rect → F=(0,0,914_400,914_400) (pixel 0,0,160,160).
    //   base(세션 시작)=frameA, 이동 프레임=frameB/frameC. (CEBF 와 동일 손계산.)
    private val bodyTransform = ElementTransform(rotation = 30f, scaleX = 1.3f, scaleY = 0.7f)
    private val frameABase = element(
        crop = ImageCrop(0.1f, 0.1f, 0.6f, 0.6f),
        bounds = RectEMU(Emu(91_440L), Emu(91_440L), Emu(548_640L), Emu(548_640L)), // px (16,16,96,96), center (56,56)
        transform = bodyTransform
    )
    private val frameBBounds = RectEMU(Emu(91_440L), Emu(91_440L), Emu(365_760L), Emu(365_760L)) // px (16,16,64,64), center (40,40)
    private val frameBCrop = ImageCrop(0.1f, 0.1f, 0.4f, 0.4f)
    private val frameCBounds = RectEMU(Emu(274_320L), Emu(274_320L), Emu(548_640L), Emu(548_640L)) // px (48,48,96,96), center (72,72)
    private val frameCCrop = ImageCrop(0.3f, 0.3f, 0.6f, 0.6f)

    /** 본체(F) pixel 4 코너 (0,0,160,160). */
    private val fCornersPixel = floatArrayOf(0f, 0f, 160f, 0f, 160f, 160f, 0f, 160f)

    /** frameA(세션 base) 가시 중심 pixel — 목표 본체 정지 규약의 불변점. */
    private val baseCenterPixelX = 56f
    private val baseCenterPixelY = 56f

    private fun previewBodyCorners(el: ImageElement): FloatArray {
        val ctm = captureCtm { c -> rendererWithBitmap().renderCropPreview(c, el, mediaContext(), cropChrome, CropPreviewInputs.handleChrome(), CropPreviewInputs.dim(), null) }
        val pts = fCornersPixel.copyOf()
        ctm.toMatrix().mapPoints(pts)
        return pts
    }

    @Test
    fun `제약1 — crop rect 이동 프레임의 프리뷰 본체가 bounds_center 규약(base 중심)으로 정지`() {
        // 프로덕션 rebuildCropped 로 두 이동 프레임 ephemeral 산출(δ baking 이 여기서 발생해야 함).
        val ephemeralB = imageRebuilder.rebuildCropped(frameABase, frameBBounds, frameBCrop)
        val ephemeralC = imageRebuilder.rebuildCropped(frameABase, frameCBounds, frameCCrop)

        val bodyB = previewBodyCorners(ephemeralB)
        val bodyC = previewBodyCorners(ephemeralC)

        // 목표 본체 정지 규약값 — pivot=base 가시 중심(56,56), offset₀=0 인 독립 Matrix 로 F 코너 사상.
        //   δ baking 후 두 프레임 CTM 이 이 규약값으로 수렴 → 본체 정지(== base 중심 규약).
        val expected = Matrix().apply {
            setTranslate(0f, 0f)
            preRotate(bodyTransform.rotation, baseCenterPixelX, baseCenterPixelY)
            preScale(bodyTransform.scaleX, bodyTransform.scaleY, baseCenterPixelX, baseCenterPixelY)
        }
        val expectedCorners = fCornersPixel.copyOf().also { expected.mapPoints(it) }

        for (i in expectedCorners.indices) {
            assertEquals(
                "본체 코너 index=$i: frameB 프리뷰가 base 중심 규약값과 불일치(δ baking 누락 = 본체 밀림)",
                expectedCorners[i], bodyB[i], tol
            )
            assertEquals(
                "본체 코너 index=$i: frameC 프리뷰가 base 중심 규약값과 불일치(δ baking 누락 = 본체 밀림)",
                expectedCorners[i], bodyC[i], tol
            )
        }
    }

    @Test
    fun `제약1 양성대조 — δ 없이 bounds_center pivot 만 쓰면 프레임마다 본체가 drift (δ 필요성 입증)`() {
        // δ 미적용 = offset₀(0) 유지 + pivot=각 프레임 bounds.center. 두 프레임 CTM 이 서로 다른 pivot
        //   (frameB center 40,40 vs frameC center 72,72)이라 본체(F) 코너가 프레임 간 실제로 어긋난다.
        val noDeltaB = Matrix().apply {
            setTranslate(0f, 0f)
            preRotate(bodyTransform.rotation, 40f, 40f)
            preScale(bodyTransform.scaleX, bodyTransform.scaleY, 40f, 40f)
        }
        val noDeltaC = Matrix().apply {
            setTranslate(0f, 0f)
            preRotate(bodyTransform.rotation, 72f, 72f)
            preScale(bodyTransform.scaleX, bodyTransform.scaleY, 72f, 72f)
        }
        val cornersB = fCornersPixel.copyOf().also { noDeltaB.mapPoints(it) }
        val cornersC = fCornersPixel.copyOf().also { noDeltaC.mapPoints(it) }

        assertTrue(
            "δ 없는 bounds.center pivot 은 프레임 간 본체 drift 가 있어야 함(δ baking 정당성). maxDelta=${maxDelta(cornersB, cornersC)}",
            maxDelta(cornersB, cornersC) > tol
        )
    }
}
