package com.starpiece.docunote.presentation.input.gesture

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.PointerType

/**
 * 제스처 State Machine에 입력되는 이벤트를 정의하는 sealed interface.
 *
 * 터치 입력, 멀티터치, 타임아웃 등 모든 입력 이벤트를 캡슐화합니다.
 * GestureManager는 이 이벤트를 받아 현재 GestureState에 따라 처리하고
 * 새로운 GestureState와 GestureAction을 반환합니다.
 *
 * ## 이벤트 흐름
 * ```
 * PointerInputScope ──> GestureEvent ──> GestureManager ──> (GestureState, GestureAction)
 * ```
 *
 * ## 이벤트 종류
 * - [PointerDown]: 터치/스타일러스가 화면에 닿음
 * - [PointerMove]: 터치/스타일러스가 이동함
 * - [PointerUp]: 터치/스타일러스가 화면에서 떨어짐
 * - [MultiFingerMove]: 2-finger 제스처 이동 (확대/축소/팬)
 * - [Timeout]: 타임아웃 발생 (예: Long Press 감지)
 *
 * ## 사용처
 * - UnifiedGestureLayer: PointerInputScope에서 이벤트 생성
 * - GestureManager: 이벤트 처리 및 상태 전이
 *
 * @see GestureState 제스처 상태 정의
 * @see GestureAction 제스처로 인해 발생하는 액션 정의
 */
sealed interface GestureEvent {

    /**
     * 터치/스타일러스가 화면에 닿음.
     *
     * 포인터가 화면에 처음 닿을 때 발생합니다.
     * 이 이벤트로 State Machine은 Idle에서 적절한 상태로 전이합니다.
     *
     * @property position 터치 좌표 (Compose Offset)
     * @property pointerType 입력 장치 타입 (Touch, Stylus, Mouse, Eraser 등)
     * @property pressure 필압 (0.0 ~ 1.0, 스타일러스의 경우)
     * @property pointerId 포인터 식별자 (멀티터치 구분용)
     * @property timestamp 이벤트 발생 시각 (System.currentTimeMillis())
     */
    data class PointerDown(
        val position: Offset,
        val pointerType: PointerType,
        val pressure: Float,
        val pointerId: Long,
        val timestamp: Long
    ) : GestureEvent

    /**
     * 터치/스타일러스가 이동함.
     *
     * 포인터가 화면에 닿은 상태에서 이동할 때 발생합니다.
     * 드래그, 손글씨 입력, 스크롤 등의 제스처를 구성합니다.
     *
     * @property position 현재 좌표 (Compose Offset)
     * @property pointerCount 현재 화면에 닿아있는 포인터 수
     * @property pressure 필압 (0.0 ~ 1.0)
     * @property pointerId 포인터 식별자
     * @property timestamp 이벤트 발생 시각
     */
    data class PointerMove(
        val position: Offset,
        val pointerCount: Int,
        val pressure: Float,
        val pointerId: Long,
        val timestamp: Long
    ) : GestureEvent

    /**
     * 터치/스타일러스가 화면에서 떨어짐.
     *
     * 포인터가 화면에서 떨어질 때 발생합니다.
     * remainingPointerCount가 0이면 모든 터치가 종료된 것입니다.
     *
     * @property position 마지막 좌표 (Compose Offset)
     * @property pointerId 포인터 식별자
     * @property remainingPointerCount 남아있는 포인터 수 (0이면 모든 터치 종료)
     * @property timestamp 이벤트 발생 시각
     */
    data class PointerUp(
        val position: Offset,
        val pointerId: Long,
        val remainingPointerCount: Int,
        val timestamp: Long
    ) : GestureEvent

    /**
     * 2-finger 제스처 이동 (확대/축소/팬).
     *
     * Compose의 detectTransformGestures에서 계산된 값을 전달받습니다.
     * 줌/팬 제스처 처리에 사용됩니다.
     *
     * @property zoomChange 확대/축소 비율 변화 (1.0 = 변화 없음)
     * @property panChange 이동 거리 (Compose Offset)
     * @property centroid 두 손가락의 중심점
     * @property pointerCount 현재 포인터 수
     */
    data class MultiFingerMove(
        val zoomChange: Float,
        val panChange: Offset,
        val centroid: Offset,
        val pointerCount: Int
    ) : GestureEvent

    /**
     * 타임아웃 발생 (예: Long Press 감지).
     *
     * 일정 시간 동안 포인터가 움직이지 않을 때 발생합니다.
     * Long Press와 같은 시간 기반 제스처 감지에 사용됩니다.
     *
     * @property timeoutType 타임아웃 종류
     * @property position 타임아웃 발생 시 위치 (Compose Offset)
     */
    data class Timeout(
        val timeoutType: TimeoutType,
        val position: Offset
    ) : GestureEvent
}

/**
 * 타임아웃 종류를 정의하는 enum.
 *
 * 시간 기반 제스처 감지에 사용되는 타임아웃 타입입니다.
 * 현재는 Long Press만 지원하며, 향후 Double Tap 등 추가될 수 있습니다.
 */
enum class TimeoutType {
    /**
     * Long Press 감지를 위한 타임아웃.
     *
     * 포인터가 일정 시간(보통 500ms) 동안 움직이지 않으면 발생합니다.
     * 이 타임아웃이 발생하면 선택 모드로 전환됩니다.
     */
    LONG_PRESS
}
