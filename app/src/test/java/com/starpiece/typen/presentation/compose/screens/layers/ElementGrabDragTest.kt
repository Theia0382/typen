package com.starpiece.typen.presentation.compose.screens.layers

import com.starpiece.typen.document.Emu
import com.starpiece.typen.application.viewmodel.EditorViewModel
import com.starpiece.typen.application.viewmodel.element.ElementControllerSet
import com.starpiece.typen.application.viewmodel.element.ElementTransformController
import com.starpiece.typen.application.viewmodel.element.ImageElementRebuilder
import com.starpiece.typen.application.viewmodel.element.ShapeElementRebuilder
import com.starpiece.typen.document.model.Document
import com.starpiece.typen.document.ElementId
import com.starpiece.typen.document.model.ImageElement
import com.starpiece.typen.document.model.Page
import com.starpiece.typen.document.model.PageElement
import com.starpiece.typen.document.PageId
import com.starpiece.typen.document.PageMargins
import com.starpiece.typen.document.PageSettings
import com.starpiece.typen.document.PageSize
import com.starpiece.typen.document.model.PermanentPage
import com.starpiece.typen.document.model.ShapeElement
import com.starpiece.typen.document.ElementTransform
import com.starpiece.typen.document.HandlePosition
import com.starpiece.typen.core.testing.BaseTest
import com.starpiece.typen.document.PointEMU
import com.starpiece.typen.document.RectEMU
import com.starpiece.typen.document.ShapeGeometry
import com.starpiece.typen.document.ShapeStyle
import com.starpiece.typen.document.ShapeType
import com.starpiece.typen.presentation.compose.screens.input.ElementInputHandler
import com.starpiece.typen.presentation.compose.screens.input.testElementInputHandler
import com.starpiece.typen.presentation.gesture.GrabBase
import com.starpiece.typen.presentation.gesture.HitTarget
import com.starpiece.typen.document.model.domain.testing.testImage
import com.starpiece.typen.document.model.domain.testing.testMedia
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
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Before
import org.junit.Test
import com.starpiece.typen.document.layout.domain.DefaultElementPagePlacement
import com.starpiece.typen.document.layout.domain.crop.DefaultImageCropGeometry

/**
 * [ElementInputHandler.resolveGrabController] 단위 테스트 — grab controller 직접 매핑 검증.
 *
 * # 검증 영역
 *
 * - **self re-grab 직접 매핑**: baked `elementId == selectedId` 면 page-keyed resolve 를 건너뛰고
 *   controller 를 직접 매핑(resolve 0). select 부작용 0.
 * - **first-select resolve 경로**: 미선택 element 첫 body-tap 은 resolve 로 controller 획득 +
 *   select 선행.
 * - **handle grab 직접 매핑**: grabbedHandle non-null 도 selectedId 기준 직접 매핑.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class ElementGrabDragTest : BaseTest() {

    private lateinit var editorViewModel: EditorViewModel
    private lateinit var documentFlow: MutableStateFlow<Document>
    private val ownerPageId: PageId = PageId.generate()

    @Before
    fun setUp() {
        Dispatchers.setMain(UnconfinedTestDispatcher())
        editorViewModel = mockk(relaxed = true)
        documentFlow = MutableStateFlow(documentWith(emptyList()))
        every { editorViewModel.document } returns documentFlow.asStateFlow()
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    private fun shapeController(scope: kotlinx.coroutines.CoroutineScope) =
        ElementTransformController(editorViewModel, ShapeElementRebuilder(), ShapeElement::class, DefaultElementPagePlacement(), DefaultImageCropGeometry(), scope)

    private fun imageController(scope: kotlinx.coroutines.CoroutineScope) =
        ElementTransformController(editorViewModel, ImageElementRebuilder(), ImageElement::class, DefaultElementPagePlacement(), DefaultImageCropGeometry(), scope)

    private fun bodyHit(elementId: ElementId, pageId: PageId = ownerPageId) =
        HitTarget.Element(elementId, null, GrabBase(pageId, PointEMU(Emu(500), Emu(500))))

    private fun handleHit(elementId: ElementId, pageId: PageId = ownerPageId) =
        HitTarget.Element(elementId, HandlePosition.BOTTOM_RIGHT, GrabBase(pageId, PointEMU(Emu(500), Emu(500))))

    // ---------- resolveGrabController (직접 매핑) ----------

    @Test
    fun `resolveGrabController — 선택 shape 본체 self re-grab 직접 매핑(resolve 0, select 부작용 0)`() = runTest {
        val shape = shapeAt(0, 0, 1000, 1000, zOrder = 0)
        documentFlow.value = documentWith(listOf(shape))
        val sc = shapeController(backgroundScope)
        val ic = imageController(backgroundScope)
        sc.select(shape.id)
        // hitTestOverlay 가 호출되면 다른 element 를 반환하도록 두어, 직접 매핑이 resolve 를 우회함을 증명.
        val foreign = shapeAt(0, 0, 1000, 1000, zOrder = 9)
        val set = ElementControllerSet(sc, ic, hitTestOverlay = { _, _, _ -> foreign })

        val controller = testElementInputHandler(set).resolveGrabController(bodyHit(shape.id))

        // resolve 우회 → 선택된 shapeController 직접 반환(foreign 미참조).
        assertSame(sc, controller)
        assertEquals(shape.id, sc.selectedId.value)
        assertNull(ic.selectedId.value)
    }

    @Test
    fun `resolveGrabController — 선택 image 본체 self re-grab 직접 매핑(동형)`() = runTest {
        val image = imageAt(0, 0, 1000, 1000, zOrder = 0)
        documentFlow.value = documentWith(listOf(image))
        val sc = shapeController(backgroundScope)
        val ic = imageController(backgroundScope)
        ic.select(image.id)
        val set = ElementControllerSet(sc, ic, hitTestOverlay = { _, _, _ -> null })

        val controller = testElementInputHandler(set).resolveGrabController(bodyHit(image.id))

        assertSame(ic, controller)
        assertEquals(image.id, ic.selectedId.value)
        assertNull(sc.selectedId.value)
    }

    @Test
    fun `resolveGrabController — 미선택 element 첫 body-tap 은 resolve select 경로(직접 매핑 아님)`() = runTest {
        val shape = shapeAt(0, 0, 1000, 1000, zOrder = 0)
        documentFlow.value = documentWith(listOf(shape))
        val sc = shapeController(backgroundScope)
        val ic = imageController(backgroundScope)
        // 미선택 상태 — 직접 매핑 분기 미진입, resolve 가 element FIND → select 선행.
        val set = ElementControllerSet(sc, ic, hitTestOverlay = { _, _, _ -> shape })

        val controller = testElementInputHandler(set).resolveGrabController(bodyHit(shape.id))

        assertSame(sc, controller)
        // first-select 분기: resolve.select() 가 선택 진입을 선행.
        assertEquals(shape.id, sc.selectedId.value)
    }

    @Test
    fun `resolveGrabController — 미선택 element 본체 tap 이 resolve miss 면 controller null`() = runTest {
        val sc = shapeController(backgroundScope)
        val ic = imageController(backgroundScope)
        val set = ElementControllerSet(sc, ic, hitTestOverlay = { _, _, _ -> null })

        val controller = testElementInputHandler(set).resolveGrabController(bodyHit(ElementId.generate()))

        assertNull(controller)
        assertNull(sc.selectedId.value)
        assertNull(ic.selectedId.value)
    }

    @Test
    fun `resolveGrabController — handle grab 직접 매핑(selectedId 기준, resolve 0)`() = runTest {
        val shape = shapeAt(0, 0, 1000, 1000, zOrder = 0)
        documentFlow.value = documentWith(listOf(shape))
        val sc = shapeController(backgroundScope)
        val ic = imageController(backgroundScope)
        sc.select(shape.id)
        val set = ElementControllerSet(sc, ic, hitTestOverlay = { _, _, _ -> error("handle grab 은 resolve 미호출") })

        val controller = testElementInputHandler(set).resolveGrabController(handleHit(shape.id))

        assertSame(sc, controller)
    }

    // ---------- fixtures ----------

    private fun shapeAt(left: Int, top: Int, right: Int, bottom: Int, zOrder: Int): ShapeElement =
        ShapeElement(
            id = ElementId.generate(),
            bounds = RectEMU(Emu(left.toLong()), Emu(top.toLong()), Emu(right.toLong()), Emu(bottom.toLong())),
            zOrder = zOrder,
            shapeType = ShapeType.RECTANGLE,
            geometry = ShapeGeometry(
                vertices = listOf(
                    PointEMU(Emu(left.toLong()), Emu(top.toLong())),
                    PointEMU(Emu(right.toLong()), Emu(bottom.toLong()))
                )
            ),
            style = ShapeStyle.DEFAULT,
            transform = ElementTransform.IDENTITY
        )

    private fun imageAt(left: Int, top: Int, right: Int, bottom: Int, zOrder: Int): ImageElement =
        testImage(
            id = ElementId.generate(),
            bounds = RectEMU(Emu(left.toLong()), Emu(top.toLong()), Emu(right.toLong()), Emu(bottom.toLong())),
            zOrder = zOrder,
            media = testMedia("media/img-${ElementId.generate().raw}.png"),
            mimeType = "image/png",
            transform = ElementTransform.IDENTITY
        )

    private fun documentWith(overlays: List<PageElement>): Document {
        val base = Document.createEmpty()
        val basePage = base.pages.first() as PermanentPage
        val customPage = PermanentPage(
            id = ownerPageId,
            pageSettings = PageSettings(
                pageSize = PageSize(widthEmu = Emu(10_000_000L), heightEmu = Emu(10_000_000L)),
                margins = PageMargins(top = Emu(0L), right = Emu(0L), bottom = Emu(0L), left = Emu(0L))
            ),
            overlays = overlays,
            flow = basePage.flow,
            ephemeralPageIds = emptyList()
        )
        return Document(id = base.id, pages = listOf<Page>(customPage), metadata = null)
    }
}
