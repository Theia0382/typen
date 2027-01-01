package com.starpiece.typen.application.viewmodel

import com.starpiece.typen.document.Emu
import com.starpiece.typen.document.Pt
import com.starpiece.typen.application.viewmodel.element.BoundaryBlock
import com.starpiece.typen.document.model.Document
import com.starpiece.typen.document.model.Page
import com.starpiece.typen.document.PageId
import com.starpiece.typen.document.PageSettings
import com.starpiece.typen.document.model.PermanentPage
import com.starpiece.typen.document.PageSides
import com.starpiece.typen.core.testing.BaseTest
import com.starpiece.typen.domain.editor.EditorCommand
import com.starpiece.typen.document.RectEMU
import com.starpiece.typen.document.PointEMU
import com.starpiece.typen.domain.shape.ShapeEngineImpl
import com.starpiece.typen.document.LineStyle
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
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test
import com.starpiece.typen.document.layout.domain.DefaultElementPagePlacement
import com.starpiece.typen.document.layout.domain.DefaultElementPageTranslation
import com.starpiece.typen.document.layout.domain.crop.DefaultImageCropGeometry

/**
 * 도형 그리기가 선 폭을 반영하는지 가드한다 — 그리는 끝점은 잉크 돌출량만큼 안쪽에서 멈추고, 확정 시 시작점
 * 쪽 초과도 페이지 안으로 평행 이동한다(ADR-0168 그리기 항).
 *
 * A4 세로 7,560,000 × 10,692,000. 8pt 외곽선 돌출 = 8 × 12,700 / 2 = 50,800 (수기 리터럴) — 끝점이 멈추는
 * 잉크 안쪽 사각형은 (50,800, 50,800)-(7,509,200, 10,641,200). 실 [ShapeEngineImpl] 을 결선한다 — 확정
 * 기하가 실제로 만들어져야 평행 이동을 관측할 수 있다.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class ShapeDrawingInkGuardTest : BaseTest() {

    private lateinit var editorViewModel: EditorViewModel
    private lateinit var shapeViewModel: ShapeViewModel

    private val pageId: PageId = PageId.generate()

    @Before
    fun setUp() {
        Dispatchers.setMain(UnconfinedTestDispatcher())
        editorViewModel = mockk(relaxed = true)
        every { editorViewModel.document } returns MutableStateFlow(a4Document()).asStateFlow()
        shapeViewModel = ShapeViewModel(shapeEngine = ShapeEngineImpl(), editorViewModel = editorViewModel, placement = DefaultElementPagePlacement(), cropGeometry = DefaultImageCropGeometry(), pageTranslation = DefaultElementPageTranslation())
        shapeViewModel.setShapeType(ShapeType.RECTANGLE)
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    // ========================================
    // G12-1 끝점
    // ========================================

    @Test
    fun `G12-1 drawing end point stops the thick outline at the wall`() = runTest {
        shapeViewModel.setStyle(ShapeStyle.DEFAULT.copy(lineStyle = LineStyle(width = Pt(8f))))
        shapeViewModel.startDrawing(pageId, PointEMU(Emu(1_000_000L), Emu(1_000_000L)))

        shapeViewModel.updateDrawing(PointEMU(Emu(7_560_000L), Emu(2_000_000L)))

        assertEquals(PointEMU(Emu(7_509_200L), Emu(2_000_000L)), shapeViewModel.liveShapeState.value!!.end)
    }

    /** 아래쪽 벽 — 끝점 y 가 페이지 높이 10,692,000 에서 돌출 50,800 안쪽(10,641,200)에서 멈추고 x 는 그대로다. */
    @Test
    fun `G12-1 drawing end point stops the thick outline at the bottom wall`() = runTest {
        shapeViewModel.setStyle(ShapeStyle.DEFAULT.copy(lineStyle = LineStyle(width = Pt(8f))))
        shapeViewModel.startDrawing(pageId, PointEMU(Emu(1_000_000L), Emu(1_000_000L)))

        shapeViewModel.updateDrawing(PointEMU(Emu(2_000_000L), Emu(10_692_000L)))

        assertEquals(PointEMU(Emu(2_000_000L), Emu(10_641_200L)), shapeViewModel.liveShapeState.value!!.end)
    }

    /** 왼쪽 · 위쪽 벽 — 페이지 원점 모서리(0, 0)로 끈 끝점은 두 축 모두 돌출 50,800 안쪽에서 멈춘다. */
    @Test
    fun `G12-1 drawing end point stops the thick outline at the top-left corner`() = runTest {
        shapeViewModel.setStyle(ShapeStyle.DEFAULT.copy(lineStyle = LineStyle(width = Pt(8f))))
        shapeViewModel.startDrawing(pageId, PointEMU(Emu(1_000_000L), Emu(1_000_000L)))

        shapeViewModel.updateDrawing(PointEMU(Emu(0L), Emu(0L)))

        assertEquals(PointEMU(Emu(50_800L), Emu(50_800L)), shapeViewModel.liveShapeState.value!!.end)
    }

    @Test
    fun `G12-1 control — zero width outline end point reaches the page edge`() = runTest {
        shapeViewModel.setStyle(ShapeStyle.DEFAULT.copy(lineStyle = LineStyle(width = Pt(0f))))
        shapeViewModel.startDrawing(pageId, PointEMU(Emu(1_000_000L), Emu(1_000_000L)))

        shapeViewModel.updateDrawing(PointEMU(Emu(7_560_000L), Emu(2_000_000L)))

        assertEquals(PointEMU(Emu(7_560_000L), Emu(2_000_000L)), shapeViewModel.liveShapeState.value!!.end)
    }

    // ========================================
    // G12-2 시작점
    // ========================================

    /** 시작점 x 10,000 은 8pt 돌출 50,800 안쪽 — 확정 시 잉크가 왼쪽 벽에 닿도록 +40,800 평행 이동 → 표시 left 50,800. */
    @Test
    fun `G12-2 committing a shape started inside the ink margin moves it inside the page`() = runTest {
        shapeViewModel.setStyle(ShapeStyle.DEFAULT.copy(lineStyle = LineStyle(width = Pt(8f))))
        val captured = slot<EditorCommand.AddOverlay>()
        every { editorViewModel.dispatch(capture(captured)) } returns Unit

        shapeViewModel.startDrawing(pageId, PointEMU(Emu(10_000L), Emu(1_000_000L)))
        shapeViewModel.updateDrawing(PointEMU(Emu(1_000_000L), Emu(2_000_000L)))
        shapeViewModel.commitShape()

        assertEquals(Emu(50_800L), captured.captured.element.displayBoundsEmu().left)
    }

    @Test
    fun `G12-2 control — a shape started well inside is committed where it was drawn`() = runTest {
        shapeViewModel.setStyle(ShapeStyle.DEFAULT.copy(lineStyle = LineStyle(width = Pt(8f))))
        val captured = slot<EditorCommand.AddOverlay>()
        every { editorViewModel.dispatch(capture(captured)) } returns Unit

        shapeViewModel.startDrawing(pageId, PointEMU(Emu(1_000_000L), Emu(1_000_000L)))
        shapeViewModel.updateDrawing(PointEMU(Emu(2_000_000L), Emu(2_000_000L)))
        shapeViewModel.commitShape()

        assertEquals(Emu(1_000_000L), captured.captured.element.displayBoundsEmu().left)
    }

    // ========================================
    // 끝점이 벽에 막힌 상태 — 경계 막힘 하이라이트의 입력
    // ========================================

    private val right = PageSides(left = false, top = false, right = true, bottom = false)

    /**
     * 페이지 밖 포인터 (8,000,000, 2,000,000) — 입력 어댑터는 자르지 않고 넘기고, 끝점은 owner 페이지로 자른 (7,560,000,
     * 2,000,000) 을 돌출 안쪽으로 한 번 더 자른 (7,509,200, 2,000,000) 이다(변 위 점을 넣은 G12-1 과 같은 끝점). 오른쪽 변이
     * 막힌다. 접촉 경계는 확정과 같은 사각형의 잉크 경계 — 표시 (1,000,000, 1,000,000)-(7,509,200, 2,000,000) 을 돌출
     * 50,800 만큼 넓힌 (949,200, 949,200)-(7,560,000, 2,050,800).
     */
    @Test
    fun `drawing end point past the page is blocked on the right with the drawn ink bounds`() = runTest {
        shapeViewModel.setStyle(ShapeStyle.DEFAULT.copy(lineStyle = LineStyle(width = Pt(8f))))
        shapeViewModel.startDrawing(pageId, PointEMU(Emu(1_000_000L), Emu(1_000_000L)))

        shapeViewModel.updateDrawing(PointEMU(Emu(8_000_000L), Emu(2_000_000L)))

        assertEquals(PointEMU(Emu(7_509_200L), Emu(2_000_000L)), shapeViewModel.liveShapeState.value!!.end)
        assertEquals(
            BoundaryBlock(pageId, right, RectEMU(Emu(949_200L), Emu(949_200L), Emu(7_560_000L), Emu(2_050_800L))),
            shapeViewModel.drawingBoundaryBlock.value
        )
    }

    @Test
    fun `drawing end point back inside clears the block`() = runTest {
        shapeViewModel.setStyle(ShapeStyle.DEFAULT.copy(lineStyle = LineStyle(width = Pt(8f))))
        shapeViewModel.startDrawing(pageId, PointEMU(Emu(1_000_000L), Emu(1_000_000L)))
        shapeViewModel.updateDrawing(PointEMU(Emu(8_000_000L), Emu(2_000_000L)))
        assertNotNull(shapeViewModel.drawingBoundaryBlock.value)

        shapeViewModel.updateDrawing(PointEMU(Emu(2_000_000L), Emu(2_000_000L)))

        assertNull(shapeViewModel.drawingBoundaryBlock.value)
    }

    @Test
    fun `committing or cancelling the drawing clears the block`() = runTest {
        shapeViewModel.setStyle(ShapeStyle.DEFAULT.copy(lineStyle = LineStyle(width = Pt(8f))))
        shapeViewModel.startDrawing(pageId, PointEMU(Emu(1_000_000L), Emu(1_000_000L)))
        shapeViewModel.updateDrawing(PointEMU(Emu(8_000_000L), Emu(2_000_000L)))
        assertNotNull(shapeViewModel.drawingBoundaryBlock.value)
        shapeViewModel.commitShape()
        assertNull(shapeViewModel.drawingBoundaryBlock.value)

        shapeViewModel.startDrawing(pageId, PointEMU(Emu(1_000_000L), Emu(1_000_000L)))
        shapeViewModel.updateDrawing(PointEMU(Emu(8_000_000L), Emu(2_000_000L)))
        assertNotNull(shapeViewModel.drawingBoundaryBlock.value)
        shapeViewModel.cancelDrawing()
        assertNull(shapeViewModel.drawingBoundaryBlock.value)
    }

    private fun a4Document(): Document {
        val base = Document.createEmpty()
        val basePage = base.pages.first() as PermanentPage
        val page = PermanentPage(
            id = pageId,
            pageSettings = PageSettings.DEFAULT,
            overlays = emptyList(),
            flow = basePage.flow,
            ephemeralPageIds = emptyList()
        )
        return Document(id = base.id, pages = listOf<Page>(page), metadata = null)
    }
}
