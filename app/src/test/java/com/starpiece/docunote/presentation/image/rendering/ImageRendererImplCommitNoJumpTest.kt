package com.starpiece.docunote.presentation.image.rendering

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Matrix
import android.graphics.RectF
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
 * 커밋 pivot 규약 실측 (AC2 제약3) — crop 편집 프리뷰([ImageRendererImpl.renderCropPreview])와
 * committed 본체([ImageRendererImpl.render])가 **crop rect 중심(`bounds.center`)** 을 회전/스케일
 * pivot 으로 씀을 실 [Matrix] 로 측정한다.
 *
 * # 근본 기하 (가시 중심 pivot + 커밋 무점프)
 *
 * 편집 프리뷰는 source rect `F` 에 전체 소스를 그리고 crop rect(bounds)만 보이며, committed 본체는
 * crop 부분영역(src=crop sub-rect)을 dst=bounds 에 그린다. 두 경로의 crop 영역 픽셀 배치(pre-transform)는
 * 동일(bounds ⊂ F)하므로 **유일한 차이는 transform pivot** 이다. 새 규약(crop rect 중심 pivot)에서
 * 두 경로 모두 `pivot = bounds.center` 를 쓰므로 crop rect 코너가 **같은 화면 좌표**로 사상된다.
 *
 * 커밋 무점프 공식 `jump = (I − M)·(P_preview − P_committed)` 는 두 경로가 **같은 pivot `bounds.center`**
 * 를 쓰면 pivot 차 = 0 이라 구조적으로 0 이다. 따라서 "preview 코너 == committed 코너" 는 동일 pivot 하
 * **구조적 항진**이며, 본 테스트에서는 두 렌더 경로가 pivot 기저를 서로 다르게 발산하는 회귀를 막는
 * **future-regression guard** 로 역할한다. **주 teeth 는 절대 pivot 리터럴**(committed / preview pivot ==
 * `bounds.center`)이며, crop rect 중심 pivot 규약을 봉인한다 — 구 규약인 source rect `F`
 * 중심으로 회귀하면 이 절대 리터럴이 RED 로 검출한다.
 *
 * # oracle 원칙 (실 CTM 측정, replica·pivot any() 금지)
 *
 * - production [ImageRendererImpl.renderCropPreview] 와 [ImageRendererImpl.render] 를 **실제 호출**한다.
 * - 두 경로가 Canvas 에 적용하는 `translate` / `rotate` / `scale` 인자를 그대로 포착해, Canvas 의
 *   **보편 합성 순서**(translate → rotate → scale)로 실 [android.graphics.Matrix] 를 구성한다. 테스트가
 *   아는 것은 합성 순서뿐이며 pivot 값은 production 이 산출한다(pivot `any()` / forward 산식 재유도 금지).
 * - **주 teeth**: 포착된 pivot(rotate/scale 의 (px,py)) == `bounds.center`(독립 손계산 리터럴 (48,64)).
 * - **future-regression guard**: crop rect(bounds) pixel 코너를 두 Matrix 로 [Matrix.mapPoints] 하여 화면
 *   좌표를 대조 — preview 코너 == committed 코너(두 경로 pivot-basis 발산 방어).
 *
 * # 픽스처 (비-항등 transform + off-center crop, false-green 차단)
 *
 * pivot 오정합의 화면 영향 `(I − M)·(P_a − P_b)` 는 `M = I`(항등) 또는 `P_a = P_b`(F_c = B_c, 정중앙
 * crop)에서 0 이 되어 pivot 오정합조차 통과시키는 false-green 이 된다. 따라서 픽스처는 **반드시** 비-항등
 * transform(scale≠1 또는 rot≠0) + off-center crop(F_c ≠ B_c) 이어야 한다.
 *
 * - dpi = 160 → 914,400 EMU = 1 inch = 160 px.
 * - crop = (0.1, 0.2, 0.5, 0.6) → cw = ch = 0.4 (정중앙 아님).
 * - committed bounds = RectEMU(91_440, 182_880, 457_200, 548_640) → pixel (16, 32, 80, 96),
 *   B_c(pixel) = (48, 64) ← **새 규약 pivot**.
 * - source rect → F = (0, 0, 914_400, 914_400) → pixel (0, 0, 160, 160), F_c(pixel) = (80, 80) ← 구 규약 pivot.
 *   F_c ≠ B_c 이므로 off-center 확정.
 * - transform = rotation 30°, scaleX 1.3, scaleY 0.7 (offset 0) → 비-항등 확정.
 *
 * # 비회귀 스윕 참조 (본 테스트 밖 기존 커버리지)
 *
 * - crop 세션당 단일 ReplaceOverlay 커밋 + dispatch == 현 ephemeral : `ElementTransformControllerCropTest`.
 * - crop 직렬화 roundtrip 보존(bounds/crop/transform) : `ShapeImageElementRoundTripTest`.
 * - 3 committed 매체(Editor / PDF / Thumbnail) crop src Rect 동등 : `ImageRendererImplCropClipTest`.
 * - 실 `rebuildCropped` δ 연속 baking 다중세션 무드리프트 + 편집-중 본체 정지 : `ImageCropMultiSessionNoDriftTest`.
 * 본 테스트(단일 element)는 프리뷰·committed 가 같은 `bounds.center` pivot 을 쓰는지를 실 Matrix 로
 * 봉인한다(pivot-SSoT 정합). 편집 세션의 δ 연속 baking 무점프·무드리프트는 위 두 가드에 위임한다.
 */
@RunWith(RobolectricTestRunner::class)
class ImageRendererImplCommitNoJumpTest : BaseTest() {

    private val dpi = 160f

    /** 본 파일의 오라클(pivot 정합)과 무관한 임의 crop chrome 리터럴 — 신설 필수 인자 배선만 확인. */
    private val cropChrome = ResolvedCropChrome(outlineStrokeWidthPx = 1.5f, markLengthPx = 16f, edgeMarkLengthPx = 28f, markThicknessPx = 3f, markBackdropRadiusPx = 14f)

    /** off-center crop (cw = ch = 0.4, 정중앙 아님). */
    private val crop = ImageCrop(left = 0.1f, top = 0.2f, right = 0.5f, bottom = 0.6f)

    /** committed bounds (= crop rect) — pixel (16, 32, 80, 96). */
    private val bounds = RectEMU(left = 91_440L, top = 182_880L, right = 457_200L, bottom = 548_640L)

    /** 비-항등 transform (scale≠1 + rot≠0). */
    private val transform = ElementTransform(rotation = 30f, scaleX = 1.3f, scaleY = 0.7f)

    /** 독립 손계산 리터럴 — crop rect(bounds) pixel. */
    private val boundsPixel = RectF(16f, 32f, 80f, 96f)

    /** 독립 손계산 리터럴 — source rect F 중심(pixel). 구 규약 pivot / 양성대조. */
    private val fCenterPixelX = 80f
    private val fCenterPixelY = 80f

    /** 독립 손계산 리터럴 — bounds 중심(pixel). **새 규약 pivot**(crop rect 중심). */
    private val bCenterPixelX = 48f
    private val bCenterPixelY = 64f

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

    private fun element(
        crop: ImageCrop? = this.crop,
        bounds: RectEMU = this.bounds,
        transform: ElementTransform = this.transform,
        id: String = "a"
    ): ImageElement = testImage(
        id = ElementId(id),
        bounds = bounds,
        zOrder = 0,
        media = testMedia("media/img-$id.png"),
        mimeType = "image/png",
        transform = transform,
        style = ImageStyle(border = null, crop = crop)
    )

    // ─────────────────────────────────────────────────────────────────────────
    // 실 CTM 포착 — production 이 산출한 translate/rotate/scale 인자로 실 Matrix 합성
    // ─────────────────────────────────────────────────────────────────────────

    /**
     * production 렌더가 Canvas 에 적용한 아핀 인자 포착.
     *
     * pivot 값(rotate/scale 의 (px, py))은 production 이 산출하며, 테스트는 인자 값을 그대로 보관한다
     * (재유도 없음). [toMatrix] 가 Canvas 보편 합성 순서(translate → rotate → scale)로 실 Matrix 를
     * 만든다.
     */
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

    /** crop rect(bounds) pixel 의 4 코너를 [m] 로 사상한 화면 좌표(8 float: x0,y0,x1,y1,...). */
    private fun mapCorners(m: Matrix): FloatArray {
        val pts = floatArrayOf(
            boundsPixel.left, boundsPixel.top,
            boundsPixel.right, boundsPixel.top,
            boundsPixel.right, boundsPixel.bottom,
            boundsPixel.left, boundsPixel.bottom
        )
        m.mapPoints(pts)
        return pts
    }

    // rotation 이 섞인 실 Matrix 사상이라 float 허용오차.
    private val tol = 0.05f

    // ─────────────────────────────────────────────────────────────────────────
    // CNJ-1 — 가시 중심 pivot(주 teeth) + preview==committed 코너 동일(future-regression guard)
    // ─────────────────────────────────────────────────────────────────────────

    @Test
    fun `CNJ-1 — 프리뷰·committed pivot 은 bounds 중심(crop rect 중심)이고 crop rect 코너가 동일`() {
        val renderer = rendererWithBitmap(bitmap())
        val el = element()

        val previewCtm = captureCtm { c -> renderer.renderCropPreview(c, el, mediaContext(), cropChrome, CropPreviewInputs.handleChrome(), CropPreviewInputs.dim(), null) }
        val committedCtm = captureCtm { c -> renderer.render(c, el, mediaContext()) }

        // 주 teeth — 두 경로 pivot 모두 bounds 중심(= (48,64)) 절대 리터럴. 기각된 구 F 중심(80,80) 회귀 시 RED.
        assertEquals(bCenterPixelX, previewCtm.rotPx!!, tol)
        assertEquals(bCenterPixelY, previewCtm.rotPy!!, tol)
        assertEquals(bCenterPixelX, committedCtm.rotPx!!, tol)
        assertEquals(bCenterPixelY, committedCtm.rotPy!!, tol)
        // scale pivot 도 동일 bounds 중심.
        assertEquals(bCenterPixelX, previewCtm.scalePx!!, tol)
        assertEquals(bCenterPixelY, previewCtm.scalePy!!, tol)
        assertEquals(bCenterPixelX, committedCtm.scalePx!!, tol)
        assertEquals(bCenterPixelY, committedCtm.scalePy!!, tol)

        // future-regression guard — 동일 pivot 하 crop rect 코너가 화면 좌표에서 동일(두 경로 pivot-basis
        // 발산 방어). 동일 pivot 이면 구조적 항진이므로 주 teeth 아님.
        val previewPts = mapCorners(previewCtm.toMatrix())
        val committedPts = mapCorners(committedCtm.toMatrix())
        for (i in previewPts.indices) {
            assertEquals(
                "crop rect 코너 index=$i 에서 프리뷰↔committed 화면 좌표 불일치(pivot-basis 발산)",
                previewPts[i], committedPts[i], tol
            )
        }
    }

    // ─────────────────────────────────────────────────────────────────────────
    // CNJ-2 — 양성대조: F 중심 pivot(구 규약/기각)은 off-center crop 에서 bounds 중심 pivot 과 어긋난다
    //         (픽스처 pivot-민감도 확인 — 정중앙 crop false-green 차단, 주 teeth 유의미성 입증)
    // ─────────────────────────────────────────────────────────────────────────

    @Test
    fun `CNJ-2 — F 중심 pivot(구 규약)은 off-center crop 에서 bounds 중심 pivot 과 어긋난다`() {
        val renderer = rendererWithBitmap(bitmap())
        val el = element()

        // 프리뷰가 포착한 translate/rotate/scale 인자(회전각·배율은 pivot 무관, offset 0)를 사용해,
        // pivot 만 다른 두 실 Matrix 를 손구성한다 — bounds 중심(새 규약) vs F 중심(구 규약).
        // production 이 현재 어느 pivot 을 쓰든 무관한 자기완결 픽스처-민감도 검정(양성대조 = 항상 GREEN).
        val previewCtm = captureCtm { c -> renderer.renderCropPreview(c, el, mediaContext(), cropChrome, CropPreviewInputs.handleChrome(), CropPreviewInputs.dim(), null) }

        val boundsCenter = Matrix().apply {
            setTranslate(previewCtm.tx!!, previewCtm.ty!!)
            preRotate(previewCtm.rotDeg!!, bCenterPixelX, bCenterPixelY)
            preScale(previewCtm.scaleX!!, previewCtm.scaleY!!, bCenterPixelX, bCenterPixelY)
        }
        val fCenter = Matrix().apply {
            setTranslate(previewCtm.tx!!, previewCtm.ty!!)
            preRotate(previewCtm.rotDeg!!, fCenterPixelX, fCenterPixelY)
            preScale(previewCtm.scaleX!!, previewCtm.scaleY!!, fCenterPixelX, fCenterPixelY)
        }
        val boundsCenterPts = mapCorners(boundsCenter)
        val fCenterPts = mapCorners(fCenter)

        // 적어도 한 코너는 tol 이상 어긋나야 한다 — off-center 픽스처가 pivot 오정합에 민감함을 확인.
        var maxDelta = 0f
        for (i in boundsCenterPts.indices) {
            val d = kotlin.math.abs(boundsCenterPts[i] - fCenterPts[i])
            if (d > maxDelta) maxDelta = d
        }
        assertTrue(
            "off-center 픽스처인데 bounds 중심 pivot 과 F 중심 pivot 결과가 동일 — 픽스처가 pivot-무감(false-green 위험). maxDelta=$maxDelta",
            maxDelta > tol
        )
    }

    // ─────────────────────────────────────────────────────────────────────────
    // CNJ-3 — crop=null 무회귀: F==bounds → pivot == bounds 중심, 프리뷰==committed
    // ─────────────────────────────────────────────────────────────────────────

    @Test
    fun `CNJ-3 — crop null 이면 F==bounds 라 pivot 은 bounds 중심이고 프리뷰와 committed 가 동일`() {
        val renderer = rendererWithBitmap(bitmap())
        // crop=null, bounds=1 inch square → F==bounds, 중심 pixel (80,80).
        val fullBounds = RectEMU(left = 0L, top = 0L, right = 914_400L, bottom = 914_400L)
        val el = element(crop = null, bounds = fullBounds)

        val previewCtm = captureCtm { c -> renderer.renderCropPreview(c, el, mediaContext(), cropChrome, CropPreviewInputs.handleChrome(), CropPreviewInputs.dim(), null) }
        val committedCtm = captureCtm { c -> renderer.render(c, el, mediaContext()) }

        // crop=null → pivot == bounds 중심 (80,80) — 비-crop 무회귀.
        assertEquals(80f, previewCtm.rotPx!!, tol)
        assertEquals(80f, previewCtm.rotPy!!, tol)
        assertEquals(80f, committedCtm.rotPx!!, tol)
        assertEquals(80f, committedCtm.rotPy!!, tol)

        // 프리뷰==committed (F==bounds 라 항상 무점프).
        val fullCornersPreview = floatArrayOf(0f, 0f, 160f, 0f, 160f, 160f, 0f, 160f)
        val fullCornersCommitted = fullCornersPreview.copyOf()
        previewCtm.toMatrix().mapPoints(fullCornersPreview)
        committedCtm.toMatrix().mapPoints(fullCornersCommitted)
        for (i in fullCornersPreview.indices) {
            assertEquals(fullCornersPreview[i], fullCornersCommitted[i], tol)
        }
    }

    // ─────────────────────────────────────────────────────────────────────────
    // CNJ-4 — committed CTM 의 3필드(bounds/crop/transform) 종속 (R1 SSoT 배제 검정)
    // ─────────────────────────────────────────────────────────────────────────

    /**
     * committed CTM 은 (bounds / crop / transform) 3 필드의 순수 함수다(pivot = `bounds.center`, draw
     * 대상 dst = bounds, src = crop sub-rect). 본 테스트는 그 3 필드를 고정한 채 렌더에 무관해야 하는
     * 필드(id / referenceKey)만 다르게 준 두 인스턴스의 committed CTM 코너가 동일함을 단언한다 — render 가
     * 3 필드 밖 4번째 필드에 의존하기 시작하면 이 테스트가 RED 로 포착한다(동일 인스턴스 항진명제 아님,
     * 무관-필드 배제 검정).
     *
     * R1 backward-compat 의 나머지 다리(=`.dnote` roundtrip 이 이 3 필드를 값-보존)는
     * [com.starpiece.docunote.data.serializer.dnote.ShapeImageElementRoundTripTest] 의 crop non-null
     * roundtrip 이 봉인한다. 두 다리(필드 보존 + CTM 의 3필드 종속)의 합성으로 재렌더 시각 delta = 0 이
     * 성립한다(마이그레이션 불요 — crop 은 feature 브랜치 미출시라 보존 대상 실 저장 crop 파일 ≈0). 본
     * 테스트는 실 직렬화 roundtrip 을 수행하지 않는다(그 책임은 위 roundtrip 테스트).
     */
    @Test
    fun `CNJ-4 — committed CTM 은 bounds∕crop∕transform 3필드에만 의존 (무관 필드 배제, R1 SSoT)`() {
        val renderer = rendererWithBitmap(bitmap())
        // {bounds, crop, transform} 동일, 렌더 무관 필드(id → referenceKey)만 상이.
        val original = element(id = "a")
        val other = element(id = "b")

        val originalPts = mapCorners(captureCtm { c -> renderer.render(c, original, mediaContext()) }.toMatrix())
        val otherPts = mapCorners(captureCtm { c -> renderer.render(c, other, mediaContext()) }.toMatrix())

        for (i in originalPts.indices) {
            assertEquals(
                "committed CTM 이 bounds/crop/transform 밖 필드(id/referenceKey)에 의존 index=$i (R1 SSoT 위반)",
                originalPts[i], otherPts[i], tol
            )
        }
    }
}
