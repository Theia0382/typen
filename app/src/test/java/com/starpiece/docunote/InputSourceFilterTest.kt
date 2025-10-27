package com.starpiece.docunote.presentation.ui.input

import android.os.SystemClock
import android.view.InputDevice
import android.view.MotionEvent
import org.junit.After
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/**
 * InputSourceFilter 단위 테스트
 *
 * P0 Critical 테스트:
 * - 스타일러스/터치 입력 구분 정확성
 * - 스타일러스 전용 모드 동작 검증
 * - 터치 입력 문제 재발 방지
 *
 * MotionEvent 시뮬레이션 패턴:
 * - MotionEvent.obtain() 사용 (Mocking 불가)
 * - setSource()로 입력 소스 설정
 * - 사용 후 반드시 recycle() 호출
 */
@RunWith(RobolectricTestRunner::class)
class InputSourceFilterTest {

    private val createdEvents = mutableListOf<MotionEvent>()

    /**
     * 테스트용 MotionEvent 생성 헬퍼 함수
     *
     * @param toolType TOOL_TYPE_STYLUS, TOOL_TYPE_FINGER, TOOL_TYPE_ERASER 등
     * @param source SOURCE_STYLUS, SOURCE_TOUCHSCREEN 등
     */
    private fun createTestEvent(
        toolType: Int,
        source: Int,
        x: Float = 100f,
        y: Float = 100f
    ): MotionEvent {
        val downTime = SystemClock.uptimeMillis()
        val event = MotionEvent.obtain(
            /* downTime */ downTime,
            /* eventTime */ downTime,
            /* action */ MotionEvent.ACTION_DOWN,
            /* x */ x,
            /* y */ y,
            /* pressure */ 0.5f,
            /* size */ 1f,
            /* metaState */ 0,
            /* xPrecision */ 1f,
            /* yPrecision */ 1f,
            /* deviceId */ 0,
            /* edgeFlags */ 0
        )

        // Tool Type 설정
        val properties = MotionEvent.PointerProperties()
        properties.toolType = toolType
        properties.id = 0

        val coords = MotionEvent.PointerCoords()
        coords.x = x
        coords.y = y
        coords.pressure = 0.5f

        // 새 이벤트 생성 (toolType 포함)
        val finalEvent = MotionEvent.obtain(
            downTime,
            downTime,
            MotionEvent.ACTION_DOWN,
            1,  // pointerCount
            arrayOf(properties),
            arrayOf(coords),
            0,  // metaState
            0,  // buttonState
            1f, // xPrecision
            1f, // yPrecision
            0,  // deviceId
            0,  // edgeFlags
            source,
            0   // flags
        )

        event.recycle()
        createdEvents.add(finalEvent)
        return finalEvent
    }

    @After
    fun cleanup() {
        // 생성된 모든 MotionEvent 해제
        createdEvents.forEach { it.recycle() }
        createdEvents.clear()
    }

    // ========================================
    // isStylus 테스트 (3개)
    // ========================================

    @Test
    fun `isStylus returns true for TOOL_TYPE_STYLUS`() {
        // Arrange
        val event = createTestEvent(
            toolType = MotionEvent.TOOL_TYPE_STYLUS,
            source = InputDevice.SOURCE_STYLUS
        )

        // Act
        val result = InputSourceFilter.isStylus(event)

        // Assert
        assertTrue("TOOL_TYPE_STYLUS should be recognized as stylus", result)
    }

    @Test
    fun `isStylus returns true for TOOL_TYPE_ERASER`() {
        // Arrange
        val event = createTestEvent(
            toolType = MotionEvent.TOOL_TYPE_ERASER,
            source = InputDevice.SOURCE_STYLUS
        )

        // Act
        val result = InputSourceFilter.isStylus(event)

        // Assert
        assertTrue("TOOL_TYPE_ERASER should be recognized as stylus (Phase 3+)", result)
    }

    @Test
    fun `isStylus returns false for TOOL_TYPE_FINGER`() {
        // Arrange
        val event = createTestEvent(
            toolType = MotionEvent.TOOL_TYPE_FINGER,
            source = InputDevice.SOURCE_TOUCHSCREEN
        )

        // Act
        val result = InputSourceFilter.isStylus(event)

        // Assert
        assertFalse("TOOL_TYPE_FINGER should NOT be recognized as stylus", result)
    }

    // ========================================
    // shouldAcceptInput 테스트 (3개)
    // ========================================

    @Test
    fun `shouldAcceptInput allows stylus in stylus-only mode`() {
        // Arrange
        val stylusEvent = createTestEvent(
            toolType = MotionEvent.TOOL_TYPE_STYLUS,
            source = InputDevice.SOURCE_STYLUS
        )
        val stylusOnlyMode = true

        // Act
        val result = InputSourceFilter.shouldAcceptInput(stylusEvent, stylusOnlyMode)

        // Assert
        assertTrue("Stylus input should be accepted in stylus-only mode", result)
    }

    @Test
    fun `shouldAcceptInput rejects touch in stylus-only mode`() {
        // Arrange
        val touchEvent = createTestEvent(
            toolType = MotionEvent.TOOL_TYPE_FINGER,
            source = InputDevice.SOURCE_TOUCHSCREEN
        )
        val stylusOnlyMode = true

        // Act
        val result = InputSourceFilter.shouldAcceptInput(touchEvent, stylusOnlyMode)

        // Assert
        assertFalse(
            "Touch input should be REJECTED in stylus-only mode (Critical for preventing touch input issue)",
            result
        )
    }

    @Test
    fun `shouldAcceptInput allows both stylus and touch in mixed mode`() {
        // Arrange
        val stylusEvent = createTestEvent(
            toolType = MotionEvent.TOOL_TYPE_STYLUS,
            source = InputDevice.SOURCE_STYLUS
        )
        val touchEvent = createTestEvent(
            toolType = MotionEvent.TOOL_TYPE_FINGER,
            source = InputDevice.SOURCE_TOUCHSCREEN
        )
        val stylusOnlyMode = false

        // Act
        val stylusResult = InputSourceFilter.shouldAcceptInput(stylusEvent, stylusOnlyMode)
        val touchResult = InputSourceFilter.shouldAcceptInput(touchEvent, stylusOnlyMode)

        // Assert
        assertTrue("Stylus input should be accepted in mixed mode", stylusResult)
        assertTrue("Touch input should be accepted in mixed mode", touchResult)
    }

    // ========================================
    // 추가 검증 테스트
    // ========================================

    @Test
    fun `getToolTypeString returns correct string for STYLUS`() {
        // Arrange
        val event = createTestEvent(
            toolType = MotionEvent.TOOL_TYPE_STYLUS,
            source = InputDevice.SOURCE_STYLUS
        )

        // Act
        val result = InputSourceFilter.getToolTypeString(event)

        // Assert
        assertEquals("STYLUS", result)
    }

    @Test
    fun `getToolTypeString returns correct string for FINGER`() {
        // Arrange
        val event = createTestEvent(
            toolType = MotionEvent.TOOL_TYPE_FINGER,
            source = InputDevice.SOURCE_TOUCHSCREEN
        )

        // Act
        val result = InputSourceFilter.getToolTypeString(event)

        // Assert
        assertEquals("FINGER", result)
    }

    @Test
    fun `isTouch returns true for TOOL_TYPE_FINGER`() {
        // Arrange
        val event = createTestEvent(
            toolType = MotionEvent.TOOL_TYPE_FINGER,
            source = InputDevice.SOURCE_TOUCHSCREEN
        )

        // Act
        val result = InputSourceFilter.isTouch(event)

        // Assert
        assertTrue("TOOL_TYPE_FINGER should be recognized as touch", result)
    }
}
