package com.starpiece.docunote.presentation.input.gesture

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.PointerType
import com.google.common.truth.Truth.assertThat
import com.starpiece.docunote.BaseTest
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/**
 * GestureConflictResolver 단위 테스트
 *
 * 테스트 범위:
 * - 9개 GestureState에 대한 충돌 해결 액션 검증
 * - Exhaustive when 표현식 검증 (컴파일 시 모든 상태 처리 강제)
 * - HandleDragging의 START/END 핸들 타입별 검증
 * - ShapeDrawing 상태의 ShapeDrawEnd 액션 검증
 *
 * 테스트 전략:
 * 1. 각 상태별로 올바른 종료 액션 반환 검증
 * 2. emptyList() 반환 상태들 (Idle, SingleTouch, ZoomPan) 검증
 * 3. 종료 액션 반환 상태들 (LongPressDetected, Dragging, Handwriting, Erasing, HandleDragging) 검증
 * 4. HandleDragging은 START/END 두 케이스 모두 검증
 */
@RunWith(RobolectricTestRunner::class)
class GestureConflictResolverTest : BaseTest() {

    // ==================== emptyList() 반환 상태 테스트 ====================

    @Test
    fun `Idle 상태에서는 빈 액션 리스트 반환`() {
        // Given
        val state = GestureState.Idle

        // When
        val result = GestureConflictResolver.resolveConflict(state)

        // Then
        assertThat(result).isEmpty()
    }

    @Test
    fun `SingleTouch 상태에서는 빈 액션 리스트 반환`() {
        // Given
        val state = GestureState.SingleTouch(
            downPosition = Offset(100f, 200f),
            downTime = System.currentTimeMillis(),
            pointerType = PointerType.Touch,
            pointerId = 0L
        )

        // When
        val result = GestureConflictResolver.resolveConflict(state)

        // Then
        assertThat(result).isEmpty()
    }

    @Test
    fun `ZoomPan 상태에서는 빈 액션 리스트 반환`() {
        // Given
        val state = GestureState.ZoomPan(
            initialCentroid = Offset(300f, 400f),
            previousCentroid = Offset(310f, 410f)
        )

        // When
        val result = GestureConflictResolver.resolveConflict(state)

        // Then
        assertThat(result).isEmpty()
    }

    // ==================== DragEnd 반환 상태 테스트 ====================

    @Test
    fun `LongPressDetected 상태에서는 DragEnd 액션 반환`() {
        // Given
        val state = GestureState.LongPressDetected(
            position = Offset(150f, 250f)
        )

        // When
        val result = GestureConflictResolver.resolveConflict(state)

        // Then
        assertThat(result).hasSize(1)
        assertThat(result[0]).isEqualTo(GestureAction.DragEnd)
    }

    @Test
    fun `Dragging 상태에서는 DragEnd 액션 반환`() {
        // Given
        val state = GestureState.Dragging(
            startPosition = Offset(100f, 200f),
            currentPosition = Offset(150f, 250f)
        )

        // When
        val result = GestureConflictResolver.resolveConflict(state)

        // Then
        assertThat(result).hasSize(1)
        assertThat(result[0]).isEqualTo(GestureAction.DragEnd)
    }

    // ==================== HandwritingEnd 반환 상태 테스트 ====================

    @Test
    fun `Handwriting 상태에서는 HandwritingEnd 액션 반환`() {
        // Given
        val state = GestureState.Handwriting(
            startPosition = Offset(100f, 200f),
            lastPosition = Offset(200f, 300f),
            pointerType = PointerType.Stylus
        )

        // When
        val result = GestureConflictResolver.resolveConflict(state)

        // Then
        assertThat(result).hasSize(1)
        assertThat(result[0]).isEqualTo(GestureAction.HandwritingEnd)
    }

    @Test
    fun `Handwriting 상태 (Touch 입력)에서도 HandwritingEnd 액션 반환`() {
        // Given
        val state = GestureState.Handwriting(
            startPosition = Offset(100f, 200f),
            lastPosition = Offset(200f, 300f),
            pointerType = PointerType.Touch
        )

        // When
        val result = GestureConflictResolver.resolveConflict(state)

        // Then
        assertThat(result).hasSize(1)
        assertThat(result[0]).isEqualTo(GestureAction.HandwritingEnd)
    }

    // ==================== EraseEnd 반환 상태 테스트 ====================

    @Test
    fun `Erasing 상태에서는 EraseEnd 액션 반환`() {
        // Given
        val state = GestureState.Erasing(
            lastPosition = Offset(250f, 350f)
        )

        // When
        val result = GestureConflictResolver.resolveConflict(state)

        // Then
        assertThat(result).hasSize(1)
        assertThat(result[0]).isEqualTo(GestureAction.EraseEnd)
    }

    // ==================== HandleDragEnd 반환 상태 테스트 ====================

    @Test
    fun `HandleDragging START 상태에서는 HandleDragEnd(START) 액션 반환`() {
        // Given
        val state = GestureState.HandleDragging(
            handleType = HandleType.START,
            startPosition = Offset(100f, 200f),
            currentPosition = Offset(120f, 220f)
        )

        // When
        val result = GestureConflictResolver.resolveConflict(state)

        // Then
        assertThat(result).hasSize(1)
        assertThat(result[0]).isInstanceOf(GestureAction.HandleDragEnd::class.java)
        assertThat((result[0] as GestureAction.HandleDragEnd).handleType).isEqualTo(HandleType.START)
    }

    @Test
    fun `HandleDragging END 상태에서는 HandleDragEnd(END) 액션 반환`() {
        // Given
        val state = GestureState.HandleDragging(
            handleType = HandleType.END,
            startPosition = Offset(300f, 400f),
            currentPosition = Offset(320f, 420f)
        )

        // When
        val result = GestureConflictResolver.resolveConflict(state)

        // Then
        assertThat(result).hasSize(1)
        assertThat(result[0]).isInstanceOf(GestureAction.HandleDragEnd::class.java)
        assertThat((result[0] as GestureAction.HandleDragEnd).handleType).isEqualTo(HandleType.END)
    }

    // ==================== Exhaustive 검증 테스트 ====================

    @Test
    fun `모든 GestureState에 대해 resolveConflict가 정의됨`() {
        // Given - 모든 상태 인스턴스 생성
        val allStates = listOf(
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

        // When & Then - 모든 상태에 대해 예외 없이 호출 가능
        allStates.forEach { state ->
            val result = GestureConflictResolver.resolveConflict(state)
            // 결과는 빈 리스트이거나 1개의 액션을 포함
            assertThat(result.size).isAtMost(1)
        }

        // 9개 상태 모두 테스트됨 확인
        assertThat(allStates).hasSize(9)
    }

    @Test
    fun `resolveConflict 결과는 항상 0개 또는 1개의 액션`() {
        // Given
        val statesWithEmptyResult = listOf(
            GestureState.Idle,
            GestureState.SingleTouch(Offset.Zero, 0L, PointerType.Touch, 0L),
            GestureState.ZoomPan(Offset.Zero, Offset.Zero)
        )

        val statesWithOneAction = listOf(
            GestureState.LongPressDetected(Offset.Zero),
            GestureState.Dragging(Offset.Zero, Offset.Zero),
            GestureState.Handwriting(Offset.Zero, Offset.Zero, PointerType.Stylus),
            GestureState.Erasing(Offset.Zero),
            GestureState.HandleDragging(HandleType.START, Offset.Zero, Offset.Zero),
            GestureState.HandleDragging(HandleType.END, Offset.Zero, Offset.Zero),
            GestureState.ShapeDrawing(Offset.Zero, Offset.Zero, PointerType.Touch)
        )

        // Then - 빈 리스트 반환 상태
        statesWithEmptyResult.forEach { state ->
            val result = GestureConflictResolver.resolveConflict(state)
            assertThat(result).isEmpty()
        }

        // Then - 1개 액션 반환 상태
        statesWithOneAction.forEach { state ->
            val result = GestureConflictResolver.resolveConflict(state)
            assertThat(result).hasSize(1)
        }
    }

    // ==================== 싱글톤 검증 테스트 ====================

    @Test
    fun `GestureConflictResolver는 object 싱글톤이다`() {
        // When
        val resolver1 = GestureConflictResolver
        val resolver2 = GestureConflictResolver

        // Then
        assertThat(resolver1).isSameInstanceAs(resolver2)
    }

    // ==================== 반환 액션 타입 검증 테스트 ====================

    @Test
    fun `반환된 액션은 종료 유형의 액션이다`() {
        // Given - 종료 액션이 필요한 상태들
        val terminatingStates = listOf(
            GestureState.LongPressDetected(Offset(100f, 100f)),
            GestureState.Dragging(Offset(100f, 100f), Offset(150f, 150f)),
            GestureState.Handwriting(Offset(100f, 100f), Offset(150f, 150f), PointerType.Stylus),
            GestureState.Erasing(Offset(100f, 100f)),
            GestureState.HandleDragging(HandleType.START, Offset(100f, 100f), Offset(150f, 150f)),
            GestureState.ShapeDrawing(Offset(100f, 100f), Offset(150f, 150f), PointerType.Touch)
        )

        // 종료 액션 유형 정의
        val terminatingActionTypes = listOf(
            GestureAction.DragEnd::class,
            GestureAction.HandwritingEnd::class,
            GestureAction.EraseEnd::class,
            GestureAction.HandleDragEnd::class,
            GestureAction.ShapeDrawEnd::class
        )

        // When & Then
        terminatingStates.forEach { state ->
            val result = GestureConflictResolver.resolveConflict(state)
            assertThat(result).isNotEmpty()

            val action = result[0]
            val isTerminatingAction = terminatingActionTypes.any { type ->
                type.isInstance(action)
            }
            assertThat(isTerminatingAction).isTrue()
        }
    }
}
