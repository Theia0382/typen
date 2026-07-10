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
import com.starpiece.docunote.presentation.rendering.ColorSpaceHint
import com.starpiece.docunote.presentation.rendering.RenderMediaContext
import com.starpiece.docunote.presentation.rendering.RenderTarget
import io.mockk.every
import io.mockk.mockk
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/**
 * 버그 X 재발방지 가드 (AC1 / AC4) — crop 편집-중 프리뷰([ImageRendererImpl.renderCropPreview])의
 * 이미지 **본체(full-source frame F)** 가 crop 창(핸들) 이동 프레임 사이에서 **화면 좌표 불변**임을
 * 실 [Matrix] 로 측정한다.
 *
 * # 근본 기하 (이동 pivot = 버그 X)
 *
 * crop 편집 중 매 프레임의 `crop()` 은 grab 스냅샷으로부터 F = `uncrop(base.bounds, base.crop)` 를
 * 산출하며 F 는 드래그 내내 **세션-불변**이다(transform 보존, bounds/crop 만 갱신). 편집 프리뷰가
 * transform pivot 을 F 중심(= [ImageCropGeometry.effectiveTransformPivot] 유도점)으로 쓰면, F 와
 * transform 이 불변이라 프리뷰 CTM 이 프레임 간 동일 → **비-항등 transform(scale≠1 / rot≠0) 이미지
 * 본체가 정지**한다.
 *
 * 버그(수정 전)는 프리뷰 pivot 이 편집-중 live crop 창(`element.bounds`) 중심이었다. crop 창이
 * 프레임마다 이동하면 pivot 이 함께 이동해 **비-항등 CTM 이 프레임마다 달라져 본체가 밀린다**
 * (확정된 근본 원인). F 중심 pivot 으로 옮겨야만 본체가 고정된다.
 *
 * # oracle 원칙 (실 CTM, replica·pivot any() 금지, dst=F 만 읽지 말 것)
 *
 * - production [ImageRendererImpl.renderCropPreview] 를 crop 창 3 프레임(F 불변, crop 창 이동)에서
 *   **실제 호출**한다.
 * - 각 프레임이 Canvas 에 적용한 `translate` / `rotate` / `scale` 인자를 그대로 포착해, Canvas 의
 *   보편 합성 순서(translate → rotate → scale)로 실 [android.graphics.Matrix] 를 구성한다. 테스트가
 *   아는 것은 합성 순서뿐이며 pivot 값은 production 이 산출한다(pivot `any()` / forward 산식 재유도 금지).
 *   합성된 CTM 을 직접 관측하는 대신 인자를 포착해 순서를 재구성하는 것은 production
 *   [CanvasTransformHelper.withElementTransform] 의 합성 순서(translate → rotate → scale, 단일 pivot)에
 *   앵커링된다 — 그 내부 합성 순서가 바뀌면 본 가드도 함께 갱신해야 한다.
 * - **본 단언**: 본체(full-source frame F) pixel 4 코너를 프레임별 실 CTM 으로 [Matrix.mapPoints] 하여
 *   화면 좌표를 대조 — 세 프레임 모두 **동일**(본체 정지). pivot 적용 CTM 을 실제로 관통해 사상하므로
 *   dst=F 만 읽는 self-fulfilling 이 아니다.
 * - **양성대조(false-green 차단)**: 동일 실 CTM 으로 crop 창(핸들) 코너를 사상한 화면 좌표는 프레임 간
 *   실제로 **달라짐**을 단언한다 — 픽스처가 crop 창을 실제 이동시켰음을 증명(정지 픽스처면 본 대조 실패).
 * - **보조 단언**: 각 프레임 pivot(rotate/scale 의 (px,py)) == F 중심 pixel (80,80). 진단용(보조),
 *   본 단언은 본체 코너 불변이다.
 *
 * # 픽스처 (비-항등 transform + F 불변 + crop 창 이동)
 *
 * identity transform 은 [CanvasTransformHelper.withElementTransform] 이 matrix 를 skip 하므로 버그 X
 * 미재현 — 픽스처는 **반드시** 비-항등 transform 이어야 한다(버그 X 는 사전 resize/rotate 된 비-항등
 * 이미지에서만 발현한다).
 *
 * - dpi = 160 → 914,400 EMU = 1 inch = 160 px.
 * - full-source frame F = RectEMU(0, 0, 914_400, 914_400) → pixel (0, 0, 160, 160), F 중심 pixel (80, 80).
 *   세 프레임 모두 `uncrop(bounds, crop)` == F (아래 손계산으로 검증됨) — F 세션-불변 모사.
 * - transform = rotation 30°, scaleX 1.3, scaleY 0.7 (offset 0) → 비-항등 확정.
 * - 3 프레임 crop 창(F 안 부분영역, 이동):
 *   * Frame A: crop=(0.1,0.1,0.6,0.6) → bounds pixel (16,16,96,96).
 *   * Frame B: crop=(0.1,0.1,0.4,0.4) → bounds pixel (16,16,64,64)  (우/하 핸들 안쪽 이동).
 *   * Frame C: crop=(0.3,0.3,0.6,0.6) → bounds pixel (48,48,96,96)  (좌/상 핸들 안쪽 이동).
 *   세 crop 창은 모두 `uncrop` 이 F=(0,0,914_400,914_400) 를 낳도록 손계산 배치 → F 불변, 창만 이동.
 *
 * # pre-fix RED 계약 (AC4)
 *
 * 프리뷰 pivot 이 편집-중 crop 창(`element.bounds`) 중심이면 세 프레임 CTM 이 서로 달라 본체 코너가
 * 이동해 본 가드가 RED 다. 프리뷰 pivot 을 F 중심([ImageRendererImpl.renderCropPreview] 의
 * `boundsEMU=frame`)으로 두면 세 프레임 pivot 이 F 중심(80,80)으로 고정돼 본체가 정지 → GREEN.
 * `boundsEMU` 를 `element.bounds` 로 바꾸면 이 가드가 RED 로 회귀를 포착한다.
 */
@RunWith(RobolectricTestRunner::class)
class ImageRendererImplCropEditBodyFixedTest : BaseTest() {

    private val dpi = 160f

    /** 비-항등 transform (scale≠1 + rot≠0, offset 0) — 버그 X 재현 전제(R8). */
    private val transform = ElementTransform(rotation = 30f, scaleX = 1.3f, scaleY = 0.7f)

    /** 독립 손계산 리터럴 — full-source frame F 중심(pixel). 세 프레임 공통 pivot(고정). */
    private val fCenterPixelX = 80f
    private val fCenterPixelY = 80f

    /** 독립 손계산 리터럴 — 본체(F) pixel 4 코너(0,0,160,160). 세 프레임 mapPoints 대상(불변). */
    private val fCornersPixel = floatArrayOf(0f, 0f, 160f, 0f, 160f, 160f, 0f, 160f)

    private val bitmapWidth = 100
    private val bitmapHeight = 80

    private fun bitmap() = Bitmap.createBitmap(bitmapWidth, bitmapHeight, Bitmap.Config.ARGB_8888)

    private fun rendererWithBitmap(bitmap: Bitmap?): ImageRendererImpl {
        val cache = mockk<ImageBitmapCache>()
        every { cache.get(any(), any()) } returns bitmap
        return ImageRendererImpl(imageBitmapCache = cache, dpi = dpi)
    }

    private fun mediaContext() = RenderMediaContext(
        target = RenderTarget.Screen,
        dpi = dpi,
        dirtyRect = null,
        clipBounds = null,
        reservedColor = ColorSpaceHint.SRGB
    )

    private fun element(crop: ImageCrop, bounds: RectEMU): ImageElement = ImageElement(
        id = ElementId("crop-edit"),
        bounds = bounds,
        zOrder = 0,
        referenceKey = "media/img-crop-edit.png",
        mimeType = "image/png",
        transform = transform,
        style = ImageStyle(border = null, crop = crop)
    )

    // ─────────────────────────────────────────────────────────────────────────
    // 3 crop-drag 프레임 — F 세션-불변, crop 창(핸들) 이동. (bounds, crop) 독립 손계산 리터럴.
    //   각 (bounds, crop) 는 uncrop → F=(0,0,914_400,914_400) 를 낳음(손계산: cw/ch, fullW/fullH,
    //   fullLeft/fullTop). 아래 pre-condition 테스트가 production uncrop 으로 이를 실측 검증한다.
    // ─────────────────────────────────────────────────────────────────────────

    private val frameA = element(
        crop = ImageCrop(0.1f, 0.1f, 0.6f, 0.6f),
        bounds = RectEMU(91_440L, 91_440L, 548_640L, 548_640L)   // pixel (16,16,96,96)
    )
    private val frameB = element(
        crop = ImageCrop(0.1f, 0.1f, 0.4f, 0.4f),
        bounds = RectEMU(91_440L, 91_440L, 365_760L, 365_760L)   // pixel (16,16,64,64)
    )
    private val frameC = element(
        crop = ImageCrop(0.3f, 0.3f, 0.6f, 0.6f),
        bounds = RectEMU(274_320L, 274_320L, 548_640L, 548_640L) // pixel (48,48,96,96)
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
        rendererWithBitmap(bitmap()).renderCropPreview(canvas, el, mediaContext())
        return cap
    }

    /** [pixelCorners] 를 [m] 로 사상한 화면 좌표(8 float). */
    private fun map(m: Matrix, pixelCorners: FloatArray): FloatArray {
        val pts = pixelCorners.copyOf()
        m.mapPoints(pts)
        return pts
    }

    /** crop 창(bounds) pixel 4 코너. */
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
    // 픽스처 pre-condition — 세 프레임 (bounds, crop) 가 production uncrop 으로 동일 F 를 낳음(F 세션-불변)
    // ─────────────────────────────────────────────────────────────────────────

    @Test
    fun `pre-condition — 세 crop-drag 프레임이 production uncrop 으로 동일 full-source frame F 를 낳는다`() {
        val expectedF = RectEMU(0L, 0L, 914_400L, 914_400L)
        for (el in listOf(frameA, frameB, frameC)) {
            val f = ImageCropGeometry.uncrop(el.bounds, el.style.crop)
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
    // CEBF-1 — 본체 정지 + 양성대조(crop 창 이동): 편집-중 프리뷰 본체가 프레임 간 화면 좌표 불변,
    //          crop 창 코너는 프레임 간 실제 이동 (실 CTM)
    // ─────────────────────────────────────────────────────────────────────────

    @Test
    fun `CEBF-1 — 비-항등 transform 이미지의 crop 창 이동 3 프레임에서 본체 화면 코너 불변(핸들은 실제 이동)`() {
        val ctmA = capturePreviewCtm(frameA)
        val ctmB = capturePreviewCtm(frameB)
        val ctmC = capturePreviewCtm(frameC)

        // 보조 단언 — 세 프레임 pivot 모두 F 중심(80,80). (진단용 보조, AC1 보조.)
        for (c in listOf(ctmA, ctmB, ctmC)) {
            assertEquals(fCenterPixelX, c.rotPx!!, tol)
            assertEquals(fCenterPixelY, c.rotPy!!, tol)
            assertEquals(fCenterPixelX, c.scalePx!!, tol)
            assertEquals(fCenterPixelY, c.scalePy!!, tol)
        }

        // 본 단언 — 본체(full-source frame F) 코너를 실 CTM 으로 사상한 화면 좌표가 세 프레임 모두 동일.
        val bodyA = map(ctmA.toMatrix(), fCornersPixel)
        val bodyB = map(ctmB.toMatrix(), fCornersPixel)
        val bodyC = map(ctmC.toMatrix(), fCornersPixel)
        for (i in bodyA.indices) {
            assertEquals(
                "본체 코너 index=$i: Frame A↔B 화면 좌표 불일치(이동 pivot = 버그 X 재발)",
                bodyA[i], bodyB[i], tol
            )
            assertEquals(
                "본체 코너 index=$i: Frame A↔C 화면 좌표 불일치(이동 pivot = 버그 X 재발)",
                bodyA[i], bodyC[i], tol
            )
        }

        // 양성대조 — 동일 실 CTM 으로 crop 창(핸들) 코너를 사상한 화면 좌표는 프레임 간 실제 이동.
        //   (픽스처가 crop 창을 실제 이동시켰음을 증명 → 정지 픽스처 false-green 차단.)
        val handleA = map(ctmA.toMatrix(), boundsCornersPixel(frameA))
        val handleB = map(ctmB.toMatrix(), boundsCornersPixel(frameB))
        val handleC = map(ctmC.toMatrix(), boundsCornersPixel(frameC))
        assertTrue(
            "crop 창 코너가 Frame A↔B 에서 이동하지 않음 — 픽스처 미가동(false-green 위험). maxDelta=${maxDelta(handleA, handleB)}",
            maxDelta(handleA, handleB) > tol
        )
        assertTrue(
            "crop 창 코너가 Frame B↔C 에서 이동하지 않음 — 픽스처 미가동(false-green 위험). maxDelta=${maxDelta(handleB, handleC)}",
            maxDelta(handleB, handleC) > tol
        )
    }
}
