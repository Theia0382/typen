package com.starpiece.typen.presentation.compose.screens.layers

import com.google.common.truth.Truth.assertThat
import com.starpiece.typen.BaseTest
import com.starpiece.typen.application.viewmodel.EditorViewModel
import com.starpiece.typen.application.viewmodel.element.ElementControllerSet
import com.starpiece.typen.application.viewmodel.element.ElementTransformController
import com.starpiece.typen.application.viewmodel.element.ElementTransformMode
import com.starpiece.typen.application.viewmodel.element.ImageElementRebuilder
import com.starpiece.typen.application.viewmodel.element.ShapeElementRebuilder
import com.starpiece.typen.domain.document.model.Document
import com.starpiece.typen.domain.document.model.DocumentId
import com.starpiece.typen.domain.document.model.ElementId
import com.starpiece.typen.domain.document.model.ImageElement
import com.starpiece.typen.domain.document.model.Page
import com.starpiece.typen.domain.document.model.PageElement
import com.starpiece.typen.domain.document.model.PageId
import com.starpiece.typen.domain.document.model.PageMargins
import com.starpiece.typen.domain.document.model.PageSettings
import com.starpiece.typen.domain.document.model.PageSize
import com.starpiece.typen.domain.document.model.PermanentPage
import com.starpiece.typen.domain.editor.EditorCommand
import com.starpiece.typen.domain.image.model.ImageCrop
import com.starpiece.typen.domain.image.model.ImageStyle
import com.starpiece.typen.domain.layout.CoordinateSystem
import com.starpiece.typen.domain.layout.PageFlowAxis
import com.starpiece.typen.domain.layout.TransformState
import com.starpiece.typen.domain.layout.model.ElementTransform
import com.starpiece.typen.domain.layout.model.HandlePosition
import com.starpiece.typen.domain.layout.model.PointEMU
import com.starpiece.typen.domain.layout.model.PointPx
import com.starpiece.typen.domain.layout.model.RectEMU
import com.starpiece.typen.presentation.compose.screens.input.ElementManipulationSession
import com.starpiece.typen.presentation.compose.screens.input.executeElementDrag
import com.starpiece.typen.presentation.compose.screens.input.executeElementGrab
import com.starpiece.typen.presentation.gesture.GrabBase
import com.starpiece.typen.presentation.gesture.HitTarget
import com.starpiece.typen.presentation.rendering.ViewportManagerImpl
import io.mockk.every
import io.mockk.just
import io.mockk.mockk
import io.mockk.Runs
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
import com.starpiece.typen.testMedia
import com.starpiece.typen.testImage

/**
 * crop 편집 drag 라우팅 가드 ([executeElementDrag] seam) — 실 [ViewportManagerImpl] resolver 를
 * [executeElementGrab] / [executeElementDrag] drag-loop seam 에 결합해 구동한다.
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
 * crop delta 기대값은 [CoordinateSystem.pixelToEMU] (좌표 변환 SSoT) 재사용으로만 유도한다 — 두 hit 점
 * grab·cur 의 차 `cur − grab` 산식을 재유도(replica)하지 않는다. 라우팅 활성은 controller spy 호출 카운트로
 * 관측한다.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class CropGestureRoutingTest : BaseTest() {

    private lateinit var editorViewModel: EditorViewModel
    private lateinit var documentFlow: MutableStateFlow<Document>
    private lateinit var viewportManager: ViewportManagerImpl

    private val dpi = CoordinateSystem.DEFAULT_DPI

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

        val down = PointPx(500f, 500f)
        val end = PointPx(560f, 620f)
        ctx.grab(document, image.id, pageId = document.pages[0].id, downPx = down, handle = HandlePosition.CROP_TOP_LEFT)
        listOf(down, PointPx(530f, 560f), end).forEach { ctx.drag(document, it) }

        // crop 라우팅 활성 — 매 프레임 crop 호출, resize 오라우팅 0.
        verify(exactly = 3) { ctx.imageSpy.crop(HandlePosition.CROP_TOP_LEFT, any(), any()) }
        verify(exactly = 0) { ctx.imageSpy.resize(any(), any(), any()) }

        // 마지막 프레임 total-delta = cur − grab 두 hit 점 차 = grab 대비 pixel 변위의 pixelToEMU
        // (grab-base, IDENTITY transform).
        val lastDeltaX = ctx.cropCur.last().x - ctx.cropGrab.last().x
        val lastDeltaY = ctx.cropCur.last().y - ctx.cropGrab.last().y
        val expectedDx = CoordinateSystem.pixelToEMU(end.x - down.x, dpi)
        val expectedDy = CoordinateSystem.pixelToEMU(end.y - down.y, dpi)
        val tol = 24_000L
        assertThat(kotlin.math.abs(lastDeltaX - expectedDx)).isAtMost(tol)
        assertThat(kotlin.math.abs(lastDeltaY - expectedDy)).isAtMost(tol)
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
        val down = PointPx(500f, 500f)
        ctx.grab(document, image.id, pageId = document.pages[0].id, downPx = down, handle = null)
        listOf(down, PointPx(560f, 560f), PointPx(640f, 640f)).forEach { ctx.drag(document, it) }

        // crop rect 이동 — move 미호출, mode CROPPING 유지, dispatch 0, crop rect 가 source 끝까지 옮겨짐.
        verify(exactly = 0) { ctx.imageSpy.move(any(), any()) }
        assertThat(ctx.imageSpy.mode.value).isEqualTo(ElementTransformMode.CROPPING)
        verify(exactly = 0) { editorViewModel.dispatch(any<EditorCommand>()) }
        assertThat(ctx.imageSpy.selectedElement.value!!.bounds)
            .isEqualTo(RectEMU(700_000L, 700_000L, 1_700_000L, 1_700_000L))
    }

    // ==============================
    // Helpers
    // ==============================

    /**
     * grab-loop 구동 컨텍스트 — image controller spy + set + session + crop Δ 캡처를 묶어 seam 을
     * 구동한다. IDENTITY transform (scale=1) 에서 screen pixel == content 좌표라 origin pivot 항이 0 이다.
     */
    private inner class GrabContext(
        val imageSpy: ElementTransformController<ImageElement>,
        private val set: ElementControllerSet,
        private val session: ElementManipulationSession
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
            executeElementGrab(hit, set, session, { document }, viewportManager, dpi)
        }

        fun drag(document: Document, pos: PointPx) {
            executeElementDrag(
                documentProvider = { document },
                pos = pos,
                session = session,
                inputCoordinateResolver = viewportManager,
                transformStateProvider = { TransformState.IDENTITY },
                transformOriginScreenXProvider = { 0f },
                transformOriginScreenYProvider = { 0f },
                dpi = dpi,
                rotationSnap = true
            )
        }
    }

    private fun grabContext(scope: CoroutineScope): GrabContext {
        val imageSpy = spyk(
            ElementTransformController(editorViewModel, ImageElementRebuilder(), ImageElement::class, scope)
        )
        val shapeController =
            ElementTransformController(editorViewModel, ShapeElementRebuilder(), com.starpiece.typen.domain.document.model.ShapeElement::class, scope)
        val ctx = GrabContext(imageSpy, ElementControllerSet(shapeController, imageSpy), ElementManipulationSession())
        // crop grab·cur 두 hit 점 캡처 — 라우팅 인자만 관측하고 산식 실행은 격리(just Runs —
        // rebuildCropped 미실행). total-delta 는 cur − grab 로 재구성해 assert 한다.
        every { imageSpy.crop(any(), capture(ctx.cropGrab), capture(ctx.cropCur)) } just Runs
        return ctx
    }

    private fun imageAt(left: Int, top: Int, right: Int, bottom: Int, crop: ImageCrop? = null): ImageElement =
        testImage(
            id = ElementId.generate(),
            bounds = RectEMU(left.toLong(), top.toLong(), right.toLong(), bottom.toLong()),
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
                margins = PageMargins(top = 0L, right = 0L, bottom = 0L, left = 0L)
            ),
            overlays = overlays,
            flow = base.flow,
            ephemeralPageIds = emptyList()
        )
    }
}
