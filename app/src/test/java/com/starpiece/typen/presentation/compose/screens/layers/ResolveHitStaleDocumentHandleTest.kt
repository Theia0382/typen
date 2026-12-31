package com.starpiece.typen.presentation.compose.screens.layers

import com.starpiece.typen.application.viewmodel.EditorViewModel
import com.starpiece.typen.application.viewmodel.element.ElementControllerSet
import com.starpiece.typen.application.viewmodel.element.ElementTransformController
import com.starpiece.typen.application.viewmodel.element.ImageElementRebuilder
import com.starpiece.typen.application.viewmodel.element.ShapeElementRebuilder
import com.starpiece.typen.core.document.model.Document
import com.starpiece.typen.core.document.model.ElementId
import com.starpiece.typen.core.document.model.ImageElement
import com.starpiece.typen.core.document.model.Page
import com.starpiece.typen.core.document.model.PageElement
import com.starpiece.typen.core.document.model.PageId
import com.starpiece.typen.core.document.model.PageMargins
import com.starpiece.typen.core.document.model.PageSettings
import com.starpiece.typen.core.document.model.PageSize
import com.starpiece.typen.core.document.model.Paragraph
import com.starpiece.typen.core.document.model.ParagraphFormat
import com.starpiece.typen.core.document.model.ParagraphId
import com.starpiece.typen.core.document.model.PermanentPage
import com.starpiece.typen.core.document.model.Run
import com.starpiece.typen.core.document.model.RunId
import com.starpiece.typen.core.document.model.ShapeElement
import com.starpiece.typen.core.document.model.TextFlow
import com.starpiece.typen.core.document.model.TextFormat
import com.starpiece.typen.core.document.geometry.CoordinateSystem
import com.starpiece.typen.core.layout.PageFlowAxis
import com.starpiece.typen.core.layout.model.HandlePosition
import com.starpiece.typen.core.layout.model.PointPx
import com.starpiece.typen.core.rendering.ViewportManagerImpl
import com.starpiece.typen.core.testing.BaseTest
import com.starpiece.typen.core.document.geometry.ElementTransform
import com.starpiece.typen.core.document.geometry.PointEMU
import com.starpiece.typen.core.document.geometry.RectEMU
import com.starpiece.typen.core.document.shape.ShapeGeometry
import com.starpiece.typen.core.document.shape.ShapeStyle
import com.starpiece.typen.core.document.shape.ShapeType
import com.starpiece.typen.presentation.compose.screens.input.ElementDrag
import com.starpiece.typen.presentation.compose.screens.input.ElementDragDriver
import com.starpiece.typen.presentation.compose.screens.input.ElementInputHandler
import com.starpiece.typen.presentation.compose.screens.input.InputHitResolver
import com.starpiece.typen.presentation.compose.screens.input.testHitMetrics
import com.starpiece.typen.presentation.compose.screens.input.testMapping
import com.starpiece.typen.presentation.gesture.GrabBase
import com.starpiece.typen.presentation.gesture.HitTarget
import com.starpiece.typen.core.document.testing.testImage
import com.starpiece.typen.core.document.testing.testMedia
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import com.starpiece.typen.core.layout.DefaultElementPagePlacement
import com.starpiece.typen.core.layout.crop.DefaultImageCropGeometry

/**
 * in-page 핸들 grab 회귀(캡처-이후-삽입 element)의 재발방지 가드 — gesture 클로저에 캡처된
 * **stale document**(선택 element 부재 snapshot)를 두 owner-identity 게이트에 주입해 관측 회귀를
 * 실 경계에서 재현한다.
 *
 * 실 [ViewportManagerImpl] resolver + 실 [ElementTransformController](shape/image)를 구동하며,
 * mock 은 [EditorViewModel] (document StateFlow SSoT) 뿐이다.
 *
 * # 두 가드 축 (동일 stale-closure 부류)
 *
 * - **가드 ① ([InputHitResolver.resolveHit] down-time / `resolveSelfHandle`)**: 선택 element 는 **live** document 로
 *   seed 되어 [ElementTransformController.selectedId] / [ElementTransformController.ephemeralOwnerPageId]
 *   가 살아있으나, [InputHitResolver.resolveHit] 에 element **부재** stale document 를 주입하면
 *   `document.findOwnerPageId(selectedId)` 가 null 이 되어 핸들 판정이 body/deselect 로 fall-through
 *   한다(= in-page 핸들 grab 실패). in-page(정상 위치) crop/resize/rotation 핸들을 독립 리터럴
 *   [HandlePosition] 으로 단언한다.
 * - **가드 ② ([ElementInputHandler.grab] rotation center / `:findOwnerPageId(hit.elementId)`)**: 라이브
 *   owner 를 실은 ROTATION [GrabBase] 를 합성해 실 [ElementInputHandler.grab] 에 stale document 로 넘기면
 *   `document.findOwnerPageId(hit.elementId)` 가 null 이 되어
 *   [ElementDrag.rotationCenter] 가 null(회전 no-op)이 된다.
 *
 * # 매트릭스
 *
 * 가드 ① = image × {crop, resize, rotation} + shape × {resize, rotation}.
 * crop 은 image 전용(Shape 는 CROPPING 미전이)이라 shape-crop 은 제외한다.
 * 가드 ② = image + shape ROTATION.
 *
 * # vacuous RED 배제 (precondition 단언)
 *
 * 각 gate 호출 **직전** [ElementTransformController.selectedId] non-null + [ElementTransformController.ephemeralOwnerPageId]
 * == owner [PageId] 를 단언한다. 이로써 pre-fix RED 가 `select` no-op(selectedId null)이 아니라 오직
 * stale `findOwnerPageId(D0)` = null(element 부재) 때문임을 못박는다.
 *
 * # oracle
 *
 * down screen-pixel 은 target 핸들의 시각(post-transform, IDENTITY transform) owner-local 위치를 표준
 * [CoordinateSystem.emuToPixel] 로 배치한다(입력 배치 — 재유도 아님). 단언 대상은 독립 리터럴
 * [HandlePosition] / [HitTarget] 타입 / non-null 이며, 실 resolver·실 findHandleAt·실 ElementInputHandler.grab
 * 산출값을 검증한다.
 */
@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
class ResolveHitStaleDocumentHandleTest : BaseTest() {

    private lateinit var editorViewModel: EditorViewModel
    private lateinit var documentFlow: MutableStateFlow<Document>

    /** 실 resolver — stub 아님. 실 band-search / owner-page-local 사상을 그대로 구동한다. */
    private val resolver = ViewportManagerImpl(PageFlowAxis.VERTICAL)

    private val dpi = CoordinateSystem.DEFAULT_DPI // 160

    // 두 page 모두 동일 크기. height 5,715,000 EMU → 160 dpi 에서 정확히 1000 px.
    private val pageWidthEmu = 10_000_000L
    private val pageHeightEmu = 5_715_000L

    // 두 page 사이 간격 1.5 mm = 54,000 EMU (160 dpi 에서 9.4488 px).
    private val pageGapEmu = 54_000L

    /** owner(두 번째) page 의 content-space 세로 원점 (= 첫 page 높이 + 간격) px. */
    private val page2TopPx = CoordinateSystem.emuToPixel(pageHeightEmu + pageGapEmu, dpi) // 1009.4488

    // live document D1(element 존재)와 stale document D0(element 부재)이 **동일 owner PageId** 를
    // 공유하도록 고정 PageId 를 사용한다 — 캡처-이후-삽입으로 owner page 자체는 stale snapshot 에도
    // 존재하나 element(overlay)만 부재한 production 상태의 대표.
    private val firstPageId = PageId.generate()
    private val ownerPageId = PageId.generate() // P2
    private val documentId = Document.createEmpty().id

    private lateinit var shapeCtl: ElementTransformController<ShapeElement>
    private lateinit var imageCtl: ElementTransformController<ImageElement>

    @Before
    fun setUp() {
        Dispatchers.setMain(UnconfinedTestDispatcher())
        editorViewModel = mockk(relaxed = true)
        documentFlow = MutableStateFlow(Document.createEmpty())
        every { editorViewModel.document } returns documentFlow.asStateFlow()
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    // ========================================
    // 가드 ① — resolveHit down-time (stale document 의 findOwnerPageId 가 null)
    //   매트릭스: image {resize, rotation, crop} + shape {resize, rotation}
    // ========================================

    @Test
    fun `resolveHit stale document — image resize 핸들 in-page → Element(TOP_LEFT)`() = runTest {
        val image = imageAt(2_000_000, 2_000_000, 4_000_000, 4_000_000)
        selectImageLive(image)

        // TOP_LEFT owner-local = bounds(2M, 2M) — in-page(정상 위치, IDENTITY transform).
        val down = downAtOwnerVisual(2_000_000L, 2_000_000L)
        assertPreconditions(imageCtl, image.id)
        val result = resolveStale(down, controllerSet())

        assertHandleElement(result, image.id, HandlePosition.TOP_LEFT)
    }

    @Test
    fun `resolveHit stale document — image rotation 핸들 in-page → Element(ROTATION)`() = runTest {
        val image = imageAt(2_000_000, 2_000_000, 4_000_000, 4_000_000)
        selectImageLive(image)

        // ROTATION owner-local = (centerX 3M, top 2M − 228,600(40dp, scale 1·dpi 160)) = (3M, 1_771_400) — in-page.
        val down = downAtOwnerVisual(3_000_000L, 1_771_400L)
        assertPreconditions(imageCtl, image.id)
        val result = resolveStale(down, controllerSet())

        assertHandleElement(result, image.id, HandlePosition.ROTATION)
    }

    @Test
    fun `resolveHit stale document — image crop 핸들 in-page → Element(CROP_TOP_LEFT)`() = runTest {
        val image = imageAt(2_000_000, 2_000_000, 4_000_000, 4_000_000)
        selectImageLive(image)
        // crop 세션 진입 — crop=null → cropRect = bounds. CROP_TOP_LEFT owner-local = (2M, 2M).
        imageCtl.enterCropMode()

        val down = downAtOwnerVisual(2_000_000L, 2_000_000L)
        assertPreconditions(imageCtl, image.id)
        val result = resolveStale(down, controllerSet())

        assertHandleElement(result, image.id, HandlePosition.CROP_TOP_LEFT)
    }

    @Test
    fun `resolveHit stale document — shape resize 핸들 in-page → Element(TOP_LEFT)`() = runTest {
        val shape = shapeAt(2_000_000, 2_000_000, 4_000_000, 4_000_000)
        selectShapeLive(shape)

        val down = downAtOwnerVisual(2_000_000L, 2_000_000L)
        assertPreconditions(shapeCtl, shape.id)
        val result = resolveStale(down, controllerSet())

        assertHandleElement(result, shape.id, HandlePosition.TOP_LEFT)
    }

    @Test
    fun `resolveHit stale document — shape rotation 핸들 in-page → Element(ROTATION)`() = runTest {
        val shape = shapeAt(2_000_000, 2_000_000, 4_000_000, 4_000_000)
        selectShapeLive(shape)

        val down = downAtOwnerVisual(3_000_000L, 1_771_400L)
        assertPreconditions(shapeCtl, shape.id)
        val result = resolveStale(down, controllerSet())

        assertHandleElement(result, shape.id, HandlePosition.ROTATION)
    }

    // ========================================
    // 가드 ② — ElementInputHandler.grab rotation center (stale document 의 findOwnerPageId 가 null)
    //   ROTATION 한정, image + shape. driver.rotationCenter non-null 단언.
    // ========================================

    @Test
    fun `ElementInputHandler grab stale document — image ROTATION → rotationCenter non-null`() = runTest {
        val image = imageAt(2_000_000, 2_000_000, 4_000_000, 4_000_000)
        selectImageLive(image)

        assertPreconditions(imageCtl, image.id)
        val driver = ElementDragDriver(controllerSet(), resolver, dpi)
        // 라이브 owner P2 를 실은 ROTATION GrabBase([InputHitResolver.resolveHit] 의 핸들 판정이 내는 것과 같은 꼴)를 합성.
        val hit = HitTarget.Element(
            elementId = image.id,
            grabbedHandle = HandlePosition.ROTATION,
            grabBase = GrabBase(ownerPageId, PointEMU(3_000_000L, 1_771_400L))
        )
        // rawRotationCenter(라이브 selectedElement 기준) — controller.rotationCenter() 는 stale document
        // 와 무관하게 non-null.
        val rawCenter = requireNotNull(imageCtl.rotationCenter())

        driver.grab(hit, staleDoc())

        // owner 를 stale document 에서 다시 찾으면 D0.findOwnerPageId(elementId)=null 이라 driver.rotationCenter=null(회전 no-op)이 된다.
        assertNotNull(
            "stale document 하 rotation center 승격은 non-null 이어야 한다 (회전 모션 복원)",
            driver.rotationCenter
        )
        // 강화 oracle — owner pageTop 은 D0↔D1 불변이므로 stale document 로 산출한 값이 라이브 owner
        // 기준 승격값과 오차 0 로 일치한다(독립 document 인스턴스로 산출).
        val expected = resolver.pageLocalToContentGlobalEMU(liveDoc(image), ownerPageId, rawCenter, dpi)
        assertEquals(expected, driver.rotationCenter)
    }

    @Test
    fun `ElementInputHandler grab stale document — shape ROTATION → rotationCenter non-null`() = runTest {
        val shape = shapeAt(2_000_000, 2_000_000, 4_000_000, 4_000_000)
        selectShapeLive(shape)

        assertPreconditions(shapeCtl, shape.id)
        val driver = ElementDragDriver(controllerSet(), resolver, dpi)
        val hit = HitTarget.Element(
            elementId = shape.id,
            grabbedHandle = HandlePosition.ROTATION,
            grabBase = GrabBase(ownerPageId, PointEMU(3_000_000L, 1_771_400L))
        )
        val rawCenter = requireNotNull(shapeCtl.rotationCenter())

        driver.grab(hit, staleDoc())

        assertNotNull(
            "stale document 하 rotation center 승격은 non-null 이어야 한다 (회전 모션 복원)",
            driver.rotationCenter
        )
        val expected = resolver.pageLocalToContentGlobalEMU(liveDoc(shape), ownerPageId, rawCenter, dpi)
        assertEquals(expected, driver.rotationCenter)
    }

    // ========================================
    // Helpers
    // ========================================

    /** owner(두 번째) page 의 시각(post-transform) local 좌표를 down screen-pixel 로 배치한다. */
    private fun downAtOwnerVisual(visualLocalXEmu: Long, visualLocalYEmu: Long): PointPx =
        PointPx(
            x = CoordinateSystem.emuToPixel(visualLocalXEmu, dpi),
            y = page2TopPx + CoordinateSystem.emuToPixel(visualLocalYEmu, dpi)
        )

    /** stale document(D0 — element 부재)를 [InputHitResolver.resolveHit] 에 명시 주입. documentFlow 는 live D1 유지. */
    private fun resolveStale(down: PointPx, controllers: ElementControllerSet): HitTarget = InputHitResolver(
        mapping = testMapping({ staleDoc() }, resolver, dpi),
        elementControllers = controllers,
        lasso = null,
        anchorsProvider = { null },
        metrics = testHitMetrics(
            elementHandleHitRadiusPx = 24f,
            elementRotationHandleOffsetPx = 40f
        )
    ).resolveHit(down)

    /** vacuous RED 배제 — gate 호출 직전 선택 상태 + ephemeral owner seed 를 확인한다. */
    private fun assertPreconditions(controller: ElementTransformController<*>, expectedId: ElementId) {
        assertEquals("precondition: selectedId 는 라이브 seed 로 non-null", expectedId, controller.selectedId.value)
        assertEquals("precondition: ephemeralOwnerPageId 는 owner P2 로 seed", ownerPageId, controller.ephemeralOwnerPageId.value)
    }

    private fun assertHandleElement(result: HitTarget, expectedId: ElementId, expectedHandle: HandlePosition) {
        assertTrue(
            "expected HitTarget.Element(handle=$expectedHandle) but was $result (pre-fix stale RED)",
            result is HitTarget.Element
        )
        val element = result as HitTarget.Element
        assertEquals(expectedId, element.elementId)
        assertEquals(expectedHandle, element.grabbedHandle)
        assertEquals(ownerPageId, element.grabBase.pageId)
    }

    private fun shapeController(scope: CoroutineScope) =
        ElementTransformController(editorViewModel, ShapeElementRebuilder(), ShapeElement::class, DefaultElementPagePlacement(), DefaultImageCropGeometry(), scope)

    private fun imageController(scope: CoroutineScope) =
        ElementTransformController(editorViewModel, ImageElementRebuilder(), ImageElement::class, DefaultElementPagePlacement(), DefaultImageCropGeometry(), scope)

    /** live D1 을 flow 에 실은 뒤 controller 를 생성·선택 — ephemeralOwnerPageId = P2 seed. */
    private fun TestScope.selectImageLive(image: ImageElement) {
        documentFlow.value = liveDoc(image)
        shapeCtl = shapeController(backgroundScope)
        imageCtl = imageController(backgroundScope)
        imageCtl.select(image.id)
    }

    private fun TestScope.selectShapeLive(shape: ShapeElement) {
        documentFlow.value = liveDoc(shape)
        shapeCtl = shapeController(backgroundScope)
        imageCtl = imageController(backgroundScope)
        shapeCtl.select(shape.id)
    }

    private fun controllerSet(): ElementControllerSet =
        ElementControllerSet(shapeCtl, imageCtl, hitTestOverlay = { _, _, _ -> null })

    /** live D1 — owner page(P2)에 element 존재. */
    private fun liveDoc(ownerElement: PageElement): Document = Document(
        id = documentId,
        pages = listOf<Page>(
            pageWith(firstPageId, emptyList()),
            pageWith(ownerPageId, listOf(ownerElement))
        ),
        metadata = null
    )

    /** stale D0 — 동일 owner PageId(P2) 를 보유하되 overlays 에서 element 부재(캡처-이후-삽입 대표). */
    private fun staleDoc(): Document = Document(
        id = documentId,
        pages = listOf<Page>(
            pageWith(firstPageId, emptyList()),
            pageWith(ownerPageId, emptyList())
        ),
        metadata = null
    )

    private fun pageWith(id: PageId, overlays: List<PageElement>): PermanentPage = PermanentPage(
        id = id,
        pageSettings = PageSettings(
            pageSize = PageSize(widthEmu = pageWidthEmu, heightEmu = pageHeightEmu),
            margins = PageMargins(top = 0L, right = 0L, bottom = 0L, left = 0L)
        ),
        overlays = overlays,
        flow = TextFlow(
            listOf(
                Paragraph(
                    id = ParagraphId.generate(),
                    format = ParagraphFormat(),
                    runs = listOf(Run(id = RunId.generate(), text = "", format = TextFormat()))
                )
            )
        ),
        ephemeralPageIds = emptyList()
    )

    private fun shapeAt(left: Long, top: Long, right: Long, bottom: Long): ShapeElement = ShapeElement(
        id = ElementId.generate(),
        bounds = RectEMU(left, top, right, bottom),
        zOrder = 0,
        shapeType = ShapeType.RECTANGLE,
        geometry = ShapeGeometry(vertices = listOf(PointEMU(left, top), PointEMU(right, bottom))),
        style = ShapeStyle.DEFAULT,
        transform = ElementTransform(offsetX = 0L, offsetY = 0L)
    )

    private fun imageAt(left: Long, top: Long, right: Long, bottom: Long): ImageElement = testImage(
        id = ElementId.generate(),
        bounds = RectEMU(left, top, right, bottom),
        zOrder = 0,
        media = testMedia("media/img-${ElementId.generate().raw}.png"),
        mimeType = "image/png",
        transform = ElementTransform(offsetX = 0L, offsetY = 0L)
    )
}
