package com.starpiece.typen.application.viewmodel.element

import com.starpiece.typen.application.viewmodel.EditorViewModel
import com.starpiece.typen.document.Emu
import com.starpiece.typen.document.model.Document
import com.starpiece.typen.document.ElementId
import com.starpiece.typen.document.model.ImageElement
import com.starpiece.typen.document.model.PageElement
import com.starpiece.typen.document.model.Page
import com.starpiece.typen.document.PageId
import com.starpiece.typen.document.PageSettings
import com.starpiece.typen.document.model.PermanentPage
import com.starpiece.typen.document.model.ShapeElement
import com.starpiece.typen.document.ElementTransform
import com.starpiece.typen.document.PointEMU
import com.starpiece.typen.document.RectEMU
import com.starpiece.typen.document.ShapeGeometry
import com.starpiece.typen.document.ShapeStyle
import com.starpiece.typen.document.ShapeType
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
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import com.starpiece.typen.document.model.domain.testing.testMedia
import com.starpiece.typen.document.model.domain.testing.testImage
import com.starpiece.typen.core.testing.BaseTest
import com.starpiece.typen.document.layout.domain.DefaultElementPagePlacement
import com.starpiece.typen.document.layout.domain.crop.DefaultImageCropGeometry

/**
 * [ElementControllerSet] hit 단일 권위 단위 테스트.
 *
 * # 검증 영역
 *
 * - **단일 hitTestOverlay 호출 + type-dispatch**: resolve 가 콜백 1회 호출 후 element type 으로
 *   올바른 controller 선택 (per-type narrowing 없음). 합성 순서·후보 판정 자체는
 *   `OverlayHitTest`(레이아웃 엔진 협력 객체)가 소유(가드
 *   `ElementControllerSetCandidateGuardTest`) — 본 파일은 hit 결과의 type-dispatch 만 검증한다.
 * - **miss / 미배선**: 콜백 null → resolve null.
 * - **deselectAll**: 두 controller 선택 해제.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class ElementControllerSetTest : BaseTest() {

    private lateinit var editorViewModel: EditorViewModel
    private lateinit var documentFlow: MutableStateFlow<Document>
    private val pageId: PageId = PageId.generate()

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

    // ========================================
    // resolve — type-dispatch
    // ========================================

    @Test
    fun `resolve — Shape hit 시 shapeController 선택`() = runTest {
        val shape = shapeAt(0, 0, 1000, 1000, zOrder = 0)
        val sc = shapeController(backgroundScope)
        val ic = imageController(backgroundScope)
        val set = ElementControllerSet(sc, ic, hitTestOverlay = { _, _, _ -> shape })

        val resolution = set.resolve(pageId, PointEMU(Emu(500), Emu(500)))

        assertSame(sc, resolution?.controller)
        assertEquals(shape.id, resolution?.element?.id)
        assertTrue(resolution?.element is ShapeElement)
    }

    @Test
    fun `resolve — Image hit 시 imageController 선택`() = runTest {
        val image = imageAt(0, 0, 1000, 1000, zOrder = 0)
        val sc = shapeController(backgroundScope)
        val ic = imageController(backgroundScope)
        val set = ElementControllerSet(sc, ic, hitTestOverlay = { _, _, _ -> image })

        val resolution = set.resolve(pageId, PointEMU(Emu(500), Emu(500)))

        assertSame(ic, resolution?.controller)
        assertTrue(resolution?.element is ImageElement)
    }

    // ========================================
    // hit 결과 type-dispatch (mixed-overlap)
    // ========================================

    @Test
    fun `resolve — hit 결과가 Image 면 imageController 선택 (Shape 겹침 무관)`() = runTest {
        // 합성 순서·후보 판정 자체는 실 엔진(LayoutEngineImpl)의 소관이며
        // ElementControllerSetCandidateGuardTest 가 실측한다 — 본 테스트는 콜백이 이미 정한
        // hit 결과(Image)를 resolve 가 올바른 controller 로 dispatch 하는지만 본다.
        val shape = shapeAt(0, 0, 1000, 1000, zOrder = 0)
        val image = imageAt(0, 0, 1000, 1000, zOrder = 1)
        documentFlow.value = documentWith(listOf(shape, image))

        val sc = shapeController(backgroundScope)
        val ic = imageController(backgroundScope)
        val set = ElementControllerSet(sc, ic, hitTestOverlay = { _, _, _ -> image })

        val resolution = set.resolve(pageId, PointEMU(Emu(500), Emu(500)))

        assertSame(ic, resolution?.controller)
        assertEquals(image.id, resolution?.element?.id)
    }

    // ========================================
    // pageId-scoped (multi-page 오hit 결손 해소)
    // ========================================

    @Test
    fun `resolve — page A element 가 page B 좌표로 오hit 안 됨 (pageId-scoped)`() = runTest {
        // page A 에만 element 가 있고, page B 의 동일 좌표로 resolve → null.
        // 도메인 hitTestOverlay 는 pageId 로 Page 를 먼저 선택하므로(LayoutEngineImpl), 본 콜백도
        // pageId 를 검사한다. VM 의 구 findImageAt/hitTest 는 pageId 필터가 없어 전 page 를 순회 →
        // 오hit 가능했으나, hitTestOverlay 위임으로 결손이 해소됨을 검증한다.
        val pageA = PageId.generate()
        val pageB = PageId.generate()
        val shapeOnA = shapeAt(0, 0, 1000, 1000, zOrder = 0)
        val sc = shapeController(backgroundScope)
        val ic = imageController(backgroundScope)
        val set = ElementControllerSet(sc, ic, hitTestOverlay = { requestedPageId, point, _ ->
            // pageId-scoped: requestedPageId == pageA 일 때만 shapeOnA 후보.
            if (requestedPageId == pageA && shapeOnA.bounds.contains(point.x, point.y)) shapeOnA else null
        })

        // page A 좌표 → hit.
        assertSame(sc, set.resolve(pageA, PointEMU(Emu(500), Emu(500)))?.controller)
        // page B 의 동일 좌표 → page A element 로 오hit 되지 않음.
        assertNull(set.resolve(pageB, PointEMU(Emu(500), Emu(500))))
    }

    // ========================================
    // miss / 미배선
    // ========================================

    @Test
    fun `resolve — miss(콜백 null) 시 null`() = runTest {
        val set = ElementControllerSet(
            shapeController(backgroundScope),
            imageController(backgroundScope),
            hitTestOverlay = { _, _, _ -> null }
        )

        assertNull(set.resolve(pageId, PointEMU(Emu(500), Emu(500))))
    }

    @Test
    fun `resolve — 콜백 미배선(default) 시 null`() = runTest {
        // default hitTestOverlay = { _, _, _ -> null } (합성 site 주입 전 안전 no-hit).
        val set = ElementControllerSet(shapeController(backgroundScope), imageController(backgroundScope))

        assertNull(set.resolve(pageId, PointEMU(Emu(500), Emu(500))))
    }

    // ========================================
    // deselectAll
    // ========================================

    @Test
    fun `deselectAll — 두 controller 선택 해제`() = runTest {
        val shape = shapeAt(0, 0, 1000, 1000, zOrder = 0)
        val image = imageAt(2000, 2000, 3000, 3000, zOrder = 0)
        documentFlow.value = documentWith(listOf(shape, image))
        val sc = shapeController(backgroundScope)
        val ic = imageController(backgroundScope)
        sc.select(shape.id)
        ic.select(image.id)
        val set = ElementControllerSet(sc, ic)

        set.deselectAll()

        assertNull(sc.selectedId.value)
        assertNull(ic.selectedId.value)
    }

    // ========================================
    // select / deselect hook 콜백 경유 (VM 고유 hook 보존)
    // ========================================

    @Test
    fun `resolve select — Shape hit 시 onSelectShape 콜백 경유`() = runTest {
        val shape = shapeAt(0, 0, 1000, 1000, zOrder = 0)
        documentFlow.value = documentWith(listOf(shape))
        val sc = shapeController(backgroundScope)
        val ic = imageController(backgroundScope)
        var selectedViaHook: ElementId? = null
        val set = ElementControllerSet(
            sc, ic,
            hitTestOverlay = { _, _, _ -> shape },
            onSelectShape = { selectedViaHook = it }
        )

        val resolution = set.resolve(pageId, PointEMU(Emu(500), Emu(500)))
        resolution?.select?.invoke()

        // raw controller.select 가 아니라 onSelectShape 콜백이 호출됨 (Shape 스타일 백업 wrap 보존).
        assertEquals(shape.id, selectedViaHook)
        assertNull(sc.selectedId.value) // 콜백이 raw select 를 호출하지 않으므로 controller 미선택.
    }

    @Test
    fun `resolve select — Image hit 시 onSelectImage 콜백 경유`() = runTest {
        val image = imageAt(0, 0, 1000, 1000, zOrder = 0)
        documentFlow.value = documentWith(listOf(image))
        val sc = shapeController(backgroundScope)
        val ic = imageController(backgroundScope)
        var selectedViaHook: ElementId? = null
        val set = ElementControllerSet(
            sc, ic,
            hitTestOverlay = { _, _, _ -> image },
            onSelectImage = { selectedViaHook = it }
        )

        set.resolve(pageId, PointEMU(Emu(500), Emu(500)))?.select?.invoke()

        assertEquals(image.id, selectedViaHook)
    }

    @Test
    fun `deselectAll — onDeselect 콜백 경유`() = runTest {
        val sc = shapeController(backgroundScope)
        val ic = imageController(backgroundScope)
        var shapeDeselected = false
        var imageDeselected = false
        val set = ElementControllerSet(
            sc, ic,
            onDeselectShape = { shapeDeselected = true },
            onDeselectImage = { imageDeselected = true }
        )

        set.deselectAll()

        assertTrue(shapeDeselected)
        assertTrue(imageDeselected)
    }

    // ========================================
    // cross-type 단일 선택 (mutual exclusion)
    // ========================================

    @Test
    fun `resolve select — Shape hit 시 Image 선택 먼저 해제 (cross-type 단일 선택)`() = runTest {
        // 이미지가 선택된 상태에서 도형 body hit → resolution.select() 가 onDeselectImage 를 먼저,
        // onSelectShape 를 그 다음 호출하여 전역 단일 선택을 보장하는지 검증(두 element 동시 선택
        // 회귀 차단).
        val shape = shapeAt(0, 0, 1000, 1000, zOrder = 0)
        documentFlow.value = documentWith(listOf(shape))
        val sc = shapeController(backgroundScope)
        val ic = imageController(backgroundScope)
        val callOrder = mutableListOf<String>()
        val set = ElementControllerSet(
            sc, ic,
            hitTestOverlay = { _, _, _ -> shape },
            onSelectShape = { callOrder.add("selectShape") },
            onDeselectImage = { callOrder.add("deselectImage") }
        )

        set.resolve(pageId, PointEMU(Emu(500), Emu(500)))?.select?.invoke()

        // 반대 type(Image) deselect 가 Shape select 보다 먼저 호출됨.
        assertEquals(listOf("deselectImage", "selectShape"), callOrder)
    }

    @Test
    fun `resolve select — Image hit 시 Shape 선택 먼저 해제 (cross-type 단일 선택)`() = runTest {
        val image = imageAt(0, 0, 1000, 1000, zOrder = 0)
        documentFlow.value = documentWith(listOf(image))
        val sc = shapeController(backgroundScope)
        val ic = imageController(backgroundScope)
        val callOrder = mutableListOf<String>()
        val set = ElementControllerSet(
            sc, ic,
            hitTestOverlay = { _, _, _ -> image },
            onSelectImage = { callOrder.add("selectImage") },
            onDeselectShape = { callOrder.add("deselectShape") }
        )

        set.resolve(pageId, PointEMU(Emu(500), Emu(500)))?.select?.invoke()

        assertEquals(listOf("deselectShape", "selectImage"), callOrder)
    }

    @Test
    fun `resolve select — 실 controller 로 Shape 선택 시 Image controller 비선택 (동시 선택 부재)`() = runTest {
        // raw controller 콜백(default)로 cross-type deselect 가 실제 controller 상태에 반영되는지
        // end-to-end 검증. Shape·Image 가 같은 좌표에 겹쳐 있고 먼저 Image 가 선택된 상태에서 Shape
        // 를 body hit 으로 선택하면 imageController 선택이 해제되어야 한다.
        val shape = shapeAt(0, 0, 1000, 1000, zOrder = 0)
        val image = imageAt(0, 0, 1000, 1000, zOrder = 1)
        documentFlow.value = documentWith(listOf(shape, image))
        val sc = shapeController(backgroundScope)
        val ic = imageController(backgroundScope)
        // 먼저 Image 선택.
        ic.select(image.id)
        assertEquals(image.id, ic.selectedId.value)

        // hitTestOverlay 가 Shape 를 반환하도록 모사(zOrder 무관 — 본 검증은 cross-type deselect).
        val set = ElementControllerSet(sc, ic, hitTestOverlay = { _, _, _ -> shape })

        set.resolve(pageId, PointEMU(Emu(500), Emu(500)))?.select?.invoke()

        // Shape 선택 + Image 선택 해제 (동시 선택 부재).
        assertEquals(shape.id, sc.selectedId.value)
        assertNull(ic.selectedId.value)
    }

    // ========================================
    // Fixtures
    // ========================================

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
            id = pageId,
            pageSettings = PageSettings.DEFAULT,
            overlays = overlays,
            flow = basePage.flow,
            ephemeralPageIds = emptyList()
        )
        return Document(id = base.id, pages = listOf<Page>(customPage), metadata = null)
    }
}
