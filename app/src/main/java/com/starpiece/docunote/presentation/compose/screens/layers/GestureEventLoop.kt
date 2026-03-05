package com.starpiece.docunote.presentation.compose.screens.layers

import androidx.compose.ui.input.pointer.AwaitPointerEventScope
import androidx.compose.ui.input.pointer.PointerEvent
import androidx.compose.ui.input.pointer.PointerInputChange
import com.starpiece.docunote.presentation.input.gesture.GestureAction
import com.starpiece.docunote.presentation.input.gesture.GestureContext
import com.starpiece.docunote.presentation.input.gesture.GestureEvent
import com.starpiece.docunote.presentation.input.gesture.GestureManager
import com.starpiece.docunote.presentation.input.gesture.GestureState
import com.starpiece.docunote.presentation.input.gesture.TimeoutType
import com.starpiece.docunote.presentation.rendering.ViewportManager

/**
 * Long Press 타임아웃과 함께 PointerEvent를 대기합니다.
 *
 * AwaitPointerEventScope는 restricted coroutine scope이므로 withTimeoutOrNull을 직접 사용할 수 없습니다.
 * 이 함수는 이벤트 도착 후 경과 시간을 체크하여 타임아웃을 판단합니다.
 *
 * @param startTime 제스처 시작 시각
 * @param timeoutMillis 타임아웃 시간 (밀리초)
 * @return Pair(PointerEvent?, isTimeout) - 이벤트와 타임아웃 여부
 */
internal suspend fun AwaitPointerEventScope.awaitPointerEventWithTimeout(
    startTime: Long,
    timeoutMillis: Long
): Pair<PointerEvent?, Boolean> {
    val elapsed = System.currentTimeMillis() - startTime

    // 이미 타임아웃 시간 경과
    if (elapsed >= timeoutMillis) {
        return null to true
    }

    // 이벤트 대기 (이벤트가 올 때까지 suspend)
    val event = awaitPointerEvent()
    val currentElapsed = System.currentTimeMillis() - startTime

    // 이벤트 도착 시점에 타임아웃 체크
    return if (currentElapsed >= timeoutMillis) {
        event to true
    } else {
        event to false
    }
}

/**
 * GestureManager 기반 메인 이벤트 루프를 처리합니다.
 *
 * awaitEachGesture 내부에서 호출되며, 제스처 상태 머신을 통해
 * 모든 포인터 이벤트를 처리합니다. Long Press 타임아웃을 포함하여
 * Tap, LongPress, Drag, Handwriting, Erasing, ZoomPan 등 모든 제스처를 지원합니다.
 *
 * ## 처리 흐름
 *
 * 1. GestureContext 생성 (입력 모드, 펜 타입, 핸들 히트 테스트 결과)
 * 2. PointerDown 이벤트 처리
 * 3. Long Press 타임아웃 설정 (SingleTouch 상태일 때만)
 * 4. 이벤트 루프: 상태가 Idle이 될 때까지 반복
 *    - withTimeoutOrNull로 Long Press 감지
 *    - PointerEvent를 GestureEvent로 변환
 *    - GestureManager.processEvent() 호출
 *    - 액션 디스패치
 *    - Transform 변경 알림 (ZoomPan 상태)
 *
 * ## Long Press 타임아웃
 *
 * SingleTouch 상태에서 ViewConfiguration.longPressTimeoutMillis 동안
 * 포인터 이벤트가 없으면 Long Press로 간주합니다.
 *
 * ## 2-finger 우선순위
 *
 * GestureManager 내부에서 2-finger 이벤트를 최우선 처리하므로,
 * 어떤 상태에서든 2-finger 제스처 시 즉시 ZoomPan으로 전이됩니다.
 *
 * @param down 첫 번째 포인터 다운 이벤트
 * @param gestureManager 제스처 상태 머신
 * @param context 제스처 컨텍스트 (입력 모드, 펜 타입, 핸들 히트 결과)
 * @param callbacks 제스처 처리 콜백 그룹
 * @param viewportManager 뷰포트 매니저 (ZoomPan 처리용)
 * @param handwritingHandler 손글씨 제스처 핸들러 (좌표 변환용)
 * @param longPressTimeoutMillis Long Press 타임아웃 (밀리초)
 */
@Suppress("LongMethod")
internal suspend fun AwaitPointerEventScope.processGestureLoop(
    down: PointerInputChange,
    gestureManager: GestureManager,
    context: GestureContext,
    callbacks: GestureCallbacks,
    viewportManager: ViewportManager?,
    handwritingHandler: HandwritingGestureHandler,
    longPressTimeoutMillis: Long
) {
    // 1. PointerDown 처리
    val downEvent = down.toPointerDown()
    var result = gestureManager.processEvent(downEvent, context)
    dispatchActions(result.actions, callbacks, viewportManager, handwritingHandler, down)
    down.consume()

    var lastChange: PointerInputChange = down

    // 2. Long Press 타임아웃 설정
    val startTime = System.currentTimeMillis()
    var longPressHandled = false

    // 3. 이벤트 루프: 상태가 Idle이 될 때까지 반복
    while (result.newState != GestureState.Idle) {
        // 3-1. 이벤트 대기 (SingleTouch 상태에서만 타임아웃 체크)
        val (pointerEvent, isTimeout) = if (
            result.newState is GestureState.SingleTouch &&
            !longPressHandled
        ) {
            awaitPointerEventWithTimeout(startTime, longPressTimeoutMillis)
        } else {
            awaitPointerEvent() to false
        }

        // 3-2. 이벤트 변환
        val gestureEvent: GestureEvent

        when {
            // 타임아웃 발생 (이벤트 없음)
            isTimeout && pointerEvent == null -> {
                longPressHandled = true
                gestureEvent = GestureEvent.Timeout(TimeoutType.LONG_PRESS, down.position)
            }
            // 타임아웃 발생 (이벤트 있음) - 타임아웃 우선 처리
            isTimeout && pointerEvent != null -> {
                // 이벤트보다 타임아웃을 먼저 처리
                // 다음 루프에서 이벤트 처리됨 (현재 이벤트는 소비하지 않음)
                longPressHandled = true
                gestureEvent = GestureEvent.Timeout(TimeoutType.LONG_PRESS, down.position)
            }
            // 정상 이벤트
            pointerEvent != null -> {
                lastChange = pointerEvent.changes.firstOrNull() ?: lastChange
                gestureEvent = pointerEvent.toGestureEvent(down.id.value)
            }
            // 예외 케이스: 이벤트 없음 (타임아웃 아님) - 발생하지 않아야 함
            else -> {
                gestureEvent = GestureEvent.Timeout(TimeoutType.LONG_PRESS, down.position)
            }
        }

        // 3-3. 상태 처리
        result = gestureManager.processEvent(gestureEvent, context)
        dispatchActions(result.actions, callbacks, viewportManager, handwritingHandler, lastChange)

        // 3-4. Transform 변경 알림 (ZoomPan 상태 또는 Zoom/Pan 액션 발생 시)
        if (result.newState is GestureState.ZoomPan ||
            result.actions.any {
                it is GestureAction.Zoom ||
                    it is GestureAction.Pan
            }
        ) {
            callbacks.onTransformChanged()
        }

        // 3-5. 이벤트 소비 (타임아웃 + 이벤트 있음 케이스에서는 이벤트 소비하지 않음)
        if (!isTimeout) {
            pointerEvent?.changes?.forEach { it.consume() }
        }
    }
}
