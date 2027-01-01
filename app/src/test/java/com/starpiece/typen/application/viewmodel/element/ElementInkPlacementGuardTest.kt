package com.starpiece.typen.application.viewmodel.element

import com.starpiece.typen.document.Pt
import com.starpiece.typen.application.viewmodel.EditorViewModel
import com.starpiece.typen.document.model.Document
import com.starpiece.typen.document.ElementId
import com.starpiece.typen.document.model.ImageElement
import com.starpiece.typen.document.model.Page
import com.starpiece.typen.document.model.PageElement
import com.starpiece.typen.document.PageId
import com.starpiece.typen.document.PageSettings
import com.starpiece.typen.document.model.PermanentPage
import com.starpiece.typen.document.model.ShapeElement
import com.starpiece.typen.document.HandlePosition
import com.starpiece.typen.core.testing.BaseTest
import com.starpiece.typen.domain.editor.EditorCommand
import com.starpiece.typen.document.ImageCrop
import com.starpiece.typen.document.ImageStyle
import com.starpiece.typen.document.ElementTransform
import com.starpiece.typen.document.PointEMU
import com.starpiece.typen.document.RectEMU
import com.starpiece.typen.document.LineStyle
import com.starpiece.typen.document.ShapeGeometry
import com.starpiece.typen.document.ShapeStyle
import com.starpiece.typen.document.ShapeType
import io.mockk.every
import io.mockk.mockk
import io.mockk.slot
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
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import com.starpiece.typen.document.model.domain.testing.testMedia
import com.starpiece.typen.document.model.domain.testing.testImage
import com.starpiece.typen.document.layout.domain.DefaultElementPagePlacement
import com.starpiece.typen.document.layout.domain.crop.DefaultImageCropGeometry
import com.starpiece.typen.document.Emu

/**
 * 배치 판정 입력이 **잉크 경계**(표시 rect + 선 잉크 돌출량)인지 가드한다 — 벽에 닿은 도형 외곽선 ·
 * 이미지 테두리가 페이지 경계에서 잘리지 않는다(도형 외곽선 · 이미지 테두리의 선 폭을 경계 판정에 반영).
 *
 * A4 세로 오른쪽 벽 7,560,000. 기대값은 수기 리터럴이다(1pt = 12,700 EMU, 돌출 = 두께 절반).
 * - 8pt 외곽선 돌출 50,800 → 표시 right 7,509,200
 * - 4pt 테두리 돌출 25,400 → 표시 right 7,534,600
 * - 3.5pt 테두리 돌출 22,225 → 표시 right 7,537,775
 * - 선 폭 0 · 테두리 없음은 돌출 0 → 표시 right 7,560,000 (대조 leg — 입력 교체 전후 모두 같다)
 */
@OptIn(ExperimentalCoroutinesApi::class)
class ElementInkPlacementGuardTest : BaseTest() {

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

    // ========================================
    // G10-1 이동
    // ========================================

    @Test
    fun `G10-1 move stops the thick outline at the wall, not the geometry`() = runTest {
        val shape = rectangle(6_000_000, 1_000_000, 7_000_000, 2_000_000, LineStyle(width = Pt(8f)))
        documentFlow.value = documentWith(listOf(shape))
        val controller = shapeController(backgroundScope)
        controller.select(shape.id)
        controller.beginTransform()

        controller.move(Emu(2_000_000L), Emu(500_000L))

        assertEquals(
            RectEMU(Emu(6_509_200), Emu(1_500_000), Emu(7_509_200), Emu(2_500_000)),
            controller.selectedElement.value!!.displayBoundsEmu()
        )
    }

    @Test
    fun `G10-1 control — zero width outline still reaches the page edge`() = runTest {
        val shape = rectangle(6_000_000, 1_000_000, 7_000_000, 2_000_000, LineStyle(width = Pt(0f)))
        documentFlow.value = documentWith(listOf(shape))
        val controller = shapeController(backgroundScope)
        controller.select(shape.id)
        controller.beginTransform()

        controller.move(Emu(2_000_000L), Emu(500_000L))

        assertEquals(Emu(7_560_000L), controller.selectedElement.value!!.displayBoundsEmu().right)
    }

    // ========================================
    // G10-2 리사이즈
    // ========================================

    @Test
    fun `G10-2 resize handle stops the thick outline at the wall`() = runTest {
        val shape = rectangle(6_000_000, 1_000_000, 7_000_000, 2_000_000, LineStyle(width = Pt(8f)))
        documentFlow.value = documentWith(listOf(shape))
        val controller = shapeController(backgroundScope)
        controller.select(shape.id)
        controller.beginTransform()

        controller.resize(HandlePosition.BOTTOM_RIGHT, Emu(2_000_000L), Emu(500_000L))

        assertEquals(
            RectEMU(Emu(6_000_000), Emu(1_000_000), Emu(7_509_200), Emu(2_500_000)),
            controller.selectedElement.value!!.displayBoundsEmu()
        )
    }

    @Test
    fun `G10-2 control — zero width outline resize reaches the page edge`() = runTest {
        val shape = rectangle(6_000_000, 1_000_000, 7_000_000, 2_000_000, LineStyle(width = Pt(0f)))
        documentFlow.value = documentWith(listOf(shape))
        val controller = shapeController(backgroundScope)
        controller.select(shape.id)
        controller.beginTransform()

        controller.resize(HandlePosition.BOTTOM_RIGHT, Emu(2_000_000L), Emu(500_000L))

        assertEquals(Emu(7_560_000L), controller.selectedElement.value!!.displayBoundsEmu().right)
    }

    // ========================================
    // G10-3 이미지 테두리
    // ========================================

    @Test
    fun `G10-3 bordered image move stops the border at the wall`() = runTest {
        val image = image(5_560_000, 1_000_000, 6_560_000, 2_000_000, ImageStyle(border = LineStyle(width = Pt(4f))))
        documentFlow.value = documentWith(listOf(image))
        val controller = imageController(backgroundScope)
        controller.select(image.id)
        controller.beginTransform()

        controller.move(Emu(2_000_000L), Emu(0L))

        assertEquals(Emu(7_534_600L), controller.selectedElement.value!!.displayBoundsEmu().right)
    }

    /**
     * 2:1 이미지 (5,060,000, 1,000,000)-(7,060,000, 2,000,000) BOTTOM_RIGHT (+2,000,000, 0). 꼭짓점 배율
     * s = 1 + x/2,500,000 이라 right = 7,060,000 + 0.8x — 테두리 벽 7,534,600 에서 x = 593,250,
     * s = 1.2373 → bottom 2,237,300.
     */
    @Test
    fun `G10-3 bordered image corner resize stops the border at the wall`() = runTest {
        val image = image(5_060_000, 1_000_000, 7_060_000, 2_000_000, ImageStyle(border = LineStyle(width = Pt(4f))))
        documentFlow.value = documentWith(listOf(image))
        val controller = imageController(backgroundScope)
        controller.select(image.id)
        controller.beginTransform()

        controller.resize(HandlePosition.BOTTOM_RIGHT, Emu(2_000_000L), Emu(0L))

        assertEquals(
            RectEMU(Emu(5_060_000), Emu(1_000_000), Emu(7_534_600), Emu(2_237_300)),
            controller.selectedElement.value!!.displayBoundsEmu()
        )
    }

    @Test
    fun `G10-3 control — borderless image move reaches the page edge`() = runTest {
        val image = image(5_560_000, 1_000_000, 6_560_000, 2_000_000, ImageStyle.DEFAULT)
        documentFlow.value = documentWith(listOf(image))
        val controller = imageController(backgroundScope)
        controller.select(image.id)
        controller.beginTransform()

        controller.move(Emu(2_000_000L), Emu(0L))

        assertEquals(Emu(7_560_000L), controller.selectedElement.value!!.displayBoundsEmu().right)
    }

    // ========================================
    // G10-4 회전 커밋
    // ========================================

    /**
     * 8pt 정사각형 (6,509,200, 1,000,000)-(7,509,200, 2,000,000) 을 45° 회전하면 표시 right 7,716,306(밖).
     * 놓는 순간 잉크가 벽에 닿도록 평행 이동 → 표시 right 7,509,200.
     */
    @Test
    fun `G10-4 rotation commit brings the thick outline inside the wall`() = runTest {
        val shape = rectangle(6_509_200, 1_000_000, 7_509_200, 2_000_000, LineStyle(width = Pt(8f)))
        documentFlow.value = documentWith(listOf(shape))
        val controller = shapeController(backgroundScope)
        controller.select(shape.id)
        controller.beginTransform()
        controller.rotate(45.0, true)
        val captured = slot<EditorCommand.ReplaceOverlay>()
        every { editorViewModel.dispatch(capture(captured)) } returns Unit

        controller.finishTransform()

        assertEquals(Emu(7_509_200L), captured.captured.element.displayBoundsEmu().right)
    }

    // ========================================
    // G10-6 crop 테두리
    // ========================================

    /**
     * 테두리 3.5pt crop 이미지 — 창 (6,000,000, 1,000,000)-(7,000,000, 2,000,000), crop (0, 0, 0.5, 1) →
     * 원본 frame 6,000,000..8,000,000. CROP_MIDDLE_RIGHT 를 +1,000,000 끌면 무clamp 창 right 8,000,000.
     * 테두리 벽에서 멈춰 창 right = 7,560,000 − 22,225 = 7,537,775.
     */
    @Test
    fun `G10-6 widening a bordered crop rect stops the border at the wall`() = runTest {
        val image = testImage(
            id = ElementId.generate(),
            bounds = RectEMU(Emu(6_000_000L), Emu(1_000_000L), Emu(7_000_000L), Emu(2_000_000L)),
            zOrder = 0,
            media = testMedia("media/img-crop-border.png"),
            mimeType = "image/png",
            transform = ElementTransform.IDENTITY,
            style = ImageStyle(border = LineStyle(width = Pt(3.5f)), crop = ImageCrop(0f, 0f, 0.5f, 1f))
        )
        documentFlow.value = documentWith(listOf(image))
        val controller = imageController(backgroundScope)
        controller.select(image.id)
        controller.enterCropMode()
        controller.beginTransform()

        controller.crop(
            HandlePosition.CROP_MIDDLE_RIGHT,
            PointEMU(Emu(7_000_000L), Emu(1_500_000L)),
            PointEMU(Emu(8_000_000L), Emu(1_500_000L))
        )

        assertEquals(Emu(7_537_775L), controller.selectedElement.value!!.bounds.right)
    }

    // ========================================
    // fixtures
    // ========================================

    private fun shapeController(scope: CoroutineScope) = ElementTransformController(
        editorViewModel = editorViewModel,
        rebuilder = ShapeElementRebuilder(),
        elementType = ShapeElement::class,
        scope = scope,
        placement = DefaultElementPagePlacement(),
        cropGeometry = DefaultImageCropGeometry()
    )

    private fun imageController(scope: CoroutineScope) = ElementTransformController(
        editorViewModel = editorViewModel,
        rebuilder = ImageElementRebuilder(),
        elementType = ImageElement::class,
        scope = scope,
        placement = DefaultElementPagePlacement(),
        cropGeometry = DefaultImageCropGeometry()
    )

    private fun rectangle(left: Int, top: Int, right: Int, bottom: Int, line: LineStyle): ShapeElement =
        ShapeElement(
            id = ElementId.generate(),
            bounds = RectEMU(Emu(left.toLong()), Emu(top.toLong()), Emu(right.toLong()), Emu(bottom.toLong())),
            zOrder = 0,
            shapeType = ShapeType.RECTANGLE,
            geometry = ShapeGeometry(
                vertices = listOf(PointEMU(Emu(left.toLong()), Emu(top.toLong())), PointEMU(Emu(right.toLong()), Emu(bottom.toLong())))
            ),
            style = ShapeStyle.DEFAULT.copy(lineStyle = line),
            transform = ElementTransform.IDENTITY
        )

    private fun image(left: Int, top: Int, right: Int, bottom: Int, style: ImageStyle): ImageElement =
        testImage(
            id = ElementId.generate(),
            bounds = RectEMU(Emu(left.toLong()), Emu(top.toLong()), Emu(right.toLong()), Emu(bottom.toLong())),
            zOrder = 0,
            media = testMedia("media/img-fixture.png"),
            mimeType = "image/png",
            transform = ElementTransform.IDENTITY,
            style = style
        )

    private fun documentWith(overlays: List<PageElement>): Document {
        val base = Document.createEmpty()
        val basePage = base.pages.first() as PermanentPage
        val page = PermanentPage(
            id = pageId,
            pageSettings = PageSettings.DEFAULT,
            overlays = overlays,
            flow = basePage.flow,
            ephemeralPageIds = emptyList()
        )
        return Document(id = base.id, pages = listOf<Page>(page), metadata = null)
    }
}
