package com.starpiece.docunote.application.viewmodel.element

import com.starpiece.docunote.BaseTest
import com.starpiece.docunote.application.viewmodel.EditorViewModel
import com.starpiece.docunote.domain.document.model.Document
import com.starpiece.docunote.domain.document.model.ElementId
import com.starpiece.docunote.domain.document.model.ImageElement
import com.starpiece.docunote.domain.document.model.Page
import com.starpiece.docunote.domain.document.model.PageElement
import com.starpiece.docunote.domain.document.model.PageId
import com.starpiece.docunote.domain.document.model.PageSettings
import com.starpiece.docunote.domain.document.model.PermanentPage
import com.starpiece.docunote.domain.document.model.inkBoundsEmu
import com.starpiece.docunote.domain.image.model.ImageCrop
import com.starpiece.docunote.domain.image.model.ImageStyle
import com.starpiece.docunote.domain.layout.PageSides
import com.starpiece.docunote.domain.layout.model.ElementTransform
import com.starpiece.docunote.domain.layout.model.HandlePosition
import com.starpiece.docunote.domain.layout.model.PointEMU
import com.starpiece.docunote.domain.layout.model.RectEMU
import com.starpiece.docunote.testImage
import com.starpiece.docunote.testMedia
import io.mockk.every
import io.mockk.mockk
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
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test

/**
 * [ElementTransformController.boundaryBlock] — 조작이 owner 페이지 벽에 막힌 동안의 막힘 상태와 그 수명.
 *
 * 막힌 변은 포인터를 그대로 따른 후보(벽 적용 전)가 넘는 벽의 변이고, 접촉 경계는 지금 보이는 결과의 잉크 경계다. 이미지는
 * 테두리가 없어 잉크 경계 = 표시 사각형이다(돌출 0). 페이지는 A4 세로 `(0, 0)-(7 560 000, 10 692 000)` EMU 두 장이고, 기대
 * 값은 손으로 계산한 리터럴이다. "꺼짐" leg 는 모두 직전에 켜진 상태를 먼저 단언한다 — 처음부터 null 인 공허한 통과를 막는다.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class ElementTransformControllerBoundaryBlockTest : BaseTest() {

    private lateinit var editorViewModel: EditorViewModel
    private lateinit var documentFlow: MutableStateFlow<Document>
    private val page1: PageId = PageId.generate()
    private val page2: PageId = PageId.generate()

    private val right = PageSides(left = false, top = false, right = true, bottom = false)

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

    // ==================== 이동 ====================

    @Test
    fun `이동이 오른쪽 변에 막히면 오른쪽 변과 결과 경계를 내고 되돌리면 끈다`() = runTest {
        val controller = grabbed(image(RectEMU(5_000_000L, 1_000_000L, 7_000_000L, 2_000_000L)))

        controller.move(1_000_000L, 0L)

        assertEquals(
            BoundaryBlock(page1, right, RectEMU(5_560_000L, 1_000_000L, 7_560_000L, 2_000_000L)),
            controller.boundaryBlock.value
        )

        controller.move(-1_000_000L, 0L)

        assertNull(controller.boundaryBlock.value)
    }

    @Test
    fun `모서리로 이동하면 두 변이 막힌다`() = runTest {
        val controller = grabbed(image(RectEMU(5_000_000L, 1_000_000L, 7_000_000L, 2_000_000L)))

        controller.move(1_000_000L, 9_000_000L)

        assertEquals(
            PageSides(left = false, top = false, right = true, bottom = true),
            controller.boundaryBlock.value!!.sides
        )
    }

    @Test
    fun `문서 위 밖으로 이동하면 위 변이 막힌다`() = runTest {
        val controller = grabbed(image(RectEMU(1_000_000L, 1_000_000L, 2_000_000L, 2_000_000L)))

        controller.move(0L, -1_500_000L)

        assertEquals(
            BoundaryBlock(
                page1,
                PageSides(left = false, top = true, right = false, bottom = false),
                RectEMU(1_000_000L, 0L, 2_000_000L, 1_000_000L)
            ),
            controller.boundaryBlock.value
        )
    }

    /**
     * page1 아래 변에 막힌 채 포인터가 page2 로 넘어가면 막힘은 page2 의 진입 변(위)으로 옮겨 간다 — 잡은 지점만큼 element 가
     * 진입 쪽에 걸쳐 있어 clamp 전 위치의 위 끝이 page2 위 변 밖(10 000 000 − 10 692 000 = −692 000)이다.
     */
    @Test
    fun `페이지가 바뀌면 새 페이지의 진입 변이 막힌다`() = runTest {
        val controller = grabbed(image(RectEMU(1_000_000L, 9_000_000L, 3_000_000L, 10_000_000L)))
        controller.move(0L, 1_000_000L)
        assertEquals(page1, controller.boundaryBlock.value!!.pageId)

        controller.rebaseOwner(page2, 0L, -10_692_000L)

        val block = controller.boundaryBlock.value!!
        assertEquals(page2, block.pageId)
        assertEquals(PageSides(left = false, top = true, right = false, bottom = false), block.sides)
    }

    // ==================== 리사이즈 · crop ====================

    @Test
    fun `리사이즈가 오른쪽 벽에 막히면 오른쪽 변과 결과 잉크 경계를 낸다`() = runTest {
        val controller = grabbed(image(RectEMU(5_000_000L, 1_000_000L, 7_000_000L, 2_000_000L)))

        controller.resize(HandlePosition.MIDDLE_RIGHT, 1_000_000L, 0L)

        val block = controller.boundaryBlock.value!!
        assertEquals(right, block.sides)
        assertEquals(7_560_000L, block.contactBounds.right)
        assertEquals(controller.selectedElement.value!!.inkBoundsEmu(), block.contactBounds)
    }

    @Test
    fun `crop 마크를 페이지 밖으로 넓히면 오른쪽 변이 막힌다`() = runTest {
        // crop rect 폭 1 400 000 · crop 0.25~0.75 → source 폭 2 800 000, x 5 300 000 ~ 8 100 000 — crop rect 를 넓힐 여지는
        // source 쪽에 있지만 페이지 오른 변(7 560 000)이 막는다.
        val controller = cropping(croppedImage(RectEMU(6_000_000L, 1_000_000L, 7_400_000L, 2_000_000L)))
        controller.beginTransform()

        controller.crop(HandlePosition.CROP_MIDDLE_RIGHT, PointEMU(7_400_000L, 1_500_000L), PointEMU(8_300_000L, 1_500_000L))

        assertEquals(right, controller.boundaryBlock.value!!.sides)
    }

    /**
     * crop rect 이동 — 오른 변이 페이지에 붙은 crop rect(source x 6 060 000 ~ 8 060 000)를 오른쪽으로 끌면 source 는 +500 000 을
     * 허용하지만 페이지가 막는다 → 막힘. 이어서 왼쪽으로 크게 끌면 source 왼 끝(−500 000)에만 막히고 페이지는 결과를 바꾸지
     * 않는다 → 꺼짐.
     */
    @Test
    fun `crop rect 이동은 페이지가 결과를 바꿨을 때만 막힘이다`() = runTest {
        val controller = cropping(croppedImage(RectEMU(6_560_000L, 1_000_000L, 7_560_000L, 2_000_000L)))
        controller.beginTransform()

        controller.translateCrop(PointEMU(7_000_000L, 1_500_000L), PointEMU(7_500_000L, 1_800_000L))
        assertEquals(right, controller.boundaryBlock.value!!.sides)

        controller.translateCrop(PointEMU(7_000_000L, 1_500_000L), PointEMU(5_000_000L, 1_500_000L))
        assertEquals(RectEMU(6_060_000L, 1_000_000L, 7_060_000L, 2_000_000L), controller.selectedElement.value!!.bounds)
        assertNull(controller.boundaryBlock.value)
    }

    // ==================== 수명 ====================

    @Test
    fun `회전은 막힘을 끈다`() = runTest {
        val controller = blockedController()

        controller.rotate(30.0, snap = false)

        assertNull(controller.boundaryBlock.value)
    }

    @Test
    fun `놓으면 끈다`() = runTest {
        val controller = blockedController()

        controller.finishTransform()

        assertNull(controller.boundaryBlock.value)
    }

    @Test
    fun `끌기 취소는 끈다`() = runTest {
        val controller = blockedController()

        controller.cancelTransform()

        assertNull(controller.boundaryBlock.value)
    }

    @Test
    fun `선택 해제는 끈다`() = runTest {
        val controller = blockedController()

        controller.deselect()

        assertNull(controller.boundaryBlock.value)
    }

    @Test
    fun `다른 element 선택은 끈다`() = runTest {
        val other = image(RectEMU(1_000_000L, 1_000_000L, 2_000_000L, 2_000_000L))
        val blocked = image(RectEMU(5_000_000L, 1_000_000L, 7_000_000L, 2_000_000L))
        documentFlow.value = documentWith(listOf(blocked, other))
        val controller = newController(backgroundScope)
        controller.select(blocked.id)
        controller.beginTransform()
        controller.move(1_000_000L, 0L)
        assertNotNull(controller.boundaryBlock.value)

        controller.select(other.id)

        assertNull(controller.boundaryBlock.value)
    }

    @Test
    fun `다시 잡으면 끈다`() = runTest {
        val controller = blockedController()

        controller.beginTransform()

        assertNull(controller.boundaryBlock.value)
    }

    @Test
    fun `crop 끌기를 놓거나 취소하면 끈다`() = runTest {
        val controller = cropping(croppedImage(RectEMU(6_560_000L, 1_000_000L, 7_560_000L, 2_000_000L)))
        controller.beginTransform()
        controller.translateCrop(PointEMU(7_000_000L, 1_500_000L), PointEMU(7_500_000L, 1_800_000L))
        assertNotNull(controller.boundaryBlock.value)
        controller.finishTransform()
        assertNull(controller.boundaryBlock.value)

        controller.beginTransform()
        controller.translateCrop(PointEMU(7_000_000L, 1_500_000L), PointEMU(7_500_000L, 1_800_000L))
        assertNotNull(controller.boundaryBlock.value)
        controller.cancelTransform()
        assertNull(controller.boundaryBlock.value)
    }

    @Test
    fun `crop 세션 커밋과 세션 취소는 끈다`() = runTest {
        val committed = cropping(croppedImage(RectEMU(6_560_000L, 1_000_000L, 7_560_000L, 2_000_000L)))
        committed.beginTransform()
        committed.translateCrop(PointEMU(7_000_000L, 1_500_000L), PointEMU(7_500_000L, 1_800_000L))
        assertNotNull(committed.boundaryBlock.value)
        committed.commitCrop()
        assertNull(committed.boundaryBlock.value)

        val cancelled = cropping(croppedImage(RectEMU(6_560_000L, 1_000_000L, 7_560_000L, 2_000_000L)))
        cancelled.beginTransform()
        cancelled.translateCrop(PointEMU(7_000_000L, 1_500_000L), PointEMU(7_500_000L, 1_800_000L))
        assertNotNull(cancelled.boundaryBlock.value)
        cancelled.cancelCrop()
        assertNull(cancelled.boundaryBlock.value)
    }

    // ==================== 픽스처 ====================

    /** 오른쪽 변에 막힌 채 끌고 있는 controller — 수명 leg 의 출발점(켜짐을 먼저 단언한다). */
    private fun TestScope.blockedController(): ElementTransformController<ImageElement> {
        val controller = grabbed(image(RectEMU(5_000_000L, 1_000_000L, 7_000_000L, 2_000_000L)))
        controller.move(1_000_000L, 0L)
        assertNotNull(controller.boundaryBlock.value)
        return controller
    }

    private fun TestScope.grabbed(element: ImageElement): ElementTransformController<ImageElement> {
        documentFlow.value = documentWith(listOf(element))
        val controller = newController(backgroundScope)
        controller.select(element.id)
        controller.beginTransform()
        return controller
    }

    private fun TestScope.cropping(element: ImageElement): ElementTransformController<ImageElement> {
        documentFlow.value = documentWith(listOf(element))
        val controller = newController(backgroundScope)
        controller.select(element.id)
        controller.enterCropMode()
        return controller
    }

    private fun newController(scope: kotlinx.coroutines.CoroutineScope) = ElementTransformController(
        editorViewModel = editorViewModel,
        rebuilder = ImageElementRebuilder(),
        elementType = ImageElement::class,
        scope = scope
    )

    private fun image(bounds: RectEMU): ImageElement = testImage(
        id = ElementId.generate(),
        bounds = bounds,
        zOrder = 0,
        media = testMedia("media/img-boundary.png"),
        mimeType = "image/png",
        transform = ElementTransform.IDENTITY,
        style = ImageStyle.DEFAULT
    )

    private fun croppedImage(bounds: RectEMU): ImageElement = testImage(
        id = ElementId.generate(),
        bounds = bounds,
        zOrder = 0,
        media = testMedia("media/img-boundary-cropped.png"),
        mimeType = "image/png",
        transform = ElementTransform.IDENTITY,
        style = ImageStyle(crop = ImageCrop(0.25f, 0.25f, 0.75f, 0.75f))
    )

    /** page1 에 [overlays] 를 둔 A4 두 장 문서. */
    private fun documentWith(overlays: List<PageElement>): Document {
        val base = Document.createEmpty()
        val basePage = base.pages.first() as PermanentPage
        fun page(id: PageId, elements: List<PageElement>) = PermanentPage(
            id = id,
            pageSettings = PageSettings.DEFAULT,
            overlays = elements,
            flow = basePage.flow,
            ephemeralPageIds = emptyList()
        )
        return Document(id = base.id, pages = listOf<Page>(page(page1, overlays), page(page2, emptyList())), metadata = null)
    }
}
