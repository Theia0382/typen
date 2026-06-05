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
import com.starpiece.docunote.domain.document.model.PageSettings
import com.starpiece.docunote.domain.document.model.PermanentPage
import com.starpiece.docunote.domain.document.model.ShapeElement
import com.starpiece.docunote.domain.layout.TransformState
import com.starpiece.docunote.domain.layout.model.ElementTransform
import com.starpiece.docunote.domain.layout.model.HandlePosition
import com.starpiece.docunote.domain.layout.model.Point2D
import com.starpiece.docunote.domain.layout.model.PointEMU
import com.starpiece.docunote.domain.layout.model.RectEMU
import com.starpiece.docunote.domain.shape.model.ShapeGeometry
import com.starpiece.docunote.domain.shape.model.ShapeStyle
import com.starpiece.docunote.domain.shape.model.ShapeType
import com.starpiece.docunote.presentation.gesture.HitTarget
import com.starpiece.docunote.presentation.rendering.InputCoordinateResolver
import com.starpiece.docunote.presentation.rendering.PageLocalHit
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
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/**
 * [resolveHit] 단위 테스트 — down 시점 [HitTarget] 산출 + select 부작용 0 검증.
 *
 * # 검증 영역
 *
 * - **page miss** → [HitTarget.Empty].
 * - **body hit** → [HitTarget.Element] (grabbedHandle null) + **선택 부작용 0** (resolve 의 select
 *   람다 미실행 → controller selectedId 가 null 로 유지).
 * - **element miss (page hit)** → 선택 존재 시 [HitTarget.Empty] (빈 영역 탭 = 해제 의도) /
 *   선택 없음 시 [HitTarget.Text] (cursor 배치 가능 영역).
 * - **elementControllers null** → page hit 여부로만 Text / Empty.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class ResolveHitTest : BaseTest() {

    private lateinit var editorViewModel: EditorViewModel
    private lateinit var documentFlow: MutableStateFlow<Document>
    private lateinit var resolver: InputCoordinateResolver
    private val pageId: PageId = PageId.generate()

    @Before
    fun setUp() {
        Dispatchers.setMain(UnconfinedTestDispatcher())
        editorViewModel = mockk(relaxed = true)
        documentFlow = MutableStateFlow(documentWith(emptyList()))
        every { editorViewModel.document } returns documentFlow.asStateFlow()
        resolver = mockk(relaxed = true)
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    private fun shapeController(scope: kotlinx.coroutines.CoroutineScope) =
        ElementTransformController(editorViewModel, ShapeElementRebuilder(), ShapeElement::class, scope)

    private fun imageController(scope: kotlinx.coroutines.CoroutineScope) =
        ElementTransformController(editorViewModel, ImageElementRebuilder(), ImageElement::class, scope)

    private fun stubResolver(hit: PageLocalHit?) {
        every {
            resolver.contentPixelToPageLocalEMU(any(), any(), any(), any(), any(), any(), any())
        } returns hit
    }

    private fun resolve(
        controllers: ElementControllerSet?,
        scale: Float = 1f
    ): HitTarget = resolveHit(
        document = documentFlow.value,
        downPosition = Point2D(100f, 100f),
        elementControllers = controllers,
        inputCoordinateResolver = resolver,
        transformStateProvider = { TransformState.IDENTITY.copy(scale = scale) },
        transformOriginScreenXProvider = { 0f },
        transformOriginScreenYProvider = { 0f },
        dpi = 160f
    )

    @Test
    fun `resolveHit — page miss 시 Empty`() = runTest {
        stubResolver(null)
        val set = ElementControllerSet(
            shapeController(backgroundScope),
            imageController(backgroundScope),
            hitTestOverlay = { _, _ -> null }
        )

        assertEquals(HitTarget.Empty, resolve(set))
    }

    @Test
    fun `resolveHit — body hit 시 Element(grabbedHandle null) + select 부작용 0`() = runTest {
        val shape = shapeAt(0, 0, 1000, 1000, zOrder = 0)
        documentFlow.value = documentWith(listOf(shape))
        stubResolver(PageLocalHit(pageId, PointEMU(500, 500)))
        val sc = shapeController(backgroundScope)
        val ic = imageController(backgroundScope)
        val set = ElementControllerSet(sc, ic, hitTestOverlay = { _, _ -> shape })

        val result = resolve(set)

        assertTrue(result is HitTarget.Element)
        val element = result as HitTarget.Element
        assertEquals(shape.id, element.elementId)
        assertNull(element.grabbedHandle)
        assertEquals(pageId, element.grabBase.pageId)
        assertEquals(PointEMU(500, 500), element.grabBase.point)
        // select 부작용 0 — resolveHit 은 resolve 의 hit 만 사용하고 select 람다를 실행하지 않는다.
        assertNull(sc.selectedId.value)
        assertNull(ic.selectedId.value)
    }

    @Test
    fun `resolveHit — element miss (page hit) 시 Text`() = runTest {
        stubResolver(PageLocalHit(pageId, PointEMU(500, 500)))
        val set = ElementControllerSet(
            shapeController(backgroundScope),
            imageController(backgroundScope),
            hitTestOverlay = { _, _ -> null }
        )

        assertEquals(HitTarget.Text, resolve(set))
    }

    @Test
    fun `resolveHit — elementControllers null + page hit 시 Text`() = runTest {
        stubResolver(PageLocalHit(pageId, PointEMU(500, 500)))

        assertEquals(HitTarget.Text, resolve(null))
    }

    @Test
    fun `resolveHit — elementControllers null + page miss 시 Empty`() = runTest {
        stubResolver(null)

        assertEquals(HitTarget.Empty, resolve(null))
    }

    // ========================================
    // D2.1 handle 반경 zoom 보정 (TC-F3b + R7)
    // ========================================

    @Test
    fun `resolveHit — 저배율(scale 0_5) handle 보정 반경으로 DEFAULT 밖 점 hit (TC-F3b)`() = runTest {
        // BOTTOM_RIGHT handle (1000000,1000000) 로부터 거리 120000 인 점.
        //   > DEFAULT_HANDLE_RADIUS(91440)  → scale 1 에서는 handle miss
        //   < 보정 반경(91440/0.5 = 182880) → scale 0.5 에서는 handle hit
        val shape = shapeAt(0, 0, 1_000_000, 1_000_000, zOrder = 0)
        documentFlow.value = documentWith(listOf(shape))
        val handlePoint = PointEMU(1_000_000 - 120_000, 1_000_000)
        stubResolver(PageLocalHit(pageId, handlePoint))
        val sc = shapeController(backgroundScope)
        val ic = imageController(backgroundScope)
        sc.select(shape.id)
        val set = ElementControllerSet(sc, ic, hitTestOverlay = { _, _ -> shape })

        // scale 1: 보정 반경 = DEFAULT → handle miss, body 로 fallthrough(Element grabbedHandle null).
        val atScale1 = resolve(set, scale = 1f)
        assertTrue(atScale1 is HitTarget.Element)
        assertNull((atScale1 as HitTarget.Element).grabbedHandle)

        // scale 0.5: 보정 반경 182880 → handle hit(grabbedHandle = BOTTOM_RIGHT).
        val atScale05 = resolve(set, scale = 0.5f)
        assertTrue(atScale05 is HitTarget.Element)
        val hit = atScale05 as HitTarget.Element
        assertEquals(shape.id, hit.elementId)
        assertEquals(HandlePosition.BOTTOM_RIGHT, hit.grabbedHandle)
    }

    @Test
    fun `resolveHit — 고배율(scale 2_0) 보정 반경이 DEFAULT 하한 보존 (R7)`() = runTest {
        // BOTTOM_RIGHT handle 로부터 거리 70000 인 점.
        //   > scale 2 의 미보정 축소 반경(91440/2 = 45720) → coerceAtLeast 없으면 miss
        //   < DEFAULT_HANDLE_RADIUS(91440)                 → 하한 보존 시 hit
        val shape = shapeAt(0, 0, 1_000_000, 1_000_000, zOrder = 0)
        documentFlow.value = documentWith(listOf(shape))
        val handlePoint = PointEMU(1_000_000 - 70_000, 1_000_000)
        stubResolver(PageLocalHit(pageId, handlePoint))
        val sc = shapeController(backgroundScope)
        val ic = imageController(backgroundScope)
        sc.select(shape.id)
        val set = ElementControllerSet(sc, ic, hitTestOverlay = { _, _ -> shape })

        // scale 2: coerceAtLeast(DEFAULT) 로 반경이 45720 이 아닌 91440 유지 → handle hit.
        val result = resolve(set, scale = 2f)

        assertTrue(result is HitTarget.Element)
        assertEquals(HandlePosition.BOTTOM_RIGHT, (result as HitTarget.Element).grabbedHandle)
    }

    @Test
    fun `resolveHit — 이미지 저배율(scale 0_5) handle 보정 반경 동형 적용 (TC-F3b image)`() = runTest {
        // D4 동형: imageController.findHandleAt 경로에도 동일 handleRadius 가 주입됨을 명시 봉인.
        // shape TC-F3b 와 동일 거리/배율 구성 — image element 만 교체.
        val image = imageAt(0, 0, 1_000_000, 1_000_000, zOrder = 0)
        documentFlow.value = documentWith(listOf(image))
        val handlePoint = PointEMU(1_000_000 - 120_000, 1_000_000)
        stubResolver(PageLocalHit(pageId, handlePoint))
        val sc = shapeController(backgroundScope)
        val ic = imageController(backgroundScope)
        ic.select(image.id)
        val set = ElementControllerSet(sc, ic, hitTestOverlay = { _, _ -> image })

        // scale 1: 보정 반경 = DEFAULT → handle miss, body fallthrough(grabbedHandle null).
        val atScale1 = resolve(set, scale = 1f)
        assertTrue(atScale1 is HitTarget.Element)
        assertNull((atScale1 as HitTarget.Element).grabbedHandle)

        // scale 0.5: 보정 반경 182880 → image handle hit(BOTTOM_RIGHT).
        val atScale05 = resolve(set, scale = 0.5f)
        assertTrue(atScale05 is HitTarget.Element)
        val hit = atScale05 as HitTarget.Element
        assertEquals(image.id, hit.elementId)
        assertEquals(HandlePosition.BOTTOM_RIGHT, hit.grabbedHandle)
    }

    // ========================================
    // D1 빈 영역 탭 라우팅 (TC-F2a / TC-F2c / R6)
    // ========================================

    @Test
    fun `resolveHit — 선택 존재 + element 밖 빈 영역 tap 시 Empty (TC-F2a)`() = runTest {
        // 선택된 shape 가 있고 탭점이 element body 밖(self-hit containsBody false + hitTestOverlay
        //   null)이면 "빈 영역 탭 = 해제" 의도 → Empty(엔진 Empty→Deselect → 해제+커서이동).
        val shape = shapeAt(0, 0, 1_000_000, 1_000_000, zOrder = 0)
        documentFlow.value = documentWith(listOf(shape))
        // 탭점(1500000,1500000) — bounds(0,0~1000000,1000000) 밖 → containsBody false,
        //   모든 handle 반경 밖, hitTestOverlay null → step4 Empty.
        stubResolver(PageLocalHit(pageId, PointEMU(1_500_000, 1_500_000)))
        val sc = shapeController(backgroundScope)
        val ic = imageController(backgroundScope)
        sc.select(shape.id)
        // body miss — hitTestOverlay null. handle 도 miss(탭점이 handle 반경 밖).
        val set = ElementControllerSet(sc, ic, hitTestOverlay = { _, _ -> null })

        assertEquals(HitTarget.Empty, resolve(set))
    }

    @Test
    fun `resolveHit — 이미지 선택 존재 + element 밖 빈 영역 tap 시 Empty (TC-F2a, image 동형)`() = runTest {
        // image 만 선택돼도 OR 판정으로 element 밖 빈 영역 탭은 Empty(shape 와 동형).
        stubResolver(PageLocalHit(pageId, PointEMU(1_500_000, 1_500_000)))
        val sc = shapeController(backgroundScope)
        val ic = imageController(backgroundScope)
        val image = imageAt(0, 0, 1_000_000, 1_000_000, zOrder = 0)
        documentFlow.value = documentWith(listOf(image))
        ic.select(image.id)
        val set = ElementControllerSet(sc, ic, hitTestOverlay = { _, _ -> null })

        assertEquals(HitTarget.Empty, resolve(set))
    }

    @Test
    fun `resolveHit — 선택 없음 + element miss 시 Text(기존 cursor 경로) (TC-F2c R6)`() = runTest {
        // 선택이 전혀 없으면(둘 다 null) 빈 영역 탭은 텍스트 커서 배치 영역 → Text(회귀 0).
        stubResolver(PageLocalHit(pageId, PointEMU(500, 500)))
        val sc = shapeController(backgroundScope)
        val ic = imageController(backgroundScope)
        val set = ElementControllerSet(sc, ic, hitTestOverlay = { _, _ -> null })

        assertEquals(HitTarget.Text, resolve(set))
    }

    // ========================================
    // step3.5 self-hit (선택 element 재-grab page-agnostic body 판정)
    // ========================================

    @Test
    fun `resolveHit — 선택 shape body self-hit 시 Element(grabbedHandle null, grabBase owner page)`() = runTest {
        // 선택된 shape 본체 안 down → self-hit(page-agnostic containsBody) → Element(body grab).
        //   hitTestOverlay 가 null 을 반환해도(page-keyed miss) self-hit 가 우선 산출하여 면역.
        val shape = shapeAt(0, 0, 1_000_000, 1_000_000, zOrder = 0)
        documentFlow.value = documentWith(listOf(shape))
        // 중심점(500000,500000) — bounds 내부 + 모든 handle 반경 밖.
        stubResolver(PageLocalHit(pageId, PointEMU(500_000, 500_000)))
        val sc = shapeController(backgroundScope)
        val ic = imageController(backgroundScope)
        sc.select(shape.id)
        // page-keyed resolve miss(hitTestOverlay null) 라도 self-hit 가 우선.
        val set = ElementControllerSet(sc, ic, hitTestOverlay = { _, _ -> null })

        val result = resolve(set)

        assertTrue(result is HitTarget.Element)
        val element = result as HitTarget.Element
        assertEquals(shape.id, element.elementId)
        assertNull(element.grabbedHandle)
        // grabBase.pageId = owner page(findOwnerPageId) — owner=band 최빈 케이스라 pageId 와 동일.
        assertEquals(pageId, element.grabBase.pageId)
        assertEquals(PointEMU(500_000, 500_000), element.grabBase.point)
    }

    @Test
    fun `resolveHit — 선택 image body self-hit 시 Element(grabbedHandle null, grabBase owner page)`() = runTest {
        // image 동형(type-무관 단일 지점) — 선택 image 본체 self-hit → body grab.
        val image = imageAt(0, 0, 1_000_000, 1_000_000, zOrder = 0)
        documentFlow.value = documentWith(listOf(image))
        stubResolver(PageLocalHit(pageId, PointEMU(500_000, 500_000)))
        val sc = shapeController(backgroundScope)
        val ic = imageController(backgroundScope)
        ic.select(image.id)
        val set = ElementControllerSet(sc, ic, hitTestOverlay = { _, _ -> null })

        val result = resolve(set)

        assertTrue(result is HitTarget.Element)
        val element = result as HitTarget.Element
        assertEquals(image.id, element.elementId)
        assertNull(element.grabbedHandle)
        assertEquals(pageId, element.grabBase.pageId)
        assertEquals(PointEMU(500_000, 500_000), element.grabBase.point)
    }

    @Test
    fun `resolveHit — 미선택 element body tap 시 self-hit 미산출 → page-keyed resolve 경로 (TC-R2)`() = runTest {
        // selectedElement null → self-hit 미발화. 첫 body-tap 선택은 step3 page-keyed resolve 경유
        //   (cross-type deselect + VM hook 보존). hitTestOverlay 가 shape 를 반환하면 그 element-hit.
        val shape = shapeAt(0, 0, 1_000_000, 1_000_000, zOrder = 0)
        documentFlow.value = documentWith(listOf(shape))
        stubResolver(PageLocalHit(pageId, PointEMU(500_000, 500_000)))
        val sc = shapeController(backgroundScope)
        val ic = imageController(backgroundScope)
        // 선택 없음 — self-hit 미진입.
        val set = ElementControllerSet(sc, ic, hitTestOverlay = { _, _ -> shape })

        val result = resolve(set)

        assertTrue(result is HitTarget.Element)
        val element = result as HitTarget.Element
        assertEquals(shape.id, element.elementId)
        assertNull(element.grabbedHandle)
        // self-hit 미발화 → page-keyed resolve 산출 grabBase(firstHit.toGrabBase) = pageId.
        assertEquals(pageId, element.grabBase.pageId)
        // 부작용 0 — resolveHit 은 select 람다 미실행.
        assertNull(sc.selectedId.value)
    }

    @Test
    fun `resolveHit — 선택 element handle down 시 handle 우선(self-hit 미진입) (TC-R1)`() = runTest {
        // step2 handle 이 step3.5 self-hit 보다 앞이므로, handle 잡힘 시 즉시 Element(grabbedHandle
        //   non-null) 반환하고 self-hit 에 도달하지 않는다 → resize/rotate 비회귀.
        val shape = shapeAt(0, 0, 1_000_000, 1_000_000, zOrder = 0)
        documentFlow.value = documentWith(listOf(shape))
        // BOTTOM_RIGHT handle(1000000,1000000) 위 점 → handle hit.
        stubResolver(PageLocalHit(pageId, PointEMU(1_000_000, 1_000_000)))
        val sc = shapeController(backgroundScope)
        val ic = imageController(backgroundScope)
        sc.select(shape.id)
        val set = ElementControllerSet(sc, ic, hitTestOverlay = { _, _ -> shape })

        val result = resolve(set)

        assertTrue(result is HitTarget.Element)
        val element = result as HitTarget.Element
        assertEquals(shape.id, element.elementId)
        // handle grab(non-null) — self-hit(grabbedHandle null) 미진입 입증.
        assertEquals(HandlePosition.BOTTOM_RIGHT, element.grabbedHandle)
    }

    @Test
    fun `resolveHit — 선택 element 밖 빈 영역 self-hit miss → step4 Empty (TC-F2a self-hit)`() = runTest {
        // 선택 element 의 body 밖 점 → containsBody false → self-hit 미발화 + hitTestOverlay null →
        //   step4 Empty(빈 영역 탭 = 해제).
        val shape = shapeAt(0, 0, 1_000_000, 1_000_000, zOrder = 0)
        documentFlow.value = documentWith(listOf(shape))
        // bounds 밖 점.
        stubResolver(PageLocalHit(pageId, PointEMU(2_000_000, 2_000_000)))
        val sc = shapeController(backgroundScope)
        val ic = imageController(backgroundScope)
        sc.select(shape.id)
        val set = ElementControllerSet(sc, ic, hitTestOverlay = { _, _ -> null })

        assertEquals(HitTarget.Empty, resolve(set))
    }

    @Test
    fun `resolveHit — owner 미식별 element self-hit 시도 시 미산출(null guard) (TC-D3-NULLOWNER)`() = runTest {
        // resolveSelfBody 의 owner==null 가드 봉인. select(id) 는 document overlays 에서 element 를
        //   찾아야 selectedElement 를 set 하므로, 먼저 overlay 등록 상태로 select 한 뒤 document 를
        //   빈 overlays 로 교체한다 — controller 는 선택 element 를 캐시 보유(selectedElement !=
        //   null, containsBody true)하나 resolveHit 에 전달되는 document.findOwnerPageId 는 null.
        val shape = shapeAt(0, 0, 1_000_000, 1_000_000, zOrder = 0)
        documentFlow.value = documentWith(listOf(shape))
        val sc = shapeController(backgroundScope)
        val ic = imageController(backgroundScope)
        sc.select(shape.id)                       // selectedElement = shape (overlay 등록 상태)
        documentFlow.value = documentWith(emptyList())  // 이후 document 에서 제거 → findOwnerPageId null
        stubResolver(PageLocalHit(pageId, PointEMU(500_000, 500_000)))
        val set = ElementControllerSet(sc, ic, hitTestOverlay = { _, _ -> null })

        // self-hit: containsBody true 이나 owner==null → resolveSelfBody null → step3 resolve miss →
        //   step4 Empty(self-hit 가 Element 를 산출하지 않았음을 Empty 로 입증).
        assertEquals(HitTarget.Empty, resolve(set))
    }

    // ========================================
    // Fixtures (ElementControllerSetTest 와 동형)
    // ========================================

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
            id = pageId,
            pageSettings = PageSettings.DEFAULT,
            overlays = overlays,
            flow = basePage.flow,
            ephemeralPageIds = emptyList()
        )
        return Document(id = base.id, pages = listOf<Page>(customPage), metadata = null)
    }
}
