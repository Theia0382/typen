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
 * - **element miss (page hit)** → [HitTarget.Text] (cursor 배치 가능 영역).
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

    private fun resolve(controllers: ElementControllerSet?): HitTarget = resolveHit(
        document = documentFlow.value,
        downPosition = Point2D(100f, 100f),
        elementControllers = controllers,
        inputCoordinateResolver = resolver,
        transformStateProvider = { TransformState.IDENTITY },
        transformOriginFractionXProvider = { 0f },
        transformOriginFractionYProvider = { 0f },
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
