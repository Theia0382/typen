package com.starpiece.typen.application.viewmodel

import com.starpiece.typen.document.Emu
import com.starpiece.typen.document.Pt
import android.content.ContentResolver
import com.starpiece.typen.document.model.Document
import com.starpiece.typen.document.ElementId
import com.starpiece.typen.document.model.ImageElement
import com.starpiece.typen.document.model.Page
import com.starpiece.typen.document.model.PageElement
import com.starpiece.typen.document.PageId
import com.starpiece.typen.document.PageSettings
import com.starpiece.typen.document.model.PermanentPage
import com.starpiece.typen.document.model.ShapeElement
import com.starpiece.typen.core.testing.BaseTest
import com.starpiece.typen.domain.editor.EditorCommand
import com.starpiece.typen.domain.image.ImageEngine
import com.starpiece.typen.document.ImageStyle
import com.starpiece.typen.document.ElementTransform
import com.starpiece.typen.document.PointEMU
import com.starpiece.typen.document.RectEMU
import com.starpiece.typen.domain.shape.ShapeEngine
import com.starpiece.typen.document.LineStyle
import com.starpiece.typen.document.ShapeGeometry
import com.starpiece.typen.document.ShapeStyle
import com.starpiece.typen.document.ShapeType
import io.mockk.every
import io.mockk.mockk
import io.mockk.slot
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
import org.junit.Assert.assertSame
import org.junit.Before
import org.junit.Test
import com.starpiece.typen.document.model.domain.testing.testMedia
import com.starpiece.typen.document.model.domain.testing.testImage
import com.starpiece.typen.FakeImageIntake
import com.starpiece.typen.document.model.domain.testing.TestImageLodEncoder
import com.starpiece.typen.document.layout.domain.DefaultElementPagePlacement
import com.starpiece.typen.document.layout.domain.DefaultElementPageTranslation
import com.starpiece.typen.document.layout.domain.crop.DefaultImageCropGeometry

/**
 * 스타일 변경 커밋도 잉크 경계를 페이지 안에 두는지 가드한다 — 두께 · 테두리 추가로 잉크가 벽 밖이 되면
 * 커밋 직전 페이지 안으로 평행 이동한다. 잉크가 이미 밖이던 도형은 색만 바꿔도 들어온다 — 조작 커밋이
 * grab 시점에 이미 밖이던 element 를 놓는 순간 들이는 처분과 같은 규칙이다(ADR-0168 스타일 변경 커밋 항).
 *
 * A4 세로 오른쪽 벽 7,560,000. 돌출량(수기 리터럴): 2pt 12,700 · 8pt 50,800 · 4pt 테두리 25,400.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class ElementStyleCommitInkGuardTest : BaseTest() {

    private lateinit var editorViewModel: EditorViewModel
    private lateinit var documentFlow: MutableStateFlow<Document>

    private val pageId: PageId = PageId.generate()

    /** 커밋 직후 ViewModel 이 노출하는 선택 element — 핸들이 커밋한(평행 이동한) 인스턴스를 따르는지 본다. */
    private var selectedAfterCommit: PageElement? = null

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
    // G13-1 두께 증가
    // ========================================

    /** 잉크가 벽에 닿은 2pt 도형(표시 right 7,547,300)을 8pt 로 → 잉크가 벽에 닿도록 표시 right 7,509,200. */
    @Test
    fun `G13-1 thickening the outline of a shape at the wall moves it inside`() = runTest {
        val shape = rectangle(6_547_300, 7_547_300, LineStyle())
        val committed = commitShapeStyle(shape, ShapeStyle.DEFAULT.copy(lineStyle = LineStyle(width = Pt(8f))))

        assertEquals(Emu(7_509_200L), committed.displayBoundsEmu().right)
        // 선택(핸들)도 평행 이동한 커밋 인스턴스 그 자체다.
        assertSame(committed, selectedAfterCommit)
    }

    /** 대조 — 잉크가 페이지 안인 도형의 색만 바꾸면 위치가 그대로다. */
    @Test
    fun `G13-1 control — recoloring a shape whose ink is inside keeps its position`() = runTest {
        val shape = rectangle(6_547_300, 7_547_300, LineStyle())
        val committed = commitShapeStyle(shape, ShapeStyle.DEFAULT.copy(lineStyle = LineStyle(color = 0xFF2266EE.toInt())))

        assertEquals(shape.transform, committed.transform)
    }

    // ========================================
    // G13-2 테두리 추가
    // ========================================

    /** 벽에 붙은 테두리 없는 이미지(right 7,560,000)에 4pt 테두리 → 표시 right 7,534,600. */
    @Test
    fun `G13-2 adding a border to an image at the wall moves it inside`() = runTest {
        val image = image(6_560_000, 7_560_000)
        val committed = commitImageStyle(image, ImageStyle(border = LineStyle(width = Pt(4f))))

        assertEquals(Emu(7_534_600L), committed.displayBoundsEmu().right)
        // 선택(핸들)도 평행 이동한 커밋 인스턴스 그 자체다.
        assertSame(committed, selectedAfterCommit)
    }

    /** 대조 — 페이지 안쪽 이미지에 테두리를 더하면 위치가 그대로다. */
    @Test
    fun `G13-2 control — adding a border to an image inside keeps its position`() = runTest {
        val image = image(5_000_000, 6_000_000)
        val committed = commitImageStyle(image, ImageStyle(border = LineStyle(width = Pt(4f))))

        assertEquals(ElementTransform.IDENTITY, committed.transform)
    }

    // ========================================
    // G13-3 잉크가 이미 밖인 도형의 색 변경 — 색만 바꿔도 들어온다
    // ========================================

    /**
     * 표시 right 7,560,000 에 붙은 2pt 도형(잉크 right 7,572,700 — 판정이 잉크 경계로 바뀌기 전에 벽까지 옮긴 도형)
     * 의 선 색만 바꾼다 → 잉크가 벽에 닿도록 표시 right 7,547,300.
     */
    @Test
    fun `G13-3 recoloring a shape whose ink sticks out brings it inside`() = runTest {
        val shape = rectangle(6_560_000, 7_560_000, LineStyle())
        val committed = commitShapeStyle(shape, ShapeStyle.DEFAULT.copy(lineStyle = LineStyle(color = 0xFF2266EE.toInt())))

        assertEquals(Emu(7_547_300L), committed.displayBoundsEmu().right)
    }

    // ========================================
    // helpers
    // ========================================

    private fun commitShapeStyle(shape: ShapeElement, style: ShapeStyle): ShapeElement {
        documentFlow.value = documentWith(listOf(shape))
        val viewModel = ShapeViewModel(shapeEngine = mockk<ShapeEngine>(relaxed = true), editorViewModel = editorViewModel, placement = DefaultElementPagePlacement(), cropGeometry = DefaultImageCropGeometry(), pageTranslation = DefaultElementPageTranslation())
        val captured = slot<EditorCommand.ReplaceOverlay>()
        every { editorViewModel.dispatch(capture(captured)) } returns Unit
        viewModel.selectShape(shape.id)

        viewModel.updateSelectedStyle(style)

        selectedAfterCommit = viewModel.selectedShapeElement.value
        return captured.captured.element as ShapeElement
    }

    private fun commitImageStyle(image: ImageElement, style: ImageStyle): ImageElement {
        documentFlow.value = documentWith(listOf(image))
        val viewModel = ImageViewModel(
            imageEngine = mockk<ImageEngine>(relaxed = true),
            editorViewModel = editorViewModel,
            contentResolver = mockk<ContentResolver>(relaxed = true),
            imageIntake = FakeImageIntake(),
            imageLodEncoder = TestImageLodEncoder,
            placement = DefaultElementPagePlacement(),
            cropGeometry = DefaultImageCropGeometry()
        )
        val captured = slot<EditorCommand.ReplaceOverlay>()
        every { editorViewModel.dispatch(capture(captured)) } returns Unit
        viewModel.selectImage(image.id)

        viewModel.updateSelectedImageStyle(style)

        selectedAfterCommit = viewModel.selectedImageElement.value
        return captured.captured.element as ImageElement
    }

    private fun rectangle(left: Int, right: Int, line: LineStyle): ShapeElement = ShapeElement(
        id = ElementId.generate(),
        bounds = RectEMU(Emu(left.toLong()), Emu(1_000_000L), Emu(right.toLong()), Emu(2_000_000L)),
        zOrder = 0,
        shapeType = ShapeType.RECTANGLE,
        geometry = ShapeGeometry(
            vertices = listOf(PointEMU(Emu(left.toLong()), Emu(1_000_000L)), PointEMU(Emu(right.toLong()), Emu(2_000_000L)))
        ),
        style = ShapeStyle.DEFAULT.copy(lineStyle = line),
        transform = ElementTransform.IDENTITY
    )

    private fun image(left: Int, right: Int): ImageElement = testImage(
        id = ElementId.generate(),
        bounds = RectEMU(Emu(left.toLong()), Emu(1_000_000L), Emu(right.toLong()), Emu(2_000_000L)),
        zOrder = 0,
        media = testMedia("media/img-fixture.png"),
        mimeType = "image/png",
        transform = ElementTransform.IDENTITY,
        style = ImageStyle.DEFAULT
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
