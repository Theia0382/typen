package com.starpiece.docunote.presentation.input.gesture

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.PointerType
import com.google.common.truth.Truth.assertThat
import com.starpiece.docunote.BaseTest
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/**
 * 제스처 모델 단위 테스트
 *
 * 테스트 범위:
 * - GestureState: 9개 상태 (Idle, SingleTouch, ZoomPan, LongPressDetected, Dragging, Handwriting, Erasing, HandleDragging, ShapeDrawing)
 * - GestureEvent: 5개 이벤트 (PointerDown, PointerMove, PointerUp, MultiFingerMove, Timeout)
 * - GestureAction: 20개 액션 (Text, ZoomPan, Handwriting, Eraser, Handle, Shape, Utility)
 * - HandleType: 2개 enum (START, END)
 * - TimeoutType: 1개 enum (LONG_PRESS)
 *
 * 테스트 전략:
 * 1. sealed interface exhaustive when 테스트: 모든 케이스 처리 강제 검증
 * 2. data object 싱글톤 테스트: 동일 인스턴스 반환 검증 (isSameInstanceAs)
 * 3. data class equals/hashCode 테스트: 동일 값이면 equals true, hashCode 일치
 * 4. 인스턴스 생성 및 속성 접근 테스트: 모든 필드 정상 접근 검증
 */
@RunWith(RobolectricTestRunner::class)
class GestureModelTest : BaseTest() {

    // ==================== GestureState Tests ====================

    @Test
    fun `Idle 상태는 data object로 싱글톤이다`() {
        // When
        val idle1 = GestureState.Idle
        val idle2 = GestureState.Idle

        // Then
        assertThat(idle1).isSameInstanceAs(idle2)
    }

    @Test
    fun `SingleTouch 상태는 모든 필드를 포함한다`() {
        // Given
        val downPosition = Offset(100f, 200f)
        val downTime = 1234567890L
        val pointerType = PointerType.Touch
        val pointerId = 0L

        // When
        val state = GestureState.SingleTouch(
            downPosition = downPosition,
            downTime = downTime,
            pointerType = pointerType,
            pointerId = pointerId
        )

        // Then
        assertThat(state.downPosition).isEqualTo(downPosition)
        assertThat(state.downTime).isEqualTo(downTime)
        assertThat(state.pointerType).isEqualTo(pointerType)
        assertThat(state.pointerId).isEqualTo(pointerId)
    }

    @Test
    fun `SingleTouch data class equals 테스트`() {
        // Given
        val state1 = GestureState.SingleTouch(
            downPosition = Offset(100f, 200f),
            downTime = 1234567890L,
            pointerType = PointerType.Touch,
            pointerId = 0L
        )
        val state2 = GestureState.SingleTouch(
            downPosition = Offset(100f, 200f),
            downTime = 1234567890L,
            pointerType = PointerType.Touch,
            pointerId = 0L
        )
        val state3 = GestureState.SingleTouch(
            downPosition = Offset(150f, 250f),
            downTime = 1234567890L,
            pointerType = PointerType.Touch,
            pointerId = 0L
        )

        // Then
        assertThat(state1).isEqualTo(state2)
        assertThat(state1.hashCode()).isEqualTo(state2.hashCode())
        assertThat(state1).isNotEqualTo(state3)
    }

    @Test
    fun `ZoomPan 상태는 모든 필드를 포함한다`() {
        // Given
        val initialCentroid = Offset(300f, 400f)
        val previousCentroid = Offset(310f, 410f)

        // When
        val state = GestureState.ZoomPan(
            initialCentroid = initialCentroid,
            previousCentroid = previousCentroid
        )

        // Then
        assertThat(state.initialCentroid).isEqualTo(initialCentroid)
        assertThat(state.previousCentroid).isEqualTo(previousCentroid)
    }

    @Test
    fun `LongPressDetected 상태는 position을 포함한다`() {
        // Given
        val position = Offset(500f, 600f)

        // When
        val state = GestureState.LongPressDetected(position = position)

        // Then
        assertThat(state.position).isEqualTo(position)
    }

    @Test
    fun `Dragging 상태는 startPosition과 currentPosition을 포함한다`() {
        // Given
        val startPosition = Offset(100f, 200f)
        val currentPosition = Offset(150f, 250f)

        // When
        val state = GestureState.Dragging(
            startPosition = startPosition,
            currentPosition = currentPosition
        )

        // Then
        assertThat(state.startPosition).isEqualTo(startPosition)
        assertThat(state.currentPosition).isEqualTo(currentPosition)
    }

    @Test
    fun `Handwriting 상태는 모든 필드를 포함한다`() {
        // Given
        val startPosition = Offset(100f, 200f)
        val lastPosition = Offset(150f, 250f)
        val pointerType = PointerType.Stylus

        // When
        val state = GestureState.Handwriting(
            startPosition = startPosition,
            lastPosition = lastPosition,
            pointerType = pointerType
        )

        // Then
        assertThat(state.startPosition).isEqualTo(startPosition)
        assertThat(state.lastPosition).isEqualTo(lastPosition)
        assertThat(state.pointerType).isEqualTo(pointerType)
    }

    @Test
    fun `Erasing 상태는 lastPosition을 포함한다`() {
        // Given
        val lastPosition = Offset(200f, 300f)

        // When
        val state = GestureState.Erasing(lastPosition = lastPosition)

        // Then
        assertThat(state.lastPosition).isEqualTo(lastPosition)
    }

    @Test
    fun `HandleDragging 상태는 모든 필드를 포함한다`() {
        // Given
        val handleType = HandleType.START
        val startPosition = Offset(100f, 200f)
        val currentPosition = Offset(150f, 250f)

        // When
        val state = GestureState.HandleDragging(
            handleType = handleType,
            startPosition = startPosition,
            currentPosition = currentPosition
        )

        // Then
        assertThat(state.handleType).isEqualTo(handleType)
        assertThat(state.startPosition).isEqualTo(startPosition)
        assertThat(state.currentPosition).isEqualTo(currentPosition)
    }

    @Test
    fun `GestureState sealed interface는 exhaustive when을 보장한다`() {
        // Given
        val states = listOf<GestureState>(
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

        // When & Then - when 표현식이 컴파일되면 exhaustive 보장됨
        states.forEach { state ->
            val name = when (state) {
                is GestureState.Idle -> "Idle"
                is GestureState.SingleTouch -> "SingleTouch"
                is GestureState.ZoomPan -> "ZoomPan"
                is GestureState.LongPressDetected -> "LongPressDetected"
                is GestureState.Dragging -> "Dragging"
                is GestureState.Handwriting -> "Handwriting"
                is GestureState.Erasing -> "Erasing"
                is GestureState.HandleDragging -> "HandleDragging"
                is GestureState.ShapeDrawing -> "ShapeDrawing"
            }
            assertThat(name).isNotEmpty()
        }

        // 모든 상태 타입 확인
        assertThat(states).hasSize(9)
    }

    @Test
    fun `GestureState copy 함수 테스트`() {
        // Given
        val original = GestureState.SingleTouch(
            downPosition = Offset(100f, 200f),
            downTime = 1234567890L,
            pointerType = PointerType.Touch,
            pointerId = 0L
        )

        // When
        val copied = original.copy(downPosition = Offset(150f, 250f))

        // Then
        assertThat(copied.downPosition).isEqualTo(Offset(150f, 250f))
        assertThat(copied.downTime).isEqualTo(original.downTime)
        assertThat(copied.pointerType).isEqualTo(original.pointerType)
        assertThat(copied.pointerId).isEqualTo(original.pointerId)
        assertThat(original.downPosition).isEqualTo(Offset(100f, 200f)) // 원본 불변
    }

    // ==================== GestureEvent Tests ====================

    @Test
    fun `PointerDown 이벤트는 모든 필드를 포함한다`() {
        // Given
        val position = Offset(50f, 100f)
        val pointerType = PointerType.Stylus
        val pressure = 0.5f
        val pointerId = 1L
        val timestamp = 9876543210L

        // When
        val event = GestureEvent.PointerDown(
            position = position,
            pointerType = pointerType,
            pressure = pressure,
            pointerId = pointerId,
            timestamp = timestamp
        )

        // Then
        assertThat(event.position).isEqualTo(position)
        assertThat(event.pointerType).isEqualTo(pointerType)
        assertThat(event.pressure).isEqualTo(pressure)
        assertThat(event.pointerId).isEqualTo(pointerId)
        assertThat(event.timestamp).isEqualTo(timestamp)
    }

    @Test
    fun `PointerDown data class equals 테스트`() {
        // Given
        val event1 = GestureEvent.PointerDown(
            position = Offset(50f, 100f),
            pointerType = PointerType.Stylus,
            pressure = 0.5f,
            pointerId = 1L,
            timestamp = 9876543210L
        )
        val event2 = GestureEvent.PointerDown(
            position = Offset(50f, 100f),
            pointerType = PointerType.Stylus,
            pressure = 0.5f,
            pointerId = 1L,
            timestamp = 9876543210L
        )

        // Then
        assertThat(event1).isEqualTo(event2)
        assertThat(event1.hashCode()).isEqualTo(event2.hashCode())
    }

    @Test
    fun `PointerMove 이벤트는 모든 필드를 포함한다`() {
        // Given
        val position = Offset(60f, 110f)
        val pointerCount = 2
        val pressure = 0.7f
        val pointerId = 1L
        val timestamp = 9876543211L

        // When
        val event = GestureEvent.PointerMove(
            position = position,
            pointerCount = pointerCount,
            pressure = pressure,
            pointerId = pointerId,
            timestamp = timestamp
        )

        // Then
        assertThat(event.position).isEqualTo(position)
        assertThat(event.pointerCount).isEqualTo(pointerCount)
        assertThat(event.pressure).isEqualTo(pressure)
        assertThat(event.pointerId).isEqualTo(pointerId)
        assertThat(event.timestamp).isEqualTo(timestamp)
    }

    @Test
    fun `PointerUp 이벤트는 모든 필드를 포함한다`() {
        // Given
        val position = Offset(70f, 120f)
        val pointerId = 1L
        val remainingPointerCount = 0
        val timestamp = 9876543212L

        // When
        val event = GestureEvent.PointerUp(
            position = position,
            pointerId = pointerId,
            remainingPointerCount = remainingPointerCount,
            timestamp = timestamp
        )

        // Then
        assertThat(event.position).isEqualTo(position)
        assertThat(event.pointerId).isEqualTo(pointerId)
        assertThat(event.remainingPointerCount).isEqualTo(remainingPointerCount)
        assertThat(event.timestamp).isEqualTo(timestamp)
    }

    @Test
    fun `MultiFingerMove 이벤트는 모든 필드를 포함한다`() {
        // Given
        val zoomChange = 1.5f
        val panChange = Offset(10f, 20f)
        val centroid = Offset(300f, 400f)
        val pointerCount = 2

        // When
        val event = GestureEvent.MultiFingerMove(
            zoomChange = zoomChange,
            panChange = panChange,
            centroid = centroid,
            pointerCount = pointerCount
        )

        // Then
        assertThat(event.zoomChange).isEqualTo(zoomChange)
        assertThat(event.panChange).isEqualTo(panChange)
        assertThat(event.centroid).isEqualTo(centroid)
        assertThat(event.pointerCount).isEqualTo(pointerCount)
    }

    @Test
    fun `Timeout 이벤트는 모든 필드를 포함한다`() {
        // Given
        val timeoutType = TimeoutType.LONG_PRESS
        val position = Offset(200f, 300f)

        // When
        val event = GestureEvent.Timeout(
            timeoutType = timeoutType,
            position = position
        )

        // Then
        assertThat(event.timeoutType).isEqualTo(timeoutType)
        assertThat(event.position).isEqualTo(position)
    }

    @Test
    fun `TimeoutType enum은 LONG_PRESS를 포함한다`() {
        // Then
        assertThat(TimeoutType.LONG_PRESS).isNotNull()
        assertThat(TimeoutType.entries).hasSize(1)
    }

    @Test
    fun `GestureEvent sealed interface는 exhaustive when을 보장한다`() {
        // Given
        val events = listOf<GestureEvent>(
            GestureEvent.PointerDown(Offset.Zero, PointerType.Touch, 0.5f, 0L, 0L),
            GestureEvent.PointerMove(Offset.Zero, 1, 0.5f, 0L, 0L),
            GestureEvent.PointerUp(Offset.Zero, 0L, 0, 0L),
            GestureEvent.MultiFingerMove(1.0f, Offset.Zero, Offset.Zero, 2),
            GestureEvent.Timeout(TimeoutType.LONG_PRESS, Offset.Zero)
        )

        // When & Then - when 표현식이 컴파일되면 exhaustive 보장됨
        events.forEach { event ->
            val name = when (event) {
                is GestureEvent.PointerDown -> "PointerDown"
                is GestureEvent.PointerMove -> "PointerMove"
                is GestureEvent.PointerUp -> "PointerUp"
                is GestureEvent.MultiFingerMove -> "MultiFingerMove"
                is GestureEvent.Timeout -> "Timeout"
            }
            assertThat(name).isNotEmpty()
        }

        // 모든 이벤트 타입 확인
        assertThat(events).hasSize(5)
    }

    // ==================== GestureAction Tests ====================

    @Test
    fun `Tap 액션은 position을 포함한다`() {
        // Given
        val position = Offset(100f, 200f)

        // When
        val action = GestureAction.Tap(position = position)

        // Then
        assertThat(action.position).isEqualTo(position)
    }

    @Test
    fun `LongPress 액션은 position을 포함한다`() {
        // Given
        val position = Offset(150f, 250f)

        // When
        val action = GestureAction.LongPress(position = position)

        // Then
        assertThat(action.position).isEqualTo(position)
    }

    @Test
    fun `DragStart 액션은 position을 포함한다`() {
        // Given
        val position = Offset(200f, 300f)

        // When
        val action = GestureAction.DragStart(position = position)

        // Then
        assertThat(action.position).isEqualTo(position)
    }

    @Test
    fun `Drag 액션은 position을 포함한다`() {
        // Given
        val position = Offset(250f, 350f)

        // When
        val action = GestureAction.Drag(position = position)

        // Then
        assertThat(action.position).isEqualTo(position)
    }

    @Test
    fun `DragEnd는 data object로 싱글톤이다`() {
        // When
        val end1 = GestureAction.DragEnd
        val end2 = GestureAction.DragEnd

        // Then
        assertThat(end1).isSameInstanceAs(end2)
    }

    @Test
    fun `Zoom 액션은 모든 필드를 포함한다`() {
        // Given
        val factor = 1.5f
        val centroid = Offset(300f, 400f)

        // When
        val action = GestureAction.Zoom(factor = factor, centroid = centroid)

        // Then
        assertThat(action.factor).isEqualTo(factor)
        assertThat(action.centroid).isEqualTo(centroid)
    }

    @Test
    fun `Pan 액션은 delta를 포함한다`() {
        // Given
        val delta = Offset(50f, 60f)

        // When
        val action = GestureAction.Pan(delta = delta)

        // Then
        assertThat(action.delta).isEqualTo(delta)
    }

    @Test
    fun `HandwritingStart 액션은 position과 pressure를 포함한다`() {
        // Given
        val position = Offset(100f, 200f)
        val pressure = 0.5f

        // When
        val action = GestureAction.HandwritingStart(position = position, pressure = pressure)

        // Then
        assertThat(action.position).isEqualTo(position)
        assertThat(action.position.x).isEqualTo(100f)
        assertThat(action.position.y).isEqualTo(200f)
        assertThat(action.pressure).isEqualTo(0.5f)
    }

    @Test
    fun `HandwritingMove 액션은 position과 pressure를 포함한다`() {
        // Given
        val position = Offset(150f, 250f)
        val pressure = 0.7f

        // When
        val action = GestureAction.HandwritingMove(position = position, pressure = pressure)

        // Then
        assertThat(action.position).isEqualTo(position)
        assertThat(action.pressure).isEqualTo(0.7f)
    }

    @Test
    fun `HandwritingEnd는 data object로 싱글톤이다`() {
        // When
        val end1 = GestureAction.HandwritingEnd
        val end2 = GestureAction.HandwritingEnd

        // Then
        assertThat(end1).isSameInstanceAs(end2)
    }

    @Test
    fun `EraseMove 액션은 position을 포함한다`() {
        // Given
        val position = Offset(300f, 400f)

        // When
        val action = GestureAction.EraseMove(position = position)

        // Then
        assertThat(action.position).isEqualTo(position)
    }

    @Test
    fun `EraseEnd는 data object로 싱글톤이다`() {
        // When
        val end1 = GestureAction.EraseEnd
        val end2 = GestureAction.EraseEnd

        // Then
        assertThat(end1).isSameInstanceAs(end2)
    }

    @Test
    fun `HandleDragStart 액션은 handleType을 포함한다`() {
        // Given
        val handleType = HandleType.START

        // When
        val action = GestureAction.HandleDragStart(handleType = handleType)

        // Then
        assertThat(action.handleType).isEqualTo(handleType)
    }

    @Test
    fun `HandleDrag 액션은 모든 필드를 포함한다`() {
        // Given
        val handleType = HandleType.END
        val position = Offset(350f, 450f)

        // When
        val action = GestureAction.HandleDrag(handleType = handleType, position = position)

        // Then
        assertThat(action.handleType).isEqualTo(handleType)
        assertThat(action.position).isEqualTo(position)
    }

    @Test
    fun `HandleDragEnd 액션은 handleType을 포함한다`() {
        // Given
        val handleType = HandleType.END

        // When
        val action = GestureAction.HandleDragEnd(handleType = handleType)

        // Then
        assertThat(action.handleType).isEqualTo(handleType)
    }

    @Test
    fun `NoAction은 data object로 싱글톤이다`() {
        // When
        val action1 = GestureAction.NoAction
        val action2 = GestureAction.NoAction

        // Then
        assertThat(action1).isSameInstanceAs(action2)
    }

    @Test
    fun `GestureAction sealed interface는 exhaustive when을 보장한다`() {
        // Given
        val actions = listOf<GestureAction>(
            // Text 액션
            GestureAction.Tap(Offset.Zero),
            GestureAction.LongPress(Offset.Zero),
            GestureAction.DragStart(Offset.Zero),
            GestureAction.Drag(Offset.Zero),
            GestureAction.DragEnd,
            // ZoomPan 액션
            GestureAction.Zoom(1.0f, Offset.Zero),
            GestureAction.Pan(Offset.Zero),
            // Handwriting 액션
            GestureAction.HandwritingStart(Offset.Zero, 0.5f),
            GestureAction.HandwritingMove(Offset.Zero, 0.5f),
            GestureAction.HandwritingEnd,
            // Eraser 액션
            GestureAction.EraseMove(Offset.Zero),
            GestureAction.EraseEnd,
            // Handle 액션
            GestureAction.HandleDragStart(HandleType.START),
            GestureAction.HandleDrag(HandleType.END, Offset.Zero),
            GestureAction.HandleDragEnd(HandleType.START),
            // Shape 액션
            GestureAction.ShapeDrawStart(Offset.Zero),
            GestureAction.ShapeDrawMove(Offset.Zero),
            GestureAction.ShapeDrawEnd,
            GestureAction.ShapeTap(Offset.Zero),
            // Utility
            GestureAction.NoAction
        )

        // When & Then - when 표현식이 컴파일되면 exhaustive 보장됨
        actions.forEach { action ->
            val name = when (action) {
                is GestureAction.Tap -> "Tap"
                is GestureAction.LongPress -> "LongPress"
                is GestureAction.DragStart -> "DragStart"
                is GestureAction.Drag -> "Drag"
                is GestureAction.DragEnd -> "DragEnd"
                is GestureAction.Zoom -> "Zoom"
                is GestureAction.Pan -> "Pan"
                is GestureAction.HandwritingStart -> "HandwritingStart"
                is GestureAction.HandwritingMove -> "HandwritingMove"
                is GestureAction.HandwritingEnd -> "HandwritingEnd"
                is GestureAction.EraseMove -> "EraseMove"
                is GestureAction.EraseEnd -> "EraseEnd"
                is GestureAction.HandleDragStart -> "HandleDragStart"
                is GestureAction.HandleDrag -> "HandleDrag"
                is GestureAction.HandleDragEnd -> "HandleDragEnd"
                is GestureAction.ShapeDrawStart -> "ShapeDrawStart"
                is GestureAction.ShapeDrawMove -> "ShapeDrawMove"
                is GestureAction.ShapeDrawEnd -> "ShapeDrawEnd"
                is GestureAction.ShapeTap -> "ShapeTap"
                is GestureAction.NoAction -> "NoAction"
            }
            assertThat(name).isNotEmpty()
        }

        // 모든 액션 타입 확인 (20개)
        assertThat(actions).hasSize(20)
    }

    @Test
    fun `GestureAction data class equals 테스트`() {
        // Given
        val action1 = GestureAction.Tap(Offset(100f, 200f))
        val action2 = GestureAction.Tap(Offset(100f, 200f))
        val action3 = GestureAction.Tap(Offset(150f, 250f))

        // Then
        assertThat(action1).isEqualTo(action2)
        assertThat(action1.hashCode()).isEqualTo(action2.hashCode())
        assertThat(action1).isNotEqualTo(action3)
    }

    // ==================== HandleType Tests ====================

    @Test
    fun `HandleType enum은 START와 END를 포함한다`() {
        // Then
        assertThat(HandleType.START).isNotNull()
        assertThat(HandleType.END).isNotNull()
        assertThat(HandleType.entries).hasSize(2)
    }

    @Test
    fun `HandleType enum 값들은 서로 다르다`() {
        // Then
        assertThat(HandleType.START).isNotEqualTo(HandleType.END)
    }

    @Test
    fun `HandleType exhaustive when 테스트`() {
        // Given
        val types = HandleType.entries

        // When & Then
        types.forEach { type ->
            val name = when (type) {
                HandleType.START -> "START"
                HandleType.END -> "END"
            }
            assertThat(name).isNotEmpty()
        }
    }

    // ==================== Hierarchy 및 타입 검사 Tests ====================

    @Test
    fun `모든 GestureState는 sealed interface의 하위 타입이다`() {
        // Given
        val states: List<GestureState> = listOf(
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

        // Then
        states.forEach { state ->
            assertThat(state).isInstanceOf(GestureState::class.java)
        }
    }

    @Test
    fun `모든 GestureEvent는 sealed interface의 하위 타입이다`() {
        // Given
        val events: List<GestureEvent> = listOf(
            GestureEvent.PointerDown(Offset.Zero, PointerType.Touch, 0.5f, 0L, 0L),
            GestureEvent.PointerMove(Offset.Zero, 1, 0.5f, 0L, 0L),
            GestureEvent.PointerUp(Offset.Zero, 0L, 0, 0L),
            GestureEvent.MultiFingerMove(1.0f, Offset.Zero, Offset.Zero, 2),
            GestureEvent.Timeout(TimeoutType.LONG_PRESS, Offset.Zero)
        )

        // Then
        events.forEach { event ->
            assertThat(event).isInstanceOf(GestureEvent::class.java)
        }
    }

    @Test
    fun `모든 GestureAction은 sealed interface의 하위 타입이다`() {
        // Given
        val actions: List<GestureAction> = listOf(
            GestureAction.Tap(Offset.Zero),
            GestureAction.LongPress(Offset.Zero),
            GestureAction.DragStart(Offset.Zero),
            GestureAction.Drag(Offset.Zero),
            GestureAction.DragEnd,
            GestureAction.Zoom(1.0f, Offset.Zero),
            GestureAction.Pan(Offset.Zero),
            GestureAction.HandwritingStart(Offset.Zero, 0.5f),
            GestureAction.HandwritingMove(Offset.Zero, 0.5f),
            GestureAction.HandwritingEnd,
            GestureAction.EraseMove(Offset.Zero),
            GestureAction.EraseEnd,
            GestureAction.HandleDragStart(HandleType.START),
            GestureAction.HandleDrag(HandleType.END, Offset.Zero),
            GestureAction.HandleDragEnd(HandleType.START),
            GestureAction.ShapeDrawStart(Offset.Zero),
            GestureAction.ShapeDrawMove(Offset.Zero),
            GestureAction.ShapeDrawEnd,
            GestureAction.ShapeTap(Offset.Zero),
            GestureAction.NoAction
        )

        // Then
        actions.forEach { action ->
            assertThat(action).isInstanceOf(GestureAction::class.java)
        }
    }

    // ==================== PointerType 관련 Tests ====================

    @Test
    fun `다양한 PointerType으로 SingleTouch 생성 가능`() {
        // Given
        val pointerTypes = listOf(
            PointerType.Touch,
            PointerType.Stylus,
            PointerType.Mouse,
            PointerType.Eraser
        )

        // When & Then
        pointerTypes.forEach { pointerType ->
            val state = GestureState.SingleTouch(
                downPosition = Offset.Zero,
                downTime = 0L,
                pointerType = pointerType,
                pointerId = 0L
            )
            assertThat(state.pointerType).isEqualTo(pointerType)
        }
    }

    @Test
    fun `다양한 PointerType으로 PointerDown 이벤트 생성 가능`() {
        // Given
        val pointerTypes = listOf(
            PointerType.Touch,
            PointerType.Stylus,
            PointerType.Mouse,
            PointerType.Eraser
        )

        // When & Then
        pointerTypes.forEach { pointerType ->
            val event = GestureEvent.PointerDown(
                position = Offset.Zero,
                pointerType = pointerType,
                pressure = 0.5f,
                pointerId = 0L,
                timestamp = 0L
            )
            assertThat(event.pointerType).isEqualTo(pointerType)
        }
    }
}
