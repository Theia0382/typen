package com.starpiece.docunote.application.viewmodel

import com.google.common.truth.Truth.assertThat
import com.starpiece.docunote.BaseTest
import com.starpiece.docunote.domain.document.model.Paragraph
import com.starpiece.docunote.domain.document.model.ShapeElement
import com.starpiece.docunote.domain.editor.TextEditorEngine
import com.starpiece.docunote.domain.editor.model.CursorPosition
import com.starpiece.docunote.domain.layout.model.PointEMU
import com.starpiece.docunote.domain.shape.ShapeEngine
import com.starpiece.docunote.domain.shape.model.FillType
import com.starpiece.docunote.domain.layout.model.HandlePosition
import com.starpiece.docunote.domain.shape.model.ShapeGeometry
import com.starpiece.docunote.domain.shape.model.ShapeStyle
import com.starpiece.docunote.domain.layout.model.ElementTransform
import com.starpiece.docunote.domain.shape.model.ShapeType
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Before
import org.junit.Test

/**
 * ShapeViewModel 단위 테스트 (DOCUNOTE-21 Stage 11)
 *
 * 테스트 범위:
 * - 상태 머신 전이: IDLE -> DRAWING -> IDLE, IDLE -> SELECTED -> IDLE
 * - startDrawing / updateDrawing / commitShape / cancelDrawing
 * - selectShape / deselectShape / deleteSelectedShape
 * - StateFlow 값 검증 (shapeMode, liveShapeState, selectedShapeId 등)
 * - setShapeType / setStyle
 * - hitTest 위임
 *
 * 테스트 전략:
 * - ShapeEngine: MockK (CRUD 결과 제어)
 * - TextEditorEngine: MockK (getCursorPosition() 결과 제어)
 * - StandardTestDispatcher로 viewModelScope 코루틴 제어
 */
@OptIn(ExperimentalCoroutinesApi::class)
class ShapeViewModelTest : BaseTest() {

    private lateinit var shapeEngine: ShapeEngine
    private lateinit var textEditorEngine: TextEditorEngine
    private lateinit var viewModel: ShapeViewModel

    private val testDispatcher = StandardTestDispatcher()

    private lateinit var mockParagraph: Paragraph

    @Before
    fun setUp() {
        Dispatchers.setMain(testDispatcher)

        shapeEngine = mockk(relaxed = true)
        textEditorEngine = mockk(relaxed = true)
        mockParagraph = Paragraph()

        // getCursorPosition() 기본 반환값 설정
        val cursorPosition = mockk<CursorPosition>(relaxed = true)
        every { cursorPosition.paragraph } returns mockParagraph
        every { textEditorEngine.getCursorPosition() } returns cursorPosition

        viewModel = ShapeViewModel(shapeEngine, textEditorEngine)
    }

    @After
    override fun baseTearDown() {
        Dispatchers.resetMain()
        super.baseTearDown()
    }

    // ========================================================================
    // 초기 상태 테스트
    // ========================================================================

    @Test
    fun `initial state is IDLE`() {
        assertThat(viewModel.shapeMode.value).isEqualTo(ShapeMode.IDLE)
    }

    @Test
    fun `initial selectedShapeType is RECTANGLE`() {
        assertThat(viewModel.selectedShapeType.value).isEqualTo(ShapeType.RECTANGLE)
    }

    @Test
    fun `initial currentStyle is DEFAULT`() {
        assertThat(viewModel.currentStyle.value).isEqualTo(ShapeStyle.DEFAULT)
    }

    @Test
    fun `initial selectedShapeId is null`() {
        assertThat(viewModel.selectedShapeId.value).isNull()
    }

    @Test
    fun `initial liveShapeState is null`() {
        assertThat(viewModel.liveShapeState.value).isNull()
    }

    @Test
    fun `initial selectedShapeElement is null`() {
        assertThat(viewModel.selectedShapeElement.value).isNull()
    }

    // ========================================================================
    // setShapeType / setStyle 테스트
    // ========================================================================

    @Test
    fun `setShapeType updates selectedShapeType`() {
        viewModel.setShapeType(ShapeType.ELLIPSE)

        assertThat(viewModel.selectedShapeType.value).isEqualTo(ShapeType.ELLIPSE)
    }

    @Test
    fun `setStyle updates currentStyle`() {
        val newStyle = ShapeStyle.DEFAULT.withLineColor(0xFFFF0000.toInt())

        viewModel.setStyle(newStyle)

        assertThat(viewModel.currentStyle.value).isEqualTo(newStyle)
    }

    // ========================================================================
    // startDrawing 테스트
    // ========================================================================

    @Test
    fun `startDrawing transitions from IDLE to DRAWING`() {
        viewModel.startDrawing(PointEMU(100000, 200000))

        assertThat(viewModel.shapeMode.value).isEqualTo(ShapeMode.DRAWING)
    }

    @Test
    fun `startDrawing sets liveShapeState`() {
        val start = PointEMU(100000, 200000)

        viewModel.startDrawing(start)

        val live = viewModel.liveShapeState.value
        assertThat(live).isNotNull()
        assertThat(live!!.start).isEqualTo(start)
        assertThat(live.end).isEqualTo(start) // 초기에는 start == end
        assertThat(live.shapeType).isEqualTo(ShapeType.RECTANGLE) // 기본 타입
        assertThat(live.style).isEqualTo(ShapeStyle.DEFAULT)
    }

    @Test
    fun `startDrawing uses current shapeType and style`() {
        viewModel.setShapeType(ShapeType.LINE)
        val customStyle = ShapeStyle.DEFAULT.withLineWidth(5.0f)
        viewModel.setStyle(customStyle)

        viewModel.startDrawing(PointEMU(0, 0))

        val live = viewModel.liveShapeState.value
        assertThat(live!!.shapeType).isEqualTo(ShapeType.LINE)
        assertThat(live.style).isEqualTo(customStyle)
    }

    // ========================================================================
    // updateDrawing 테스트
    // ========================================================================

    @Test
    fun `updateDrawing updates liveShapeState end point`() {
        viewModel.startDrawing(PointEMU(100000, 200000))

        viewModel.updateDrawing(PointEMU(300000, 400000))

        val live = viewModel.liveShapeState.value
        assertThat(live!!.end).isEqualTo(PointEMU(300000, 400000))
        assertThat(live.start).isEqualTo(PointEMU(100000, 200000)) // start 불변
    }

    @Test
    fun `updateDrawing without startDrawing does nothing`() {
        viewModel.updateDrawing(PointEMU(300000, 400000))

        assertThat(viewModel.liveShapeState.value).isNull()
    }

    @Test
    fun `multiple updateDrawing calls update end point`() {
        viewModel.startDrawing(PointEMU(0, 0))

        viewModel.updateDrawing(PointEMU(100000, 100000))
        viewModel.updateDrawing(PointEMU(200000, 200000))
        viewModel.updateDrawing(PointEMU(300000, 300000))

        assertThat(viewModel.liveShapeState.value!!.end).isEqualTo(PointEMU(300000, 300000))
    }

    // ========================================================================
    // commitShape 테스트
    // ========================================================================

    @Test
    fun `commitShape transitions from DRAWING to IDLE`() = runTest {
        val start = PointEMU(0, 0)
        val end = PointEMU(500000, 500000) // 충분히 큰 도형

        val mockShape = createMockShapeElement(ShapeType.RECTANGLE, start, end)
        every {
            shapeEngine.createShape(any(), any(), any(), any(), any())
        } returns mockShape

        viewModel.startDrawing(start)
        viewModel.updateDrawing(end)
        viewModel.commitShape(mockParagraph)

        advanceUntilIdle()

        assertThat(viewModel.shapeMode.value).isEqualTo(ShapeMode.IDLE)
        assertThat(viewModel.liveShapeState.value).isNull()
    }

    @Test
    fun `commitShape calls shapeEngine createShape`() = runTest {
        val start = PointEMU(0, 0)
        val end = PointEMU(500000, 500000)

        val mockShape = createMockShapeElement(ShapeType.RECTANGLE, start, end)
        every {
            shapeEngine.createShape(any(), any(), any(), any(), any())
        } returns mockShape

        viewModel.startDrawing(start)
        viewModel.updateDrawing(end)
        viewModel.commitShape(mockParagraph)

        advanceUntilIdle()

        verify {
            shapeEngine.createShape(
                type = ShapeType.RECTANGLE,
                startEMU = start,
                endEMU = end,
                style = ShapeStyle.DEFAULT,
                targetParagraph = mockParagraph
            )
        }
    }

    @Test
    fun `commitShape with too small shape cancels drawing`() = runTest {
        val start = PointEMU(100000, 100000)
        // 거리가 91440 EMU(~1mm) 미만인 도형
        val end = PointEMU(100010, 100010)

        viewModel.startDrawing(start)
        viewModel.updateDrawing(end)
        viewModel.commitShape(mockParagraph)

        advanceUntilIdle()

        assertThat(viewModel.shapeMode.value).isEqualTo(ShapeMode.IDLE)
        assertThat(viewModel.liveShapeState.value).isNull()
        // createShape는 호출되지 않아야 함
        verify(exactly = 0) {
            shapeEngine.createShape(any(), any(), any(), any(), any())
        }
    }

    @Test
    fun `commitShape without paragraph uses cursor position paragraph`() = runTest {
        val start = PointEMU(0, 0)
        val end = PointEMU(500000, 500000)

        val mockShape = createMockShapeElement(ShapeType.RECTANGLE, start, end)
        every {
            shapeEngine.createShape(any(), any(), any(), any(), any())
        } returns mockShape

        viewModel.startDrawing(start)
        viewModel.updateDrawing(end)
        viewModel.commitShape() // paragraph = null -> 커서 위치 사용

        advanceUntilIdle()

        verify {
            shapeEngine.createShape(
                type = any(),
                startEMU = any(),
                endEMU = any(),
                style = any(),
                targetParagraph = mockParagraph
            )
        }
    }

    // ========================================================================
    // cancelDrawing 테스트
    // ========================================================================

    @Test
    fun `cancelDrawing transitions from DRAWING to IDLE`() {
        viewModel.startDrawing(PointEMU(0, 0))
        assertThat(viewModel.shapeMode.value).isEqualTo(ShapeMode.DRAWING)

        viewModel.cancelDrawing()

        assertThat(viewModel.shapeMode.value).isEqualTo(ShapeMode.IDLE)
        assertThat(viewModel.liveShapeState.value).isNull()
    }

    @Test
    fun `cancelDrawing from IDLE does not cause error`() {
        viewModel.cancelDrawing()

        assertThat(viewModel.shapeMode.value).isEqualTo(ShapeMode.IDLE)
    }

    // ========================================================================
    // selectShape 테스트
    // ========================================================================

    @Test
    fun `selectShape transitions to SELECTED`() {
        val shapeId = "test-shape-id"
        val mockShape = createMockShapeElement(
            ShapeType.RECTANGLE,
            PointEMU(0, 0), PointEMU(100000, 100000)
        )
        every { shapeEngine.getShape(shapeId) } returns mockShape

        viewModel.selectShape(shapeId)

        assertThat(viewModel.shapeMode.value).isEqualTo(ShapeMode.SELECTED)
        assertThat(viewModel.selectedShapeId.value).isEqualTo(shapeId)
        assertThat(viewModel.selectedShapeElement.value).isEqualTo(mockShape)
    }

    @Test
    fun `selectShape preserves default currentStyle`() {
        val shapeId = "test-shape-id"
        val customStyle = ShapeStyle.DEFAULT.withLineColor(0xFFFF0000.toInt())
        val mockShape = ShapeElement(
            id = shapeId,
            shapeType = ShapeType.RECTANGLE,
            geometry = ShapeGeometry(listOf(PointEMU(0, 0), PointEMU(100000, 100000))),
            style = customStyle
        )
        every { shapeEngine.getShape(shapeId) } returns mockShape

        val styleBefore = viewModel.currentStyle.value
        viewModel.selectShape(shapeId)

        // 선택 시 기본 스타일은 변경되지 않음 (선택 해제 시 복원을 위해 보존)
        assertThat(viewModel.currentStyle.value).isEqualTo(styleBefore)
        // 선택된 도형의 스타일은 selectedShapeElement에서 접근
        assertThat(viewModel.selectedShapeElement.value?.style).isEqualTo(customStyle)
    }

    @Test
    fun `selectShape with non-existent shape does not change state`() {
        every { shapeEngine.getShape("non-existent") } returns null

        viewModel.selectShape("non-existent")

        assertThat(viewModel.shapeMode.value).isEqualTo(ShapeMode.IDLE)
        assertThat(viewModel.selectedShapeId.value).isNull()
    }

    // ========================================================================
    // deselectShape 테스트
    // ========================================================================

    @Test
    fun `deselectShape transitions from SELECTED to IDLE`() {
        val shapeId = "test-shape-id"
        val mockShape = createMockShapeElement(
            ShapeType.RECTANGLE,
            PointEMU(0, 0), PointEMU(100000, 100000)
        )
        every { shapeEngine.getShape(shapeId) } returns mockShape

        viewModel.selectShape(shapeId)
        assertThat(viewModel.shapeMode.value).isEqualTo(ShapeMode.SELECTED)

        viewModel.deselectShape()

        assertThat(viewModel.shapeMode.value).isEqualTo(ShapeMode.IDLE)
        assertThat(viewModel.selectedShapeId.value).isNull()
        assertThat(viewModel.selectedShapeElement.value).isNull()
    }

    @Test
    fun `deselectShape from IDLE does not cause error`() {
        viewModel.deselectShape()

        assertThat(viewModel.shapeMode.value).isEqualTo(ShapeMode.IDLE)
    }

    // ========================================================================
    // deleteSelectedShape 테스트
    // ========================================================================

    @Test
    fun `deleteSelectedShape removes shape and transitions to IDLE`() = runTest {
        val shapeId = "test-shape-id"
        val mockShape = createMockShapeElement(
            ShapeType.RECTANGLE,
            PointEMU(0, 0), PointEMU(100000, 100000)
        )
        every { shapeEngine.getShape(shapeId) } returns mockShape
        every { shapeEngine.deleteShape(shapeId) } returns true

        viewModel.selectShape(shapeId)
        viewModel.deleteSelectedShape()

        advanceUntilIdle()

        assertThat(viewModel.shapeMode.value).isEqualTo(ShapeMode.IDLE)
        assertThat(viewModel.selectedShapeId.value).isNull()
        verify { shapeEngine.deleteShape(shapeId) }
    }

    @Test
    fun `deleteSelectedShape without selection does nothing`() = runTest {
        viewModel.deleteSelectedShape()

        advanceUntilIdle()

        verify(exactly = 0) { shapeEngine.deleteShape(any()) }
    }

    // ========================================================================
    // moveSelectedShape 테스트
    // ========================================================================

    @Test
    fun `moveSelectedShape applies move transform`() = runTest {
        val shapeId = "test-shape-id"
        val mockShape = createMockShapeElement(
            ShapeType.RECTANGLE,
            PointEMU(0, 0), PointEMU(100000, 100000)
        )
        every { shapeEngine.getShape(shapeId) } returns mockShape
        every { shapeEngine.applyTransform(any(), any()) } returns true

        viewModel.selectShape(shapeId)
        viewModel.moveSelectedShape(50000, 30000)

        advanceUntilIdle()

        verify {
            shapeEngine.applyTransform(shapeId, ElementTransform(offsetX = 50000, offsetY = 30000))
        }
        // 이동 완료 후 SELECTED 상태로 복귀
        assertThat(viewModel.shapeMode.value).isEqualTo(ShapeMode.SELECTED)
    }

    // ========================================================================
    // resizeSelectedShape 테스트
    // ========================================================================

    @Test
    fun `resizeSelectedShape updates geometry via handle`() = runTest {
        val shapeId = "test-shape-id"
        val geometry = ShapeGeometry(listOf(PointEMU(100000, 100000), PointEMU(300000, 300000)))
        val mockShape = ShapeElement(
            id = shapeId,
            shapeType = ShapeType.RECTANGLE,
            geometry = geometry,
            bounds = geometry.calculateBounds()
        )
        every { shapeEngine.getShape(shapeId) } returns mockShape
        every { shapeEngine.updateGeometry(any(), any()) } returns true

        viewModel.selectShape(shapeId)
        viewModel.resizeSelectedShape(HandlePosition.BOTTOM_RIGHT, 50000, 50000)

        advanceUntilIdle()

        verify {
            shapeEngine.updateGeometry(shapeId, any())
        }
        assertThat(viewModel.shapeMode.value).isEqualTo(ShapeMode.SELECTED)
    }

    // ========================================================================
    // rotateSelectedShape 테스트
    // ========================================================================

    @Test
    fun `rotateSelectedShape applies rotation transform`() = runTest {
        val shapeId = "test-shape-id"
        val mockShape = createMockShapeElement(
            ShapeType.RECTANGLE,
            PointEMU(0, 0), PointEMU(100000, 100000)
        )
        every { shapeEngine.getShape(shapeId) } returns mockShape
        every { shapeEngine.applyTransform(any(), any()) } returns true

        viewModel.selectShape(shapeId)
        viewModel.rotateSelectedShape(45f)

        advanceUntilIdle()

        verify {
            shapeEngine.applyTransform(shapeId, ElementTransform(rotation = 45f))
        }
        assertThat(viewModel.shapeMode.value).isEqualTo(ShapeMode.SELECTED)
    }

    // ========================================================================
    // updateSelectedStyle 테스트
    // ========================================================================

    @Test
    fun `updateSelectedStyle updates style via engine without changing default`() = runTest {
        val shapeId = "test-shape-id"
        val mockShape = createMockShapeElement(
            ShapeType.RECTANGLE,
            PointEMU(0, 0), PointEMU(100000, 100000)
        )
        val newStyle = ShapeStyle.DEFAULT.withLineColor(0xFFFF0000.toInt())

        every { shapeEngine.getShape(shapeId) } returns mockShape
        every { shapeEngine.updateStyle(any(), any()) } returns true

        val defaultStyle = viewModel.currentStyle.value
        viewModel.selectShape(shapeId)
        viewModel.updateSelectedStyle(newStyle)

        advanceUntilIdle()

        verify {
            shapeEngine.updateStyle(shapeId, newStyle)
        }
        // 기본 스타일은 변경되지 않음 (선택 해제 시 복원용)
        assertThat(viewModel.currentStyle.value).isEqualTo(defaultStyle)
    }

    // ========================================================================
    // hitTest 테스트
    // ========================================================================

    @Test
    fun `hitTest delegates to shapeEngine findShapeAt`() {
        val mockShape = createMockShapeElement(
            ShapeType.RECTANGLE,
            PointEMU(0, 0), PointEMU(100000, 100000)
        )
        every { shapeEngine.findShapeAt(300000, 400000) } returns mockShape

        val result = viewModel.hitTest(300000, 400000)

        assertThat(result).isEqualTo(mockShape.id)
        verify { shapeEngine.findShapeAt(300000, 400000) }
    }

    @Test
    fun `hitTest returns null when no shape found`() {
        every { shapeEngine.findShapeAt(any(), any()) } returns null

        val result = viewModel.hitTest(999999, 999999)

        assertThat(result).isNull()
    }

    // ========================================================================
    // 상태 머신 전체 흐름 테스트
    // ========================================================================

    @Test
    fun `full drawing flow IDLE to DRAWING to IDLE`() = runTest {
        val start = PointEMU(0, 0)
        val end = PointEMU(500000, 500000)
        val mockShape = createMockShapeElement(ShapeType.RECTANGLE, start, end)

        every { shapeEngine.createShape(any(), any(), any(), any(), any()) } returns mockShape

        // IDLE
        assertThat(viewModel.shapeMode.value).isEqualTo(ShapeMode.IDLE)

        // IDLE -> DRAWING
        viewModel.startDrawing(start)
        assertThat(viewModel.shapeMode.value).isEqualTo(ShapeMode.DRAWING)
        assertThat(viewModel.liveShapeState.value).isNotNull()

        // Update
        viewModel.updateDrawing(end)
        assertThat(viewModel.liveShapeState.value!!.end).isEqualTo(end)

        // DRAWING -> IDLE (commit)
        viewModel.commitShape(mockParagraph)
        advanceUntilIdle()

        assertThat(viewModel.shapeMode.value).isEqualTo(ShapeMode.IDLE)
        assertThat(viewModel.liveShapeState.value).isNull()
    }

    @Test
    fun `full selection flow IDLE to SELECTED to IDLE`() {
        val shapeId = "test-shape-id"
        val mockShape = createMockShapeElement(
            ShapeType.RECTANGLE,
            PointEMU(0, 0), PointEMU(100000, 100000)
        )
        every { shapeEngine.getShape(shapeId) } returns mockShape

        // IDLE
        assertThat(viewModel.shapeMode.value).isEqualTo(ShapeMode.IDLE)

        // IDLE -> SELECTED
        viewModel.selectShape(shapeId)
        assertThat(viewModel.shapeMode.value).isEqualTo(ShapeMode.SELECTED)
        assertThat(viewModel.selectedShapeId.value).isEqualTo(shapeId)

        // SELECTED -> IDLE
        viewModel.deselectShape()
        assertThat(viewModel.shapeMode.value).isEqualTo(ShapeMode.IDLE)
        assertThat(viewModel.selectedShapeId.value).isNull()
    }

    @Test
    fun `cancel drawing flow IDLE to DRAWING to IDLE via cancel`() {
        // IDLE -> DRAWING
        viewModel.startDrawing(PointEMU(0, 0))
        assertThat(viewModel.shapeMode.value).isEqualTo(ShapeMode.DRAWING)

        // DRAWING -> IDLE (cancel)
        viewModel.cancelDrawing()
        assertThat(viewModel.shapeMode.value).isEqualTo(ShapeMode.IDLE)
        assertThat(viewModel.liveShapeState.value).isNull()
    }

    // ========================================================================
    // 헬퍼 메서드
    // ========================================================================

    /**
     * 테스트용 ShapeElement 생성
     */
    private fun createMockShapeElement(
        type: ShapeType,
        start: PointEMU,
        end: PointEMU,
        id: String = "test-shape-id"
    ): ShapeElement {
        val geometry = type.createGeometry(start, end)
        val element = ShapeElement(
            id = id,
            shapeType = type,
            geometry = geometry
        )
        element.updateBounds()
        return element
    }
}
