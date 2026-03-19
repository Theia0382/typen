package com.starpiece.docunote.presentation.input.gesture

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.PointerType
import com.google.common.truth.Truth.assertThat
import com.starpiece.docunote.BaseTest
import com.starpiece.docunote.domain.handwriting.model.PenType
import com.starpiece.docunote.presentation.input.InputMode
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/**
 * DefaultGestureManager 단위 테스트
 *
 * 테스트 범위 (Stage 9: 80%+ 커버리지 목표):
 * - 상태 전이 테스트 (~40개): 각 상태에서 이벤트에 따른 전이 검증
 * - 2-finger 우선순위 테스트 (8개): 모든 상태에서 ZoomPan 전이 검증
 * - Context 기반 분기 테스트 (~10개): InputMode, PenType, handleHitResult, PointerType 분기
 * - reset() 테스트: Idle 상태 복귀 검증
 *
 * 테스트 전략:
 * 1. Given-When-Then 패턴 사용
 * 2. 각 상태별 이벤트 조합 테스트
 * 3. 상태 전이와 액션 발생 동시 검증
 * 4. 엣지 케이스 포함 (threshold, pointerCount 등)
 */
@RunWith(RobolectricTestRunner::class)
class DefaultGestureManagerTest : BaseTest() {

    private lateinit var gestureManager: DefaultGestureManager

    @Before
    fun setUp() {
        gestureManager = DefaultGestureManager()
    }

    // ==================== Helper Methods ====================

    /**
     * 기본 GestureContext 생성
     */
    private fun createContext(
        inputMode: InputMode = InputMode.TextInput,
        penType: PenType = PenType.PEN,
        handleHitResult: HandleType? = null,
        pointerType: PointerType = PointerType.Touch
    ): GestureContext {
        return GestureContext(
            inputMode = inputMode,
            penType = penType,
            handleHitResult = handleHitResult,
            pointerType = pointerType
        )
    }

    /**
     * PointerDown 이벤트 생성
     */
    private fun createPointerDown(
        position: Offset = Offset(100f, 100f),
        pointerType: PointerType = PointerType.Touch,
        pressure: Float = 1.0f,
        pointerId: Long = 1L,
        timestamp: Long = System.currentTimeMillis()
    ): GestureEvent.PointerDown {
        return GestureEvent.PointerDown(
            position = position,
            pointerType = pointerType,
            pressure = pressure,
            pointerId = pointerId,
            timestamp = timestamp
        )
    }

    /**
     * PointerMove 이벤트 생성
     */
    private fun createPointerMove(
        position: Offset = Offset(150f, 150f),
        pointerCount: Int = 1,
        pressure: Float = 1.0f,
        pointerId: Long = 1L,
        timestamp: Long = System.currentTimeMillis()
    ): GestureEvent.PointerMove {
        return GestureEvent.PointerMove(
            position = position,
            pointerCount = pointerCount,
            pressure = pressure,
            pointerId = pointerId,
            timestamp = timestamp
        )
    }

    /**
     * PointerUp 이벤트 생성
     */
    private fun createPointerUp(
        position: Offset = Offset(100f, 100f),
        pointerId: Long = 1L,
        remainingPointerCount: Int = 0,
        timestamp: Long = System.currentTimeMillis()
    ): GestureEvent.PointerUp {
        return GestureEvent.PointerUp(
            position = position,
            pointerId = pointerId,
            remainingPointerCount = remainingPointerCount,
            timestamp = timestamp
        )
    }

    /**
     * MultiFingerMove 이벤트 생성
     */
    private fun createMultiFingerMove(
        zoomChange: Float = 1.0f,
        panChange: Offset = Offset.Zero,
        centroid: Offset = Offset(200f, 200f),
        pointerCount: Int = 2
    ): GestureEvent.MultiFingerMove {
        return GestureEvent.MultiFingerMove(
            zoomChange = zoomChange,
            panChange = panChange,
            centroid = centroid,
            pointerCount = pointerCount
        )
    }

    /**
     * Timeout 이벤트 생성
     */
    private fun createTimeout(
        timeoutType: TimeoutType = TimeoutType.LONG_PRESS,
        position: Offset = Offset(100f, 100f)
    ): GestureEvent.Timeout {
        return GestureEvent.Timeout(
            timeoutType = timeoutType,
            position = position
        )
    }

    /**
     * GestureManager를 특정 상태로 설정
     */
    private fun setManagerState(state: GestureState) {
        // 리플렉션을 사용하여 private 필드 접근
        val field = DefaultGestureManager::class.java.getDeclaredField("_currentState")
        field.isAccessible = true
        field.set(gestureManager, state)
    }

    // ==================== Idle State Tests ====================

    @Test
    fun `초기 상태는 Idle이다`() {
        // Then
        assertThat(gestureManager.currentState).isEqualTo(GestureState.Idle)
    }

    @Test
    fun `Idle + PointerDown(Touch, TextInput) = SingleTouch 전이`() {
        // Given
        val context = createContext(inputMode = InputMode.TextInput, pointerType = PointerType.Touch)
        val event = createPointerDown(pointerType = PointerType.Touch)

        // When
        val result = gestureManager.processEvent(event, context)

        // Then
        assertThat(result.newState).isInstanceOf(GestureState.SingleTouch::class.java)
        assertThat(result.actions).isEmpty()  // transitionOnly
    }

    @Test
    fun `Idle + PointerDown(Touch, HandwritingInput) = Handwriting 전이 및 HandwritingStart 액션`() {
        // Given
        val context = createContext(inputMode = InputMode.HandwritingInput, pointerType = PointerType.Touch)
        val event = createPointerDown(pointerType = PointerType.Touch, position = Offset(50f, 60f))

        // When
        val result = gestureManager.processEvent(event, context)

        // Then
        assertThat(result.newState).isInstanceOf(GestureState.Handwriting::class.java)
        assertThat(result.actions).hasSize(1)
        assertThat(result.actions[0]).isInstanceOf(GestureAction.HandwritingStart::class.java)
    }

    @Test
    fun `Idle + PointerDown(Stylus) = Handwriting 전이`() {
        // Given
        val context = createContext(pointerType = PointerType.Stylus)
        val event = createPointerDown(pointerType = PointerType.Stylus)

        // When
        val result = gestureManager.processEvent(event, context)

        // Then
        assertThat(result.newState).isInstanceOf(GestureState.Handwriting::class.java)
        assertThat(result.actions).hasSize(1)
        assertThat(result.actions[0]).isInstanceOf(GestureAction.HandwritingStart::class.java)
    }

    @Test
    fun `Idle + PointerDown(Stylus, penType=ERASER) = Erasing 전이`() {
        // Given
        val context = createContext(penType = PenType.ERASER, pointerType = PointerType.Stylus)
        val event = createPointerDown(pointerType = PointerType.Stylus)

        // When
        val result = gestureManager.processEvent(event, context)

        // Then
        assertThat(result.newState).isInstanceOf(GestureState.Erasing::class.java)
        assertThat(result.actions).hasSize(1)
        assertThat(result.actions[0]).isInstanceOf(GestureAction.EraseMove::class.java)
    }

    @Test
    fun `Idle + PointerDown(Eraser PointerType) = Erasing 전이`() {
        // Given
        val context = createContext(pointerType = PointerType.Eraser)
        val event = createPointerDown(pointerType = PointerType.Eraser)

        // When
        val result = gestureManager.processEvent(event, context)

        // Then
        assertThat(result.newState).isInstanceOf(GestureState.Erasing::class.java)
        assertThat(result.actions).hasSize(1)
        assertThat(result.actions[0]).isInstanceOf(GestureAction.EraseMove::class.java)
    }

    @Test
    fun `Idle + PointerDown(handleHit) = HandleDragging 전이 및 HandleDragStart 액션`() {
        // Given
        val context = createContext(handleHitResult = HandleType.START)
        val event = createPointerDown()

        // When
        val result = gestureManager.processEvent(event, context)

        // Then
        assertThat(result.newState).isInstanceOf(GestureState.HandleDragging::class.java)
        val handleState = result.newState as GestureState.HandleDragging
        assertThat(handleState.handleType).isEqualTo(HandleType.START)
        assertThat(result.actions).hasSize(1)
        assertThat(result.actions[0]).isInstanceOf(GestureAction.HandleDragStart::class.java)
    }

    @Test
    fun `Idle + PointerDown(handleHit END) = HandleDragging 전이`() {
        // Given
        val context = createContext(handleHitResult = HandleType.END)
        val event = createPointerDown()

        // When
        val result = gestureManager.processEvent(event, context)

        // Then
        assertThat(result.newState).isInstanceOf(GestureState.HandleDragging::class.java)
        val handleState = result.newState as GestureState.HandleDragging
        assertThat(handleState.handleType).isEqualTo(HandleType.END)
    }

    @Test
    fun `Idle + PointerMove = 상태 유지`() {
        // Given
        val context = createContext()
        val event = createPointerMove()

        // When
        val result = gestureManager.processEvent(event, context)

        // Then
        assertThat(result.newState).isEqualTo(GestureState.Idle)
        assertThat(result.actions).containsExactly(GestureAction.NoAction)
    }

    @Test
    fun `Idle + PointerUp = 상태 유지`() {
        // Given
        val context = createContext()
        val event = createPointerUp()

        // When
        val result = gestureManager.processEvent(event, context)

        // Then
        assertThat(result.newState).isEqualTo(GestureState.Idle)
        assertThat(result.actions).containsExactly(GestureAction.NoAction)
    }

    @Test
    fun `Idle + Timeout = 상태 유지`() {
        // Given
        val context = createContext()
        val event = createTimeout()

        // When
        val result = gestureManager.processEvent(event, context)

        // Then
        assertThat(result.newState).isEqualTo(GestureState.Idle)
        assertThat(result.actions).containsExactly(GestureAction.NoAction)
    }

    // ==================== SingleTouch State Tests ====================

    @Test
    fun `SingleTouch + PointerUp = Idle 전이 및 Tap 액션`() {
        // Given
        val singleTouchState = GestureState.SingleTouch(
            downPosition = Offset(100f, 100f),
            downTime = System.currentTimeMillis(),
            pointerType = PointerType.Touch,
            pointerId = 1L
        )
        setManagerState(singleTouchState)
        val context = createContext()
        val event = createPointerUp(position = Offset(102f, 103f))

        // When
        val result = gestureManager.processEvent(event, context)

        // Then
        assertThat(result.newState).isEqualTo(GestureState.Idle)
        assertThat(result.actions).hasSize(1)
        val tapAction = result.actions[0] as GestureAction.Tap
        assertThat(tapAction.position).isEqualTo(Offset(102f, 103f))
    }

    @Test
    fun `SingleTouch + Timeout(LONG_PRESS) = LongPressDetected 전이 및 LongPress 액션`() {
        // Given
        val position = Offset(100f, 100f)
        val singleTouchState = GestureState.SingleTouch(
            downPosition = position,
            downTime = System.currentTimeMillis(),
            pointerType = PointerType.Touch,
            pointerId = 1L
        )
        setManagerState(singleTouchState)
        val context = createContext()
        val event = createTimeout(position = position)

        // When
        val result = gestureManager.processEvent(event, context)

        // Then
        assertThat(result.newState).isInstanceOf(GestureState.LongPressDetected::class.java)
        val longPressState = result.newState as GestureState.LongPressDetected
        assertThat(longPressState.position).isEqualTo(position)
        assertThat(result.actions).hasSize(1)
        assertThat(result.actions[0]).isInstanceOf(GestureAction.LongPress::class.java)
    }

    @Test
    fun `SingleTouch + PointerMove(threshold 초과) = Dragging 전이 및 DragStart, Drag 액션`() {
        // Given
        val downPosition = Offset(100f, 100f)
        val singleTouchState = GestureState.SingleTouch(
            downPosition = downPosition,
            downTime = System.currentTimeMillis(),
            pointerType = PointerType.Touch,
            pointerId = 1L
        )
        setManagerState(singleTouchState)
        val context = createContext()
        // DRAG_THRESHOLD = 10f, 이동 거리 > 10
        val movePosition = Offset(115f, 115f)  // sqrt((15)^2 + (15)^2) = 21.2 > 10
        val event = createPointerMove(position = movePosition)

        // When
        val result = gestureManager.processEvent(event, context)

        // Then
        assertThat(result.newState).isInstanceOf(GestureState.Dragging::class.java)
        val draggingState = result.newState as GestureState.Dragging
        assertThat(draggingState.startPosition).isEqualTo(downPosition)
        assertThat(draggingState.currentPosition).isEqualTo(movePosition)
        assertThat(result.actions).hasSize(2)
        assertThat(result.actions[0]).isInstanceOf(GestureAction.DragStart::class.java)
        assertThat(result.actions[1]).isInstanceOf(GestureAction.Drag::class.java)
    }

    @Test
    fun `SingleTouch + PointerMove(threshold 미만) = 상태 유지`() {
        // Given
        val downPosition = Offset(100f, 100f)
        val singleTouchState = GestureState.SingleTouch(
            downPosition = downPosition,
            downTime = System.currentTimeMillis(),
            pointerType = PointerType.Touch,
            pointerId = 1L
        )
        setManagerState(singleTouchState)
        val context = createContext()
        // DRAG_THRESHOLD = 10f, 이동 거리 < 10
        val movePosition = Offset(105f, 105f)  // sqrt((5)^2 + (5)^2) = 7.07 < 10
        val event = createPointerMove(position = movePosition)

        // When
        val result = gestureManager.processEvent(event, context)

        // Then
        assertThat(result.newState).isEqualTo(singleTouchState)
        assertThat(result.actions).containsExactly(GestureAction.NoAction)
    }

    @Test
    fun `SingleTouch + PointerDown = 상태 유지`() {
        // Given
        val singleTouchState = GestureState.SingleTouch(
            downPosition = Offset(100f, 100f),
            downTime = System.currentTimeMillis(),
            pointerType = PointerType.Touch,
            pointerId = 1L
        )
        setManagerState(singleTouchState)
        val context = createContext()
        val event = createPointerDown()

        // When
        val result = gestureManager.processEvent(event, context)

        // Then
        assertThat(result.newState).isEqualTo(singleTouchState)
    }

    // ==================== LongPressDetected State Tests ====================

    @Test
    fun `LongPressDetected + PointerMove = Dragging 전이 및 Drag 액션`() {
        // Given
        val position = Offset(100f, 100f)
        val longPressState = GestureState.LongPressDetected(position = position)
        setManagerState(longPressState)
        val context = createContext()
        val movePosition = Offset(150f, 150f)
        val event = createPointerMove(position = movePosition)

        // When
        val result = gestureManager.processEvent(event, context)

        // Then
        assertThat(result.newState).isInstanceOf(GestureState.Dragging::class.java)
        val draggingState = result.newState as GestureState.Dragging
        assertThat(draggingState.startPosition).isEqualTo(position)
        assertThat(draggingState.currentPosition).isEqualTo(movePosition)
        assertThat(result.actions).hasSize(1)
        assertThat(result.actions[0]).isInstanceOf(GestureAction.Drag::class.java)
    }

    @Test
    fun `LongPressDetected + PointerUp = Idle 전이 및 DragEnd 액션`() {
        // Given
        val longPressState = GestureState.LongPressDetected(position = Offset(100f, 100f))
        setManagerState(longPressState)
        val context = createContext()
        val event = createPointerUp()

        // When
        val result = gestureManager.processEvent(event, context)

        // Then
        assertThat(result.newState).isEqualTo(GestureState.Idle)
        assertThat(result.actions).containsExactly(GestureAction.DragEnd)
    }

    @Test
    fun `LongPressDetected + Timeout = 상태 유지`() {
        // Given
        val longPressState = GestureState.LongPressDetected(position = Offset(100f, 100f))
        setManagerState(longPressState)
        val context = createContext()
        val event = createTimeout()

        // When
        val result = gestureManager.processEvent(event, context)

        // Then
        assertThat(result.newState).isEqualTo(longPressState)
        assertThat(result.actions).containsExactly(GestureAction.NoAction)
    }

    // ==================== Dragging State Tests ====================

    @Test
    fun `Dragging + PointerMove = Dragging 유지 및 Drag 액션`() {
        // Given
        val draggingState = GestureState.Dragging(
            startPosition = Offset(100f, 100f),
            currentPosition = Offset(150f, 150f)
        )
        setManagerState(draggingState)
        val context = createContext()
        val newPosition = Offset(200f, 200f)
        val event = createPointerMove(position = newPosition)

        // When
        val result = gestureManager.processEvent(event, context)

        // Then
        assertThat(result.newState).isInstanceOf(GestureState.Dragging::class.java)
        val newDraggingState = result.newState as GestureState.Dragging
        assertThat(newDraggingState.startPosition).isEqualTo(Offset(100f, 100f))
        assertThat(newDraggingState.currentPosition).isEqualTo(newPosition)
        assertThat(result.actions).hasSize(1)
        val dragAction = result.actions[0] as GestureAction.Drag
        assertThat(dragAction.position).isEqualTo(newPosition)
    }

    @Test
    fun `Dragging + PointerUp = Idle 전이 및 DragEnd 액션`() {
        // Given
        val draggingState = GestureState.Dragging(
            startPosition = Offset(100f, 100f),
            currentPosition = Offset(150f, 150f)
        )
        setManagerState(draggingState)
        val context = createContext()
        val event = createPointerUp()

        // When
        val result = gestureManager.processEvent(event, context)

        // Then
        assertThat(result.newState).isEqualTo(GestureState.Idle)
        assertThat(result.actions).containsExactly(GestureAction.DragEnd)
    }

    @Test
    fun `Dragging + Timeout = 상태 유지`() {
        // Given
        val draggingState = GestureState.Dragging(
            startPosition = Offset(100f, 100f),
            currentPosition = Offset(150f, 150f)
        )
        setManagerState(draggingState)
        val context = createContext()
        val event = createTimeout()

        // When
        val result = gestureManager.processEvent(event, context)

        // Then
        assertThat(result.newState).isEqualTo(draggingState)
        assertThat(result.actions).containsExactly(GestureAction.NoAction)
    }

    // ==================== Handwriting State Tests ====================

    @Test
    fun `Handwriting + PointerMove = Handwriting 유지 및 HandwritingMove 액션`() {
        // Given
        val handwritingState = GestureState.Handwriting(
            startPosition = Offset(100f, 100f),
            lastPosition = Offset(150f, 150f),
            pointerType = PointerType.Stylus
        )
        setManagerState(handwritingState)
        val context = createContext()
        val newPosition = Offset(200f, 200f)
        val event = createPointerMove(position = newPosition, pressure = 0.7f)

        // When
        val result = gestureManager.processEvent(event, context)

        // Then
        assertThat(result.newState).isInstanceOf(GestureState.Handwriting::class.java)
        val newState = result.newState as GestureState.Handwriting
        assertThat(newState.lastPosition).isEqualTo(newPosition)
        assertThat(result.actions).hasSize(1)
        assertThat(result.actions[0]).isInstanceOf(GestureAction.HandwritingMove::class.java)
    }

    @Test
    fun `Handwriting + PointerUp = Idle 전이 및 HandwritingEnd 액션`() {
        // Given
        val handwritingState = GestureState.Handwriting(
            startPosition = Offset(100f, 100f),
            lastPosition = Offset(150f, 150f),
            pointerType = PointerType.Stylus
        )
        setManagerState(handwritingState)
        val context = createContext()
        val event = createPointerUp()

        // When
        val result = gestureManager.processEvent(event, context)

        // Then
        assertThat(result.newState).isEqualTo(GestureState.Idle)
        assertThat(result.actions).containsExactly(GestureAction.HandwritingEnd)
    }

    @Test
    fun `Handwriting + Timeout = 상태 유지`() {
        // Given
        val handwritingState = GestureState.Handwriting(
            startPosition = Offset(100f, 100f),
            lastPosition = Offset(150f, 150f),
            pointerType = PointerType.Stylus
        )
        setManagerState(handwritingState)
        val context = createContext()
        val event = createTimeout()

        // When
        val result = gestureManager.processEvent(event, context)

        // Then
        assertThat(result.newState).isEqualTo(handwritingState)
        assertThat(result.actions).containsExactly(GestureAction.NoAction)
    }

    // ==================== Erasing State Tests ====================

    @Test
    fun `Erasing + PointerMove = Erasing 유지 및 EraseMove 액션`() {
        // Given
        val erasingState = GestureState.Erasing(lastPosition = Offset(100f, 100f))
        setManagerState(erasingState)
        val context = createContext()
        val newPosition = Offset(150f, 150f)
        val event = createPointerMove(position = newPosition)

        // When
        val result = gestureManager.processEvent(event, context)

        // Then
        assertThat(result.newState).isInstanceOf(GestureState.Erasing::class.java)
        val newState = result.newState as GestureState.Erasing
        assertThat(newState.lastPosition).isEqualTo(newPosition)
        assertThat(result.actions).hasSize(1)
        val eraseAction = result.actions[0] as GestureAction.EraseMove
        assertThat(eraseAction.position).isEqualTo(newPosition)
    }

    @Test
    fun `Erasing + PointerUp = Idle 전이 및 EraseEnd 액션`() {
        // Given
        val erasingState = GestureState.Erasing(lastPosition = Offset(100f, 100f))
        setManagerState(erasingState)
        val context = createContext()
        val event = createPointerUp()

        // When
        val result = gestureManager.processEvent(event, context)

        // Then
        assertThat(result.newState).isEqualTo(GestureState.Idle)
        assertThat(result.actions).containsExactly(GestureAction.EraseEnd)
    }

    @Test
    fun `Erasing + Timeout = 상태 유지`() {
        // Given
        val erasingState = GestureState.Erasing(lastPosition = Offset(100f, 100f))
        setManagerState(erasingState)
        val context = createContext()
        val event = createTimeout()

        // When
        val result = gestureManager.processEvent(event, context)

        // Then
        assertThat(result.newState).isEqualTo(erasingState)
        assertThat(result.actions).containsExactly(GestureAction.NoAction)
    }

    // ==================== HandleDragging State Tests ====================

    @Test
    fun `HandleDragging + PointerMove = HandleDragging 유지 및 HandleDrag 액션`() {
        // Given
        val handleState = GestureState.HandleDragging(
            handleType = HandleType.START,
            startPosition = Offset(100f, 100f),
            currentPosition = Offset(150f, 150f)
        )
        setManagerState(handleState)
        val context = createContext()
        val newPosition = Offset(200f, 200f)
        val event = createPointerMove(position = newPosition)

        // When
        val result = gestureManager.processEvent(event, context)

        // Then
        assertThat(result.newState).isInstanceOf(GestureState.HandleDragging::class.java)
        val newState = result.newState as GestureState.HandleDragging
        assertThat(newState.handleType).isEqualTo(HandleType.START)
        assertThat(newState.currentPosition).isEqualTo(newPosition)
        assertThat(result.actions).hasSize(1)
        val handleDragAction = result.actions[0] as GestureAction.HandleDrag
        assertThat(handleDragAction.handleType).isEqualTo(HandleType.START)
        assertThat(handleDragAction.position).isEqualTo(newPosition)
    }

    @Test
    fun `HandleDragging(END) + PointerMove = HandleDrag(END) 액션`() {
        // Given
        val handleState = GestureState.HandleDragging(
            handleType = HandleType.END,
            startPosition = Offset(100f, 100f),
            currentPosition = Offset(150f, 150f)
        )
        setManagerState(handleState)
        val context = createContext()
        val newPosition = Offset(200f, 200f)
        val event = createPointerMove(position = newPosition)

        // When
        val result = gestureManager.processEvent(event, context)

        // Then
        assertThat(result.newState).isInstanceOf(GestureState.HandleDragging::class.java)
        val handleDragAction = result.actions[0] as GestureAction.HandleDrag
        assertThat(handleDragAction.handleType).isEqualTo(HandleType.END)
    }

    @Test
    fun `HandleDragging + PointerUp = Idle 전이 및 HandleDragEnd 액션`() {
        // Given
        val handleState = GestureState.HandleDragging(
            handleType = HandleType.START,
            startPosition = Offset(100f, 100f),
            currentPosition = Offset(150f, 150f)
        )
        setManagerState(handleState)
        val context = createContext()
        val event = createPointerUp()

        // When
        val result = gestureManager.processEvent(event, context)

        // Then
        assertThat(result.newState).isEqualTo(GestureState.Idle)
        assertThat(result.actions).hasSize(1)
        val handleDragEndAction = result.actions[0] as GestureAction.HandleDragEnd
        assertThat(handleDragEndAction.handleType).isEqualTo(HandleType.START)
    }

    @Test
    fun `HandleDragging(END) + PointerUp = HandleDragEnd(END) 액션`() {
        // Given
        val handleState = GestureState.HandleDragging(
            handleType = HandleType.END,
            startPosition = Offset(100f, 100f),
            currentPosition = Offset(150f, 150f)
        )
        setManagerState(handleState)
        val context = createContext()
        val event = createPointerUp()

        // When
        val result = gestureManager.processEvent(event, context)

        // Then
        val handleDragEndAction = result.actions[0] as GestureAction.HandleDragEnd
        assertThat(handleDragEndAction.handleType).isEqualTo(HandleType.END)
    }

    // ==================== ZoomPan State Tests ====================

    @Test
    fun `ZoomPan + MultiFingerMove = ZoomPan 유지 및 Zoom, Pan 액션`() {
        // Given
        val zoomPanState = GestureState.ZoomPan(
            initialCentroid = Offset(200f, 200f),
            previousCentroid = Offset(210f, 210f)
        )
        setManagerState(zoomPanState)
        val context = createContext()
        val event = createMultiFingerMove(
            zoomChange = 1.2f,
            panChange = Offset(10f, 15f),
            centroid = Offset(220f, 225f)
        )

        // When
        val result = gestureManager.processEvent(event, context)

        // Then
        assertThat(result.newState).isInstanceOf(GestureState.ZoomPan::class.java)
        val newState = result.newState as GestureState.ZoomPan
        assertThat(newState.previousCentroid).isEqualTo(Offset(220f, 225f))

        // Zoom과 Pan 액션 모두 있어야 함
        val zoomActions = result.actions.filterIsInstance<GestureAction.Zoom>()
        val panActions = result.actions.filterIsInstance<GestureAction.Pan>()
        assertThat(zoomActions).isNotEmpty()
        assertThat(panActions).isNotEmpty()
    }

    @Test
    fun `ZoomPan + MultiFingerMove(zoomOnly) = Zoom 액션만`() {
        // Given
        val zoomPanState = GestureState.ZoomPan(
            initialCentroid = Offset(200f, 200f),
            previousCentroid = Offset(210f, 210f)
        )
        setManagerState(zoomPanState)
        val context = createContext()
        val event = createMultiFingerMove(
            zoomChange = 1.5f,
            panChange = Offset.Zero,  // pan 없음
            centroid = Offset(220f, 220f)
        )

        // When
        val result = gestureManager.processEvent(event, context)

        // Then
        val zoomActions = result.actions.filterIsInstance<GestureAction.Zoom>()
        val panActions = result.actions.filterIsInstance<GestureAction.Pan>()
        assertThat(zoomActions).hasSize(1)
        assertThat(panActions).isEmpty()
    }

    @Test
    fun `ZoomPan + MultiFingerMove(panOnly) = Pan 액션만`() {
        // Given
        val zoomPanState = GestureState.ZoomPan(
            initialCentroid = Offset(200f, 200f),
            previousCentroid = Offset(210f, 210f)
        )
        setManagerState(zoomPanState)
        val context = createContext()
        val event = createMultiFingerMove(
            zoomChange = 1.0f,  // zoom 없음
            panChange = Offset(20f, 30f),
            centroid = Offset(230f, 240f)
        )

        // When
        val result = gestureManager.processEvent(event, context)

        // Then
        val zoomActions = result.actions.filterIsInstance<GestureAction.Zoom>()
        val panActions = result.actions.filterIsInstance<GestureAction.Pan>()
        assertThat(zoomActions).isEmpty()
        assertThat(panActions).hasSize(1)
    }

    @Test
    fun `ZoomPan + PointerUp(remainingCount less than 2) = Idle 전이`() {
        // Given
        val zoomPanState = GestureState.ZoomPan(
            initialCentroid = Offset(200f, 200f),
            previousCentroid = Offset(210f, 210f)
        )
        setManagerState(zoomPanState)
        val context = createContext()
        val event = createPointerUp(remainingPointerCount = 1)  // 2개 미만

        // When
        val result = gestureManager.processEvent(event, context)

        // Then
        assertThat(result.newState).isEqualTo(GestureState.Idle)
    }

    @Test
    fun `ZoomPan + PointerUp(remainingCount 2 or more) = ZoomPan 유지`() {
        // Given
        val zoomPanState = GestureState.ZoomPan(
            initialCentroid = Offset(200f, 200f),
            previousCentroid = Offset(210f, 210f)
        )
        setManagerState(zoomPanState)
        val context = createContext()
        val event = createPointerUp(remainingPointerCount = 2)  // 2개 이상

        // When
        val result = gestureManager.processEvent(event, context)

        // Then
        assertThat(result.newState).isEqualTo(zoomPanState)
    }

    // ==================== 2-finger Priority Tests ====================

    @Test
    fun `Idle + MultiFingerMove = ZoomPan 전이`() {
        // Given
        val context = createContext()
        val event = createMultiFingerMove(pointerCount = 2)

        // When
        val result = gestureManager.processEvent(event, context)

        // Then
        assertThat(result.newState).isInstanceOf(GestureState.ZoomPan::class.java)
    }

    @Test
    fun `SingleTouch + MultiFingerMove = ZoomPan 전이`() {
        // Given
        val singleTouchState = GestureState.SingleTouch(
            downPosition = Offset(100f, 100f),
            downTime = System.currentTimeMillis(),
            pointerType = PointerType.Touch,
            pointerId = 1L
        )
        setManagerState(singleTouchState)
        val context = createContext()
        val event = createMultiFingerMove()

        // When
        val result = gestureManager.processEvent(event, context)

        // Then
        assertThat(result.newState).isInstanceOf(GestureState.ZoomPan::class.java)
        // SingleTouch는 종료 액션 없음
        assertThat(result.actions.filterIsInstance<GestureAction.DragEnd>()).isEmpty()
    }

    @Test
    fun `LongPressDetected + MultiFingerMove = ZoomPan 전이 및 DragEnd 액션`() {
        // Given
        val longPressState = GestureState.LongPressDetected(position = Offset(100f, 100f))
        setManagerState(longPressState)
        val context = createContext()
        val event = createMultiFingerMove()

        // When
        val result = gestureManager.processEvent(event, context)

        // Then
        assertThat(result.newState).isInstanceOf(GestureState.ZoomPan::class.java)
        assertThat(result.actions.filterIsInstance<GestureAction.DragEnd>()).hasSize(1)
    }

    @Test
    fun `Dragging + MultiFingerMove = ZoomPan 전이 및 DragEnd 액션`() {
        // Given
        val draggingState = GestureState.Dragging(
            startPosition = Offset(100f, 100f),
            currentPosition = Offset(150f, 150f)
        )
        setManagerState(draggingState)
        val context = createContext()
        val event = createMultiFingerMove()

        // When
        val result = gestureManager.processEvent(event, context)

        // Then
        assertThat(result.newState).isInstanceOf(GestureState.ZoomPan::class.java)
        assertThat(result.actions.filterIsInstance<GestureAction.DragEnd>()).hasSize(1)
    }

    @Test
    fun `Handwriting + MultiFingerMove = ZoomPan 전이 및 HandwritingEnd 액션`() {
        // Given
        val handwritingState = GestureState.Handwriting(
            startPosition = Offset(100f, 100f),
            lastPosition = Offset(150f, 150f),
            pointerType = PointerType.Stylus
        )
        setManagerState(handwritingState)
        val context = createContext()
        val event = createMultiFingerMove()

        // When
        val result = gestureManager.processEvent(event, context)

        // Then
        assertThat(result.newState).isInstanceOf(GestureState.ZoomPan::class.java)
        assertThat(result.actions.filterIsInstance<GestureAction.HandwritingEnd>()).hasSize(1)
    }

    @Test
    fun `Erasing + MultiFingerMove = ZoomPan 전이 및 EraseEnd 액션`() {
        // Given
        val erasingState = GestureState.Erasing(lastPosition = Offset(100f, 100f))
        setManagerState(erasingState)
        val context = createContext()
        val event = createMultiFingerMove()

        // When
        val result = gestureManager.processEvent(event, context)

        // Then
        assertThat(result.newState).isInstanceOf(GestureState.ZoomPan::class.java)
        assertThat(result.actions.filterIsInstance<GestureAction.EraseEnd>()).hasSize(1)
    }

    @Test
    fun `HandleDragging + MultiFingerMove = ZoomPan 전이 및 HandleDragEnd 액션`() {
        // Given
        val handleState = GestureState.HandleDragging(
            handleType = HandleType.START,
            startPosition = Offset(100f, 100f),
            currentPosition = Offset(150f, 150f)
        )
        setManagerState(handleState)
        val context = createContext()
        val event = createMultiFingerMove()

        // When
        val result = gestureManager.processEvent(event, context)

        // Then
        assertThat(result.newState).isInstanceOf(GestureState.ZoomPan::class.java)
        val handleDragEndActions = result.actions.filterIsInstance<GestureAction.HandleDragEnd>()
        assertThat(handleDragEndActions).hasSize(1)
        assertThat(handleDragEndActions[0].handleType).isEqualTo(HandleType.START)
    }

    @Test
    fun `ZoomPan + MultiFingerMove = ZoomPan 유지 (전이 액션 없음)`() {
        // Given
        val zoomPanState = GestureState.ZoomPan(
            initialCentroid = Offset(200f, 200f),
            previousCentroid = Offset(210f, 210f)
        )
        setManagerState(zoomPanState)
        val context = createContext()
        val event = createMultiFingerMove(
            zoomChange = 1.1f,
            panChange = Offset(5f, 5f)
        )

        // When
        val result = gestureManager.processEvent(event, context)

        // Then
        assertThat(result.newState).isInstanceOf(GestureState.ZoomPan::class.java)
        // 종료 액션이 없어야 함
        assertThat(result.actions.filterIsInstance<GestureAction.DragEnd>()).isEmpty()
        assertThat(result.actions.filterIsInstance<GestureAction.HandwritingEnd>()).isEmpty()
        assertThat(result.actions.filterIsInstance<GestureAction.EraseEnd>()).isEmpty()
    }

    // ==================== 2-finger via PointerMove (pointerCount >= 2) ====================

    @Test
    fun `Idle + PointerMove(pointerCount 2) = ZoomPan 전이`() {
        // Given
        val context = createContext()
        val event = createPointerMove(pointerCount = 2)

        // When
        val result = gestureManager.processEvent(event, context)

        // Then
        assertThat(result.newState).isInstanceOf(GestureState.ZoomPan::class.java)
    }

    @Test
    fun `Handwriting + PointerMove(pointerCount 2) = ZoomPan 전이 및 HandwritingEnd 액션`() {
        // Given
        val handwritingState = GestureState.Handwriting(
            startPosition = Offset(100f, 100f),
            lastPosition = Offset(150f, 150f),
            pointerType = PointerType.Stylus
        )
        setManagerState(handwritingState)
        val context = createContext()
        val event = createPointerMove(pointerCount = 2)

        // When
        val result = gestureManager.processEvent(event, context)

        // Then
        assertThat(result.newState).isInstanceOf(GestureState.ZoomPan::class.java)
        assertThat(result.actions.filterIsInstance<GestureAction.HandwritingEnd>()).hasSize(1)
    }

    // ==================== Context-based Tests ====================

    @Test
    fun `TextInput 모드에서 Touch는 SingleTouch로 전이`() {
        // Given
        val context = createContext(inputMode = InputMode.TextInput)
        val event = createPointerDown(pointerType = PointerType.Touch)

        // When
        val result = gestureManager.processEvent(event, context)

        // Then
        assertThat(result.newState).isInstanceOf(GestureState.SingleTouch::class.java)
    }

    @Test
    fun `HandwritingInput 모드에서 Touch는 Handwriting으로 전이`() {
        // Given
        val context = createContext(inputMode = InputMode.HandwritingInput)
        val event = createPointerDown(pointerType = PointerType.Touch)

        // When
        val result = gestureManager.processEvent(event, context)

        // Then
        assertThat(result.newState).isInstanceOf(GestureState.Handwriting::class.java)
    }

    @Test
    fun `ShapeDrawing 모드에서 Touch는 ShapeDrawing 상태로 전이`() {
        // Given
        val context = createContext(inputMode = InputMode.ShapeDrawing)
        val position = Offset(100f, 100f)
        val event = createPointerDown(pointerType = PointerType.Touch, position = position)

        // When
        val result = gestureManager.processEvent(event, context)

        // Then
        assertThat(result.newState).isInstanceOf(GestureState.ShapeDrawing::class.java)
        val shapeState = result.newState as GestureState.ShapeDrawing
        assertThat(shapeState.startPosition).isEqualTo(position)
        assertThat(shapeState.lastPosition).isEqualTo(position)
        assertThat(result.actions).hasSize(1)
        assertThat(result.actions[0]).isInstanceOf(GestureAction.ShapeDrawStart::class.java)
        val shapeDrawStart = result.actions[0] as GestureAction.ShapeDrawStart
        assertThat(shapeDrawStart.position).isEqualTo(position)
    }

    @Test
    fun `PenType ERASER + Stylus = Erasing 전이`() {
        // Given
        val context = createContext(penType = PenType.ERASER, pointerType = PointerType.Stylus)
        val event = createPointerDown(pointerType = PointerType.Stylus)

        // When
        val result = gestureManager.processEvent(event, context)

        // Then
        assertThat(result.newState).isInstanceOf(GestureState.Erasing::class.java)
    }

    @Test
    fun `PenType HIGHLIGHTER + Stylus = Handwriting 전이`() {
        // Given
        val context = createContext(penType = PenType.HIGHLIGHTER, pointerType = PointerType.Stylus)
        val event = createPointerDown(pointerType = PointerType.Stylus)

        // When
        val result = gestureManager.processEvent(event, context)

        // Then
        assertThat(result.newState).isInstanceOf(GestureState.Handwriting::class.java)
    }

    @Test
    fun `PenType PRESSURE_PEN + Stylus = Handwriting 전이`() {
        // Given
        val context = createContext(penType = PenType.PRESSURE_PEN, pointerType = PointerType.Stylus)
        val event = createPointerDown(pointerType = PointerType.Stylus)

        // When
        val result = gestureManager.processEvent(event, context)

        // Then
        assertThat(result.newState).isInstanceOf(GestureState.Handwriting::class.java)
    }

    @Test
    fun `HandleHit이 있으면 InputMode와 관계없이 HandleDragging으로 전이`() {
        // Given - HandwritingInput 모드이지만 handleHitResult가 있음
        val context = createContext(
            inputMode = InputMode.HandwritingInput,
            handleHitResult = HandleType.END
        )
        val event = createPointerDown(pointerType = PointerType.Touch)

        // When
        val result = gestureManager.processEvent(event, context)

        // Then
        assertThat(result.newState).isInstanceOf(GestureState.HandleDragging::class.java)
    }

    @Test
    fun `Mouse PointerType + TextInput = SingleTouch 전이`() {
        // Given
        val context = createContext(inputMode = InputMode.TextInput, pointerType = PointerType.Mouse)
        val event = createPointerDown(pointerType = PointerType.Mouse)

        // When
        val result = gestureManager.processEvent(event, context)

        // Then
        assertThat(result.newState).isInstanceOf(GestureState.SingleTouch::class.java)
    }

    @Test
    fun `Mouse PointerType + HandwritingInput = Handwriting 전이`() {
        // Given
        val context = createContext(inputMode = InputMode.HandwritingInput, pointerType = PointerType.Mouse)
        val event = createPointerDown(pointerType = PointerType.Mouse)

        // When
        val result = gestureManager.processEvent(event, context)

        // Then
        assertThat(result.newState).isInstanceOf(GestureState.Handwriting::class.java)
    }

    // ==================== reset() Tests ====================

    @Test
    fun `reset()은 어떤 상태에서든 Idle로 전이`() {
        // Given - 다양한 상태 설정
        val states = listOf(
            GestureState.Idle,
            GestureState.SingleTouch(Offset.Zero, 0L, PointerType.Touch, 0L),
            GestureState.ZoomPan(Offset.Zero, Offset.Zero),
            GestureState.LongPressDetected(Offset.Zero),
            GestureState.Dragging(Offset.Zero, Offset.Zero),
            GestureState.Handwriting(Offset.Zero, Offset.Zero, PointerType.Stylus),
            GestureState.Erasing(Offset.Zero),
            GestureState.HandleDragging(HandleType.START, Offset.Zero, Offset.Zero),
            GestureState.ShapeDrawing(Offset.Zero, Offset.Zero, PointerType.Touch)
        )

        states.forEach { state ->
            // Given
            setManagerState(state)

            // When
            gestureManager.reset()

            // Then
            assertThat(gestureManager.currentState).isEqualTo(GestureState.Idle)
        }
    }

    @Test
    fun `reset() 후 정상적으로 이벤트 처리 가능`() {
        // Given
        val handwritingState = GestureState.Handwriting(
            startPosition = Offset(100f, 100f),
            lastPosition = Offset(150f, 150f),
            pointerType = PointerType.Stylus
        )
        setManagerState(handwritingState)
        gestureManager.reset()

        // When
        val context = createContext()
        val event = createPointerDown()
        val result = gestureManager.processEvent(event, context)

        // Then
        assertThat(result.newState).isInstanceOf(GestureState.SingleTouch::class.java)
    }

    // ==================== Handwriting Action Data Tests ====================

    @Test
    fun `HandwritingStart 액션의 position과 pressure가 이벤트 값과 일치`() {
        // Given
        val context = createContext(inputMode = InputMode.HandwritingInput)
        val position = Offset(100f, 200f)
        val event = createPointerDown(
            position = position,
            pointerType = PointerType.Touch,
            pressure = 0.8f
        )

        // When
        val result = gestureManager.processEvent(event, context)

        // Then
        assertThat(result.actions).hasSize(1)
        val handwritingStart = result.actions[0] as GestureAction.HandwritingStart

        // GestureManager는 순수 상태 머신으로 좌표 변환 없이 원본 position/pressure를 전달
        assertThat(handwritingStart.position).isEqualTo(position)
        assertThat(handwritingStart.pressure).isEqualTo(0.8f)
    }

    @Test
    fun `HandwritingMove 액션의 position과 pressure가 이벤트 값과 일치`() {
        // Given
        val handwritingState = GestureState.Handwriting(
            startPosition = Offset(100f, 100f),
            lastPosition = Offset(150f, 150f),
            pointerType = PointerType.Stylus
        )
        setManagerState(handwritingState)
        val context = createContext()
        val movePosition = Offset(200f, 250f)
        val event = createPointerMove(position = movePosition, pressure = 0.6f)

        // When
        val result = gestureManager.processEvent(event, context)

        // Then
        val handwritingMove = result.actions[0] as GestureAction.HandwritingMove

        // GestureManager는 순수 상태 머신으로 좌표 변환 없이 원본 position/pressure를 전달
        assertThat(handwritingMove.position).isEqualTo(movePosition)
        assertThat(handwritingMove.pressure).isEqualTo(0.6f)
    }

    // ==================== GestureResult Helper Tests ====================

    @Test
    fun `noChange()는 NoAction을 반환`() {
        // Given
        val context = createContext()
        val event = createPointerMove()  // Idle에서 PointerMove는 상태 유지

        // When
        val result = gestureManager.processEvent(event, context)

        // Then
        assertThat(result.newState).isEqualTo(GestureState.Idle)
        assertThat(result.actions).containsExactly(GestureAction.NoAction)
    }

    @Test
    fun `transitionOnly()는 빈 액션 리스트 반환`() {
        // Given
        val context = createContext()
        val event = createPointerDown()

        // When
        val result = gestureManager.processEvent(event, context)

        // Then
        assertThat(result.newState).isInstanceOf(GestureState.SingleTouch::class.java)
        assertThat(result.actions).isEmpty()  // transitionOnly
    }

    // ==================== Edge Case Tests ====================

    @Test
    fun `drag threshold 정확히 10px에서는 드래그로 전이하지 않음`() {
        // Given
        val downPosition = Offset(100f, 100f)
        val singleTouchState = GestureState.SingleTouch(
            downPosition = downPosition,
            downTime = System.currentTimeMillis(),
            pointerType = PointerType.Touch,
            pointerId = 1L
        )
        setManagerState(singleTouchState)
        val context = createContext()
        // 정확히 10px 이동 (threshold는 > 10, 즉 10 초과)
        val movePosition = Offset(110f, 100f)  // 10px 이동
        val event = createPointerMove(position = movePosition)

        // When
        val result = gestureManager.processEvent(event, context)

        // Then
        assertThat(result.newState).isEqualTo(singleTouchState)
    }

    @Test
    fun `drag threshold 10px 살짝 초과하면 드래그로 전이`() {
        // Given
        val downPosition = Offset(100f, 100f)
        val singleTouchState = GestureState.SingleTouch(
            downPosition = downPosition,
            downTime = System.currentTimeMillis(),
            pointerType = PointerType.Touch,
            pointerId = 1L
        )
        setManagerState(singleTouchState)
        val context = createContext()
        // 10px 살짝 초과
        val movePosition = Offset(111f, 100f)  // 11px 이동
        val event = createPointerMove(position = movePosition)

        // When
        val result = gestureManager.processEvent(event, context)

        // Then
        assertThat(result.newState).isInstanceOf(GestureState.Dragging::class.java)
    }

    @Test
    fun `ZoomPan에서 zoom과 pan이 모두 없으면 빈 액션 리스트 반환`() {
        // Given
        val zoomPanState = GestureState.ZoomPan(
            initialCentroid = Offset(200f, 200f),
            previousCentroid = Offset(210f, 210f)
        )
        setManagerState(zoomPanState)
        val context = createContext()
        val event = createMultiFingerMove(
            zoomChange = 1.0f,  // no zoom
            panChange = Offset.Zero,  // no pan
            centroid = Offset(210f, 210f)
        )

        // When
        val result = gestureManager.processEvent(event, context)

        // Then
        assertThat(result.newState).isInstanceOf(GestureState.ZoomPan::class.java)
        // 2-finger 우선순위 로직(handleTransitionToZoomPan)을 통해 처리되므로
        // ZoomPan 상태에서 endActions = [], zoomPanActions = []이면 빈 리스트 반환
        assertThat(result.actions).isEmpty()
    }

    // ==================== Comprehensive State Coverage Test ====================

    @Test
    fun `모든 상태에서 processEvent 호출 시 예외 발생하지 않음`() {
        // Given
        val allStates = listOf(
            GestureState.Idle,
            GestureState.SingleTouch(Offset(100f, 100f), System.currentTimeMillis(), PointerType.Touch, 1L),
            GestureState.ZoomPan(Offset(200f, 200f), Offset(210f, 210f)),
            GestureState.LongPressDetected(Offset(100f, 100f)),
            GestureState.Dragging(Offset(100f, 100f), Offset(150f, 150f)),
            GestureState.Handwriting(Offset(100f, 100f), Offset(150f, 150f), PointerType.Stylus),
            GestureState.Erasing(Offset(100f, 100f)),
            GestureState.HandleDragging(HandleType.START, Offset(100f, 100f), Offset(150f, 150f)),
            GestureState.ShapeDrawing(Offset(100f, 100f), Offset(150f, 150f), PointerType.Touch)
        )

        val allEvents = listOf(
            createPointerDown(),
            createPointerMove(),
            createPointerUp(),
            createMultiFingerMove(),
            createTimeout()
        )

        val context = createContext()

        // When & Then - 모든 조합에서 예외 없이 실행
        allStates.forEach { state ->
            allEvents.forEach { event ->
                setManagerState(state)
                val result = gestureManager.processEvent(event, context)
                assertThat(result).isNotNull()
                assertThat(result.newState).isNotNull()
                assertThat(result.actions).isNotNull()
            }
        }
    }
}
