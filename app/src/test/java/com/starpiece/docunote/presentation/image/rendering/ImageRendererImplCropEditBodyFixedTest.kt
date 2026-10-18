package com.starpiece.docunote.presentation.image.rendering

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Matrix
import com.starpiece.docunote.BaseTest
import com.starpiece.docunote.application.viewmodel.element.ImageCropGeometry
import com.starpiece.docunote.domain.document.model.ElementId
import com.starpiece.docunote.domain.document.model.ImageElement
import com.starpiece.docunote.domain.image.model.ImageCrop
import com.starpiece.docunote.domain.image.model.ImageStyle
import com.starpiece.docunote.domain.layout.CoordinateSystem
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
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import com.starpiece.docunote.presentation.rendering.fixtures.CropPreviewInputs
import com.starpiece.docunote.testMedia
import com.starpiece.docunote.testImage
import com.starpiece.docunote.TestBodies

/**
 * 버그 X(본체 정지) 재발방지 가드 (AC2 제약1) — crop 편집-중 프리뷰([ImageRendererImpl.renderCropPreview])
 * 의 이미지 **본체(source rect F)** 가 crop rect(핸들) 이동 프레임 사이에서 **화면 좌표 불변**임을
 * 실 [Matrix] 로 측정한다.
 *
 * # 근본 기하 (가시 중심 pivot + 연속 보상 병진 δ)
 *
 * crop 편집 중 pivot 은 crop rect 중심(`element.bounds.center`)이며, crop rect 가 프레임마다 이동하면
 * pivot `c(t)` 도 이동한다. pivot 만 이동하고 offset 이 그대로면 비-항등 CTM 이 프레임마다 달라져 본체가
 * 밀린다(버그 X). 이를 막기 위해 crop 편집은 crop rect 중심 이동분을 **연속 보상 병진 δ** 로 흡수한다:
 *
 * ```
 * δ(t)      = (M − I)·(c(t) − c₀)          (M = R_θ·S 선형부, c₀ = base bounds 중심)
 * offset(t) = offset₀ + δ(t)               (ephemeral transform.offset 에 baking)
 * CTM_t(x)  = M·x + offset(t) + (I − M)·c(t) = M·x + offset₀ + (I − M)·c₀   ← t 무관
 * ```
 *
 * 즉 pivot 이동(`c(t)`)을 offset 보상(`δ(t)`)이 정확히 상쇄해 source rect F 가 **t 무관 화면 영역**
 * 에 사상 → 소스 본체 정지, crop rect(핸들)만 이동. 본 가드는 이 상쇄를 실 CTM 으로 봉인한다.
 *
 * # oracle 원칙 (실 CTM, replica·pivot any() 금지, dst=F 만 읽지 말 것)
 *
 * - 각 프레임 ephemeral element 는 **baked offset**(`offset₀ + δ(t)`, 독립 손계산 helper [bakedOffset]
 *   로 구성)을 갖는다. δ 는 **픽스처 입력**이며(production `rebuildCropped` 의 δ 연속 baking 은
 *   `ImageCropMultiSessionNoDriftTest` 가 실 `rebuildCropped` 로 관통 봉인), 본 가드가 실측하는 production
 *   변수는 [renderCropPreview] 의 **pivot 선택**이다.
 * - production [ImageRendererImpl.renderCropPreview] 를 3 프레임에서 **실제 호출**하고, Canvas 에 적용한
 *   `translate` / `rotate` / `scale` 인자를 포착해 보편 합성 순서(translate → rotate → scale)로 실
 *   [android.graphics.Matrix] 를 구성한다. pivot 값은 production 이 산출한다(pivot `any()` / 재유도 금지).
 * - **주 teeth 1**: 각 프레임 pivot(rotate/scale 의 (px,py)) == **그 프레임 bounds 중심**(독립 리터럴,
 *   Frame A (56,56) / B (40,40) / C (72,72))을 봉인 — 구 규약 F 중심(80,80)으로 회귀하면 RED.
 * - **주 teeth 2**: 본체(F) pixel 4 코너를 프레임별 실 CTM 으로 [Matrix.mapPoints] 한 화면 좌표가 세
 *   프레임 모두 **동일**(baked δ + bounds 중심 pivot 상쇄)함을 봉인 — F 중심 pivot(offset 만 변동)으로
 *   회귀하면 본체가 밀려 RED.
 * - **양성대조 1 (no-δ drift)**: 동일 bounds 중심 pivot 이지만 offset₀(δ 미적용) 손구성 Matrix 로 본체를
 *   사상하면 프레임 간 **달라짐**을 단언 — δ 가 상쇄에 load-bearing 함을 입증(δ 를 뺀 순진 구성은 drift).
 * - **양성대조 2 (crop rect 이동)**: 실 CTM 으로 crop rect(핸들) 코너를 사상한 화면 좌표는 프레임 간 실제
 *   이동 — 픽스처가 crop rect 를 실제 이동시켰음을 증명(정지 픽스처 false-green 차단).
 *
 * # 픽스처 (비-항등 transform + F 불변 + crop rect 이동 + baked δ)
 *
 * identity transform 은 [CanvasTransformHelper.withElementTransform] 이 matrix 를 skip 하므로 버그 X
 * 미재현 — 픽스처는 **반드시** 비-항등 transform 이어야 한다(버그 X 는 사전 resize/rotate 된 비-항등
 * 이미지에서만 발현한다).
 *
 * - dpi = 160 → 914,400 EMU = 1 inch = 160 px.
 * - source rect F = RectEMU(0, 0, 914_400, 914_400) → pixel (0, 0, 160, 160). 세 프레임 모두
 *   `sourcePlacement(bounds, crop)` 의 사각형 == F (pre-condition 테스트로 실측) — F 세션-불변 모사.
 * - 선형부 transform = rotation 30°, scaleX 1.3, scaleY 0.7. base(Frame A) offset₀ = 0.
 * - 3 프레임 crop rect(F 안 부분영역, 이동) + baked δ:
 *   * Frame A(base): crop=(0.1,0.1,0.6,0.6) → bounds pixel (16,16,96,96), 중심 (56,56), offset 0.
 *   * Frame B: crop=(0.1,0.1,0.4,0.4) → bounds pixel (16,16,64,64), 중심 (40,40), offset δ_B (baked).
 *   * Frame C: crop=(0.3,0.3,0.6,0.6) → bounds pixel (48,48,96,96), 중심 (72,72), offset δ_C (baked).
 *   세 crop rect 는 모두 source rect 가 F=(0,0,914_400,914_400) 가 되도록 손계산 배치 → F 불변, 창만 이동.
 *
 * # 회귀 검출 계약 (AC2 제약1)
 *
 * [renderCropPreview] 는 pivot 을 crop rect 중심(`boundsEMU=element.bounds`)으로 산출하므로,
 * pivot=`c(t)` 가 baked δ 와 상쇄해 본체가 정지한다 → 주 teeth 1·2 GREEN. 구 규약(pivot=F 중심,
 * `boundsEMU=frame`)으로 회귀하면 본체 CTM = `M·x + offset(t) + (I−M)·F.center` 가 되어 offset(t)=
 * offset₀+δ(t) 의 프레임 변동이 상쇄되지 않아 본체가 밀리고(주 teeth 2 RED) pivot 도 F 중심(80,80)이라
 * 주 teeth 1 RED 로 검출된다.
 */
@RunWith(RobolectricTestRunner::class)
class ImageRendererImplCropEditBodyFixedTest : BaseTest() {

    private val dpi = 160f

    /** 본 파일의 오라클(본체 정지)과 무관한 임의 crop chrome 리터럴 — 신설 필수 인자 배선만 확인. */
    private val cropChrome = ResolvedCropChrome(outlineStrokeWidthPx = 1.5f, markLengthPx = 16f, edgeMarkLengthPx = 28f, markThicknessPx = 3f, markBackdropRadiusPx = 14f)

    /** 비-항등 선형부 (scale≠1 + rot≠0) — 버그 X 재현 전제. offset 은 프레임별 baked δ 로 주입. */
    private val rotationDeg = 30f
    private val scaleXf = 1.3f
    private val scaleYf = 0.7f

    /** 독립 손계산 리터럴 — 본체(F) pixel 4 코너(0,0,160,160). 세 프레임 mapPoints 대상(불변). */
    private val fCornersPixel = floatArrayOf(0f, 0f, 160f, 0f, 160f, 160f, 0f, 160f)

    /** 독립 손계산 리터럴 — 프레임별 bounds 중심(pixel). 새 규약 pivot(crop rect 중심). */
    private val aCenterPixel = floatArrayOf(56f, 56f)
    private val bCenterPixel = floatArrayOf(40f, 40f)
    private val cCenterPixel = floatArrayOf(72f, 72f)

    /**
     * baked δ helper — crop rect 중심 이동분 보상 병진 `δ = (M − I)·dc` (M = R_θ·S 선형부).
     *
     * 픽스처 **입력** 구성용(production 산출 오라클 아님) — base(Frame A) 중심 대비 dc(EMU)를 받아
     * ephemeral offset 에 baking 할 δ(EMU)를 산출한다. 본 helper 의 M 은 fixture 의 (rotation 30°,
     * scale 1.3/0.7) 과 동일한 독립 손산식이다.
     */
    private fun bakedOffset(dcxEmu: Long, dcyEmu: Long): ElementTransform {
        val rad = Math.toRadians(rotationDeg.toDouble())
        val cos = kotlin.math.cos(rad)
        val sin = kotlin.math.sin(rad)
        // M = R_θ · S (Scale 먼저, Rotate 나중 — ElementTransform.apply 순서와 동형).
        val m11 = cos * scaleXf; val m12 = -sin * scaleYf
        val m21 = sin * scaleXf; val m22 = cos * scaleYf
        // (M − I)·dc.
        val dx = (m11 - 1.0) * dcxEmu + m12 * dcyEmu
        val dy = m21 * dcxEmu + (m22 - 1.0) * dcyEmu
        return ElementTransform(
            offsetX = Math.round(dx),
            offsetY = Math.round(dy),
            rotation = rotationDeg,
            scaleX = scaleXf,
            scaleY = scaleYf
        )
    }

    /** base(Frame A) bounds 중심(EMU) = (320040, 320040). B/C dc = ±91440. */
    private val transformA = ElementTransform(rotation = rotationDeg, scaleX = scaleXf, scaleY = scaleYf)
    private val transformB = bakedOffset(-91_440L, -91_440L)  // dc_B = c_B − c_A = (228600−320040)
    private val transformC = bakedOffset(91_440L, 91_440L)    // dc_C = c_C − c_A = (411480−320040)

    private val bitmapWidth = 100
    private val bitmapHeight = 80

    private fun bitmap() = Bitmap.createBitmap(bitmapWidth, bitmapHeight, Bitmap.Config.ARGB_8888)

    private fun rendererWithBitmap(bitmap: Bitmap?): ImageRendererImpl {
        val cache = mockk<ImageBitmapCache>()
        every { cache.get(any(), any()) } returns bitmap
        every { cache.screenOriginal(any(), any(), any()) } returns (bitmap?.let { ScreenOriginal.Ready(it) } ?: ScreenOriginal.Undecodable)
        return ImageRendererImpl(imageBitmapCache = cache)
    }

    private fun mediaContext() = RenderMediaContext(
        target = RenderTarget.Screen,
        dpi = dpi,
        dirtyRect = null,
        reservedColor = ColorSpaceHint.SRGB,
        bodies = TestBodies.store
    )

    private fun element(crop: ImageCrop, bounds: RectEMU, transform: ElementTransform): ImageElement =
        testImage(
            id = ElementId("crop-edit"),
            bounds = bounds,
            zOrder = 0,
            media = testMedia("media/img-crop-edit.png"),
            mimeType = "image/png",
            transform = transform,
            style = ImageStyle(border = null, crop = crop)
        )

    // ─────────────────────────────────────────────────────────────────────────
    // 3 crop-drag 프레임 — F 세션-불변, crop rect(핸들) 이동. (bounds, crop) 독립 손계산 리터럴.
    //   각 (bounds, crop) 는 source rect → F=(0,0,914_400,914_400) 를 낳음(손계산: cw/ch, fullW/fullH,
    //   fullLeft/fullTop). 아래 pre-condition 테스트가 production sourcePlacement 로 이를 실측 검증한다.
    // ─────────────────────────────────────────────────────────────────────────

    private val frameA = element(
        crop = ImageCrop(0.1f, 0.1f, 0.6f, 0.6f),
        bounds = RectEMU(91_440L, 91_440L, 548_640L, 548_640L),  // pixel (16,16,96,96), 중심 (56,56)
        transform = transformA                                    // offset 0 (base)
    )
    private val frameB = element(
        crop = ImageCrop(0.1f, 0.1f, 0.4f, 0.4f),
        bounds = RectEMU(91_440L, 91_440L, 365_760L, 365_760L),  // pixel (16,16,64,64), 중심 (40,40)
        transform = transformB                                    // offset = δ_B (baked)
    )
    private val frameC = element(
        crop = ImageCrop(0.3f, 0.3f, 0.6f, 0.6f),
        bounds = RectEMU(274_320L, 274_320L, 548_640L, 548_640L), // pixel (48,48,96,96), 중심 (72,72)
        transform = transformC                                    // offset = δ_C (baked)
    )

    // ─────────────────────────────────────────────────────────────────────────
    // 실 CTM 포착 — production 이 산출한 translate/rotate/scale 인자로 실 Matrix 합성.
    //   pivot 값(rotate/scale 의 (px,py))은 production 이 산출하며, 테스트는 인자 값을 그대로 보관한다
    //   (재유도 없음). toMatrix() 가 Canvas 보편 합성 순서(translate → rotate → scale)로 실 Matrix 를 만든다.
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

    private fun capturePreviewCtm(el: ImageElement): CapturedCtm {
        val cap = CapturedCtm()
        val canvas = mockk<Canvas>(relaxed = true)
        every { canvas.translate(any(), any()) } answers { cap.tx = firstArg(); cap.ty = secondArg() }
        every { canvas.rotate(any(), any(), any()) } answers {
            cap.rotDeg = firstArg(); cap.rotPx = secondArg(); cap.rotPy = thirdArg()
        }
        every { canvas.scale(any(), any(), any(), any()) } answers {
            cap.scaleX = firstArg(); cap.scaleY = secondArg(); cap.scalePx = arg(2); cap.scalePy = arg(3)
        }
        rendererWithBitmap(bitmap()).renderCropPreview(canvas, el, mediaContext(), cropChrome, CropPreviewInputs.handleChrome(), CropPreviewInputs.dim(), null)
        return cap
    }

    /** [pixelCorners] 를 [m] 로 사상한 화면 좌표(8 float). */
    private fun map(m: Matrix, pixelCorners: FloatArray): FloatArray {
        val pts = pixelCorners.copyOf()
        m.mapPoints(pts)
        return pts
    }

    /** crop rect(bounds) pixel 4 코너. */
    private fun boundsCornersPixel(el: ImageElement): FloatArray {
        val l = CoordinateSystem.emuToPixel(el.bounds.left, dpi)
        val t = CoordinateSystem.emuToPixel(el.bounds.top, dpi)
        val r = CoordinateSystem.emuToPixel(el.bounds.right, dpi)
        val b = CoordinateSystem.emuToPixel(el.bounds.bottom, dpi)
        return floatArrayOf(l, t, r, t, r, b, l, b)
    }

    private fun maxDelta(a: FloatArray, b: FloatArray): Float {
        var m = 0f
        for (i in a.indices) {
            val d = kotlin.math.abs(a[i] - b[i])
            if (d > m) m = d
        }
        return m
    }

    // rotation 이 섞인 실 Matrix 사상이라 float 허용오차.
    private val tol = 0.05f

    // ─────────────────────────────────────────────────────────────────────────
    // 픽스처 pre-condition — 세 프레임 (bounds, crop) 가 production sourcePlacement 로 동일 F 를 낳음(F 세션-불변)
    // ─────────────────────────────────────────────────────────────────────────

    @Test
    fun `pre-condition — 세 crop-drag 프레임이 production sourcePlacement 로 동일 source rect F 를 낳는다`() {
        val expectedF = RectEMU(0L, 0L, 914_400L, 914_400L)
        for (el in listOf(frameA, frameB, frameC)) {
            val s = ImageCropGeometry.sourcePlacement(el.bounds, el.style.crop)
            val f = RectEMU(
                s.origin.x.toLong(), s.origin.y.toLong(),
                (s.origin.x + s.xAxis.x).toLong(), (s.origin.y + s.yAxis.y).toLong()
            )
            // EMU round 오차 ≤ 몇 EMU(dpi=160 에서 1 EMU ≈ 0.000175 px) → pixel tol 무해.
            assertNear("F.left", expectedF.left, f.left, 4L)
            assertNear("F.top", expectedF.top, f.top, 4L)
            assertNear("F.right", expectedF.right, f.right, 4L)
            assertNear("F.bottom", expectedF.bottom, f.bottom, 4L)
        }
    }

    private fun assertNear(msg: String, expected: Long, actual: Long, delta: Long) {
        assertTrue("$msg: expected≈$expected actual=$actual (Δ>$delta)", kotlin.math.abs(expected - actual) <= delta)
    }

    // ─────────────────────────────────────────────────────────────────────────
    // CEBF-1 — 가시 중심 pivot(주 teeth 1) + baked δ 본체 정지(주 teeth 2) + crop rect 이동 양성대조
    // ─────────────────────────────────────────────────────────────────────────

    @Test
    fun `CEBF-1 — bounds 중심 pivot + baked δ 로 3 프레임 본체 화면 코너 불변(핸들은 실제 이동)`() {
        val ctmA = capturePreviewCtm(frameA)
        val ctmB = capturePreviewCtm(frameB)
        val ctmC = capturePreviewCtm(frameC)

        // 주 teeth 1 — 각 프레임 pivot == 그 프레임 bounds 중심(crop rect 중심). 기각된 구 F 중심(80,80) 회귀 시 RED.
        assertEquals(aCenterPixel[0], ctmA.rotPx!!, tol); assertEquals(aCenterPixel[1], ctmA.rotPy!!, tol)
        assertEquals(bCenterPixel[0], ctmB.rotPx!!, tol); assertEquals(bCenterPixel[1], ctmB.rotPy!!, tol)
        assertEquals(cCenterPixel[0], ctmC.rotPx!!, tol); assertEquals(cCenterPixel[1], ctmC.rotPy!!, tol)
        assertEquals(aCenterPixel[0], ctmA.scalePx!!, tol); assertEquals(aCenterPixel[1], ctmA.scalePy!!, tol)
        assertEquals(bCenterPixel[0], ctmB.scalePx!!, tol); assertEquals(bCenterPixel[1], ctmB.scalePy!!, tol)
        assertEquals(cCenterPixel[0], ctmC.scalePx!!, tol); assertEquals(cCenterPixel[1], ctmC.scalePy!!, tol)

        // 주 teeth 2 — 본체(source rect F) 코너를 실 CTM 으로 사상한 화면 좌표가 세 프레임 모두 동일.
        //   baked δ(offset) 가 pivot 이동(c(t))을 정확히 상쇄 → 본체 정지.
        val bodyA = map(ctmA.toMatrix(), fCornersPixel)
        val bodyB = map(ctmB.toMatrix(), fCornersPixel)
        val bodyC = map(ctmC.toMatrix(), fCornersPixel)
        for (i in bodyA.indices) {
            assertEquals(
                "본체 코너 index=$i: Frame A↔B 화면 좌표 불일치(pivot 이동 미상쇄 = 버그 X 재발)",
                bodyA[i], bodyB[i], tol
            )
            assertEquals(
                "본체 코너 index=$i: Frame A↔C 화면 좌표 불일치(pivot 이동 미상쇄 = 버그 X 재발)",
                bodyA[i], bodyC[i], tol
            )
        }

        // 양성대조 2 — 동일 실 CTM 으로 crop rect(핸들) 코너를 사상한 화면 좌표는 프레임 간 실제 이동.
        //   (픽스처가 crop rect 를 실제 이동시켰음을 증명 → 정지 픽스처 false-green 차단.)
        val handleA = map(ctmA.toMatrix(), boundsCornersPixel(frameA))
        val handleB = map(ctmB.toMatrix(), boundsCornersPixel(frameB))
        val handleC = map(ctmC.toMatrix(), boundsCornersPixel(frameC))
        assertTrue(
            "crop rect 코너가 Frame A↔B 에서 이동하지 않음 — 픽스처 미가동(false-green 위험). maxDelta=${maxDelta(handleA, handleB)}",
            maxDelta(handleA, handleB) > tol
        )
        assertTrue(
            "crop rect 코너가 Frame B↔C 에서 이동하지 않음 — 픽스처 미가동(false-green 위험). maxDelta=${maxDelta(handleB, handleC)}",
            maxDelta(handleB, handleC) > tol
        )
    }

    // ─────────────────────────────────────────────────────────────────────────
    // CEBF-2 — 양성대조 1 (no-δ drift): δ 를 뺀 순진 구성(bounds 중심 pivot + offset₀=0)은 본체가 밀린다
    //          → δ 가 본체 정지에 load-bearing 함을 입증 (항상 GREEN 자기완결 대조)
    // ─────────────────────────────────────────────────────────────────────────

    @Test
    fun `CEBF-2 — no-δ(bounds 중심 pivot + offset0) 순진 구성은 본체가 프레임 간 이동(δ load-bearing)`() {
        // 각 프레임 bounds 중심 pivot 은 유지하되 δ 보상 offset 을 제거(offset₀=0)한 손구성 Matrix.
        //   CTM = M·x + 0 + (I−M)·c(t) → c(t) 가 프레임마다 달라 본체가 밀린다.
        val naiveA = handMatrix(aCenterPixel[0], aCenterPixel[1])
        val naiveB = handMatrix(bCenterPixel[0], bCenterPixel[1])
        val naiveC = handMatrix(cCenterPixel[0], cCenterPixel[1])

        val bodyA = map(naiveA, fCornersPixel)
        val bodyB = map(naiveB, fCornersPixel)
        val bodyC = map(naiveC, fCornersPixel)

        assertTrue(
            "no-δ 구성인데 본체가 Frame A↔B 에서 정지 — δ 미적용이 drift 를 못 만듦(픽스처 무의미). maxDelta=${maxDelta(bodyA, bodyB)}",
            maxDelta(bodyA, bodyB) > tol
        )
        assertTrue(
            "no-δ 구성인데 본체가 Frame A↔C 에서 정지 — δ 미적용이 drift 를 못 만듦(픽스처 무의미). maxDelta=${maxDelta(bodyA, bodyC)}",
            maxDelta(bodyA, bodyC) > tol
        )
    }

    /** offset₀=0(δ 미적용) + 지정 pivot 의 손구성 실 Matrix — Canvas 합성 순서(translate→rotate→scale). */
    private fun handMatrix(pivotX: Float, pivotY: Float): Matrix = Matrix().apply {
        setTranslate(0f, 0f)
        preRotate(rotationDeg, pivotX, pivotY)
        preScale(scaleXf, scaleYf, pivotX, pivotY)
    }
}
