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
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test
import com.starpiece.typen.document.layout.domain.DefaultElementPagePlacement
import com.starpiece.typen.document.layout.domain.crop.DefaultImageCropGeometry

/**
 * [ElementInputHandler.contextMenu] body 분기 동형 교정(R-INV) 단위 테스트.
 *
 * [ElementInputHandler.contextMenu] 가 대상 controller 를 [ElementInputHandler.resolveGrabController] 로 찾을 때, context menu 발화
 * 경로의 select 부작용이 grab 경로와 정확히 동형임을 검증한다.
 *
 * # R-INV (select 부작용 동형성)
 *
 * - 미선택 element 의 첫 body long-press → 정확히 **1회** select.
 * - 이미 선택된 element 의 self re-grab(body) → **0회** select.
 * - handle long-press → **0회** select.
 *
 * # foreign-wiring oracle
 *
 * `selectedId.value` 단독 관측은 0-vs-1 select 구별에 불충분하다 — self re-grab 의 오류성 재-select
 * 는 동일 id 재할당이라 상태가 불변이기 때문이다. 따라서 self re-grab / handle 케이스에서
 * `hitTestOverlay` 를 **다른 id 의 foreign element** 로 배선한다. 오류성 `resolve().select()` 가
 * 발생하면 `selectedId` 가 foreign.id 로 뒤집히므로, `assertEquals(originalSelectedId, selectedId)`
 * 가 그 위반을 포착한다 (ElementGrabDragTest.kt 의 foreign-wiring 기법 차용).
 */
@OptIn(ExperimentalCoroutinesApi::class)
class ElementContextMenuExecuteTest : BaseTest() {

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

    // ---------- (i) 미선택 body 첫 long-press → select 1회 + 발화 ----------

    @Test
    fun `contextMenu — 미선택 body 첫 long-press 는 select 1회 + cross-type deselect + 발화`() = runTest {
        val shape = shapeAt(0, 0, 1000, 1000, zOrder = 0)
        val otherImage = imageAt(0, 0, 1000, 1000, zOrder = 1)
        documentFlow.value = documentWith(listOf(shape, otherImage))
        val sc = shapeController(backgroundScope)
        val ic = imageController(backgroundScope)
        // 반대 type(image) 을 사전 선택 — first-select 가 cross-type mutual-exclusion arm 을
        // 실제로 구동하도록 한다 (사전 선택 없으면 ic.selectedId 가 처음부터 null 이라
        // assertNull(ic.selectedId.value) 가 항진(vacuous) — deselect 경로 미관측).
        ic.select(otherImage.id)
        // 사전 선택된 image 에 먼저 context menu 신호를 세운다 — cross-type deselect 가 반대
        // type 의 신호까지 실제로 지우는지(P81 순서 불변식)를 이 신호로 재측정한다.
        ic.requestContextMenu(otherImage.id)
        // 미선택 shape — resolve 가 element FIND → first-select 선행.
        val set = ElementControllerSet(sc, ic, hitTestOverlay = { _, _, _ -> shape })

        testElementInputHandler(set).contextMenu(bodyHit(shape.id))

        // first-select 1회: selectedId 가 대상 element 로 진입.
        assertEquals(shape.id, sc.selectedId.value)
        // cross-type deselect 1회: 사전 선택된 image 선택이 실제로 해제됨 (active assertion).
        assertNull(ic.selectedId.value)
        // P81 순서 불변식 — 반대 type(image) 신호는 deselect() 와 함께 소거된다.
        assertNull(ic.contextMenuRequest.value)
        // requestContextMenu 발화 — 신호는 대상 element id 만 싣는다(대상 신호는 생존).
        val request = sc.contextMenuRequest.value
        assertNotNull(request)
        assertEquals(shape.id, request!!.elementId)
    }

    // ---------- (ii) self re-grab(body) → select 0회 + 발화 ----------
    //
    // pre-fix RED 기여 케이스는 본 (ii) 단독이다. 교정 전 gate(`hit.grabbedHandle != null` 단독)
    // 에서는 self re-grab(handle==null 이나 이미 선택) 이 Branch B 로 떨어져 오류성 resolve().select()
    // 가 재실행되고, foreign-wiring 으로 selectedId 가 foreign.id 로 뒤집혀 RED 였다. (iii) handle /
    // (i) first-select 는 교정 전에도 GREEN(handle 은 직접 매핑, first-select 는 정상 1회 select).

    @Test
    fun `contextMenu — 선택 shape self re-grab 은 select 0회 + 발화 (foreign-wiring oracle)`() = runTest {
        val shape = shapeAt(0, 0, 1000, 1000, zOrder = 0)
        // foreign 은 오류성 select 가 실제로 selectedId 를 뒤집을 수 있도록 document 에 존재해야 한다
        // (select 는 findElement 로 document 존재를 검증하므로 — selectedId 단독 관측 불충분의 정확한 봉인).
        val foreign = shapeAt(0, 0, 1000, 1000, zOrder = 9)
        documentFlow.value = documentWith(listOf(shape, foreign))
        val sc = shapeController(backgroundScope)
        val ic = imageController(backgroundScope)
        sc.select(shape.id)
        val originalSelectedId = sc.selectedId.value
        // 오류성 resolve().select() 가 발생하면 selectedId 가 foreign.id 로 뒤집히도록 배선.
        val set = ElementControllerSet(sc, ic, hitTestOverlay = { _, _, _ -> foreign })

        testElementInputHandler(set).contextMenu(bodyHit(shape.id))

        // select 0회 — selectedId 가 foreign 으로 뒤집히지 않음 (selectedId 단독 관측으로는 불충분, foreign-wiring 으로 포착).
        assertEquals(originalSelectedId, sc.selectedId.value)
        assertNull(ic.selectedId.value)
        // 발화는 정상.
        val request = sc.contextMenuRequest.value
        assertNotNull(request)
        assertEquals(shape.id, request!!.elementId)
    }

    // ---------- (iii) handle long-press → select 0회 + 발화 ----------

    @Test
    fun `contextMenu — handle long-press 는 select 0회 + 발화 (resolve 미호출)`() = runTest {
        val shape = shapeAt(0, 0, 1000, 1000, zOrder = 0)
        documentFlow.value = documentWith(listOf(shape))
        val sc = shapeController(backgroundScope)
        val ic = imageController(backgroundScope)
        sc.select(shape.id)
        val originalSelectedId = sc.selectedId.value
        // handle 직접 매핑이면 resolve 자체가 호출되지 않아야 함 — 호출 시 error.
        val set = ElementControllerSet(sc, ic, hitTestOverlay = { _, _, _ -> error("handle long-press 는 resolve 미호출") })

        testElementInputHandler(set).contextMenu(handleHit(shape.id))

        assertEquals(originalSelectedId, sc.selectedId.value)
        val request = sc.contextMenuRequest.value
        assertNotNull(request)
        assertEquals(shape.id, request!!.elementId)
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
