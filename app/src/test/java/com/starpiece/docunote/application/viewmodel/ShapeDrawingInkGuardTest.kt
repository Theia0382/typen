package com.starpiece.docunote.application.viewmodel

import com.starpiece.docunote.BaseTest
import com.starpiece.docunote.domain.document.model.Document
import com.starpiece.docunote.domain.document.model.Page
import com.starpiece.docunote.domain.document.model.PageId
import com.starpiece.docunote.domain.document.model.PageSettings
import com.starpiece.docunote.domain.document.model.PermanentPage
import com.starpiece.docunote.domain.document.model.displayBoundsEmu
import com.starpiece.docunote.domain.editor.EditorCommand
import com.starpiece.docunote.domain.layout.model.PointEMU
import com.starpiece.docunote.domain.shape.ShapeEngineImpl
import com.starpiece.docunote.domain.shape.model.LineStyle
import com.starpiece.docunote.domain.shape.model.ShapeStyle
import com.starpiece.docunote.domain.shape.model.ShapeType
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
import org.junit.Before
import org.junit.Test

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
        shapeViewModel = ShapeViewModel(shapeEngine = ShapeEngineImpl(), editorViewModel = editorViewModel)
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
        shapeViewModel.setStyle(ShapeStyle.DEFAULT.copy(lineStyle = LineStyle(width = 8f)))
        shapeViewModel.startDrawing(pageId, PointEMU(1_000_000L, 1_000_000L))

        shapeViewModel.updateDrawing(PointEMU(7_560_000L, 2_000_000L))

        assertEquals(PointEMU(7_509_200L, 2_000_000L), shapeViewModel.liveShapeState.value!!.end)
    }

    /** 아래쪽 벽 — 끝점 y 가 페이지 높이 10,692,000 에서 돌출 50,800 안쪽(10,641,200)에서 멈추고 x 는 그대로다. */
    @Test
    fun `G12-1 drawing end point stops the thick outline at the bottom wall`() = runTest {
        shapeViewModel.setStyle(ShapeStyle.DEFAULT.copy(lineStyle = LineStyle(width = 8f)))
        shapeViewModel.startDrawing(pageId, PointEMU(1_000_000L, 1_000_000L))

        shapeViewModel.updateDrawing(PointEMU(2_000_000L, 10_692_000L))

        assertEquals(PointEMU(2_000_000L, 10_641_200L), shapeViewModel.liveShapeState.value!!.end)
    }

    /** 왼쪽 · 위쪽 벽 — 페이지 원점 모서리(0, 0)로 끈 끝점은 두 축 모두 돌출 50,800 안쪽에서 멈춘다. */
    @Test
    fun `G12-1 drawing end point stops the thick outline at the top-left corner`() = runTest {
        shapeViewModel.setStyle(ShapeStyle.DEFAULT.copy(lineStyle = LineStyle(width = 8f)))
        shapeViewModel.startDrawing(pageId, PointEMU(1_000_000L, 1_000_000L))

        shapeViewModel.updateDrawing(PointEMU(0L, 0L))

        assertEquals(PointEMU(50_800L, 50_800L), shapeViewModel.liveShapeState.value!!.end)
    }

    @Test
    fun `G12-1 control — zero width outline end point reaches the page edge`() = runTest {
        shapeViewModel.setStyle(ShapeStyle.DEFAULT.copy(lineStyle = LineStyle(width = 0f)))
        shapeViewModel.startDrawing(pageId, PointEMU(1_000_000L, 1_000_000L))

        shapeViewModel.updateDrawing(PointEMU(7_560_000L, 2_000_000L))

        assertEquals(PointEMU(7_560_000L, 2_000_000L), shapeViewModel.liveShapeState.value!!.end)
    }

    // ========================================
    // G12-2 시작점
    // ========================================

    /** 시작점 x 10,000 은 8pt 돌출 50,800 안쪽 — 확정 시 잉크가 왼쪽 벽에 닿도록 +40,800 평행 이동 → 표시 left 50,800. */
    @Test
    fun `G12-2 committing a shape started inside the ink margin moves it inside the page`() = runTest {
        shapeViewModel.setStyle(ShapeStyle.DEFAULT.copy(lineStyle = LineStyle(width = 8f)))
        val captured = slot<EditorCommand.AddOverlay>()
        every { editorViewModel.dispatch(capture(captured)) } returns Unit

        shapeViewModel.startDrawing(pageId, PointEMU(10_000L, 1_000_000L))
        shapeViewModel.updateDrawing(PointEMU(1_000_000L, 2_000_000L))
        shapeViewModel.commitShape()

        assertEquals(50_800L, captured.captured.element.displayBoundsEmu().left)
    }

    @Test
    fun `G12-2 control — a shape started well inside is committed where it was drawn`() = runTest {
        shapeViewModel.setStyle(ShapeStyle.DEFAULT.copy(lineStyle = LineStyle(width = 8f)))
        val captured = slot<EditorCommand.AddOverlay>()
        every { editorViewModel.dispatch(capture(captured)) } returns Unit

        shapeViewModel.startDrawing(pageId, PointEMU(1_000_000L, 1_000_000L))
        shapeViewModel.updateDrawing(PointEMU(2_000_000L, 2_000_000L))
        shapeViewModel.commitShape()

        assertEquals(1_000_000L, captured.captured.element.displayBoundsEmu().left)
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
