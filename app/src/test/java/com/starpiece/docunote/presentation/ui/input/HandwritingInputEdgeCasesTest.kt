package com.starpiece.docunote.presentation.ui.input

import android.view.MotionEvent
import com.starpiece.docunote.BaseTest
import com.starpiece.docunote.domain.document.model.Paragraph
import com.starpiece.docunote.domain.document.model.Section
import com.starpiece.docunote.domain.handwriting.HandwritingTestUtils
import com.starpiece.docunote.domain.handwriting.StrokeEngine
import com.starpiece.docunote.domain.handwriting.model.Stroke
import com.starpiece.docunote.domain.layout.PositionCalculator
import com.starpiece.docunote.domain.layout.model.DocumentCoordinate
import com.starpiece.docunote.presentation.viewmodel.RenderingViewModel
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.mockito.kotlin.*
import org.robolectric.RobolectricTestRunner

/**
 * HandwritingInputHandler 엣지 케이스 및 특수 상황 테스트
 *
 * 테스트 범위:
 * - 멀티터치 감지 및 거부
 * - 스타일러스 전용 모드 필터링
 * - Pressure 계산 로직 (stylus vs touch)
 * - activate/deactivate 라이프사이클
 * - 예외 상황 처리 (unknown action, key events)
 * - Mode 속성 검증
 */
@RunWith(RobolectricTestRunner::class)
class HandwritingInputEdgeCasesTest : BaseTest() {

    private lateinit var handler: HandwritingInputHandler
    private lateinit var renderingViewModel: RenderingViewModel
    private lateinit var strokeEngine: StrokeEngine
    private lateinit var positionCalculator: PositionCalculator
    private lateinit var testParagraph: Paragraph
    private val createdEvents = mutableListOf<MotionEvent>()

    @Before
    fun setup() {
        // Mock RenderingViewModel
        renderingViewModel = mock<RenderingViewModel> {
            on { getStylusOnlyMode() } doReturn false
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
        handler = HandwritingInputHandler(renderingViewModel, strokeEngine, positionCalculator)
    }

    @After
    fun cleanup() {
        createdEvents.forEach { it.recycle() }
        createdEvents.clear()
        super.baseTearDown()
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
    // 멀티터치 감지 테스트
    // ========================================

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
    // 스타일러스 전용 모드 테스트
    // ========================================

    @Test
    fun `onTouchEvent ACTION_DOWN respects stylus-only mode`() {
        // Arrange
        whenever(renderingViewModel.getStylusOnlyMode()).thenReturn(true)
        val touchEvent = createEvent(MotionEvent.ACTION_DOWN, toolType = MotionEvent.TOOL_TYPE_FINGER)

        // Act
        val result = handler.onTouchEvent(touchEvent)

        // Assert
        assertFalse("Touch input should be rejected in stylus-only mode", result)
        verify(renderingViewModel).getStylusOnlyMode()
        verify(strokeEngine, never()).startStroke(any(), any(), any(), any())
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
