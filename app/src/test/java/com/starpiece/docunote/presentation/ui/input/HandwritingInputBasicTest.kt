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
 * HandwritingInputHandler 기본 동작 테스트
 *
 * 테스트 범위:
 * - onTouchEvent() 기본 액션 처리 (DOWN, MOVE, UP, CANCEL)
 * - StrokeEngine 메서드 호출 순서 검증
 * - PositionCalculator 사용 검증
 * - activate/deactivate 라이프사이클
 */
@RunWith(RobolectricTestRunner::class)
class HandwritingInputBasicTest : BaseTest() {

    private lateinit var handler: HandwritingInputHandler
    private lateinit var renderingViewModel: RenderingViewModel
    private lateinit var strokeEngine: StrokeEngine
    private lateinit var positionCalculator: PositionCalculator
    private lateinit var testParagraph: Paragraph
    private val createdEvents = mutableListOf<MotionEvent>()

    @Before
    fun setup() {
        // Mock ViewModel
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
        verify(renderingViewModel).triggerRender()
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
        verify(renderingViewModel, atLeastOnce()).triggerRender()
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
        verify(renderingViewModel).triggerRender()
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
}
