package com.starpiece.typen.application.viewmodel.element

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Matrix
import com.starpiece.typen.application.viewmodel.EditorViewModel
import com.starpiece.typen.document.Emu
import com.starpiece.typen.document.model.Document
import com.starpiece.typen.document.ElementId
import com.starpiece.typen.document.model.ImageElement
import com.starpiece.typen.document.model.Page
import com.starpiece.typen.document.PageId
import com.starpiece.typen.document.PageSettings
import com.starpiece.typen.document.model.PermanentPage
import com.starpiece.typen.document.HandlePosition
import com.starpiece.typen.core.rendering.ColorSpaceHint
import com.starpiece.typen.core.rendering.RenderMediaContext
import com.starpiece.typen.core.rendering.RenderTarget
import com.starpiece.typen.core.rendering.ResolvedCropChrome
import com.starpiece.typen.core.rendering.image.cache.ImageBitmapCache
import com.starpiece.typen.core.rendering.image.cache.ScreenOriginal
import com.starpiece.typen.core.rendering.image.rendering.ImageRendererImpl
import com.starpiece.typen.core.rendering.testing.CropPreviewInputs
import com.starpiece.typen.core.testing.BaseTest
import com.starpiece.typen.domain.editor.EditorCommand
import com.starpiece.typen.document.ImageCrop
import com.starpiece.typen.document.ImageStyle
import com.starpiece.typen.document.ElementTransform
import com.starpiece.typen.document.PointEMU
import com.starpiece.typen.document.RectEMU
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import com.starpiece.typen.document.model.domain.testing.testMedia
import com.starpiece.typen.document.model.domain.testing.testImage
import com.starpiece.typen.document.model.domain.testing.TestBodies
import com.starpiece.typen.document.layout.domain.DefaultElementPagePlacement
import com.starpiece.typen.document.layout.domain.crop.DefaultImageCropGeometry
import com.starpiece.typen.document.Px

/**
 * crop 커밋 관통 fused end-to-end 무점프 가드 (AC2 제약3, within-session) — `enterCropMode →
 * beginTransform → crop(핸들 드래그) → commitCrop → dispatch → committed render` 를 **단일
 * Robolectric 세션**으로 실 경로 관통해, "편집 마지막 프리뷰 본체 CTM == 커밋 첫 렌더 본체 CTM"
 * (within-session 무점프)을 실 커밋 경로로 단언한다.
 *
 * # 봉인하는 seam (합성 커버가 명시 단언하지 못한 마지막 이음매)
 *
 * `ImageCropRotateThreeConstraintGuardTest` / `ImageCropMultiSessionNoDriftTest` 는 production
 * `rebuildCropped` 를 **직접 호출**해 ephemeral 을 만들고, `ImageRendererImplCommitNoJumpTest` /
 * `ElementTransformControllerCropTest` 는 각각 pivot 리터럴·dispatch 를 조각으로 검증한다. 이들의
 * 합성으로 "commitCrop 이 dispatch 하는 element 가 편집 중 renderCropPreview 가 보여준 동일
 * `_selectedElement.value`" 라는 seam 은 **구조적으로** 동일하나, 실 controller.crop(두 점
 * inverse) → commitCrop(dispatch) → render CTM 을 관통해 무점프를 실 CTM 으로 단언하는 가드는
 * 없었다. 본 가드가 그 관통 경로를 실 CTM 으로 봉인한다.
 *
 * # oracle 원칙 (실 CTM + 독립 리터럴, replica·vacuous 금지)
 *
 * - 실 [ElementTransformController]·[ImageElementRebuilder]·[ImageRendererImpl] 를 구동한다(mock
 *   은 [EditorViewModel] 의 document StateFlow + dispatch 포착뿐).
 * - commitCrop 이 발행한 [EditorCommand.ReplaceOverlay] 의 element(= 커밋된 본체)를 포착해
 *   [ImageRendererImpl.render] 로, 편집 마지막 프리뷰 element 를 [ImageRendererImpl.renderCropPreview]
 *   로 각각 실 [Matrix] CTM 을 뽑는다.
 * - **주 teeth**: 두 CTM 이 source rect `F` 코너를 사상한 화면 좌표가 **base-anchored 독립
 *   리터럴**(pivot=`base.bounds.center`, offset₀=0 인 손구성 Matrix — 불변량 `M·x + offset₀ +
 *   (I−M)·c₀` 의 δ baking 후 정지값)과 일치. preview==committed 만으로는 δ 제거 시 둘 다 함께
 *   틀려(same element) vacuous 하므로, 독립 리터럴 앵커가 판별 teeth 다.
 *
 * # 픽스처 (off-center + 비-항등, δ≠0)
 *
 * 중심 crop 은 `Δcenter=0 → δ=0` 이라 결함이 드러나지 않는다. 따라서 off-center crop(F.center ≠
 * bounds.center) + 비-항등 transform(rotation 30°·scale 1.3/0.7)에서 crop 핸들 드래그로 crop rect
 * 중심을 실제로 이동시켜(δ≠0) 검정한다.
 *
 * - dpi 160 → 914,400 EMU = 1 inch = 160 px.
 * - base bounds px (16,16,96,96), 중심 (56,56) ← base-anchored 규약 pivot / body 정지 불변점.
 * - base crop (0.1,0.1,0.6,0.6) → source rect `F` px (0,0,160,160), F.center (80,80) ≠ (56,56) → off-center.
 * - transform rotation 30°, scaleX 1.3, scaleY 0.7, offset 0 → 비-항등.
 *
 * # guard-first (pre-fix RED 실측)
 *
 * production `ImageElementRebuilder.rebuildCropped` 의 δ baking(`bakedTransform =
 * base.transform.compensatedForCenterShift(...)`) 을 `base.transform` 으로 일시 변조하면, crop rect
 * 중심 이동을 offset 이 보상하지 못해 preview·committed 본체가 base-anchored 규약값 대비 이격 →
 * **주 CTM teeth 가 직접 RED**. δ baking 복원 시 GREEN(가드가 vacuous 아님 실증). offset(δ)≠0
 * liveness 단언은 주 teeth **뒤에** 배치한다 — 이 변조(δ 제거 → offset=0)가 liveness precondition
 * 에서 먼저 종료돼 헤드라인 teeth 를 pre-empt 하는 것을 막고, RED 가 CTM teeth 에 착지함을 보장한다.
 */
@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
class ImageCropCommitFusedNoJumpTest : BaseTest() {

    private val dpi = 160f

    /** 본 파일의 오라클(커밋 융합 무점프)과 무관한 임의 crop chrome 리터럴 — 신설 필수 인자 배선만 확인. */
    private val cropChrome = ResolvedCropChrome(outlineStrokeWidthPx = Px(1.5f), markLengthPx = Px(16f), edgeMarkLengthPx = Px(28f), markThicknessPx = Px(3f), markBackdropRadiusPx = Px(14f))

    /** off-center crop — F.center ≠ bounds.center. */
    private val baseCrop = ImageCrop(0.1f, 0.1f, 0.6f, 0.6f)

    /** base bounds (= crop rect) px (16,16,96,96), 중심 (56,56). */
    private val baseBounds = RectEMU(Emu(91_440L), Emu(91_440L), Emu(548_640L), Emu(548_640L))

    /** 비-항등 transform (scale≠1 + rot≠0), offset 0. */
    private val baseTransform = ElementTransform(rotation = 30f, scaleX = 1.3f, scaleY = 0.7f)

    /** 독립 손계산 리터럴 — source rect F pixel 4 코너 (0,0,160,160). */
    private val fCornersPixel = floatArrayOf(0f, 0f, 160f, 0f, 160f, 160f, 0f, 160f)

    /** 독립 손계산 리터럴 — base crop rect 중심 pixel (body 정지 불변점). */
    private val baseCenterPixelX = 56f
    private val baseCenterPixelY = 56f

    /** rotation 이 섞인 실 Matrix 사상이라 float 허용오차. */
    private val tol = 0.05f

    private val pageId: PageId = PageId.generate()
    private lateinit var editorViewModel: EditorViewModel
    private lateinit var documentFlow: MutableStateFlow<Document>
    private val dispatched = mutableListOf<EditorCommand>()

    @Before
    fun setUp() {
        Dispatchers.setMain(UnconfinedTestDispatcher())
        dispatched.clear()
        editorViewModel = mockk(relaxed = true)
        documentFlow = MutableStateFlow(documentWith(emptyList()))
        every { editorViewModel.document } returns documentFlow.asStateFlow()
        every { editorViewModel.dispatch(any()) } answers { dispatched.add(firstArg()) }
    }

    @After
    fun tearDownMain() {
        Dispatchers.resetMain()
    }

    private fun newController(scope: kotlinx.coroutines.CoroutineScope) =
        ElementTransformController(
            editorViewModel = editorViewModel,
            rebuilder = ImageElementRebuilder(),
            elementType = ImageElement::class,
            scope = scope,
            placement = DefaultElementPagePlacement(),
            cropGeometry = DefaultImageCropGeometry()
        )

    private fun baseElement(): ImageElement = testImage(
        id = ElementId("crop-fused"),
        bounds = baseBounds,
        zOrder = 0,
        media = testMedia("media/img-crop-fused.png"),
        mimeType = "image/png",
        transform = baseTransform,
        style = ImageStyle(border = null, crop = baseCrop)
    )

    private fun documentWith(overlays: List<ImageElement>): Document {
        val base = Document.createEmpty()
        val basePage = base.pages.first() as PermanentPage
        val customPage = PermanentPage(
            id = pageId,
            pageSettings = PageSettings.DEFAULT,
            overlays = overlays,
            flow = basePage.flow,
            ephemeralPageIds = emptyList()
        )
        return Document(id = base.id, pages = listOf<Page>(customPage), metadata = null)
    }

    // ─────────────────────────────────────────────────────────────────────────
    // 실 CTM 포착 (기존 crop 가드와 동일 패턴 — production 산출 인자로 실 Matrix 합성)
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

    private fun renderer(): ImageRendererImpl {
        val cache = mockk<ImageBitmapCache>()
        val bitmap = Bitmap.createBitmap(100, 80, Bitmap.Config.ARGB_8888)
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

    /** source rect F pixel 코너를 [el] 의 committed 렌더 CTM 으로 사상한 화면 좌표. */
    private fun committedBody(el: ImageElement): FloatArray {
        val ctm = captureCtm { c -> renderer().render(c, el, mediaContext()) }
        return fCornersPixel.copyOf().also { ctm.toMatrix().mapPoints(it) }
    }

    /** source rect F pixel 코너를 [el] 의 편집 프리뷰 CTM 으로 사상한 화면 좌표. */
    private fun previewBody(el: ImageElement): FloatArray {
        val ctm = captureCtm { c -> renderer().renderCropPreview(c, el, mediaContext(), cropChrome, CropPreviewInputs.handleChrome(), CropPreviewInputs.dim(), null) }
        return fCornersPixel.copyOf().also { ctm.toMatrix().mapPoints(it) }
    }

    private fun maxDelta(a: FloatArray, b: FloatArray): Float {
        var mx = 0f
        for (i in a.indices) {
            val d = kotlin.math.abs(a[i] - b[i])
            if (d > mx) mx = d
        }
        return mx
    }

    /**
     * base-anchored 독립 리터럴 — pivot=base 가시 중심(56,56), offset₀=0 손구성 Matrix 로 F 코너를
     * 사상한 규약 정지값. δ baking 후 preview·committed 본체가 수렴해야 하는 목표값이며 production
     * 산출과 독립이다(replica 아님).
     */
    private val expectedBody: FloatArray by lazy {
        val m = Matrix().apply {
            setTranslate(0f, 0f)
            preRotate(baseTransform.rotation, baseCenterPixelX, baseCenterPixelY)
            preScale(baseTransform.scaleX, baseTransform.scaleY, baseCenterPixelX, baseCenterPixelY)
        }
        fCornersPixel.copyOf().also { m.mapPoints(it) }
    }

    // ─────────────────────────────────────────────────────────────────────────
    // 주 가드 — 실 커밋 관통 무점프 (편집 마지막 프리뷰 본체 CTM == 커밋 첫 렌더 본체 CTM == 규약값)
    // ─────────────────────────────────────────────────────────────────────────

    @Test
    fun `commitCrop 관통 — 편집 마지막 프리뷰 본체 == 커밋 첫 렌더 본체 == base-anchored 규약값 (off-center δ≠0)`() =
        runTest {
            val image = baseElement()
            documentFlow.value = documentWith(listOf(image))
            val controller = newController(backgroundScope)

            // 실 경로 구동: select → enterCropMode → beginTransform → crop(BOTTOM_RIGHT 안쪽 드래그).
            controller.select(image.id)
            controller.enterCropMode()
            controller.beginTransform()
            // 두 점 inverse 로 crop rect 를 안쪽으로 이동 — crop rect 중심 이동 → δ≠0.
            controller.crop(
                HandlePosition.CROP_BOTTOM_RIGHT,
                PointEMU(Emu(0L), Emu(0L)),
                PointEMU(Emu(-200_000L), Emu(-200_000L))
            )

            // 편집 마지막 프리뷰 element(= 커밋 직전 ephemeral).
            val lastPreview = controller.selectedElement.value!!

            // 픽스처 가동 precondition — crop rect 가 실제로 이동(정지 픽스처 false-green 차단).
            // δ 이 실제로 offset 에 baking 됐는지(offset≠0)는 CTM teeth 뒤에서 corroborate 한다 —
            // guard-first δ-제거 변조(offset=0)가 이 단언에서 먼저 RED 로 종료돼 헤드라인 teeth 를
            // pre-empt 하는 것을 막고, 변조 RED 가 CTM teeth 에 직접 착지하도록 순서를 둔다.
            assertNotEquals("crop rect(bounds)이 이동해야 δ≠0", image.bounds, lastPreview.bounds)

            // 커밋 관통 — commitCrop 이 단일 ReplaceOverlay 로 dispatch.
            controller.commitCrop()
            assertEquals(ElementTransformMode.SELECTED, controller.mode.value)

            val replace = dispatched.filterIsInstance<EditorCommand.ReplaceOverlay>().single()
            val committed = replace.element as ImageElement
            // seam — 커밋되는 본체가 편집 마지막 프리뷰가 보여준 바로 그 element(동일 인스턴스).
            assertSame(
                "commitCrop 이 dispatch 하는 element 는 편집 마지막 프리뷰 element 와 동일해야 함(seam)",
                lastPreview, committed
            )

            val previewBody = previewBody(lastPreview)
            val committedBody = committedBody(committed)

            // 주 teeth 1 — 편집 마지막 프리뷰 본체 == base-anchored 규약값(δ baking 정지).
            for (i in expectedBody.indices) {
                assertEquals(
                    "편집 마지막 프리뷰 본체 코너 index=$i 가 base-anchored 규약값과 불일치(δ baking 누락 = 본체 밀림)",
                    expectedBody[i], previewBody[i], tol
                )
            }
            // 주 teeth 2 — 커밋 첫 렌더 본체 == base-anchored 규약값.
            for (i in expectedBody.indices) {
                assertEquals(
                    "커밋 첫 렌더 본체 코너 index=$i 가 base-anchored 규약값과 불일치(커밋 점프)",
                    expectedBody[i], committedBody[i], tol
                )
            }
            // 무점프 — 편집 마지막 프리뷰 본체 CTM == 커밋 첫 렌더 본체 CTM.
            assertTrue(
                "편집 마지막 프리뷰 본체 ↔ 커밋 첫 렌더 본체 화면 좌표 이격(커밋 점프). maxDelta=${maxDelta(previewBody, committedBody)}",
                maxDelta(previewBody, committedBody) <= tol
            )

            // 픽스처 liveness corroboration — δ 가 실제로 offset 에 baking 됐음(offset≠0)을 CTM teeth
            // 이후에 확인한다. teeth 앞에 두면 guard-first δ-제거 변조가 이 단언에서 먼저 RED 로 종료돼
            // 헤드라인 teeth 가 미착지하므로(evidence 갭), 반드시 teeth 뒤에 corroborate 한다.
            assertTrue(
                "δ baking 미발생(offset=0) — 픽스처가 δ≠0 을 유도하지 못함. offset=(${lastPreview.transform.offsetX},${lastPreview.transform.offsetY})",
                lastPreview.transform.offsetX.value != 0L || lastPreview.transform.offsetY.value != 0L
            )
        }

    // ─────────────────────────────────────────────────────────────────────────
    // 픽스처 판별력 — off-center 라 base-anchored 규약값 ≠ F 중심 pivot 값 (pivot-무감 false-green 차단)
    // ─────────────────────────────────────────────────────────────────────────

    @Test
    fun `픽스처 판별력 — base-anchored 규약값은 F 중심 pivot 규약값과 어긋난다 (off-center 민감도)`() {
        // F 중심(80,80) pivot·offset 0 손구성 — 구 규약/δ 미보상 방향의 본체값.
        val fCenterMatrix = Matrix().apply {
            setTranslate(0f, 0f)
            preRotate(baseTransform.rotation, 80f, 80f)
            preScale(baseTransform.scaleX, baseTransform.scaleY, 80f, 80f)
        }
        val fCenterBody = fCornersPixel.copyOf().also { fCenterMatrix.mapPoints(it) }
        assertTrue(
            "off-center 픽스처인데 base 중심 규약값과 F 중심 규약값이 동일 — 픽스처 pivot-무감(false-green 위험). maxDelta=${maxDelta(expectedBody, fCenterBody)}",
            maxDelta(expectedBody, fCenterBody) > tol
        )
    }
}
