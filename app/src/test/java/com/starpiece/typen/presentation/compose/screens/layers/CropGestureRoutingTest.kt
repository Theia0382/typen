package com.starpiece.typen.presentation.compose.screens.layers

import com.starpiece.typen.document.Emu
import com.google.common.truth.Truth.assertThat
import com.starpiece.typen.application.viewmodel.EditorViewModel
import com.starpiece.typen.application.viewmodel.element.ElementControllerSet
import com.starpiece.typen.application.viewmodel.element.ElementTransformController
import com.starpiece.typen.application.viewmodel.element.ElementTransformMode
import com.starpiece.typen.application.viewmodel.element.ImageElementRebuilder
import com.starpiece.typen.application.viewmodel.element.ShapeElementRebuilder
import com.starpiece.typen.document.model.Document
import com.starpiece.typen.document.DocumentId
import com.starpiece.typen.document.ElementId
import com.starpiece.typen.document.model.ImageElement
import com.starpiece.typen.document.model.Page
import com.starpiece.typen.document.model.PageElement
import com.starpiece.typen.document.PageId
import com.starpiece.typen.document.PageMargins
import com.starpiece.typen.document.PageSettings
import com.starpiece.typen.document.PageSize
import com.starpiece.typen.document.model.PermanentPage
import com.starpiece.typen.viewport.PageFlowAxis
import com.starpiece.typen.document.HandlePosition
import com.starpiece.typen.viewport.PointPx
import com.starpiece.typen.core.rendering.ViewportManagerImpl
import com.starpiece.typen.core.testing.BaseTest
import com.starpiece.typen.domain.editor.EditorCommand
import com.starpiece.typen.document.ImageCrop
import com.starpiece.typen.document.ImageStyle
import com.starpiece.typen.document.Px
import com.starpiece.typen.document.ElementTransform
import com.starpiece.typen.document.PointEMU
import com.starpiece.typen.document.RectEMU
import com.starpiece.typen.presentation.compose.screens.input.ElementDrag
import com.starpiece.typen.presentation.compose.screens.input.ElementDragDriver
import com.starpiece.typen.presentation.compose.screens.input.ElementInputHandler
import com.starpiece.typen.presentation.gesture.GrabBase
import com.starpiece.typen.presentation.gesture.HitTarget
import com.starpiece.typen.document.model.domain.testing.testImage
import com.starpiece.typen.document.model.domain.testing.testMedia
import io.mockk.Runs
import io.mockk.every
import io.mockk.just
import io.mockk.mockk
import io.mockk.spyk
import io.mockk.verify
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Before
import org.junit.Test
import com.starpiece.typen.document.layout.domain.DefaultElementPagePlacement
import com.starpiece.typen.document.layout.domain.crop.DefaultImageCropGeometry

/**
 * crop 편집 drag 라우팅 가드 ([ElementDrag.dragTo] seam) — 실 [ViewportManagerImpl] resolver 를
 * [ElementInputHandler.grab] / [ElementDrag.dragTo] drag-loop seam 에 결합해 구동한다.
 *
 * # 검증 축 (AC1 / R3 / R8)
 *
 * - **R3 — CROP_\* 정확 라우팅**: CROP_\* 핸들 grab→drag 가 [ElementTransformController.crop] 로
 *   라우팅되며(전달 handle == grab CROP_\*, 두 hit 점 grab·cur 를 그대로 전달 — `cur − grab` == grab-base
 *   누적 delta), [ElementTransformController.resize] 로 오라우팅되지 않음을 봉인한다 — crop 분기가 resize 분기 뒤에
 *   있으면 CROP_\* 도 `grabbedHandle != null` 이라 resize 로 새어 RED.
 * - **R8 — CROPPING 본체 drag = crop rect 이동**: CROPPING 중 본체 drag(`grabbedHandle == null`)가
 *   [ElementTransformController.move] 를 호출하지 않고(새면 mode 가 CROPPING→MOVING 으로 뒤집힌다) crop rect 를 크기 그대로
 *   옮기며, mode 가 CROPPING 을 유지하고 dispatch 0 임을 봉인한다.
 *
 * # oracle 원칙
 *
 * crop delta 기대값은 [Px.toEmu] (좌표 변환 SSoT) 재사용으로만 유도한다 — 두 hit 점
 * grab·cur 의 차 `cur − grab` 산식을 재유도(replica)하지 않는다. 라우팅 활성은 controller spy 호출 카운트로
 * 관측한다.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class CropGestureRoutingTest : BaseTest() {

    private lateinit var editorViewModel: EditorViewModel
    private lateinit var documentFlow: MutableStateFlow<Document>
    private lateinit var viewportManager: ViewportManagerImpl

    private val dpi = Px.DEFAULT_DPI

    @Before
    fun setUp() {
        Dispatchers.setMain(UnconfinedTestDispatcher())
        editorViewModel = mockk(relaxed = true)
        documentFlow = MutableStateFlow(Document(id = DocumentId.generate(), pages = emptyList(), metadata = null))
        every { editorViewModel.document } returns documentFlow.asStateFlow()
        viewportManager = ViewportManagerImpl(PageFlowAxis.VERTICAL)
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    // ==============================
    // R3 — CROP_* 정확 라우팅 (crop 호출, resize 미호출)
    // ==============================

    /**
     * CROPPING 진입 후 CROP_TOP_LEFT 핸들 grab→drag 가 [ElementTransformController.crop] 로 정확히
     * 라우팅된다 — 전달 handle == grab CROP_\*, 두 hit 점 grab·cur (cur − grab == grab-base 누적 delta). resize 는 0회.
     */
    @Test
    fun `crop handle drag routes to controller crop with grab-base delta and never resize`() = runTest {
        val image = imageAt(200_000, 200_000, 1_200_000, 1_200_000)
        val document = singlePageDoc(image)
        documentFlow.value = document
        val ctx = grabContext(backgroundScope)
        ctx.imageSpy.select(image.id)
        ctx.imageSpy.enterCropMode()

        val down = PointPx(Px(500f), Px(500f))
        val end = PointPx(Px(560f), Px(620f))
        ctx.grab(document, image.id, pageId = document.pages[0].id, downPx = down, handle = HandlePosition.CROP_TOP_LEFT)
        listOf(down, PointPx(Px(530f), Px(560f)), end).forEach { ctx.drag(document, it) }

        // crop 라우팅 활성 — 매 프레임 crop 호출, resize 오라우팅 0.
        verify(exactly = 3) { ctx.imageSpy.crop(HandlePosition.CROP_TOP_LEFT, any(), any()) }
        verify(exactly = 0) { ctx.imageSpy.resize(any(), any(), any()) }

        // 마지막 프레임 total-delta = cur − grab 두 hit 점 차 = grab 대비 pixel 변위의 Px.toEmu
        // (grab-base, IDENTITY transform).
        val lastDeltaX = ctx.cropCur.last().x - ctx.cropGrab.last().x
        val lastDeltaY = ctx.cropCur.last().y - ctx.cropGrab.last().y
        val expectedDx = (end.x - down.x).toEmu(dpi).value
        val expectedDy = (end.y - down.y).toEmu(dpi).value
        val tol = 24_000L
        assertThat(kotlin.math.abs((lastDeltaX - Emu(expectedDx)).value)).isAtMost(tol)
        assertThat(kotlin.math.abs((lastDeltaY - Emu(expectedDy)).value)).isAtMost(tol)
    }

    // ==============================
    // R8 — CROPPING 본체 drag = crop rect 이동 (move 미호출, mode 유지, dispatch 0)
    // ==============================

    /**
     * CROPPING 중 본체 drag(`grabbedHandle == null` — crop rect 안 grab)는 crop rect 를 크기 그대로 옮긴다 —
     * [ElementTransformController.move] 미호출(새면 mode 가 MOVING 으로 뒤집힌다), mode 는 CROPPING 유지, dispatch 0(커밋은 세션
     * 종료). crop (0.25, 0.25, 0.75, 0.75) 인 1_000_000 정사각 crop rect 는 source 안에서 두 축 +500_000 까지 움직일 수
     * 있어, 그보다 멀리 끈 drag 는 (+500_000, +500_000) 에서 멈춘다. (라우팅이 본체 drag 를 no-op 로 막으면 bounds 가 그대로라
     * RED 다.)
     */
    @Test
    fun `cropping body drag moves the crop rect - move never called and mode stays CROPPING`() = runTest {
        val image = imageAt(200_000, 200_000, 1_200_000, 1_200_000, crop = ImageCrop(0.25f, 0.25f, 0.75f, 0.75f))
        val document = singlePageDoc(image)
        documentFlow.value = document
        val ctx = grabContext(backgroundScope)
        ctx.imageSpy.select(image.id)
        ctx.imageSpy.enterCropMode()

        // 본체(bounds 내부) grab — grabbedHandle = null.
        val down = PointPx(Px(500f), Px(500f))
        ctx.grab(document, image.id, pageId = document.pages[0].id, downPx = down, handle = null)
        listOf(down, PointPx(Px(560f), Px(560f)), PointPx(Px(640f), Px(640f))).forEach { ctx.drag(document, it) }

        // crop rect 이동 — move 미호출, mode CROPPING 유지, dispatch 0, crop rect 가 source 끝까지 옮겨짐.
        verify(exactly = 0) { ctx.imageSpy.move(any(), any()) }
        assertThat(ctx.imageSpy.mode.value).isEqualTo(ElementTransformMode.CROPPING)
        verify(exactly = 0) { editorViewModel.dispatch(any<EditorCommand>()) }
        assertThat(ctx.imageSpy.selectedElement.value!!.bounds)
            .isEqualTo(RectEMU(Emu(700_000L), Emu(700_000L), Emu(1_700_000L), Emu(1_700_000L)))
    }

    // ==============================
    // Helpers
    // ==============================

    /**
     * grab-loop 구동 컨텍스트 — image controller spy + driver + crop Δ 캡처를 묶어 seam 을
     * 구동한다. IDENTITY transform (scale=1) 에서 screen pixel == content 좌표라 origin pivot 항이 0 이다.
     */
    private inner class GrabContext(
        val imageSpy: ElementTransformController<ImageElement>,
        private val driver: ElementDragDriver
    ) {
        val cropGrab = mutableListOf<PointEMU>()
        val cropCur = mutableListOf<PointEMU>()

        fun grab(
            document: Document,
            elementId: ElementId,
            pageId: PageId,
            downPx: PointPx,
            handle: HandlePosition?
        ) {
            val resolved = viewportManager.screenPixelToPageLocalEMU(
                document = document,
                screenX = downPx.x,
                screenY = downPx.y,
                dpi = dpi
            )
            assertThat(resolved).isNotNull()
            assertThat(resolved!!.pageId).isEqualTo(pageId)
            val hit = HitTarget.Element(elementId, handle, GrabBase(resolved.pageId, resolved.point))
            driver.grab(hit, document)
        }

        fun drag(document: Document, pos: PointPx) {
            driver.dragTo(pos, document)
        }
    }

    private fun grabContext(scope: CoroutineScope): GrabContext {
        val imageSpy = spyk(
            ElementTransformController(editorViewModel, ImageElementRebuilder(), ImageElement::class, DefaultElementPagePlacement(), DefaultImageCropGeometry(), scope)
        )
        val shapeController =
            ElementTransformController(editorViewModel, ShapeElementRebuilder(), com.starpiece.typen.document.model.ShapeElement::class, DefaultElementPagePlacement(), DefaultImageCropGeometry(), scope)
        val set = ElementControllerSet(shapeController, imageSpy)
        val ctx = GrabContext(imageSpy, ElementDragDriver(set, viewportManager, dpi))
        // crop grab·cur 두 hit 점 캡처 — 라우팅 인자만 관측하고 산식 실행은 격리(just Runs —
        // rebuildCropped 미실행). total-delta 는 cur − grab 로 재구성해 assert 한다.
        every { imageSpy.crop(any(), capture(ctx.cropGrab), capture(ctx.cropCur)) } just Runs
        return ctx
    }

    private fun imageAt(left: Int, top: Int, right: Int, bottom: Int, crop: ImageCrop? = null): ImageElement =
        testImage(
            id = ElementId.generate(),
            bounds = RectEMU(Emu(left.toLong()), Emu(top.toLong()), Emu(right.toLong()), Emu(bottom.toLong())),
            zOrder = 0,
            media = testMedia("media/img-test.png"),
            mimeType = "image/png",
            transform = ElementTransform.IDENTITY,
            style = ImageStyle(crop = crop)
        )

    private fun singlePageDoc(image: ImageElement): Document =
        Document(
            id = DocumentId.generate(),
            pages = listOf<Page>(page(PageId.generate(), PageSize.A4, listOf(image))),
            metadata = null
        )

    private fun page(pageId: PageId, size: PageSize, overlays: List<PageElement>): PermanentPage {
        val base = Document.createEmpty().pages.first() as PermanentPage
        return PermanentPage(
            id = pageId,
            pageSettings = PageSettings(
                pageSize = size,
                margins = PageMargins(top = Emu(0L), right = Emu(0L), bottom = Emu(0L), left = Emu(0L))
            ),
            overlays = overlays,
            flow = base.flow,
            ephemeralPageIds = emptyList()
        )
    }
}
