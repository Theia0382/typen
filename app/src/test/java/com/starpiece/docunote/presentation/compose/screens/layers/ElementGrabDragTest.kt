package com.starpiece.docunote.presentation.compose.screens.layers

import com.starpiece.docunote.BaseTest
import com.starpiece.docunote.application.viewmodel.EditorViewModel
import com.starpiece.docunote.application.viewmodel.element.ElementControllerSet
import com.starpiece.docunote.application.viewmodel.element.ElementTransformController
import com.starpiece.docunote.application.viewmodel.element.ImageElementRebuilder
import com.starpiece.docunote.application.viewmodel.element.ShapeElementRebuilder
import com.starpiece.docunote.domain.document.model.Document
import com.starpiece.docunote.domain.document.model.ElementId
import com.starpiece.docunote.domain.document.model.ImageElement
import com.starpiece.docunote.domain.document.model.Page
import com.starpiece.docunote.domain.document.model.PageElement
import com.starpiece.docunote.domain.document.model.PageId
import com.starpiece.docunote.domain.document.model.PageMargins
import com.starpiece.docunote.domain.document.model.PageSettings
import com.starpiece.docunote.domain.document.model.PageSize
import com.starpiece.docunote.domain.document.model.PermanentPage
import com.starpiece.docunote.domain.document.model.ShapeElement
import com.starpiece.docunote.domain.layout.model.ElementTransform
import com.starpiece.docunote.domain.layout.model.HandlePosition
import com.starpiece.docunote.domain.layout.model.PointEMU
import com.starpiece.docunote.domain.layout.model.RectEMU
import com.starpiece.docunote.domain.shape.model.ShapeGeometry
import com.starpiece.docunote.domain.shape.model.ShapeStyle
import com.starpiece.docunote.domain.shape.model.ShapeType
import com.starpiece.docunote.presentation.gesture.GrabBase
import com.starpiece.docunote.presentation.gesture.HitTarget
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
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/**
 * [resolveGrabController] / [shouldFrameSkip] 단위 테스트 — grab 직접 매핑(D5) + drag-loop
 * frame-skip owner-anchor 정합(D1 fix-scope) 검증.
 *
 * # 검증 영역
 *
 * - **self re-grab 직접 매핑**: baked `elementId == selectedId` 면 page-keyed resolve 를 건너뛰고
 *   controller 를 직접 매핑(resolve 0). select 부작용 0.
 * - **first-select resolve 경로**: 미선택 element 첫 body-tap 은 resolve 로 controller 획득 +
 *   select 선행.
 * - **handle grab 직접 매핑**: grabbedHandle non-null 도 selectedId 기준 직접 매핑.
 * - **frame-skip owner anchor**: owner=band 면 frame-skip 미발생(추종), owner≠band 면 frame-skip.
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
        ElementTransformController(editorViewModel, ShapeElementRebuilder(), ShapeElement::class, scope)

    private fun imageController(scope: kotlinx.coroutines.CoroutineScope) =
        ElementTransformController(editorViewModel, ImageElementRebuilder(), ImageElement::class, scope)

    private fun bodyHit(elementId: ElementId, pageId: PageId = ownerPageId) =
        HitTarget.Element(elementId, null, GrabBase(pageId, PointEMU(500, 500)))

    private fun handleHit(elementId: ElementId, pageId: PageId = ownerPageId) =
        HitTarget.Element(elementId, HandlePosition.BOTTOM_RIGHT, GrabBase(pageId, PointEMU(500, 500)))

    // ---------- resolveGrabController (D5 직접 매핑) ----------

    @Test
    fun `resolveGrabController — 선택 shape 본체 self re-grab 직접 매핑(resolve 0, select 부작용 0)`() = runTest {
        val shape = shapeAt(0, 0, 1000, 1000, zOrder = 0)
        documentFlow.value = documentWith(listOf(shape))
        val sc = shapeController(backgroundScope)
        val ic = imageController(backgroundScope)
        sc.select(shape.id)
        // hitTestOverlay 가 호출되면 다른 element 를 반환하도록 두어, 직접 매핑이 resolve 를 우회함을 증명.
        val foreign = shapeAt(0, 0, 1000, 1000, zOrder = 9)
        val set = ElementControllerSet(sc, ic, hitTestOverlay = { _, _ -> foreign })

        val controller = resolveGrabController(bodyHit(shape.id), set)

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
        val set = ElementControllerSet(sc, ic, hitTestOverlay = { _, _ -> null })

        val controller = resolveGrabController(bodyHit(image.id), set)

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
        val set = ElementControllerSet(sc, ic, hitTestOverlay = { _, _ -> shape })

        val controller = resolveGrabController(bodyHit(shape.id), set)

        assertSame(sc, controller)
        // first-select 분기: resolve.select() 가 선택 진입을 선행.
        assertEquals(shape.id, sc.selectedId.value)
    }

    @Test
    fun `resolveGrabController — 미선택 element 본체 tap 이 resolve miss 면 controller null`() = runTest {
        val sc = shapeController(backgroundScope)
        val ic = imageController(backgroundScope)
        val set = ElementControllerSet(sc, ic, hitTestOverlay = { _, _ -> null })

        val controller = resolveGrabController(bodyHit(ElementId.generate()), set)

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
        val set = ElementControllerSet(sc, ic, hitTestOverlay = { _, _ -> error("handle grab 은 resolve 미호출") })

        val controller = resolveGrabController(handleHit(shape.id), set)

        assertSame(sc, controller)
    }

    // ---------- shouldFrameSkip (D1 fix-scope owner anchor) ----------

    @Test
    fun `shouldFrameSkip — owner=band(curPageId == grabOwnerPageId) 면 frame-skip 미발생`() {
        val owner = PageId.generate()
        // owner=band 최빈 케이스 — 매 프레임 curHit.pageId(band) == grabOwnerPageId(owner) → 추종.
        assertFalse(shouldFrameSkip(curPageId = owner, grabOwnerPageId = owner))
    }

    @Test
    fun `shouldFrameSkip — owner≠band(curPageId != grabOwnerPageId) 면 frame-skip`() {
        val owner = PageId.generate()
        val band = PageId.generate()
        assertTrue(shouldFrameSkip(curPageId = band, grabOwnerPageId = owner))
    }

    // ---------- fixtures ----------

    private fun shapeAt(left: Int, top: Int, right: Int, bottom: Int, zOrder: Int): ShapeElement =
        ShapeElement(
            id = ElementId.generate(),
            bounds = RectEMU(left.toLong(), top.toLong(), right.toLong(), bottom.toLong()),
            zOrder = zOrder,
            shapeType = ShapeType.RECTANGLE,
            geometry = ShapeGeometry(
                vertices = listOf(
                    PointEMU(left.toLong(), top.toLong()),
                    PointEMU(right.toLong(), bottom.toLong())
                )
            ),
            style = ShapeStyle.DEFAULT,
            transform = ElementTransform.IDENTITY
        )

    private fun imageAt(left: Int, top: Int, right: Int, bottom: Int, zOrder: Int): ImageElement =
        ImageElement(
            id = ElementId.generate(),
            bounds = RectEMU(left.toLong(), top.toLong(), right.toLong(), bottom.toLong()),
            zOrder = zOrder,
            referenceKey = "media/img-${ElementId.generate().raw}.png",
            mimeType = "image/png",
            transform = ElementTransform.IDENTITY
        )

    private fun documentWith(overlays: List<PageElement>): Document {
        val base = Document.createEmpty()
        val basePage = base.pages.first() as PermanentPage
        val customPage = PermanentPage(
            id = ownerPageId,
            pageSettings = PageSettings(
                pageSize = PageSize(widthEmu = 10_000_000L, heightEmu = 10_000_000L),
                margins = PageMargins(top = 0L, right = 0L, bottom = 0L, left = 0L)
            ),
            overlays = overlays,
            flow = basePage.flow,
            ephemeralPageIds = emptyList()
        )
        return Document(id = base.id, pages = listOf<Page>(customPage), metadata = null)
    }
}
