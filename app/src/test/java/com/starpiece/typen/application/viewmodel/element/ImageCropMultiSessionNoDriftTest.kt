package com.starpiece.typen.application.viewmodel.element

import com.starpiece.typen.document.Emu
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Matrix
import com.starpiece.typen.document.ElementId
import com.starpiece.typen.document.model.ImageElement
import com.starpiece.typen.document.ImageCrop
import com.starpiece.typen.document.ImageStyle
import com.starpiece.typen.document.ElementTransform
import com.starpiece.typen.document.RectEMU
import com.starpiece.typen.document.ImageCropGeometry
import com.starpiece.typen.core.rendering.ColorSpaceHint
import com.starpiece.typen.core.rendering.RenderMediaContext
import com.starpiece.typen.core.rendering.RenderTarget
import com.starpiece.typen.core.rendering.ResolvedCropChrome
import com.starpiece.typen.core.rendering.image.cache.ImageBitmapCache
import com.starpiece.typen.core.rendering.image.cache.ScreenOriginal
import com.starpiece.typen.core.rendering.image.rendering.ImageRendererImpl
import com.starpiece.typen.core.rendering.testing.CropPreviewInputs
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
 * crop 다중 세션 무드리프트 + within-session 무점프 실 경로 가드 (AC2 제약1·제약3 / R6 / R7) —
 * production [ImageElementRebuilder.rebuildCropped] 의 δ 연속 baking 을 **두 연속 세션에 걸쳐 실제로
 * 구동**하고, 각 세션의 커밋 element 를 [ImageRendererImpl.render] / 편집 프리뷰를
 * [ImageRendererImpl.renderCropPreview] 로 렌더한 실 CTM 으로 본체(source rect F) 화면 위치를 측정한다.
 *
 * # 검증 축
 *
 * - **within-session 무점프 (제약3)**: 세션 내 프리뷰 마지막 프레임과 committed 첫 프레임은 동일 element
 *   (동일 pivot=`bounds.center`, 동일 baked offset)이므로 본체 F 가 동일 화면에 사상 — `render(E)` CTM 과
 *   `renderCropPreview(E)` CTM 이 본체를 같은 위치에 그린다.
 * - **다중 세션 무드리프트 (R6)**: 세션 2 는 세션 1 committed(E1, baked offset≠0)에서 재출발한다. δ 가
 *   세션 시작 중심 대비 상대량이라 불변량 `M·x + offset₀ + (I−M)·c₀` 가 세션 간 보존 → E0/E1/E2 가 모두
 *   본체 F 를 동일 화면 영역에 사상(누적 offset drift 0).
 * - **삼중결합 (R7)**: 픽스처가 legacy `scale≠1`(1.3/0.7) × `θ≠0`(30°) × off-center crop 을 결합한다. δ
 *   선형부가 `M = R_θ·S` 전체를 사용해야 보정이 정확 — scale 항 누락이면 본체가 밀린다.
 *
 * # oracle 원칙 (실 CTM, 실 rebuildCropped, replica·pivot any() 금지)
 *
 * δ 는 **production `rebuildCropped` 가 산출**한다(CEBF/CROP-3C 가 픽스처-입력 δ 로 pivot 선택을 검증하는
 * 것과 상보적 — 본 가드는 실 δ baking 경로를 관통한다). production 이 Canvas 에 적용한 translate/rotate/scale
 * 인자를 포착해 보편 합성 순서(translate → rotate → scale)로 실 [Matrix] 를 구성하고, 독립 손계산 F 코너
 * pixel 리터럴을 사상해 세 element 간 화면 좌표 동일성을 실측한다.
 *
 * # 양성대조 (δ load-bearing)
 *
 * 세션 1 커밋 element E1 의 baked offset 을 제거(offset₀=0)한 순진 구성은 pivot=`B1.center`(≠`B0.center`)만
 * 남아 본체 F 가 E0 대비 drift 한다 — δ baking 이 무드리프트에 load-bearing 함을 입증(δ 미적용 = 본체 밀림).
 */
@RunWith(RobolectricTestRunner::class)
class ImageCropMultiSessionNoDriftTest : BaseTest() {

    private val dpi = 160f

    /** 본 파일의 오라클(다중 세션 무드리프트)과 무관한 임의 crop chrome 리터럴 — 신설 필수 인자 배선만 확인. */
    private val cropChrome = ResolvedCropChrome(outlineStrokeWidthPx = Px(1.5f), markLengthPx = Px(16f), edgeMarkLengthPx = Px(28f), markThicknessPx = Px(3f), markBackdropRadiusPx = Px(14f))

    /** 비-항등 선형부 — legacy scale≠1 × θ≠0 (삼중결합 R7). */
    private val transform0 = ElementTransform(rotation = 30f, scaleX = 1.3f, scaleY = 0.7f)

    private val rebuilder = ImageElementRebuilder()

    /** 세션 base(committed) — off-center crop. bounds px (16,16,96,96), 중심 (56,56), offset 0. */
    private val crop0 = ImageCrop(0.1f, 0.1f, 0.6f, 0.6f)
    private val bounds0 = RectEMU(Emu(91_440L), Emu(91_440L), Emu(548_640L), Emu(548_640L))

    /** 세션 1 crop drag 종착 — bounds px (16,16,64,64), 중심 (40,40). source rect → F. */
    private val crop1 = ImageCrop(0.1f, 0.1f, 0.4f, 0.4f)
    private val bounds1 = RectEMU(Emu(91_440L), Emu(91_440L), Emu(365_760L), Emu(365_760L))

    /** 세션 2 crop drag 종착 — bounds px (48,48,80,80), 중심 (64,64). source rect → F. */
    private val crop2 = ImageCrop(0.3f, 0.3f, 0.5f, 0.5f)
    private val bounds2 = RectEMU(Emu(274_320L), Emu(274_320L), Emu(457_200L), Emu(457_200L))

    /** 독립 손계산 리터럴 — 본체(source rect F) pixel 4 코너 (0,0,160,160). */
    private val fCornersPixel = floatArrayOf(0f, 0f, 160f, 0f, 160f, 160f, 0f, 160f)

    /** 독립 손계산 리터럴 — B1 pixel 4 코너(세션 간 crop rect 이동 대조용). */
    private val bounds1CornersPixel = floatArrayOf(16f, 16f, 64f, 16f, 64f, 64f, 16f, 64f)
    private val bounds2CornersPixel = floatArrayOf(48f, 48f, 80f, 48f, 80f, 80f, 48f, 80f)

    /** rotation 이 섞인 실 Matrix 사상이라 float 허용오차. */
    private val tol = 0.05f

    private fun bitmap() = Bitmap.createBitmap(100, 80, Bitmap.Config.ARGB_8888)

    private fun renderer(): ImageRendererImpl {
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

    private fun baseElement(): ImageElement = testImage(
        id = ElementId("crop-multi"),
        bounds = bounds0,
        zOrder = 0,
        media = testMedia("media/img-crop-multi.png"),
        mimeType = "image/png",
        transform = transform0,
        style = ImageStyle(border = null, crop = crop0)
    )

    // ─────────────────────────────────────────────────────────────────────────
    // 실 CTM 포착 (CEBF/CROP-3C 와 동일 패턴 — production 산출 인자로 실 Matrix 합성)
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

    private fun capture(render: (Canvas) -> Unit): CapturedCtm {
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

    private fun committedBody(el: ImageElement): FloatArray {
        val ctm = capture { c -> renderer().render(c, el, mediaContext()) }
        return fCornersPixel.copyOf().also { ctm.toMatrix().mapPoints(it) }
    }

    private fun previewBody(el: ImageElement): FloatArray {
        val ctm = capture { c -> renderer().renderCropPreview(c, el, mediaContext(), cropChrome, CropPreviewInputs.handleChrome(), CropPreviewInputs.dim(), null) }
        return fCornersPixel.copyOf().also { ctm.toMatrix().mapPoints(it) }
    }

    private fun committedCorners(el: ImageElement, cornersPixel: FloatArray): FloatArray {
        val ctm = capture { c -> renderer().render(c, el, mediaContext()) }
        return cornersPixel.copyOf().also { ctm.toMatrix().mapPoints(it) }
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
    // 픽스처 pre-condition — 세 (bounds, crop) 가 production sourcePlacement 로 동일 source rect F 를 낳음
    // ─────────────────────────────────────────────────────────────────────────

    @Test
    fun `pre-condition — base + 두 세션 crop rect 가 동일 source rect F 를 낳는다`() {
        val expectedF = RectEMU(Emu(0L), Emu(0L), Emu(914_400L), Emu(914_400L))
        val pairs = listOf(bounds0 to crop0, bounds1 to crop1, bounds2 to crop2)
        for ((b, cr) in pairs) {
            val s = DefaultImageCropGeometry().sourcePlacement(b, cr)
            val f = RectEMU(
                Emu(s.origin.x.toLong()), Emu(s.origin.y.toLong()),
                Emu((s.origin.x + s.xAxis.x).toLong()), Emu((s.origin.y + s.yAxis.y).toLong())
            )
            assertTrue("F.left≈0 actual=${f.left}", kotlin.math.abs((f.left - expectedF.left).value) <= 4L)
            assertTrue("F.top≈0 actual=${f.top}", kotlin.math.abs((f.top - expectedF.top).value) <= 4L)
            assertTrue("F.right≈914400 actual=${f.right}", kotlin.math.abs((f.right - expectedF.right).value) <= 4L)
            assertTrue("F.bottom≈914400 actual=${f.bottom}", kotlin.math.abs((f.bottom - expectedF.bottom).value) <= 4L)
        }
    }

    // ─────────────────────────────────────────────────────────────────────────
    // 주 가드 — 두 세션 실 rebuildCropped δ baking 후 본체 F 화면 위치가 E0/E1/E2 · preview/committed 불변
    // ─────────────────────────────────────────────────────────────────────────

    @Test
    fun `두 세션 실 rebuildCropped δ baking 후 본체 F 화면 위치가 세션·프리뷰∕커밋 간 불변`() {
        val e0 = baseElement()
        // 세션 1: base=E0 → 커밋 E1 (δ baked, offset≠0).
        val e1 = rebuilder.rebuildCropped(e0, bounds1, crop1)
        // 세션 2: base=E1(committed) → 커밋 E2.
        val e2 = rebuilder.rebuildCropped(e1, bounds2, crop2)

        // baked offset≠0 — 세션 1 이 실제로 δ 를 offset 에 baking 했다(무의미 픽스처 방지).
        assertTrue(
            "E1 baked offset≠0 (δ baking 미발생). offset=(${e1.transform.offsetX},${e1.transform.offsetY})",
            e1.transform.offsetX.value != 0L || e1.transform.offsetY.value != 0L
        )
        assertTrue(
            "E2 baked offset≠0. offset=(${e2.transform.offsetX},${e2.transform.offsetY})",
            e2.transform.offsetX.value != 0L || e2.transform.offsetY.value != 0L
        )

        val bodyE0 = committedBody(e0)
        val bodyPreview1 = previewBody(e1)
        val bodyCommit1 = committedBody(e1)
        val bodyPreview2 = previewBody(e2)
        val bodyCommit2 = committedBody(e2)

        for (i in bodyE0.indices) {
            // within-session 무점프 — 프리뷰(E1)와 committed(E1) 본체 동일.
            assertEquals("세션1 preview↔committed 본체 코너 index=$i", bodyE0[i], bodyPreview1[i], tol)
            assertEquals("세션1 committed 본체 코너 index=$i (E0 대비)", bodyE0[i], bodyCommit1[i], tol)
            // 다중 세션 무드리프트 — 세션 2 프리뷰·committed 본체가 여전히 E0 규약값.
            assertEquals("세션2 preview 본체 코너 index=$i (무드리프트)", bodyE0[i], bodyPreview2[i], tol)
            assertEquals("세션2 committed 본체 코너 index=$i (무드리프트)", bodyE0[i], bodyCommit2[i], tol)
        }

        // 픽스처 가동 대조 — crop rect(bounds)은 세션 간 실제로 이동(정지 픽스처 false-green 차단).
        val win1 = committedCorners(e1, bounds1CornersPixel)
        val win2 = committedCorners(e2, bounds2CornersPixel)
        assertTrue(
            "crop rect 가 세션 간 이동하지 않음 — 픽스처 미가동. maxDelta=${maxDelta(win1, win2)}",
            maxDelta(win1, win2) > tol
        )
    }

    // ─────────────────────────────────────────────────────────────────────────
    // 양성대조 — 세션 1 커밋 E1 의 baked offset 을 제거하면 본체가 E0 대비 drift (δ load-bearing)
    // ─────────────────────────────────────────────────────────────────────────

    @Test
    fun `양성대조 — E1 baked offset 제거 시 본체가 E0 대비 drift (δ 무드리프트 방지 load-bearing)`() {
        val e0 = baseElement()
        val e1 = rebuilder.rebuildCropped(e0, bounds1, crop1)
        // δ 미적용 순진 구성 — bounds=B1(pivot=B1.center) 유지, offset 만 0 으로 리셋.
        val e1NoDelta = ImageElement(
            id = e1.id,
            bounds = e1.bounds,
            zOrder = e1.zOrder,
            body = e1.body,
            mimeType = e1.mimeType,
            lod = e1.lod,
            transform = e1.transform.copy(offsetX = Emu(0L), offsetY = Emu(0L)),
            style = e1.style
        )

        val bodyE0 = committedBody(e0)
        val bodyNoDelta = committedBody(e1NoDelta)

        assertTrue(
            "δ 미적용인데 본체가 E0 와 동일 — δ 가 drift 를 못 만듦(픽스처/보정 무의미). maxDelta=${maxDelta(bodyE0, bodyNoDelta)}",
            maxDelta(bodyE0, bodyNoDelta) > tol
        )
    }
}
