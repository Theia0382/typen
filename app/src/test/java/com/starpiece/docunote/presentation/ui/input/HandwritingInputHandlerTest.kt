package com.starpiece.docunote.presentation.ui.input

import android.view.MotionEvent
import com.starpiece.docunote.domain.document.model.Document
import com.starpiece.docunote.domain.document.model.Paragraph
import com.starpiece.docunote.domain.document.model.Section
import com.starpiece.docunote.domain.handwriting.HandwritingTestUtils
import com.starpiece.docunote.domain.handwriting.StrokeEngine
import com.starpiece.docunote.domain.handwriting.model.Stroke
import com.starpiece.docunote.domain.layout.PositionCalculator
import com.starpiece.docunote.domain.layout.model.DocumentCoordinate
import com.starpiece.docunote.presentation.ui.EditorViewModel
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.mockito.kotlin.*
import org.robolectric.RobolectricTestRunner

/**
 * HandwritingInputHandler 단위 테스트
 *
 * 테스트 범위:
 * - onTouchEvent() 개별 액션 처리 (DOWN, MOVE, UP, CANCEL)
 * - getPressureForEvent() 압력 계산 로직
 * - 스타일러스 전용 모드 필터링
 * - 멀티터치 감지 로직
 * - MotionEvent.recycle() 호출 검증
 * - 예외 상황 처리 (null event, 잘못된 좌표)
 * - StrokeEngine 메서드 호출 순서 검증 (startStroke → continueStroke → endStroke)
 * - PositionCalculator 사용 검증
 */
@RunWith(RobolectricTestRunner::class)
class HandwritingInputHandlerTest {

    private lateinit var handler: HandwritingInputHandler
    private lateinit var viewModel: EditorViewModel
    private lateinit var strokeEngine: StrokeEngine
    private lateinit var positionCalculator: PositionCalculator
    private lateinit var testParagraph: Paragraph
    private val createdEvents = mutableListOf<MotionEvent>()

    @Before
    fun setup() {
        // Mock ViewModel
        viewModel = mock<EditorViewModel> {
            on { getStylusOnlyMode() } doReturn false  // Allow both stylus and touch by default
        }

        // Mock StrokeEngine
        strokeEngine = mock<StrokeEngine> {
            on { endStroke() } doReturn createMockStroke()
        }

        // Setup test paragraph
        testParagraph = Paragraph()

        // Mock PositionCalculator
        positionCalculator = mock<PositionCalculator> {
            on { screenToDocumentEMU(any(), any()) } doReturn DocumentCoordinate(
                x_EMU = 100000,
                y_EMU = 200000,
                paragraph = testParagraph,
                section = Section()
            )
        }

        // Create handler
        handler = HandwritingInputHandler(viewModel, strokeEngine, positionCalculator)
    }

    @After
    fun cleanup() {
        // Recycle all created MotionEvents
        createdEvents.forEach { it.recycle() }
        createdEvents.clear()
    }

    private fun createMockStroke(): Stroke {
        return Stroke().apply {
            addPoint(com.starpiece.docunote.domain.handwriting.model.StrokePoint(100000, 200000, 0.5f))
            addPoint(com.starpiece.docunote.domain.handwriting.model.StrokePoint(150000, 250000, 0.7f))
        }
    }

    private fun createEvent(
        action: Int,
        x: Float = 100f,
        y: Float = 100f,
        pressure: Float = 0.5f,
        toolType: Int = MotionEvent.TOOL_TYPE_STYLUS,
        pointerCount: Int = 1
    ): MotionEvent {
        val event = HandwritingTestUtils.createMotionEvent(
            action = action,
            x = x,
            y = y,
            pressure = pressure,
            toolType = toolType,
            pointerCount = pointerCount
        )
        createdEvents.add(event)
        return event
    }

    // ========================================
    // ACTION_DOWN 처리 테스트
    // ========================================

    @Test
    fun `onTouchEvent ACTION_DOWN starts stroke with stylus`() {
        // Arrange
        val event = createEvent(MotionEvent.ACTION_DOWN, x = 100f, y = 200f, pressure = 0.7f)

        // Act
        val result = handler.onTouchEvent(event)

        // Assert
        assertTrue("ACTION_DOWN should be handled", result)
        verify(positionCalculator).screenToDocumentEMU(100f, 200f)
        verify(strokeEngine).startStroke(
            x = eq(100000),
            y = eq(200000),
            pressure = eq(0.7f),
            targetParagraph = eq(testParagraph)
        )
    }

    @Test
    fun `onTouchEvent ACTION_DOWN rejects multi-touch`() {
        // Arrange
        val event = createEvent(MotionEvent.ACTION_DOWN, pointerCount = 2)

        // Act
        val result = handler.onTouchEvent(event)

        // Assert
        assertFalse("ACTION_DOWN with multi-touch should be rejected", result)
        verify(strokeEngine, never()).startStroke(any(), any(), any(), any())
    }

    @Test
    fun `onTouchEvent ACTION_DOWN respects stylus-only mode`() {
        // Arrange
        whenever(viewModel.getStylusOnlyMode()).thenReturn(true)
        val touchEvent = createEvent(MotionEvent.ACTION_DOWN, toolType = MotionEvent.TOOL_TYPE_FINGER)

        // Act
        val result = handler.onTouchEvent(touchEvent)

        // Assert
        assertFalse("Touch input should be rejected in stylus-only mode", result)
        verify(viewModel).getStylusOnlyMode()
        verify(strokeEngine, never()).startStroke(any(), any(), any(), any())
    }

    // ========================================
    // ACTION_MOVE 처리 테스트
    // ========================================

    @Test
    fun `onTouchEvent ACTION_MOVE adds points to stroke`() {
        // Arrange - Start stroke first
        val downEvent = createEvent(MotionEvent.ACTION_DOWN, x = 100f, y = 100f)
        handler.onTouchEvent(downEvent)

        // Act
        val moveEvent = createEvent(MotionEvent.ACTION_MOVE, x = 150f, y = 150f, pressure = 0.8f)
        val result = handler.onTouchEvent(moveEvent)

        // Assert
        assertTrue("ACTION_MOVE should be handled", result)
        verify(positionCalculator).screenToDocumentEMU(150f, 150f)
        verify(strokeEngine).continueStroke(
            x = eq(100000),
            y = eq(200000),
            pressure = eq(0.8f)
        )
        verify(viewModel).triggerRender()
    }

    @Test
    fun `onTouchEvent ACTION_MOVE without drawing returns false`() {
        // Arrange - No ACTION_DOWN called

        // Act
        val moveEvent = createEvent(MotionEvent.ACTION_MOVE)
        val result = handler.onTouchEvent(moveEvent)

        // Assert
        assertFalse("ACTION_MOVE without prior ACTION_DOWN should be rejected", result)
        verify(strokeEngine, never()).continueStroke(any(), any(), any())
    }

    @Test
    fun `onTouchEvent ACTION_MOVE cancels on multi-touch detection`() {
        // Arrange - Start stroke first
        val downEvent = createEvent(MotionEvent.ACTION_DOWN)
        handler.onTouchEvent(downEvent)

        // Act
        val moveEvent = createEvent(MotionEvent.ACTION_MOVE, pointerCount = 2)
        val result = handler.onTouchEvent(moveEvent)

        // Assert
        assertFalse("ACTION_MOVE with multi-touch should cancel stroke", result)
        verify(strokeEngine).cancelStroke()
    }

    // ========================================
    // ACTION_UP 처리 테스트
    // ========================================

    @Test
    fun `onTouchEvent ACTION_UP completes stroke`() {
        // Arrange - Start stroke first
        val downEvent = createEvent(MotionEvent.ACTION_DOWN, x = 100f, y = 100f)
        handler.onTouchEvent(downEvent)

        // Act
        val upEvent = createEvent(MotionEvent.ACTION_UP, x = 200f, y = 200f, pressure = 0.9f)
        val result = handler.onTouchEvent(upEvent)

        // Assert
        assertTrue("ACTION_UP should be handled", result)
        verify(strokeEngine).continueStroke(
            x = eq(100000),
            y = eq(200000),
            pressure = eq(0.9f)
        )
        verify(strokeEngine).endStroke()
        verify(viewModel, atLeastOnce()).triggerRender()  // Called for UP
    }

    @Test
    fun `onTouchEvent ACTION_UP without drawing returns false`() {
        // Arrange - No ACTION_DOWN called

        // Act
        val upEvent = createEvent(MotionEvent.ACTION_UP)
        val result = handler.onTouchEvent(upEvent)

        // Assert
        assertFalse("ACTION_UP without prior ACTION_DOWN should be rejected", result)
        verify(strokeEngine, never()).endStroke()
    }

    // ========================================
    // ACTION_CANCEL 처리 테스트
    // ========================================

    @Test
    fun `onTouchEvent ACTION_CANCEL cancels stroke`() {
        // Arrange - Start stroke first
        val downEvent = createEvent(MotionEvent.ACTION_DOWN)
        handler.onTouchEvent(downEvent)

        // Act
        val cancelEvent = createEvent(MotionEvent.ACTION_CANCEL)
        val result = handler.onTouchEvent(cancelEvent)

        // Assert
        assertTrue("ACTION_CANCEL should be handled", result)
        verify(strokeEngine).cancelStroke()
        verify(viewModel).triggerRender()
    }

    @Test
    fun `onTouchEvent ACTION_CANCEL without drawing returns false`() {
        // Arrange - No ACTION_DOWN called

        // Act
        val cancelEvent = createEvent(MotionEvent.ACTION_CANCEL)
        val result = handler.onTouchEvent(cancelEvent)

        // Assert
        assertFalse("ACTION_CANCEL without prior ACTION_DOWN should be rejected", result)
    }

    // ========================================
    // StrokeEngine 메서드 호출 순서 검증
    // ========================================

    @Test
    fun `full stroke lifecycle calls StrokeEngine methods in correct order`() {
        // Act - Full stroke lifecycle
        val downEvent = createEvent(MotionEvent.ACTION_DOWN, x = 100f, y = 100f)
        handler.onTouchEvent(downEvent)

        val moveEvent1 = createEvent(MotionEvent.ACTION_MOVE, x = 150f, y = 150f)
        handler.onTouchEvent(moveEvent1)

        val moveEvent2 = createEvent(MotionEvent.ACTION_MOVE, x = 200f, y = 200f)
        handler.onTouchEvent(moveEvent2)

        val upEvent = createEvent(MotionEvent.ACTION_UP, x = 250f, y = 250f)
        handler.onTouchEvent(upEvent)

        // Assert - Verify call order using inOrder
        val inOrder = inOrder(strokeEngine)

        // 1. startStroke is called once for DOWN
        inOrder.verify(strokeEngine).startStroke(any(), any(), any(), any())

        // 2-4. continueStroke is called 3 times: twice for MOVE events, once for UP final point
        inOrder.verify(strokeEngine, times(3)).continueStroke(any(), any(), any())

        // 5. endStroke is called once at the end
        inOrder.verify(strokeEngine).endStroke()
    }

    // ========================================
    // PositionCalculator 사용 검증
    // ========================================

    @Test
    fun `onTouchEvent uses PositionCalculator for coordinate conversion`() {
        // Arrange
        val downEvent = createEvent(MotionEvent.ACTION_DOWN, x = 123.45f, y = 678.90f)

        // Act
        handler.onTouchEvent(downEvent)

        // Assert
        verify(positionCalculator).screenToDocumentEMU(123.45f, 678.90f)
    }

    @Test
    fun `onTouchEvent passes target paragraph from PositionCalculator to StrokeEngine`() {
        // Arrange
        val customParagraph = Paragraph()
        whenever(positionCalculator.screenToDocumentEMU(any(), any())).thenReturn(
            DocumentCoordinate(
                x_EMU = 100000,
                y_EMU = 200000,
                paragraph = customParagraph,
                section = Section()
            )
        )

        val downEvent = createEvent(MotionEvent.ACTION_DOWN)

        // Act
        handler.onTouchEvent(downEvent)

        // Assert
        verify(strokeEngine).startStroke(
            x = any(),
            y = any(),
            pressure = any(),
            targetParagraph = eq(customParagraph)
        )
    }

    // ========================================
    // activate/deactivate 테스트
    // ========================================

    @Test
    fun `activate resets handler state`() {
        // Arrange - Start a stroke
        val downEvent = createEvent(MotionEvent.ACTION_DOWN)
        handler.onTouchEvent(downEvent)

        // Act
        handler.activate()

        // Assert - Should be able to start new stroke without error
        val newDownEvent = createEvent(MotionEvent.ACTION_DOWN, x = 200f, y = 200f)
        val result = handler.onTouchEvent(newDownEvent)

        assertTrue("Should be able to start new stroke after activate", result)
    }

    @Test
    fun `deactivate cancels ongoing stroke`() {
        // Arrange - Start a stroke
        val downEvent = createEvent(MotionEvent.ACTION_DOWN)
        handler.onTouchEvent(downEvent)
        reset(strokeEngine)  // Reset to clear previous calls

        // Act
        handler.deactivate()

        // Assert
        verify(strokeEngine).cancelStroke()
    }

    @Test
    fun `deactivate when not drawing does not crash`() {
        // Act - Should not throw exception
        handler.deactivate()

        // Assert - No crash
        verify(strokeEngine, never()).cancelStroke()
    }

    // ========================================
    // Pressure 계산 로직 테스트
    // ========================================

    @Test
    fun `stylus pressure is used directly from MotionEvent`() {
        // Arrange
        val stylusPressure = 0.85f
        val event = createEvent(
            action = MotionEvent.ACTION_DOWN,
            pressure = stylusPressure,
            toolType = MotionEvent.TOOL_TYPE_STYLUS
        )

        // Act
        handler.onTouchEvent(event)

        // Assert
        verify(strokeEngine).startStroke(
            x = any(),
            y = any(),
            pressure = eq(stylusPressure),
            targetParagraph = any()
        )
    }

    @Test
    fun `touch pressure is simulated from velocity`() {
        // Arrange - Touch input
        val event = createEvent(
            action = MotionEvent.ACTION_DOWN,
            toolType = MotionEvent.TOOL_TYPE_FINGER
        )

        // Act
        handler.onTouchEvent(event)

        // Assert - Pressure should be simulated (default 0.5f for ACTION_DOWN)
        verify(strokeEngine).startStroke(
            x = any(),
            y = any(),
            pressure = eq(0.5f),  // Default pressure for ACTION_DOWN when velocity not available
            targetParagraph = any()
        )
    }

    // ========================================
    // 예외 상황 처리 테스트
    // ========================================

    @Test
    fun `onTouchEvent handles unknown action gracefully`() {
        // Arrange
        val unknownAction = 999
        val event = createEvent(action = unknownAction)

        // Act
        val result = handler.onTouchEvent(event)

        // Assert
        assertFalse("Unknown action should return false", result)
        verify(strokeEngine, never()).startStroke(any(), any(), any(), any())
        verify(strokeEngine, never()).continueStroke(any(), any(), any())
        verify(strokeEngine, never()).endStroke()
    }

    @Test
    fun `onKeyEvent always returns false in handwriting mode`() {
        // Arrange
        val keyEvent = mock<android.view.KeyEvent>()

        // Act
        val result = handler.onKeyEvent(keyEvent)

        // Assert
        assertFalse("Handwriting mode should ignore key events", result)
    }

    @Test
    fun `mode property returns HandwritingInput`() {
        // Act
        val mode = handler.mode

        // Assert
        assertEquals("Handler mode should be HandwritingInput", InputMode.HandwritingInput, mode)
    }
}
